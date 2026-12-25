package de.leitstellelive.staff;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.Training;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.CourseFinished;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.staff.PersonnelRepository.Member;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Lehrgänge in Schulen. Teilnehmer behalten ihren Platz auf dem Fahrzeug, fehlen dort aber bis zum Ende. */
@Service
public class CourseService implements JobHandler {

    static final String FINISH_JOB = "course.finish";

    /** @param buildingId fehlt, wenn die Schule mit ihrem Verbund aufgelöst wurde */
    private record Course(long id, long userId, Long buildingId, long trainingId, Instant endsAt) {
    }

    private final JdbcClient db;
    private final PersonnelRepository personnel;
    private final PersonnelService staff;
    private final BuildingService buildings;
    private final Memberships memberships;
    private final Catalog catalog;
    private final EconomyService economy;
    private final GameSettings settings;
    private final JobService jobs;
    private final BoosterService boosters;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    CourseService(JdbcClient db, PersonnelRepository personnel, PersonnelService staff, BuildingService buildings, Memberships memberships,
                  Catalog catalog, EconomyService economy, GameSettings settings, JobService jobs, BoosterService boosters,
                  ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.personnel = personnel;
        this.staff = staff;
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

    @Transactional
    public Building start(long userId, long schoolId, String trainingKey, Set<Long> memberIds) {
        Training training = catalog.trainings().stream().filter(t -> t.active() && t.key().equals(trainingKey))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest("Unbekannter Lehrgang."));
        memberships.hold(userId);
        Set<Long> locks = new TreeSet<>();
        personnel.findAll(memberIds).stream().filter(m -> m.userId() == userId)
                .forEach(m -> locks.add(m.buildingId()));
        Set<Long> stations = new TreeSet<>(locks);
        locks.add(buildings.usableBy(userId).stream().filter(b -> b.id() == schoolId).findFirst()
                .orElseThrow(() -> ApiException.notFound("Schule nicht gefunden.")).id());
        locks.forEach(buildings::lock);

        Building school = buildings.find(schoolId).orElseThrow(() -> ApiException.notFound("Schule nicht gefunden."));
        if (!training.school().equals(catalog.buildingType(school.typeId()).key())) {
            throw ApiException.badRequest("Diesen Lehrgang gibt es hier nicht.");
        }
        if (school.courses().size() >= school.classrooms()) {
            throw ApiException.conflict("Alle Lehrsäle sind belegt.");
        }
        if (memberIds.isEmpty() || memberIds.size() > school.seats()) {
            throw ApiException.badRequest("Bitte wähle zwischen 1 und " + school.seats() + " Teilnehmer aus.");
        }
        List<Member> members = personnel.findAll(memberIds);
        if (members.size() != memberIds.size() || members.stream().anyMatch(m -> m.userId() != userId
                || !catalog.isUseful(training, station(m)))) {
            throw ApiException.notFound("Mindestens eine Person passt nicht zu diesem Lehrgang.");
        }
        for (Member m : members) {
            if (m.inCourse() || m.trainings().contains(trainingKey)) {
                throw ApiException.conflict(m.name() + (m.inCourse() ? " ist schon in einem Lehrgang."
                        : " hat diese Ausbildung bereits."));
            }
        }
        var affected = staff.lockAtStation(members);
        Instant endsAt = Sql.now().plusMillis(Math.max(1000,
                Math.round(60_000 * training.durationMinutes() * settings.getDouble("trainings.durationFactor")
                        / boosters.factor(userId, Kind.TRAINING))));
        long id = db.sql("INSERT INTO courses (user_id, building_id, training_id, ends_at) "
                        + "VALUES (:user, :building, :training, :end) RETURNING id")
                .param("user", userId).param("building", schoolId).param("training", training.id())
                .param("end", Sql.ts(endsAt)).query(Long.class).single();
        personnel.enrol(memberIds, id);
        affected.forEach(v -> staff.refresh(v.id()));
        stations.forEach(staff::refreshVolunteers);
        jobs.schedule(FINISH_JOB, id, endsAt);
        // Vor der Buchung, damit der Generator-Job wie im Einsatzablauf vor dem Konto gesperrt wird.
        stations.add(schoolId);
        stations.forEach(this::buildingChanged);
        economy.book(userId, -training.cost() * members.size(),
                "Lehrgang: " + training.name() + ", Teilnehmer: " + members.size(), "course", schoolId);
        buildings.requireFirstVehicleAffordable(userId);
        return buildings.find(schoolId).orElseThrow();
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
        tx.executeWithoutResult(status -> finish(courseId));
        return null;
    }

    /** Schließt alle laufenden Lehrgänge eines Spielers sofort ab (Admin-Bereich). */
    @Transactional
    public int finishAll(long userId) {
        List<Long> ids = db.sql("SELECT id FROM courses WHERE user_id = :user ORDER BY id").param("user", userId)
                .query(Long.class).list();
        // Alle Gebäude vorab in fester Reihenfolge sperren, wie es auch der Job eines einzelnen Lehrgangs tut.
        ids.stream().flatMap(id -> lockIds(id).stream()).distinct().sorted().forEach(buildings::lock);
        for (long id : ids) {
            // Der geplante Job findet den Lehrgang später nicht mehr.
            db.sql("UPDATE courses SET ends_at = :now WHERE id = :id")
                    .param("now", Sql.ts(Sql.now().minusSeconds(1))).param("id", id).update();
            finish(id);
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

    private void finish(long courseId) {
        Set<Long> locks = lockIds(courseId);
        locks.forEach(buildings::lock);
        Course course = find(courseId).orElse(null);
        if (course == null || course.endsAt().isAfter(Sql.now())) {
            return;
        }
        Training training = catalog.training(course.trainingId());
        List<Member> members = personnel.ofCourse(courseId);
        personnel.graduate(courseId, training.key());
        db.sql("DELETE FROM courses WHERE id = :id").param("id", courseId).update();
        members.stream().map(Member::vehicleId).filter(Objects::nonNull).distinct().sorted().forEach(staff::refresh);
        locks.forEach(staff::refreshVolunteers);
        locks.forEach(this::buildingChanged);
        events.publishEvent(new CourseFinished(course.userId(), courseId, training.name(), members.size()));
    }

    private Optional<Course> find(long id) {
        return db.sql("SELECT id, user_id, building_id, training_id, ends_at FROM courses WHERE id = :id")
                .param("id", id).query((rs, i) -> new Course(rs.getLong(1), rs.getLong(2),
                        Sql.nullableLong(rs, "building_id"), rs.getLong(4), Sql.instant(rs, "ends_at"))).optional();
    }
}
