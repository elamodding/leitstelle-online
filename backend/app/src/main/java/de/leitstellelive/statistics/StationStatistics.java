package de.leitstellelive.statistics;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.MissionGenerator;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Was eine eigene Wache leistet. Die Vergütung eines Einsatzes verteilt sich nach Zahl der eingetroffenen Fahrzeuge
 * auf ihre Wachen. Testeinsätze zählen nicht mit.
 */
@Service
public class StationStatistics {

    /**
     * @param open      offene Einsätze, die bei dieser Wache entstanden sind
     * @param limit     so viele dürfen es zugleich sein
     * @param generated im Zeitraum bei dieser Wache entstanden
     * @param expired   davon verfallen
     * @param driven    Einsätze, bei denen Fahrzeuge dieser Wache eingetroffen sind
     * @param credits   Einnahmen aus Einsätzen und Transporten vor der Verbundsabgabe
     */
    public record Summary(long buildingId, long open, long limit, long generated, long expired, long driven,
                          long credits) {
    }

    public record Count(String name, long count) {
    }

    public record Kind(String keyword, String org) {
    }

    /**
     * @param generated entstandene Einsätze nach Stichwort, die häufigsten zuerst
     * @param driven    gefahrene Einsätze nach Stichwort
     * @param vehicles  gefahrene Einsätze je Fahrzeug, auch Fahrzeuge ohne Einsatz
     * @param possible  Einsätze, die hier zurzeit entstehen können
     */
    public record Detail(Summary summary, List<Count> generated, List<Count> driven, List<Count> vehicles,
                         List<Kind> possible) {
    }

    private static final int TOP = 30;
    /** Eingetroffene eigene Fahrzeuge. Wer vorher zurückgerufen wurde, zählt nicht. */
    private static final String ARRIVED = """
            arrived AS (
                SELECT mv.mission_id, mv.vehicle_id, mv.building_id
                FROM mission_vehicles mv JOIN vehicles v ON v.id = mv.vehicle_id
                WHERE v.user_id = :user AND (mv.state = 'ON_SITE' OR mv.released_at >= mv.arrive_at)
                """;
    private static final String RECENT = ARRIVED + "AND mv.alarmed_at >= :since) ";
    private static final String PAID = ARRIVED + "AND mv.mission_id IN (SELECT ref_id FROM income WHERE ref_type = 'mission')) ";
    /** Ein noch nicht geklärter Notruf darf sein wahres Stichwort nicht verraten. */
    private static final String KNOWN = " AND (m.state <> 'OPEN' OR coalesce(m.call_state, 'CONFIRMED') = 'CONFIRMED') "
            + "AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE') ";

    private final JdbcClient db;
    private final BuildingService buildings;
    private final MissionGenerator generator;

    StationStatistics(JdbcClient db, BuildingService buildings, MissionGenerator generator) {
        this.db = db;
        this.buildings = buildings;
        this.generator = generator;
    }

