package de.leitstellelive.discord;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.Json;
import de.leitstellelive.discord.DiscordLife.Alarm;
import de.leitstellelive.discord.DiscordLife.Question;
import de.leitstellelive.discord.DiscordLife.Quiz;
import de.leitstellelive.core.Sql;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Tagesquiz und Blitzalarm. */
@Component
class DiscordGames {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordGames.class);
    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** Etwas kürzer als ein Tag, damit die Auflösung vor der nächsten Frage steht. */
    private static final Duration OPEN = Duration.ofHours(23);
    private static final Duration ALARM_OPEN = Duration.ofMinutes(10);
    /** Nur solange gerade jemand schreibt, sonst alarmiert der Bot ins Leere. */
    private static final Duration LIVELY = Duration.ofMinutes(15);
    private static final int DAY_FROM = 9;
    private static final int DAY_TO = 22;

    private record Round(long id, long channel, Long message, String question, List<String> answers, int correct) {
    }

    private record Call(long id, long channel, Long message, String text, Instant at) {
    }

    private record Answer(long id, String name) {
    }

    private final JdbcClient db;
    private final Json json;
    private final DiscordSettings settings;
    private final DiscordLevels levels;
    private final TransactionTemplate tx;
    private final DiscordQuizMaker maker;
    /** Frage, an der die KI gerade schreibt. Nur vom Arbeitsfaden des Bots benutzt. */
    private CompletableFuture<Optional<Question>> written;
    private volatile long activeChannel;
    private volatile Instant activeAt = Instant.MIN;

    DiscordGames(JdbcClient db, Json json, DiscordSettings settings, DiscordLevels levels, TransactionTemplate tx, DiscordQuizMaker maker) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.levels = levels;
        this.tx = tx;
        this.maker = maker;
    }

    /** Hier wird gerade geschrieben. Verborgene Kanäle zählen nicht. */
    void active(GuildMessageChannel channel) {
        if (channel.getGuild().getPublicRole().hasPermission(channel, Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND)) {
            activeChannel = channel.getIdLong();
            activeAt = Instant.now();
        }
    }

    /** Jede Minute. */
    void tick(Guild guild) {
        attempt("Quiz", () -> quiz(guild));
        attempt("Blitzalarm", () -> alarm(guild));
    }

    private static void attempt(String what, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            LOG.warn("{}: {}", what, e.getMessage());
        }
    }

    private void quiz(Guild guild) {
        db.sql("SELECT * FROM discord_quiz WHERE closed_at IS NULL AND posted_at < :before").param("before", Sql.ts(Instant.now().minus(OPEN)))
                .query(this::round).list().forEach(r -> solve(guild, r));
        Quiz rules = settings.options().life().quiz();
        ZonedDateTime now = ZonedDateTime.now(ZONE);
        if (rules.on() && now.getHour() >= rules.hour() && !postedOn(now.toLocalDate())) {
            settings.channel(guild, DiscordSetup.QUIZ).ifPresent(c -> question(rules).ifPresent(q -> ask(c, rules, q)));
        }
    }

    /** Leer, solange die KI noch schreibt. Dann kommt die Frage in einem der nächsten Takte. */
    private Optional<Question> question(Quiz rules) {
        if (!rules.ai() || !maker.ready()) {
            written = null;
            return Optional.of(next(rules));
        }
        if (written == null) {
            written = maker.write(asked());
        }
        if (!written.isDone()) {
            return Optional.empty();
        }
        Optional<Question> found = written.join();
        written = null;
        return Optional.of(found.orElseGet(() -> next(rules)));
    }

    /** Alle Fragen, die es schon gab, die neueste zuerst. */
    private List<String> asked() {
        return db.sql("SELECT question FROM discord_quiz GROUP BY question ORDER BY max(posted_at) DESC").query(String.class).list();
    }

    private boolean postedOn(LocalDate day) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM discord_quiz WHERE posted_at >= :from)").param("from", Sql.ts(day.atStartOfDay(ZONE).toInstant()))
                .query(Boolean.class).single();
    }

    private void ask(StandardGuildMessageChannel channel, Quiz rules, Question question) {
        List<String> answers = question.shuffled();
        // Vor dem Senden, sonst fragte der Bot nach einem Fehler jede Minute neu.
        long id = db.sql("INSERT INTO discord_quiz (channel_id, question, answers_json, correct) VALUES (:channel, :question, :answers::jsonb, :correct) RETURNING id")
                .param("channel", channel.getIdLong()).param("question", question.text()).param("answers", json.write(answers))
                .param("correct", answers.indexOf(question.answers().get(0))).query(Long.class).single();
        List<Button> buttons = new java.util.ArrayList<>();
        for (int i = 0; i < answers.size(); i++) {
            buttons.add(Button.secondary("quiz:" + id + ":" + i, answers.get(i)));
        }
        long message = channel.sendMessageEmbeds(new EmbedBuilder().setColor(settings.options().rgb()).setTitle("🧠 Tagesquiz")
                .setDescription("**" + question.text() + "**\n\nAufgelöst wird morgen. Richtig bringt " + prize(rules) + ".").build())
                .addComponents(ActionRow.of(buttons)).complete().getIdLong();
        db.sql("UPDATE discord_quiz SET message_id = :message WHERE id = :id").param("message", message).param("id", id).update();
    }

    private static String prize(Quiz rules) {
        return rules.points() + " Punkte" + (rules.credits() > 0 ? " und mit verknüpftem Spielkonto " + rules.credits() + " Credits" : "");
    }

    /** Erst alle Fragen einmal, dann die am längsten zurückliegende. */
    private Question next(Quiz rules) {
        List<Question> all = rules.questions().stream().map(Question::of).toList();
        List<String> used = db.sql("SELECT question FROM discord_quiz GROUP BY question ORDER BY max(posted_at)").query(String.class).list();
        List<Question> fresh = all.stream().filter(q -> used.stream().noneMatch(u -> DiscordQuizMaker.same(u, q.text()))).toList();
        if (!fresh.isEmpty()) {
            return fresh.get(ThreadLocalRandom.current().nextInt(fresh.size()));
        }
        return used.stream().flatMap(u -> all.stream().filter(q -> DiscordQuizMaker.same(u, q.text()))).findFirst().orElseThrow();
    }

    String answer(long quiz, int choice, User user) {
        Round round = db.sql("SELECT * FROM discord_quiz WHERE id = :id AND closed_at IS NULL").param("id", quiz).query(this::round).optional().orElse(null);
        if (round == null || choice < 0 || choice >= round.answers.size()) {
            return "Diese Frage ist schon aufgelöst.";
        }
        boolean first = db.sql("INSERT INTO discord_quiz_answers (quiz_id, discord_id, name, choice) VALUES (:quiz, :id, :name, :choice) ON CONFLICT DO NOTHING")
                .param("quiz", quiz).param("id", user.getIdLong()).param("name", user.getEffectiveName()).param("choice", choice).update() > 0;
        return first ? "Deine Antwort: **" + round.answers.get(choice) + "**. Die Auflösung kommt morgen." : "Du hast schon geantwortet, es zählt die erste Antwort.";
    }

    private void solve(Guild guild, Round round) {
        Quiz rules = settings.options().life().quiz();
        // Zusammen gebucht, damit ein Neustart mittendrin niemanden doppelt belohnt.
        List<Answer> right = tx.execute(s -> {
            if (db.sql("UPDATE discord_quiz SET closed_at = now() WHERE id = :id AND closed_at IS NULL").param("id", round.id).update() == 0) {
                return null;
            }
            List<Answer> found = db.sql("SELECT discord_id AS id, name FROM discord_quiz_answers WHERE quiz_id = :id AND choice = :correct ORDER BY discord_id")
                    .param("id", round.id).param("correct", round.correct).query(Answer.class).list();
            found.forEach(a -> levels.pay(a.id, rules.credits(), "Discord: Tagesquiz"));
            return found;
        });
        if (right == null) {
            return;
        }
        right.forEach(a -> levels.award(guild, a.id, a.name, rules.points()));
        long all = db.sql("SELECT count(*) FROM discord_quiz_answers WHERE quiz_id = :id").param("id", round.id).query(Long.class).single();
        GuildMessageChannel channel = guild.getChannelById(GuildMessageChannel.class, round.channel);
        if (channel != null && round.message != null) {
            channel.editMessageEmbedsById(round.message, new EmbedBuilder().setColor(DiscordEmbeds.GOOD).setTitle("🧠 Tagesquiz, aufgelöst")
                    .setDescription("**" + round.question + "**\n\n✅ " + round.answers.get(round.correct) + "\n\n" + (all == 0 ? "Diesmal hat niemand mitgemacht."
                            : right.size() + " von " + all + (all == 1 ? " Antwort war" : " Antworten waren") + " richtig.")).build())
                    .setComponents().queue(null, e -> LOG.warn("Quiz nicht aufgelöst: {}", e.getMessage()));
        }
    }

    private void alarm(Guild guild) {
        db.sql("SELECT * FROM discord_alarms WHERE closed_at IS NULL AND posted_at < :before").param("before", Sql.ts(Instant.now().minus(ALARM_OPEN)))
                .query(DiscordGames::call).list().forEach(c -> expire(guild, c));
        Alarm rules = settings.options().life().alarm();
        int hour = ZonedDateTime.now(ZONE).getHour();
        if (!rules.on() || hour < DAY_FROM || hour >= DAY_TO || activeAt.isBefore(Instant.now().minus(LIVELY))) {
            return;
        }
        int minutes = (DAY_TO - DAY_FROM) * 60;
        Instant today = LocalDate.now(ZONE).atStartOfDay(ZONE).toInstant();
        List<Instant> posted = db.sql("SELECT posted_at FROM discord_alarms WHERE posted_at >= :today ORDER BY posted_at DESC").param("today", Sql.ts(today))
                .query((rs, i) -> Sql.instant(rs, "posted_at")).list();
        // Mindestens der halbe mittlere Abstand dazwischen. Weil es nicht den ganzen Tag lebendig ist, etwas häufiger würfeln.
        boolean soon = !posted.isEmpty() && posted.get(0).isAfter(Instant.now().minus(Duration.ofMinutes(minutes / rules.perDay() / 2)));
        GuildMessageChannel channel = guild.getChannelById(GuildMessageChannel.class, activeChannel);
        if (posted.size() < rules.perDay() && !soon && channel != null && channel.canTalk() && ThreadLocalRandom.current().nextInt(minutes) < rules.perDay() * 4) {
            call(channel, rules);
        }
    }

    private void call(GuildMessageChannel channel, Alarm rules) {
        String text = rules.texts().get(ThreadLocalRandom.current().nextInt(rules.texts().size()));
        long id = db.sql("INSERT INTO discord_alarms (channel_id, text) VALUES (:channel, :text) RETURNING id").param("channel", channel.getIdLong())
                .param("text", text).query(Long.class).single();
        long message = channel.sendMessageEmbeds(new EmbedBuilder().setColor(settings.options().rgb()).setTitle("🚨 Blitzalarm!")
                .setDescription("**" + text + "**\n\nWer zuerst übernimmt, bekommt " + rules.points() + " Punkte.").build())
                .addComponents(ActionRow.of(Button.danger("alarm:" + id, "🚒 Übernehmen"))).complete().getIdLong();
        db.sql("UPDATE discord_alarms SET message_id = :message WHERE id = :id").param("message", message).param("id", id).update();
    }

    String take(Guild guild, long id, User user) {
        Call call = db.sql("UPDATE discord_alarms SET closed_at = now(), winner_id = :user WHERE id = :id AND closed_at IS NULL RETURNING *")
                .param("user", user.getIdLong()).param("id", id).query(DiscordGames::call).optional().orElse(null);
        if (call == null) {
            return "Zu spät, den Einsatz hat schon jemand übernommen.";
        }
        Alarm rules = settings.options().life().alarm();
        levels.award(guild, user.getIdLong(), user.getEffectiveName(), rules.points());
        double seconds = Math.max(0, Duration.between(call.at, Instant.now()).toMillis() / 100) / 10.0;
        finish(guild, call, DiscordEmbeds.GOOD, "✅ Übernommen von " + user.getAsMention() + " nach " + String.valueOf(seconds).replace('.', ',') + " Sekunden");
        return "Du warst am schnellsten! +" + rules.points() + " Punkte";
    }

    private void expire(Guild guild, Call call) {
        if (db.sql("UPDATE discord_alarms SET closed_at = now() WHERE id = :id AND closed_at IS NULL").param("id", call.id).update() > 0) {
            finish(guild, call, DiscordEmbeds.CLOSED, "⌛ Diesmal war niemand schnell genug.");
        }
    }

    private void finish(Guild guild, Call call, int color, String result) {
        GuildMessageChannel channel = guild.getChannelById(GuildMessageChannel.class, call.channel);
        if (channel != null && call.message != null) {
            channel.editMessageEmbedsById(call.message, new EmbedBuilder().setColor(color).setTitle("🚨 Blitzalarm")
                    .setDescription("**" + call.text + "**\n\n" + result).build()).setComponents().setAllowedMentions(Set.of())
                    .queue(null, e -> LOG.warn("Blitzalarm nicht abgeschlossen: {}", e.getMessage()));
        }
    }

    /** Punkte und Stufen bleiben, alte Runden braucht niemand mehr. */
    void cleanup() {
        db.sql("DELETE FROM discord_alarms WHERE posted_at < now() - interval '30 days'").update();
        db.sql("DELETE FROM discord_quiz_answers a USING discord_quiz q WHERE q.id = a.quiz_id AND q.closed_at < now() - interval '30 days'").update();
    }

    private Round round(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Round(rs.getLong("id"), rs.getLong("channel_id"), Sql.nullableLong(rs, "message_id"), rs.getString("question"),
                json.read(rs.getString("answers_json"), new TypeReference<List<String>>() { }), rs.getInt("correct"));
    }

    private static Call call(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Call(rs.getLong("id"), rs.getLong("channel_id"), Sql.nullableLong(rs, "message_id"), rs.getString("text"), Sql.instant(rs, "posted_at"));
    }
}
