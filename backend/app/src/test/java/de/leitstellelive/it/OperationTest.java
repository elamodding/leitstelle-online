package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.missions.Operations;
import de.leitstellelive.missions.PatrolService;
import de.leitstellelive.routing.RoutingClient.SnappedPoint;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Kontrollstellen, Übungen und Streifenfahrten. */
class OperationTest extends StaffFixtures {

    @Autowired
    Operations operations;
    @Autowired
    PatrolService patrols;

    @BeforeEach
    void everyRoadHasAName() {
        routing.snaps = p -> Optional.of(new SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
    }

    private JsonNode state(Client player) {
        return player.get("/api/v1/state").body();
    }

    private JsonNode mission(Client player, long id) {
        for (JsonNode m : state(player).get("missions")) {
            if (m.get("id").asLong() == id) {
                return m;
            }
        }
        return null;
    }

    private long police(Client player, int cars) {
        long station = building(player, "polizeirevier", "Revier");
        for (int i = 0; i < cars; i++) {
            bought(player, station, "fustw");
        }
        return station;
    }

    private long[] cars(Client player) {
        long[] ids = new long[state(player).get("vehicles").size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = state(player).get("vehicles").get(i).get("id").asLong();
        }
        return ids;
    }

    private Response checkpoint(Client player, long station, int minutes) {
        return player.post("/api/v1/operations/checkpoint", Map.of("buildingId", station, "guard", "POLICE", "vehicles", 2, "minutes", minutes));
    }

    @Test
    void checkpointFindsSomethingAndPaysForTheTimeItStood() {
        Client player = rich();
        long station = police(player, 2);
        assertThat(checkpoint(player, station, 500).status()).isEqualTo(400);
        Response created = checkpoint(player, station, 60);
        assertThat(created.status()).as("%s", created.body()).isEqualTo(200);
        long id = created.body().get("id").asLong();
        assertThat(mission(player, id).get("special").asText()).isEqualTo("CHECKPOINT");
        long[] cars = cars(player);
        player.alarm(id, cars[0], cars[1]);
        eventually().untilAsserted(() -> assertThat(mission(player, id).hasNonNull("workEndsAt")).isTrue());

        settings.set("checkpoint.findMinutes", 1);
        operations.run(id);
        assertThat(state(player).get("missions")).hasSize(2);

        db.sql("UPDATE missions SET work_ends_at = work_ends_at - interval '30 minutes' WHERE id = :id").param("id", id).update();
        long before = state(player).get("me").get("credits").asLong();
        assertThat(player.send("DELETE", "/api/v1/operations/" + id, null, true).status()).isEqualTo(204);
        long paid = state(player).get("me").get("credits").asLong() - before;
        assertThat(paid).isBetween(470L, 500L);
        assertThat(player.send("DELETE", "/api/v1/operations/" + id, null, true).status()).isEqualTo(404);
    }

    @Test
    void exercisePaysNothingAndIsLimitedPerDay() {
        Client player = rich();
        long station = police(player, 1);
        String key = player.get("/api/v1/missions/possible?filter=READY&org=police").body().get("entries").get(0).get("key").asText();
        Map<String, Object> request = Map.of("buildingId", station, "template", key);
        long id = player.post("/api/v1/operations/exercise", request).body().get("id").asLong();
        JsonNode mission = mission(player, id);
        assertThat(mission.get("special").asText()).isEqualTo("EXERCISE");
        assertThat(mission.get("credits").asLong()).isZero();
        assertThat(mission.get("keyword").asText()).startsWith("Übung: ");
        assertThat(player.post("/api/v1/operations/exercise", request).status()).isEqualTo(200);
        assertThat(player.post("/api/v1/operations/exercise", request).status()).isEqualTo(200);
        assertThat(player.post("/api/v1/operations/exercise", request).status()).isEqualTo(409);
        assertThat(player.post("/api/v1/operations/exercise", Map.of("buildingId", station, "template", "grossbrand")).status()).isEqualTo(400);
    }

    @Test
    void patrolDrivesTheRouteStaysAvailableAndSeesSomething() {
        Client player = rich();
        long station = police(player, 1);
        JsonNode home = state(player).get("buildings").get(0);
        double lat = home.get("lat").asDouble();
        double lon = home.get("lon").asDouble();
        List<Map<String, Double>> points = List.of(Map.of("lat", lat + 0.03, "lon", lon), Map.of("lat", lat, "lon", lon + 0.03));
        JsonNode preview = player.post("/api/v1/patrols/preview", Map.of("points", points)).body();
        assertThat(preview.get("meters").asLong()).isPositive();
        assertThat(player.post("/api/v1/patrols/0", Map.of("name", "Runde", "points", points)).status()).isEqualTo(204);
        long route = state(player).get("patrols").get("routes").get(0).get("id").asLong();
        long car = cars(player)[0];
        Map<String, Object> start = Map.of("vehicleIds", List.of(car), "rounds", 2);
        assertThat(player.post("/api/v1/patrols/" + route + "/start", start).body().get("sent").asInt()).isEqualTo(1);
        assertThat(state(player).get("patrols").get("running")).hasSize(1);
        JsonNode vehicle = state(player).get("vehicles").get(0);
        assertThat(vehicle.get("status").asInt()).isEqualTo(1);
        assertThat(vehicle.get("route").get("distance").asDouble()).isGreaterThan(2 * preview.get("meters").asDouble() * 0.9);

        patrols.run(car);
        assertThat(state(player).get("missions")).hasSize(1);
        long mission = state(player).get("missions").get(0).get("id").asLong();
        assertThat(player.alarm(mission, car).body().get("alarmed")).hasSize(1);
        assertThat(state(player).get("patrols").get("running")).isEmpty();
        assertThat(rich().post("/api/v1/patrols/" + route + "/start", start).status()).isEqualTo(404);
        assertThat(station).isPositive();
    }
}
