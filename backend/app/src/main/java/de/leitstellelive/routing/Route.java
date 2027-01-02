package de.leitstellelive.routing;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Route als Polyline mit Zeitstempel je Stützpunkt.
 *
 * @param points    Punkte als [lon, lat]
 * @param times     Millisekunden seit Abfahrt, gleiche Länge wie {@code points}
 * @param junctions Stützpunkte, vor denen ein Fahrzeug mit Blaulicht abbremst
 * @param emergency Fahrt mit Blaulicht und Horn
 * @param boost     so viel schneller macht ein Booster diese Fahrt, 1 ohne
 * @param smooth    Anfahren und Bremsen stecken schon in den Zeiten, siehe {@link Motion}. Der Browser rechnet dann nichts mehr dazu
 * @param deviation so viele Meter liegt eine vereinfachte Strecke höchstens neben der echten, siehe {@link #simplified}. Ist das auf der
 *                  Karte zu sehen, holt sich der Browser die genaue
 */
public record Route(double distance, long timeMs, double[][] points, long[] times, int[] junctions,
                    boolean emergency, double boost, boolean smooth, double deviation) {

    private static final double EARTH_RADIUS = 6_371_000;
    /** So viel Zeit verliert eine Blaulichtfahrt zwischen zwei Kreuzungen höchstens durch das Bremsen, wie {@code MAX_LOSS} in {@code lib/route.ts}. */
    private static final double BRAKE_SHARE = 0.14;
    /** Und nie mehr als diese Millisekunden, aus {@code BRAKE_MS} und {@code CROSSING} ebendort. */
    private static final double BRAKE_MS = 2800;

    /** Kleinere Abweichungen von der Straße sieht auf der Karte niemand. */
    private static final double FINE_METERS = 4;
    /** Stützpunkte für alles außerhalb des genauen Stücks, siehe {@link #near}. */
    private static final int ROUGH_POINTS = 48;

    /** Vor Version 0.13.0 gespeicherte Routen kennen keine Kreuzungen, vor 0.78.0 gespeicherte keinen Booster. */
    public Route {
        boost = boost <= 0 ? 1 : boost;
        junctions = junctions == null ? new int[0] : junctions;
    }

    public Route(double distance, long timeMs, double[][] points, long[] times) {
        this(distance, timeMs, points, times, new int[0], false);
    }

    public Route(double distance, long timeMs, double[][] points, long[] times, int[] junctions, boolean emergency) {
        this(distance, timeMs, points, times, junctions, emergency, 1, false);
    }

    public Route(double distance, long timeMs, double[][] points, long[] times, int[] junctions, boolean emergency, double boost, boolean smooth) {
        this(distance, timeMs, points, times, junctions, emergency, boost, smooth, 0);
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
        return new Route(distance, scaled[scaled.length - 1], points, scaled, junctions, emergency, boost, smooth);
    }

    /** Nirgends schneller als {@code kmh}. Das betrifft vor allem Autobahnen, in der Stadt ändert sich nichts. */
    public Route capped(double kmh) {
        long[] slower = new long[times.length];
        for (int i = 1; i < times.length; i++) {
            slower[i] = slower[i - 1] + atMost(i, kmh);
        }
        return new Route(distance, slower[slower.length - 1], points, slower, junctions, emergency, boost, smooth);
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
        return new Route(distance, slower[slower.length - 1], points, slower, junctions, emergency, boost, smooth);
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
        return new Route(distance + next.distance, timeMs + haltMs + next.timeMs, all, at, crossings, next.emergency, timeMs == 0 ? next.boost : boost, next.smooth);
    }

    public Route withEmergency(boolean emergency) {
        return new Route(distance, timeMs, points, times, junctions, emergency, boost, smooth);
    }

    public Route withBoost(double boost) {
        return new Route(distance, timeMs, points, times, junctions, emergency, boost, smooth);
    }

    public Route smoothed() {
        return new Route(distance, timeMs, points, times, junctions, emergency, boost, true);
    }

    /** Ab {@code elapsed} Millisekunden nach der Abfahrt geht es um {@code factor} schneller weiter. Was schon gefahren ist, bleibt. */
    public Route hurried(long elapsed, double factor) {
        if (elapsed <= 0) {
            return faster(factor);
        }
        if (elapsed >= timeMs) {
            return this;
        }
        int next = 1;
        while (times[next] <= elapsed) {
            next++;
        }
        LatLon here = positionAt(Instant.EPOCH, Instant.EPOCH.plusMillis(elapsed));
        double[][] all = new double[points.length + 1][];
        long[] at = new long[all.length];
        for (int i = 0; i < all.length; i++) {
            all[i] = i == next ? new double[] {here.lon(), here.lat()} : points[i < next ? i : i - 1];
            at[i] = i < next ? times[i] : i == next ? elapsed : hurriedAt(times[i - 1], elapsed, factor);
        }
        int inserted = next;
        return new Route(distance, at[at.length - 1], all, at,
                Arrays.stream(junctions).map(j -> j < inserted ? j : j + 1).toArray(), emergency, boost, smooth);
    }

    /** Neuer Zeitpunkt nach der Abfahrt für einen, der bisher bei {@code millis} lag, siehe {@link #hurried}. */
    public static long hurriedAt(long millis, long elapsed, double factor) {
        long from = Math.max(0, elapsed);
        return millis <= from ? millis : from + Math.round((millis - from) / factor);
    }

    /**
     * Höchstens {@code max} Stützpunkte, und zwar die, ohne die das Fahrzeug am weitesten von der Straße abkäme. Gerade Strecken
     * brauchen kaum welche, Kurven viele. Halte und Tempowechsel zählen mit, aber weniger.
     */
    public Route simplified(int max) {
        return points.length <= max ? this : shaped(max, FINE_METERS, Set.of());
    }

    /**
     * Genau nur zwischen {@code from} und {@code to} Millisekunden nach der Abfahrt, davor und danach grob. Mehr braucht die Karte für ein
     * Fahrzeug nicht, das gerade dort fährt, und Hunderte kommen mit wenig Daten aus.
     *
     * @param meters so weit darf die Strecke auch dort neben der Straße liegen, weil man es bei diesem Zoom nicht sieht
     */
    public Route near(long from, long to, double meters) {
        int end = points.length - 1;
        int first = 0;
        while (first < end && times[first + 1] <= from) {
            first++;
        }
        int last = first;
        // Steht das Fahrzeug, zeigt es dorthin, woher es kam. Dafür muss auch der Punkt davor stimmen.
        int before = first;
        while (before > 0 && Arrays.equals(points[before], points[first])) {
            before--;
        }
        while (last < end && times[last] < to) {
            last++;
        }
        TreeSet<Integer> kept = new TreeSet<>(List.of(before, first, last));
        if (meters <= FINE_METERS) {
            IntStream.range(first, last).forEach(kept::add);
        } else {
            refine(kept, points.length, meters);
        }
        return shaped(kept.size() + ROUGH_POINTS, Math.max(FINE_METERS, meters), kept);
    }

    /** Wie {@link #simplified} auf {@code meters} genau, die Stützpunkte {@code fixed} bleiben auf jeden Fall. */
    private Route shaped(int max, double meters, Set<Integer> fixed) {
        TreeSet<Integer> kept = new TreeSet<>(fixed);
        kept.addAll(List.of(0, points.length - 1));
        double off = refine(kept, max, meters);
        Route result = only(kept, Arrays.stream(junctions).filter(kept::contains).boxed().collect(Collectors.toSet()));
        return new Route(distance, timeMs, result.points, result.times, result.junctions, emergency, boost, smooth, deviation + off);
    }

    /**
     * Nimmt zwischen dem ersten und dem letzten Stützpunkt in {@code kept} die wichtigsten dazu, bis die Strecke auf {@code meters} genau ist
     * oder {@code max} erreicht sind.
     *
     * @return so viele Meter liegt sie dann höchstens daneben
     */
    private double refine(TreeSet<Integer> kept, int max, double meters) {
        PriorityQueue<Gap> gaps = new PriorityQueue<>(Comparator.comparingDouble(Gap::error).reversed());
        int from = kept.first();
        for (int to : kept.tailSet(from, false)) {
            gaps.add(gap(from, to));
            from = to;
        }
        while (kept.size() < max && !gaps.isEmpty() && gaps.peek().error >= meters) {
            Gap worst = gaps.poll();
            kept.add(worst.at);
            gaps.add(gap(worst.from, worst.at));
            gaps.add(gap(worst.at, worst.to));
        }
        return gaps.isEmpty() ? 0 : gaps.peek().error;
    }

    /** Abschnitt ohne Stützpunkte dazwischen. {@code at} liegt am weitesten daneben. */
    private record Gap(int from, int to, int at, double error) {
    }

    private Gap gap(int from, int to) {
        double narrow = Math.cos(Math.toRadians(points[from][1]));
        double dx = (points[to][0] - points[from][0]) * narrow;
        double dy = points[to][1] - points[from][1];
        double length = dx * dx + dy * dy;
        long span = times[to] - times[from];
        int at = from;
        double most = 0;
        for (int i = from + 1; i < to; i++) {
            double x = (points[i][0] - points[from][0]) * narrow;
            double y = points[i][1] - points[from][1];
            double near = length == 0 ? 0 : Math.min(1, Math.max(0, (x * dx + y * dy) / length));
            double due = span <= 0 ? near : (double) (times[i] - times[from]) / span;
            double error = Math.max(Math.hypot(x - near * dx, y - near * dy), Math.hypot(x - due * dx, y - due * dy) / 3);
            if (error > most) {
                most = error;
                at = i;
            }
        }
        return new Gap(from, to, at, most * Math.toRadians(EARTH_RADIUS));
    }

    /** Höchstens {@code max} Stützpunkte, davon bis zur Hälfte für Kreuzungen und der Rest für die Kurven. Anfang und Ende bleiben. */
    public Route outline(int max) {
        if (points.length <= max) {
            return this;
        }
        int crossings = Math.min(junctions.length, max / 2);
        TreeSet<Integer> corners = new TreeSet<>();
        for (int i = 0; i < crossings; i++) {
            corners.add(junctions[i * junctions.length / crossings]);
        }
        return shaped(max, FINE_METERS, corners);
    }

    private Route only(Set<Integer> kept, Set<Integer> corners) {
        int[] sources = kept.stream().sorted().mapToInt(i -> i).toArray();
        return new Route(distance, timeMs, Arrays.stream(sources).mapToObj(i -> points[i]).toArray(double[][]::new),
                Arrays.stream(sources).mapToLong(i -> times[i]).toArray(),
                IntStream.range(0, sources.length).filter(i -> corners.contains(sources[i])).toArray(), emergency, boost, smooth);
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
                Arrays.stream(junctions).map(j -> j <= index ? j : j + 1).toArray(), emergency, boost, smooth);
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
        return new Route(distance * millis / timeMs, millis, start, at, Arrays.stream(junctions).filter(j -> j < last).toArray(), emergency, boost, smooth);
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
                Arrays.stream(junctions).filter(j -> j >= first).map(j -> j - first + 1).toArray(), emergency, boost, smooth);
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
