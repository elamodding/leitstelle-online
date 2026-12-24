package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Bauzeiten, Ausbaustufen, Voraussetzungen, Überspringen und Abriss. */
class ConstructionTest extends AllianceFixtures {

    @BeforeEach
    void realBuildTimes() {
        settings.set("construction.timeFactor", 1);
        settings.set("construction.skipPerMinute", 500);
    }

    private Response volunteers(Client player, String vehicle) {
        return player.post("/api/v1/buildings", Map.of("type", "feuerwache", "name", "Wache", "lat", BERLIN.lat(),
                "lon", BERLIN.lon(), "volunteer", true, "vehicle", vehicle));
    }

    private Response extend(Client client, long building, String key) {
        return client.post("/api/v1/buildings/" + building + "/extensions", Map.of("key", key));
    }

    private Response raise(Client client, long building) {
        return client.post("/api/v1/buildings/" + building + "/level", null);
    }

    private Response skip(Client client, Response building) {
        return client.post("/api/v1/buildings/" + building.body().get("id").asLong() + "/constructions/"
                + building.body().at("/constructions/0/id").asLong() + "/skip", null);
    }

    private Response demolish(Client client, long building, long fee) {
        return client.send("DELETE", "/api/v1/buildings/" + building + "?fee=" + fee, null, true);
    }

    private void older(long building, int hours) {
        db.sql("UPDATE buildings SET created_at = created_at - make_interval(hours => :hours) WHERE id = :id")
                .param("hours", hours).param("id", building).update();
    }

    /** Fertiges Gebäude, danach gelten wieder echte Bauzeiten. */
    private long finished(Client client, String type) {
        settings.set("construction.timeFactor", 0);
        long id = building(client, type, "Bau");
        settings.set("construction.timeFactor", 1);
        return id;
    }

    private long due(long building) {
        return db.sql("UPDATE jobs SET run_at = now() WHERE type = 'building.construction' AND ref_id IN "
                + "(SELECT id FROM constructions WHERE building_id = :id)").param("id", building).update();
    }

    private JsonNode state(Client client, long building) {
        for (JsonNode b : client.get("/api/v1/state").body().get("buildings")) {
            if (b.get("id").asLong() == building) {
                return b;
            }
        }
        return mapper.missingNode();
    }

    @Test
    void newStationIsUselessUntilFinishedAndTheFirstOneIsSkippedForFree() {
        Client player = player();
        Response built = volunteers(player, "mlf");
        ok(built);
        long station = built.body().get("id").asLong();

        assertThat(built.body().get("slots").asInt()).isZero();
        assertThat(built.body().get("personnelCapacity").asInt()).isZero();
        assertThat(built.body().at("/constructions/0/vehicle").asText()).isEqualTo("mlf");
        assertThat(value("SELECT count(*) FROM vehicles WHERE user_id = :id", player.id, Long.class)).isZero();
        assertThat(state(player, station).at("/constructions/0/kind").asText()).as("nach dem Neuladen").isEqualTo("BUILDING");
        assertThat(credits(player)).isEqualTo(150_000 - 50_000 - 8_500);
        assertThat(player.buy(station, "tsf").status()).isEqualTo(409);
        assertThat(raise(player, station).status()).isEqualTo(409);

        Response done = skip(player, built);
        ok(done);
        assertThat(done.body().get("slots").asInt()).isEqualTo(1);
        assertThat(done.body().get("constructions")).isEmpty();
        assertThat(credits(player)).isEqualTo(91_500);
        assertThat(value("SELECT count(*) FROM vehicles WHERE building_id = :id", station, Long.class)).isEqualTo(1);
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id", station, Long.class)).isPositive();
        assertThat(skip(player, built).status()).as("nur einmal").isEqualTo(409);
        assertThat(value("SELECT count(*) FROM vehicles WHERE building_id = :id", station, Long.class)).isEqualTo(1);
    }

    @Test
    void constructionFinishesByItself() {
        Client player = player();
        long station = volunteers(player, "tsf").body().get("id").asLong();
        assertThat(due(station)).isEqualTo(1);
        eventually().until(() -> state(player, station).get("slots").asInt() == 1);
        assertThat(value("SELECT count(*) FROM vehicles WHERE building_id = :id", station, Long.class)).isEqualTo(1);
    }

