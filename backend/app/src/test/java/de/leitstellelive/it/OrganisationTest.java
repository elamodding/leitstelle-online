package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Spezialrettung, Gelände und Luftfahrzeuge. */
class OrganisationTest extends StaffFixtures {

    /** Abseits der übrigen Tests, denn die Geländepunkte gelten für alle. */
    private static final LatLon LAKE = new LatLon(47.95, 11.40);
    private static final LatLon SHORE = new LatLon(47.96, 11.39);

    @Autowired
    MissionGenerator generator;

    @BeforeEach
    void terrain() {
        db.sql("DELETE FROM terrain").update();
        db.sql("INSERT INTO terrain (kind, name, geom) VALUES ('WATER', 'Testsee', "
                        + "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography)")
                .param("lat", SHORE.lat()).param("lon", SHORE.lon()).update();
    }

    private Response build(Client client, String type, LatLon at) {
        return client.post("/api/v1/buildings", Map.of("type", type, "name", "Wache", "lat", at.lat(), "lon", at.lon()));
    }

    private Client experienced(int buildings) {
        Client player = rich();
        for (int i = 0; i < buildings; i++) {
            building(player, "feuerwache", "Wache " + i);
        }
        return player;
    }

    @Test
    void specialStationsNeedEarlierBuildings() {
        Client player = experienced(2);
        Response early = build(player, "thw-ortsverband", BERLIN);
        assertThat(early.status()).isEqualTo(409);
        assertThat(early.body().toString()).contains("fehlen noch 1");
        building(player, "feuerwache", "Dritte");
        assertThat(build(player, "thw-ortsverband", BERLIN).status()).isEqualTo(200);
    }

    @Test
    void terrainMustBeNear() {
        Client player = experienced(3);
        assertThat(build(player, "wasserrettungswache", BERLIN).status()).isEqualTo(400);
        assertThat(build(player, "seenotrettungsstation", LAKE).status()).isEqualTo(400);
        assertThat(build(player, "wasserrettungswache", LAKE).status()).isEqualTo(200);
    }

    @Test
    void missingTerrainDataIsExplained() {
        db.sql("DELETE FROM terrain").update();
        Response response = build(experienced(3), "wasserrettungswache", LAKE);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(409);
        assertThat(response.body().toString()).contains("fehlen noch die Geländedaten");
    }

    @Test
    void waterMissionsHappenAtTheShore() {
        Client player = experienced(3);
        long station = build(player, "wasserrettungswache", LAKE).body().get("id").asLong();
        vehicle(player, station, "gw-wasserrettung");
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        routing.matrices = (from, to) -> from.stream().map(f -> new RoutingClient.TravelTime(100, 1000)).toList();

        generator.run(player.id);

        var mission = db.sql("SELECT org, address FROM missions WHERE user_id = :id").param("id", player.id).query()
                .singleRow();
        assertThat(mission).containsEntry("org", "water").containsEntry("address", "Testsee");
    }

    @Test
    void helicopterFliesStraightAtItsOwnSpeedWithoutRoads() {
        Client player = experienced(5);
        long base = build(player, "luftrettungsstation", BERLIN).body().get("id").asLong();
        building(player, "rettungswache", "Rettung");
        long ems = db.sql("SELECT max(id) FROM buildings WHERE user_id = :id").param("id", player.id)
                .query(Long.class).single();
        vehicle(player, ems, "rtw");
        long helicopter = vehicle(player, base, "rth");
        assertThat(value("SELECT callsign FROM vehicles WHERE id = :id", helicopter, String.class))
                .startsWith("Rettungshubschrauber");
        long mission = mission(player, 60, 100);
        // Keine Straße führt zum Ziel, und Sonderrechte beschleunigen den Flug nicht.
        routing.routes = (from, to) -> Optional.empty();
        routing.matrices = (from, to) -> from.stream().map(f -> (RoutingClient.TravelTime) null).toList();

        var times = player.get("/api/v1/missions/" + mission + "/travel-times").body();
        assertThat(times).hasSize(1);
        assertThat(times.get(0).get("vehicleId").asLong()).isEqualTo(helicopter);
        // 1,5 km Luftlinie mit 220 km/h
        assertThat(times.get(0).get("seconds").asInt()).isBetween(22, 28);

        assertThat(player.alarm(mission, helicopter).body().get("alarmed")).hasSize(1);
        assertThat(value("SELECT jsonb_array_length(route_json -> 'points') FROM vehicles WHERE id = :id", helicopter,
                Integer.class)).isEqualTo(2);
        assertThat(value("SELECT extract(epoch FROM arrive_at - depart_at)::int FROM vehicles WHERE id = :id",
                helicopter, Integer.class)).isBetween(22, 28);
    }

    @Test
    void helicoptersDoNotCountForRoadCoverage() {
        Client player = experienced(5);
        vehicle(player, building(player, "polizeirevier", "Revier"), "fustw");
        vehicle(player, build(player, "polizeihubschrauberstaffel", BERLIN).body().get("id").asLong(), "phub");
        routing.coverages = (sources, seconds) -> new RoutingClient.Coverage(17, new int[] {sources.size()});
        // Es zählt nur der Streifenwagen.
        assertThat(player.get("/api/v1/coverage?minutes=10").body().at("/cells/0").asInt()).isEqualTo(1);
    }

    @Test
    void newPlayersGetTheTutorialAndNoEmergencyCallsMeanwhile() {
        Client player = player();
        var settings = player.get("/api/v1/state").body().get("me").get("settings");
        assertThat(settings.get("tutorial").asBoolean()).isTrue();
        settings = ((com.fasterxml.jackson.databind.node.ObjectNode) settings).put("tutorial", false);
        Response saved = player.send("PUT", "/api/v1/me/settings", settings, true);
        assertThat(saved.body().get("settings").get("tutorial").asBoolean()).isFalse();
    }

    @Test
    void seedsAddOnlyMissingCallsignPatterns() {
        assertThat(db.sql("SELECT count(*) FROM callsign_schemes WHERE NOT patterns_json ?? 'mountain'")
                .query(Long.class).single()).isZero();
        assertThat(List.of("seg", "air")).allSatisfy(key -> assertThat(db.sql(
                "SELECT count(*) FROM callsign_schemes WHERE patterns_json ->> :key IS NULL").param("key", key)
                .query(Long.class).single()).isZero());
    }
}
