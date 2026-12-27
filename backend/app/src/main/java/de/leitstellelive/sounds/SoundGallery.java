package de.leitstellelive.sounds;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Galerie der Soundpacks. Eingereicht wird immer eine Kopie, wie bei den Grafikpacks. */
@Service
public class SoundGallery {

    /**
     * @param users   so viele Spieler haben es übernommen
     * @param adopted vom Betrachter übernommen
     * @param update  ersetzt eine schon freigegebene Fassung
     * @param files   Namen und Längen der Töne darin
     */
    public record Entry(long id, String name, String description, long authorId, String author, SoundContent content, int users, boolean adopted,
                        boolean update, Instant updatedAt, List<SoundFiles.SoundFile> files) {
    }

    public record Reporter(String name, String reason, Instant at) {
    }

    public record ReportCase(long packId, String name, List<Reporter> reporters) {
    }

    /** @param uploader hat ihn hochgeladen, {@code blocked} gilt für ihn. Fehlt, wenn es das Konto nicht mehr gibt */
    public record Uploaded(UUID id, String name, long userId, String user, Long uploaderId, String uploader, double seconds, int bytes, boolean used,
                           boolean blocked, Instant createdAt) {
    }

    public record Usage(long files, long bytes, long packs, long published) {
    }

    static final int PAGE = 24;
    static final int FILE_PAGE = 60;

    private static final String ENTRY = """
            SELECT p.*, u.name AS author, (SELECT count(*) FROM sound_adoptions a JOIN users x ON x.id = a.user_id WHERE a.pack_id = p.id AND NOT x.social) AS users,
                EXISTS (SELECT 1 FROM sound_adoptions a WHERE a.pack_id = p.id AND a.user_id = :viewer) AS adopted,
                EXISTS (SELECT 1 FROM sound_packs g WHERE g.origin_id = p.origin_id AND g.state = 'APPROVED' AND g.id <> p.id) AS known
            FROM sound_packs p JOIN users u ON u.id = p.user_id""";

    private final JdbcClient db;
    private final SoundPacks packs;
    private final SoundFiles files;
    private final GameSettings settings;
    private final InboxService inbox;
    private final ModerationNews news;

    SoundGallery(JdbcClient db, SoundPacks packs, SoundFiles files, GameSettings settings, InboxService inbox, ModerationNews news) {
        this.db = db;
        this.packs = packs;
        this.files = files;
        this.settings = settings;
        this.inbox = inbox;
        this.news = news;
    }

    private Entry entry(ResultSet rs) throws SQLException {
        SoundContent content = packs.content(rs);
        Set<UUID> inside = new HashSet<>();
        content.sounds().values().forEach(s -> inside.add(s.file()));
        content.horns().values().forEach(s -> inside.add(s.file()));
        return new Entry(rs.getLong("id"), rs.getString("name"), rs.getString("description"), rs.getLong("user_id"), rs.getString("author"), content,
                rs.getInt("users"), rs.getBoolean("adopted"), rs.getBoolean("known"), Sql.instant(rs, "updated_at"),
                files.ofPack(rs.getLong("id")).stream().filter(f -> inside.contains(f.id())).toList());
    }