    @Test
    void levelsGetMoreExpensiveSlowerAndBringOneSlotEach() {
        Client player = rich();
        long station = finished(player, "polizeirevier");
        int slots = state(player, station).get("slots").asInt();
        long before = credits(player);
        Response first = raise(player, station);
        ok(first);
        assertThat(credits(player)).isEqualTo(before - 7_000);
        assertThat(first.body().get("slots").asInt()).isEqualTo(slots);
        assertThat(raise(player, station).status()).as("eine Stufe nach der anderen").isEqualTo(409);

        Response done = skip(player, first);
        ok(done);
        assertThat(credits(player)).as("15 Minuten zu 500").isEqualTo(before - 7_000 - 7_500);
        assertThat(done.body().get("level").asInt()).isEqualTo(1);
        assertThat(done.body().get("slots").asInt()).isEqualTo(slots + 1);

        ok(raise(player, station));
        assertThat(credits(player)).isEqualTo(before - 7_000 - 7_500 - 14_000);
        db.sql("DELETE FROM constructions WHERE building_id = :id").param("id", station).update();
        db.sql("UPDATE buildings SET level = 9 WHERE id = :id").param("id", station).update();
        assertThat(raise(player, station).status()).isEqualTo(409);
        assertThat(raise(player, finished(player, "krankenhaus")).status()).isEqualTo(400);
        assertThat(raise(rich(), station).status()).isEqualTo(404);
    }

    @Test
    void hospitalBuildsTwoDepartmentsAtOnceAndNeedsEnoughBedsForPediatrics() {
        Client player = rich();
        long hospital = finished(player, "krankenhaus");
        long before = credits(player);
        assertThat(extend(player, hospital, "paediatrie").status()).as("zu wenige Betten").isEqualTo(409);
        ok(extend(player, hospital, "intensivstation"));
        assertThat(extend(player, hospital, "intensivstation").status()).isEqualTo(409);
        ok(extend(player, hospital, "kardiologie"));
        assertThat(extend(player, hospital, "bettenhaus").status()).as("höchstens zwei").isEqualTo(409);
        assertThat(credits(player)).isEqualTo(before - 45_000 - 70_000);
        assertThat(state(player, hospital).get("beds").asInt()).isEqualTo(8);

        due(hospital);
        eventually().until(() -> state(player, hospital).get("constructions").isEmpty());
        assertThat(state(player, hospital).get("beds").asInt()).isEqualTo(8 + 4 + 2);
        assertThat(state(player, hospital).get("bonuses").toString())
                .isEqualTo("{\"Chirurgie\":15,\"Innere Medizin\":15,\"Kardiologie\":50}");
        ok(extend(player, hospital, "unfallchirurgie"));
    }

    @Test
    void anExtensionCanRequireAnother() {
        String old = db.sql("SELECT extensions_json::text FROM building_types WHERE key = 'krankenhaus'")
                .query(String.class).single();
        try {
            db.sql("UPDATE building_types SET extensions_json = (SELECT jsonb_agg(CASE WHEN e ->> 'key' = 'urologie' "
                    + "THEN e || '{\"requires\": [\"intensivstation\"]}' ELSE e END) FROM jsonb_array_elements("
                    + "extensions_json) e) WHERE key = 'krankenhaus'").update();
            catalog.reload();
            Client player = rich();
            long hospital = finished(player, "krankenhaus");
            assertThat(extend(player, hospital, "urologie").status()).isEqualTo(409);
            Response order = extend(player, hospital, "intensivstation");
            assertThat(extend(player, hospital, "urologie").status()).as("noch im Bau").isEqualTo(409);
            ok(skip(player, order));
            ok(extend(player, hospital, "urologie"));
        } finally {
            db.sql("UPDATE building_types SET extensions_json = :old::jsonb WHERE key = 'krankenhaus'").param("old", old)
                    .update();
            catalog.reload();
        }
    }

    @Test
    void onlyEveryFifthHospitalBecomesALargeOne() {
        Client player = rich();
        long first = finished(player, "krankenhaus");
        long second = finished(player, "krankenhaus");
        finished(player, "krankenhaus");
        finished(player, "krankenhaus");
        db.sql("UPDATE users SET credits = 1000000 WHERE id = :id").param("id", player.id).update();
        assertThat(extend(player, first, "grosskrankenhaus").status()).isEqualTo(409);
        assertThat(credits(player)).as("nichts abgebucht").isEqualTo(1_000_000);
        finished(player, "krankenhaus");
        db.sql("UPDATE users SET credits = 1000000 WHERE id = :id").param("id", player.id).update();
        var a = CompletableFuture.supplyAsync(() -> extend(player, first, "grosskrankenhaus").status());
        var b = CompletableFuture.supplyAsync(() -> extend(player, second, "grosskrankenhaus").status());
        assertThat(List.of(a.join(), b.join())).containsExactlyInAnyOrder(200, 409);
        assertThat(credits(player)).isEqualTo(800_000);
    }

