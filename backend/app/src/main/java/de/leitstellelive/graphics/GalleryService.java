package de.leitstellelive.graphics;

import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.DesignChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Galerie der Grafikpacks. Eingereicht wird immer eine Kopie. Was der Spieler danach an seinem Pack ändert, erreicht
 * andere erst nach der nächsten Freigabe.
 */
@Service
public class GalleryService {

    /**
     * @param users   so viele Spieler haben es übernommen
     * @param adopted vom Betrachter übernommen
     * @param update  ersetzt eine schon freigegebene Fassung
     */
    public record Entry(long id, String name, String description, long authorId, String author, PackContent content, int users,
                        boolean adopted, boolean update, Instant updatedAt) {
    }

    public record Reporter(String name, String reason, Instant at) {
    }

    /** Meldungen zu einem Spieler oder zu einem Pack. */
    public record ReportCase(Long userId, Long packId, String name, List<Reporter> reporters) {
    }

    /**
     * @param user     ihm gehört das Bild
     * @param uploader hat es hochgeladen, das kann auch ein Mitarbeiter an einem Pack sein. {@code blocked} gilt für ihn. Fehlt, wenn es
     *                 das Konto nicht mehr gibt
     * @param copy     aus der Bildersuche übernommen
     * @param used     steckt in einem Pack oder in der Gestaltung einer Wache
     */
    public record UploadedImage(UUID id, String kind, String name, long userId, String user, Long uploaderId, String uploader, int bytes, boolean used, boolean blocked, String share,
                                boolean copy, Instant createdAt) {
    }

    public static final int PAGE = 24;
    static final int IMAGE_PAGE = 60;

    private static final String ENTRY = """
            SELECT p.*, u.name AS author, (SELECT count(*) FROM graphic_adoptions a JOIN users x ON x.id = a.user_id
                    WHERE a.pack_id = p.id AND NOT x.social) AS users,
                EXISTS (SELECT 1 FROM graphic_adoptions a WHERE a.pack_id = p.id AND a.user_id = :viewer) AS adopted,
                EXISTS (SELECT 1 FROM graphic_packs g WHERE g.origin_id = p.origin_id AND g.state = 'APPROVED' AND g.id <> p.id) AS known
            FROM graphic_packs p JOIN users u ON u.id = p.user_id""";

    private final JdbcClient db;
    private final ModerationNews news;
    private final GraphicsService graphics;
    private final ImageStore images;
    private final GameSettings settings;
    private final InboxService inbox;
    private final Memberships memberships;
    private final ApplicationEventPublisher events;

    GalleryService(JdbcClient db, GraphicsService graphics, ImageStore images, GameSettings settings, InboxService inbox,
                   Memberships memberships, ApplicationEventPublisher events, ModerationNews news) {
        this.news = news;
        this.db = db;
        this.graphics = graphics;
        this.images = images;
        this.settings = settings;
        this.inbox = inbox;
        this.memberships = memberships;
        this.events = events;
    }

    private Entry entry(ResultSet rs) throws SQLException {
        return new Entry(rs.getLong("id"), rs.getString("name"), rs.getString("description"), rs.getLong("user_id"),
                rs.getString("author"), graphics.content(rs), rs.getInt("users"), rs.getBoolean("adopted"), rs.getBoolean("known"),
                Sql.instant(rs, "updated_at"));
    }

    private void requireGallery() {
        graphics.requireActive();
        if (!settings.getBoolean("feature.graphicGallery")) {
            throw ApiException.conflict("Die Galerie ist gerade geschlossen.");
        }
    }

    /** Freigegebene Packs, die beliebtesten zuerst. */
    @Transactional(readOnly = true)
    public List<Entry> gallery(long viewer, String query, int page) {
        requireGallery();
        return published(viewer, query, page);
    }

    /** Wie {@link #gallery}, auch bei geschlossener Galerie. Für das Team. */
    @Transactional(readOnly = true)
    public List<Entry> published(long viewer, String query, int page) {
        return db.sql(ENTRY + " WHERE p.state = 'APPROVED' AND (strpos(lower(p.name), :query) > 0 OR strpos(lower(u.name), :query) > 0) "
                        + "ORDER BY users DESC, p.id DESC LIMIT :limit OFFSET :offset").param("viewer", viewer)
                .param("query", query.trim().toLowerCase()).param("limit", PAGE).param("offset", (long) PAGE * page)
                .query((rs, i) -> entry(rs)).list();
    }

