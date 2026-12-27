package de.leitstellelive.missions;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionBoards.Board;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.Puzzles.Patient;
import de.leitstellelive.missions.Puzzles.Puzzle;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Was Spieler an der Lagetafel tun: Fahrzeuge verteilen und Aufgaben lösen. */
@Service
public class BoardDesk implements JobHandler {

    /** So lange gehört eine übernommene Aufgabe einem Spieler. */
    static final Duration HOLD = Duration.ofMinutes(3);
    private static final int ATTEMPTS = 3;
    /** Bei gemeinsamen Lagen lösen mehrere zugleich, deshalb gibt es dort mehr Aufgaben. */
    private static final int MAJOR_FACTOR = 3;
    private static final int GLOBAL_FACTOR = 6;

    /**
     * @param theme        Art der Einsatzstelle, danach zeichnet der Client den Plan
     * @param quality      bisher richtig besetzt, 0 bis 1
     * @param coveredMs    richtig besetzte Zeit bis {@code since}, seitdem läuft sie mit {@code rate} weiter
     * @param bonusPercent Zuschlag bei durchgehend richtiger Verteilung
     * @param news         letzte Lagemeldung, sonst {@code null}
     * @param taskCredits  Credits für eine gelöste Aufgabe
     * @param tasksLeft    so viele Aufgaben bringen heute noch Credits
     */
    public record View(long missionId, BoardTheme theme, List<Section> sections, double quality, long coveredMs, double rate, Instant since, Instant startedAt, Instant nextShiftAt, News news, int bonusPercent,
                       List<Task> tasks, long taskCredits, long tasksLeft) {
    }

    /** @param vehicles alle hier eingeteilten Fahrzeuge vor Ort, auch die der anderen */
    public record Section(String label, int needed, List<Long> vehicles) {
    }

    public record News(int section, String text) {
    }

    /**
     * @param by       wer sie gerade löst oder gelöst hat
     * @param mine     der Fragende selbst
     * @param until    bis dahin gehört sie ihm
     */
    public record Task(long id, PuzzleKind kind, String label, boolean done, String by, boolean mine, Instant until) {
    }

    /** Aufgabe, wie sie der Client sieht, ohne die Lösung. @param probes abgesuchte Felder mit Entfernung zum Ziel */
    public record Puzzling(long id, PuzzleKind kind, String label, List<Integer> cells, int width, int limit, List<Patient> people, List<Probe> probes,
                           int attemptsLeft, Instant until) {
    }

    public record Probe(int cell, int distance) {
    }

    /** @param task Stand danach, {@code null} wenn sie gelöst oder verloren ist @param credits Gutschrift */
    public record Outcome(boolean solved, boolean over, Puzzling task, long credits) {
    }

    private record Row(long id, long missionId, PuzzleKind kind, String puzzleJson, String state, Long userId, String userName, Instant takenUntil, int attempts) {

        boolean isTaken(Instant now) {
            return "TAKEN".equals(state) && userId != null && takenUntil.isAfter(now);
        }
    }

    private final JdbcClient db;
    private final MissionBoards boards;
    private final MissionRepository missions;
    private final MissionService service;
    private final EconomyService economy;
    private final GameSettings settings;
    private final Json json;
    private final UserService users;
    private final JobService jobs;

    BoardDesk(JdbcClient db, MissionBoards boards, MissionRepository missions, MissionService service, EconomyService economy, GameSettings settings, Json json,
              UserService users, JobService jobs) {
        this.db = db;
        this.boards = boards;
        this.missions = missions;
        this.service = service;
        this.economy = economy;
        this.settings = settings;
        this.json = json;
        this.users = users;
        this.jobs = jobs;
    }

    @Transactional(readOnly = true)
    public View view(long userId, long missionId) {
        service.requireOpen(missions.find(missionId), userId);
        return show(userId, missionId);
    }

    private View show(long userId, long missionId) {
        Instant now = Sql.now();
        Board board = boards.find(missionId).orElseThrow(() -> ApiException.notFound("Für diesen Einsatz gibt es keine Lagetafel."));
        Map<Long, Integer> places = boards.places(missionId);
        List<Vehicle> present = boards.present(missionId);
        List<Section> sections = IntStream.range(0, board.needs().size()).mapToObj(i -> new Section(board.theme().sections().get(i).label(), board.needs().get(i),
                present.stream().map(Vehicle::id).filter(v -> Integer.valueOf(i).equals(places.get(v))).toList())).toList();
        News news = board.hot() == null ? null : new News(board.hot(), board.theme().sections().get(board.hot()).reason());
        List<Task> tasks = rows("t.mission_id = :id", missionId).stream().map(r -> new Task(r.id, r.kind, r.kind.label(), "DONE".equals(r.state),
                "DONE".equals(r.state) || r.isTaken(now) ? r.userName : null, r.userId != null && r.userId == userId && ("DONE".equals(r.state) || r.isTaken(now)),
                r.isTaken(now) ? r.takenUntil : null)).toList();
        return new View(missionId, board.theme(), sections, board.quality(now), board.coveredMs(), board.rate(), board.since(), board.startedAt(), board.nextShiftAt(), news, (int) settings.getLong("board.bonusPercent"),
                tasks, settings.getLong("board.taskCredits"), left(userId, now));
    }

