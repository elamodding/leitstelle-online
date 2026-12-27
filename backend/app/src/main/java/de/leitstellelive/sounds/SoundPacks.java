package de.leitstellelive.sounds;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.SoundsChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.graphics.GraphicsService;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.sounds.SoundFiles.SoundFile;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Soundpacks eines Spielers. Aufgebaut wie die Grafikpacks, zu hören sind sie nur für den, der sie auswählt. */
@Service
public class SoundPacks {

    /**
     * Eigenes Pack.
     *
     * @param submission Stand der letzten Einreichung: {@code PENDING}, {@code REJECTED} oder nichts
     * @param reason     Begründung einer Ablehnung
     * @param users      so viele Spieler haben es übernommen
     */
    public record OwnPack(long id, String name, String description, SoundContent content, Instant updatedAt, String submission, String reason,
                          boolean published, int users, List<Member> members) {
    }

    public record Member(long id, String name) {
    }

    /** Pack eines anderen Spielers, an dem man mitarbeitet. @param files alle, die sich darin verwenden lassen */
    public record SharedPack(long id, String name, String description, SoundContent content, Instant updatedAt, long authorId, String author,
                             List<Member> members, List<SoundFile> files) {
    }

    /** Aus der Galerie übernommen. */
    public record AdoptedPack(long id, String name, String author, SoundContent content) {
    }

    /** Alles für das Fenster „Soundpacks“. @param packId gewähltes Pack */
    public record Overview(List<OwnPack> packs, List<SharedPack> shared, List<AdoptedPack> adopted, List<SoundFile> files, Long packId, boolean blocked) {
    }

    /** Was gerade zu hören ist. Leer mit den Tönen des Spiels. */
    public record Active(Long packId, SoundContent content) {
    }

    static final int MAX_MEMBERS = 10;

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final Catalog catalog;
    private final TextFilter filter;
    private final SoundFiles files;
    private final GraphicsService graphics;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;

    SoundPacks(JdbcClient db, Json json, GameSettings settings, Catalog catalog, TextFilter filter, SoundFiles files, GraphicsService graphics,
               InboxService inbox, ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.catalog = catalog;
        this.filter = filter;
        this.files = files;
        this.graphics = graphics;
        this.inbox = inbox;
        this.events = events;
    }

    SoundContent content(ResultSet rs) throws SQLException {
        return json.read(rs.getString("content_json"), SoundContent.class);
    }

    @Transactional(readOnly = true)
    public Overview of(long userId) {
        List<OwnPack> packs = db.sql("""
                        SELECT p.*, s.state AS submission, s.reason AS answer, g.id IS NOT NULL AS published,
                            (SELECT count(*) FROM sound_adoptions a JOIN users x ON x.id = a.user_id WHERE a.pack_id = g.id AND NOT x.social) AS users
                        FROM sound_packs p
                        LEFT JOIN sound_packs s ON s.origin_id = p.id AND s.state IN ('PENDING', 'REJECTED')
                        LEFT JOIN sound_packs g ON g.origin_id = p.id AND g.state = 'APPROVED'
                        WHERE p.user_id = :user AND p.state = 'OWN' ORDER BY p.id""").param("user", userId)
                .query((rs, i) -> new OwnPack(rs.getLong("id"), rs.getString("name"), rs.getString("description"), content(rs),
                        Sql.instant(rs, "updated_at"), rs.getString("submission"), rs.getString("answer"), rs.getBoolean("published"),
                        rs.getInt("users"), members(rs.getLong("id")))).list();
        List<SharedPack> shared = db.sql("""
                        SELECT p.*, u.name AS author FROM sound_pack_members m JOIN sound_packs p ON p.id = m.pack_id JOIN users u ON u.id = p.user_id
                        WHERE m.user_id = :user AND p.state = 'OWN' ORDER BY m.added_at, p.id""").param("user", userId)
                .query((rs, i) -> new SharedPack(rs.getLong("id"), rs.getString("name"), rs.getString("description"), content(rs),
                        Sql.instant(rs, "updated_at"), rs.getLong("user_id"), rs.getString("author"), members(rs.getLong("id")),
                        files.ofPack(rs.getLong("id")))).list();
        List<AdoptedPack> adopted = db.sql("""
                        SELECT p.id, p.name, u.name AS author, p.content_json FROM sound_adoptions a JOIN sound_packs p ON p.id = a.pack_id
                        JOIN users u ON u.id = p.user_id WHERE a.user_id = :user AND p.state = 'APPROVED' ORDER BY a.created_at, p.id""")
                .param("user", userId).query((rs, i) -> new AdoptedPack(rs.getLong("id"), rs.getString("name"), rs.getString("author"), content(rs))).list();
        return new Overview(packs, shared, adopted, files.ofUser(userId), chosen(userId), graphics.blocked(userId));
    }

