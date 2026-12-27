package de.leitstellelive.missions;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.Journeys;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/**
 * Verfolgungsfahrten: Sobald die erste Streife da ist, gibt der Fahrer Gas. Der Wagen fährt auf echten Straßen, die Streifen
 * fahren denselben Weg hinterher und holen ihn ein. Sind genug an ihm dran, hält er nach kurzer Zeit.
 */
@Component
class Chases {

    /** @param route Zeiten ab {@code departAt} */
    record Pursuit(Route route, Instant departAt, Instant arriveAt) {
    }

    /** So viel schneller als der flüchtende Wagen sind Streifen, bis sie ihn eingeholt haben. */
    private static final double CATCH_UP = 1.6;
    private static final long GAP_MS = 4500;
    /** Wer näher am Ziel ist, steht schon dort. */
    private static final long CLOSE_MS = 6000;
    /** Der Weg geht mit jeder Änderung des Einsatzes an alle Beteiligten. */
    private static final int MAX_POINTS = 300;
    /** So weit vom Halt gilt ein Fahrzeug als angekommen, in Metern. */
    private static final double ARRIVED = 50;
    /** Zwei Stellen so dicht beieinander sind dieselbe, in Grad. */
    private static final double SAME = 0.00003;
    private static final int LEGS = 5;
    private static final double MIN_LEG = 2500;
    private static final double MAX_LEG = 4500;
    private static final double METERS_PER_DEGREE = 111_195;

    private final RoutingClient routing;
    private final Journeys journeys;
    private final GameSettings settings;

    Chases(RoutingClient routing, Journeys journeys, GameSettings settings) {
        this.routing = routing;
        this.journeys = journeys;
        this.settings = settings;
    }

    /** Fluchtweg über mehrere zufällige Punkte, grob in eine Richtung. Leer ohne Straßen in der Nähe. */
    Optional<Route> flee(LatLon start) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double heading = random.nextDouble(2 * Math.PI);
        // Langsamer als mit Blaulicht, sonst holte ihn nie jemand ein.
        double speed = journeys.roadSpeed(true) * 0.85;
        long longest = 1000 * settings.getLong("procedure.chaseMaxSeconds");
        Route way = null;
        LatLon at = start;
        for (int leg = 0; leg < LEGS && (way == null || way.timeMs() < longest); leg++) {
            Route next = null;
            for (int attempt = 0; attempt < 4 && next == null; attempt++) {
                double bearing = heading + random.nextDouble(-1, 1) + attempt * Math.PI / 2;
                double meters = random.nextDouble(MIN_LEG, MAX_LEG);
                LatLon to = new LatLon(at.lat() + Math.cos(bearing) * meters / METERS_PER_DEGREE,
                        at.lon() + Math.sin(bearing) * meters / (METERS_PER_DEGREE * Math.cos(Math.toRadians(at.lat()))));
                next = routing.route(at, to).filter(r -> r.timeMs() > 0 && r.points().length > 1).map(r -> r.faster(speed)).orElse(null);
                heading = next == null ? heading : bearing;
            }
            if (next == null) {
                break;
            }
            way = way == null ? next : way.then(0, next);
            double[] end = next.points()[next.points().length - 1];
            at = new LatLon(end[1], end[0]);
        }
        return Optional.ofNullable(way).map(r -> (r.timeMs() > longest ? r.first(longest) : r).outline(MAX_POINTS).withEmergency(false));
    }

    /**
     * Weg eines Fahrzeugs hinter dem flüchtenden Wagen her, solange er fährt, und danach bis zu ihm. Leer, wenn es schon dort ist.
     *
     * @param from  Standort des Fahrzeugs
     * @param place Platz in der Kolonne, der erste ist 0
     * @param lights mit Blaulicht
     */
    Optional<Pursuit> pursue(Flight flight, LatLon from, int place, boolean lights, Instant now) {
        Route way = flight.route();
        double[] end = way.points()[way.points().length - 1];
        if (flight.over() && Math.hypot((end[0] - from.lon()) * Math.cos(Math.toRadians(end[1])), end[1] - from.lat()) * METERS_PER_DEGREE < ARRIVED) {
            return Optional.empty();
        }
        long driven = flight.over() ? way.timeMs() : Math.min(way.timeMs(), Math.max(0, Duration.between(flight.departAt(), now).toMillis()));
        long joined = nearest(way, from, driven);
        long lag = GAP_MS * (place + 1);
        List<double[]> points = new ArrayList<>();
        List<Long> times = new ArrayList<>();
        points.add(new double[] {from.lon(), from.lat()});
        times.add(0L);
        double[][] all = way.points();
        for (int i = 0; i < all.length; i++) {
            long due = way.times()[i];
            if (due < joined) {
                continue;
            }
            long quickest = Math.round((due - joined) / CATCH_UP);
            points.add(all[i]);
            times.add(Math.max(times.get(times.size() - 1), flight.over() ? quickest : Math.max(quickest, due + lag - driven)));
        }
        long total = times.get(times.size() - 1);
        if (flight.over() && total <= CLOSE_MS) {
            return Optional.empty();
        }
        Route route = new Route(way.distance() * (way.timeMs() - joined) / Math.max(1, way.timeMs()), total, points.toArray(double[][]::new),
                times.stream().mapToLong(t -> t).toArray(), new int[0], lights);
        return Optional.of(new Pursuit(route, now, now.plusMillis(total)));
    }

    /** Wann der Wagen an der Stelle war, die diesem Punkt am nächsten liegt. Nur bis {@code driven}, denn weiter ist er noch nicht. Kam er dort zweimal vorbei, zählt das letzte Mal. */
    private static long nearest(Route way, LatLon point, long driven) {
        double shrink = Math.cos(Math.toRadians(point.lat()));
        double best = Double.MAX_VALUE;
        long result = 0;
        for (int i = 1; i < way.points().length && way.times()[i - 1] <= driven; i++) {
            double[] a = way.points()[i - 1];
            double[] b = way.points()[i];
            double ax = (a[0] - point.lon()) * shrink;
            double ay = a[1] - point.lat();
            double dx = (b[0] - a[0]) * shrink;
            double dy = b[1] - a[1];
            double length = dx * dx + dy * dy;
            double share = length == 0 ? 0 : Math.max(0, Math.min(1, -(ax * dx + ay * dy) / length));
            double distance = Math.hypot(ax + share * dx, ay + share * dy);
            if (distance < best + SAME) {
                best = Math.min(best, distance);
                result = Math.min(driven, way.times()[i - 1] + Math.round(share * (way.times()[i] - way.times()[i - 1])));
            }
        }
        return result;
    }

    static boolean isPending(Mission mission) {
        return mission.phases().stream().anyMatch(p -> p.kind() == Phase.Kind.CHASE && !p.isDone());
    }
}
