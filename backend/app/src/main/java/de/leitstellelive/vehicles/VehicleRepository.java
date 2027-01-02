package de.leitstellelive.vehicles;

import java.util.Set;
import static de.leitstellelive.core.Sql.ts;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.Refit;
import de.leitstellelive.core.GameEvents.ContainersChanged;
import de.leitstellelive.core.GameEvents.PatrolsChanged;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongPredicate;
import java.util.stream.Stream;
import java.util.Optional;
import javax.sql.DataSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class VehicleRepository {

    /**
     * Fahrzeugzustand. Während einer Fahrt sind {@code route}, {@code departAt} und {@code arriveAt} gesetzt,
     * {@code lat/lon} enthält dann den letzten festen Standort.
     *
     * @param crew         einsatzfähige Besatzung ohne Teilnehmer laufender Lehrgänge, bei Freiwilligen auf der Wache
     *                     die höchstens mögliche
     * @param trainings    wie viele Personen der Besatzung welche Ausbildung haben
     * @param outOfService vom Spieler außer Dienst genommen
     * @param nextMissionIds Folgeeinsätze in der Reihenfolge, in der es sie anfährt, sobald es frei wird
     * @param unavailableUntil so lange fehlt einer Wache mit Ehrenamtlichen nach einem Alarm die Besatzung
     * @param equipment    Typen der verladenen Ausrüstung
     * @param duty         Dienstzeit, {@code null} für rund um die Uhr
     * @param offDuty      gerade außerhalb der Dienstzeit oder geliehen und zurückgefordert
     * @param doctorPickup holt ohne eigenen Notarzt einen im Krankenhaus ab, siehe {@link DoctorPickup}
     * @param doctorDue    dann steigt er am Krankenhaus zu
     * @param doctorAboard ein geliehener Notarzt gehört zur Besatzung
     * @param airHorn      Presslufthorn statt E-Horn, nur bei Typen mit dieser Auswahl von Bedeutung
     * @param schoolTrip   bringt Leute zu einem Lehrgang, wartet dort oder fährt sie heim, die ganze Zeit im Status 6
     * @param courseId     dieser Lehrgang, auf dem Heimweg {@code null}
     * @param drone        mit Drohne an Bord, nur bei Typen mit dieser Wahl von Bedeutung, siehe {@code VehicleType.fitted}
     * @param refits       Umrüstungen aus dem Feuerwehrtechnischen Zentrum, siehe {@code Catalog.typeOf}
     * @param refitUntil   so lange wird es gerade umgerüstet und bleibt im Status 6
     * @param restock      was es nach einem Einsatz auf der Wache noch nachholt, {@code null} ohne
     * @param odometer     gefahrene Meter
     * @param sinceService davon seit der letzten Wartung
     * @param standsInFor  Reserve, die gerade für dieses Fahrzeug einspringt. So lange gilt sie nicht als Reserve
     * @param prealert     vom Spieler voralarmiert, {@code null} ohne oder nach Ablauf
     * @param standby      in Sofortbereitschaft, nur bei der Bundeswehr von Bedeutung
     * @param reserve      bleibt auf der Wache, bis der Spieler es selbst auswählt: Vorlagen, gekoppelte Fahrzeuge und Disponenten lassen es stehen
     * @param movingTo     bringt Personal zu dieser Wache, danach fährt es heim, siehe {@code StaffMoves}
     * @param postAt       ab dann steht sein Behandlungsplatz an der Einsatzstelle, {@code null} ohne
     * @param stagingId    gehört zu diesem Bereitstellungsraum und kehrt nach Einsätzen dorthin statt zur Wache zurück, siehe {@link StagingAreas}
     */
    public record Vehicle(long id, long userId, long buildingId, long typeId, String callsign, int crew, int status,
                          Long missionId, Route route, Instant departAt, Instant arriveAt, double lat, double lon,
                          long version, Map<String, Integer> trainings, boolean outOfService,
                          List<Long> nextMissionIds, Instant unavailableUntil, List<Long> equipment,
                          DutyHours duty, boolean offDuty, boolean doctorPickup, Instant doctorDue,
                          boolean doctorAboard, boolean airHorn, boolean schoolTrip, Long courseId, boolean drone, Long stagingId,
                          boolean standby, Long partnerId, Map<Refit, Integer> refits, Instant refitUntil,
                          Instant postAt, boolean reserve, Long movingTo, Restock restock, long odometer, long sinceService, Long standsInFor, Prealert prealert) implements Catalog.Fitted {

        /** Dasselbe Fahrzeug ohne seinen Behandlungsplatz. */
        public Vehicle withoutPost() {
            return new Vehicle(id, userId, buildingId, typeId, callsign, crew, status, missionId, route, departAt, arriveAt, lat, lon, version, trainings, outOfService,
                    nextMissionIds, unavailableUntil, equipment, duty, offDuty, doctorPickup, doctorDue, doctorAboard, airHorn, schoolTrip, courseId, drone, stagingId,
                    standby, partnerId, refits, refitUntil, null, reserve, movingTo, restock, odometer, sinceService, standsInFor, prealert);
        }

        /** Aktuelle Position, während der Fahrt aus Route und Zeit berechnet. */
        public LatLon positionAt(Instant now) {
            return route == null || departAt == null ? new LatLon(lat, lon) : route.positionAt(departAt, now);
        }

        public Vehicle withCrew(int people, Map<String, Integer> trained) {
            return new Vehicle(id, userId, buildingId, typeId, callsign, people, status, missionId, route, departAt,
                    arriveAt, lat, lon, version, trained, outOfService, nextMissionIds, unavailableUntil,
                    equipment, duty, offDuty, doctorPickup, doctorDue, doctorAboard, airHorn, schoolTrip, courseId, drone, stagingId, standby, partnerId, refits, refitUntil, postAt, reserve, movingTo, restock, odometer, sinceService, standsInFor, prealert);
        }

        /**
         * Mit einer Strecke für die Karten der anderen. Eine Fahrt quer durch das Land hat sonst ein halbes Megabyte, und das je Zuschauer.
         */
        public Vehicle shared() {
            return new Vehicle(id, userId, buildingId, typeId, callsign, crew, status, missionId, sharedRoute(), departAt, arriveAt, lat, lon, version, trainings, outOfService,
                    nextMissionIds, unavailableUntil, equipment, duty, offDuty, doctorPickup, doctorDue, doctorAboard, airHorn, schoolTrip, courseId, drone, stagingId,
                    standby, partnerId, refits, refitUntil, postAt, reserve, movingTo, restock, odometer, sinceService, standsInFor, prealert);
        }

        /** Dasselbe Fahrzeug mit dieser Strecke. */
        public Vehicle withRoute(Route other) {
            return new Vehicle(id, userId, buildingId, typeId, callsign, crew, status, missionId, other, departAt, arriveAt, lat, lon, version, trainings, outOfService,
                    nextMissionIds, unavailableUntil, equipment, duty, offDuty, doctorPickup, doctorDue, doctorAboard, airHorn, schoolTrip, courseId, drone, stagingId,
                    standby, partnerId, refits, refitUntil, postAt, reserve, movingTo, restock, odometer, sinceService, standsInFor, prealert);
        }

        private Route sharedRoute() {
            return route == null ? null : route.simplified(SHARED_ROUTE_POINTS);
        }

        /**
         * Für andere Mitglieder: nur, was die Karte zeigt, ohne Besatzung, Dienstzeit und eigene Einsätze.
         *
         * @param visible welche Ausrüstung auf der Karte zu sehen ist
         */
        public Vehicle forMembers(LongPredicate visible) {
            return new Vehicle(id, userId, buildingId, typeId, callsign, 0, status, null, sharedRoute(), departAt, arriveAt,
                    lat, lon, version, Map.of(), false, List.of(), null,
                    equipment.stream().filter(visible::test).toList(), null, false, false, null, false, airHorn, schoolTrip, null, drone, stagingId, false, null, refits, null, postAt, false, null, null, 0, 0, null, null);
        }

        /**
         * Für alle Spieler an einer globalen Lage: was das Einsatzfenster zeigt, ohne Dienstzeit und eigene Folgeeinsätze.
         * Die Fahrt kann quer durch das Land gehen und erreicht jeden, deshalb nur mit so vielen Stützpunkten, dass sie auf der Straße bleibt.
         *
         * @param visible welche Ausrüstung auf der Karte zu sehen ist
         */
        public Vehicle forEveryone(LongPredicate visible) {
            return new Vehicle(id, userId, buildingId, typeId, callsign, crew, status, missionId,
                    sharedRoute(), departAt, arriveAt, lat, lon, version, trainings,
                    false, List.of(), null, equipment.stream().filter(visible::test).toList(), null, false, false, null, false, airHorn, schoolTrip, null, drone, stagingId, false, null, refits, null, postAt, false, null, null, 0, 0, null, null);
        }

        @Override
        public boolean post() {
            return postAt != null && !postAt.isAfter(Sql.now());
        }

        /** Wird es gerade umgerüstet oder wieder einsatzbereit gemacht? Dann bleibt es auch mit voller Besatzung im Status 6, mit einer Panne immer. */
        public boolean serviced() {
            return refitUntil != null || restocking() || restock != null && restock.work().contains(Work.REPAIR);
        }

        /** Auf der Wache laufen gerade Arbeiten nach einem Einsatz, eine Wartung oder eine Reparatur. */
        public boolean restocking() {
            return restock != null && restock.until() != null;
        }

        /** Mit einer Panne unterwegs stehen geblieben, die Pannenhilfe ist noch nicht fertig. */
        public boolean stranded() {
            return schoolTrip && courseId == null && movingTo == null && restocking() && restock.work().contains(Work.REPAIR);
        }

        /** Letzter fester Standort. */
        public LatLon position() {
            return new LatLon(lat, lon);
        }

        /** An der Einsatzstelle, auch mit Sprechwunsch. */
        public boolean atScene() {
            return missionId != null && (status == 4 || status == 5);
        }

        /** Auf der Wache, einsatzbereit oder nicht. Nur dann darf sich die Besatzung ändern. */
        public boolean atStation() {
            return (status == 2 || status == 6) && !schoolTrip && stagingId == null;
        }

        /** Steht einsatzbereit in seinem Bereitstellungsraum. */
        public boolean isStaged() {
            return status == 2 && stagingId != null;
        }

        /** Außerhalb der Dienstzeit nur noch zu Einsätzen, die schon vorgemerkt waren. */
        public boolean onDutyFor(long mission) {
            return !offDuty || nextMissionIds.contains(mission);
        }

        public boolean isAvailableFor(long mission) {
            return (status == 1 || status == 2) && missionId == null && onDutyFor(mission);
        }

        /** Hat der Spieler es für sich zurückgelegt, als Reserve oder mit einem Voralarm? Dann lassen es Disponenten stehen. */
        public boolean heldBack() {
            return reserve || prealert != null;
        }

        /** Status 1 oder 2, im Dienst und keinem Einsatz zugeordnet. */
        public boolean isAvailable() {
            return (status == 1 || status == 2) && missionId == null && !offDuty;
        }
    }

    /**
     * Voralarm: Die Besatzung macht sich schon fertig und wartet am Fahrzeug auf den Alarm.
     *
     * @param readyAt dann ist sie abfahrbereit
     * @param until   dann endet er von selbst
     */
    public record Prealert(Instant readyAt, Instant until) {
    }

    /** Was ein Fahrzeug auf der Wache nachholt, nach einem Einsatz, nach vielen Kilometern oder nach einer Panne. */
    public enum Work { WATER, HOSES, BREATHING, DISINFECTION, SERVICE, REPAIR }

    /**
     * @param work  was noch zu tun ist
     * @param until dann ist es fertig, {@code null} vor der Rückkehr zur Wache
     */
    public record Restock(List<Work> work, Instant until) {
    }

    private static final int SHARED_ROUTE_POINTS = 500;
    /** So viele Fahrzeuge mit voller Strecke liegen beim Lesen eines Spielstands zugleich im Speicher. */
    public static final int READ_AT_ONCE = 50;
    private static final String SELECT = """
            SELECT id, user_id, building_id, type_id, callsign, crew, status, current_mission_id, route_json,
                   depart_at, arrive_at, ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon, version,
                   crew_trainings_json, out_of_service, unavailable_until, duty_json,
                   doctor_pickup, doctor_due, doctor_aboard, air_horn, school_trip, course_id, drone, staging_id, standby, partner_id, refits_json, post_at, odometer_m, odometer_m - serviced_m AS since_service,
                   prealert_ready, prealert_until, reserve AND NOT EXISTS (SELECT 1 FROM restocks r WHERE r.stand_in = vehicles.id) AS reserve,
                   CASE WHEN reserve THEN (SELECT min(r.vehicle_id) FROM restocks r WHERE r.stand_in = vehicles.id) END AS stands_in_for,
                   (SELECT r.ends_at FROM refits r WHERE r.vehicle_id = vehicles.id) AS refit_until,
                   (SELECT r.work FROM restocks r WHERE r.vehicle_id = vehicles.id) AS restock_work,
                   (SELECT r.ends_at FROM restocks r WHERE r.vehicle_id = vehicles.id) AS restock_until,
                   CASE WHEN school_trip THEN (SELECT min(p.building_id) FROM personnel p
                       WHERE p.trip_vehicle_id = vehicles.id AND p.building_id <> vehicles.building_id) END AS moving_to,
                   EXISTS (SELECT 1 FROM vehicle_loans l WHERE l.vehicle_id = vehicles.id AND l.recalled) AS recalled,
                   ARRAY(SELECT q.mission_id FROM vehicle_queue q WHERE q.vehicle_id = vehicles.id
                         ORDER BY q.position) AS next_missions,
                   ARRAY(SELECT e.type_id FROM equipment e WHERE e.vehicle_id = vehicles.id ORDER BY e.id) AS equipment
            FROM vehicles
            """;
    /** Eine Strecke durch das halbe Land hat 50 Kilobyte. Wer sie nicht braucht, liest sie nicht mit. */
    private static final String SELECT_BRIEF = SELECT.replace("route_json,", "NULL AS route_json,");

    private static final TypeReference<Map<String, Integer>> COUNTS = new TypeReference<>() {
    };

    private static final TypeReference<Map<Refit, Integer>> REFITS = new TypeReference<>() {
    };

    private final JdbcClient db;
    /** Holt große Ergebnisse in Blöcken aus der Datenbank, sonst liegt alles auf einmal im Speicher. Wirkt nur in einer Transaktion. */
    private final JdbcClient inBlocks;
    private final Json json;
    private final ApplicationEventPublisher events;

    public VehicleRepository(JdbcClient db, DataSource source, Json json, ApplicationEventPublisher events) {
        this.db = db;
        JdbcTemplate small = new JdbcTemplate(source);
        small.setFetchSize(READ_AT_ONCE);
        this.inBlocks = JdbcClient.create(small);
        this.json = json;
        this.events = events;
    }

    /** Bereitstellungsraum je Fahrzeug, das zu einem gehört. */
    public Map<Long, Long> staged() {
        Map<Long, Long> result = new HashMap<>();
        db.sql("SELECT id, staging_id FROM vehicles WHERE staging_id IS NOT NULL").query(rs -> {
            result.put(rs.getLong(1), rs.getLong(2));
        });
        return result;
    }

    public Optional<Vehicle> find(long id) {
        return db.sql(SELECT + "WHERE id = :id").param("id", id).query(this::map).optional();
    }

    /** Wie {@link #lock}, wartet aber nicht: leer, wenn gerade jemand anderes mit dem Fahrzeug arbeitet. */
    public Optional<Vehicle> tryLock(long id) {
        return db.sql("SELECT id FROM vehicles WHERE id = :id FOR UPDATE SKIP LOCKED").param("id", id).query(Long.class).optional()
                .flatMap(this::find);
    }

    /** Sperrt die Fahrzeugzeile bis zum Ende der Transaktion und liest danach den aktuellen Stand. */
    public Optional<Vehicle> lock(long id) {
        db.sql("SELECT id FROM vehicles WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
        return find(id);
    }

    public List<Vehicle> ofBuilding(long buildingId) {
        return db.sql(SELECT + "WHERE building_id = :building ORDER BY id").param("building", buildingId)
                .query(this::map).list();
    }

    public List<Vehicle> ofBuildings(Collection<Long> buildingIds) {
        return buildingIds.isEmpty() ? List.of()
                : db.sql(SELECT + "WHERE building_id IN (:ids) ORDER BY id").param("ids", buildingIds).query(this::map).list();
    }

    public List<Vehicle> findAll(Collection<Long> ids) {
        return ids.isEmpty() ? List.of()
                : db.sql(SELECT + "WHERE id IN (:ids) ORDER BY id").param("ids", ids).query(this::map).list();
    }

    public List<Vehicle> ofUser(long userId) {
        return db.sql(SELECT + "WHERE user_id = :user ORDER BY id").param("user", userId).query(this::map).list();
    }

    /**
     * Wie {@link #ofUser} für den Spielstand, mit gekürzten Strecken, sobald sehr viele Fahrzeuge unterwegs sind. Gelesen
     * und gekürzt wird in kleinen Blöcken, damit nie alle vollen Strecken zugleich im Speicher liegen. Das geht nur in einer Transaktion.
     */
    public List<Vehicle> ofUser(long userId, FittedRoutes fitted) {
        int points = FittedRoutes.pointsEach(db.sql("SELECT count(*) FROM vehicles WHERE user_id = :user AND route_json IS NOT NULL")
                .param("user", userId).query(Integer.class).single());
        return inBlocks.sql(SELECT + "WHERE user_id = :user ORDER BY id").param("user", userId)
                .query((rs, i) -> fitted.fit(map(rs, i), points)).list();
    }

    public List<Vehicle> ofAlliance(long allianceId) {
        return db.sql(SELECT + "WHERE user_id IN (SELECT user_id FROM alliance_members WHERE alliance_id = :id) "
                + "ORDER BY id").param("id", allianceId).query(this::map).list();
    }

    /** Fahrzeuge der Mitglieder, die seit {@code since} im Spiel waren. */
    public List<Vehicle> ofAlliance(long allianceId, Instant since) {
        return db.sql(SELECT + "WHERE user_id IN (SELECT m.user_id FROM alliance_members m JOIN users u ON u.id = m.user_id "
                + "WHERE m.alliance_id = :id AND u.last_seen >= :since) ORDER BY id")
                .param("id", allianceId).param("since", Sql.ts(since)).query(this::map).list();
    }

    /** Fahrzeuge aller Spieler, die seit {@code since} im Spiel waren, ohne Social-Media-Konten und ohne ihre Strecken. */
    public List<Vehicle> ofActive(Instant since) {
        return db.sql(SELECT_BRIEF + "WHERE user_id IN (SELECT id FROM users WHERE last_seen >= :since AND NOT social) ORDER BY id")
                .param("since", Sql.ts(since)).query(this::map).list();
    }

    /** Fahrzeuge anderer Spieler, die gerade in Einsätzen des Verbunds oder globalen Großlagen sind. Ohne Strecken. */
    public List<Vehicle> ofComrades(long userId) {
        return db.sql(SELECT_BRIEF + "WHERE user_id <> :user AND current_mission_id IN (SELECT m.id FROM missions m "
                        + "WHERE m.state = 'OPEN' AND (m.global OR m.alliance_id = "
                        + "(SELECT a.alliance_id FROM alliance_members a WHERE a.user_id = :user))) ORDER BY id")
                .param("user", userId).query(this::map).list();
    }

    /** Fahrzeuge anderer Mitglieder, die gerade irgendwohin unterwegs sind. Ohne Strecken. */
    public List<Vehicle> movingOfComrades(long userId) {
        return db.sql(SELECT_BRIEF + "WHERE user_id <> :user AND (route_json IS NOT NULL OR post_at IS NOT NULL) AND user_id IN (SELECT m.user_id "
                        + "FROM alliance_members me JOIN alliance_members m ON m.alliance_id = me.alliance_id "
                        + "WHERE me.user_id = :user) ORDER BY id")
                .param("user", userId).query(this::map).list();
    }

    /** Gespeicherte Strecke eines Fahrzeugs, gültig für diese Version. */
    public record Way(long id, long version, Route route, Instant departAt) {
    }

    /**
     * Genaue Strecken der Fahrzeuge, die dieser Spieler auf der Karte sieht. Andere fehlen in der Antwort.
     *
     * @param allianceMap auch die der anderen Mitglieder außerhalb gemeinsamer Einsätze
     */
    public List<Way> ways(long userId, Collection<Long> ids, boolean allianceMap) {
        return ids.isEmpty() ? List.of() : db.sql("SELECT id, version, route_json, depart_at FROM vehicles WHERE id IN (:ids) AND route_json IS NOT NULL AND (user_id = :user "
                        + "OR current_mission_id IN (SELECT m.id FROM missions m WHERE m.state = 'OPEN' AND (m.global OR m.alliance_id = "
                        + "(SELECT a.alliance_id FROM alliance_members a WHERE a.user_id = :user))) "
                        + "OR (:map AND user_id IN (SELECT m.user_id FROM alliance_members me JOIN alliance_members m ON m.alliance_id = me.alliance_id "
                        + "WHERE me.user_id = :user)))")
                .param("ids", ids).param("user", userId).param("map", allianceMap).query(this::way).list();
    }

    /** Wie {@link #ways(long, Collection, boolean)} für das Team, ohne Rücksicht darauf, wem die Fahrzeuge gehören. */
    public List<Way> ways(Collection<Long> ids) {
        return ids.isEmpty() ? List.of() : db.sql("SELECT id, version, route_json, depart_at FROM vehicles WHERE id IN (:ids) AND route_json IS NOT NULL")
                .param("ids", ids).query(this::way).list();
    }

    private Way way(ResultSet rs, int row) throws SQLException {
        return new Way(rs.getLong("id"), rs.getLong("version"), json.read(rs.getString("route_json"), Route.class), Sql.instant(rs, "depart_at"));
    }

    /** Mitglieder des Verbunds, für den dieser Einsatz freigegeben ist, ohne den Besitzer des Fahrzeugs. */
    public List<Long> comradesAt(long missionId, long ownerId) {
        return db.sql("SELECT a.user_id FROM missions m JOIN alliance_members a ON a.alliance_id = m.alliance_id "
                        + "WHERE m.id = :mission AND a.user_id <> :owner")
                .param("mission", missionId).param("owner", ownerId).query(Long.class).list();
    }

    /** Ist das Fahrzeug in einer Großlage für alle Spieler? */
    public boolean isGlobal(long missionId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM missions WHERE id = :id AND global)").param("id", missionId)
                .query(Boolean.class).single();
    }

    /** Laufende globale Lagen. */
    public Set<Long> openGlobals() {
        return Set.copyOf(db.sql("SELECT id FROM missions WHERE global AND state = 'OPEN'").query(Long.class).list());
    }

    public List<Vehicle> ofMission(long missionId) {
        return db.sql(SELECT + "WHERE current_mission_id = :mission ORDER BY id").param("mission", missionId)
                .query(this::map).list();
    }

    /** Wie {@link #ofMission}, nur ohne Strecken: für alles, was weder die Position braucht noch das Fahrzeug ändert. */
    public List<Vehicle> briefOfMission(long missionId) {
        return db.sql(SELECT_BRIEF + "WHERE current_mission_id = :mission ORDER BY id").param("mission", missionId)
                .query(this::map).list();
    }

    /** Fahrzeuge, die an der Einsatzstelle stehen, siehe {@link Vehicle#atScene}. */
    public List<Vehicle> atScene(long missionId) {
        return db.sql(SELECT + "WHERE current_mission_id = :mission AND status IN (4, 5) ORDER BY id").param("mission", missionId)
                .query(this::map).list();
    }

    public boolean anyOfMission(long missionId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM vehicles WHERE current_mission_id = :mission)").param("mission", missionId)
                .query(Boolean.class).single();
    }

    /** Fahrzeuge, die von diesem Einsatz aus jemanden abtransportiert haben. */
    public List<Vehicle> transportedFrom(long missionId) {
        return db.sql(SELECT + "WHERE id IN (SELECT vehicle_id FROM mission_vehicles "
                        + "WHERE mission_id = :mission AND transported) ORDER BY id")
                .param("mission", missionId).query(this::map).list();
    }

    /** Hat es jemanden aus einem Einsatz weggebracht, der noch läuft? Dann erfüllt es dort weiter seine Anforderung. */
    boolean countsElsewhere(long vehicleId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM mission_vehicles mv JOIN missions m ON m.id = mv.mission_id "
                        + "WHERE mv.vehicle_id = :id AND mv.transported AND m.state = 'OPEN')")
                .param("id", vehicleId).query(Boolean.class).single();
    }

    public long insert(long userId, long buildingId, long typeId, String callsign, LatLon position) {
        return db.sql("""
                        INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, geom)
                        VALUES (:user, :building, :type, :callsign, 0,
                                ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography) RETURNING id""")
                .param("user", userId).param("building", buildingId).param("type", typeId)
                .param("callsign", callsign)
                .param("lat", position.lat()).param("lon", position.lon()).query(Long.class).single();
    }

    /**
     * Setzt den Bewegungszustand mit optimistischer Sperre. Eine neue Alarmierung (Status 3) nimmt diesen Einsatz aus
     * der Warteschlange, die Ankunft auf der Wache oder im Bereitstellungsraum (Status 2) leert sie. Eine noch offene Abholung des Notarztes verfällt,
     * und mit der Abfahrt ist auch der Behandlungsplatz abgebaut.
     *
     * @return false, wenn das Fahrzeug seit dem Lesen verändert wurde
     */
    public boolean tryUpdate(Vehicle old, int status, Long missionId, LatLon position, Route route, Instant departAt,
                             Instant arriveAt) {
        boolean updated = db.sql("""
                        UPDATE vehicles SET status = :status, current_mission_id = :mission,
                            geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography,
                            route_json = :route::jsonb, depart_at = :depart, arrive_at = :arrive, version = version + 1, odometer_m = odometer_m + :driven,
                            doctor_due = NULL, doctor_aboard = doctor_aboard AND (:status <> 2 OR staging_id IS NOT NULL),
                            post_at = CASE WHEN :status IN (4, 5) AND current_mission_id = :mission THEN post_at END,
                            prealert_until = CASE WHEN :status = 2 THEN prealert_until END
                        WHERE id = :id AND version = :version""")
                .param("status", status).param("mission", missionId)
                .param("lat", position.lat()).param("lon", position.lon())
                .param("route", route == null ? null : json.write(route)).param("driven", driven(old))
                .param("depart", ts(departAt)).param("arrive", ts(arriveAt))
                .param("id", old.id).param("version", old.version).update() == 1;
        if (updated && status == 2) {
            clearQueue(old.id);
        } else if (updated && status == 3 && missionId != null) {
            dequeue(old.id, missionId);
        }
        if (updated) {
            stopFetching(old, status == 3);
        }
        return updated;
    }

    /** Meter der Fahrt, die jetzt endet oder abgebrochen wird. */
    private static long driven(Vehicle old) {
        if (old.route == null || old.departAt == null || old.arriveAt == null) {
            return 0;
        }
        long whole = Duration.between(old.departAt, old.arriveAt).toMillis();
        long part = Duration.between(old.departAt, Sql.now()).toMillis();
        return Math.round(old.route.distance() * (whole <= 0 ? 1 : Math.max(0, Math.min(1, (double) part / whole))));
    }

    /** Frisch aus der Werkstatt, ab hier zählen die Kilometer bis zur nächsten Wartung. */
    public void setServiced(long id) {
        db.sql("UPDATE vehicles SET serviced_m = odometer_m, version = version + 1 WHERE id = :id").param("id", id).update();
    }

    /** Jede neue Fahrt beendet eine Streifenfahrt und den Auftrag, einen abgesetzten Abrollbehälter abzuholen. Ein Alarm streicht auch den nächsten Behälter. */
    private void stopFetching(Vehicle vehicle, boolean alarmed) {
        if (db.sql("DELETE FROM patrol_runs WHERE vehicle_id = :id").param("id", vehicle.id).update() == 1) {
            events.publishEvent(new PatrolsChanged(vehicle.userId));
        }
        if (alarmed) {
            db.sql("DELETE FROM container_errands WHERE vehicle_id = :id").param("id", vehicle.id).update();
        }
        if (db.sql("UPDATE dropped_containers SET fetched_by = NULL WHERE fetched_by = :id").param("id", vehicle.id).update() == 1) {
            events.publishEvent(new ContainersChanged(vehicle.userId));
        }
    }

    /** Wie {@link #tryUpdate}, löst bei einem Konflikt aber eine Ausnahme aus (Transaktion wird zurückgerollt). */
    public void update(Vehicle old, int status, Long missionId, LatLon position, Route route, Instant departAt,
                       Instant arriveAt) {
        if (!tryUpdate(old, status, missionId, position, route, departAt, arriveAt)) {
            throw new OptimisticLockingFailureException("Fahrzeug " + old.id + " wurde gleichzeitig geändert");
        }
    }

    /** Fahrzeuge dieser Spieler, die gerade unterwegs sind. Wer einen Flüchtenden verfolgt, richtet sich nach ihm und fehlt hier. */
    public List<Long> travelling(Collection<Long> userIds) {
        return userIds.isEmpty() ? List.of() : db.sql("SELECT id FROM vehicles WHERE user_id IN (:users) AND route_json IS NOT NULL AND arrive_at > now() AND status NOT IN (4, 5) ORDER BY id")
                .param("users", userIds).query(Long.class).list();
    }

    /**
     * Dieselbe Fahrt mit neuem Zeitplan. Einsatz, Streife und Aufträge bleiben.
     *
     * @return false, wenn das Fahrzeug seit dem Lesen verändert wurde
     */
    public boolean reschedule(Vehicle old, Route route, Instant arriveAt, Instant doctorDue) {
        return db.sql("UPDATE vehicles SET route_json = :route::jsonb, arrive_at = :arrive, doctor_due = :due, version = version + 1 WHERE id = :id AND version = :version")
                .param("route", json.write(route)).param("arrive", ts(arriveAt)).param("due", ts(doctorDue), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("id", old.id).param("version", old.version).update() == 1;
    }

    /** Stellt den Einsatz hinten an. Ohne neue Version, damit eine gleichzeitige Ankunft nicht daran scheitert. */
    public void enqueue(long id, long missionId, boolean lights) {
        db.sql("INSERT INTO vehicle_queue (vehicle_id, mission_id, lights) VALUES (:id, :mission, :lights) "
                        + "ON CONFLICT (vehicle_id, mission_id) DO UPDATE SET lights = excluded.lights")
                .param("id", id).param("mission", missionId).param("lights", lights).update();
    }

    /** Fährt es zu diesem Folgeeinsatz mit Sonderrechten? */
    public boolean queuedWithLights(long id, long missionId) {
        return db.sql("SELECT coalesce((SELECT lights FROM vehicle_queue WHERE vehicle_id = :id AND mission_id = :mission), true)")
                .param("id", id).param("mission", missionId).query(Boolean.class).single();
    }

    /** Behandlungsplatz an der Einsatzstelle, {@code null} baut ihn ab. */
    public void setPost(long id, Instant at) {
        db.sql("UPDATE vehicles SET post_at = :at, version = version + 1 WHERE id = :id").param("at", ts(at)).param("id", id).update();
    }

    public void setReserve(long id, boolean reserve) {
        db.sql("UPDATE vehicles SET reserve = :reserve, version = version + 1 WHERE id = :id").param("reserve", reserve).param("id", id).update();
    }

    /** Voralarm, {@code null} hebt ihn auf. */
    public void setPrealert(long id, Prealert prealert) {
        db.sql("UPDATE vehicles SET prealert_ready = :ready, prealert_until = :until, version = version + 1 WHERE id = :id")
                .param("ready", ts(prealert == null ? null : prealert.readyAt())).param("until", ts(prealert == null ? null : prealert.until()))
                .param("id", id).update();
    }

    public void setStandby(long id, boolean standby) {
        db.sql("UPDATE vehicles SET standby = :standby, version = version + 1 WHERE id = :id").param("standby", standby).param("id", id).update();
    }

    /** Koppelt zwei Fahrzeuge oder löst die Kopplung eines Fahrzeugs ({@code partner} null). */
    public void setPartner(long id, Long partner) {
        db.sql("UPDATE vehicles SET partner_id = :partner, version = version + 1 WHERE id = :id").param("partner", partner, java.sql.Types.BIGINT)
                .param("id", id).update();
    }

    /** Fahrzeuge einer Kaserne in Sofortbereitschaft. */
    public int countStandby(long buildingId) {
        return db.sql("SELECT count(*) FROM vehicles WHERE building_id = :id AND standby").param("id", buildingId).query(Integer.class).single();
    }

    /** Streicht genau diesen Folgeeinsatz. @return false, wenn er nicht (mehr) vorgemerkt ist */
    public boolean dequeue(long id, long missionId) {
        return db.sql("DELETE FROM vehicle_queue WHERE vehicle_id = :id AND mission_id = :mission")
                .param("id", id).param("mission", missionId).update() == 1;
    }

    public void clearQueue(long id) {
        db.sql("DELETE FROM vehicle_queue WHERE vehicle_id = :id").param("id", id).update();
    }

    /** Fahrzeuge, die nach ihrem jetzigen Einsatz oder später zu diesem fahren. */
    public List<Vehicle> followersOf(long missionId) {
        return db.sql(SELECT + "WHERE id IN (SELECT vehicle_id FROM vehicle_queue WHERE mission_id = :mission) "
                        + "ORDER BY id").param("mission", missionId).query(this::map).list();
    }

    /** Nur unter der Zeilensperre aus {@link #lock} aufrufen. */
    public void setCrew(long id, int crew, Map<String, Integer> trainings, int status) {
        db.sql("UPDATE vehicles SET crew = :crew, crew_trainings_json = :trainings::jsonb, status = :status, "
                        + "prealert_until = CASE WHEN :status = 2 THEN prealert_until END, version = version + 1 WHERE id = :id")
                .param("crew", crew).param("trainings", json.write(trainings)).param("status", status)
                .param("id", id).update();
    }

    public void setOutOfService(long id, boolean outOfService) {
        db.sql("UPDATE vehicles SET out_of_service = :out, version = version + 1 WHERE id = :id")
                .param("out", outOfService).param("id", id).update();
    }

    public void fitAirHorn(long id) {
        db.sql("UPDATE vehicles SET air_horn = true, version = version + 1 WHERE id = :id").param("id", id).update();
    }

    public void setRefits(long id, Map<Refit, Integer> refits) {
        db.sql("UPDATE vehicles SET refits_json = :refits::jsonb, version = version + 1 WHERE id = :id").param("refits", json.write(refits)).param("id", id).update();
    }

    public void setDrone(long id, boolean drone) {
        db.sql("UPDATE vehicles SET drone = :drone, version = version + 1 WHERE id = :id").param("drone", drone).param("id", id).update();
    }

    public void setDoctorPickup(long id, boolean pickup) {
        db.sql("UPDATE vehicles SET doctor_pickup = :pickup, version = version + 1 WHERE id = :id")
                .param("pickup", pickup).param("id", id).update();
    }

    /** Die Fahrt führt über ein Krankenhaus. Gleich nach {@link #tryUpdate} in derselben Transaktion aufrufen. */
    public void setDoctorDue(long id, Instant due) {
        db.sql("UPDATE vehicles SET doctor_due = :due WHERE id = :id").param("due", ts(due)).param("id", id).update();
    }

    /** Der Notarzt steigt zu. Er zählt bis zur Rückkehr auf die Wache zur Besatzung. */
    public void boardDoctor(long id) {
        db.sql("UPDATE vehicles SET crew = crew + 1, doctor_due = NULL, doctor_aboard = true, version = version + 1, "
                        + "crew_trainings_json = crew_trainings_json || jsonb_build_object(CAST(:key AS text), "
                        + "coalesce((crew_trainings_json ->> :key)::int, 0) + 1) WHERE id = :id")
                .param("key", DoctorPickup.DOCTOR).param("id", id).update();
    }

    public void setDuty(long id, DutyHours duty) {
        db.sql("UPDATE vehicles SET duty_json = :duty::jsonb, version = version + 1 WHERE id = :id")
                .param("duty", duty == null ? null : json.write(duty), Types.VARCHAR).param("id", id).update();
    }

    /** Ohne Besatzung bis zu diesem Zeitpunkt, siehe {@code PersonnelService.refresh}. */
    public void setUnavailable(long id, Instant until) {
        db.sql("UPDATE vehicles SET unavailable_until = :until, version = version + 1 WHERE id = :id")
                .param("until", ts(until)).param("id", id).update();
    }

    /** Fahrzeuge, die Teilnehmer zu diesem Lehrgang bringen oder dort warten. */
    public List<Vehicle> ofCourse(long courseId) {
        return db.sql(SELECT + "WHERE course_id = :course ORDER BY id").param("course", courseId).query(this::map).list();
    }

    /** Beginnt oder beendet eine Fahrt zur Schule. Ohne Lehrgang ist das Fahrzeug auf dem Heimweg. */
    public void setSchoolTrip(long id, boolean trip, Long courseId) {
        db.sql("UPDATE vehicles SET school_trip = :trip, course_id = :course, version = version + 1 WHERE id = :id")
                .param("trip", trip).param("course", courseId, Types.BIGINT).param("id", id).update();
    }

    /** Ordnet es einem Bereitstellungsraum zu oder mit {@code null} wieder seiner Wache. */
    public void setStaging(long id, Long stagingId) {
        db.sql("UPDATE vehicles SET staging_id = :staging, version = version + 1 WHERE id = :id")
                .param("staging", stagingId, Types.BIGINT).param("id", id).update();
    }

    public List<Vehicle> ofStaging(long stagingId) {
        return db.sql(SELECT + "WHERE staging_id = :staging ORDER BY id").param("staging", stagingId).query(this::map).list();
    }

    public void setBuilding(long id, long buildingId) {
        db.sql("UPDATE vehicles SET building_id = :building, standby = false, prealert_until = NULL, version = version + 1 WHERE id = :id")
                .param("building", buildingId).param("id", id).update();
    }

    public boolean rename(long id, long userId, String callsign) {
        return db.sql("UPDATE vehicles SET callsign = :callsign, callsign_own = true, version = version + 1 "
                        + "WHERE id = :id AND user_id = :user")
                .param("callsign", callsign).param("id", id).param("user", userId).update() == 1;
    }

    private Vehicle map(ResultSet rs, int row) throws SQLException {
        String hours = rs.getString("duty_json");
        DutyHours duty = hours == null ? null : json.read(hours, DutyHours.class);
        // Im Bereitstellungsraum gilt keine Dienstzeit, dorthin schickt es der Spieler selbst.
        Long staging = Sql.nullableLong(rs, "staging_id");
        return new Vehicle(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("building_id"), rs.getLong("type_id"),
                rs.getString("callsign"), rs.getInt("crew"), rs.getInt("status"),
                Sql.nullableLong(rs, "current_mission_id"), json.read(rs.getString("route_json"), Route.class),
                Sql.instant(rs, "depart_at"), Sql.instant(rs, "arrive_at"), rs.getDouble("lat"), rs.getDouble("lon"),
                rs.getLong("version"), json.read(rs.getString("crew_trainings_json"), COUNTS),
                rs.getBoolean("out_of_service"), List.of((Long[]) rs.getArray("next_missions").getArray()),
                Sql.instant(rs, "unavailable_until"), List.of((Long[]) rs.getArray("equipment").getArray()),
                duty, rs.getBoolean("recalled") || duty != null && staging == null && !duty.contains(Sql.now()), rs.getBoolean("doctor_pickup"),
                Sql.instant(rs, "doctor_due"), rs.getBoolean("doctor_aboard"), rs.getBoolean("air_horn"), rs.getBoolean("school_trip"),
                Sql.nullableLong(rs, "course_id"), rs.getBoolean("drone"), staging, rs.getBoolean("standby"), Sql.nullableLong(rs, "partner_id"),
                json.read(rs.getString("refits_json"), REFITS), Sql.instant(rs, "refit_until"), Sql.instant(rs, "post_at"), rs.getBoolean("reserve"), Sql.nullableLong(rs, "moving_to"),
                restock(rs), rs.getLong("odometer_m"), rs.getLong("since_service"), Sql.nullableLong(rs, "stands_in_for"), prealert(rs));
    }

    private static Prealert prealert(ResultSet rs) throws SQLException {
        Instant until = Sql.instant(rs, "prealert_until");
        return until == null || !until.isAfter(Sql.now()) ? null : new Prealert(Sql.instant(rs, "prealert_ready"), until);
    }

    private static Restock restock(ResultSet rs) throws SQLException {
        Array work = rs.getArray("restock_work");
        return work == null ? null : new Restock(Stream.of((String[]) work.getArray()).map(Work::valueOf).sorted().toList(), Sql.instant(rs, "restock_until"));
    }
}
