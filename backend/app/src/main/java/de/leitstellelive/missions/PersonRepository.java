package de.leitstellelive.missions;

import static de.leitstellelive.core.Sql.ts;

import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Patienten und Gefangene. Geändert wird immer unter der Sperre des Einsatzes, solange sie dort sind. */
@Repository
public class PersonRepository {

    public enum Kind { PATIENT, PRISONER }

    /** WAITING, TREATING und READY sind an der Einsatzstelle, TRANSPORT bis ADMITTED belegen Bett oder Zelle. */
    public enum State { WAITING, TREATING, READY, TRANSPORT, HANDOVER, ADMITTED, DONE }

    /**
     * @param role        Funktion des Fahrzeugs, das die Person versorgt und transportiert (z. B. RTW)
     * @param remainingMs offene Versorgungszeit, während der Versorgung gilt {@code treatedUntil}
     */
    public record Person(long id, long userId, long missionId, Kind kind, String name, String department,
                         boolean needsDoctor, boolean needsTransport, String role, State state, long treatmentMs,
                         long remainingMs, Instant treatedUntil, Long vehicleId, Long buildingId) {

        /** Ein Notarzt ist nur bis zum Ende der Versorgung nötig. */
        boolean waitsForDoctor() {
            return needsDoctor && state != State.READY && remainingMs > 0;
        }
    }

    private static final String SELECT = """
            SELECT id, user_id, mission_id, kind, name, department, needs_doctor, needs_transport, role, state,
                   treatment_ms, remaining_ms, treated_until, vehicle_id, building_id FROM mission_persons
            """;
    private static final String AT_SCENE = " AND state IN ('WAITING', 'TREATING', 'READY') ";

    private final JdbcClient db;

    PersonRepository(JdbcClient db) {
        this.db = db;
    }

    void insert(long userId, long missionId, Kind kind, String name, String department, boolean needsDoctor,
                boolean needsTransport, String role, long treatmentMs) {
        db.sql("""
                        INSERT INTO mission_persons (user_id, mission_id, kind, name, department, needs_doctor,
                            needs_transport, role, treatment_ms, remaining_ms)
                        VALUES (:user, :mission, :kind, :name, :department, :doctor, :transport, :role, :ms, :ms)""")
                .param("user", userId).param("mission", missionId).param("kind", kind.name()).param("name", name)
                .param("department", department).param("doctor", needsDoctor).param("transport", needsTransport)
                .param("role", role).param("ms", treatmentMs).update();
    }

    Optional<Person> find(long id) {
        return db.sql(SELECT + "WHERE id = :id").param("id", id).query(PersonRepository::map).optional();
    }

    List<Person> ofMission(long missionId) {
        return db.sql(SELECT + "WHERE mission_id = :mission ORDER BY id").param("mission", missionId)
                .query(PersonRepository::map).list();
    }

    List<Person> atScene(long missionId) {
        return db.sql(SELECT + "WHERE mission_id = :mission" + AT_SCENE + "ORDER BY id").param("mission", missionId)
                .query(PersonRepository::map).list();
    }

    /** Person, um die sich dieses Fahrzeug im angegebenen Zustand kümmert. */
    Optional<Person> ofVehicle(long vehicleId, State state) {
        return db.sql(SELECT + "WHERE vehicle_id = :vehicle AND state = :state ORDER BY id DESC LIMIT 1")
                .param("vehicle", vehicleId).param("state", state.name()).query(PersonRepository::map).optional();
    }

    /** Großraumfahrzeuge haben mehrere Personen an Bord. */
    List<Person> allOfVehicle(long vehicleId, State state) {
        return db.sql(SELECT + "WHERE vehicle_id = :vehicle AND state = :state ORDER BY id")
                .param("vehicle", vehicleId).param("state", state.name()).query(PersonRepository::map).list();
    }

    void treat(long id, long vehicleId, Instant until) {
        db.sql("UPDATE mission_persons SET state = 'TREATING', vehicle_id = :vehicle, treated_until = :until "
                        + "WHERE id = :id")
                .param("vehicle", vehicleId).param("until", ts(until)).param("id", id).update();
    }

    /** Das Fahrzeug oder der Notarzt fehlt: Die Person wartet wieder, die Versorgungszeit läuft später weiter. */
    void interrupt(long id, long remainingMs) {
        db.sql("UPDATE mission_persons SET state = 'WAITING', vehicle_id = NULL, treated_until = NULL, "
                        + "remaining_ms = :remaining WHERE id = :id")
                .param("remaining", remainingMs).param("id", id).update();
    }

    void ready(long id) {
        db.sql("UPDATE mission_persons SET state = 'READY', treated_until = NULL, remaining_ms = 0 WHERE id = :id")
                .param("id", id).update();
    }

    void cancelTransport(long id) {
        db.sql("UPDATE mission_persons SET needs_transport = false WHERE id = :id").param("id", id).update();
    }

    void transport(long id, long buildingId) {
        db.sql("UPDATE mission_persons SET state = 'TRANSPORT', building_id = :building WHERE id = :id")
                .param("building", buildingId).param("id", id).update();
    }

    void setState(long id, State state) {
        db.sql("UPDATE mission_persons SET state = :state WHERE id = :id").param("state", state.name())
                .param("id", id).update();
    }

    /** Vor Ort versorgt oder abgegeben: Das Fahrzeug ist wieder frei für andere. */
    /** Übergeben: Die Wache des Fahrzeugs bleibt für die Statistik stehen. */
    void handOver(long id) {
        db.sql("UPDATE mission_persons SET carried_from = (SELECT v.building_id FROM vehicles v WHERE v.id = vehicle_id) "
                + "WHERE id = :id").param("id", id).update();
        leaveVehicle(id, State.ADMITTED);
    }

    void leaveVehicle(long id, State state) {
        db.sql("UPDATE mission_persons SET state = :state, vehicle_id = NULL, treated_until = NULL, remaining_ms = 0 "
                        + "WHERE id = :id")
                .param("state", state.name()).param("id", id).update();
    }

    private static Person map(ResultSet rs, int row) throws SQLException {
        return new Person(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("mission_id"),
                Kind.valueOf(rs.getString("kind")), rs.getString("name"), rs.getString("department"),
                rs.getBoolean("needs_doctor"), rs.getBoolean("needs_transport"), rs.getString("role"),
                State.valueOf(rs.getString("state")), rs.getLong("treatment_ms"), rs.getLong("remaining_ms"),
                Sql.instant(rs, "treated_until"), Sql.nullableLong(rs, "vehicle_id"),
                Sql.nullableLong(rs, "building_id"));
    }
}
