package de.leitstellelive.missions;

import static de.leitstellelive.core.Sql.ts;

import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
     * @param condition   Schlüssel des Krankheitsbilds, für den Spieler dessen Name. {@code null} vor der Sichtung, bei
     *                    Gefangenen und bei Krankentransporten
     * @param severity    Sichtungskategorie: 1 rot, 2 gelb, 3 grün, für den Spieler vor der Sichtung {@code null}
     * @param measures    gewählte Maßnahmen, durch Komma getrennt
     * @param score       Zu- oder Abschlag auf die Vergütung in Prozent
     * @param urgent      vom Spieler vorgezogen
     * @param worsened    so oft hat sich der Zustand durch Warten verschlechtert
     * @param detained    festgenommen und verletzt, eine Streife begleitet den Transport
     * @param postId      liegt auf dem Behandlungsplatz dieses Fahrzeugs
     * @param postPaid    die Übergabe an einem Behandlungsplatz ist schon vergütet
     * @param age         in Jahren, {@code null} bei Gefangenen und Einträgen aus älteren Versionen
     * @param targetId    vorab angemeldetes Ziel
     * @param rendezvous  der Notarzt steigt erst auf dem Weg in die Klinik zu
     */
    public record Person(long id, long userId, long missionId, Kind kind, String name, String department,
                         boolean needsDoctor, boolean needsTransport, String role, State state, long treatmentMs,
                         long remainingMs, Instant treatedUntil, Long vehicleId, Long buildingId, String condition,
                         Integer severity, boolean assessed, String measures, PatientConditions.Course course, int score,
                         boolean urgent, int worsened, Instant worsensAt, Long targetId, boolean detained,
                         Long postId, boolean postPaid, Integer age, boolean rendezvous) {

        /** Vor der Sichtung weiß niemand, was der Person fehlt. */
        Person visible(PatientConditions conditions) {
            PatientConditions.Condition c = conditions.find(condition);
            // Auch die Fachabteilung ließe auf das Krankheitsbild schließen.
            return new Person(id, userId, missionId, kind, name, assessed || c == null ? department : null, needsDoctor, needsTransport, role, state,
                    treatmentMs, remainingMs, treatedUntil, vehicleId, buildingId, assessed && c != null ? c.name() : null,
                    assessed && c != null ? severity : null, assessed, measures, course, score, urgent, worsened, worsensAt, targetId, detained, postId, postPaid, age, rendezvous);
        }

        /** Ein Notarzt ist nur bis zum Ende der Versorgung nötig. */
        boolean waitsForDoctor() {
            return needsDoctor && !rendezvous && state != State.READY && remainingMs > 0;
        }
    }

    private static final String SELECT = """
            SELECT id, user_id, mission_id, kind, name, department, needs_doctor, needs_transport, role, state,
                   treatment_ms, remaining_ms, treated_until, vehicle_id, building_id, condition_key, severity, assessed,
                   measures, course, score, urgent, worsened, worsens_at, target_building_id, detained, post_id, post_paid, age, rendezvous FROM mission_persons
            """;
    private static final String AT_SCENE = " AND state IN ('WAITING', 'TREATING', 'READY') ";

    private final JdbcClient db;

    PersonRepository(JdbcClient db) {
        this.db = db;
    }

    void insert(long userId, long missionId, Kind kind, String name, String department, boolean needsDoctor,
                boolean needsTransport, String role, long treatmentMs, String condition, int severity, Integer age) {
        db.sql("""
                        INSERT INTO mission_persons (user_id, mission_id, kind, name, department, needs_doctor,
                            needs_transport, role, treatment_ms, remaining_ms, condition_key, severity, age)
                        VALUES (:user, :mission, :kind, :name, :department, :doctor, :transport, :role, :ms, :ms,
                            :condition, :severity, :age)""")
                .param("user", userId).param("mission", missionId).param("kind", kind.name()).param("name", name)
                .param("department", department).param("doctor", needsDoctor).param("transport", needsTransport)
                .param("role", role).param("ms", treatmentMs).param("condition", condition).param("severity", severity)
                .param("age", age, Types.INTEGER).update();
    }

    /** Ein Teil der Patienten, die ins Krankenhaus müssen, ist festgenommen. */
    void detain(long missionId, double share) {
        db.sql("UPDATE mission_persons SET detained = true WHERE mission_id = :mission AND kind = 'PATIENT' AND needs_transport "
                + "AND state = 'WAITING' AND NOT assessed AND random() < :share").param("mission", missionId).param("share", share).update();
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
        db.sql("UPDATE mission_persons SET state = 'TREATING', vehicle_id = :vehicle, treated_until = :until, "
                        + "assessed = true, urgent = false, worsens_at = NULL WHERE id = :id")
                .param("vehicle", vehicleId).param("until", ts(until)).param("id", id).update();
    }

    /**
     * Das Fahrzeug oder der Notarzt fehlt: Die Person wartet wieder, die Versorgungszeit läuft später weiter. Wer noch keinen Notarzt
     * gesehen hat, ist ohne ihn nie fertig versorgt.
     */
    void interrupt(long id, long remainingMs) {
        db.sql("UPDATE mission_persons SET state = 'WAITING', vehicle_id = NULL, treated_until = NULL, "
                        + "remaining_ms = CASE WHEN rendezvous THEN GREATEST(:remaining, treatment_ms / 2) ELSE :remaining END, target_building_id = NULL, rendezvous = false WHERE id = :id")
                .param("remaining", remainingMs).param("id", id).update();
    }

    /** Ein Notarzt ist vor Ort, ein Treffen unterwegs braucht niemand mehr. */
    void cancelRendezvous(long missionId) {
        db.sql("UPDATE mission_persons SET rendezvous = false WHERE mission_id = :id AND rendezvous" + AT_SCENE).param("id", missionId).update();
    }

    void ready(long id) {
        db.sql("UPDATE mission_persons SET state = 'READY', treated_until = NULL, remaining_ms = 0 WHERE id = :id")
                .param("id", id).update();
    }

    /** Gesichtet: Ab jetzt sind Krankheitsbild und Kategorie bekannt. */
    void assess(long missionId, Kind kind) {
        db.sql("UPDATE mission_persons SET assessed = true WHERE mission_id = :mission AND state = 'WAITING' AND kind = :kind")
                .param("kind", kind.name()).param("mission", missionId).update();
    }

    void worsensAt(long id, Instant at) {
        db.sql("UPDATE mission_persons SET worsens_at = :at WHERE id = :id").param("at", ts(at)).param("id", id).update();
    }

    /** Eine Stufe schlechter, die Versorgung dauert dann ein Viertel länger. */
    void worsen(long id, int score) {
        db.sql("UPDATE mission_persons SET severity = greatest(1, severity - 1), worsened = worsened + 1, worsens_at = NULL, "
                        + "score = greatest(:min, score + :score), treatment_ms = treatment_ms * 5 / 4, "
                        + "remaining_ms = remaining_ms * 5 / 4 WHERE id = :id")
                .param("min", -PatientService.MAX_SCORE).param("score", score).param("id", id).update();
    }

    /** Nur eine Person je Einsatz kann vorgezogen sein. */
    void urgent(long missionId, long id) {
        db.sql("UPDATE mission_persons SET urgent = (id = :id) WHERE mission_id = :mission AND (urgent OR id = :id)")
                .param("mission", missionId).param("id", id).update();
    }

    /** Entscheidung des Spielers. {@code factor} verkürzt oder verlängert die laufende Versorgung. */
    void care(long id, String measures, PatientConditions.Course course, int score, double factor, Instant until) {
        db.sql("UPDATE mission_persons SET measures = :measures, course = :course, "
                        + "score = greatest(-:max, least(:max, score + :score)), "
                        + "treatment_ms = greatest(1, round(treatment_ms * :factor)), treated_until = :until WHERE id = :id")
                .param("measures", measures).param("course", course == null ? null : course.name()).param("score", score)
                .param("max", PatientService.MAX_SCORE).param("factor", factor).param("until", ts(until)).param("id", id).update();
    }

    void addScore(long id, int score) {
        db.sql("UPDATE mission_persons SET score = greatest(-:max, score + :score) WHERE id = :id")
                .param("max", PatientService.MAX_SCORE).param("score", score).param("id", id).update();
    }

    /** Die Besatzung versorgt allein, der Notarzt kommt ihr auf dem Weg in die Klinik entgegen. */
    void meetDoctor(long id) {
        db.sql("UPDATE mission_persons SET rendezvous = true WHERE id = :id").param("id", id).update();
    }

    void dropDoctor(long id) {
        db.sql("UPDATE mission_persons SET needs_doctor = false WHERE id = :id").param("id", id).update();
    }

    /** Alle im Fahrzeug fahren zum selben Ziel. {@code null} hebt die Anmeldung auf. */
    void target(long vehicleId, Long buildingId) {
        db.sql("UPDATE mission_persons SET target_building_id = :building WHERE vehicle_id = :vehicle "
                        + "AND state IN ('TREATING', 'READY')")
                .param("building", buildingId).param("vehicle", vehicleId).update();
    }

    /** @param arrived noch unterwegs, solange {@code false} @param leavesAt dann wird das Bett frei */
    record Inmate(long id, Kind kind, String name, String department, String condition, Integer severity, int score,
                  boolean arrived, Instant leavesAt, Integer age) {
    }

    /** Wer in diesem Gebäude ein Bett oder eine Zelle belegt. */
    List<Inmate> inBuilding(long buildingId, PatientConditions conditions) {
        return db.sql("SELECT id, kind, name, department, condition_key, severity, score, state, age, "
                        + "coalesce((SELECT c.ends_at FROM clinic_cases c WHERE c.person_id = p.id AND c.state <> 'LEFT'), leaves_at) AS leaves_at "
                        + "FROM mission_persons p WHERE building_id = :building AND state IN ('TRANSPORT', 'HANDOVER', 'ADMITTED') "
                        + "ORDER BY 10 NULLS LAST, id")
                .param("building", buildingId).query((rs, i) -> {
                    PatientConditions.Condition c = conditions.find(rs.getString("condition_key"));
                    return new Inmate(rs.getLong("id"), Kind.valueOf(rs.getString("kind")), rs.getString("name"),
                            rs.getString("department"), c == null ? null : c.name(), c == null ? null : rs.getInt("severity"),
                            rs.getInt("score"), State.valueOf(rs.getString("state")) == State.ADMITTED, Sql.instant(rs, "leaves_at"),
                            rs.getObject("age", Integer.class));
                }).list();
    }

    void leavesAt(long id, Instant at) {
        db.sql("UPDATE mission_persons SET leaves_at = :at WHERE id = :id").param("at", ts(at)).param("id", id).update();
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

    /** Übergeben: Die Wache des Fahrzeugs bleibt für die Statistik stehen. */
    void handOver(long id) {
        carried(id);
        leaveVehicle(id, State.ADMITTED);
    }

    /** Auf dem Behandlungsplatz übergeben, dort belegt die Person bis dahin einen Platz. */
    void toPost(long id, long postVehicleId, Instant until) {
        handOver(id);
        db.sql("UPDATE mission_persons SET post_id = :post, leaves_at = :until WHERE id = :id")
                .param("post", postVehicleId).param("until", ts(until)).param("id", id).update();
    }

    /** Jede Person bringt nur bei der ersten Übergabe an einem Platz Credits. */
    void markPostPaid(long id) {
        db.sql("UPDATE mission_persons SET post_paid = true WHERE id = :id").param("id", id).update();
    }

    /** Übergebene Personen, die noch auf einem Behandlungsplatz dieses Einsatzes liegen. */
    List<Person> onPosts(long missionId) {
        return ofMission(missionId).stream().filter(p -> p.state() == State.ADMITTED && p.postId() != null).toList();
    }

    /** Liegt die Person noch länger hier? Der Job einer früheren Übergabe zählt dann nicht. */
    boolean staysBeyond(long id, Instant now) {
        return leavesAt(id).filter(at -> at.isAfter(now)).isPresent();
    }

    Optional<Instant> leavesAt(long id) {
        return db.sql("SELECT leaves_at FROM mission_persons WHERE id = :id AND leaves_at IS NOT NULL").param("id", id)
                .query((rs, i) -> Sql.instant(rs, "leaves_at")).optional();
    }

    /** Ihr Behandlungsplatz ist weg: Sie wartet auf einen Wagen, der sie in eine Klinik bringt. */
    void strand(long id) {
        db.sql("UPDATE mission_persons SET state = 'WAITING', vehicle_id = NULL, building_id = NULL, post_id = NULL, leaves_at = NULL, treated_until = NULL, "
                + "remaining_ms = 0, needs_transport = true, needs_doctor = false, role = 'KTW' WHERE id = :id")
                .param("id", id).update();
    }

    void moveTo(long id, long missionId, long userId) {
        db.sql("UPDATE mission_persons SET mission_id = :mission, user_id = :user WHERE id = :id")
                .param("mission", missionId).param("user", userId).param("id", id).update();
    }

    /** Belegte Plätze je Behandlungsplatz dieses Einsatzes, ohne die, die seine Besatzung gerade selbst versorgt. */
    Map<Long, Integer> atPosts(long missionId) {
        Map<Long, Integer> result = new HashMap<>();
        db.sql("SELECT post_id, count(*) AS n FROM mission_persons WHERE mission_id = :mission AND state = 'ADMITTED' "
                        + "AND post_id IS NOT NULL GROUP BY post_id").param("mission", missionId)
                .query(rs -> {
                    result.put(rs.getLong("post_id"), rs.getInt("n"));
                });
        return result;
    }

    /** Vor Ort versorgt oder am Behandlungsplatz, kein Transport. */
    void dismiss(long id) {
        carried(id);
        leaveVehicle(id, State.DONE);
    }

    /** Merkt sich die Wache des Fahrzeugs, ihr werden die Einnahmen zugerechnet. */
    private void carried(long id) {
        db.sql("UPDATE mission_persons SET carried_from = (SELECT v.building_id FROM vehicles v WHERE v.id = vehicle_id) "
                + "WHERE id = :id").param("id", id).update();
    }

    /** Vor Ort versorgt oder abgegeben: Das Fahrzeug ist wieder frei für andere. */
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
                Sql.nullableLong(rs, "building_id"), rs.getString("condition_key"), rs.getInt("severity"),
                rs.getBoolean("assessed"), rs.getString("measures"),
                rs.getString("course") == null ? null : PatientConditions.Course.valueOf(rs.getString("course")),
                rs.getInt("score"), rs.getBoolean("urgent"), rs.getInt("worsened"), Sql.instant(rs, "worsens_at"),
                Sql.nullableLong(rs, "target_building_id"), rs.getBoolean("detained"),
                Sql.nullableLong(rs, "post_id"), rs.getBoolean("post_paid"), rs.getObject("age", Integer.class), rs.getBoolean("rendezvous"));
    }
}
