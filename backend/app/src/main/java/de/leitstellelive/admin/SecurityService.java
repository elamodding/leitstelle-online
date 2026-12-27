package de.leitstellelive.admin;

import de.leitstellelive.core.Sql;
import de.leitstellelive.users.LoginLog;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hinweise auf Betrug, Adressen und Anmeldungen. Alles wird bei Bedarf aus vorhandenen Daten berechnet. Ein Treffer
 * ist nur ein Anlass zum Nachsehen, das Spiel bestraft niemanden von selbst.
 */
@Service
class SecurityService {

    enum Kind { FAST, REGULAR, SERIES, NONSTOP, SHARED_IP, DONATIONS }

    record Suspicion(Kind kind, long userId, String name, String detail) {
    }

    /** @param player leer bei Fehlversuchen mit unbekanntem Namen */
    record Login(long id, LoginLog.Kind kind, Long userId, String player, String ip, String userAgent,
                 Instant createdAt) {
    }

    record Account(long id, String name, Instant bannedUntil) {
    }

    record Address(String ip, List<Account> accounts, long failed, List<String> devices, Instant lastSeen) {
    }

    /** Unter so vielen Einsätzen sagen Reaktionszeiten nichts aus. */
    private static final int MIN_MISSIONS = 30;
    private static final double FAST_SECONDS = 1.5;
    /** Streuung der Reaktionszeit im Verhältnis zum Mittel. Menschen liegen weit darüber. */
    private static final double REGULAR_SPREAD = 0.1;
    private static final int SERIES_PER_MINUTE = 30;
    private static final int NONSTOP_HOURS = 44;
    private static final long DONATED = 100_000;

    private final JdbcClient db;

    SecurityService(JdbcClient db) {
        this.db = db;
    }

    /** Erste eigene Alarmierung je eigenem Einsatz der letzten 48 Stunden. */
    private static final String REACTIONS = """
            WITH reactions AS (
                SELECT m.user_id, min(v.alarmed_at) AS alarmed_at,
                       extract(epoch FROM min(v.alarmed_at) - m.created_at) AS seconds
                FROM missions m JOIN mission_vehicles v ON v.mission_id = m.id
                    JOIN vehicles f ON f.id = v.vehicle_id AND f.user_id = m.user_id
                WHERE m.created_at > now() - interval '48 hours' AND NOT m.major AND m.special IS NULL
                GROUP BY m.id)
            """;

    @Transactional(readOnly = true)
    public List<Suspicion> suspicions() {
        limitTime();
        List<Suspicion> result = new ArrayList<>();
        db.sql(REACTIONS + """
                        SELECT u.id, u.name, count(*) AS n, percentile_cont(0.5) WITHIN GROUP (ORDER BY r.seconds) AS median,
                               avg(r.seconds) AS mean, coalesce(stddev_samp(r.seconds), 0) AS spread
                        FROM reactions r JOIN users u ON u.id = r.user_id AND NOT u.social GROUP BY u.id HAVING count(*) >= :min
                        ORDER BY u.id""").param("min", MIN_MISSIONS).query(rs -> {
            double median = rs.getDouble("median");
            double mean = rs.getDouble("mean");
            if (median < FAST_SECONDS) {
                result.add(new Suspicion(Kind.FAST, rs.getLong("id"), rs.getString("name"),
                        "%d Einsätze, die Hälfte nach höchstens %.1f s alarmiert".formatted(rs.getInt("n"), median)));
            } else if (rs.getDouble("spread") < REGULAR_SPREAD * mean) {
                result.add(new Suspicion(Kind.REGULAR, rs.getLong("id"), rs.getString("name"),
                        "%d Einsätze, immer nach etwa %.1f s alarmiert".formatted(rs.getInt("n"), mean)));
            }
        });
        db.sql(REACTIONS + """
                        SELECT u.id, u.name, max(x.n) AS n
                        FROM (SELECT user_id, count(*) AS n FROM reactions GROUP BY user_id, date_trunc('minute', alarmed_at)) x
                            JOIN users u ON u.id = x.user_id AND NOT u.social GROUP BY u.id HAVING max(x.n) >= :min ORDER BY u.id""")
                .param("min", SERIES_PER_MINUTE).query(rs -> {
                    result.add(new Suspicion(Kind.SERIES, rs.getLong("id"), rs.getString("name"),
                            "%d Einsätze in einer Minute alarmiert".formatted(rs.getInt("n"))));
                });
        db.sql(REACTIONS + """
                        SELECT u.id, u.name, count(DISTINCT date_trunc('hour', r.alarmed_at)) AS n
                        FROM reactions r JOIN users u ON u.id = r.user_id AND NOT u.social GROUP BY u.id
                        HAVING count(DISTINCT date_trunc('hour', r.alarmed_at)) >= :min ORDER BY u.id""")
                .param("min", NONSTOP_HOURS).query(rs -> {
                    result.add(new Suspicion(Kind.NONSTOP, rs.getLong("id"), rs.getString("name"),
                            "In %d der letzten 48 Stunden alarmiert".formatted(rs.getInt("n"))));
                });
        db.sql("""
                        WITH used AS MATERIALIZED (
                            SELECT DISTINCT network_of(l.ip) AS network, l.user_id, m.alliance_id
                            FROM login_log l JOIN alliance_members m ON m.user_id = l.user_id
                            WHERE l.kind <> 'FAILED' AND l.created_at > now() - interval '30 days')
                        SELECT u.id, u.name, a.name AS alliance, string_agg(DISTINCT o.name, ', ') AS others,
                               (SELECT coalesce(sum(t.amount), 0) FROM alliance_transactions t WHERE t.user_id = u.id
                                   AND t.alliance_id = a.id AND t.amount > 0
                                   AND t.created_at > now() - interval '30 days') AS paid
                        FROM used m JOIN used n ON n.network = m.network AND n.alliance_id = m.alliance_id
                                AND n.user_id <> m.user_id
                            JOIN users u ON u.id = m.user_id JOIN users o ON o.id = n.user_id
                            JOIN alliances a ON a.id = m.alliance_id
                        GROUP BY u.id, a.id ORDER BY paid DESC, u.id LIMIT 100""").query(rs -> {
            result.add(new Suspicion(Kind.SHARED_IP, rs.getLong("id"), rs.getString("name"),
                    "Gleicher Anschluss wie %s im Verbund „%s“, dort in 30 Tagen %,d Credits eingezahlt"
                            .formatted(rs.getString("others"), rs.getString("alliance"), rs.getLong("paid"))));
        });
        db.sql("""
                        SELECT u.id, u.name, d.donated, i.income
                        FROM (SELECT user_id, sum(amount) AS donated FROM alliance_transactions
                              WHERE amount > 0 AND tax_day IS NULL AND user_id IS NOT NULL
                                  AND created_at > now() - interval '7 days' GROUP BY user_id) d
                            JOIN users u ON u.id = d.user_id
                            LEFT JOIN LATERAL (SELECT coalesce(sum(t.amount), 0) AS income FROM transactions t
                                WHERE t.user_id = u.id AND t.amount > 0 AND coalesce(t.ref_type, '') NOT IN ('refund', 'sale', 'trade', 'credit', 'refit', 'alliance')
                                    AND t.reason NOT LIKE 'Zuschuss des Verbunds: %'
                                    AND t.created_at > now() - interval '7 days') i ON true
                        WHERE d.donated >= :min AND d.donated >= 0.8 * i.income ORDER BY d.donated DESC LIMIT 50""")
                .param("min", DONATED).query(rs -> {
                    result.add(new Suspicion(Kind.DONATIONS, rs.getLong("id"), rs.getString("name"),
                            "In 7 Tagen %,d Credits gespendet bei %,d Credits Einnahmen"
                                    .formatted(rs.getLong("donated"), rs.getLong("income"))));
                });
        return result;
    }

