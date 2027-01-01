package de.leitstellelive.clinics;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.clinics.ClinicPlan.Patient;
import de.leitstellelive.clinics.ClinicPlan.Step;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.Clinic;
import de.leitstellelive.content.Catalog.Station;
import de.leitstellelive.core.GameEvents.ClinicChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import com.fasterxml.jackson.core.type.TypeReference;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Klinikbetrieb: nimmt Patienten auf und verteilt sie auf die Bereiche. Alles läuft von selbst, der Spieler entscheidet nur, was er baut.
 * Wer einen Fall ändert, hält immer zuerst das Gebäude fest.
 */
@Service
public class ClinicService {

    /** REHAB = Anschlussreha nach einer Behandlung. */
    enum Origin { RESCUE, WALK_IN, REHAB }

    enum State { STAY, TRANSFER, LEFT }

    /**
     * @param person   Patient eines Einsatzes, solange es den Einsatz gibt
     * @param suitable passende Fachabteilung vorhanden
     * @param paid     {@code false} nach Testeinsätzen und Übungen
     * @param age      {@code null} bei Einträgen aus älteren Versionen
     */
    record Case(long id, long buildingId, Long person, String name, String diagnosis, String condition, int severity, String department,
                Origin origin, boolean transferred, State state, boolean suitable, Instant arrivedAt, Instant endsAt, Instant transferDue,
                List<Step> steps, long waited, long credits, boolean paid, Integer age) {
    }

    /** Was ein Gebäude mit allen Erweiterungen zum Klinikbetrieb beiträgt. */
    record Equipment(Map<Station, Integer> stations, int ambulances, int speed, int walkIns, int income) {

        /** Bereiche mit mindestens einem Platz. */
        Set<Station> present() {
            return stations.entrySet().stream().filter(e -> e.getValue() > 0).map(Map.Entry::getKey).collect(Collectors.toSet());
        }
    }

    /** Vor Rot, der höchsten Einstufung. */
    private static final int ANNOUNCED = 0;
    static final String FEATURE = "feature.clinics";
    private static final TypeReference<List<Step>> STEPS = new TypeReference<>() {
    };
    private static final int MAX_SPEED = 60;
    private static final int MAX_INCOME = 50;

    private final JdbcClient db;
    private final Json json;
    private final Catalog catalog;
    private final GameSettings settings;
    private final BuildingService buildings;
    private final ClinicCases cases;
    private final ClinicGroups groups;
    private final ApplicationEventPublisher events;

    ClinicService(JdbcClient db, Json json, Catalog catalog, GameSettings settings, BuildingService buildings, ClinicCases cases, ClinicGroups groups, ApplicationEventPublisher events) {
        this.groups = groups;
        this.db = db;
        this.json = json;
        this.catalog = catalog;
        this.settings = settings;
        this.buildings = buildings;
        this.cases = cases;
        this.events = events;
    }

    /**
     * Der Rettungsdienst hat jemanden übergeben.
     *
     * @param severity  {@code null} ohne Krankheitsbild, etwa bei einem Krankentransport
     * @param bedTime   übliche Liegezeit
     * @param paid      {@code false} nach Testeinsätzen und Übungen
     * @return wann der Patient voraussichtlich geht, leer ohne Klinikbetrieb
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Instant> admit(long buildingId, long personId, String name, String condition, String diagnosis, Integer severity, String department, Integer age, Duration bedTime, boolean paid) {
        if (!settings.getBoolean(FEATURE)) {
            return Optional.empty();
        }
        Building clinic = buildings.lock(buildingId).orElse(null);
        if (clinic == null || clinic.beds() == 0) {
            return Optional.empty();
        }
        Instant leaves = enter(clinic, personId, name, diagnosis == null ? "Krankentransport" : diagnosis, condition, severity == null ? 2 : severity, department, age,
                Origin.RESCUE, bedTime);
        if (!paid) {
            db.sql("UPDATE clinic_cases SET paid = false WHERE person_id = :id").param("id", personId).update();
        }
        return Optional.of(leaves);
    }

    /** Nur mit gesperrtem Gebäude. */
    Instant enter(Building clinic, Long person, String name, String diagnosis, String condition, int severity, String department, Integer age, Origin origin, Duration time) {
        return enter(clinic, person, name, diagnosis, condition, severity, department, age, origin, isSuitable(clinic, department),
                cases.steps(condition, diagnosis, seconds(clinic, time), equipment(clinic).present()));
    }

