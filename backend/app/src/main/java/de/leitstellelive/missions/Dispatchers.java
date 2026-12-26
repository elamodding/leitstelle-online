package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.MissionService.Busy;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.staff.CourseService;
import de.leitstellelive.staff.SalaryService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Disponenten im Leitstellengebäude. Ist ihr Spieler nicht da, alarmieren sie Fahrzeuge zu Einsätzen, die sich mit den
 * freien Kräften ganz abdecken lassen, auch zu solchen, die der Spieler begonnen hat und bei denen noch etwas fehlt. Sie fordern nach
 * und beantworten alle Sprechwünsche seiner Fahrzeuge. Jeder übernimmt nur eine feste Zahl an Einsätzen am Tag, und für diese
 * gibt es weniger Credits.
 */
@Service
@Order(2)
public class Dispatchers implements JobHandler, ApplicationRunner {

    static final String JOB = "mission.dispatch";
    private static final Logger log = LoggerFactory.getLogger(Dispatchers.class);
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** So oft sehen sie nach Einsätzen, die sie schon disponiert haben. */
    private static final Duration WATCH = Duration.ofMinutes(2);
    private static final Duration SHORTEST = Duration.ofMinutes(1);
    private static final int LOG_SIZE = 50;
    /** So oft würfeln sie einen neuen Einsatz aus, wenn die freien Fahrzeuge für den vorigen nicht reichen. */
    private static final int DRAWS = 3;
    /** Deutlich kürzer als die Reservierung eines Jobs, sonst liefe er doppelt. */
    private static final Duration MAX_RUN = Duration.ofSeconds(20);

    /** Von einem Disponenten bearbeiteter Einsatz. */
    public record Entry(long missionId, String keyword, String address, String dispatcher, Instant at, String state, long credits) {
    }

    private record Worker(long id, long buildingId, String name, Instant trainedAt, int handled, String kind) {
    }

    private record Player(Instant lastSeen, boolean paused) {
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final MissionRepository missions;
    private final MissionService missionService;
    private final MissionGenerator generator;
    private final EmergencyCalls calls;
    private final TransportService transports;
    private final BoosterService boosters;
    private final EconomyService economy;
    private final SalaryService salaries;
    private final GameSettings settings;
    private final JobService jobs;
    private final TransactionTemplate tx;
    /** Vorher lohnt es nicht, wieder nach einem passenden Einsatz zu suchen. */
    private final Map<Long, Instant> retries = new ConcurrentHashMap<>();

    Dispatchers(JdbcClient db, BuildingService buildings, MissionRepository missions, MissionService missionService,
                MissionGenerator generator, EmergencyCalls calls, TransportService transports, BoosterService boosters,
                EconomyService economy, SalaryService salaries, GameSettings settings, JobService jobs, TransactionTemplate tx) {
        this.db = db;
        this.buildings = buildings;
        this.missions = missions;
        this.missionService = missionService;
        this.generator = generator;
        this.calls = calls;
        this.transports = transports;
        this.boosters = boosters;
        this.economy = economy;
        this.salaries = salaries;
        this.settings = settings;
        this.jobs = jobs;
        this.tx = tx;
    }

    /** Falls der Job eines Spielers verloren ging, etwa mit einem eingespielten Backup. */
    @Override
    public void run(ApplicationArguments args) {
        db.sql("SELECT DISTINCT b.user_id FROM dispatchers d JOIN buildings b ON b.id = d.building_id").query(Long.class).list()
                .forEach(id -> jobs.scheduleUnique(JOB, id, Sql.now()));
    }

