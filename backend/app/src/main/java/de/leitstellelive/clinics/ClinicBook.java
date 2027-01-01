package de.leitstellelive.clinics;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.clinics.ClinicDesk.Closure;
import de.leitstellelive.clinics.ClinicPlan.Step;
import de.leitstellelive.clinics.ClinicService.Case;
import de.leitstellelive.clinics.ClinicService.Equipment;
import de.leitstellelive.clinics.ClinicService.Origin;
import de.leitstellelive.clinics.ClinicService.State;
import de.leitstellelive.content.Catalog.Station;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.Route;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Was der Spieler von seinen Kliniken sieht. */
@Service
class ClinicBook {

    private static final int DISCHARGED = 30;
    private static final int DAYS = 14;
    /** So lang ist die Schlange, ab der ein Bereich als Engpass gilt. */
    private static final int QUEUE = 2;

    /**
     * @param beds      Betten für Patienten aus Einsätzen
     * @param patients  alle, die gerade behandelt werden
     * @param waiting   so viele davon warten auf einen Bereich
     * @param shortages Bereiche, vor denen es sich staut
     * @param pending   Einnahmen bis zur nächsten Abrechnung
     * @param trips     unterwegs für diese Klinik
     * @param closure   {@code null}, solange die Klinik Notfälle annimmt
     * @param mayClose  darf der Spieler sie ab- und anmelden?
     * @param group     Name der Klinikgruppe, {@code null} ohne
     * @param mayManage darf der Spieler sie in eine Klinikgruppe aufnehmen?
     */
    record Overview(long id, String name, boolean alliance, int rating, int beds, int occupied, int patients, int waiting, List<Station> shortages, long pending,
                    Instant settleAt, List<Trip> trips, Closure closure, boolean mayClose, String group, boolean mayManage) {
    }

    /** @param back Rückfahrt ohne Patient */
    record Trip(long id, long from, String fromName, long to, String toName, String patient, Route route, Instant departAt, Instant arriveAt, boolean back) {
    }

    /** @param places {@code null} = immer Platz */
    record Room(Station station, String label, Integer places, int busy, int waiting) {
    }

    /** @param room einspringender Bereich, nur wenn es ein anderer ist */
    record View(String station, String room, String text, Instant start, Instant end) {
    }

    record Patient(long id, String name, String diagnosis, int severity, String department, Origin origin, boolean transferred, boolean suitable, Instant arrivedAt,
                   Instant endsAt, long waited, long credits, List<View> steps, Integer age) {
    }

    /** @param vehicle Rufname des Rettungsmittels @param room angemeldet und frei gehalten */
    record Incoming(long id, String name, Integer severity, String department, String vehicle, Instant arriveAt, Integer age, String room) {
    }

    record Day(LocalDate day, int rescue, int walkIns, int transfersIn, int transfersOut, int discharged, int operations, int births, long waited, long credits, int rehab) {
    }

    record Diagnosis(String name, int count) {
    }

    /** @param missing Fachabteilungen, die Patienten der letzten Tage gebraucht hätten */
    record Detail(Overview overview, int ambulances, int speed, int walkIns, int income, List<Room> rooms, List<Incoming> incoming, List<Patient> patients, List<Patient> discharged,
                  List<Day> days, List<Diagnosis> diagnoses, List<Diagnosis> missing) {
    }

    private final JdbcClient db;
    private final Json json;
    private final BuildingService buildings;
    private final ClinicService clinics;
    private final ClinicDesk desk;
    private final ClinicGroups groups;

    ClinicBook(JdbcClient db, Json json, BuildingService buildings, ClinicService clinics, ClinicDesk desk, ClinicGroups groups) {
        this.groups = groups;
        this.desk = desk;
        this.db = db;
        this.json = json;
        this.buildings = buildings;
        this.clinics = clinics;
    }

