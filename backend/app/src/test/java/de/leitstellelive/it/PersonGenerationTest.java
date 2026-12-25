package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.missions.MissionDevelopment;
import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.routing.RoutingClient;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Welche Personen und Einsätze für einen Spieler entstehen. */
class PersonGenerationTest extends PersonFixtures {

    @Autowired
    MissionDevelopment development;
    @Autowired
    MissionGenerator generator;

    @Test
    void withoutAmbulanceThereAreNoPatients() {
        Client player = rich();
        vehicle(player, station(player));
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 1, 1, 10), PersonGroup.NONE);
        assertThat(persons(mission, "id")).isEmpty();
    }

    @Test
    void withoutDoctorAndHospitalNeitherIsDemanded() {
        Client player = rich();
        vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 1, 1, 10), PersonGroup.NONE);
        assertThat(persons(mission, "needs_doctor")).containsExactly("false");
        assertThat(persons(mission, "needs_transport")).containsExactly("false");
    }

    @Test
    void withoutPatrolCarThereAreNoPrisoners() {
        Client player = rich();
        building(player, "polizeirevier", "Revier");
        long mission = mission(player, NONE_REQUIRED, 600, 100, PersonGroup.NONE,
                new PersonGroup(1, 1, 1, null, null, 0, 0, 10));
        assertThat(persons(mission, "id")).isEmpty();
    }

    @Test
    void escalationAddsOnlyTheMissingPersons() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        vehicle(player, station, "rtw");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 0, 10), PersonGroup.NONE,
                List.of(new Escalation("rd-reizgas", 1.0, 3600)));
        List<String> before = persons(mission, "id");

        development.escalate(mission);

        // Zielvorlage: 2 bis 5 Patienten, der vorhandene zählt mit.
        assertThat(persons(mission, "id")).startsWith(before.get(0)).hasSizeBetween(2, 5);
    }

    @Test
    void escalationWithEnoughPersonsAddsNobody() {
        Client player = rich();
        vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 0, 10), PersonGroup.NONE,
                List.of(new Escalation("rd-bewusstlos", 1.0, 3600)));
        List<String> before = persons(mission, "id");

        development.escalate(mission);

        assertThat(value("SELECT previous_keyword FROM missions WHERE id = :id", mission, String.class))
                .isEqualTo("Testeinsatz");
        assertThat(persons(mission, "id")).isEqualTo(before);
    }

    @Test
    void finishedWorkIsNeitherEscalatedNorReinforced() {
        Client player = rich();
        vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 0, 10), PersonGroup.NONE,
                List.of(new Escalation("rd-reizgas", 1.0, 3600)));
        db.sql("UPDATE missions SET work_remaining_ms = 0, reinforcement_json = :json::jsonb WHERE id = :id")
                .param("json", "{\"probability\":1,\"text\":\"x\",\"requirements\":" + ONE_LF + ",\"credits\":1}")
                .param("id", mission).update();

        development.escalate(mission);
        assertThat(development.reinforce(mission)).isNull();

        assertThat(value("SELECT keyword FROM missions WHERE id = :id", mission, String.class))
                .isEqualTo("Testeinsatz");
        assertThat(value("SELECT escalates_to IS NULL FROM missions WHERE id = :id", mission, Boolean.class))
                .isTrue();
        assertThat(persons(mission, "id")).hasSize(1);
    }

    @Test
    void stationWithoutVehiclesGetsNoMissionsThatRevolveAroundPersons() {
        Client player = generatingPlayer();
        building(player, "rettungswache", "Wache");
        for (int i = 0; i < 10; i++) {
            generator.run(player.id);
        }
        assertThat(templateKeys(player)).isEmpty();
    }

    @Test
    void hospitalDoesNotRaiseTheMissionLimit() {
        Client player = generatingPlayer();
        vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        building(player, "krankenhaus", "Klinik");
        for (int i = 0; i < 25; i++) {
            generator.run(player.id);
        }
        assertThat(templateKeys(player)).hasSize(3);
    }

    @Test
    void everyThirdVehicleAllowsOneMoreMission() {
        Client player = generatingPlayer();
        long first = building(player, "rettungswache", "Wache");
        db.sql("UPDATE buildings SET level = 10 WHERE id = :id").param("id", first).update();
        for (int vehicles = 1; vehicles <= 6; vehicles++) {
            vehicle(player, first, "rtw");
            for (int i = 0; i < 12; i++) {
                generator.run(player.id);
            }
            assertThat(templateKeys(player)).as("%d Fahrzeuge", vehicles).hasSize(3 + vehicles / 3);
        }
        // Eine zweite Wache hat ihre eigene Grenze und nimmt der ersten nichts weg.
        long second = building(player, "rettungswache", "Zweite");
        vehicle(player, second, "rtw");
        for (int i = 0; i < 20; i++) {
            generator.run(player.id);
        }
        String count = "SELECT count(*) FROM missions WHERE building_id = :id";
        assertThat(value(count, first, Long.class)).isEqualTo(5);
        assertThat(value(count, second, Long.class)).isEqualTo(3);
    }

    @Test
    void hospitalAloneGeneratesNothing() {
        Client player = generatingPlayer();
        building(player, "krankenhaus", "Klinik");
        // Nur noch für Altbestände möglich: ein Krankenhaus ohne jede Wache.
        db.sql("DELETE FROM buildings WHERE user_id = :id AND name = 'Erste Wache'").param("id", player.id).update();
        assertThat(generator.run(player.id)).isNull();
    }

    @Test
    void patientTransfersAppearOnceAmbulanceStationAndHospitalExist() {
        Client player = generatingPlayer();
        vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        building(player, "krankenhaus", "Klinik");
        Set<String> seen = new HashSet<>();
        // Die beiden Krankentransporte haben zusammen rund ein Sechstel des Gewichts.
        for (int i = 0; i < 80; i++) {
            generator.run(player.id);
            seen.addAll(templateKeys(player));
            db.sql("DELETE FROM missions WHERE user_id = :id").param("id", player.id).update();
        }
        assertThat(seen).anyMatch(k -> k.startsWith("rd-"));
        assertThat(seen).anyMatch(k -> k.startsWith("kt-"));
    }

    private Client generatingPlayer() {
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
        Client player = rich();
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        return player;
    }

    private List<String> templateKeys(Client player) {
        return new ArrayList<>(db.sql("SELECT t.key FROM missions m JOIN mission_templates t ON t.id = "
                        + "m.template_id WHERE m.user_id = :id").param("id", player.id).query(String.class).list());
    }
}
