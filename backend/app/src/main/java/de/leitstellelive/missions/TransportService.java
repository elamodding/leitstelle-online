package de.leitstellelive.missions;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.DayNight;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.missions.PersonRepository.State;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Transport von Patienten und Gefangenen: Sprechwunsch (5), Fahrt zum Ziel (7), Übergabe (8), danach ist das
 * Fahrzeug wieder frei.
 */
@Service
public class TransportService {

    static final String HANDOVER_JOB = "person.handover";
    static final String LEAVE_JOB = "person.leave";
    /** Jedes Ziel kostet eine Abfrage beim Routing-Dienst. */
    private static final int MAX_DESTINATIONS = 15;

    /**
     * @param suitable passende Fachabteilung vorhanden (bei Gefangenen immer)
     * @param seconds  Fahrzeit, fehlt ohne Straßenverbindung
     * @param owner    eigenes Gebäude, Verbundsgebäude oder das des Einsatzbesitzers
     */
    public record Destination(long buildingId, String name, boolean suitable, int free, int capacity, Long seconds,
                              Long meters, Owner owner) {
    }

    public enum Owner { OWN, ALLIANCE, MISSION }

    /** @param credits Vergütung bei passender Fachabteilung */
    public record Options(Person person, long credits, long creditsUnsuitable, List<Destination> destinations) {
    }