    /** Eigene Kliniken und die des Verbunds. */
    List<Overview> of(long userId) {
        List<Building> found = visible(userId);
        if (found.isEmpty()) {
            return List.of();
        }
        Instant now = Sql.now();
        List<Long> ids = found.stream().map(Building::id).toList();
        Map<Long, List<Case>> cases = db.sql("SELECT * FROM clinic_cases WHERE building_id IN (:ids) AND state = 'STAY'").param("ids", ids).query(clinics::map).list()
                .stream().collect(Collectors.groupingBy(Case::buildingId));
        List<Trip> trips = trips(ids);
        Map<Long, Row> rows = rows(ids);
        Map<Long, Closure> closed = desk.closures(ids);
        Set<Long> manageable = groups.manageable(userId, found);
        return found.stream().map(b -> overview(manageable.contains(b.id()), closed.get(b.id()), b, rows.get(b.id()), cases.getOrDefault(b.id(), List.of()), trips.stream().filter(t -> t.from == b.id() || t.to == b.id() && !t.back).toList(), now)).toList();
    }

    Detail detail(long userId, long buildingId) {
        Building clinic = visible(userId).stream().filter(b -> b.id() == buildingId).findFirst().orElseThrow(() -> ApiException.notFound("Diese Klinik gibt es nicht."));
        Instant now = Sql.now();
        List<Case> cases = db.sql("SELECT * FROM clinic_cases WHERE building_id = :id AND state = 'STAY' ORDER BY ends_at, id").param("id", buildingId).query(clinics::map).list();
        Equipment equipment = clinics.equipment(clinic);
        List<Patient> discharged = db.sql("SELECT * FROM clinic_cases WHERE building_id = :id AND state = 'LEFT' ORDER BY ends_at DESC, id DESC LIMIT :limit")
                .param("id", buildingId).param("limit", DISCHARGED).query(clinics::map).list().stream().map(ClinicBook::patient).toList();
        return new Detail(overview(!groups.manageable(userId, List.of(clinic)).isEmpty(), desk.closures(List.of(buildingId)).get(buildingId), clinic, rows(List.of(buildingId)).get(buildingId), cases, trips(List.of(buildingId)).stream().filter(t -> t.from == buildingId || !t.back).toList(), now), equipment.ambulances(), clinics.speed(clinic),
                equipment.walkIns() + groups.benefit(clinic).walkIns(), equipment.income(), rooms(equipment, cases, now), incoming(buildingId), cases.stream().map(ClinicBook::patient).toList(), discharged, days(buildingId),
                counted("diagnosis", "", buildingId), counted("department", " AND NOT suitable", buildingId));
    }

    private List<Building> visible(long userId) {
        return buildings.usableBy(userId).stream().filter(b -> b.beds() > 0).toList();
    }

    private record Row(double rating, long pending, Instant settleAt, String group) {
    }

    private Map<Long, Row> rows(List<Long> ids) {
        Map<Long, Row> result = new HashMap<>();
        db.sql("SELECT c.building_id, c.rating, c.pending, c.settle_at, g.name FROM clinics c LEFT JOIN clinic_groups g ON g.id = c.group_id WHERE c.building_id IN (:ids)").param("ids", ids)
                .query(rs -> {
                    result.put(rs.getLong(1), new Row(rs.getDouble(2), rs.getLong(3), Sql.instant(rs, "settle_at"), rs.getString(5)));
                });
        return result;
    }

    private Overview overview(boolean mayManage, Closure closure, Building b, Row known, List<Case> cases, List<Trip> trips, Instant now) {
        Row row = known == null ? new Row(70, 0, null, null) : known;
        List<Room> rooms = rooms(clinics.equipment(b), cases, now);
        return new Overview(b.id(), b.name(), b.allianceId() != null, (int) Math.round(row.rating), b.beds(), b.occupied(), cases.size(), rooms.stream().mapToInt(Room::waiting).sum(),
                rooms.stream().filter(r -> r.waiting >= QUEUE && r.waiting > r.places / 2).map(Room::station).toList(), row.pending, row.settleAt, trips, closure, mayManage && desk.enabled(), row.group, mayManage);
    }

    /** Bereiche ohne Plätze fehlen, sie werden von anderen vertreten. */
    private static List<Room> rooms(Equipment equipment, Collection<Case> cases, Instant now) {
        Map<Station, Long> busy = cases.stream().flatMap(c -> c.steps().stream()).filter(s -> s.begun(now) && s.end().isAfter(now)).collect(Collectors.groupingBy(Step::room, Collectors.counting()));
        Map<Station, Long> waiting = cases.stream().flatMap(c -> waitingFor(c, now).stream()).collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
        List<Room> result = new ArrayList<>();
        for (Station station : Station.values()) {
            int places = equipment.stations().getOrDefault(station, 0);
            if (places > 0 || station == Station.WARD) {
                result.add(new Room(station, station.label(), station == Station.WARD ? null : places, busy.getOrDefault(station, 0L).intValue(), waiting.getOrDefault(station, 0L).intValue()));
            }
        }
        return result;
    }

