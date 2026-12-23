package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Weiteralarmieren: Das Fahrzeug bleibt bis zum Ende im bisherigen Einsatz und fährt dann direkt weiter. */
class FollowUpTest extends IntegrationTest {

    @Test
    void vehicleFinishesItsMissionFirstAndThenDrivesOn() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long source = mission(player, 3, 100);
        long target = mission(player, 30, 100);
        player.alarm(source, vehicle);
        eventually().until(() -> workEndsAt(source) != null);
        var end = workEndsAt(source);

        var response = player.followUp(target, vehicle);

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body().get("queued").get(0).asLong()).isEqualTo(vehicle);
        assertThat(response.body().get("alarmed")).isEmpty();
        assertThat(response.body().get("rejected")).isEmpty();
        // Der bisherige Einsatz merkt nichts davon.
        assertThat(workEndsAt(source)).isEqualTo(end);
        JsonNode old = missionView(player, source);
        assertThat(old.get("vehiclesOnSite").asInt()).isEqualTo(1);
        assertThat(present(old, "requirements")).isEqualTo(1);
        JsonNode next = missionView(player, target);
        assertThat(present(next, "requirements")).isZero();
        assertThat(present(next, "withEnroute")).isEqualTo(1);

        eventually().until(() -> missionState(source).equals("DONE"));
        eventually().until(() -> workEndsAt(target) != null);
        assertThat(current(vehicle)).isEqualTo(target);
        assertThat(next(vehicle)).isNull();
    }

    @Test
    void vehicleOnItsWayStillArrivesAtTheFirstMission() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long source = mission(player, 30, 100);
        long target = mission(player, 30, 100);
        travelMillis = 1_000;
        player.alarm(source, vehicle);

        assertThat(player.followUp(target, vehicle).body().get("queued")).hasSize(1);

        eventually().until(() -> workEndsAt(source) != null);
        assertThat(current(vehicle)).isEqualTo(source);
        assertThat(next(vehicle)).isEqualTo(target);

        // Wird es dort vorzeitig entlassen, fährt es gleich zum Folgeeinsatz.
        player.post("/api/v1/missions/" + source + "/recall", Map.of("vehicleIds", List.of(vehicle)));
        eventually().until(() -> workEndsAt(target) != null);
        assertThat(current(vehicle)).isEqualTo(target);
    }

    @Test
    void followUpCanBeCancelledReplacedAndEndsWithItsMission() {
        Client player = player();
        long station = station(player);
        long vehicle = vehicle(player, station);
        long helper = vehicle(player, station);
        long source = mission(player, 60, 100);
        long first = mission(player, 60, 100);
        long second = mission(player, 1, 100);
        player.alarm(source, vehicle);
        eventually().until(vehicleStatus(vehicle), s -> s == 4);

        player.followUp(first, vehicle);
        player.followUp(second, vehicle);
        assertThat(next(vehicle)).isEqualTo(second);
        assertThat(present(missionView(player, first), "withEnroute")).isZero();

        player.followUp(first, vehicle);
        assertThat(player.post("/api/v1/missions/" + first + "/recall", Map.of("vehicleIds", List.of(vehicle)))
                .status()).isEqualTo(204);
        assertThat(next(vehicle)).isNull();
        assertThat(current(vehicle)).isEqualTo(source);
        assertThat(present(missionView(player, first), "withEnroute")).isZero();

        player.followUp(second, vehicle);
        player.alarm(second, helper);
        eventually().until(() -> missionState(second).equals("DONE"));
        assertThat(next(vehicle)).isNull();
        assertThat(current(vehicle)).isEqualTo(source);
    }

    @Test
    void returnsHomeWhenTheFollowUpIsNoLongerReachable() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long source = mission(player, 60, 100);
        long target = mission(player, 60, 100);
        player.alarm(source, vehicle);
        eventually().until(vehicleStatus(vehicle), s -> s == 4);
        player.followUp(target, vehicle);
        // Beendet, ohne dass das Fahrzeug davon erfährt.
        db.sql("UPDATE missions SET state = 'EXPIRED' WHERE id = :id").param("id", target).update();

        player.post("/api/v1/missions/" + source + "/recall", Map.of("vehicleIds", List.of(vehicle)));

        eventually().until(vehicleStatus(vehicle), s -> s == 2);
        assertThat(next(vehicle)).isNull();
    }

    @Test
    void redirectAndFollowUpExcludeEachOther() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 30, 100);
        assertThat(player.post("/api/v1/missions/" + mission + "/alarm",
                Map.of("vehicleIds", List.of(vehicle), "redirect", true, "followUp", true)).status()).isEqualTo(400);
        // Ein freies Fahrzeug fährt sofort.
        assertThat(player.followUp(mission, vehicle).body().get("alarmed")).hasSize(1);
    }

    private static int present(JsonNode mission, String field) {
        return mission.get(field).get(0).get("present").asInt();
    }

    private Long current(long vehicle) {
        return db.sql("SELECT coalesce(current_mission_id, 0) FROM vehicles WHERE id = :id").param("id", vehicle)
                .query(Long.class).single();
    }

    private Long next(long vehicle) {
        long id = db.sql("SELECT coalesce(next_mission_id, 0) FROM vehicles WHERE id = :id").param("id", vehicle)
                .query(Long.class).single();
        return id == 0 ? null : id;
    }
}
