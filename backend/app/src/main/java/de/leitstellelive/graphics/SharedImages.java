package de.leitstellelive.graphics;

import de.leitstellelive.content.Images;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.graphics.ImageStore.Kind;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.users.InboxService;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Die Bildersuche: Bilder, die andere Spieler übernehmen dürfen. Alle davon hat das Team vorher gesehen. */
@Component
public class SharedImages {

    /** @param author Name des Besitzers */
    public record Found(UUID id, Kind kind, String name, int width, int height, long authorId, String author) {
    }

    /** Wartet auf die Entscheidung des Teams. */
    public record Request(UUID id, Kind kind, String name, long userId, String user, Instant createdAt) {
    }

    static final int PAGE = 40;

    /**
     * Einzeln freigegeben oder in einem Pack, das in der Galerie steht. Kopien nicht, sonst käme dasselbe Bild mehrmals. Was
     * abgelehnt oder zurückgezogen ist, bleibt auch als Teil eines Packs draußen.
     */
    static final String PUBLIC = """
            i.origin_id IS NULL AND coalesce(i.share_state, '') NOT IN ('REJECTED', 'WITHDRAWN') AND (i.share_state = 'APPROVED' OR EXISTS (SELECT 1 FROM graphic_packs p WHERE p.user_id = i.user_id
                AND p.state = 'APPROVED' AND strpos(p.content_json::text, i.id::text) > 0))""";

    private final JdbcClient db;
    private final ImageStore images;
    private final GameSettings settings;
    private final ModerationNews news;
    private final InboxService inbox;

    SharedImages(JdbcClient db, ImageStore images, GameSettings settings, ModerationNews news, InboxService inbox) {
        this.db = db;
        this.images = images;
        this.settings = settings;
        this.news = news;
        this.inbox = inbox;
    }

    void requireOpen() {
        if (!settings.getBoolean("feature.imageSearch")) {
            throw ApiException.conflict("Die Bildersuche ist gerade abgeschaltet.");
        }
    }

    /** Jedes Wort muss im Namen des Bildes, des Spielers oder eines Packs in der Galerie vorkommen. Passende Bildnamen zuerst. */
    @Transactional(readOnly = true)
    public List<Found> search(Kind kind, String query, int page) {
        requireOpen();
        String words = query.strip().toLowerCase();
        return db.sql("SELECT i.id, i.kind, i.name, i.width, i.height, i.user_id, u.name AS author FROM graphic_images i JOIN users u ON u.id = i.user_id "
                        + "WHERE i.kind = :kind AND " + PUBLIC + " AND NOT EXISTS (SELECT 1 FROM regexp_split_to_table(:words, '\\s+') w "
                        + "WHERE strpos(lower(i.name), w) = 0 AND strpos(lower(u.name), w) = 0 AND NOT EXISTS (SELECT 1 FROM graphic_packs p "
                        + "WHERE p.user_id = i.user_id AND p.state = 'APPROVED' AND strpos(lower(p.name), w) > 0 AND strpos(p.content_json::text, i.id::text) > 0)) "
                        + "ORDER BY strpos(lower(i.name), :words) = 0, i.created_at DESC, i.id LIMIT :limit OFFSET :offset")
                .param("kind", kind.name()).param("words", words).param("limit", PAGE).param("offset", (long) page * PAGE)
                .query((rs, i) -> new Found(rs.getObject("id", UUID.class), kind, rs.getString("name"), rs.getInt("width"), rs.getInt("height"),
                        rs.getLong("user_id"), rs.getString("author"))).list();
    }

