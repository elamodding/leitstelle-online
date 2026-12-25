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
