package de.leitstellelive.staff;

import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.Training;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.CourseFinished;
import de.leitstellelive.core.GameEvents.GlobalSchoolChanged;
import de.leitstellelive.core.GameEvents.SchoolsChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.staff.PersonnelRepository.Member;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Lehrgänge in Schulen: Anmeldung, Fahrt zur Schule, Unterricht, Heimweg. Teilnehmer behalten ihren Platz auf dem Fahrzeug, fehlen
 * dort aber, bis sie zurück sind. Das Fahrzeug, das sie bringt, steht so lange im Status 6 und fährt keine Einsätze.
 * Mitglieder eines Verbunds können sich Lehrsäle und Lehrgänge teilen.
 */
@Service
public class CourseService implements JobHandler {

    static final String FINISH_JOB = "course.finish";
    private static final List<String> TRIPS = List.of(VehicleService.ARRIVE_JOB, VehicleService.RETURN_JOB);
    private static final Logger log = LoggerFactory.getLogger(CourseService.class);

    /**
     * @param userId     Veranstalter, fehlt nach dem Löschen seines Kontos
     * @param buildingId fehlt, wenn die Schule mit ihrem Verbund aufgelöst wurde
     * @param globalId   Lehrgang im Plan einer globalen Schule, dann ohne Veranstalter und Gebäude
     * @param seats      Plätze eines globalen Lehrgangs
     * @param cost       Preis je Teilnehmer, dazu {@code fee} für alle, denen die Schule nicht gehört
     */
    private record Course(long id, Long userId, Long buildingId, long trainingId, Instant startsAt, Instant endsAt, boolean shared,
                          long cost, long fee, Long globalId, Integer seats) {
        long price(Long owner, long participant) {
            return cost + (owner == null || owner == participant ? 0 : fee);
        }
    }

    private final JdbcClient db;
    private final PersonnelRepository personnel;
    private final PersonnelService staff;
    private final VehicleRepository vehicles;
    private final VehicleService trips;
    private final Journeys journeys;
    private final BuildingService buildings;
    private final Memberships memberships;
    private final Catalog catalog;
    private final EconomyService economy;
    private final GameSettings settings;
    private final JobService jobs;
    private final BoosterService boosters;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final GlobalSchools global;

    CourseService(JdbcClient db, PersonnelRepository personnel, PersonnelService staff, VehicleRepository vehicles,
                  VehicleService trips, Journeys journeys, BuildingService buildings, Memberships memberships,
                  Catalog catalog, EconomyService economy, GameSettings settings, JobService jobs, BoosterService boosters,
                  ApplicationEventPublisher events, TransactionTemplate tx, GlobalSchools global) {
        this.global = global;
        this.db = db;
        this.personnel = personnel;
        this.staff = staff;
        this.vehicles = vehicles;
        this.trips = trips;
        this.journeys = journeys;
        this.buildings = buildings;
        this.memberships = memberships;
        this.catalog = catalog;
        this.economy = economy;
        this.settings = settings;
        this.jobs = jobs;
        this.boosters = boosters;
        this.events = events;
        this.tx = tx;
    }

    /** Auch mit einem hohen Wert für die Dauer von Lehrgängen sitzt niemand länger in der Schule. */
    static final Duration LONGEST = Duration.ofHours(12);

    /** Unterrichtszeit in Millisekunden, zwischen einer Sekunde und {@link #LONGEST}. */
    public static long length(double minutes) {
        return Math.max(1000L, Math.min(LONGEST.toMillis(), Math.round(60_000 * minutes)));
    }

    /**
     * Schule eines anderen Mitglieds, wie der Verbund sie sieht.
     *
     * @param owner       Name des Besitzers
     * @param sharedRooms so viele Lehrsäle darf der Verbund belegen
     * @param courses     nur die offenen Lehrgänge und die der anderen Mitglieder
     */
    public record School(long id, long userId, String owner, long typeId, String name, String place, int classrooms, int seats,
                         int sharedRooms, long courseFee, List<String> extensions, List<BuildingService.Course> courses) {
    }

    /**
     * Offener Lehrgang, zu dem alle im Verbund Leute schicken können.
     *
     * @param organiser  Name dessen, der ihn angemeldet hat
     * @param extensions Erweiterungen der Schule, sie bestimmen mit, was dort unterrichtet wird
     * @param price      je Teilnehmer für den, der fragt
     */
    public record OpenCourse(long id, String training, long userId, String organiser, long schoolId, long typeId, List<String> extensions, String school, String place,
                             int participants, int seats, Instant startsAt, Instant endsAt, long price, long fee) {
    }

    /**
     * Ein gewünschter Folgelehrgang.
     *
     * @param price Preis je Person, den der Spieler gesehen hat. Ist er inzwischen höher, kommt 409. {@code null} prüft nichts
     */
    public record Wish(String training, Long price) {
        static Wish of(String training, Long price) {
            return training == null ? null : new Wish(training, price);
        }
    }

    /** Ein Fahrzeug mit seinem Weg zur Schule. */
    private record Ride(Vehicle vehicle, Route route) {
    }

    /** Der Routing-Dienst antwortet, bevor etwas gesperrt ist. Die Entfernung spielt keine Rolle. */
    private List<Ride> rides(long userId, LatLon school, Set<Long> vehicleIds) {
        List<Vehicle> chosen = vehicles.findAll(vehicleIds);
        if (chosen.size() != vehicleIds.size() || chosen.stream().anyMatch(v -> v.userId() != userId)) {
            throw ApiException.notFound("Fahrzeug nicht gefunden.");
        }
        return chosen.stream().map(v -> {
            requireParked(v);
            return new Ride(v, journeys.route(userId, catalog.typeOf(v), v.position(), school, false)
                    .orElseThrow(() -> ApiException.conflict(v.callsign() + " findet keinen Weg zu dieser Schule.")));
        }).toList();
    }

    static void requireParked(Vehicle vehicle) {
        if (!vehicle.atStation()) {
            throw ApiException.conflict(vehicle.callsign() + (vehicle.isStaged() ? " steht im Bereitstellungsraum. " : " ist unterwegs. ") + "Wähle ein Fahrzeug, das auf der Wache steht.");
        }
        if (vehicle.outOfService()) {
            throw ApiException.conflict(vehicle.callsign() + " ist außer Dienst.");
        }
        if (vehicle.refitUntil() != null) {
            throw ApiException.conflict(vehicle.callsign() + " wird gerade umgerüstet. Nimm ein anderes Fahrzeug.");
        }
        if (vehicle.restocking()) {
            throw ApiException.conflict(vehicle.callsign() + " ist noch nicht wieder einsatzbereit. Nimm ein anderes Fahrzeug.");
        }
    }

    private static Instant arrival(List<Ride> rides, Instant departAt) {
        return departAt.plusMillis(rides.stream().mapToLong(r -> r.route.timeMs()).max().orElse(0));
    }

