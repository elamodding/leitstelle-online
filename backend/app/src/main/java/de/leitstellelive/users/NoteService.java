package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.NotesChanged;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Eigene Notizen an Wachen, Fahrzeugen und Einsätzen und die Liste der Spieler, deren Chat man nicht lesen möchte. */
@Service
public class NoteService {

    /** Woran eine Notiz hängt. */
    public enum Kind {
        BUILDING("building_id", """
                SELECT 1 FROM buildings b WHERE b.id = :ref AND (b.user_id = :user OR b.alliance_id =
                    (SELECT a.alliance_id FROM alliance_members a WHERE a.user_id = :user))"""),
        VEHICLE("vehicle_id", "SELECT 1 FROM vehicles v WHERE v.id = :ref AND v.user_id = :user"),
        MISSION("mission_id", """
                SELECT 1 FROM missions m WHERE m.id = :ref AND m.state = 'OPEN' AND (m.global OR m.user_id = :user AND NOT m.major
                    OR m.alliance_id = (SELECT a.alliance_id FROM alliance_members a WHERE a.user_id = :user))""");

        private final String column;
        private final String visible;

        Kind(String column, String visible) {
            this.column = column;
            this.visible = visible;
        }
    }

    public record Note(Kind kind, long refId, String text) {
    }

    /** @param name Name des Spielers */
    public record Ignored(long id, String name) {
    }

    private static final int MAX_NOTES = 2000;
    private static final int MAX_IGNORED = 200;

    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    NoteService(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    /** Notizen zu beendeten Einsätzen gehören nicht mehr dazu. */
    public List<Note> notes(long userId) {
        return db.sql("""
                        SELECT CASE WHEN n.building_id IS NOT NULL THEN 'BUILDING' WHEN n.vehicle_id IS NOT NULL THEN 'VEHICLE' ELSE 'MISSION' END AS kind,
                               coalesce(n.building_id, n.vehicle_id, n.mission_id) AS ref, n.text
                        FROM notes n LEFT JOIN missions m ON m.id = n.mission_id
                        WHERE n.user_id = :user AND (m.id IS NULL OR m.state = 'OPEN') ORDER BY n.id""")
                .param("user", userId).query((rs, i) -> new Note(Kind.valueOf(rs.getString("kind")), rs.getLong("ref"), rs.getString("text"))).list();
    }

    public List<Ignored> ignored(long userId) {
        return db.sql("SELECT u.id, u.name FROM ignored_players i JOIN users u ON u.id = i.ignored_id WHERE i.user_id = :user ORDER BY lower(u.name)")
                .param("user", userId).query((rs, i) -> new Ignored(rs.getLong("id"), rs.getString("name"))).list();
    }

    /** @param text leer zum Löschen */
    @Transactional
    public void write(long userId, Kind kind, long refId, String text) {
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty()) {
            db.sql("DELETE FROM notes WHERE user_id = :user AND " + kind.column + " = :ref").param("user", userId).param("ref", refId).update();
        } else {
            db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
            if (db.sql(kind.visible).param("ref", refId).param("user", userId).query(Integer.class).optional().isEmpty()) {
                throw ApiException.notFound("Dazu kannst du keine Notiz schreiben, es gibt das nicht mehr.");
            }
            if (db.sql("SELECT count(*) FROM notes WHERE user_id = :user AND " + kind.column + " IS DISTINCT FROM :ref").param("user", userId).param("ref", refId).query(Long.class).single() >= MAX_NOTES) {
                throw ApiException.conflict("Mehr als " + MAX_NOTES + " Notizen gehen nicht. Lösche zuerst alte.");
            }
            db.sql("INSERT INTO notes (user_id, " + kind.column + ", text) VALUES (:user, :ref, :text) ON CONFLICT (" + kind.column
                            + ", user_id) WHERE " + kind.column + " IS NOT NULL DO UPDATE SET text = excluded.text")
                    .param("user", userId).param("ref", refId).param("text", clean).update();
        }
        events.publishEvent(new NotesChanged(userId));
    }

    @Transactional
    public void ignore(long userId, long otherId, boolean ignore) {
        if (!ignore) {
            db.sql("DELETE FROM ignored_players WHERE user_id = :user AND ignored_id = :other").param("user", userId).param("other", otherId).update();
        } else {
            if (userId == otherId) {
                throw ApiException.badRequest("Dich selbst kannst du nicht ignorieren.");
            }
            db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
            if (!db.sql("SELECT EXISTS (SELECT 1 FROM users WHERE id = :other)").param("other", otherId).query(Boolean.class).single()) {
                throw ApiException.notFound("Diesen Spieler gibt es nicht mehr.");
            }
            if (ignored(userId).size() >= MAX_IGNORED) {
                throw ApiException.conflict("Mehr als " + MAX_IGNORED + " Spieler kannst du nicht ignorieren.");
            }
            db.sql("INSERT INTO ignored_players (user_id, ignored_id) VALUES (:user, :other) ON CONFLICT DO NOTHING")
                    .param("user", userId).param("other", otherId).update();
        }
        events.publishEvent(new NotesChanged(userId));
    }
}
