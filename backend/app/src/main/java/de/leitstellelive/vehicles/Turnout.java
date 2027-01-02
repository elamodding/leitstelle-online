package de.leitstellelive.vehicles;

import org.springframework.jdbc.core.simple.JdbcClient;
import java.util.HashSet;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Muster;
import de.leitstellelive.buildings.BuildingService.Responder;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.Centers;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.staff.StandbyLeaders;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ausrückzeit. Zu einer Freiwilligen Feuerwehr und einem ehrenamtlichen THW fahren die Leute erst zur Wache, ihre
 * Fahrzeuge stehen nach dem Alarm noch kurz dort. Während eines Dienstes sind schon Leute da, dann geht es schneller.
 * Hauptamtliche Kräfte sind immer auf der Wache, müssen aber auch erst zum Fahrzeug. Nur was schon unterwegs ist,
 * fährt sofort weiter.
 */
@Component
public class Turnout {

    /** Worauf ein Fahrzeug vor der Abfahrt wartet: Leute von zu Hause, Leute im Dienst, den Führungsdienst, die Wachbesatzung oder eine voralarmierte Besatzung. */
    public enum Kind {
        HOME, DUTY, WATCH, CREW, PREALERT
    }

    /**
     * @param time bis die Besatzung bereit ist
     * @param load     Aufziehen eines Abrollbehälters, erst danach fährt das Fahrzeug ab
     * @param everyone Sind alle Leute da, statt nur ein zufälliger Teil? Im Dienst und wenn eine voralarmierte Besatzung schon bereitsteht.
     */
    public record Delay(Duration time, Kind kind, Duration load, boolean everyone) {

        Delay(Duration time, Kind kind) {
            this(time, kind, Duration.ZERO, kind == Kind.DUTY);
        }

        public Duration untilDeparture() {
            return time.plus(load);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(Turnout.class);
    /** So nah an der Wache gilt ein gerade erst zurückgerufenes Fahrzeug als noch nicht ausgerückt (Grad, ~30 m). */
    private static final double AT_STATION = 0.0003;
    /** So viele verschiedene Anfahrtswege merkt sich eine Wache. Kommen mehr Leute, teilen sich einige einen Weg. */
    private static final int MAX_HOMES = 30;
    private static final int HOME_ATTEMPTS = 45;
    /** Höchstens so viele Anfahrten merkt sich eine laufende Alarmierung, die ältesten fallen zuerst weg. */
    private static final int MAX_RESPONDERS = 80;
    private static final int HOME_MIN_METERS = 350;
    private static final int HOME_MAX_METERS = 1600;
    private static final int MAX_SNAP_METERS = 250;
    private static final int MAX_POINTS = 60;
    private static final double METERS_PER_DEGREE = 111_320;
    /** Umziehen und Einsteigen, nachdem die letzte Kraft eingetroffen ist. */
    private static final long DRESSING_MS = 5000;
    /** So oft steht jemand auf dem Weg höchstens an einer roten Ampel. */
    private static final int MAX_RED = 2;
    private static final long RED_MIN_MS = 5000;
    private static final long RED_MAX_MS = 18_000;

    private final BuildingService buildings;
    private final RoutingClient routing;
    private final GameSettings settings;
    private final Catalog catalog;
    private final JdbcClient db;
    private final StandbyLeaders standby;

    Turnout(BuildingService buildings, RoutingClient routing, GameSettings settings, Catalog catalog, JdbcClient db, StandbyLeaders standby) {
        this.buildings = buildings;
        this.routing = routing;
        this.settings = settings;
        this.catalog = catalog;
        this.db = db;
        this.standby = standby;
    }

    /**
     * Legt beim ersten Alarm einer Wache fest, woher ihre Leute kommen. Fragt den Routing-Dienst und gehört deshalb
     * vor die Transaktion. Ohne Ergebnis läuft der Alarm trotzdem, nur ohne Anzeige der Anfahrt.
     */
    public void prepare(Collection<Vehicle> vehicles) {
        Set<Long> used = vehicles.stream().map(Vehicle::buildingId).collect(Collectors.toSet());
        for (Building station : stations(vehicles).values()) {
            if (!station.volunteer() || !used.contains(station.id()) || buildings.homes(station.id()) != null) {
                continue;
            }
            try {
                buildings.setHomes(station.id(), station.position(), findHomes(station.position()));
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
                    .ifPresent(r -> homes.add(r.outline(MAX_POINTS)));
        }
        return homes;
    }

    /**
     * Ausrückzeiten für eine Alarmierung. Fahrzeuge einer Wache mit Ehrenamtlichen warten gemeinsam auf ihre Leute,
     * hauptamtlich besetzte rücken einzeln aus. Das Führungsfahrzeug mit dem Führungsdienst fährt vor. Fehlt = sofort. Sperrt die Wachen, also nach den Einsätzen und vor den
     * Fahrzeugen aufrufen.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, Delay> roll(Collection<Vehicle> vehicles, Instant now) {
        Map<Long, Building> stations = stations(vehicles);
        Map<Long, Delay> result = waiting(vehicles, stations, now);
        Map<Long, List<Vehicle>> leaving = leaving(vehicles, stations, now);
        Map<Long, Double> alarms = alarmFactors(stations.values());
        for (long id : new TreeSet<>(leaving.keySet())) {
            Building station = buildings.lock(id).orElseThrow();
            Range range = range(station);
            double alarm = alarms.getOrDefault(id, 1.0);
            if (range.kind == Kind.CREW) {
                for (Vehicle vehicle : leaving.get(id)) {
                    Range own = range(station, vehicle).faster(alarm);
                    if (own.max > 0) {
                        result.put(vehicle.id(), new Delay(own.roll(), Kind.CREW));
                    }
                }
            } else {
                Delay delay = new Delay(range.roll(), range.kind);
                leaving.get(id).forEach(v -> result.put(v.id(), delay));
            }
        }
        led(stations, leaving, now).forEach(v -> result.put(v, new Delay(watch().roll(), Kind.WATCH)));
        prealerted(vehicles, now).forEach((id, rest) -> {
            Delay usual = result.get(id);
            result.put(id, new Delay(rest, Kind.PREALERT, Duration.ZERO, rest.isZero() || usual != null && usual.everyone));
        });
        Duration load = Duration.ofSeconds(settings.getLong("turnout.containerSeconds"));
        for (long id : containers(vehicles)) {
            Delay delay = result.getOrDefault(id, new Delay(Duration.ZERO, Kind.CREW));
            result.put(id, new Delay(delay.time, delay.kind, load, delay.everyone));
        }
        return result;
    }

    /** Führungsfahrzeuge, die nicht auf die Leute von zu Hause warten. */
    private Set<Long> led(Map<Long, Building> stations, Map<Long, List<Vehicle>> leaving, Instant now) {
        return standby.led(leaving.entrySet().stream().filter(e -> range(stations.get(e.getKey())).kind == Kind.HOME)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)), now);
    }