    /** Das Bild gehört schon dazu, selbst hochgeladen oder früher übernommen. */
    Optional<UUID> known(long owner, Long packId, UUID id) {
        return db.sql("SELECT id FROM graphic_images WHERE user_id = :owner AND (id = :id OR origin_id = :id) "
                        // Mitarbeiter dürfen nur Bilder des Packs verwenden.
                        + "AND (CAST(:pack AS bigint) IS NULL OR pack_id = :pack) ORDER BY created_at LIMIT 1")
                .param("owner", owner).param("id", id).param("pack", packId, Types.BIGINT).query(UUID.class).optional();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID copy(UUID id, long owner, Long packId, long taker) {
        requireOpen();
        record Source(Kind kind, String name, Images.Encoded image) {
        }
        // Solange die Kopie entsteht, darf das Team das Original nicht löschen, sonst bliebe sie zurück.
        Source source = db.sql("SELECT i.kind, i.name, i.media_type, i.data, i.width, i.height FROM graphic_images i WHERE i.id = :id AND " + PUBLIC + " FOR SHARE OF i")
                .param("id", id).query((rs, i) -> new Source(Kind.valueOf(rs.getString("kind")), rs.getString("name"),
                        new Images.Encoded(rs.getString("media_type"), rs.getBytes("data"), rs.getInt("width"), rs.getInt("height")))).optional()
                .orElseThrow(() -> ApiException.notFound("Dieses Bild steht nicht mehr in der Bildersuche."));
        UUID copy = images.add(owner, packId, taker, source.kind, source.name, source.image);
        db.sql("UPDATE graphic_images SET origin_id = :origin WHERE id = :id").param("origin", id).param("id", copy).update();
        return copy;
    }

    /** Stellt ein eigenes Bild allen zur Verfügung, sobald das Team es gesehen hat. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void offer(long userId, UUID id, String title) {
        requireOpen();
        String name = db.sql("UPDATE graphic_images SET share_state = 'PENDING', name = coalesce(:name, name) WHERE id = :id AND user_id = :user AND uploader_id = :user AND origin_id IS NULL "
                        + "AND (share_state IS NULL OR share_state IN ('REJECTED', 'WITHDRAWN')) RETURNING name").param("name", title == null || title.isBlank() ? null : title.strip(), Types.VARCHAR).param("id", id).param("user", userId)
                .query(String.class).optional().orElseThrow(() -> ApiException.conflict("Dieses Bild kannst du nicht freigeben, oder es ist schon freigegeben."));
        news.add(ModerationNews.Kind.IMAGE, userId, name);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void withdraw(long userId, UUID id) {
        db.sql("UPDATE graphic_images SET share_state = 'WITHDRAWN' WHERE id = :id AND user_id = :user AND share_state IN ('PENDING', 'APPROVED')").param("id", id).param("user", userId).update();
    }

    // Ab hier für das Team.

    public List<Request> waiting() {
        return db.sql("SELECT i.id, i.kind, i.name, i.user_id, u.name AS owner, i.created_at FROM graphic_images i JOIN users u ON u.id = i.user_id "
                        + "WHERE i.share_state = 'PENDING' ORDER BY i.created_at, i.id LIMIT 60")
                .query((rs, i) -> new Request(rs.getObject("id", UUID.class), Kind.valueOf(rs.getString("kind")), rs.getString("name"), rs.getLong("user_id"),
                        rs.getString("owner"), Sql.instant(rs, "created_at"))).list();
    }

    public Request find(UUID id) {
        return db.sql("SELECT i.id, i.kind, i.name, i.user_id, u.name AS owner, i.created_at FROM graphic_images i JOIN users u ON u.id = i.user_id "
                        + "WHERE i.id = :id AND (i.share_state = 'PENDING' OR " + PUBLIC + ")").param("id", id)
                .query((rs, i) -> new Request(id, Kind.valueOf(rs.getString("kind")), rs.getString("name"), rs.getLong("user_id"),
                        rs.getString("owner"), Sql.instant(rs, "created_at"))).optional()
                .orElseThrow(() -> ApiException.notFound("Das Bild ist nicht mehr freigegeben, oder jemand anderes hat entschieden."));
    }

    /** @param reason Begründung der Ablehnung, {@code null} = freigegeben */
    @Transactional(propagation = Propagation.MANDATORY)
    public void decide(Request request, String reason) {
        if (db.sql("UPDATE graphic_images SET share_state = :state WHERE id = :id AND share_state " + (reason == null ? "= 'PENDING'" : "IS DISTINCT FROM 'REJECTED'"))
                .param("state", reason == null ? "APPROVED" : "REJECTED").param("id", request.id).update() == 0) {
            throw ApiException.conflict("Darüber hat schon jemand anderes entschieden.");
        }
        inbox.send(request.userId, reason == null ? "Bild freigegeben" : "Bild nicht freigegeben", reason == null
                ? "Dein Bild „" + request.name + "“ steht jetzt in der Bildersuche. Andere Spieler können es übernehmen."
                : "Dein Bild „" + request.name + "“ steht nicht in der Bildersuche. Begründung: " + reason + "\n\nDu selbst kannst es weiter verwenden.");
    }
}