    /** Wartet hier nur auf den Krankenwagen in die Reha und braucht bis dahin keinen Bereich. */
    void awaitRehab(Building clinic, String name, ClinicCases.Rehab rehab, int severity, Integer age, Duration time) {
        enter(clinic, null, name, rehab.name(), rehab.condition(), severity, ClinicCases.REHABILITATION, age, Origin.REHAB, false,
                List.of(Step.of(Station.WARD, "Wartet auf die Fahrt in die Reha", seconds(clinic, time))));
    }

    private Instant enter(Building clinic, Long person, String name, String diagnosis, String condition, int severity, String department, Integer age, Origin origin,
                          boolean suitable, List<Step> steps) {
        Instant now = Sql.now();
        db.sql("INSERT INTO clinics (building_id) VALUES (:id) ON CONFLICT DO NOTHING").param("id", clinic.id()).update();
        long id = db.sql("""
                        INSERT INTO clinic_cases (building_id, person_id, name, diagnosis, condition_key, severity, department, age, origin, suitable, arrived_at, ends_at, steps_json)
                        VALUES (:building, :person, :name, :diagnosis, :condition, :severity, :department, :age, :origin, :suitable, :now, :now, :steps) RETURNING id""")
                .param("building", clinic.id()).param("person", person, Types.BIGINT).param("name", name).param("diagnosis", diagnosis)
                .param("condition", condition, Types.VARCHAR).param("severity", severity).param("department", department, Types.VARCHAR).param("age", age, Types.INTEGER)
                .param("origin", origin.name()).param("suitable", suitable).param("now", Sql.ts(now)).param("steps", json.write(steps)).query(Long.class).single();
        if (origin != Origin.REHAB || suitable) {
            count(clinic.id(), origin == Origin.RESCUE ? "rescue" : origin == Origin.REHAB ? "rehab" : "walk_ins", 1);
        }
        Case planned = replan(clinic, now).get(id);
        if (!suitable) {
            // Erst untersuchen, dann verlegen. Vor der Reha ist das längst geschehen.
            db.sql("UPDATE clinic_cases SET transfer_due = :due WHERE id = :id").param("due", Sql.ts(origin == Origin.REHAB ? now : planned.steps.get(0).end())).param("id", id).update();
        }
        changed(clinic, false);
        return planned.endsAt;
    }

    /** Verteilt alles neu, was noch nicht begonnen hat. Nur mit gesperrtem Gebäude. */
    Map<Long, Case> replan(Building clinic, Instant now) {
        List<Case> all = db.sql("SELECT * FROM clinic_cases WHERE building_id = :id AND state = 'STAY' ORDER BY id FOR UPDATE").param("id", clinic.id()).query(this::map).list();
        Map<Long, List<Step>> plan = plan(clinic, all, List.of(), now);
        return all.stream().map(c -> {
            List<Step> steps = plan.get(c.id);
            if (steps.equals(c.steps)) {
                return c;
            }
            Instant ends = steps.get(steps.size() - 1).end();
            long waited = ClinicPlan.waited(c.arrivedAt, steps);
            db.sql("UPDATE clinic_cases SET steps_json = :steps, ends_at = :ends, waited = :waited WHERE id = :id").param("steps", json.write(steps))
                    .param("ends", Sql.ts(ends)).param("waited", waited).param("id", c.id).update();
            return new Case(c.id, c.buildingId, c.person, c.name, c.diagnosis, c.condition, c.severity, c.department, c.origin, c.transferred, c.state,
                    c.suitable, c.arrivedAt, ends, c.transferDue, steps, waited, c.credits, c.paid, c.age);
        }).collect(Collectors.toMap(Case::id, Function.identity()));
    }

