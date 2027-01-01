package de.leitstellelive.missions;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.PatientConditions.Condition;
import de.leitstellelive.missions.PatientConditions.Course;
import de.leitstellelive.missions.PatientConditions.Measure;
import de.leitstellelive.missions.PatientConditions.Vitals;
import de.leitstellelive.missions.PersonRepository.Inmate;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.missions.PersonRepository.State;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Was der Spieler für einen Patienten entscheiden kann: Maßnahmen, Vorgehen, Reihenfolge, Telenotarzt und das Krankenhaus
 * schon während der Versorgung. Ohne Entscheidung arbeitet die Besatzung allein, das kostet nichts.
 */
@Service
public class PatientService {

    static final int MAX_SCORE = 30;
    static final int MEASURES = 2;
    private static final int MEASURE_SCORE = 5;
    private static final int COURSE_SCORE = 10;
    private static final double RIGHT_MEASURE = 0.9;
    private static final double WRONG_MEASURE = 1.1;

    /**
     * Patientenakte.
     *
     * @param findings     Befund der Besatzung, fehlt vor der Sichtung und ohne Krankheitsbild
     * @param choices      Maßnahmen zur Auswahl
     * @param right        passende Maßnahmen, erst nach der Entscheidung
     * @param bestCourse   das bessere Vorgehen, erst nach der Entscheidung
     * @param decidable    Maßnahmen und Vorgehen lassen sich jetzt festlegen
     * @param destinations mögliche Ziele, solange das Fahrzeug des Spielers die Person versorgt
     * @param teleDoctor   Preis für den Telenotarzt, fehlt, wenn er hier nicht helfen kann
     * @param mayHurry     die Person wartet und lässt sich vorziehen
     * @param rendezvous   Vorschlag, dem Notarzt entgegenzufahren, fehlt, wenn das keine Zeit spart
     */
    public record PatientFile(Person person, String findings, Vitals vitals, List<Measure> choices, List<String> right,
                              Course bestCourse, boolean decidable, List<TransportService.Destination> destinations,
                              Long teleDoctor, boolean mayHurry, RendezvousService.Offer rendezvous) {
    }

    private final PersonRepository persons;
    private final PatientConditions conditions;
    private final MissionRepository missions;
    private final MissionService missionService;
    private final TransportService transports;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final Memberships memberships;
    private final PersonCare care;
    private final EconomyService economy;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final RendezvousService rendezvous;

    PatientService(PersonRepository persons, PatientConditions conditions, MissionRepository missions, MissionService missionService,
                   TransportService transports, VehicleRepository vehicles, BuildingService buildings, Memberships memberships,
                   PersonCare care, EconomyService economy, GameSettings settings, JobService jobs, ApplicationEventPublisher events,
                   RendezvousService rendezvous) {
        this.rendezvous = rendezvous;
        this.persons = persons;
        this.conditions = conditions;
        this.missions = missions;
        this.missionService = missionService;
        this.transports = transports;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.memberships = memberships;
        this.care = care;
        this.economy = economy;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
    }

    public PatientFile file(long userId, long personId) {
        Person p = find(personId);
        Mission mission = missions.find(p.missionId()).orElseThrow(PatientService::unknown);
        requireInvolved(mission, userId);
        Condition condition = p.assessed() ? conditions.find(p.condition()) : null;
        boolean known = p.kind() == Kind.PRISONER || p.assessed();
        Vehicle own = known && p.state() == State.TREATING ? vehicles.find(p.vehicleId()).filter(v -> v.userId() == userId).orElse(null) : null;
        boolean leaves = own != null && p.needsTransport();
        return new PatientFile(p.visible(conditions), condition == null ? null : condition.findings(),
                condition == null ? null : conditions.vitals(condition, p.id(), p.age()),
                condition == null ? List.of() : conditions.choices(condition, p.id()),
                condition == null || p.measures() == null ? List.of() : condition.right(),
                condition == null || p.course() == null ? null : condition.course(),
                own != null && condition != null, leaves ? transports.destinations(userId, own, aboard(own)) : List.of(),
                canCallTeleDoctor(userId, p) ? settings.getLong("patients.teleDoctorCost") : null,
                p.state() == State.WAITING && !p.urgent() && p.assessed() && takesPart(mission, userId),
                rendezvous.offer(userId, p).orElse(null));
    }

