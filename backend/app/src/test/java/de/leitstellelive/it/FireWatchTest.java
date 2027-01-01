package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.missions.MissionControl;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Brandwache, Nachschau und wieder aufflammendes Feuer. */
class FireWatchTest extends AdminFixtures {

    private static final String FIRE = "[{\"type\":\"capability\",\"key\":\"water\",\"label\":\"Liter Löschwasser\",\"amount\":500}]";

    @Autowired
    private MissionControl control;

    private Client player;
    private long car;
    private long other;

    @BeforeEach
    void ownStation() {
        settings.set("feature.fireWatch", true);
        settings.set("watch.minSeconds", 1);
        settings.set("watch.checkPercent", 100);
        settings.set("watch.checkMinMinutes", 0);
        settings.set("watch.checkMaxMinutes", 0);
        settings.set("watch.checkSeconds", 1);
        settings.set("watch.flareSeconds", 2);
        player = rich();
        long station = building(player, "feuerwache", "Wache");
        car = vehicle(player, station);
        other = vehicle(player, station);
    }

    @AfterEach
    void usualRules() {
        settings.set("watch.minSeconds", 420);
        settings.set("watch.checkPercent", 0);
        settings.set("watch.checkMinMinutes", 15);
        settings.set("watch.checkMaxMinutes", 30);
        settings.set("watch.checkSeconds", 90);
        settings.set("watch.patienceMinutes", 15);
        settings.set("watch.flarePercent", 12);
        settings.set("watch.flareSeconds", 240);
    }

    private long fire() {
        return mission(player, FIRE, 1, 1000, PersonGroup.NONE, PersonGroup.NONE);
    }

    private void fight(long mission, Long... cars) {
        ok(player.alarm(mission, cars));
        eventually().until(() -> missionState(mission), "DONE"::equals);
    }

    private long open(String keyword) {
        return eventually().until(() -> db.sql("SELECT max(id) FROM missions WHERE user_id = :user AND state = 'OPEN' AND keyword = :keyword")
                .param("user", player.id).param("keyword", keyword).query(Long.class).optional().orElse(0L), id -> id > 0);
    }

    private long count(String keyword) {
        return db.sql("SELECT count(*) FROM missions WHERE user_id = :user AND keyword = :keyword").param("user", player.id).param("keyword", keyword)
                .query(Long.class).single();
    }

    private JsonNode seen(long mission) {
        for (JsonNode m : player.get("/api/v1/state").body().get("missions")) {
            if (m.get("id").asLong() == mission) {
                return m;
            }
        }
        throw new AssertionError("Einsatz fehlt");
    }

    @Test
    void oneEngineStaysAsFireWatchAndTheOthersGoHome() {
        long fire = fire();
        assertThat(seen(fire).get("fireWatch").asText()).isEqualTo("DEFAULT");
        assertThat(rich().send("PUT", "/api/v1/missions/" + fire + "/fire-watch", Map.of("on", true), true).status()).isEqualTo(404);
        ok(player.send("PUT", "/api/v1/missions/" + fire + "/fire-watch", Map.of("on", true), true));
        assertThat(seen(fire).get("fireWatch").asText()).isEqualTo("ON");
        fight(fire, car, other);
        long watch = open("Brandwache");
        assertThat(seen(watch).get("guard").asBoolean()).isTrue();
        assertThat(seen(watch).get("workEndsAt").asText()).as("läuft sofort").isNotEmpty();
        assertThat(seen(watch).get("durationSeconds").asInt()).isEqualTo(600);
        assertThat(seen(watch).hasNonNull("fireWatch")).as("auf eine Brandwache folgt keine").isFalse();
        long stays = db.sql("SELECT vehicle_id FROM mission_vehicles WHERE mission_id = :id").param("id", watch).query(Long.class).single();
        assertThat(status(stays)).isEqualTo(4);
        awaitStatus(stays == car ? other : car, 2);
        assertThat(count("Nachschau")).as("mit Brandwache unnötig").isZero();
        long before = credits(player);
        db.sql("UPDATE missions SET work_ends_at = now() WHERE id = :id").param("id", watch).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE ref_id = :id AND type = 'mission.finish'").param("id", watch).update();
        eventually().until(() -> missionState(watch), "DONE"::equals);
        assertThat(credits(player)).isGreaterThan(before);
        awaitStatus(stays, 2);
    }

