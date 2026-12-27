package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient.SnappedPoint;
import de.leitstellelive.vehicles.Traffic;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/** Staus und Sperrungen verlängern den Weg, Umleitungen führen außen herum. */
class RoadblockTest extends PersonFixtures {

    private static final LatLon FROM = new LatLon(52.0, 10.0);
    private static final LatLon TO = new LatLon(52.02, 10.0);

    @Autowired
    Traffic traffic;

    @BeforeEach
    void straightRoad() {
        settings.set("feature.traffic", true);
        settings.set("traffic.jamFactor", 4);
        settings.set("traffic.closureShare", 100);
        db.sql("DELETE FROM traffic_events").update();
        ReflectionTestUtils.setField(traffic, "cachedUntil", 0L);
        routing.detours = (from, to) -> Optional.empty();
    }

    @AfterEach
    void quietRoads() {
        settings.set("feature.traffic", false);
        db.sql("DELETE FROM traffic_events").update();
        routing.detours = (from, to) -> Optional.empty();
    }

    @Test
    void aClosureLeadsToADetourOrAShortStop() {
        assertThat(drive()).isEqualTo(100_000);
        obstacle("CLOSURE", 15);
        assertThat(drive()).isEqualTo(280_000);
        routing.detours = (from, to) -> Optional.of(road(150_000));
        assertThat(drive()).isEqualTo(150_000);
        settings.set("feature.traffic", false);
        assertThat(drive()).isEqualTo(100_000);
    }

    @Test
    void aJamSlowsTheTrafficDown() {
        obstacle("JAM", 5000);
        assertThat(drive()).isCloseTo(400_000L, within(10L));
    }

    @Test
    void newObstaclesAriseOnNamedRoadsAndAppearInTheGame() {
        Client player = rich();
        routing.snaps = p -> Optional.of(new SnappedPoint(p.lat(), p.lon(), "", 5));
        assertThat(arise()).isFalse();
        routing.snaps = p -> Optional.of(new SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
        for (int i = 0; i < 3; i++) {
            assertThat(arise()).isTrue();
        }
        assertThat(arise()).as("höchstens drei je Gegend").isFalse();
        JsonNode state = player.get("/api/v1/state").body().get("traffic");
        assertThat(state).hasSize(3);
        assertThat(state.get(0).get("kind").asText()).isEqualTo("CLOSURE");
        assertThat(state.get(0).get("street").asText()).isEqualTo("Teststraße");
        assertThat(Instant.parse(state.get(0).get("endsAt").asText())).isAfter(Instant.now());
    }

    /** Der Zeitplan findet die Wachen der Spieler, die gerade da sind, und räumt Vergangenes weg. */
    @Test
    void everyMinuteLooksAroundActivePlayers() {
        Client player = rich();
        building(player, "feuerwache", "Wache");
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        db.sql("INSERT INTO traffic_events (kind, lat, lon, radius, street, ends_at) VALUES ('JAM', 40, 10, 300, 'Alt', now() - interval '1 minute')").update();
        routing.snaps = p -> Optional.of(new SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
        settings.set("traffic.perHour", 60);
        traffic.minute();
        settings.set("traffic.perHour", 1.5);
        assertThat(db.sql("SELECT DISTINCT street FROM traffic_events").query(String.class).list()).containsExactly("Teststraße");
    }

    private boolean arise() {
        return Boolean.TRUE.equals(ReflectionTestUtils.invokeMethod(traffic, "arise", FROM));
    }

    private void obstacle(String kind, int radius) {
        db.sql("INSERT INTO traffic_events (kind, lat, lon, radius, street, ends_at) VALUES (:kind, 52.01, 10, :radius, 'B 6', now() + interval '1 hour')")
                .param("kind", kind).param("radius", radius).update();
        ReflectionTestUtils.setField(traffic, "cachedUntil", 0L);
    }

    private static Route road(long millis) {
        return new Route(2200, millis, new double[][] {{10, 52.0}, {10, 52.02}}, new long[] {0, millis});
    }

    /** Fahrzeit ohne Blaulicht. */
    private long drive() {
        return traffic(road(100_000)).timeMs();
    }

    private Route traffic(Route planned) {
        return ReflectionTestUtils.invokeMethod(traffic, "through", planned, FROM, TO, false);
    }
}
