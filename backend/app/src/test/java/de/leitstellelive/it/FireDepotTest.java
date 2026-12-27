package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.Refit;
import de.leitstellelive.staff.CourseService;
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
    @Autowired
    private CourseService courses;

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

    private Response refit(Client client, long vehicle, Map<String, Integer> targets, long cost) {
        return client.post("/api/v1/vehicles/" + vehicle + "/refit", Map.of("targets", targets, "cost", cost));
    }

    /** Preis, wie ihn der Browser ausrechnet. */
    private long cost(long vehicle, String kind, int percent) {
        JsonNode overview = overview(vehicle);
        JsonNode option = option(overview, kind);
        int now = option.get("now").asInt();
        return Math.round(overview.get("price").asLong() * option.get("rate").asDouble() * (percent * percent - now * now) / 10_000);
    }

    private boolean atWorkshop(long vehicle) {
        return db.sql("SELECT school_trip AND arrive_at IS NULL FROM vehicles WHERE id = :id").param("id", vehicle).query(Boolean.class).single();
    }

    private boolean atHome(long vehicle) {
        return db.sql("SELECT NOT school_trip FROM vehicles WHERE id = :id").param("id", vehicle).query(Boolean.class).single();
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
        eventually().until(() -> atHome(vehicle));
    }

    @Test
    void theVehicleDrivesToTheWorkshopAndComesBackBetter() {
        assertThat(overview(car).get("reason").asText()).contains("Fahrzeugwerkstatt");
        assertThat(refit(player, car, Map.of("TANK", 20), 1).status()).isEqualTo(409);
        long depot = depot("[\"fahrzeugwerkstatt\"]");
        JsonNode tank = option(overview(car), "TANK");
        assertThat(option(overview(car), "LOAD")).as("kein Laderaum").isNull();
        long water = tank.get("base").asLong();
        int max = tank.get("max").asInt();
        assertThat(max).as("eigener Höchstwert des LF 20").isEqualTo(40);
        long cost = cost(car, "TANK", 20) + cost(car, "SPEED", 5);
        Map<String, Integer> both = Map.of("TANK", 20, "SPEED", 5);
        assertThat(refit(player, car, both, cost - 1).status()).isEqualTo(409);
        assertThat(refit(player, car, Map.of("TANK", max + 1), 1).body().toString()).contains("höchstens 40 Prozent");
        assertThat(refit(player, car, Map.of("LOAD", 5), cost).status()).isEqualTo(400);
        assertThat(refit(player, car, Map.of("TANK", 0), 0).status()).as("nichts eingestellt").isEqualTo(400);
        assertThat(refit(rich(), car, both, cost).status()).isEqualTo(404);

        long before = credits(player);
        body(refit(player, car, both, cost));
        assertThat(credits(player)).isEqualTo(before - cost);
        assertThat(status(car)).isEqualTo(6);
        assertThat(db.sql("SELECT school_trip FROM vehicles WHERE id = :id").param("id", car).query(Boolean.class).single()).as("unterwegs, nicht auf der Wache").isTrue();
        assertThat(refit(player, car, Map.of("PUMP", 5), 1).status()).as("eins nach dem anderen").isEqualTo(409);
        long other = vehicle(player, station);
        assertThat(overview(other).get("reason").asText()).contains("belegt");
        assertThat(refit(player, other, Map.of("TANK", 5), cost(other, "TANK", 5)).status()).isEqualTo(409);

        eventually().until(() -> atWorkshop(car));
        assertThat(db.sql("SELECT ST_DWithin(v.geom, b.geom, 50) FROM vehicles v, buildings b WHERE v.id = :id AND b.id = :depot").param("id", car).param("depot", depot)
                .query(Boolean.class).single()).as("steht am Zentrum").isTrue();
        JsonNode running = overview(car).get("running");
        assertThat(running.get("driving").asBoolean()).isFalse();
        assertThat(Duration.between(Instant.now(), Instant.parse(running.get("endsAt").asText())).toMinutes()).as("25 Punkte zu je 3 Minuten").isBetween(73L, 75L);

        // Solange daran gearbeitet wird, verschwindet weder Fahrzeug noch Werkstatt, und niemand holt es heim.
        assertThat(player.send("DELETE", "/api/v1/vehicles/" + car + "?price=0", null, true).status()).isEqualTo(409);
        assertThat(player.send("DELETE", "/api/v1/buildings/" + depot + "/extensions/fahrzeugwerkstatt?refund=0", null, true).body().toString()).contains("umgerüstet");
        assertThat(player.send("DELETE", "/api/v1/buildings/" + depot + "?fee=0", null, true).body().toString()).contains("umgerüstet");
        courses.bringHome();
        assertThat(atWorkshop(car)).isTrue();

        assertThat(refits.run(car)).as("noch nicht fertig").isAfter(Instant.now());
        finish(car);
        assertThat(status(car)).isEqualTo(2);
        var fitted = vehicles.find(car).orElseThrow();
        assertThat(fitted.refits()).isEqualTo(Map.of(Refit.TANK, 20, Refit.SPEED, 5));
        assertThat(catalog.typeOf(fitted).capabilities().get("water").asLong()).isEqualTo(Math.round(water * 1.2));
        assertThat(option(overview(car), "TANK").get("now").asInt()).isEqualTo(20);
        assertThat(cost(car, "TANK", 40)).as("die zweiten 20 Prozent kosten dreimal so viel").isEqualTo(3 * cost(other, "TANK", 20));
        assertThat(refit(player, car, Map.of("TANK", 10), 0).status()).as("kein Rückbau").isEqualTo(400);
    }

    @Test
    void volunteersStayAtTheirStation() {
        depot("[\"fahrzeugwerkstatt\"]");
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        personnel.refresh(car);
        int crew = vehicles.find(car).orElseThrow().crew();
        assertThat(crew).isPositive();
        ok(refit(player, car, Map.of("TANK", 5), cost(car, "TANK", 5)));
        assertThat(vehicles.find(car).orElseThrow().crew()).as("die Werkstatt holt es ab").isZero();
        finish(car);
        assertThat(vehicles.find(car).orElseThrow().crew()).isEqualTo(crew);
    }

    @Test
    void aCancelledRefitIsPaidBack() {
        depot("[\"fahrzeugwerkstatt\"]");
        long before = credits(player);
        ok(refit(player, car, Map.of("SPEED", 5), cost(car, "SPEED", 5)));
        ok(cancel(car));
        assertThat(credits(player)).isEqualTo(before);
        eventually().until(() -> atHome(car));
        assertThat(status(car)).isEqualTo(2);
        assertThat(vehicles.find(car).orElseThrow().refits()).isEmpty();
        assertThat(cancel(car).status()).isEqualTo(409);
    }

    @Test
    void vehiclesOfTheDepotItselfStayThere() {
        long depot = depot("[\"fahrzeugwerkstatt\"]");
        long own = vehicle(player, depot, "kdow");
        ok(refit(player, own, Map.of("SPEED", 10), cost(own, "SPEED", 10)));
        assertThat(atHome(own)).isTrue();
        assertThat(status(own)).isEqualTo(6);
        assertThat(overview(own).at("/running/driving").asBoolean()).isFalse();
        finish(own);
        assertThat(vehicles.find(own).orElseThrow().refits()).isEqualTo(Map.of(Refit.SPEED, 10));
    }

    @Test
    void afterwardsSomeoneFittingGetsOn() {
        depot("[\"fahrzeugwerkstatt\"]");
        long special = player.buy(station, "gw-mess").body().get("id").asLong();
        assertThat(status(special)).as("noch keine Fachkräfte").isEqualTo(6);
        ok(refit(player, special, Map.of("SPEED", 5), cost(special, "SPEED", 5)));
        eventually().until(() -> atWorkshop(special));
        db.sql("UPDATE personnel SET trainings_json = trainings_json || '[\"gefahrgut\"]' WHERE building_id = :id").param("id", station).update();
        finish(special);
        eventually().until(() -> status(special) == 2);
    }

    @Test
    void theTeamCanBringItHomeEarly() {
        depot("[\"fahrzeugwerkstatt\"]");
        ok(refit(player, car, Map.of("SPEED", 5), cost(car, "SPEED", 5)));
        eventually().until(() -> atWorkshop(car));
        ok(put(admin(Role.ADMIN), ADMIN + "/vehicles/" + car + "/refits", Map.of("PUMP", 10)));
        eventually().until(() -> atHome(car));
        assertThat(status(car)).isEqualTo(2);
        assertThat(vehicles.find(car).orElseThrow().refits()).isEqualTo(Map.of(Refit.PUMP, 10));
    }

    @Test
    void onlyFireEnginesAtHomeAreRefitted() {
        depot("[\"fahrzeugwerkstatt\"]");
        long medics = building(player, "rettungswache", "RW");
        long ambulance = vehicle(player, medics, "rtw");
        assertThat(overview(ambulance).get("options")).isEmpty();
        assertThat(refit(player, ambulance, Map.of("SPEED", 1), 1).status()).isEqualTo(400);
        long mission = mission(player, 300, 1000);
        player.alarm(mission, car);
        assertThat(refit(player, car, Map.of("SPEED", 1), 1).status()).isEqualTo(409);
        settings.set("feature.refits", false);
        assertThat(overview(car).get("reason").asText()).contains("abgeschaltet");
    }

    @Test
    void theTeamSetsThePercents() {
        Client admin = admin(Role.ADMIN);
        String path = ADMIN + "/vehicles/" + car + "/refits";
        assertThat(body(put(admin, path, Map.of("SPEED", 10, "TANK", 0))).get("refits").toString()).isEqualTo("{\"SPEED\":10}");
        assertThat(put(admin, path, Map.of("SPEED", 13)).status()).isEqualTo(400);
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
