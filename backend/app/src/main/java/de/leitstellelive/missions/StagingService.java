package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionDeleted;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.StagingChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.LocationFinder.Location;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.staff.VolunteerCrews;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.DoctorPickup;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.StagingAreas.Area;
import de.leitstellelive.vehicles.Turnout;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bereitstellungsräume. Fahrzeuge fahren ohne Entfernungsgrenze dorthin, stehen dann auf Status 2, rücken von da zu Einsätzen aus und
 * kommen danach dorthin zurück, bis der Spieler sie heimschickt oder den Raum auflöst.
 */
@Service
public class StagingService {

    /**
     * @param sent     unterwegs zum Raum
     * @param unmanned freiwillige Wachen, bei denen zu wenige Leute kamen
     * @param rejected gerade nicht frei oder ohne Straßenverbindung dorthin
     */
    public record SendResult(List<Long> sent, List<Long> unmanned, List<Long> rejected) {
    }

    private record Trip(Vehicle vehicle, LatLon start, Route route) {
    }

    private static final String OPEN_JOB = "staging.open";
    private static final String CLOSE_JOB = "staging.close";
    private static final int MAX_VEHICLES = 100;

    private final JdbcClient db;
    private final StagingAreas areas;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final MissionService missions;
    private final BuildingService buildings;
    private final VolunteerCrews crews;
    private final Turnout turnout;
    private final Journeys journeys;
    private final Catalog catalog;
    private final LocationFinder locations;
    private final UserService users;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    StagingService(JdbcClient db, StagingAreas areas, VehicleRepository vehicles, VehicleService vehicleService, MissionService missions,
                   BuildingService buildings, VolunteerCrews crews, Turnout turnout, Journeys journeys, Catalog catalog, LocationFinder locations,
                   UserService users, GameSettings settings, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.areas = areas;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.missions = missions;
        this.buildings = buildings;
        this.crews = crews;
        this.turnout = turnout;
        this.journeys = journeys;
        this.catalog = catalog;
        this.locations = locations;
        this.users = users;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Fragt den Routing-Dienst und läuft deshalb außerhalb der Transaktion. */
    public Area create(long userId, String name, LatLon point) {
        if (!settings.getBoolean("feature.staging")) {
            throw ApiException.conflict("Bereitstellungsräume sind zurzeit abgeschaltet.");
        }
        Location place = place(point);
        return tx.execute(status -> {
            // Zwei gleichzeitige Anfragen sähen sonst beide noch einen freien Platz.
            db.sql("SELECT id FROM users WHERE id = :id FOR NO KEY UPDATE").param("id", userId).query(Long.class).single();
            long max = settings.getLong("staging.max");
            if (areas.countOf(userId) >= max) {
                throw ApiException.conflict(max == 1 ? "Du hast schon einen Bereitstellungsraum. Löse ihn zuerst auf."
                        : "Du hast schon " + max + " Bereitstellungsräume. Löse zuerst einen auf.");
            }
            long id = areas.insert(userId, null, name.trim(), place.address(), place.position(), Sql.now());
            events.publishEvent(new StagingChanged(userId, id));
            return areas.find(id).orElseThrow();
        });
    }

    /** Nächste Straße zu einem Punkt auf der Karte. */
    Location place(LatLon point) {
        return locations.at(point).orElseThrow(() -> ApiException.badRequest("Hier gibt es keine befahrbare Straße in der Nähe. "
                + "Ein Bereitstellungsraum geht nur innerhalb Deutschlands."));
    }

    @Transactional
    public Area rename(long userId, long id, String name) {
        own(areas.lock(id), userId);
        areas.rename(id, name.trim());
        events.publishEvent(new StagingChanged(userId, id));
        return areas.find(id).orElseThrow();
    }

    /** Alle Fahrzeuge kehren zu ihren Wachen zurück. Wer noch im Einsatz ist, fährt danach heim. */
    @Transactional
    public void dissolve(long userId, long id) {
        own(areas.lock(id), userId);
        close(id);
    }

    private static void own(Optional<Area> area, long userId) {
        if (area.filter(a -> !a.global() && a.userId() == userId).isEmpty()) {
            throw missing();
        }
    }

    private Area usable(Optional<Area> found, long userId) {
        Area area = found.filter(a -> a.global() ? a.open() : a.userId() == userId).orElseThrow(StagingService::missing);
        if (area.global() && users.isCopy(userId)) {
            throw ApiException.conflict("Aus einer temporären Sitzung geht es nicht zum globalen Bereitstellungsraum.");
        }
        if (area.global() && users.isPracticing(userId)) {
            throw ApiException.conflict("Aus der Übungsstadt geht es nicht zum globalen Bereitstellungsraum. Beende zuerst die Übung.");
        }
        return area;
    }

    /** Schickt eigene freie Fahrzeuge ohne Sonderrechte in den Raum, egal wie weit es ist. */
    public SendResult send(long userId, long id, Set<Long> vehicleIds) {
        if (vehicleIds.isEmpty() || vehicleIds.size() > MAX_VEHICLES) {
            throw ApiException.badRequest("Bitte wähle zwischen 1 und " + MAX_VEHICLES + " Fahrzeuge aus.");
        }
        Area area = usable(areas.find(id), userId);
        List<Vehicle> selected = vehicles.findAll(vehicleIds);
        if (selected.size() != vehicleIds.size() || selected.stream().anyMatch(v -> v.userId() != userId)) {
            throw ApiException.notFound("Mindestens ein Fahrzeug wurde nicht gefunden.");
        }
        Instant asked = Sql.now();
        List<Long> rejected = new ArrayList<>();
        List<Trip> trips = new ArrayList<>();
        Map<Journeys.Start, Optional<Route>> routes = new HashMap<>();
        for (Vehicle vehicle : selected) {
            if (!isFree(vehicle, id)) {
                rejected.add(vehicle.id());
                continue;
            }
            LatLon start = vehicle.positionAt(asked);
            routes.computeIfAbsent(new Journeys.Start(catalog.vehicleType(vehicle.typeId()), start),
                            s -> journeys.route(userId, s.type(), s.position(), area.position(), false))
                    .ifPresentOrElse(r -> trips.add(new Trip(vehicle, start, r)), () -> rejected.add(vehicle.id()));
        }
        turnout.prepare(trips.stream().map(Trip::vehicle).filter(Vehicle::atStation).toList());
        List<Long> sent = new ArrayList<>();
        List<Long> unmanned = new ArrayList<>();
        tx.executeWithoutResult(status -> {
            usable(areas.hold(id), userId);
            Set<Long> stations = trips.stream().map(t -> t.vehicle.buildingId()).collect(Collectors.toCollection(TreeSet::new));
            stations.forEach(buildings::lock);
            Set<Long> volunteers = crews.volunteers(stations);
            Instant now = Sql.now();
            Map<Long, Turnout.Delay> delays = turnout.roll(trips.stream().map(Trip::vehicle).toList(), now);
            Map<Long, List<Long>> draws = new TreeMap<>();
            // Ist der Notarzt der Wache schon unterwegs, bleibt sein Platz frei, sonst wäre das Fahrzeug voll und könnte trotzdem nicht ausrücken.
            Set<Long> withoutDoctor = new HashSet<>();
            for (Trip trip : trips) {
                Vehicle current = vehicles.lock(trip.vehicle.id()).orElse(null);
                boolean drawn = current != null && current.atStation() && volunteers.contains(current.buildingId());
                if (current == null || !isFree(current, id) || current.status() != trip.vehicle.status()
                        || current.status() == 2 && !current.position().equals(trip.vehicle.position()) || current.crew() == 0 && !drawn) {
                    rejected.add(trip.vehicle.id());
                    continue;
                }
                if (drawn && !crews.withoutAbsentDoctor(current).equals(current)) {
                    withoutDoctor.add(current.id());
                }
                Turnout.Delay delay = delays.get(current.id());
                Instant depart = delay == null ? now : now.plus(delay.untilDeparture());
                vehicles.setStaging(current.id(), id);
                vehicles.update(vehicles.find(current.id()).orElseThrow(), 1, null, trip.start, trip.route, depart,
                        depart.plusMillis(trip.route.timeMs()));
                if (drawn) {
                    draws.computeIfAbsent(current.buildingId(), k -> new ArrayList<>()).add(current.id());
                }
                sent.add(current.id());
                events.publishEvent(new VehicleChanged(userId, current.id()));
            }
            draws.forEach((station, ids) -> {
                Turnout.Delay delay = delays.get(ids.get(0));
                turnout.attend(station, now, delay, crews.draw(station, vehicles.findAll(ids).stream()
                        .map(v -> withoutDoctor.contains(v.id()) ? v.withCrew(v.crew(), withoutDoctor(v)) : v).toList(), delay != null && delay.kind() == Turnout.Kind.DUTY));
                for (Vehicle vehicle : vehicles.findAll(ids)) {
                    if (!missions.canLeave(vehicle)) {
                        missions.standDown(vehicle, now);
                        sent.remove(vehicle.id());
                        unmanned.add(vehicle.id());
                    }
                }
            });
            vehicles.findAll(sent).forEach(v -> jobs.schedule(VehicleService.ARRIVE_JOB, v.id(), v.arriveAt()));
        });
        return new SendResult(sent, unmanned, rejected);
    }

    private static Map<String, Integer> withoutDoctor(Vehicle vehicle) {
        Map<String, Integer> trainings = new HashMap<>(vehicle.trainings());
        trainings.remove(DoctorPickup.DOCTOR);
        return trainings;
    }

    private static boolean isFree(Vehicle vehicle, long areaId) {
        return vehicle.isAvailable() && vehicle.nextMissionIds().isEmpty() && !Long.valueOf(areaId).equals(vehicle.stagingId());
    }

    /** Schickt eigene Fahrzeuge aus dem Raum zurück zu ihren Wachen. */
    @Transactional
    public void recall(long userId, long id, Set<Long> vehicleIds) {
        areas.hold(id);
        List<Long> mine = vehicles.ofStaging(id).stream().filter(v -> v.userId() == userId && vehicleIds.contains(v.id())).map(Vehicle::id).toList();
        if (mine.isEmpty()) {
            throw ApiException.conflict("Diese Fahrzeuge gehören nicht mehr zu diesem Bereitstellungsraum.");
        }
        mine.forEach(v -> sendHome(v, id));
    }

    private void sendHome(long vehicleId, long areaId) {
        Vehicle vehicle = vehicles.lock(vehicleId).orElse(null);
        if (vehicle == null || !Long.valueOf(areaId).equals(vehicle.stagingId())) {
            return;
        }
        vehicles.setStaging(vehicleId, null);
        // Im Einsatz oder beim Transport ändert sich nur, wohin es danach fährt.
        if (vehicle.missionId() == null && (vehicle.status() == 1 || vehicle.status() == 2)) {
            vehicleService.release(vehicles.find(vehicleId).orElseThrow(), Sql.now());
        } else {
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        }
    }

    /** Nicht privat, sonst ginge der Aufruf aus dem Job am Proxy vorbei. */
    @Transactional
    void close(long id) {
        Area area = areas.lock(id).orElse(null);
        if (area == null) {
            return;
        }
        vehicles.ofStaging(id).forEach(v -> sendHome(v.id(), id));
        areas.delete(id);
        events.publishEvent(new StagingChanged(area.userId(), id));
    }

    /** So viele Stunden vor einer geplanten globalen Lage steht ihr Bereitstellungsraum offen, 0 = es gibt keinen. */
    long globalHours() {
        return settings.getLong("global.stagingHours");
    }

    /** Richtet den Raum für eine geplante globale Lage ein. */
    @Transactional(propagation = Propagation.MANDATORY)
    void prepare(long deploymentId, String name, Location place, Instant start) {
        Instant opens = start.minus(Duration.ofHours(globalHours()));
        long id = areas.insert(null, deploymentId, name, place.address(), place.position(), opens);
        jobs.schedule(OPEN_JOB, id, opens);
    }

    /** Die Lage ist abgesagt, gescheitert oder vorbei. Wie viele Fahrzeuge dort stehen, soll niemanden aufhalten, deshalb per Job. */
    void closeLater(Optional<Long> area) {
        area.ifPresent(id -> jobs.schedule(CLOSE_JOB, id, Sql.now()));
    }

    @EventListener
    void on(MissionFinished event) {
        if (event.global()) {
            closeLater(areas.ofMission(event.missionId()));
        }
    }

    @EventListener
    void on(MissionDeleted event) {
        closeLater(areas.ofMission(event.missionId()));
    }

    static ApiException missing() {
        return ApiException.notFound("Diesen Bereitstellungsraum gibt es nicht mehr.");
    }

    @Component
    static class OpenHandler implements JobHandler {

        private final ApplicationEventPublisher events;

        OpenHandler(ApplicationEventPublisher events) {
            this.events = events;
        }

        @Override
        public String type() {
            return OPEN_JOB;
        }

        @Override
        public Instant run(long id) {
            events.publishEvent(new StagingChanged(null, id));
            return null;
        }
    }

    @Component
    static class CloseHandler implements JobHandler {

        private final StagingService staging;

        CloseHandler(StagingService staging) {
            this.staging = staging;
        }

        @Override
        public String type() {
            return CLOSE_JOB;
        }

        @Override
        public Instant run(long id) {
            staging.close(id);
            return null;
        }
    }
}
