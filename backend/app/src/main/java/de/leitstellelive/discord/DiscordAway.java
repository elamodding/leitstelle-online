package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.discord.DiscordLife.Away;
import de.leitstellelive.discord.DiscordLife.Call;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.concrete.PrivateChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Erinnert Verknüpfte per Direktnachricht, wenn sie länger nicht gespielt haben. Je Pause kommt höchstens eine Nachricht. */
@Component
@ConditionalOnWebApplication
public class DiscordAway {

    /**
     * @param waiting  sind lange genug weg und bekommen die Nachricht noch
     * @param reminded haben sie in ihrer letzten Pause bekommen
     * @param back     haben danach wieder gespielt
     * @param closed   ihre letzte Nachricht kam nicht an, meist weil sie keine annehmen oder den Discord verlassen haben
     * @param off      wollen keine Erinnerungen
     */
    public record State(long waiting, long reminded, long back, long closed, long off) {
    }

    private record Player(long userId, long discordId, String name, int count, int days, Timestamp sentAt, boolean arrived) {
    }

    static final String OFF = "away:off";
    private static final int FIRST_HOUR = 10;
    private static final int LAST_HOUR = 20;
    /** Je Minute. Zu viele neue Direktnachrichten auf einmal hält Discord für Werbung und sperrt den Bot. */
    private static final int BATCH = 2;
    /** Zu viele Direktnachrichten in kurzer Zeit eröffnet, oder Discord hält den Bot gerade für einen Werber. */
    private static final Set<Integer> LATER = Set.of(40003, 20026);
    /** Nimmt keine Direktnachrichten an (50007) oder ist auf keinem gemeinsamen Server mehr (50278). Das liegt nur an diesem Spieler. */
    private static final Set<Integer> CLOSED = Set.of(50007, 50278);
    private static final Duration PAUSE = Duration.ofHours(1);
    private static final String SEEN = "coalesce(u.last_seen, u.created_at)";
    private static final String WAITING = " FROM discord_links l JOIN users u ON u.id = l.user_id WHERE " + SEEN + " < now() - make_interval(days => :days) "
            + "AND u.discord_away AND NOT u.social AND u.session_owner_id IS NULL AND (u.banned_until IS NULL OR u.banned_until < now()) "
            + "AND (l.away_sent_at IS NULL OR l.away_sent_at < " + SEEN + ") ";
    private static final Logger LOG = LoggerFactory.getLogger(DiscordAway.class);

    private final DiscordSettings settings;
    private final GameSettings game;
    private final GameAddress address;
    private final JdbcClient db;
    private volatile Instant next = Instant.MIN;

    DiscordAway(DiscordSettings settings, GameSettings game, GameAddress address, JdbcClient db) {
        this.settings = settings;
        this.game = game;
        this.address = address;
        this.db = db;
    }

    /** Läuft im Minutentakt des Bots. Nachts schläft auch der Spieler. */
    void tick(Guild guild) {
        int hour = ZonedDateTime.now(DiscordGames.ZONE).getHour();
        if (hour >= FIRST_HOUR && hour < LAST_HOUR) {
            remind(guild.getJDA());
        }
    }

    void remind(JDA jda) {
        Away rules = settings.options().life().away();
        // Während einer Wartung führt der Knopf ins Leere.
        if (!rules.on() || game.getBoolean("system.maintenance") || Instant.now().isBefore(next)) {
            return;
        }
        // Wer gerade erst weg ist, kommt am ehesten zurück und ist deshalb zuerst dran.
        List<Player> players = db.sql("SELECT l.user_id, l.discord_id, u.name, l.away_count, extract(day FROM now() - " + SEEN + ")::int, l.away_sent_at, l.away_arrived" + WAITING
                        + "ORDER BY " + SEEN + " DESC, u.id LIMIT " + BATCH).param("days", rules.days())
                .query((rs, i) -> new Player(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getTimestamp(6), rs.getBoolean(7))).list();
        for (Player player : players) {
            if (!remind(jda, rules, player)) {
                next = Instant.now().plus(PAUSE);
                return;
            }
        }
    }

    /** @return ob es gleich weitergehen darf */
    private boolean remind(JDA jda, Away rules, Player player) {
        PrivateChannel channel;
        try {
            channel = jda.openPrivateChannelById(player.discordId).complete();
        } catch (ErrorResponseException e) {
            LOG.warn("Discord, Erinnerung nicht möglich: {}", e.getMessage());
            // Liegt es an Discord, ist der Spieler später wieder dran.
            boolean later = e.isServerError() || LATER.contains(e.getErrorCode());
            if (!later) {
                mark(player);
            }
            return e.getErrorResponse() == ErrorResponse.UNKNOWN_USER || CLOSED.contains(e.getErrorCode());
        }
        // Vor dem Senden: Lieber fehlt eine Erinnerung, als dass sie zweimal kommt.
        mark(player);
        // Jeder beginnt woanders in der Liste und bekommt beim nächsten Mal den nächsten Text.
        List<Call> calls = rules.calls();
        try {
            send(jda, channel, calls.get((int) ((player.userId + player.count) % calls.size())), player.name, player.days);
        } catch (ErrorResponseException e) {
            LOG.info("Discord, Erinnerung nicht zugestellt: {}", e.getMessage());
            if (LATER.contains(e.getErrorCode())) {
                // Sicher nicht zugestellt, also ist der Spieler später noch einmal dran.
                unmark(player);
            }
            return CLOSED.contains(e.getErrorCode());
        }
        db.sql("UPDATE discord_links SET away_arrived = true WHERE user_id = :id AND discord_id = :discord").param("id", player.userId).param("discord", player.discordId).update();
        return true;
    }