    /** Stellt jemanden ein. Die Ausbildung beginnt sofort und findet im Gebäude statt. */
    @Transactional
    public Building hire(long userId, long buildingId) {
        Building center = require(userId, buildingId);
        if (center.unfinished()) {
            throw ApiException.conflict("Dieses Gebäude ist noch im Bau.");
        }
        if (center.control().dispatchers().size() >= settings.getLong("dispatch.maxPerCenter")) {
            throw ApiException.conflict("Alle Arbeitsplätze in dieser Leitstelle sind besetzt.");
        }
        Instant now = Sql.now();
        Instant trained = now.plusMillis(CourseService.length(settings.getLong("dispatch.trainingMinutes")
                * settings.getDouble("trainings.durationFactor") / boosters.factor(userId, Kind.TRAINING)));
        String name = settings.randomName();
        db.sql("INSERT INTO dispatchers (building_id, name, hired_at, trained_at) VALUES (:building, :name, :now, :trained)")
                .param("building", buildingId).param("name", name).param("now", Sql.ts(now)).param("trained", Sql.ts(trained)).update();
        jobs.scheduleUnique(JOB, userId, trained);
        jobs.pullForward(JOB, userId, trained);
        salaries.plan(userId);
        buildings.changed(center);
        long cost = settings.getLong("dispatch.hireCost");
        if (cost > 0) {
            economy.book(userId, -cost, "Ausbildung zum Disponenten: " + name, "dispatcher", buildingId);
            buildings.requireFirstVehicleAffordable(userId);
        }
        return buildings.find(buildingId).orElseThrow();
    }

    @Transactional
    public Building dismiss(long userId, long buildingId, long dispatcherId) {
        Building center = require(userId, buildingId);
        if (db.sql("DELETE FROM dispatchers WHERE id = :id AND building_id = :building").param("id", dispatcherId)
                .param("building", buildingId).update() == 0) {
            throw ApiException.notFound("Diesen Disponenten gibt es hier nicht mehr.");
        }
        buildings.changed(center);
        return buildings.find(buildingId).orElseThrow();
    }

    /** Die zuletzt von Disponenten bearbeiteten Einsätze, der neueste zuerst. */
    public List<Entry> log(long userId) {
        return db.sql("SELECT id, keyword, address, dispatcher, dispatched_at, state, credits FROM missions "
                        + "WHERE user_id = :user AND dispatched_at IS NOT NULL ORDER BY dispatched_at DESC LIMIT :limit")
                .param("user", userId).param("limit", LOG_SIZE)
                .query((rs, i) -> new Entry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        Sql.instant(rs, "dispatched_at"), rs.getString(6), rs.getLong(7))).list();
    }

    private Building require(long userId, long buildingId) {
        return buildings.lock(buildingId).filter(b -> b.userId() == userId && b.control() != null)
                .orElseThrow(() -> ApiException.notFound("Leitstelle nicht gefunden."));
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long userId) {
        List<Worker> staff = staff(userId);
        Player player = db.sql("SELECT last_seen, game_speed = 0 AS paused FROM users WHERE id = :id").param("id", userId)
                .query((rs, i) -> new Player(Sql.instant(rs, "last_seen"), rs.getBoolean("paused"))).optional().orElse(null);
        List<Long> running = running(userId);
        if (player == null || staff.isEmpty() && running.isEmpty()) {
            // Die nächste Einstellung plant den Job neu.
            return null;
        }
        Instant now = Sql.now();
        Instant away = player.lastSeen.plus(Duration.ofMinutes(settings.getLong("dispatch.offlineMinutes")));
        if (away.isAfter(now)) {
            return away.plusSeconds(1);
        }
        running.forEach(id -> attempt(() -> support(userId, id), id));
        Instant watch = running.isEmpty() ? null : now.plus(WATCH);

        if (!settings.getBoolean("feature.dispatchCenter")) {
            return watch != null ? watch : now.plus(Duration.ofHours(1));
        }
        // Wer gar nicht mehr spielt, für den laufen nur noch die begonnenen Einsätze zu Ende.
        if (player.lastSeen.plus(Duration.ofDays(settings.getLong("dispatch.maxDays"))).isBefore(now)) {
            return watch != null ? watch : now.plus(Duration.ofDays(1));
        }
        if (staff.stream().anyMatch(w -> !w.trainedAt.isAfter(now))) {
            answerRequests(userId, running);
            watch = isOut(userId) ? now.plus(WATCH) : watch;
        }
        long perDay = settings.getLong("dispatch.perDay");
        Worker worker = staff.stream().filter(w -> !w.trainedAt.isAfter(now) && w.handled < perDay).findFirst().orElse(null);
        if (worker == null || dispatchedToday(userId) >= perDay * settings.getLong("dispatch.maxPerCenter") * centers(userId)) {
            Instant next = worker != null ? tomorrow() : staff.stream().map(Worker::trainedAt).filter(t -> t.isAfter(now)).min(Instant::compareTo)
                    .filter(t -> t.isBefore(tomorrow())).orElseGet(Dispatchers::tomorrow);
            return earliest(watch, next);
        }
        // Jede besetzte Leitstelle arbeitet für sich, mit zweien geht es also doppelt so schnell.
        long manned = staff.stream().filter(w -> !w.trainedAt.isAfter(now)).map(Worker::buildingId).distinct().count();
        Duration interval = Duration.ofMinutes(settings.getLong("dispatch.intervalMinutes")).dividedBy(manned);
        Instant due = db.sql("SELECT max(dispatched_at) AS at FROM missions WHERE user_id = :user").param("user", userId)
                .query((rs, i) -> new Instant[] {Sql.instant(rs, "at")}).single()[0];
        if (due != null && due.plus(interval).isAfter(now)) {
            return earliest(watch, due.plus(interval));
        }
        Instant retry = retries.get(userId);
        if (retry != null && retry.isAfter(now)) {
            return earliest(watch, retry);
        }
        retries.remove(userId);
        if (dispatchNext(userId, worker, player)) {
            return earliest(now.plus(WATCH), now.plus(interval.compareTo(SHORTEST) < 0 ? SHORTEST : interval));
        }
        // Zwischendurch geht es nur um Sprechwünsche und Nachforderungen, alles durchzurechnen kostet viele Routen.
        retries.put(userId, now.plus(interval));
        return earliest(watch, now.plus(interval.compareTo(WATCH) < 0 ? WATCH : interval));
    }