    /** @param kind {@code null} = alle */
    public List<Login> logins(String query, LoginLog.Kind kind, long before) {
        return db.sql("""
                        SELECT l.*, u.name FROM login_log l LEFT JOIN users u ON u.id = l.user_id
                        WHERE l.id < :before AND (CAST(:kind AS text) IS NULL OR l.kind = :kind)
                            AND (:query = '' OR l.ip = :query OR strpos(lower(coalesce(u.name, '')), :query) > 0)
                        ORDER BY l.id DESC LIMIT 100""")
                .param("before", before).param("kind", kind == null ? null : kind.name(), java.sql.Types.VARCHAR)
                .param("query", query.trim().toLowerCase())
                .query((rs, i) -> new Login(rs.getLong("id"), LoginLog.Kind.valueOf(rs.getString("kind")),
                        Sql.nullableLong(rs, "user_id"), rs.getString("name"), rs.getString("ip"),
                        rs.getString("user_agent"), Sql.instant(rs, "created_at"))).list();
    }

    /** Eine Auswertung darf das Spiel nicht ausbremsen, wenn die Daten stark wachsen. */
    private void limitTime() {
        db.sql("SET LOCAL statement_timeout = 20000").update();
    }

    /** Anschlüsse mit mehreren Konten oder vielen Fehlversuchen in den letzten 30 Tagen. */
    @Transactional(readOnly = true)
    public List<Address> addresses() {
        record Raw(String ip, long failed, List<String> devices, Instant lastSeen) {
        }
        limitTime();
        return db.sql("""
                        SELECT network_of(ip) AS ip, count(*) FILTER (WHERE kind = 'FAILED') AS failed, max(created_at) AS last_seen,
                               (array_agg(DISTINCT user_agent))[1:5] AS devices
                        FROM login_log WHERE created_at > now() - interval '30 days' GROUP BY 1
                        HAVING count(DISTINCT user_id) FILTER (WHERE kind <> 'FAILED') > 1
                            OR count(*) FILTER (WHERE kind = 'FAILED') >= 10
                        ORDER BY last_seen DESC LIMIT 100""")
                .query((rs, i) -> new Raw(rs.getString("ip"), rs.getLong("failed"),
                        List.of((String[]) rs.getArray("devices").getArray()), Sql.instant(rs, "last_seen"))).list()
                .stream().map(r -> new Address(r.ip, db.sql("SELECT u.id, u.name, u.banned_until FROM users u "
                                + "WHERE u.id IN (SELECT user_id FROM login_log WHERE network_of(ip) = :ip AND kind <> 'FAILED' "
                                + "AND created_at > now() - interval '30 days') ORDER BY u.id LIMIT 20")
                        .param("ip", r.ip).query((rs, i) -> new Account(rs.getLong(1), rs.getString(2),
                                Sql.instant(rs, "banned_until"))).list(), r.failed, r.devices, r.lastSeen)).toList();
    }
}
