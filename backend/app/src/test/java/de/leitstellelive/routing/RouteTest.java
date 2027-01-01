package de.leitstellelive.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class RouteTest {

    private static final Instant START = Instant.parse("2026-01-01T12:00:00Z");
    // Punkte als [lon, lat]; die Abschnitte dauern bewusst unterschiedlich lang (1 s, dann 9 s).
    private final Route route = new Route(1000, 10_000,
            new double[][] {{10, 50}, {11, 51}, {13, 53}}, new long[] {0, 1_000, 10_000});

    @Test
    void straightRouteHasGreatCircleLengthAndConstantSpeed() {
        Route flight = Route.straight(new LatLon(52.520, 13.405), new LatLon(48.137, 11.575), 200);
        // Berlin - München: gut 504 km Luftlinie
        assertThat(flight.distance()).isCloseTo(504_000, within(2_000.0));
        assertThat(flight.timeMs()).isCloseTo(9_072_000, within(40_000L));
        assertThat(flight.points()).hasDimensions(2, 2);
    }

    @Test
    void fasterScalesTimesButKeepsGeometry() {
        Route fast = route.faster(2);
        assertThat(fast.times()).containsExactly(0, 500, 5_000);
        assertThat(fast.timeMs()).isEqualTo(5_000);
        assertThat(fast.distance()).isEqualTo(1000);
        assertThat(fast.points()).isSameAs(route.points());
        assertThat(route.times()).containsExactly(0, 1_000, 10_000);
    }

    @Test
    void routesFromOlderVersionsHaveNoJunctions() throws Exception {
        Route old = new com.fasterxml.jackson.databind.ObjectMapper().readValue(
                "{\"distance\":1,\"timeMs\":2,\"points\":[[1,2],[3,4]],\"times\":[0,2]}", Route.class);
        assertThat(old.junctions()).isEmpty();
        assertThat(old.emergency()).isFalse();
        Route now = new Route(1, 10, route.points(), new long[] {0, 5, 10}, new int[] {1}, false);
        assertThat(now.faster(2).withEmergency(true).junctions()).containsExactly(1);
    }

    @Test
    void positionClampsBeforeStartAndAfterArrival() {
        assertPosition(route, -5_000, 50, 10);
        assertPosition(route, 0, 50, 10);
        assertPosition(route, 10_000, 53, 13);
        assertPosition(route, 60_000, 53, 13);
    }

    @Test
    void positionInterpolatesPerSegmentWithUnevenTimes() {
        assertPosition(route, 500, 50.5, 10.5);
        assertPosition(route, 1_000, 51, 11);
        assertPosition(route, 5_500, 52, 12);
    }

    @Test
    void positionHandlesSegmentsWithZeroDuration() {
        Route stop = new Route(1, 2_000, new double[][] {{10, 50}, {11, 51}, {12, 52}, {13, 53}},
                new long[] {0, 1_000, 1_000, 2_000});
        assertPosition(stop, 1_000, 52, 12);
        assertPosition(stop, 1_500, 52.5, 12.5);
    }

    private static void assertPosition(Route r, long millis, double lat, double lon) {
        LatLon p = r.positionAt(START, START.plusMillis(millis));
        assertThat(p.lat()).isCloseTo(lat, within(1e-9));
        assertThat(p.lon()).isCloseTo(lon, within(1e-9));
    }

    @Test
    void hurriesOnlyTheRestOfTheWay() {
        Route old = new Route(1000, 10_000, route.points(), route.times(), new int[] {1}, true);
        Route now = old.hurried(5_500, 2);
        assertThat(now.times()).containsExactly(0, 1_000, 5_500, 7_750);
        assertThat(now.timeMs()).isEqualTo(7_750);
        assertPosition(now, 5_500, 52, 12);
        assertPosition(now, 6_625, 52.5, 12.5);
        assertThat(now.junctions()).containsExactly(1);
        assertThat(now.emergency()).isTrue();
        assertThat(old.hurried(500, 2).junctions()).containsExactly(2);
        assertThat(old.hurried(-3_000, 2).times()).as("noch nicht abgefahren").containsExactly(0, 500, 5_000);
        assertThat(old.hurried(10_000, 2)).isSameAs(old);
        assertThat(old.boost()).isEqualTo(1);
        // Der Notarzt steigt gleich nebenan zu, die eigentliche Fahrt ist schon beschleunigt.
        assertThat(new Route(0, 0, new double[][] {{11, 51}}, new long[] {0}).then(60_000, old.withBoost(2)).boost()).isEqualTo(2);
        assertThat(old.withBoost(2).withEmergency(false).hurried(1, 1.5).boost()).isEqualTo(2);
    }

    @Test
    void simplifiedRoutesStayOnTheRoad() {
        // 200 Kilometer mit weiten Kurven, alle 40 Meter ein Punkt, und einem Halt.
        int n = 5000;
        double[][] points = new double[n][];
        long[] times = new long[n];
        for (int i = 0; i < n; i++) {
            double km = i * 0.04;
            points[i] = new double[] {8 + km / 70, 51.5 + Math.sin(km / 3) / 111};
            times[i] = i * 1_440L + (i > 2_000 ? 45_000 : 0);
        }
        Route route = new Route(200_000, times[n - 1], points, times, new int[] {1_000, 2_000}, true);
        Route shared = route.simplified(500);
        assertThat(shared.points().length).isLessThanOrEqualTo(500);
        assertThat(shared.emergency()).isTrue();
        assertThat(shared.timeMs()).isEqualTo(route.timeMs());
        double worst = 0;
        for (long t = 0; t < route.timeMs(); t += 5_000) {
            LatLon there = shared.positionAt(START, START.plusMillis(t));
            double km = (there.lon() - 8) * 70;
            worst = Math.max(worst, Math.abs(there.lat() - 51.5 - Math.sin(km / 3) / 111) * 111_195);
        }
        assertThat(worst).as("Meter neben der Straße").isLessThan(30);
        assertThat(route.deviation()).isZero();
        assertThat(shared.deviation()).isLessThan(30);
        Route rough = shared.simplified(40);
        assertThat(rough.points().length).isEqualTo(40);
        assertThat(rough.deviation()).as("so weit liegen die langen Geraden daneben").isGreaterThan(100);
        // Was die Strecke verspricht, stimmt auch: Kein echter Punkt liegt weiter neben ihr.
        double off = 0;
        for (double[] p : points) {
            double best = Double.MAX_VALUE;
            for (int i = 1; i < rough.points().length; i++) {
                best = Math.min(best, aside(p, rough.points()[i - 1], rough.points()[i]));
            }
            off = Math.max(off, best);
        }
        assertThat(off).isBetween(50.0, rough.deviation() * 1.02);
        assertThat(route.simplified(n)).isSameAs(route);
    }

    @Test
    void capsOnlyWhatIsTooFast() {
        // Zweimal rund 1111 Meter: erst mit 200, dann mit 50 km/h.
        Route route = new Route(2224, 100_000, new double[][] {{11, 50}, {11, 50.01}, {11, 50.02}}, new long[] {0, 20_000, 100_000}, new int[] {1}, true);
        Route slower = route.capped(100);
        assertThat(slower.times()[1]).isBetween(39_900L, 40_200L);
        assertThat(slower.timeMs() - slower.times()[1]).isEqualTo(80_000);
        assertThat(slower.junctions()).containsExactly(1);
        assertThat(route.capped(250).timeMs()).isEqualTo(100_000);
    }

    /** Hunderte Fahrzeuge bekommen nur das Stück genau, auf dem sie gerade fahren. */
    @Test
    void nearTheVehicleTheRouteIsExact() {
        int n = 2000;
        double[][] points = new double[n][];
        long[] times = new long[n];
        for (int i = 0; i < n; i++) {
            points[i] = new double[] {10 + i * 0.001, 50 + Math.sin(i / 5.0) * 0.02};
            times[i] = i * 1000L;
        }
        Route route = new Route(90_000, times[n - 1], points, times, new int[] {900, 1_050, 1_500}, true);
        Route near = route.near(1_000_500, 1_299_500, 0);
        assertThat(near.points().length).isLessThanOrEqualTo(302 + 48);
        for (long t = 1_000_000; t <= 1_300_000; t += 700) {
            LatLon there = route.positionAt(START, START.plusMillis(t));
            assertThat(near.positionAt(START, START.plusMillis(t))).isEqualTo(there);
        }
        assertThat(near.deviation()).as("davor und danach grob").isGreaterThan(50);
        assertThat(near.timeMs()).isEqualTo(route.timeMs());
        assertThat(near.points()[0]).isEqualTo(points[0]);
        assertThat(near.points()[near.points().length - 1]).isEqualTo(points[n - 1]);
        assertThat(Arrays.stream(near.junctions()).mapToObj(j -> near.points()[j])).contains(points[1_050]);
        assertThat(route.near(1_000_500, 1_299_500, 300).points().length).as("von weitem genügt weniger").isLessThan(200);

        Route whole = route.near(0, route.timeMs(), 0);
        assertThat(whole.points()).isEqualTo(points);
        assertThat(whole.deviation()).isZero();
        // Steht es länger, als das Stück zurückreicht, zeigt es trotzdem dorthin, woher es kam.
        points[1_001] = points[1_000];
        Route standing = new Route(90_000, times[n - 1], points, times, new int[0], false).near(1_001_000, 1_010_000, 0);
        assertThat(List.of(standing.points())).contains(points[999]);
        // Noch nicht losgefahren, schon angekommen, ganz kurz.
        assertThat(route.near(-60_000, 0, 0).points().length).isBetween(2, 50);
        assertThat(route.near(route.timeMs() + 5_000, route.timeMs() + 9_000, 0).points().length).isBetween(2, 50);
        Route hop = Route.straight(new LatLon(50, 10), new LatLon(50.1, 10), 100);
        assertThat(hop.near(10, 20, 0).points()).isEqualTo(hop.points());
    }

    /** Abstand des Punkts von der Linie in Metern. */
    private static double aside(double[] p, double[] a, double[] b) {
        double narrow = Math.cos(Math.toRadians(a[1]));
        double dx = (b[0] - a[0]) * narrow;
        double dy = b[1] - a[1];
        double x = (p[0] - a[0]) * narrow;
        double y = p[1] - a[1];
        double near = Math.min(1, Math.max(0, (x * dx + y * dy) / (dx * dx + dy * dy)));
        return Math.hypot(x - near * dx, y - near * dy) * 111_195;
    }

    /** Anfahrten der Ehrenamtlichen und Verfolgungen behalten ihre Kreuzungen und trotzdem die Kurven. */
    @Test
    void anOutlineKeepsCurvesAndJunctions() {
        int n = 300;
        double[][] points = new double[n][];
        long[] times = new long[n];
        for (int i = 0; i < n; i++) {
            // Zweimal rechtwinklig abbiegen.
            double along = Math.min(i, 100) + Math.max(0, i - 200);
            double across = Math.max(0, Math.min(i - 100, 100));
            points[i] = new double[] {11 + along * 0.0001, 50 + across * 0.0001};
            times[i] = i * 1000L;
        }
        Route outline = new Route(3000, times[n - 1], points, times, new int[] {50, 150, 250}, false).outline(8);
        assertThat(Arrays.asList(outline.points())).hasSize(7).contains(points[0], points[100], points[200], points[n - 1]);
        assertThat(Arrays.stream(outline.junctions()).mapToObj(j -> outline.points()[j])).containsExactly(points[50], points[150], points[250]);
        assertThat(outline.deviation()).isLessThan(1);
    }

    @Test
    void leavesTimeForBrakingAtJunctions() {
        // Kreuzungen alle rund 300 Meter: Der Browser holt höchstens 14 Prozent der Zeit wieder herein.
        double step = 300 / 111_195.0;
        double[][] points = new double[11][];
        long[] times = new long[11];
        for (int i = 0; i < points.length; i++) {
            points[i] = new double[] {11, 50 + i * step};
            times[i] = i * 6000L;
        }
        Route route = new Route(3000, 60_000, points, times, new int[] {1, 2, 3, 4, 5, 6, 7, 8, 9}, true);
        long plain = route.capped(100).timeMs();
        assertThat(route.cappedWithBraking(100).timeMs()).isBetween(Math.round(plain / 0.861), Math.round(plain / 0.859));
        assertThat(route.cappedWithBraking(400).timeMs()).as("ohnehin langsam genug").isEqualTo(60_000);
        // Liegt nur eine Kreuzung auf dem Weg, sind es knapp drei Sekunden davor und dahinter.
        Route open = new Route(3000, 60_000, points, times, new int[] {5}, true);
        assertThat(open.cappedWithBraking(100).timeMs() - plain).isBetween(5_500L, 6_300L);
    }
}