    private Range watch() {
        return range("volunteer.duty", Kind.WATCH);
    }

    /** Worauf die Leute einer Wache mit Ehrenamtlichen für diese Fahrzeuge zusammen kommen. Der Führungsdienst und voralarmierte Besatzungen warten nicht auf sie. */
    public static Delay shared(Map<Long, Delay> delays, Collection<Long> vehicles) {
        List<Delay> all = vehicles.stream().map(delays::get).filter(Objects::nonNull).toList();
        return all.stream().filter(d -> d.kind != Kind.WATCH && d.kind != Kind.PREALERT).findFirst().orElse(all.isEmpty() ? null : all.get(0));
    }

    /** Sind auf dieser Wache schon alle da? Dafür reicht ein Fahrzeug, dessen Besatzung bereitsteht, die anderen profitieren davon. */
    public static boolean everyone(Map<Long, Delay> delays, Collection<Long> vehicles) {
        return vehicles.stream().map(delays::get).anyMatch(d -> d != null && d.everyone);
    }

    /**
     * Schickt die Leute, die zu einem Alarm kommen, auf den Weg zur Wache. Wer noch zu einem früheren unterwegs ist,
     * fährt weiter. Die Wache muss gesperrt sein.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void attend(long stationId, Instant now, Delay delay, int people) {
        if (delay == null || delay.kind != Kind.HOME) {
            return;
        }
        Building station = buildings.find(stationId).orElseThrow();
        Muster running = station.muster();
        Instant ready = now.plus(delay.time);
        List<Responder> coming = new ArrayList<>(running == null ? List.of() : running.responders());
        coming.addAll(responders(buildings.homes(stationId), people, now, delay.time.toMillis() - DRESSING_MS,
                settings.getDouble("volunteer.redLights")));
        buildings.setMuster(station, new Muster(running == null ? now : running.alarmedAt(),
                running == null || ready.isAfter(running.readyAt()) ? ready : running.readyAt(),
                coming.subList(Math.max(0, coming.size() - MAX_RESPONDERS), coming.size())));
    }

    /** Verteilt die Ankünfte über die Wartezeit, die letzte Kraft trifft kurz vor dem Ausrücken ein. */
    static List<Responder> responders(List<Route> homes, int people, Instant alarm, long windowMs, double redLights) {
        if (homes == null || homes.isEmpty() || windowMs <= 0) {
            return List.of();
        }
        List<Route> order = new ArrayList<>(homes);
        Collections.shuffle(order);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        List<Responder> result = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            long arrive = (long) (windowMs * (0.5 + 0.5 * (i + 1) / people));
            long earliest = (long) (windowMs * random.nextDouble(0.05, 0.25));
            Route route = order.get(i % order.size());
            // Niemand rast: Wer es von zu Hause nicht rechtzeitig schaffen würde, war beim Alarm schon näher an der Wache.
            Route drive = lights(route, (arrive - earliest) / 2, redLights).last(arrive - earliest);
            Instant arriveAt = alarm.plusMillis(arrive);
            result.add(new Responder(drive, arriveAt.minusMillis(drive.timeMs()), arriveAt));
        }
        return result;
    }

