package de.leitstellelive.vehicles;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.buildings.BuildingService.Responder;
import de.leitstellelive.routing.Route;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Anfahrt der Ehrenamtlichen: normales Tempo, ab und zu eine rote Ampel. */
class TurnoutTest {

    private static final Instant ALARM = Instant.parse("2026-12-26T10:00:00Z");
    private static final int POINTS = 60;

    /** Geradeaus nach Norden, je Abschnitt 5 Sekunden, alle 10 Punkte eine Kreuzung. */
    private static Route home() {
        double[][] points = new double[POINTS][];
        long[] times = new long[POINTS];
        for (int i = 0; i < POINTS; i++) {
            points[i] = new double[] {11.5, 50 + i * 0.0005};
            times[i] = i * 5000L;
        }
        return new Route(3280, times[POINTS - 1], points, times, new int[] {10, 20, 30, 40, 50}, false);
    }

    private static double fastest(Route route) {
        double result = 0;
        for (int i = 1; i < route.points().length; i++) {
            double way = Math.abs(route.points()[i][1] - route.points()[i - 1][1]);
            long time = route.times()[i] - route.times()[i - 1];
            assertThat(time).isPositive();
            result = Math.max(result, way / time);
        }
        return result;
    }

    @Test
    void nobodyDrivesFasterThanTheRoadAllows() {
        Route home = home().outline(24);
        assertThat(home.points().length).isLessThanOrEqualTo(24);
        assertThat(home.junctions()).hasSize(5);
        assertThat(home.points()[home.junctions()[0]][1]).isEqualTo(50.005);
        for (long window : new long[] {5000, 40_000, 115_000, 600_000}) {
            List<Responder> coming = Turnout.responders(List.of(home), 200, ALARM, window, 0.3);
            assertThat(coming).hasSize(200).allSatisfy(r -> {
                assertThat(fastest(r.route())).isLessThanOrEqualTo(0.0005 / 5000 * 1.01);
                assertThat(r.departAt()).isAfterOrEqualTo(ALARM);
                assertThat(r.arriveAt()).isEqualTo(r.departAt().plusMillis(r.route().timeMs())).isBeforeOrEqualTo(ALARM.plusMillis(window));
                assertThat(r.route().times()[r.route().times().length - 1]).isEqualTo(r.route().timeMs());
                assertThat(r.route().points()[r.route().points().length - 1][1]).isEqualTo(home().points()[POINTS - 1][1]);
            });
        }
        assertThat(Turnout.responders(List.of(home), 200, ALARM, 115_000, 0.3)).as("rote Ampeln")
                .anyMatch(r -> halts(r.route()) > 0).anyMatch(r -> halts(r.route()) == 0).allMatch(r -> halts(r.route()) <= 2);
    }

    private static int halts(Route route) {
        int result = 0;
        for (int i = 1; i < route.points().length; i++) {
            result += route.points()[i][1] == route.points()[i - 1][1] ? 1 : 0;
        }
        return result;
    }
}
