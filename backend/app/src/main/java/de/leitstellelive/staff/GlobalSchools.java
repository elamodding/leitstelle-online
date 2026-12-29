package de.leitstellelive.staff;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.Training;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.GlobalSchoolChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.routing.LatLon;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Schulen des Teams für alle Spieler. Für jeden Lehrgang im Plan steht immer der nächste Termin zur Anmeldung offen. Er beginnt von
 * selbst, ohne Teilnehmer fällt er aus. Anmelden, abmelden und abschließen erledigt {@link CourseService}.
 */
@Service
public class GlobalSchools implements JobHandler {

    static final String OPEN_JOB = "course.open";
    /** So viele Termine weit sucht {@link #sessionAfter} nach freien Plätzen. */
    private static final int MAX_LATER = 20;
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    /**
     * Ein Lehrgang im Plan einer Schule.
     *
     * @param id           fehlt bei einem neuen
     * @param firstMinute  Minute des Tages, in der der erste beginnt
     * @param everyMinutes Abstand zum nächsten, teilt einen Tag ohne Rest
     */
    public record Plan(Long id, String training, int seats, long price, int firstMinute, int everyMinutes, int durationMinutes) {
    }

    /** Ein Termin, offen zur Anmeldung oder schon im Unterricht. */
    public record Session(long id, String training, Instant startsAt, Instant endsAt, int participants, int seats, long price) {
    }