    private static Instant earliest(Instant a, Instant b) {
        return a == null || b.isBefore(a) ? b : a;
    }

    private static Instant tomorrow() {
        return LocalDate.now(ZONE).plusDays(1).atStartOfDay(ZONE).toInstant().plusSeconds(60);
    }

    /** Ausgebildete zuerst, darunter die mit den wenigsten Einsätzen heute. */
    private List<Worker> staff(long userId) {
        return db.sql("SELECT d.id, d.building_id, d.name, d.trained_at, CASE WHEN d.shift_day = :day THEN d.handled ELSE 0 END AS handled, "
                        + "coalesce(b.control_kind, 'ILS') AS kind FROM dispatchers d JOIN buildings b ON b.id = d.building_id "
                        + "WHERE b.user_id = :user ORDER BY handled, d.id").param("day", LocalDate.now(ZONE)).param("user", userId)
                .query((rs, i) -> new Worker(rs.getLong("id"), rs.getLong("building_id"), rs.getString("name"), Sql.instant(rs, "trained_at"),
                        rs.getInt("handled"), rs.getString("kind"))).list();
    }

    /** Entlassen und neu Einstellen bringt so höchstens das Pensum der voll besetzten Leitstellen. */
    private long dispatchedToday(long userId) {
        return db.sql("SELECT count(*) FROM missions WHERE user_id = :user AND dispatched_at >= :start").param("user", userId)
                .param("start", Sql.ts(LocalDate.now(ZONE).atStartOfDay(ZONE).toInstant())).query(Long.class).single();
    }

    private long centers(long userId) {
        return buildings.ofUser(userId).stream().filter(b -> b.control() != null && !b.unfinished()).count();
    }

    private List<Long> running(long userId) {
        return db.sql("SELECT id FROM missions WHERE user_id = :user AND state = 'OPEN' AND dispatched_at IS NOT NULL ORDER BY id")
                .param("user", userId).query(Long.class).list();
    }

    /** Sprechwünsche beantworten und nachfordern, wenn sich die Lage verschärft hat. */
    private void support(long userId, long missionId) {
        transports.waitingAt(missionId, userId).forEach(vehicle -> answer(userId, vehicle, missionId));
        Set<Long> more = missionService.reinforcements(userId, missionId, false);
        if (!more.isEmpty()) {
            missionService.alarm(userId, missionId, more, Busy.REJECT);
        }
    }

