package de.leitstellelive.graphics;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Images;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.DesignChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.graphics.ImageStore.Image;
import de.leitstellelive.graphics.ImageStore.Kind;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Grafikpacks und Gestaltung der Wachen eines Spielers. */
@Service
public class GraphicsService {

    /**
     * Eigenes Pack.
     *
     * @param submission Stand der letzten Einreichung: {@code PENDING}, {@code REJECTED} oder nichts
     * @param reason     Begründung einer Ablehnung
     * @param published  steht in der Galerie
     * @param users      so viele Spieler haben es übernommen
     * @param members    dürfen es mit bearbeiten
     */
    public record OwnPack(long id, String name, String description, PackContent content, Instant updatedAt, String submission,
                          String reason, boolean published, int users, List<Member> members) {
    }

    public record Member(long id, String name) {
    }

    /** Pack eines anderen Spielers, an dem man mitarbeitet. @param images alle, die sich darin verwenden lassen */
    public record SharedPack(long id, String name, String description, PackContent content, Instant updatedAt, long authorId, String author,
                             boolean published, List<Member> members, List<Image> images) {
    }

    /** Aus der Galerie übernommenes Pack. */
    public record AdoptedPack(long id, String name, String author, PackContent content) {
    }

    /** Gestaltung einer Wache, leere Felder heißen „wie im Konto“. */
    public record Station(long buildingId, Long packId, UUID icon, UUID banner) {
    }

    /** Alles für das Fenster „Grafikpacks“. @param packId Pack für das ganze Konto */
    public record Overview(List<OwnPack> packs, List<SharedPack> shared, List<AdoptedPack> adopted, List<Image> images, Long packId,
                           List<Station> stations, boolean blocked) {
    }

    public record PackView(long id, PackContent content) {
    }

    /** Gestaltung eines Spielers für die Karte. */
    public record PlayerDesign(long userId, Long packId, List<Station> stations) {
    }

    /** Eigene Gestaltung und die der Verbundsmitglieder. @param packs alle, die darin vorkommen */
    public record Designs(List<PlayerDesign> players, List<PackView> packs) {
    }

    static final int MAX_MEMBERS = 10;

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final Catalog catalog;
    private final TextFilter filter;
    private final ImageStore images;
    private final SharedImages shared;
    private final Memberships memberships;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;

    GraphicsService(JdbcClient db, Json json, GameSettings settings, Catalog catalog, TextFilter filter, ImageStore images,
                    Memberships memberships, InboxService inbox, ApplicationEventPublisher events, SharedImages shared) {
        this.shared = shared;
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.catalog = catalog;
        this.filter = filter;
        this.images = images;
        this.memberships = memberships;
        this.inbox = inbox;
        this.events = events;
    }

    PackContent content(ResultSet rs) throws SQLException {
        return json.read(rs.getString("content_json"), PackContent.class);
    }

    @Transactional(readOnly = true)
    public Overview of(long userId) {
        List<OwnPack> packs = db.sql("""
                        SELECT p.*, s.state AS submission, s.reason AS answer, g.id IS NOT NULL AS published,
                            (SELECT count(*) FROM graphic_adoptions a JOIN users x ON x.id = a.user_id
                                WHERE a.pack_id = g.id AND NOT x.social) AS users
                        FROM graphic_packs p
                        LEFT JOIN graphic_packs s ON s.origin_id = p.id AND s.state IN ('PENDING', 'REJECTED')
                        LEFT JOIN graphic_packs g ON g.origin_id = p.id AND g.state = 'APPROVED'
                        WHERE p.user_id = :user AND p.state = 'OWN' ORDER BY p.id""").param("user", userId)
                .query((rs, i) -> new OwnPack(rs.getLong("id"), rs.getString("name"), rs.getString("description"), content(rs),
                        Sql.instant(rs, "updated_at"), rs.getString("submission"), rs.getString("answer"),
                        rs.getBoolean("published"), rs.getInt("users"), members(rs.getLong("id")))).list();
        List<SharedPack> shared = db.sql("""
                        SELECT p.*, u.name AS author, EXISTS (SELECT 1 FROM graphic_packs g WHERE g.origin_id = p.id AND g.state = 'APPROVED') AS published
                        FROM graphic_pack_members m JOIN graphic_packs p ON p.id = m.pack_id JOIN users u ON u.id = p.user_id
                        WHERE m.user_id = :user AND p.state = 'OWN' ORDER BY m.added_at, p.id""").param("user", userId)
                .query((rs, i) -> new SharedPack(rs.getLong("id"), rs.getString("name"), rs.getString("description"), content(rs),
                        Sql.instant(rs, "updated_at"), rs.getLong("user_id"), rs.getString("author"), rs.getBoolean("published"),
                        members(rs.getLong("id")), images.ofPack(rs.getLong("id")))).list();
        List<AdoptedPack> adopted = db.sql("""
                        SELECT p.id, p.name, u.name AS author, p.content_json FROM graphic_adoptions a
                        JOIN graphic_packs p ON p.id = a.pack_id JOIN users u ON u.id = p.user_id
                        WHERE a.user_id = :user AND p.state = 'APPROVED' ORDER BY a.created_at, p.id""").param("user", userId)
                .query((rs, i) -> new AdoptedPack(rs.getLong("id"), rs.getString("name"), rs.getString("author"), content(rs))).list();
        PlayerDesign own = players(List.of(userId)).get(0);
        return new Overview(packs, shared, adopted, images.ofUser(userId), own.packId, own.stations, blocked(userId));
    }