    private Long chosen(long userId) {
        return db.sql("SELECT pack_id FROM user_sounds WHERE user_id = :user AND pack_id IS NOT NULL").param("user", userId).query(Long.class)
                .optional().orElse(null);
    }

    @Transactional(readOnly = true)
    public Active active(long userId) {
        if (!settings.getBoolean("feature.soundPacks")) {
            return new Active(null, SoundContent.empty());
        }
        return db.sql("SELECT p.id, p.content_json FROM user_sounds u JOIN sound_packs p ON p.id = u.pack_id WHERE u.user_id = :user").param("user", userId)
                .query((rs, i) -> new Active(rs.getLong("id"), content(rs))).optional().orElse(new Active(null, SoundContent.empty()));
    }

    private List<Member> members(long packId) {
        return db.sql("SELECT u.id, u.name FROM sound_pack_members m JOIN users u ON u.id = m.user_id WHERE m.pack_id = :id ORDER BY m.added_at, u.id")
                .param("id", packId).query((rs, i) -> new Member(rs.getLong(1), rs.getString(2))).list();
    }

    /** Alle, die dieses Pack gerade hören. Vor dem Löschen fragen. */
    Set<Long> listeners(Collection<Long> packs) {
        if (packs.isEmpty()) {
            return Set.of();
        }
        // Wer eines dieser Packs gerade auswählt, wartet, sonst erführe er nichts davon.
        db.sql("SELECT 1 FROM sound_packs WHERE id IN (:packs) ORDER BY id FOR UPDATE").param("packs", packs).query(Integer.class).list();
        return new HashSet<>(db.sql("SELECT user_id FROM user_sounds WHERE pack_id IN (:packs)").param("packs", packs)
                .query(Long.class).list());
    }

    /** Ordnet alle Änderungen an Tönen und Packs eines Spielers nacheinander. Packs hält man vorher mit {@link #hold} fest. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(long userId) {
        if (db.sql("SELECT 1 FROM users WHERE id = :user FOR KEY SHARE").param("user", userId).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Diesen Spieler gibt es nicht mehr.");
        }
        db.sql("INSERT INTO user_sounds (user_id) VALUES (:user) ON CONFLICT DO NOTHING").param("user", userId).update();
        db.sql("SELECT 1 FROM user_sounds WHERE user_id = :user FOR UPDATE").param("user", userId).query(Integer.class).single();
    }

    void begin(long userId) {
        requireActive();
        lock(userId);
        requireAllowed(userId, "Das Team hat das Gestalten für dein Konto gesperrt.");
    }

    private void requireAllowed(long userId, String message) {
        if (graphics.blocked(userId)) {
            throw ApiException.forbidden(message);
        }
    }

    /** Wie {@link #begin} für ein Pack, das einem gehört oder an dem man mitarbeitet. @return Besitzer, dem auch die Töne gehören */
    private long beginPack(long userId, long packId) {
        long owner = editable(userId, packId);
        begin(owner == userId ? userId : requireHelper(userId, owner));
        // Bis zur Sperre kann das Pack gelöscht oder die Mitarbeit beendet worden sein.
        return editable(userId, packId);
    }

    private long requireHelper(long userId, long owner) {
        requireAllowed(userId, "Das Team hat das Gestalten für dein Konto gesperrt.");
        requireAllowed(owner, "Das Team hat das Gestalten für das Konto gesperrt, dem dieses Pack gehört.");
        return owner;
    }

