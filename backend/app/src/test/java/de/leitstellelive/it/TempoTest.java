package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.users.Role;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Häufigkeit neuer Einsätze, Arbeitstempo und die Bremsen dazu. */
class TempoTest extends AdminFixtures {

    @Autowired
    MissionGenerator generator;

    @AfterEach
    void restore() {
        Map.of("game.maxSpeed", 5, "game.maxWorkSpeed", 2, "missions.workFactor", 1, "routing.speedFactor", 1,
                "night.missionsFactor", nightFactor).forEach(settings::set);
    }

    private double nightFactor;

    @BeforeEach
    void remember() {
        nightFactor = settings.getDouble("night.missionsFactor");
    }

    private Response tempo(Client client, double speed, double work, int maxWaiting, boolean pauseAway) {
        return put(client, "/api/v1/me/tempo", Map.of("speed", speed, "work", work, "maxWaiting", maxWaiting, "pauseAway", pauseAway));
    }

    private double workSpeed(long mission) {
        return value("SELECT work_speed FROM missions WHERE id = :id", mission, Double.class);
    }

    private int missions(Client client) {
        return value("SELECT count(*) FROM missions WHERE user_id = :id", client.id, Integer.class);
    }

    /** Ein Lauf von Hand. Den eigenen Job des Spielers gibt es dabei nicht. */
    private Instant run(Client client) {
        db.sql("DELETE FROM jobs WHERE type = 'mission.generate' AND ref_id = :id").param("id", client.id).update();
        return generator.run(client.id);
    }

    @Test
    void playersChooseTheirTempoWithinTheLimits() {
        Client player = player();
        JsonNode saved = tempo(player, 0.25, 1.5, 5, true).body();
        assertThat(saved.get("gameSpeed").asDouble()).isEqualTo(0.25);
        assertThat(saved.at("/tempo/work").asDouble()).isEqualTo(1.5);
        assertThat(saved.at("/tempo/maxWaiting").asInt()).isEqualTo(5);
        assertThat(saved.at("/tempo/pauseAway").asBoolean()).isTrue();

        assertThat(tempo(player, 1.1, 1, 0, false).status()).as("keine Stufe").isEqualTo(400);
        assertThat(tempo(player, 1, 1, -1, false).status()).isEqualTo(400);
        assertThat(tempo(player, 10, 1, 0, false).status()).as("über der Grenze").isEqualTo(409);
        assertThat(tempo(player, 1, 3, 0, false).status()).isEqualTo(409);

        Client owner = admin(Role.OWNER);
        ok(put(owner, ADMIN + "/system/settings", Map.of("game.maxSpeed", 10, "game.maxWorkSpeed", 3)));
        ok(tempo(player, 10, 3, 0, false));
        ok(put(owner, ADMIN + "/system/settings", Map.of("game.maxSpeed", 2, "game.maxWorkSpeed", 1)));
        ok(tempo(player, 10, 3, 3, false));
    }

    @Test
    void workTempoChangesRunningMissions() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 600, 100);
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        assertThat(workSpeed(mission)).isEqualTo(1);

        ok(tempo(player, 1, 2, 0, false));
        eventually().until(() -> workSpeed(mission) == 2);
        assertThat(Duration.between(Instant.now(), workEndsAt(mission)).toSeconds()).isBetween(270L, 300L);
        ok(tempo(player, 1, 0.5, 0, false));
        eventually().until(() -> workSpeed(mission) == 0.5);
        assertThat(Duration.between(Instant.now(), workEndsAt(mission)).toSeconds()).isBetween(1100L, 1200L);
    }

    @Test
    void teamSetsTheTempoForEveryone() {
        settings.set("missions.workFactor", 3);
        settings.set("game.maxWorkSpeed", 1.5);
        Client player = player();
        long vehicle = vehicle(player, station(player));
        db.sql("UPDATE users SET work_tempo = 2 WHERE id = :id").param("id", player.id).update();
        long mission = mission(player, 600, 100);
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        assertThat(workSpeed(mission)).as("das gewählte Tempo ist begrenzt").isEqualTo(4.5);
    }

    @Test
    void theIntervalFollowsTheChosenSpeed() {
        Client player = player();
        vehicle(player, station(player));
        double interval = settings.getDouble("missions.intervalSeconds");
        settings.set("night.missionsFactor", 1);
        ok(tempo(player, 0.25, 1, 0, false));
        assertThat(Duration.between(Instant.now(), run(player)).toSeconds() / interval).isBetween(2.7, 5.3);
        ok(tempo(player, 5, 1, 0, false));
        assertThat(Duration.between(Instant.now(), run(player)).toSeconds() / interval).isBetween(0.1, 0.3);
        ok(tempo(player, 0, 1, 0, false));
        assertThat(run(player)).isNull();
    }

    @Test
    void newMissionsWaitUntilEnoughAreHandled() {
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
        Client player = player();
        long vehicle = vehicle(player, station(player));
        ok(tempo(player, 1, 1, 2, false));
        long first = mission(player, 600, 100);
        mission(player, 600, 100);
        int before = missions(player);
        assertThat(run(player)).as("der nächste Versuch steht fest").isNotNull();
        assertThat(missions(player)).isEqualTo(before);

        player.alarm(first, vehicle);
        run(player);
        assertThat(missions(player)).isEqualTo(before + 1);
    }

    @Test
    void nothingNewForThoseWhoLeft() {
        Client player = player();
        vehicle(player, station(player));
        db.sql("UPDATE users SET last_seen = now() - interval '4 minutes' WHERE id = :id").param("id", player.id).update();
        assertThat(run(player)).as("sonst geht es noch etwas weiter").isNotNull();
        db.sql("UPDATE users SET pause_away = true WHERE id = :id").param("id", player.id).update();
        assertThat(run(player)).isNull();
    }

    @Test
    void theServerSpeedsUpAllTrips() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 600, 100);
        routing.routes = (from, to) -> java.util.Optional.of(de.leitstellelive.routing.Route.straight(from, to, 1));
        settings.set("routing.speedFactor", 2);
        player.alarm(mission, vehicle);
        double fast = seconds(vehicle);
        long slow = vehicle(player, value("SELECT building_id FROM vehicles WHERE id = :id", vehicle, Long.class));
        settings.set("routing.speedFactor", 1);
        player.alarm(mission, slow);
        assertThat(seconds(slow) / fast).isBetween(1.9, 2.1);
    }

    private double seconds(long vehicle) {
        return value("SELECT extract(epoch FROM arrive_at - depart_at)::float8 FROM vehicles WHERE id = :id", vehicle, Double.class);
    }
}
