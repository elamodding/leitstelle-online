package de.leitstellelive.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.graphhopper.util.shapes.GHPoint;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Testet gegen ein kleines, von Hand angelegtes Straßennetz (mini-netz.osm). */
class RouteEngineTest {

    @TempDir
    static Path dir;
    static RouteEngine engine;
    static Path osm;

    @BeforeAll
    static void importNetwork() throws Exception {
        osm = dir.resolve("mini-netz.osm");
        try (InputStream in = RouteEngineTest.class.getResourceAsStream("/mini-netz.osm")) {
            Files.copy(in, osm);
        }
        GraphFactory.importGraph(osm, dir.resolve("graph"));
        engine = new RouteEngine(GraphFactory.load(dir.resolve("graph")));
    }

    @AfterAll
    static void close() {
        engine.close();
    }

    @Test
    void routeFollowsRoadInsteadOfDirectTrack() {
        // Zwischen Punkt 1 und 3 gibt es einen direkten Feldweg, die Straße führt über Punkt 2.
        var route = engine.route(new GHPoint(50.0, 11.0), new GHPoint(50.0, 11.02)).orElseThrow();
        assertThat(Arrays.stream(route.points()).anyMatch(p -> p[1] > 50.009)).isTrue();
    }

    /** Mitten auf der einzigen Straße gibt es keinen Weg außen herum, neben der Strecke stört die Sperrung nicht. */
    @Test
    void detourAvoidsClosedRoads() {
        GHPoint from = new GHPoint(50.0, 11.0);
        GHPoint to = new GHPoint(50.0, 11.02);
        var direct = engine.route(from, to).orElseThrow();
        double[] middle = direct.points()[direct.points().length / 2];
        assertThat(engine.route(from, to, List.of(new GHPoint(middle[1], middle[0]))).map(RouteEngine.Route::timeMs))
                .isNotEqualTo(java.util.Optional.of(direct.timeMs()));
        assertThat(engine.route(from, to, List.of(new GHPoint(50.2, 11.3))).orElseThrow().timeMs()).isEqualTo(direct.timeMs());
    }

    @Test
    void timesAreMonotonicAndFasterOnMainRoad() {
        var route = engine.route(new GHPoint(50.0, 11.0), new GHPoint(50.0, 11.02)).orElseThrow();
        long[] t = route.times();
        assertThat(t).hasSameSizeAs(route.points()).isSorted();
        assertThat(t[0]).isZero();
        assertThat(t[t.length - 1]).isEqualTo(route.timeMs()).isPositive();
        int middle = 0;
        while (route.points()[middle][1] < 50.0099) {
            middle++;
        }
        // Gleich lange Hälften: erst Wohnstraße (30), dann Bundesstraße (100).
        assertThat(t[middle]).isGreaterThan(2 * (route.timeMs() - t[middle]));
    }

    /** Gerade über die Kreuzung und Abbiegen an der Einmündung zählen, geradeaus an der Einmündung vorbei nicht. */
    @Test
    void junctionsAreCrossingsAndTurns() {
        var turning = engine.route(new GHPoint(50.0, 11.022), new GHPoint(49.992, 11.04)).orElseThrow();
        assertThat(Arrays.stream(turning.junctions()).mapToObj(i -> turning.points()[i][0]))
                .containsExactly(11.03, 11.04);
        var straight = engine.route(new GHPoint(50.008, 11.04), new GHPoint(49.992, 11.04)).orElseThrow();
        assertThat(straight.junctions()).isEmpty();
    }

    @Test
    void samePointGivesTwoPoints() {
        var route = engine.route(new GHPoint(50.0, 11.0), new GHPoint(50.0, 11.0)).orElseThrow();
        assertThat(route.points().length).isGreaterThanOrEqualTo(2);
        assertThat(route.timeMs()).isZero();
    }

