package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.missions.Deployments;
import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.users.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Live-Leitstand: Einsätze erzeugen, planen und steuern, Fahrzeuge zurückholen. */
class AdminLiveTest extends AdminFixtures {

    private static final List<LatLon> CITY = List.of(new LatLon(52.45, 13.30), new LatLon(52.45, 13.50),
            new LatLon(52.58, 13.50), new LatLon(52.58, 13.30));

    @Autowired
    Deployments deployments;

    @Autowired
    MissionGenerator generator;

    private Map<String, Object> request(String audience, Long id) {
        Map<String, Object> request = new HashMap<>(Map.of("audience", audience, "place", "POINT", "point", SCENE,
                "template", "b1-muellbehaelter", "count", 1, "bonus", 0, "special", "ADMIN", "activeOnly", false));
        if (id != null) {
            request.put("audienceId", id);
        }
        return request;
    }

    private long deploy(Client admin, Map<String, Object> request) {
        Response response = admin.post(ADMIN + "/deployments", request);
        ok(response);
        return response.body().get("id").asLong();
    }

    private JsonNode overview(Client admin, long id) {
        for (JsonNode d : admin.get(ADMIN + "/deployments").body()) {
            if (d.get("id").asLong() == id) {
                return d;
            }
        }
        throw new AssertionError("Auftrag fehlt");
    }

    private void awaitDone(Client admin, long id, int count) {
        // Langsamer nachsehen, sonst greift die Anfragebegrenzung.
        eventually().pollInterval(Duration.ofMillis(250)).untilAsserted(() -> {
            JsonNode state = overview(admin, id);
            assertThat(state.get("done").asInt()).as("%s", state).isEqualTo(count);
        });
    }

    /** In der Lagekarte liegen auch die Fahrzeuge fremder Spieler aus der Nähe auf der Straße. */
    @Test
    void theTeamGetsExactRoutes() {
        Client player = settled();
        long vehicle = vehicle(player, home(player));
        travelMillis = 60_000;
        ok(player.alarm(mission(player, 30, 100), vehicle));
        Client admin = admin(Role.ADMIN);
        // Beim Ansehen als Spieler gibt es nur, was dieser Spieler sieht.
        for (String path : List.of("/live/routes", "/players/" + player.id + "/routes")) {
            JsonNode ways = admin.get(ADMIN + path + "?ids=" + vehicle).body();
            assertThat(ways).hasSize(1);
            assertThat(ways.at("/0/id").asLong()).isEqualTo(vehicle);
            assertThat(ways.at("/0/route/points").size()).isGreaterThan(1);
            assertThat(player.get(ADMIN + path + "?ids=" + vehicle).status()).isIn(403, 404);
        }
        assertThat(admin.get(ADMIN + "/players/" + settled().id + "/routes?ids=" + vehicle).body()).isEmpty();
    }

