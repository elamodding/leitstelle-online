package de.leitstellelive.admin;

import de.leitstellelive.chat.ChatService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.NoticeSent;
import de.leitstellelive.core.Sql;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gemeldete Nachrichten und Profile mit den möglichen Maßnahmen. */
@Service
public class ModerationService {

    public enum Measure { NONE, WARN, MUTE, BAN }

    public record Warning(long id, String adminName, String reason, Instant createdAt) {
    }

    /** Wer gemeldet wurde, mit dem, was für die Entscheidung zählt. */
    public record Subject(long id, String name, Role role, int warnings, Instant mutedUntil, Instant bannedUntil) {
    }

    public record Reporter(long id, String name, String reason, Instant at) {
    }

    /** @param reported die gemeldete Nachricht selbst */
    public record Line(long id, String author, String recipient, String text, Instant createdAt, boolean deleted,
                       boolean reported) {
    }

    public record MessageCase(long messageId, Subject subject, String alliance, List<Reporter> reporters,
                              List<Line> context) {
    }

    public record ProfileCase(Subject subject, List<Reporter> reporters) {
    }

    /**
     * Gemeldeter Beitrag im Forum.
     *
     * @param subject Verfasser, {@code null} ohne Spielkonto
     * @param author  Name dessen, der auf Discord ohne Spielkonto schreibt
     */
    public record PostCase(long postId, long topicId, String title, String board, Subject subject, String author, String text, Instant at, List<Reporter> reporters) {
    }

    public record Cases(List<MessageCase> messages, List<ProfileCase> profiles, List<PostCase> posts) {
    }

    private record Reported(long messageId, long userId, Long allianceId, Long recipientId, String alliance) {
    }

    static final Duration MAX_BAN = Duration.ofDays(30);
    private static final int CONTEXT = 5;

    private final JdbcClient db;
    private final ChatService chat;
    private final InboxService inbox;
    private final PlayerService players;
    private final ApplicationEventPublisher events;

    ModerationService(JdbcClient db, ChatService chat, InboxService inbox, PlayerService players,
                      ApplicationEventPublisher events) {
        this.db = db;
        this.chat = chat;
        this.inbox = inbox;
        this.players = players;
        this.events = events;
    }

    /** Zahl der offenen Fälle, die {@code viewer} sieht. */
    public long countOpen(Role viewer) {
        return db.sql("SELECT (SELECT count(DISTINCT r.message_id) FROM chat_reports r "
                        + "JOIN chat_messages c ON c.id = r.message_id JOIN users u ON u.id = c.user_id "
                        + "WHERE r.resolved_at IS NULL AND u.role IN (:below)) "
                        + "+ (SELECT count(DISTINCT r.user_id) FROM profile_reports r JOIN users u ON u.id = r.user_id "
                        + "WHERE r.resolved_at IS NULL AND u.role IN (:below)) "
                        + "+ (SELECT count(DISTINCT r.post_id) FROM forum_reports r JOIN forum_posts p ON p.id = r.post_id LEFT JOIN users u ON u.id = p.user_id "
                        + "WHERE r.resolved_at IS NULL AND (u.id IS NULL OR u.role IN (:below)))")
                .param("below", below(viewer)).query(Long.class).single();
    }

    /** Rollen, über die jemand mit dieser Rolle entscheiden darf. */
    static List<String> below(Role viewer) {
        return ModerationNews.below(viewer).stream().map(Role::name).toList();
    }

