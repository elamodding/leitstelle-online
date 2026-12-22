package de.leitstellelive.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.graphhopper.util.shapes.GHPoint;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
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
    void snapFindsStreetName() {
        assertThat(engine.snap(new GHPoint(50.0051, 11.005)).orElseThrow().street()).isEqualTo("Teststraße");
    }

    @Test
    void extractsPlacesAndAddresses() throws Exception {
        Path target = dir.resolve("geodata.tsv.gz");
        GeodataExtractor.extract(osm, target);
        try (var in = new GZIPInputStream(Files.newInputStream(target))) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertThat(text).contains("P\ttown\tMusterstadt\t95444\t12000\t50.0\t11.01")
                    .contains("A\tTeststraße\t7a\t95444\tMusterstadt\t50.005\t11.0049");
        }
    }
}
