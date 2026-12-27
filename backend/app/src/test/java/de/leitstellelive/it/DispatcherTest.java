package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.missions.Dispatchers;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.staff.SalaryService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Leitstellengebäude: Einstellen, Ausbilden und die Arbeit, solange der Spieler nicht da ist. */
class DispatcherTest extends StaffFixtures {

    @Autowired
    Dispatchers dispatchers;
    @Autowired
    SalaryService salaries;
    @Autowired
    GameSettings settings;

    @AfterEach
    void restore() {
        settings.set("feature.dispatchCenter", true);
        settings.set("dispatch.intervalMinutes", 10);
    }

    private long center(Client player) {
        for (int i = value("SELECT count(*) FROM buildings WHERE user_id = :id", player.id, Integer.class); i < 3; i++) {
            building(player, "rettungswache", "Wache " + i);
        }
        Response built = player.post("/api/v1/buildings", Map.of("type", "leitstelle", "name", "ILS Mitte",
                "lat", BERLIN.lat(), "lon", BERLIN.lon(), "control", "IRLS"));
        assertThat(built.status()).as("%s", built.body()).isEqualTo(200);
        assertThat(built.body().get("control").get("kind").asText()).isEqualTo("IRLS");
        return built.body().get("id").asLong();
    }

    private Response hire(Client player, long center) {
        return player.post("/api/v1/buildings/" + center + "/dispatchers", null);
    }

    /** Fertig ausgebildet, der Spieler ist seit einer Stunde weg. */
    private void readyAndAway(Client player) {
        db.sql("UPDATE dispatchers SET trained_at = now() - interval '1 minute' WHERE building_id IN "
                + "(SELECT id FROM buildings WHERE user_id = :id)").param("id", player.id).update();
        away(player, "1 hour");
        db.sql("DELETE FROM jobs WHERE type IN ('mission.dispatch', 'mission.generate') AND ref_id = :id").param("id", player.id).update();
    }

    private void away(Client player, String time) {
        db.sql("UPDATE users SET last_seen = now() - CAST(:time AS interval) WHERE id = :id").param("time", time)
                .param("id", player.id).update();
    }

    private String dispatcherOf(long mission) {
        return db.sql("SELECT coalesce(dispatcher, '') FROM missions WHERE id = :id").param("id", mission).query(String.class).single();
    }

    @Test
    void eachCenterTrainsUpToFive() {
        Client player = rich();
        long center = center(player);

        long before = credits(player);
        Response hired = hire(player, center);
        assertThat(hired.status()).as("%s", hired.body()).isEqualTo(200);
        JsonNode person = hired.body().get("control").get("dispatchers").get(0);
        assertThat(person.get("name").asText()).isNotBlank();
        assertThat(Duration.between(Instant.now(), Instant.parse(person.get("trainedAt").asText())).toMinutes())
                .isCloseTo(360, within(2L));
        assertThat(credits(player)).isEqualTo(before - 5000);
        for (int i = 0; i < 4; i++) {
            assertThat(hire(player, center).status()).isEqualTo(200);
        }
        assertThat(hire(player, center).status()).isEqualTo(409);

        Client stranger = rich();
        assertThat(hire(stranger, center).status()).isEqualTo(404);
        String path = "/api/v1/buildings/" + center;
        assertThat(stranger.send("DELETE", path + "/dispatchers/" + person.get("id"), null, true).status()).isEqualTo(404);
        Response left = player.send("DELETE", path + "/dispatchers/" + person.get("id"), null, true);
        assertThat(left.body().get("control").get("dispatchers")).hasSize(4);
        assertThat(player.send("PUT", path + "/control", Map.of("kind", "ILS"), true).body().get("control").get("kind").asText())
                .isEqualTo("ILS");
        assertThat(player.send("PUT", path + "/control", Map.of("kind", "XY"), true).status()).isEqualTo(400);
        assertThat(hire(player, value("SELECT min(id) FROM buildings WHERE user_id = :id", player.id, Long.class)).status())
                .as("nicht in einer Wache").isEqualTo(404);
    }