    /** @param section Nummer des Abschnitts, {@code null} nimmt die Fahrzeuge wieder heraus */
    @Transactional
    public View place(long userId, long missionId, Set<Long> vehicleIds, Integer section) {
        requireEnabled();
        requireHelper(service.requireOpen(missions.lock(missionId), userId), userId);
        Board board = requireBoard(missionId);
        if (section != null && (section < 0 || section >= board.needs().size())) {
            throw ApiException.badRequest("Diesen Abschnitt gibt es nicht.");
        }
        Set<Long> own = boards.present(missionId).stream().filter(v -> v.userId() == userId).map(Vehicle::id).collect(Collectors.toSet());
        if (vehicleIds.isEmpty() || !own.containsAll(vehicleIds)) {
            throw ApiException.conflict("Einteilen kannst du nur eigene Fahrzeuge, die vor Ort sind.");
        }
        Map<Long, Integer> places = boards.places(missionId);
        Set<Long> moving = vehicleIds.stream().filter(v -> !Objects.equals(places.get(v), section)).collect(Collectors.toSet());
        if (!moving.isEmpty()) {
            boards.place(missionId, moving, section);
            boards.settle(board, board.needs(), Sql.now());
            boards.changed(missionId);
        }
        return show(userId, missionId);
    }

    private Board requireBoard(long missionId) {
        return boards.find(missionId).orElseThrow(() -> ApiException.conflict("Die Lagetafel gibt es, sobald das erste Fahrzeug vor Ort ist."));
    }

    private void requireEnabled() {
        if (!settings.getBoolean("feature.missionBoards")) {
            throw ApiException.forbidden("Die Lagetafel ist zurzeit abgeschaltet.");
        }
    }

    private void requireHelper(Mission mission, long userId) {
        if (mission.global() && users.isSocial(userId)) {
            throw ApiException.conflict("Social-Media-Accounts nehmen nicht an globalen Großschadenslagen teil.");
        }
    }

    // Aufgaben

    private List<Row> rows(String where, long id) {
        return db.sql("SELECT t.*, u.name AS user_name FROM mission_tasks t LEFT JOIN users u ON u.id = t.user_id WHERE " + where + " ORDER BY t.id")
                .param("id", id).query(BoardDesk::row).list();
    }

    private static Row row(ResultSet rs, int number) throws SQLException {
        Timestamp until = rs.getTimestamp("taken_until");
        return new Row(rs.getLong("id"), rs.getLong("mission_id"), PuzzleKind.valueOf(rs.getString("kind")), rs.getString("puzzle_json"), rs.getString("state"),
                (Long) rs.getObject("user_id"), rs.getString("user_name"), until == null ? null : until.toInstant(), rs.getInt("attempts"));
    }

    private Optional<Row> task(long id) {
        return rows("t.id = :id", id).stream().findFirst();
    }

    /** So viele gelöste Aufgaben bringen dem Spieler heute noch Credits. */
    private long left(long userId, Instant now) {
        long done = db.sql("SELECT count(*) FROM mission_tasks WHERE user_id = :user AND done_at > :since AND credits > 0").param("user", userId)
                .param("since", Sql.ts(now.minus(Duration.ofDays(1)))).query(Long.class).single();
        return Math.max(0, settings.getLong("board.tasksPerDay") - done);
    }