    @Test
    void premiumPaysForADepartmentAndComesBackWithAnEarlyDemolition() {
        Client player = rich();
        long hospital = finished(player, "krankenhaus");
        long before = credits(player);
        Map<String, Object> order = Map.of("key", "urologie", "premium", true);
        String path = "/api/v1/buildings/" + hospital;
        db.sql("UPDATE users SET premium_currency = 14 WHERE id = :id").param("id", player.id).update();
        assertThat(player.post(path + "/extensions", order).status()).isEqualTo(409);
        db.sql("UPDATE users SET premium_currency = 20 WHERE id = :id").param("id", player.id).update();
        assertThat(player.post(path + "/extensions", Map.of("key", "bettenhaus", "premium", true)).status())
                .as("nur gegen Credits").isEqualTo(409);
        settings.set("feature.premium", false);
        assertThat(player.post(path + "/extensions", order).status()).as("abgeschaltet").isEqualTo(409);
        settings.set("feature.premium", true);
        ok(player.post(path + "/extensions", order));
        assertThat(premium(player)).isEqualTo(5);
        assertThat(credits(player)).isEqualTo(before);
        assertThat(player.get(path + "/demolition").body().get("premium").asLong()).isEqualTo(15);
        ok(demolish(player, hospital, 0));
        assertThat(premium(player)).isEqualTo(20);
    }

    private long premium(Client player) {
        return db.sql("SELECT premium_currency FROM users WHERE id = :id").param("id", player.id).query(Long.class).single();
    }

    @Test
    void demolitionRefundsEverythingOnTheFirstDay() {
        Client player = rich();
        finished(player, "polizeirevier");
        long before = credits(player);
        long station = finished(player, "rettungswache");
        ok(player.buy(station, "rtw"));
        ok(skip(player, raise(player, station)));
        JsonNode offer = player.get("/api/v1/buildings/" + station + "/demolition").body();
        assertThat(offer.get("refund").asLong()).isEqualTo(before - credits(player));
        assertThat(offer.get("fee").asLong()).isZero();

        ok(demolish(player, station, 0));

        assertThat(credits(player)).isEqualTo(before);
        assertThat(state(player, station).isMissingNode()).isTrue();
        assertThat(value("SELECT count(*) FROM vehicles WHERE building_id = :id", station, Long.class)).isZero();
        assertThat(demolish(player, station, 0).status()).isEqualTo(404);
    }

    @Test
    void refundIsNoWayToFreeStaffOrBorrowedVehicles() {
        Client player = rich();
        long home = finished(player, "feuerwache");
        ok(raise(player, home));
        due(home);
        long second = finished(player, "feuerwache");
        JsonNode engine = player.buy(second, "lf-20").body();
        ok(player.send("PUT", "/api/v1/vehicles/" + engine.get("id").asLong() + "/station",
                Map.of("buildingId", home), true));
        db.sql("UPDATE vehicles SET status = 2").update();
        assertThat(demolish(player, second, 0).status()).as("Grundpersonal ist weg").isEqualTo(409);
        older(second, 25);
        ok(demolish(player, second, 100_000));

        long third = finished(player, "feuerwache");
        long price = player.get("/api/v1/buildings/" + third + "/demolition").body().get("refund").asLong();
        db.sql("UPDATE vehicles SET building_id = :id").param("id", third).update();
        assertThat(player.get("/api/v1/buildings/" + third + "/demolition").body().get("refund").asLong())
                .as("woanders gekauft").isEqualTo(price);
    }

    @Test
    void runningCourseBlocksDemolition() {
        Client player = rich();
        finished(player, "feuerwache");
        long school = finished(player, "feuerwehrschule");
        db.sql("INSERT INTO courses (user_id, building_id, training_id, ends_at) SELECT user_id, id, "
                + "(SELECT min(id) FROM trainings), now() + interval '1 hour' FROM buildings WHERE id = :id")
                .param("id", school).update();
        assertThat(demolish(player, school, 0).status()).isEqualTo(409);
    }

    @Test
    void unfinishedStationIsRefundedWithItsOrderedVehicle() {
        Client player = player();
        Response built = volunteers(player, "mlf");
        ok(demolish(player, built.body().get("id").asLong(), 0));
        assertThat(credits(player)).isEqualTo(150_000);
        assertThat(skip(player, built).status()).isEqualTo(404);
    }

