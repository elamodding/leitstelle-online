package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.missions.ControlTalks;
import de.leitstellelive.missions.SituationReports;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Lagemeldungen, die das Leitstellengebäude selbst annimmt. */
class ControlTalkTest extends AllianceFixtures {

    @Autowired
    SituationReports reports;
    @Autowired
    ControlTalks talks;

    @AfterEach
    void restore() {
        settings.set("radio.controlShare", 0.5);
    }

    private void center(Client player) {
        for (int i = value("SELECT count(*) FROM buildings WHERE user_id = :id", player.id, Integer.class); i < 3; i++) {
            building(player, "rettungswache", "Wache " + i);
        }
        ok(player.post("/api/v1/buildings", Map.of("type", "leitstelle", "name", "ILS Mitte", "lat", BERLIN.lat(), "lon", BERLIN.lon(),
                "control", "IRLS")));
    }

    private long arrived(Client player, long mission) {
        long vehicle = vehicle(player, station(player));
        travelMillis = 200;
        ok(player.alarm(mission, vehicle));
        eventually().until(vehicleStatus(vehicle), s -> s == 4);
        return vehicle;
    }

    private List<JsonNode> spoken(Client player) {
        List<JsonNode> result = new ArrayList<>();
        player.get("/api/v1/state").body().get("radio").forEach(m -> {
            if (m.get("text").asText().matches("(?s).*([Kk]ommen|, Ende)\\.")) {
                result.add(0, m);
            }
        });
        return result;
    }

    @Test
    void theControlCenterTakesTheWholeReport() {
        settings.set("radio.controlShare", 1);
        Client player = rich();
        center(player);
        long mission = mission(player, 600, 100);
        long vehicle = arrived(player, mission);
        String callsign = value("SELECT callsign FROM vehicles WHERE id = :id", vehicle, String.class);

        assertThat(reports.announce(vehicle)).as("später folgt die zweite Meldung").isNotNull();
        long talk = value("SELECT id FROM radio_talks WHERE mission_id = :id", mission, Long.class);
        assertThat(reports.announce(vehicle)).as("nur ein Gespräch zur Zeit").isNull();
        for (int i = 0; i < 6; i++) {
            talks.run(talk);
        }
        List<JsonNode> lines = spoken(player);
        assertThat(lines).hasSizeGreaterThanOrEqualTo(5);
        assertThat(lines).filteredOn(l -> l.get("control").asBoolean()).hasSize(2);
        assertThat(lines.get(0).get("text").asText()).isEqualTo("Leitstelle von " + callsign + ", kommen.");
        assertThat(lines.get(1).get("text").asText()).isEqualTo("Hier Leitstelle, kommen.");
        assertThat(lines.get(2).get("text").asText()).startsWith("Wir mit Lagemeldung: ").doesNotContain("{");
        assertThat(lines.get(3).get("text").asText()).startsWith("So verstanden, Sie mit Lagemeldung: ");
        assertThat(lines.get(4).get("text").asText()).isEqualTo("Das ist so richtig, " + callsign + ", Ende.");
        assertThat(missionView(player, mission).get("reports").toString()).contains(callsign + ": ");
        assertThat(db.sql("SELECT count(*) FROM radio_talks WHERE id = :id").param("id", talk).query(Integer.class).single()).isZero();
        assertThat(lines).as("der Spieler muss nichts annehmen").noneMatch(l -> l.has("request"));
    }

    @Test
    void withoutTheBuildingThePlayerAnswersAlone() {
        settings.set("radio.controlShare", 1);
        Client player = rich();
        ok(put(player, "/api/v1/me/settings", Map.of("situationReports", true)));
        long vehicle = arrived(player, mission(player, 600, 100));
        reports.announce(vehicle);
        assertThat(value("SELECT count(*) FROM radio_talks WHERE user_id = :id", player.id, Integer.class)).isZero();
        assertThat(value("SELECT count(*) FROM radio_messages WHERE user_id = :id AND request IS NOT NULL", player.id, Integer.class)).isEqualTo(1);
    }
}
