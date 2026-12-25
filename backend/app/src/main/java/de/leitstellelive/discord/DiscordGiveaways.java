package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.rewards.BoosterService.Gift;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Gewinnspiele. Die Preise landen von selbst im Spiel, deshalb kann nur mitmachen, wer sein Konto verknüpft hat. */
@Component
public class DiscordGiveaways {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordGiveaways.class);
    private static final Duration LONGEST = Duration.ofDays(30);

    /**
     * @param booster  zusätzlich zu den Credits, {@code null} für keinen
     * @param entries  so viele machen mit
     * @param endedAt  {@code null}, solange es läuft
     * @param won      Namen der Gewinner
     */
    public record Giveaway(long id, String title, String text, long credits, Gift booster, int winners, String createdBy, Instant createdAt,
                           Instant endsAt, Instant endedAt, boolean cancelled, long entries, List<String> won) {
    }

    public record Draft(String title, String text, long credits, Gift booster, int winners, Instant endsAt) {
    }

    private record Post(long channel, Long message) {
    }

    private record Winner(long id, long userId) {
    }

    private static final String SELECT = "SELECT g.*, (SELECT count(*) FROM discord_giveaway_entries e WHERE e.giveaway_id = g.id) AS entries, "
            + "(SELECT coalesce(array_agg(e.name ORDER BY e.name), '{}') FROM discord_giveaway_entries e WHERE e.giveaway_id = g.id AND e.won) AS won "
            + "FROM discord_giveaways g ";

    private final JdbcClient db;
    private final Json json;
    private final DiscordSettings settings;
    private final DiscordLevels levels;
    private final BoosterService boosters;
    private final TransactionTemplate tx;

    DiscordGiveaways(JdbcClient db, Json json, DiscordSettings settings, DiscordLevels levels, BoosterService boosters, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.levels = levels;
        this.boosters = boosters;
        this.tx = tx;
    }

    /** Die neuesten zuerst. */
    public List<Giveaway> list() {
        return db.sql(SELECT + "ORDER BY g.id DESC LIMIT 50").query(this::map).list();
    }

    static void check(Draft d) {
        require(d.title != null && !d.title.isBlank() && d.title.length() <= 100, "Der Titel hat 1 bis 100 Zeichen.");
        require(d.text != null && d.text.length() <= 1500, "Der Text hat höchstens 1500 Zeichen.");
        require(d.credits >= 0 && d.credits <= 100_000_000, "Möglich sind 0 bis 100 Millionen Credits.");
        require(d.credits > 0 || d.booster != null, "Es gibt noch nichts zu gewinnen. Gib Credits oder einen Booster an.");
        require(d.booster == null || d.booster.kind() != null && d.booster.scope() != null && d.booster.factor() >= 1.1 && d.booster.factor() <= 10
                && d.booster.minutes() >= 1 && d.booster.minutes() <= 10_080, "Ein Booster ist 1,1- bis 10-fach und wirkt 1 Minute bis 7 Tage.");
        require(d.winners >= 1 && d.winners <= 50, "Möglich sind 1 bis 50 Gewinner.");
        require(d.endsAt != null && d.endsAt.isAfter(Instant.now().plusSeconds(60)) && d.endsAt.isBefore(Instant.now().plus(LONGEST)),
                "Das Ende liegt in der Zukunft, höchstens 30 Tage entfernt.");
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw ApiException.badRequest(message);
        }
    }

    Giveaway start(GuildMessageChannel channel, Draft draft, long by) {
        long id = db.sql("INSERT INTO discord_giveaways (channel_id, title, text, credits, booster_json, winners, created_by, ends_at) "
                        + "VALUES (:channel, :title, :text, :credits, :booster::jsonb, :winners, (SELECT name FROM users WHERE id = :by), :ends) RETURNING id")
                .param("channel", channel.getIdLong()).param("title", draft.title.strip()).param("text", draft.text.strip()).param("credits", draft.credits)
                .param("booster", draft.booster == null ? null : json.write(draft.booster), java.sql.Types.VARCHAR).param("winners", draft.winners)
                .param("by", by).param("ends", Sql.ts(draft.endsAt)).query(Long.class).single();
        try {
            long message = channel.sendMessageEmbeds(embed(find(id).orElseThrow()).build()).addComponents(ActionRow.of(Button.success("gift:" + id, "🎉 Mitmachen")))
                    .complete().getIdLong();
            db.sql("UPDATE discord_giveaways SET message_id = :message WHERE id = :id").param("message", message).param("id", id).update();
        } catch (RuntimeException e) {
            db.sql("DELETE FROM discord_giveaways WHERE id = :id").param("id", id).update();
            throw e;
        }
        return find(id).orElseThrow();
    }

    private Optional<Giveaway> find(long id) {
        return db.sql(SELECT + "WHERE g.id = :id").param("id", id).query(this::map).optional();
    }

    private EmbedBuilder embed(Giveaway g) {
        return new EmbedBuilder().setColor(settings.options().rgb()).setTitle("🎁 " + g.title)
                .setDescription((g.text.isEmpty() ? "" : g.text + "\n\n") + "**Zu gewinnen:** " + prize(g) + "\n**Gewinner:** " + g.winners
                        + "\n**Ende:** <t:" + g.endsAt.getEpochSecond() + ":R>, <t:" + g.endsAt.getEpochSecond() + ":f>"
                        + "\n\nMitmachen kann, wer sein Spielkonto verknüpft hat. Der Gewinn landet von selbst im Spiel.");
    }

    private static String prize(Giveaway g) {
        String credits = g.credits == 0 ? "" : NumberFormat.getIntegerInstance(Locale.GERMANY).format(g.credits) + " Credits";
        return credits + (g.credits > 0 && g.booster != null ? " und " : "") + (g.booster == null ? "" : g.booster.label());
    }

    /** Ein zweiter Klick steigt wieder aus. */
    String enter(long id, User user) {
        return tx.execute(s -> {
            boolean open = db.sql("SELECT id FROM discord_giveaways WHERE id = :id AND ended_at IS NULL AND ends_at > now() FOR SHARE").param("id", id)
                    .query(Long.class).optional().isPresent();
            if (!open) {
                return "Dieses Gewinnspiel ist vorbei.";
            }
            if (!db.sql("SELECT EXISTS (SELECT 1 FROM discord_links WHERE discord_id = :id)").param("id", user.getIdLong()).query(Boolean.class).single()) {
                return "Verknüpfe zuerst dein Spielkonto, dann kannst du mitmachen. Den Code dafür bekommst du im Spiel.";
            }
            boolean in = db.sql("INSERT INTO discord_giveaway_entries (giveaway_id, discord_id, name) VALUES (:id, :user, :name) ON CONFLICT DO NOTHING")
                    .param("id", id).param("user", user.getIdLong()).param("name", user.getEffectiveName()).update() > 0;
            if (in) {
                return "Du bist dabei. Viel Glück! Ein weiterer Klick nimmt dich wieder heraus.";
            }
            db.sql("DELETE FROM discord_giveaway_entries WHERE giveaway_id = :id AND discord_id = :user").param("id", id).param("user", user.getIdLong()).update();
            return "Du bist nicht mehr dabei.";
        });
    }

    /** Jede Minute: zieht die Gewinner abgelaufener Gewinnspiele. */
    void tick(Guild guild) {
        db.sql("SELECT id FROM discord_giveaways WHERE ended_at IS NULL AND ends_at <= now() ORDER BY id").query(Long.class).list().forEach(id -> {
            try {
                draw(guild, id);
            } catch (RuntimeException e) {
                LOG.warn("Gewinnspiel {} nicht ausgelost: {}", id, e.getMessage());
            }
        });
    }

    private void draw(Guild guild, long id) {
        // Ziehung und Gutschrift gehören zusammen, damit niemand doppelt oder gar nicht gewinnt.
        List<Winner> winners = tx.execute(s -> {
            if (db.sql("UPDATE discord_giveaways SET ended_at = now() WHERE id = :id AND ended_at IS NULL").param("id", id).update() == 0) {
                return null;
            }
            Giveaway g = find(id).orElseThrow();
            List<Winner> drawn = db.sql("SELECT e.discord_id AS id, l.user_id FROM discord_giveaway_entries e JOIN discord_links l ON l.discord_id = e.discord_id "
                    + "WHERE e.giveaway_id = :id ORDER BY random() LIMIT :count").param("id", id).param("count", g.winners).query(Winner.class).list();
            for (Winner w : drawn) {
                levels.pay(w.id, g.credits, "Gewinnspiel auf Discord: " + g.title);
                if (g.booster != null) {
                    boosters.give(w.userId, g.booster, "Gewinnspiel auf Discord");
                }
                db.sql("UPDATE discord_giveaway_entries SET won = true WHERE giveaway_id = :id AND discord_id = :user").param("id", id).param("user", w.id).update();
            }
            return drawn;
        });
        if (winners == null) {
            return;
        }
        Giveaway g = find(id).orElseThrow();
        String names = winners.stream().map(w -> "<@" + w.id + ">").collect(Collectors.joining(", "));
        close(guild, id, DiscordEmbeds.GOOD, g, winners.isEmpty() ? "Es hat niemand mitgemacht." : "**Gewonnen haben:** " + names);
        GuildMessageChannel channel = winners.isEmpty() ? null : guild.getChannelById(GuildMessageChannel.class, post(id).channel);
        if (channel != null) {
            channel.sendMessage(names).setAllowedMentions(Set.of(Message.MentionType.USER)).addEmbeds(new EmbedBuilder().setColor(DiscordEmbeds.GOOD)
                    .setTitle("🎉 Glückwunsch!").setDescription("Ihr habt beim Gewinnspiel **" + g.title + "** gewonnen: " + prize(g)
                            + ".\n\nDer Gewinn ist schon auf euren Spielkonten.").build()).queue(null, e -> LOG.warn("Gewinner nicht gemeldet: {}", e.getMessage()));
        }
    }

    /** @param guild {@code null}, wenn der Bot gerade nicht verbunden ist */
    Giveaway cancel(Guild guild, long id) {
        if (db.sql("UPDATE discord_giveaways SET ended_at = now(), cancelled = true WHERE id = :id AND ended_at IS NULL").param("id", id).update() == 0) {
            throw ApiException.conflict("Dieses Gewinnspiel ist schon vorbei.");
        }
        Giveaway g = find(id).orElseThrow();
        if (guild != null) {
            close(guild, id, DiscordEmbeds.CLOSED, g, "Das Gewinnspiel ist abgesagt.");
        }
        return g;
    }

    private Post post(long id) {
        return db.sql("SELECT channel_id, message_id FROM discord_giveaways WHERE id = :id").param("id", id)
                .query((rs, i) -> new Post(rs.getLong(1), Sql.nullableLong(rs, "message_id"))).single();
    }

    private void close(Guild guild, long id, int color, Giveaway g, String result) {
        Post post = post(id);
        GuildMessageChannel channel = guild.getChannelById(GuildMessageChannel.class, post.channel);
        if (channel != null && post.message != null) {
            channel.editMessageEmbedsById(post.message, new EmbedBuilder().setColor(color).setTitle("🎁 " + g.title + ", beendet")
                    .setDescription("**Zu gewinnen:** " + prize(g) + "\n**Dabei waren:** " + g.entries + "\n\n" + result).build()).setComponents()
                    .setAllowedMentions(Set.of()).queue(null, e -> LOG.warn("Gewinnspiel nicht abgeschlossen: {}", e.getMessage()));
        }
    }

    private Giveaway map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        String booster = rs.getString("booster_json");
        return new Giveaway(rs.getLong("id"), rs.getString("title"), rs.getString("text"), rs.getLong("credits"),
                booster == null ? null : json.read(booster, Gift.class), rs.getInt("winners"), rs.getString("created_by"), Sql.instant(rs, "created_at"),
                Sql.instant(rs, "ends_at"), Sql.instant(rs, "ended_at"), rs.getBoolean("cancelled"), rs.getLong("entries"),
                List.of((String[]) rs.getArray("won").getArray()));
    }
}
