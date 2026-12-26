package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.routing.RoutingClient.Coverage;
import de.leitstellelive.routing.RoutingClient.Source;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Hilfsfrist, Auslastung, Rangliste und Gebietsabdeckung. */
class StatisticsTest extends AllianceFixtures {

    private JsonNode statistics(Client client, int days) {
        Response response = client.get("/api/v1/statistics?days=" + days);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body();
    }

    /** Einsatz von vor zwei Stunden, nach so vielen Sekunden erreicht oder nie ({@code null}). */
    private long past(Client client, Integer reachedAfter) {
        long mission = mission(client, 60, 100);
        db.sql("UPDATE missions SET created_at = now() - interval '2 hours', state = 'DONE', finished_at = now(), "
                        + "first_arrival_at = now() - interval '2 hours' + make_interval(secs => :reached) "
                        + "WHERE id = :id")
                .param("reached", reachedAfter, java.sql.Types.INTEGER).param("id", mission).update();
        return mission;
    }

    @Test
    void responseTimeCountsLateAndMissedMissions() {
        Client player = player();
        for (int seconds : new int[] {60, 120, 180, 1000}) {
            past(player, seconds);
        }
        past(player, null);
        long test = past(player, 5);
        db.sql("UPDATE missions SET special = 'TEST' WHERE id = :id").param("id", test).update();
        mission(player, 60, 100);

        JsonNode response = statistics(player, 7).get("response");
        assertThat(response.get("limitMinutes").asInt()).isEqualTo(12);
        assertThat(response.get("inTime").asInt()).isEqualTo(3);
        assertThat(response.get("late").asInt()).isEqualTo(1);
        assertThat(response.get("missed").asInt()).as("der neue Einsatz zählt noch nicht").isEqualTo(1);
        assertThat(response.get("median").asInt()).isEqualTo(150);
        assertThat(response.get("p95").asInt()).isEqualTo(877);
        JsonNode days = statistics(player, 7).get("perDay");
        assertThat(days).hasSize(8);
        assertThat(java.util.stream.StreamSupport.stream(days.spliterator(), false)
                .mapToInt(d -> d.get("inTime").asInt()).sum()).isEqualTo(3);
        assertThat(java.util.stream.StreamSupport.stream(days.spliterator(), false)
                .mapToInt(d -> d.get("late").asInt()).sum()).isEqualTo(2);
    }

    @Test
    void theLimitIsAdjustable() {
        Client player = player();
        past(player, 400);
        settings.set("stats.responseMinutes", 5);
        try {
            assertThat(statistics(player, 1).at("/response/late").asInt()).isEqualTo(1);
        } finally {
            settings.set("stats.responseMinutes", 12);
        }
        assertThat(statistics(player, 1).at("/response/inTime").asInt()).isEqualTo(1);
        assertThat(player.get("/api/v1/statistics?days=5").status()).isEqualTo(400);
    }

