package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.PatrolsChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.PatrolRuns;
import de.leitstellelive.vehicles.PatrolRuns.PatrolRoute;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Streifenfahrten: Das Fahrzeug fährt über echte Straßen alle Punkte einer Strecke ab und danach heim. Die ganze Zeit ist
 * es im Status 1 und von dort aus alarmierbar, wo es gerade ist. Ab und zu fällt der Besatzung etwas auf.
 */
@Component
public class PatrolService implements JobHandler {

    /** Verlauf, Länge und Dauer einer Runde ohne Anfahrt. */
    public record Preview(double[][] points, long meters, long seconds) {
    }

    /** @param sent so viele Fahrzeuge sind losgefahren */
    public record Started(int sent) {
    }

    private static final String SIGHT_JOB = "patrol.sight";
    /** Fahrzeuge, die Streife fahren können. */
    public static final Set<String> ROLES = Set.of("FUSTW", "BPOL", "ZOLL", "FJG", "MOTORRAD", "ZIVIL", "WSP");
    private static final int MAX_ROUTES = 50;
    private static final int MAX_POINTS = 15;
    private static final long MAX_METERS = 400_000;
    /** An jedem Punkt schaut sich die Streife kurz um. */
    private static final long LOOK_MS = 45_000;

    private final PatrolRuns patrols;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final Journeys journeys;
    private final RoutingClient routing;
    private final LocationFinder locations;
    private final Operations operations;
    private final MissionRepository missions;
    private final GameSettings settings;
    private final JobService jobs;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;

    PatrolService(PatrolRuns patrols, VehicleRepository vehicles, BuildingService buildings, Catalog catalog, Journeys journeys, RoutingClient routing,
                  LocationFinder locations, Operations operations, MissionRepository missions, GameSettings settings, JobService jobs,
                  TransactionTemplate tx, ApplicationEventPublisher events) {
        this.patrols = patrols;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.catalog = catalog;
        this.journeys = journeys;
        this.routing = routing;
        this.locations = locations;
        this.operations = operations;
        this.missions = missions;
        this.settings = settings;
        this.jobs = jobs;
        this.tx = tx;
        this.events = events;
    }

    static boolean canPatrol(VehicleType type) {
        return !type.isAirborne() && ROLES.stream().anyMatch(type::hasRole);
    }

    /** Weg von Punkt zu Punkt und zurück zum ersten, ohne Zuschläge. */
    public Preview preview(List<LatLon> points) {
        requireEnabled();
        List<LatLon> road = onRoad(points);
        Route round = null;
        for (int i = 0; i < road.size(); i++) {
            Route next = routing.route(road.get(i), road.get((i + 1) % road.size()))
                    .orElseThrow(() -> ApiException.conflict("Zwischen zwei Punkten gibt es keine Straßenverbindung."));
            round = round == null ? next : round.then(LOOK_MS, next);
        }
        if (round.distance() > MAX_METERS) {
            throw ApiException.badRequest("Die Strecke ist zu lang, höchstens " + MAX_METERS / 1000 + " km gehen.");
        }
        return new Preview(round.outline(600).points(), Math.round(round.distance()), round.timeMs() / 1000);
    }

    private List<LatLon> onRoad(List<LatLon> points) {
        if (points.size() < 2 || points.size() > MAX_POINTS) {
            throw ApiException.badRequest("Eine Strecke hat 2 bis " + MAX_POINTS + " Punkte.");
        }
        return points.stream().map(p -> locations.at(p).map(LocationFinder.Location::position)
                .orElseThrow(() -> ApiException.conflict("Einer der Punkte liegt zu weit weg von einer Straße."))).toList();
    }

    public void save(long userId, long id, String name, List<LatLon> points) {
        // Vor der Transaktion, denn das fragt den Routing-Dienst.
        List<LatLon> road = onRoad(points);
        tx.executeWithoutResult(status -> save(userId, id, road, name));
    }

    private void save(long userId, long id, List<LatLon> road, String name) {
        if (id == 0 && patrols.ofUser(userId).routes().size() >= MAX_ROUTES) {
            throw ApiException.conflict("Mehr als " + MAX_ROUTES + " Strecken gehen nicht.");
        }
        patrols.save(userId, id, name.strip(), road);
        events.publishEvent(new PatrolsChanged(userId));
    }

    @Transactional
    public void delete(long userId, long id) {
        patrols.delete(userId, id);
        events.publishEvent(new PatrolsChanged(userId));
    }

