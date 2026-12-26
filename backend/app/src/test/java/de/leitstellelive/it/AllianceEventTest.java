package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.missions.AllianceEvents;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.users.Role;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Verbandsevents: In einem Umkreis entstehen eine Zeit lang Einsätze für den ganzen Verbund. */
class AllianceEventTest extends AdminFixtures {

    private static final String PATH = "/api/v1/alliance/events";
    @Autowired
    private AllianceEvents allianceEvents;

    @BeforeEach
    void rareMissions() {
        // Den Takt gibt der Test vor, von selbst entsteht nur der erste Einsatz.
        settings.set("alliance.eventIntervalSeconds", 3600);
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Feldweg", 5));
    }

    @AfterEach
    void restoreEventSettings() {
        settings.set("alliance.eventIntervalSeconds", 60);
        settings.set("alliance.eventCooldownHours", 12);
        settings.set("alliance.eventMaxOpen", 60);
        settings.set("alliance.eventLeftoverMinutes", 60);
    }

    private static Map<String, Object> plan(int minutes, int radius, long price) {
        return Map.of("name", "Sturmnacht", "lat", 52.52, "lon", 13.4, "radius", radius, "minutes", minutes, "price", price);
    }

    private Client leaderWithMoney() {
        Client leader = alliance(2).get(0);
        db.sql("UPDATE alliances SET treasury = 100000 WHERE id = :id").param("id", allianceOf(leader)).update();
        return leader;
    }

    private long begin(Client leader) {
        Response started = leader.post(PATH, plan(60, 8000, 30_000));
        ok(started);
        return started.body().at("/running/event/id").asLong();
    }

    private long missions(long event) {
        return value("SELECT count(*) FROM missions WHERE alliance_event_id = :id", event, Long.class);
    }

    @Test
    void missionsAppearInTheRegionAndBelongToEveryone() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        db.sql("UPDATE alliances SET treasury = 100000 WHERE id = :id").param("id", allianceOf(leader)).update();
        long event = begin(leader);
        assertThat(treasury(allianceOf(leader))).isEqualTo(70_000);
        eventually().until(() -> missions(event) >= 1);
        allianceEvents.run(event);
        assertThat(missions(event)).isEqualTo(2);
        assertThat(value("SELECT count(*) FROM missions m JOIN alliance_events e ON e.id = m.alliance_event_id WHERE e.id = :id AND m.special = 'ALLIANCE_EVENT' "
                + "AND m.bonus_credits > 0 AND ST_DWithin(m.geom, ST_SetSRID(ST_MakePoint(e.lon, e.lat), 4326)::geography, 8100)", event, Long.class)).isEqualTo(2);

        JsonNode seen = state(members.get(1));
        assertThat(seen.at("/alliance/event/name").asText()).isEqualTo("Sturmnacht");
        assertThat(seen.get("missions").findValuesAsText("special")).filteredOn("ALLIANCE_EVENT"::equals).hasSize(2);
        assertThat(state(leader).at("/alliance/majorAvailableAt").isMissingNode() || state(leader).at("/alliance/majorAvailableAt").isNull())
                .as("zählt nicht als Großlage").isTrue();
        long mission = value("SELECT min(id) FROM missions WHERE alliance_event_id = :id", event, Long.class);
        assertThat(leader.send("DELETE", "/api/v1/missions/" + mission + "/share", null, true).status()).as("bleibt freigegeben").isEqualTo(404);

