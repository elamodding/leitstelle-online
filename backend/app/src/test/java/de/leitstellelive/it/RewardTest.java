package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Tägliche und besondere Belohnungen, Booster und das Presslufthorn beim THW. */
class RewardTest extends AdminFixtures {

    private static final String BOOSTERS = ADMIN + "/boosters";

    @AfterEach
    void restore() {
        db.sql("DELETE FROM special_rewards WHERE title LIKE 'Test%'").update();
        settings.set("feature.boosters", true);
        settings.set("feature.dailyRewards", true);
        settings.set("booster.allianceShare", 0.25);
    }

    private JsonNode rewards(Client client) {
        return client.get("/api/v1/world").body().get("rewards");
    }

    private Response daily(Client client) {
        return client.post("/api/v1/rewards/daily/claim", null);
    }

    private Response use(Client client, long booster) {
        return client.post("/api/v1/boosters/" + booster + "/use", null);
    }

    private long give(Client client, String kind, String scope) {
        return db.sql("INSERT INTO boosters (user_id, kind, scope, factor, minutes, source) "
                        + "VALUES (:user, :kind, :scope, 2, 60, 'Test') RETURNING id").param("user", client.id)
                .param("kind", kind).param("scope", scope).query(Long.class).single();
    }

    private void lastClaim(Client client, int streak, int daysAgo) {
        db.sql("INSERT INTO daily_rewards VALUES (:user, :streak, :day) ON CONFLICT (user_id) DO UPDATE SET streak = :streak, last_day = :day")
                .param("user", client.id).param("streak", streak)
                .param("day", LocalDate.now(ZoneId.of("Europe/Berlin")).minusDays(daysAgo)).update();
    }

    private static Map<String, Object> gift(String kind, String scope) {
        return Map.of("kind", kind, "scope", scope, "factor", 2, "minutes", 60);
    }

    private double speed(long mission) {
        return value("SELECT work_speed FROM missions WHERE id = :id", mission, Double.class);
    }

    @Test
    void dailyRewardGrowsWithTheStreakAndIsPaidOncePerDay() {
        Client player = player();
        long before = credits(player);
        assertThat(rewards(player).at("/daily/day").asInt()).isEqualTo(1);

        Response first = daily(player);
        ok(first);
        assertThat(first.body().get("credits").asLong()).isEqualTo(2000);
        assertThat(first.body().at("/rewards/daily/claimed").asBoolean()).isTrue();
        assertThat(daily(player).status()).isEqualTo(409);
        assertThat(credits(player)).isEqualTo(before + 2000);
        assertThat(value("SELECT rank_points FROM users WHERE id = :id", player.id, Long.class)).isZero();

        lastClaim(player, 1, 1);
        assertThat(daily(player).body().get("credits").asLong()).isEqualTo(3000);
        lastClaim(player, 5, 2);
        assertThat(rewards(player).at("/daily/streak").asInt()).isZero();
        assertThat(daily(player).body().get("credits").asLong()).isEqualTo(2000);
    }

    @Test
    void seventhDayInARowBringsARandomBooster() {
        settings.set("booster.allianceShare", 1);
        Client alone = player();
        lastClaim(alone, 6, 1);
        JsonNode claim = daily(alone).body();
        assertThat(claim.get("credits").asLong()).isEqualTo(8000);
        assertThat(claim.get("boosters")).hasSize(1);
        assertThat(claim.at("/rewards/boosters/0/scope").asText()).as("ohne Verbund").isEqualTo("PLAYER");

        Client leader = alliance(1).get(0);
        lastClaim(leader, 13, 1);
        assertThat(daily(leader).body().at("/boosters/0/scope").asText()).isEqualTo("ALLIANCE");

        settings.set("feature.dailyRewards", false);
        lastClaim(alone, 1, 1);
        assertThat(daily(alone).status()).isEqualTo(409);
    }

    @Test
    void worldTellsWhetherRewardsAndBoostersAreOn() {
        Client player = player();
        JsonNode features = player.get("/api/v1/world").body().get("features");
        assertThat(features.get("dailyRewards").asBoolean()).isTrue();
        assertThat(features.get("boosters").asBoolean()).isTrue();
    }

