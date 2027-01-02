package de.leitstellelive.vehicles;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FittedRoutesTest {

    private final FittedRoutes fitted = new FittedRoutes();

    private static Vehicle vehicle(long id, long version, Route route) {
        return new Vehicle(id, 1, 1, 1, "Florian", 6, 3, null, route, null, null, 52.5, 13.4, version, Map.of(), false, List.of(), null, List.of(), null, false, false, null,
                false, false, false, null, true, null, false, null, Map.of(), null, null, false, null, null, 0, 0, null, null);
    }

    private static Route winding(int points) {
        double[][] all = new double[points][];
        long[] times = new long[points];
        for (int i = 0; i < points; i++) {
            all[i] = new double[] {13.4 + i * 0.0008, 52.5 + 0.02 * Math.sin(i / 9.0)};
            times[i] = i * 3600L;
        }
        return new Route(120_000, times[points - 1], all, times);
    }

    @Test
    void fewVehiclesKeepTheirWholeRoute() {
        assertThat(FittedRoutes.pointsEach(0)).isGreaterThan(2000);
        assertThat(FittedRoutes.pointsEach(20)).isGreaterThan(2000);
        Vehicle vehicle = vehicle(1, 1, winding(2000));
        assertThat(fitted.fit(vehicle, FittedRoutes.pointsEach(20))).isSameAs(vehicle);
        Vehicle waiting = vehicle(2, 1, null);
        assertThat(fitted.fit(waiting, 40)).isSameAs(waiting);
    }

    @Test
    void allTogetherStayWithinTheLimit() {
        for (int moving : new int[] {60, 120, 338, 1000, 1500}) {
            assertThat((long) moving * FittedRoutes.pointsEach(moving)).as("%s Fahrzeuge", moving).isLessThanOrEqualTo(60_000);
        }
        assertThat(FittedRoutes.pointsEach(100_000)).as("sonst fährt es neben der Straße").isEqualTo(40);
    }

    @Test
    void theShortRouteIsRememberedUntilTheVehicleChanges() {
        Route first = fitted.fit(vehicle(1, 1, winding(2000)), 95).route();
        assertThat(first.points().length).isLessThanOrEqualTo(95);
        assertThat(first.timeMs()).isEqualTo(1999 * 3600L);
        assertThat(first.points()[first.points().length - 1]).isEqualTo(winding(2000).points()[1999]);
        assertThat(fitted.fit(vehicle(1, 1, winding(2000)), 95).route()).isSameAs(first);
        assertThat(fitted.fit(vehicle(1, 2, winding(1000)), 95).route().timeMs()).isEqualTo(999 * 3600L);
    }
}
