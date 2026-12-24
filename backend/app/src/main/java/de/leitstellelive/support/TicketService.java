package de.leitstellelive.support;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.TicketChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Anfragen der Spieler an das Team mit Antworten und internen Notizen. */
@Service
public class TicketService {

    public enum Category { QUESTION, BUG, ACCOUNT, PLAYER, IDEA }

    public enum State { OPEN, IN_PROGRESS, DONE }

    public enum Kind { PLAYER, STAFF, NOTE }

    /** @param unread ungelesene Antwort für den Spieler */
    public record Ticket(long id, long userId, String player, String subject, Category category, State state,
                         Long assigneeId, String assignee, boolean unread, Instant createdAt, Instant updatedAt) {
    }

    public record Message(long id, Kind kind, String author, String text, Instant createdAt) {
    }

    public record Thread(Ticket ticket, List<Message> messages) {
    }

    private static final int MAX_OPEN = 5;
    private static final int PAGE = 50;
    private static final String SELECT = """
            SELECT t.*, u.name AS player, a.name AS assignee
            FROM tickets t JOIN users u ON u.id = t.user_id LEFT JOIN users a ON a.id = t.assignee_id
            """;

    private final JdbcClient db;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;

    TicketService(JdbcClient db, GameSettings settings, ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.events = events;
    }

    public List<Ticket> ofUser(long userId) {
        return db.sql(SELECT + "WHERE t.user_id = :user ORDER BY t.updated_at DESC, t.id DESC LIMIT 50")
                .param("user", userId).query(TicketService::ticket).list();
    }

    public long unread(long userId) {
        return db.sql("SELECT count(*) FROM tickets WHERE user_id = :user AND player_unread").param("user", userId)
                .query(Long.class).single();
    }

    /** Sicht des Spielers ohne interne Notizen. Damit gilt die Antwort als gelesen. */
    @Transactional
    public Thread open(long userId, long id) {
        Ticket ticket = own(userId, id);
        if (db.sql("UPDATE tickets SET player_unread = false WHERE id = :id AND player_unread").param("id", id)
                .update() > 0) {
            events.publishEvent(new TicketChanged(userId, id));
        }
        // Namen des Teams gehen den Spieler nichts an.
        return new Thread(new Ticket(ticket.id, ticket.userId, ticket.player, ticket.subject, ticket.category,
                ticket.state, null, null, false, ticket.createdAt, ticket.updatedAt),
                messages(id).stream().filter(m -> m.kind != Kind.NOTE)
                        .map(m -> m.kind == Kind.STAFF ? new Message(m.id, m.kind, "Team", m.text, m.createdAt) : m)
                        .toList());
    }

    @Transactional
    public long create(long userId, Category category, String subject, String text) {
        if (!settings.getBoolean("feature.tickets")) {
            throw ApiException.forbidden("Tickets sind zurzeit abgeschaltet.");
        }
        // Die Kontosperre verhindert, dass gleichzeitige Anfragen die Grenze umgehen.
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        if (db.sql("SELECT count(*) FROM tickets WHERE user_id = :user AND state <> 'DONE'").param("user", userId)
                .query(Long.class).single() >= MAX_OPEN) {
            throw ApiException.conflict("Du hast schon " + MAX_OPEN + " offene Tickets. Ergänze lieber eines davon.");
        }
        long id = db.sql("INSERT INTO tickets (user_id, subject, category) VALUES (:user, :subject, :category) "
                        + "RETURNING id")
                .param("user", userId).param("subject", subject.trim()).param("category", category.name())
                .query(Long.class).single();
        add(id, userId, Kind.PLAYER, text);
        events.publishEvent(new TicketChanged(userId, id));
        return id;
    }

    /** Eine Antwort des Spielers öffnet ein erledigtes Ticket wieder. */
    @Transactional
    public void reply(long userId, long id, String text) {
        own(userId, id);
        add(id, userId, Kind.PLAYER, text);
        db.sql("UPDATE tickets SET state = CASE state WHEN 'DONE' THEN 'OPEN' ELSE state END, updated_at = now() "
                + "WHERE id = :id").param("id", id).update();
        events.publishEvent(new TicketChanged(userId, id));
    }

    private Ticket own(long userId, long id) {
        return find(id).filter(t -> t.userId == userId)
                .orElseThrow(() -> ApiException.notFound("Dieses Ticket gibt es nicht."));
    }

    public Optional<Ticket> find(long id) {
        return db.sql(SELECT + "WHERE t.id = :id").param("id", id).query(TicketService::ticket).optional();
    }

    public List<Message> messages(long id) {
        return db.sql("SELECT * FROM ticket_messages WHERE ticket_id = :id ORDER BY id").param("id", id)
                .query((rs, i) -> new Message(rs.getLong("id"), Kind.valueOf(rs.getString("kind")),
                        rs.getString("author"), rs.getString("text"), Sql.instant(rs, "created_at"))).list();
    }

