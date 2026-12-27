package de.leitstellelive.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Instant;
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
    void capsOnlyWhatIsTooFast() {
        // Zweimal rund 1111 Meter: erst mit 200, dann mit 50 km/h.
        Route route = new Route(2224, 100_000, new double[][] {{11, 50}, {11, 50.01}, {11, 50.02}}, new long[] {0, 20_000, 100_000}, new int[] {1}, true);
        Route slower = route.capped(100);
        assertThat(slower.times()[1]).isBetween(39_900L, 40_200L);
        assertThat(slower.timeMs() - slower.times()[1]).isEqualTo(80_000);
        assertThat(slower.junctions()).containsExactly(1);
        assertThat(route.capped(250).timeMs()).isEqualTo(100_000);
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
