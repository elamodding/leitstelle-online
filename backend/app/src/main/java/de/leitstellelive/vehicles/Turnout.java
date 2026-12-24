package de.leitstellelive.vehicles;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Muster;
import de.leitstellelive.buildings.BuildingService.Responder;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ausrückzeit: Zu einer Freiwilligen Feuerwehr fahren die Leute erst zur Wache, ihre Fahrzeuge stehen nach dem Alarm
 * noch kurz dort. Während eines Dienstes sind schon Leute da, dann geht es schneller. Eine Berufsfeuerwehr rückt
 * sofort aus, ebenso jedes Fahrzeug, das schon unterwegs ist.
 */
@Component
public class Turnout {

    /** @param duty die Kräfte sind wegen eines Dienstes schon auf der Wache */
    public record Delay(Duration time, boolean duty) {
    }

    private static final Logger log = LoggerFactory.getLogger(Turnout.class);
    /** So nah an der Wache gilt ein gerade erst zurückgerufenes Fahrzeug als noch nicht ausgerückt (Grad, ~30 m). */
    private static final double AT_STATION = 0.0003;
    /** Höchstens so viele Anfahrten sind auf der Karte zu sehen. */
    private static final int MAX_HOMES = 8;
    private static final int HOME_ATTEMPTS = 14;
    private static final int HOME_MIN_METERS = 350;
    private static final int HOME_MAX_METERS = 1600;
    private static final int MAX_SNAP_METERS = 250;
    private static final int MAX_POINTS = 60;
    private static final double METERS_PER_DEGREE = 111_320;
    /** Umziehen und Einsteigen, nachdem die letzte Kraft eingetroffen ist. */
    private static final long DRESSING_MS = 5000;

    private final BuildingService buildings;
    private final RoutingClient routing;
    private final GameSettings settings;

    Turnout(BuildingService buildings, RoutingClient routing, GameSettings settings) {
        this.buildings = buildings;
        this.routing = routing;
        this.settings = settings;
    }

    /**
     * Legt beim ersten Alarm einer Wache fest, woher ihre Leute kommen. Fragt den Routing-Dienst und gehört deshalb
     * vor die Transaktion. Ohne Ergebnis läuft der Alarm trotzdem, nur ohne Anzeige der Anfahrt.
     */
    public void prepare(Collection<Vehicle> vehicles) {
        for (Building station : volunteerStations(vehicles).values()) {
            if (buildings.homes(station.id()) != null) {
                continue;
            }
            try {
                buildings.setHomes(station.id(), findHomes(station.position()));
            } catch (ApiException e) {
                log.warn("Anfahrtswege der Wache {} sind gerade nicht berechenbar: {}", station.id(), e.getMessage());
            }
        }
    }