    /** @param active nimmt neue Anmeldungen an */
    public record School(long id, long typeId, String name, String place, double lat, double lon, boolean active, List<Plan> plans,
                         List<Session> courses) {
        public LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    private static final String SELECT = """
            SELECT s.id, s.type_id, s.name, s.place, ST_Y(s.geom::geometry) AS lat, ST_X(s.geom::geometry) AS lon, s.active,
                (SELECT coalesce(jsonb_agg(jsonb_build_object('id', g.id, 'training', t.key, 'seats', g.seats, 'price', g.price,
                    'firstMinute', g.first_minute, 'everyMinutes', g.every_minutes, 'durationMinutes', g.duration_minutes) ORDER BY t.name, g.id), '[]')
                 FROM global_courses g JOIN trainings t ON t.id = g.training_id WHERE g.school_id = s.id) AS plans,
                (SELECT coalesce(jsonb_agg(jsonb_build_object('id', c.id, 'training', t.key, 'startsAt', c.starts_at, 'endsAt', c.ends_at,
                    'participants', (SELECT count(*) FROM personnel p WHERE p.course_id = c.id), 'seats', c.seats, 'price', c.cost) ORDER BY c.starts_at, c.id), '[]')
                 FROM courses c JOIN global_courses g ON g.id = c.global_course_id JOIN trainings t ON t.id = c.training_id
                 WHERE g.school_id = s.id) AS courses
            FROM global_schools s
            """;

    private final JdbcClient db;
    private final ObjectMapper json;
    private final Catalog catalog;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    GlobalSchools(JdbcClient db, ObjectMapper json, Catalog catalog, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.catalog = catalog;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Alle Schulen, auch geschlossene (Admin-Bereich). */
    public List<School> all() {
        return db.sql(SELECT + "ORDER BY s.name, s.id").query((rs, i) -> school(rs.getLong("id"), rs.getLong("type_id"), rs.getString("name"),
                rs.getString("place"), rs.getDouble("lat"), rs.getDouble("lon"), rs.getBoolean("active"), rs.getString("plans"),
                rs.getString("courses"))).list();
    }

    /** Was Spieler sehen: offene Schulen und geschlossene, solange dort noch jemand angemeldet ist oder lernt. */
    public List<School> open() {
        return all().stream().filter(GlobalSchools::visible).toList();
    }

    public Optional<School> find(long id) {
        return all().stream().filter(s -> s.id == id).findFirst();
    }

    public static boolean visible(School school) {
        return school.active || !school.courses.isEmpty();
    }

    private School school(long id, long type, String name, String place, double lat, double lon, boolean active, String plans, String courses) {
        try {
            return new School(id, type, name, place, lat, lon, active, json.readValue(plans, new TypeReference<>() { }),
                    json.readValue(courses, new TypeReference<>() { }));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Baut eine Schule oder ändert sie. Wer schon angemeldet ist, behält Termin und Preis, das Neue gilt ab dem nächsten Termin.
     *
     * @param id   fehlt für eine neue
     * @param site geprüfter Bauplatz
     */
    @Transactional
    public School save(Long id, BuildingService.Plan site, String name, boolean active, List<Plan> plans) {
        long school = db.sql(id == null
                        ? "INSERT INTO global_schools (type_id, name, place, geom, active) VALUES (:type, :name, :place, "
                        + "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :active) RETURNING id"
                        : "UPDATE global_schools SET type_id = :type, name = :name, place = :place, "
                        + "geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, active = :active WHERE id = :id RETURNING id")
                .param("type", site.type().id()).param("name", name).param("place", site.place()).param("lat", site.position().lat())
                .param("lon", site.position().lon()).param("active", active).param("id", id).query(Long.class).optional()
                .orElseThrow(GlobalSchools::unknown);
        List<Long> before = db.sql("SELECT id FROM global_courses WHERE school_id = :id ORDER BY id FOR UPDATE").param("id", school).query(Long.class).list();
        List<Long> kept = new ArrayList<>();
        for (Plan p : plans) {
            Training training = catalog.trainings().stream().filter(t -> t.key().equals(p.training)).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("Unbekannter Lehrgang."));
            if (p.id != null && (!before.contains(p.id) || kept.contains(p.id))) {
                throw ApiException.conflict("Der Plan wurde inzwischen geändert. Bitte lade die Seite neu.");
            }
            kept.add(db.sql(p.id == null
                            ? "INSERT INTO global_courses (school_id, training_id, seats, price, first_minute, every_minutes, duration_minutes) "
                            + "VALUES (:school, :training, :seats, :price, :first, :every, :duration) RETURNING id"
                            : "UPDATE global_courses SET training_id = :training, seats = :seats, price = :price, first_minute = :first, "
                            + "every_minutes = :every, duration_minutes = :duration WHERE id = :id AND school_id = :school RETURNING id")
                    .param("id", p.id).param("school", school).param("training", training.id()).param("seats", p.seats).param("price", p.price)
                    .param("first", p.firstMinute).param("every", p.everyMinutes).param("duration", p.durationMinutes).query(Long.class).single());
        }
        for (long plan : before) {
            if (!kept.contains(plan)) {
                if (occupied(plan)) {
                    throw ApiException.conflict("Ein Lehrgang, den du entfernen willst, hat noch Teilnehmer. Schließe die Schule oder warte, bis er zu Ende ist.");
                }
                clear(plan, true);
                db.sql("DELETE FROM global_courses WHERE id = :id").param("id", plan).update();
                jobs.cancelUnique(OPEN_JOB, plan);
            }
        }
        for (long plan : kept) {
            clear(plan, true);
            Instant next = advance(plan);
            if (next != null) {
                jobs.replaceUnique(OPEN_JOB, plan, next);
            }
        }
        events.publishEvent(new GlobalSchoolChanged(school));
        return find(school).orElseThrow();
    }

    @Transactional
    public School delete(long id) {
        School school = find(id).orElseThrow(GlobalSchools::unknown);
        db.sql("SELECT id FROM global_courses WHERE school_id = :id ORDER BY id FOR UPDATE").param("id", id).query(Long.class).list().forEach(plan -> {
            if (occupied(plan)) {
                throw ApiException.conflict("Hier sind noch Teilnehmer angemeldet oder im Unterricht. Schließe die Schule zuerst und warte, bis alle fertig sind.");
            }
            clear(plan, true);
            jobs.cancelUnique(OPEN_JOB, plan);
        });
        db.sql("DELETE FROM global_schools WHERE id = :id").param("id", id).update();
        events.publishEvent(new GlobalSchoolChanged(id));
        return school;
    }

    private static ApiException unknown() {
        return ApiException.notFound("Diese Schule gibt es nicht mehr.");
    }

    /** Sperrt die Termine, damit eine Anmeldung, die gerade läuft, noch mitzählt. */
    private boolean occupied(long plan) {
        db.sql("SELECT id FROM courses WHERE global_course_id = :id ORDER BY id FOR UPDATE").param("id", plan).query(Long.class).list();
        return db.sql("SELECT EXISTS (SELECT 1 FROM courses c JOIN personnel p ON p.course_id = c.id WHERE c.global_course_id = :id)")
                .param("id", plan).query(Boolean.class).single();
    }

    /** Streicht Termine ohne Teilnehmer: die schon begonnen haben, mit {@code open} auch den offenen. */
    private void clear(long plan, boolean open) {
        occupied(plan);
        db.sql("DELETE FROM courses c WHERE global_course_id = :id AND (:open OR starts_at <= :now) "
                        + "AND NOT EXISTS (SELECT 1 FROM personnel p WHERE p.course_id = c.id) AND NOT EXISTS (SELECT 1 FROM vehicles v WHERE v.course_id = c.id)")
                .param("id", plan).param("open", open).param("now", Sql.ts(Sql.now())).update();
    }

    private Due due(long plan) {
        return db.sql("SELECT g.training_id, g.seats, g.price, g.first_minute, g.every_minutes, g.duration_minutes, s.active "
                + "FROM global_courses g JOIN global_schools s ON s.id = g.school_id WHERE g.id = :id FOR UPDATE OF g").param("id", plan)
                .query(Due.class).optional().orElse(null);
    }

    private record Due(long trainingId, int seats, long price, int firstMinute, int everyMinutes, int durationMinutes, boolean active) {
    }

    /** Öffnet die Anmeldung für den nächsten Termin, falls keiner offen ist. @return Beginn des nächsten Termins */
    private Instant advance(long plan) {
        Due due = due(plan);
        if (due == null) {
            return null;
        }
        clear(plan, !due.active);
        if (!due.active) {
            return null;
        }
        Instant start = next(Sql.now(), due.firstMinute, due.everyMinutes);
        session(plan, due, start);
        return start;
    }

    /** Der Lehrgang aus dem Plan zu diesem Termin, bei Bedarf neu angelegt. */
    private long session(long plan, Due due, Instant start) {
        Long known = db.sql("SELECT id FROM courses WHERE global_course_id = :id AND starts_at = :start ORDER BY id LIMIT 1")
                .param("id", plan).param("start", Sql.ts(start)).query(Long.class).optional().orElse(null);
        if (known != null) {
            return known;
        }
        Instant end = start.plus(Duration.ofMinutes(due.durationMinutes));
        long id = db.sql("INSERT INTO courses (training_id, starts_at, ends_at, shared, cost, seats, global_course_id) "
                        + "VALUES (:training, :start, :end, false, :price, :seats, :plan) RETURNING id")
                .param("training", due.trainingId).param("start", Sql.ts(start)).param("end", Sql.ts(end)).param("price", due.price)
                .param("seats", due.seats).param("plan", plan).query(Long.class).single();
        jobs.schedule(CourseService.FINISH_JOB, id, end);
        return id;
    }

    /** Ein anderer Lehrgang im Plan derselben Schule. */
    record Beside(long id, long price, int seats) {
    }

    /** Diesen Lehrgang bietet die Schule neben dem genannten auch an, der günstigste zuerst. */
    Optional<Beside> planBeside(long plan, long trainingId) {
        return db.sql("SELECT o.id, o.price, o.seats FROM global_courses g JOIN global_schools s ON s.id = g.school_id AND s.active "
                        + "JOIN global_courses o ON o.school_id = g.school_id WHERE g.id = :plan AND o.training_id = :training ORDER BY o.price, o.id LIMIT 1")
                .param("plan", plan).param("training", trainingId).query(Beside.class).optional();
    }

    /**
     * Der erste spätere Termin desselben Lehrgangs mit genug Plätzen, für alle mit einem weiten Weg. Der Aufrufer hat die Wachen schon
     * gesperrt und sperrt danach den Termin.
     */
    public long sessionAfter(long plan, long trainingId, long price, int people, Instant arrival) {
        Due due = due(plan);
        if (due == null || !due.active || due.trainingId != trainingId || due.price != price) {
            throw ApiException.conflict("Der Weg ist zu weit für diesen Termin, und danach gibt es den Lehrgang so nicht mehr. Bitte wähle einen anderen.");
        }
        Instant start = next(arrival, due.firstMinute, due.everyMinutes);
        for (int i = 0; i < MAX_LATER; i++, start = next(start, due.firstMinute, due.everyMinutes)) {
            long id = session(plan, due, start);
            // Ein Termin mit Teilnehmern kann noch aus einem älteren Plan stammen, mit anderem Preis oder anderem Lehrgang.
            if (db.sql("SELECT training_id = :training AND cost = :price AND seats >= :people + (SELECT count(*) FROM personnel WHERE course_id = c.id) "
                            + "FROM courses c WHERE id = :id").param("training", trainingId).param("price", price).param("people", people)
                    .param("id", id).query(Boolean.class).single()) {
                return id;
            }
        }
        throw ApiException.conflict("Auch die nächsten Termine sind voll. Bitte schick weniger Leute oder versuch es später.");
    }

    /** Der nächste Termin nach {@code now}. Jeder Tag beginnt mit dem ersten Termin von vorn, in deutscher Zeit gerechnet und damit auch nach der Zeitumstellung zur selben Uhrzeit. */
    static Instant next(Instant now, int firstMinute, int everyMinutes) {
        for (LocalDate day = ZonedDateTime.ofInstant(now, ZONE).toLocalDate(); ; day = day.plusDays(1)) {
            LocalDateTime end = day.plusDays(1).atStartOfDay();
            for (LocalDateTime at = day.atStartOfDay().plusMinutes(firstMinute); at.isBefore(end); at = at.plusMinutes(everyMinutes)) {
                Instant start = at.atZone(ZONE).toInstant();
                if (start.isAfter(now)) {
                    return start;
                }
            }
        }
    }

    @Override
    public String type() {
        return OPEN_JOB;
    }

    @Override
    public Instant run(long plan) {
        return tx.execute(status -> {
            Instant next = advance(plan);
            db.sql("SELECT school_id FROM global_courses WHERE id = :id").param("id", plan).query(Long.class).optional()
                    .ifPresent(school -> events.publishEvent(new GlobalSchoolChanged(school)));
            return next;
        });
    }
}