    /** Übernimmt die Aufgabe. Wer sie schon hat, bekommt sie im letzten Stand wieder. */
    @Transactional
    public Puzzling take(long userId, long taskId) {
        requireEnabled();
        long missionId = missionOf(taskId);
        requireHelper(service.requireOpen(missions.lock(missionId), userId), userId);
        // Zwei Klicks in zwei Einsätzen dürfen nicht beide durchkommen.
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        Instant now = Sql.now();
        Row row = task(taskId).filter(r -> !"DONE".equals(r.state)).orElseThrow(() -> ApiException.conflict("Diese Aufgabe ist schon erledigt."));
        if (row.isTaken(now)) {
            if (row.userId != userId) {
                throw ApiException.conflict("Daran arbeitet gerade " + row.userName + ".");
            }
            return puzzling(row);
        }
        boolean busy = db.sql("SELECT count(*) FROM mission_tasks WHERE user_id = :user AND state = 'TAKEN' AND taken_until > :now")
                .param("user", userId).param("now", Sql.ts(now)).query(Long.class).single() > 0;
        if (busy) {
            throw ApiException.conflict("Du hast schon eine andere Aufgabe übernommen. Löse sie zuerst oder gib sie zurück.");
        }
        db.sql("UPDATE mission_tasks SET state = 'TAKEN', user_id = :user, taken_until = :until, attempts = 0, puzzle_json = :puzzle::jsonb WHERE id = :id")
                .param("user", userId).param("until", Sql.ts(now.plus(HOLD))).param("puzzle", json.write(Puzzles.create(row.kind, ThreadLocalRandom.current())))
                .param("id", taskId).update();
        jobs.scheduleUnique(TaskExpiry.JOB, taskId, now.plus(HOLD));
        boards.changed(missionId);
        return puzzling(task(taskId).orElseThrow());
    }

    private long missionOf(long taskId) {
        return task(taskId).map(Row::missionId).orElseThrow(() -> ApiException.notFound("Diese Aufgabe gibt es nicht mehr."));
    }

    private Puzzling puzzling(Row row) {
        Puzzle puzzle = json.read(row.puzzleJson, Puzzle.class);
        boolean search = row.kind == PuzzleKind.SEARCH;
        return new Puzzling(row.id, row.kind, row.kind.label(), puzzle.cells(), switch (row.kind) {
            case CORDON -> Puzzles.STREETS;
            case PIPES -> Puzzles.PIPE_COLUMNS;
            case SEARCH -> Puzzles.SEARCH_SIZE;
            case TRIAGE -> 0;
        }, puzzle.limit(), puzzle.people(), puzzle.probes().stream().map(p -> new Probe(p, Puzzles.distance(puzzle, p))).toList(),
                search ? puzzle.limit() - puzzle.probes().size() : ATTEMPTS - row.attempts, row.takenUntil);
    }

    /** Gibt die Aufgabe ungelöst zurück. Der Nächste bekommt eine neue. */
    @Transactional
    public void drop(long userId, long taskId) {
        long missionId = missionOf(taskId);
        missions.lock(missionId);
        if (free(taskId, userId)) {
            boards.changed(missionId);
        }
    }

    /** Die Zeit ist um: Die Aufgabe ist wieder für alle da. */
    @Transactional
    void expire(long taskId) {
        Row row = task(taskId).orElse(null);
        if (row == null || row.userId == null) {
            return;
        }
        missions.lock(row.missionId);
        Row held = task(taskId).filter(r -> "TAKEN".equals(r.state)).orElse(null);
        if (held == null || held.userId == null) {
            return;
        }
        if (held.isTaken(Sql.now())) {
            jobs.scheduleUnique(TaskExpiry.JOB, taskId, held.takenUntil);
        } else if (free(taskId, held.userId)) {
            boards.changed(held.missionId);
        }
    }

    private boolean free(long taskId, long userId) {
        return db.sql("UPDATE mission_tasks SET state = 'OPEN', user_id = NULL, taken_until = NULL, attempts = 0, puzzle_json = NULL "
                + "WHERE id = :id AND state = 'TAKEN' AND user_id = :user").param("id", taskId).param("user", userId).update() > 0;
    }

    /** @param answer Sperren als Felder, Drehungen je Stück, Stufe je Person oder das nächste Suchfeld */
    @Transactional
    public Outcome answer(long userId, long taskId, List<Integer> answer) {
        requireEnabled();
        long missionId = missionOf(taskId);
        Mission mission = service.requireOpen(missions.lock(missionId), userId);
        Instant now = Sql.now();
        Row row = task(taskId).filter(r -> r.isTaken(now) && r.userId == userId)
                .orElseThrow(() -> ApiException.conflict("Die Zeit für diese Aufgabe ist abgelaufen. Du kannst sie noch einmal übernehmen."));
        Puzzle puzzle = json.read(row.puzzleJson, Puzzle.class);
        if (row.kind == PuzzleKind.SEARCH) {
            if (answer.size() != 1 || answer.get(0) < 0 || answer.get(0) >= Puzzles.SEARCH_SIZE * Puzzles.SEARCH_SIZE || puzzle.probes().contains(answer.get(0))) {
                throw ApiException.badRequest("Wähle ein Feld, das noch nicht abgesucht ist.");
            }
            puzzle = puzzle.probed(answer.get(0));
        }
        if (Puzzles.isSolved(puzzle, answer)) {
            return solve(userId, mission, row, now);
        }
        int used = row.kind == PuzzleKind.SEARCH ? puzzle.probes().size() : row.attempts + 1;
        if (used >= (row.kind == PuzzleKind.SEARCH ? puzzle.limit() : ATTEMPTS)) {
            free(taskId, userId);
            boards.changed(missionId);
            return new Outcome(false, true, null, 0);
        }
        db.sql("UPDATE mission_tasks SET attempts = :attempts, puzzle_json = :puzzle::jsonb WHERE id = :id").param("attempts", used)
                .param("puzzle", json.write(puzzle)).param("id", taskId).update();
        return new Outcome(false, false, puzzling(task(taskId).orElseThrow()), 0);
    }