    @Test
    void templateMissionReachesThePlayerWithBonus() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        Map<String, Object> request = request("PLAYER", player.id);
        request.put("bonus", 5000);
        awaitDone(admin, deploy(admin, request), 1);
        JsonNode mission = state(player).get("missions").get(0);
        assertThat(mission.get("special").asText()).isEqualTo("ADMIN");
        assertThat(mission.get("credits").asLong()).isGreaterThan(5000);
        // Die Sonderbelohnung übersteht auch eine Eskalation.
        ok(admin.post(ADMIN + "/missions/" + mission.get("id").asLong() + "/escalate",
                Map.of("template", "b1-schuppen")));
        long credits = catalog.missionTemplate("b1-schuppen").orElseThrow().credits();
        assertThat(state(player).at("/missions/0/credits").asLong()).isEqualTo(credits + 5000);
    }

    @Test
    void aDisguisedMissionLooksLikeAnyOther() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        Map<String, Object> request = request("PLAYER", player.id);
        request.put("bonus", 5000);
        request.put("special", "HIDDEN");
        request.put("notice", "Achtung");
        assertThat(admin.post(ADMIN + "/deployments", request).status()).as("ein Hinweis verrät es").isEqualTo(400);
        request.remove("notice");
        awaitDone(admin, deploy(admin, request), 1);
        JsonNode mission = state(player).get("missions").get(0);
        assertThat(mission.has("special")).isFalse();
        assertThat(mission.toString()).doesNotContain("disguised").doesNotContain("HIDDEN");
        assertThat(mission.get("credits").asLong()).isGreaterThan(5000);
        long id = mission.get("id").asLong();
        assertThat(admin.get(ADMIN + "/missions/" + id).body().get("disguised").asBoolean()).isTrue();
        assertThat(admin.get(ADMIN + "/live").body().get("missions")).anyMatch(m -> m.get("id").asLong() == id && m.path("special").asText().equals("HIDDEN"));
    }

    @Test
    void customMissionsAreValidatedAndSpreadOverAnArea() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        Map<String, Object> request = request("PLAYER", player.id);
        request.remove("template");
        request.put("place", "AREA");
        request.put("area", CITY);
        request.put("count", 5);
        Map<String, Object> custom = new HashMap<>(Map.of("keyword", "Sturmschaden", "description", "Baum auf Straße",
                "org", "fire", "durationSeconds", 60, "credits", 300, "requirements",
                List.of(Map.of("type", "vehicle", "role", "GIBTESNICHT", "count", 1))));
        request.put("custom", custom);
        Response denied = admin.post(ADMIN + "/deployments", request);
        assertThat(denied.status()).isEqualTo(400);
        assertThat(denied.body().get("message").asText()).contains("GIBTESNICHT");
        custom.put("requirements", List.of(Map.of("type", "vehicle", "role", "LF", "count", 1)));
        awaitDone(admin, deploy(admin, request), 5);
        JsonNode missions = state(player).get("missions");
        assertThat(missions).hasSize(5).allMatch(m -> m.get("keyword").asText().equals("Sturmschaden"));
        assertThat(missions).allMatch(m -> m.get("lat").asDouble() > 52.45 && m.get("lat").asDouble() < 52.58);
    }

    @Test
    void allianceDeploymentBecomesASharedMissionWithoutCooldown() {
        Client admin = admin(Role.ADMIN);
        List<Client> group = alliance(2);
        awaitDone(admin, deploy(admin, request("ALLIANCE", allianceOf(group.get(0)))), 1);
        assertThat(state(group.get(1)).get("missions")).hasSize(1).allMatch(m -> m.get("major").asBoolean());
        Map<String, Object> disguised = request("ALLIANCE", allianceOf(group.get(0)));
        disguised.put("special", "HIDDEN");
        awaitDone(admin, deploy(admin, disguised), 1);
        ok(startMajor(group.get(0), catalog.majorTemplates().get(0).key()));
    }

    @Test
    void regionReachesOnlyPlayersWithAStationThere() {
        Client admin = admin(Role.ADMIN);
        Client inside = settled();
        LatLon hamburg = new LatLon(53.55, 9.99);
        Client outside = rich();
        station(outside, hamburg);
        Map<String, Object> request = request("REGION", null);
        request.put("place", "STATION");
        double d = 0.0005;
        // Eigenes kleines Gebiet, damit Wachen anderer Tests nicht dazugehören.
        LatLon own = new LatLon(51.0 + inside.id % 1000 / 10_000.0, 10.0);
        station(inside, own);
        request.put("region", List.of(new LatLon(own.lat() - d, own.lon() - d), new LatLon(own.lat() - d, own.lon() + d),
                new LatLon(own.lat() + d, own.lon())));
        // Mit Straßennamen findet sich nahe der Wache ein Einsatzort.
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Testweg", 5));
        awaitDone(admin, deploy(admin, request), 1);
        assertThat(state(inside).get("missions")).hasSize(1);
        assertThat(state(outside).get("missions")).isEmpty();
    }

    @Test
    void plannedDeploymentsCanBeCancelled() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        Map<String, Object> request = request("PLAYER", player.id);
        request.put("at", Instant.now().plusSeconds(3600).toString());
        long id = deploy(admin, request);
        assertThat(overview(admin, id).get("state").asText()).isEqualTo("PLANNED");
        ok(delete(admin, ADMIN + "/deployments/" + id));
        assertThat(delete(admin, ADMIN + "/deployments/" + id).status()).isEqualTo(409);
        assertThat(overview(admin, id).get("state").asText()).isEqualTo("CANCELLED");
    }

    @Test
    void randomMissionsAreAllDifferentAndFitEachPlayer() {
        Client admin = admin(Role.ADMIN);
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Testweg", 5));
        Client first = settled();
        Client second = settled();
        for (Client player : List.of(first, second)) {
            vehicle(player, home(player));
        }
        Map<String, Object> request = request("PLAYERS", null);
        request.remove("template");
        request.put("random", true);
        request.put("place", "STATION");
        request.put("count", 4);
        assertThat(admin.post(ADMIN + "/deployments", request).status()).as("ohne Spieler").isEqualTo(400);
        request.put("audienceIds", List.of(first.id, second.id));
        awaitDone(admin, deploy(admin, request), 8);
        for (Client player : List.of(first, second)) {
            List<String> keys = db.sql("SELECT t.key FROM missions m JOIN mission_templates t ON t.id = m.template_id WHERE m.user_id = :id")
                    .param("id", player.id).query(String.class).list();
            assertThat(keys).hasSize(4).doesNotHaveDuplicates();
            assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).containsAll(keys);
        }
    }

    @Test
    void randomMissionsNeedAPlayerWhoCanGetSome() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        Map<String, Object> request = request("PLAYER", player.id);
        request.remove("template");
        request.put("random", true);
        request.put("place", "STATION");
        long id = deploy(admin, request);
        eventually().pollInterval(Duration.ofMillis(250)).untilAsserted(() -> assertThat(overview(admin, id).get("failed").asInt()).isEqualTo(1));
        assertThat(overview(admin, id).get("error").asText()).contains("kein Einsatz entstehen");
        request.put("audience", "GLOBAL");
        assertThat(admin.post(ADMIN + "/deployments", request).status()).as("keine Großlage").isEqualTo(400);
    }

    @Test
    void impossibleRequestsAreRejected() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        Map<String, Object> request = request("PLAYER", player.id);
        request.put("place", "STATION");
        assertThat(admin.post(ADMIN + "/deployments", request).status()).as("ohne Wache").isEqualTo(409);
        request = request("PLAYER", player.id);
        request.put("point", new LatLon(48.85, 2.35));
        assertThat(admin.post(ADMIN + "/deployments", request).status()).as("Paris").isEqualTo(400);
        request = request("PLAYER", player.id);
        request.put("count", 201);
        assertThat(admin.post(ADMIN + "/deployments", request).status()).isEqualTo(400);
        request = request("PLAYER", player.id);
        request.put("template", "gibt-es-nicht");
        assertThat(admin.post(ADMIN + "/deployments", request).status()).isEqualTo(400);
    }

    @Test
    void runningMissionsCanBeChangedEscalatedAndFinished() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        long id = mission(player, 300, 1000);
        String path = ADMIN + "/missions/" + id;
        ok(put(admin, path + "/requirements", Map.of("requirements",
                List.of(Map.of("type", "vehicle", "role", "LF", "count", 4)))));
        assertThat(missionView(player, id).get("requirements").toString()).contains("4");
        assertThat(put(admin, path + "/requirements", Map.of("requirements",
                List.of(Map.of("type", "unsinn")))).status()).isEqualTo(400);

        ok(admin.post(path + "/escalate", Map.of("template", "b1-schuppen")));
        assertThat(missionView(player, id).get("keyword").asText())
                .isEqualTo(catalog.missionTemplate("b1-schuppen").orElseThrow().keyword());

        long before = credits(player);
        ok(admin.post(path + "/finish", Map.of("reward", true)));
        assertThat(credits(player)).isGreaterThan(before);
        assertThat(admin.post(path + "/finish", Map.of("reward", true)).status()).isEqualTo(404);
        assertThat(audit(admin, "mission", id)).hasSize(3);

        long second = mission(player, 300, 1000);
        long balance = credits(player);
        ok(admin.post(ADMIN + "/missions/" + second + "/finish", Map.of("reward", false)));
        assertThat(credits(player)).isEqualTo(balance);
    }

    @Test
    void personsNeedAPlaceToGo() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        long id = mission(player, 300, 1000);
        Map<String, Object> patients = Map.of("kind", "PATIENT", "count", 2, "department", "Chirurgie",
                "needsDoctor", false, "needsTransport", true);
        assertThat(admin.post(ADMIN + "/missions/" + id + "/persons", patients).status()).isEqualTo(409);
        building(player, "krankenhaus", "Klinik");
        ok(admin.post(ADMIN + "/missions/" + id + "/persons", patients));
        assertThat(missionView(player, id).toString()).contains("Weitere Verletzte gemeldet: 2.");
    }

    @Test
    void deletingAMissionSendsVehiclesHome() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        long vehicle = vehicle(player, home(player));
        long id = mission(player, 300, 1000);
        travelMillis = 20_000;
        ok(player.alarm(id, vehicle));
        awaitStatus(vehicle, 3);
        JsonNode live = admin.get(ADMIN + "/live").body();
        assertThat(live.get("vehicles")).anyMatch(v -> v.get("id").asLong() == vehicle && v.has("route"));
        assertThat(live.get("missions")).anyMatch(m -> m.get("id").asLong() == id && m.get("enroute").asInt() == 1);
        db.sql("UPDATE missions SET work_remaining_ms = 0 WHERE id = :id").param("id", id).update();
        assertThat(admin.get(ADMIN + "/live").body().get("missions")).anyMatch(m -> m.get("id").asLong() == id && m.get("done").asBoolean());
        ok(delete(admin, ADMIN + "/missions/" + id));
        assertThat(state(player).get("missions")).isEmpty();
        assertThat(status(vehicle)).isEqualTo(1);
        ok(admin.post(ADMIN + "/vehicles/" + vehicle + "/reset", null));
        assertThat(status(vehicle)).isEqualTo(2);
    }

    @Test
    void vehiclesCanBeCalledBack() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        long vehicle = vehicle(player, home(player));
        long id = mission(player, 300, 1000);
        travelMillis = 20_000;
        assertThat(admin.post(ADMIN + "/vehicles/" + vehicle + "/recall", null).status()).isEqualTo(409);
        ok(player.alarm(id, vehicle));
        awaitStatus(vehicle, 3);
        ok(admin.post(ADMIN + "/vehicles/" + vehicle + "/recall", null));
        assertThat(status(vehicle)).isEqualTo(1);
        assertThat(missionView(player, id).get("vehicleIds")).isEmpty();
    }

    @Test
    void dashboardShowsNumbersAndSystemState() {
        Client support = admin(Role.SUPPORT);
        mission(settled(), 300, 1);
        JsonNode dashboard = support.get(ADMIN + "/dashboard").body();
        assertThat(dashboard.at("/tiles/players").asLong()).isPositive();
        assertThat(dashboard.at("/tiles/openMissions").asLong()).isPositive();
        assertThat(dashboard.get("missionsPerHour")).hasSize(168);
        assertThat(dashboard.get("heat")).isNotEmpty();
        assertThat(dashboard.at("/system/dbMax").asInt()).isPositive();
        assertThat(dashboard.at("/system/requests").asLong()).isPositive();
    }

    @Test
    void deployedCallOffersOnlyWhatThePlayerCouldGet() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        vehicle(player, station(player));
        ok(player.send("PUT", "/api/v1/me/settings", Map.of("tutorial", false), true));
        Map<String, Object> request = request("PLAYER", player.id);
        request.put("template", "b1-muellbehaelter");
        request.put("asCall", true);
        awaitDone(admin, deploy(admin, request), 1);
        JsonNode mission = state(player).get("missions").get(0);
        assertThat(mission.at("/call/state").asText()).isEqualTo("RINGING");
        ok(player.post("/api/v1/missions/" + mission.get("id").asLong() + "/call/answer", null));
        mission = state(player).get("missions").get(0);
        assertThat(mission.at("/call/options")).as("nur Feuerwehr").isNotEmpty()
                .allMatch(o -> o.get("org").asText().equals("fire"));
    }

    @Test
    void callsRespectTheSwitchesOfServerAndPlayer() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        vehicle(player, station(player));
        Map<String, Object> request = request("PLAYER", player.id);
        request.put("template", "b1-muellbehaelter");
        request.put("asCall", true);
        db.sql("UPDATE users SET settings_json = settings_json || '{\"calls\": \"NONE\"}' WHERE id = :id")
                .param("id", player.id).update();
        awaitDone(admin, deploy(admin, request), 1);
        assertThat(state(player).get("missions").get(0).has("call")).as("gewöhnlicher Einsatz").isFalse();

        request.remove("template");
        request.put("custom", Map.of("keyword", "Sturmschaden", "description", "Baum auf Straße", "org", "fire",
                "durationSeconds", 60, "credits", 300,
                "requirements", List.of(Map.of("type", "vehicle", "role", "LF", "count", 1)),
                "call", Map.of("opening", "Hallo?", "what", "Ein Baum.", "count", "Einer.", "caller", "Ich.",
                        "similar", List.of())));
        assertThat(admin.post(ADMIN + "/deployments", request).status()).as("ohne Vorlage").isEqualTo(400);

        request.remove("custom");
        request.put("template", "b1-muellbehaelter");
        settings.set("feature.emergencyCalls", false);
        try {
            assertThat(admin.post(ADMIN + "/deployments", request).status()).as("abgeschaltet").isEqualTo(409);
        } finally {
            settings.set("feature.emergencyCalls", true);
        }
    }
}
