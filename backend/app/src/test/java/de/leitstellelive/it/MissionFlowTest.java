package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class MissionFlowTest extends PersonFixtures {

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

    /** Nur mit einem Zugführer auf dem Einsatzleitwagen und erst ab drei Fahrzeugen gibt es den Zuschlag von 10 %. */
    @Test
    void aPlatoonLeaderEarnsMoreOnLargerMissions() {
        // Dazu jeweils 500 für den ersten Aufstieg.
        assertThat(earned(true, "lf-20")).isEqualTo(1600);
        assertThat(earned(false, "lf-20")).isEqualTo(1500);
        assertThat(earned(true)).as("nur zwei Fahrzeuge").isEqualTo(1500);
    }

    private long earned(boolean led, String... more) {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        long engine = vehicle(player, station, "lf-20");
        long command = vehicle(player, station, "elw-1");
        db.sql("UPDATE personnel SET trainings_json = CASE WHEN :led THEN trainings_json || '[\"zugfuehrer\"]'::jsonb ELSE trainings_json - 'zugfuehrer' END "
                + "WHERE vehicle_id = :id").param("led", led).param("id", command).update();
        db.sql("UPDATE vehicles SET status = 2, crew = 2, crew_trainings_json = CASE WHEN :led THEN '{\"zugfuehrer\": 1}'::jsonb ELSE '{}'::jsonb END WHERE id = :id")
                .param("led", led).param("id", command).update();
        List<Long> all = new ArrayList<>(List.of(command, engine));
        for (String type : more) {
            all.add(vehicle(player, station, type));
        }
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":1}]", 2, 1000, List.of(), List.of());
        long before = credits(player);
        player.alarm(mission, all.toArray(Long[]::new));
        eventually().until(() -> missionState(mission).equals("DONE"));
        return credits(player) - before;
    }

    /** Zwei LF 20 pumpen zusammen 4.000 l/min, nötig sind 1.000. Höchstens geht es dreimal so schnell. */
    @Test
    void morePumpPowerDrainsFasterAndLeavingSlowsDownAgain() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        long first = vehicle(player, station, "lf-20");
        long second = vehicle(player, station, "lf-20");
        String pump = "[{\"type\":\"capability\",\"key\":\"pump\",\"label\":\"l\",\"amount\":1000}]";
        long mission = mission(player, pump, 600, 100, List.of(), List.of());

        player.alarm(mission, first);
        eventually().until(() -> workEndsAt(mission) != null);
        assertThat(speed(mission)).isEqualTo(2);
        assertThat(secondsLeft(mission)).isBetween(290L, 300L);

        player.alarm(mission, second);
        eventually().until(() -> speed(mission) == 3);
        assertThat(secondsLeft(mission)).isBetween(180L, 200L);
        assertThat(value("SELECT work_remaining_ms FROM missions WHERE id = :id", mission, Long.class))
                .as("Arbeit bei Tempo 1").isBetween(560_000L, 600_000L);

        assertThat(player.recall(mission, second).status()).isEqualTo(204);
        assertThat(speed(mission)).isEqualTo(2);
        assertThat(secondsLeft(mission)).isBetween(270L, 300L);
        assertThat(player.recall(mission, first).status()).isEqualTo(204);
        assertThat(value("SELECT work_remaining_ms FROM missions WHERE id = :id", mission, Long.class))
                .isBetween(540_000L, 600_000L);
    }

    private double speed(long mission) {
        return value("SELECT work_speed FROM missions WHERE id = :id", mission, Double.class);
    }

    private long secondsLeft(long mission) {
        return Duration.between(Instant.now(), workEndsAt(mission)).toSeconds();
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
        routing.routes = (from, to) -> {
            barrier.await(5, TimeUnit.SECONDS);
            return Optional.of(route(from, to));
        };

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
