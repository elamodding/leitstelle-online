package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.missions.MissionPlans;
import de.leitstellelive.missions.MissionReliefs;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Einsatzplanung: Aufträge mit festem Beginn und Ablösungen. */
class MissionPlanTest extends StaffFixtures {

    private static final String THEATRE = "fw65-wache-theater";

    @Autowired
    MissionPlans plans;
    @Autowired
    MissionReliefs reliefs;
    private Client player;
    private long station;

    @BeforeEach
    void defaults() {
        travelMillis = 50;
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
        settings.set("feature.missionPlans", true);
        // Der regelmäßige Lauf legt hier nichts vor, das tut nur der Test.
        settings.set("plans.offers", 0);
        settings.set("plans.maxAccepted", 5);
        settings.set("plans.bonusPercent", 15);
        settings.set("plans.reliefPercent", 10);
        settings.set("guard.creditsPerMinute", 10);
        settings.set("economy.missionCreditsFactor", 1);
        player = rich();
        station = building(player, "feuerwache", "Hauptwache");
        db.sql("UPDATE buildings SET bonus_slots = 10 WHERE id = :id").param("id", station).update();
    }

    private long plan(String template, int minutes) {
        return db.sql("INSERT INTO mission_plans (user_id, building_id, template_key, geom, address, starts_at, minutes) VALUES (:user, :building, :template, "
                        + "ST_SetSRID(ST_MakePoint(13.42, 52.53), 4326)::geography, 'Teststraße 1', now() + interval '1 hour', :minutes) RETURNING id")
                .param("user", player.id).param("building", station).param("template", template).param("minutes", minutes).query(Long.class).single();
    }

    private Response accept(long plan, List<Long> first, List<Long> second) {
        return player.send("PUT", "/api/v1/plans/" + plan, Map.of("first", first, "second", second), true);
    }

    private Response relieve(long mission, List<Long> leaving, List<Long> arriving, int minutes) {
        return player.post("/api/v1/plans/reliefs", Map.of("missionId", mission, "leaving", leaving, "arriving", arriving, "minutes", minutes));
    }

    private long onlyMission() {
        return value("SELECT id FROM missions WHERE user_id = :id", player.id, Long.class);
    }

    private List<String> reports(long mission) {
        return db.sql("SELECT text FROM mission_reports WHERE mission_id = :id ORDER BY id").param("id", mission).query(String.class).list();
    }

    private List<String> inbox() {
        return db.sql("SELECT title FROM inbox_messages WHERE user_id = :id").param("id", player.id).query(String.class).list();
    }

    @Test
    void offersOnlyWhatTheFleetCanDo() {
        settings.set("plans.offers", 3);
        plans.offer(player.id);
        assertThat(player.get("/api/v1/plans").body().get("plans")).isEmpty();

        vehicle(player, station);
        db.sql("UPDATE users SET plans_offered_at = NULL WHERE id = :id").param("id", player.id).update();
        plans.offer(player.id);
        JsonNode offered = player.get("/api/v1/plans").body().get("plans");
        assertThat(offered).hasSize(3);
        assertThat(offered).allSatisfy(p -> {
            assertThat(p.get("accepted").asBoolean()).isFalse();
            assertThat(p.get("minutes").asInt()).isBetween(60, 180);
            assertThat(p.get("needs")).isNotEmpty();
            assertThat(p.get("credits").asLong()).isGreaterThan(600);
        });
        // Voll ist voll.
        plans.offer(player.id);
        assertThat(player.get("/api/v1/plans").body().get("plans")).hasSize(3);
        // Alles ablehnen bringt nicht sofort wieder die ganze Auswahl.
        offered.forEach(p -> player.send("DELETE", "/api/v1/plans/" + p.get("id").asLong(), null, true));
        plans.offer(player.id);
        assertThat(player.get("/api/v1/plans").body().get("plans")).hasSize(1);
    }