    private final PersonRepository persons;
    private final MissionRepository missions;
    private final MissionService missionService;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final BuildingService buildings;
    private final Memberships memberships;
    private final Catalog catalog;
    private final RoutingClient routing;
    private final TreasuryService treasury;
    private final RadioService radio;
    private final GameSettings settings;
    private final DayNight dayNight;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    TransportService(PersonRepository persons, MissionRepository missions, MissionService missionService,
                     VehicleRepository vehicles, VehicleService vehicleService, BuildingService buildings, Memberships memberships,
                     Catalog catalog, RoutingClient routing, TreasuryService treasury, RadioService radio,
                     GameSettings settings, DayNight dayNight, JobService jobs, ApplicationEventPublisher events,
                     TransactionTemplate tx) {
        this.persons = persons;
        this.missions = missions;
        this.missionService = missionService;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.buildings = buildings;
        this.memberships = memberships;
        this.catalog = catalog;
        this.routing = routing;
        this.treasury = treasury;
        this.radio = radio;
        this.settings = settings;
        this.dayNight = dayNight;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Ende der Versorgung: vor Ort entlassen oder Sprechwunsch für den Transport. */
    @Transactional
    public void treated(long personId) {
        Person known = persons.find(personId).orElse(null);
        if (known == null || missions.lock(known.missionId()).isEmpty()) {
            return;
        }
        Person person = persons.find(personId).orElseThrow();
        Instant now = Sql.now();
        // Nach einer Unterbrechung gibt es einen neuen Endzeitpunkt mit eigenem Job, dieser hier ist dann veraltet.
        if (person.state() != State.TREATING || person.treatedUntil().isAfter(now)) {
            return;
        }
        Vehicle vehicle = vehicles.find(person.vehicleId()).orElseThrow();
        if (person.needsTransport()) {
            persons.ready(personId);
            vehicles.update(vehicle, 5, vehicle.missionId(), vehicle.positionAt(now), null, null, null);
            radio.send(vehicle.userId(), vehicle.id(), person.missionId(), 5, "Sprechwunsch: Ziel für "
                    + (person.kind() == Kind.PATIENT ? "Patiententransport" : "Gefangenentransport"));
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        } else {
            persons.leaveVehicle(personId, State.DONE);
            radio.send(vehicle.userId(), vehicle.id(), person.missionId(), 4,
                    person.name() + " vor Ort versorgt, kein Transport");
        }
        missionService.evaluate(person.missionId(), now);
    }

    /** Mögliche Ziele für ein Fahrzeug mit Sprechwunsch, die besten zuerst. */
    public Options options(long userId, long vehicleId) {
        Vehicle vehicle = requireWaiting(userId, vehicleId);
        Person person = requireReady(vehicle);
        LatLon start = vehicle.positionAt(Sql.now());
        double factor = speed(person, vehicle);
        List<Destination> destinations = places(userId, person).stream()
                .filter(b -> capacity(b, person.kind()) > 0)
                .sorted(Comparator.comparing((Building b) -> isFull(b, person.kind()))
                        .thenComparing(b -> !isSuitable(b, person))
                        .thenComparingDouble(b -> airDistance(start, b.position())))
                .limit(MAX_DESTINATIONS)
                .map(b -> {
                    RoutingClient.TravelTime time = routing.matrix(List.of(start), b.position()).get(0);
                    int capacity = capacity(b, person.kind());
                    return new Destination(b.id(), b.name(), isSuitable(b, person),
                            Math.max(0, capacity - b.occupied()), capacity,
                            time == null ? null : Math.round(time.timeMs() / factor / 1000),
                            time == null ? null : Math.round(time.distance()),
                            b.allianceId() != null ? Owner.ALLIANCE : b.userId() == userId ? Owner.OWN
                                    : Owner.MISSION);
                })
                .sorted(Comparator.comparing((Destination d) -> d.seconds() == null || d.free() == 0)
                        .thenComparing(d -> !d.suitable())
                        .thenComparing(Destination::seconds, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return new Options(person, reward(person.kind(), true), reward(person.kind(), false), destinations);
    }

    /** Eigene und Verbundsgebäude, bei freigegebenen Einsätzen auch die des Spielers, dem der Einsatz gehört. */
    private List<Building> places(long userId, Person person) {
        List<Building> result = new ArrayList<>(buildings.usableBy(userId));
        missions.find(person.missionId()).filter(m -> m.userId() != userId && !m.major())
                .ifPresent(m -> result.addAll(buildings.ofUser(m.userId())));
        return result;
    }

    /** Beantwortet den Sprechwunsch: Das Fahrzeug fährt mit der Person zum gewählten Gebäude. */
    public void depart(long userId, long vehicleId, long buildingId) {
        Vehicle known = requireWaiting(userId, vehicleId);
        Person person = requireReady(known);
        Building target = places(userId, person).stream().filter(b -> b.id() == buildingId).findFirst()
                .orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
        if (capacity(target, person.kind()) == 0) {
            throw ApiException.badRequest(person.kind() == Kind.PATIENT ? "Dort gibt es keine Betten."
                    : "Dort gibt es keine Zellen.");
        }
        LatLon start = known.positionAt(Sql.now());
        Route route = routing.route(start, target.position())
                .orElseThrow(() -> ApiException.conflict("Dorthin gibt es keine Straßenverbindung."))
                .faster(speed(person, known));
        tx.executeWithoutResult(status -> {
            // Hält die Mitgliedschaft fest, denn mit ihr endet der Zugriff auf Verbundsgebäude.
            memberships.hold(userId);
            missions.lock(person.missionId());
            Vehicle vehicle = requireWaiting(userId, vehicleId);
            if (requireReady(vehicle).id() != person.id()) {
                throw ApiException.conflict("Dieser Sprechwunsch ist bereits erledigt.");
            }
            // Zeilensperre, damit das letzte Bett nicht doppelt vergeben wird.
            Building building = buildings.lock(buildingId)
                    .orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
            if (places(userId, person).stream().noneMatch(b -> b.id() == buildingId)) {
                throw ApiException.notFound("Gebäude nicht gefunden.");
            }
            if (isFull(building, person.kind())) {
                throw ApiException.conflict(person.kind() == Kind.PATIENT ? "Dort ist kein Bett mehr frei."
                        : "Dort ist keine Zelle mehr frei.");
            }
            Instant now = Sql.now();
            Instant arrive = now.plusMillis(route.timeMs());
            persons.transport(person.id(), buildingId);
            vehicles.update(vehicle, 7, null, start, route, now, arrive);
            missions.markTransported(person.missionId(), vehicleId);
            jobs.schedule(VehicleService.ARRIVE_JOB, vehicleId, arrive);
            radio.markHandled(vehicleId);
            radio.send(userId, vehicleId, null, 7, (person.kind() == Kind.PATIENT ? "Patient" : "Gefangener")
                    + " aufgenommen, Ziel: " + building.name());
            events.publishEvent(new VehicleChanged(userId, vehicleId));
            buildings.changed(building);
            missionService.evaluate(person.missionId(), now);
        });
    }

    /** Ankunft am Transportziel (Status 7 → 8). Aufgerufen vom Ankunfts-Job. */
    @Transactional
    public void arrive(Vehicle vehicle) {
        Person person = persons.ofVehicle(vehicle.id(), State.TRANSPORT).orElseThrow();
        missions.lock(person.missionId());
        Building target = buildings.find(person.buildingId()).orElseThrow();
        vehicles.update(vehicle, 8, null, target.position(), null, null, null);
        persons.setState(person.id(), State.HANDOVER);
        jobs.schedule(HANDOVER_JOB, person.id(),
                Sql.now().plusSeconds(settings.getLong("transport.handoverSeconds")));
        radio.send(vehicle.userId(), vehicle.id(), null, 8, "Am Transportziel: " + target.name());
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        missions.touch(person.missionId());
        events.publishEvent(new MissionUpdated(person.userId(), person.missionId()));
    }

    /** Übergabe beendet: Vergütung, Bett oder Zelle belegt, Fahrzeug wieder frei. */
    @Transactional
    public void handOver(long personId) {
        Person known = persons.find(personId).orElse(null);
        Mission mission = known == null ? null : missions.lock(known.missionId()).orElse(null);
        if (mission == null) {
            return;
        }
        Person person = persons.find(personId).orElseThrow();
        if (person.state() != State.HANDOVER) {
            return;
        }
        Vehicle vehicle = vehicles.find(person.vehicleId()).orElseThrow();
        Building target = buildings.find(person.buildingId()).orElseThrow();
        Instant now = Sql.now();
        persons.leaveVehicle(personId, State.ADMITTED);
        jobs.schedule(LEAVE_JOB, personId, now.plus(Duration.ofMinutes(settings.getLong(
                person.kind() == Kind.PATIENT ? "transport.bedMinutes" : "transport.cellMinutes"))));
        vehicleService.release(vehicle, now);
        treasury.income(Map.of(vehicle.userId(),
                        "TEST".equals(mission.special()) ? 0 : reward(person.kind(), isSuitable(target, person))),
                (person.kind() == Kind.PATIENT ? "Patiententransport: " : "Gefangenentransport: ") + target.name(),
                "person", personId);
        radio.send(vehicle.userId(), vehicle.id(), null, 1, settings.text("texts.radio.handedOver"));
        missions.touch(person.missionId());
        events.publishEvent(new MissionUpdated(person.userId(), person.missionId()));
    }

    /** Bett oder Zelle wird wieder frei. */
    @Transactional
    public void leave(long personId) {
        Person person = persons.find(personId).orElse(null);
        if (person != null && person.state() == State.ADMITTED) {
            persons.setState(personId, State.DONE);
            // Mit einem aufgelösten Verbund verschwindet auch das Gebäude.
            if (person.buildingId() != null) {
                buildings.find(person.buildingId()).ifPresent(buildings::changed);
            }
        }
    }

    private Vehicle requireWaiting(long userId, long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        if (vehicle.status() != 5) {
            throw ApiException.conflict("Dieser Sprechwunsch ist bereits erledigt.");
        }
        return vehicle;
    }

    private Person requireReady(Vehicle vehicle) {
        return persons.ofVehicle(vehicle.id(), State.READY)
                .orElseThrow(() -> ApiException.conflict("Dieser Sprechwunsch ist bereits erledigt."));
    }

    /** Patienten werden mit Sonderrechten gefahren, Gefangene nicht. */
    private double speed(Person person, Vehicle vehicle) {
        double own = dayNight.speedFactor() * catalog.vehicleType(vehicle.typeId()).speedFactor();
        return person.kind() == Kind.PATIENT ? own * settings.getDouble("routing.emergencyFactor") : own;
    }

    private long reward(Kind kind, boolean suitable) {
        long credits = kind == Kind.PRISONER ? settings.getLong("economy.prisonerCredits")
                : Math.round(settings.getLong("economy.patientCredits")
                        * (suitable ? 1 : settings.getDouble("economy.wrongDepartmentFactor")));
        return missionService.reward(credits);
    }

    private static int capacity(Building building, Kind kind) {
        return kind == Kind.PATIENT ? building.beds() : building.cells();
    }

    private static boolean isFull(Building building, Kind kind) {
        return building.occupied() >= capacity(building, kind);
    }

    private static boolean isSuitable(Building building, Person person) {
        return person.department() == null || building.departments().contains(person.department());
    }

    /** Nur zur Vorauswahl, die Fahrzeit kommt immer aus dem Routing. */
    private static double airDistance(LatLon a, LatLon b) {
        double x = (b.lon() - a.lon()) * Math.cos(Math.toRadians(a.lat()));
        return Math.hypot(x, b.lat() - a.lat());
    }

    @Component
    static class TreatedHandler implements JobHandler {

        private final TransportService transports;

        TreatedHandler(TransportService transports) {
            this.transports = transports;
        }

        @Override
        public String type() {
            return PersonCare.TREATED_JOB;
        }

        @Override
        public Instant run(long personId) {
            transports.treated(personId);
            return null;
        }
    }

    @Component
    static class HandoverHandler implements JobHandler {

        private final TransportService transports;

        HandoverHandler(TransportService transports) {
            this.transports = transports;
        }

        @Override
        public String type() {
            return HANDOVER_JOB;
        }

        @Override
        public Instant run(long personId) {
            transports.handOver(personId);
            return null;
        }
    }

    @Component
    static class LeaveHandler implements JobHandler {

        private final TransportService transports;

        LeaveHandler(TransportService transports) {
            this.transports = transports;
        }

        @Override
        public String type() {
            return LEAVE_JOB;
        }

        @Override
        public Instant run(long personId) {
            transports.leave(personId);
            return null;
        }
    }
}
