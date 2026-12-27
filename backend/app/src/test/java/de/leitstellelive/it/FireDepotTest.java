package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.Refit;
import de.leitstellelive.users.Role;
import de.leitstellelive.vehicles.RefitService;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Das Feuerwehrtechnische Zentrum: Umrüsten und Pflege. */
class FireDepotTest extends AdminFixtures {

    @Autowired
    private RefitService refits;
    @Autowired
    private VehicleRepository vehicles;

    private Client player;
    private long station;
    private long car;

    @BeforeEach
    void home() {
        settings.set("feature.refits", true);
        settings.set("ftz.radiusKm", 50);
        player = rich();
        station = building(player, "feuerwache", "Wache");
        car = vehicle(player, station);
    }

    private long depot(String extensions) {
        building(player, "feuerwache", "Zweite Wache");
        building(player, "feuerwache", "Dritte Wache");
        long id = building(player, "ftz", "FTZ");
        db.sql("UPDATE buildings SET extensions_json = :list::jsonb WHERE id = :id").param("list", extensions).param("id", id).update();
        return id;
    }

    private static JsonNode body(Response response) {
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body();
    }

    private Response refit(Client client, long vehicle, String kind, long cost) {
        return client.post("/api/v1/vehicles/" + vehicle + "/refit", Map.of("kind", kind, "cost", cost));
    }

    private JsonNode overview(long vehicle) {
        return body(player.get("/api/v1/vehicles/" + vehicle + "/refit"));
    }

    private static JsonNode option(JsonNode overview, String kind) {
        for (JsonNode o : overview.get("options")) {
            if (o.get("kind").asText().equals(kind)) {
                return o;
            }
        }
        return null;
    }

    private Response cancel(long vehicle) {
        return player.send("DELETE", "/api/v1/vehicles/" + vehicle + "/refit", null, true);
    }

    private void finish(long vehicle) {
        db.sql("UPDATE refits SET ends_at = now() - interval '1 second' WHERE vehicle_id = :id").param("id", vehicle).update();
        refits.run(vehicle);
    }

    @Test
    void aRefitMakesTheTankBigger() {
        assertThat(overview(car).get("reason").asText()).contains("Fahrzeugwerkstatt");
        assertThat(refit(player, car, "TANK", 1).status()).isEqualTo(409);
        long depot = depot("[\"fahrzeugwerkstatt\"]");
        JsonNode tank = option(overview(car), "TANK");
        assertThat(option(overview(car), "LOAD")).as("kein Laderaum").isNull();
        long water = tank.get("now").asLong();
        long cost = tank.get("cost").asLong();
        assertThat(tank.get("next").asLong()).isEqualTo(Math.round(water * 1.15));
        assertThat(refit(player, car, "TANK", cost - 1).status()).isEqualTo(409);
        assertThat(refit(player, car, "LOAD", cost).status()).isEqualTo(400);
        assertThat(refit(rich(), car, "TANK", cost).status()).isEqualTo(404);

        long before = credits(player);
        JsonNode running = body(refit(player, car, "TANK", cost)).get("running");
        assertThat(credits(player)).isEqualTo(before - cost);
        assertThat(Duration.between(Instant.now(), Instant.parse(running.get("endsAt").asText())).toMinutes()).isBetween(58L, 60L);
        assertThat(status(car)).isEqualTo(6);
        assertThat(refit(player, car, "PUMP", 1).status()).as("eins nach dem anderen").isEqualTo(409);
        long other = vehicle(player, station);
        assertThat(overview(other).get("reason").asText()).contains("belegt");
        assertThat(refit(player, other, "TANK", cost).status()).isEqualTo(409);

        // Solange daran gearbeitet wird, verschwindet weder Fahrzeug noch Werkstatt.
        assertThat(player.send("DELETE", "/api/v1/vehicles/" + car + "?price=0", null, true).status()).isEqualTo(409);
        assertThat(player.send("DELETE", "/api/v1/buildings/" + depot + "/extensions/fahrzeugwerkstatt?refund=0", null, true).body().toString()).contains("umgerüstet");
        assertThat(player.send("DELETE", "/api/v1/buildings/" + depot + "?fee=0", null, true).body().toString()).contains("umgerüstet");
        assertThat(status(car)).isEqualTo(6);

        assertThat(refits.run(car)).as("noch nicht fertig").isAfter(Instant.now());
        finish(car);
        assertThat(status(car)).isEqualTo(2);
        var fitted = vehicles.find(car).orElseThrow();
        assertThat(fitted.refits()).isEqualTo(Map.of(Refit.TANK, 1));
        assertThat(catalog.typeOf(fitted).capabilities().get("water").asLong()).isEqualTo(Math.round(water * 1.15));
        JsonNode second = option(overview(car), "TANK");
        assertThat(second.get("level").asInt()).isEqualTo(1);
        assertThat(second.get("cost").asLong()).as("die zweite Stufe kostet doppelt so viel").isEqualTo(cost * 2);
    }

