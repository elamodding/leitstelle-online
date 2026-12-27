package de.leitstellelive.statistics;

import de.leitstellelive.users.Role;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Auswertungen für den Spieler. Die Hilfsfrist läuft in Echtzeit vom Eingang des Einsatzes bis zur Ankunft des ersten
 * Fahrzeugs. Großlagen und Testeinsätze zählen nicht mit.
 */
@Service
public class StatisticsService {

    /**
     * @param missed   nie rechtzeitig erreicht: noch immer ohne Fahrzeug oder ohne Fahrzeug beendet
     * @param median   Hälfte der erreichten Einsätze war so schnell, in Sekunden, {@code null} ohne Daten
     * @param p95      95 % der erreichten Einsätze waren so schnell
     */
    public record ResponseTime(int limitMinutes, long inTime, long late, long missed, Integer median, Integer p95) {
    }

    /** @param late zu spät oder gar nicht erreicht */
    public record Day(LocalDate day, long inTime, long late) {
    }

    public record Calls(long classified, long correct) {
    }

    /** @param share Anteil der Zeit, in der die Fahrzeuge an einen Einsatz gebunden waren, 0 bis 1 */
    public record Utilization(String org, int vehicles, double share) {
    }

    /**
     * @param points Punkte für den Rang als Spieler
     * @param staff  Rang im Team, {@code null} bei Spielern oder wenn ihn niemand sehen soll
     */
    public record Rank(int rank, long userId, String name, long missions, long points, Role staff) {
    }

    /**
     * @param days     Zeitraum bis jetzt
     * @param finished im Zeitraum erfolgreich beendete eigene Einsätze, wie in der Rangliste
     * @param credits  Einnahmen aus Einsätzen und Transporten
     * @param own      eigener Platz, {@code null} ohne beendeten Einsatz
     */
    public record Statistics(int days, long finished, long expired, long credits, ResponseTime response,
                             List<Day> perDay, Calls calls, List<Utilization> utilization, List<Rank> ranking,
                             Rank own) {
    }

    private record Ranking(Instant at, List<Rank> all) {
    }

    private static final int TOP = 20;
    private static final Duration RANKING_AGE = Duration.ofMinutes(1);
    private static final String OWN = "m.user_id = :user AND m.created_at >= :since AND NOT m.major "
            + "AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')";
    /** Erreicht, oder die Frist ist ohne Fahrzeug verstrichen. Alles andere ist noch offen und zählt nicht. */
    private static final String MEASURED = """
            WITH measured AS (
                SELECT m.created_at, m.first_arrival_at - m.created_at AS duration FROM missions m
                WHERE %s AND (m.first_arrival_at IS NOT NULL
                    OR coalesce(m.finished_at, :now) - m.created_at > make_interval(mins => :limit)))
            """.formatted(OWN);

    private final JdbcClient db;
    private final GameSettings settings;
    private final TransactionTemplate tx;
    private final Map<Integer, Ranking> rankings = new ConcurrentHashMap<>();

