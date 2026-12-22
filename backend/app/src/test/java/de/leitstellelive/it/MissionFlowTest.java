package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class MissionFlowTest extends IntegrationTest {

    @Test
    void alarmArriveWorkAndReturnHome() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 1, 777);
        long before = credits(player);
        travelMillis = 1_000;

        var alarm = player.alarm(mission, vehicle);
        assertThat(alarm.status()).isEqualTo(200);
        assertThat(alarm.body().get("alarmed").get(0).asLong()).isEqualTo(vehicle);
        assertThat(call(vehicleStatus(vehicle))).isEqualTo(3);

        eventually().until(vehicleStatus(vehicle), s -> s == 4);
        eventually().until(() -> missionState(mission).equals("DONE"));
        assertThat(credits(player)).isEqualTo(before + 777);
        eventually().until(vehicleStatus(vehicle), s -> s == 2);
        // Der Funk hält die Statusfolge 3 -> 4 -> 1 fest.
        assertThat(db.sql("SELECT status FROM radio_messages WHERE vehicle_id = :id ORDER BY id")
                .param("id", vehicle).query(Integer.class).list()).containsExactly(3, 4, 1);
    }

    @Test
    void recallPausesWorkAndRealarmResumesWithRemainingTime() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 3, 100);

        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        eventually().until(() -> Duration.between(Instant.now(), workEndsAt(mission)).toMillis() < 2_500);
        assertThat(player.recall(mission, vehicle).status()).isEqualTo(204);

        assertThat(workEndsAt(mission)).isNull();
        long remaining = value("SELECT work_remaining_ms FROM missions WHERE id = :id", mission, Long.class);
        assertThat(remaining).isBetween(500L, 2_500L);
        // Der alte Abschluss-Job läuft ins Leere: Der Einsatz bleibt auch nach der ursprünglichen Zeit offen.
        eventually().during(Duration.ofMillis(2_800)).until(() -> missionState(mission).equals("OPEN"));

        Instant realarmed = Instant.now();
        assertThat(player.alarm(mission, vehicle).body().get("alarmed")).hasSize(1);
        eventually().until(() -> workEndsAt(mission) != null);
        Duration planned = Duration.between(realarmed, workEndsAt(mission));
        // Restzeit plus Anfahrt (rund 0,5 s), aber deutlich weniger als die volle Dauer plus Anfahrt.
        assertThat(planned.toMillis()).isBetween(remaining, remaining + 1_200);
        eventually().until(() -> missionState(mission).equals("DONE"));
    }

    @Test
    void foreignMissionsAndVehiclesAreNotFound() {
        Client owner = player();
        long ownerVehicle = vehicle(owner, station(owner));
        long ownerMission = mission(owner, 30, 100);
        Client intruder = player();
        long intruderStation = station(intruder);
        long intruderVehicle = vehicle(intruder, intruderStation);
        long intruderMission = mission(intruder, 30, 100);

        assertThat(intruder.alarm(ownerMission, intruderVehicle).status()).isEqualTo(404);
        assertThat(intruder.alarm(intruderMission, ownerVehicle).status()).isEqualTo(404);
        assertThat(intruder.alarm(intruderMission, intruderVehicle, ownerVehicle).status()).isEqualTo(404);
        assertThat(intruder.recall(ownerMission, ownerVehicle).status()).isEqualTo(404);
        assertThat(intruder.get("/api/v1/missions/" + ownerMission + "/travel-times").status()).isEqualTo(404);
        assertThat(intruder.send("PATCH", "/api/v1/vehicles/" + ownerVehicle,
                java.util.Map.of("callsign", "gekapert"), true).status()).isEqualTo(404);
        long ownerStation = value("SELECT building_id FROM vehicles WHERE id = :id", ownerVehicle, Long.class);
        assertThat(intruder.buy(ownerStation, "lf-20").status()).isEqualTo(404);
        assertThat(call(vehicleStatus(ownerVehicle))).isEqualTo(2);
        assertThat(call(vehicleStatus(intruderVehicle))).isEqualTo(2);
    }

    @Test
    void sameVehicleAlarmedInParallelIsAssignedExactlyOnce() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long first = mission(player, 30, 100);
        long second = mission(player, 30, 100);
        travelMillis = 30_000;
        // Beide Anfragen lesen das freie Fahrzeug, erst danach darf eine speichern.
        var barrier = new CyclicBarrier(2);
        doAnswer(i -> {
            barrier.await(5, TimeUnit.SECONDS);
            return Optional.of(route(i.getArgument(0), i.getArgument(1)));
        }).when(routing).route(any(), any());

        List<Response> responses;
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = CompletableFuture.supplyAsync(() -> player.alarm(first, vehicle), pool);
            var b = CompletableFuture.supplyAsync(() -> player.alarm(second, vehicle), pool);
            responses = List.of(a.join(), b.join());
        } finally {
            pool.shutdown();
        }

        assertThat(responses).allMatch(r -> r.status() == 200);
        assertThat(responses.stream().mapToInt(r -> r.body().get("alarmed").size()).sum()).isEqualTo(1);
        assertThat(responses.stream().mapToInt(r -> r.body().get("rejected").size()).sum()).isEqualTo(1);
        assertThat(value("SELECT count(*) FROM mission_vehicles WHERE vehicle_id = :id", vehicle, Long.class))
                .isEqualTo(1);
    }

    private Instant workEndsAt(long mission) {
        return db.sql("SELECT work_ends_at FROM missions WHERE id = :id").param("id", mission)
                .query((rs, i) -> Optional.ofNullable(rs.getObject(1, OffsetDateTime.class))
                        .map(OffsetDateTime::toInstant))
                .single().orElse(null);
    }

    private static <T> T call(java.util.concurrent.Callable<T> callable) {
        try {
            return callable.call();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void changingSpeedDoesNotBringMissionsEarlierThanRegularInterval() {
        Client player = player();
        station(player);
        db.sql("UPDATE users SET last_generated_at = now() WHERE id = :id").param("id", player.id).update();
        db.sql("DELETE FROM jobs WHERE type = 'mission.generate' AND ref_id = :id").param("id", player.id).update();
        player.send("PUT", "/api/v1/me/speed", Map.of("speed", 1), true);
        player.send("PUT", "/api/v1/me/speed", Map.of("speed", 2), true);
        double seconds = value("SELECT extract(epoch FROM j.run_at - u.last_generated_at)::float8 FROM jobs j "
                + "JOIN users u ON u.id = j.ref_id WHERE j.type = 'mission.generate' AND u.id = :id",
                player.id, Double.class);
        assertThat(seconds).isGreaterThan(settings.getDouble("missions.intervalSeconds") / 2 - 1);
    }
}