    private void requireGallery() {
        packs.requireActive();
        if (!settings.getBoolean("feature.soundGallery")) {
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
                .param("query", query.trim().toLowerCase()).param("limit", PAGE).param("offset", (long) PAGE * page).query((rs, i) -> entry(rs)).list();
    }

    @Transactional
    public void submit(long userId, long packId) {
        requireGallery();
        packs.begin(userId);
        packs.requireOwn(userId, packId);
        if (db.sql("SELECT content_json FROM sound_packs WHERE id = :id").param("id", packId).query((rs, i) -> packs.content(rs)).single().isEmpty()) {
            throw ApiException.conflict("Das Pack ist noch leer.");
        }
        boolean waiting = db.sql("DELETE FROM sound_packs WHERE origin_id = :id AND state IN ('PENDING', 'REJECTED') RETURNING state").param("id", packId)
                .query(String.class).list().contains("PENDING");
        db.sql("INSERT INTO sound_packs (user_id, origin_id, state, name, description, content_json) "
                + "SELECT user_id, id, 'PENDING', name, description, content_json FROM sound_packs WHERE id = :id").param("id", packId).update();
        // Eine neue Fassung einer Einreichung, die noch wartet, ist für das Team nichts Neues.
        if (!waiting) {
            news.add(ModerationNews.Kind.SOUND_PACK, userId, db.sql("SELECT name FROM sound_packs WHERE id = :id").param("id", packId).query(String.class).single());
        }
    }

    /** Zieht die Einreichung und die freigegebene Fassung zurück. */
    @Transactional
    public void withdraw(long userId, long packId) {
        packs.lock(userId);
        packs.requireOwn(userId, packId);
        Set<Long> users = packs.listeners(db.sql("SELECT id FROM sound_packs WHERE origin_id = :id").param("id", packId).query(Long.class).list());
        db.sql("DELETE FROM sound_packs WHERE origin_id = :id").param("id", packId).update();
        packs.changed(users);
    }

    /** Das übernommene Pack ist gleich zu hören. */
    @Transactional
    public void adopt(long userId, long packId) {
        requireGallery();
        packs.hold(packId);
        packs.lock(userId);
        requirePublished(packId);
        db.sql("INSERT INTO sound_adoptions (user_id, pack_id) VALUES (:user, :pack) ON CONFLICT DO NOTHING").param("user", userId).param("pack", packId).update();
        packs.use(userId, packId);
    }

    private void requirePublished(long packId) {
        if (db.sql("SELECT 1 FROM sound_packs WHERE id = :id AND state = 'APPROVED'").param("id", packId).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Dieses Pack steht nicht mehr in der Galerie.");
        }
    }

    @Transactional
    public void drop(long userId, long packId) {
        packs.hold(packId);
        packs.lock(userId);
        db.sql("DELETE FROM sound_adoptions WHERE user_id = :user AND pack_id = :pack").param("user", userId).param("pack", packId).update();
        db.sql("UPDATE user_sounds SET pack_id = NULL WHERE user_id = :user AND pack_id = :pack AND EXISTS (SELECT 1 FROM sound_packs p "
                + "WHERE p.id = :pack AND p.state = 'APPROVED')").param("user", userId).param("pack", packId).update();
        packs.changed(Set.of(userId));
    }

    @Transactional
    public void report(long reporter, long packId, String reason) {
        requirePublished(packId);
        boolean known = db.sql("SELECT EXISTS (SELECT 1 FROM sound_reports WHERE pack_id = :id)").param("id", packId).query(Boolean.class).single();
        db.sql("INSERT INTO sound_reports (pack_id, reporter_id, reason) VALUES (:pack, :reporter, :reason) ON CONFLICT DO NOTHING")
                .param("pack", packId).param("reporter", reporter).param("reason", reason).update();
        if (!known) {
            Entry pack = find(packId);
            news.add(ModerationNews.Kind.SOUND_REPORT, pack.authorId, pack.name);
        }
    }

    // Ab hier für das Team.

    @Transactional(readOnly = true)
    public List<Entry> pending(long viewer) {
        return db.sql(ENTRY + " WHERE p.state = 'PENDING' ORDER BY p.created_at, p.id LIMIT 50").param("viewer", viewer).query((rs, i) -> entry(rs)).list();
    }

    private static final String REPORTS = " FROM sound_reports r JOIN sound_packs p ON p.id = r.pack_id JOIN users u ON u.id = p.user_id AND u.role IN (:roles)";

    /** @param roles Rollen der Betroffenen, die zählen */
    public long countOpen(List<String> roles) {
        return db.sql("SELECT (SELECT count(*) FROM sound_packs WHERE state = 'PENDING') + (SELECT count(DISTINCT r.pack_id)" + REPORTS + ")")
                .param("roles", roles).query(Long.class).single();
    }

    @Transactional(readOnly = true)
    public List<ReportCase> reports(List<String> roles) {
        return db.sql("SELECT p.id, p.name, min(r.created_at) AS first" + REPORTS + " GROUP BY p.id, p.name ORDER BY first LIMIT 50").param("roles", roles)
                .query((rs, i) -> new ReportCase(rs.getLong(1), rs.getString(2), reporters(rs.getLong(1)))).list();
    }

    private List<Reporter> reporters(long packId) {
        return db.sql("SELECT u.name, r.reason, r.created_at FROM sound_reports r JOIN users u ON u.id = r.reporter_id WHERE r.pack_id = :id "
                        + "ORDER BY r.created_at LIMIT 20").param("id", packId)
                .query((rs, i) -> new Reporter(rs.getString(1), rs.getString(2), Sql.instant(rs, "created_at"))).list();
    }

    public Entry find(long id) {
        return db.sql(ENTRY + " WHERE p.id = :id AND p.state <> 'OWN'").param("viewer", 0).param("id", id).query((rs, i) -> entry(rs)).optional()
                .orElseThrow(SoundGallery::decided);
    }

    private static ApiException decided() {
        return ApiException.notFound("Dieses Pack hat der Spieler inzwischen geändert oder zurückgezogen, oder jemand anderes hat entschieden.");
    }

    /** Sperrt den Verfasser, danach ist der Stand des Packs fest. */
    private Entry require(long id, String state) {
        packs.lock(find(id).authorId);
        return db.sql(ENTRY + " WHERE p.id = :id AND p.state = :state").param("viewer", 0).param("id", id).param("state", state)
                .query((rs, i) -> entry(rs)).optional().orElseThrow(SoundGallery::decided);
    }

    /** Eine neue Fassung ersetzt die alte unter derselben Nummer, so behalten sie alle, die das Pack schon verwenden. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry approve(long id) {
        Entry entry = require(id, "PENDING");
        List<Long> replaced = db.sql("""
                        UPDATE sound_packs g SET name = p.name, description = p.description, content_json = p.content_json, updated_at = now()
                        FROM sound_packs p WHERE p.id = :id AND g.origin_id = p.origin_id AND g.state = 'APPROVED' RETURNING g.id""").param("id", id)
                .query(Long.class).list();
        db.sql(replaced.isEmpty() ? "UPDATE sound_packs SET state = 'APPROVED', updated_at = now() WHERE id = :id" : "DELETE FROM sound_packs WHERE id = :id")
                .param("id", id).update();
        inbox.send(entry.authorId, "Soundpack freigegeben", "Dein Soundpack „" + entry.name + "“ steht jetzt in der Galerie.");
        packs.changed(packs.listeners(replaced));
        return entry;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Entry reject(long id, String reason) {
        Entry entry = require(id, "PENDING");
        db.sql("UPDATE sound_packs SET state = 'REJECTED', reason = :reason, updated_at = now() WHERE id = :id").param("id", id).param("reason", reason).update();
        inbox.send(entry.authorId, "Soundpack nicht freigegeben", "Dein Soundpack „" + entry.name + "“ kommt so nicht in die Galerie. Begründung: " + reason
                + "\n\nFür dich kannst du es weiter verwenden und nach einer Änderung neu einreichen.");
        return entry;
    }

    /** Nimmt ein freigegebenes Pack aus der Galerie, auch bei allen, die es übernommen haben. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry remove(long id, String reason) {
        Entry entry = require(id, "APPROVED");
        Set<Long> users = packs.listeners(List.of(id));
        db.sql("DELETE FROM sound_packs WHERE id = :id").param("id", id).update();
        inbox.send(entry.authorId, "Soundpack aus der Galerie genommen", "Dein Soundpack „" + entry.name + "“ steht nicht mehr in der Galerie. Begründung: " + reason);
        packs.changed(users);
        return entry;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void closeReports(long packId) {
        if (db.sql("DELETE FROM sound_reports WHERE pack_id = :id").param("id", packId).update() == 0) {
            throw ApiException.notFound("Diese Meldungen hat schon jemand bearbeitet.");
        }
    }

    private static final String UPLOADED = "SELECT f.id, f.name, f.user_id, u.name AS owner, x.id AS uploader, x.name AS uploader_name, f.seconds, f.bytes, "
            + SoundFiles.USED + " AS used, coalesce(g.blocked, false) AS blocked, f.created_at FROM sound_files f JOIN users u ON u.id = f.user_id "
            + "LEFT JOIN users x ON x.id = f.uploader_id LEFT JOIN user_graphics g ON g.user_id = x.id WHERE ";

    private static Uploaded uploaded(ResultSet rs) throws SQLException {
        return new Uploaded(rs.getObject("id", UUID.class), rs.getString("name"), rs.getLong("user_id"), rs.getString("owner"),
                Sql.nullableLong(rs, "uploader"), rs.getString("uploader_name"), rs.getDouble("seconds"), rs.getInt("bytes"), rs.getBoolean("used"),
                rs.getBoolean("blocked"), Sql.instant(rs, "created_at"));
    }

    /** Neueste zuerst. @param query Teil des Spielernamens */
    @Transactional(readOnly = true)
    public List<Uploaded> files(String query, int page) {
        return db.sql(UPLOADED + "strpos(lower(u.name), :query) > 0 OR strpos(lower(x.name), :query) > 0 ORDER BY f.created_at DESC, f.id LIMIT :limit OFFSET :offset")
                .param("query", query.trim().toLowerCase()).param("limit", FILE_PAGE).param("offset", (long) FILE_PAGE * page)
                .query((rs, i) -> uploaded(rs)).list();
    }

    public Uploaded file(UUID id) {
        return db.sql(UPLOADED + "f.id = :id").param("id", id).query((rs, i) -> uploaded(rs)).optional().orElseThrow(SoundFiles::gone);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Uploaded deleteFile(UUID id, String reason) {
        long owner = file(id).userId;
        packs.lock(owner);
        Uploaded file = file(id);
        Set<Long> users = packs.listeners(db.sql("SELECT id FROM sound_packs WHERE user_id = :user AND strpos(content_json::text, :file) > 0")
                .param("user", owner).param("file", id.toString()).query(Long.class).list());
        files.purge(owner, id);
        inbox.send(owner, "Ton gelöscht", "Das Team hat deinen Ton „" + file.name + "“ gelöscht, auch aus deinen Soundpacks. Begründung: " + reason);
        if (file.uploaderId != null && file.uploaderId != owner) {
            inbox.send(file.uploaderId, "Ton gelöscht", "Das Team hat den Ton „" + file.name + "“ gelöscht, den du für ein Soundpack von " + file.user
                    + " hochgeladen hast. Begründung: " + reason);
        }
        packs.changed(users);
        return file;
    }

    public Usage usage() {
        return db.sql("SELECT (SELECT count(*) FROM sound_files), (SELECT coalesce(sum(bytes), 0) FROM sound_files), "
                        + "(SELECT count(*) FROM sound_packs WHERE state = 'OWN'), (SELECT count(*) FROM sound_packs WHERE state = 'APPROVED')")
                .query((rs, i) -> new Usage(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4))).single();
    }
}