    /** Dieselbe Leitstelle, nur in der Berufsfeuerwehr statt im eigenen Gebäude. */
    @Test
    void aFireStationCanHostTheCenter() {
        Client player = rich();
        long station = station(player);
        String path = "/api/v1/buildings/" + station;
        Map<String, Object> ils = Map.of("key", "ils");
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        assertThat(player.post(path + "/extensions", ils).status()).as("nur hauptamtlich").isEqualTo(409);
        db.sql("UPDATE buildings SET volunteer = false WHERE id = :id").param("id", station).update();
        assertThat(hire(player, station).status()).isEqualTo(404);

        Response built = player.post(path + "/extensions", ils);
        assertThat(built.status()).as("%s", built.body()).isEqualTo(200);
        assertThat(built.body().get("control").get("kind").asText()).isEqualTo("ILS");
        assertThat(player.send("PUT", path + "/control", Map.of("kind", "IRLS"), true).body().get("control").get("kind").asText())
                .isEqualTo("IRLS");
        assertThat(player.send("PUT", path + "/staffing", Map.of("volunteer", true), true).status()).isEqualTo(409);

        long second = building(player, "feuerwache", "Zweite");
        building(player, "rettungswache", "Dritte");
        Response again = player.post("/api/v1/buildings/" + second + "/extensions", ils);
        assertThat(again.status()).as("so viele Leitstellen, wie man will").isEqualTo(200);
        for (int i = 0; i < 3; i++) {
            assertThat(post(player, "leitstelle", "Eigene " + i).status()).isEqualTo(200);
        }

        vehicle(player, station);
        assertThat(hire(player, station).status()).isEqualTo(200);
        long mission = mission(player, 600, 1000);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isNotEmpty();
    }

    @Test
    void theyWorkOnlyWhileThePlayerIsAway() {
        Client player = rich();
        long lf = vehicle(player, station(player));
        hire(player, center(player));
        long mission = mission(player, 1, 1000);
        readyAndAway(player);

        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        assertThat(dispatchers.run(player.id)).isAfter(Instant.now().plusSeconds(200));
        assertThat(dispatcherOf(mission)).isEmpty();

        away(player, "20 days");
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).as("nach zwei Wochen ist Schluss").isEmpty();

        away(player, "1 hour");
        settings.set("feature.dispatchCenter", false);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isEmpty();

        settings.set("feature.dispatchCenter", true);
        long before = credits(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isNotEmpty();
        eventually().until(() -> missionState(mission).equals("DONE"));
        assertThat(credits(player)).as("halbe Vergütung").isEqualTo(before + 500);
        assertThat(value("SELECT sum(handled) FROM dispatchers d JOIN buildings b ON b.id = d.building_id WHERE b.user_id = :id",
                player.id, Integer.class)).isEqualTo(1);
        JsonNode log = player.get("/api/v1/dispatched").body();
        assertThat(log).hasSize(1);
        assertThat(log.get(0).get("credits").asLong()).isEqualTo(500);
        assertThat(lf).isPositive();
    }

    @Test
    void fiveMissionsADayPerDispatcher() {
        Client player = rich();
        vehicle(player, station(player));
        hire(player, center(player));
        settings.set("dispatch.intervalMinutes", 0);
        readyAndAway(player);
        db.sql("UPDATE dispatchers SET shift_day = (now() AT TIME ZONE 'Europe/Berlin')::date, handled = 5 WHERE building_id IN "
                + "(SELECT id FROM buildings WHERE user_id = :id)").param("id", player.id).update();
        long mission = mission(player, 600, 1000);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).as("für heute fertig").isEmpty();

