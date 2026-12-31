package de.leitstellelive.statistics;

import de.leitstellelive.core.Sql;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Was ein Spieler gefahren und verdient hat, im Zeitraum und insgesamt. Großlagen und Testeinsätze zählen nicht als eigene Einsätze. */
@Service
public class ActivityStatistics {

    /** @param credits Einnahmen aus Einsätzen und Transporten, vor den Ausgaben */
    public record Totals(long finished, long expired, long credits) {
    }

    /** @param missions an diesem Tag abgeschlossen, {@code credits} dabei und mit Transporten verdient */
    public record Day(LocalDate day, long missions, long credits) {
    }

    public record Count(String name, long count) {
    }

    /** @param source {@code mission}, {@code person} (Transporte), {@code reward} (Boni und Events), {@code build}, {@code staff} oder {@code other} */
    public record Money(String source, long income, long expense) {
    }

    /**
     * Seit der Registrierung.
     *
     * @param bestDay       Tag mit den meisten abgeschlossenen Einsätzen, {@code null} ohne Einsatz
     * @param longestStreak so viele Tage hintereinander gab es höchstens mindestens einen abgeschlossenen Einsatz
     */
    public record Career(Instant since, Totals totals, Day bestDay, int longestStreak, long buildings, long vehicles, long personnel) {
    }

    /**
     * @param before   dieselben Zahlen für den gleich langen Zeitraum davor
     * @param hours    Eingang der Einsätze nach Stunde des Tages, 24 Werte ab Mitternacht
     * @param orgs     abgeschlossene Einsätze je Organisation
     * @param keywords die häufigsten abgeschlossenen Einsätze
     * @param vehicles die meistgefahrenen eigenen Fahrzeuge
     */
    public record Activity(Totals now, Totals before, List<Day> perDay, List<Long> hours, List<Count> orgs, List<Count> keywords,
                           List<Count> vehicles, List<Money> money, Career career) {
    }

    private static final int TOP = 10;
    private static final String COUNTED = "m.user_id = :user AND NOT m.major AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE') ";
    private static final String DONE = COUNTED + "AND m.state = 'DONE' ";
    private static final String EARNED = "t.user_id = :user AND t.amount > 0 AND t.ref_type IN ('mission', 'person') ";

    private final JdbcClient db;

    ActivityStatistics(JdbcClient db) {
        this.db = db;
    }

    public Activity of(long userId, int days) {
        Instant now = Sql.now();
        Instant since = now.minus(Duration.ofDays(days));
        Map<String, Object> params = Map.of("user", userId, "since", Sql.ts(since), "until", Sql.ts(now));
        Map<String, Object> earlier = Map.of("user", userId, "since", Sql.ts(since.minus(Duration.ofDays(days))), "until", Sql.ts(since));
        return new Activity(totals(params), totals(earlier), perDay(params), hours(params),
                counts("SELECT m.org, count(*) FROM missions m WHERE " + DONE + "AND m.finished_at >= :since AND m.finished_at < :until "
                        + "GROUP BY m.org ORDER BY 2 DESC, 1", params),
                counts("SELECT m.keyword, count(*) FROM missions m WHERE " + DONE + "AND m.finished_at >= :since AND m.finished_at < :until "
                        + "GROUP BY m.keyword ORDER BY 2 DESC, 1 LIMIT " + TOP, params),
                counts("""
                        SELECT v.callsign || ' (' || t.short_name || ')', count(DISTINCT mv.mission_id)
                        FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN mission_vehicles mv ON mv.vehicle_id = v.id
                        WHERE v.user_id = :user AND mv.alarmed_at >= :since AND mv.alarmed_at < :until
                            AND (mv.state = 'ON_SITE' OR mv.released_at >= mv.arrive_at)
                        GROUP BY v.id, v.callsign, t.short_name ORDER BY 2 DESC, 1 LIMIT\s""" + TOP, params),
                money(params), career(userId));
    }

    private Totals totals(Map<String, Object> params) {
        return db.sql("SELECT count(*) FILTER (WHERE m.state = 'DONE'), count(*) FILTER (WHERE m.state = 'EXPIRED'), "
                        + "(SELECT coalesce(sum(t.amount), 0) FROM transactions t WHERE " + EARNED + "AND t.created_at >= :since AND t.created_at < :until) "
                        + "FROM missions m WHERE " + COUNTED + "AND m.finished_at >= :since AND m.finished_at < :until")
                .params(params).query((rs, i) -> new Totals(rs.getLong(1), rs.getLong(2), rs.getLong(3))).single();
    }

    /** Tage nach deutscher Zeit, auch die ohne Einsätze. */
    private List<Day> perDay(Map<String, Object> params) {
        return db.sql("WITH done AS (SELECT (m.finished_at AT TIME ZONE 'Europe/Berlin')::date AS day, count(*) AS n FROM missions m WHERE " + DONE
                        + "AND m.finished_at >= :since AND m.finished_at < :until GROUP BY 1), "
                        + "earned AS (SELECT (t.created_at AT TIME ZONE 'Europe/Berlin')::date AS day, sum(t.amount) AS n FROM transactions t WHERE " + EARNED
                        + "AND t.created_at >= :since AND t.created_at < :until GROUP BY 1) " + """
                        SELECT d::date, coalesce(done.n, 0), coalesce(earned.n, 0)
                        FROM generate_series((:since AT TIME ZONE 'Europe/Berlin')::date, (:until AT TIME ZONE 'Europe/Berlin')::date,
                                 interval '1 day') d
                            LEFT JOIN done ON done.day = d::date LEFT JOIN earned ON earned.day = d::date ORDER BY d""")
                .params(params).query((rs, i) -> new Day(rs.getObject(1, LocalDate.class), rs.getLong(2), rs.getLong(3))).list();
    }

