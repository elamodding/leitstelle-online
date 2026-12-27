package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.missions.MissionGenerator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Es entstehen nur Einsätze, die der eigene Fuhrpark zusammen schafft. */
class FleetMissionTest extends StaffFixtures {

    @Autowired
    MissionGenerator generator;

    private List<String> possible(Client player) {
        return generator.possible(player.id).stream().map(MissionTemplate::key).toList();
    }

    /** Der Pkw-Brand braucht 1500 Liter, das HLF 10 bringt 1000 mit, das LF 10 noch einmal 1200. */
    @Test
    void waterOfAllVehiclesTogetherMustBeEnough() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "hlf-10");
        assertThat(possible(player)).contains("b1-boeschung").doesNotContain("b2-pkw", "b1-schuppen");

        long second = bought(player, station, "lf-10");
        assertThat(crew(second)).isEqualTo(3);
        assertThat(possible(player)).contains("b2-pkw", "b1-schuppen").doesNotContain("b3-wohnhaus");

        player.send("PUT", "/api/v1/vehicles/" + second + "/service", Map.of("outOfService", true), true);
        assertThat(possible(player)).as("außer Dienst").doesNotContain("b2-pkw");
    }

    @Test
    void breathingApparatusCountsOnlyWhereSomeoneIsTrained() {
        Client player = rich();
        long station = station(player);
        long vehicle = bought(player, station, "lf-20");
        assertThat(possible(player)).contains("b2-pkw");

        db.sql("UPDATE vehicles SET crew_trainings_json = '{\"agt\": 2}' WHERE id = :id").param("id", vehicle).update();
        assertThat(possible(player)).contains("b2-pkw");
        // Von den Freiwilligen kommt vielleicht nur ein Teil.
        db.sql("UPDATE personnel SET trainings_json = '[]' WHERE building_id = :id AND id NOT IN (SELECT id FROM "
                + "personnel WHERE building_id = :id ORDER BY id LIMIT 2)").param("id", station).update();
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        assertThat(possible(player)).doesNotContain("b2-pkw").contains("b1-boeschung");
        db.sql("UPDATE vehicles SET status = 4 WHERE id = :id").param("id", vehicle).update();
        assertThat(possible(player)).as("vor Ort steht die Zahl fest").contains("b2-pkw");
    }

    /** Auch das kleinste erste Fahrzeug einer Freiwilligen Feuerwehr bekommt Einsätze. */
    @Test
    void everyFirstVehicleGetsMissions() {
        Client player = rich();
        long station = station(player);
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        for (var type : catalog.vehicleTypes().stream().filter(t -> t.isStarter() && t.org().equals("fire")).toList()) {
            db.sql("DELETE FROM vehicles WHERE user_id = :id").param("id", player.id).update();
            bought(player, station, type.key());
            assertThat(possible(player)).as(type.key()).hasSizeGreaterThanOrEqualTo(5);
        }
    }

    @Test
    void theCommandCarNeedsItsSquad() {
        Client player = rich();
        long station = building(player, "thw-ortsverband", "OV");
        bought(player, station, "gkw");
        assertThat(player.buy(station, "mtw-tz").status()).isEqualTo(409);
        db.sql("UPDATE buildings SET extensions_json = '[\"tz1-zugtrupp\"]' WHERE id = :id").param("id", station).update();
        assertThat(player.buy(station, "mtw-tz").status()).isEqualTo(200);
    }

    /** Der Technische Zug bekommt eigene Einsätze, auch mit Freiwilligen, und rückt mit anderen Organisationen aus. */
    @Test
    void technicalPlatoonGetsItsOwnMissionsAndHelpsOthers() {
        Client player = rich();
        long station = building(player, "thw-ortsverband", "OV");
        db.sql("UPDATE buildings SET volunteer = true, extensions_json = '[\"tz1-notversorgung\", \"tz1-zugtrupp\"]' WHERE id = :id")
                .param("id", station).update();
        bought(player, station, "gkw");
        bought(player, station, "mzgw");
        assertThat(possible(player)).contains("thw-bg-torbogen", "thw-nv-wahllokal").doesNotContain("tz-scheune", "tz-fachberater");

        long command = bought(player, station, "mtw-tz");
        assertThat(possible(player)).as("Ohne Führungskraft bleibt der MTW TZ in Status 6").doesNotContain("tz-fachberater");
        personnel.grant(station, 1, List.of("thw-zugfuehrung"));
        db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", command).update();
        assertThat(possible(player)).contains("tz-scheune", "tz-fachberater", "thw-unt-deich").doesNotContain("h2-tiefgarage-thw", "tz2-tornado");

        bought(player, station(player), "lf-20");
        assertThat(possible(player)).contains("h2-tiefgarage-thw");
    }
}
