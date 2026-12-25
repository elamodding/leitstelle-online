package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Übungsstadt: vorgegebene Bauplätze, danach ist alles wieder wie am Anfang. */
class PracticeTest extends AllianceFixtures {

    private static final String PRACTICE = "/api/v1/me/practice";

    @AfterEach
    void available() {
        settings.set("feature.practice", true);
    }

    private Client practicing() {
        Client client = player();
        ok(client.post(PRACTICE, null));
        return client;
    }

    private long owned(Client client, String table) {
        return value("SELECT count(*) FROM " + table + " WHERE user_id = :id", client.id, Long.class);
    }

    @Test
    void afterThePracticeEverythingStartsAnew() {
        Client player = practicing();
        long start = settings.getLong("economy.startCredits");
        JsonNode state = player.get("/api/v1/state").body();
        assertThat(state.at("/me/practice").asBoolean()).isTrue();
        assertThat(state.at("/world/practiceSites").size()).isGreaterThan(3);

        long station = station(player);
        long construction = value("SELECT coalesce(max(id), 0) FROM constructions WHERE building_id = :id", station, Long.class);
        if (construction != 0) {
            ok(player.post("/api/v1/buildings/" + station + "/constructions/" + construction + "/skip", null));
        }
        long vehicle = vehicle(player, station);
        long mission = mission(player, 1, 900);
        player.alarm(mission, vehicle);
        eventually().atMost(Duration.ofSeconds(60)).until(() -> missionState(mission).equals("DONE"));
        long gift = 250;
        ok(player.post("/api/v1/rewards/daily/claim", null));
        long daily = value("SELECT amount FROM transactions WHERE user_id = :id AND ref_type = 'daily'", player.id, Long.class);
        assertThat(value("SELECT rank_points FROM users WHERE id = :id", player.id, Long.class)).isPositive();
        long open = mission(player, 100, gift);
        player.alarm(open, vehicle);
        ok(put(player, "/api/v1/me/settings", Map.of("lessons", List.of("screen", "donevehicle"))));

        Response end = delete(player, PRACTICE);
        ok(end);
        assertThat(end.body().get("practice").asBoolean()).isFalse();
        assertThat(end.body().at("/settings/tutorial").asBoolean()).isFalse();
        assertThat(end.body().at("/settings/learning").asBoolean()).isTrue();
        assertThat(end.body().at("/settings/lessons").toString()).isEqualTo("[\"screen\"]");
        // Die abgeholte Belohnung bleibt, alles andere verschwindet.
        assertThat(credits(player)).isEqualTo(start + daily);
        assertThat(value("SELECT balance_after FROM transactions WHERE user_id = :id ORDER BY id DESC LIMIT 1", player.id, Long.class))
                .isEqualTo(start + daily);
        assertThat(end.body().get("rankPoints").asLong()).isZero();
        for (String table : List.of("buildings", "vehicles", "personnel", "missions", "radio_messages")) {
            assertThat(owned(player, table)).as(table).isZero();
        }
        assertThat(delete(player, PRACTICE).status()).isEqualTo(409);
        // Jetzt richtig, und die Übungsstadt ist vorbei.
        station(player);
        assertThat(player.post(PRACTICE, null).status()).isEqualTo(409);
    }

    @Test
    void nothingLeavesThePracticeTown() {
        Client leader = settled();
        found(leader);
        Client player = practicing();
        db.sql("UPDATE users SET credits = 5000000 WHERE id = :id").param("id", player.id).update();
        vehicle(player, station(player));
        assertThat(found(player, "Übung " + player.name.substring(0, 6), "UEB").body().toString()).contains("Übungsstadt");
        ok(invite(leader, player.name));
        assertThat(player.post("/api/v1/alliances/" + allianceOf(leader) + "/join", null).status()).isNotEqualTo(200);
        assertThat(value("SELECT count(*) FROM alliance_members WHERE user_id = :id", player.id, Long.class)).isZero();
    }

    @Test
    void onlyForTheBeginning() {
        Client settled = settled();
        assertThat(settled.post(PRACTICE, null).body().toString()).contains("schon eigene Gebäude");
        settings.set("feature.practice", false);
        assertThat(player().post(PRACTICE, null).status()).isEqualTo(409);
    }
}