    /** Angemeldete Patienten gehen allen vor, auch solange sie noch unterwegs sind. Sie stehen mit negativer Nummer im Plan. */
    private Map<Long, List<Step>> plan(Building clinic, List<Case> present, List<Patient> more, Instant now) {
        List<Patient> expected = db.sql("SELECT id, condition_key, announced_for FROM mission_persons WHERE building_id = :id AND announced_station IS NOT NULL AND state IN ('TRANSPORT', 'HANDOVER')")
                .param("id", clinic.id()).query((rs, i) -> expected(clinic, -rs.getLong("id"), ANNOUNCED, rs.getString("condition_key"), Sql.instant(rs, "announced_for"), now)).list();
        List<Long> persons = present.stream().filter(c -> c.person != null && !c.transferred).map(Case::person).toList();
        Set<Long> announced = persons.isEmpty() ? Set.of() : Set.copyOf(db.sql("SELECT id FROM mission_persons WHERE id IN (:ids) AND announced_station IS NOT NULL")
                .param("ids", persons).query(Long.class).list());
        List<Patient> patients = Stream.of(present.stream().map(c -> new Patient(c.id, c.person != null && announced.contains(c.person) ? ANNOUNCED : c.severity, c.arrivedAt, c.steps)),
                expected.stream(), more.stream()).flatMap(Function.identity()).toList();
        return ClinicPlan.plan(patients, equipment(clinic).stations, Duration.ofMinutes(settings.getLong("clinic.maxWaitMinutes")), now);
    }

    private Patient expected(Building clinic, long id, int severity, String condition, Instant arrive, Instant now) {
        return new Patient(id, severity, arrive.isAfter(now) ? arrive : now,
                cases.steps(condition, null, seconds(clinic, Duration.ofMinutes(settings.getLong("transport.bedMinutes"))), equipment(clinic).present()));
    }

    /**
     * Kämen diese Patienten zusammen an: Ist für jeden sein Bereich frei, sobald er ihn braucht?
     *
     * @param needs Krankheitsbild und nötiger Bereich
     */
    List<Boolean> ready(Building clinic, List<Need> needs, Instant arrive) {
        Instant now = Sql.now();
        List<Patient> coming = new ArrayList<>();
        // Noch hinter allen, die schon angemeldet oder da sind.
        needs.forEach(n -> coming.add(expected(clinic, Long.MAX_VALUE - needs.size() + coming.size(), 1, n.condition, arrive, now)));
        List<Case> present = db.sql("SELECT * FROM clinic_cases WHERE building_id = :id AND state = 'STAY'").param("id", clinic.id()).query(this::map).list();
        Map<Long, List<Step>> plan = plan(clinic, present, coming, now);
        List<Boolean> result = new ArrayList<>();
        for (int i = 0; i < needs.size(); i++) {
            Instant before = coming.get(i).arrived();
            boolean free = false;
            for (Step step : plan.get(coming.get(i).id())) {
                if (step.station() == needs.get(i).station) {
                    free = !step.start().isAfter(before);
                    break;
                }
                before = step.end();
            }
            result.add(free);
        }
        return result;
    }

    record Need(String condition, Station station) {
    }

    /** Wann ein Patient aus einem Einsatz frühestens geht, leer = er ist schon entlassen oder nie aufgenommen worden. */
    public Optional<Instant> staysUntil(long personId) {
        // Während einer Verlegung steht das Ende erst nach der Ankunft fest.
        return db.sql("SELECT CASE WHEN state = 'TRANSFER' THEN greatest(ends_at, now() + interval '30 seconds') ELSE ends_at END AS ends_at FROM clinic_cases WHERE person_id = :id AND state <> 'LEFT'").param("id", personId)
                .query((rs, i) -> Sql.instant(rs, "ends_at")).optional();
    }

