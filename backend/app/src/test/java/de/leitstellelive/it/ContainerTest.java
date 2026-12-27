package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Abrollbehälter an der Einsatzstelle absetzen, den nächsten holen und sie später abholen. */
class ContainerTest extends StaffFixtures {

    private static final String RESCUE = "[{\"type\":\"vehicle\",\"role\":\"RW\",\"count\":1}]";

    private Client player;
    private long station;
    private long wlf;
    private long engine;

    @BeforeEach
    void buildStation() {
        settings.set("turnout.containerSeconds", 0);
        travelMillis = 50;
        player = rich();
        station = building(player, "feuerwache", "Hauptwache");
        engine = bought(player, station, "lf-20");
        db.sql("UPDATE buildings SET extensions_json = '[\"abroll-stellplatz-1\"]' WHERE id = :id").param("id", station).update();
        wlf = bought(player, station, "wlf");
        staff(station, 20);
        train(freeOf(station).subList(0, 2), "wechsellader");
        for (long vehicle : new long[] {wlf, engine}) {
            assertThat(player.send("POST", "/api/v1/vehicles/" + vehicle + "/crew/auto", Map.of(), true).status()).isEqualTo(200);
        }
    }

    private long container(String type) {
        Response bought = player.send("POST", "/api/v1/buildings/" + station + "/equipment", Map.of("type", type), true);
        assertThat(bought.status()).as(bought.body().toString()).isEqualTo(200);
        return value("SELECT max(id) FROM equipment WHERE building_id = :id", station, Long.class);
    }

    private int load(long item, Long vehicle) {
        Map<String, Object> body = new HashMap<>();
        body.put("vehicleId", vehicle);
        return player.send("PUT", "/api/v1/equipment/" + item + "/vehicle", body, true).status();
    }

    private int drop(Client client, long vehicle, Long next) {
        Map<String, Object> body = new HashMap<>();
        body.put("next", next);
        return client.send("POST", "/api/v1/vehicles/" + vehicle + "/container/drop", body, true).status();
    }

    private Response fetch(Client client, long item, long vehicle) {
        return client.send("POST", "/api/v1/containers/" + item + "/fetch", Map.of("vehicleId", vehicle), true);
    }

    private JsonNode dropped() {
        return player.get("/api/v1/state").body().get("containers");
    }

    private long carriers(long item) {
        return db.sql("SELECT coalesce(vehicle_id, 0) FROM equipment WHERE id = :id").param("id", item).query(Long.class).single();
    }