    @Test
    void acceptedPlanDepartsByItselfAndPaysTheBonus() {
        long car = vehicle(player, station);
        long id = plan(THEATRE, 60);
        assertThat(accept(id, List.of(), List.of()).status()).isEqualTo(400);
        JsonNode saved = accept(id, List.of(car), List.of()).body().get("plans").get(0);
        assertThat(saved.get("accepted").asBoolean()).isTrue();
        assertThat(saved.get("shifts").get(0).get(0).asLong()).isEqualTo(car);

        plans.run(id);
        long mission = onlyMission();
        awaitStatus(car, 4);
        // 900 für die Wache, dazu 60 Minuten zu 10 Credits und 15 Prozent.
        assertThat(value("SELECT credits FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(1500 + 225);
        assertThat(value("SELECT guard FROM missions WHERE id = :id", mission, Boolean.class)).isTrue();
        assertThat(reports(mission)).anyMatch(t -> t.contains("Einsatzplanung"));
        assertThat(player.get("/api/v1/plans").body().get("plans")).isEmpty();
        // Ein zweiter Lauf desselben Auftrags macht nichts.
        plans.run(id);
        assertThat(value("SELECT count(*) FROM missions WHERE user_id = :id", player.id, Long.class)).isEqualTo(1);
    }

    @Test
    void unansweredPlansExpireAndMissingVehiclesAreReported() {
        long expired = plan(THEATRE, 60);
        plans.run(expired);
        assertThat(value("SELECT count(*) FROM missions WHERE user_id = :id", player.id, Long.class)).isZero();

        long car = vehicle(player, station);
        long id = plan(THEATRE, 60);
        assertThat(accept(id, List.of(car), List.of()).status()).isEqualTo(200);
        outOfService(player, car, true);
        plans.run(id);
        assertThat(value("SELECT credits FROM missions WHERE user_id = :id", player.id, Long.class)).isEqualTo(1500);
        assertThat(inbox()).contains("Geplanter Einsatz: Fahrzeuge fehlen");
    }

    @Test
    void rulesForAssigning() {
        long car = vehicle(player, station);
        long other = vehicle(player, station);
        long shortPlan = plan(THEATRE, 45);
        assertThat(accept(shortPlan, List.of(car), List.of(other)).status()).isEqualTo(400);
        long id = plan(THEATRE, 60);
        assertThat(accept(id, List.of(car), List.of(car)).status()).isEqualTo(400);
        settings.set("plans.maxAccepted", 1);
        assertThat(accept(id, List.of(car), List.of(other)).status()).isEqualTo(200);
        assertThat(accept(shortPlan, List.of(car), List.of()).status()).isEqualTo(409);
        // Umplanen zählt nicht als neue Zusage.
        assertThat(accept(id, List.of(other), List.of()).status()).isEqualTo(200);

        Client stranger = rich();
        assertThat(stranger.send("PUT", "/api/v1/plans/" + id, Map.of("first", List.of(car), "second", List.of()), true).status()).isEqualTo(404);
        assertThat(stranger.send("DELETE", "/api/v1/plans/" + id, null, true).status()).isEqualTo(404);
        assertThat(player.send("DELETE", "/api/v1/plans/" + id, null, true).body().get("plans")).hasSize(1);
        settings.set("feature.missionPlans", false);
        assertThat(accept(shortPlan, List.of(car), List.of()).status()).isEqualTo(409);
    }

    @Test
    void secondShiftRelievesWithoutAGap() {
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long id = plan(THEATRE, 60);
        assertThat(accept(id, List.of(first), List.of(second)).status()).isEqualTo(200);
        plans.run(id);
        long mission = onlyMission();
        awaitStatus(first, 4);
        long relief = value("SELECT id FROM mission_reliefs WHERE mission_id = :id", mission, Long.class);
        // Die Hälfte ist um.
        db.sql("UPDATE missions SET work_ends_at = now() + interval '30 minutes' WHERE id = :id").param("id", mission).update();
        long before = value("SELECT credits FROM missions WHERE id = :id", mission, Long.class);

        reliefs.run(relief);
        eventually().untilAsserted(() -> assertThat(value("SELECT state FROM mission_reliefs WHERE id = :id", relief, String.class)).isEqualTo("DONE"));
        awaitStatus(second, 4);
        assertThat(value("SELECT status FROM vehicles WHERE id = :id", first, Integer.class)).isBetween(1, 2);
        assertThat(missionState(mission)).isEqualTo("OPEN");
        assertThat(workEndsAt(mission)).isNotNull();
        assertThat(value("SELECT credits FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(before + Math.round(before * 0.1));
        assertThat(reports(mission)).anyMatch(t -> t.startsWith("Ablösung vollzogen"));
        assertThat(player.get("/api/v1/plans").body().get("reliefs")).isEmpty();
    }

    @Test
    void aVehicleWithAPatientFollowsLater() {
        long car = vehicle(player, station);
        long id = plan(THEATRE, 60);
        assertThat(accept(id, List.of(car), List.of()).status()).isEqualTo(200);
        db.sql("UPDATE vehicles SET status = 7 WHERE id = :id").param("id", car).update();
        assertThat(plans.run(id)).isNotNull();
        long mission = onlyMission();
        assertThat(inbox()).isEmpty();
        assertThat(player.get("/api/v1/plans").body().get("plans")).isEmpty();
        assertThat(value("SELECT credits FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(1500);

        db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", car).update();
        assertThat(plans.run(id)).isNull();
        awaitStatus(car, 4);
        assertThat(value("SELECT count(*) FROM missions WHERE user_id = :id", player.id, Long.class)).isEqualTo(1);
        assertThat(value("SELECT credits FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(1725);
        assertThat(value("SELECT count(*) FROM mission_plans WHERE user_id = :id", player.id, Long.class)).isZero();
    }

    @Test
    void noBonusWhileAVehicleIsOnlyQueued() {
        long car = vehicle(player, station);
        long busy = mission(player, 3600, 1000);
        player.alarm(busy, car);
        awaitStatus(car, 4);
        long id = plan(THEATRE, 60);
        assertThat(accept(id, List.of(car), List.of()).status()).isEqualTo(200);
        assertThat(plans.run(id)).isNotNull();
        long mission = value("SELECT mission_id FROM mission_plans WHERE id = :id", id, Long.class);
        db.sql("UPDATE mission_plans SET begun_at = now() - interval '31 minutes' WHERE id = :id").param("id", id).update();
        assertThat(plans.run(id)).isNull();
        assertThat(value("SELECT credits FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(1500);
        assertThat(inbox()).isEmpty();
    }

    @Test
    void whoIsStillNeededStays() {
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long third = vehicle(player, station);
        long mission = mission(player, 3600, 1000);
        db.sql("UPDATE missions SET requirements_json = '[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":2}]' WHERE id = :id").param("id", mission).update();
        player.alarm(mission, first, second);
        awaitStatus(first, 4);
        awaitStatus(second, 4);
        assertThat(relieve(mission, List.of(first, second), List.of(third), 0).status()).isEqualTo(200);
        awaitStatus(third, 4);
        eventually().untilAsserted(() -> assertThat(reports(mission)).anyMatch(t -> t.contains("Weiter gebraucht")));
        assertThat(value("SELECT count(*) FROM vehicles WHERE user_id = :id AND status = 4", player.id, Long.class)).isEqualTo(2);
        assertThat(workEndsAt(mission)).isNotNull();
    }

    @Test
    void reliefsEndWithTheMission() {
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long mission = mission(player, 3, 1000);
        player.alarm(mission, first);
        assertThat(relieve(mission, List.of(first), List.of(second), 60).status()).isEqualTo(200);
        eventually().until(() -> missionState(mission).equals("DONE"));
        assertThat(value("SELECT count(*) FROM mission_reliefs WHERE user_id = :id", player.id, Long.class)).isZero();
    }

    @Test
    void theOldCrewStaysUntilSomeoneComes() {
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long mission = mission(player, 3600, 1000);
        player.alarm(mission, first);
        awaitStatus(first, 4);
        assertThat(relieve(mission, List.of(second), List.of(first), 0).status()).isEqualTo(409);
        assertThat(relieve(mission, List.of(first), List.of(first), 0).status()).isEqualTo(400);
        assertThat(relieve(mission, List.of(first), List.of(second), 5000).status()).isEqualTo(400);

        // Noch unterwegs: Beide gehören zum Einsatz.
        travelMillis = 600_000;
        assertThat(relieve(mission, List.of(first), List.of(second), 0).status()).isEqualTo(200);
        assertThat(relieve(mission, List.of(first), List.of(second), 0).status()).isEqualTo(409);
        awaitStatus(second, 3);
        long relief = value("SELECT id FROM mission_reliefs WHERE mission_id = :id", mission, Long.class);
        assertThat(reliefs.run(relief)).isNotNull();
        assertThat(value("SELECT status FROM vehicles WHERE id = :id", first, Integer.class)).isEqualTo(4);
        assertThat(player.send("DELETE", "/api/v1/plans/reliefs/" + relief, null, true).body().get("reliefs")).isEmpty();
        assertThat(value("SELECT status FROM vehicles WHERE id = :id", second, Integer.class)).isEqualTo(3);
    }

    @Test
    void nobodyFreeMeansNoRelief() {
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        outOfService(player, second, true);
        long mission = mission(player, 3600, 1000);
        player.alarm(mission, first);
        awaitStatus(first, 4);
        assertThat(relieve(mission, List.of(first), List.of(second), 0).status()).isEqualTo(200);
        eventually().untilAsserted(() -> assertThat(inbox()).contains("Ablösung ausgefallen"));
        assertThat(value("SELECT status FROM vehicles WHERE id = :id", first, Integer.class)).isEqualTo(4);
        assertThat(player.get("/api/v1/plans").body().get("reliefs")).isEmpty();
    }
}
