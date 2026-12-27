package de.leitstellelive.vehicles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.Traffic.Kind;
import de.leitstellelive.vehicles.Traffic.Obstacle;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TrafficTest {

    private static final double KM = 1 / 111.32;

    private static Obstacle jam(double lat, double lon, int radius) {
        return new Obstacle(1, Kind.JAM, lat, lon, radius, "B 6", Instant.EPOCH);
    }

    @Test
    void onlyThePartInsideTheJamTakesLonger() {
        Route route = new Route(4000, 400_000, new double[][] {{10, 50}, {10, 50 + 2 * KM}, {10, 50 + 4 * KM}}, new long[] {0, 200_000, 400_000});
        // Der Stau reicht von Kilometer 0,5 bis 1,5, das sind 100 von 400 Sekunden.
        Route slow = Traffic.slowed(route, jam(50 + KM, 10, 500), 3);
        assertThat(slow.timeMs()).isCloseTo(700_000L, within(500L));
        assertThat(slow.times()[2] - slow.times()[1]).isEqualTo(200_000);
        assertThat(Traffic.slowed(route, jam(50 + KM, 10.1, 500), 3)).isSameAs(route);
    }

    @Test
    void shareInsideCoversEntryExitAndMissing() {
        double[] a = {10, 50};
        double[] b = {10, 50 + KM};
        assertThat(Traffic.inside(a, b, jam(50, 10, 250))).isCloseTo(0.25, within(0.001));
        assertThat(Traffic.inside(a, b, jam(50.0045, 10, 5000))).isEqualTo(1);
        assertThat(Traffic.inside(a, b, jam(50 - KM, 10, 250))).isZero();
        assertThat(Traffic.inside(a, a, jam(50, 10, 250))).isZero();
    }
}
