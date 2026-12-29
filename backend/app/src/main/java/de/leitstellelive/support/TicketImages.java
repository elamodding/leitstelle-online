package de.leitstellelive.support;

import de.leitstellelive.content.Images;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Bilder in Tickets. Sie werden erst hochgeladen und mit der Nachricht an das Ticket gehängt. */
@Service
public class TicketImages {

    public record Image(UUID id, int width, int height) {
    }

    public record File(String mediaType, byte[] data) {
    }

    /** Groß genug, um Schrift auf einem Bildschirmfoto zu lesen. */
    private static final int WIDTH = 1920;
    private static final int HEIGHT = 1920;
    /** So viele Bilder ohne Nachricht darf jemand gleichzeitig haben. */
    private static final int LOOSE = 20;

    private final JdbcClient db;
    private final GameSettings settings;
    private final TransactionTemplate tx;

    TicketImages(JdbcClient db, GameSettings settings, TransactionTemplate tx) {
        this.tx = tx;
        this.db = db;
        this.settings = settings;
    }

    /** So viele passen an eine Nachricht, 0 = keine. */
    public int most() {
        return (int) settings.getLong("tickets.images");
    }

    private int megabytes() {
        return (int) settings.getLong("tickets.imageMb");
    }

    /** @return leer, wenn sich die Datei nicht als Bild lesen lässt oder Bilder abgeschaltet sind */
    public Optional<Images.Encoded> readable(byte[] upload) {
        try {
            return most() == 0 ? Optional.empty() : Optional.of(Images.encode(upload, megabytes(), WIDTH, HEIGHT));
        } catch (ApiException e) {
            return Optional.empty();
        }
    }

    public Image upload(long userId, byte[] upload) {
        if (most() == 0) {
            throw ApiException.forbidden("Bilder in Tickets sind zurzeit abgeschaltet.");
        }
        // Das Umrechnen dauert und belegt sonst so lange eine Datenbankverbindung.
        Images.Encoded image = Images.encode(upload, megabytes(), WIDTH, HEIGHT);
        return tx.execute(status -> keep(userId, image));
    }

    private Image keep(long userId, Images.Encoded image) {
        if (db.sql("SELECT count(*) FROM ticket_images WHERE uploader_id = :user AND message_id IS NULL").param("user", userId).query(Long.class).single() >= LOOSE) {
            // Übrig gebliebene aus abgebrochenen Nachrichten machen Platz.
            db.sql("DELETE FROM ticket_images WHERE id = (SELECT id FROM ticket_images WHERE uploader_id = :user AND message_id IS NULL ORDER BY created_at LIMIT 1)")
                    .param("user", userId).update();
        }
        return store(null, userId, image);
    }

    private Image store(Long messageId, Long userId, Images.Encoded image) {
        UUID id = db.sql("INSERT INTO ticket_images (message_id, uploader_id, media_type, data, width, height) VALUES (:message, :user, :type, :data, :width, :height) RETURNING id")
                .param("message", messageId, java.sql.Types.BIGINT).param("user", userId, java.sql.Types.BIGINT).param("type", image.mediaType())
                .param("data", image.data()).param("width", image.width()).param("height", image.height()).query(UUID.class).single();
        return new Image(id, image.width(), image.height());
    }

    /** Hängt eigene, noch freie Bilder an die Nachricht. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void attach(long messageId, long userId, List<UUID> images) {
        List<UUID> all = images.stream().distinct().toList();
        if (all.size() > most()) {
            throw ApiException.badRequest(most() == 0 ? "Bilder in Tickets sind zurzeit abgeschaltet." : "An eine Nachricht passen höchstens " + most() + " Bilder.");
        }
        for (UUID id : all) {
            if (db.sql("UPDATE ticket_images SET message_id = :message WHERE id = :id AND message_id IS NULL AND uploader_id = :user")
                    .param("message", messageId).param("id", id).param("user", userId).update() == 0) {
                throw ApiException.badRequest("Ein Bild ist nicht mehr da. Häng es bitte noch einmal an.");
            }
        }
    }

    /** Bilder, die mit einer Nachricht von Discord kamen. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(long messageId, Long userId, List<Images.Encoded> images) {
        images.stream().limit(most()).forEach(i -> store(messageId, userId, i));
    }

    /** Bilder aller Nachrichten eines Tickets. */
    Map<Long, List<Image>> of(long ticketId) {
        Map<Long, List<Image>> result = new HashMap<>();
        db.sql("SELECT i.id, i.message_id, i.width, i.height FROM ticket_images i JOIN ticket_messages m ON m.id = i.message_id WHERE m.ticket_id = :id ORDER BY i.created_at, i.id")
                .param("id", ticketId).query((RowCallbackHandler) rs -> result.computeIfAbsent(rs.getLong("message_id"), k -> new ArrayList<>())
                        .add(new Image(rs.getObject("id", UUID.class), rs.getInt("width"), rs.getInt("height"))));
        return result;
    }

    public List<File> ofMessage(long messageId) {
        return db.sql("SELECT media_type, data FROM ticket_images WHERE message_id = :id ORDER BY created_at, id").param("id", messageId)
                .query(TicketImages::file).list();
    }

    /** Für das Team, auch Bilder an Notizen. */
    public Optional<File> file(UUID id) {
        return db.sql("SELECT media_type, data FROM ticket_images WHERE id = :id").param("id", id).query(TicketImages::file).optional();
    }

    /** Nur eigene noch freie und die in Tickets, an denen der Spieler teilnimmt. */
    public Optional<File> file(long userId, UUID id) {
        return db.sql("""
                        SELECT i.media_type, i.data FROM ticket_images i LEFT JOIN ticket_messages m ON m.id = i.message_id LEFT JOIN tickets t ON t.id = m.ticket_id
                        WHERE i.id = :id AND (i.message_id IS NULL AND i.uploader_id = :user OR m.kind <> 'NOTE' AND (t.user_id = :user
                            OR EXISTS (SELECT 1 FROM ticket_players p WHERE p.ticket_id = t.id AND p.user_id = :user)))""")
                .param("id", id).param("user", userId).query(TicketImages::file).optional();
    }

    private static File file(ResultSet rs, int row) throws SQLException {
        return new File(rs.getString("media_type"), rs.getBytes("data"));
    }

    /** Räumt nicht abgeschickte Bilder weg und die aus längst erledigten Tickets. */
    void cleanup() {
        db.sql("DELETE FROM ticket_images WHERE message_id IS NULL AND created_at < now() - interval '1 day'").update();
        long days = settings.getLong("tickets.imageDays");
        if (days > 0) {
            db.sql("DELETE FROM ticket_images i USING ticket_messages m, tickets t WHERE m.id = i.message_id AND t.id = m.ticket_id AND t.state = 'DONE' "
                    + "AND t.closed_at < now() - make_interval(days => :days)").param("days", (int) days).update();
        }
    }
}