    /** @param rounds so oft geht es im Kreis, dann heim */
    public Started start(long userId, long routeId, Set<Long> vehicleIds, int rounds) {
        requireEnabled();
        PatrolRoute patrol = patrols.route(userId, routeId).orElseThrow(() -> ApiException.notFound("Diese Strecke gibt es nicht mehr."));
        List<Vehicle> chosen = vehicles.findAll(vehicleIds).stream().filter(v -> v.userId() == userId && ready(v)).toList();
        int sent = 0;
        // Alle fahren dieselbe Runde, mehrmals. Berechnet wird jedes Stück nur einmal.
        Map<Leg, Route> legs = new HashMap<>();
        ApiException problem = null;
        for (Vehicle vehicle : chosen) {
            try {
                Route route = way(vehicle, patrol.points(), rounds, legs);
                if (Boolean.TRUE.equals(tx.execute(status -> depart(vehicle, patrol, route)))) {
                    sent++;
                }
            } catch (ApiException e) {
                problem = e;
            }
        }
        if (sent == 0 && problem != null) {
            throw problem;
        }
        if (sent == 0) {
            throw ApiException.conflict("Keins dieser Fahrzeuge ist gerade frei für eine Streifenfahrt.");
        }
        return new Started(sent);
    }

    private boolean ready(Vehicle vehicle) {
        return vehicle.isAvailable() && vehicle.stagingId() == null && !vehicle.schoolTrip() && vehicle.crew() > 0
                && vehicle.nextMissionIds().isEmpty() && canPatrol(catalog.vehicleType(vehicle.typeId()));
    }

    private record Leg(Catalog.VehicleType type, LatLon from, LatLon to) {
    }

    private Route way(Vehicle vehicle, List<LatLon> points, int rounds, Map<Leg, Route> legs) {
        List<LatLon> stops = new ArrayList<>(List.of(vehicle.positionAt(Sql.now())));
        for (int i = 0; i < rounds; i++) {
            stops.addAll(points);
        }
        stops.add(buildings.find(vehicle.buildingId()).orElseThrow().position());
        Route whole = null;
        for (int i = 1; i < stops.size(); i++) {
            if (stops.get(i).equals(stops.get(i - 1))) {
                continue;
            }
            Leg key = new Leg(catalog.typeOf(vehicle), stops.get(i - 1), stops.get(i));
            Route leg = legs.get(key);
            if (leg == null) {
                leg = journeys.route(vehicle.userId(), catalog.typeOf(vehicle), key.from, key.to, false)
                        .orElseThrow(() -> ApiException.conflict("Zu einem Punkt der Strecke führt keine Straße."));
                legs.put(key, leg);
            }
            whole = whole == null ? leg : whole.then(LOOK_MS, leg);
            if (whole.distance() > 2 * MAX_METERS) {
                break;
            }
        }
        if (whole == null || whole.distance() > 2 * MAX_METERS) {
            throw ApiException.conflict("Das wird zu weit. Fahre weniger Runden oder eine kürzere Strecke.");
        }
        return whole;
    }

    private boolean depart(Vehicle known, PatrolRoute patrol, Route route) {
        Vehicle vehicle = vehicles.lock(known.id()).orElse(null);
        if (vehicle == null || !ready(vehicle) || vehicle.version() != known.version()) {
            return false;
        }
        Instant now = Sql.now();
        Instant arrive = now.plusMillis(route.timeMs());
        vehicles.update(vehicle, 1, null, known.positionAt(now), route, now, arrive);
        patrols.begin(vehicle.id(), patrol.id(), patrol.name());
        jobs.schedule(VehicleService.ARRIVE_JOB, vehicle.id(), arrive);
        if (settings.getDouble("patrol.findMinutes") > 0) {
            jobs.replaceUnique(SIGHT_JOB, vehicle.id(), nextLook());
        }
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        events.publishEvent(new PatrolsChanged(vehicle.userId()));
        return true;
    }

    /** Bricht Streifenfahrten ab, die Fahrzeuge fahren auf kürzestem Weg heim. */
    public void stop(long userId, Set<Long> vehicleIds, VehicleService service) {
        for (Vehicle vehicle : vehicles.findAll(vehicleIds)) {
            tx.executeWithoutResult(status -> vehicles.lock(vehicle.id())
                    .filter(v -> v.userId() == userId && v.status() == 1 && patrols.find(v.id()).isPresent())
                    .ifPresent(v -> service.release(v, Sql.now())));
        }
        events.publishEvent(new PatrolsChanged(userId));
    }

    private Instant nextLook() {
        return Sql.now().plusSeconds(Math.round(60 * settings.getDouble("patrol.findMinutes") * ThreadLocalRandom.current().nextDouble(0.5, 1.5)));
    }

    @Override
    public String type() {
        return SIGHT_JOB;
    }

    /** Der Streife fällt etwas auf: Dort, wo sie gerade ist, entsteht ein kleiner Einsatz. */
    @Override
    public Instant run(long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).orElse(null);
        if (vehicle == null || patrols.find(vehicleId).isEmpty() || settings.getDouble("patrol.findMinutes") <= 0) {
            return null;
        }
        String org = catalog.vehicleType(vehicle.typeId()).org();
        locations.at(vehicle.positionAt(Sql.now())).ifPresent(place -> operations.find(vehicle.userId(), org, place.position(), place.address(),
                vehicle.callsign() + " ist das auf Streife aufgefallen."));
        return nextLook();
    }

    private void requireEnabled() {
        if (!settings.getBoolean("feature.patrols")) {
            throw ApiException.conflict("Streifenfahrten sind zurzeit abgeschaltet.");
        }
    }
}