    StatisticsService(JdbcClient db, GameSettings settings, PlatformTransactionManager transactions) {
        this.db = db;
        this.settings = settings;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setReadOnly(true);
        this.tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    public Statistics of(long userId, int days) {
        Instant now = Sql.now();
        // Vor der Transaktion, damit Wartende keine Datenbankverbindung belegen.
        List<Rank> ranking = ranking(days, now);
        return tx.execute(status -> own(userId, days, now, ranking));
    }

    private Statistics own(long userId, int days, Instant now, List<Rank> ranking) {
        Map<String, Object> params = Map.of("user", userId, "since", Sql.ts(now.minus(Duration.ofDays(days))),
                "now", Sql.ts(now), "limit", (int) settings.getLong("stats.responseMinutes"));
        long[] counts = db.sql("SELECT count(*) FILTER (WHERE m.state = 'DONE'), "
                        + "count(*) FILTER (WHERE m.state = 'EXPIRED') FROM missions m "
                        + "WHERE m.user_id = :user AND m.finished_at >= :since AND NOT m.major "
                        + "AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')")
                .params(params).query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}).single();
        long credits = db.sql("SELECT coalesce(sum(amount), 0) FROM transactions WHERE user_id = :user "
                        + "AND created_at >= :since AND amount > 0 AND ref_type IN ('mission', 'person')")
                .params(params).query(Long.class).single();
        return new Statistics(days, counts[0], counts[1], credits, response(params), perDay(params), calls(params),
                utilization(params), ranking.stream().limit(TOP).toList(),
                ranking.stream().filter(r -> r.userId == userId).findFirst().orElse(null));
    }

    private ResponseTime response(Map<String, Object> params) {
        return db.sql(MEASURED + """
                        SELECT count(*) FILTER (WHERE duration <= make_interval(mins => :limit)) AS in_time,
                               count(*) FILTER (WHERE duration > make_interval(mins => :limit)) AS late,
                               count(*) FILTER (WHERE duration IS NULL) AS missed,
                               round(extract(epoch FROM percentile_cont(0.5) WITHIN GROUP (ORDER BY duration)))::int,
                               round(extract(epoch FROM percentile_cont(0.95) WITHIN GROUP (ORDER BY duration)))::int
                        FROM measured""")
                .params(params).query((rs, i) -> new ResponseTime((int) params.get("limit"), rs.getLong(1),
                        rs.getLong(2), rs.getLong(3), rs.getObject(4, Integer.class), rs.getObject(5, Integer.class)))
                .single();
    }

    /** Tage nach deutscher Zeit, auch die ohne Einsätze. */
    private List<Day> perDay(Map<String, Object> params) {
        return db.sql(MEASURED + """
                        SELECT d::date, count(x.created_at) FILTER (WHERE duration <= make_interval(mins => :limit)),
                               count(x.created_at) FILTER (WHERE duration > make_interval(mins => :limit)
                                   OR duration IS NULL)
                        FROM generate_series((:since AT TIME ZONE 'Europe/Berlin')::date,
                                 (:now AT TIME ZONE 'Europe/Berlin')::date, interval '1 day') d
                            LEFT JOIN measured x ON (x.created_at AT TIME ZONE 'Europe/Berlin')::date = d::date
                        GROUP BY d ORDER BY d""")
                .params(params).query((rs, i) -> new Day(rs.getObject(1, LocalDate.class), rs.getLong(2),
                        rs.getLong(3))).list();
    }

    private Calls calls(Map<String, Object> params) {
        return db.sql("SELECT count(m.call_correct), count(*) FILTER (WHERE m.call_correct) FROM missions m WHERE "
                        + OWN).params(params).query((rs, i) -> new Calls(rs.getLong(1), rs.getLong(2))).single();
    }

    /**
     * Gezählt wird vom Alarm bis zum Verlassen der Einsatzstelle, bei jedem Fahrzeug ab seinem Kauf. Vor Version 0.8.0
     * wurde das Ende nicht gespeichert, solche Zuordnungen bleiben außen vor.
     */
    private List<Utilization> utilization(Map<String, Object> params) {
        return db.sql("""
                        SELECT t.org, count(*) AS vehicles, coalesce(sum(b.seconds), 0)
                                   / greatest(1, sum(extract(epoch FROM :now - greatest(v.bought_at, :since)))) AS share
                        FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id
                            LEFT JOIN LATERAL (
                                SELECT sum(extract(epoch FROM coalesce(mv.released_at, :now)
                                    - greatest(mv.alarmed_at, :since))) AS seconds
                                FROM mission_vehicles mv WHERE mv.vehicle_id = v.id
                                    AND coalesce(mv.released_at, :now) > :since
                                    AND (mv.released_at IS NOT NULL OR mv.state <> 'RELEASED')) b ON true
                        WHERE v.user_id = :user GROUP BY t.org ORDER BY t.org""")
                .params(params).query((rs, i) -> new Utilization(rs.getString(1), rs.getInt(2),
                        Math.min(1, rs.getDouble(3)))).list();
    }

    /** Beendete eigene Einsätze aller Spieler. Bei Gleichstand teilen sie sich den Platz. */
    /** Rangliste der letzten {@code days} Tage, die Besten zuerst. */
    public List<Rank> top(int days) {
        return ranking(days, Sql.now());
    }

    private List<Rank> ranking(int days, Instant now) {
        return rankings.compute(days, (d, old) -> old != null && old.at.isAfter(now.minus(RANKING_AGE)) ? old
                : new Ranking(now, db.sql("""
                                SELECT rank() OVER (ORDER BY count(*) DESC), m.user_id, u.name, count(*), u.rank_points, u.role
                                FROM missions m JOIN users u ON u.id = m.user_id
                                WHERE m.state = 'DONE' AND m.finished_at >= :since AND NOT m.major AND NOT u.social
                                    AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')
                                GROUP BY m.user_id, u.name, u.rank_points, u.role ORDER BY 1, lower(u.name)""")
                        .param("since", Sql.ts(now.minus(Duration.ofDays(days))))
                        .query((rs, i) -> new Rank(rs.getInt(1), rs.getLong(2), rs.getString(3), rs.getLong(4),
                                rs.getLong(5), Role.visible(rs.getString(6), settings.getBoolean("feature.staffTags"))))
                        .list())).all;
    }
}
