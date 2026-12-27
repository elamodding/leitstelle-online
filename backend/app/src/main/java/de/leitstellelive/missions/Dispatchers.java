package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.Centers;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Disponenten im Leitstellengebäude. Ist ihr Spieler nicht da, alarmieren sie Fahrzeuge zu Einsätzen, die sich mit den
 * freien Kräften ganz abdecken lassen, auch zu solchen, die der Spieler begonnen hat und bei denen noch etwas fehlt. Sie fordern nach
 * und beantworten alle Sprechwünsche seiner Fahrzeuge. Jeder übernimmt nur eine feste Zahl an Einsätzen am Tag, und für diese
 * gibt es weniger Credits. Jede Leitstelle kümmert sich nur um die Wachen, die ihr zugeordnet sind.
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
    /** Je Leitstelle: Vorher lohnt es nicht, wieder nach einem passenden Einsatz zu suchen. */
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
        Map<Long, Long> running = running(userId);
        if (player == null || staff.isEmpty() && running.isEmpty()) {
            // Die nächste Einstellung plant den Job neu.
            return null;
        }
        Instant now = Sql.now();
        Instant away = player.lastSeen.plus(Duration.ofMinutes(settings.getLong("dispatch.offlineMinutes")));
        if (away.isAfter(now)) {
            return away.plusSeconds(1);
        }
        List<Building> own = buildings.ofUser(userId);
        Map<Long, Long> assigned = Centers.assignments(own);
        Map<Long, Set<Long>> stations = new HashMap<>();
        // Nur Gebäude mit Fahrzeugen, sonst zählte auch die Leitstelle selbst als ihre Wache.
        db.sql("SELECT DISTINCT building_id FROM vehicles WHERE user_id = :user").param("user", userId).query(Long.class).list().stream()
                .filter(assigned::containsKey).forEach(id -> stations.computeIfAbsent(assigned.get(id), c -> new HashSet<>()).add(id));
        Set<Long> all = own.stream().map(Building::id).collect(Collectors.toSet());
        // Hat die Leitstelle inzwischen keine Wachen mehr, helfen alle. Sonst bliebe der Einsatz ohne Verstärkung.
        running.forEach((id, center) -> attempt(() -> support(userId, id, center == null ? all : stations.getOrDefault(center, all)), id));
        Instant watch = running.isEmpty() ? null : now.plus(WATCH);

        if (!settings.getBoolean("feature.dispatchCenter")) {
            return watch != null ? watch : now.plus(Duration.ofHours(1));
        }
        // Wer gar nicht mehr spielt, für den laufen nur noch die begonnenen Einsätze zu Ende.
        if (player.lastSeen.plus(Duration.ofDays(settings.getLong("dispatch.maxDays"))).isBefore(now)) {
            return watch != null ? watch : now.plus(Duration.ofDays(1));
        }
        Set<Long> manned = staff.stream().filter(w -> !w.trainedAt.isAfter(now)).map(Worker::buildingId).collect(Collectors.toCollection(LinkedHashSet::new));
        if (!manned.isEmpty()) {
            answerRequests(userId, running.keySet(), manned.stream().flatMap(c -> stations.getOrDefault(c, Set.of()).stream()).collect(Collectors.toSet()));
            watch = isOut(userId) ? now.plus(WATCH) : watch;
        }
        // Wer noch lernt, fängt vielleicht heute noch an.
        Instant next = staff.stream().map(Worker::trainedAt).filter(t -> t.isAfter(now)).min(Instant::compareTo)
                .filter(t -> t.isBefore(tomorrow())).orElseGet(Dispatchers::tomorrow);
        Instant stop = now.plus(MAX_RUN);
        for (long center : manned) {
            long before = dispatchedToday(userId);
            Instant again = work(player, userId, center, staff, stations.getOrDefault(center, Set.of()), Centers.of(own).size(), stop);
            next = earliest(next, again);
            if (dispatchedToday(userId) > before) {
                // Auf den neuen Einsatz passt jemand auf, auch wenn der nächste erst später dran ist.
                watch = earliest(watch, now.plus(WATCH));
            }
        }
        return earliest(watch, next);
    }

    /** Eine Leitstelle ist an der Reihe. Jede arbeitet für sich und nur mit den Fahrzeugen ihrer Wachen. */
    private Instant work(Player player, long userId, long center, List<Worker> staff, Set<Long> stations, int centers, Instant stop) {
        Instant now = Sql.now();
        long perDay = settings.getLong("dispatch.perDay");
        Worker worker = staff.stream().filter(w -> w.buildingId == center && !w.trainedAt.isAfter(now) && w.handled < perDay).findFirst().orElse(null);
        if (worker == null || dispatchedToday(userId) >= perDay * settings.getLong("dispatch.maxPerCenter") * centers) {
            return tomorrow();
        }
        Duration interval = Duration.ofMinutes(settings.getLong("dispatch.intervalMinutes"));
        if (stations.isEmpty()) {
            // Bald wieder nachsehen, vielleicht bekommt sie inzwischen eine Wache.
            return now.plus(interval.compareTo(WATCH) < 0 ? WATCH : interval);
        }
        Instant due = db.sql("SELECT max(dispatched_at) AS at FROM missions WHERE center_id = :center").param("center", center)
                .query((rs, i) -> new Instant[] {Sql.instant(rs, "at")}).single()[0];
        if (due != null && due.plus(interval).isAfter(now)) {
            return due.plus(interval);
        }
        Instant retry = retries.get(center);
        if (retry != null && retry.isAfter(now)) {
            return retry;
        }
        if (now.isAfter(stop)) {
            // Die Leitstellen davor haben die Zeit gebraucht, beim nächsten Mal warten sie.
            return now.plus(SHORTEST);
        }
        retries.remove(center);
        if (dispatchNext(userId, worker, player, stations, stop)) {
            return now.plus(interval.compareTo(SHORTEST) < 0 ? SHORTEST : interval);
        }
        if (Sql.now().isAfter(stop) && now.isAfter(stop.minus(MAX_RUN.dividedBy(2)))) {
            // Den Großteil der Zeit hatten die Leitstellen davor. Wer selbst zu lange braucht, wartet wie sonst auch, sonst kämen die anderen nie dran.
            return now.plus(SHORTEST);
        }
        // Zwischendurch geht es nur um Sprechwünsche und Nachforderungen, alles durchzurechnen kostet viele Routen.
        retries.put(center, now.plus(interval));
        return now.plus(interval.compareTo(WATCH) < 0 ? WATCH : interval);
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

    /** Laufende Einsätze mit der Leitstelle, die sie übernommen hat. */
    private Map<Long, Long> running(long userId) {
        Map<Long, Long> result = new LinkedHashMap<>();
        db.sql("SELECT id, center_id FROM missions WHERE user_id = :user AND state = 'OPEN' AND dispatched_at IS NOT NULL ORDER BY id")
                .param("user", userId).query((RowCallbackHandler) rs -> result.put(rs.getLong(1), Sql.nullableLong(rs, "center_id")));
        return result;
    }

    /** Sprechwünsche beantworten und nachfordern, wenn sich die Lage verschärft hat. */
    private void support(long userId, long missionId, Set<Long> stations) {
        transports.waitingAt(missionId, userId).forEach(vehicle -> answer(userId, vehicle, missionId));
        Set<Long> more = missionService.reinforcements(userId, missionId, stations, false);
        if (!more.isEmpty()) {
            missionService.alarm(userId, missionId, more, Busy.REJECT);
            attempt(() -> bringPartners(userId, missionId, more), missionId);
        }
    }

    /**
     * Fest gekoppelte Fahrzeuge kommen mit, soweit sie gerade frei sind. Immer erst nach dem Abschluss der Disposition: So hält ein
     * fehlendes den Einsatz nicht auf, und die Wachen werden je Alarm aufsteigend gesperrt.
     */
    private void bringPartners(long userId, long missionId, Set<Long> alarmed) {
        Set<Long> partners = alarmed.isEmpty() ? Set.of() : new TreeSet<>(db.sql("SELECT p.id FROM vehicles v JOIN vehicles p ON p.id = v.partner_id WHERE v.id IN (:ids) AND v.current_mission_id = :mission "
                        + "AND p.status IN (1, 2) AND p.current_mission_id IS NULL AND p.staging_id IS NULL AND NOT EXISTS (SELECT 1 FROM container_errands e WHERE e.vehicle_id = p.id) "
                        + "AND NOT EXISTS (SELECT 1 FROM patrol_runs r WHERE r.vehicle_id = p.id)").param("ids", alarmed).param("mission", missionId)
                .query(Long.class).list());
        if (!partners.isEmpty()) {
            missionService.alarm(userId, missionId, partners, Busy.REJECT);
        }
    }

    /** Auch bei Einsätzen, die der Spieler selbst begonnen hat. Sonst stünden seine Fahrzeuge dort, bis er zurückkommt. */
    private void answerRequests(long userId, Set<Long> supported, Set<Long> stations) {
        db.sql("SELECT id, current_mission_id, building_id FROM vehicles WHERE user_id = :user AND status = 5 AND current_mission_id IS NOT NULL ORDER BY id")
                .param("user", userId).query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3)}).list()
                .stream().filter(v -> !supported.contains(v[1]) && stations.contains(v[2])).forEach(v -> answer(userId, v[0], v[1]));
    }

    private void answer(long userId, long vehicleId, long missionId) {
        attempt(() -> transports.departToNearest(userId, vehicleId), missionId);
    }

    private boolean isOut(long userId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM vehicles WHERE user_id = :user AND current_mission_id IS NOT NULL)")
                .param("user", userId).query(Boolean.class).single();
    }

    /** Erst die Einsätze, die es schon gibt. Passt keiner, entsteht ein neuer. */
    private boolean dispatchNext(long userId, Worker worker, Player player, Set<Long> stations, Instant stop) {
        for (long id : missionService.coverable(userId, missions.dispatchable(userId), stations)) {
            if (Sql.now().isAfter(stop)) {
                return false;
            }
            if (dispatch(userId, id, worker, stations)) {
                follow(userId, id);
                return true;
            }
        }
        // Wer pausiert hat, will keine neuen Einsätze.
        for (int i = 0; !player.paused && i < DRAWS && Sql.now().isBefore(stop); i++) {
            if (dispatchNew(userId, worker, stations)) {
                return true;
            }
        }
        return false;
    }

    /** Ein neuer Einsatz, für den gerade niemand frei ist, entsteht gar nicht erst. Sonst sammelten sich immer mehr an. */
    private boolean dispatchNew(long userId, Worker worker, Set<Long> stations) {
        AtomicLong mission = new AtomicLong();
        attempt(() -> mission.set(Objects.requireNonNullElse(tx.execute(status -> {
            long id = generator.spawn(userId, stations).filter(m -> dispatch(userId, m, worker, stations)).orElse(0L);
            if (id == 0) {
                status.setRollbackOnly();
            }
            return id;
        }), 0L)), 0);
        if (mission.get() == 0) {
            return false;
        }
        follow(userId, mission.get());
        return true;
    }

    private void follow(long userId, long missionId) {
        attempt(() -> bringPartners(userId, missionId, new TreeSet<>(db.sql("SELECT id FROM vehicles WHERE user_id = :user AND current_mission_id = :mission")
                .param("user", userId).param("mission", missionId).query(Long.class).list())), missionId);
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
    private boolean dispatch(long userId, long missionId, Worker worker, Set<Long> stations) {
        AtomicBoolean done = new AtomicBoolean();
        attempt(() -> done.set(Boolean.TRUE.equals(tx.execute(status -> {
            boolean alarmed = missions.lock(missionId).filter(m -> m.state() == State.OPEN && m.dispatcher() == null)
                    .map(m -> alarm(userId, m, worker, stations)).orElse(false);
            if (!alarmed) {
                status.setRollbackOnly();
            }
            return alarmed;
        }))), missionId);
        return done.get();
    }

    private boolean alarm(long userId, Mission mission, Worker worker, Set<Long> stations) {
        long id = mission.id();
        calls.classifyCorrectly(id);
        Set<Long> chosen = missionService.reinforcements(userId, id, stations, true);
        // Lehnt ein Fahrzeug ab, etwa weil die Credits für den Notarzt fehlen, bliebe der Einsatz unvollständig.
        if (chosen.isEmpty() || !missionService.alarm(userId, id, chosen, Busy.REJECT).rejected().isEmpty()) {
            return false;
        }
        Instant now = Sql.now();
        double factor = settings.getDouble("dispatch.creditsFactor");
        missions.markDispatched(id, worker.name, worker.buildingId, now, factor);
        missions.addReport(id, null, "Disponiert von " + worker.name + " (" + worker.kind + "). Dafür gibt es "
                + Math.round(factor * 100) + " % der Credits.", now);
        db.sql("UPDATE dispatchers SET handled = CASE WHEN shift_day = :day THEN handled + 1 ELSE 1 END, shift_day = :day "
                + "WHERE id = :id").param("day", LocalDate.now(ZONE)).param("id", worker.id).update();
        missionService.changed(mission);
        buildings.find(worker.buildingId).ifPresent(buildings::changed);
        return true;
    }
}