    /** Bietet die Schule diesen Lehrgang an, von sich aus oder mit einer Erweiterung? */
    private boolean teaches(Building school, Training training) {
        Catalog.BuildingType type = catalog.buildingType(school.typeId());
        return training.isTaughtAt(type.key()) || type.extensions().stream()
                .anyMatch(e -> e.teaches() != null && training.isTaughtAt(e.teaches()) && school.extensions().contains(e.key()));
    }

    /**
     * Meldet einen Lehrgang an und schickt die Fahrzeuge los. Der Unterricht beginnt nach der Wartezeit, aber erst, wenn alle da sind.
     *
     * @param vehicleIds bringen die Teilnehmer ihrer Wachen zur Schule
     * @param waitMinutes so lange können vorher noch Teilnehmer dazukommen
     * @param shared      auch andere Mitglieder des Verbunds dürfen Leute schicken
     * @param acceptedFee Gebühr je Person, die der Spieler gesehen hat, {@code null} ohne diese Prüfung
     * @param followUp    der Lehrgang, der danach gleich folgt, {@code null} für die Heimfahrt
     */
    public Building start(long userId, long schoolId, String trainingKey, Set<Long> memberIds, Set<Long> vehicleIds, int waitMinutes,
                          boolean shared, Long acceptedFee, Wish followUp) {
        List<Ride> rides = rides(userId, buildings.find(schoolId).orElseThrow(() -> ApiException.notFound("Schule nicht gefunden.")).position(), vehicleIds);
        return tx.execute(status -> start(userId, schoolId, trainingKey, memberIds, rides, waitMinutes, shared, acceptedFee, followUp));
    }

    private Building start(long userId, long schoolId, String trainingKey, Set<Long> memberIds, List<Ride> rides, int waitMinutes,
                           boolean shared, Long acceptedFee, Wish followUp) {
        Training training = catalog.trainings().stream().filter(t -> t.active() && t.key().equals(trainingKey))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("Unbekannter Lehrgang."));
        Long alliance = memberships.hold(userId).map(Membership::allianceId).orElse(null);
        if (shared && alliance == null) {
            throw Memberships.noAlliance();
        }
        Set<Long> stations = stationsOf(userId, memberIds, rides);
        lock(stations, schoolId);

