package de.leitstellelive.vehicles;

import de.leitstellelive.core.DayNight;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.Route;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiPredicate;
import java.util.function.LongSupplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Rote Ampeln für Fahrzeuge ohne Blaulicht. Die Standorte stammen aus OpenStreetMap. Solange die Ortsdaten noch keine kennen,
 * gilt ein Teil der Kreuzungen als beampelt.
 */
@Component
public class TrafficLights {

    /** Kantenlänge einer Rasterzelle in Grad Breite, gut 33 Meter. Gesucht wird auch in den Nachbarzellen. */
    private static final double CELL = 0.0003;
    private static final double STEP_METERS = 25;
    /** Dichter beieinander gehören Ampeln zur selben Kreuzung. */
    private static final double SAME_CROSSING = 120;
    /** Schneller fährt auf einer Straße mit Ampeln niemand, dort führt die Autobahn nur an einer vorbei. */
    private static final double MAX_KMH = 85;
    /** Ohne Ortsdaten: Anteil der Kreuzungen mit Ampel. */
    private static final double GUESSED = 0.4;
    private static final long SHORTEST_MS = 5000;
    /** Mehr als diesen Anteil der Fahrzeit steht niemand vor roten Ampeln. */
    private static final double MOST_WAITING = 0.2;
    /** Etwa so viele Sekunden fährt man in der Stadt von einer Ampel zur nächsten. */
    private static final double SECONDS_BETWEEN = 60;
    private static final long KEEP_MS = 6 * 3_600_000L;
    private static final long RETRY_MS = 600_000;

    private final JdbcClient db;
    private final GameSettings settings;
    private final DayNight dayNight;
    private volatile long[] cells = new long[0];
    private volatile long loadUntil;

    TrafficLights(JdbcClient db, GameSettings settings, DayNight dayNight) {
        this.dayNight = dayNight;
        this.db = db;
        this.settings = settings;
    }

    /** Dieselbe Fahrt mit den Wartezeiten an roten Ampeln. */
    public Route through(Route route) {
        double red = red();
        long longest = settings.getLong("traffic.redLightSeconds") * 1000;
        if (red <= 0 || longest <= 0 || route.timeMs() <= 0) {
            return route;
        }
        long[] known = known();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        long most = Math.max(longest, Math.round(route.timeMs() * MOST_WAITING));
        long[] waited = {0};
        LongSupplier halt = () -> {
            long pause = random.nextDouble() >= red ? 0 : random.nextLong(Math.min(SHORTEST_MS, longest), longest + 1);
            pause = waited[0] + pause > most ? 0 : pause;
            waited[0] += pause;
            return pause;
        };
        return known.length == 0 ? atJunctions(route, () -> random.nextDouble() < GUESSED ? halt.getAsLong() : 0)
                : along(route, (lat, lon) -> near(known, lat, lon), halt);
    }

    /** Nachts sind viele Ampeln aus oder springen sofort um. */
    private double red() {
        return settings.getDouble("traffic.redLightShare") / 100 * (dayNight.isNight() ? 0.5 : 1);
    }

    /** So viel länger dauert eine Fahrt durch die Stadt im Schnitt, weil Ampeln rot sind. */
    double usualShare() {
        return Math.min(MOST_WAITING, red() * settings.getLong("traffic.redLightSeconds") / 2 / SECONDS_BETWEEN);
    }

    private long[] known() {
        if (System.currentTimeMillis() > loadUntil) {
            synchronized (this) {
                if (System.currentTimeMillis() > loadUntil) {
                    cells = db.sql("SELECT ST_Y(geom::geometry), ST_X(geom::geometry) FROM pois WHERE kind = 'SIGNAL'")
                            .query((rs, i) -> cell(rs.getDouble(1), rs.getDouble(2))).list().stream().mapToLong(c -> c).distinct().sorted().toArray();
                    loadUntil = System.currentTimeMillis() + (cells.length == 0 ? RETRY_MS : KEEP_MS);
                }
            }
        }
        return cells;
    }

    private static long cell(double lat, double lon) {
        return Math.round(lat / CELL) * 10_000_000L + Math.round(lon / CELL);
    }

    private static boolean near(long[] known, double lat, double lon) {
        for (int y = -1; y <= 1; y++) {
            long row = cell(lat + y * CELL, lon);
            for (int x = -1; x <= 1; x++) {
                if (Arrays.binarySearch(known, row + x) >= 0) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Geht den Weg ab und hält an, wo eine Ampel steht und Rot zeigt. */
    static Route along(Route route, BiPredicate<Double, Double> signal, LongSupplier halt) {
        double[][] p = route.points();
        long[] t = route.times();
        List<double[]> points = new ArrayList<>(List.of(p[0]));
        List<Long> times = new ArrayList<>(List.of(0L));
        int[] moved = new int[p.length];
        long waited = 0;
        // Gleich hinter der Ausfahrt hält noch niemand.
        double since = 0;
        for (int i = 1; i < p.length; i++) {
            double meters = Math.hypot((p[i][1] - p[i - 1][1]) * 111_195, (p[i][0] - p[i - 1][0]) * 111_195 * Math.cos(Math.toRadians(p[i][1])));
            long millis = t[i] - t[i - 1];
            int steps = (int) Math.ceil(meters / STEP_METERS);
            boolean slow = millis > 0 && meters / millis * 3600 <= MAX_KMH;
            for (int s = 1; s <= steps; s++) {
                since += meters / steps;
                double share = (double) s / steps;
                double lon = p[i - 1][0] + (p[i][0] - p[i - 1][0]) * share;
                double lat = p[i - 1][1] + (p[i][1] - p[i - 1][1]) * share;
                if (slow && since >= SAME_CROSSING && signal.test(lat, lon)) {
                    since = 0;
                    long pause = i == p.length - 1 && s == steps ? 0 : halt.getAsLong();
                    if (pause > 0) {
                        long at = t[i - 1] + Math.round(millis * share) + waited;
                        points.add(new double[] {lon, lat});
                        times.add(at);
                        points.add(new double[] {lon, lat});
                        times.add(at + pause);
                        waited += pause;
                    }
                }
            }
            moved[i] = points.size();
            points.add(p[i]);
            times.add(t[i] + waited);
        }
        return waited == 0 ? route : new Route(route.distance(), route.timeMs() + waited, points.toArray(double[][]::new),
                times.stream().mapToLong(l -> l).toArray(), Arrays.stream(route.junctions()).map(j -> moved[j]).toArray(), route.emergency());
    }

    private static Route atJunctions(Route route, LongSupplier halt) {
        Route result = route;
        int[] junctions = route.junctions();
        // Von hinten, damit die Nummern der Kreuzungen davor stimmen.
        for (int i = junctions.length - 1; i >= 0; i--) {
            long pause = halt.getAsLong();
            if (pause > 0) {
                result = result.haltAt(junctions[i], pause);
            }
        }
        return result;
    }
}