    /** Alle eigenen Wachen mit Stellplätzen. */
    public List<Summary> of(long userId, int days) {
        List<Building> own = generator.generating(userId);
        Map<Long, Long> limits = generator.limits(own);
        Map<Long, Long> open = generator.open(userId);
        Map<String, Object> params = params(userId, days);
        Map<Long, long[]> created = pairs(db.sql("""
                        SELECT building_id, count(*), count(*) FILTER (WHERE state = 'EXPIRED') FROM missions m
                        WHERE m.user_id = :user AND m.building_id IS NOT NULL AND m.created_at >= :since
                            AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE') GROUP BY building_id""").params(params));
        Map<Long, long[]> driven = pairs(db.sql("WITH " + RECENT + """
                         SELECT a.building_id, count(DISTINCT a.mission_id), 0 FROM arrived a
                            JOIN missions m ON m.id = a.mission_id
                        WHERE a.building_id IS NOT NULL AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')
                        GROUP BY a.building_id""").params(params));
        Map<Long, long[]> credits = pairs(db.sql("""
                        WITH income AS (
                            SELECT ref_type, ref_id, amount FROM transactions WHERE user_id = :user
                                AND created_at >= :since AND amount > 0 AND ref_type IN ('mission', 'person')), """ + PAID + """
                        , shares AS (
                            SELECT a.building_id, i.amount * count(*)
                                / sum(count(*)) OVER (PARTITION BY i.ref_id) AS amount
                            FROM income i JOIN arrived a ON a.mission_id = i.ref_id
                            WHERE i.ref_type = 'mission' GROUP BY i.ref_id, i.amount, a.building_id
                            UNION ALL
                            SELECT m.building_id, i.amount FROM income i JOIN missions m ON m.id = i.ref_id
                            WHERE i.ref_type = 'mission' AND NOT EXISTS (
                                SELECT 1 FROM arrived a WHERE a.mission_id = i.ref_id)
                            UNION ALL
                            SELECT p.carried_from, i.amount FROM income i JOIN mission_persons p ON p.id = i.ref_id
                            WHERE i.ref_type = 'person')
                        SELECT building_id, round(sum(amount))::bigint, 0 FROM shares
                        WHERE building_id IS NOT NULL GROUP BY building_id""").params(params));
        long[] none = {0, 0};
        return own.stream().map(b -> new Summary(b.id(), open.getOrDefault(b.id(), 0L), limits.get(b.id()),
                created.getOrDefault(b.id(), none)[0], created.getOrDefault(b.id(), none)[1],
                driven.getOrDefault(b.id(), none)[0], credits.getOrDefault(b.id(), none)[0])).toList();
    }

    public Detail of(long userId, long buildingId, int days) {
        Summary summary = of(userId, days).stream().filter(s -> s.buildingId() == buildingId).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diese Wache wurde nicht gefunden."));
        Building building = buildings.find(buildingId).orElseThrow();
        Map<String, Object> params = new HashMap<>(params(userId, days));
        params.put("building", buildingId);
        return new Detail(summary,
                counts("SELECT m.keyword, count(*) FROM missions m WHERE m.building_id = :building "
                        + "AND m.user_id = :user AND m.created_at >= :since" + KNOWN
                        + "GROUP BY m.keyword ORDER BY 2 DESC, 1 LIMIT " + TOP, params),
                counts("WITH " + RECENT + " SELECT m.keyword, count(DISTINCT m.id) FROM arrived a "
                        + "JOIN missions m ON m.id = a.mission_id WHERE a.building_id = :building"
                        + KNOWN
                        + "GROUP BY m.keyword ORDER BY 2 DESC, 1 LIMIT " + TOP, params),
                counts("WITH " + RECENT + """
                         SELECT v.callsign, count(m.id) FROM vehicles v
                            LEFT JOIN arrived a ON a.vehicle_id = v.id AND a.building_id = v.building_id
                            LEFT JOIN missions m ON m.id = a.mission_id AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')
                        WHERE v.building_id = :building AND v.user_id = :user
                        GROUP BY v.id, v.callsign ORDER BY 2 DESC, 1""", params),
                generator.possibleAt(userId, building).stream().map(t -> new Kind(t.keyword(), t.org())).distinct()
                        .sorted(Comparator.comparing(Kind::keyword)).toList());
    }

    /** Zwei Zahlen je Gebäude. */
    private static Map<Long, long[]> pairs(JdbcClient.StatementSpec query) {
        Map<Long, long[]> result = new HashMap<>();
        query.query((RowCallbackHandler) rs -> result.put(rs.getLong(1), new long[] {rs.getLong(2), rs.getLong(3)}));
        return result;
    }

    private List<Count> counts(String sql, Map<String, Object> params) {
        return db.sql(sql).params(params).query((rs, i) -> new Count(rs.getString(1), rs.getLong(2))).list();
    }

    private static Map<String, Object> params(long userId, int days) {
        Instant since = Sql.now().minus(Duration.ofDays(days));
        return Map.of("user", userId, "since", Sql.ts(since));
    }
}
