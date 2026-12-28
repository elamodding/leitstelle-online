package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.events.EventService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.Role;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class EconomyAndEventTest extends AdminFixtures {

    @Autowired
    EventService events;

    @AfterEach
    void reset() {
        db.sql("DELETE FROM events").update();
        events.forget();
        settings.set("economy.missionCreditsFactor", 1.0);
        settings.set("economy.buildingCostFactor", 1.0);
        settings.set("economy.vehicleCostFactor", 1.0);
        settings.set("economy.startCredits", 150_000);
        settings.set("game.freeStations", 0);
        settings.set("game.maxSpeed", 2);
        settings.set("map.north", 55.1);
    }

    private static Map<String, Object> event(Map<String, Object> changes) {
        Map<String, Object> result = new HashMap<>(Map.of("name", "Winteraktion", "description", "", "theme", "WINTER",
                "startAt", Instant.now().minusSeconds(60).toString(), "endAt", Instant.now().plusSeconds(3600).toString(),
                "templates", List.of(), "templateFactor", 3));
        result.putAll(changes);
        return result;
    }

    private JsonNode save(Client admin, Map<String, Object> changes) {
        Response response = admin.send("PUT", ADMIN + "/events/0", event(changes), true);
        ok(response);
        return response.body();
    }

    @Test
    void costFactorsApplyToPurchasesAndAreAudited() {
        Client admin = admin(Role.ADMIN);

        ok(put(admin, ADMIN + "/economy", Map.of("economy.buildingCostFactor", 0.5, "economy.vehicleCostFactor", 0.1)));

        Client player = player();
        assertThat(player.get("/api/v1/world").body().at("/limits/buildingFactor").asDouble()).isEqualTo(0.5);
        long price = catalog.buildingTypes().stream().filter(t -> t.key().equals("feuerwache")).findFirst().orElseThrow()
                .cost();
        long station = station(player);
        assertThat(credits(player)).isEqualTo(150_000 - Math.round(price * 0.5));
        long lf = catalog.vehicleTypes().stream().filter(t -> t.key().equals("lf-20")).findFirst().orElseThrow().cost();
        vehicle(player, station);
        assertThat(credits(player)).isEqualTo(150_000 - Math.round(price * 0.5) - Math.round(lf * 0.1));
        JsonNode entry = admin.get(ADMIN + "/audit?type=settings&target=ECONOMY").body().get(0);
        assertThat(entry.at("/before/economy.buildingCostFactor").asDouble()).isEqualTo(1);
        assertThat(entry.at("/after/economy.vehicleCostFactor").asDouble()).isEqualTo(0.1);
    }

    @Test
    void settingsOutsideTheirRangeOrPageAreRejected() {
        Client admin = admin(Role.ADMIN);

        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("staff.salary", -1),
                Map.of("staff.salary", 1.5), Map.of("staff.salary", "viel"), Map.of("system.maintenance", true),
                Map.of("economy.startCredits", 5), Map.of("economy.missionCreditsFactor", 11))) {
            assertThat(put(admin, ADMIN + "/economy", bad).status()).as(bad.toString()).isEqualTo(400);
        }
        assertThat(settings.getLong("staff.salary")).isEqualTo(20);
        assertThat(put(admin, ADMIN + "/system/settings", Map.of("economy.startCredits", 5)).status()).isEqualTo(403);
    }

    @Test
    void ownerSetsStartCreditsFreeStationsSpeedAndMapLimits() {
        Client owner = admin(Role.OWNER);

        ok(put(owner, ADMIN + "/system/settings", Map.of("economy.startCredits", 40_000, "game.freeStations", 1,
                "game.maxSpeed", 1)));

        Client player = player();
        long first = station(player);
        assertThat(credits(player)).isEqualTo(40_000);
        assertThat(player.build(new LatLon(52.5, 13.4)).status()).as("Geld reicht nicht").isNotEqualTo(200);
        assertThat(put(player, "/api/v1/me/speed", Map.of("speed", 2)).status()).isEqualTo(409);
        assertThat(first).isPositive();

        assertThat(put(owner, ADMIN + "/system/settings", Map.of("map.north", 47.0)).status()).isEqualTo(400);
        assertThat(settings.getDouble("map.north")).isEqualTo(55.1);
        ok(put(owner, ADMIN + "/system/settings", Map.of("map.north", 50.0)));
        assertThat(player().build(BERLIN).status()).isEqualTo(400);
    }

    @Test
    void runningEventGivesBonusDiscountAndRewardOnce() {
        Client admin = admin(Role.ADMIN);
        JsonNode event = save(admin, Map.of("creditsPercent", 25, "discountPercent", 20, "goal", 2,
                "rewardCredits", 5000));
        long id = event.get("id").asLong();
        Client player = player();
        long vehicle = vehicle(player, station(player));
        assertThat(player.get("/api/v1/world").body().at("/limits/vehicleFactor").asDouble()).isEqualTo(0.8);

        for (int i = 0; i < 2; i++) {
            assertThat(player.post("/api/v1/events/" + id + "/claim", null).status()).isEqualTo(409);
            long before = earned(player);
            long mission = mission(player, 1, 1000);
            eventually().until(vehicleStatus(vehicle), s -> s == 2 || s == 1);
            ok(player.alarm(mission, vehicle));
            eventually().until(() -> missionState(mission), "DONE"::equals);
            assertThat(earned(player)).isEqualTo(before + 1250);
        }

        eventually().until(() -> player.get("/api/v1/world").body().at("/events/0/missions").asInt() == 2);
        long before = earned(player);
        Response claimed = player.post("/api/v1/events/" + id + "/claim", null);
        ok(claimed);
        assertThat(claimed.body().get(0).get("claimed").asBoolean()).isTrue();
        assertThat(earned(player)).isEqualTo(before + 5000);
        assertThat(player.post("/api/v1/events/" + id + "/claim", null).status()).isEqualTo(409);
        assertThat(admin.get(ADMIN + "/events").body().at("/events/0/claimed").asInt()).isEqualTo(1);
    }

    @Test
    void seasonalTemplatesAppearOnlyDuringAnEventAndInItsArea() {
        Client admin = admin(Role.ADMIN);
        String winter = "sai-winter-adventskranz";
        assertThat(catalog.missionTemplates()).noneMatch(t -> t.key().startsWith("sai-"));
        assertThat(catalog.seasonalTemplates()).anyMatch(t -> t.key().equals(winter));
        assertThat(events.templateFactor(winter, List.of(BERLIN))).isZero();

        save(admin, Map.of("templates", List.of(winter), "templateFactor", 7, "ratePercent", 100, "area", List.of(
                Map.of("lat", 52, "lon", 13), Map.of("lat", 53, "lon", 13), Map.of("lat", 53, "lon", 14),
                Map.of("lat", 52, "lon", 14))));

        LatLon munich = new LatLon(48.137, 11.575);
        assertThat(events.templateFactor(winter, List.of(munich, BERLIN))).isEqualTo(7);
        assertThat(events.templateFactor(winter, List.of(munich))).isZero();
        assertThat(events.isBoosted(winter, BERLIN)).isTrue();
        assertThat(events.isBoosted(winter, munich)).isFalse();
        assertThat(events.rateFactor(() -> List.of(BERLIN))).isEqualTo(2);
        assertThat(events.rateFactor(() -> List.of(munich))).isEqualTo(1);
        // Bei +100 % gehört etwa jeder zweite Einsatz ins Gebiet, ohne Wache darin keiner.
        assertThat(IntStream.range(0, 2000).filter(i -> events.drawArea(List.of(munich, BERLIN)).isPresent()).count())
                .isBetween(850L, 1150L);
        assertThat(IntStream.range(0, 100).noneMatch(i -> events.drawArea(List.of(munich)).isPresent())).isTrue();

        save(admin, Map.of("templates", List.of(winter), "templateFactor", 3));
        assertThat(events.isBoosted(winter, munich)).as("ohne Gebiet gilt es überall").isTrue();
    }

    @Test
    void invalidEventsAreRejectedAndDeletionEndsTheEffect() {
        Client admin = admin(Role.ADMIN);
        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("name", " "), Map.of("discountPercent", 91),
                Map.of("endAt", Instant.now().minusSeconds(100).toString()), Map.of("templates", List.of("gibt-es-nicht")),
                Map.of("goal", 5), Map.of("area", List.of(Map.of("lat", 52, "lon", 13))))) {
            assertThat(put(admin, ADMIN + "/events/0", event(bad)).status()).as(bad.toString()).isEqualTo(400);
        }
        long id = save(admin, Map.of("creditsPercent", 100)).get("id").asLong();
        assertThat(events.creditsFactor()).isEqualTo(2);

        ok(admin.send("DELETE", ADMIN + "/events/" + id, null, true));

        assertThat(events.creditsFactor()).isEqualTo(1);
        assertThat(audit(admin, "event", id)).hasSize(2);
        assertThat(admin(Role.MODERATOR).get(ADMIN + "/events").status()).isEqualTo(403);
    }

    @Test
    void evaluationCountsMissionsAndIncome() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 1, 900);
        ok(player.alarm(mission, vehicle));
        eventually().until(() -> missionState(mission), "DONE"::equals);

        JsonNode economy = admin(Role.ADMIN).get(ADMIN + "/economy").body();

        assertThat(economy.at("/income/0/label").asText()).isEqualTo("Neuling");
        assertThat(economy.at("/income/0/creditsPerHour").asLong()).isPositive();
        String used = catalog.missionTemplates().get(0).key();
        assertThat(economy.get("templates")).anySatisfy(t -> {
            assertThat(t.get("key").asText()).isEqualTo(used);
            assertThat(t.get("done").asInt()).isPositive();
        });
    }
}
