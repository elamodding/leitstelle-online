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

    /** Ein Hubschrauber versorgt den Patienten, bliebe ohne Landeplatz aber mit ihm stehen. */
    @Test
    void withoutAHelipadAnAmbulanceComesAlong() {
        Client player = rich();
        long center = center(player);
        long rescue = value("SELECT min(id) FROM buildings WHERE user_id = :id", player.id, Long.class);
        long rtw = vehicle(player, rescue, "rtw");
        db.sql("UPDATE buildings SET level = 2 WHERE id = :id").param("id", rescue).update();
        long itw = vehicle(player, rescue, "itw");
        building(player, "krankenhaus", "Klinik");
        long ith = vehicle(player, building(player, "luftrettungsstation", "Christoph"), "ith");
        hire(player, center);
        PersonGroup transfer = new PersonGroup(1, 1, 1, "ITW", List.of("Chirurgie"), 1, 1, 1);
        long mission = mission(player, "[{\"type\": \"vehicle\", \"role\": \"ITH\", \"count\": 1}]", 1, 1000, transfer, PersonGroup.NONE);
        for (String table : List.of("buildings", "vehicles")) {
            db.sql("UPDATE " + table + " SET geom = (SELECT geom FROM missions WHERE id = :mission) WHERE user_id = :id")
                    .param("mission", mission).param("id", player.id).update();
        }
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isNotEmpty();
        assertThat(db.sql("SELECT id FROM vehicles WHERE current_mission_id = :id").param("id", mission).query(Long.class).list())
                .contains(ith, itw).doesNotContain(rtw);
        eventually().until(() -> {
            away(player, "1 hour");
            dispatchers.run(player.id);
            return state(mission).equals("ADMITTED");
        });
    }

    @Test
    void withoutAHelipadEveryPatientKeepsAnAmbulance() {
        travelMillis = 600_000;
        Client player = rich();
        center(player);
        long rescue = building(player, "rettungswache", "Rettungswache Süd");
        long first = vehicle(player, rescue, "rtw");
        long second = vehicle(player, rescue, "rtw");
        building(player, "krankenhaus", "Klinik");
        long rth = vehicle(player, building(player, "luftrettungsstation", "Christoph"), "rth");
        PersonGroup patients = new PersonGroup(2, 2, 1, "RTW", List.of("Chirurgie"), 0, 1, 1);
        long mission = mission(player, "[{\"type\": \"vehicle\", \"role\": \"RTW\", \"count\": 1}]", 1, 1000, patients, PersonGroup.NONE);
        player.alarm(mission, first, second, rth);
        // Hubschrauber und ein Rettungswagen reichen zum Behandeln, der Hubschrauber könnte aber nirgends landen. Gehen darf nur er.
        assertThat(player.post("/api/v1/missions/" + mission + "/recall-surplus", Map.of()).body().get("vehicles").asInt()).isLessThan(2);
        assertThat(db.sql("SELECT id FROM vehicles WHERE current_mission_id = :id").param("id", mission).query(Long.class).list())
                .contains(first, second);
    }

    /** Der Hubschrauber kann zwar nirgends landen, ist aber der einzige, der den Patienten behandelt. */
    @Test
    void withoutAHelipadTheOnlyHelicopterStays() {
        travelMillis = 600_000;
        Client player = rich();
        center(player);
        long ems = building(player, "rettungswache", "Rettungswache Süd");
        vehicle(player, ems, "rtw");
        long nef = vehicle(player, ems, "nef");
        building(player, "krankenhaus", "Klinik");
        long rth = vehicle(player, building(player, "luftrettungsstation", "Christoph"), "rth");
        PersonGroup patient = new PersonGroup(1, 1, 1, "RTW", List.of("Chirurgie"), 0, 1, 1);
        long mission = mission(player, "[{\"type\": \"vehicle\", \"role\": \"NEF\", \"count\": 1}]", 1, 1000, patient, PersonGroup.NONE);
        player.alarm(mission, nef, rth);
        player.post("/api/v1/missions/" + mission + "/recall-surplus", Map.of());
        assertThat(db.sql("SELECT id FROM vehicles WHERE current_mission_id = :id").param("id", mission).query(Long.class).list()).contains(rth);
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
    void theirSalaryIsDueWithThatOfTheStation() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "tsf-w");
        hire(player, center(player));
        hire(player, value("SELECT max(id) FROM buildings WHERE user_id = :id", player.id, Long.class));
        away(player, "3 hours");
        long before = credits(player);
        int crew = value("SELECT count(*) FROM personnel WHERE user_id = :id", player.id, Integer.class);
        salaries.run(player.id);
        assertThat(credits(player)).as("alle drei Wachen und beide Disponenten").isEqualTo(before - (crew + 2) * 20L);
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

    private void extend(long building, String... keys) {
        db.sql("UPDATE buildings SET extensions_json = extensions_json || to_jsonb(CAST(:keys AS text[])) WHERE id = :id").param("keys", keys).param("id", building).update();
    }

    private Response rules(Client player, long center, String mode, List<String> orgs, int reserve, int maxKm, int minCredits, boolean fresh) {
        return player.send("PUT", "/api/v1/buildings/" + center + "/control/rules", Map.of("mode", mode, "waitMinutes", 5, "orgs", orgs, "reserve", reserve, "maxKm", maxKm,
                "minCredits", minCredits, "newMissions", fresh, "cover", false), true);
    }

    private long dispatcher(long center) {
        return value("SELECT min(id) FROM dispatchers WHERE building_id = :id", center, Long.class);
    }

    private void experienced(long center, int missions) {
        db.sql("UPDATE dispatchers SET experience = :n WHERE building_id = :id").param("n", missions).param("id", center).update();
    }

    /** Neue Einsätze entstehen in diesen Tests nicht, sonst wäre die Pause bis zum nächsten schon verbraucht. */
    private void again(Client player, long center) {
        db.sql("UPDATE users SET last_seen = now() - interval '1 hour' WHERE id = :id").param("id", player.id).update();
        db.sql("UPDATE missions SET dispatched_at = dispatched_at - interval '1 hour' WHERE center_id = :id").param("id", center).update();
        dispatchers.run(player.id);
    }

    @Test
    void anotherRoomHasMoreDesks() {
        Client player = rich();
        long center = center(player);
        for (int i = 0; i < 5; i++) {
            assertThat(hire(player, center).status()).isEqualTo(200);
        }
        assertThat(hire(player, center).status()).isEqualTo(409);
        extend(center, "einsatzleitraum-2", "schulungsraum");
        Response sixth = hire(player, center);
        assertThat(sixth.status()).as("%s", sixth.body()).isEqualTo(200);
        assertThat(sixth.body().get("control").get("gear").get("desks").asInt()).isEqualTo(5);
        assertThat(Duration.between(Instant.now(), Instant.parse(sixth.body().get("control").get("dispatchers").get(5).get("trainedAt").asText())).toMinutes())
                .as("30 Prozent kürzer").isCloseTo(252, within(2L));
        Response removed = player.send("DELETE", "/api/v1/buildings/" + center + "/extensions/einsatzleitraum-2?refund=0", null, true);
        assertThat(removed.status()).as("sechs Leute, fünf Plätze: %s", removed.body()).isEqualTo(409);
    }

    @Test
    void rulesLimitWhatTheyTakeOver() {
        Client player = rich();
        vehicle(player, station(player));
        long center = center(player);
        hire(player, center);
        long mission = mission(player, 600, 1000);
        assertThat(rules(rich(), center, "AWAY", List.of(), 0, 0, 0, false).status()).isEqualTo(404);
        assertThat(rules(player, center, "AWAY", List.of("../x"), 0, 0, 0, false).status()).isEqualTo(400);
        assertThat(rules(player, center, "AWAY", List.of("police"), 0, 0, 0, false).body().get("control").get("rules").get("orgs").get(0).asText()).isEqualTo("police");
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).as("nur Polizei").isEmpty();
        rules(player, center, "AWAY", List.of(), 0, 0, 5000, false);
        again(player, center);
        assertThat(dispatcherOf(mission)).as("zu wenig Credits").isEmpty();
        rules(player, center, "AWAY", List.of(), 1, 0, 0, false);
        again(player, center);
        assertThat(dispatcherOf(mission)).as("ein Fahrzeug bleibt zurück").isEmpty();
        db.sql("UPDATE missions SET geom = ST_SetSRID(ST_MakePoint(13.4, 53.5), 4326)::geography WHERE id = :id").param("id", mission).update();
        rules(player, center, "AWAY", List.of(), 0, 20, 0, false);
        again(player, center);
        assertThat(dispatcherOf(mission)).as("zu weit").isEmpty();
        rules(player, center, "AWAY", List.of("fire"), 0, 0, 1000, false);
        again(player, center);
        assertThat(dispatcherOf(mission)).isNotEmpty();
    }

    @Test
    void onRequestTheyHelpWhileThePlayerIsThere() {
        Client player = rich();
        long station = station(player);
        vehicle(player, station);
        vehicle(player, station);
        long center = center(player);
        hire(player, center);
        long old = mission(player, 600, 1000);
        long fresh = mission(player, 600, 1000);
        db.sql("UPDATE missions SET created_at = now() - interval '10 minutes' WHERE id = :id").param("id", old).update();
        readyAndAway(player);
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        rules(player, center, "ANSWER", List.of(), 0, 0, 0, true);
        assertThat(dispatchers.run(player.id)).as("sieht jede Minute nach").isBefore(Instant.now().plusSeconds(90));
        assertThat(dispatcherOf(old)).isEmpty();
        rules(player, center, "ALWAYS", List.of(), 0, 0, 0, true);
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        dispatchers.run(player.id);
        assertThat(dispatcherOf(old)).as("liegt schon zehn Minuten").isNotEmpty();
        db.sql("UPDATE missions SET dispatched_at = dispatched_at - interval '1 hour' WHERE center_id = :id").param("id", center).update();
        dispatchers.run(player.id);
        assertThat(dispatcherOf(fresh)).as("gerade erst gekommen").isEmpty();
        assertThat(value("SELECT count(*) FROM missions WHERE user_id = :id", player.id, Integer.class)).as("keine neuen Einsätze").isEqualTo(2);
    }

    @Test
    void experienceCoursesAndTheLeadPayOff() {
        Client player = rich();
        vehicle(player, station(player));
        long center = center(player);
        hire(player, center);
        long person = dispatcher(center);
        String path = "/api/v1/buildings/" + center + "/dispatchers/" + person;
        Map<String, Object> lead = Map.of("shift", "ALWAYS", "lead", true);
        assertThat(player.send("PUT", path, lead, true).status()).as("noch ohne Erfahrung").isEqualTo(409);
        assertThat(player.post(path + "/course", Map.of("org", "fire")).status()).as("ohne Schulungsraum").isEqualTo(409);
        experienced(center, 50);
        extend(center, "schulungsraum", "einsatzleitrechner", "lagezentrum");
        assertThat(player.send("PUT", path, lead, true).body().get("control").get("dispatchers").get(0).get("lead").asBoolean()).isTrue();
        readyAndAway(player);
        long before = credits(player);
        Response course = player.post(path + "/course", Map.of("org", "fire"));
        assertThat(course.status()).as("%s", course.body()).isEqualTo(200);
        assertThat(credits(player)).isEqualTo(before - 10_000);
        assertThat(player.post(path + "/course", Map.of("org", "ems")).status()).as("lernt schon").isEqualTo(409);

        long mission = mission(player, 600, 1000);
        away(player, "1 hour");
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).as("ist auf dem Lehrgang").isEmpty();
        db.sql("UPDATE dispatchers SET focus_until = now() WHERE id = :id").param("id", person).update();
        again(player, center);
        assertThat(dispatcherOf(mission)).isNotEmpty();
        // 50 % Grundanteil, zwei Stufen mehr, Fachgebiet und Lagezentrum
        assertThat(value("SELECT credits_factor FROM missions WHERE id = :id", mission, Double.class)).isCloseTo(0.74, within(0.001));
        assertThat(value("SELECT experience FROM dispatchers WHERE id = :id", person, Integer.class)).isEqualTo(51);
        JsonNode report = player.get("/api/v1/centers").body();
        assertThat(report).hasSize(1);
        assertThat(report.get(0).get("days").get(0).get("missions").asInt()).isEqualTo(1);
        assertThat(report.get(0).get("orgs").get("fire").asInt()).isEqualTo(1);
    }

    @Test
    void nobodyWorksOutsideTheirShift() {
        Client player = rich();
        vehicle(player, station(player));
        long center = center(player);
        hire(player, center);
        long mission = mission(player, 600, 1000);
        readyAndAway(player);
        int hour = Instant.now().atZone(java.time.ZoneId.of("Europe/Berlin")).getHour();
        String other = hour >= 5 && hour < 14 ? "NIGHT" : hour >= 14 && hour < 22 ? "EARLY" : "LATE";
        String path = "/api/v1/buildings/" + center + "/dispatchers/" + dispatcher(center);
        assertThat(player.send("PUT", path, Map.of("shift", other, "lead", false), true).status()).isEqualTo(200);
        away(player, "1 hour");
        assertThat(dispatchers.run(player.id)).as("wartet auf den Beginn der Schicht").isAfter(Instant.now().plusSeconds(60));
        assertThat(dispatcherOf(mission)).isEmpty();
        player.send("PUT", path, Map.of("shift", "ALWAYS", "lead", false), true);
        again(player, center);
        assertThat(dispatcherOf(mission)).isNotEmpty();
    }

    /** Mit wem der Spieler spricht und was er eben noch angefasst hat, bleibt bei ihm. */
    @Test
    void theyLeaveAloneWhatThePlayerIsWorkingOn() {
        Client player = rich();
        long vehicle = vehicle(player, station(player));
        long center = center(player);
        hire(player, center);
        long mission = mission(player, 600, 1000);
        db.sql("UPDATE missions SET created_at = now() - interval '1 hour', call_state = 'RINGING', call_json = '{\"answered\": true}', call_at = now() - interval '7 minutes' "
                + "WHERE id = :id").param("id", mission).update();
        readyAndAway(player);
        helping(player, center);
        assertThat(dispatcherOf(mission)).as("spricht noch mit dem Anrufer").isEmpty();
        db.sql("UPDATE missions SET call_state = NULL, call_json = NULL, call_at = now() - interval '2 minutes' WHERE id = :id").param("id", mission).update();
        helping(player, center);
        assertThat(dispatcherOf(mission)).as("hat eben erst eingestuft").isEmpty();
        db.sql("UPDATE missions SET call_at = NULL WHERE id = :id").param("id", mission).update();
        db.sql("INSERT INTO mission_vehicles (mission_id, vehicle_id, user_id, state, arrive_at, alarmed_at, released_at) SELECT :mission, id, user_id, 'RELEASED', now(), now() - interval '9 minutes', now() - interval '1 minute' "
                + "FROM vehicles WHERE id = :id").param("mission", mission).param("id", vehicle).update();
        helping(player, center);
        assertThat(dispatcherOf(mission)).as("hat eben erst zurückgerufen").isEmpty();
        db.sql("UPDATE mission_vehicles SET alarmed_at = now() - interval '30 minutes', released_at = now() - interval '20 minutes' WHERE mission_id = :id").param("id", mission).update();
        helping(player, center);
        assertThat(dispatcherOf(mission)).isNotEmpty();
    }

    /** Der Spieler ist da und lässt sie mithelfen. */
    private void helping(Client player, long center) {
        assertThat(rules(player, center, "ALWAYS", List.of(), 0, 0, 0, false).status()).isEqualTo(200);
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        dispatchers.run(player.id);
    }

    @Test
    void theJobReturnsWhenACourseEndsEvenIfOthersAreOffDuty() {
        Client player = rich();
        vehicle(player, station(player));
        long center = center(player);
        hire(player, center);
        hire(player, center);
        long learning = dispatcher(center);
        readyAndAway(player);
        int hour = Instant.now().atZone(java.time.ZoneId.of("Europe/Berlin")).getHour();
        db.sql("UPDATE dispatchers SET shift = :shift WHERE building_id = :id AND id <> :learning").param("id", center).param("learning", learning)
                .param("shift", hour >= 5 && hour < 14 ? "NIGHT" : hour >= 14 && hour < 22 ? "EARLY" : "LATE").update();
        db.sql("UPDATE dispatchers SET focus = 'fire', focus_until = now() + interval '3 minutes' WHERE id = :id").param("id", learning).update();
        assertThat(dispatchers.run(player.id)).isBefore(Instant.now().plusSeconds(200));
    }

    /** Reserve und Entfernung gelten für neue Einsätze. Wer schon unterwegs ist, bekommt Hilfe, und Partner leeren die Wache nicht. */
    @Test
    void reserveAndDistanceOnlyLimitNewMissions() {
        Client player = rich();
        long station = station(player);
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long center = center(player);
        hire(player, center);
        db.sql("UPDATE vehicles SET partner_id = CASE WHEN id = :a THEN CAST(:b AS bigint) ELSE :a END WHERE id IN (:a, :b)").param("a", first).param("b", second).update();
        long mission = mission(player, 600, 1000);
        rules(player, center, "AWAY", List.of(), 1, 0, 0, false);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isNotEmpty();
        assertThat(value("SELECT count(*) FROM vehicles WHERE current_mission_id = :id", mission, Integer.class)).as("der Partner bleibt als Reserve").isEqualTo(1);
        db.sql("UPDATE missions SET requirements_json = '[{\"type\": \"vehicle\", \"role\": \"LF\", \"count\": 2}]' WHERE id = :id").param("id", mission).update();
        rules(player, center, "AWAY", List.of(), 1, 1, 0, false);
        db.sql("UPDATE buildings SET geom = ST_SetSRID(ST_MakePoint(13.5, 52.6), 4326)::geography WHERE id = :id").param("id", station).update();
        again(player, center);
        assertThat(value("SELECT count(*) FROM vehicles WHERE current_mission_id = :id", mission, Integer.class)).as("Verstärkung kommt trotzdem").isEqualTo(2);
    }

    /** Was als Reserve markiert ist, schickt nur der Spieler selbst. */
    @Test
    void theReserveOnlyGoesWhenThePlayerPicksIt() {
        Client player = rich();
        long station = station(player);
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long center = center(player);
        hire(player, center);
        assertThat(rich().send("PUT", "/api/v1/vehicles/" + first + "/reserve", java.util.Map.of("reserve", true), true).status()).isEqualTo(404);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + first + "/reserve", java.util.Map.of("reserve", true), true).body().get("reserve").asBoolean()).isTrue();
        db.sql("UPDATE vehicles SET partner_id = CASE WHEN id = :a THEN CAST(:b AS bigint) ELSE :a END WHERE id IN (:a, :b)").param("a", first).param("b", second).update();
        long mission = mission(player, 600, 1000);
        rules(player, center, "AWAY", List.of(), 1, 0, 0, false);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).as("nur ein Fahrzeug frei, und eins soll auf der Wache bleiben").isEmpty();

        rules(player, center, "AWAY", List.of(), 0, 0, 0, false);
        again(player, center);
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", second, Long.class)).isEqualTo(mission);
        assertThat(value("SELECT count(*) FROM vehicles WHERE current_mission_id = :id", mission, Integer.class)).as("die gekoppelte Reserve bleibt").isEqualTo(1);

        assertThat(player.alarm(mission, first).status()).isEqualTo(200);
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", first, Long.class)).isEqualTo(mission);
    }

    /** Was der Spieler voralarmiert hat, hält er für sich bereit. Läuft der Voralarm ab, fährt es wieder wie gewohnt. */
    @Test
    void dispatchersLeavePrealertedVehiclesAlone() {
        Client player = rich();
        long station = station(player);
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long center = center(player);
        hire(player, center);
        db.sql("UPDATE vehicles SET partner_id = CASE WHEN id = :a THEN CAST(:b AS bigint) ELSE :a END WHERE id IN (:a, :b)").param("a", first).param("b", second).update();
        long mission = mission(player, 600, 1000);
        rules(player, center, "AWAY", List.of(), 0, 0, 0, false);
        assertThat(player.send("PUT", "/api/v1/vehicles/prealert", java.util.Map.of("vehicleIds", List.of(first, second), "on", true), true).body()).hasSize(2);
        readyAndAway(player);
        dispatchers.run(player.id);
        assertThat(dispatcherOf(mission)).isEmpty();
        db.sql("UPDATE vehicles SET prealert_until = now() WHERE id = :id").param("id", second).update();
        // Neue Regeln lassen die Leitstelle gleich wieder nachsehen, statt erst nach ihrer Pause.
        rules(player, center, "AWAY", List.of(), 0, 0, 0, false);
        again(player, center);
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", second, Long.class)).isEqualTo(mission);
        assertThat(value("SELECT count(*) FROM vehicles WHERE current_mission_id = :id", mission, Integer.class)).as("der voralarmierte Partner bleibt").isEqualTo(1);
    }
}