    @Test
    void matrixMatchesRouteAndReportsUnreachable() {
        GHPoint to = new GHPoint(50.0, 11.02);
        var result = engine.matrix(List.of(new GHPoint(50.0, 11.0), new GHPoint(48.0, 9.0)), to);
        long exact = engine.route(new GHPoint(50.0, 11.0), to).orElseThrow().timeMs();
        assertThat(result.get(0).timeMs()).isCloseTo(exact, org.assertj.core.data.Offset.offset(1000L));
        assertThat(result.get(1)).isNull();
    }

    @Test
    void coverageGrowsAlongTheRoadsUntilTheTimeIsUp() {
        var start = new CoverageMap.Source(50.0, 11.0, 1, 0, 0);
        long whole = engine.route(new GHPoint(50.0, 11.0), new GHPoint(50.0, 11.02)).orElseThrow().timeMs() / 1000;
        var half = engine.coverage(List.of(start), (int) whole / 2);
        var all = engine.coverage(List.of(start), (int) whole + 2);
        assertThat(half.zoom()).isEqualTo(17);
        assertThat(seconds(half)).allMatch(s -> s <= whole / 2).contains(0);
        assertThat(all.cells().length).isGreaterThan(half.cells().length);
        // Bis zum Ende der Straße stimmt die Zeit mit der Routenberechnung überein.
        assertThat(seconds(all).stream().mapToInt(s -> s).max().orElseThrow())
                .isCloseTo((int) whole, org.assertj.core.data.Offset.offset(3));
        // Der Feldweg zwischen Start und Ziel ist keine Straße: In der Mitte südlich der Kuppe bleibt eine Lücke.
        int y = y(50.0);
        assertThat(cells(all)).doesNotContainKey(x(11.01) + "/" + y).containsKey(x(11.0) + "/" + y);
    }

    @Test
    void fasterVehiclesAndMoreStationsCoverMore() {
        var slow = new CoverageMap.Source(50.0, 11.0, 1, 0, 0);
        var fast = new CoverageMap.Source(50.0, 11.0, 2, 0, 0);
        var other = new CoverageMap.Source(50.0, 11.02, 1, 0, 0);
        int size = engine.coverage(List.of(slow), 60).cells().length;
        assertThat(engine.coverage(List.of(fast), 60).cells().length).isGreaterThan(size);
        assertThat(engine.coverage(List.of(slow, other), 60).cells().length).isGreaterThan(size);
        // Mehr als das Höchsttempo hilft auch einem schnellen Fahrzeug nicht.
        assertThat(engine.coverage(List.of(new CoverageMap.Source(50.0, 11.0, 2, 0, 10)), 60).cells().length).isLessThan(size);
        // Zwei Tempi am selben Ort: Es zählt immer die kürzere Zeit.
        assertThat(cells(engine.coverage(List.of(slow, fast), 60)))
                .isEqualTo(cells(engine.coverage(List.of(fast), 60)));
        assertThat(engine.coverage(List.of(new CoverageMap.Source(48.0, 9.0, 1, 0, 0)), 60).cells()).isEmpty();
    }

    /** Bei einer Freiwilligen Feuerwehr vergeht vor der Abfahrt Zeit, die überall dazukommt. */
    @Test
    void turnoutDelayShortensTheReach() {
        var now = new CoverageMap.Source(50.0, 11.0, 2, 0, 0);
        var later = new CoverageMap.Source(50.0, 11.0, 2, 20, 0);
        var full = engine.coverage(List.of(now), 60);
        var delayed = engine.coverage(List.of(later), 60);
        assertThat(delayed.cells().length).isLessThan(full.cells().length);
        assertThat(seconds(delayed)).allMatch(s -> s >= 20 && s <= 60).contains(20);
        assertThat(engine.coverage(List.of(later), 20).cells()).isEmpty();
    }

    private static List<Integer> seconds(CoverageMap.Result result) {
        return List.copyOf(cells(result).values());
    }