    /** Offene Fälle, die ältesten zuerst. Fälle zu gleichem oder höherem Rang sieht nur der Owner. */
    @Transactional(readOnly = true)
    public Cases open(Role viewer) {
        List<String> below = below(viewer);
        List<MessageCase> messages = db.sql("""
                        SELECT c.id, c.user_id, c.alliance_id, c.recipient_id, a.name AS alliance
                        FROM chat_messages c LEFT JOIN alliances a ON a.id = c.alliance_id
                            JOIN (SELECT message_id, min(created_at) AS at FROM chat_reports
                                  WHERE resolved_at IS NULL GROUP BY message_id) r ON r.message_id = c.id
                            JOIN users u ON u.id = c.user_id AND u.role IN (:below)
                        ORDER BY r.at LIMIT 50""").param("below", below)
                .query((rs, i) -> new Reported(rs.getLong("id"), rs.getLong("user_id"),
                        Sql.nullableLong(rs, "alliance_id"), Sql.nullableLong(rs, "recipient_id"),
                        rs.getString("alliance"))).list().stream()
                .map(r -> new MessageCase(r.messageId, subject(r.userId), r.alliance, db.sql(
                                "SELECT u.id, u.name, '' AS reason, r.created_at FROM chat_reports r "
                                        + "JOIN users u ON u.id = r.user_id WHERE r.message_id = :id "
                                        + "AND r.resolved_at IS NULL ORDER BY r.created_at")
                        .param("id", r.messageId).query(ModerationService::reporter).list(), context(r))).toList();
        List<ProfileCase> profiles = db.sql("SELECT r.user_id FROM profile_reports r JOIN users u ON u.id = r.user_id "
                        + "WHERE r.resolved_at IS NULL AND u.role IN (:below) "
                        + "GROUP BY r.user_id ORDER BY min(r.created_at) LIMIT 50").param("below", below).query(Long.class).list().stream()
                .map(id -> new ProfileCase(subject(id), db.sql(
                                "SELECT u.id, u.name, r.reason, r.created_at FROM profile_reports r "
                                        + "JOIN users u ON u.id = r.reporter_id WHERE r.user_id = :id "
                                        + "AND r.resolved_at IS NULL ORDER BY r.created_at")
                        .param("id", id).query(ModerationService::reporter).list())).toList();
        List<PostCase> posts = db.sql("SELECT p.*, t.title, b.name AS board FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id JOIN forum_boards b ON b.id = t.board_id "
                        + "JOIN (SELECT post_id, min(created_at) AS at FROM forum_reports WHERE resolved_at IS NULL GROUP BY post_id) r ON r.post_id = p.id "
                        + "LEFT JOIN users u ON u.id = p.user_id WHERE u.id IS NULL OR u.role IN (:below) ORDER BY r.at LIMIT 50").param("below", below)
                .query((rs, i) -> {
                    Long user = Sql.nullableLong(rs, "user_id");
                    return new PostCase(rs.getLong("id"), rs.getLong("topic_id"), rs.getString("title"), rs.getString("board"), user == null ? null : subject(user),
                            rs.getString("discord_name"), rs.getString("text"), Sql.instant(rs, "created_at"), db.sql("SELECT u.id, u.name, r.reason, r.created_at "
                            + "FROM forum_reports r JOIN users u ON u.id = r.user_id WHERE r.post_id = :id AND r.resolved_at IS NULL ORDER BY r.created_at")
                            .param("id", rs.getLong("id")).query(ModerationService::reporter).list());
                }).list();
        return new Cases(messages, profiles, posts);
    }

    /**
     * Nachrichten davor und danach. Zu einer öffentlichen Nachricht gehört nur der öffentliche Chat, zu einer
     * geflüsterten nur das Gespräch der beiden.
     */
    private List<Line> context(Reported r) {
        return db.sql("""
                        WITH near AS (SELECT * FROM chat_messages c WHERE c.id = :id
                            OR (c.alliance_id = :alliance AND CASE WHEN CAST(:recipient AS bigint) IS NULL
                                THEN c.recipient_id IS NULL
                                ELSE c.user_id IN (:user, :recipient) AND c.recipient_id IN (:user, :recipient) END))
                        SELECT x.id, u.name AS author, t.name AS recipient, x.text, x.created_at,
                               x.deleted_by IS NOT NULL AS deleted
                        FROM ((SELECT * FROM near WHERE id <= :id ORDER BY id DESC LIMIT :before)
                              UNION ALL (SELECT * FROM near WHERE id > :id ORDER BY id LIMIT :after)) x
                            JOIN users u ON u.id = x.user_id LEFT JOIN users t ON t.id = x.recipient_id
                        ORDER BY x.id""")
                .param("id", r.messageId).param("alliance", r.allianceId, java.sql.Types.BIGINT)
                .param("recipient", r.recipientId, java.sql.Types.BIGINT).param("user", r.userId)
                .param("before", CONTEXT + 1).param("after", CONTEXT)
                .query((rs, i) -> new Line(rs.getLong("id"), rs.getString("author"), rs.getString("recipient"),
                        rs.getString("text"), Sql.instant(rs, "created_at"), rs.getBoolean("deleted"),
                        rs.getLong("id") == r.messageId)).list();
    }

    private static Reporter reporter(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Reporter(rs.getLong(1), rs.getString(2), rs.getString(3), Sql.instant(rs, "created_at"));
    }