    @Test
    void theSettingCountsUnlessTheMissionSaysOtherwise() {
        db.sql("UPDATE users SET settings_json = settings_json || '{\"fireWatch\": true}' WHERE id = :id").param("id", player.id).update();
        settings.set("watch.checkPercent", 0);
        fight(fire(), car);
        open("Brandwache");
        long second = fire();
        ok(player.send("PUT", "/api/v1/missions/" + second + "/fire-watch", Map.of("on", false), true));
        fight(second, other);
        awaitStatus(other, 2);
        assertThat(count("Brandwache")).isEqualTo(1);
        settings.set("watch.minSeconds", 420);
        assertThat(player.send("PUT", "/api/v1/missions/" + fire() + "/fire-watch", Map.of("on", true), true).status()).as("kleiner Brand").isEqualTo(409);
    }

    @Test
    void aLaterCheckEndsQuietly() {
        settings.set("watch.flarePercent", 0);
        fight(fire(), car);
        long check = open("Nachschau");
        awaitStatus(car, 2);
        fight(check, car);
        assertThat(count("Feuer flammt wieder auf")).isZero();
        settings.set("watch.patienceMinutes", 0);
        awaitStatus(car, 2);
        fight(fire(), car);
        eventually().until(() -> count("Nachschau") == 2 && db.sql("SELECT count(*) FROM missions WHERE user_id = :user AND state = 'OPEN'")
                .param("user", player.id).query(Long.class).single() == 0);
    }

    private String requirements(long mission) {
        return db.sql("SELECT requirements_json -> 0 ->> 'count' FROM missions WHERE id = :id").param("id", mission).query(String.class).single();
    }

    @Test
    void oneEngineIsEnoughWhenTheOtherIsOutOfService() {
        settings.set("watch.flarePercent", 100);
        db.sql("UPDATE vehicles SET status = 6 WHERE id = :id").param("id", other).update();
        fight(fire(), car);
        long check = open("Nachschau");
        awaitStatus(car, 2);
        ok(player.alarm(check, car));
        eventually().until(() -> missionState(check), "DONE"::equals);
        assertThat(requirements(check)).isEqualTo("1");
        assertThat(count("Feuer flammt wieder auf")).isEqualTo(1);
    }

    @Test
    void nothingFollowsWhenTheTeamEndsTheFire() {
        long fire = fire();
        ok(player.send("PUT", "/api/v1/missions/" + fire + "/fire-watch", Map.of("on", true), true));
        control.finishIfOpen(fire, true);
        assertThat(missionState(fire)).isEqualTo("DONE");
        assertThat(count("Brandwache")).isZero();
        assertThat(db.sql("SELECT count(*) FROM jobs WHERE type = 'fire.check' AND ref_id = :id").param("id", fire).query(Long.class).single()).isZero();
    }

    @Test
    void anAbandonedFireWatchGoesAway() {
        settings.set("watch.patienceMinutes", 0);
        long fire = fire();
        ok(player.send("PUT", "/api/v1/missions/" + fire + "/fire-watch", Map.of("on", true), true));
        fight(fire, car);
        long watch = open("Brandwache");
        ok(player.post("/api/v1/missions/" + watch + "/recall", Map.of("vehicleIds", List.of(car))));
        db.sql("UPDATE jobs SET run_at = now() WHERE ref_id = :id AND type = 'fire.flare'").param("id", watch).update();
        eventually().until(() -> missionState(watch), state -> !"OPEN".equals(state));
    }

    @Test
    void theFireFlaresUpAgain() {
        settings.set("watch.flarePercent", 100);
        fight(fire(), car);
        long check = open("Nachschau");
        awaitStatus(car, 2);
        ok(player.alarm(check, car));
        assertThat(open("Feuer flammt wieder auf")).as("derselbe Einsatz wächst").isEqualTo(check);
        assertThat(status(car)).as("bleibt vor Ort").isEqualTo(4);
        assertThat(seen(check).get("durationSeconds").asInt()).isEqualTo(2);
        assertThat(requirements(check)).as("zwei einsatzbereite Löschfahrzeuge").contains("2");
        ok(player.alarm(check, other));
        eventually().until(() -> missionState(check), "DONE"::equals);
    }
}