    @Test
    void playedMissionShowsUpEverywhere() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 1, 500);
        ok(player.alarm(mission, vehicle));
        eventually().until(() -> missionState(mission).equals("DONE"));
        JsonNode result = statistics(player, 1);
        assertThat(result.get("finished").asInt()).isEqualTo(1);
        assertThat(result.get("credits").asInt()).isEqualTo(500);
        assertThat(result.at("/response/inTime").asInt()).isEqualTo(1);
        assertThat(result.at("/utilization/0/org").asText()).isEqualTo("fire");
        assertThat(result.at("/utilization/0/share").asDouble()).isBetween(0.01, 1.0);
        assertThat(value("SELECT released_at IS NOT NULL FROM mission_vehicles WHERE mission_id = :id", mission,
                Boolean.class)).isTrue();
    }

    private JsonNode activity(Client client, int days) {
        Response response = client.get("/api/v1/statistics/activity?days=" + days);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body();
    }

    /** Vor so vielen Tagen abgeschlossen und bezahlt. */
    private void done(Client client, int daysAgo, long credits) {
        long mission = mission(client, 60, 100);
        db.sql("UPDATE missions SET state = 'DONE', created_at = now() - make_interval(days => :d), finished_at = now() - make_interval(days => :d) WHERE id = :id")
                .param("d", daysAgo).param("id", mission).update();
        db.sql("INSERT INTO transactions (user_id, amount, balance_after, reason, ref_type, ref_id, created_at) "
                        + "VALUES (:user, :amount, 0, 'Einsatz', 'mission', :id, now() - make_interval(days => :d))")
                .param("user", client.id).param("amount", credits).param("id", mission).param("d", daysAgo).update();
    }

    @Test
    void activityComparesWithThePeriodBeforeAndKnowsTheCareer() {
        Client player = player();
        done(player, 1, 100);
        done(player, 1, 200);
        done(player, 2, 300);
        done(player, 9, 50);
        done(player, 200, 7);
        long test = mission(player, 60, 100);
        db.sql("UPDATE missions SET special = 'TEST', state = 'DONE', finished_at = now() WHERE id = :id").param("id", test).update();

        JsonNode result = activity(player, 7);
        assertThat(result.at("/now/finished").asInt()).isEqualTo(3);
        assertThat(result.at("/now/credits").asInt()).isEqualTo(600);
        assertThat(result.at("/before/finished").asInt()).isEqualTo(1);
        assertThat(result.at("/before/credits").asInt()).isEqualTo(50);
        assertThat(result.get("perDay")).hasSize(8);
        assertThat(result.at("/perDay/6/missions").asInt()).as("gestern").isEqualTo(2);
        assertThat(result.at("/perDay/6/credits").asInt()).isEqualTo(300);
        assertThat(result.get("hours")).hasSize(24);
        assertThat(java.util.stream.StreamSupport.stream(result.get("hours").spliterator(), false).mapToInt(JsonNode::asInt).sum()).isEqualTo(3);
        assertThat(result.at("/orgs/0/count").asInt()).isEqualTo(3);
        assertThat(result.at("/keywords/0/name").asText()).isEqualTo("Testeinsatz");
        assertThat(result.at("/money")).anyMatch(m -> m.get("source").asText().equals("mission") && m.get("income").asInt() == 600);
        JsonNode career = result.get("career");
        assertThat(career.at("/totals/finished").asInt()).isEqualTo(5);
        assertThat(career.at("/totals/credits").asInt()).isEqualTo(657);
        assertThat(career.at("/bestDay/missions").asInt()).isEqualTo(2);
        assertThat(career.at("/bestDay/credits").asInt()).isEqualTo(300);
        assertThat(career.get("longestStreak").asInt()).isEqualTo(2);
        assertThat(player.get("/api/v1/statistics/activity?days=2").status()).isEqualTo(400);
    }

    @Test
    void arrivedVehiclesAreCounted() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 1, 500);
        ok(player.alarm(mission, vehicle));
        eventually().until(() -> missionState(mission).equals("DONE"));
        JsonNode result = activity(player, 1);
        assertThat(result.at("/vehicles/0/count").asInt()).isEqualTo(1);
        assertThat(result.at("/career/vehicles").asInt()).isEqualTo(1);
        assertThat(result.at("/career/bestDay/missions").asInt()).isEqualTo(1);
    }

    @Test
    void newPlayersHaveNoBestDay() {
        JsonNode result = activity(player(), 30);
        assertThat(result.at("/career").has("bestDay")).isFalse();
        assertThat(result.at("/career/longestStreak").asInt()).isZero();
        assertThat(result.get("vehicles")).isEmpty();
    }

    @Test
    void stationsShareTheIncomeOfTheirVehicles() {
        Client player = player();
        long first = station(player);
        long second = station(player);
        long a = vehicle(player, first);
        long b = vehicle(player, second);
        long mission = mission(player, 1, 501);
        db.sql("UPDATE missions SET building_id = :station WHERE id = :id").param("station", first)
                .param("id", mission).update();
        JsonNode before = player.get("/api/v1/statistics/stations?days=1").body();
        assertThat(before).hasSizeGreaterThanOrEqualTo(2);
        assertThat(one(before, first).get("open").asInt()).isEqualTo(1);
        assertThat(one(before, first).get("limit").asInt()).isEqualTo(3);
        ok(player.alarm(mission, a, b));
        eventually().until(() -> missionState(mission).equals("DONE"));

        JsonNode after = player.get("/api/v1/statistics/stations?days=1").body();
        assertThat(one(after, first).get("generated").asInt()).isEqualTo(1);
        assertThat(one(after, second).get("generated").asInt()).isZero();
        assertThat(one(after, first).get("credits").asInt() + one(after, second).get("credits").asInt())
                .isBetween(500, 502);
        JsonNode detail = player.get("/api/v1/statistics/stations/" + first + "?days=1").body();
        assertThat(detail.at("/generated/0/name").asText()).isEqualTo("Testeinsatz");
        assertThat(detail.at("/driven/0/count").asInt()).isEqualTo(1);
        assertThat(detail.at("/vehicles/0/count").asInt()).isEqualTo(1);
        assertThat(detail.get("possible")).isNotEmpty();
        assertThat(player().get("/api/v1/statistics/stations/" + first).status()).isEqualTo(404);
    }

    private static JsonNode one(JsonNode stations, long id) {
        for (JsonNode station : stations) {
            if (station.get("buildingId").asLong() == id) {
                return station;
            }
        }
        throw new AssertionError("Wache " + id + " fehlt in " + stations);
    }

    @Test
    void playersWithoutAnythingGetEmptyStatistics() {
        JsonNode result = statistics(player(), 30);
        assertThat(result.get("response").has("p95")).isFalse();
        assertThat(result.get("utilization")).isEmpty();
        assertThat(result.has("own")).isFalse();
        assertThat(result.get("ranking").size()).isLessThanOrEqualTo(20);
    }

    @Test
    void coverageUsesOnlyStationsWithReadyVehicles() {
        AtomicReference<List<Source>> asked = new AtomicReference<>();
        routing.coverages = (sources, seconds) -> {
            asked.set(sources);
            return new Coverage(17, new int[] {1, 2, 30});
        };
        Client player = rich();
        long fire = station(player);
        long first = vehicle(player, fire);
        long ems = building(player, "rettungswache", "Rettungswache");
        vehicle(player, ems, "rtw");

        assertThat(player.get("/api/v1/coverage?minutes=10").body().get("cells")).hasSize(3);
        assertThat(asked.get()).hasSize(2).allMatch(s -> s.factor() > 1);
        player.get("/api/v1/coverage?minutes=10&org=fire");
        assertThat(asked.get()).hasSize(1);

        travelMillis = 60_000;
        ok(player.alarm(mission(player, 60, 100), first));
        player.get("/api/v1/coverage?minutes=10&org=fire");
        assertThat(asked.get()).as("leere Wache").isEmpty();
        assertThat(player.get("/api/v1/coverage?minutes=21").status()).isEqualTo(400);
    }
}