    @Test
    void aCancelledRefitIsPaidBack() {
        depot("[\"fahrzeugwerkstatt\"]");
        long cost = option(overview(car), "SPEED").get("cost").asLong();
        long before = credits(player);
        ok(refit(player, car, "SPEED", cost));
        ok(cancel(car));
        assertThat(credits(player)).isEqualTo(before);
        assertThat(status(car)).isEqualTo(2);
        assertThat(vehicles.find(car).orElseThrow().refits()).isEmpty();
        assertThat(cancel(car).status()).isEqualTo(409);
    }

    @Test
    void afterwardsSomeoneFittingGetsOn() {
        depot("[\"fahrzeugwerkstatt\"]");
        long special = player.buy(station, "gw-mess").body().get("id").asLong();
        assertThat(status(special)).as("noch keine Fachkräfte").isEqualTo(6);
        ok(refit(player, special, "SPEED", option(overview(special), "SPEED").get("cost").asLong()));
        db.sql("UPDATE personnel SET trainings_json = trainings_json || '[\"gefahrgut\"]' WHERE building_id = :id").param("id", station).update();
        finish(special);
        assertThat(status(special)).isEqualTo(2);
    }

    @Test
    void onlyFireEnginesAtHomeAreRefitted() {
        depot("[\"fahrzeugwerkstatt\"]");
        long medics = building(player, "rettungswache", "RW");
        long ambulance = vehicle(player, medics, "rtw");
        assertThat(overview(ambulance).get("options")).isEmpty();
        assertThat(refit(player, ambulance, "SPEED", 1).status()).isEqualTo(400);
        long mission = mission(player, 300, 1000);
        player.alarm(mission, car);
        assertThat(refit(player, car, "SPEED", 1).status()).isEqualTo(409);
        settings.set("feature.refits", false);
        assertThat(overview(car).get("reason").asText()).contains("abgeschaltet");
    }

    @Test
    void theTeamSetsTheLevels() {
        Client admin = admin(Role.ADMIN);
        String path = ADMIN + "/vehicles/" + car + "/refits";
        assertThat(body(put(admin, path, Map.of("SPEED", 2, "TANK", 0))).get("refits").toString()).isEqualTo("{\"SPEED\":2}");
        assertThat(put(admin, path, Map.of("SPEED", 9)).status()).isEqualTo(400);
        assertThat(put(admin, path, Map.of("LOAD", 1)).status()).isEqualTo(400);
        var fitted = vehicles.find(car).orElseThrow();
        assertThat(catalog.typeOf(fitted).speedFactor()).isEqualTo(catalog.vehicleType(fitted.typeId()).speedFactor() * 1.1, org.assertj.core.data.Offset.offset(1e-6));
        ok(put(admin, path, Map.of()));
        assertThat(vehicles.find(car).orElseThrow().refits()).isEmpty();
    }

    @Test
    void careHelpsMissionsNearby() {
        depot("[\"schlauchwerkstatt\", \"atemschutzwerkstatt\"]");
        long before = earned(player);
        long mission = mission(player, 1, 1000);
        player.alarm(mission, car);
        eventually().untilAsserted(() -> assertThat(missionState(mission)).isEqualTo("DONE"));
        assertThat(earned(player) - before).isEqualTo(1050);

        eventually().until(vehicleStatus(car), s -> s == 2);
        long work = mission(player, 600, 1000);
        player.alarm(work, car);
        eventually().untilAsserted(() -> assertThat(workEndsAt(work)).isNotNull());
        assertThat(Duration.between(Instant.now(), workEndsAt(work)).toSeconds()).isBetween(530L, 546L);

        settings.set("ftz.radiusKm", 0);
        long second = vehicle(player, station);
        long far = mission(player, 600, 1000);
        player.alarm(far, second);
        eventually().untilAsserted(() -> assertThat(workEndsAt(far)).isNotNull());
        assertThat(Duration.between(Instant.now(), workEndsAt(far)).toSeconds()).isBetween(585L, 601L);
    }
}
