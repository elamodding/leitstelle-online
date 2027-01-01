package de.leitstellelive.missions;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.MissionRepository.Report;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Einsatzberichte: was bei beendeten Einsätzen wann geschah. Sichtbar für den Besitzer und alle, deren Fahrzeuge dabei waren. */
@RestController
@RequestMapping("/api/v1/mission-records")
class MissionRecords {

    /**
     * @param success        abgeschlossen, sonst abgebrochen oder verfallen
     * @param firstArrivalAt Ankunft des ersten Fahrzeugs, {@code null} wenn niemand kam
     * @param credits        was der Spieler dafür bekommen hat, samt Transporten
     */
    record Entry(long id, String org, String keyword, String address, boolean success, Instant createdAt, Instant firstArrivalAt, Instant finishedAt, long credits) {
    }

    /**
     * @param owner      Besitzer, wenn es ein anderer Spieler ist
     * @param departedAt ausgerückt, {@code null} ohne Ankunft und bei Einsätzen aus älteren Versionen
     * @param arrivedAt  {@code null}, wenn es nicht angekommen ist
     * @param releasedAt wieder frei oder mit einem Patienten abgefahren
     */
    record Unit(long vehicleId, String callsign, long typeId, String owner, Instant alarmedAt, Instant departedAt, Instant arrivedAt, Instant releasedAt, boolean transported) {
    }

    /**
     * @param measured     zählt für die Hilfsfrist. Großlagen nicht
     * @param limitMinutes Hilfsfrist
     * @param startedAt    Beginn der Arbeit mit allen nötigen Kräften
     * @param reports      Meldungen, älteste zuerst
     */
    record Detail(Entry mission, boolean measured, long limitMinutes, Instant startedAt, int patients, int prisoners, List<Unit> units, List<Report> reports) {
    }

    private static final int PAGE = 30;
    private static final String ENTRY = """
            SELECT m.id, m.org, m.keyword, m.address, m.state = 'DONE', m.created_at, m.first_arrival_at, m.finished_at, m.major, m.started_at,
                (SELECT coalesce(sum(t.amount), 0) FROM transactions t WHERE t.user_id = :user AND t.created_at BETWEEN m.created_at AND m.finished_at + interval '1 day' AND t.amount > 0
                    AND (t.ref_type = 'mission' AND t.ref_id = m.id OR t.ref_type = 'person' AND t.ref_id IN (SELECT p.id FROM mission_persons p WHERE p.mission_id = m.id)))
            FROM missions m
            """;
    private static final String MINE = "(m.user_id = :user OR EXISTS (SELECT 1 FROM mission_vehicles v WHERE v.mission_id = m.id AND v.user_id = :user))";

    private final JdbcClient db;
    private final MissionRepository missions;
    private final GameSettings settings;
    private final RateLimiter limiter;

    MissionRecords(JdbcClient db, MissionRepository missions, GameSettings settings, RateLimiter limiter) {
        this.db = db;
        this.missions = missions;
        this.settings = settings;
        this.limiter = limiter;
    }

    /** Die letzten beendeten Einsätze, neueste zuerst. Mit {@code before} geht es beim ältesten der vorigen Seite weiter. */
    @GetMapping
    List<Entry> list(@AuthenticationPrincipal SessionUser user, @RequestParam(required = false) Instant before) {
        limiter.check("records:" + user.id(), 60, Duration.ofMinutes(1));
        return db.sql("""
                        WITH ended AS (
                            (SELECT m.id, m.finished_at FROM missions m WHERE m.user_id = :user AND m.state <> 'OPEN' AND m.finished_at < :before
                             ORDER BY m.finished_at DESC LIMIT :limit)
                            UNION
                            (SELECT m.id, m.finished_at FROM missions m WHERE m.id IN (SELECT v.mission_id FROM mission_vehicles v WHERE v.user_id = :user AND v.alarmed_at > (
                                SELECT max(l.alarmed_at) - interval '60 days' FROM mission_vehicles l WHERE l.user_id = :user AND l.alarmed_at < :before))
                             AND m.state <> 'OPEN' AND m.finished_at < :before ORDER BY m.finished_at DESC LIMIT :limit)
                            ORDER BY finished_at DESC LIMIT :limit)
                        """ + ENTRY + "WHERE m.id IN (SELECT id FROM ended) ORDER BY m.finished_at DESC, m.id DESC")
                .param("user", user.id()).param("before", Sql.ts(before == null ? Sql.now().plusSeconds(60) : before)).param("limit", PAGE)
                .query((rs, i) -> entry(rs)).list();
    }

    @GetMapping("/{id}")
    Detail one(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        limiter.check("record:" + user.id(), 120, Duration.ofMinutes(1));
        List<Unit> units = units(user.id(), id);
        List<Report> reports = new ArrayList<>(missions.reports(id));
        Collections.reverse(reports);
        return db.sql(ENTRY + "WHERE m.id = :id AND m.state <> 'OPEN' AND " + MINE).param("user", user.id()).param("id", id)
                .query((rs, i) -> new Detail(entry(rs), !rs.getBoolean("major"), settings.getLong("stats.responseMinutes"), Sql.instant(rs, "started_at"),
                        persons(id, "PATIENT"), persons(id, "PRISONER"), units, reports)).optional()
                .orElseThrow(() -> ApiException.notFound("Zu diesem Einsatz gibt es keinen Bericht. Er läuft noch, oder du warst nicht dabei."));
    }

    private int persons(long mission, String kind) {
        return db.sql("SELECT count(*) FROM mission_persons WHERE mission_id = :id AND kind = :kind").param("id", mission).param("kind", kind).query(Integer.class).single();
    }

    private static Entry entry(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Entry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), Sql.instant(rs, "created_at"),
                Sql.instant(rs, "first_arrival_at"), Sql.instant(rs, "finished_at"), rs.getLong(11));
    }

    /** Ältere Einsätze kennen nur die geplante Ankunft. War das Fahrzeug danach noch zugeteilt, ist es auch angekommen. */
    private List<Unit> units(long user, long mission) {
        return db.sql("""
                        SELECT v.id, v.callsign, v.type_id, CASE WHEN mv.user_id <> :user THEN u.name END AS owner, mv.alarmed_at, mv.departed_at,
                            coalesce(mv.on_site_at, CASE WHEN mv.arrive_at <= mv.released_at THEN mv.arrive_at END) AS arrived_at, mv.released_at, mv.transported
                        FROM mission_vehicles mv JOIN vehicles v ON v.id = mv.vehicle_id LEFT JOIN users u ON u.id = mv.user_id
                        WHERE mv.mission_id = :mission ORDER BY mv.alarmed_at, arrived_at, v.id""")
                .param("user", user).param("mission", mission)
                .query((rs, i) -> new Unit(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getString(4), Sql.instant(rs, "alarmed_at"), Sql.instant(rs, "departed_at"),
                        Sql.instant(rs, "arrived_at"), Sql.instant(rs, "released_at"), rs.getBoolean("transported"))).list();
    }
}
