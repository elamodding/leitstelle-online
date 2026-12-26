package de.leitstellelive.statistics;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.users.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Wer gerade im Spiel ist. Wer das in seinen Einstellungen abgeschaltet hat, zählt mit, steht aber nicht namentlich da. */
@Service
@ConditionalOnWebApplication
public class OnlinePlayers {

    /**
     * @param staff    Rang im Team, {@code null} bei Spielern oder wenn ihn niemand sehen soll
     * @param alliance Kürzel des Verbunds, {@code null} ohne Verbund
     * @param comrade  im selben Verbund wie der Fragende
     */
    public record Player(long userId, String name, long points, Role staff, String alliance, boolean comrade) {
    }

    /** @param online höchster Wert in dieser Stunde, {@code null} ohne Messung */
    public record Hour(Instant at, Integer online) {
    }

    /** @param at wann so viele zugleich im Spiel waren */
    public record Peak(int online, Instant at) {
    }

    /**
     * @param count   alle im Spiel, {@code hidden} davon möchten nicht namentlich erscheinen
     * @param today   verschiedene Spieler in den letzten 24 Stunden
     * @param players registrierte Spieler
     * @param peak    Höchstwert der letzten 30 Tage
     * @param hours   letzte 24 Stunden
     */
    public record Online(int count, int hidden, List<Player> list, long today, long players, Peak peak, List<Hour> hours) {
    }

    private static final int SHOWN = 500;
    private static final Duration COMMON_AGE = Duration.ofSeconds(30);

    private final JdbcClient db;
    private final GameSettings settings;
    private final Presence presence;

    OnlinePlayers(JdbcClient db, GameSettings settings, Presence presence) {
        this.db = db;
        this.settings = settings;
        this.presence = presence;
    }

    public Online seenBy(long userId) {
        Set<Long> ids = presence.online();
        boolean tags = settings.getBoolean("feature.staffTags");
        List<Player> all = ids.isEmpty() ? List.of() : db.sql("""
                        SELECT u.id, u.name, u.rank_points, u.role, a.tag, coalesce(a.id = (SELECT alliance_id FROM alliance_members WHERE user_id = :user),
                                   false) AS comrade
                        FROM users u LEFT JOIN alliance_members m ON m.user_id = u.id LEFT JOIN alliances a ON a.id = m.alliance_id
                        WHERE u.id IN (:ids) AND (u.id = :user OR coalesce((u.settings_json ->> 'showOnline')::boolean, true))
                        ORDER BY u.id = :user DESC, comrade DESC, lower(u.name)""")
                .param("ids", ids).param("user", userId)
                .query((rs, i) -> new Player(rs.getLong(1), rs.getString(2), rs.getLong(3), Role.visible(rs.getString(4), tags), rs.getString(5),
                        rs.getBoolean(6))).list();
        Common shared = common();
        Peak now = new Peak(ids.size(), Sql.now());
        Peak peak = shared.peak != null && shared.peak.online >= now.online ? shared.peak : now;
        return new Online(ids.size(), ids.size() - all.size(), all.stream().limit(SHOWN).toList(), shared.today, shared.players, peak, shared.hours);
    }

    /** Zahlen, die für alle gleich sind. Offene Fenster fragen ständig nach, deshalb gelten sie eine halbe Minute. */
    private record Common(Instant at, long today, long players, Peak peak, List<Hour> hours) {
    }

    private volatile Common common;

    private Common common() {
        Common known = common;
        if (known != null && known.at.isAfter(Sql.now().minus(COMMON_AGE))) {
            return known;
        }
        long[] counts = db.sql("SELECT count(*) FILTER (WHERE last_seen >= now() - interval '1 day'), count(*) FROM users WHERE NOT social")
                .query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}).single();
        Peak peak = db.sql("SELECT online, at FROM stats_samples WHERE at >= now() - interval '30 days' ORDER BY online DESC, at DESC LIMIT 1")
                .query((rs, i) -> new Peak(rs.getInt(1), Sql.instant(rs, "at"))).optional().orElse(null);
        List<Hour> hours = db.sql("""
                        SELECT h AS at, max(s.online) AS online
                        FROM generate_series(date_trunc('hour', now()) - interval '23 hours', date_trunc('hour', now()), interval '1 hour') h
                            LEFT JOIN stats_samples s ON s.at >= h AND s.at < h + interval '1 hour'
                        GROUP BY h ORDER BY h""")
                .query((rs, i) -> new Hour(Sql.instant(rs, "at"), rs.getObject("online", Integer.class))).list();
        return common = new Common(Sql.now(), counts[0], counts[1], peak, hours);
    }
}