    @Test
    void newYearRewardIsReadyForItsTwelveHours() {
        JsonNode special = admin(Role.ADMIN).get(BOOSTERS).body().at("/specials/0/reward");
        assertThat(special.get("title").asText()).isEqualTo("Silvester 2027");
        assertThat(special.get("startAt").asText()).isEqualTo("2026-12-31T23:00:00Z");
        assertThat(special.get("endAt").asText()).isEqualTo("2027-01-01T11:00:00Z");
        assertThat(special.get("boosters")).hasSize(3);
    }

    @Test
    void specialRewardIsOnlyClaimableInItsPeriodAndOnce() {
        Client admin = admin(Role.ADMIN);
        Instant now = Instant.now();
        Map<String, Object> body = Map.of("title", "Test Aktion", "text", "", "startAt", now.plusSeconds(3600).toString(),
                "endAt", now.plusSeconds(7200).toString(), "credits", 500, "boosters", List.of(gift("SPEED", "PLAYER")));
        Response saved = put(admin, BOOSTERS + "/specials/0", body);
        ok(saved);
        long id = saved.body().get("id").asLong();
        Client player = player();
        String claim = "/api/v1/rewards/specials/" + id + "/claim";
        assertThat(player.post(claim, null).status()).as("noch nicht").isEqualTo(409);

        db.sql("UPDATE special_rewards SET start_at = now() - interval '1 hour' WHERE id = :id").param("id", id).update();
        long before = credits(player);
        ok(player.post(claim, null));
        assertThat(player.post(claim, null).status()).as("schon abgeholt").isEqualTo(409);
        assertThat(credits(player)).isEqualTo(before + 500);
        assertThat(rewards(player).get("boosters")).hasSize(1);

        db.sql("UPDATE special_rewards SET end_at = now() WHERE id = :id").param("id", id).update();
        assertThat(player().post(claim, null).status()).as("vorbei").isEqualTo(409);
        assertThat(audit(admin, "reward", id)).hasSize(1);
        ok(delete(admin, BOOSTERS + "/specials/" + id));
        assertThat(player.post(claim, null).status()).isEqualTo(404);
    }

    @Test
    void creditsBoosterDoublesMissionsOnlyForItsOwner() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        ok(use(player, give(player, "CREDITS", "PLAYER")));
        long before = credits(player);
        long mission = mission(player, 1, 700);

