package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.missions.BoardDesk;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Lagetafel: Fahrzeuge auf Abschnitte verteilen und Aufgaben lösen. */
class MissionBoardTest extends StaffFixtures {

    @Autowired
    BoardDesk desk;
    @Autowired
    List<org.springframework.boot.ApplicationRunner> runners;
    private Client player;
    private long station;
    private long first;
    private long second;

    @BeforeEach
    void defaults() {
        travelMillis = 50;
        // Eine globale Lage aus einem anderen Test sähen hier alle.
        db.sql("DELETE FROM mission_boards").update();
        settings.set("economy.missionCreditsFactor", 1);
        settings.set("feature.missionBoards", true);
        settings.set("board.bonusPercent", 25);
        settings.set("board.taskCredits", 750);
        settings.set("board.taskSpeedPercent", 10);
        settings.set("board.tasksPerDay", 30);
        settings.set("board.tasks", 4);
        player = player();
        station = station(player);
        first = vehicle(player, station);
        second = vehicle(player, station);
    }

    /** Laufende Absicherung mit beiden Fahrzeugen vor Ort. */
    private long guard(int seconds) {
        long id = mission(player, seconds, 1000);
        db.sql("UPDATE missions SET guard = true WHERE id = :id").param("id", id).update();
        assertThat(player.post("/api/v1/missions/" + id + "/alarm", Map.of("vehicleIds", List.of(first, second))).status()).isEqualTo(200);
        awaitStatus(first, 4);
        awaitStatus(second, 4);
        return id;
    }

    private JsonNode board(long mission) {
        Response response = player.get("/api/v1/boards/" + mission);
        assertThat(response.status()).isEqualTo(200);
        return response.body();
    }

    private Response place(Client client, long mission, List<Long> vehicles, Integer section) {
        Map<String, Object> body = new HashMap<>(Map.of("vehicles", vehicles));
        body.put("section", section);
        return client.send("PUT", "/api/v1/boards/" + mission + "/units", body, true);
    }

    private int needy(long mission) {
        JsonNode sections = board(mission).get("sections");
        return IntStream.range(0, sections.size()).filter(i -> sections.get(i).get("needed").asInt() > 0).findFirst().orElseThrow();
    }

    /** Lässt die nächste Lagemeldung sofort kommen. */
    private void shift(long mission) {
        // Das Spiel rechnet in Millisekunden. „Jetzt“ aus der Datenbank läge sonst manchmal noch einen Bruchteil davon in der Zukunft.
        db.sql("UPDATE mission_boards SET next_shift_at = now() - interval '1 second' WHERE mission_id = :id").param("id", mission).update();
        desk.run(mission);
    }