    @Transactional
    public void submit(long userId, long packId) {
        requireGallery();
        graphics.begin(userId);
        graphics.requireOwn(userId, packId);
        if (db.sql("SELECT content_json->'vehicles' = '{}' AND coalesce(content_json->'equipment', '{}') = '{}' AND content_json->'icons' = '{}' AND content_json->'banners' = '{}' "
                + "FROM graphic_packs WHERE id = :id").param("id", packId).query(Boolean.class).single()) {
            throw ApiException.conflict("Das Pack ist noch leer.");
        }
        boolean waiting = db.sql("DELETE FROM graphic_packs WHERE origin_id = :id AND state IN ('PENDING', 'REJECTED') RETURNING state")
                .param("id", packId).query(String.class).list().contains("PENDING");
        db.sql("INSERT INTO graphic_packs (user_id, origin_id, state, name, description, content_json) "
                + "SELECT user_id, id, 'PENDING', name, description, content_json FROM graphic_packs WHERE id = :id")
                .param("id", packId).update();
        // Eine neue Fassung einer Einreichung, die noch wartet, ist für das Team nichts Neues.
        if (!waiting) {
            news.add(ModerationNews.Kind.PACK, userId, db.sql("SELECT name FROM graphic_packs WHERE id = :id").param("id", packId).query(String.class).single());
        }
    }

    /** Zieht die Einreichung und die freigegebene Fassung zurück. */
    @Transactional
    public void withdraw(long userId, long packId) {
        graphics.lock(userId);
        graphics.requireOwn(userId, packId);
        boolean published = db.sql("DELETE FROM graphic_packs WHERE origin_id = :id RETURNING state").param("id", packId)
                .query(String.class).list().contains("APPROVED");
        events.publishEvent(new DesignChanged(published ? null : userId));
    }

    @Transactional
    public void adopt(long userId, long packId) {
        requireGallery();
        graphics.hold(packId);
        graphics.lock(userId);
        if (db.sql("SELECT 1 FROM graphic_packs WHERE id = :id AND state = 'APPROVED'").param("id", packId)
                .query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Dieses Pack steht nicht mehr in der Galerie.");
        }
        db.sql("INSERT INTO graphic_adoptions (user_id, pack_id) VALUES (:user, :pack) ON CONFLICT DO NOTHING")
                .param("user", userId).param("pack", packId).update();
    }

    /** Legt ein übernommenes Pack wieder ab, auch bei den Wachen. */
    @Transactional
    public void drop(long userId, long packId) {
        graphics.hold(packId);
        graphics.lock(userId);
        db.sql("DELETE FROM graphic_adoptions WHERE user_id = :user AND pack_id = :pack").param("user", userId).param("pack", packId).update();
        db.sql("UPDATE user_graphics SET pack_id = NULL WHERE user_id = :user AND pack_id = :pack AND EXISTS (SELECT 1 FROM graphic_packs p "
                + "WHERE p.id = :pack AND p.state = 'APPROVED')").param("user", userId).param("pack", packId).update();
        db.sql("UPDATE building_graphics g SET pack_id = NULL FROM buildings b, graphic_packs p WHERE b.id = g.building_id AND b.user_id = :user "
                + "AND g.pack_id = :pack AND p.id = :pack AND p.state = 'APPROVED'").param("user", userId).param("pack", packId).update();
        events.publishEvent(new DesignChanged(userId));
    }

    /** Melden kann man, was man sieht: Mitglieder des eigenen Verbunds und Packs der Galerie. */
    @Transactional
    public void report(long reporter, Long userId, Long packId, String reason) {
        if ((userId == null) == (packId == null)) {
            throw ApiException.badRequest("Wähle aus, was du melden möchtest.");
        }
        if (userId != null) {
            long alliance = memberships.require(reporter).allianceId();
            if (userId == reporter || memberships.of(userId).filter(m -> m.allianceId() == alliance).isEmpty()) {
                throw ApiException.notFound("Diesen Spieler gibt es in deinem Verbund nicht.");
            }
        } else if (db.sql("SELECT 1 FROM graphic_packs WHERE id = :id AND state = 'APPROVED'").param("id", packId)
                .query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Dieses Pack steht nicht mehr in der Galerie.");
        }
        String target = userId != null ? "user_id" : "pack_id";
        boolean known = db.sql("SELECT EXISTS (SELECT 1 FROM graphic_reports WHERE " + target + " = :target)")
                .param("target", userId != null ? userId : packId).query(Boolean.class).single();
        db.sql("INSERT INTO graphic_reports (reporter_id, " + target + ", reason) VALUES (:reporter, :target, :reason) ON CONFLICT DO NOTHING")
                .param("reporter", reporter).param("target", userId != null ? userId : packId).param("reason", reason).update();
        if (known) {
            return;
        }
        if (userId != null) {
            news.add(ModerationNews.Kind.DESIGN_REPORT, userId, null);
        } else {
            Entry pack = find(packId);
            news.add(ModerationNews.Kind.PACK_REPORT, pack.authorId(), pack.name());
        }
    }

