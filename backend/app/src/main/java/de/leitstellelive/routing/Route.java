package de.leitstellelive.routing;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.TreeSet;
import java.util.stream.IntStream;

/**
 * Route als Polyline mit Zeitstempel je Stützpunkt.
 *
 * @param points    Punkte als [lon, lat]
 * @param times     Millisekunden seit Abfahrt, gleiche Länge wie {@code points}
 * @param junctions Stützpunkte, vor denen ein Fahrzeug mit Blaulicht abbremst
 * @param emergency Fahrt mit Blaulicht und Horn
 */
public record Route(double distance, long timeMs, double[][] points, long[] times, int[] junctions,
                    boolean emergency) {

    private static final double EARTH_RADIUS = 6_371_000;
    /** So viel Zeit verliert eine Blaulichtfahrt zwischen zwei Kreuzungen höchstens durch das Bremsen, wie {@code MAX_LOSS} in {@code lib/route.ts}. */
    private static final double BRAKE_SHARE = 0.14;
    /** Und nie mehr als diese Millisekunden, aus {@code BRAKE_MS} und {@code CROSSING} ebendort. */
    private static final double BRAKE_MS = 2800;

    /** Vor Version 0.13.0 gespeicherte Routen kennen keine Kreuzungen. */
    public Route {
        junctions = junctions == null ? new int[0] : junctions;
    }

    public Route(double distance, long timeMs, double[][] points, long[] times) {
        this(distance, timeMs, points, times, new int[0], false);
    }


    /** Luftlinie für Luftfahrzeuge. */
    public static Route straight(LatLon from, LatLon to, double kmh) {
        double dLat = Math.toRadians(to.lat() - from.lat());
        double dLon = Math.toRadians(to.lon() - from.lon());
        double a = Math.pow(Math.sin(dLat / 2), 2) + Math.cos(Math.toRadians(from.lat()))
                * Math.cos(Math.toRadians(to.lat())) * Math.pow(Math.sin(dLon / 2), 2);
        double distance = 2 * EARTH_RADIUS * Math.asin(Math.min(1, Math.sqrt(a)));
        long timeMs = Math.round(distance / (kmh / 3.6) * 1000);
        return new Route(distance, timeMs, new double[][] {{from.lon(), from.lat()}, {to.lon(), to.lat()}},
                new long[] {0, timeMs});
    }

    /** Skaliert die Fahrzeit. Faktor 1,3 bedeutet 30 % schneller. */
    public Route faster(double factor) {
        long[] scaled = new long[times.length];
        for (int i = 0; i < times.length; i++) {
            scaled[i] = Math.round(times[i] / factor);
        }
        return new Route(distance, scaled[scaled.length - 1], points, scaled, junctions, emergency);
    }

    /** Nirgends schneller als {@code kmh}. Das betrifft vor allem Autobahnen, in der Stadt ändert sich nichts. */
    public Route capped(double kmh) {
        long[] slower = new long[times.length];
        for (int i = 1; i < times.length; i++) {
            slower[i] = slower[i - 1] + atMost(i, kmh);
        }
        return new Route(distance, slower[slower.length - 1], points, slower, junctions, emergency);
    }

    /** Dauer bis zum Stützpunkt {@code i} vom vorigen aus, nicht schneller als {@code kmh}. */
    private long atMost(int i, double kmh) {
        double meters = Math.hypot(points[i][1] - points[i - 1][1], (points[i][0] - points[i - 1][0]) * Math.cos(Math.toRadians(points[i][1])))
                * Math.toRadians(EARTH_RADIUS);
        return Math.max(times[i] - times[i - 1], Math.round(meters / (kmh / 3.6) * 1000));
    }

    /**
     * Wie {@link #capped}, mit Zeit für das Abbremsen vor Kreuzungen. Der Browser holt sie zwischen ihnen wieder herein
     * ({@code brakeAtJunctions} in {@code lib/route.ts}), auch dabei soll das Fahrzeug {@code kmh} nicht überschreiten.
     */
    public Route cappedWithBraking(double kmh) {
        Route plain = capped(kmh);
        if (junctions.length == 0) {
            return plain;
        }
        long[] slower = new long[times.length];
        int from = 0;
        for (int to : IntStream.concat(Arrays.stream(junctions), IntStream.of(times.length - 1)).toArray()) {
            long span = plain.times[to] - plain.times[from];
            double loss = span <= 0 ? 0 : Math.min(BRAKE_SHARE, BRAKE_MS / span);
            for (int i = from + 1; i <= to; i++) {
                slower[i] = slower[i - 1] + atMost(i, kmh * (1 - loss));
            }
            from = Math.max(from, to);
        }
        return new Route(distance, slower[slower.length - 1], points, slower, junctions, emergency);
    }

    /** Hängt nach einem Halt eine weitere Fahrt an. */
    public Route then(long haltMs, Route next) {
        double[][] all = Arrays.copyOf(points, points.length + next.points.length);
        long[] at = Arrays.copyOf(times, all.length);
        int[] crossings = Arrays.copyOf(junctions, junctions.length + next.junctions.length);
        for (int i = 0; i < next.points.length; i++) {
            all[points.length + i] = next.points[i];
            at[times.length + i] = timeMs + haltMs + next.times[i];
        }
        for (int i = 0; i < next.junctions.length; i++) {
            crossings[junctions.length + i] = points.length + next.junctions[i];
        }
        return new Route(distance + next.distance, timeMs + haltMs + next.timeMs, all, at, crossings, next.emergency);
    }

    public Route withEmergency(boolean emergency) {
        return new Route(distance, timeMs, points, times, junctions, emergency);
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

    /** Höchstens {@code max} Stützpunkte, die Hälfte davon für Kreuzungen. Anfang und Ende bleiben. */
    public Route outline(int max) {
        TreeSet<Integer> kept = new TreeSet<>();
        int even = Math.min(points.length, max - Math.min(junctions.length, max / 2));
        for (int i = 0; i < even; i++) {
            kept.add((int) Math.round((double) i * (points.length - 1) / Math.max(1, even - 1)));
        }
        int crossings = Math.min(junctions.length, max / 2);
        TreeSet<Integer> corners = new TreeSet<>();
        for (int i = 0; i < crossings; i++) {
            corners.add(junctions[i * junctions.length / crossings]);
        }
        kept.addAll(corners);
        int[] sources = kept.stream().mapToInt(i -> i).toArray();
        return new Route(distance, timeMs, Arrays.stream(sources).mapToObj(i -> points[i]).toArray(double[][]::new),
                Arrays.stream(sources).mapToLong(i -> times[i]).toArray(),
                IntStream.range(0, sources.length).filter(i -> corners.contains(sources[i])).toArray(), emergency);
    }

    /** Hält am Stützpunkt {@code index} an, die Ankunft verschiebt sich um {@code millis}. */
    public Route haltAt(int index, long millis) {
        double[][] all = new double[points.length + 1][];
        long[] at = new long[all.length];
        for (int i = 0; i < all.length; i++) {
            int source = i <= index ? i : i - 1;
            all[i] = points[source];
            at[i] = times[source] + (i <= index ? 0 : millis);
        }
        return new Route(distance, timeMs + millis, all, at,
                Arrays.stream(junctions).map(j -> j <= index ? j : j + 1).toArray(), emergency);
    }

    /** Nur der Anfang der Fahrt, {@code millis} lang. */
    public Route first(long millis) {
        if (millis >= timeMs) {
            return this;
        }
        int next = 1;
        while (next < times.length - 1 && times[next] < millis) {
            next++;
        }
        LatLon end = positionAt(Instant.EPOCH, Instant.EPOCH.plusMillis(millis));
        double[][] start = Arrays.copyOf(points, next + 1);
        long[] at = Arrays.copyOf(times, next + 1);
        start[next] = new double[] {end.lon(), end.lat()};
        at[next] = millis;
        int last = next;
        return new Route(distance * millis / timeMs, millis, start, at, Arrays.stream(junctions).filter(j -> j < last).toArray(), emergency);
    }

    /** Nur das Ende der Fahrt, das höchstens {@code millis} dauert. Das Tempo bleibt. */
    public Route last(long millis) {
        long skipped = timeMs - millis;
        if (skipped <= 0) {
            return this;
        }
        int next = 1;
        while (next < times.length - 1 && times[next] <= skipped) {
            next++;
        }
        LatLon start = positionAt(Instant.EPOCH, Instant.EPOCH.plusMillis(skipped));
        double[][] rest = Arrays.copyOfRange(points, next - 1, points.length);
        long[] at = Arrays.copyOfRange(times, next - 1, times.length);
        rest[0] = new double[] {start.lon(), start.lat()};
        for (int i = 0; i < at.length; i++) {
            at[i] = Math.max(0, at[i] - skipped);
        }
        int first = next;
        return new Route(distance * millis / timeMs, millis, rest, at,
                Arrays.stream(junctions).filter(j -> j >= first).map(j -> j - first + 1).toArray(), emergency);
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
