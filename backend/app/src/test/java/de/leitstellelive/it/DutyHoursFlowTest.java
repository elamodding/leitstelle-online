package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.staff.ShiftService;
import de.leitstellelive.users.Role;
import de.leitstellelive.core.Json;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Dienstzeiten im laufenden Spiel. Alle Zeiten liegen Stunden von jetzt entfernt, damit die Uhr nicht dazwischenfunkt. */
class DutyHoursFlowTest extends AdminFixtures {

    private static final List<Integer> DAILY = List.of(1, 2, 3, 4, 5, 6, 7);

    @Autowired
    ShiftService shifts;
    @Autowired
    Json json;

    private static String in(int hours) {
        return ZonedDateTime.now(ZoneId.of("Europe/Berlin")).plusHours(hours).format(DateTimeFormatter.ofPattern("HH:mm"));
    }

    private static Map<String, Object> hours(String from, String to) {
        return Map.of("days", DAILY.stream().map(d -> Map.of("day", d, "from", from, "to", to)).toList());
    }

    private static Map<String, Object> off() {
        return hours(in(3), in(6));
    }

    private static Map<String, Object> on() {
        return hours(in(-3), in(6));
    }

    private JsonNode duty(Client player, long vehicle, Map<String, Object> body) {
        Response response = player.send("PUT", "/api/v1/vehicles/" + vehicle + "/duty", body, true);
        ok(response);
        return response.body();
    }

    private int fms(long vehicle) {
        return db.sql("SELECT status FROM vehicles WHERE id = :id").param("id", vehicle).query(Integer.class).single();
    }

    private long jobs(long vehicle) {
        return db.sql("SELECT count(*) FROM jobs WHERE type = 'vehicle.duty' AND ref_id = :id").param("id", vehicle)
                .query(Long.class).single();
    }

    @Test
    void offDutyVehiclesCannotBeAlarmed() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 30, 100);

        JsonNode changed = duty(player, vehicle, off()).get(0);
        assertThat(changed.get("offDuty").asBoolean()).isTrue();
        assertThat(changed.get("duty").get("days").get(6).get("from").asText()).isEqualTo(in(3));
        assertThat(fms(vehicle)).isEqualTo(6);
        assertThat(jobs(vehicle)).isEqualTo(1);
        assertThat(player.alarm(mission, vehicle).body().get("rejected")).hasSize(1);

        duty(player, vehicle, on());
        assertThat(fms(vehicle)).isEqualTo(2);
        assertThat(jobs(vehicle)).isEqualTo(1);

        duty(player, vehicle, off());
        assertThat(duty(player, vehicle, Map.of()).get(0).has("duty")).isFalse();
        assertThat(fms(vehicle)).isEqualTo(2);
        assertThat(jobs(vehicle)).isZero();
        assertThat(player.alarm(mission, vehicle).body().get("alarmed")).hasSize(1);
    }

    @Test
    void vehicleFinishesItsMissionButTakesNoNewOnes() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long source = mission(player, 60, 100);
        long other = mission(player, 60, 100);
        player.alarm(source, vehicle);
        eventually().until(vehicleStatus(vehicle), s -> s == 4);

        duty(player, vehicle, off());
        assertThat(fms(vehicle)).isEqualTo(4);
        assertThat(player.followUp(other, vehicle).body().get("rejected")).hasSize(1);

        player.post("/api/v1/missions/" + source + "/recall", Map.of("vehicleIds", List.of(vehicle)));
        eventually().until(vehicleStatus(vehicle), s -> s == 6);
    }

    /** Vor Dienstschluss vorgemerkt ist zugesagt. */
    @Test
    void queuedMissionsAreStillDone() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long source = mission(player, 60, 100);
        long queued = mission(player, 60, 100);
        player.alarm(source, vehicle);
        eventually().until(vehicleStatus(vehicle), s -> s == 4);
        assertThat(player.followUp(queued, vehicle).body().get("queued")).hasSize(1);
        duty(player, vehicle, off());

        player.post("/api/v1/missions/" + source + "/recall", Map.of("vehicleIds", List.of(vehicle)));
        eventually().until(() -> db.sql("SELECT status = 4 AND current_mission_id = :m FROM vehicles WHERE id = :id")
                .param("m", queued).param("id", vehicle).query(Boolean.class).optional().orElse(false));

        player.post("/api/v1/missions/" + queued + "/recall", Map.of("vehicleIds", List.of(vehicle)));
        eventually().until(vehicleStatus(vehicle), s -> s == 6);
    }

    /** Beginn und Ende kommen von selbst, auch wenn der geplante Wechsel verloren ging. */
    @Test
    void theClockChangesTheStatus() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        duty(player, vehicle, off());
        db.sql("UPDATE vehicles SET duty_json = :duty::jsonb WHERE id = :id").param("duty", json.write(on()))
                .param("id", vehicle).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'vehicle.duty' AND ref_id = :id").param("id", vehicle).update();
        eventually().until(vehicleStatus(vehicle), s -> s == 2);
        eventually().until(() -> jobs(vehicle) == 1);

        db.sql("UPDATE vehicles SET duty_json = :duty::jsonb WHERE id = :id").param("duty", json.write(off()))
                .param("id", vehicle).update();
        db.sql("DELETE FROM jobs WHERE type = 'vehicle.duty' AND ref_id = :id").param("id", vehicle).update();
        shifts.settle();
        assertThat(fms(vehicle)).isEqualTo(6);
        assertThat(jobs(vehicle)).isEqualTo(1);
    }

    @Test
    void oneSettingForAllOfTheSameType() {
        Client player = player();
        long station = station(player);
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        Client stranger = player();
        long foreign = vehicle(stranger, station(stranger));

        assertThat(duty(player, first, Map.of("days", off().get("days"), "scope", "ALL"))).hasSize(2);

        assertThat(fms(second)).isEqualTo(6);
        assertThat(fms(foreign)).isEqualTo(2);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + foreign + "/duty", off(), true).status()).isEqualTo(404);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + first + "/duty",
                Map.of("days", List.of()), true).status()).isEqualTo(400);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + first + "/duty",
                hours("25:00", "06:00"), true).status()).isEqualTo(400);
    }

    @Test
    void theTeamCanChangeItToo() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        Client admin = admin(Role.ADMIN);
        ok(admin.send("PUT", ADMIN + "/vehicles/" + vehicle + "/duty", off(), true));
        assertThat(fms(vehicle)).isEqualTo(6);
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE action = 'Dienstzeit geändert' AND target_id = :id")
                .param("id", String.valueOf(player.id)).query(Long.class).single()).isEqualTo(1);
    }
}