    private List<Route> findHomes(LatLon station) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        List<Route> homes = new ArrayList<>();
        for (int i = 0; i < HOME_ATTEMPTS && homes.size() < MAX_HOMES; i++) {
            double angle = random.nextDouble(2 * Math.PI);
            double meters = random.nextDouble(HOME_MIN_METERS, HOME_MAX_METERS);
            LatLon near = new LatLon(station.lat() + Math.cos(angle) * meters / METERS_PER_DEGREE,
                    station.lon() + Math.sin(angle) * meters
                            / (METERS_PER_DEGREE * Math.cos(Math.toRadians(station.lat()))));
            routing.snap(near).filter(s -> s.distance() <= MAX_SNAP_METERS)
                    .flatMap(s -> routing.route(new LatLon(s.lat(), s.lon()), station))
                    // Große Umwege, etwa über einen Fluss, nimmt niemand für den Dienst in Kauf.
                    .filter(r -> r.timeMs() > 0 && r.distance() <= 3 * HOME_MAX_METERS)
                    .ifPresent(r -> homes.add(r.thinned(MAX_POINTS)));
        }
        return homes;
    }

    /**
     * Ausrückzeiten für eine Alarmierung. Alle Fahrzeuge einer Wache rücken zusammen aus, und wer während der Anfahrt
     * dazukommt, wartet nur noch deren Rest ab. Fehlt = sofort. Sperrt die Wachen, also nach den Einsätzen und vor
     * den Fahrzeugen aufrufen.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, Delay> roll(Collection<Vehicle> vehicles, Instant now) {
        Map<Long, Building> stations = volunteerStations(vehicles);
        Map<Long, Delay> result = waiting(vehicles, now);
        Map<Long, List<Vehicle>> leaving = leaving(vehicles, stations, now);
        for (long id : new TreeSet<>(leaving.keySet())) {
            Building station = buildings.lock(id).orElseThrow();
            Delay delay;
            if (station.muster() != null) {
                delay = new Delay(Duration.between(now, station.muster().readyAt()), false);
            } else {
                String kind = station.duty() ? "duty" : "turnout";
                long min = settings.getLong("volunteer." + kind + "MinSeconds");
                long max = Math.max(min, settings.getLong("volunteer." + kind + "MaxSeconds"));
                delay = new Delay(Duration.ofSeconds(ThreadLocalRandom.current().nextLong(min, max + 1)),
                        station.duty());
                if (!station.duty()) {
                    int people = leaving.get(id).stream().mapToInt(Vehicle::crew).sum();
                    buildings.setMuster(station, new Muster(now, now.plus(delay.time),
                            responders(buildings.homes(id), people, now, delay.time.toMillis() - DRESSING_MS)));
                }
            }
            leaving.get(id).forEach(v -> result.put(v.id(), delay));
        }
        return result;
    }

    /** Zeigt bei einem neuen Alarm nur so viele Leute auf der Anfahrt, wie auch kommen. Die Wache muss gesperrt sein. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void attend(long stationId, Instant alarmedAt, int people) {
        Building station = buildings.find(stationId).orElseThrow();
        Muster muster = station.muster();
        if (muster != null && muster.alarmedAt().equals(alarmedAt) && muster.responders().size() > people) {
            buildings.setMuster(station, new Muster(alarmedAt, muster.readyAt(), muster.responders().subList(0, people)));
        }
    }

    /** Verteilt die Ankünfte über die Wartezeit, die letzte Kraft trifft kurz vor dem Ausrücken ein. */
    static List<Responder> responders(List<Route> homes, int people, Instant alarm, long windowMs) {
        if (homes == null || windowMs <= 0) {
            return List.of();
        }
        List<Route> order = new ArrayList<>(homes);
        Collections.shuffle(order);
        int count = Math.min(order.size(), people);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        List<Responder> result = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long arrive = (long) (windowMs * (0.5 + 0.5 * (i + 1) / count));
            long earliest = (long) (windowMs * random.nextDouble(0.05, 0.25));
            Route route = order.get(i);
            // Wer weit weg wohnt, fährt zügiger, damit die Ankunft zur Ausrückzeit passt.
            Route drive = route.faster(Math.max(1, (double) route.timeMs() / (arrive - earliest)));
            Instant arriveAt = alarm.plusMillis(arrive);
            result.add(new Responder(drive, arriveAt.minusMillis(drive.timeMs()), arriveAt));
        }
        return result;
    }

    /** Mittlere Ausrückzeiten für die Anzeige der Anfahrtszeit. */
    public Map<Long, Duration> expected(Collection<Vehicle> vehicles, Instant now) {
        Map<Long, Building> stations = volunteerStations(vehicles);
        Map<Long, Duration> result = new HashMap<>();
        waiting(vehicles, now).forEach((id, delay) -> result.put(id, delay.time));
        leaving(vehicles, stations, now).forEach((id, group) -> {
            Building station = stations.get(id);
            Duration time = station.muster() != null ? Duration.between(now, station.muster().readyAt())
                    : Duration.ofSeconds(mean(station.duty() ? "duty" : "turnout"));
            group.forEach(v -> result.put(v.id(), time));
        });
        return result;
    }

    public int meanSeconds() {
        return mean("turnout");
    }

    private int mean(String kind) {
        long min = settings.getLong("volunteer." + kind + "MinSeconds");
        return (int) (min + Math.max(min, settings.getLong("volunteer." + kind + "MaxSeconds"))) / 2;
    }

    /** Umgeleitet oder beim Verlegen alarmiert, während die Leute noch zur Wache fahren: Der Rest der Wartezeit bleibt. */
    private static Map<Long, Delay> waiting(Collection<Vehicle> vehicles, Instant now) {
        Map<Long, Delay> result = new HashMap<>();
        vehicles.stream().filter(v -> (v.status() == 3 || v.status() == 1) && v.departAt() != null && v.departAt().isAfter(now))
                .forEach(v -> result.put(v.id(), new Delay(Duration.between(now, v.departAt()), false)));
        return result;
    }

    /** Fahrzeuge, die noch auf ihrer Wache stehen. */
    private static Map<Long, List<Vehicle>> leaving(Collection<Vehicle> vehicles, Map<Long, Building> stations,
                                                    Instant now) {
        return vehicles.stream().filter(v -> stations.containsKey(v.buildingId()))
                .filter(v -> v.status() == 2 || v.status() == 1
                        && near(v.positionAt(now), stations.get(v.buildingId()).position()))
                .collect(Collectors.groupingBy(Vehicle::buildingId));
    }

    private static boolean near(LatLon a, LatLon b) {
        return Math.abs(a.lat() - b.lat()) < AT_STATION && Math.abs(a.lon() - b.lon()) < AT_STATION;
    }

    private Map<Long, Building> volunteerStations(Collection<Vehicle> vehicles) {
        Map<Long, Building> result = new HashMap<>();
        // Alle Fahrzeuge gehören demselben Spieler.
        vehicles.stream().findFirst().ifPresent(first -> buildings.ofUser(first.userId()).stream()
                .filter(Building::volunteer).forEach(b -> result.put(b.id(), b)));
        return result;
    }
}
