package de.leitstellelive.chat;

import de.leitstellelive.users.UserService;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import static de.leitstellelive.core.Sql.ts;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ChatMessageChanged;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Verbundschat mit Flüstern, Löschen und Melden. */
@Service
public class ChatService {

    /**
     * @param recipientId Empfänger beim Flüstern, sonst {@code null}
     * @param missionId   Einsatz, auf den die Nachricht verweist
     * @param deleted     von Verfasser oder Moderation gelöscht, der Text fehlt dann
     */
    public record ChatMessage(long id, Long allianceId, long userId, String author, Long recipientId,
                              String recipient, Long missionId, String text, Instant createdAt, boolean deleted) {
        boolean involves(long user) {
            return userId == user || recipientId != null && recipientId == user;
        }
    }

    private static final int HISTORY = 100;
    private static final int KEEP_DAYS = 30;
    private static final String SELECT = """
            SELECT c.id, c.alliance_id, c.user_id, u.name AS author, c.recipient_id, r.name AS recipient,
                   c.mission_id, c.text, c.created_at, c.deleted_by IS NOT NULL AS deleted
            FROM chat_messages c JOIN users u ON u.id = c.user_id LEFT JOIN users r ON r.id = c.recipient_id
            """;

    private final JdbcClient db;
    private final Memberships memberships;
    private final ApplicationEventPublisher events;

    ChatService(JdbcClient db, Memberships memberships, ApplicationEventPublisher events) {
        this.db = db;
        this.memberships = memberships;
        this.events = events;
    }

    /** @param recipientId Mitglied, dem geflüstert wird, {@code null} für den ganzen Verbund */
    @Transactional
    public void send(long userId, Long recipientId, String text) {
        long allianceId = memberships.require(userId).allianceId();
        if (recipientId != null && (recipientId == userId
                || memberships.of(recipientId).filter(m -> m.allianceId() == allianceId).isEmpty())) {
            throw ApiException.notFound("Flüstern geht nur an andere Mitglieder deines Verbunds.");
        }
        insert(allianceId, userId, recipientId, null, text);
    }

    /** Rückmeldung aus einem Einsatz mit Verweis dorthin. */
    @Transactional
    public void sendReport(long userId, long missionId, String keyword, String text) {
        insert(memberships.require(userId).allianceId(), userId, null, missionId,
                "„" + keyword + "“: " + text.trim());
    }

    private void requireNotMuted(long userId) {
        db.sql("SELECT muted_until FROM users WHERE id = :id AND muted_until > now()").param("id", userId)
                .query((rs, i) -> Sql.instant(rs, "muted_until")).optional().ifPresent(until -> {
                    throw ApiException.forbidden("Du bist im Chat stummgeschaltet"
                            + (until.isBefore(UserService.FOREVER) ? " bis " + DateTimeFormatter
                            .ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Berlin")).format(until)
                            + " Uhr." : "."));
                });
    }

    private void insert(long allianceId, long userId, Long recipientId, Long missionId, String text) {
        requireNotMuted(userId);
        long id = db.sql("INSERT INTO chat_messages (alliance_id, user_id, recipient_id, mission_id, text, created_at) "
                        + "VALUES (:alliance, :user, :recipient, :mission, :text, :now) RETURNING id")
                .param("alliance", allianceId).param("user", userId).param("recipient", recipientId, Types.BIGINT)
                .param("mission", missionId, Types.BIGINT).param("text", text.trim()).param("now", ts(Sql.now()))
                .query(Long.class).single();
        events.publishEvent(new ChatMessageChanged(id));
    }

    /** Eigene Nachrichten löscht jeder, fremde nur mit Recht. Geflüstertes geht die Moderation nichts an. */
    @Transactional
    public void delete(long userId, long messageId) {
        Membership member = memberships.require(userId);
        ChatMessage message = visible(member, messageId);
        if (message.userId() != userId && (message.recipientId() != null || !member.rank().has(Right.CHAT))) {
            throw ApiException.forbidden("Diese Nachricht kannst du nicht löschen.");
        }
        db.sql("UPDATE chat_messages SET deleted_by = :user WHERE id = :id AND deleted_by IS NULL")
                .param("user", userId).param("id", messageId).update();
        events.publishEvent(new ChatMessageChanged(messageId));
    }

    @Transactional
    public void report(long userId, long messageId) {
        visible(memberships.require(userId), messageId);
        db.sql("INSERT INTO chat_reports (message_id, user_id) VALUES (:message, :user) ON CONFLICT DO NOTHING")
                .param("message", messageId).param("user", userId).update();
    }

    private ChatMessage visible(Membership member, long messageId) {
        return find(messageId).filter(m -> !m.deleted() && Long.valueOf(member.allianceId()).equals(m.allianceId())
                        && (m.recipientId() == null || m.involves(member.userId())))
                .orElseThrow(() -> ApiException.notFound("Diese Nachricht gibt es nicht mehr."));
    }

    public Optional<ChatMessage> find(long id) {
        return db.sql(SELECT + "WHERE c.id = :id").param("id", id).query(ChatService::map).optional();
    }

    /** Die neuesten Nachrichten, die der Spieler sehen darf, älteste zuerst. */
    public List<ChatMessage> latest(long userId) {
        return db.sql("SELECT * FROM (" + SELECT + """
                        WHERE c.alliance_id = (SELECT m.alliance_id FROM alliance_members m WHERE m.user_id = :user)
                            AND c.deleted_by IS NULL
                            AND (c.recipient_id IS NULL OR :user IN (c.user_id, c.recipient_id))
                        ORDER BY c.id DESC LIMIT :limit) x ORDER BY id""")
                .param("user", userId).param("limit", HISTORY).query(ChatService::map).list();
    }

    /** Alte Nachrichten verschwinden, gemeldete bleiben für die Bearbeitung erhalten. */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 90_000)
    void deleteOld() {
        db.sql("DELETE FROM chat_messages c WHERE c.created_at < :limit "
                        + "AND NOT EXISTS (SELECT 1 FROM chat_reports r WHERE r.message_id = c.id)")
                .param("limit", ts(Instant.now().minus(Duration.ofDays(KEEP_DAYS)))).update();
    }

    private static ChatMessage map(ResultSet rs, int row) throws SQLException {
        boolean deleted = rs.getBoolean("deleted");
        return new ChatMessage(rs.getLong("id"), Sql.nullableLong(rs, "alliance_id"), rs.getLong("user_id"),
                rs.getString("author"), Sql.nullableLong(rs, "recipient_id"), rs.getString("recipient"),
                Sql.nullableLong(rs, "mission_id"), deleted ? "" : rs.getString("text"),
                Sql.instant(rs, "created_at"), deleted);
    }
}