        player.alarm(mission, vehicle);
        eventually().until(() -> missionState(mission).equals("DONE"));
        // 500 davon für den ersten Aufstieg.
        assertThat(credits(player)).isEqualTo(before + 1900);
        assertThat(rewards(player()).get("active")).isEmpty();
    }

    @Test
    void workBoosterChangesRunningMissionsAtBeginAndEnd() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 600, 100);
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        assertThat(speed(mission)).isEqualTo(1);

        long booster = give(player, "WORK", "PLAYER");
        ok(use(player, booster));
        eventually().until(() -> speed(mission) == 2);
        assertThat(Duration.between(Instant.now(), workEndsAt(mission)).toSeconds()).isBetween(270L, 300L);

        Client admin = admin(Role.ADMIN);
        ok(delete(admin, BOOSTERS + "/" + booster));
        eventually().until(() -> speed(mission) == 1);
        assertThat(rewards(player).get("active")).isEmpty();
        assertThat(audit(admin, "player", player.id).get(0).get("action").asText()).isEqualTo("Booster beendet");
    }

    /** Er halbiert die Restzeit genau einmal, auch wenn danach noch einer folgt. */
    @Test
    void buildBoosterShortensRunningWork() {
        Client player = settled();
        long station = station(player);
        long work = db.sql("INSERT INTO constructions (building_id, kind, started_at, ends_at) VALUES (:id, 'LEVEL', now() - interval '1 hour', "
                + "now() + interval '10 hours') RETURNING id").param("id", station).query(Long.class).single();
        ok(use(player, give(player, "BUILD", "PLAYER")));
        String left = "SELECT CAST(extract(epoch FROM ends_at - now()) / 60 AS int) FROM constructions WHERE id = :id";
        eventually().until(() -> value(left, work, Integer.class) < 301);
        assertThat(value(left, work, Integer.class)).isBetween(298, 300);

        long next = give(player, "BUILD", "PLAYER");
        ok(use(player, next));
        db.sql("UPDATE boosters SET starts_at = now() WHERE id = :id").param("id", next).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'construction.booster' AND ref_id = :id").param("id", next).update();
        eventually().until(() -> value("SELECT count(*) = 0 FROM jobs WHERE type = 'construction.booster' AND ref_id = :id", next, Boolean.class));
        assertThat(value(left, work, Integer.class)).as("kein zweites Mal").isBetween(298, 300);
        assertThat(value("SELECT count(*) FROM jobs WHERE type = 'building.construction' AND ref_id = :id AND run_at < now() + interval '6 hours'", work, Long.class)).isOne();
    }

    @Test
    void staffBoosterHelpsRunningCampaigns() {
        Client player = settled();
        long station = station(player);
        long campaign = db.sql("INSERT INTO campaigns (user_id, building_id, kind, state, strength, days, planned, reported, joined, started_at, ends_at) "
                        + "VALUES (:user, :id, 'PAID', 'RUNNING', 3, 1, 20, 10, 10, now() - interval '6 hours', now() + interval '6 hours') RETURNING id")
                .param("user", player.id).param("id", station).query(Long.class).single();
        ok(use(player, give(player, "STAFF", "PLAYER")));
        eventually().until(() -> value("SELECT pace = 2 FROM campaigns WHERE id = :id", campaign, Boolean.class));
        assertThat(value("SELECT planned FROM campaigns WHERE id = :id", campaign, Integer.class)).isEqualTo(30);
        assertThat(value("SELECT CAST(extract(epoch FROM ends_at - now()) / 60 AS int) FROM campaigns WHERE id = :id", campaign, Integer.class)).isBetween(178, 180);
        assertThat(value("SELECT CAST(round(30 * extract(epoch FROM now() - started_at) / extract(epoch FROM ends_at - started_at)) AS int) FROM campaigns WHERE id = :id",
                campaign, Integer.class)).as("bis jetzt gleich viele").isEqualTo(10);
    }

    @Test
    void speedBoosterHalvesTheTrip() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 600, 100);
        routing.routes = (from, to) -> java.util.Optional.of(
                de.leitstellelive.routing.Route.straight(from, to, 1));
        player.alarm(mission, vehicle);
        long normal = trip(vehicle);
        player.recall(mission, vehicle);
        db.sql("UPDATE vehicles SET status = 2, route_json = NULL, depart_at = NULL, arrive_at = NULL, version = version + 1, "
                + "geom = (SELECT geom FROM buildings WHERE id = building_id) WHERE id = :id").param("id", vehicle).update();

        ok(use(player, give(player, "SPEED", "PLAYER")));
        player.alarm(mission, vehicle);
        assertThat(trip(vehicle)).isBetween(normal / 2 - 1000, normal / 2 + 1000);
    }

    @Test
    void speedBoosterHurriesVehiclesOnTheirWay() {
        Client player = player();
        Client other = player();
        long vehicle = vehicle(player, station(player));
        long foreign = vehicle(other, station(other));
        long mission = mission(player, 600, 100);
        travelMillis = 600_000;
        try {
            ok(player.alarm(mission, vehicle));
            ok(other.alarm(mission(other, 600, 100), foreign));
            // Ein Viertel ist geschafft.
            for (long id : List.of(vehicle, foreign)) {
                db.sql("UPDATE vehicles SET depart_at = now() - (arrive_at - depart_at) / 4, arrive_at = now() + (arrive_at - depart_at) * 3 / 4 WHERE id = :id").param("id", id).update();
            }
            long normal = trip(vehicle);
            ok(use(player, give(player, "SPEED", "PLAYER")));
            eventually().until(() -> trip(vehicle) < normal - 1000);
            // Ein Viertel im alten Tempo, drei Viertel doppelt so schnell.
            assertThat(trip(vehicle)).isBetween(normal * 5 / 8 - 1000, normal * 5 / 8 + 6000);
            assertThat(trip(foreign)).isEqualTo(normal);
            assertThat(value("SELECT mv.arrive_at = v.arrive_at FROM mission_vehicles mv JOIN vehicles v ON v.id = mv.vehicle_id WHERE v.id = :id", vehicle, Boolean.class)).isTrue();
            assertThat(value("SELECT count(*) FROM jobs j JOIN vehicles v ON v.id = j.ref_id WHERE j.type = 'vehicle.arrive' AND j.run_at = v.arrive_at AND v.id = :id", vehicle, Long.class)).isEqualTo(1);

            // Derselbe Booster zählt für diese Fahrt nur einmal.
            long hurried = trip(vehicle);
            db.sql("UPDATE jobs SET run_at = now() WHERE type = 'vehicle.booster'").update();
            eventually().until(() -> value("SELECT count(*) FROM jobs WHERE type = 'vehicle.booster' AND run_at <= now() AND ref_id > :id", 0, Long.class) == 0);
            assertThat(trip(vehicle)).isEqualTo(hurried);
        } finally {
            travelMillis = 600;
        }
    }

    @Test
    void aVehicleWhoseMissionIsGoneDrivesHome() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 600, 100);
        travelMillis = 600_000;
        try {
            ok(player.alarm(mission, vehicle));
        } finally {
            travelMillis = 600;
        }
        db.sql("DELETE FROM missions WHERE id = :id").param("id", mission).update();
        db.sql("UPDATE vehicles SET arrive_at = now() WHERE id = :id").param("id", vehicle).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'vehicle.arrive' AND ref_id = :id").param("id", vehicle).update();
        eventually().until(() -> value("SELECT status FROM vehicles WHERE id = :id", vehicle, Integer.class) == 2);
    }

    private long trip(long vehicle) {
        return value("SELECT CAST(extract(epoch FROM arrive_at - depart_at) * 1000 AS bigint) FROM vehicles WHERE id = :id",
                vehicle, Long.class);
    }

    @Test
    void sameBoostersFollowEachOtherAndAreUsedOnce() {
        Client player = player();
        long first = give(player, "BUILD", "PLAYER");
        long second = give(player, "BUILD", "PLAYER");
        ok(use(player, first));
        assertThat(use(player, first).status()).isEqualTo(409);
        JsonNode active = use(player, second).body().get("active");
        assertThat(active).hasSize(2);
        assertThat(active.get(1).get("startsAt")).isEqualTo(active.get(0).get("endsAt"));
        assertThat(use(player(), give(player, "BUILD", "PLAYER")).status()).as("fremder Booster").isEqualTo(404);

        settings.set("feature.boosters", false);
        assertThat(use(player, give(player, "SPEED", "PLAYER")).status()).isEqualTo(409);
    }

    @Test
    void allianceBoosterCountsForAllMembers() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        Client member = members.get(1);
        Client stranger = settled();
        assertThat(use(stranger, give(stranger, "CREDITS", "ALLIANCE")).status()).as("ohne Verbund").isEqualTo(409);

        ok(use(member, give(member, "CREDITS", "ALLIANCE")));
        assertThat(rewards(leader).at("/active/0/owner").asText()).isEqualTo(member.name);
        assertThat(rewards(stranger).get("active")).isEmpty();
        assertThat(use(leader, give(leader, "CREDITS", "PLAYER")).status()).as("wirkt schon").isEqualTo(409);

        ok(leave(member));
        assertThat(rewards(member).get("active")).isEmpty();
    }

    @Test
    void joiningAnAllianceWithASpeedBoosterHurriesRunningTrips() {
        Client owner = alliance(1).get(0);
        Client joining = settled();
        long vehicle = vehicle(joining, station(joining));
        travelMillis = 600_000;
        try {
            ok(joining.alarm(mission(joining, 600, 100), vehicle));
            long normal = trip(vehicle);
            ok(use(owner, give(owner, "SPEED", "ALLIANCE")));
            assertThat(trip(vehicle)).isEqualTo(normal);
            join(owner, joining);
            eventually().until(() -> trip(vehicle) < normal - 1000);
        } finally {
            travelMillis = 600;
        }
    }

    @Test
    void runningMissionsSlowDownWithoutTheBoosterOfTheAlliance() {
        List<Client> members = alliance(3);
        Client owner = members.get(1);
        Client leaver = members.get(2);
        long[] missions = {working(members.get(0)), working(leaver)};
        ok(use(owner, give(owner, "WORK", "ALLIANCE")));
        eventually().until(() -> speed(missions[0]) == 2 && speed(missions[1]) == 2);

        ok(leave(leaver));
        eventually().until(() -> speed(missions[1]) == 1);
        assertThat(speed(missions[0])).isEqualTo(2);

        ok(delete(admin(Role.ADMIN), ADMIN + "/players/" + owner.id));
        eventually().until(() -> speed(missions[0]) == 1);
    }

    private long working(Client player) {
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 600, 100);
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        return mission;
    }

    @Test
    void teamGrantsBoostersToOnePlayerAnAllianceOrEveryone() {
        Client admin = admin(Role.ADMIN);
        List<Client> members = alliance(2);
        Client stranger = player();
        Map<String, Object> booster = gift("TRAINING", "PLAYER");

        ok(admin.post(BOOSTERS, Map.of("userId", stranger.id, "booster", booster, "count", 2, "reason", "Danke")));
        assertThat(rewards(stranger).get("boosters")).hasSize(2);
        assertThat(audit(admin, "player", stranger.id).get(0).get("reason").asText()).isEqualTo("Danke");

        Response toAlliance = admin.post(BOOSTERS, Map.of("allianceId", allianceOf(members.get(0)), "booster", booster,
                "count", 1, "reason", "Danke"));
        assertThat(toAlliance.body().get("players").asInt()).isEqualTo(2);
        assertThat(rewards(members.get(1)).get("boosters")).hasSize(1);
        assertThat(rewards(stranger).get("boosters")).hasSize(2);

        ok(admin.post(BOOSTERS, Map.of("booster", booster, "count", 1, "reason", "Alle")));
        assertThat(rewards(stranger).get("boosters")).hasSize(3);
        JsonNode stock = admin.get(BOOSTERS + "/players/" + stranger.id).body();
        assertThat(stock).hasSize(3);
        ok(delete(admin, BOOSTERS + "/" + stock.get(0).get("id").asLong()));
        assertThat(rewards(stranger).get("boosters")).hasSize(2);

        assertThat(admin.post(BOOSTERS, Map.of("userId", stranger.id, "booster", Map.of("kind", "SPEED", "scope", "PLAYER",
                "factor", 50, "minutes", 60), "count", 1, "reason", "x")).status()).isEqualTo(400);
        assertThat(admin(Role.MODERATOR).get(BOOSTERS).status()).isEqualTo(403);
        assertThat(stranger.get(BOOSTERS).status()).isEqualTo(404);
    }

    @Test
    void airHornCostsExtraOnlyForThw() {
        Client player = rich();
        long thw = building(player, "thw-ortsverband", "THW");
        long gkw = vehicle(player, thw, "gkw");
        String path = "/api/v1/vehicles/" + gkw + "/air-horn";
        long before = credits(player);

        Response fitted = player.post(path, null);
        ok(fitted);
        assertThat(fitted.body().get("airHorn").asBoolean()).isTrue();
        assertThat(credits(player)).isEqualTo(before - 5000);
        assertThat(player.post(path, null).status()).as("schon eingebaut").isEqualTo(409);

        db.sql("UPDATE buildings SET bonus_slots = 5 WHERE id = :id").param("id", thw).update();
        long price = catalog.vehicleTypes().stream().filter(t -> t.key().equals("gkw")).findFirst().orElseThrow().cost();
        before = credits(player);
        Response bought = player.post("/api/v1/buildings/" + thw + "/vehicles", Map.of("type", "gkw", "airHorn", true));
        ok(bought);
        assertThat(bought.body().get("airHorn").asBoolean()).isTrue();
        assertThat(credits(player)).isEqualTo(before - price - 5000);

        long fire = building(player, "feuerwache", "Feuerwache");
        long engine = vehicle(player, fire);
        assertThat(player.post("/api/v1/vehicles/" + engine + "/air-horn", null).status()).isEqualTo(400);
    }
}
