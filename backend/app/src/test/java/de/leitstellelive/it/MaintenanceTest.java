package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Wartung nach vielen Kilometern, Pannen auf der Anfahrt und einspringende Reservefahrzeuge. */
class MaintenanceTest extends AdminFixtures {

    private static final long LONG_DRIVE = 300_000;

    private Client player;
    private long station;
    private long car;

    @BeforeEach
    void ownStation() {
        settings.set("feature.maintenance", true);
        settings.set("feature.restock", false);
        player = rich();
        station = building(player, "feuerwache", "Wache");
        car = vehicle(player, station);
    }

    @AfterEach
    void usualTimes() {
        travelMillis = 100;
        settings.set("feature.restock", true);
        settings.set("maintenance.intervalKm", 1000);
        settings.set("maintenance.serviceMinutes", 10);
        settings.set("maintenance.repairMinutes", 10);
        settings.set("maintenance.strandedMinutes", 4);
    }

    private long metres(String column) {
        return value("SELECT " + column + " FROM vehicles WHERE id = :id", car, Long.class);
    }

    private JsonNode seen(long vehicle) {
        for (JsonNode v : player.get("/api/v1/state").body().get("vehicles")) {
            if (v.get("id").asLong() == vehicle) {
                return v;
            }
        }
        throw new AssertionError("Fahrzeug fehlt");
    }

    private void oneMission() {
        long mission = mission(player, ONE_LF, 1, 1000, PersonGroup.NONE, PersonGroup.NONE);
        ok(player.alarm(mission, car));
        eventually().until(() -> missionState(mission), "DONE"::equals);
    }

    @Test
    void everyTripCountsAndAfterTheIntervalItGoesToTheWorkshop() {
        oneMission();
        awaitStatus(car, 2);
        assertThat(metres("odometer_m")).as("hin und zurück").isEqualTo(2000);
        assertThat(seen(car).get("sinceService").asLong()).isEqualTo(2000);

        settings.set("maintenance.intervalKm", 3);
        settings.set("maintenance.serviceMinutes", 0.02);
        oneMission();
        eventually().until(() -> metres("serviced_m") == 4000);
        awaitStatus(car, 2);
        assertThat(seen(car).get("sinceService").asLong()).isZero();
    }

    @Test
    void serviceOnDemandAndAReserveOfTheSameStationStandsIn() {
        long reserve = vehicle(player, station);
        ok(player.send("PUT", "/api/v1/vehicles/" + reserve + "/reserve", Map.of("reserve", true), true));
        String service = "/api/v1/vehicles/" + car + "/service";
        assertThat(player.post(service, Map.of()).status()).as("noch nicht gefahren").isEqualTo(409);
        assertThat(rich().post(service, Map.of()).status()).as("fremdes Fahrzeug").isEqualTo(404);
        db.sql("UPDATE vehicles SET odometer_m = 5000 WHERE id = :id").param("id", car).update();

        ok(player.post(service, Map.of()));
        assertThat(status(car)).isEqualTo(6);
        assertThat(seen(car).at("/restock/work/0").asText()).isEqualTo("SERVICE");
        assertThat(seen(reserve).get("reserve").asBoolean()).isFalse();
        assertThat(seen(reserve).get("standsInFor").asLong()).isEqualTo(car);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + car + "/refits", Map.of("TEMPO", 5), true).status()).as("keine Fahrt aus der Werkstatt").isGreaterThanOrEqualTo(400);

        db.sql("UPDATE restocks SET ends_at = now() WHERE vehicle_id = :id").param("id", car).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'vehicle.restock' AND ref_id = :id").param("id", car).update();
        awaitStatus(car, 2);
        assertThat(seen(reserve).get("reserve").asBoolean()).as("danach wieder Reserve").isTrue();
        assertThat(seen(car).get("sinceService").asLong()).isZero();
    }

    @Test
    void aBreakdownLeavesTheMissionAndTheReserveTakesOver() {
        long reserve = vehicle(player, station);
        ok(player.send("PUT", "/api/v1/vehicles/" + reserve + "/reserve", Map.of("reserve", true), true));
        settings.set("maintenance.breakdownPercent", 100);
        settings.set("maintenance.strandedMinutes", 0.03);
        travelMillis = LONG_DRIVE;
        long mission = mission(player, ONE_LF, 1, 1000, PersonGroup.NONE, PersonGroup.NONE);
        ok(player.alarm(mission, car));
        settings.set("maintenance.breakdownPercent", 0);
        assertThat(db.sql("SELECT count(*) FROM jobs WHERE type = 'vehicle.breakdown' AND ref_id = :id AND run_at > now()").param("id", car).query(Integer.class).single()).isEqualTo(1);
        travelMillis = 100;
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'vehicle.breakdown' AND ref_id = :id").param("id", car).update();

        awaitStatus(car, 6);
        assertThat(value("SELECT current_mission_id IS NULL FROM vehicles WHERE id = :id", car, Boolean.class)).isTrue();
        eventually().until(() -> missionState(mission), "DONE"::equals);
        assertThat(db.sql("SELECT vehicle_id FROM mission_vehicles WHERE mission_id = :id AND state <> 'RELEASED' OR mission_id = :id AND vehicle_id = :reserve")
                .param("id", mission).param("reserve", reserve).query(Long.class).list()).contains(reserve);
        assertThat(db.sql("SELECT text FROM mission_reports WHERE mission_id = :id").param("id", mission).query(String.class).list())
                .anyMatch(t -> t.contains("liegen geblieben")).anyMatch(t -> t.contains("springt ein"));
        assertThat(db.sql("SELECT count(*) FROM radio_messages WHERE vehicle_id = :id AND status = 5").param("id", car).query(Integer.class).single()).isEqualTo(1);

        // Nach der Pannenhilfe fährt es heim und wird dort repariert, erst dann ist es wieder frei.
        eventually().until(() -> db.sql("SELECT count(*) FROM restocks r JOIN vehicles v ON v.id = r.vehicle_id WHERE v.id = :id AND NOT v.school_trip AND v.status = 6 AND r.ends_at > now()")
                .param("id", car).query(Integer.class).single() == 1);
        assertThat(seen(car).at("/restock/work/0").asText()).isEqualTo("REPAIR");
        assertThat(seen(reserve).get("standsInFor").asLong()).isEqualTo(car);
        ok(admin(de.leitstellelive.users.Role.ADMIN).post(ADMIN + "/vehicles/" + car + "/reset", Map.of()));
        assertThat(status(car)).isEqualTo(2);
        assertThat(seen(reserve).get("reserve").asBoolean()).isTrue();
    }

    @Test
    void shortDrivesAndASwitchedOffRuleNeverBreakDown() {
        settings.set("maintenance.breakdownPercent", 100);
        oneMission();
        awaitStatus(car, 2);
        settings.set("feature.maintenance", false);
        travelMillis = LONG_DRIVE;
        ok(player.alarm(mission(player, ONE_LF, 1, 1000, PersonGroup.NONE, PersonGroup.NONE), car));
        assertThat(db.sql("SELECT type FROM jobs WHERE type = 'vehicle.breakdown' AND ref_id = :id").param("id", car).query(String.class).list()).isEqualTo(List.of());
    }
}
