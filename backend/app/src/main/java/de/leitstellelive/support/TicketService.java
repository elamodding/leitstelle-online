package de.leitstellelive.support;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.TicketChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    public enum State { OPEN, IN_PROGRESS, DONE }

    public enum Kind { PLAYER, STAFF, NOTE, AI }

    /** @param unread ungelesene Antwort für den Spieler */
    public record Ticket(long id, long userId, String player, String subject, Category category, State state,
                         Long assigneeId, String assignee, boolean unread, Instant createdAt, Instant updatedAt) {
    }

    /** @param authorId fehlt bei Antworten des Teams, wenn ein Spieler liest */
    public record Message(long id, Kind kind, Long authorId, String author, String text, Instant createdAt) {
    }

    public record Player(long id, String name) {
    }

    /**
     * @param players weitere Spieler, die mitlesen und antworten
     * @param ai      ob die KI hier auf Nachrichten der Spieler antwortet
     */
    public record Thread(Ticket ticket, List<Message> messages, List<Player> players, boolean ai) {
    }

    private static final int MAX_OPEN = 5;
    private static final int MAX_PLAYERS = 10;
    private static final int PAGE = 50;
    private static final String SELECT = """
            SELECT t.*, u.name AS player, a.name AS assignee
            FROM tickets t JOIN users u ON u.id = t.user_id LEFT JOIN users a ON a.id = t.assignee_id
            """;
    /** Kennung eines Spielers bei den Grenzen der KI. */
    static final String PLAYER = "spiel-";

    private final JdbcClient db;
    private final GameSettings settings;
    private final TicketHelper helper;
    private final ApplicationEventPublisher events;

    TicketService(JdbcClient db, GameSettings settings, TicketHelper helper, ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.helper = helper;
        this.events = events;
    }

    public List<Ticket> ofUser(long userId) {
        return db.sql("""
                SELECT t.id, t.user_id, t.subject, t.category, t.state, t.assignee_id, t.created_at, t.updated_at, u.name AS player,
                    NULL AS assignee, CASE WHEN t.user_id = :user THEN t.player_unread ELSE p.unread END AS player_unread
                FROM tickets t JOIN users u ON u.id = t.user_id LEFT JOIN ticket_players p ON p.ticket_id = t.id AND p.user_id = :user
                WHERE t.user_id = :user OR p.user_id IS NOT NULL ORDER BY t.updated_at DESC, t.id DESC LIMIT 50""")
                .param("user", userId).query(TicketService::ticket).list();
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
        return new Thread(new Ticket(ticket.id, ticket.userId, ticket.player, ticket.subject, ticket.category,
                ticket.state, null, null, false, ticket.createdAt, ticket.updatedAt),
                messages(id).stream().filter(m -> m.kind != Kind.NOTE)
                        .map(m -> m.kind == Kind.STAFF ? new Message(m.id, m.kind, null, "Team", m.text, m.createdAt) : m)
                        .toList(), players(id), answeredByAi(id));
    }

    public boolean active() {
        return settings.getBoolean("feature.tickets");
    }

    @Transactional
    public long create(long userId, Category category, String subject, String text) {
        if (!active()) {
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
        joined(userId, id);
        add(id, userId, Kind.PLAYER, text);
        db.sql("UPDATE tickets SET state = CASE state WHEN 'DONE' THEN 'OPEN' ELSE state END, updated_at = now() "
                + "WHERE id = :id").param("id", id).update();
        spread(id, userId);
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
        return db.sql("SELECT * FROM ticket_messages WHERE ticket_id = :id ORDER BY id").param("id", id)
                .query((rs, i) -> new Message(rs.getLong("id"), Kind.valueOf(rs.getString("kind")), Sql.nullableLong(rs, "author_id"),
                        rs.getString("author"), rs.getString("text"), Sql.instant(rs, "created_at"))).list();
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

    /**
     * Liste für das Team.
     *
     * @param state      {@code null} = alle nicht erledigten
     * @param category   {@code null} = alle
     * @param assigneeId {@code null} = alle
     * @param oldest     am längsten unveränderte zuerst statt zuletzt geänderte
     */
    public List<Ticket> search(String query, State state, Category category, Long assigneeId, boolean oldest, int page) {
        return db.sql(SELECT + """
                        WHERE (CAST(:state AS text) IS NULL AND t.state <> 'DONE' OR t.state = :state)
                            AND (CAST(:category AS text) IS NULL OR t.category = :category)
                            AND (CAST(:assignee AS bigint) IS NULL OR t.assignee_id = :assignee)
                            AND strpos(lower(concat_ws(' ', t.id, t.subject, u.name)), :query) > 0
                        """ + (oldest ? "ORDER BY t.updated_at, t.id" : "ORDER BY t.updated_at DESC, t.id DESC") + " LIMIT :limit OFFSET :offset")
                .param("category", category == null ? null : category.name(), Types.VARCHAR)
                .param("state", state == null ? null : state.name(), Types.VARCHAR)
                .param("assignee", assigneeId, Types.BIGINT).param("query", query.trim().toLowerCase())
                .param("limit", PAGE).param("offset", page * PAGE).query(TicketService::ticket).list();
    }

    /** Antwort an den Spieler oder interne Notiz. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void answer(long adminId, long id, String text, boolean note) {
        require(id);
        add(id, adminId, note ? Kind.NOTE : Kind.STAFF, text);
        db.sql("UPDATE tickets SET updated_at = now() WHERE id = :id").param("id", id).update();
        if (!note) {
            spread(id, null);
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
        require(id);
        if (assigneeId != null && assigneeId != 0 && !db.sql("SELECT role <> 'PLAYER' FROM users WHERE id = :id").param("id", assigneeId)
                .query(Boolean.class).optional().orElse(false)) {
            throw ApiException.badRequest("Zuweisen geht nur an Teammitglieder.");
        }
        db.sql("UPDATE tickets SET state = coalesce(:state, state), assignee_id = CASE WHEN CAST(:assignee AS bigint) "
                        + "IS NULL THEN assignee_id ELSE nullif(:assignee, 0) END, updated_at = now() WHERE id = :id")
                .param("state", state == null ? null : state.name(), Types.VARCHAR).param("assignee", assigneeId, Types.BIGINT).param("id", id).update();
        announce(id);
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
        require(id);
        if (db.sql("INSERT INTO ticket_messages (ticket_id, author_id, author, kind, text, discord_message) VALUES (:ticket, :authorId, "
                        + ":author, :kind, :text, :message) ON CONFLICT DO NOTHING").param("ticket", id)
                .param("authorId", authorId, Types.BIGINT).param("author", author).param("kind", kind.name()).param("text", text.trim())
                .param("message", message, Types.BIGINT).update() == 0) {
            return false;
        }
        boolean player = kind == Kind.PLAYER;
        db.sql("UPDATE tickets SET state = CASE WHEN :player AND state = 'DONE' THEN 'OPEN' ELSE state END, updated_at = now() "
                + "WHERE id = :id").param("player", player).param("id", id).update();
        spread(id, player ? authorId : null);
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
        db.sql("UPDATE tickets SET ai_off = ai_off OR :team, state = CASE WHEN :solved THEN 'DONE' ELSE state END, updated_at = now() WHERE id = :id")
                .param("team", reply.team()).param("solved", reply.solved()).param("id", id).update();
        spread(id, null);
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