    /** Alle, die das Fahrzeug gerade versorgt und transportieren wird. */
    private List<Person> aboard(Vehicle vehicle) {
        return java.util.stream.Stream.of(State.TREATING, State.READY).flatMap(s -> persons.allOfVehicle(vehicle.id(), s).stream())
                .filter(Person::needsTransport).toList();
    }

    /** Legt die Maßnahmen fest. Passende verkürzen die Versorgung, unpassende verlängern sie. */
    @Transactional
    public void measures(long userId, long personId, Set<String> chosen) {
        Person p = requireTreating(userId, personId);
        Condition condition = conditions.find(p.condition());
        if (condition == null || conditions.choices(condition, personId).stream().map(Measure::key).filter(chosen::contains).count() != chosen.size()
                || chosen.size() != MEASURES) {
            throw ApiException.badRequest("Bitte wähle " + MEASURES + " der angebotenen Maßnahmen.");
        }
        if (p.measures() != null) {
            throw ApiException.conflict("Die Maßnahmen stehen schon fest.");
        }
        long right = condition.right().stream().filter(chosen::contains).count();
        long wrong = chosen.size() - right;
        decide(p, String.join(",", chosen), p.course(), (int) (right - wrong) * MEASURE_SCORE,
                Math.pow(RIGHT_MEASURE, right) * Math.pow(WRONG_MEASURE, wrong));
    }

    /** Zügig los oder erst stabilisieren. */
    @Transactional
    public void course(long userId, long personId, Course course) {
        Person p = requireTreating(userId, personId);
        Condition condition = conditions.find(p.condition());
        if (condition == null || !p.needsTransport()) {
            throw ApiException.badRequest("Hier gibt es nichts zu entscheiden.");
        }
        if (p.course() != null) {
            throw ApiException.conflict("Das Vorgehen steht schon fest.");
        }
        decide(p, p.measures(), course, course == condition.course() ? COURSE_SCORE : -COURSE_SCORE, course == Course.GO ? 0.5 : 1.3);
    }

    private void decide(Person p, String measures, Course course, int score, double factor) {
        Instant now = Sql.now();
        long remaining = Math.max(0, Duration.between(now, p.treatedUntil()).toMillis());
        Instant until = now.plusMillis(Math.round(remaining * factor));
        persons.care(p.id(), measures, course, score, factor, until);
        // Der Job des früheren Endzeitpunkts läuft ins Leere.
        jobs.schedule(PersonCare.TREATED_JOB, p.id(), until);
        changed(p);
    }

    /**
     * Meldet alle Personen im Fahrzeug in einem Krankenhaus oder einer Wache mit Zellen an. Nach der Versorgung fährt es
     * ohne Sprechwunsch dorthin. Ein Bett ist damit nicht reserviert.
     *
     * @param buildingId {@code null} nimmt die Anmeldung zurück
     */
    @Transactional
    public void announce(long userId, long personId, Long buildingId) {
        Person p = requireTreating(userId, personId);
        if (!p.needsTransport()) {
            throw ApiException.badRequest("Diese Person wird nicht transportiert.");
        }
        if (buildingId != null && !transports.isDestination(userId, p, buildingId)) {
            throw ApiException.notFound("Gebäude nicht gefunden.");
        }
        persons.target(p.vehicleId(), buildingId);
        changed(p);
    }

    /** Zieht einen wartenden Patienten vor. */
    @Transactional
    public void hurry(long userId, long personId) {
        Person p = lockOpen(userId, personId);
        if (!takesPart(missions.find(p.missionId()).orElseThrow(PatientService::unknown), userId)) {
            throw ApiException.forbidden("Dafür brauchst du ein eigenes Fahrzeug an der Einsatzstelle.");
        }
        if (p.state() != State.WAITING || !p.assessed()) {
            throw ApiException.conflict("Dieser Patient wartet nicht mehr.");
        }
        persons.urgent(p.missionId(), personId);
        changed(p);
    }

    /** Ein Notarzt schaltet sich per Video zu. Für rot eingestufte Patienten muss einer vor Ort sein. */
    @Transactional
    public void teleDoctor(long userId, long personId) {
        Person p = lockOpen(userId, personId);
        if (!canCallTeleDoctor(userId, p)) {
            throw ApiException.conflict("Der Telenotarzt kann hier gerade nicht helfen.");
        }
        persons.dropDoctor(personId);
        long cost = settings.getLong("patients.teleDoctorCost");
        if (cost > 0) {
            economy.book(userId, -cost, "Telenotarzt für " + p.name(), "person", personId);
        }
        missions.addReport(p.missionId(), null, "Telenotarzt für " + p.name() + " zugeschaltet.", Sql.now());
        missionService.evaluate(p.missionId(), Sql.now());
    }

