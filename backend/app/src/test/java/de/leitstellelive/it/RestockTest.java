package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Einsatzbereitschaft wiederherstellen und Einsatzberichte. */
class RestockTest extends AdminFixtures {

    private static final String FIRE = "[{\"type\":\"capability\",\"key\":\"water\",\"label\":\"Liter Löschwasser\",\"amount\":500}]";
    private static final String SMOKE = "[{\"type\":\"capability\",\"key\":\"water\",\"label\":\"Liter Löschwasser\",\"amount\":500},"
            + "{\"type\":\"training\",\"key\":\"agt\",\"count\":1}]";

    private Client player;
    private long station;
    private long car;

    @BeforeEach
    void ownStation() {
        settings.set("feature.restock", true);
        settings.set("restock.minSeconds", 1);
        player = rich();
        station = building(player, "feuerwache", "Wache");
        car = vehicle(player, station);
    }

    @AfterEach
    void usualTimes() {
        settings.set("restock.minSeconds", 300);
        settings.set("restock.waterMinutes", 1);
        settings.set("restock.hoseMinutes", 2);
    }

    private long fire(String requirements) {
        return mission(player, requirements, 1, 1000, PersonGroup.NONE, PersonGroup.NONE);
    }

    private void fight(long mission) {
        ok(player.alarm(mission, car));
        eventually().until(() -> missionState(mission), "DONE"::equals);
    }

    private List<String> work(long vehicle) {
        return db.sql("SELECT unnest(work) FROM restocks WHERE vehicle_id = :id ORDER BY 1").param("id", vehicle).query(String.class).list();
    }

    /** Minuten Arbeit, die auf der Wache angesetzt sind. */
    private double minutes(long vehicle) {
        eventually().until(() -> db.sql("SELECT count(ends_at) FROM restocks WHERE vehicle_id = :id").param("id", vehicle).query(Integer.class).single() == 1);
        Instant end = value("SELECT ends_at FROM restocks WHERE vehicle_id = :id", vehicle, java.sql.Timestamp.class).toInstant();
        return Duration.between(Instant.now(), end).toMillis() / 60_000.0;
    }

    private JsonNode seen(long vehicle) {
        for (JsonNode v : player.get("/api/v1/state").body().get("vehicles")) {
            if (v.get("id").asLong() == vehicle) {
                return v;
            }
        }
        throw new AssertionError("Fahrzeug fehlt");
    }

    @Test
    void afterAFireTheEngineRefillsAtHome() {
        settings.set("restock.waterMinutes", 0.02);
        settings.set("restock.hoseMinutes", 0.03);
        fight(fire(FIRE));
        assertThat(work(car)).containsExactly("HOSES", "WATER");
        awaitStatus(car, 6);
        assertThat(seen(car).at("/restock/work")).hasSize(2);
        assertThat(seen(car).at("/restock/until").asText()).isNotEmpty();
        awaitStatus(car, 2);
        assertThat(work(car)).isEmpty();
        assertThat(seen(car).has("restock") && !seen(car).get("restock").isNull()).isFalse();
    }

    @Test
    void smallJobsAndASwitchedOffRuleCostNothing() {
        settings.set("restock.minSeconds", 300);
        fight(fire(FIRE));
        awaitStatus(car, 2);
        assertThat(work(car)).isEmpty();
        settings.set("restock.minSeconds", 1);
        settings.set("feature.restock", false);
        fight(fire(FIRE));
        awaitStatus(car, 2);
        assertThat(work(car)).isEmpty();
    }

    @Test
    void breathingSetsAndTheSupplyVehicle() {
        db.sql("UPDATE personnel SET trainings_json = '[\"agt\"]' WHERE vehicle_id = :id").param("id", car).update();
        db.sql("UPDATE vehicles SET crew_trainings_json = '{\"agt\": 9}' WHERE id = :id").param("id", car).update();
        fight(fire(SMOKE));
        assertThat(work(car)).containsExactly("BREATHING", "HOSES", "WATER");
        assertThat(minutes(car)).isBetween(4.5, 5.01);
        ok(reset());
        assertThat(work(car)).isEmpty();
        assertThat(status(car)).isEqualTo(2);

        // Mit einem eigenen GW-Atemschutz in der Nähe dauert der Tausch der Geräte halb so lang.
        long supply = vehicle(player, building(player, "feuerwache", "Zweite Wache"), "gw-atemschutz");
        awaitStatus(supply, 2);
        fight(fire(SMOKE));
        assertThat(minutes(car)).isBetween(3.5, 4.01);
    }

    private Response reset() {
        Client admin = admin(de.leitstellelive.users.Role.ADMIN);
        return admin.post(ADMIN + "/vehicles/" + car + "/reset", java.util.Map.of());
    }

    @Test
    void anInfectiousPatientMeansDisinfection() {
        long home = building(player, "rettungswache", "Rettung");
        long rtw = vehicle(player, home, "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patient("Innere Medizin", 0, 1, 1), PersonGroup.NONE);
        db.sql("UPDATE mission_persons SET condition_key = 'flu' WHERE mission_id = :id").param("id", mission).update();
        ok(player.alarm(mission, rtw));
        awaitStatus(rtw, 5);
        ok(depart(player, rtw, hospital));
        eventually().until(() -> work(rtw), List.of("DISINFECTION")::equals);
        assertThat(minutes(rtw)).isBetween(3.5, 4.01);
        assertThat(status(rtw)).isEqualTo(6);
    }

    @Test
    void theRecordTellsWhatHappenedOnlyToThoseWhoWereThere() {
        long mission = fire(FIRE);
        assertThat(player.get("/api/v1/mission-records/" + mission).status()).as("läuft noch").isEqualTo(404);
        fight(mission);
        JsonNode list = player.get("/api/v1/mission-records").body();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("id").asLong()).isEqualTo(mission);
        assertThat(list.get(0).get("credits").asLong()).isPositive();
        assertThat(player.get("/api/v1/mission-records?before=" + list.get(0).get("finishedAt").asText()).body()).isEmpty();

        JsonNode record = player.get("/api/v1/mission-records/" + mission).body();
        assertThat(record.get("measured").asBoolean()).isTrue();
        assertThat(record.at("/mission/success").asBoolean()).isTrue();
        assertThat(record.get("startedAt").asText()).isNotEmpty();
        JsonNode unit = record.get("units").get(0);
        for (String field : List.of("alarmedAt", "departedAt", "arrivedAt", "releasedAt")) {
            assertThat(unit.get(field).asText()).as(field).startsWith("20");
        }
        assertThat(unit.path("owner").isTextual()).isFalse();
        assertThat(rich().get("/api/v1/mission-records/" + mission).status()).isEqualTo(404);
    }
}
