package de.leitstellelive.alliances;

import de.leitstellelive.users.Role;
import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.core.GameEvents.AllianceMembersRemoved;
import de.leitstellelive.core.GameEvents.AllianceRequestsChanged;
import de.leitstellelive.core.GameEvents.MembershipChanged;
import de.leitstellelive.core.GameEvents.SchoolsChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.users.InboxService;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Verbünde: gründen, bewerben, einladen, Ränge, Austritt und Auflösung. */
@Service
public class AllianceService {

    public enum Kind { APPLICATION, INVITATION }

    /** Eintrag in der Verbundssuche. */
    public record Summary(long id, String name, String tag, String description, int members, int taxPercent,
                          String leader, String color, String motto,
                          boolean applications, UUID logo, UUID banner) {
    }

    /**
     * @param rankPoints Punkte für den Rang als Spieler, {@code rank} ist der Rang im Verbund
     * @param staff      Rang im Team, {@code null} bei Spielern oder wenn ihn niemand sehen soll
     */
    public record Member(long id, String name, Rank rank, Instant joinedAt, Instant lastSeen, long rankPoints, Role staff) {
    }

    /** Bewerbung oder Einladung aus Sicht des Verbunds. */
    public record Request(long userId, String name, Kind kind, String message, Instant createdAt) {
    }

    /** Bewerbung oder Einladung aus Sicht des Spielers. */
    public record OwnRequest(long allianceId, String name, String tag, Kind kind, Instant createdAt) {
    }

    /** Angaben, die der Verbund über sich macht. Leere Felder (außer den ersten drei) ändern nichts. */
    public record Profile(String name, String tag, String description, String rules, String color, String motto, String welcome,
                          Boolean applications) {
    }

    /**
     * Der eigene Verbund.
     *
     * @param rights           Rechte des Spielers, der ihn abruft
     * @param requests         offene Bewerbungen und Einladungen, leer ohne das Recht dazu
     * @param majorAvailableAt frühester Zeitpunkt für die nächste Großlage, fehlt ohne Wartezeit
     * @param ranks            alle Ränge des Verbunds, von oben nach unten
     * @param welcome          geht neuen Mitgliedern ins Postfach
     * @param applications     ob sich Spieler bewerben können
     * @param event            laufendes Verbandsevent, fehlt ohne
     */
    public record View(long id, long version, String name, String tag, String description, String rules, String notice,
                       long treasury, int taxPercent, Instant createdAt, Rank rank, List<Right> rights,
                       List<Member> members, List<Request> requests, Instant majorAvailableAt, List<Rank> ranks,
                       String color, String motto, String welcome, boolean applications, UUID logo, UUID banner, AllianceEventStore.Event event) {
    }

    /** Nummern von Logo und Banner, {@code null} ohne. */
    static final String IMAGES = "(SELECT i.id FROM alliance_images i WHERE i.alliance_id = a.id AND i.kind = 'LOGO') AS logo, "
            + "(SELECT i.id FROM alliance_images i WHERE i.alliance_id = a.id AND i.kind = 'BANNER') AS banner";
    private static final String SUMMARY = """
            SELECT a.id, a.name, a.tag, a.description, a.tax_percent,
                   (SELECT count(*) FROM alliance_members m WHERE m.alliance_id = a.id) AS members,
                   (SELECT u.name FROM alliance_members m JOIN users u ON u.id = m.user_id
                    WHERE m.alliance_id = a.id AND m.leader) AS leader,
                   a.color, a.motto, a.applications, %s
            FROM alliances a
            """.formatted(IMAGES);
    private static final int MAX_APPLICATIONS = 5;
    /** Erster Schlüssel der Datenbanksperre je Bewerber, der zweite ist die Nummer des Spielers. */
    private static final int APPLICATION_LOCK = 6;

    private final JdbcClient db;
    private final Memberships memberships;
    private final AllianceRanks ranks;
    private final InboxService inbox;
    private final EconomyService economy;
    private final BuildingService buildings;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;
    private final AllianceEventStore alliedEvents;

