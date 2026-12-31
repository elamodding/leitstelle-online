package de.leitstellelive.it;

import com.fasterxml.jackson.databind.JsonNode;
import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;

/** Spezialrettung, Gelände und Luftfahrzeuge. */
class OrganisationTest extends StaffFixtures {

    /** Abseits der übrigen Tests, denn die Geländepunkte gelten für alle. */
    private static final LatLon LAKE = new LatLon(47.95, 11.40);
    private static final LatLon SHORE = new LatLon(47.96, 11.39);

    @Autowired
    MissionGenerator generator;
    @Autowired
    BuildingService buildings;
    @Autowired
    PlayArea area;
    @Autowired
    DataSource dataSource;
    @Autowired
    @Qualifier("geodataImporter")
    ApplicationRunner importer;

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
        Client player = experienced(4);
        Response early = build(player, "luftrettungsstation", BERLIN);
        assertThat(early.status()).isEqualTo(409);
        assertThat(early.body().toString()).contains("fehlen noch 1");
        building(player, "feuerwache", "Fünfte");
        assertThat(build(player, "luftrettungsstation", BERLIN).status()).isEqualTo(200);
    }

    @Test
    void medicalServiceHasStationsRunByVolunteers() {
        Client player = experienced(1);
        vehicle(player, db.sql("SELECT id FROM buildings WHERE user_id = :id").param("id", player.id).query(Long.class).single(), "tsf");
        for (String type : List.of("seg-standort", "rettungswache")) {
            Response built = player.post("/api/v1/buildings", Map.of("type", type, "name", "Ehrenamt", "lat", BERLIN.lat(),
                    "lon", BERLIN.lon(), "volunteer", true));
            assertThat(built.status()).as("%s", built.body()).isEqualTo(200);
            assertThat(built.body().get("volunteer").asBoolean()).isTrue();
        }
        long base = value("SELECT id FROM buildings WHERE user_id = :id AND type_id = (SELECT id FROM building_types WHERE key = 'seg-standort')",
                player.id, Long.class);
        db.sql("DELETE FROM constructions WHERE building_id = :id").param("id", base).update();
        // Kein RTW nötig: Das Löschfahrzeug ist schon ein Grundfahrzeug.
        assertThat(player.buy(base, "gw-san").status()).isEqualTo(200);
    }

    @Test
    void medicalServiceBuysItsVehiclesAndBoats() {
        Client player = experienced(1);
        db.sql("UPDATE users SET credits = 5000000 WHERE id = :id").param("id", player.id).update();
        long base = build(player, "seg-standort", LAKE).body().get("id").asLong();
        db.sql("UPDATE buildings SET bonus_slots = 30 WHERE id = :id").param("id", base).update();
        for (String type : List.of("rtw", "ktw", "gw-san", "gw-tus", "kdow-seg", "mzf-seg", "krad-seg")) {
            Response bought = player.buy(base, type);
            assertThat(bought.status()).as("%s: %s", type, bought.body()).isEqualTo(200);
        }
        for (String type : List.of("anh-rtb-1", "anh-rtb-2")) {
            assertThat(player.post("/api/v1/buildings/" + base + "/equipment", Map.of("type", type)).status()).isEqualTo(200);
        }
        assertThat(db.sql("SELECT count(*) FROM equipment WHERE building_id = :id AND vehicle_id IS NOT NULL").param("id", base)
                .query(Long.class).single()).isEqualTo(2);

        // Die Fahrzeuge der Wasserrettung kommen erst mit der Wasserwacht.
        assertThat(player.buy(base, "gw-wasserrettung").status()).isEqualTo(409);
        assertThat(player.post("/api/v1/buildings/" + base + "/extensions", Map.of("key", "wasserwacht")).status()).isEqualTo(200);
        db.sql("DELETE FROM constructions WHERE building_id = :id").param("id", base).update();
        db.sql("UPDATE buildings SET extensions_json = '[\"wasserwacht\"]' WHERE id = :id").param("id", base).update();
        Response water = player.buy(base, "gw-wasserrettung");
        assertThat(water.status()).as("%s", water.body()).isEqualTo(200);

        long inland = build(player, "seg-standort", BERLIN).body().get("id").asLong();
        assertThat(player.post("/api/v1/buildings/" + inland + "/extensions", Map.of("key", "wasserwacht")).status()).isEqualTo(400);
    }

    /** Mit der Bergwacht kauft eine Rettungswache alles der Bergrettung und bekommt deren Einsätze, aber nur nahe Bergen. */
    @Test
    void rescueStationGetsItsMountainRescue() {
        Client player = experienced(3);
        db.sql("UPDATE users SET credits = 5000000 WHERE id = :id").param("id", player.id).update();
        long station = build(player, "rettungswache", LAKE).body().get("id").asLong();
        String extensions = "/api/v1/buildings/" + station + "/extensions";
        assertThat(player.buy(station, "schneemobil").status()).as("noch keine Bergwacht").isEqualTo(409);
        assertThat(player.post(extensions, Map.of("key", "bergwacht")).status()).as("keine Berge").isEqualTo(400);
        db.sql("INSERT INTO terrain (kind, name, geom) VALUES ('MOUNTAIN', 'Testspitze', ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography)")
                .param("lat", LAKE.lat()).param("lon", LAKE.lon()).update();
        Response begun = player.post(extensions, Map.of("key", "bergwacht"));
        assertThat(begun.status()).as("%s", begun.body()).isEqualTo(200);
        db.sql("DELETE FROM constructions WHERE building_id = :id").param("id", station).update();
        db.sql("UPDATE buildings SET extensions_json = '[\"bergwacht\"]' WHERE id = :id").param("id", station).update();
        // Vier Fahrzeuge der Bergwacht haben eigene Stellplätze.
        for (String type : List.of("bergrettungsfahrzeug", "bergrettungsfahrzeug", "schneemobil", "gelaende-quad")) {
            Response bought = player.buy(station, type);
            assertThat(bought.status()).as("%s: %s", type, bought.body()).isEqualTo(200);
        }
        assertThat(player.buy(station, "rtw").status()).as("der eigene Stellplatz bleibt frei").isEqualTo(200);
        db.sql("UPDATE buildings SET bonus_slots = 1 WHERE id = :id").param("id", station).update();
        Response van = player.buy(station, "mzf-seg");
        assertThat(van.status()).as("%s", van.body()).isEqualTo(200);
        assertThat(generator.possibleAt(player.id, generator.generating(player.id).stream().filter(b -> b.id() == station).findFirst().orElseThrow()))
                .extracting(t -> t.key()).contains("berg-fuss-verletzt");
    }

    /** Der GW-Bt steht auf Feuerwachen mit Verpflegungsdienst, das Motorrettungsboot auf Feuerwachen mit Wasserrettung. */
    @Test
    void fireStationGetsCareTruckAndMotorBoat() {
        Client player = experienced(3);
        db.sql("UPDATE users SET credits = 5000000 WHERE id = :id").param("id", player.id).update();
        long station = build(player, "feuerwache", LAKE).body().get("id").asLong();
        assertThat(player.buy(station, "gw-betreuung").status()).as("noch kein Verpflegungsdienst").isEqualTo(409);
        assertThat(player.post("/api/v1/buildings/" + station + "/equipment", Map.of("type", "anh-mrb")).status()).as("noch keine Wasserrettung").isEqualTo(409);
        db.sql("UPDATE buildings SET extensions_json = '[\"verpflegungsdienst\", \"wasserrettung\", \"anhaenger-stellplatz-1\"]', bonus_slots = 5 WHERE id = :id").param("id", station).update();
        for (String type : List.of("lf-10", "gw-betreuung", "gw-wasserrettung")) {
            Response bought = player.buy(station, type);
            assertThat(bought.status()).as("%s: %s", type, bought.body()).isEqualTo(200);
        }
        Response boat = player.post("/api/v1/buildings/" + station + "/equipment", Map.of("type", "anh-mrb"));
        assertThat(boat.status()).as("%s", boat.body()).isEqualTo(200);
    }

    @Test
    void terrainMustBeNear() {
        Client player = experienced(3);
        assertThat(build(player, "wasserrettungswache", BERLIN).status()).isEqualTo(400);
        assertThat(build(player, "seenotrettungsstation", LAKE).status()).isEqualTo(400);
        assertThat(build(player, "wasserrettungswache", LAKE).status()).isEqualTo(200);
    }

    /** Eine Feuerwache fern vom Wasser bekäme mit der Wasserrettung nur Einsätze, für die es keinen Ort gibt. */
    @Test
    void waterRescueExtensionNeedsWaterNearby() {
        Client player = experienced(3);
        for (var place : Map.of(BERLIN, 400, LAKE, 200).entrySet()) {
            long station = build(player, "feuerwache", place.getKey()).body().get("id").asLong();
            assertThat(player.post("/api/v1/buildings/" + station + "/extensions", Map.of("key", "wasserrettung")).status())
                    .isEqualTo(place.getValue());
        }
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

    /** Eine reine Autobahnwache fern jeder Autobahn bekäme sonst nie einen Einsatz. */
    @Test
    void specializedStationWithoutItsPlacesNearbyStillGetsMissions() {
        Client player = player();
        long station = building(player, "polizeirevier", "Autobahnwache");
        db.sql("UPDATE buildings SET extensions_json = '[\"autobahnpolizei\", \"spezialisierung-autobahnpolizei\"]', "
                + "specialization = 'spezialisierung-autobahnpolizei' WHERE id = :id").param("id", station).update();
        db.sql("UPDATE vehicles SET type_id = (SELECT id FROM vehicle_types WHERE key = 'fustw-ap') WHERE id = :id")
                .param("id", vehicle(player, station, "fustw")).update();
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        routing.matrices = (from, to) -> from.stream().map(f -> new RoutingClient.TravelTime(100, 1000)).toList();
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
        db.sql("INSERT INTO pois (kind, name, geom) VALUES ('MOTORWAY', 'Fern', ST_SetSRID(ST_MakePoint(8, 48), 4326)::geography)").update();
        try {
            assertThat(generator.possibleAt(player.id, buildings.ofUser(player.id).get(0))).isNotEmpty()
                    .allMatch(t -> t.locationTypes().equals(List.of("MOTORWAY")));
            generator.run(player.id);
        } finally {
            db.sql("DELETE FROM pois").update();
        }
        assertThat(value("SELECT count(*) FROM missions WHERE user_id = :id", player.id, Integer.class)).isEqualTo(1);
    }

    @Test
    void teamDeploymentsPickTheStationWithTheRightTerrain() {
        Client player = experienced(3);
        vehicle(player, build(player, "wasserrettungswache", LAKE).body().get("id").asLong(), "gw-wasserrettung");
        var water = catalog.missionTemplates().stream().filter(t -> t.key().equals("was-boot-gekentert")).findFirst()
                .orElseThrow();
        List<Building> stations = buildings.ofUser(player.id);
        assertThat(stations).hasSize(4);
        assertThat(generator.fitting(water, stations)).extracting(Building::position).containsExactly(LAKE);
    }

    /** Das Krankenhaus hat keine Stellplätze, deshalb entstehen seine Einsätze bei der Rettungswache und nicht irgendwo. */
    @Test
    void missionsForTheHospitalStartAtTheAmbulanceStation() {
        Client player = experienced(1);
        building(player, "rettungswache", "Rettungswache");
        building(player, "feuerwache", "Feuerwache");
        long hospital = building(player, "krankenhaus", "Klinik");
        long garage = building(player, "krankenhaus", "Klinik mit Rettungswache");
        db.sql("UPDATE buildings SET extensions_json = '[\"rettungswache\"]' WHERE id = :id").param("id", garage).update();
        db.sql("UPDATE buildings SET extensions_json = '[\"psychiatrie\"]' WHERE id = :id").param("id", hospital).update();
        for (String key : List.of("rd135-entzug", "rd64-kt-psychiatrie")) {
            var template = catalog.missionTemplates().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
            assertThat(generator.fitting(template, buildings.ofUser(player.id))).as(key).extracting(Building::name)
                    .containsExactlyInAnyOrder("Rettungswache", "Klinik mit Rettungswache");
        }
    }

    @Test
    void shoresCutOffByTheSimplifiedBorderStillCount() {
        LatLon insideTheLake = new LatLon(47.90, 11.30);
        assertThat(area.contains(insideTheLake)).isFalse();
        assertThat(area.isNear(insideTheLake)).isTrue();
        assertThat(area.isNear(new LatLon(48.857, 2.352))).isFalse();
    }

    /** Der Import läuft nach einem Update bei laufendem Spiel. */
    @Test
    void importDoesNotWaitForReadersAndReplacesTheOldTerrain(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("geo.tsv.gz");
        try (Writer out = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(file)),
                StandardCharsets.UTF_8)) {
            out.write("T\tMOUNTAIN\tTestspitze\t\t\t47.5\t11.1\n");
            out.write("O\tSCHOOL\tTestschule\t\t\t47.5\t11.1\n");
        }
        try (var reader = dataSource.getConnection(); var sql = reader.createStatement()) {
            reader.setAutoCommit(false);
            sql.executeQuery("SELECT count(*) FROM terrain, places, addresses");
            CompletableFuture.runAsync(() -> {
                try {
                    importer.run(new DefaultApplicationArguments("--import-geodata", "--file=" + file));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).get(10, TimeUnit.SECONDS);
        }
        assertThat(db.sql("SELECT name FROM terrain").query(String.class).list()).containsExactly("Testspitze");
        assertThat(db.sql("SELECT kind || ' ' || name FROM pois").query(String.class).list()).containsExactly("SCHOOL Testschule");
        db.sql("DELETE FROM pois").update();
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
                .startsWith("Christoph ");
        long mission = mission(player, 60, 100);
        // Keine Straße führt zum Ziel, und Sonderrechte beschleunigen den Flug nicht.
        routing.routes = (from, to) -> Optional.empty();
        routing.matrices = (from, to) -> from.stream().map(f -> (RoutingClient.TravelTime) null).toList();

        var times = player.get("/api/v1/missions/" + mission + "/travel-times").body();
        assertThat(times).hasSize(1);
        assertThat(times.get(0).get("vehicleId").asLong()).isEqualTo(helicopter);
        // 1,5 km Luftlinie mit 240 km/h
        assertThat(times.get(0).get("seconds").asInt()).isBetween(22, 28);

        assertThat(player.alarm(mission, helicopter).body().get("alarmed")).hasSize(1);
        assertThat(value("SELECT jsonb_array_length(route_json -> 'points') FROM vehicles WHERE id = :id", helicopter,
                Integer.class)).isEqualTo(2);
        assertThat(value("SELECT extract(epoch FROM arrive_at - depart_at)::int FROM vehicles WHERE id = :id",
                helicopter, Integer.class)).isBetween(22, 28);
    }

    /** München liegt gut 500 km von Berlin entfernt. */
    @Test
    void onlyHelicoptersAnswerFromAcrossTheCountry() {
        Client player = experienced(5);
        long ambulance = vehicle(player, building(player, "rettungswache", "Rettung"), "rtw");
        long helicopter = vehicle(player, build(player, "luftrettungsstation", BERLIN).body().get("id").asLong(), "rth");
        long mission = mission(player, 60, 100);
        db.sql("UPDATE vehicles SET geom = ST_SetSRID(ST_MakePoint(11.58, 48.14), 4326)::geography WHERE user_id = :id")
                .param("id", player.id).update();

        JsonNode times = player.get("/api/v1/missions/" + mission + "/travel-times").body();
        assertThat(times).hasSize(1);
        assertThat(times.get(0).get("vehicleId").asLong()).isEqualTo(helicopter);
        assertThat(times.get(0).get("meters").asLong()).isGreaterThan(450_000);
        JsonNode result = player.alarm(mission, helicopter, ambulance).body();
        assertThat(result.get("alarmed").toString()).isEqualTo("[" + helicopter + "]");
        assertThat(result.get("rejected").toString()).isEqualTo("[" + ambulance + "]");

        db.sql("UPDATE vehicles SET geom = ST_SetSRID(ST_MakePoint(12.37, 51.34), 4326)::geography WHERE id = :id")
                .param("id", ambulance).update();
        assertThat(player.alarm(mission, ambulance).body().get("alarmed")).as("Leipzig ist nah genug").hasSize(1);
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
        assertThat(settings.get("learning").asBoolean()).isTrue();
        assertThat(settings.get("lessons")).isEmpty();
        settings = ((com.fasterxml.jackson.databind.node.ObjectNode) settings).put("tutorial", false);
        ((com.fasterxml.jackson.databind.node.ObjectNode) settings).putArray("lessons").add("screen").add("screen").add("<b>");
        Response saved = player.send("PUT", "/api/v1/me/settings", settings, true);
        assertThat(saved.body().get("settings").get("tutorial").asBoolean()).isFalse();
        assertThat(saved.body().get("settings").get("lessons").toString()).isEqualTo("[\"screen\"]");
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
