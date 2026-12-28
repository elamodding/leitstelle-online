package de.leitstellelive.it;

import de.leitstellelive.missions.MissionService;
import de.leitstellelive.routing.RoutingClient;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import de.leitstellelive.missions.GlobalMissions;
import de.leitstellelive.routing.LatLon;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/** Großschadenslagen, an denen alle Spieler gemeinsam arbeiten. */
class GlobalMissionTest extends AdminFixtures {

    private static final String FIRE = "gl-vegetationsbrand";

    @Autowired
    GlobalMissions globals;
    @Autowired
    MissionService service;

    @BeforeEach
    @AfterEach
    void noneLeft() {
        db.sql("UPDATE missions SET state = 'EXPIRED', finished_at = now() WHERE global AND state = 'OPEN'").update();
        settings.set("global.maxRoadKm", 0);
        settings.set("global.minPlayers", 3);
        settings.set("global.max", 1);
        settings.set("feature.globalMissions", true);
        // Den Bereitstellungsraum prüft StagingTest.
        settings.set("global.stagingHours", 0);
    }

    private Map<String, Object> request(int scale) {
        return new HashMap<>(Map.of("audience", "GLOBAL", "place", "POINT", "point", SCENE, "template", FIRE, "count", 1,
                "bonus", 0, "special", "ADMIN", "activeOnly", false, "scale", scale));
    }

    private long start(Client admin, int scale) {
        return start(admin, request(scale));
    }

    private long start(Client admin, Map<String, Object> request) {
        ok(admin.post(ADMIN + "/deployments", request));
        return eventually().pollInterval(Duration.ofMillis(100)).until(() -> db.sql(
                "SELECT id FROM missions WHERE global AND state = 'OPEN'").query(Long.class).optional(), Optional::isPresent).get();
    }

    private void simplify(long mission) {
        db.sql("UPDATE missions SET requirements_json = :r::jsonb, work_remaining_ms = 1500, reinforcement_json = NULL WHERE id = :id")
                .param("r", THREE_LF).param("id", mission).update();
    }

    @Test
    void everyoneSeesItAndTheScaleMultipliesNeedsAndReward() {
        Client admin = admin(Role.ADMIN);
        Client one = settled();
        Client two = alliance(1).get(0);
        long mission = start(admin, 3);

        for (Client client : List.of(one, two)) {
            JsonNode view = missionView(client, mission);
            assertThat(view.get("global").asBoolean()).isTrue();
            assertThat(view.get("ownerId").asLong()).isZero();
            assertThat(view.get("expiresAt").asText()).isNotEmpty();
            assertThat(view.get("credits").asLong()).isEqualTo(3 * 26_000);
        }
        JsonNode normal = json(catalog.majorTemplates().stream().filter(t -> t.key().equals(FIRE)).findFirst().orElseThrow()
                .requirementsJson());
        JsonNode scaled = json(value("SELECT requirements_json::text FROM missions WHERE id = :id", mission, String.class));
        assertThat(scaled).hasSameSizeAs(normal);
        for (int i = 0; i < normal.size(); i++) {
            String field = normal.get(i).has("amount") ? "amount" : "count";
            assertThat(scaled.get(i).get(field).asInt()).isEqualTo(3 * normal.get(i).get(field).asInt());
        }
        assertThat(share(two, mission).status()).isIn(400, 404, 409);
        assertThat(abortMajor(two, mission).status()).isEqualTo(404);
        assertThat(one.report(mission, "Wir kommen").status()).isBetween(200, 299);
        // Zweimal zugleich geht nicht.
        assertThat(admin.post(ADMIN + "/deployments", request(1)).status()).isEqualTo(409);
    }

    @Test
    void strangersFinishItTogetherAndShareByVehicles() {
        Client one = settled();
        Client two = settled();
        long first = vehicle(one, home(one));
        long second = vehicle(two, home(two));
        long third = vehicle(two, home(two));
        long mission = start(admin(Role.ADMIN), 1);
        simplify(mission);
        long oneBefore = earned(one);
        long twoBefore = earned(two);
        travelMillis = 100;

        ok(one.alarm(mission, first));
        ok(two.alarm(mission, second, third));
        assertThat(missionView(one, mission).get("helpers").toString()).contains(two.name);
        eventually().until(() -> missionState(mission).equals("DONE"));

        long smaller = earned(one) - oneBefore;
        long larger = earned(two) - twoBefore;
        assertThat(smaller + larger).isEqualTo(26_000);
        assertThat(smaller).isIn(8666L, 8667L);
    }

