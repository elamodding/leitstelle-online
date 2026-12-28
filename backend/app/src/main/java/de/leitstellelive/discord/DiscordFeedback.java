package de.leitstellelive.discord;

import de.leitstellelive.news.PopupFeedback;
import de.leitstellelive.news.PopupFeedback.Answer;
import de.leitstellelive.news.PopupFeedback.Question;
import java.text.NumberFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Schreibt in einen Kanal nur für das Team, was Spieler auf Fragen in Pop-ups antworten, und zum Schluss das Ergebnis. */
@Component
@ConditionalOnWebApplication
class DiscordFeedback {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordFeedback.class);
    /** Mehrere Antworten teilen sich eine Nachricht, sonst wäre der Kanal bei vielen Spielern voll davon. */
    private static final int MOST = 10;
    private static final int TEXT = 300;
    /** Was in eine Nachricht passt, mit etwas Luft für die Zeile am Ende. */
    private static final int ROOM = 3800;

    private final PopupFeedback feedback;
    private final DiscordSettings settings;
    private final DiscordNotices notices;
    private final GameAddress address;
    private final JdbcClient db;

    DiscordFeedback(PopupFeedback feedback, DiscordSettings settings, DiscordNotices notices, GameAddress address, JdbcClient db) {
        this.feedback = feedback;
        this.settings = settings;
        this.notices = notices;
        this.address = address;
        this.db = db;
    }

    void tick(Guild guild) {
        if (!settings.options().feedback()) {
            return;
        }
        List<Long> waiting = feedback.waiting();
        List<Ended> ended = ended();
        if (waiting.isEmpty() && ended.isEmpty()) {
            return;
        }
        StandardGuildMessageChannel channel = notices.teamChannel(guild, DiscordSetup.FEEDBACK, DiscordSetup.FEEDBACK_NAME, DiscordSetup.FEEDBACK_TOPIC);
        if (channel == null || !channel.canTalk()) {
            return;
        }
        waiting.forEach(id -> log(channel, id));
        ended.forEach(e -> close(channel, e));
    }

    private void log(StandardGuildMessageChannel channel, long popupId) {
        Question question = feedback.question(popupId);
        List<Answer> answers = feedback.takeForLog(popupId, MOST);
        if (answers.isEmpty()) {
            return;
        }
        // Lange Antworten verteilen sich auf mehrere Nachrichten.
        List<Answer> part = new ArrayList<>();
        int length = 0;
        for (Answer answer : answers) {
            int more = entry(answer).length() + 2;
            if (length + more > ROOM && !part.isEmpty()) {
                report(channel, popupId, question, part);
                part = new ArrayList<>();
                length = 0;
            }
            part.add(answer);
            length += more;
        }
        report(channel, popupId, question, part);
    }

    private static String entry(Answer a) {
        return "**" + plain(a.name()) + "**" + (a.said().isEmpty() ? "" : " · " + plain(a.said()))
                + (a.text() == null ? "" : "\n> " + plain(DiscordTickets.cut(a.text(), TEXT)).replaceAll("\\s*\\n\\s*", "\n> "));
    }

    /** Ohne Wirkung auf die Darstellung, auch keine Links mit falscher Aufschrift. */
    private static String plain(String text) {
        return MarkdownSanitizer.escape(text).replace("[", "\\[");
    }

    private void report(StandardGuildMessageChannel channel, long popupId, Question question, List<Answer> answers) {
        String text = answers.stream().map(DiscordFeedback::entry).collect(Collectors.joining("\n\n"));
        long total = db.sql("SELECT count(*) FROM popup_answers WHERE popup_id = :id").param("id", popupId).query(Long.class).single();
        try {
            send(channel, "💬 " + question.text(), text + "\n\n*Bisher " + (total == 1 ? "1 Antwort" : total + " Antworten") + average(popupId, question) + "*");
        } catch (RuntimeException e) {
            // Hat Discord sie sicher nicht angenommen, kommt sie beim nächsten Mal wieder dran.
            if (!(e instanceof ErrorResponseException response && response.isServerError())) {
                feedback.putBack(popupId, answers.stream().map(Answer::userId).toList());
            }
            LOG.warn("Feedback nicht gemeldet: {}", e.getMessage());
        }
    }

    private record Ended(long id, int round) {
        String ref() {
            return id + ":" + round;
        }
    }

    private List<Ended> ended() {
        return db.sql("""
                        SELECT p.id, p.round FROM popups p WHERE p.question IS NOT NULL AND p.end_at BETWEEN now() - interval '2 days' AND now()
                            AND EXISTS (SELECT 1 FROM popup_answers a WHERE a.popup_id = p.id) AND NOT EXISTS (SELECT 1 FROM popup_answers a WHERE a.popup_id = p.id AND NOT a.logged AND a.created_at > now() - interval '7 days')
                            AND NOT EXISTS (SELECT 1 FROM discord_posts d WHERE d.kind = 'feedback' AND d.ref = p.id || ':' || p.round) ORDER BY p.end_at LIMIT 5""")
                .query((rs, i) -> new Ended(rs.getLong(1), rs.getInt(2))).list();
    }

    private void close(StandardGuildMessageChannel channel, Ended popup) {
        Question question = feedback.question(popup.id);
        long total = db.sql("SELECT count(*) FROM popup_answers WHERE popup_id = :id").param("id", popup.id).query(Long.class).single();
        List<String> lines = new ArrayList<>();
        feedback.counts(popup.id, question, total).forEach(c -> {
            int filled = Math.round(c.share() / 10f);
            lines.add("**" + plain(c.label()) + "**\n`" + "█".repeat(filled) + "░".repeat(10 - filled) + "` " + c.count() + " (" + c.share() + " %)");
        });
        lines.add("*" + (total == 1 ? "1 Antwort" : total + " Antworten") + average(popup.id, question) + "*");
        // Vor dem Senden: Lieber fehlt ein Ergebnis, als dass es zweimal kommt.
        db.sql("INSERT INTO discord_posts (kind, ref) VALUES ('feedback', :ref) ON CONFLICT DO NOTHING").param("ref", popup.ref()).update();
        send(channel, "📊 Ergebnis: " + question.text(), String.join("\n", lines));
    }

    private String average(long popupId, Question question) {
        Double average = feedback.average(popupId, question);
        if (average == null) {
            return "";
        }
        NumberFormat format = NumberFormat.getNumberInstance(Locale.GERMANY);
        format.setMaximumFractionDigits(1);
        return ", im Schnitt " + format.format(average) + " von " + (question.kind() == PopupFeedback.Kind.SCALE ? 10 : 5);
    }

    private void send(StandardGuildMessageChannel channel, String title, String text) {
        List<ActionRow> rows = address.known().map(url -> List.of(ActionRow.of(Button.link(url.replaceAll("/+$", "") + "/admin/kommunikation/popups", "Alle Antworten"))))
                .orElse(List.of());
        channel.sendMessageEmbeds(DiscordEmbeds.of(channel.getJDA().getSelfUser(), settings.options().rgb()).setTitle(DiscordTickets.cut(title, 250))
                .setDescription(DiscordTickets.cut(text, 4000)).setTimestamp(Instant.now()).build()).setComponents(rows).complete();
    }
}
