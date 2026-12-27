package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.vehicles.VehicleService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Funkrufnamen des THW, die sich alle Spieler teilen, und Alarmierung ohne Entfernungsgrenze. */
class ThwRadioTest extends AllianceFixtures {

    @Autowired
    VehicleService vehicleService;

    private long station(Client client, String place) {
        long id = building(client, "thw-ortsverband", "OV");
        db.sql("UPDATE buildings SET place = :place WHERE id = :id").param("place", place).param("id", id).update();
        return id;
    }

    private String callsign(long vehicle) {
        return value("SELECT callsign FROM vehicles WHERE id = :id", vehicle, String.class);
    }

    private List<String> buy(Client client, long station, String type, int count) {
        return java.util.stream.IntStream.range(0, count).mapToObj(i -> callsign(bought(client, station, type))).toList();
    }

    @Test
    void unitsAreNumberedLikeTheRegulationAndAcrossPlayers() {
        String place = uniqueName();
        Client first = rich();
        Client second = rich();
        long station = station(first, place);
        db.sql("UPDATE buildings SET bonus_slots = 20, extensions_json = '[\"tz1-zugtrupp\"]' WHERE id = :id").param("id", station).update();

        assertThat(buy(first, station, "gkw", 5)).containsExactly("Heros " + place + " 22/51", "Heros " + place + " 23/51",
                "Heros " + place + " 27/51", "Heros " + place + " 72/51", "Heros " + place + " 22/51-2");
        assertThat(buy(first, station, "mtw-tz", 1)).containsExactly("Heros " + place + " 21/10");
        assertThat(buy(second, station(second, place), "gkw", 1)).containsExactly("Heros " + place + " 2/22/51");
    }

    @Test
    void aTakenNameCannotBeChosen() {
        String place = uniqueName();
        Client player = rich();
        long station = station(player, place);
        long first = bought(player, station, "gkw");
        long second = bought(player, station, "gkw");
        String path = "/api/v1/vehicles/" + second;
        assertThat(player.send("PATCH", path, java.util.Map.of("callsign", callsign(first)), true).status()).isEqualTo(409);
        ok(player.send("PATCH", path, java.util.Map.of("callsign", callsign(second)), true));
        ok(player.send("PATCH", path, java.util.Map.of("callsign", "Dicker Brummer"), true));
    }

    @Test
    void someCitiesAlwaysNameTheStation() {
        Client player = rich();
        assertThat(buy(player, station(player, "Berlin"), "gkw", 1).get(0)).matches("Heros Berlin \\d\\d/22/51");
        assertThat(buy(player, station(player, "Köln"), "gkw", 1).get(0)).matches("Heros Köln \\d+/22/51");
    }

    @Test
    void oldNamesAreReplacedOnceButNotThoseChosenByThePlayer() {
        String place = uniqueName();
        Client player = rich();
        long station = station(player, place);
        long old = bought(player, station, "gkw");
        long own = bought(player, station, "gkw");
        db.sql("UPDATE buildings SET radio_number = NULL WHERE id = :id").param("id", station).update();
        db.sql("UPDATE vehicles SET callsign = 'Heros Alt 1/51-1' WHERE id = :id").param("id", old).update();
        db.sql("UPDATE vehicles SET callsign = 'Dicker Brummer' WHERE id = :id").param("id", own).update();

        vehicleService.run(null);

        assertThat(callsign(old)).isEqualTo("Heros " + place + " 22/51");
        assertThat(callsign(own)).isEqualTo("Dicker Brummer");
        db.sql("UPDATE vehicles SET callsign = 'Heros Alt 1/51-1' WHERE id = :id").param("id", old).update();
        vehicleService.run(null);
        assertThat(callsign(old)).isEqualTo("Heros Alt 1/51-1");
    }

    @Test
    void theThwHelpsAtAnyDistance() {
        Client player = settled();
        long gkw = bought(player, station(player, uniqueName()), "gkw");
        long engine = bought(player, home(player), "lf-20");
        long mission = mission(player, 30, 100);
        db.sql("UPDATE missions SET geom = ST_SetSRID(ST_MakePoint(11.58, 48.14), 4326) WHERE id = :id").param("id", mission).update();

        var result = player.alarm(mission, gkw, engine).body();

        assertThat(result.get("alarmed")).hasSize(1);
        assertThat(value("SELECT vehicle_id FROM mission_vehicles WHERE mission_id = :id", mission, Long.class)).isEqualTo(gkw);
    }
}