    private void mark(Player player) {
        db.sql("UPDATE discord_links SET away_sent_at = now(), away_count = away_count + 1, away_arrived = false WHERE user_id = :id AND discord_id = :discord")
                .param("id", player.userId).param("discord", player.discordId).update();
    }

    private void unmark(Player player) {
        db.sql("UPDATE discord_links SET away_sent_at = :sent, away_count = :count, away_arrived = :arrived WHERE user_id = :id AND discord_id = :discord")
                .param("sent", player.sentAt, Types.TIMESTAMP).param("count", player.count).param("arrived", player.arrived)
                .param("id", player.userId).param("discord", player.discordId).update();
    }

    private void send(JDA jda, PrivateChannel channel, Call call, String name, int days) {
        List<Button> buttons = new ArrayList<>();
        address.url().ifPresent(url -> buttons.add(Button.link(url, "🚨 Zurück in die Leitstelle")));
        buttons.add(Button.secondary(OFF, "Nicht mehr erinnern"));
        String player = DiscordAlliances.plain(name);
        channel.sendMessageEmbeds(DiscordEmbeds.of(jda.getSelfUser(), settings.options().rgb()).setTitle(DiscordTickets.cut(fill(call.title(), player, days), 256))
                        .setDescription(fill(call.text(), player, days) + "\n\n-# Je Pause schreibe ich dir nur einmal. Mit dem Knopf schaltest du das ganz ab.").build())
                .addComponents(ActionRow.of(buttons)).setAllowedMentions(List.of()).complete();
    }

    private static String fill(String text, String name, int days) {
        return text.replace("{tage}", String.valueOf(days)).replace("{name}", name);
    }

    /** Probe an ein Teammitglied, mit einem zufälligen Text. */
    void test(JDA jda, long userId) {
        record Me(long discordId, String name) {
        }
        Me me = db.sql("SELECT l.discord_id, u.name FROM discord_links l JOIN users u ON u.id = l.user_id WHERE l.user_id = :id").param("id", userId)
                .query(Me.class).optional().orElseThrow(() -> ApiException.conflict("Verknüpfe zuerst dein eigenes Spielkonto mit Discord."));
        Away rules = settings.options().life().away();
        if (rules.texts().isEmpty()) {
            throw ApiException.conflict("Trag zuerst einen Text ein und speichere.");
        }
        try {
            send(jda, jda.openPrivateChannelById(me.discordId).complete(), rules.calls().get(ThreadLocalRandom.current().nextInt(rules.texts().size())), me.name, rules.days());
        } catch (ErrorResponseException e) {
            throw ApiException.conflict(CLOSED.contains(e.getErrorCode())
                    ? "Der Bot erreicht dich nicht. Du musst auf dem Discord-Server sein und dort in den Datenschutzeinstellungen Direktnachrichten erlauben." : "Discord hat die Nachricht nicht angenommen.");
        }
    }

    /** Nach so vielen Tagen kommt die Nachricht, 0 = nie. */
    int days() {
        Away rules = settings.options().life().away();
        return rules.on() ? rules.days() : 0;
    }

    boolean wanted(long userId) {
        return db.sql("SELECT discord_away FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single();
    }

    void choose(long userId, boolean on) {
        db.sql("UPDATE users SET discord_away = :on WHERE id = :id").param("on", on).param("id", userId).update();
    }

    /** Der Knopf unter der Nachricht. @return Antwort für den Spieler */
    String stop(long discordId) {
        return db.sql("UPDATE users SET discord_away = false WHERE id = (SELECT user_id FROM discord_links WHERE discord_id = :id)").param("id", discordId).update() == 0
                ? "Dein Discord-Konto ist mit keinem Spielkonto mehr verknüpft. Du bekommst deshalb keine Erinnerungen."
                : "Verstanden, ich erinnere dich nicht mehr. Willst du es dir anders überlegen, geht das im Spiel in den Einstellungen unter „Konto“.";
    }

    public State state() {
        long waiting = db.sql("SELECT count(*)" + WAITING).param("days", settings.options().life().away().days()).query(Long.class).single();
        return db.sql("SELECT count(*) FILTER (WHERE l.away_arrived), count(*) FILTER (WHERE l.away_arrived AND " + SEEN + " > l.away_sent_at), "
                        + "count(*) FILTER (WHERE l.away_sent_at IS NOT NULL AND NOT l.away_arrived), count(*) FILTER (WHERE NOT u.discord_away) "
                        + "FROM discord_links l JOIN users u ON u.id = l.user_id")
                .query((rs, i) -> new State(waiting, rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4))).single();
    }
}