    private long editable(long userId, long packId) {
        return db.sql("SELECT user_id FROM sound_packs p WHERE id = :id AND state = 'OWN' AND (user_id = :user OR EXISTS (SELECT 1 "
                + "FROM sound_pack_members m WHERE m.pack_id = p.id AND m.user_id = :user))").param("id", packId).param("user", userId)
                .query(Long.class).optional().orElseThrow(SoundPacks::gone);
    }

    static ApiException gone() {
        return ApiException.notFound("Dieses Pack gibt es nicht mehr.");
    }

    /** Hält ein Pack vor der eigenen Sperre fest, sonst blockiert man sich mit dem, der es gerade löscht. */
    void hold(Long packId) {
        if (packId != null) {
            db.sql("SELECT 1 FROM sound_packs WHERE id = :id FOR KEY SHARE").param("id", packId).query(Integer.class).optional();
        }
    }

    void requireActive() {
        if (!settings.getBoolean("feature.soundPacks")) {
            throw ApiException.conflict("Soundpacks sind gerade abgeschaltet.");
        }
    }

    /** @param packId Pack, für das ein Mitarbeiter hochlädt, sonst {@code null} */
    @Transactional
    public UUID upload(long userId, Long packId, String name, Wave wave) {
        long owner = userId;
        if (packId == null) {
            begin(userId);
        } else {
            owner = beginPack(userId, packId);
        }
        filter.requireClean(name);
        return files.add(owner, owner == userId ? null : packId, userId, name, wave);
    }

    @Transactional
    public void deleteFile(long userId, UUID id) {
        lock(userId);
        files.deleteUnused(userId, id);
    }

    @Transactional
    public long create(long userId, String name) {
        begin(userId);
        filter.requireClean(name);
        long max = settings.getLong("sounds.maxPacks");
        if (db.sql("SELECT count(*) FROM sound_packs WHERE user_id = :user AND state = 'OWN'").param("user", userId).query(Long.class).single() >= max) {
            throw ApiException.conflict("Mehr als " + max + " eigene Packs sind nicht möglich.");
        }
        long id = db.sql("INSERT INTO sound_packs (user_id, state, name, content_json) VALUES (:user, 'OWN', :name, :content::jsonb) RETURNING id")
                .param("user", userId).param("name", name).param("content", json.write(SoundContent.empty())).query(Long.class).single();
        // Wer sich ein Pack baut, will es auch hören. Ein schon gewähltes bleibt.
        db.sql("UPDATE user_sounds SET pack_id = :pack WHERE user_id = :user AND pack_id IS NULL").param("pack", id).param("user", userId).update();
        return id;
    }

    /** @param base Stand, auf dem die Änderung beruht, {@code null} überschreibt jeden */
    @Transactional
    public void save(long userId, long packId, String name, String description, SoundContent content, Instant base) {
        long owner = beginPack(userId, packId);
        if (base != null && !base.equals(db.sql("SELECT updated_at FROM sound_packs WHERE id = :id").param("id", packId)
                .query((rs, i) -> Sql.instant(rs, "updated_at")).single())) {
            throw ApiException.conflict("Jemand anderes hat dieses Pack gerade gespeichert. Bitte versuch es noch einmal.");
        }
        filter.requireClean(name, description);
        SoundContent checked = content.checked(Organization.keys(), catalog.vehicleTypes().stream().map(Catalog.VehicleType::key).collect(Collectors.toSet()),
                owner == userId ? files.known(userId) : files.knownOf(packId));
        db.sql("UPDATE sound_packs SET name = :name, description = :description, content_json = :content::jsonb, updated_at = clock_timestamp() WHERE id = :id")
                .param("id", packId).param("name", name).param("description", description).param("content", json.write(checked)).update();
        changed(listeners(List.of(packId)));
    }

    void changed(Set<Long> users) {
        if (!users.isEmpty()) {
            events.publishEvent(new SoundsChanged(Set.copyOf(users)));
        }
    }

