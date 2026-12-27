package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Mobiler Behandlungsplatz an der Einsatzstelle. */
class TreatmentPostTest extends PersonFixtures {

    @BeforeEach
    void quickSetup() {
        settings.set("treatment.setupMinutes", 0);
    }

    @AfterEach
    void restore() {
        settings.set("treatment.setupMinutes", 3);
        settings.set("treatment.bedMinutes", 10);
    }

    private Response build(Client player, long vehicle) {
        return player.post("/api/v1/vehicles/" + vehicle + "/treatment-post", Map.of());
    }

    private void ready(long vehicle) {
        eventually().until(() -> value("SELECT count(*) FROM jobs WHERE type = 'treatment.post' AND ref_id = :id", vehicle, Long.class) == 0);
        assertThat(value("SELECT coalesce(post_at <= now(), false) FROM vehicles WHERE id = :id", vehicle, Boolean.class)).isTrue();
    }

    private long san(Client player, long station) {
        long san = vehicle(player, station, "ktw");
        // Eigentlich steht er am Ortsverband, dort entschiede die Auslosung der Freiwilligen über die Besatzung.
        db.sql("UPDATE vehicles SET crew = 6, crew_trainings_json = '{\"sanitaetseinsatz\": 2}', type_id = (SELECT id FROM vehicle_types WHERE key = 'gw-san') WHERE id = :id")
                .param("id", san).update();
        return san;
    }

    @Test
    void anAmbulanceHandsItsPatientOverOnSite() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        building(player, "krankenhaus", "Klinik");
        long rtw = vehicle(player, station, "rtw");
        long san = san(player, station);
        long mission = mission(player, NONE_REQUIRED, 600, 100, patients(5, 1, 0), PersonGroup.NONE);
        assertThat(build(player, san).status()).as("noch auf der Wache").isEqualTo(409);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);
        assertThat(options(player, rtw).body().get("posts")).isEmpty();
        settings.set("treatment.bedMinutes", 60);
        // Die übrigen brauchen länger und füllen vier der sechs Plätze.
        db.sql("UPDATE mission_persons SET remaining_ms = 600000 WHERE mission_id = :id AND state = 'WAITING'").param("id", mission).update();
        player.alarm(mission, san);
        awaitStatus(san, 4);
        assertThat(build(player, san).status()).isEqualTo(204);
        ready(san);
        eventually().until(() -> persons(mission, "state").stream().filter("TREATING"::equals).count() == 4);

        JsonNode post = options(player, rtw).body().get("posts").get(0);
        assertThat(post.get("vehicleId").asLong()).isEqualTo(san);
        assertThat(post.get("places").asInt()).isEqualTo(6);
        assertThat(post.get("free").asInt()).isEqualTo(2);
        assertThat(post.get("credits").asLong()).isEqualTo(240);
        long before = credits(player);
        assertThat(player.post("/api/v1/vehicles/" + rtw + "/transport", Map.of("postId", san)).status()).isEqualTo(204);
        assertThat(status(rtw)).isEqualTo(4);
        assertThat(credits(player)).isGreaterThanOrEqualTo(before + 240);
        assertThat(persons(mission, "post_id")).contains(String.valueOf(san));
        assertThat(persons(mission, "state")).contains("ADMITTED");

        // Abgebaut: Alle warten wieder auf einen Wagen, der Übergebene auf einen Krankentransport.
        assertThat(player.send("DELETE", "/api/v1/vehicles/" + san + "/treatment-post", null, true).status()).isEqualTo(204);
        assertThat(persons(mission, "post_id")).containsOnly("-");
        assertThat(persons(mission, "role")).contains("KTW");
        assertThat(persons(mission, "state")).doesNotContain("ADMITTED");

        // Noch einmal übergeben geht, bezahlt wird aber jeder Patient nur einmal.
        db.sql("UPDATE mission_persons SET state = 'DONE' WHERE mission_id = :id AND role = 'RTW'").param("id", mission).update();
        assertThat(build(player, san).status()).isEqualTo(204);
        ready(san);
        awaitStatus(rtw, 5);
        assertThat(options(player, rtw).body().get("posts").get(0).get("credits").asLong()).isZero();
        assertThat(player.post("/api/v1/vehicles/" + rtw + "/transport", Map.of("postId", san)).status()).isEqualTo(204);
        assertThat(value("SELECT count(*) FROM transactions WHERE user_id = :id AND reason LIKE 'Behandlungsplatz: %'", player.id, Long.class)).isEqualTo(1);
    }

    @Test
    void smallMissionsGetNoPost() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long san = san(player, station);
        long mission = mission(player, NONE_REQUIRED, 600, 100, patients(1, 0, 600), PersonGroup.NONE);
        player.alarm(mission, san, rtw);
        awaitStatus(san, 4);
        awaitStatus(rtw, 4);
        assertThat(build(player, san).status()).isEqualTo(409);
        assertThat(build(player, rtw).status()).isEqualTo(400);
        assertThat(build(player(), san).status()).isEqualTo(404);
    }

    @Test
    void whoeverStillLiesThereAfterTheMissionGoesToHospital() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long hospital = building(player, "krankenhaus", "Klinik");
        long rtw = vehicle(player, station, "rtw");
        long san = san(player, station);
        settings.set("treatment.minPatients", 1);
        settings.set("treatment.bedMinutes", 60);
        try {
            long mission = mission(player, NONE_REQUIRED, 8, 100, patients(1, 1, 0), PersonGroup.NONE);
            player.alarm(mission, rtw);
            awaitStatus(rtw, 5);
            player.alarm(mission, san);
            awaitStatus(san, 4);
            assertThat(build(player, san).status()).isEqualTo(204);
            ready(san);
            assertThat(player.post("/api/v1/vehicles/" + rtw + "/transport", Map.of("postId", san)).status()).isEqualTo(204);
            eventually().until(() -> missionState(mission).equals("DONE"));
            assertThat(value("SELECT post_at IS NULL FROM vehicles WHERE id = :id", san, Boolean.class)).isTrue();

            eventually().until(() -> db.sql("SELECT count(*) FROM missions WHERE user_id = :id AND state = 'OPEN'").param("id", player.id).query(Long.class).single() == 1);
            long next = db.sql("SELECT id FROM missions WHERE user_id = :id AND state = 'OPEN'").param("id", player.id).query(Long.class).single();
            assertThat(state(next)).isEqualTo("WAITING");
            assertThat(persons(next, "role")).containsExactly("KTW");
            eventually().until(vehicleStatus(rtw), s -> s == 1 || s == 2);
            eventually().until(vehicleStatus(san), s -> s == 1 || s == 2);
            player.alarm(next, san);
            awaitStatus(san, 4);
            assertThat(build(player, san).status()).as("sonst entstünde daraus immer wieder ein neuer Einsatz").isEqualTo(409);
            player.alarm(next, rtw);
            awaitStatus(rtw, 5);
            assertThat(depart(player, rtw, hospital).status()).isEqualTo(204);
            eventually().until(() -> state(next).equals("ADMITTED"));
        } finally {
            settings.set("treatment.minPatients", 5);
        }
    }
}