    @Test
    void theContainerStaysAndHelpsUntilItIsFetched() {
        long rescue = container("ab-ruest");
        assertThat(load(rescue, wlf)).isEqualTo(200);
        long mission = mission(player, RESCUE, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        assertThat(drop(player, wlf, null)).as("nur am Einsatzort").isEqualTo(409);
        player.alarm(mission, wlf, engine);
        awaitStatus(wlf, 4);
        awaitStatus(engine, 4);
        assertThat(drop(rich(), wlf, null)).isEqualTo(404);

        assertThat(drop(player, wlf, null)).isEqualTo(204);
        assertThat(drop(player, wlf, null)).isEqualTo(409);
        assertThat(dropped()).hasSize(1);
        assertThat(dropped().get(0).get("missionId").asLong()).isEqualTo(mission);
        awaitStatus(wlf, 2);
        JsonNode view = player.get("/api/v1/state").body().get("missions").get(0);
        assertThat(view.get("containers").get(0).get("id").asLong()).isEqualTo(rescue);
        assertThat(view.get("requirements").get(0).get("present").asInt()).as("zählt weiter mit").isEqualTo(1);
        assertThat(view.has("workEndsAt")).as("die Arbeit läuft weiter").isTrue();

        assertThat(load(rescue, wlf)).as("steht nicht auf der Wache").isEqualTo(409);
        assertThat(player.send("DELETE", "/api/v1/equipment/" + rescue, null, true).status()).isEqualTo(409);

        // Ohne Besatzung vor Ort bedient ihn niemand.
        player.recall(mission, engine);
        view = player.get("/api/v1/state").body().get("missions").get(0);
        assertThat(view.get("requirements").get(0).get("present").asInt()).isZero();

        db.sql("UPDATE missions SET state = 'DONE' WHERE id = :id").param("id", mission).update();
        assertThat(dropped().get(0).has("missionId")).as("bleibt nach dem Einsatz stehen").isFalse();
        assertThat(player.get("/api/v1/containers/" + rescue + "/fetchers").body().has("" + wlf)).isTrue();
        assertThat(player.get("/api/v1/containers/" + rescue + "/fetchers").body().has("" + engine)).as("kein Wechsellader").isFalse();
        assertThat(fetch(rich(), rescue, wlf).status()).isEqualTo(404);
        assertThat(fetch(player, rescue, engine).status()).isEqualTo(409);
        Response sent = fetch(player, rescue, wlf);
        assertThat(sent.status()).as(sent.body().toString()).isEqualTo(200);
        eventually().untilAsserted(() -> assertThat(carriers(rescue)).isEqualTo(wlf));
        assertThat(dropped()).isEmpty();
        awaitStatus(wlf, 2);
        assertThat(load(rescue, null)).as("wieder auf der Wache").isEqualTo(200);
    }

    @Test
    void theTruckBringsTheNextContainer() {
        long tank = container("ab-tank");
        long rescue = container("ab-ruest");
        assertThat(load(tank, wlf)).isEqualTo(200);
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"DLK\",\"count\":1}]", 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        player.alarm(mission, wlf, engine);
        awaitStatus(wlf, 4);
        assertThat(drop(player, wlf, tank)).as("der steht nicht auf der Wache").isEqualTo(409);
        assertThat(drop(player, wlf, rescue)).isEqualTo(204);
        eventually().untilAsserted(() -> assertThat(carriers(rescue)).isEqualTo(wlf));
        awaitStatus(wlf, 4);
        assertThat(value("SELECT count(*) FROM mission_vehicles WHERE vehicle_id = :id AND mission_id = " + mission + " AND state <> 'RELEASED'", wlf, Long.class)).isEqualTo(1);
        assertThat(drop(player, wlf, null)).isEqualTo(204);
        assertThat(dropped()).hasSize(2);
        assertThat(value("SELECT count(*) FROM container_errands WHERE vehicle_id = :id", wlf, Long.class)).isZero();
    }

    @Test
    void anAlarmOnTheWayCancelsTheFetching() {
        long rescue = container("ab-ruest");
        assertThat(load(rescue, wlf)).isEqualTo(200);
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"DLK\",\"count\":1}]", 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        player.alarm(mission, wlf);
        awaitStatus(wlf, 4);
        assertThat(drop(player, wlf, null)).isEqualTo(204);
        awaitStatus(wlf, 2);

        travelMillis = 60_000;
        assertThat(fetch(player, rescue, wlf).status()).isEqualTo(200);
        assertThat(dropped().get(0).get("fetchedBy").asLong()).isEqualTo(wlf);
        assertThat(fetch(player, rescue, wlf).status()).as("wird schon geholt").isEqualTo(409);
        player.alarm(mission, wlf);
        assertThat(dropped().get(0).has("fetchedBy")).isFalse();
        assertThat(carriers(rescue)).isZero();
    }

    @Test
    void modulesStayOnTheirContainer() {
        long logistics = container("ab-l");
        assertThat(load(logistics, wlf)).isEqualTo(200);
        long module = value("INSERT INTO equipment (user_id, building_id, type_id, vehicle_id) SELECT user_id, building_id, "
                + "(SELECT id FROM equipment_types WHERE key = 'rc-oel'), vehicle_id FROM equipment WHERE id = :id RETURNING id", logistics, Long.class);
        long mission = mission(player, RESCUE, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        player.alarm(mission, wlf);
        awaitStatus(wlf, 4);
        assertThat(drop(player, wlf, null)).isEqualTo(204);
        assertThat(dropped().get(0).get("modules")).hasSize(1);
        assertThat(dropped().get(0).get("usable")).hasSize(2);
        assertThat(load(module, wlf)).isEqualTo(409);
        awaitStatus(wlf, 2);
        assertThat(fetch(player, logistics, wlf).status()).isEqualTo(200);
        eventually().untilAsserted(() -> assertThat(List.of(carriers(logistics), carriers(module))).containsOnly(wlf));
    }
}
