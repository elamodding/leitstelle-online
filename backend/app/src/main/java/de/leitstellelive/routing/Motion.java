package de.leitstellelive.routing;

import java.util.ArrayList;
import java.util.List;

/**
 * Macht aus dem Fahrplan einer Route eine Fahrt, wie sie ein echtes Fahrzeug schafft: Es fährt an, beschleunigt, bremst vor Kurven,
 * Kreuzungen und Ampeln und rollt am Ziel aus. Schneller als der Fahrplan wird es dabei nirgends.
 *
 * @param pull    Beschleunigung aus dem Stand in m/s², bei hohem Tempo lässt sie nach
 * @param brake   Verzögerung in m/s²
 * @param lateral Querbeschleunigung in Kurven in m/s²
 * @param half    bei diesem Tempo in m/s zieht das Fahrzeug nur noch halb so stark
 */
public record Motion(double pull, double brake, double lateral, double half) {

    /** Kürzere Stücke ohne Strecke sind Rundungsreste der Karte und kein Halt. */
    private static final long HALT_MS = 500;
    private static final double METERS_PER_DEGREE = 111_195;
    /** Abstand der Rechenpunkte in Metern, abhängig vom Tempo. */
    private static final double FINEST = 4;
    private static final double COARSEST = 20;
    private static final double ON_ROAD = 25;
    /** Am Boden nimmt der Motor viel früher die Kraft weg als ein Rotor in der Luft. */
    private static final double IN_AIR = 90;
    /** So langsam kommt jeder um jede Ecke, in m/s. */
    private static final double SLOWEST = 4;
    /** Dichter beieinander bremst eine Blaulichtfahrt nicht vor jeder Kreuzung, in Metern. */
    private static final double BETWEEN_CROSSINGS = 200;
    /** Bis hierhin (m/s) bremst Blaulicht vor Kreuzungen auf {@code CROSSING}, ab {@code OPEN_ROAD} gar nicht mehr. */
    private static final double TOWN = 17;
    private static final double OPEN_ROAD = 33;
    private static final double CROSSING = 0.65;
    /** So viele Millisekunden darf ein weggelassener Rechenpunkt danebenliegen. */
    private static final double TOLERANCE_MS = 120;
    private static final int MAX_SKIPPED = 40;

    /** @param size Größenklasse aus {@code VehicleType.size()} */
    public static Motion of(String size, boolean emergency) {
        Motion plain = switch (size) {
            case "car" -> new Motion(2.4, 3, 3.2, ON_ROAD);
            case "van" -> new Motion(1.9, 2.7, 2.8, ON_ROAD);
            case "truck" -> new Motion(1.3, 2.3, 2.3, ON_ROAD);
            default -> new Motion(1.1, 2.1, 2, ON_ROAD);
        };
        return emergency ? new Motion(plain.pull * 1.3, plain.brake * 1.3, plain.lateral * 1.3, plain.half) : plain;
    }

    public static Motion air() {
        return new Motion(3.5, 3, 5, IN_AIR);
    }

    /** Alle Rechenpunkte einer Fahrt. {@code source} ist der Stützpunkt der Route oder -1 für einen Punkt dazwischen. */
    private static final class Track {
        final List<double[]> points = new ArrayList<>();
        final List<Integer> source = new ArrayList<>();
        /** Strecke, Tempo nach Fahrplan und Standzeit bis zum nächsten Punkt. */
        final List<double[]> pieces = new ArrayList<>();
    }