    private static Map<String, Integer> cells(CoverageMap.Result result) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < result.cells().length; i += 3) {
            map.put(result.cells()[i] + "/" + result.cells()[i + 1], result.cells()[i + 2]);
        }
        return map;
    }

    private static int x(double lon) {
        return (int) ((lon + 180) / 360 * (1 << 17));
    }

    private static int y(double lat) {
        double rad = Math.toRadians(lat);
        return (int) ((1 - Math.log(Math.tan(rad) + 1 / Math.cos(rad)) / Math.PI) / 2 * (1 << 17));
    }

    @Test
    void snapFindsStreetName() {
        assertThat(engine.snap(new GHPoint(50.0051, 11.005)).orElseThrow().street()).isEqualTo("Teststraße");
    }

    @Test
    void extractsPlacesAndAddresses() throws Exception {
        Path target = dir.resolve("geodata.tsv.gz");
        GeodataExtractor.extract(osm, target, phase -> { });
        try (var in = new GZIPInputStream(Files.newInputStream(target))) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(text).contains("P\ttown\tMusterstadt\t95444\t12000\t50.0\t11.01")
                    .contains("A\tTeststraße\t7a\t95444\tMusterstadt\t50.005\t11.0049")
                    .contains("H\tTeststraße\t7a\t95444\tMusterstadt\t50.005\t11.0049")
                    // Hausnummern hängen meist am Umriss des Gebäudes.
                    .contains("H\tTeststraße\t9\t95444\t\t50.0\t11.0\n");
        }
    }

    @Test
    void terrainContainsShoresPeaksAndCoastButNoPondsHillsOrIslands() throws Exception {
        Path target = dir.resolve("terrain.tsv.gz");
        GeodataExtractor.extract(osm, target, phase -> { });
        try (var in = new GZIPInputStream(Files.newInputStream(target))) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("T")))
                    .containsExactlyInAnyOrder("T\tCOAST\t\t\t\t50.1\t11.0", "T\tWATER\tMustersee\t\t\t50.2\t11.0",
                            "T\tMOUNTAIN\tHoher Kopf\t\t\t50.5\t11.0", "T\tHOSPITAL\tMusterklinik\t\t\t50.0\t11.05");
        }
    }

    @Test
    void placesForMissionsKeepOnlyPublicNames() throws Exception {
        Path target = dir.resolve("orte.tsv.gz");
        GeodataExtractor.extract(osm, target, phase -> { });
        try (var in = new GZIPInputStream(Files.newInputStream(target))) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("O")))
                    .containsExactlyInAnyOrder("O\tSCHOOL\tGrundschule Musterstadt\t\t\t51.0\t11.0", "O\tFOREST\tMusterwald\t\t\t51.1\t11.0",
                            "O\tFIELD\t\t\t\t51.2\t11.0", "O\tFUEL\t\t\t\t51.3\t11.0", "O\tSIGNAL\t\t\t\t51.3\t11.4",
                            "O\tSTATION\tMusterstadt Hbf\t\t\t51.3\t11.1", "O\tHOSPITAL_SITE\tMusterklinik\t\t\t50.0\t11.05",
                            "O\tHOSPITAL_SITE\tKurklinik\t\t\t50.0\t11.06");
        }
    }

    @Test
    void bordersNameBothSidesAndSkipOtherCountries() throws Exception {
        Path target = dir.resolve("grenzen.tsv.gz");
        GeodataExtractor.extract(osm, target, phase -> { });
        try (var in = new GZIPInputStream(Files.newInputStream(target))) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("R") || l.startsWith("B")))
                    .containsExactlyInAnyOrder("R\tDISTRICT\tLandkreis Muster\t0\t\t0\t0", "R\tCITY\tMusterstadt\t1\t\t0\t0",
                            // Sitz laut Kreis, laut Namensliste und eine gewöhnliche Stadt. Dorf und doppelte Musterstadt fehlen.
                            "R\tSEAT\tKreissitz\t2\t\t0\t0", "R\tSEAT\tDöbeln\t3\t\t0\t0", "R\tTOWN\tKleinstadt\t4\t\t0\t0",
                            "B\t0,2\t11.0 52.1,11.0 52.0,11.2 52.0\t\t\t0\t0", "B\t0,1,3\t11.2 52.0,11.0 52.1\t\t\t0\t0",
                            "B\t1,4\t11.0 52.1,11.2 52.1,11.2 52.0\t\t\t0\t0");
        }
    }
}
