package de.leitstellelive.vehicles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.Traffic.Kind;
import de.leitstellelive.vehicles.Traffic.Obstacle;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class TrafficTest {

    private static final double KM = 1 / 111.32;

    private static Obstacle jam(double lat, double lon, int radius) {
        return new Obstacle(1, Kind.JAM, lat, lon, radius, "B 6", false, Instant.EPOCH);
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

    /** Neben der Autobahn läuft oft eine Landstraße. Wer dort fährt, steht nicht im Stau. */
    @Test
    void aMotorwayJamLeavesTheRoadNextToItAlone() {
        Obstacle jam = new Obstacle(1, Kind.JAM, 50 + KM, 10, 500, "A 9", true, Instant.EPOCH);
        double[][] points = {{10, 50}, {10, 50 + 2 * KM}};
        Route country = new Route(2000, 144_000, points, new long[] {0, 144_000});
        assertThat(Traffic.slowed(country, jam, 3)).isSameAs(country);
        Route motorway = new Route(2000, 60_000, points, new long[] {0, 60_000});
        assertThat(Traffic.slowed(motorway, jam, 3).timeMs()).isCloseTo(150_000L, within(500L));
    }

    @Test
    void theNumberOfJamsFollowsTheDayAndMeetsTheAverage() {
        ZonedDateTime monday = ZonedDateTime.of(2027, 1, 4, 0, 0, 0, 0, ZoneId.of("Europe/Berlin"));
        assertThat(Traffic.expected(55, monday.plusHours(16))).isBetween(140, 200);
        assertThat(Traffic.expected(55, monday.plusHours(3))).isLessThan(10);
        assertThat(Traffic.expected(55, monday.plusDays(4).plusHours(16))).isGreaterThan(Traffic.expected(55, monday.plusHours(16)));
        assertThat(Traffic.expected(0, monday.plusHours(16))).isZero();
        assertThat(IntStream.range(0, 168).map(h -> Traffic.expected(55, monday.plusHours(h))).average().orElseThrow()).isCloseTo(55, within(1.0));
    }
}
