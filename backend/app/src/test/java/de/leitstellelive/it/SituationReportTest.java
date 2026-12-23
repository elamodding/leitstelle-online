package de.leitstellelive.it;

import java.util.ArrayList;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.missions.SituationReports;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Lagemeldungen per Sprechwunsch und die Einstellungen dazu. */
class SituationReportTest extends AllianceFixtures {

    @Autowired
    SituationReports reports;

    private Client listener() {
        Client player = rich();
        ok(put(player, "/api/v1/me/settings", Map.of("situationReports", true)));
        return player;
    }

    private long arrived(Client player, long mission) {
        long vehicle = vehicle(player, station(player));
        travelMillis = 200;
        ok(player.alarm(mission, vehicle));
        eventually().until(vehicleStatus(vehicle), s -> s == 4);
        return vehicle;
    }

    private List<JsonNode> requests(Client player) {
        List<JsonNode> result = new ArrayList<>();
        player.get("/api/v1/state").body().get("radio").forEach(m -> {
            if (m.has("request")) {
                result.add(m);
            }
        });
        return result;
    }

    private boolean handled(long message) {
        return value("SELECT handled FROM radio_messages WHERE id = :id", message, Boolean.class);
    }

    private Response answer(Client player, long message) {
        return player.post("/api/v1/radio/" + message + "/answer", null);
    }

    private long jobs(long vehicle) {
        return value("SELECT count(*) FROM jobs WHERE type = 'mission.situation' AND ref_id = :id", vehicle, Long.class);
    }

    @Test
    void theCrewReportsAndTheTextArisesWithTheAnswer() {
        Client player = listener();
        long mission = mission(player, 600, 100);
        long vehicle = arrived(player, mission);
        assertThat(jobs(vehicle)).isEqualTo(1);

        assertThat(reports.announce(vehicle)).as("Zeit der zweiten Meldung").isNotNull();

        JsonNode request = requests(player).get(0);
        assertThat(request.get("request").asText()).isEqualTo("SITUATION");
        assertThat(request.get("status").asInt()).isEqualTo(5);
        assertThat(request.get("handled").asBoolean()).isFalse();
        assertThat(status(vehicle)).as("das Fahrzeug arbeitet weiter").isEqualTo(4);
        assertThat(reports.announce(vehicle)).as("kein zweiter, solange der erste offen ist").isNull();
        assertThat(requests(player)).hasSize(1);

        long id = request.get("id").asLong();
        assertThat(answer(player(), id).status()).isEqualTo(404);
        ok(answer(player, id));
        assertThat(answer(player, id).status()).isEqualTo(409);
        assertThat(handled(id)).isTrue();
        assertThat(requests(player)).as("erledigt, also nicht mehr offen").isEmpty();
        String callsign = request.get("callsign").asText();
        JsonNode view = missionView(player, mission);
        assertThat(view.get("reports").toString()).contains(callsign + ": ");
        assertThat(view.get("reports").toString()).doesNotContain("{ort}", "{kräfte}", "{anzahl}");

        assertThat(reports.announce(vehicle)).as("zu früh").isNull();
        db.sql("UPDATE radio_messages SET created_at = now() - interval '1 minute' WHERE id = :id").param("id", id)
                .update();
        assertThat(reports.announce(vehicle)).isNull();
        assertThat(requests(player).get(0).get("request").asText()).isEqualTo("PROGRESS");
    }

    @Test
    void anOpenReportExpiresWhenTheVehicleLeaves() {
        Client player = listener();
        long mission = mission(player, 600, 100);
        long vehicle = arrived(player, mission);
        reports.announce(vehicle);
        JsonNode request = requests(player).get(0);
        ok(player.recall(mission, vehicle));
        assertThat(handled(request.get("id").asLong())).isTrue();
        assertThat(answer(player, request.get("id").asLong()).status()).isEqualTo(409);
        assertThat(reports.announce(vehicle)).isNull();
    }

    @Test
    void withoutTheSettingNobodyAsks() {
        Client player = rich();
        long vehicle = arrived(player, mission(player, 600, 100));
        assertThat(jobs(vehicle)).isZero();
        assertThat(reports.announce(vehicle)).isNull();
        assertThat(requests(player)).isEmpty();
    }

    @Test
    void newPlayersChooseTheirStyleFirst() {
        Client player = player();
        JsonNode settings = player.get("/api/v1/state").body().at("/me/settings");
        assertThat(settings.get("setup").asBoolean()).isTrue();
        assertThat(settings.get("tutorial").asBoolean()).isTrue();
        assertThat(settings.get("calls").asText()).isEqualTo("SOME");
        assertThat(settings.get("situationReports").asBoolean()).isFalse();
        ok(put(player, "/api/v1/me/settings", Map.of("setup", false, "tutorial", true, "calls", "ALL",
                "situationReports", true)));
        settings = player.get("/api/v1/state").body().at("/me/settings");
        assertThat(settings.get("setup").asBoolean()).isFalse();
        assertThat(settings.get("calls").asText()).isEqualTo("ALL");
        assertThat(put(player, "/api/v1/me/settings", Map.of("calls", "VIELE")).status()).isEqualTo(400);
    }
}
