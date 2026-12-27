package de.leitstellelive.realtime;

import de.leitstellelive.core.GameEvents.MissionCreated;
import de.leitstellelive.core.GameEvents.MissionDeleted;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.MissionShared;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.Route;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Lage aller Spieler für den Live-Leitstand. Nachrichten entstehen nur, solange dort jemand zusieht. Routen sind
 * ausgedünnt, denn auf der Übersichtskarte zählt nur die ungefähre Lage.
 */
@Component
@ConditionalOnWebApplication
public class AdminLive {

    /**
     * @param special {@code HIDDEN} bei getarnten Einsätzen, Spieler sehen ihnen das Team nicht an
     * @param working die Abarbeitung läuft
     * @param done    sie ist fertig, es warten noch Personen
     */
    public record LiveMission(long id, long version, long userId, String owner, Long allianceId, String allianceTag,
                              boolean major, boolean global, String special, String org, String keyword, String address, double lat,
                              double lon, long credits, boolean working, boolean done, int enroute, int onSite,
                              Instant createdAt) {
    }

    /** Fahrzeug unterwegs oder am Einsatzort. Auf der Wache verschwindet es von der Karte, im Bereitstellungsraum nicht. */
    public record LiveVehicle(long id, long version, long userId, String owner, Long allianceId, String callsign,
                              long typeId, int status, Long missionId, Route route, Instant departAt,
                              Instant arriveAt, double lat, double lon, boolean schoolTrip, Long stagingId) {
    }

    public record Situation(Instant serverTime, List<LiveMission> missions, List<LiveVehicle> vehicles) {
    }

    private static final int ROUTE_POINTS = 200;
    /** Ohne die Kopien der Social-Media-Accounts. */
    private static final String MISSIONS = """
            SELECT m.id, m.version, m.user_id, u.name AS owner, m.alliance_id, a.tag, m.major, m.global,
                   CASE WHEN m.disguised THEN 'HIDDEN' ELSE m.special END AS special, m.org,
                   m.keyword, m.address, ST_Y(m.geom::geometry) AS lat, ST_X(m.geom::geometry) AS lon, m.credits,
                   m.work_ends_at IS NOT NULL AS working,
                   m.work_ends_at IS NULL AND m.work_remaining_ms = 0 AS done, m.created_at,
                   (SELECT count(*) FROM vehicles v WHERE v.current_mission_id = m.id AND v.status = 3) AS enroute,
                   (SELECT count(*) FROM vehicles v WHERE v.current_mission_id = m.id AND v.status IN (4, 5)) AS on_site
            FROM missions m JOIN users u ON u.id = m.user_id AND u.session_owner_id IS NULL LEFT JOIN alliances a ON a.id = m.alliance_id
            WHERE m.state = 'OPEN'
            """;
    private static final String VEHICLES = """
            SELECT v.id, v.version, v.user_id, u.name AS owner, am.alliance_id, v.callsign, v.type_id, v.status,
                   v.current_mission_id, v.school_trip, v.staging_id, v.route_json, v.depart_at, v.arrive_at, ST_Y(v.geom::geometry) AS lat,
                   ST_X(v.geom::geometry) AS lon
            FROM vehicles v JOIN users u ON u.id = v.user_id AND u.session_owner_id IS NULL LEFT JOIN alliance_members am ON am.user_id = v.user_id
            """;

    private final JdbcClient db;
    private final Json json;
    private final SimpMessagingTemplate messaging;
    private final SimpUserRegistry registry;

    AdminLive(JdbcClient db, Json json, SimpMessagingTemplate messaging, SimpUserRegistry registry) {
        this.db = db;
        this.json = json;
        this.messaging = messaging;
        this.registry = registry;
    }

    public Situation situation() {
        return new Situation(Sql.now(), db.sql(MISSIONS + "ORDER BY m.id").query(this::mission).list(),
                db.sql(VEHICLES + "WHERE v.status IN (1, 3, 4, 5, 7, 8) OR v.school_trip OR v.staging_id IS NOT NULL ORDER BY v.id").query(this::vehicle).list());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionCreated e) {
        sendMission(e.missionId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionUpdated e) {
        sendMission(e.missionId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionShared e) {
        sendMission(e.missionId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionFinished e) {
        removed(e.missionId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionDeleted e) {
        removed(e.missionId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(VehicleChanged e) {
        if (isWatched()) {
            db.sql(VEHICLES + "WHERE v.id = :id").param("id", e.vehicleId()).query(this::vehicle).optional()
                    .ifPresent(v -> send("vehicle", v));
        }
    }

    private void sendMission(long id) {
        if (isWatched()) {
            db.sql(MISSIONS + "AND m.id = :id").param("id", id).query(this::mission).optional()
                    .ifPresent(m -> send("mission", m));
        }
    }

    private void removed(long id) {
        if (isWatched()) {
            send("mission.removed", Map.of("id", id));
        }
    }

    private boolean isWatched() {
        return !registry.findSubscriptions(s -> WebSocketConfig.ADMIN_TOPIC.equals(s.getDestination())).isEmpty();
    }

    private void send(String type, Object data) {
        messaging.convertAndSend(WebSocketConfig.ADMIN_TOPIC, new LiveUpdates.Envelope(type, Sql.now(), data));
    }

    private LiveMission mission(ResultSet rs, int row) throws SQLException {
        return new LiveMission(rs.getLong("id"), rs.getLong("version"), rs.getLong("user_id"), rs.getString("owner"),
                Sql.nullableLong(rs, "alliance_id"), rs.getString("tag"), rs.getBoolean("major"),
                rs.getBoolean("global"), rs.getString("special"), rs.getString("org"), rs.getString("keyword"), rs.getString("address"),
                rs.getDouble("lat"), rs.getDouble("lon"), rs.getLong("credits"), rs.getBoolean("working"), rs.getBoolean("done"),
                rs.getInt("enroute"), rs.getInt("on_site"), Sql.instant(rs, "created_at"));
    }

    private LiveVehicle vehicle(ResultSet rs, int row) throws SQLException {
        Route route = json.read(rs.getString("route_json"), Route.class);
        return new LiveVehicle(rs.getLong("id"), rs.getLong("version"), rs.getLong("user_id"), rs.getString("owner"),
                Sql.nullableLong(rs, "alliance_id"), rs.getString("callsign"), rs.getLong("type_id"),
                rs.getInt("status"), Sql.nullableLong(rs, "current_mission_id"),
                route == null ? null : route.simplified(ROUTE_POINTS), Sql.instant(rs, "depart_at"),
                Sql.instant(rs, "arrive_at"), rs.getDouble("lat"), rs.getDouble("lon"), rs.getBoolean("school_trip"), Sql.nullableLong(rs, "staging_id"));
    }
}
