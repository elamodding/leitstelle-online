package de.leitstellelive.vehicles;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.routing.Route;
import org.junit.jupiter.api.Test;

class TrafficLightsTest {

    /** 4 Kilometer nach Norden, erst mit 50 km/h, dann schneller als auf jeder Straße mit Ampeln. */
    private static Route route() {
        return new Route(4448, 230_000, new double[][] {{11, 50}, {11, 50.02}, {11, 50.04}}, new long[] {0, 160_000, 230_000}, new int[] {1}, false);
    }

    @Test
    void waitsWhereALightStands() {
        Route waiting = TrafficLights.along(route(), (lat, lon) -> Math.abs(lat - 50.01) < 0.0005, () -> 30_000);
        assertThat(waiting.timeMs()).isEqualTo(260_000);
        assertThat(waiting.points().length).isEqualTo(5);
        assertThat(waiting.points()[1][1]).isBetween(50.0094, 50.0106);
        assertThat(waiting.times()[2] - waiting.times()[1]).isEqualTo(30_000);
        assertThat(waiting.junctions()).as("die Kreuzung bleibt an ihrem Ort").containsExactly(3);
        assertThat(waiting.points()[3][1]).isEqualTo(50.02);
        assertThat(waiting.times()).isSorted();
    }

    @Test
    void ignoresGreenLightsAndTheOnesBesideTheMotorway() {
        assertThat(TrafficLights.along(route(), (lat, lon) -> true, () -> 0).timeMs()).isEqualTo(230_000);
        assertThat(TrafficLights.along(route(), (lat, lon) -> lat > 50.0205, () -> 30_000).timeMs()).isEqualTo(230_000);
    }
}
