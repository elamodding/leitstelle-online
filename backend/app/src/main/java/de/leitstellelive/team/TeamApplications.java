package de.leitstellelive.team;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ApplicationChanged;
import de.leitstellelive.core.GameEvents.ApplicationReceived;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.Role;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bewerbungen von Spielern für das Team: absenden, lesen, entscheiden und nach einiger Zeit löschen. */
@Service
public class TeamApplications {

    /** NEW: ungelesen, REVIEW: das Team hat sie sich vorgenommen. */
    public enum State {
        NEW, REVIEW, ACCEPTED, REJECTED;

        public boolean decided() {
            return this == ACCEPTED || this == REJECTED;
        }
    }

    public record Answer(String question, String answer) {
    }

    /** Wie die sich bewerbende Person ihre Bewerbung sieht. */
    public record Own(long id, String post, List<Answer> answers, State state, String reply, Instant createdAt, Instant decidedAt) {
    }

    /**
     * @param open    es gibt Posten, auf die man sich bewerben kann
     * @param blocked warum es gerade nicht geht, {@code null}, wenn es geht
     * @param own     eigene Bewerbungen, die neueste zuerst
     */
    public record View(boolean open, String intro, int minAge, List<ApplicationForm.Post> posts, List<ApplicationForm.Question> questions,
                       String blocked, List<Own> own, long keepDays) {
    }

    /**
     * Wie das Team sie sieht.
     *
     * @param discord    Name auf Discord, {@code null} ohne Verknüpfung
     * @param warnings   Zahl der Verwarnungen
     * @param lastSeen   fehlt wie {@code discord} und {@code warnings} allen, die keine Spieler ansehen dürfen
     * @param decidedBy  Name, {@code null} ohne Entscheidung oder wenn das Konto gelöscht ist
     */
    public record Entry(long id, long userId, String name, Role role, String post, List<Answer> answers, State state, String note, String reply,
                        Instant createdAt, Instant decidedAt, String decidedBy, Instant registeredAt, Instant lastSeen, long rankPoints,
                        String discord, Long warnings) {

        /** Ohne das, was sonst nur auf der Seite des Spielers steht. */
        public Entry withoutAccount() {
            return new Entry(id, userId, name, role, post, answers, state, note, reply, createdAt, decidedAt, decidedBy, registeredAt, null, rankPoints, null, null);
        }
    }

    /** @param before Stand unmittelbar vor der Änderung */
    public record Edit(Entry before, Entry after) {
    }

    /** Was der Bot auf Discord meldet, ohne Namen und Inhalt. */
    public record Notice(long id, String post, Instant at) {
    }

    /** So viele Tage nach der Entscheidung löscht das Spiel eine Bewerbung, ohne Entscheidung so viele nach dem Absenden. */
    public static final int KEEP_DAYS = 180;
    static final int MAX_ANSWER = 2000;
    private static final String SETTING = "team.applications";
    private static final int LIST = 500;

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final InboxService inbox;
    private final RateLimiter limiter;
    private final ApplicationEventPublisher events;

    TeamApplications(JdbcClient db, Json json, GameSettings settings, InboxService inbox, RateLimiter limiter, ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.inbox = inbox;
        this.limiter = limiter;
        this.events = events;
    }

    public ApplicationForm form() {
        return json.read(settings.get(SETTING).toString(), ApplicationForm.class);
    }

    @Transactional
    public ApplicationForm save(ApplicationForm form) {
        ApplicationForm checked = form.checked();
        settings.set(SETTING, checked);
        events.publishEvent(new WorldChanged());
        return checked;
    }

    /** Ob der Punkt im Menü steht: solange gesucht wird, und für alle, deren Bewerbung noch läuft. */
    public boolean shown(long userId) {
        return !form().openPosts().isEmpty() || db.sql("SELECT count(*) FROM team_applications WHERE user_id = :user AND state IN ('NEW', 'REVIEW')")
                .param("user", userId).query(Long.class).single() > 0;
    }

    public View view(long userId, Role role) {
        ApplicationForm form = form();
        List<Own> own = own(userId);
        return new View(!form.openPosts().isEmpty(), form.intro(), form.minAge(), form.openPosts(), form.questions(),
                blocked(form, own, role), own, KEEP_DAYS);
    }

    private List<Own> own(long userId) {
        return db.sql("SELECT * FROM team_applications WHERE user_id = :user ORDER BY id DESC").param("user", userId)
                .query((rs, i) -> new Own(rs.getLong("id"), rs.getString("post"), answers(rs), State.valueOf(rs.getString("state")), rs.getString("reply"),
                        Sql.instant(rs, "created_at"), Sql.instant(rs, "decided_at"))).list();
    }

