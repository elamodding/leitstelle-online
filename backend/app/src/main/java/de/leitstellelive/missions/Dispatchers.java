package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Dispatcher;
import de.leitstellelive.buildings.BuildingService.Mode;
import de.leitstellelive.buildings.BuildingService.Rules;
import de.leitstellelive.buildings.BuildingService.Shift;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.Centers;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.MissionService.Area;
import de.leitstellelive.missions.MissionService.Busy;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.staff.CourseService;
import de.leitstellelive.staff.SalaryService;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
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
 * gibt es weniger Credits. Jede Leitstelle kümmert sich nur um die Wachen, die ihr zugeordnet sind, und hält sich an die
 * Vorgaben ihres Spielers. Danach hilft sie auf Wunsch auch, während er spielt.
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
    private static final int FOCUS_LEVEL = 2;
    private static final int LEAD_LEVEL = 3;
    private static final int LOG_SIZE = 50;
    /** So oft würfeln sie einen neuen Einsatz aus, wenn die freien Fahrzeuge für den vorigen nicht reichen. */
    private static final int DRAWS = 3;
    /** Deutlich kürzer als die Reservierung eines Jobs, sonst liefe er doppelt. */
    private static final Duration MAX_RUN = Duration.ofSeconds(20);

    /** Von einem Disponenten bearbeiteter Einsatz. */
    public record Entry(long missionId, String keyword, String address, String dispatcher, Instant at, String state, long credits, Long centerId) {
    }

    /** @param quota so viele Einsätze übernimmt er am Tag */
    private record Worker(Dispatcher person, int handled, long quota) {
        boolean onDuty(Instant now) {
            return person.shift().covers(now.atZone(ZONE).getHour()) && !learning(now);
        }

        boolean learning(Instant now) {
            return person.trainedAt().isAfter(now) || person.focusUntil() != null && person.focusUntil().isAfter(now);
        }

        boolean hasTime() {
            return handled < quota;
        }

        boolean knows(String org, Instant now) {
            return org.equals(person.focus()) && !learning(now);
        }
    }

    private record Player(Instant lastSeen, boolean paused, boolean here) {
    }

    /** Eine Leitstelle mit ihren Leuten und Wachen. */
    private record Desk(Building building, List<Worker> staff, Area area) {
        long id() {
            return building.id();
        }

        Catalog.Control gear() {
            return building.control().gear();
        }

        Rules rules() {
            return building.control().rules();
        }
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final MissionRepository missions;
    private final MissionService missionService;
    private final StationCover cover;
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
                StationCover cover, MissionGenerator generator, EmergencyCalls calls, TransportService transports, BoosterService boosters,
                EconomyService economy, SalaryService salaries, GameSettings settings, JobService jobs, TransactionTemplate tx) {
        this.db = db;
        this.buildings = buildings;
        this.missions = missions;
        this.missionService = missionService;
        this.cover = cover;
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
        if (center.control().dispatchers().size() >= buildings.desks(center)) {
            throw ApiException.conflict("Alle Arbeitsplätze in dieser Leitstelle sind besetzt.");
        }
        Instant now = Sql.now();
        Instant trained = now.plusMillis(length(userId, center, "dispatch.trainingMinutes"));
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

    private long length(long userId, Building center, String setting) {
        return CourseService.length(settings.getLong(setting) * settings.getDouble("trainings.durationFactor")
                * (1 - center.control().gear().training() / 100.0) / boosters.factor(userId, Kind.TRAINING));
    }

    /** Stufe 1 bis 5 nach der Zahl der übernommenen Einsätze. */
    private int level(int experience) {
        return 1 + (int) IntStream.rangeClosed(2, 5).filter(n -> experience >= settings.getLong("dispatch.level" + n)).count();
    }

    /** Fachlehrgang für die Einsätze einer Organisation. Er ersetzt einen früheren. */
    @Transactional
    public Building specialize(long userId, long buildingId, long dispatcherId, String org) {
        Building center = require(userId, buildingId);
        Dispatcher person = person(center, dispatcherId);
        Instant now = Sql.now();
        if (!center.control().gear().courses()) {
            throw ApiException.conflict("Fachlehrgänge brauchen die Erweiterung „Schulungsraum“.");
        }
        if (level(person.experience()) < FOCUS_LEVEL) {
            throw ApiException.conflict("Einen Fachlehrgang gibt es ab Stufe " + FOCUS_LEVEL + ".");
        }
        if (person.trainedAt().isAfter(now) || person.focusUntil() != null && person.focusUntil().isAfter(now)) {
            throw ApiException.conflict(person.name() + " lernt gerade schon.");
        }
        if (org.equals(person.focus())) {
            throw ApiException.conflict("Diesen Fachlehrgang hat " + person.name() + " schon.");
        }
        Instant until = now.plusMillis(length(userId, center, "dispatch.focusMinutes"));
        long cost = settings.getLong("dispatch.focusCost");
        if (cost > 0) {
            economy.book(userId, -cost, "Fachlehrgang für Disponenten: " + person.name(), "dispatcher", buildingId);
            buildings.requireFirstVehicleAffordable(userId);
        }
        // Erst das Konto, dann der Disponent: In dieser Reihenfolge sperrt auch der Alarm.
        db.sql("UPDATE dispatchers SET focus = :org, focus_until = :until WHERE id = :id").param("org", org).param("until", Sql.ts(until)).param("id", dispatcherId).update();
        jobs.scheduleUnique(JOB, userId, until);
        jobs.pullForward(JOB, userId, until);
        buildings.changed(center);
        return buildings.find(buildingId).orElseThrow();
    }

    /** Schicht und Schichtleitung. In jeder Leitstelle gibt es höchstens einen Schichtleiter. */
    @Transactional
    public Building roster(long userId, long buildingId, long dispatcherId, Shift shift, boolean lead) {
        Building center = require(userId, buildingId);
        Dispatcher person = person(center, dispatcherId);
        if (lead && !person.lead()) {
            if (level(person.experience()) < LEAD_LEVEL) {
                throw ApiException.conflict("Die Schicht leiten kann man ab Stufe " + LEAD_LEVEL + ".");
            }
            db.sql("UPDATE dispatchers SET lead = false WHERE building_id = :building AND lead").param("building", buildingId).update();
        }
        db.sql("UPDATE dispatchers SET shift = :shift, lead = :lead WHERE id = :id").param("shift", shift.name()).param("lead", lead).param("id", dispatcherId).update();
        wake(userId, center.id());
        buildings.changed(center);
        return buildings.find(buildingId).orElseThrow();
    }

    /** Vorgaben des Spielers. Sie gelten sofort. */
    @Transactional
    public Building setRules(long userId, long buildingId, Rules rules) {
        Building center = buildings.setRules(userId, buildingId, rules);
        wake(userId, buildingId);
        return center;
    }

    private void wake(long userId, long center) {
        retries.remove(center);
        // Einen Moment später, dann ist diese Änderung gespeichert.
        jobs.pullForward(JOB, userId, Sql.now().plusSeconds(5));
    }

    private static Dispatcher person(Building center, long id) {
        return center.control().dispatchers().stream().filter(d -> d.id() == id).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diesen Disponenten gibt es hier nicht mehr."));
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

    /**
     * @param days  letzte zwei Wochen, nur Tage mit Einsätzen
     * @param orgs  Einsätze je Organisation in dieser Zeit
     */
    public record Report(long id, List<Day> days, Map<String, Long> orgs) {
    }

    public record Day(LocalDate day, long missions, long credits) {
    }

    /** Was die Leitstellen des Spielers in den letzten zwei Wochen übernommen haben. */
    public List<Report> reports(long userId) {
        List<Long> centers = Centers.of(buildings.ofUser(userId)).stream().map(Building::id).toList();
        if (centers.isEmpty()) {
            return List.of();
        }
        record Row(long center, LocalDate day, String org, long missions, long credits) {
        }
        List<Row> rows = db.sql("""
                        SELECT center_id, (dispatched_at AT TIME ZONE 'Europe/Berlin')::date AS day, org, count(*) AS missions, coalesce(sum(credits) FILTER (WHERE state = 'DONE'), 0) AS credits
                        FROM missions WHERE center_id IN (:centers) AND dispatched_at >= :since GROUP BY 1, 2, 3 ORDER BY 2""")
                .param("centers", centers).param("since", Sql.ts(LocalDate.now(ZONE).minusDays(13).atStartOfDay(ZONE).toInstant()))
                .query((rs, i) -> new Row(rs.getLong(1), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getLong(4), rs.getLong(5))).list();
        return centers.stream().map(id -> {
            List<Row> own = rows.stream().filter(r -> r.center == id).toList();
            Map<LocalDate, Day> days = new TreeMap<>();
            own.forEach(r -> days.merge(r.day, new Day(r.day, r.missions, r.credits), (a, b) -> new Day(a.day, a.missions + b.missions, a.credits + b.credits)));
            return new Report(id, List.copyOf(days.values()), own.stream().collect(Collectors.groupingBy(Row::org, TreeMap::new, Collectors.summingLong(Row::missions))));
        }).toList();
    }

    /** Die zuletzt von Disponenten bearbeiteten Einsätze, der neueste zuerst. */
    public List<Entry> log(long userId, Long centerId) {
        return db.sql("SELECT id, keyword, address, dispatcher, dispatched_at, state, credits, center_id FROM missions "
                        + "WHERE user_id = :user AND dispatched_at IS NOT NULL AND (CAST(:center AS bigint) IS NULL OR center_id IS NULL OR center_id = :center) ORDER BY dispatched_at DESC LIMIT :limit")
                .param("user", userId).param("center", centerId, Types.BIGINT).param("limit", LOG_SIZE)
                .query((rs, i) -> new Entry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        Sql.instant(rs, "dispatched_at"), rs.getString(6), rs.getLong(7), Sql.nullableLong(rs, "center_id"))).list();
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
        List<Building> own = buildings.ofUser(userId);
        Player player = db.sql("SELECT last_seen, game_speed = 0 AS paused FROM users WHERE id = :id").param("id", userId)
                .query((rs, i) -> new Player(Sql.instant(rs, "last_seen"), rs.getBoolean("paused"),
                        Sql.instant(rs, "last_seen").plus(Duration.ofMinutes(settings.getLong("dispatch.offlineMinutes"))).isAfter(Sql.now()))).optional().orElse(null);
        Map<Long, Long> running = running(userId);
        if (player == null || running.isEmpty() && own.stream().allMatch(b -> b.control() == null || b.control().dispatchers().isEmpty())) {
            // Die nächste Einstellung plant den Job neu.
            return null;
        }
        Instant now = Sql.now();
        Instant away = player.lastSeen.plus(Duration.ofMinutes(settings.getLong("dispatch.offlineMinutes"))).plusSeconds(1);
        Map<Long, Desk> desks = desks(userId, own);
        if (player.here && desks.values().stream().allMatch(d -> d.rules().mode() == Mode.AWAY)) {
            return away;
        }
        Area all = new Area(own.stream().collect(Collectors.toMap(Building::id, Building::position)), 0, 0);
        // Hat die Leitstelle inzwischen keine Wachen mehr, helfen alle. Sonst bliebe der Einsatz ohne Verstärkung.
        running.forEach((id, center) -> {
            Desk desk = center == null ? null : desks.get(center);
            // Ist der Spieler da, kümmert er sich selbst, außer er hat es anders eingestellt.
            if (!player.here || desk != null && desk.rules().mode() == Mode.ALWAYS) {
                attempt(() -> support(userId, id, desk == null || desk.area.stations().isEmpty() ? all : desk.area.unlimited()), id);
            }
        });
        Instant watch = running.isEmpty() ? null : now.plus(WATCH);

        if (!settings.getBoolean("feature.dispatchCenter")) {
            return watch != null ? watch : now.plus(Duration.ofHours(1));
        }
        // Wer gar nicht mehr spielt, für den laufen nur noch die begonnenen Einsätze zu Ende.
        if (player.lastSeen.plus(Duration.ofDays(settings.getLong("dispatch.maxDays"))).isBefore(now)) {
            return watch != null ? watch : now.plus(Duration.ofDays(1));
        }
        List<Desk> manned = desks.values().stream().filter(d -> d.staff.stream().anyMatch(w -> !w.person.trainedAt().isAfter(now)))
                .filter(d -> !player.here || d.rules().mode() != Mode.AWAY).toList();
        if (!manned.isEmpty()) {
            Set<Long> answered = manned.stream().flatMap(d -> d.area.stations().keySet().stream()).collect(Collectors.toSet());
            answerRequests(userId, player.here ? Set.of() : running.keySet(), answered);
            watch = isOut(userId) ? now.plus(player.here ? SHORTEST : WATCH) : watch;
        }
        // Wer noch lernt, fängt vielleicht heute noch an.
        Instant next = desks.values().stream().flatMap(d -> d.staff.stream()).flatMap(w -> Stream.of(w.person.trainedAt(), w.person.focusUntil()))
                .filter(t -> t != null && t.isAfter(now)).min(Instant::compareTo)
                .filter(t -> t.isBefore(tomorrow())).orElseGet(Dispatchers::tomorrow);
        if (player.here) {
            // Geht er zwischendurch, übernehmen auch die anderen Leitstellen, und wer hilft, sieht jede Minute nach.
            next = earliest(next, earliest(away, now.plus(SHORTEST)));
        }
        Instant stop = now.plus(MAX_RUN);
        // Entlassen und neu Einstellen bringt so höchstens das Pensum der voll besetzten Leitstellen.
        long most = desks.values().stream().mapToLong(d -> Math.max(buildings.desks(d.building) * (settings.getLong("dispatch.perDay") + d.gear().perDay()),
                d.staff.stream().mapToLong(Worker::quota).sum())).sum();
        for (Desk desk : manned) {
            if (player.here && desk.rules().mode() != Mode.ALWAYS) {
                continue;
            }
            if (desk.rules().cover() && desk.staff.stream().anyMatch(w -> w.onDuty(now))) {
                try {
                    cover.fill(userId, desk.area.stations().keySet(), desk.rules().reserve());
                } catch (RuntimeException e) {
                    log.info("Wachbesetzung durch Leitstelle {} nicht möglich: {}", desk.building.id(), e.toString());
                }
            }
            long before = dispatchedToday(userId);
            Instant again = work(player, userId, desk, most, stop);
            next = earliest(next, again);
            if (dispatchedToday(userId) > before) {
                // Auf den neuen Einsatz passt jemand auf, auch wenn der nächste erst später dran ist.
                watch = earliest(watch, now.plus(WATCH));
            }
        }
        return earliest(watch, next);
    }

    /** Alle fertigen Leitstellen mit ihren Leuten. Die mit den wenigsten Einsätzen heute kommen zuerst dran. */
    private Map<Long, Desk> desks(long userId, List<Building> own) {
        Map<Long, Long> assigned = Centers.assignments(own);
        // Nur Gebäude mit Fahrzeugen, sonst zählte auch die Leitstelle selbst als ihre Wache.
        Set<Long> used = new HashSet<>(db.sql("SELECT DISTINCT building_id FROM vehicles WHERE user_id = :user").param("user", userId).query(Long.class).list());
        LocalDate today = LocalDate.now(ZONE);
        Map<Long, Desk> result = new LinkedHashMap<>();
        for (Building center : Centers.of(own)) {
            boolean led = center.control().dispatchers().stream().anyMatch(Dispatcher::lead);
            List<Worker> staff = center.control().dispatchers().stream()
                    .map(d -> new Worker(d, today.equals(d.day()) ? d.handled() : 0, settings.getLong("dispatch.perDay") + center.control().gear().perDay()
                            + (level(d.experience()) - 1) * settings.getLong("dispatch.levelMissions") + (led ? settings.getLong("dispatch.leadMissions") : 0)))
                    .sorted(Comparator.comparingInt(Worker::handled).thenComparing(w -> w.person.id())).toList();
            Rules rules = center.control().rules();
            result.put(center.id(), new Desk(center, staff, new Area(own.stream().filter(b -> used.contains(b.id()) && Objects.equals(assigned.get(b.id()), center.id()))
                    .collect(Collectors.toMap(Building::id, Building::position)), rules.reserve(), rules.maxKm())));
        }
        return result;
    }

    /** Eine Leitstelle ist an der Reihe. Jede arbeitet für sich und nur mit den Fahrzeugen ihrer Wachen. */
    private Instant work(Player player, long userId, Desk desk, long most, Instant stop) {
        Instant now = Sql.now();
        long center = desk.id();
        List<Worker> rested = desk.staff.stream().filter(w -> !w.learning(now) && w.hasTime()).toList();
        if (rested.isEmpty() || dispatchedToday(userId) >= most) {
            return tomorrow();
        }
        List<Worker> ready = rested.stream().filter(w -> w.onDuty(now)).toList();
        if (ready.isEmpty()) {
            return rested.stream().map(w -> shiftStart(w.person.shift(), now)).min(Instant::compareTo).orElseThrow();
        }
        Duration interval = Duration.ofMillis(Math.round(settings.getLong("dispatch.intervalMinutes") * 60_000 * (1 - desk.gear().speed() / 100.0)));
        if (desk.area.stations().isEmpty()) {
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
        if (dispatchNext(userId, desk, ready, player, stop)) {
            return now.plus(interval.compareTo(SHORTEST) < 0 ? SHORTEST : interval);
        }
        if (Sql.now().isAfter(stop) && now.isAfter(stop.minus(MAX_RUN.dividedBy(2)))) {
            // Den Großteil der Zeit hatten die Leitstellen davor. Wer selbst zu lange braucht, wartet wie sonst auch, sonst kämen die anderen nie dran.
            return now.plus(SHORTEST);
        }
        // Zwischendurch geht es nur um Sprechwünsche und Nachforderungen, alles durchzurechnen kostet viele Routen.
        Duration pause = player.here && interval.compareTo(WATCH) > 0 ? WATCH : interval;
        retries.put(center, now.plus(pause));
        return now.plus(pause.compareTo(WATCH) < 0 ? WATCH : pause);
    }

    private static Instant shiftStart(Shift shift, Instant now) {
        ZonedDateTime local = now.atZone(ZONE);
        ZonedDateTime start = local.toLocalDate().atTime(shift.from(), 0).atZone(ZONE);
        return (start.isAfter(local) ? start : start.plusDays(1)).toInstant().plusSeconds(1);
    }

    private static Instant earliest(Instant a, Instant b) {
        return a == null || b.isBefore(a) ? b : a;
    }

    private static Instant tomorrow() {
        return LocalDate.now(ZONE).plusDays(1).atStartOfDay(ZONE).toInstant().plusSeconds(60);
    }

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
    private void support(long userId, long missionId, Area area) {
        transports.waitingAt(missionId, userId).forEach(vehicle -> answer(userId, vehicle, missionId));
        Set<Long> more = missionService.reinforcements(userId, missionId, area, false);
        if (!more.isEmpty()) {
            missionService.alarm(userId, missionId, more, Busy.REJECT);
            attempt(() -> bringPartners(userId, missionId, more, 0), missionId);
        }
    }

    /**
     * Fest gekoppelte Fahrzeuge kommen mit, soweit sie gerade frei sind. Immer erst nach dem Abschluss der Disposition: So hält ein
     * fehlendes den Einsatz nicht auf, und die Wachen werden je Alarm aufsteigend gesperrt.
     */
    private void bringPartners(long userId, long missionId, Set<Long> alarmed, int reserve) {
        Set<Long> partners = alarmed.isEmpty() ? Set.of() : new TreeSet<>(db.sql("SELECT p.id FROM vehicles v JOIN vehicles p ON p.id = v.partner_id WHERE v.id IN (:ids) AND v.current_mission_id = :mission "
                        + "AND p.status IN (1, 2) AND p.current_mission_id IS NULL AND p.staging_id IS NULL AND (p.prealert_until IS NULL OR p.prealert_until <= now()) AND (NOT p.reserve OR EXISTS (SELECT 1 FROM restocks s WHERE s.stand_in = p.id)) AND NOT EXISTS (SELECT 1 FROM container_errands e WHERE e.vehicle_id = p.id) "
                        + "AND NOT EXISTS (SELECT 1 FROM patrol_runs r WHERE r.vehicle_id = p.id)").param("ids", alarmed).param("mission", missionId)
                .query(Long.class).list());
        if (reserve > 0 && !partners.isEmpty()) {
            Map<Long, Integer> spare = new HashMap<>();
            Map<Long, Long> homes = new HashMap<>();
            db.sql("SELECT id, building_id FROM vehicles WHERE user_id = :user AND status IN (1, 2) AND current_mission_id IS NULL AND staging_id IS NULL AND (prealert_until IS NULL OR prealert_until <= now()) "
                            + "AND (NOT reserve OR EXISTS (SELECT 1 FROM restocks s WHERE s.stand_in = vehicles.id))")
                    .param("user", userId).query((RowCallbackHandler) rs -> {
                        homes.put(rs.getLong(1), rs.getLong(2));
                        spare.merge(rs.getLong(2), 1, Integer::sum);
                    });
            partners.removeIf(id -> !homes.containsKey(id) || spare.merge(homes.get(id), -1, Integer::sum) < reserve);
        }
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
    private boolean dispatchNext(long userId, Desk desk, List<Worker> ready, Player player, Instant stop) {
        // Was der Spieler gerade selbst begonnen hat, bleibt seine Sache.
        List<Long> waiting = player.here ? missions.leftAlone(userId, leftSince(desk)) : missions.dispatchable(userId);
        Iterator<Long> coverable = missionService.coverable(userId, waiting, desk.area, m -> wanted(desk.rules(), m)).iterator();
        while (coverable.hasNext()) {
            if (Sql.now().isAfter(stop)) {
                return false;
            }
            long id = coverable.next();
            if (dispatch(userId, id, desk, ready, player.here)) {
                follow(userId, id, desk);
                return true;
            }
        }
        // Wer pausiert hat, will keine neuen Einsätze. Wer da ist, bekommt sie ohnehin.
        for (int i = 0; !player.paused && !player.here && desk.rules().newMissions() && i < DRAWS && Sql.now().isBefore(stop); i++) {
            if (dispatchNew(userId, desk, ready)) {
                return true;
            }
        }
        return false;
    }

    private static Instant leftSince(Desk desk) {
        return Sql.now().minus(Duration.ofMinutes(desk.rules().waitMinutes()));
    }

    /** Ein neuer Einsatz, für den gerade niemand frei ist, entsteht gar nicht erst. Sonst sammelten sich immer mehr an. */
    private boolean dispatchNew(long userId, Desk desk, List<Worker> ready) {
        AtomicLong mission = new AtomicLong();
        attempt(() -> mission.set(Objects.requireNonNullElse(tx.execute(status -> {
            long id = generator.spawn(userId, desk.area.stations().keySet(), desk.rules().orgs()).filter(m -> dispatch(userId, m, desk, ready, false)).orElse(0L);
            if (id == 0) {
                status.setRollbackOnly();
            }
            return id;
        }), 0L)), 0);
        if (mission.get() == 0) {
            return false;
        }
        follow(userId, mission.get(), desk);
        return true;
    }

    private void follow(long userId, long missionId, Desk desk) {
        attempt(() -> bringPartners(userId, missionId, new TreeSet<>(db.sql("SELECT id FROM vehicles WHERE user_id = :user AND current_mission_id = :mission")
                .param("user", userId).param("mission", missionId).query(Long.class).list()), desk.rules().reserve()), missionId);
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
     *
     * @param onlyLeft der Spieler ist da: nur, wenn er sich in der Zwischenzeit nicht doch selbst darum gekümmert hat
     */
    private boolean dispatch(long userId, long missionId, Desk desk, List<Worker> ready, boolean onlyLeft) {
        AtomicBoolean done = new AtomicBoolean();
        attempt(() -> done.set(Boolean.TRUE.equals(tx.execute(status -> {
            boolean alarmed = missions.lock(missionId).filter(m -> m.state() == State.OPEN && m.dispatcher() == null)
                    .filter(m -> wanted(desk.rules(), m) && (!onlyLeft || missions.isLeftAlone(userId, missionId, leftSince(desk)))).map(m -> alarm(userId, m, desk, ready)).orElse(false);
            if (!alarmed) {
                status.setRollbackOnly();
            }
            return alarmed;
        }))), missionId);
        return done.get();
    }

    private static boolean wanted(Rules rules, Mission mission) {
        return (rules.orgs().isEmpty() || rules.orgs().contains(mission.org())) && mission.credits() >= rules.minCredits();
    }

    private boolean alarm(long userId, Mission mission, Desk desk, List<Worker> ready) {
        long id = mission.id();
        calls.classifyCorrectly(id);
        Set<Long> chosen = missionService.reinforcements(userId, id, desk.area, true);
        // Lehnt ein Fahrzeug ab, etwa weil die Credits für den Notarzt fehlen, bliebe der Einsatz unvollständig.
        if (chosen.isEmpty() || !missionService.alarm(userId, id, chosen, Busy.REJECT).rejected().isEmpty()) {
            return false;
        }
        Instant now = Sql.now();
        // Wer sich mit der Organisation auskennt, geht vor. Sonst ist dran, wer heute am wenigsten hatte.
        Worker worker = ready.stream().filter(w -> w.knows(mission.org(), now)).findFirst().orElse(ready.get(0));
        double factor = Math.min(1, settings.getDouble("dispatch.creditsFactor") + desk.gear().credits() / 100.0
                + (level(worker.person.experience()) - 1) * settings.getDouble("dispatch.levelCredits")
                + (worker.knows(mission.org(), now) ? settings.getDouble("dispatch.focusCredits") : 0));
        missions.markDispatched(id, worker.person.name(), desk.id(), now, factor);
        missions.addReport(id, null, "Disponiert von " + worker.person.name() + " (" + desk.building.control().kind() + "). Dafür gibt es "
                + Math.round(factor * 100) + " % der Credits.", now);
        db.sql("UPDATE dispatchers SET handled = CASE WHEN shift_day = :day THEN handled + 1 ELSE 1 END, shift_day = :day, experience = experience + 1 "
                + "WHERE id = :id").param("day", LocalDate.now(ZONE)).param("id", worker.person.id()).update();
        missionService.changed(mission);
        buildings.find(desk.id()).ifPresent(buildings::changed);
        return true;
    }
}