    /** Liste für das Team, zuletzt geänderte zuerst. {@code state} {@code null} = alle nicht erledigten. */
    public List<Ticket> search(String query, State state, Long assigneeId, int page) {
        return db.sql(SELECT + """
                        WHERE (CAST(:state AS text) IS NULL AND t.state <> 'DONE' OR t.state = :state)
                            AND (CAST(:assignee AS bigint) IS NULL OR t.assignee_id = :assignee)
                            AND strpos(lower(concat_ws(' ', t.id, t.subject, u.name)), :query) > 0
                        ORDER BY t.updated_at DESC, t.id DESC LIMIT :limit OFFSET :offset""")
                .param("state", state == null ? null : state.name(), Types.VARCHAR)
                .param("assignee", assigneeId, Types.BIGINT).param("query", query.trim().toLowerCase())
                .param("limit", PAGE).param("offset", page * PAGE).query(TicketService::ticket).list();
    }

    /** Antwort an den Spieler oder interne Notiz. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void answer(long adminId, long id, String text, boolean note) {
        Ticket ticket = require(id);
        add(id, adminId, note ? Kind.NOTE : Kind.STAFF, text);
        db.sql("UPDATE tickets SET updated_at = now(), player_unread = player_unread OR :answer WHERE id = :id")
                .param("answer", !note).param("id", id).update();
        if (!note) {
            events.publishEvent(new TicketChanged(ticket.userId, id));
        }
    }

    /**
     * Zuständig sein können nur Teammitglieder.
     *
     * @param state      {@code null} = unverändert
     * @param assigneeId {@code null} = unverändert, 0 = niemand
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void update(long id, State state, Long assigneeId) {
        Ticket ticket = require(id);
        if (assigneeId != null && assigneeId != 0 && !db.sql("SELECT role <> 'PLAYER' FROM users WHERE id = :id").param("id", assigneeId)
                .query(Boolean.class).optional().orElse(false)) {
            throw ApiException.badRequest("Zuweisen geht nur an Teammitglieder.");
        }
        db.sql("UPDATE tickets SET state = coalesce(:state, state), assignee_id = CASE WHEN CAST(:assignee AS bigint) "
                        + "IS NULL THEN assignee_id ELSE nullif(:assignee, 0) END, updated_at = now() WHERE id = :id")
                .param("state", state == null ? null : state.name(), Types.VARCHAR).param("assignee", assigneeId, Types.BIGINT).param("id", id).update();
        events.publishEvent(new TicketChanged(ticket.userId, id));
    }

    /**
     * Nachricht aus dem Discord-Kanal des Tickets. Eine des Spielers öffnet ein erledigtes Ticket wieder.
     *
     * @param authorId Spielkonto dazu, {@code null} für Teammitglieder ohne verknüpftes Konto
     * @param message  Kennung der Nachricht auf Discord, {@code null} wenn sie dort noch nicht steht. Jede zählt nur einmal
     * @return {@code false}, wenn sie schon da war
     */
    @Transactional
    public boolean fromDiscord(long id, Long authorId, String author, Kind kind, String text, Long message) {
        lock(id);
        Ticket ticket = require(id);
        if (db.sql("INSERT INTO ticket_messages (ticket_id, author_id, author, kind, text, discord_message) VALUES (:ticket, :authorId, "
                        + ":author, :kind, :text, :message) ON CONFLICT DO NOTHING").param("ticket", id)
                .param("authorId", authorId, Types.BIGINT).param("author", author).param("kind", kind.name()).param("text", text.trim())
                .param("message", message, Types.BIGINT).update() == 0) {
            return false;
        }
        boolean player = kind == Kind.PLAYER;
        db.sql("UPDATE tickets SET state = CASE WHEN :player AND state = 'DONE' THEN 'OPEN' ELSE state END, updated_at = now(), "
                + "player_unread = player_unread OR NOT :player WHERE id = :id").param("player", player).param("id", id).update();
        events.publishEvent(new TicketChanged(ticket.userId, id));
        return true;
    }

    /** Nachrichten eines Tickets entstehen nacheinander. Sonst könnte eine mit kleinerer Nummer später erscheinen und der Abgleich sie übersehen. */
    private void lock(long id) {
        db.sql("SELECT id FROM tickets WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
    }

    private Ticket require(long id) {
        return find(id).orElseThrow(() -> ApiException.notFound("Dieses Ticket gibt es nicht mehr."));
    }

    private void add(long ticketId, long authorId, Kind kind, String text) {
        lock(ticketId);
        db.sql("INSERT INTO ticket_messages (ticket_id, author_id, author, kind, text) "
                        + "VALUES (:ticket, :author, (SELECT name FROM users WHERE id = :author), :kind, :text)")
                .param("ticket", ticketId).param("author", authorId).param("kind", kind.name())
                .param("text", text.trim()).update();
    }

    private static Ticket ticket(ResultSet rs, int row) throws SQLException {
        return new Ticket(rs.getLong("id"), rs.getLong("user_id"), rs.getString("player"), rs.getString("subject"),
                Category.valueOf(rs.getString("category")), State.valueOf(rs.getString("state")),
                Sql.nullableLong(rs, "assignee_id"), rs.getString("assignee"), rs.getBoolean("player_unread"),
                Sql.instant(rs, "created_at"), Sql.instant(rs, "updated_at"));
    }
}