        Building school = buildings.find(schoolId).filter(b -> !b.unfinished()).filter(b -> b.allianceId() == null
                ? b.userId() == userId || sharedRooms(b) > 0 && comrades(b.userId(), alliance)
                : b.allianceId().equals(alliance)).orElseThrow(() -> ApiException.notFound("Schule nicht gefunden."));
        boolean guest = school.allianceId() == null && school.userId() != userId;
        if (!teaches(school, training)) {
            throw ApiException.badRequest("Diesen Lehrgang gibt es hier nicht.");
        }
        if (school.courses().size() >= school.classrooms()) {
            throw ApiException.conflict("Alle Lehrsäle sind belegt.");
        }
        if (guest && school.courses().stream().filter(c -> !Objects.equals(c.userId(), school.userId())).count() >= sharedRooms(school)) {
            throw ApiException.conflict("Alle Lehrsäle, die für den Verbund frei sind, sind belegt.");
        }
        long longest = settings.getLong("trainings.maxWaitHours");
        if (waitMinutes > 60 * longest) {
            throw ApiException.badRequest(longest == 0 ? "Lehrgänge beginnen gerade immer sofort." : "Die Schule wartet höchstens " + longest
                    + (longest == 1 ? " Stunde." : " Stunden."));
        }
        Instant now = Sql.now();
        Instant arrival = arrival(rides, now);
        Instant wanted = now.plus(Duration.ofMinutes(waitMinutes));
        Instant startsAt = arrival.isAfter(wanted) ? arrival : wanted;
        Instant endsAt = startsAt.plus(duration(training, userId));
        // Die Gebühr zahlen auch die, die sich später bei einem Lehrgang des Besitzers anmelden.
        long fee = fee(school);
        if (guest && acceptedFee != null && fee > acceptedFee) {
            throw ApiException.conflict("Die Gebühr dieser Schule ist gerade gestiegen. Bitte sieh dir den Preis noch einmal an.");
        }
        long id = insert(userId, schoolId, training, startsAt, endsAt, shared && waitMinutes > 0, fee);
        Course course = find(id).orElseThrow();
        enrol(userId, course, school, school.seats(), stations, memberIds, rides, now);
        choose(userId, course, school, memberIds, followUp);
        return buildings.find(schoolId).orElseThrow();
    }

    private Duration duration(Training training, long userId) {
        return Duration.ofMillis(length(training.durationMinutes() * settings.getDouble("trainings.durationFactor") / boosters.factor(userId, Kind.TRAINING)));
    }

    private long insert(long userId, long schoolId, Training training, Instant startsAt, Instant endsAt, boolean shared, long fee) {
        long id = db.sql("INSERT INTO courses (user_id, building_id, training_id, starts_at, ends_at, shared, cost, fee) "
                        + "VALUES (:user, :building, :training, :start, :end, :shared, :cost, :fee) RETURNING id")
                .param("user", userId).param("building", schoolId).param("training", training.id())
                .param("start", Sql.ts(startsAt)).param("end", Sql.ts(endsAt)).param("shared", shared)
                .param("cost", training.cost()).param("fee", fee).query(Long.class).single();
        jobs.schedule(FINISH_JOB, id, endsAt);
        return id;
    }

    /** Schickt eigene Leute in einen Lehrgang, der noch nicht begonnen hat. Sie müssen es bis zum Beginn schaffen. */
    public Building join(long userId, long courseId, Set<Long> memberIds, Set<Long> vehicleIds, Wish followUp) {
        Course course = find(courseId).orElseThrow(CourseService::unknown);
        if (course.globalId() != null) {
            List<Ride> rides = rides(userId, schoolOf(course).position(), vehicleIds);
            tx.executeWithoutResult(status -> joinGlobal(userId, courseId, memberIds, rides, followUp));
            return null;
        }
        List<Ride> rides = rides(userId, Optional.ofNullable(course.buildingId()).flatMap(buildings::find).orElseThrow(CourseService::unknown).position(), vehicleIds);
        return tx.execute(status -> join(userId, courseId, memberIds, rides, followUp));
    }

    private GlobalSchools.School schoolOf(Course course) {
        return global.all().stream().filter(s -> s.plans().stream().anyMatch(p -> course.globalId().equals(p.id()))).findFirst()
                .orElseThrow(CourseService::unknown);
    }

    /** Ein Platz in einem Lehrgang des Teams. Er beginnt zur festen Zeit. Wer es bis dahin nicht schafft, kommt in den nächsten passenden Termin. */
    private void joinGlobal(long userId, long courseId, Set<Long> memberIds, List<Ride> rides, Wish followUp) {
        if (db.sql("SELECT session_owner_id IS NOT NULL FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("In der temporären Sitzung geht es nicht zu globalen Schulen.");
        }
        if (db.sql("SELECT practice_json IS NOT NULL FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Globale Schulen stehen dir offen, sobald du deine eigene Stadt hast.");
        }
        Set<Long> stations = stationsOf(userId, memberIds, rides);
        stations.forEach(buildings::lock);
        Instant now = Sql.now();
        Course course = find(courseId).filter(c -> c.globalId() != null).orElseThrow(CourseService::unknown);
        requireOpen(course);
        if (arrival(rides, now).isAfter(course.startsAt())) {
            courseId = global.sessionAfter(course.globalId(), course.trainingId(), course.cost(), memberIds.size(), arrival(rides, now));
        }
        lockCourse(courseId);
        course = find(courseId).orElseThrow(CourseService::unknown);
        requireOpen(course);
        enrol(userId, course, null, course.seats(), stations, memberIds, rides, now);
        choose(userId, course, null, memberIds, followUp);
    }

    /** Freie Plätze eines globalen Lehrgangs gibt es für alle Spieler nur einmal, ein gesperrtes Gebäude fehlt dafür. */
    private void lockCourse(long courseId) {
        db.sql("SELECT id FROM courses WHERE id = :id FOR UPDATE").param("id", courseId).query(Long.class).optional();
    }

    private Building join(long userId, long courseId, Set<Long> memberIds, List<Ride> rides, Wish followUp) {
        Long alliance = memberships.hold(userId).map(Membership::allianceId).orElse(null);
        long schoolId = find(courseId).map(Course::buildingId).orElseThrow(CourseService::unknown);
        Set<Long> stations = stationsOf(userId, memberIds, rides);
        lock(stations, schoolId);
        Course course = find(courseId).orElseThrow(CourseService::unknown);
        if (!Objects.equals(course.userId(), userId)
                && !(course.shared() && course.userId() != null && comrades(course.userId(), alliance))) {
            throw unknown();
        }
        Building school = buildings.find(schoolId).orElseThrow(CourseService::unknown);
        if (!Objects.equals(course.userId(), userId) && !within(school, course.userId(), alliance)) {
            throw unknown();
        }
        requireOpen(course);
        Instant now = Sql.now();
        if (arrival(rides, now).isAfter(course.startsAt())) {
            throw ApiException.conflict("Der Weg ist zu weit, der Unterricht beginnt vor der Ankunft.");
        }
        enrol(userId, course, school, school.seats(), stations, memberIds, rides, now);
        choose(userId, course, school, memberIds, followUp);
        return buildings.find(schoolId).orElseThrow();
    }

    /** Der Veranstalter lässt den Unterricht sofort beginnen, sobald alle Fahrzeuge an der Schule sind. */
    @Transactional
    public Building begin(long userId, long courseId) {
        long schoolId = find(courseId).map(Course::buildingId).orElseThrow(CourseService::unknown);
        Set<Long> locks = lockIds(courseId);
        locks.forEach(buildings::lock);
        Course course = find(courseId).filter(c -> Objects.equals(c.userId(), userId)).orElseThrow(CourseService::unknown);
        requireOpen(course);
        if (vehicles.ofCourse(courseId).stream().anyMatch(v -> v.arriveAt() != null)) {
            throw ApiException.conflict("Es sind noch nicht alle an der Schule angekommen.");
        }
        Instant now = Sql.now();
        Instant endsAt = now.plus(Duration.between(course.startsAt(), course.endsAt()));
        db.sql("UPDATE courses SET starts_at = :start, ends_at = :end WHERE id = :id")
                .param("start", Sql.ts(now)).param("end", Sql.ts(endsAt)).param("id", courseId).update();
        // Der Job für das alte Ende findet den Lehrgang dann nicht mehr.
        jobs.schedule(FINISH_JOB, courseId, endsAt);
        locks.forEach(this::buildingChanged);
        Building school = buildings.find(schoolId).orElseThrow(CourseService::unknown);
        tellAlliance(school, course.shared());
        return school;
    }

    /** Vor Beginn: Der Veranstalter sagt den Lehrgang ab, alle anderen melden ihre Leute ab. Jeder bekommt sein Geld zurück. */
    @Transactional
    public Building withdraw(long userId, long courseId) {
        Course before = find(courseId).orElseThrow(CourseService::unknown);
        Long schoolId = before.buildingId();
        if (schoolId == null && before.globalId() == null) {
            throw unknown();
        }
        // Bei globalen Lehrgängen sitzen Fremde daneben. Deren Wachen bleiben frei.
        (before.globalId() == null ? lockIds(courseId) : personnel.ofCourse(courseId).stream().filter(m -> m.userId() == userId)
                .map(Member::buildingId).collect(Collectors.toCollection(TreeSet::new))).forEach(buildings::lock);
        lockCourse(courseId);
        Course course = find(courseId).orElseThrow(CourseService::unknown);
        boolean all = Objects.equals(course.userId(), userId);
        List<Member> members = personnel.ofCourse(courseId).stream().filter(m -> all || m.userId() == userId).toList();
        if (!all && members.isEmpty()) {
            throw unknown();
        }
        requireOpen(course);
        Building school = schoolId == null ? null : buildings.find(schoolId).orElseThrow(CourseService::unknown);
        personnel.leaveCourse(members.stream().map(Member::id).toList());
        sendHome(vehicles.ofCourse(courseId).stream().filter(v -> all || v.userId() == userId).toList());
        if (all) {
            db.sql("DELETE FROM courses WHERE id = :id").param("id", courseId).update();
        }
        settle(members, schoolId);
        String name = catalog.training(course.trainingId()).name();
        members.stream().collect(Collectors.groupingBy(Member::userId, TreeMap::new, Collectors.counting()))
                .forEach((user, count) -> {
                    long price = course.price(owner(school), user) * count;
                    if (price > 0) {
                        economy.book(user, price, "Lehrgang abgesagt: " + name + ", Teilnehmer: " + count, "course", schoolId);
                    }
                });
        tellAlliance(school, course.shared());
        tellAll(course);
        return schoolId == null ? null : buildings.find(schoolId).orElseThrow();
    }

    /**
     * Legt fest, was die eigenen Leute nach diesem Lehrgang tun: gleich an derselben Schule weiterlernen oder heimfahren.
     *
     * @param wish {@code null} für die Heimfahrt
     */
    @Transactional
    public void followUp(long userId, long courseId, Wish wish) {
        Set<Long> stations = own(userId, courseId).map(Member::buildingId).collect(Collectors.toCollection(TreeSet::new));
        stations.forEach(buildings::lock);
        Course course = find(courseId).orElseThrow(CourseService::unknown);
        Set<Long> members = own(userId, courseId).map(Member::id).collect(Collectors.toSet());
        if (members.isEmpty()) {
            throw unknown();
        }
        personnel.followUp(members, null, null);
        choose(userId, course, Optional.ofNullable(course.buildingId()).flatMap(buildings::find).orElse(null), members, wish);
        stations.forEach(this::buildingChanged);
    }

    private Stream<Member> own(long userId, long courseId) {
        return personnel.ofCourse(courseId).stream().filter(m -> m.userId() == userId);
    }

    /** Merkt den Folgelehrgang bei allen, die ihn besuchen können. Bezahlt wird erst, wenn er beginnt. */
    private void choose(long userId, Course course, Building school, Set<Long> memberIds, Wish wish) {
        if (wish == null) {
            return;
        }
        Training training = catalog.training(course.trainingId());
        Training next = catalog.trainings().stream().filter(t -> t.key().equals(wish.training)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Unbekannter Lehrgang."));
        long price;
        Integer seats = null;
        if (course.globalId() != null) {
            GlobalSchools.Beside plan = global.planBeside(course.globalId(), next.id()).orElseThrow(CourseService::notTaught);
            price = plan.price();
            seats = plan.seats();
        } else if (school != null && next.active() && teaches(school, next)) {
            price = next.cost() + (Objects.equals(owner(school), userId) ? 0 : fee(school));
        } else {
            throw notTaught();
        }
        if (wish.price != null && price > wish.price) {
            throw ApiException.conflict("„" + next.name() + "“ ist inzwischen teurer geworden. Bitte lade die Seite neu.");
        }
        List<Long> able = personnel.findAll(memberIds).stream().filter(m -> canFollow(m, training, next)).map(Member::id).toList();
        if (able.isEmpty()) {
            throw ApiException.conflict("Niemand von deinen Leuten in diesem Lehrgang kann danach „" + next.name() + "“ besuchen.");
        }
        if (seats != null && able.size() > seats) {
            throw ApiException.conflict("„" + next.name() + "“ hat hier nur " + seats + " Plätze. Bitte schick weniger Leute.");
        }
        personnel.followUp(able, next.id(), price);
    }

    private static ApiException notTaught() {
        return ApiException.badRequest("Diesen Folgelehrgang gibt es hier nicht.");
    }

    /** Passt der Lehrgang für jemanden, der den laufenden gerade abschließt? */
    private boolean canFollow(Member member, Training running, Training next) {
        return !next.key().equals(running.key()) && !member.trainings().contains(next.key())
                && next.requires().stream().allMatch(key -> key.equals(running.key()) || member.trainings().contains(key))
                && catalog.isUseful(next, station(member));
    }

    /** Gebühr je Teilnehmer, der nicht Besitzer der Schule ist. */
    private long fee(Building school) {
        return school.allianceId() != null ? 0 : Math.min(school.courseFee(), settings.getLong("trainings.maxFee"));
    }

    /** Gibt Lehrsäle der eigenen Schule für den Verbund frei. Laufende Lehrgänge gehen zu Ende. */
    @Transactional
    public Building share(long userId, long schoolId, int rooms, long fee) {
        memberships.hold(userId).orElseThrow(Memberships::noAlliance);
        Building school = buildings.lock(schoolId).filter(b -> b.allianceId() == null && b.userId() == userId && b.classrooms() > 0)
                .orElseThrow(() -> ApiException.notFound("Schule nicht gefunden."));
        if (rooms > 0 && !settings.getBoolean("trainings.sharing")) {
            throw ApiException.conflict("Lehrsäle lassen sich gerade nicht freigeben.");
        }
        if (rooms > school.classrooms()) {
            throw ApiException.badRequest("So viele Lehrsäle hat diese Schule nicht.");
        }
        if (fee > settings.getLong("trainings.maxFee")) {
            throw ApiException.badRequest("Die Gebühr darf höchstens " + settings.getLong("trainings.maxFee") + " Credits betragen.");
        }
        db.sql("UPDATE buildings SET shared_rooms = :rooms, course_fee = :fee WHERE id = :id")
                .param("rooms", rooms).param("fee", fee).param("id", schoolId).update();
        buildingChanged(schoolId);
        tellAlliance(school, true);
        return buildings.find(schoolId).orElseThrow();
    }

    /** Der Veranstalter öffnet einen Lehrgang nachträglich für seinen Verbund. */
    @Transactional
    public Building open(long userId, long courseId) {
        long alliance = memberships.hold(userId).orElseThrow(Memberships::noAlliance).allianceId();
        long schoolId = find(courseId).map(Course::buildingId).orElseThrow(CourseService::unknown);
        Building school = buildings.lock(schoolId).orElseThrow(CourseService::unknown);
        Course course = find(courseId).filter(c -> Objects.equals(c.userId(), userId)).orElseThrow(CourseService::unknown);
        requireOpen(course);
        if (!within(school, userId, alliance)) {
            throw ApiException.conflict("Diese Schule gehört nicht zu deinem Verbund.");
        }
        db.sql("UPDATE courses SET shared = true WHERE id = :id").param("id", courseId).update();
        buildingChanged(schoolId);
        tellAlliance(school, true);
        return buildings.find(schoolId).orElseThrow();
    }

    /** Alle offenen Lehrgänge des Verbunds, die eigenen eingeschlossen, der nächste zuerst. */
    public List<OpenCourse> openFor(long userId) {
        Long alliance = memberships.of(userId).map(Membership::allianceId).orElse(null);
        if (alliance == null) {
            return List.of();
        }
        return db.sql("""
                        SELECT c.id, u.name FROM courses c JOIN users u ON u.id = c.user_id
                            JOIN alliance_members m ON m.user_id = c.user_id AND m.alliance_id = :alliance
                        WHERE c.shared AND c.building_id IS NOT NULL AND c.starts_at > now()
                        ORDER BY c.starts_at, c.id""")
                .param("alliance", alliance).query((rs, i) -> Map.entry(rs.getLong(1), name(rs))).list().stream()
                .flatMap(e -> find(e.getKey()).stream().flatMap(c -> buildings.find(c.buildingId()).stream()
                        .filter(b -> within(b, c.userId(), alliance)).map(b -> new OpenCourse(c.id(),
                        catalog.training(c.trainingId()).key(), c.userId(), e.getValue(), b.id(), b.typeId(), b.extensions(), b.name(), b.place(),
                        personnel.ofCourse(c.id()).size(), b.seats(), c.startsAt(), c.endsAt(), c.price(owner(b), userId),
                        Objects.equals(owner(b), userId) ? 0 : fee(b))))).toList();
    }

    /** Schulen der anderen Mitglieder, in denen dieser Spieler Lehrgänge starten oder besuchen kann. */
    public List<School> sharedWith(long userId) {
        Long alliance = memberships.of(userId).map(Membership::allianceId).orElse(null);
        if (alliance == null) {
            return List.of();
        }
        Set<Long> members = Set.copyOf(memberships.memberIds(alliance));
        return db.sql("""
                        SELECT b.id, u.name FROM buildings b JOIN users u ON u.id = b.user_id
                            JOIN alliance_members m ON m.user_id = b.user_id AND m.alliance_id = :alliance
                        WHERE b.user_id <> :user AND b.alliance_id IS NULL AND (b.shared_rooms > 0
                            OR EXISTS (SELECT 1 FROM courses c WHERE c.building_id = b.id AND c.shared)
                            OR EXISTS (SELECT 1 FROM courses c JOIN personnel p ON p.course_id = c.id
                                WHERE c.building_id = b.id AND p.user_id = :user))
                        ORDER BY b.name, b.id""")
                .param("alliance", alliance).param("user", userId)
                .query((rs, i) -> buildings.find(rs.getLong(1)).filter(b -> b.classrooms() > 0).map(b -> new School(b.id(), b.userId(),
                        name(rs), b.typeId(), b.name(), b.place(), b.classrooms(), b.seats(), sharedRooms(b),
                        Math.min(b.courseFee(), settings.getLong("trainings.maxFee")), b.extensions(), b.courses().stream()
                        .filter(c -> c.userId() != null && members.contains(c.userId())
                                && (c.shared() || c.userId() != b.userId())).toList()))).list()
                .stream().flatMap(Optional::stream).toList();
    }

    private static String name(ResultSet rs) {
        try {
            return rs.getString(2);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException unknown() {
        return ApiException.notFound("Diesen Lehrgang gibt es nicht mehr.");
    }

    private static void requireOpen(Course course) {
        if (!course.startsAt().isAfter(Sql.now())) {
            throw ApiException.conflict("Der Unterricht hat schon begonnen.");
        }
    }

    private int sharedRooms(Building school) {
        return settings.getBoolean("trainings.sharing") ? Math.min(school.sharedRooms(), school.classrooms()) : 0;
    }

    /** Wer den Verbund gewechselt hat, bringt fremde Schulen nicht in den neuen mit. */
    private boolean within(Building school, long host, Long alliance) {
        return school.allianceId() != null ? school.allianceId().equals(alliance)
                : school.userId() == host || comrades(school.userId(), alliance);
    }

    private boolean comrades(long other, Long alliance) {
        return alliance != null && memberships.of(other).filter(m -> m.allianceId() == alliance).isPresent();
    }

    private static Long owner(Building school) {
        return school != null && school.allianceId() == null ? school.userId() : null;
    }

    private Set<Long> stationsOf(long userId, Set<Long> memberIds, List<Ride> rides) {
        Set<Long> result = personnel.findAll(memberIds).stream().filter(m -> m.userId() == userId).map(Member::buildingId)
                .collect(Collectors.toCollection(TreeSet::new));
        rides.forEach(r -> result.add(r.vehicle.buildingId()));
        return result;
    }

    /** Wer auf dem Fahrzeug eingeteilt ist, sitzt zuerst darin. Jeder braucht einen Platz, und kein Fahrzeug fährt leer. */
    private Map<Long, List<Member>> seat(List<Member> members, Collection<Vehicle> carriers) {
        Map<Long, List<Member>> seats = new TreeMap<>();
        List<Member> open = new ArrayList<>(members);
        for (boolean own : new boolean[]{true, false}) {
            for (Vehicle v : carriers) {
                List<Member> aboard = seats.computeIfAbsent(v.id(), id -> new ArrayList<>());
                List<Member> boarding = open.stream().filter(m -> m.buildingId() == v.buildingId()
                                && (!own || Objects.equals(m.vehicleId(), v.id())))
                        .limit(catalog.vehicleType(v.typeId()).maxCrew() - aboard.size()).toList();
                aboard.addAll(boarding);
                open.removeAll(boarding);
            }
        }
        if (!open.isEmpty()) {
            throw ApiException.conflict("In den gewählten Fahrzeugen fehlen Plätze für " + open.size()
                    + (open.size() == 1 ? " Person" : " Personen") + ". Jedes nimmt nur Leute der eigenen Wache mit.");
        }
        carriers.stream().filter(v -> seats.get(v.id()).isEmpty()).findFirst().ifPresent(v -> {
            throw ApiException.conflict(v.callsign() + " würde leer fahren. Wähle es ab.");
        });
        return seats;
    }

    private void depart(Ride ride, Vehicle vehicle, List<Member> aboard, long courseId, Instant now) {
        if (!vehicle.position().equals(ride.vehicle.position())) {
            throw ApiException.conflict(vehicle.callsign() + " steht inzwischen woanders. Versuch es noch einmal.");
        }
        Instant arrive = now.plusMillis(ride.route.timeMs());
        personnel.board(aboard.stream().map(Member::id).toList(), vehicle.id());
        vehicles.update(vehicle, 6, null, vehicle.position(), ride.route, now, arrive);
        vehicles.setCrew(vehicle.id(), aboard.size(), PersonnelService.countTrainings(aboard), 6);
        vehicles.setSchoolTrip(vehicle.id(), true, courseId);
        jobs.schedule(VehicleService.ARRIVE_JOB, vehicle.id(), arrive);
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
    }

    /** Fährt heim, außer jemand an Bord lernt an dieser Schule noch weiter. Dann wartet das Fahrzeug mit allen auf dessen Ende. */
    private void sendHome(List<Vehicle> carriers) {
        Instant now = Sql.now();
        Map<Long, Long> staying = personnel.coursesAboard(carriers.stream().map(Vehicle::id).toList());
        int gone = 0;
        for (Vehicle carrier : carriers) {
            Long next = staying.get(carrier.id());
            if (next == null) {
                trips.leaveSchool(carrier.id(), now, gone++);
            } else {
                vehicles.lock(carrier.id());
                vehicles.setSchoolTrip(carrier.id(), true, next);
                events.publishEvent(new VehicleChanged(carrier.userId(), carrier.id()));
            }
        }
    }

    private static final String STRANDED = """
            SELECT v.id FROM vehicles v WHERE v.school_trip
                AND (v.arrive_at IS NULL OR v.arrive_at < now() - interval '2 minutes')
                AND (v.arrive_at IS NOT NULL OR NOT EXISTS (SELECT 1 FROM refits r WHERE r.vehicle_id = v.id))
                AND (v.arrive_at IS NOT NULL OR NOT EXISTS (SELECT 1 FROM restocks r WHERE r.vehicle_id = v.id AND r.ends_at > now() - interval '2 minutes'))
                AND (v.course_id IS NULL OR v.arrive_at IS NOT NULL OR NOT EXISTS (SELECT 1 FROM personnel p
                    WHERE p.trip_vehicle_id = v.id AND p.course_id = v.course_id))
                AND NOT EXISTS (SELECT 1 FROM jobs j WHERE j.ref_id = v.id AND j.type IN (:jobs))""";

    /**
     * Holt Fahrzeuge heim, die an einer Schule stehen, obwohl dort niemand mehr auf sie wartet: Der Lehrgang wurde abgesagt oder
     * gestrichen, und es ist keine Rückfahrt mehr geplant.
     */
    @Scheduled(fixedDelay = 120_000, initialDelay = 30_000)
    public void bringHome() {
        db.sql(STRANDED + " ORDER BY v.id").param("jobs", TRIPS).query(Long.class).list().forEach(id -> tx.executeWithoutResult(status -> {
            Vehicle vehicle = vehicles.lock(id).orElse(null);
            // Erst unter der Sperre gilt der Stand.
            if (vehicle == null || db.sql(STRANDED + " AND v.id = :id").param("jobs", TRIPS).param("id", id).query(Long.class).optional().isEmpty()) {
                return;
            }
            log.info("Fahrzeug {} stand ohne Lehrgang an der Schule oder unterwegs fest", id);
            if (vehicle.arriveAt() != null) {
                jobs.schedule(VehicleService.ARRIVE_JOB, id, Sql.now());
            } else {
                trips.leaveSchool(id, Sql.now(), 0);
            }
        }));
    }

    /** Ein Fahrzeug ist an der Schule oder vom Lehrgang zurück auf der Wache. */
    public void arrive(Vehicle vehicle) {
        if (vehicle.courseId() == null) {
            staff.backFromSchool(vehicle.id());
            return;
        }
        tx.executeWithoutResult(status -> {
            vehicles.update(vehicle, 6, null, vehicle.positionAt(vehicle.arriveAt()), null, null, null);
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        });
    }

    private void lock(Set<Long> stations, long schoolId) {
        Set<Long> locks = new TreeSet<>(stations);
        locks.add(schoolId);
        locks.forEach(buildings::lock);
    }

    /** Prüft und bucht Teilnehmer. Schule und Wachen sind schon gesperrt. @param school fehlt bei einem globalen Lehrgang */
    private void enrol(long userId, Course course, Building school, int capacity, Set<Long> stations, Set<Long> memberIds, List<Ride> rides, Instant now) {
        Training training = catalog.training(course.trainingId());
        long free = capacity - personnel.ofCourse(course.id()).size();
        if (memberIds.isEmpty() || memberIds.size() > free) {
            throw ApiException.badRequest(free < 1 ? "Dieser Lehrgang ist voll." : "Bitte wähle zwischen 1 und " + free + " Teilnehmer aus.");
        }
        List<Member> members = personnel.findAll(memberIds);
        // Meist kommen alle von derselben Wache.
        Map<Long, Catalog.BuildingType> types = new HashMap<>();
        if (members.size() != memberIds.size() || members.stream().anyMatch(m -> m.userId() != userId
                || !catalog.isUseful(training, types.computeIfAbsent(m.buildingId(), b -> station(m))))) {
            throw ApiException.notFound("Mindestens eine Person passt nicht zu diesem Lehrgang.");
        }
        for (Member m : members) {
            if (m.isAway() || m.trainings().contains(training.key())) {
                throw ApiException.conflict(m.name() + (m.inCourse() ? " ist schon in einem Lehrgang."
                        : m.isAway() ? " ist noch auf dem Heimweg von einem Lehrgang." : " hat diese Ausbildung bereits."));
            }
            List<String> missing = catalog.trainings().stream().filter(t -> training.requires().contains(t.key())
                    && !m.trainings().contains(t.key())).map(Training::name).toList();
            if (!missing.isEmpty()) {
                throw ApiException.conflict(m.name() + " braucht vorher: " + String.join(", ", missing) + ".");
            }
        }
        Map<Long, Ride> byVehicle = rides.stream().collect(Collectors.toMap(r -> r.vehicle.id(), r -> r));
        var affected = staff.lockAtStation(members, byVehicle.keySet());
        List<Vehicle> carriers = affected.stream().filter(v -> byVehicle.containsKey(v.id()))
                .sorted(Comparator.comparingLong(Vehicle::id)).toList();
        carriers.forEach(CourseService::requireParked);
        Map<Long, List<Member>> seats = seat(members, carriers);
        personnel.enrol(memberIds, course.id());
        carriers.forEach(v -> depart(byVehicle.get(v.id()), v, seats.get(v.id()), course.id(), now));
        affected.forEach(v -> staff.refresh(v.id()));
        stations.forEach(staff::refreshVolunteers);
        // Vor der Buchung, damit der Generator-Job wie im Einsatzablauf vor dem Konto gesperrt wird.
        Set<Long> touched = new TreeSet<>(stations);
        if (school != null) {
            touched.add(school.id());
        }
        touched.forEach(this::buildingChanged);
        economy.book(userId, -course.price(owner(school), userId) * members.size(),
                "Lehrgang: " + training.name() + ", Teilnehmer: " + members.size(), "course", course.buildingId());
        buildings.requireFirstVehicleAffordable(userId);
        tellAlliance(school, course.shared());
        tellAll(course);
    }

    /** Nach dem Ende oder einer Absage. Wer mit einem Fahrzeug da ist, fehlt noch bis zur Rückkehr. */
    private void settle(List<Member> members, Long schoolId) {
        members.stream().map(Member::vehicleId).filter(Objects::nonNull).distinct().sorted().forEach(staff::refresh);
        Set<Long> touched = members.stream().map(Member::buildingId).collect(Collectors.toCollection(TreeSet::new));
        touched.forEach(staff::refreshVolunteers);
        touched.forEach(staff::crewWaiting);
        if (schoolId != null) {
            touched.add(schoolId);
        }
        touched.forEach(this::buildingChanged);
    }

    /**
     * Die Schule eines Spielers sieht der Verbund nur, solange sie freigegeben ist oder einen offenen Lehrgang hat. Von einer Schule des
     * Verbunds erfahren alle schon über das Gebäude, neu ist für sie nur ein offener Lehrgang.
     */
    private void tellAlliance(Building school, boolean open) {
        if (school != null && school.allianceId() != null && open) {
            events.publishEvent(new SchoolsChanged(school.allianceId()));
        } else if (school != null && school.allianceId() == null && (open || school.sharedRooms() > 0)) {
            memberships.of(school.userId()).ifPresent(m -> events.publishEvent(new SchoolsChanged(m.allianceId())));
        }
    }

    /** Freie Plätze globaler Lehrgänge sehen alle Spieler. */
    private void tellAll(Course course) {
        if (course.globalId() != null) {
            db.sql("SELECT school_id FROM global_courses WHERE id = :id").param("id", course.globalId()).query(Long.class).optional()
                    .ifPresent(id -> events.publishEvent(new GlobalSchoolChanged(id)));
        }
    }

    private void buildingChanged(long buildingId) {
        buildings.find(buildingId).ifPresent(buildings::changed);
    }

    private Catalog.BuildingType station(Member member) {
        return catalog.buildingType(buildings.find(member.buildingId()).orElseThrow().typeId());
    }

    @Override
    public String type() {
        return FINISH_JOB;
    }

    @Override
    public Instant run(long courseId) {
        tx.executeWithoutResult(status -> finish(courseId, null));
        return null;
    }

    /** Schließt alle laufenden Lehrgänge eines Spielers sofort ab (Admin-Bereich). */
    @Transactional
    public int finishAll(long userId) {
        List<Long> ids = db.sql("SELECT id FROM courses WHERE user_id = :user ORDER BY id").param("user", userId)
                .query(Long.class).list();
        // Alle Gebäude vorab in fester Reihenfolge sperren, wie es auch der Job eines einzelnen Lehrgangs tut.
        List<Long> global = globalOf(userId);
        Stream.concat(ids.stream().flatMap(id -> lockIds(id).stream()), global.stream().flatMap(id -> personnel.ofCourse(id).stream())
                .filter(m -> m.userId() == userId).map(Member::buildingId)).distinct().sorted().forEach(buildings::lock);
        for (long id : ids) {
            // Der geplante Job findet den Lehrgang später nicht mehr.
            db.sql("UPDATE courses SET ends_at = :now WHERE id = :id")
                    .param("now", Sql.ts(Sql.now().minusSeconds(1))).param("id", id).update();
            finish(id, null);
        }
        return ids.size() + finishGlobal(userId, global);
    }

    /** Globale Lehrgänge, in denen Leute dieses Spielers sitzen. */
    private List<Long> globalOf(long userId) {
        return db.sql("SELECT id FROM courses c WHERE global_course_id IS NOT NULL AND EXISTS (SELECT 1 FROM personnel p "
                + "WHERE p.course_id = c.id AND p.user_id = :user) ORDER BY id").param("user", userId).query(Long.class).list();
    }

    /** In globalen Lehrgängen sitzen auch andere. Die Leute dieses Spielers bekommen einen eigenen, der sofort endet. Ihre Wachen sind schon gesperrt. */
    private int finishGlobal(long userId, List<Long> ids) {
        if (!ids.isEmpty()) {
            // Der Folgelehrgang braucht einen anderen Plan derselben Schule. Erst alle Pläne sperren, dann die Termine, so wie beim Ändern der Schule.
            db.sql("SELECT id FROM global_courses WHERE school_id IN (SELECT g.school_id FROM global_courses g JOIN courses c ON c.global_course_id = g.id "
                    + "WHERE c.id IN (:ids)) ORDER BY id FOR UPDATE").param("ids", ids).query(Long.class).list();
        }
        for (long id : ids) {
            lockCourse(id);
            Course course = find(id).orElse(null);
            if (course == null) {
                continue;
            }
            long own = db.sql("INSERT INTO courses (training_id, starts_at, ends_at, shared, cost, seats) "
                            + "SELECT training_id, starts_at, :now, false, cost, seats FROM courses WHERE id = :id RETURNING id")
                    .param("now", Sql.ts(Sql.now().minusSeconds(1))).param("id", id).query(Long.class).single();
            db.sql("UPDATE personnel SET course_id = :own WHERE course_id = :id AND user_id = :user").param("own", own).param("id", id)
                    .param("user", userId).update();
            db.sql("UPDATE vehicles SET course_id = :own WHERE course_id = :id AND user_id = :user").param("own", own).param("id", id)
                    .param("user", userId).update();
            finish(own, course.globalId());
            tellAll(course);
        }
        return ids.size();
    }

    /** Teilnehmer eines Lehrgangs wechseln die Wache nicht, die Liste gilt also auch nach dem Sperren. */
    private Set<Long> lockIds(long courseId) {
        Set<Long> locks = new TreeSet<>();
        personnel.ofCourse(courseId).forEach(m -> locks.add(m.buildingId()));
        find(courseId).map(Course::buildingId).ifPresent(locks::add);
        return locks;
    }

    /** Ein Folgelehrgang mit allen, die ihn besuchen. */
    private record FollowUp(Training training, List<Member> members, long cost, long fee, Long owner) {
        long price(long userId) {
            return cost + (owner == null || owner == userId ? 0 : fee);
        }
    }

    /** @param plan Plan der globalen Schule, wenn der Lehrgang dafür von seinem Termin abgetrennt wurde */
    private void finish(long courseId, Long plan) {
        Set<Long> locks = lockIds(courseId);
        locks.forEach(buildings::lock);
        Course course = find(courseId).orElse(null);
        if (course == null || course.endsAt().isAfter(Sql.now())) {
            return;
        }
        Training training = catalog.training(course.trainingId());
        List<Member> members = personnel.ofCourse(courseId);
        Building school = Optional.ofNullable(course.buildingId()).flatMap(buildings::find).orElse(null);
        Map<Long, String> problems = new HashMap<>();
        List<Vehicle> carriers = vehicles.ofCourse(courseId);
        personnel.graduate(courseId, training.key());
        // Beendet das Team einen Lehrgang von Hand, sind vielleicht noch nicht alle angekommen.
        Instant ready = carriers.stream().map(Vehicle::arriveAt).filter(Objects::nonNull).reduce(Sql.now(), (a, b) -> a.isAfter(b) ? a : b);
        List<FollowUp> next = followUps(course, plan == null ? course.globalId() : plan, school, training, members, ready, problems);
        sendHome(carriers);
        db.sql("DELETE FROM courses WHERE id = :id").param("id", courseId).update();
        settle(members, course.buildingId());
        book(course, school, training, members, next);
        if (school != null) {
            tellAlliance(school, course.shared());
        }
        tellAll(course);
        members.stream().collect(Collectors.groupingBy(Member::userId, TreeMap::new, Collectors.counting())).forEach((user, count) ->
                events.publishEvent(new CourseFinished(user, courseId, training.name(), count.intValue(), next.stream()
                        .filter(f -> f.members.stream().anyMatch(m -> m.userId() == user)).map(f -> f.training.name()).distinct()
                        .reduce((a, b) -> a + ", " + b).orElse(null), problems.get(user))));
    }

    /** Gebühren für den Besitzer und die Preise der Folgelehrgänge, die Konten immer in derselben Reihenfolge. */
    private void book(Course course, Building school, Training training, List<Member> members, List<FollowUp> next) {
        Map<Long, List<Runnable>> accounts = new TreeMap<>();
        Long owner = owner(school);
        long fees = owner == null ? 0 : course.fee() * members.stream().filter(m -> m.userId() != owner).count();
        if (fees > 0) {
            accounts.computeIfAbsent(owner, id -> new ArrayList<>()).add(() ->
                    economy.book(owner, fees, "Gebühren für den Lehrgang: " + training.name(), "course", school.id()));
        }
        for (FollowUp f : next) {
            f.members.stream().collect(Collectors.groupingBy(Member::userId, Collectors.counting())).forEach((user, count) ->
                    accounts.computeIfAbsent(user, id -> new ArrayList<>()).add(() -> economy.book(user, -f.price(user) * count,
                            "Folgelehrgang: " + f.training.name() + ", Teilnehmer: " + count, "course", course.buildingId())));
        }
        accounts.values().forEach(bookings -> bookings.forEach(Runnable::run));
    }

    /**
     * Legt die gewünschten Folgelehrgänge an und meldet dort alle an. Wer nicht bleiben kann, fährt heim, der Grund steht danach in {@code problems}.
     * Ändert sich das Guthaben noch vor der Buchung, scheitert der Job und versucht es gleich noch einmal.
     */
    private List<FollowUp> followUps(Course course, Long plan, Building school, Training running, List<Member> members, Instant ready,
                                     Map<Long, String> problems) {
        Map<String, List<Member>> wishes = members.stream().filter(m -> m.followUp() != null)
                .collect(Collectors.groupingBy(Member::followUp, TreeMap::new, Collectors.toList()));
        if (wishes.isEmpty()) {
            return List.of();
        }
        Map<Long, Long> funds = new HashMap<>();
        db.sql("SELECT id, " + EconomyService.FUNDS + " FROM users WHERE id IN (:ids)").param("ids", members.stream().map(Member::userId).distinct().toList())
                .query((rs, i) -> funds.put(rs.getLong(1), rs.getLong(2))).list();
        Map<Training, List<Member>> able = new TreeMap<>(Comparator.comparingLong(Training::id));
        wishes.forEach((key, people) -> {
            Training next = catalog.trainings().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
            List<Member> fit = people.stream().filter(m -> canFollow(m, running, next)).toList();
            people.stream().filter(m -> !fit.contains(m)).forEach(m -> problems.put(m.userId(), "„" + next.name() + "“ passt nicht mehr für alle"));
            if (!fit.isEmpty()) {
                able.put(next, fit);
            }
        });
        return plan != null ? globalFollowUps(plan, able, ready, funds, problems) : schoolFollowUps(course, school, able, ready, funds, problems);
    }

    /** Je Folgelehrgang ein Lehrsaal, in dem alle zusammenbleiben. Der bisherige wird gerade frei. */
    private List<FollowUp> schoolFollowUps(Course course, Building school, Map<Training, List<Member>> wishes, Instant ready, Map<Long, Long> funds,
                                           Map<Long, String> problems) {
        List<FollowUp> result = new ArrayList<>();
        Long owner = owner(school);
        List<Long> hosts = school == null ? List.of() : school.courses().stream().filter(c -> c.id() != course.id()).map(BuildingService.Course::userId)
                .collect(Collectors.toCollection(ArrayList::new));
        wishes.forEach((training, people) -> {
            long fee = school == null ? 0 : fee(school);
            List<Member> staying = new ArrayList<>();
            people.stream().collect(Collectors.groupingBy(Member::userId, TreeMap::new, Collectors.toList())).forEach((user, own) -> {
                String problem = school == null || !training.active() || !teaches(school, training) ? "„" + training.name() + "“ gibt es dort nicht mehr"
                        : !welcome(school, user) ? "die Schule steht dir nicht mehr offen"
                        : pay(user, own, training.cost() + (Objects.equals(owner, user) ? 0 : fee), funds, training);
                if (problem == null) {
                    staying.addAll(own);
                } else {
                    problems.put(user, problem);
                }
            });
            if (staying.isEmpty()) {
                return;
            }
            Set<Long> users = staying.stream().map(Member::userId).collect(Collectors.toCollection(TreeSet::new));
            long host = Stream.of(owner, course.userId()).filter(Objects::nonNull).filter(users::contains).findFirst().orElseGet(() -> users.iterator().next());
            boolean guest = owner != null && host != owner;
            if (hosts.size() >= school.classrooms() || guest && hosts.stream().filter(h -> !Objects.equals(h, owner)).count() >= sharedRooms(school)) {
                staying.stream().collect(Collectors.groupingBy(Member::userId, Collectors.counting())).forEach((user, count) -> {
                    problems.put(user, "kein Lehrsaal ist frei");
                    funds.merge(user, (training.cost() + (Objects.equals(owner, user) ? 0 : fee)) * count, Long::sum);
                });
                return;
            }
            hosts.add(host);
            long id = insert(host, school.id(), training, ready, ready.plus(duration(training, host)), users.size() > 1, fee);
            personnel.enrol(staying.stream().map(Member::id).toList(), id);
            result.add(new FollowUp(training, staying, training.cost(), fee, owner));
        });
        return result;
    }

    /** An einer globalen Schule geht es mit dem nächsten Termin weiter. */
    private List<FollowUp> globalFollowUps(long plan, Map<Training, List<Member>> wishes, Instant ready, Map<Long, Long> funds, Map<Long, String> problems) {
        List<FollowUp> result = new ArrayList<>();
        Map<GlobalSchools.Beside, Training> plans = new TreeMap<>(Comparator.comparingLong(GlobalSchools.Beside::id));
        wishes.forEach((training, people) -> global.planBeside(plan, training.id()).ifPresentOrElse(p -> plans.put(p, training),
                () -> people.forEach(m -> problems.put(m.userId(), "„" + training.name() + "“ gibt es dort nicht mehr"))));
        plans.forEach((next, training) -> wishes.get(training).stream()
                .collect(Collectors.groupingBy(Member::userId, TreeMap::new, Collectors.toList())).forEach((user, own) -> {
                    String problem = own.size() > next.seats() ? "„" + training.name() + "“ hat dort nur " + next.seats() + " Plätze"
                            : pay(user, own, next.price(), funds, training);
                    if (problem == null) {
                        try {
                            long id = global.sessionAfter(next.id(), training.id(), next.price(), own.size(), ready);
                            lockCourse(id);
                            Course session = find(id).orElseThrow(CourseService::unknown);
                            if (session.seats() - personnel.ofCourse(id).size() >= own.size()) {
                                personnel.enrol(own.stream().map(Member::id).toList(), id);
                                result.add(new FollowUp(training, own, next.price(), 0, null));
                                return;
                            }
                        } catch (ApiException e) {
                            log.debug("Kein Termin für den Folgelehrgang {}: {}", training.key(), e.getMessage());
                        }
                        funds.merge(user, next.price() * own.size(), Long::sum);
                        problem = "die nächsten Termine für „" + training.name() + "“ sind voll";
                    }
                    problems.put(user, problem);
                }));
        return result;
    }

    /** Darf dieser Spieler hier lernen? In einem gemeinsamen Lehrgang saß er vielleicht noch als Mitglied des Verbunds. */
    private boolean welcome(Building school, long userId) {
        Long alliance = memberships.of(userId).map(Membership::allianceId).orElse(null);
        return within(school, userId, alliance);
    }

    /** Zieht den Preis vom bekannten Guthaben ab. @return Grund, warum es nicht geht, sonst {@code null} */
    private static String pay(long userId, List<Member> members, long price, Map<Long, Long> funds, Training training) {
        if (members.stream().anyMatch(m -> m.followUpPrice() != null && price > m.followUpPrice())) {
            return "„" + training.name() + "“ ist teurer geworden";
        }
        long total = price * members.size();
        if (funds.getOrDefault(userId, 0L) < total) {
            return "deine Credits reichen für „" + training.name() + "“ nicht";
        }
        funds.merge(userId, -total, Long::sum);
        return null;
    }

    private Optional<Course> find(long id) {
        return db.sql("SELECT id, user_id, building_id, training_id, starts_at, ends_at, shared, cost, fee, global_course_id, seats FROM courses WHERE id = :id")
                .param("id", id).query((rs, i) -> new Course(rs.getLong(1), Sql.nullableLong(rs, "user_id"),
                        Sql.nullableLong(rs, "building_id"), rs.getLong(4), Sql.instant(rs, "starts_at"), Sql.instant(rs, "ends_at"),
                        rs.getBoolean("shared"), rs.getLong("cost"), rs.getLong("fee"), Sql.nullableLong(rs, "global_course_id"), rs.getObject("seats", Integer.class))).optional();
    }
}