    /**
     * Lässt eine Privatfahrt ab und zu an Kreuzungen warten. Gewürfelt wird von der Wache aus, denn vom Anfang fällt bei
     * knapper Zeit ein Stück weg.
     *
     * @param budgetMs so lange steht jemand insgesamt höchstens
     * @param share    Anteil der Kreuzungen, an denen es rot ist
     */
    static Route lights(Route route, long budgetMs, double share) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Route result = route;
        int[] junctions = route.junctions();
        int red = 0;
        for (int i = junctions.length - 1; i >= 0 && red < MAX_RED && budgetMs >= RED_MIN_MS; i--) {
            if (random.nextDouble() < share) {
                long halt = random.nextLong(RED_MIN_MS, Math.min(RED_MAX_MS, budgetMs) + 1);
                result = result.haltAt(junctions[i], halt);
                budgetMs -= halt;
                red++;
            }
        }
        return result;
    }

    /** Mittlere Ausrückzeiten für die Anzeige der Anfahrtszeit. */
    public Map<Long, Duration> expected(Collection<Vehicle> vehicles, Instant now) {
        Map<Long, Building> stations = stations(vehicles);
        Map<Long, Duration> result = new HashMap<>();
        waiting(vehicles, stations, now).forEach((id, delay) -> result.put(id, delay.time));
        Map<Long, Double> alarms = alarmFactors(stations.values());
        Map<Long, List<Vehicle>> leaving = leaving(vehicles, stations, now);
        leaving.forEach((id, group) -> {
            Building station = stations.get(id);
            double alarm = alarms.getOrDefault(id, 1.0);
            group.forEach(v -> result.put(v.id(), Duration.ofSeconds(range(station, v).faster(alarm).mean())));
        });
        led(stations, leaving, now).forEach(v -> result.put(v, Duration.ofSeconds(watch().mean())));
        result.putAll(prealerted(vehicles, now));
        Duration load = Duration.ofSeconds(settings.getLong("turnout.containerSeconds"));
        containers(vehicles).forEach(id -> result.merge(id, load, Duration::plus));
        return result;
    }

    /** So lange brauchen voralarmierte Besatzungen noch. Wer schon bereitsteht, fährt beim Alarm sofort ab. */
    private static Map<Long, Duration> prealerted(Collection<Vehicle> vehicles, Instant now) {
        return vehicles.stream().filter(v -> v.prealert() != null && v.status() == 2 && v.atStation()).collect(Collectors.toMap(Vehicle::id,
                v -> v.prealert().readyAt().isAfter(now) ? Duration.between(now, v.prealert().readyAt()) : Duration.ZERO));
    }

    /** Fahrzeuge auf der Wache, die vor der Abfahrt noch einen Abrollbehälter aufziehen. */
    private Set<Long> containers(Collection<Vehicle> vehicles) {
        List<Long> parked = vehicles.stream().filter(v -> v.status() == 2 && v.atStation()).map(Vehicle::id).toList();
        return parked.isEmpty() ? Set.of() : new HashSet<>(db.sql("SELECT e.vehicle_id FROM equipment e JOIN equipment_types t "
                + "ON t.id = e.type_id WHERE t.kind = 'CONTAINER' AND e.vehicle_id IN (:ids)").param("ids", parked)
                .query(Long.class).list());
    }

    /** Mittlere Ausrückzeit einer Wache in Sekunden, Dienste nicht mitgerechnet. */
    public int meanSeconds(Building station) {
        return (station.volunteer() ? range("volunteer.turnout", Kind.HOME) : range(station)).mean();
    }

    /** Eine gut ausgestattete Leitstelle alarmiert digital, die Besatzungen auf den Wachen sind dann schneller am Fahrzeug. Fehlt = wie sonst. */
    private static Map<Long, Double> alarmFactors(Collection<Building> own) {
        Map<Long, Double> centers = new HashMap<>();
        own.stream().filter(b -> b.control() != null && b.control().gear().turnout() > 0)
                .forEach(b -> centers.put(b.id(), 1 - b.control().gear().turnout() / 100.0));
        if (centers.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> assigned = Centers.assignments(List.copyOf(own));
        Map<Long, Double> result = new HashMap<>();
        own.stream().filter(b -> !b.volunteer() && assigned.get(b.id()) != null && centers.containsKey(assigned.get(b.id())))
                .forEach(b -> result.put(b.id(), centers.get(assigned.get(b.id()))));
        return result;
    }

    private record Range(Kind kind, long min, long max) {
        Range faster(double factor) {
            return kind == Kind.CREW ? new Range(kind, Math.round(min * factor), Math.round(max * factor)) : this;
        }

        Duration roll() {
            return Duration.ofSeconds(ThreadLocalRandom.current().nextLong(min, max + 1));
        }

        int mean() {
            return (int) (min + max) / 2;
        }
    }

    /** In einer Kaserne rückt nur ein Teil sofort aus, der Rest muss sich erst fertig machen. Rettungsflieger warten auf Alarme. */
    private Range range(Building station, Vehicle vehicle) {
        Range range = range(station);
        if (range.kind != Kind.CREW || !catalog.buildingType(station.typeId()).org().equals("bundeswehr")) {
            return range;
        }
        return vehicle.standby() || catalog.vehicleType(vehicle.typeId()).callsignGroup().equals("sar")
                ? range("turnout.standby", Kind.CREW) : range;
    }

    private Range range(Building station) {
        if (station.volunteer()) {
            return station.duty() ? range("volunteer.duty", Kind.DUTY) : range("volunteer.turnout", Kind.HOME);
        }
        return range(switch (catalog.buildingType(station.typeId()).org()) {
            case "fire" -> "turnout.fire";
            case "ems" -> "turnout.ems";
            case "police", "federal-police", "customs" -> "turnout.police";
            case "bundeswehr" -> "turnout.bundeswehr";
            default -> "turnout.other";
        }, Kind.CREW);
    }

    private Range range(String key, Kind kind) {
        long min = settings.getLong(key + "MinSeconds");
        return new Range(kind, min, Math.max(min, settings.getLong(key + "MaxSeconds")));
    }

    /** Umgeleitet oder beim Verlegen alarmiert, bevor es abgefahren ist: Der Rest der Wartezeit bleibt. Fern der Wache ist die Besatzung schon an Bord. */
    private static Map<Long, Delay> waiting(Collection<Vehicle> vehicles, Map<Long, Building> stations, Instant now) {
        Map<Long, Delay> result = new HashMap<>();
        vehicles.stream().filter(v -> (v.status() == 3 || v.status() == 1) && v.departAt() != null && v.departAt().isAfter(now))
                .filter(v -> !stations.containsKey(v.buildingId()) || near(v.positionAt(now), stations.get(v.buildingId()).position()))
                .forEach(v -> result.put(v.id(), new Delay(Duration.between(now, v.departAt()),
                        stations.containsKey(v.buildingId()) && stations.get(v.buildingId()).volunteer() ? Kind.HOME
                                : Kind.CREW)));
        return result;
    }

    /** Fahrzeuge, die noch auf ihrer Wache stehen. */
    private static Map<Long, List<Vehicle>> leaving(Collection<Vehicle> vehicles, Map<Long, Building> stations,
                                                    Instant now) {
        return vehicles.stream().filter(v -> stations.containsKey(v.buildingId()))
                .filter(v -> v.status() == 2 && v.atStation() || v.status() == 1
                        && near(v.positionAt(now), stations.get(v.buildingId()).position()))
                .collect(Collectors.groupingBy(Vehicle::buildingId));
    }

    private static boolean near(LatLon a, LatLon b) {
        return Math.abs(a.lat() - b.lat()) < AT_STATION && Math.abs(a.lon() - b.lon()) < AT_STATION;
    }

    private Map<Long, Building> stations(Collection<Vehicle> vehicles) {
        Map<Long, Building> result = new HashMap<>();
        // Alle Fahrzeuge gehören demselben Spieler.
        vehicles.stream().findFirst().ifPresent(first -> buildings.ofUser(first.userId())
                .forEach(b -> result.put(b.id(), b)));
        return result;
    }
}