        settings.set("alliance.eventMaxOpen", 2);
        allianceEvents.run(event);
        assertThat(missions(event)).as("Höchstzahl offener Einsätze").isEqualTo(2);
    }

    @Test
    void startingNeedsRightMoneyAndAFairPlan() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        assertThat(leader.post(PATH, plan(60, 8000, 30_000)).status()).as("leere Kasse").isEqualTo(409);
        db.sql("UPDATE alliances SET treasury = 100000 WHERE id = :id").param("id", allianceOf(leader)).update();
        assertThat(members.get(1).post(PATH, plan(60, 8000, 30_000)).status()).as("ohne Recht").isEqualTo(403);
        assertThat(leader.post(PATH, plan(60, 8000, 1)).status()).as("anderer Preis").isEqualTo(409);
        assertThat(leader.post(PATH, plan(121, 8000, 60_500)).status()).as("zu lang").isEqualTo(400);
        assertThat(leader.post(PATH, plan(60, 51_000, 30_000)).status()).as("zu groß").isEqualTo(400);
        assertThat(settled().post(PATH, plan(60, 8000, 30_000)).status()).as("ohne Verbund").isEqualTo(409);
        ok(rank(leader, members.get(1), "TRAINING"));
        begin(members.get(1));
        assertThat(leader.post(PATH, plan(60, 8000, 30_000)).status()).as("es läuft schon eines").isEqualTo(409);
        assertThat(treasury(allianceOf(leader))).isEqualTo(70_000);
    }

    @Test
    void endedEventsLeaveOnlyWhatSomeoneWorksOn() {
        Client leader = leaderWithMoney();
        long event = begin(leader);
        eventually().until(() -> missions(event) >= 1);
        allianceEvents.run(event);
        long busy = value("SELECT min(id) FROM missions WHERE alliance_event_id = :id", event, Long.class);
        db.sql("UPDATE missions SET work_ends_at = now() + interval '1 hour' WHERE id = :id").param("id", busy).update();
        ok(leader.send("DELETE", PATH + "/running", null, true));
        assertThat(allianceEvents.run(event)).as("erst nach der Frist").isNotNull();
        assertThat(value("SELECT count(*) FROM missions WHERE alliance_event_id = :id AND state = 'OPEN'", event, Long.class)).isEqualTo(2);
        settings.set("alliance.eventLeftoverMinutes", 0);
        assertThat(allianceEvents.run(event)).as("ein Einsatz läuft noch").isNotNull();
        assertThat(value("SELECT max(id) FROM missions WHERE alliance_event_id = :id AND state = 'OPEN'", event, Long.class)).isEqualTo(busy);
        db.sql("UPDATE missions SET work_ends_at = NULL WHERE id = :id").param("id", busy).update();
        assertThat(allianceEvents.run(event)).isNull();

        assertThat(leader.post(PATH, plan(60, 8000, 30_000)).status()).as("Pause").isEqualTo(409);
        assertThat(leader.get(PATH).body().get("availableAt").asText()).isNotEmpty();
        settings.set("alliance.eventCooldownHours", 0);
        begin(leader);
    }

    @Test
    void eventsEndByThemselvesAndTheTeamStartsThemForFree() {
        Client leader = alliance(1).get(0);
        long alliance = allianceOf(leader);
        Client admin = admin(Role.ADMIN);
        String path = ADMIN + "/alliances/" + alliance + "/events";
        Response started = admin.post(path, plan(30, 5000, 0));
        ok(started);
        long event = started.body().at("/running/event/id").asLong();
        assertThat(started.body().at("/running/event/byTeam").asBoolean()).isTrue();
        assertThat(treasury(alliance)).isZero();
        assertThat(state(leader).at("/alliance/event/starter").asText("")).as("wer vom Team, bleibt verborgen").isIn("", "null");
        assertThat(leader.get(PATH).body().at("/running/event/starterId").asText("")).isIn("", "null");
        eventually().until(() -> missions(event) >= 1);
        db.sql("UPDATE alliance_events SET ends_at = now() - interval '1 second' WHERE id = :id").param("id", event).update();
        assertThat(allianceEvents.run(event)).isNotNull();
        JsonNode after = leader.get(PATH).body();
        assertThat(after.path("running").isMissingNode() || after.get("running").isNull()).isTrue();
        assertThat(after.at("/past/0/counts/missions").asInt()).isEqualTo(1);
        ok(admin.post(path, plan(30, 5000, 0)));
        assertThat(admin.send("DELETE", path + "/running", null, true).status()).isEqualTo(200);
        assertThat(value("SELECT count(*) FROM admin_audit_log WHERE target_type = 'alliance' AND target_id = CAST(:id AS text) AND action LIKE 'Verbandsevent%'",
                alliance, Long.class)).isEqualTo(3);
        settings.set("feature.allianceEvents", false);
        assertThat(admin.post(path, plan(30, 5000, 0)).status()).as("abgeschaltet").isEqualTo(403);
        settings.set("feature.allianceEvents", true);
        ok(leader.send("DELETE", "/api/v1/alliance", null, true));
        assertThat(value("SELECT count(*) FROM alliance_events WHERE alliance_id = :id", alliance, Long.class)).isZero();
    }
}