    private List<Member> members(long packId) {
        return db.sql("SELECT u.id, u.name FROM graphic_pack_members m JOIN users u ON u.id = m.user_id WHERE m.pack_id = :id ORDER BY m.added_at, u.id")
                .param("id", packId).query((rs, i) -> new Member(rs.getLong(1), rs.getString(2))).list();
    }

    /** Hat das Team das Gestalten für dieses Konto gesperrt? Gilt auch für Soundpacks. */
    public boolean blocked(long userId) {
        return db.sql("SELECT blocked FROM user_graphics WHERE user_id = :user").param("user", userId)
                .query(Boolean.class).optional().orElse(false);
    }

    /** Was der Client zum Zeichnen braucht. Leer, wenn die Funktion aus ist. */
    @Transactional(readOnly = true)
    public Designs designs(long userId) {
        if (!settings.getBoolean("feature.graphicPacks")) {
            return new Designs(List.of(), List.of());
        }
        List<PlayerDesign> players = players(memberships.of(userId).map(m -> memberships.memberIds(m.allianceId()))
                .orElse(List.of(userId))).stream().filter(p -> p.packId != null || !p.stations.isEmpty()).toList();
        List<Long> used = players.stream().flatMap(p -> Stream.concat(Stream.ofNullable(p.packId),
                p.stations.stream().map(Station::packId).filter(id -> id != null))).distinct().toList();
        return new Designs(players, used.isEmpty() ? List.of() : db.sql("SELECT id, content_json FROM graphic_packs WHERE id IN (:ids)")
                .param("ids", used).query((rs, i) -> new PackView(rs.getLong("id"), content(rs))).list());
    }

