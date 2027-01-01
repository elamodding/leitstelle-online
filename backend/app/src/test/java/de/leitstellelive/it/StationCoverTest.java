package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.missions.Dispatchers;
import de.leitstellelive.routing.LatLon;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Wachbesetzung: Ein Fahrzeug aus der Nachbarschaft stellt sich an einer leeren Wache bereit. */
class StationCoverTest extends AdminFixtures {

    private static final String PATH = "/api/v1/staging";
    private static final LatLon NEXT_DOOR = new LatLon(52.560, 13.440);

    @Autowired
    private Dispatchers dispatchers;
    private Client player;
    private long station;
    private long car;
    private long neighbour;

    @BeforeEach
    void twoStations() {
        usual();
        settings.set("cover.minMinutes", 0);
        calm();
        player = rich();
        station = station(player);
        car = vehicle(player, station);
        neighbour = station(player, NEXT_DOOR);
    }

    @AfterEach
    void usual() {
        settings.set("feature.stationCover", true);
        settings.set("cover.minMinutes", 5);
        settings.set("cover.maxKm", 30);
        travelMillis = 200;
    }

    /** Das einzige Fahrzeug der Wache ist bei einem langen Einsatz. */
    private long leave() {
        long mission = mission(player, 600, 1000);
        ok(player.alarm(mission, car));
        eventually().until(vehicleStatus(car), s -> s == 4);
        return mission;
    }

    private JsonNode gaps() {
        return player.get(PATH + "/gaps").body();
    }

    private Response cover(long vehicle) {
        return player.post(PATH + "/covers", Map.of("buildingId", station, "vehicleId", vehicle));
    }

    private long covering() {
        return db.sql("SELECT count(*) FROM staging_areas WHERE covers_id = :id").param("id", station).query(Long.class).single();
    }

    @Test
    void aNeighbourStepsInUntilTheOwnVehicleIsBack() {
        long first = vehicle(player, neighbour);
        assertThat(gaps()).as("Das Fahrzeug steht auf der Wache").isEmpty();
        long mission = leave();
        assertThat(gaps()).as("Die Nachbarwache wäre selbst leer").isEmpty();
        vehicle(player, neighbour);
        JsonNode gap = gaps().get(0);
        assertThat(gap.get("buildingId").asLong()).isEqualTo(station);
        assertThat(gap.get("vehicleId").asLong()).isEqualTo(first);
        assertThat(gap.get("fromId").asLong()).isEqualTo(neighbour);
        assertThat(gap.get("seconds").asLong()).isBetween(200L, 1200L);

        Response sent = cover(first);
        ok(sent);
        assertThat(sent.body().get("coversId").asLong()).isEqualTo(station);
        long area = sent.body().get("id").asLong();
        assertThat(gaps()).isEmpty();
        assertThat(cover(first).status()).as("schon besetzt").isEqualTo(409);
        eventually().until(vehicleStatus(first), s -> s == 2);
        // Zählt nicht zu den selbst eingerichteten Räumen.
        settings.set("staging.max", 1);
        ok(player.post(PATH, Map.of("name", "Raum Nord", "position", NEXT_DOOR)));
        settings.set("staging.max", 3);

        ok(player.recall(mission, car));
        eventually().until(vehicleStatus(car), s -> s == 2);
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'staging.cover' AND ref_id = :id").param("id", area).update();
        eventually().until(() -> covering() == 0);
        eventually().until(() -> value("SELECT count(*) FROM vehicles WHERE id = :id AND status = 2 AND staging_id IS NULL", first, Long.class) == 1);
    }

    @Test
    void onlyReasonableSuggestionsAppear() {
        vehicle(player, neighbour);
        vehicle(player, neighbour);
        leave();
        assertThat(gaps()).hasSize(1);
        settings.set("cover.maxKm", 1);
        assertThat(gaps()).as("zu weit").isEmpty();
        settings.set("cover.maxKm", 30);
        settings.set("cover.minMinutes", 5);
        assertThat(gaps()).as("gerade erst ausgerückt").isEmpty();
        settings.set("cover.minMinutes", 0);
        assertThat(cover(car).status()).as("eigenes Fahrzeug").isEqualTo(400);
        Client other = rich();
        assertThat(other.post(PATH + "/covers", Map.of("buildingId", station, "vehicleId", car)).status()).isEqualTo(404);
        settings.set("feature.stationCover", false);
        assertThat(gaps()).isEmpty();
        assertThat(covering()).isZero();
    }

    @Test
    void aTransportLeavesTheStationEmptyAndOtherBuildingsAreRefused() {
        long helper = vehicle(player, neighbour);
        vehicle(player, neighbour);
        assertThat(cover(helper).status()).as("nicht leer").isEqualTo(409);
        leave();
        String since = gaps().get(0).get("since").asText();
        db.sql("UPDATE vehicles SET current_mission_id = NULL, status = 7 WHERE id = :id").param("id", car).update();
        assertThat(gaps().get(0).get("since").asText()).isEqualTo(since);
        settings.set("cover.maxKm", 1);
        assertThat(cover(helper).status()).as("zu weit").isEqualTo(409);
        assertThat(covering()).isZero();
        settings.set("cover.maxKm", 30);
        ok(cover(helper));
    }

    private void allowCovering(long center) {
        ok(player.send("PUT", "/api/v1/buildings/" + center + "/control/rules", Map.of("mode", "AWAY", "waitMinutes", 5, "orgs", List.of(), "reserve", 0, "maxKm", 0,
                "minCredits", 0, "newMissions", false, "cover", true), true));
    }

    @Test
    void dispatchersCoverAndThenSendTheVehicleFromThere() {
        long first = vehicle(player, neighbour);
        vehicle(player, neighbour);
        building(player, "rettungswache", "Rettungswache");
        Response built = player.post("/api/v1/buildings", Map.of("type", "leitstelle", "name", "ILS", "lat", BERLIN.lat(), "lon", BERLIN.lon(), "control", "IRLS"));
        ok(built);
        long center = built.body().get("id").asLong();
        ok(player.post("/api/v1/buildings/" + center + "/dispatchers", null));
        db.sql("UPDATE dispatchers SET trained_at = now() - interval '1 minute' WHERE building_id = :id").param("id", center).update();
        leave();
        db.sql("UPDATE users SET last_seen = now() - interval '1 hour' WHERE id = :id").param("id", player.id).update();
        db.sql("DELETE FROM jobs WHERE type IN ('mission.dispatch', 'mission.generate') AND ref_id = :id").param("id", player.id).update();
        dispatchers.run(player.id);
        assertThat(covering()).as("ohne die Regel").isZero();

        allowCovering(center);
        db.sql("UPDATE users SET last_seen = now() - interval '1 hour' WHERE id = :id").param("id", player.id).update();
        dispatchers.run(player.id);
        assertThat(covering()).isEqualTo(1);
        eventually().until(vehicleStatus(first), s -> s == 2);

        // Neue Regeln beenden die Pause nach dem vergeblichen Durchgang davor.
        allowCovering(center);
        // Beide übrigen Fahrzeuge werden gebraucht, das an der leeren Wache zählt mit.
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":2}]", 600, 1000, List.of(), List.of());
        db.sql("UPDATE users SET last_seen = now() - interval '1 hour' WHERE id = :id").param("id", player.id).update();
        dispatchers.run(player.id);
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", first, Long.class)).isEqualTo(mission);
    }
}