        db.sql("UPDATE dispatchers SET shift_day = shift_day - 1 WHERE building_id IN "
                + "(SELECT id FROM buildings WHERE user_id = :id)").param("id", player.id).update();
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).as("am nächsten Tag wieder").isNotEmpty();
        assertThat(value("SELECT max(handled) FROM dispatchers d JOIN buildings b ON b.id = d.building_id WHERE b.user_id = :id",
                player.id, Integer.class)).isEqualTo(1);
    }

    @Test
    void theySkipWhatTheFleetCannotCoverAndSendNoMoreThanNeeded() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        vehicle(player, station);
        vehicle(player, station);
        hire(player, center(player));
        long tooBig = mission(player, "[{\"type\": \"vehicle\", \"role\": \"DLK\", \"count\": 3}]", 600, 1000, List.of(), List.of());
        long fits = mission(player, 600, 1000);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(tooBig)).isEmpty();
        assertThat(dispatcherOf(fits)).isNotEmpty();
        assertThat(value("SELECT count(*) FROM vehicles WHERE current_mission_id = :id", fits, Integer.class)).isEqualTo(1);
        assertThat(missionView(player, fits).get("dispatcher").asText()).isNotBlank();
    }

    @Test
    void patientsAreBroughtToTheHospitalForHalfTheCredits() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Rettungswache"), "rtw");
        building(player, "krankenhaus", "Klinik");
        hire(player, center(player));
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        readyAndAway(player);
        long before = credits(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isNotEmpty();
        awaitStatus(rtw, 5);
        away(player, "1 hour");
        dispatchers.run(player.id);
        eventually().until(() -> missionState(mission).equals("DONE") && state(mission).equals("ADMITTED"));
        assertThat(credits(player)).as("je zur Hälfte: Einsatz 1000, Transport 345").isEqualTo(before + 500 + 173);
    }

    @Test
    void withoutWaitingMissionsANewOneIsCreated() {
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
        Client player = rich();
        vehicle(player, station(player));
        vehicle(player, building(player, "feuerwache", "Zweite"), "dlk-23");
        hire(player, center(player));
        readyAndAway(player);
        for (int i = 0; i < 20 && player.get("/api/v1/dispatched").body().isEmpty(); i++) {
            away(player, "1 hour");
            dispatchers.run(player.id);
        }
        assertThat(player.get("/api/v1/dispatched").body()).hasSize(1);
        long mission = value("SELECT max(id) FROM missions WHERE user_id = :id AND dispatched_at IS NOT NULL", player.id, Long.class);
        assertThat(value("SELECT call_state IS NULL FROM missions WHERE id = :id", mission, Boolean.class)).isTrue();
        assertThat(value("SELECT count(*) FROM vehicles WHERE current_mission_id = :id", mission, Integer.class)).isPositive();
    }

    @Test
    void theirSalaryIsDueWhenTheyWorked() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "tsf-w");
        hire(player, center(player));
        hire(player, value("SELECT max(id) FROM buildings WHERE user_id = :id", player.id, Long.class));
        away(player, "3 hours");
        long before = credits(player);
        salaries.run(player.id);
        assertThat(credits(player)).as("niemand hat gearbeitet").isEqualTo(before);

        long mission = mission(player, 600, 1000);
        db.sql("UPDATE missions SET dispatched_at = now(), dispatcher = 'Test' WHERE id = :id").param("id", mission).update();
        salaries.run(player.id);
        assertThat(credits(player)).as("nur die Disponenten").isEqualTo(before - 2 * 10);
    }

    @Test
    void callsAreClassifiedCorrectlyButOnlyIfSomeoneSetsOut() {
        settings.set("dispatch.intervalMinutes", 0);
        Client player = rich();
        vehicle(player, station(player));
        hire(player, center(player));
        var truth = template("b1-muellbehaelter");
        long mission = missions.create(player.id, truth, SCENE, "Teststraße 1", List.of(template("b2-pkw"), truth));
        String state = "SELECT call_state FROM missions WHERE id = :id";
        readyAndAway(player);
        db.sql("UPDATE users SET game_speed = 0 WHERE id = :id").param("id", player.id).update();

        FakeRouting.Routes reachable = routing.routes;
        routing.routes = (from, to) -> Optional.empty();
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isEmpty();
        assertThat(value(state, mission, String.class)).as("niemand kommt hin").isEqualTo("RINGING");

        routing.routes = reachable;
        long credits = value("SELECT credits FROM missions WHERE id = :id", mission, Long.class);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isNotEmpty();
        assertThat(value(state, mission, String.class)).isNotEqualTo("RINGING");
        assertThat(value("SELECT credits FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(Math.round(credits / 2.0));
    }

    private MissionTemplate template(String key) {
        return catalog.missionTemplates().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
    }

    @Test
    void replacingStaffDoesNotRaiseTheDailyLimit() {
        Client player = rich();
        vehicle(player, station(player));
        hire(player, center(player));
        settings.set("dispatch.intervalMinutes", 0);
        for (int i = 0; i < 25; i++) {
            long done = mission(player, 600, 100);
            db.sql("UPDATE missions SET state = 'DONE', dispatched_at = now(), dispatcher = 'Früher' WHERE id = :id").param("id", done).update();
        }
        long mission = mission(player, 600, 1000);
        readyAndAway(player);
        assertThat(dispatchers.run(player.id)).isAfter(Instant.now().plusSeconds(30));
        assertThat(dispatcherOf(mission)).isEmpty();
    }

    @Test
    void withoutACoverableMissionTheJobWaits() {
        Client player = rich();
        vehicle(player, station(player));
        hire(player, center(player));
        settings.set("dispatch.intervalMinutes", 0);
        db.sql("UPDATE users SET game_speed = 0 WHERE id = :id").param("id", player.id).update();
        readyAndAway(player);
        assertThat(dispatchers.run(player.id)).isAfter(Instant.now().plusSeconds(100));
        assertThat(value("SELECT count(*) FROM missions WHERE user_id = :id", player.id, Integer.class)).as("pausiert").isZero();
    }

    @Test
    void theyFinishWhatThePlayerBegan() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        hire(player, center(player));
        long begun = mission(player, "[{\"type\": \"vehicle\", \"role\": \"LF\", \"count\": 2}]", 600, 1000, List.of(), List.of());
        long enough = mission(player, 600, 1000);
        player.alarm(begun, first);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(begun)).isNotEmpty();
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", second, Long.class)).isEqualTo(begun);
        assertThat(dispatcherOf(enough)).as("niemand mehr frei").isEmpty();
    }

    @Test
    void requestsOfThePlayersOwnMissionsAreAnsweredForFullCredits() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Rettungswache"), "rtw");
        building(player, "krankenhaus", "Klinik");
        hire(player, center(player));
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);
        readyAndAway(player);
        db.sql("UPDATE users SET game_speed = 0 WHERE id = :id").param("id", player.id).update();
        long before = credits(player);
        dispatchers.run(player.id);
        eventually().until(() -> missionState(mission).equals("DONE") && state(mission).equals("ADMITTED"));
        assertThat(dispatcherOf(mission)).isEmpty();
        assertThat(credits(player)).isGreaterThanOrEqualTo(before + 1000);
    }

    @Test
    void manyHopelessMissionsDoNotStopThem() {
        Client player = rich();
        vehicle(player, station(player));
        hire(player, center(player));
        for (int i = 0; i < 25; i++) {
            mission(player, "[{\"type\": \"vehicle\", \"role\": \"DLK\", \"count\": 3}]", 600, 1000, List.of(), List.of());
        }
        long fits = mission(player, 600, 1000);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(fits)).isNotEmpty();
    }

    private Response assign(Client player, Long center, Long... stations) {
        Map<String, Object> body = new java.util.HashMap<>(Map.of("stations", List.of(stations)));
        body.put("centerId", center);
        return player.send("PUT", "/api/v1/stations/center", body, true);
    }

    /** Jede Leitstelle disponiert nur ihre Wachen. */
    @Test
    void everyCenterOnlyUsesItsOwnStations() {
        Client player = rich();
        long first = building(player, "feuerwache", "Eins");
        long second = building(player, "feuerwache", "Zwei");
        long one = vehicle(player, first);
        long two = vehicle(player, second);
        long north = center(player);
        long south = post(player, "leitstelle", "Süd").body().get("id").asLong();
        hire(player, north);
        hire(player, south);
        assertThat(assign(player, south, second).body().get(0).get("centerId").asLong()).isEqualTo(south);
        assertThat(assign(player, north, first).status()).isEqualTo(200);
        assertThat(assign(player, first, second).status()).as("keine Leitstelle").isEqualTo(404);
        assertThat(assign(rich(), null, first).status()).as("fremde Wache").isEqualTo(404);

        // Zusammen reicht es, aber nicht für eine Leitstelle allein.
        long both = mission(player, "[{\"type\": \"vehicle\", \"role\": \"LF\", \"count\": 2}]", 600, 1000, List.of(), List.of());
        long a = mission(player, 600, 1000);
        long b = mission(player, 600, 1000);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(both)).isEmpty();
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", one, Long.class)).isIn(a, b);
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", two, Long.class)).isIn(a, b);
        assertThat(value("SELECT count(DISTINCT center_id) FROM missions WHERE user_id = :id", player.id, Integer.class)).isEqualTo(2);
    }

    @Test
    void withoutAChoiceTheNearestCenterWithStaffIsInCharge() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        long vehicle = vehicle(player, station);
        long empty = center(player);
        long manned = post(player, "leitstelle", "Besetzt").body().get("id").asLong();
        hire(player, manned);
        long mission = mission(player, 600, 1000);
        readyAndAway(player);

        // Die besetzte Leitstelle hat noch leere Wachen und sucht sonst erst in zehn Minuten wieder.
        settings.set("dispatch.intervalMinutes", 0);
        assign(player, empty, station);
        away(player, "1 hour");
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).as("in der gewählten arbeitet niemand").isEmpty();

        assertThat(assign(player, null, station).body().get(0).path("centerId").asLong()).isZero();
        away(player, "1 hour");
        dispatchers.run(player.id);
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", vehicle, Long.class)).isEqualTo(mission);
        assertThat(value("SELECT center_id FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(manned);
    }

    /** Wer dort noch lernt, zieht keine Wache von der arbeitenden Leitstelle ab. Danach passt jemand auf den Einsatz auf. */
    @Test
    void aCenterWithTraineesTakesNoStations() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        vehicle(player, station);
        long manned = center(player);
        hire(player, manned);
        long mission = mission(player, 600, 1000);
        readyAndAway(player);
        long school = post(player, "leitstelle", "Neu").body().get("id").asLong();
        db.sql("UPDATE buildings SET geom = (SELECT geom FROM buildings WHERE id = :station) WHERE id = :id").param("station", station)
                .param("id", school).update();
        hire(player, school);
        away(player, "1 hour");
        Instant next = dispatchers.run(player.id);
        assertThat(value("SELECT center_id FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(manned);
        assertThat(Duration.between(Instant.now(), next).toMinutes()).as("Kontrolle nach zwei Minuten").isLessThan(3);
    }

    /** Verliert die Leitstelle alle Wachen, hilft bei ihren Einsätzen trotzdem jemand. */
    @Test
    void aCenterWithoutStationsStillGetsReinforcements() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        long vehicle = vehicle(player, station);
        long first = center(player);
        long second = post(player, "leitstelle", "Süd").body().get("id").asLong();
        hire(player, first);
        hire(player, second);
        long mission = mission(player, 600, 1000);
        db.sql("UPDATE missions SET center_id = :center, dispatcher = 'Test', dispatched_at = now() WHERE id = :id")
                .param("center", first).param("id", mission).update();
        // Auch die übrigen Wachen, sonst behielte die erste Leitstelle sie.
        assertThat(assign(player, second, db.sql("SELECT b.id FROM buildings b WHERE b.user_id = :id AND b.id NOT IN (:centers)").param("id", player.id)
                .param("centers", List.of(first, second)).query(Long.class).list().toArray(Long[]::new)).status()).isEqualTo(200);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", vehicle, Long.class)).isEqualTo(mission);
    }
}