    private List<PlayerDesign> players(List<Long> userIds) {
        Map<Long, List<Station>> stations = new LinkedHashMap<>();
        userIds.forEach(id -> stations.put(id, new ArrayList<>()));
        db.sql("SELECT b.user_id, g.* FROM building_graphics g JOIN buildings b ON b.id = g.building_id WHERE b.user_id IN (:ids) "
                + "ORDER BY g.building_id").param("ids", userIds).query(rs -> {
                    stations.get(rs.getLong("user_id")).add(new Station(rs.getLong("building_id"), Sql.nullableLong(rs, "pack_id"),
                            rs.getObject("icon_id", UUID.class), rs.getObject("banner_id", UUID.class)));
                });
        Map<Long, Long> packs = db.sql("SELECT user_id, pack_id FROM user_graphics WHERE pack_id IS NOT NULL AND user_id IN (:ids)")
                .param("ids", userIds).query((rs, i) -> Map.entry(rs.getLong(1), rs.getLong(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return userIds.stream().map(id -> new PlayerDesign(id, packs.get(id), stations.get(id))).toList();
    }

    /**
     * Ordnet alle Änderungen an Bildern und Packs eines Spielers nacheinander. Gebäude und Packs ({@link #hold}) sperrt
     * man vorher, das Löschen eines Kontos geht genauso vor.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(long userId) {
        if (db.sql("SELECT 1 FROM users WHERE id = :user FOR KEY SHARE").param("user", userId).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Diesen Spieler gibt es nicht mehr.");
        }
        db.sql("INSERT INTO user_graphics (user_id) VALUES (:user) ON CONFLICT DO NOTHING").param("user", userId).update();
        db.sql("SELECT 1 FROM user_graphics WHERE user_id = :user FOR UPDATE").param("user", userId).query(Integer.class).single();
    }

    /** Sperrt und prüft, ob der Spieler gerade gestalten darf. */
    void begin(long userId) {
        requireActive();
        lock(userId);
        if (blocked(userId)) {
            throw ApiException.forbidden("Das Team hat das Gestalten für dein Konto gesperrt.");
        }
    }

    /**
     * Wie {@link #begin} für ein Pack, das einem selbst gehört oder an dem man mitarbeitet. Gesperrt wird der Besitzer, denn ihm
     * gehören auch die Bilder darin.
     *
     * @return Besitzer
     */
    private long beginPack(long userId, long packId) {
        long owner = editable(userId, packId);
        if (owner == userId) {
            begin(userId);
        } else {
            requireActive();
            if (blocked(userId)) {
                throw ApiException.forbidden("Das Team hat das Gestalten für dein Konto gesperrt.");
            }
            lock(owner);
            if (blocked(owner)) {
                throw ApiException.forbidden("Das Team hat das Gestalten für das Konto gesperrt, dem dieses Pack gehört.");
            }
        }
        // Bis zur Sperre kann das Pack gelöscht oder die Mitarbeit beendet worden sein.
        return editable(userId, packId);
    }

    private long editable(long userId, long packId) {
        return db.sql("SELECT user_id FROM graphic_packs p WHERE id = :id AND state = 'OWN' AND (user_id = :user OR EXISTS (SELECT 1 "
                + "FROM graphic_pack_members m WHERE m.pack_id = p.id AND m.user_id = :user))").param("id", packId).param("user", userId)
                .query(Long.class).optional().orElseThrow(() -> ApiException.notFound("Dieses Pack gibt es nicht mehr."));
    }

    /**
     * Hält ein Pack vor der eigenen Sperre fest. Wer es gerade löscht, wartet und kommt danach an die Zeilen aller, die es
     * verwenden. Umgekehrt blockierten sich beide.
     */
    void hold(Long packId) {
        if (packId != null) {
            db.sql("SELECT 1 FROM graphic_packs WHERE id = :id FOR KEY SHARE").param("id", packId).query(Integer.class).optional();
        }
    }

    void requireActive() {
        if (!settings.getBoolean("feature.graphicPacks")) {
            throw ApiException.conflict("Grafikpacks sind gerade abgeschaltet.");
        }
    }

    /** @param packId Pack, für das ein Mitarbeiter hochlädt, sonst {@code null} */
    @Transactional
    public UUID upload(long userId, Long packId, Kind kind, String name, Images.Encoded image) {
        long owner = userId;
        if (packId == null) {
            begin(userId);
        } else {
            owner = beginPack(userId, packId);
        }
        filter.requireClean(name);
        return images.add(owner, owner == userId ? null : packId, userId, kind, name, image);
    }

    /**
     * Kopiert ein Bild aus der Bildersuche zu den eigenen. So bleibt es, auch wenn der andere seines löscht.
     *
     * @param packId Pack eines anderen, für das ein Mitarbeiter es holt, sonst {@code null}
     */
    @Transactional
    public UUID take(long userId, Long packId, UUID id) {
        if (packId == null) {
            begin(userId);
        }
        long owner = packId == null ? userId : beginPack(userId, packId);
        Long pack = owner == userId ? null : packId;
        return shared.known(owner, pack, id).orElseGet(() -> shared.copy(id, owner, pack, userId));
    }

    @Transactional
    public void share(long userId, UUID id, String name) {
        begin(userId);
        if (name != null) {
            filter.requireClean(name);
        }
        shared.offer(userId, id, name);
    }

    @Transactional
    public void unshare(long userId, UUID id) {
        lock(userId);
        shared.withdraw(userId, id);
    }

    @Transactional
    public void deleteImage(long userId, UUID id) {
        lock(userId);
        images.deleteUnused(userId, id);
    }

    @Transactional
    public long create(long userId, String name) {
        begin(userId);
        filter.requireClean(name);
        long max = settings.getLong("graphics.maxPacks");
        if (db.sql("SELECT count(*) FROM graphic_packs WHERE user_id = :user AND state = 'OWN'").param("user", userId)
                .query(Long.class).single() >= max) {
            throw ApiException.conflict("Mehr als " + max + " eigene Packs sind nicht möglich.");
        }
        return db.sql("INSERT INTO graphic_packs (user_id, state, name, content_json) VALUES (:user, 'OWN', :name, :content::jsonb) RETURNING id")
                .param("user", userId).param("name", name).param("content", json.write(PackContent.empty())).query(Long.class).single();
    }

    /** @param base Stand, auf dem die Änderung beruht, {@code null} überschreibt jeden */
    @Transactional
    public void save(long userId, long packId, String name, String description, PackContent content, Instant base) {
        long owner = beginPack(userId, packId);
        if (base != null && !base.equals(db.sql("SELECT updated_at FROM graphic_packs WHERE id = :id").param("id", packId)
                .query((rs, i) -> Sql.instant(rs, "updated_at")).single())) {
            throw ApiException.conflict("Jemand anderes hat dieses Pack gerade gespeichert. Bitte versuch es noch einmal.");
        }
        filter.requireClean(name, description);
        PackContent checked = content.checked(
                catalog.vehicleTypes().stream().map(Catalog.VehicleType::key).collect(Collectors.toSet()),
                catalog.equipmentTypes().stream().filter(t -> t.kind() != Catalog.EquipmentKind.MODULE).map(Catalog.EquipmentType::key)
                        .collect(Collectors.toSet()),
                catalog.buildingTypes().stream().map(Catalog.BuildingType::key).collect(Collectors.toSet()),
                owner == userId ? images.known(userId) : images.knownOf(packId), new PackContent.Limits(settings.getLong("graphics.maxLights"), settings.getLong("graphics.maxRotors"), settings.getLong("graphics.maxFrames")));
        db.sql("UPDATE graphic_packs SET name = :name, description = :description, content_json = :content::jsonb, updated_at = now() "
                        + "WHERE id = :id").param("id", packId).param("name", name).param("description", description)
                .param("content", json.write(checked)).update();
        events.publishEvent(new DesignChanged(owner));
        members(packId).forEach(m -> events.publishEvent(new DesignChanged(m.id)));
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
        db.sql("INSERT INTO graphic_pack_members (pack_id, user_id) VALUES (:pack, :user)").param("pack", packId).param("user", member.id).update();
        inbox.send(member.id, "Mitarbeit an einem Grafikpack", db.sql("SELECT u.name || ' hat dich zum Grafikpack „' || p.name || '“ hinzugefügt. "
                + "Du findest es unter „Einstellungen“ → „Grafikpacks“ → „Meine Packs“, kannst es dort mit bearbeiten und für dich verwenden. "
                + "Möchtest du das nicht, verlässt du es dort wieder.' FROM graphic_packs p JOIN users u ON u.id = p.user_id WHERE p.id = :id")
                .param("id", packId).query(String.class).single());
        events.publishEvent(new DesignChanged(member.id));
    }

    /** Entfernen kann der Besitzer, sich selbst nimmt jeder heraus. Danach verwendet der Spieler das Pack auch nicht mehr. */
    @Transactional
    public void removeMember(long userId, long packId, long memberId) {
        if (userId != memberId) {
            requireOwn(userId, packId);
        }
        if (members(packId).stream().noneMatch(m -> m.id == memberId)) {
            throw ApiException.notFound("Dieser Spieler arbeitet nicht mehr an dem Pack.");
        }
        hold(packId);
        lock(memberId);
        if (db.sql("DELETE FROM graphic_pack_members WHERE pack_id = :pack AND user_id = :user").param("pack", packId)
                .param("user", memberId).update() == 0) {
            throw ApiException.notFound("Dieser Spieler arbeitet nicht mehr an dem Pack.");
        }
        db.sql("UPDATE user_graphics SET pack_id = NULL WHERE user_id = :user AND pack_id = :pack").param("user", memberId)
                .param("pack", packId).update();
        db.sql("UPDATE building_graphics SET pack_id = NULL WHERE pack_id = :pack AND building_id IN (SELECT id FROM buildings WHERE user_id = :user)")
                .param("user", memberId).param("pack", packId).update();
        events.publishEvent(new DesignChanged(memberId));
    }

    /** Nimmt auch die Fassung in der Galerie mit. */
    @Transactional
    public void delete(long userId, long packId) {
        lock(userId);
        requireOwn(userId, packId);
        boolean shared = db.sql("SELECT EXISTS (SELECT 1 FROM graphic_packs p JOIN graphic_adoptions a ON a.pack_id = p.id "
                + "WHERE p.origin_id = :id) OR EXISTS (SELECT 1 FROM graphic_pack_members WHERE pack_id = :id)").param("id", packId).query(Boolean.class).single();
        db.sql("DELETE FROM graphic_packs WHERE id = :id").param("id", packId).update();
        events.publishEvent(new DesignChanged(shared ? null : userId));
    }

    void requireOwn(long userId, long packId) {
        if (db.sql("SELECT 1 FROM graphic_packs WHERE id = :id AND user_id = :user AND state = 'OWN'").param("id", packId)
                .param("user", userId).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Dieses Pack gibt es nicht mehr.");
        }
    }

    /** Eigenes Pack, eines, an dem man mitarbeitet, oder ein übernommenes. */
    private void requireUsable(long userId, Long packId) {
        if (packId != null && db.sql("""
                        SELECT 1 FROM graphic_packs p WHERE p.id = :id AND (p.state = 'OWN' AND (p.user_id = :user OR EXISTS (SELECT 1
                            FROM graphic_pack_members m WHERE m.pack_id = p.id AND m.user_id = :user)) OR p.state = 'APPROVED'
                            AND EXISTS (SELECT 1 FROM graphic_adoptions a WHERE a.pack_id = p.id AND a.user_id = :user))""")
                .param("id", packId).param("user", userId).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Dieses Pack kannst du nicht verwenden. Übernimm es zuerst aus der Galerie.");
        }
    }

    /** @param packId Pack für das ganze Konto, {@code null} = die mitgelieferten Grafiken */
    @Transactional
    public void choose(long userId, Long packId) {
        requireActive();
        hold(packId);
        lock(userId);
        requireUsable(userId, packId);
        db.sql("UPDATE user_graphics SET pack_id = :pack WHERE user_id = :user").param("pack", packId, Types.BIGINT)
                .param("user", userId).update();
        events.publishEvent(new DesignChanged(userId));
    }

    /** Nimmt allen Wachen ihr eigenes Pack. Eigene Symbole und Banner bleiben. */
    @Transactional
    public void align(long userId) {
        requireActive();
        String own = "building_id IN (SELECT id FROM buildings WHERE user_id = :user)";
        db.sql("SELECT id FROM graphic_packs WHERE id IN (SELECT pack_id FROM building_graphics WHERE " + own + ") ORDER BY id FOR KEY SHARE")
                .param("user", userId).query(Long.class).list();
        lock(userId);
        db.sql("DELETE FROM building_graphics WHERE icon_id IS NULL AND banner_id IS NULL AND " + own).param("user", userId).update();
        db.sql("UPDATE building_graphics SET pack_id = NULL WHERE pack_id IS NOT NULL AND " + own).param("user", userId).update();
        events.publishEvent(new DesignChanged(userId));
    }

    @Transactional
    public void design(long userId, Station station) {
        requireActive();
        if (db.sql("SELECT 1 FROM buildings WHERE id = :id AND user_id = :user FOR KEY SHARE").param("id", station.buildingId)
                .param("user", userId).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Diese Wache gehört dir nicht.");
        }
        hold(station.packId);
        begin(userId);
        requireUsable(userId, station.packId);
        requireImage(userId, station.icon, Kind.ICON);
        requireImage(userId, station.banner, Kind.BANNER);
        if (station.packId == null && station.icon == null && station.banner == null) {
            db.sql("DELETE FROM building_graphics WHERE building_id = :id").param("id", station.buildingId).update();
        } else {
            db.sql("""
                            INSERT INTO building_graphics (building_id, pack_id, icon_id, banner_id) VALUES (:id, :pack, :icon, :banner)
                            ON CONFLICT (building_id) DO UPDATE SET pack_id = :pack, icon_id = :icon, banner_id = :banner""")
                    .param("id", station.buildingId).param("pack", station.packId, Types.BIGINT)
                    .param("icon", station.icon, Types.OTHER).param("banner", station.banner, Types.OTHER).update();
        }
        events.publishEvent(new DesignChanged(userId));
    }

    private void requireImage(long userId, UUID image, Kind kind) {
        if (image != null && db.sql("SELECT 1 FROM graphic_images WHERE id = :id AND user_id = :user AND kind = :kind")
                .param("id", image).param("user", userId).param("kind", kind.name()).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Dieses Bild gibt es nicht mehr.");
        }
    }
}