    private List<Long> hours(Map<String, Object> params) {
        return db.sql("SELECT count(m.id) FROM generate_series(0, 23) h LEFT JOIN missions m ON " + COUNTED
                        + "AND m.created_at >= :since AND m.created_at < :until "
                        + "AND extract(hour FROM m.created_at AT TIME ZONE 'Europe/Berlin') = h GROUP BY h ORDER BY h")
                .params(params).query(Long.class).list();
    }

    private List<Money> money(Map<String, Object> params) {
        return db.sql("""
                        SELECT CASE WHEN ref_type = 'person' AND amount < 0 THEN 'staff' WHEN ref_type IN ('mission', 'person') THEN ref_type
                                    WHEN ref_type IN ('daily', 'special', 'event', 'creator', 'discord', 'email', 'crewcall', 'rank', 'quest', 'medal', 'promotion') THEN 'reward'
                                    WHEN ref_type IN ('salary', 'course', 'dispatcher', 'doctor', 'campaign') THEN 'staff'
                                    WHEN ref_type IN ('building', 'vehicle', 'equipment', 'vehicle-order', 'relocation', 'refund', 'demolition', 'sale', 'trade', 'refit') THEN 'build'
                                    ELSE 'other' END AS source,
                               coalesce(sum(amount) FILTER (WHERE amount > 0), 0), coalesce(-sum(amount) FILTER (WHERE amount < 0), 0)
                        FROM transactions WHERE user_id = :user AND created_at >= :since AND created_at < :until
                        GROUP BY 1 ORDER BY 2 DESC, 3 DESC""")
                .params(params).query((rs, i) -> new Money(rs.getString(1), rs.getLong(2), rs.getLong(3))).list();
    }

    private Career career(long userId) {
        Map<String, Object> all = Map.of("user", userId, "since", Sql.ts(Instant.EPOCH), "until", Sql.ts(Sql.now().plusSeconds(1)));
        String byDay = "WITH live AS (SELECT (m.finished_at AT TIME ZONE 'Europe/Berlin')::date AS day, count(*) AS n FROM missions m WHERE " + DONE
                + "GROUP BY 1), days AS (SELECT day, sum(n) AS n FROM (SELECT day, n FROM live UNION ALL SELECT day, done FROM archived_days WHERE user_id = :user) b GROUP BY day) ";
        Day best = db.sql(byDay + "SELECT day, n, (SELECT coalesce(sum(t.amount), 0) FROM transactions t WHERE " + EARNED
                        + "AND t.created_at >= day::timestamp AT TIME ZONE 'Europe/Berlin' AND t.created_at < (day + 1)::timestamp AT TIME ZONE 'Europe/Berlin') "
                        + "+ coalesce((SELECT a.credits FROM archived_income a WHERE a.user_id = :user AND a.day = days.day), 0) "
                        + "FROM days ORDER BY n DESC, day DESC LIMIT 1")
                .param("user", userId).query((rs, i) -> new Day(rs.getObject(1, LocalDate.class), rs.getLong(2), rs.getLong(3))).optional().orElse(null);
        // Aufeinanderfolgende Tage haben denselben Abstand zu ihrer laufenden Nummer.
        int streak = db.sql(byDay + "SELECT coalesce(max(n), 0) FROM (SELECT count(*) AS n FROM (SELECT day - (row_number() OVER (ORDER BY day))::int AS run "
                + "FROM days) x GROUP BY run) y").param("user", userId).query(Integer.class).single();
        Totals kept = totals(all);
        // Von gelöschten Einsätzen und Buchungen stehen nur noch die Summen da, siehe Archive.
        Totals totals = db.sql("SELECT (SELECT coalesce(sum(done), 0) FROM archived_days WHERE user_id = :user), coalesce((SELECT expired FROM archived_players WHERE user_id = :user), 0), "
                        + "(SELECT coalesce(sum(credits), 0) FROM archived_income WHERE user_id = :user)").param("user", userId)
                .query((rs, i) -> new Totals(kept.finished() + rs.getLong(1), kept.expired() + rs.getLong(2), kept.credits() + rs.getLong(3))).single();
        return db.sql("""
                        SELECT u.created_at, (SELECT count(*) FROM buildings WHERE user_id = u.id), (SELECT count(*) FROM vehicles WHERE user_id = u.id),
                               (SELECT count(*) FROM personnel WHERE user_id = u.id) FROM users u WHERE u.id = :user""")
                .param("user", userId).query((rs, i) -> new Career(Sql.instant(rs, "created_at"), totals, best, streak, rs.getLong(2), rs.getLong(3),
                        rs.getLong(4))).single();
    }

    private List<Count> counts(String sql, Map<String, Object> params) {
        return db.sql(sql).params(params).query((rs, i) -> new Count(rs.getString(1), rs.getLong(2))).list();
    }
}