    /** Über die Reihenfolge entscheiden der Besitzer des Einsatzes und wer ein Fahrzeug vor Ort hat. */
    private boolean takesPart(Mission mission, long userId) {
        return mission.userId() == userId && !mission.global()
                || vehicles.atScene(mission.id()).stream().anyMatch(v -> v.userId() == userId);
    }

    /** Ein Notarzt vor Ort übernimmt selbst, sobald ein Fahrzeug frei ist. */
    private boolean canCallTeleDoctor(long userId, Person p) {
        List<Vehicle> present = vehicles.atScene(p.missionId()).stream().filter(v -> v.status() == 4).toList();
        return present.stream().noneMatch(v -> care.hasRole(v, PersonCare.DOCTOR)) && p.state() == State.WAITING && p.assessed() && p.condition() != null && p.severity() > 1 && p.waitsForDoctor()
                && present.stream().anyMatch(v -> v.userId() == userId && care.hasRole(v, p.role()));
    }

    /** Wer zu lange wartet, dem geht es schlechter. */
    @Transactional
    public void worsen(long personId) {
        Person known = persons.find(personId).orElse(null);
        if (known == null || missions.lock(known.missionId()).isEmpty()) {
            return;
        }
        Person p = persons.find(personId).orElseThrow();
        Instant now = Sql.now();
        // Wird die Person inzwischen versorgt, gibt es den Zeitpunkt nicht mehr.
        if (p.state() != State.WAITING || p.worsensAt() == null || p.worsensAt().isAfter(now)) {
            return;
        }
        persons.worsen(personId, -COURSE_SCORE);
        missions.addReport(p.missionId(), null, "Der Zustand von " + p.name() + " verschlechtert sich"
                + (p.severity() > 1 ? ", jetzt " + PersonCare.SEVERITIES.get(p.severity() - 2) + "." : "."), now);
        missionService.evaluate(p.missionId(), now);
    }

    /** Wer in diesem Krankenhaus oder dieser Wache liegt. */
    public List<Inmate> inmates(long userId, long buildingId) {
        if (buildings.usableBy(userId).stream().noneMatch(b -> b.id() == buildingId)) {
            throw ApiException.notFound("Gebäude nicht gefunden.");
        }
        return persons.inBuilding(buildingId, conditions);
    }

    private void changed(Person p) {
        missions.touch(p.missionId());
        events.publishEvent(new MissionUpdated(p.userId(), p.missionId()));
    }

    private Person find(long personId) {
        return persons.find(personId).orElseThrow(PatientService::unknown);
    }

    private Person lockOpen(long userId, long personId) {
        Mission mission = missions.lock(find(personId).missionId()).orElseThrow(PatientService::unknown);
        requireInvolved(mission, userId);
        return find(personId);
    }

    /** Entscheiden darf, wessen Fahrzeug die Person versorgt. */
    private Person requireTreating(long userId, long personId) {
        Person p = lockOpen(userId, personId);
        if (p.state() != State.TREATING) {
            throw ApiException.conflict("Diese Person wird gerade nicht versorgt.");
        }
        if (vehicles.find(p.vehicleId()).filter(v -> v.userId() == userId).isEmpty()) {
            throw ApiException.forbidden("Darüber entscheidet der Spieler, dessen Fahrzeug die Person versorgt.");
        }
        return p;
    }

    private void requireInvolved(Mission m, long userId) {
        if (m.isUnclear()) {
            throw unknown();
        }
        if (m.userId() == userId && !m.major() || m.global() || m.allianceId() != null
                && memberships.of(userId).filter(a -> a.allianceId() == m.allianceId()).isPresent()) {
            return;
        }
        throw unknown();
    }

    private static ApiException unknown() {
        return ApiException.notFound("Person nicht gefunden.");
    }

    @Component
    static class WorsenHandler implements JobHandler {

        private final PatientService patients;

        WorsenHandler(PatientService patients) {
            this.patients = patients;
        }

        @Override
        public String type() {
            return PersonCare.WORSEN_JOB;
        }

        @Override
        public Instant run(long personId) {
            patients.worsen(personId);
            return null;
        }
    }
}