    @Test
    void finishedWorkIsPaidEvenIfPatientsStillWaitAtTheEnd() {
        Client client = settled();
        long vehicle = vehicle(client, home(client));
        long mission = start(admin(Role.ADMIN), 1);
        db.sql("UPDATE missions SET requirements_json = '[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":1}]', "
                + "work_remaining_ms = 300, reinforcement_json = NULL WHERE id = :id").param("id", mission).update();
        db.sql("INSERT INTO mission_persons (user_id, mission_id, kind, name, needs_transport, role, state, treatment_ms, "
                + "remaining_ms) SELECT user_id, id, 'PATIENT', 'Wartet', false, 'RTW', 'WAITING', 1000, 1000 FROM missions "
                + "WHERE id = :id").param("id", mission).update();
        long before = earned(client);
        travelMillis = 100;
        ok(client.alarm(mission, vehicle));
        eventually().until(() -> value("SELECT work_remaining_ms = 0 AND work_ends_at IS NULL FROM missions WHERE id = :id",
                mission, Boolean.class));

        service.expire(mission);
        assertThat(missionState(mission)).isEqualTo("DONE");
        assertThat(earned(client) - before).isEqualTo(26_000);
    }

    @Test
    void strangersSeeVehiclesWithoutPrivateDetails() {
        Client client = settled();
        Client stranger = settled();
        long vehicle = vehicle(client, home(client));
        long mission = start(admin(Role.ADMIN), 1);
        travelMillis = 60_000;
        ok(client.alarm(mission, vehicle));
        db.sql("INSERT INTO vehicle_queue (vehicle_id, mission_id) VALUES (:v, :m)").param("v", vehicle)
                .param("m", mission(client, 300, 100)).update();

        JsonNode seen = null;
        for (JsonNode v : stranger.get("/api/v1/state").body().get("allianceVehicles")) {
            seen = v.get("id").asLong() == vehicle ? v : seen;
        }
        assertThat(seen).isNotNull();
        assertThat(seen.get("missionId").asLong()).isEqualTo(mission);
        assertThat(seen.get("crew").asInt()).isPositive();
        assertThat(seen.get("nextMissionIds")).isEmpty();
    }

    @Test
    void distanceIsUnlimitedUnlessSet() {
        Client client = settled();
        long vehicle = vehicle(client, home(client));
        Map<String, Object> far = request(1);
        far.put("point", new LatLon(48.14, 11.58));
        long mission = start(admin(Role.ADMIN), far);
        settings.set("global.maxRoadKm", 100);
        client.alarm(mission, vehicle);
        assertThat(assigned(mission, client)).isZero();
        settings.set("global.maxRoadKm", 0);
        ok(client.alarm(mission, vehicle));
        assertThat(assigned(mission, client)).isEqualTo(1);
    }

    @Test
    void deletingAnAccountLeavesTheMissionToTheOthers() {
        Client owner = admin(Role.OWNER);
        Client starter = admin(Role.ADMIN);
        Client helper = settled();
        Client stays = settled();
        long vehicle = vehicle(helper, home(helper));
        long other = vehicle(stays, home(stays));
        long mission = start(starter, 1);
        travelMillis = 100;
        ok(helper.alarm(mission, vehicle));
        ok(stays.alarm(mission, other));

        ok(delete(owner, ADMIN + "/players/" + helper.id));
        db.sql("UPDATE users SET role = 'PLAYER' WHERE id = :id").param("id", starter.id).update();
        ok(delete(owner, ADMIN + "/players/" + starter.id));

        assertThat(missionState(mission)).isEqualTo("OPEN");
        assertThat(assigned(mission, stays)).isEqualTo(1);
        assertThat(value("SELECT user_id FROM missions WHERE id = :id", mission, Long.class)).isNotEqualTo(starter.id);
    }

    @Test
    void mutedPlayersCannotWriteToEveryone() {
        Client client = settled();
        long mission = start(admin(Role.ADMIN), 1);
        db.sql("UPDATE users SET muted_until = now() + interval '1 hour' WHERE id = :id").param("id", client.id).update();
        assertThat(client.report(mission, "Hallo zusammen").status()).isEqualTo(403);
    }

    @Test
    void startsByItselfOnlyWithEnoughPlayersAndAfterThePause() {
        admin(Role.OWNER);
        Client client = settled();
        vehicle(client, home(client));
        db.sql("UPDATE users SET last_seen = now() - interval '1 day' WHERE id <> :id").param("id", client.id).update();
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", client.id).update();
        db.sql("UPDATE global_missions_state SET last_started = now() - interval '2 days'").update();
        settings.set("global.auto", true);
        try {
            assertThat(auto()).as("zu wenige Spieler").isEmpty();
            settings.set("global.minPlayers", 1);
            // Ein LF deckt keine Lage ab.
            assertThat(auto()).as("zu wenige Fahrzeuge").isEmpty();
            fleet(client);
            // Einen Umfang dieser Größe gibt die Flotte nicht her, dann wird die Lage kleiner.
            settings.set("global.playersPerStep", 1);
            Client admin = admin(Role.ADMIN);
            // Eine geplante Lage des Teams hat Vorrang.
            Map<String, Object> later = request(1);
            later.put("at", java.time.Instant.now().plusSeconds(3600).toString());
            ok(admin.post(ADMIN + "/deployments", later));
            assertThat(auto()).as("Lage geplant").isEmpty();
            db.sql("UPDATE deployments SET state = 'CANCELLED' WHERE state = 'PLANNED'").update();
            long mission = auto().orElseThrow();
            assertThat(missionView(client, mission).get("global").asBoolean()).isTrue();
            settings.set("global.max", 2);
            assertThat(auto()).as("Pause").isEmpty();
            db.sql("DELETE FROM missions WHERE id = :id").param("id", mission).update();
            assertThat(auto()).as("Pause nach dem Löschen").isEmpty();
        } finally {
            settings.set("global.auto", false);
            settings.set("global.playersPerStep", 5);
        }
    }

    @Test
    void spotsLieAllOverTheCountryAndAwayFromTheLastMission() {
        List<LatLon> spots = java.util.stream.IntStream.range(0, 60).mapToObj(i -> spots()).flatMap(List::stream).toList();
        assertThat(spots).hasSizeGreaterThan(300);
        assertThat(spots).filteredOn(p -> p.lon() > 10.45).as("Osthälfte").hasSizeBetween(spots.size() / 4, spots.size() * 3 / 4);
        assertThat(spots).filteredOn(p -> p.lat() > 51.2).as("Nordhälfte").hasSizeBetween(spots.size() / 4, spots.size() * 3 / 4);
    }

    private List<LatLon> spots() {
        return ReflectionTestUtils.invokeMethod(globals, "spots", List.of());
    }

    /** Genug für den Vegetationsbrand, an Orten mit Straßennamen. */
    private void fleet(Client client) {
        long fire = home(client);
        db.sql("UPDATE buildings SET bonus_slots = 30 WHERE id = :id").param("id", fire).update();
        for (int i = 0; i < 8; i++) {
            vehicle(client, fire);
        }
        vehicle(client, fire, "elw-1");
        vehicle(client, fire, "rw");
        Response ems = client.post("/api/v1/buildings",
                Map.of("type", "rettungswache", "name", "Rettungswache", "lat", BERLIN.lat(), "lon", BERLIN.lon()));
        ok(ems);
        vehicle(client, ems.body().get("id").asLong(), "rtw");
        db.sql("UPDATE personnel SET trainings_json = trainings_json || '[\"zugfuehrer\"]' WHERE user_id = :id")
                .param("id", client.id).update();
        db.sql("UPDATE vehicles SET crew_trainings_json = '{\"zugfuehrer\": 1}' WHERE user_id = :id").param("id", client.id).update();
        routing.matrices = (from, to) -> from.stream().map(f -> new RoutingClient.TravelTime(1000, 60_000)).toList();
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Feldweg", 5));
    }

    private JsonNode json(String text) {
        try {
            return mapper.readTree(text);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private Optional<Long> auto() {
        return ReflectionTestUtils.invokeMethod(globals, "autoStart");
    }
}
