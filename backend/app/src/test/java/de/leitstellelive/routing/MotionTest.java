package de.leitstellelive.routing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MotionTest {

    private static final double METERS = 1 / 111_195.0;

    /** Strecke aus Metern nach Osten und Norden, überall mit demselben Tempo. */
    private static Route road(double kmh, int[] junctions, boolean emergency, double[]... xy) {
        double[][] points = new double[xy.length][];
        long[] times = new long[xy.length];
        double meters = 0;
        for (int i = 0; i < xy.length; i++) {
            points[i] = new double[] {xy[i][0] * METERS, xy[i][1] * METERS};
            meters += i == 0 ? 0 : Math.hypot(xy[i][0] - xy[i - 1][0], xy[i][1] - xy[i - 1][1]);
            times[i] = Math.round(meters / kmh * 3600);
        }
        return new Route(meters, times[times.length - 1], points, times, junctions, emergency);
    }

    /** Tempo in km/h rund um einen Ort der Strecke. */
    private static double speedAt(Route route, double x, double y) {
        double best = Double.MAX_VALUE;
        double speed = 0;
        for (int i = 1; i < route.times().length; i++) {
            double[] a = route.points()[i - 1];
            double[] b = route.points()[i];
            double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
            double away = Math.hypot((a[0] + b[0]) / 2 / METERS - x, (a[1] + b[1]) / 2 / METERS - y);
            if (length > 0 && away < best) {
                best = away;
                speed = length / METERS / (route.times()[i] - route.times()[i - 1]) * 3600;
            }
        }
        return speed;
    }

    private static double fastest(Route route) {
        double most = 0;
        for (int i = 1; i < route.times().length; i++) {
            double length = Math.hypot(route.points()[i][0] - route.points()[i - 1][0], route.points()[i][1] - route.points()[i - 1][1]) / METERS;
            most = Math.max(most, length / Math.max(1, route.times()[i] - route.times()[i - 1]) * 3600);
        }
        return most;
    }

    @Test
    void startsAndStopsLikeARealVehicle() {
        Route plan = road(50, new int[0], false, new double[] {0, 0}, new double[] {1000, 0});
        Route car = Motion.of("car", false).drive(plan);
        Route crane = Motion.of("heavy", false).drive(plan);
        assertThat(car.smooth()).isTrue();
        assertThat(car.timeMs() - plan.timeMs()).isBetween(4000L, 8000L);
        assertThat(crane.timeMs()).isGreaterThan(car.timeMs() + 2000);
        assertThat(fastest(crane)).isLessThan(50.5);
        assertThat(speedAt(car, 5, 0)).isLessThan(30);
        assertThat(speedAt(car, 500, 0)).isBetween(49.0, 50.5);
        assertThat(speedAt(car, 997, 0)).isLessThan(30);
        assertThat(car.points().length).as("nur so viele Punkte wie nötig").isLessThan(20);
        assertThat(car.times()).isSorted();
        assertThat(car.points()[car.points().length - 1]).isEqualTo(plan.points()[1]);
    }

    @Test
    void slowsDownForSharpBendsButNotForWideOnes() {
        Route corner = Motion.of("truck", false).drive(road(50, new int[0], false, new double[] {0, 0}, new double[] {500, 0}, new double[] {500, 500}));
        assertThat(speedAt(corner, 499, 0)).isBetween(12.0, 28.0);
        assertThat(speedAt(corner, 250, 0)).isGreaterThan(48);
        double[][] wide = new double[21][];
        for (int i = 0; i <= 20; i++) {
            double turn = Math.PI / 2 * i / 20;
            wide[i] = new double[] {800 * Math.sin(turn), 800 * (1 - Math.cos(turn))};
        }
        assertThat(speedAt(Motion.of("car", false).drive(road(100, new int[0], false, wide)), 800 * Math.sin(Math.PI / 4), 800 * (1 - Math.cos(Math.PI / 4)))).isGreaterThan(95);
    }

    @Test
    void waitsAtRedLightsExactlyAsLongAsPlanned() {
        Route plan = road(50, new int[] {1}, false, new double[] {0, 0}, new double[] {500, 0}, new double[] {1000, 0}).haltAt(1, 20_000);
        Route driven = Motion.of("van", false).drive(plan);
        int stop = 0;
        while (driven.points()[stop] != plan.points()[1]) {
            stop++;
        }
        assertThat(driven.times()[stop + 1] - driven.times()[stop]).isBetween(19_999L, 20_001L);
        assertThat(driven.junctions()).containsExactly(stop);
        assertThat(speedAt(driven, 497, 0)).isLessThan(30);
    }

    @Test
    void blueLightsBrakeAtCrossingsInTownOnly() {
        double[][] straight = {{0, 0}, {500, 0}, {1000, 0}};
        Route town = Motion.of("truck", true).drive(road(60, new int[] {1}, true, straight));
        assertThat(speedAt(town, 498, 0)).isBetween(36.0, 48.0);
        Route open = Motion.of("car", true).drive(road(130, new int[] {1}, true, straight));
        assertThat(speedAt(open, 498, 0)).isGreaterThan(100);
        assertThat(speedAt(Motion.of("truck", false).drive(road(60, new int[] {1}, false, straight)), 498, 0)).isGreaterThan(58);
    }

    /** Eine gewöhnliche Fahrt durch die Stadt: Damit das Spiel flott bleibt, kostet das echte Fahren nicht zu viel. */
    @Test
    void doesNotCostTooMuchTime() {
        double[][] xy = new double[17][];
        int[] junctions = new int[15];
        for (int i = 0; i < 17; i++) {
            xy[i] = new double[] {250 * ((i + 2) / 4), 250 * (i - (i + 2) / 4)};
            if (i > 0 && i < 16) {
                junctions[i - 1] = i;
            }
        }
        for (String size : new String[] {"car", "van", "truck", "heavy"}) {
            for (boolean emergency : new boolean[] {true, false}) {
                Route plan = road(emergency ? 65 : 50, junctions, emergency, xy);
                double loss = (double) Motion.of(size, emergency).drive(plan).timeMs() / plan.timeMs();
                assertThat(loss).as(size + emergency).isBetween(1.04, 1.35);
            }
        }
    }

    /** Zwei Punkte an derselben Stelle sind kein Halt, auch wenn dazwischen ein paar Millisekunden liegen. */
    @Test
    void doubledPointsAreNoStop() {
        Route plain = road(50, new int[0], false, new double[] {0, 0}, new double[] {1000, 0});
        Route plan = road(50, new int[0], false, new double[] {0, 0}, new double[] {500, 0}, new double[] {500, 0}, new double[] {1000, 0});
        long[] times = plan.times().clone();
        times[2] += 5;
        times[3] += 5;
        Route doubled = Motion.of("van", false).drive(new Route(plan.distance(), times[3], plan.points(), times, plan.junctions(), false));
        assertThat(doubled.timeMs() - Motion.of("van", false).drive(plain).timeMs()).isBetween(-500L, 1000L);
    }

    private static double at(Route route, long millis) {
        return route.positionAt(java.time.Instant.EPOCH, java.time.Instant.EPOCH.plusMillis(millis)).lon();
    }

    @Test
    void startAndStopSurviveSimplifying() {
        double[][] xy = new double[400][];
        for (int i = 0; i < 400; i++) {
            xy[i] = new double[] {i * 100, 40 * Math.sin(i / 3.0)};
        }
        Route driven = Motion.of("truck", true).drive(road(80, new int[0], true, xy));
        Route sent = driven.simplified(500);
        for (long at : new long[] {2_000, 5_000, driven.timeMs() - 5_000, driven.timeMs() - 2_000}) {
            assertThat(at(sent, at)).as("nach " + at + " ms").isCloseTo(at(driven, at), org.assertj.core.data.Offset.offset(15 * METERS));
        }
    }

    @Test
    void toleratesStrangeRoutes() {
        Route dense = road(50, new int[] {1, 2}, true, new double[] {0, 0}, new double[] {0.5, 0}, new double[] {0.5, 0}, new double[] {1, 0}, new double[] {0, 0});
        for (Route route : new Route[] {dense, new Route(0, 0, new double[][] {{11, 50}}, new long[] {0}),
                new Route(5, 1000, new double[][] {{11, 50}, {11, 50}}, new long[] {0, 1000}), Route.straight(new LatLon(50, 11), new LatLon(50.5, 11.5), 250)}) {
            Route driven = Motion.air().drive(route);
            assertThat(driven.times()).isSorted();
            assertThat(driven.timeMs()).isBetween(route.timeMs(), route.timeMs() + 60_000);
        }
    }

    /** Ein Hubschrauber ist nach wenigen Hundert Metern auf Reisetempo, auch kurze Flüge gehen schnell. */
    @Test
    void helicoptersReachTheirCruisingSpeedSoon() {
        Route route = Route.straight(new LatLon(50, 11), new LatLon(50.045, 11), 240);
        assertThat(Motion.air().drive(route).timeMs()).isLessThan(route.timeMs() + 26_000);
    }
}
