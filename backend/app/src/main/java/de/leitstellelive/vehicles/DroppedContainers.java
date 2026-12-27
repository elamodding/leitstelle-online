package de.leitstellelive.vehicles;

import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Abrollbehälter, die an einer Einsatzstelle abgesetzt sind und dort bleiben, bis ein Fahrzeug sie abholt. */
@Repository
public class DroppedContainers {

    /**
     * @param id         Nummer der Ausrüstung
     * @param buildingId Wache, zu der er gehört
     * @param missionId  Einsatz, an dem er steht, {@code null} sobald dieser beendet ist
     * @param modules    Typen der Rollcontainer, die auf ihm stehen
     * @param usable     Typen, die auch ohne das Fahrzeug weiter eingesetzt werden: der Behälter und seine Rollcontainer
     * @param fetchedBy  Fahrzeug, das ihn gerade abholt, sonst {@code null}
     */
    public record Dropped(long id, long userId, long typeId, long buildingId, Long missionId, double lat, double lon, String address,
                          List<Long> modules, List<Long> usable, Instant droppedAt, Long fetchedBy) {

        public LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    /** Nach der Rückkehr verlädt das Fahrzeug diesen Behälter und fährt wieder zum Einsatz. */
    public record Errand(long equipmentId, long missionId) {
    }

    private static final String SELECT = """
            SELECT d.equipment_id, e.user_id, e.type_id, e.building_id, m.id AS mission, ST_Y(d.geom::geometry) AS lat,
                   ST_X(d.geom::geometry) AS lon, d.address, d.usable_types, d.dropped_at, d.fetched_by,
                   ARRAY(SELECT x.type_id FROM equipment x WHERE x.container_id = d.equipment_id ORDER BY x.id) AS modules
            FROM dropped_containers d JOIN equipment e ON e.id = d.equipment_id
                LEFT JOIN missions m ON m.id = d.mission_id AND m.state = 'OPEN'
            """;

    private final JdbcClient db;

    DroppedContainers(JdbcClient db) {
        this.db = db;
    }

    public Optional<Dropped> find(long id) {
        return db.sql(SELECT + "WHERE d.equipment_id = :id").param("id", id).query(this::map).optional();
    }

    public List<Dropped> ofUser(long userId) {
        return db.sql(SELECT + "WHERE e.user_id = :user ORDER BY d.equipment_id").param("user", userId).query(this::map).list();
    }

    /** Behälter an einem offenen Einsatz, deren Besitzer dort noch mithelfen darf. */
    public List<Dropped> ofMission(long missionId) {
        return db.sql(SELECT + """
                        WHERE m.id = :mission AND (m.global OR m.user_id = e.user_id AND NOT m.major OR EXISTS (
                            SELECT 1 FROM alliance_members a WHERE a.user_id = e.user_id AND a.alliance_id = m.alliance_id))
                        ORDER BY d.equipment_id""").param("mission", missionId).query(this::map).list();
    }

    public Optional<Dropped> fetchedBy(long vehicleId) {
        return db.sql(SELECT + "WHERE d.fetched_by = :vehicle").param("vehicle", vehicleId).query(this::map).optional();
    }

    void insert(long id, long missionId, LatLon position, String address, List<Long> usable) {
        db.sql("INSERT INTO dropped_containers (equipment_id, mission_id, geom, address, usable_types, dropped_at) VALUES (:id, :mission, "
                        + "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :address, CAST(:usable AS bigint[]), :now)")
                .param("id", id).param("mission", missionId).param("lat", position.lat()).param("lon", position.lon())
                .param("address", address).param("usable", usable.toArray(Long[]::new)).param("now", Sql.ts(Sql.now())).update();
    }

    /** Gleich nach der Änderung des Fahrzeugs aufrufen, jede weitere hebt den Auftrag wieder auf. */
    public void setFetcher(long id, long vehicleId) {
        db.sql("UPDATE dropped_containers SET fetched_by = :vehicle WHERE equipment_id = :id").param("vehicle", vehicleId).param("id", id).update();
    }

    void delete(long id) {
        db.sql("DELETE FROM dropped_containers WHERE equipment_id = :id").param("id", id).update();
    }

    public void setErrand(long vehicleId, long equipmentId, long missionId) {
        db.sql("INSERT INTO container_errands (vehicle_id, equipment_id, mission_id) VALUES (:vehicle, :item, :mission) "
                        + "ON CONFLICT (vehicle_id) DO UPDATE SET equipment_id = excluded.equipment_id, mission_id = excluded.mission_id")
                .param("vehicle", vehicleId).param("item", equipmentId).param("mission", missionId).update();
    }

    /** Liest den Auftrag und streicht ihn, er gilt nur für diese eine Rückkehr. */
    public Optional<Errand> takeErrand(long vehicleId) {
        return db.sql("DELETE FROM container_errands WHERE vehicle_id = :vehicle RETURNING equipment_id, mission_id")
                .param("vehicle", vehicleId).query((rs, i) -> new Errand(rs.getLong(1), rs.getLong(2))).optional();
    }

    /** Freie Fahrzeuge eines Spielers, die gerade für Abrollbehälter unterwegs sind. */
    public Set<Long> busyVehicles(long userId) {
        return new HashSet<>(db.sql("SELECT d.fetched_by FROM dropped_containers d JOIN equipment e ON e.id = d.equipment_id "
                        + "WHERE e.user_id = :user AND d.fetched_by IS NOT NULL UNION SELECT c.vehicle_id FROM container_errands c "
                        + "JOIN vehicles v ON v.id = c.vehicle_id WHERE v.user_id = :user")
                .param("user", userId).query(Long.class).list());
    }

    private Dropped map(ResultSet rs, int row) throws SQLException {
        return new Dropped(rs.getLong("equipment_id"), rs.getLong("user_id"), rs.getLong("type_id"), rs.getLong("building_id"),
                Sql.nullableLong(rs, "mission"), rs.getDouble("lat"), rs.getDouble("lon"), rs.getString("address"),
                List.of((Long[]) rs.getArray("modules").getArray()), List.of((Long[]) rs.getArray("usable_types").getArray()),
                Sql.instant(rs, "dropped_at"), Sql.nullableLong(rs, "fetched_by"));
    }
}