    // Ab hier für das Team.

    @Transactional(readOnly = true)
    public List<Entry> pending(long viewer) {
        return db.sql(ENTRY + " WHERE p.state = 'PENDING' ORDER BY p.created_at, p.id LIMIT 50").param("viewer", viewer)
                .query((rs, i) -> entry(rs)).list();
    }

    /** Offene Einreichungen und gemeldete Fälle. @param roles Rollen der Betroffenen, die zählen */
    public long countOpen(List<String> roles) {
        return db.sql("SELECT (SELECT count(*) FROM graphic_packs WHERE state = 'PENDING') + (SELECT count(*) FROM graphic_images WHERE share_state = 'PENDING') + (SELECT count(*) FROM (SELECT DISTINCT r.user_id, "
                        + "r.pack_id" + REPORTS + ") c)").param("roles", roles).query(Long.class).single();
    }

    /** Sperrt den Verfasser, danach ist der Stand des Packs fest. */
    private Entry require(long id, String state) {
        long author = db.sql("SELECT user_id FROM graphic_packs WHERE id = :id AND state = :state").param("id", id).param("state", state)
                .query(Long.class).optional().orElseThrow(GalleryService::gone);
        graphics.lock(author);
        return db.sql(ENTRY + " WHERE p.id = :id AND p.state = :state").param("viewer", 0).param("id", id).param("state", state)
                .query((rs, i) -> entry(rs)).optional().orElseThrow(GalleryService::gone);
    }

    private static ApiException gone() {
        return ApiException.notFound("Dieses Pack hat der Spieler inzwischen geändert oder zurückgezogen, oder jemand anderes hat entschieden.");
    }

    public Entry find(long id) {
        return db.sql(ENTRY + " WHERE p.id = :id AND p.state <> 'OWN'").param("viewer", 0).param("id", id)
                .query((rs, i) -> entry(rs)).optional().orElseThrow(GalleryService::gone);
    }

    /** Eine neue Fassung ersetzt die alte unter derselben Nummer, so behalten sie alle, die das Pack schon verwenden. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry approve(long id) {
        Entry entry = require(id, "PENDING");
        boolean replaced = db.sql("""
                        UPDATE graphic_packs g SET name = p.name, description = p.description, content_json = p.content_json, updated_at = now()
                        FROM graphic_packs p WHERE p.id = :id AND g.origin_id = p.origin_id AND g.state = 'APPROVED'""").param("id", id).update() > 0;
        if (replaced) {
            db.sql("DELETE FROM graphic_packs WHERE id = :id").param("id", id).update();
        } else {
            db.sql("UPDATE graphic_packs SET state = 'APPROVED', updated_at = now() WHERE id = :id").param("id", id).update();
        }
        inbox.send(entry.authorId, "Grafikpack freigegeben", "Dein Grafikpack „" + entry.name + "“ steht jetzt in der Galerie.");
        events.publishEvent(new DesignChanged(replaced ? null : entry.authorId));
        return entry;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Entry reject(long id, String reason) {
        Entry entry = require(id, "PENDING");
        db.sql("UPDATE graphic_packs SET state = 'REJECTED', reason = :reason, updated_at = now() WHERE id = :id").param("id", id)
                .param("reason", reason).update();
        inbox.send(entry.authorId, "Grafikpack nicht freigegeben", "Dein Grafikpack „" + entry.name + "“ kommt so nicht in die Galerie. "
                + "Begründung: " + reason + "\n\nFür dich und deinen Verbund kannst du es weiter verwenden und nach einer Änderung neu einreichen.");
        events.publishEvent(new DesignChanged(entry.authorId));
        return entry;
    }

    /** Nimmt ein freigegebenes Pack aus der Galerie, auch bei allen, die es übernommen haben. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry remove(long id, String reason) {
        Entry entry = require(id, "APPROVED");
        db.sql("DELETE FROM graphic_packs WHERE id = :id").param("id", id).update();
        inbox.send(entry.authorId, "Grafikpack aus der Galerie genommen", "Dein Grafikpack „" + entry.name
                + "“ steht nicht mehr in der Galerie. Begründung: " + reason);
        events.publishEvent(new DesignChanged(null));
        return entry;
    }

    /** Meldungen samt dem Konto, um dessen Gestaltung es geht. */
    private static final String REPORTS = " FROM graphic_reports r LEFT JOIN graphic_packs p ON p.id = r.pack_id "
            + "JOIN users u ON u.id = coalesce(r.user_id, p.user_id) AND u.role IN (:roles)";

