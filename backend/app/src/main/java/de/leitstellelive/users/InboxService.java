package de.leitstellelive.users;

import de.leitstellelive.core.GameEvents.InboxChanged;
import de.leitstellelive.core.Sql;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Postfach mit Nachrichten des Teams an einen Spieler. */
@Service
public class InboxService {

    public record Message(long id, String title, String text, Instant createdAt, boolean read) {
    }

    private static final int LIMIT = 100;

    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    InboxService(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    @Transactional
    public void send(long userId, String title, String text) {
        db.sql("INSERT INTO inbox_messages (user_id, title, text) VALUES (:user, :title, :text)")
                .param("user", userId).param("title", title.trim()).param("text", text.trim()).update();
        events.publishEvent(new InboxChanged(userId));
    }

    public List<Message> latest(long userId) {
        return db.sql("SELECT id, title, text, created_at, read_at IS NOT NULL FROM inbox_messages "
                        + "WHERE user_id = :user ORDER BY id DESC LIMIT :limit")
                .param("user", userId).param("limit", LIMIT)
                .query((rs, i) -> new Message(rs.getLong(1), rs.getString(2), rs.getString(3),
                        Sql.instant(rs, "created_at"), rs.getBoolean(5))).list();
    }

    public long unread(long userId) {
        return db.sql("SELECT count(*) FROM inbox_messages WHERE user_id = :user AND read_at IS NULL")
                .param("user", userId).query(Long.class).single();
    }

    @Transactional
    public void markRead(long userId) {
        if (db.sql("UPDATE inbox_messages SET read_at = now() WHERE user_id = :user AND read_at IS NULL")
                .param("user", userId).update() > 0) {
            events.publishEvent(new InboxChanged(userId));
        }
    }

    @Transactional
    public void delete(long userId, long id) {
        if (db.sql("DELETE FROM inbox_messages WHERE id = :id AND user_id = :user").param("id", id)
                .param("user", userId).update() > 0) {
            events.publishEvent(new InboxChanged(userId));
        }
    }
}