    private Outcome solve(long userId, Mission mission, Row row, Instant now) {
        missions.addReport(mission.id(), userId, "Aufgabe gelöst: " + row.kind.label(), now);
        if (mission.major()) {
            service.quicken(mission, settings.getDouble("board.taskSpeedPercent") / 100, now);
        }
        // Zuletzt, denn das sperrt das Konto. Erst damit ist sicher, wie viele Aufgaben heute noch bezahlt werden.
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        long credits = left(userId, now) > 0 ? settings.getLong("board.taskCredits") : 0;
        db.sql("UPDATE mission_tasks SET state = 'DONE', done_at = :now, taken_until = NULL, puzzle_json = NULL, credits = :credits WHERE id = :id")
                .param("now", Sql.ts(now)).param("credits", credits).param("id", row.id).update();
        boards.changed(mission.id());
        economy.award(userId, credits, 0, "Lagetafel: " + row.kind.label(), "board", mission.id());
        return new Outcome(true, true, null, credits);
    }

    @Override
    public String type() {
        return MissionBoards.JOB;
    }

    /** Nächste Lagemeldung, dazu oft eine neue Aufgabe. */
    @Override
    @Transactional
    public Instant run(long missionId) {
        Mission mission = missions.lock(missionId).filter(m -> m.state() == State.OPEN).orElse(null);
        Board board = mission == null ? null : boards.find(missionId).orElse(null);
        if (board == null) {
            return null;
        }
        Instant now = Sql.now();
        if (board.nextShiftAt().isAfter(now)) {
            return board.nextShiftAt();
        }
        if (boards.present(missionId).isEmpty() || !settings.getBoolean("feature.missionBoards")) {
            // Niemand da oder abgeschaltet: Die Lage ruht, bis sich etwas ändert.
            return now.plus(Duration.ofMinutes(5));
        }
        Instant next = boards.shift(board, now);
        int factor = mission.global() ? GLOBAL_FACTOR : mission.major() ? MAJOR_FACTOR : 1;
        long limit = settings.getLong("board.tasks") * factor;
        long open = rows("t.mission_id = :id", missionId).stream().filter(r -> !"DONE".equals(r.state)).count();
        int made = board.made();
        for (int i = 0; i < (mission.global() ? 3 : mission.major() ? 2 : 1) && made < limit && open < factor; i++, open++, made++) {
            db.sql("INSERT INTO mission_tasks (mission_id, kind) VALUES (:id, :kind)").param("id", missionId).param("kind", board.theme().task(made).name()).update();
        }
        db.sql("UPDATE mission_boards SET tasks_made = :made WHERE mission_id = :id").param("made", made).param("id", missionId).update();
        boards.changed(missionId);
        return next;
    }

    /** Wer die Tafel sieht. */
    public record Audience(Long ownerId, Long allianceId, boolean global) {
    }

    public Optional<Audience> audience(long missionId) {
        return db.sql("SELECT user_id, alliance_id, global FROM missions WHERE id = :id").param("id", missionId)
                .query((rs, i) -> new Audience((Long) rs.getObject(1), (Long) rs.getObject(2), rs.getBoolean(3))).optional();
    }

    /** @param tasks offene Aufgaben, die gerade niemand hat */
    public record Summary(long missionId, double rate, int tasks) {
    }

    /** Lagetafeln aller Einsätze, die der Spieler sieht. */
    public List<Summary> of(long userId) {
        return summaries("(m.user_id = :id AND NOT m.major OR m.global OR m.alliance_id = (SELECT alliance_id FROM alliance_members WHERE user_id = :id))", userId);
    }

    public Optional<Summary> summary(long missionId) {
        return summaries("m.id = :id", missionId).stream().findFirst();
    }

    private List<Summary> summaries(String where, long id) {
        return db.sql("SELECT b.mission_id, b.rate, (SELECT count(*) FROM mission_tasks t WHERE t.mission_id = b.mission_id "
                        + "AND (t.state = 'OPEN' OR t.state = 'TAKEN' AND t.taken_until <= now()))::int AS tasks "
                        + "FROM mission_boards b JOIN missions m ON m.id = b.mission_id WHERE m.state = 'OPEN' AND " + where)
                .param("id", id).query(Summary.class).list();
    }
}