    public Route drive(Route route) {
        double[][] p = route.points();
        long[] t = route.times();
        if (p.length < 2 || route.timeMs() <= 0) {
            return route.smoothed();
        }
        Track track = new Track();
        int[] at = new int[p.length];
        double[] meters = new double[p.length];
        double usual = Math.max(1, route.distance() / route.timeMs() * 1000);
        track.points.add(p[0]);
        track.source.add(0);
        for (int i = 1; i < p.length; i++) {
            double length = meters(p[i - 1], p[i]);
            long millis = t[i] - t[i - 1];
            meters[i] = meters[i - 1] + length;
            double speed = millis > 0 ? length / millis * 1000 : usual;
            int parts = length == 0 ? 1 : (int) Math.ceil(length / Math.min(COARSEST, Math.max(FINEST, speed / 2)));
            for (int k = 1; k <= parts; k++) {
                double share = (double) k / parts;
                track.pieces.add(new double[] {length / parts, speed, length == 0 && millis >= HALT_MS ? millis : 0});
                track.points.add(k == parts ? p[i] : new double[] {p[i - 1][0] + (p[i][0] - p[i - 1][0]) * share, p[i - 1][1] + (p[i][1] - p[i - 1][1]) * share});
                track.source.add(k == parts ? i : -1);
            }
            at[i] = track.points.size() - 1;
            if (length > 0) {
                usual = Math.max(1, speed);
            }
        }
        double[] speeds = limits(track);
        bends(p, meters, at, speeds);
        if (route.emergency()) {
            crossings(route.junctions(), meters, at, speeds);
        }
        return timed(route, track, at, settle(track, speeds));
    }

    /** An jedem Punkt höchstens das Tempo beider Nachbarstücke, am Anfang, am Ende und bei jedem Halt null. */
    private static double[] limits(Track track) {
        int n = track.points.size();
        double[] speeds = new double[n];
        for (int i = 1; i < n - 1; i++) {
            speeds[i] = Math.min(moving(track, i - 1), moving(track, i));
        }
        return speeds;
    }

    private static double moving(Track track, int piece) {
        double[] now = track.pieces.get(piece);
        return now[0] > 0 ? now[1] : now[2] > 0 ? 0 : Double.MAX_VALUE;
    }

    /** Wie eng eine Kurve ist, zeigt der Knick zwischen dem Weg davor und danach. Gröber gezeichnete Bögen haben lange, flache Stücke. */
    private void bends(double[][] p, double[] meters, int[] at, double[] speeds) {
        int before = 0;
        int after = 0;
        for (int i = 1; i < p.length - 1; i++) {
            double window = Math.min(45, Math.max(10, Math.min(60, speeds[at[i]]) * 1.2));
            while (before < i - 1 && meters[i] - meters[before + 1] >= window) {
                before++;
            }
            while (before > 0 && meters[i] - meters[before] < window) {
                before--;
            }
            after = Math.max(after, i + 1);
            while (after > i + 1 && meters[after - 1] - meters[i] >= window) {
                after--;
            }
            while (after < p.length - 1 && meters[after] - meters[i] < window) {
                after++;
            }
            double in = meters[i] - meters[before];
            double out = meters[after] - meters[i];
            if (in <= 0 || out <= 0) {
                continue;
            }
            double turn = Math.abs(heading(p[i], p[after]) - heading(p[before], p[i]));
            turn = Math.min(turn, 2 * Math.PI - turn);
            if (turn < 0.03) {
                continue;
            }
            // Ein flacher Knick zwischen langen Stücken ist in Wirklichkeit ein weiter Bogen.
            double reach = turn < 0.6 ? Math.max(Math.min(in, out), Math.min(window, 10)) : Math.min(window, Math.min(in, out));
            double radius = Math.max(reach, 8) / turn;
            speeds[at[i]] = Math.min(speeds[at[i]], Math.max(SLOWEST, Math.sqrt(lateral * radius)));
        }
    }

    private static void crossings(int[] junctions, double[] meters, int[] at, double[] speeds) {
        double last = 0;
        for (int j : junctions) {
            if (meters[j] - last >= BETWEEN_CROSSINGS) {
                last = meters[j];
                double open = Math.min(1, Math.max(0, (speeds[at[j]] - TOWN) / (OPEN_ROAD - TOWN)));
                speeds[at[j]] *= CROSSING + (1 - CROSSING) * open;
            }
        }
    }