    /** Auch bei Einsätzen, die der Spieler selbst begonnen hat. Sonst stünden seine Fahrzeuge dort, bis er zurückkommt. */
    private void answerRequests(long userId, List<Long> supported) {
        db.sql("SELECT id, current_mission_id FROM vehicles WHERE user_id = :user AND status = 5 AND current_mission_id IS NOT NULL ORDER BY id")
                .param("user", userId).query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}).list()
                .stream().filter(v -> !supported.contains(v[1])).forEach(v -> answer(userId, v[0], v[1]));
    }

    private void answer(long userId, long vehicleId, long missionId) {
        attempt(() -> transports.departToNearest(userId, vehicleId), missionId);
    }

    private boolean isOut(long userId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM vehicles WHERE user_id = :user AND current_mission_id IS NOT NULL)")
                .param("user", userId).query(Boolean.class).single();
    }

    /** Erst die Einsätze, die es schon gibt. Passt keiner, entsteht ein neuer. */
    private boolean dispatchNext(long userId, Worker worker, Player player) {
        Instant stop = Sql.now().plus(MAX_RUN);
        for (long id : missionService.coverable(userId, missions.dispatchable(userId))) {
            if (Sql.now().isAfter(stop)) {
                return false;
            }
            if (dispatch(userId, id, worker)) {
                return true;
            }
        }
        // Wer pausiert hat, will keine neuen Einsätze.
        for (int i = 0; !player.paused && i < DRAWS && Sql.now().isBefore(stop); i++) {
            if (dispatchNew(userId, worker)) {
                return true;
            }
        }
        return false;
    }

    /** Ein neuer Einsatz, für den gerade niemand frei ist, entsteht gar nicht erst. Sonst sammelten sich immer mehr an. */
    private boolean dispatchNew(long userId, Worker worker) {
        AtomicBoolean done = new AtomicBoolean();
        attempt(() -> tx.executeWithoutResult(status -> {
            done.set(generator.spawn(userId).map(id -> dispatch(userId, id, worker)).orElse(false));
            if (!done.get()) {
                status.setRollbackOnly();
            }
        }), 0);
        return done.get();
    }

    private interface Step {
        void run();
    }

    /** Ein misslungener Einsatz hält die übrigen nicht auf. */
    private static void attempt(Step step, long missionId) {
        try {
            step.run();
        } catch (RuntimeException e) {
            log.info("Disposition von Einsatz {} nicht möglich: {}", missionId, e.toString());
        }
    }

    /**
     * Einstufung, Alarm und Vermerk gelten nur zusammen. Sonst bliebe nach einem Fehler ein Einsatz zurück, um den sich
     * niemand kümmert oder der voll vergütet wird.
     */
    private boolean dispatch(long userId, long missionId, Worker worker) {
        AtomicBoolean done = new AtomicBoolean();
        attempt(() -> done.set(Boolean.TRUE.equals(tx.execute(status -> {
            boolean alarmed = missions.lock(missionId).filter(m -> m.state() == State.OPEN && m.dispatcher() == null)
                    .map(m -> alarm(userId, m, worker)).orElse(false);
            if (!alarmed) {
                status.setRollbackOnly();
            }
            return alarmed;
        }))), missionId);
        return done.get();
    }

    private boolean alarm(long userId, Mission mission, Worker worker) {
        long id = mission.id();
        calls.classifyCorrectly(id);
        Set<Long> chosen = missionService.reinforcements(userId, id, true);
        // Lehnt ein Fahrzeug ab, etwa weil die Credits für den Notarzt fehlen, bliebe der Einsatz unvollständig.
        if (chosen.isEmpty() || !missionService.alarm(userId, id, chosen, Busy.REJECT).rejected().isEmpty()) {
            return false;
        }
        Instant now = Sql.now();
        double factor = settings.getDouble("dispatch.creditsFactor");
        missions.markDispatched(id, worker.name, now, factor);
        missions.addReport(id, null, "Disponiert von " + worker.name + " (" + worker.kind + "). Dafür gibt es "
                + Math.round(factor * 100) + " % der Credits.", now);
        db.sql("UPDATE dispatchers SET handled = CASE WHEN shift_day = :day THEN handled + 1 ELSE 1 END, shift_day = :day "
                + "WHERE id = :id").param("day", LocalDate.now(ZONE)).param("id", worker.id).update();
        missionService.changed(mission);
        buildings.find(worker.buildingId).ifPresent(buildings::changed);
        return true;
    }
}