    private static String blocked(ApplicationForm form, List<Own> own, Role role) {
        if (role != Role.PLAYER) {
            return "Du gehörst schon zum Team.";
        }
        if (form.openPosts().isEmpty()) {
            return "Zurzeit suchen wir niemanden. Schau später wieder vorbei.";
        }
        if (own.isEmpty()) {
            return null;
        }
        Own latest = own.get(0);
        if (!latest.state.decided()) {
            return "Deine Bewerbung ist bei uns. Eine neue geht erst, wenn wir entschieden haben oder du sie zurückziehst.";
        }
        Instant again = latest.decidedAt.plus(Duration.ofDays(form.waitDays()));
        long days = (Duration.between(Instant.now(), again).toHours() + 24) / 24;
        return again.isAfter(Instant.now()) ? "Neu bewerben kannst du dich " + (days == 1 ? "morgen" : "in " + days + " Tagen") + "." : null;
    }

    /** @param answers Schlüssel der Frage und Antwort */
    @Transactional
    public View apply(long userId, Role role, String post, Map<String, String> answers, boolean oldEnough) {
        ApplicationForm form = form();
        // Zwei Fenster zugleich: Die zweite Anfrage wartet und sieht dann die Bewerbung der ersten.
        db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
        String blocked = blocked(form, own(userId), role);
        if (blocked != null) {
            throw ApiException.conflict(blocked);
        }
        ApplicationForm.Post chosen = form.openPosts().stream().filter(p -> p.key().equals(post)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Für diesen Posten suchen wir gerade niemanden. Wähle einen anderen."));
        if (form.minAge() > 0 && !oldEnough) {
            throw ApiException.badRequest("Bestätige bitte, dass du mindestens " + form.minAge() + " Jahre alt bist.");
        }
        List<Answer> given = new ArrayList<>();
        for (ApplicationForm.Question question : form.questions()) {
            String answer = Optional.ofNullable(answers.get(question.key())).map(a -> a.replace("\0", "").strip()).orElse("");
            if (answer.isEmpty() && question.required()) {
                throw ApiException.badRequest("Beantworte bitte noch: " + question.text());
            }
            if (answer.length() > MAX_ANSWER) {
                throw ApiException.badRequest("Eine Antwort darf höchstens " + MAX_ANSWER + " Zeichen haben.");
            }
            if (!answer.isEmpty()) {
                given.add(new Answer(question.text(), answer));
            }
        }
        if (given.isEmpty()) {
            throw ApiException.badRequest("Beantworte bitte mindestens eine Frage.");
        }
        // Zurückziehen und neu absenden soll das Team nicht mit Meldungen überschütten.
        limiter.check("application:" + userId, 3, Duration.ofDays(1));
        try {
            long id = db.sql("INSERT INTO team_applications (user_id, post, answers_json) VALUES (:user, :post, :answers::jsonb) RETURNING id")
                    .param("user", userId).param("post", chosen.name()).param("answers", json.write(given)).query(Long.class).single();
            events.publishEvent(new ApplicationReceived(id));
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Du hast dich schon beworben.");
        }
        return view(userId, role);
    }

    /** Zieht eine offene Bewerbung zurück und löscht sie dabei. */
    @Transactional
    public void withdraw(long userId, long id) {
        if (db.sql("DELETE FROM team_applications WHERE id = :id AND user_id = :user AND state IN ('NEW', 'REVIEW')")
                .param("id", id).param("user", userId).update() == 0) {
            throw ApiException.conflict("Über diese Bewerbung ist schon entschieden, oder es gibt sie nicht mehr.");
        }
        events.publishEvent(new ApplicationChanged(userId));
    }

    /** Offene zuerst, die älteste wartet am längsten und steht oben, danach die entschiedenen. */
    public List<Entry> all() {
        List<Entry> all = new ArrayList<>(db.sql(SELECT + "WHERE a.decided_at IS NULL ORDER BY a.id LIMIT " + LIST).query((rs, i) -> entry(rs)).list());
        all.addAll(db.sql(SELECT + "WHERE a.decided_at IS NOT NULL ORDER BY a.decided_at DESC LIMIT " + LIST).query((rs, i) -> entry(rs)).list());
        return all;
    }

    public Entry find(long id) {
        return db.sql(SELECT + "WHERE a.id = :id").param("id", id).query((rs, i) -> entry(rs)).optional()
                .orElseThrow(() -> ApiException.notFound("Diese Bewerbung gibt es nicht mehr. Vielleicht wurde sie zurückgezogen."));
    }

    public long countNew() {
        return db.sql("SELECT count(*) FROM team_applications WHERE state = 'NEW'").query(Long.class).single();
    }

    /**
     * Setzt eine offene Bewerbung auf ungelesen oder in Arbeit oder ändert die Notiz.
     *
     * @param review   {@code null}: der Stand bleibt
     * @param note     {@code null}: die Notiz bleibt
     * @param noteSeen Notiz, die beim Schreiben zu sehen war. Steht dort inzwischen eine andere, geht keine von beiden verloren
     */
    @Transactional
    public Edit edit(long id, Boolean review, String note, String noteSeen) {
        Entry before = locked(id);
        if (review != null && before.state.decided()) {
            throw ApiException.conflict("Über diese Bewerbung ist schon entschieden.");
        }
        if (note != null && !before.note.equals(noteSeen)) {
            throw ApiException.conflict("Jemand anderes hat die Notiz inzwischen geändert. Sieh sie dir an und speichere dann noch einmal.");
        }
        db.sql("UPDATE team_applications SET state = :state, note = :note WHERE id = :id").param("id", id).param("note", note == null ? before.note : note.strip())
                .param("state", (review == null ? before.state : review ? State.REVIEW : State.NEW).name()).update();
        events.publishEvent(new ApplicationChanged(before.userId));
        return new Edit(before, find(id));
    }

    /** Entscheidet und schickt die Nachricht ins Postfach. */
    @Transactional
    public Entry decide(long id, boolean accept, String reply, long adminId) {
        Entry before = locked(id);
        if (before.state.decided()) {
            throw ApiException.conflict("Über diese Bewerbung ist schon entschieden.");
        }
        db.sql("UPDATE team_applications SET state = :state, reply = :reply, decided_at = now(), decided_by = :admin WHERE id = :id").param("id", id)
                .param("state", (accept ? State.ACCEPTED : State.REJECTED).name()).param("reply", reply.strip()).param("admin", adminId).update();
        inbox.send(before.userId, accept ? "Deine Bewerbung ist angenommen" : "Zu deiner Bewerbung",
                (accept ? "Glückwunsch! Deine Bewerbung als „" + before.post + "“ ist angenommen."
                        : "Danke für deine Bewerbung als „" + before.post + "“. Diesmal hat es leider nicht geklappt.")
                        + (reply.isBlank() ? "" : "\n\n" + reply.strip()));
        events.publishEvent(new ApplicationChanged(before.userId));
        return find(id);
    }

    @Transactional
    public Entry delete(long id) {
        Entry before = locked(id);
        db.sql("DELETE FROM team_applications WHERE id = :id").param("id", id).update();
        events.publishEvent(new ApplicationChanged(before.userId));
        return before;
    }

    private Entry locked(long id) {
        db.sql("SELECT id FROM team_applications WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
        return find(id);
    }

    /** Noch nicht auf Discord gemeldet, vom letzten Tag. */
    public List<Notice> unposted() {
        return db.sql("SELECT id, post, created_at FROM team_applications a WHERE created_at > now() - interval '1 day' AND NOT EXISTS (SELECT 1 FROM discord_posts p "
                        + "WHERE p.kind = 'application' AND p.ref = a.id::text) ORDER BY id LIMIT 10")
                .query((rs, i) -> new Notice(rs.getLong("id"), rs.getString("post"), Sql.instant(rs, "created_at"))).list();
    }

    @Scheduled(cron = "0 17 4 * * *", zone = "Europe/Berlin")
    @Transactional
    public void clean() {
        db.sql("DELETE FROM team_applications WHERE coalesce(decided_at, created_at) < now() - make_interval(days => :days)").param("days", KEEP_DAYS).update();
    }

    private static final String SELECT = """
            SELECT a.*, u.name, u.role, u.created_at AS registered_at, u.last_seen, u.rank_points, d.name AS decider,
                (SELECT l.discord_name FROM discord_links l WHERE l.user_id = u.id) AS discord,
                (SELECT count(*) FROM warnings w WHERE w.user_id = u.id) AS warnings
            FROM team_applications a JOIN users u ON u.id = a.user_id LEFT JOIN users d ON d.id = a.decided_by
            """;

    private Entry entry(ResultSet rs) throws SQLException {
        return new Entry(rs.getLong("id"), rs.getLong("user_id"), rs.getString("name"), Role.valueOf(rs.getString("role")), rs.getString("post"), answers(rs),
                State.valueOf(rs.getString("state")), rs.getString("note"), rs.getString("reply"), Sql.instant(rs, "created_at"), Sql.instant(rs, "decided_at"),
                rs.getString("decider"), Sql.instant(rs, "registered_at"), Sql.instant(rs, "last_seen"), rs.getLong("rank_points"), rs.getString("discord"),
                rs.getLong("warnings"));
    }

    private List<Answer> answers(ResultSet rs) throws SQLException {
        return json.read(rs.getString("answers_json"), new TypeReference<>() {
        });
    }
}