    /** @param roles Rollen der Betroffenen, deren Fälle zu sehen sind */
    @Transactional(readOnly = true)
    public List<ReportCase> reports(List<String> roles) {
        return db.sql("SELECT r.user_id, r.pack_id, coalesce(p.name, u.name) AS name, min(r.id) AS first" + REPORTS
                        + " GROUP BY r.user_id, r.pack_id, u.name, p.name ORDER BY first LIMIT 50").param("roles", roles)
                .query((rs, i) -> new ReportCase(Sql.nullableLong(rs, "user_id"), Sql.nullableLong(rs, "pack_id"), rs.getString("name"),
                        List.of())).list().stream().map(c -> new ReportCase(c.userId, c.packId, c.name, reporters(c))).toList();
    }

    private List<Reporter> reporters(ReportCase target) {
        return db.sql("SELECT u.name, r.reason, r.created_at FROM graphic_reports r JOIN users u ON u.id = r.reporter_id WHERE "
                        + (target.userId != null ? "r.user_id" : "r.pack_id") + " = :target ORDER BY r.id LIMIT 20")
                .param("target", target.userId != null ? target.userId : target.packId)
                .query((rs, i) -> new Reporter(rs.getString(1), rs.getString(2), Sql.instant(rs, "created_at"))).list();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void closeReports(Long userId, Long packId) {
        if (db.sql("DELETE FROM graphic_reports WHERE " + (userId != null ? "user_id" : "pack_id") + " = :target")
                .param("target", userId != null ? userId : packId).update() == 0) {
            throw ApiException.notFound("Diese Meldungen hat schon jemand bearbeitet.");
        }
    }

    /**
     * Neueste zuerst.
     *
     * @param query Teil des Spielernamens
     * @param user  nur Bilder dieses Spielers und aus Packs, an denen er mitarbeitet, 0 = nach dem Namen
     */
    @Transactional(readOnly = true)
    public List<UploadedImage> images(String query, long user, int page) {
        return db.sql("SELECT i.*, u.name AS owner, x.id AS uploader, x.name AS uploader_name, coalesce(g.blocked, false) AS blocked, "
                        + "CASE WHEN " + SharedImages.PUBLIC + " THEN 'APPROVED' ELSE i.share_state END AS share, " + ImageStore.USED + " AS used "
                        + "FROM graphic_images i JOIN users u ON u.id = i.user_id "
                        + "LEFT JOIN users x ON x.id = i.uploader_id LEFT JOIN user_graphics g ON g.user_id = x.id "
                        + "WHERE CASE WHEN :user = 0 THEN strpos(lower(u.name), :query) > 0 OR strpos(lower(x.name), :query) > 0 "
                        + "ELSE :user IN (u.id, x.id) OR EXISTS (SELECT 1 FROM graphic_pack_members m JOIN graphic_packs p ON p.id = m.pack_id "
                        + "WHERE m.user_id = :user AND p.user_id = i.user_id AND strpos(p.content_json::text, i.id::text) > 0) END "
                        + "ORDER BY i.created_at DESC, i.id LIMIT :limit OFFSET :offset")
                .param("query", query.trim().toLowerCase()).param("user", user).param("limit", IMAGE_PAGE)
                .param("offset", (long) IMAGE_PAGE * page)
                .query((rs, i) -> new UploadedImage(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("name"),
                        rs.getLong("user_id"), rs.getString("owner"), Sql.nullableLong(rs, "uploader"), rs.getString("uploader_name"), rs.getInt("bytes"), rs.getBoolean("used"), rs.getBoolean("blocked"), rs.getString("share"),
                        rs.getObject("origin_id") != null, Sql.instant(rs, "created_at"))).list();
    }

    public record Usage(long images, long bytes, long packs, long published) {
    }

    public Usage usage() {
        return db.sql("SELECT (SELECT count(*) FROM graphic_images), (SELECT coalesce(sum(bytes), 0) FROM graphic_images), "
                        + "(SELECT count(*) FROM graphic_packs WHERE state = 'OWN'), (SELECT count(*) FROM graphic_packs WHERE state = 'APPROVED')")
                .query((rs, i) -> new Usage(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4))).single();
    }