    /** Wer gerade nirgends behandelt wird, wartet auf seinen nächsten Schritt. */
    private static List<Station> waitingFor(Case c, Instant now) {
        return c.steps().stream().anyMatch(s -> s.begun(now) && s.end().isAfter(now)) ? List.of()
                : c.steps().stream().filter(s -> !s.begun(now)).findFirst().map(Step::room).stream().toList();
    }

    private static Patient patient(Case c) {
        return new Patient(c.id(), c.name(), c.diagnosis(), c.severity(), c.department(), c.origin(), c.transferred(), c.suitable(), c.arrivedAt(), c.endsAt(), c.waited(), c.credits(),
                c.steps().stream().map(s -> new View(s.station().label(), s.substituted() ? s.room().label() : null, s.text(), s.start(), s.end())).toList(), c.age());
    }

    private List<Trip> trips(List<Long> ids) {
        return db.sql("""
                        SELECT t.*, f.name AS from_name, z.name AS to_name, c.name AS patient FROM clinic_trips t
                        JOIN buildings f ON f.id = t.building_id JOIN buildings z ON z.id = t.target_id JOIN clinic_cases c ON c.id = t.case_id
                        WHERE t.building_id IN (:ids) OR t.target_id IN (:ids) ORDER BY t.id""").param("ids", ids)
                .query((rs, i) -> {
                    boolean back = rs.getBoolean("arrived");
                    Route route = json.read(rs.getString("route_json"), Route.class);
                    Instant arrive = Sql.instant(rs, "arrive_at");
                    return new Trip(rs.getLong("id"), rs.getLong("building_id"), rs.getString("from_name"), rs.getLong("target_id"), rs.getString("to_name"),
                            back ? null : rs.getString("patient"), back ? ClinicOperations.reversed(route) : route,
                            back ? arrive.plus(ClinicOperations.HANDOVER) : Sql.instant(rs, "depart_at"), back ? Sql.instant(rs, "back_at") : arrive, back);
                }).list();
    }

    private List<Incoming> incoming(long buildingId) {
        return db.sql("""
                        SELECT p.id, p.name, p.age, p.severity, p.department, p.announced_station, v.callsign AS vehicle, v.arrive_at FROM mission_persons p LEFT JOIN vehicles v ON v.id = p.vehicle_id
                        WHERE p.building_id = :id AND p.state IN ('TRANSPORT', 'HANDOVER') ORDER BY v.arrive_at NULLS FIRST, p.id""").param("id", buildingId)
                .query((rs, i) -> new Incoming(rs.getLong("id"), rs.getString("name"), rs.getObject("severity", Integer.class), rs.getString("department"), rs.getString("vehicle"),
                        Sql.instant(rs, "arrive_at"), rs.getObject("age", Integer.class),
                        rs.getString("announced_station") == null ? null : Station.valueOf(rs.getString("announced_station")).label())).list();
    }

    private List<Day> days(long buildingId) {
        return db.sql("SELECT * FROM clinic_days WHERE building_id = :id AND day > (now() AT TIME ZONE 'Europe/Berlin')::date - :days ORDER BY day").param("id", buildingId).param("days", DAYS)
                .query((rs, i) -> new Day(rs.getObject("day", LocalDate.class), rs.getInt("rescue"), rs.getInt("walk_ins"), rs.getInt("transfers_in"), rs.getInt("transfers_out"),
                        rs.getInt("discharged"), rs.getInt("operations"), rs.getInt("births"), rs.getLong("waited"), rs.getLong("credits"), rs.getInt("rehab"))).list();
    }

    private List<Diagnosis> counted(String column, String filter, long buildingId) {
        return db.sql("SELECT " + column + ", count(*) FROM clinic_cases WHERE building_id = :id AND " + column + " IS NOT NULL" + filter + " GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 6")
                .param("id", buildingId).query((rs, i) -> new Diagnosis(rs.getString(1), rs.getInt(2))).list();
    }
}