    /** Lässt einen weiteren Spieler das Pack mit bearbeiten und verwenden. */
    @Transactional
    public void invite(long userId, long packId, String name) {
        begin(userId);
        requireOwn(userId, packId);
        Member member = db.sql("SELECT id, name FROM users WHERE lower(name) = lower(:name) AND session_owner_id IS NULL").param("name", name)
                .query((rs, i) -> new Member(rs.getLong(1), rs.getString(2))).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Spieler gibt es nicht."));
        List<Member> members = members(packId);
        if (member.id == userId || members.contains(member)) {
            throw ApiException.conflict(member.id == userId ? "Das Pack gehört dir schon." : member.name + " arbeitet schon mit.");
        }
        if (members.size() >= MAX_MEMBERS) {
            throw ApiException.conflict("Mehr als " + MAX_MEMBERS + " Mitarbeiter sind je Pack nicht möglich.");
        }
        db.sql("INSERT INTO sound_pack_members (pack_id, user_id) VALUES (:pack, :user)").param("pack", packId).param("user", member.id).update();
        inbox.send(member.id, "Mitarbeit an einem Soundpack", db.sql("SELECT u.name || ' hat dich zum Soundpack „' || p.name || '“ hinzugefügt. "
                + "Du findest es unter „Einstellungen“ → „Soundpacks“ → „Meine Packs“, kannst es dort mit bearbeiten und für dich verwenden. "
                + "Möchtest du das nicht, verlässt du es dort wieder.' FROM sound_packs p JOIN users u ON u.id = p.user_id WHERE p.id = :id")
                .param("id", packId).query(String.class).single());
    }

    /** Entfernen kann der Besitzer, sich selbst nimmt jeder heraus. Danach hört der Spieler das Pack auch nicht mehr. */
    @Transactional
    public void removeMember(long userId, long packId, long memberId) {
        if (userId != memberId) {
            requireOwn(userId, packId);
        }
        hold(packId);
        lock(memberId);
        if (db.sql("DELETE FROM sound_pack_members WHERE pack_id = :pack AND user_id = :user").param("pack", packId).param("user", memberId).update() == 0) {
            throw ApiException.notFound("Dieser Spieler arbeitet nicht mehr an dem Pack.");
        }
        db.sql("UPDATE user_sounds SET pack_id = NULL WHERE user_id = :user AND pack_id = :pack").param("user", memberId).param("pack", packId).update();
        changed(Set.of(memberId));
    }

    /** Nimmt auch die Fassung in der Galerie mit. */
    @Transactional
    public void delete(long userId, long packId) {
        lock(userId);
        requireOwn(userId, packId);
        Set<Long> users = listeners(db.sql("SELECT id FROM sound_packs WHERE id = :id OR origin_id = :id").param("id", packId).query(Long.class).list());
        db.sql("DELETE FROM sound_packs WHERE id = :id").param("id", packId).update();
        changed(users);
    }

    void requireOwn(long userId, long packId) {
        if (db.sql("SELECT 1 FROM sound_packs WHERE id = :id AND user_id = :user AND state = 'OWN'").param("id", packId).param("user", userId)
                .query(Integer.class).optional().isEmpty()) {
            throw gone();
        }
    }

    /** @param packId eigenes Pack, eines, an dem man mitarbeitet, oder ein übernommenes. {@code null} = die Töne des Spiels */
    @Transactional
    public void choose(long userId, Long packId) {
        requireActive();
        hold(packId);
        lock(userId);
        if (packId != null && db.sql("""
                        SELECT 1 FROM sound_packs p WHERE p.id = :id AND (p.state = 'OWN' AND (p.user_id = :user OR EXISTS (SELECT 1
                            FROM sound_pack_members m WHERE m.pack_id = p.id AND m.user_id = :user)) OR p.state = 'APPROVED'
                            AND EXISTS (SELECT 1 FROM sound_adoptions a WHERE a.pack_id = p.id AND a.user_id = :user))""")
                .param("id", packId).param("user", userId).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Dieses Pack kannst du nicht verwenden. Übernimm es zuerst aus der Galerie.");
        }
        use(userId, packId);
    }

    /** Das Pack gilt für den ganzen Spieler, bei jeder Wache und bei allen Fahrzeugen. Unter der Sperre aufrufen. */
    void use(long userId, Long packId) {
        db.sql("UPDATE user_sounds SET pack_id = :pack WHERE user_id = :user").param("pack", packId, Types.BIGINT).param("user", userId).update();
        changed(Set.of(userId));
    }
}