    /** Alle, die mit dem Bild zu tun haben: Besitzer und wer es hochgeladen hat, bei einer Kopie auch die des Originals. */
    public Set<Long> peopleOf(UUID image) {
        return Set.copyOf(db.sql("SELECT DISTINCT unnest(ARRAY[i.user_id, coalesce(i.uploader_id, i.user_id)]) FROM graphic_images i "
                + "WHERE i.id = :id OR i.id = (SELECT origin_id FROM graphic_images WHERE id = :id)").param("id", image).query(Long.class).list());
    }

    /**
     * Löscht ein Bild überall: das Original und alle Kopien, egal welches davon das Team gerade vor sich hat.
     *
     * @return das gewählte Bild
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UploadedImage deleteImage(UUID id, String reason) {
        UUID origin = db.sql("SELECT coalesce(origin_id, id) FROM graphic_images WHERE id = :id").param("id", id).query(UUID.class).optional()
                .orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht mehr."));
        // Erst alle Konten in fester Reihenfolge, dann das Original: So blockieren sich zwei Löschungen nicht gegenseitig.
        List<Long> owners = db.sql("SELECT DISTINCT user_id FROM graphic_images WHERE id = :id OR origin_id = :id ORDER BY user_id").param("id", origin).query(Long.class).list();
        owners.forEach(graphics::lock);
        db.sql("SELECT 1 FROM graphic_images WHERE id = :id FOR UPDATE").param("id", origin).query(Integer.class).optional();
        List<UploadedImage> all = db.sql("SELECT i.id, i.kind, i.name, i.bytes, i.created_at, i.user_id, i.origin_id, u.name AS owner, x.id AS uploader, x.name AS uploader_name "
                        + "FROM graphic_images i JOIN users u ON u.id = i.user_id LEFT JOIN users x ON x.id = i.uploader_id WHERE i.id = :id OR i.origin_id = :id ORDER BY i.user_id, i.id").param("id", origin)
                .query((rs, i) -> new UploadedImage(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("name"), rs.getLong("user_id"), rs.getString("owner"),
                        Sql.nullableLong(rs, "uploader"), rs.getString("uploader_name"), rs.getInt("bytes"), false, false, null, rs.getObject("origin_id") != null, Sql.instant(rs, "created_at"))).list();
        UploadedImage chosen = all.stream().filter(i -> i.id.equals(id)).findFirst().orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht mehr."));
        if (!owners.containsAll(all.stream().map(UploadedImage::userId).toList())) {
            throw ApiException.conflict("Gerade hat noch jemand das Bild übernommen. Versuch es noch einmal.");
        }
        for (UploadedImage image : all) {
            images.purge(image.userId, image.id);
            inbox.send(image.userId, "Bild gelöscht", image.copy
                    ? "Das Team hat das Bild „" + image.name + "“ gelöscht, das du aus der Bildersuche übernommen hast, auch aus deinen Grafikpacks. Begründung: " + reason
                    : "Das Team hat dein Bild „" + image.name + "“ gelöscht, auch aus deinen Grafikpacks. Begründung: " + reason);
            if (image.uploaderId != null && image.uploaderId != image.userId) {
                inbox.send(image.uploaderId, "Bild gelöscht", "Das Team hat das Bild „" + image.name + "“ gelöscht, das du für ein Grafikpack von "
                        + image.user + " hochgeladen hast. Begründung: " + reason);
            }
        }
        // In einem Pack der Galerie kann es auch andere betreffen.
        events.publishEvent(new DesignChanged(null));
        return chosen;
    }

    /** Wer gesperrt ist, kann nichts hochladen, ändern oder einreichen. Seine Gestaltung bleibt, bis das Team sie löscht. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void setBlocked(long userId, boolean blocked, String reason) {
        graphics.lock(userId);
        if (db.sql("UPDATE user_graphics SET blocked = :blocked WHERE user_id = :user AND blocked <> :blocked").param("user", userId)
                .param("blocked", blocked).update() == 0) {
            throw ApiException.conflict(blocked ? "Dieses Konto ist schon gesperrt." : "Dieses Konto ist nicht gesperrt.");
        }
        inbox.send(userId, blocked ? "Gestalten gesperrt" : "Gestalten wieder möglich", blocked
                ? "Das Team hat das Hochladen von Bildern und Tönen und das Ändern von Grafikpacks und Soundpacks für dein Konto gesperrt. Begründung: " + reason
                : "Du kannst wieder Bilder und Töne hochladen und deine Packs bearbeiten.");
        events.publishEvent(new DesignChanged(userId));
    }
}
