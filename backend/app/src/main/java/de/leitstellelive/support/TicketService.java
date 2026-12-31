package de.leitstellelive.support;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Images;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.TicketChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Anfragen der Spieler an das Team mit Antworten und internen Notizen. */
@Service
public class TicketService {

    public enum Category {
        QUESTION("Frage"), BUG("Fehler im Spiel"), ACCOUNT("Mein Konto"), PLAYER("Problem mit Mitspielern"), IDEA("Vorschlag");

        private final String label;

        Category(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** WAITING: Das Team hat etwas gefragt und wartet auf den Spieler. */
    public enum State {
        OPEN("Offen"), IN_PROGRESS("In Bearbeitung"), WAITING("Wartet auf Spieler"), DONE("Erledigt");

        private final String label;

        State(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** Wie dringend das Team ein Ticket einstuft. Spieler sehen es nicht. */
    public enum Priority {
        LOW("Niedrig"), NORMAL("Normal"), HIGH("Hoch"), URGENT("Dringend");

        private final String label;

        Priority(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum Kind { PLAYER, STAFF, NOTE, AI, SYSTEM }

    /**
     * @param unread      ungelesene Antwort für den Spieler
     * @param parentId    Sammelticket, zu dem dieses gehört
     * @param needsAnswer zuletzt hat ein Spieler geschrieben, das Team ist dran
     */
    public record Ticket(long id, long userId, String player, String subject, Category category, State state, Priority priority, List<String> labels,
                         Long assigneeId, String assignee, Long parentId, Boolean needsAnswer, boolean unread, Integer rating, String ratingText,
                         Instant waitingSince, Instant closedAt, Instant createdAt, Instant updatedAt) {

        /** Was nur das Team angeht, fehlt. */
        Ticket forPlayer() {
            return new Ticket(id, userId, player, subject, category, state, null, null, null, null, null, null, unread, rating, ratingText, waitingSince, closedAt, createdAt, updatedAt);
        }
    }

    /** @param authorId fehlt bei Antworten des Teams, wenn ein Spieler liest */
    public record Message(long id, Kind kind, Long authorId, String author, String text, List<TicketImages.Image> images, Instant createdAt) {
    }

    /** Was mit dem Ticket passiert ist. */
    public record Event(long id, String actor, String text, Instant createdAt) {
    }

    /**
     * Was fehlt, bleibt unverändert.
     *
     * @param assigneeId 0 = niemand
     * @param addLabel   kommt zu den Etiketten dazu, {@code removeLabel} geht weg. So überschreiben sich zwei gleichzeitige Änderungen nicht
     * @param parentId   Nummer des Sammeltickets, 0 = keines
     */
    public record Change(State state, Long assigneeId, Priority priority, String addLabel, String removeLabel, Long parentId) {

        public static Change to(State state) {
            return new Change(state, null, null, null, null, null);
        }
    }

    public record Player(long id, String name) {
    }

    /**
     * @param players weitere Spieler, die mitlesen und antworten
     * @param ai      ob die KI hier auf Nachrichten der Spieler antwortet
     * @param tech    Angaben zum Gerät, die der Spieler mitgeschickt hat
     * @param closes  dann schließt sich das Ticket ohne Antwort des Spielers von selbst
     * @param events  Verlauf der Änderungen, nur für das Team
     * @param related Tickets, die an diesem Sammelticket hängen, nur für das Team
     */
    public record Thread(Ticket ticket, List<Message> messages, List<Player> players, boolean ai, Map<String, String> tech, Instant closes,
                         List<Event> events, List<Ticket> related) {
    }

    private static final int MAX_LABELS = 8;
    private static final int MAX_LABEL = 30;
    private static final int MAX_PLAYERS = 10;
    private static final int PAGE = 50;
    /**
     * Darin ist das Team dran. Die Antwort der KI zählt, solange sie den Fall betreut. Hat sie ihn abgegeben, wartet der Spieler auf das Team.
     */
    public static final String NEEDS_ANSWER = """
            (t.state IN ('OPEN', 'IN_PROGRESS') AND (SELECT m.kind FROM ticket_messages m WHERE m.ticket_id = t.id AND m.kind NOT IN ('NOTE', 'SYSTEM')
                AND (m.kind <> 'AI' OR NOT t.ai_off) ORDER BY m.id DESC LIMIT 1) = 'PLAYER')""";
    private static final String SELECT = "SELECT t.*, t.player_unread AS unread, u.name AS player, a.name AS assignee, " + NEEDS_ANSWER + """
             AS needs_answer
            FROM tickets t JOIN users u ON u.id = t.user_id LEFT JOIN users a ON a.id = t.assignee_id
            """;
    /** Kennung eines Spielers bei den Grenzen der KI. */
    static final String PLAYER = "spiel-";

    private final JdbcClient db;
    private final GameSettings settings;
    private final TicketHelper helper;
    private final TicketImages images;
    private final Json json;
    private final ApplicationEventPublisher events;

    TicketService(JdbcClient db, GameSettings settings, TicketHelper helper, TicketImages images, Json json, ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.helper = helper;
        this.images = images;
        this.json = json;
        this.events = events;
    }

    public List<Ticket> ofUser(long userId) {
        return db.sql("""
                SELECT t.*, u.name AS player, NULL AS assignee, false AS needs_answer, CASE WHEN t.user_id = :user THEN t.player_unread ELSE p.unread END AS unread
                FROM tickets t JOIN users u ON u.id = t.user_id LEFT JOIN ticket_players p ON p.ticket_id = t.id AND p.user_id = :user
                WHERE t.user_id = :user OR p.user_id IS NOT NULL ORDER BY t.updated_at DESC, t.id DESC LIMIT 50""")
                .param("user", userId).query(TicketService::ticket).list().stream().map(Ticket::forPlayer).toList();
    }

    public long unread(long userId) {
        return db.sql("SELECT (SELECT count(*) FROM tickets WHERE user_id = :user AND player_unread) "
                + "+ (SELECT count(*) FROM ticket_players WHERE user_id = :user AND unread)").param("user", userId)
                .query(Long.class).single();
    }

    /** Sicht des Spielers ohne interne Notizen. Damit gilt die Antwort als gelesen. */
    @Transactional
    public Thread open(long userId, long id) {
        Ticket ticket = joined(userId, id);
        int read = ticket.userId == userId
                ? db.sql("UPDATE tickets SET player_unread = false WHERE id = :id AND player_unread").param("id", id).update()
                : db.sql("UPDATE ticket_players SET unread = false WHERE ticket_id = :id AND user_id = :user AND unread").param("id", id)
                        .param("user", userId).update();
        if (read > 0) {
            events.publishEvent(new TicketChanged(userId, id));
        }
        // Namen des Teams gehen den Spieler nichts an.
        return new Thread(require(id).forPlayer(), messages(id).stream().filter(m -> m.kind != Kind.NOTE)
                .map(m -> m.kind == Kind.STAFF ? new Message(m.id, m.kind, null, "Team", m.text, m.images, m.createdAt) : m).toList(),
                players(id), answeredByAi(id), ticket.userId == userId ? tech(id) : null, closes(ticket), null, null);
    }

    /** Sicht des Teams mit Notizen und Verlauf. */
    public Thread forTeamOpen(long id) {
        Ticket ticket = require(id);
        return new Thread(ticket, messages(id), players(id), answeredByAi(id), tech(id), closes(ticket),
                db.sql("SELECT * FROM ticket_events WHERE ticket_id = :id ORDER BY id").param("id", id).query((rs, i) -> new Event(rs.getLong("id"), rs.getString("actor"),
                        rs.getString("text"), Sql.instant(rs, "created_at"))).list(),
                db.sql(SELECT + "WHERE t.parent_id = :id ORDER BY t.id").param("id", id).query(TicketService::ticket).list());
    }

    private Map<String, String> tech(long id) {
        return db.sql("SELECT tech_json FROM tickets WHERE id = :id AND tech_json IS NOT NULL").param("id", id).query(String.class).optional()
                .map(t -> json.read(t, new TypeReference<Map<String, String>>() {
                })).orElse(null);
    }

    private Instant closes(Ticket ticket) {
        long days = settings.getLong("tickets.waitDays");
        if (ticket.state != State.WAITING || ticket.waitingSince == null || days == 0) {
            return null;
        }
        Instant due = ticket.waitingSince.plus(Duration.ofDays(days));
        if (remindDays() == 0) {
            return due;
        }
        // Nach der Erinnerung bleibt immer noch mindestens ein Tag.
        Instant reminded = db.sql("SELECT coalesce(reminded_at, now()) AS at FROM tickets WHERE id = :id").param("id", ticket.id).query((rs, i) -> Sql.instant(rs, "at")).single();
        Instant earliest = reminded.plus(Duration.ofDays(1));
        return due.isAfter(earliest) ? due : earliest;
    }

    /** Nach so vielen Tagen erinnert das Spiel, 0 = gar nicht. */
    private long remindDays() {
        return Math.max(0, Math.min(settings.getLong("tickets.remindDays"), settings.getLong("tickets.waitDays") - 1));
    }

    public boolean active() {
        return settings.getBoolean("feature.tickets");
    }

    @Transactional
    public long create(long userId, Category category, String subject, String text) {
        return create(userId, category, subject, text, List.of(), null);
    }

    /** @param tech Angaben zum Gerät, {@code null} wenn der Spieler sie nicht mitschicken wollte */
    @Transactional
    public long create(long userId, Category category, String subject, String text, List<UUID> pictures, Map<String, String> tech) {
        if (!active()) {
            throw ApiException.forbidden("Tickets sind zurzeit abgeschaltet.");
        }
        // Die Kontosperre verhindert, dass gleichzeitige Anfragen die Grenze umgehen.
        room(userId);
        long id = db.sql("INSERT INTO tickets (user_id, subject, category, tech_json) VALUES (:user, :subject, :category, CAST(:tech AS jsonb)) "
                        + "RETURNING id")
                .param("user", userId).param("subject", subject.trim()).param("category", category.name())
                .param("tech", tech == null || tech.isEmpty() ? null : json.write(tech), Types.VARCHAR).query(Long.class).single();
        add(id, userId, Kind.PLAYER, text, pictures, tech);
        events.publishEvent(new TicketChanged(userId, id));
        return id;
    }

    /** Mehr offene Tickets darf der Spieler nicht haben. Sperrt sein Konto. */
    private void room(long userId) {
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        long most = settings.getLong("tickets.maxOpen");
        if (db.sql("SELECT count(*) FROM tickets WHERE user_id = :user AND state <> 'DONE'").param("user", userId)
                .query(Long.class).single() >= most) {
            throw ApiException.conflict("Du hast schon " + most + " offene Tickets. Ergänze lieber eines davon.");
        }
    }

    /** Eine Antwort des Spielers öffnet ein erledigtes Ticket wieder und beendet das Warten auf ihn. */
    @Transactional
    public void reply(long userId, long id, String text, List<UUID> pictures, Map<String, String> tech) {
        if (joined(userId, id).userId == userId) {
            lock(id);
            if (require(id).state == State.DONE) {
                room(userId);
            }
        }
        // Es geht um das Gerät, zu dem das Ticket gehört, nicht um das eines hinzugefügten Spielers.
        boolean measured = tech != null && !tech.isEmpty() && require(id).userId == userId;
        add(id, userId, Kind.PLAYER, text, pictures, measured ? tech : null);
        if (measured) {
            db.sql("UPDATE tickets SET tech_json = CAST(:tech AS jsonb) WHERE id = :id").param("tech", json.write(tech)).param("id", id).update();
        }
        answered(id, name(userId));
        spread(id, userId);
    }

    /** Der Spieler hat geschrieben, jetzt ist wieder das Team dran. */
    private void answered(long id, String actor) {
        Ticket ticket = require(id);
        if (ticket.state == State.DONE || ticket.state == State.WAITING) {
            move(ticket, ticket.state == State.WAITING && ticket.assigneeId != null ? State.IN_PROGRESS : State.OPEN, actor);
        } else {
            touch(id);
        }
    }

    /** Wer das Ticket eröffnet hat, schließt es selbst oder öffnet es wieder. */
    @Transactional
    public void finish(long userId, long id, boolean done) {
        owned(userId, id);
        lock(id);
        Ticket ticket = require(id);
        if ((ticket.state == State.DONE) != done) {
            if (!done) {
                room(userId);
                // Als Nachricht, damit das Team sieht, dass es wieder dran ist.
                add(id, userId, Kind.PLAYER, "Ich habe das Ticket wieder geöffnet.", List.of());
            }
            move(ticket, done ? State.DONE : State.OPEN, ticket.player);
            announce(id);
        }
    }

    /** Bewertung eines erledigten Tickets, eine neue ersetzt die alte. */
    @Transactional
    public void rate(long userId, long id, int stars, String text) {
        owned(userId, id);
        if (!settings.getBoolean("feature.ticketRating")) {
            throw ApiException.forbidden("Tickets lassen sich zurzeit nicht bewerten.");
        }
        lock(id);
        Ticket ticket = require(id);
        if (ticket.state != State.DONE) {
            throw ApiException.conflict("Bewerten kannst du ein Ticket, sobald es erledigt ist.");
        }
        db.sql("UPDATE tickets SET rating = :stars, rating_text = :text, rated_at = now() WHERE id = :id").param("stars", stars)
                .param("text", text == null || text.isBlank() ? null : text.trim(), Types.VARCHAR).param("id", id).update();
        event(id, ticket.player, "Bewertet mit " + stars + " von 5 Sternen");
        announce(id);
    }

    private String name(long userId) {
        return db.sql("SELECT name FROM users WHERE id = :id").param("id", userId).query(String.class).single();
    }

    private void touch(long id) {
        db.sql("UPDATE tickets SET updated_at = now() WHERE id = :id").param("id", id).update();
    }

    /** Setzt den Stand samt aller Zeiten, die daran hängen. */
    private void move(Ticket ticket, State state, String actor) {
        db.sql("""
                UPDATE tickets SET state = :state, waiting_since = CASE WHEN :state = 'WAITING' THEN now() END, reminded_at = NULL,
                    closed_at = CASE WHEN :state = 'DONE' THEN coalesce(closed_at, now()) END, updated_at = now() WHERE id = :id""")
                .param("state", state.name()).param("id", ticket.id).update();
        if (ticket.state != state) {
            event(ticket.id, actor, "Status: " + ticket.state.label + " → " + state.label);
        }
    }

    private void event(long id, String actor, String text) {
        db.sql("INSERT INTO ticket_events (ticket_id, actor, text) VALUES (:id, :actor, :text)").param("id", id).param("actor", actor).param("text", text).update();
    }

    private Ticket joined(long userId, long id) {
        return find(id).filter(t -> t.userId == userId || takesPart(id, userId))
                .orElseThrow(() -> ApiException.notFound("Dieses Ticket gibt es nicht."));
    }

    /** Der Spieler wurde zu dem Ticket hinzugefügt. */
    public boolean takesPart(long id, long userId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM ticket_players WHERE ticket_id = :id AND user_id = :user)").param("id", id)
                .param("user", userId).query(Boolean.class).single();
    }

    public List<Player> players(long id) {
        return db.sql("SELECT u.id, u.name FROM ticket_players p JOIN users u ON u.id = p.user_id WHERE p.ticket_id = :id ORDER BY p.added_at, u.id")
                .param("id", id).query((rs, i) -> new Player(rs.getLong("id"), rs.getString("name"))).list();
    }

    /** Wer das Ticket eröffnet hat, lässt einen weiteren Spieler mitlesen und antworten. */
    @Transactional
    public void invite(long userId, long id, String name) {
        owned(userId, id);
        invite(id, name);
    }

    /** Ohne Prüfung, wer es darf: für das Team. */
    @Transactional
    public Player invite(long id, String name) {
        lock(id);
        Ticket ticket = require(id);
        Player player = db.sql("SELECT id, name FROM users WHERE lower(name) = lower(:name) AND session_owner_id IS NULL").param("name", name.trim())
                .query((rs, i) -> new Player(rs.getLong("id"), rs.getString("name"))).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Spieler gibt es nicht."));
        List<Player> players = players(id);
        if (player.id == ticket.userId || players.contains(player)) {
            throw ApiException.conflict(player.name + " ist schon in diesem Ticket.");
        }
        if (players.size() >= MAX_PLAYERS) {
            throw ApiException.conflict("Mehr als " + MAX_PLAYERS + " weitere Spieler passen nicht in ein Ticket.");
        }
        db.sql("INSERT INTO ticket_players (ticket_id, user_id) VALUES (:id, :user)").param("id", id).param("user", player.id).update();
        announce(id);
        return player;
    }

    /** Entfernen kann, wer das Ticket eröffnet hat. Sich selbst nimmt jeder heraus. */
    @Transactional
    public void remove(long userId, long id, long playerId) {
        if (userId != playerId) {
            owned(userId, id);
        }
        remove(id, playerId);
    }

    /** Ohne Prüfung, wer es darf: für das Team. */
    @Transactional
    public void remove(long id, long playerId) {
        lock(id);
        if (db.sql("DELETE FROM ticket_players WHERE ticket_id = :id AND user_id = :user").param("id", id).param("user", playerId).update() == 0) {
            throw ApiException.notFound("Dieser Spieler ist nicht mehr in dem Ticket.");
        }
        events.publishEvent(new TicketChanged(playerId, id));
        announce(id);
    }

    private void owned(long userId, long id) {
        if (joined(userId, id).userId != userId) {
            throw ApiException.forbidden("Das kann nur, wer das Ticket eröffnet hat.");
        }
    }

    /**
     * Für alle anderen im Ticket gibt es etwas Neues.
     *
     * @param authorId Spieler, der geschrieben hat, {@code null} beim Team
     */
    private void spread(long id, Long authorId) {
        db.sql("UPDATE tickets SET player_unread = true WHERE id = :id AND user_id IS DISTINCT FROM :author").param("id", id)
                .param("author", authorId, Types.BIGINT).update();
        db.sql("UPDATE ticket_players SET unread = true WHERE ticket_id = :id AND user_id IS DISTINCT FROM :author").param("id", id)
                .param("author", authorId, Types.BIGINT).update();
        announce(id);
    }

    private void announce(long id) {
        db.sql("SELECT user_id FROM tickets WHERE id = :id UNION SELECT user_id FROM ticket_players WHERE ticket_id = :id").param("id", id)
                .query(Long.class).list().forEach(user -> events.publishEvent(new TicketChanged(user, id)));
    }

    public Optional<Ticket> find(long id) {
        return db.sql(SELECT + "WHERE t.id = :id").param("id", id).query(TicketService::ticket).optional();
    }

    public List<Message> messages(long id) {
        Map<Long, List<TicketImages.Image>> pictures = images.of(id);
        return db.sql("SELECT * FROM ticket_messages WHERE ticket_id = :id ORDER BY id").param("id", id)
                .query((rs, i) -> new Message(rs.getLong("id"), Kind.valueOf(rs.getString("kind")), Sql.nullableLong(rs, "author_id"),
                        rs.getString("author"), rs.getString("text"), pictures.getOrDefault(rs.getLong("id"), List.of()), Sql.instant(rs, "created_at"))).list();
    }

    /** Zahl der Tickets je Stand. */
    public Map<State, Long> counts() {
        Map<State, Long> counts = new EnumMap<>(State.class);
        db.sql("SELECT state, count(*) FROM tickets GROUP BY state").query((RowCallbackHandler) rs -> counts.put(State.valueOf(rs.getString(1)), rs.getLong(2)));
        return counts;
    }

    /** Alle Tickets eines Spielers für das Team, auch erledigte und die, zu denen er dazugeholt wurde. */
    public List<Ticket> forTeam(long userId) {
        return db.sql(SELECT + """
                        WHERE t.user_id = :user OR EXISTS (SELECT 1 FROM ticket_players p WHERE p.ticket_id = t.id AND p.user_id = :user)
                        ORDER BY t.updated_at DESC, t.id DESC LIMIT 200""").param("user", userId).query(TicketService::ticket).list();
    }

    /** Zahlen über der Liste: ohne Zuständigen, wartet auf das Team, dringend, eigene offene. */
    public record Load(long free, long needsAnswer, long urgent, long mine) {
    }

    public Load load(long adminId) {
        return db.sql("SELECT count(*) FILTER (WHERE x.assignee_id IS NULL), count(*) FILTER (WHERE x.needs_answer), count(*) FILTER (WHERE x.priority = 'URGENT'), "
                        + "count(*) FILTER (WHERE x.assignee_id = :me) FROM (" + SELECT + "WHERE t.state <> 'DONE') x").param("me", adminId)
                .query((rs, i) -> new Load(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4))).single();
    }

    /**
     * Was das Team sehen will.
     *
     * @param state       {@code null} = alle nicht erledigten
     * @param assigneeId  {@code null} = alle, 0 = ohne Zuständigen
     * @param needsAnswer nur Tickets, in denen das Team dran ist
     */
    public record Filter(String query, State state, Category category, Priority priority, String label, Long assigneeId, boolean needsAnswer) {
    }

    public enum Order {
        /** Zuletzt geänderte zuerst. */
        NEWEST("x.updated_at DESC, x.id DESC"),
        /** Am längsten unveränderte zuerst. */
        OLDEST("x.updated_at, x.id"),
        /** Dringende zuerst, darin die ältesten. */
        PRIORITY("array_position(ARRAY['URGENT', 'HIGH', 'NORMAL', 'LOW'], x.priority), x.created_at, x.id");

        private final String sql;

        Order(String sql) {
            this.sql = sql;
        }
    }

    /** Liste für das Team. Gesucht wird in Nummer, Betreff, Spieler und den Nachrichten. */
    public List<Ticket> search(Filter filter, Order order, int page) {
        String query = filter.query.trim().toLowerCase();
        return db.sql("SELECT * FROM (" + SELECT + """
                        WHERE (CAST(:state AS text) IS NULL AND t.state <> 'DONE' OR t.state = :state)
                            AND (CAST(:category AS text) IS NULL OR t.category = :category)
                            AND (CAST(:priority AS text) IS NULL OR t.priority = :priority)
                            AND (CAST(:label AS text) IS NULL OR t.labels @> ARRAY[CAST(:label AS text)])
                            AND (CAST(:assignee AS bigint) IS NULL OR coalesce(t.assignee_id, 0) = :assignee)
                            AND (strpos(lower(concat_ws(' ', t.id, t.subject, u.name)), :query) > 0 OR length(:query) > 2
                                AND EXISTS (SELECT 1 FROM ticket_messages s WHERE s.ticket_id = t.id AND strpos(lower(s.text), :query) > 0))
                        ) x WHERE NOT :needs OR x.needs_answer ORDER BY """ + " " + order.sql + " LIMIT :limit OFFSET :offset")
                .param("category", filter.category == null ? null : filter.category.name(), Types.VARCHAR)
                .param("state", filter.state == null ? null : filter.state.name(), Types.VARCHAR)
                .param("priority", filter.priority == null ? null : filter.priority.name(), Types.VARCHAR)
                .param("label", filter.label == null || filter.label.isBlank() ? null : filter.label, Types.VARCHAR)
                .param("assignee", filter.assigneeId, Types.BIGINT).param("query", query).param("needs", filter.needsAnswer)
                .param("limit", PAGE).param("offset", page * PAGE).query(TicketService::ticket).list();
    }

    /** Alle Etiketten, die an Tickets hängen. */
    public List<String> usedLabels() {
        return db.sql("SELECT DISTINCT l FROM tickets, unnest(labels) l ORDER BY l").query(String.class).list();
    }

    /**
     * Antwort an den Spieler oder interne Notiz.
     *
     * @param then Stand danach, {@code null} = unverändert
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void answer(long adminId, long id, String text, List<UUID> pictures, boolean note, State then) {
        require(id);
        add(id, adminId, note ? Kind.NOTE : Kind.STAFF, text, pictures);
        after(id, name(adminId), note, then);
    }

    private void after(long id, String actor, boolean note, State then) {
        Ticket ticket = require(id);
        // Eine weitere Frage an den Spieler beginnt die Wartezeit von vorn.
        if (then != null || !note && ticket.state == State.WAITING) {
            move(ticket, then == null ? State.WAITING : then, actor);
        } else {
            touch(id);
        }
        if (!note) {
            spread(id, null);
        } else if (then != null) {
            announce(id);
        }
    }

    /** Dieselbe Antwort in allen offenen Tickets, die an diesem Sammelticket hängen. Bilder bleiben im Sammelticket. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Long> answerRelated(long adminId, List<Long> related, String text, State then) {
        related.forEach(r -> answer(adminId, r, text, List.of(), false, then));
        return related;
    }

    /** Die offenen Tickets an einem Sammelticket, alle samt dem Sammelticket gesperrt. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Long> related(long id) {
        List<Long> related = db.sql("SELECT id FROM tickets WHERE parent_id = :id AND state <> 'DONE' ORDER BY id").param("id", id).query(Long.class).list();
        lock(Stream.concat(Stream.of(id), related.stream()).toList());
        return related;
    }

    /** Immer in derselben Reihenfolge, damit sich zwei Aufrufe nicht gegenseitig sperren. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(Collection<Long> ids) {
        db.sql("SELECT id FROM tickets WHERE id IN (:ids) ORDER BY id FOR UPDATE").param("ids", ids).query(Long.class).list();
    }

    /** Vor jeder Sperre eines Tickets, wenn sich ein Sammelticket ändert: Zwei Tickets könnten sich sonst gleichzeitig gegenseitig dazu machen. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void collecting() {
        db.sql("SELECT pg_advisory_xact_lock(7805)").query((rs, i) -> 0).single();
    }

    /** Zuständig sein können nur Teammitglieder. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(long id, Change change, String actor) {
        if (change.parentId != null) {
            collecting();
        }
        lock(id);
        Ticket ticket = require(id);
        if (change.assigneeId != null && !Objects.equals(change.assigneeId == 0 ? null : change.assigneeId, ticket.assigneeId)) {
            String name = change.assigneeId == 0 ? null : db.sql("SELECT name FROM users WHERE id = :id AND role <> 'PLAYER'").param("id", change.assigneeId)
                    .query(String.class).optional().orElseThrow(() -> ApiException.badRequest("Zuweisen geht nur an Teammitglieder."));
            db.sql("UPDATE tickets SET assignee_id = :assignee WHERE id = :id").param("assignee", change.assigneeId == 0 ? null : change.assigneeId, Types.BIGINT)
                    .param("id", id).update();
            event(id, actor, name == null ? "Zuständig: niemand" : "Zuständig: " + name);
        }
        if (change.priority != null && change.priority != ticket.priority) {
            db.sql("UPDATE tickets SET priority = :priority WHERE id = :id").param("priority", change.priority.name()).param("id", id).update();
            event(id, actor, "Dringlichkeit: " + ticket.priority.label + " → " + change.priority.label);
        }
        if (change.addLabel != null || change.removeLabel != null) {
            label(ticket, Stream.concat(ticket.labels.stream().filter(l -> !l.equals(change.removeLabel)), Stream.ofNullable(change.addLabel)).toList(), actor);
        }
        if (change.parentId != null && !Objects.equals(change.parentId == 0 ? null : change.parentId, ticket.parentId)) {
            collect(ticket, change.parentId, actor);
        }
        if (change.state != null && change.state != ticket.state) {
            move(ticket, change.state, actor);
        } else {
            touch(id);
        }
        announce(id);
    }

    private void label(Ticket ticket, List<String> wanted, String actor) {
        List<String> labels = wanted.stream().map(l -> l.replaceAll("\\s+", " ").trim()).filter(l -> !l.isEmpty()).distinct().sorted().toList();
        if (labels.size() > MAX_LABELS || labels.stream().anyMatch(l -> l.length() > MAX_LABEL)) {
            throw ApiException.badRequest("Höchstens " + MAX_LABELS + " Etiketten mit je " + MAX_LABEL + " Zeichen passen an ein Ticket.");
        }
        if (!labels.equals(ticket.labels)) {
            db.sql("UPDATE tickets SET labels = string_to_array(:labels, E'\\n') WHERE id = :id").param("labels", String.join("\n", labels)).param("id", ticket.id).update();
            event(ticket.id, actor, labels.isEmpty() ? "Etiketten entfernt" : "Etiketten: " + String.join(", ", labels));
        }
    }

    private void collect(Ticket ticket, long parentId, String actor) {
        if (parentId != 0) {
            Ticket parent = find(parentId).orElseThrow(() -> ApiException.badRequest("Ein Ticket mit der Nummer " + parentId + " gibt es nicht."));
            if (parentId == ticket.id) {
                throw ApiException.badRequest("Ein Ticket kann nicht zu sich selbst gehören.");
            }
            if (parent.parentId != null) {
                throw ApiException.conflict("Ticket Nr. " + parentId + " gehört selbst schon zu Nr. " + parent.parentId + ".");
            }
            if (db.sql("SELECT EXISTS (SELECT 1 FROM tickets WHERE parent_id = :id)").param("id", ticket.id).query(Boolean.class).single()) {
                throw ApiException.conflict("An diesem Ticket hängen schon andere, es ist selbst ein Sammelticket.");
            }
        }
        db.sql("UPDATE tickets SET parent_id = :parent WHERE id = :id").param("parent", parentId == 0 ? null : parentId, Types.BIGINT).param("id", ticket.id).update();
        event(ticket.id, actor, parentId == 0 ? "Gehört zu keinem Sammelticket mehr" : "Gehört zum Sammelticket Nr. " + parentId);
    }

    /**
     * Tickets, die lange genug auf den Spieler warten.
     *
     * @param close zum Schließen, sonst zum Erinnern
     * @param only  nur dieses, {@code null} = alle
     */
    List<Long> waitingFor(boolean close, Long only) {
        long wait = settings.getLong("tickets.waitDays");
        long remind = remindDays();
        if (wait == 0 || !close && remind == 0) {
            return List.of();
        }
        return db.sql("SELECT id FROM tickets WHERE state = 'WAITING' AND waiting_since < now() - make_interval(days => :days) AND CASE WHEN :close "
                        + "THEN NOT :reminding OR reminded_at < now() - interval '1 day' ELSE reminded_at IS NULL END AND (CAST(:only AS bigint) IS NULL OR id = :only) ORDER BY id LIMIT 200")
                .param("days", (int) (close ? wait : remind)).param("close", close).param("reminding", remind > 0).param("only", only, Types.BIGINT).query(Long.class).list();
    }

    /**
     * Hinweis des Spiels an den Spieler, solange das Ticket noch auf ihn wartet.
     *
     * @param close danach ist es erledigt, sonst gilt er als erinnert
     */
    @Transactional
    void notice(long id, boolean close) {
        lock(id);
        Ticket ticket = find(id).orElse(null);
        // Vielleicht hat er inzwischen geantwortet.
        if (ticket == null || waitingFor(close, id).isEmpty()) {
            return;
        }
        if (!close) {
            db.sql("UPDATE tickets SET reminded_at = now(), updated_at = now() WHERE id = :id").param("id", id).update();
            event(id, "Automatisch", "Spieler erinnert");
        }
        long days = close ? 0 : Math.max(1, Math.round(Duration.between(Instant.now(), closes(ticket)).toMinutes() / 1440.0));
        db.sql("INSERT INTO ticket_messages (ticket_id, author, kind, text) VALUES (:id, 'Hinweis', 'SYSTEM', :text)").param("id", id).param("text", close
                ? "Das Ticket ist geschlossen, weil wir nichts mehr von dir gehört haben. Ist noch etwas offen? Antworte einfach, dann geht es wieder auf."
                : "Wir warten noch auf deine Antwort. Kommt keine, schließt sich das Ticket in " + (days == 1 ? "einem Tag" : days + " Tagen") + " von selbst.").update();
        if (close) {
            move(ticket, State.DONE, "Automatisch");
        }
        spread(id, null);
    }

    /** Tickets, in denen ein Spieler zu lange auf das Team wartet und an die noch niemand erinnert hat. */
    public List<Ticket> overdue(long hours) {
        return db.sql(SELECT + "WHERE " + NEEDS_ANSWER + " AND EXISTS (SELECT 1 FROM (SELECT max(p.created_at) AS at FROM ticket_messages p WHERE p.ticket_id = t.id AND p.kind = 'PLAYER') l "
                        + "WHERE l.at < now() - make_interval(hours => :hours) AND (t.nudged_at IS NULL OR t.nudged_at < l.at)) ORDER BY t.id")
                .param("hours", (int) hours).query(TicketService::ticket).list();
    }

    /** Das Team weiß Bescheid. Erst die nächste Nachricht des Spielers zählt wieder. */
    @Transactional
    public void nudged(List<Long> ids) {
        lock(ids);
        db.sql("UPDATE tickets SET nudged_at = now() WHERE id IN (:ids)").param("ids", ids).update();
    }

    /**
     * Nachricht aus dem Discord-Kanal des Tickets. Eine des Spielers öffnet ein erledigtes Ticket wieder.
     *
     * @param pictures mitgeschickte Bilder
     * @param authorId Spielkonto dazu, {@code null} für Teammitglieder ohne verknüpftes Konto
     * @param message  Kennung der Nachricht auf Discord, {@code null} wenn sie dort noch nicht steht. Jede zählt nur einmal
     * @return {@code false}, wenn sie schon da war
     */
    @Transactional
    public boolean fromDiscord(long id, Long authorId, String author, Kind kind, String text, List<Images.Encoded> pictures, Long message) {
        lock(id);
        require(id);
        Optional<Long> added = db.sql("INSERT INTO ticket_messages (ticket_id, author_id, author, kind, text, discord_message) VALUES (:ticket, :authorId, "
                        + ":author, :kind, :text, :message) ON CONFLICT DO NOTHING RETURNING id").param("ticket", id)
                .param("authorId", authorId, Types.BIGINT).param("author", author).param("kind", kind.name()).param("text", text.trim())
                .param("message", message, Types.BIGINT).query(Long.class).optional();
        if (added.isEmpty()) {
            return false;
        }
        images.add(added.get(), authorId, pictures);
        if (kind == Kind.PLAYER) {
            answered(id, author);
            spread(id, authorId);
        } else {
            after(id, author, false, null);
        }
        return true;
    }

    /** Solange gilt ein Ticket als nicht übernommen: offen, ohne Zuständigen und ohne Antwort des Teams. */
    private static final String UNCLAIMED = "t.state = 'OPEN' AND t.assignee_id IS NULL AND NOT t.ai_off "
            + "AND NOT EXISTS (SELECT 1 FROM ticket_messages s WHERE s.ticket_id = t.id AND s.kind = 'STAFF') ";

    /** Ob die KI auf die nächste Nachricht antwortet. */
    public boolean answeredByAi(long id) {
        return db.sql("SELECT t.user_id FROM tickets t WHERE t.id = :id AND " + UNCLAIMED
                        + "AND (SELECT count(*) FROM ticket_messages a WHERE a.ticket_id = t.id AND a.kind = 'AI') < :most")
                .param("id", id).param("most", helper.most()).query(Long.class).optional().filter(user -> helper.available(PLAYER + user)).isPresent();
    }

    /** Hier wartet ein Spieler auf eine Antwort der KI. Schreibt er mehrere Nachrichten hintereinander, liest sie alle zusammen. */
    List<Long> waitingForAi(int limit) {
        return db.sql("SELECT t.id FROM tickets t JOIN LATERAL (SELECT m.id, m.created_at FROM ticket_messages m WHERE m.ticket_id = t.id AND m.kind = 'PLAYER' "
                        + "ORDER BY m.id DESC LIMIT 1) m ON m.id > t.ai_seen WHERE " + UNCLAIMED + "AND m.created_at BETWEEN now() - interval '1 day' AND now() - interval '3 seconds' "
                        + "ORDER BY m.id LIMIT :limit").param("limit", limit).query(Long.class).list();
    }

    /**
     * Trägt ein, was die KI geantwortet hat. Kam ihr jemand vom Team zuvor, verfällt es.
     *
     * @param seen  letzte Nachricht, die sie kannte. Gibt es inzwischen eine neuere des Spielers, liest sie die erst noch
     * @param reply {@code null}, wenn sie nichts zu sagen hat
     */
    @Transactional
    void fromAi(long id, long seen, TicketHelper.Reply reply) {
        lock(id);
        boolean current = db.sql("SELECT EXISTS (SELECT 1 FROM tickets t WHERE t.id = :id AND " + UNCLAIMED
                        + "AND NOT EXISTS (SELECT 1 FROM ticket_messages m WHERE m.ticket_id = t.id AND m.id > :seen AND m.kind = 'PLAYER'))")
                .param("id", id).param("seen", seen).query(Boolean.class).single();
        if (!current) {
            return;
        }
        db.sql("UPDATE tickets SET ai_seen = :seen WHERE id = :id").param("seen", seen).param("id", id).update();
        if (reply == null) {
            return;
        }
        db.sql("INSERT INTO ticket_messages (ticket_id, author, kind, text) VALUES (:id, 'KI', 'AI', :text)").param("id", id).param("text", reply.text()).update();
        db.sql("UPDATE tickets SET ai_off = ai_off OR :team, updated_at = now() WHERE id = :id").param("team", reply.team()).param("id", id).update();
        if (reply.solved()) {
            move(require(id), State.DONE, "KI-Hilfe");
        }
        spread(id, null);
    }

    /** Nachrichten eines Tickets entstehen nacheinander. Sonst könnte eine mit kleinerer Nummer später erscheinen und der Abgleich sie übersehen. */
    private void lock(long id) {
        db.sql("SELECT id FROM tickets WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
    }

    private Ticket require(long id) {
        return find(id).orElseThrow(() -> ApiException.notFound("Dieses Ticket gibt es nicht mehr."));
    }

    private void add(long ticketId, long authorId, Kind kind, String text, List<UUID> pictures) {
        add(ticketId, authorId, kind, text, pictures, null);
    }

    private void add(long ticketId, long authorId, Kind kind, String text, List<UUID> pictures, Map<String, String> tech) {
        if (text.isBlank() && pictures.isEmpty()) {
            throw ApiException.badRequest("Schreib etwas oder häng ein Bild an.");
        }
        lock(ticketId);
        long id = db.sql("INSERT INTO ticket_messages (ticket_id, author_id, author, kind, text, tech_json) "
                        + "VALUES (:ticket, :author, (SELECT name FROM users WHERE id = :author), :kind, :text, CAST(:tech AS jsonb)) RETURNING id")
                .param("tech", tech == null || tech.isEmpty() ? null : json.write(tech), Types.VARCHAR)
                .param("ticket", ticketId).param("author", authorId).param("kind", kind.name())
                .param("text", text.trim()).query(Long.class).single();
        if (!pictures.isEmpty()) {
            images.attach(id, authorId, pictures);
        }
    }

    private static Ticket ticket(ResultSet rs, int row) throws SQLException {
        int rating = rs.getInt("rating");
        boolean rated = !rs.wasNull();
        return new Ticket(rs.getLong("id"), rs.getLong("user_id"), rs.getString("player"), rs.getString("subject"),
                Category.valueOf(rs.getString("category")), State.valueOf(rs.getString("state")), Priority.valueOf(rs.getString("priority")),
                List.of((String[]) rs.getArray("labels").getArray()), Sql.nullableLong(rs, "assignee_id"), rs.getString("assignee"), Sql.nullableLong(rs, "parent_id"),
                rs.getBoolean("needs_answer"), rs.getBoolean("unread"), rated ? rating : null, rs.getString("rating_text"), Sql.instant(rs, "waiting_since"),
                Sql.instant(rs, "closed_at"), Sql.instant(rs, "created_at"), Sql.instant(rs, "updated_at"));
    }
}