    @Test
    void demolitionLaterCostsMoreForBiggerBuildings() {
        Client player = rich();
        long station = finished(player, "polizeirevier");
        older(station, 25);
        String path = "/api/v1/buildings/" + station + "/demolition";
        assertThat(player.get(path).body().get("fee").asLong()).isEqualTo(5_000);
        db.sql("UPDATE buildings SET level = 3 WHERE id = :id").param("id", station).update();
        assertThat(player.get(path).body().get("fee").asLong()).isEqualTo(20_000);
        assertThat(player.get(path).body().get("refund").asLong()).isZero();
        assertThat(rich().get(path).status()).isEqualTo(404);

        long before = credits(player);
        assertThat(demolish(player, station, 5_000).status()).as("Preis hat sich geändert").isEqualTo(409);
        assertThat(demolish(rich(), station, 20_000).status()).isEqualTo(404);
        ok(demolish(player, station, 20_000));
        assertThat(credits(player)).isEqualTo(before - 20_000);
    }

    @Test
    void demolitionWaitsForVehiclesAndNeverLeavesThePlayerStranded() {
        Client player = player();
        settings.set("construction.timeFactor", 0);
        long station = station(player);
        long vehicle = vehicle(player, station);
        settings.set("construction.timeFactor", 1);
        older(station, 25);
        db.sql("UPDATE vehicles SET status = 3 WHERE id = :id").param("id", vehicle).update();
        assertThat(demolish(player, station, 5_000).status()).isEqualTo(409);
        db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", vehicle).update();
        db.sql("UPDATE users SET credits = 20000 WHERE id = :id").param("id", player.id).update();
        assertThat(demolish(player, station, 5_000).status()).as("kein Geld für eine neue Wache").isEqualTo(409);
        assertThat(credits(player)).isEqualTo(20_000);
        db.sql("UPDATE users SET credits = 200000 WHERE id = :id").param("id", player.id).update();
        ok(demolish(player, station, 5_000));
    }

    @Test
    void parallelRequestsNeverStartMoreThanTwoAndSkipPaysOnce() {
        Client player = rich();
        long hospital = finished(player, "krankenhaus");
        long before = credits(player);
        List<CompletableFuture<Integer>> orders = List.of("intensivstation", "kardiologie", "bettenhaus").stream()
                .map(k -> CompletableFuture.supplyAsync(() -> extend(player, hospital, k).status())).toList();
        assertThat(orders.stream().map(CompletableFuture::join)).containsExactlyInAnyOrder(200, 200, 409);
        assertThat(state(player, hospital).get("constructions")).hasSize(2);
        assertThat(before - credits(player)).isIn(115_000L, 95_000L, 120_000L);

        db.sql("DELETE FROM constructions WHERE building_id = :id").param("id", hospital).update();
        db.sql("UPDATE buildings SET extensions_json = '[]' WHERE id = :id").param("id", hospital).update();
        Response order = extend(player, hospital, "bettenhaus");
        long paid = credits(player);
        var a = CompletableFuture.supplyAsync(() -> skip(player, order).status());
        var b = CompletableFuture.supplyAsync(() -> skip(player, order).status());
        assertThat(List.of(a.join(), b.join())).containsExactlyInAnyOrder(200, 409);
        assertThat(credits(player)).isEqualTo(paid - 45_000);
    }

    @Test
    void allianceBuildingsUseTheTreasuryAndNeedTheRight() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long id = allianceOf(leader);
        ok(donate(leader, 200_000));
        Response built = allianceBuild(leader, "krankenhaus");
        ok(built);
        assertThat(built.body().get("beds").asInt()).isZero();
        long hospital = built.body().get("id").asLong();
        String path = "/api/v1/alliance/buildings/" + hospital;
        String skip = path + "/constructions/" + built.body().at("/constructions/0/id").asLong() + "/skip";
        assertThat(member.post(skip, null).status()).isEqualTo(403);
        ok(leader.post(skip, null));
        assertThat(treasury(id)).as("nicht kostenlos").isEqualTo(200_000 - 90_000 - 60 * 500);

        assertThat(member.get(path + "/demolition").body().get("refund").asLong()).isEqualTo(120_000);
        assertThat(member.send("DELETE", path + "?fee=0", null, true).status()).isEqualTo(403);
        assertThat(leader.send("DELETE", "/api/v1/buildings/" + hospital + "?fee=0", null, true).status()).isEqualTo(404);
        ok(leader.send("DELETE", path + "?fee=0", null, true));
        assertThat(treasury(id)).isEqualTo(200_000);
    }
}
