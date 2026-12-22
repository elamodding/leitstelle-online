package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.routing.RoutingClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** Umleiten von Fahrzeugen, die in einem anderen eigenen Einsatz gebunden sind. */
class RedirectTest extends IntegrationTest {

    @Test
    void busyVehicleIsOnlyTakenWithRedirectAndOldMissionPauses() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long source = mission(player, 30, 100);
        long target = mission(player, 30, 100);
        player.alarm(source, vehicle);
        eventually().until(() -> workEndsAt(source) != null);

        var refused = player.alarm(target, vehicle);
        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.body().get("alarmed")).isEmpty();
        assertThat(refused.body().get("rejected").get(0).asLong()).isEqualTo(vehicle);
        assertThat(assignment(vehicle)).isEqualTo(source);
        assertThat(workEndsAt(source)).isNotNull();

        var redirected = player.redirect(target, vehicle);

        assertThat(redirected.status()).isEqualTo(200);
        assertThat(redirected.body().get("alarmed").get(0).asLong()).isEqualTo(vehicle);
        assertThat(redirected.body().get("rejected")).isEmpty();
        assertThat(assignment(vehicle)).isEqualTo(target);
        JsonNode old = missionView(player, source);
        assertThat(old.get("vehiclesOnSite").asInt()).isZero();
        assertThat(old.get("vehiclesEnroute").asInt()).isZero();
        assertThat(old.has("workEndsAt")).isFalse();
        assertThat(old.get("workRemainingMs").asLong()).isBetween(1L, 30_000L);
        assertThat(activeMissions(vehicle)).containsExactly(target);

        eventually().until(vehicleStatus(vehicle), s -> s == 4);
        eventually().until(() -> workEndsAt(target) != null);
        assertThat(workEndsAt(source)).isNull();
    }

    @Test
    void vehicleStillOnTheWayCanBeRedirectedAndArrivesOnlyAtTheNewMission() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long source = mission(player, 30, 100);
        long target = mission(player, 30, 100);
        travelMillis = 2_000;
        player.alarm(source, vehicle);

        assertThat(player.redirect(target, vehicle).body().get("alarmed")).hasSize(1);

        eventually().until(vehicleStatus(vehicle), s -> s == 4);
        eventually().until(() -> workEndsAt(target) != null);
        assertThat(assignment(vehicle)).isEqualTo(target);
        assertThat(workEndsAt(source)).isNull();
        assertThat(missionView(player, source).get("vehiclesOnSite").asInt()).isZero();
    }

    @Test
    void redirectToTheMissionTheVehicleIsAlreadyAtIsRejected() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 30, 100);
        travelMillis = 30_000;
        player.alarm(mission, vehicle);

        var again = player.redirect(mission, vehicle);

        assertThat(again.body().get("alarmed")).isEmpty();
        assertThat(again.body().get("rejected")).hasSize(1);
        assertThat(activeMissions(vehicle)).containsExactly(mission);
    }

    @Test
    void opposingParallelRedirectsFinishWithoutDeadlock() {
        Client player = player();
        long station = station(player);
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long a = mission(player, 30, 100);
        long b = mission(player, 30, 100);
        travelMillis = 60_000;
        player.alarm(a, first);
        player.alarm(b, second);
        // Beide Anfragen lesen den alten Stand, erst danach dürfen sie sperren und speichern.
        var barrier = new CyclicBarrier(2);
        doAnswer(i -> {
            barrier.await(5, TimeUnit.SECONDS);
            return Optional.of(route(i.getArgument(0), i.getArgument(1)));
        }).when(routing).route(any(), any());

        var pool = Executors.newFixedThreadPool(2);
        try {
            long firstAt = a;
            long secondAt = b;
            for (int round = 0; round < 6; round++) {
                long toFirst = secondAt;
                long toSecond = firstAt;
                var x = CompletableFuture.supplyAsync(() -> player.redirect(toFirst, first), pool);
                var y = CompletableFuture.supplyAsync(() -> player.redirect(toSecond, second), pool);
                for (Response response : List.of(x.orTimeout(15, TimeUnit.SECONDS).join(),
                        y.orTimeout(15, TimeUnit.SECONDS).join())) {
                    assertThat(response.status()).as("round %s", round).isEqualTo(200);
                    assertThat(response.body().get("alarmed")).as("round %s", round).hasSize(1);
                }
                assertThat(assignment(first)).isEqualTo(toFirst);
                assertThat(assignment(second)).isEqualTo(toSecond);
                assertThat(activeMissions(first)).containsExactly(toFirst);
                assertThat(activeMissions(second)).containsExactly(toSecond);
                firstAt = toFirst;
                secondAt = toSecond;
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void travelTimesIncludeVehiclesBoundElsewhereButNotThoseAlreadyHere() {
        Client player = player();
        long station = station(player);
        long free = vehicle(player, station);
        long enroute = vehicle(player, station);
        long onSite = vehicle(player, station);
        long here = vehicle(player, station);
        long other = mission(player, "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":3}]", 30, 100, List.of(),
                List.of());
        long mission = mission(player, 30, 100);
        player.alarm(other, onSite);
        eventually().until(vehicleStatus(onSite), s -> s == 4);
        travelMillis = 60_000;
        player.alarm(other, enroute);
        player.alarm(mission, here);
        when(routing.matrix(any(), any())).thenAnswer(i -> {
            List<?> starts = i.getArgument(0);
            var result = new ArrayList<RoutingClient.TravelTime>();
            starts.forEach(s -> result.add(new RoutingClient.TravelTime(1000, 60_000)));
            return result;
        });

        Response response = player.get("/api/v1/missions/" + mission + "/travel-times");

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body()).extracting(t -> t.get("vehicleId").asLong())
                .containsExactlyInAnyOrder(free, enroute, onSite);
    }

    private long assignment(long vehicle) {
        return value("SELECT current_mission_id FROM vehicles WHERE id = :id", vehicle, Long.class);
    }

    private List<Long> activeMissions(long vehicle) {
        return db.sql("SELECT mission_id FROM mission_vehicles WHERE vehicle_id = :id AND state <> 'RELEASED'")
                .param("id", vehicle).query(Long.class).list();
    }
}