    private JsonNode puzzle(long task) {
        try {
            return new ObjectMapper().readTree(value("SELECT puzzle_json::text FROM mission_tasks WHERE id = :id", task, String.class));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private long task(long mission, String kind) {
        return db.sql("INSERT INTO mission_tasks (mission_id, kind) VALUES (:id, :kind) RETURNING id").param("id", mission).param("kind", kind).query(Long.class).single();
    }

    private static List<Integer> triage(JsonNode puzzle) {
        return StreamSupport.stream(puzzle.get("people").spliterator(), false).map(p -> p.get("walks").asBoolean() ? 3
                : p.get("breaths").asInt() > 30 || p.get("breaths").asInt() < 10 || !p.get("pulse").asBoolean() || !p.get("answers").asBoolean() ? 1 : 2).toList();
    }

    /** Vergütung ohne Auszeichnungen und andere Belohnungen. */
    private long paid(long mission) {
        return value("SELECT sum(amount) FROM transactions WHERE ref_type = 'mission' AND ref_id = :id", mission, Long.class);
    }

    @Test
    void vehiclesInTheRightSectionsEarnABonus() {
        long id = guard(3600);
        assertThat(board(id).get("sections")).hasSize(4);
        assertThat(board(id).get("rate").asDouble()).isZero();
        // Bei zwei Fahrzeugen wird eins gebraucht.
        JsonNode done = place(player, id, List.of(first), needy(id)).body();
        assertThat(done.get("rate").asDouble()).isEqualTo(1);
        assertThat(done.get("sections").get(needy(id)).get("vehicles").get(0).asLong()).isEqualTo(first);
        assertThat(player.get("/api/v1/boards").body().get(0).get("rate").asDouble()).isEqualTo(1);

        // Zehn Minuten später: durchgehend richtig besetzt.
        db.sql("UPDATE mission_boards SET started_at = now() - interval '10 minutes', since = now() - interval '10 minutes' WHERE mission_id = :id").param("id", id).update();
        assertThat(board(id).get("quality").asDouble()).isEqualTo(1);
        db.sql("UPDATE missions SET work_ends_at = now() WHERE id = :id").param("id", id).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'mission.finish' AND ref_id = :id").param("id", id).update();
        eventually().untilAsserted(() -> assertThat(missionState(id)).isEqualTo("DONE"));
        assertThat(paid(id)).isEqualTo(1250);
        assertThat(player.get("/api/v1/boards").body()).isEmpty();
        assertThat(player.get("/api/v1/boards/" + id).status()).isEqualTo(409);
    }

    @Test
    void withoutAnyActionNothingIsLost() {
        long id = guard(3600);
        db.sql("UPDATE missions SET work_ends_at = now() WHERE id = :id").param("id", id).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'mission.finish' AND ref_id = :id").param("id", id).update();
        eventually().untilAsserted(() -> assertThat(missionState(id)).isEqualTo("DONE"));
        assertThat(paid(id)).isEqualTo(1000);
    }

    @Test
    void reportsMoveTheNeedAndBringTasks() {
        long id = guard(3600);
        place(player, id, List.of(first), needy(id));
        shift(id);
        JsonNode board = board(id);
        assertThat(board.get("news").get("text").asText()).isNotBlank();
        assertThat(board.get("tasks")).hasSize(1);
        int hot = board.get("news").get("section").asInt();
        shift(id);
        assertThat(board(id).get("news").get("section").asInt()).isNotEqualTo(hot);
        // Allein gibt es erst eine neue, wenn die letzte gelöst ist.
        assertThat(board(id).get("tasks")).hasSize(1);
    }

    @Test
    void recalledVehiclesLeaveTheirSection() {
        long id = guard(3600);
        place(player, id, List.of(first), needy(id));
        assertThat(player.post("/api/v1/missions/" + id + "/recall", Map.of("vehicleIds", List.of(first))).status()).isLessThan(300);
        JsonNode board = board(id);
        assertThat(board.get("rate").asDouble()).isZero();
        assertThat(board.get("sections")).allSatisfy(s -> assertThat(s.get("vehicles")).isEmpty());
    }

    @Test
    void onlyOwnVehiclesAtTheSceneCanBePlaced() {
        long id = guard(3600);
        long other = vehicle(player, station);
        assertThat(place(player, id, List.of(other), 0).status()).isEqualTo(409);
        assertThat(place(player, id, List.of(first), 9).status()).isEqualTo(400);
        Client stranger = player();
        assertThat(place(stranger, id, List.of(first), 0).status()).isEqualTo(404);
        assertThat(stranger.get("/api/v1/boards/" + id).status()).isEqualTo(404);
        assertThat(place(player, id, List.of(first), null).status()).isEqualTo(200);
    }

    @Test
    void solvedTasksPayOnceAndOnlyUpToTheDailyLimit() {
        settings.set("board.tasksPerDay", 1);
        long id = guard(3600);
        long before = credits(player);
        long task = task(id, "TRIAGE");
        JsonNode taken = player.post("/api/v1/boards/tasks/" + task, Map.of()).body();
        assertThat(taken.get("people")).hasSize(6);
        assertThat(taken.get("attemptsLeft").asInt()).isEqualTo(3);
        List<Integer> right = triage(puzzle(task));
        List<Integer> wrong = new ArrayList<>(right);
        wrong.set(0, right.get(0) % 3 + 1);
        JsonNode miss = player.send("PUT", "/api/v1/boards/tasks/" + task, Map.of("answer", wrong), true).body();
        assertThat(miss.get("over").asBoolean()).isFalse();
        assertThat(miss.get("task").get("attemptsLeft").asInt()).isEqualTo(2);
        JsonNode hit = player.send("PUT", "/api/v1/boards/tasks/" + task, Map.of("answer", right), true).body();
        assertThat(hit.get("solved").asBoolean()).isTrue();
        assertThat(hit.get("credits").asLong()).isEqualTo(750);
        assertThat(credits(player) - before).isEqualTo(750);
        assertThat(player.send("PUT", "/api/v1/boards/tasks/" + task, Map.of("answer", right), true).status()).isEqualTo(409);
        assertThat(player.post("/api/v1/boards/tasks/" + task, Map.of()).status()).isEqualTo(409);
        assertThat(board(id).get("tasksLeft").asInt()).isZero();

        long next = task(id, "TRIAGE");
        player.post("/api/v1/boards/tasks/" + next, Map.of());
        assertThat(player.send("PUT", "/api/v1/boards/tasks/" + next, Map.of("answer", triage(puzzle(next))), true).body().get("credits").asLong()).isZero();
    }

    @Test
    void unpaidTasksDoNotUseUpTheDailyLimit() {
        long id = guard(3600);
        long owner = db.sql("SELECT user_id FROM missions WHERE id = :id").param("id", id).query(Long.class).single();
        db.sql("INSERT INTO mission_tasks (mission_id, kind, state, user_id, done_at, credits) SELECT :id, 'TRIAGE', 'DONE', :user, now(), n % 2 * 750 FROM generate_series(1, 10) n")
                .param("id", id).param("user", owner).update();
        assertThat(board(id).get("tasksLeft").asInt()).isEqualTo(25);
    }

    @Test
    void anExpiredTaskIsFreeAgain() {
        long id = guard(3600);
        long task = task(id, "PIPES");
        player.post("/api/v1/boards/tasks/" + task, Map.of());
        assertThat(player.get("/api/v1/boards").body().get(0).get("tasks").asInt()).isZero();
        db.sql("UPDATE mission_tasks SET taken_until = now() - interval '1 second' WHERE id = :id").param("id", task).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'mission.task' AND ref_id = :id").param("id", task).update();
        eventually().untilAsserted(() -> assertThat(value("SELECT state FROM mission_tasks WHERE id = :id", task, String.class)).isEqualTo("OPEN"));
    }

    @Test
    void theNeedGrowsWithEveryVehicle() {
        long id = guard(3600);
        db.sql("UPDATE users SET credits = 5000000 WHERE id = (SELECT user_id FROM missions WHERE id = :id)").param("id", id).update();
        long other = station(player);
        List<Long> more = List.of(vehicle(player, station), vehicle(player, other), vehicle(player, other));
        assertThat(player.post("/api/v1/missions/" + id + "/alarm", Map.of("vehicleIds", more)).status()).isEqualTo(200);
        more.forEach(v -> awaitStatus(v, 4));
        // Vier Fünftel der fünf Fahrzeuge, gleichmäßig auf vier Abschnitte.
        assertThat(board(id).get("sections")).allSatisfy(s -> assertThat(s.get("needed").asInt()).isEqualTo(1));
    }

    @Test
    void shortGuardsHaveNoBoardAndSwitchingItOffEndsTheBonus() throws Exception {
        long quick = guard(600);
        assertThat(player.get("/api/v1/boards/" + quick).status()).isEqualTo(404);
        db.sql("UPDATE missions SET duration_seconds = 3600 WHERE id = :id").param("id", quick).update();
        settings.set("feature.missionBoards", false);
        // Beim Einschalten bekommen laufende Einsätze ihre Tafel von selbst.
        settings.set("feature.missionBoards", true);
        for (var runner : runners) {
            if (runner.getClass().getSimpleName().startsWith("BoardStarter")) {
                runner.run(null);
            }
        }
        place(player, quick, List.of(first), needy(quick));
        db.sql("UPDATE mission_boards SET started_at = now() - interval '10 minutes', since = now() - interval '10 minutes' WHERE mission_id = :id").param("id", quick).update();
        settings.set("feature.missionBoards", false);
        db.sql("UPDATE missions SET work_ends_at = now() WHERE id = :id").param("id", quick).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'mission.finish' AND ref_id = :id").param("id", quick).update();
        eventually().untilAsserted(() -> assertThat(missionState(quick)).isEqualTo("DONE"));
        assertThat(paid(quick)).isEqualTo(1000);
    }

    @Test
    void theTargetOfASearchStaysSecretAndFailingGivesTheTaskBack() {
        long id = guard(3600);
        long task = task(id, "SEARCH");
        JsonNode taken = player.post("/api/v1/boards/tasks/" + task, Map.of()).body();
        assertThat(taken.has("target")).isFalse();
        int target = puzzle(task).get("target").asInt();
        List<Integer> wrong = IntStream.range(0, 64).filter(i -> i != target).limit(5).boxed().toList();
        for (int i = 0; i < 4; i++) {
            JsonNode miss = player.send("PUT", "/api/v1/boards/tasks/" + task, Map.of("answer", List.of(wrong.get(i))), true).body();
            assertThat(miss.get("task").get("probes")).hasSize(i + 1);
        }
        assertThat(player.send("PUT", "/api/v1/boards/tasks/" + task, Map.of("answer", List.of(wrong.get(0))), true).status()).isEqualTo(400);
        JsonNode over = player.send("PUT", "/api/v1/boards/tasks/" + task, Map.of("answer", List.of(wrong.get(4))), true).body();
        assertThat(over.get("over").asBoolean()).isTrue();
        assertThat(board(id).get("tasks").get(0).get("mine").asBoolean()).isFalse();
        assertThat(player.post("/api/v1/boards/tasks/" + task, Map.of()).status()).isEqualTo(200);
    }

    @Test
    void atSharedMissionsOneTaskHasOneSolverAndSpeedsUpTheWork() {
        long id = guard(3600);
        db.sql("UPDATE missions SET guard = false, major = true, global = true WHERE id = :id").param("id", id).update();
        Client helper = player();
        long task = task(id, "TRIAGE");
        assertThat(player.post("/api/v1/boards/tasks/" + task, Map.of()).status()).isEqualTo(200);
        assertThat(helper.post("/api/v1/boards/tasks/" + task, Map.of()).status()).isEqualTo(409);
        long another = task(id, "PIPES");
        assertThat(player.post("/api/v1/boards/tasks/" + another, Map.of()).status()).isEqualTo(409);
        assertThat(player.send("DELETE", "/api/v1/boards/tasks/" + task, null, true).status()).isLessThan(300);
        assertThat(helper.post("/api/v1/boards/tasks/" + task, Map.of()).status()).isEqualTo(200);
        java.time.Instant before = workEndsAt(id);
        assertThat(helper.send("PUT", "/api/v1/boards/tasks/" + task, Map.of("answer", triage(puzzle(task))), true).body().get("solved").asBoolean()).isTrue();
        // Zehn Prozent von knapp einer Stunde.
        assertThat(java.time.Duration.between(workEndsAt(id), before).toSeconds()).isBetween(340L, 361L);
    }
}