    /** Stationen und Zuschläge des Gebäudes mit allen fertigen Erweiterungen. */
    Equipment equipment(Building building) {
        Catalog.BuildingType type = catalog.buildingType(building.typeId());
        List<Clinic> parts = Stream.concat(Stream.of(Optional.ofNullable(type.capacity().clinic())), type.extensions().stream()
                .filter(e -> building.extensions().contains(e.key())).map(e -> Optional.ofNullable(e.clinic()))).flatMap(Optional::stream).toList();
        Map<Station, Integer> stations = new EnumMap<>(Station.class);
        parts.forEach(p -> p.stations().forEach((station, places) -> stations.merge(station, places, Integer::sum)));
        return new Equipment(stations, parts.stream().mapToInt(Clinic::ambulances).sum(), Math.min(MAX_SPEED, parts.stream().mapToInt(Clinic::speed).sum()),
                parts.stream().mapToInt(Clinic::walkIns).sum(), Math.min(MAX_INCOME, parts.stream().mapToInt(Clinic::income).sum()));
    }

    long seconds(Building clinic, Duration time) {
        return Math.max(10, time.toSeconds() * (100 - speed(clinic)) / 100);
    }

    /** Um so viel Prozent geht jede Behandlung schneller, mit dem Vorteil der Klinikgruppe. */
    int speed(Building clinic) {
        return Math.min(MAX_SPEED, equipment(clinic).speed + groups.benefit(clinic).speed());
    }

    /** Freie Plätze in der Reha. Wer schon auf dem Weg dorthin ist, zählt mit, wer nur auf die Fahrt wartet, nicht. */
    int rehabPlaces(Building clinic) {
        int places = clinic.departments().contains(ClinicCases.REHABILITATION) ? equipment(clinic).stations.getOrDefault(Station.REHAB, 0) : 0;
        return places == 0 ? 0 : places - db.sql("SELECT count(*) FROM clinic_cases c WHERE c.department = :rehab AND (c.building_id = :id AND c.state = 'STAY' AND c.suitable "
                        + "OR c.state = 'TRANSFER' AND EXISTS (SELECT 1 FROM clinic_trips t WHERE t.case_id = c.id AND t.target_id = :id AND NOT t.arrived))")
                .param("rehab", ClinicCases.REHABILITATION).param("id", clinic.id()).query(Integer.class).single();
    }

    static boolean isSuitable(Building clinic, String department) {
        return department == null || clinic.departments().contains(department);
    }

    Optional<Case> find(long id) {
        return db.sql("SELECT * FROM clinic_cases WHERE id = :id").param("id", id).query(this::map).optional();
    }

    /** @param column eine Spalte aus {@code clinic_days}, nie eine Eingabe */
    void count(long buildingId, String column, long amount) {
        if (amount != 0) {
            db.sql("INSERT INTO clinic_days (building_id, day, " + column + ") VALUES (:id, (now() AT TIME ZONE 'Europe/Berlin')::date, :amount) "
                            + "ON CONFLICT (building_id, day) DO UPDATE SET " + column + " = clinic_days." + column + " + excluded." + column)
                    .param("id", buildingId).param("amount", amount).update();
        }
    }

    void changed(Building clinic, boolean trips) {
        events.publishEvent(new ClinicChanged(clinic.id(), clinic.userId(), clinic.allianceId(), trips));
    }

    Case map(ResultSet rs, int row) throws SQLException {
        return new Case(rs.getLong("id"), rs.getLong("building_id"), Sql.nullableLong(rs, "person_id"), rs.getString("name"), rs.getString("diagnosis"),
                rs.getString("condition_key"), rs.getInt("severity"), rs.getString("department"), Origin.valueOf(rs.getString("origin")), rs.getBoolean("transferred"),
                State.valueOf(rs.getString("state")), rs.getBoolean("suitable"), Sql.instant(rs, "arrived_at"), Sql.instant(rs, "ends_at"),
                Sql.instant(rs, "transfer_due"), json.read(rs.getString("steps_json"), STEPS), rs.getLong("waited"), rs.getLong("credits"), rs.getBoolean("paid"),
                rs.getObject("age", Integer.class));
    }
}