    AllianceService(JdbcClient db, Memberships memberships, AllianceRanks ranks, InboxService inbox, EconomyService economy, BuildingService buildings,
                    GameSettings settings, ApplicationEventPublisher events, AllianceEventStore alliedEvents) {
        this.alliedEvents = alliedEvents;
        this.db = db;
        this.memberships = memberships;
        this.ranks = ranks;
        this.inbox = inbox;
        this.economy = economy;
        this.buildings = buildings;
        this.settings = settings;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public Optional<View> view(long userId) {
        Membership me = memberships.of(userId).orElse(null);
        if (me == null) {
            return Optional.empty();
        }
        boolean tags = settings.getBoolean("feature.staffTags");
        List<Member> members = db.sql("SELECT u.id, u.name, m.joined_at, u.last_seen, u.rank_points, u.role, " + Rank.COLUMNS + " FROM alliance_members m "
                        + "JOIN users u ON u.id = m.user_id JOIN alliance_ranks k ON k.id = m.rank_id WHERE m.alliance_id = :id ORDER BY k.position, lower(u.name)")
                .param("id", me.allianceId()).query((rs, i) -> new Member(rs.getLong(1), rs.getString(2),
                        Rank.read(rs), Sql.instant(rs, "joined_at"), Sql.instant(rs, "last_seen"),
                        rs.getLong("rank_points"), Role.visible(rs.getString("role"), tags))).list();
        List<Request> requests = !me.rank().has(Right.MEMBERS) ? List.of()
                : db.sql("SELECT u.id, u.name, r.kind, r.message, r.created_at FROM alliance_requests r "
                                + "JOIN users u ON u.id = r.user_id WHERE r.alliance_id = :id ORDER BY r.created_at")
                        .param("id", me.allianceId()).query((rs, i) -> new Request(rs.getLong(1), rs.getString(2),
                                Kind.valueOf(rs.getString(3)), rs.getString(4), Sql.instant(rs, "created_at")))
                        .list();
        return db.sql("SELECT a.*, " + IMAGES + " FROM alliances a WHERE a.id = :id").param("id", me.allianceId())
                .query((rs, i) -> new View(rs.getLong("id"), rs.getLong("version"), rs.getString("name"),
                        rs.getString("tag"), rs.getString("description"), rs.getString("rules"),
                        rs.getString("notice"), rs.getLong("treasury"), rs.getInt("tax_percent"),
                        Sql.instant(rs, "created_at"), me.rank(), me.rank().rights(), members, requests,
                        majorAvailableAt(me.allianceId()).orElse(null), ranks.of(me.allianceId()), rs.getString("color"),
                        rs.getString("motto"), rs.getString("welcome"), rs.getBoolean("applications"), rs.getObject("logo", UUID.class),
                        rs.getObject("banner", UUID.class), alliedEvents.running(me.allianceId()).map(AllianceEventStore.Event::forMembers).orElse(null))).optional();
    }

    /** Leer, wenn sofort eine Großlage gestartet werden darf. */
    public Optional<Instant> majorAvailableAt(long allianceId) {
        return db.sql("SELECT max(created_at) AS last FROM missions WHERE alliance_id = :id AND major "
                        + "AND special IS NULL AND NOT disguised")
                .param("id", allianceId).query((rs, i) -> Optional.ofNullable(Sql.instant(rs, "last"))).single()
                .map(last -> last.plus(Duration.ofMinutes(settings.getLong("alliance.majorCooldownMinutes"))))
                .filter(next -> next.isAfter(Sql.now()));
    }

    /** Suche nach Name oder Kürzel, ohne Suchtext die größten Verbünde. */
    public List<Summary> search(String query) {
        String pattern = query.trim().toLowerCase().replaceAll("([\\\\%_])", "\\\\$1");
        return db.sql(SUMMARY + """
                        WHERE lower(a.name) LIKE '%' || :query || '%' OR lower(a.tag) LIKE :query || '%'
                        ORDER BY members DESC, a.id LIMIT 30""").param("query", pattern)
                .query(AllianceService::summary).list();
    }

    public Summary summary(long id) {
        return db.sql(SUMMARY + "WHERE a.id = :id").param("id", id).query(AllianceService::summary).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Verbund gibt es nicht mehr."));
    }

    private static Summary summary(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Summary(rs.getLong("id"), rs.getString("name"), rs.getString("tag"), rs.getString("description"),
                rs.getInt("members"), rs.getInt("tax_percent"), rs.getString("leader"), rs.getString("color"), rs.getString("motto"),
                rs.getBoolean("applications"), rs.getObject("logo", UUID.class), rs.getObject("banner", UUID.class));
    }

    /** Eigene Bewerbungen und Einladungen. */
    public List<OwnRequest> requestsOf(long userId) {
        return db.sql("SELECT a.id, a.name, a.tag, r.kind, r.created_at FROM alliance_requests r "
                        + "JOIN alliances a ON a.id = r.alliance_id WHERE r.user_id = :user ORDER BY r.created_at")
                .param("user", userId).query((rs, i) -> new OwnRequest(rs.getLong(1), rs.getString(2),
                        rs.getString(3), Kind.valueOf(rs.getString(4)), Sql.instant(rs, "created_at"))).list();
    }

    @Transactional
    public void found(long userId, String name, String tag, String description) {
        requireNoAlliance(userId);
        economy.book(userId, -settings.getLong("alliance.foundingCost"), "Gründung: " + name.trim(), "alliance", null);
        buildings.requireFirstVehicleAffordable(userId);
        long id;
        try {
            id = db.sql("INSERT INTO alliances (name, tag, description, created_by) "
                            + "VALUES (:name, :tag, :description, :user) RETURNING id")
                    .param("name", name.trim()).param("tag", tag.trim()).param("description", description.trim())
                    .param("user", userId).query(Long.class).single();
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        ranks.createDefaults(id);
        addMember(id, userId, Rank.Kind.LEADER);
    }

    /** @param text Bewerbungstext */
    @Transactional
    public void apply(long userId, long allianceId, String text) {
        requireNoAlliance(userId);
        // Gleichzeitige Bewerbungen desselben Spielers nacheinander, sonst überschreiten sie die Höchstzahl.
        db.sql("SELECT pg_advisory_xact_lock(:space, CAST(:id AS int))").param("space", APPLICATION_LOCK)
                .param("id", userId).query((rs, i) -> i).list();
        if (!db.sql("SELECT applications FROM alliances WHERE id = :id FOR KEY SHARE").param("id", allianceId).query(Boolean.class)
                .optional().orElseThrow(() -> ApiException.notFound("Diesen Verbund gibt es nicht mehr."))) {
            throw ApiException.conflict("Dieser Verbund nimmt gerade keine Bewerbungen an.");
        }
        if (requestsOf(userId).stream().filter(r -> r.kind() == Kind.APPLICATION).count() >= MAX_APPLICATIONS) {
            throw ApiException.conflict("Du kannst höchstens " + MAX_APPLICATIONS + " Bewerbungen offen haben.");
        }
        if (!addRequest(allianceId, userId, Kind.APPLICATION, text)) {
            throw ApiException.conflict("Es gibt schon eine Bewerbung oder Einladung für diesen Verbund.");
        }
    }

    @Transactional
    public void invite(long userId, String name) {
        long allianceId = memberships.holdWith(userId, Right.MEMBERS).allianceId();
        long target = db.sql("SELECT id FROM users WHERE lower(name) = lower(:name)").param("name", name.trim())
                .query(Long.class).optional().orElseThrow(() -> ApiException.notFound("Diesen Spieler gibt es nicht."));
        requireOrdinary(target);
        if (memberships.of(target).isPresent()) {
            throw ApiException.conflict("Dieser Spieler gehört schon einem Verbund an.");
        }
        if (!addRequest(allianceId, target, Kind.INVITATION, "")) {
            throw ApiException.conflict("Es gibt schon eine Bewerbung oder Einladung für diesen Spieler.");
        }
    }

    private boolean addRequest(long allianceId, long userId, Kind kind, String text) {
        boolean added = db.sql("INSERT INTO alliance_requests (alliance_id, user_id, kind, message) "
                        + "VALUES (:alliance, :user, :kind, :message) ON CONFLICT DO NOTHING")
                .param("alliance", allianceId).param("user", userId).param("kind", kind.name())
                .param("message", text.trim()).update() == 1;
        requestChanged(allianceId, userId);
        return added;
    }

    private void requestChanged(long allianceId, long userId) {
        touch(allianceId);
        events.publishEvent(new AllianceRequestsChanged(userId));
    }

    /** Nimmt die Bewerbung eines Spielers an. */
    @Transactional
    public void accept(long userId, long applicant) {
        long allianceId = memberships.require(userId).allianceId();
        memberships.lockAlliance(allianceId);
        requireStill(memberships.holdWith(userId, Right.MEMBERS), allianceId);
        requireRequest(allianceId, applicant, Kind.APPLICATION);
        addMember(allianceId, applicant, Rank.Kind.MEMBER);
    }

    /** Folgt einer Einladung. */
    @Transactional
    public void join(long userId, long allianceId) {
        requireNoAlliance(userId);
        memberships.lockAlliance(allianceId);
        requireRequest(allianceId, userId, Kind.INVITATION);
        addMember(allianceId, userId, Rank.Kind.MEMBER);
    }

    private void requireRequest(long allianceId, long userId, Kind kind) {
        db.sql("SELECT user_id FROM alliance_requests WHERE alliance_id = :alliance AND user_id = :user "
                        + "AND kind = :kind")
                .param("alliance", allianceId).param("user", userId).param("kind", kind.name()).query(Long.class)
                .optional().orElseThrow(() -> ApiException.notFound(kind == Kind.APPLICATION
                        ? "Diese Bewerbung gibt es nicht mehr." : "Diese Einladung gibt es nicht mehr."));
    }

    private void requireOrdinary(long userId) {
        if (db.sql("SELECT social FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Social-Media-Accounts gehören keinem Verbund an.");
        }
    }

    /** Wer zum Social-Media-Account wird, verlässt seinen Verbund, und offene Bewerbungen und Einladungen verfallen. */
    @Transactional
    public void leaveForSocial(long userId) {
        memberships.of(userId).ifPresent(m -> {
            memberships.lockAlliance(m.allianceId());
            if (memberships.of(userId).map(now -> now.rank().leads()).orElse(false)) {
                throw ApiException.conflict("Dieser Account leitet einen Verbund. Übertrage zuerst die Leitung oder löse den Verbund auf.");
            }
            removeMembers(m.allianceId(), Set.of(userId), false);
            touch(m.allianceId());
        });
        db.sql("SELECT alliance_id FROM alliance_requests WHERE user_id = :user ORDER BY alliance_id").param("user", userId)
                .query(Long.class).list().forEach(alliance -> deleteRequest(alliance, userId));
    }

    void addMember(long allianceId, long userId, Rank.Kind kind) {
        if (db.sql("SELECT practice_json IS NOT NULL FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("In der Übungsstadt gibt es keinen Verbund. Zuerst muss die Übung beendet sein.");
        }
        requireOrdinary(userId);
        if (memberships.memberIds(allianceId).size() >= settings.getLong("alliance.maxMembers")) {
            throw ApiException.conflict("Der Verbund ist voll.");
        }
        int added = db.sql("INSERT INTO alliance_members (alliance_id, user_id, rank_id, leader) VALUES (:alliance, :user, :rank, :leader) "
                        + "ON CONFLICT DO NOTHING")
                .param("alliance", allianceId).param("user", userId).param("rank", ranks.of(allianceId, kind).id())
                .param("leader", kind == Rank.Kind.LEADER).update();
        if (added == 0) {
            throw ApiException.conflict("Der Spieler gehört inzwischen einem Verbund an.");
        }
        // Mit dem Beitritt sind alle anderen Bewerbungen und Einladungen hinfällig.
        Set<Long> changed = new TreeSet<>(db.sql("DELETE FROM alliance_requests WHERE user_id = :user "
                + "RETURNING alliance_id").param("user", userId).query(Long.class).list());
        changed.add(allianceId);
        changed.forEach(this::touch);
        events.publishEvent(new MembershipChanged(userId));
        events.publishEvent(new SchoolsChanged(allianceId));
        if (kind != Rank.Kind.LEADER) {
            db.sql("SELECT name, welcome FROM alliances WHERE id = :id AND welcome <> ''").param("id", allianceId)
                    .query((rs, i) -> List.of(rs.getString(1), rs.getString(2))).optional()
                    .ifPresent(a -> inbox.send(userId, "Willkommen im Verbund " + a.get(0), a.get(1)));
        }
    }

    /** Der Spieler zieht seine Bewerbung zurück oder lehnt eine Einladung ab. */
    @Transactional
    public void withdraw(long userId, long allianceId) {
        deleteRequest(allianceId, userId);
    }

    /** Der Verbund lehnt eine Bewerbung ab oder zieht eine Einladung zurück. */
    @Transactional
    public void reject(long userId, long applicant) {
        deleteRequest(memberships.holdWith(userId, Right.MEMBERS).allianceId(), applicant);
    }

    private void deleteRequest(long allianceId, long userId) {
        if (db.sql("DELETE FROM alliance_requests WHERE alliance_id = :alliance AND user_id = :user")
                .param("alliance", allianceId).param("user", userId).update() > 0) {
            requestChanged(allianceId, userId);
        }
    }

    /** Was nicht mitkommt, bleibt, wie es ist. */
    void store(long allianceId, Profile p) {
        if (p.color != null) {
            AllianceRanks.requireColor(p.color);
        }
        db.sql("UPDATE alliances SET name = :name, tag = :tag, description = :description, rules = coalesce(:rules, rules), "
                        + "color = coalesce(:color, color), motto = coalesce(:motto, motto), welcome = coalesce(:welcome, welcome), "
                        + "applications = coalesce(:applications, applications) WHERE id = :id")
                .param("name", p.name.trim()).param("tag", p.tag.trim()).param("description", p.description.trim())
                .param("rules", trim(p.rules), Types.VARCHAR).param("color", p.color, Types.VARCHAR)
                .param("motto", trim(p.motto), Types.VARCHAR).param("welcome", trim(p.welcome), Types.VARCHAR)
                .param("applications", p.applications, Types.BOOLEAN).param("id", allianceId).update();
    }

    private static String trim(String text) {
        return text == null ? null : text.trim();
    }

    @Transactional
    public void updateProfile(long userId, Profile profile) {
        long allianceId = memberships.holdWith(userId, Right.PROFILE).allianceId();
        try {
            store(allianceId, profile);
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        touch(allianceId);
    }

    @Transactional
    public void setNotice(long userId, String notice) {
        long allianceId = memberships.holdWith(userId, Right.NOTICE).allianceId();
        db.sql("UPDATE alliances SET notice = :notice WHERE id = :id").param("notice", notice.trim())
                .param("id", allianceId).update();
        touch(allianceId);
    }

    /** Vergibt einen Rang. Mit dem obersten übergibt die Leitung ihr Amt und bekommt selbst den nächsten darunter. */
    @Transactional
    public void setRank(long userId, long target, long rankId) {
        long allianceId = memberships.require(userId).allianceId();
        memberships.lockAlliance(allianceId);
        Membership me = requireStill(memberships.require(userId, Right.RANKS), allianceId);
        Membership other = memberIn(allianceId, target);
        if (userId == target) {
            throw ApiException.badRequest("Den eigenen Rang kannst du nicht ändern.");
        }
        Rank rank = ranks.find(allianceId, rankId);
        if (rank.leads()) {
            if (!me.rank().leads()) {
                throw ApiException.forbidden("Nur die Leitung kann ihr Amt übergeben.");
            }
            storeRank(userId, ranks.second(allianceId));
        } else if (!me.rank().above(other.rank()) || !me.rank().above(rank)) {
            throw ApiException.forbidden("Das geht nur bei Rängen unter deinem eigenen.");
        }
        storeRank(target, rank);
        touch(allianceId);
    }

    void storeRank(long userId, Rank rank) {
        db.sql("UPDATE alliance_members SET rank_id = :rank, leader = :leader WHERE user_id = :user").param("rank", rank.id()).param("leader", rank.leads())
                .param("user", userId).update();
    }

    /** Austritt ({@code target} ist der Spieler selbst) oder Ausschluss eines Mitglieds. */
    @Transactional
    public void remove(long userId, long target) {
        long allianceId = memberships.require(userId).allianceId();
        memberships.lockAlliance(allianceId);
        Membership me = requireStill(memberships.require(userId), allianceId);
        if (userId == target) {
            if (me.rank().leads()) {
                throw ApiException.conflict("Übergib zuerst die Leitung oder löse den Verbund auf.");
            }
        } else if (!Memberships.check(me, Right.MEMBERS).rank().above(memberIn(allianceId, target).rank())) {
            throw ApiException.forbidden("Das geht nur bei Rängen unter deinem eigenen.");
        }
        removeMembers(allianceId, Set.of(target), false);
        touch(allianceId);
    }

    /** Löst den Verbund auf. Kasse, Gebäude und Chat gehen verloren. */
    @Transactional
    public void dissolve(long userId) {
        long allianceId = memberships.require(userId).allianceId();
        memberships.lockAlliance(allianceId);
        if (!requireStill(memberships.require(userId), allianceId).rank().leads()) {
            throw ApiException.forbidden("Nur die Leitung kann den Verbund auflösen.");
        }
        dissolveLocked(allianceId);
    }

    /**
     * Der Verbund muss mit {@link Memberships#lockAlliance} gesperrt sein.
     *
     * @return letzter Stand der Kasse, einschließlich gerade noch eingegangener Abgaben
     */
    long dissolveLocked(long allianceId) {
        List<Long> applicants = db.sql("SELECT user_id FROM alliance_requests WHERE alliance_id = :id")
                .param("id", allianceId).query(Long.class).list();
        db.sql("DELETE FROM alliance_requests WHERE alliance_id = :id").param("id", allianceId).update();
        db.sql("DELETE FROM chat_messages c WHERE c.alliance_id = :id "
                + "AND NOT EXISTS (SELECT 1 FROM chat_reports r WHERE r.message_id = c.id)")
                .param("id", allianceId).update();
        removeMembers(allianceId, Set.copyOf(memberships.memberIds(allianceId)), true);
        // Vor dem Verbund, denn die Einsätze verweisen auf beide.
        db.sql("DELETE FROM alliance_events WHERE alliance_id = :id").param("id", allianceId).update();
        long treasury = db.sql("DELETE FROM alliances WHERE id = :id RETURNING treasury").param("id", allianceId)
                .query(Long.class).single();
        applicants.forEach(id -> events.publishEvent(new AllianceRequestsChanged(id)));
        return treasury;
    }

    void removeMembers(long allianceId, Set<Long> userIds, boolean dissolved) {
        db.sql("DELETE FROM alliance_members WHERE alliance_id = :alliance AND user_id IN (:users)")
                .param("alliance", allianceId).param("users", userIds).update();
        events.publishEvent(new AllianceMembersRemoved(allianceId, userIds, dissolved));
        userIds.forEach(id -> events.publishEvent(new MembershipChanged(id)));
        if (!dissolved) {
            // Mit ihnen gehen ihre Schulen und offenen Lehrgänge.
            events.publishEvent(new SchoolsChanged(allianceId));
        }
    }

    private Membership memberIn(long allianceId, long userId) {
        return memberships.of(userId).filter(m -> m.allianceId() == allianceId)
                .orElseThrow(() -> ApiException.notFound("Dieses Mitglied gibt es nicht."));
    }

    /** Zwischen dem Lesen und dem Sperren des Verbunds kann der Spieler ihn gewechselt haben. */
    private static Membership requireStill(Membership member, long allianceId) {
        if (member.allianceId() != allianceId) {
            throw Memberships.noAlliance();
        }
        return member;
    }

    private void requireNoAlliance(long userId) {
        requireOrdinary(userId);
        if (memberships.of(userId).isPresent()) {
            throw ApiException.conflict("Du gehörst schon einem Verbund an.");
        }
    }

    void touch(long allianceId) {
        db.sql("UPDATE alliances SET version = version + 1 WHERE id = :id").param("id", allianceId).update();
        events.publishEvent(new AllianceChanged(allianceId));
    }

    static ApiException taken() {
        return ApiException.conflict("Name oder Kürzel ist bereits vergeben.");
    }
}