    /** Einmal vorwärts beschleunigen, einmal rückwärts bremsen. */
    private double[] settle(Track track, double[] speeds) {
        for (int i = 1; i < speeds.length; i++) {
            speeds[i] = Math.min(speeds[i], reached(speeds[i - 1], pull(speeds[i - 1]), track.pieces.get(i - 1)[0]));
        }
        for (int i = speeds.length - 2; i >= 0; i--) {
            speeds[i] = Math.min(speeds[i], reached(speeds[i + 1], brake, track.pieces.get(i)[0]));
        }
        return speeds;
    }

    private double pull(double speed) {
        return pull / (1 + speed * speed / half / half);
    }

    private static double reached(double speed, double change, double meters) {
        return Math.sqrt(speed * speed + 2 * change * meters);
    }

    /** Rechnet die Zeiten aus und lässt Zwischenpunkte weg, ohne die das Fahrzeug fast genauso führe. */
    private Route timed(Route route, Track track, int[] at, double[] speeds) {
        int n = speeds.length;
        double[] times = new double[n];
        for (int i = 1; i < n; i++) {
            double[] piece = track.pieces.get(i - 1);
            times[i] = times[i - 1] + (piece[0] == 0 ? piece[2] : 1000 * seconds(piece[0], piece[1], speeds[i - 1], speeds[i]));
        }
        List<double[]> points = new ArrayList<>(List.of(track.points.get(0)));
        List<Long> stamps = new ArrayList<>(List.of(0L));
        int[] moved = new int[at.length];
        int kept = 0;
        while (kept < n - 1) {
            int next = kept + 1;
            while (track.source.get(next) < 0 && next - kept < MAX_SKIPPED && even(times, kept, next + 1)) {
                next++;
            }
            if (track.source.get(next) >= 0) {
                moved[track.source.get(next)] = points.size();
            }
            points.add(track.points.get(next));
            stamps.add(Math.round(times[next]));
            kept = next;
        }
        long[] all = stamps.stream().mapToLong(l -> l).toArray();
        int[] junctions = java.util.Arrays.stream(route.junctions()).map(j -> moved[j]).toArray();
        return new Route(route.distance(), all[all.length - 1], points.toArray(double[][]::new), all, junctions, route.emergency(), route.boost(), true);
    }

    /** Die Punkte zwischen zwei Stützpunkten der Route liegen gleich weit auseinander, deshalb genügt der Vergleich der Zeiten. */
    private static boolean even(double[] times, int from, int to) {
        for (int i = from + 1; i < to; i++) {
            if (Math.abs(times[from] + (times[to] - times[from]) * (i - from) / (to - from) - times[i]) > TOLERANCE_MS) {
                return false;
            }
        }
        return true;
    }

    /** Dauer eines Stücks. Reicht der Weg, wird das Fahrzeug dazwischen noch schneller, aber nie schneller als der Fahrplan. */
    private double seconds(double meters, double most, double from, double to) {
        double push = pull(Math.max(from, to));
        double peak = Math.min(most, Math.sqrt((2 * push * brake * meters + brake * from * from + push * to * to) / (push + brake)));
        if (peak <= Math.max(from, to)) {
            return 2 * meters / (from + to);
        }
        double rising = (peak * peak - from * from) / (2 * push);
        double falling = (peak * peak - to * to) / (2 * brake);
        return (peak - from) / push + (peak - to) / brake + Math.max(0, meters - rising - falling) / peak;
    }

    private static double heading(double[] a, double[] b) {
        return Math.atan2((b[0] - a[0]) * Math.cos(Math.toRadians(a[1])), b[1] - a[1]);
    }

    private static double meters(double[] a, double[] b) {
        return Math.hypot(b[1] - a[1], (b[0] - a[0]) * Math.cos(Math.toRadians(b[1]))) * METERS_PER_DEGREE;
    }
}
