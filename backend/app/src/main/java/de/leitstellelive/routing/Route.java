package de.leitstellelive.routing;

import java.time.Duration;
import java.time.Instant;

/**
 * Straßenroute als Polyline mit Zeitstempel je Stützpunkt.
 *
 * @param points Punkte als [lon, lat]
 * @param times  Millisekunden seit Abfahrt, gleiche Länge wie {@code points}
 */
public record Route(double distance, long timeMs, double[][] points, long[] times) {

    /** Skaliert die Fahrzeit. Faktor 1,3 bedeutet 30 % schneller. */
    public Route faster(double factor) {
        long[] scaled = new long[times.length];
        for (int i = 0; i < times.length; i++) {
            scaled[i] = Math.round(times[i] / factor);
        }
        return new Route(distance, scaled[scaled.length - 1], points, scaled);
    }

    /** Höchstens {@code max} Stützpunkte, Anfang und Ende bleiben. */
    public Route thinned(int max) {
        if (points.length <= max) {
            return this;
        }
        double[][] fewer = new double[max][];
        long[] at = new long[max];
        for (int i = 0; i < max; i++) {
            int source = (int) Math.round((double) i * (points.length - 1) / (max - 1));
            fewer[i] = points[source];
            at[i] = times[source];
        }
        return new Route(distance, timeMs, fewer, at);
    }

    /** Position zum Zeitpunkt {@code now}, zwischen den Stützpunkten interpoliert. */
    public LatLon positionAt(Instant departAt, Instant now) {
        long elapsed = Duration.between(departAt, now).toMillis();
        if (elapsed <= 0) {
            return point(0);
        }
        for (int i = 1; i < times.length; i++) {
            if (elapsed < times[i]) {
                double share = (double) (elapsed - times[i - 1]) / (times[i] - times[i - 1]);
                double lon = points[i - 1][0] + (points[i][0] - points[i - 1][0]) * share;
                double lat = points[i - 1][1] + (points[i][1] - points[i - 1][1]) * share;
                return new LatLon(lat, lon);
            }
        }
        return point(points.length - 1);
    }

    private LatLon point(int i) {
        return new LatLon(points[i][1], points[i][0]);
    }
}