    private Subject subject(long id) {
        return db.sql("SELECT u.*, (SELECT count(*) FROM warnings w WHERE w.user_id = u.id) AS warnings "
                        + "FROM users u WHERE u.id = :id").param("id", id)
                .query((rs, i) -> new Subject(id, rs.getString("name"), Role.valueOf(rs.getString("role")),
                        rs.getInt("warnings"), Sql.instant(rs, "muted_until"), Sql.instant(rs, "banned_until")))
                .single();
    }

    /** @return Verfasser der Nachricht */
    @Transactional(propagation = Propagation.MANDATORY)
    public long resolveMessage(long adminId, long messageId, boolean delete, String resolution) {
        long author = db.sql("SELECT user_id FROM chat_messages WHERE id = :id FOR UPDATE").param("id", messageId)
                .query(Long.class).optional().orElseThrow(ModerationService::done);
        if (db.sql("UPDATE chat_reports SET resolved_at = now(), resolution = :resolution WHERE message_id = :id "
                + "AND resolved_at IS NULL").param("resolution", resolution).param("id", messageId).update() == 0) {
            throw done();
        }
        if (delete) {
            chat.deleteByTeam(adminId, messageId);
        }
        return author;
    }

    /** @return Verfasser, leer ohne Spielkonto */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Long> resolvePost(long post, String resolution) {
        // Dieselbe Reihenfolge wie beim Schreiben im Forum, dort kommt das Thema zuerst.
        db.sql("SELECT id FROM forum_topics WHERE id = (SELECT topic_id FROM forum_posts WHERE id = :id) FOR UPDATE").param("id", post).query(Long.class).optional()
                .orElseThrow(ModerationService::done);
        if (db.sql("UPDATE forum_reports SET resolved_at = now(), resolution = :resolution WHERE post_id = :id AND resolved_at IS NULL")
                .param("resolution", resolution).param("id", post).update() == 0) {
            throw done();
        }
        return Optional.ofNullable(db.sql("SELECT user_id FROM forum_posts WHERE id = :id").param("id", post).query((rs, i) -> Sql.nullableLong(rs, "user_id")).list().get(0));
    }

    long topicOf(long post) {
        return db.sql("SELECT topic_id FROM forum_posts WHERE id = :id").param("id", post).query(Long.class).single();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void resolveProfile(long userId, String resolution) {
        if (db.sql("UPDATE profile_reports SET resolved_at = now(), resolution = :resolution WHERE user_id = :id "
                + "AND resolved_at IS NULL").param("resolution", resolution).param("id", userId).update() == 0) {
            throw done();
        }
    }

    private static ApiException done() {
        return ApiException.conflict("Diese Meldung hat schon jemand bearbeitet.");
    }

    /**
     * Verwarnen, stummschalten oder sperren. Eine längere bestehende Frist bleibt bestehen. Das Konto muss mit
     * {@link PlayerService#lock} gesperrt sein.
     *
     * @param until Ende von Stummschaltung oder Sperre
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void apply(SessionUser admin, long userId, Measure measure, Instant until, String reason) {
        switch (measure) {
            case NONE -> {
            }
            case WARN -> {
                db.sql("INSERT INTO warnings (user_id, admin_id, admin_name, reason) VALUES (:user, :admin, "
                                + "(SELECT name FROM users WHERE id = :admin), :reason)")
                        .param("user", userId).param("admin", admin.id()).param("reason", reason).update();
                inbox.send(userId, "Verwarnung", reason);
                events.publishEvent(new NoticeSent(userId, "Du wurdest verwarnt: " + reason));
            }
            case MUTE -> {
                db.sql("UPDATE users SET muted_until = greatest(muted_until, :until) WHERE id = :id")
                        .param("until", Sql.ts(until)).param("id", userId).update();
                inbox.send(userId, "Im Chat stummgeschaltet", reason);
                events.publishEvent(new NoticeSent(userId, "Du wurdest im Chat stummgeschaltet: " + reason));
            }
            case BAN -> players.ban(userId, until, reason);
        }
    }

    /** @return Begründung der zurückgenommenen Verwarnung */
    @Transactional(propagation = Propagation.MANDATORY)
    public String deleteWarning(long userId, long id) {
        return db.sql("DELETE FROM warnings WHERE id = :id AND user_id = :user RETURNING reason").param("id", id)
                .param("user", userId).query(String.class).optional()
                .orElseThrow(() -> ApiException.notFound("Diese Verwarnung gibt es nicht mehr."));
    }
}
