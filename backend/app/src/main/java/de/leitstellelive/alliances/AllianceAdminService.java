package de.leitstellelive.alliances;

import de.leitstellelive.users.Role;
import de.leitstellelive.alliances.AllianceService.Member;
import de.leitstellelive.alliances.AllianceService.Profile;
import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceBuildingChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Eingriffe des Teams in Verbünde. Rechte und Audit-Log übernimmt der Aufrufer im Paket {@code admin}. */
@Service
public class AllianceAdminService {

    /** @param activeMembers Mitglieder, die in den letzten sieben Tagen im Spiel waren */
    public record Row(long id, String name, String tag, String leader, int members, int activeMembers, long treasury,
                      int taxPercent, int openMissions, Instant createdAt) {
    }

    public record Detail(long id, String name, String tag, String description, String rules, String notice,
                         long treasury, int taxPercent, Instant createdAt, List<Member> members,
                         List<Building> buildings, List<TreasuryService.Entry> transactions, List<Rank> ranks, String color,
                         String motto, String welcome, boolean applications, UUID logo, UUID banner) {
    }

    private final JdbcClient db;
    private final AllianceService alliances;
    private final AllianceRanks ranks;
    private final Memberships memberships;
    private final TreasuryService treasury;
    private final AllianceAds ads;
    private final AllianceProjects projects;
    private final BuildingService buildings;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;

    AllianceAdminService(JdbcClient db, AllianceService alliances, AllianceRanks ranks, Memberships memberships, TreasuryService treasury, AllianceAds ads, AllianceProjects projects,
                         BuildingService buildings, GameSettings settings, ApplicationEventPublisher events) {
        this.db = db;
        this.alliances = alliances;
        this.ranks = ranks;
        this.memberships = memberships;
        this.treasury = treasury;
        this.ads = ads;
        this.projects = projects;
        this.buildings = buildings;
        this.settings = settings;
        this.events = events;
    }

    public enum Filter {
        ALL("true"), ACTIVE("x.active > 0"), ASLEEP("x.active = 0"), ALONE("x.members = 1"), BUSY("x.missions > 0"), NEW("x.created_at > now() - interval '7 days'");

        private final String condition;

        Filter(String condition) {
            this.condition = condition;
        }
    }

    public enum Sort {
        MEMBERS("x.members"), NAME("lower(x.name)"), TAG("lower(x.tag)"), ACTIVE("x.active"), TREASURY("x.treasury"), TAX("x.tax_percent"), MISSIONS("x.missions"), CREATED("x.created_at");

        private final String column;

        Sort(String column) {
            this.column = column;
        }
    }

    private static final String MATCHES = """
            FROM (SELECT a.id, a.name, a.tag, a.treasury, a.tax_percent, a.created_at,
                    (SELECT u.name FROM alliance_members m JOIN users u ON u.id = m.user_id WHERE m.alliance_id = a.id AND m.leader) AS leader,
                    (SELECT count(*) FROM alliance_members m WHERE m.alliance_id = a.id) AS members,
                    (SELECT count(*) FROM alliance_members m JOIN users u ON u.id = m.user_id
                     WHERE m.alliance_id = a.id AND u.last_seen > now() - interval '7 days') AS active,
                    (SELECT count(*) FROM missions x WHERE x.alliance_id = a.id AND x.state = 'OPEN') AS missions
                FROM alliances a WHERE strpos(lower(a.name || ' ' || a.tag || ' ' || a.id), :query) > 0) x""";

    /** Zahl der Treffer je Auswahl. */
    public Map<Filter, Long> counts(String query) {
        String columns = Arrays.stream(Filter.values()).map(f -> "count(*) FILTER (WHERE " + f.condition + ")").collect(Collectors.joining(", "));
        return db.sql("SELECT " + columns + " " + MATCHES).param("query", query.trim().toLowerCase()).query((rs, i) -> {
            Map<Filter, Long> counts = new EnumMap<>(Filter.class);
            for (Filter filter : Filter.values()) {
                counts.put(filter, rs.getLong(filter.ordinal() + 1));
            }
            return counts;
        }).single();
    }

    public List<Row> list(String query, int page, Filter filter, Sort sort, boolean ascending) {
        return db.sql("SELECT x.* " + MATCHES + " WHERE " + filter.condition + " ORDER BY " + sort.column + (ascending ? " ASC" : " DESC") + ", x.id LIMIT 50 OFFSET :offset")
                .param("query", query.trim().toLowerCase()).param("offset", page * 50)
                .query((rs, i) -> new Row(rs.getLong("id"), rs.getString("name"), rs.getString("tag"),
                        rs.getString("leader"), rs.getInt("members"), rs.getInt("active"), rs.getLong("treasury"),
                        rs.getInt("tax_percent"), rs.getInt("missions"), Sql.instant(rs, "created_at"))).list();
    }

    @Transactional(readOnly = true)
    public Optional<Detail> find(long id) {
        List<Member> members = db.sql("SELECT u.id, u.name, m.joined_at, u.last_seen, u.rank_points, u.role, " + Rank.COLUMNS + " FROM alliance_members m "
                        + "JOIN users u ON u.id = m.user_id JOIN alliance_ranks k ON k.id = m.rank_id WHERE m.alliance_id = :id ORDER BY k.position, lower(u.name)")
                .param("id", id).query((rs, i) -> new Member(rs.getLong(1), rs.getString(2),
                        Rank.read(rs), Sql.instant(rs, "joined_at"), Sql.instant(rs, "last_seen"),
                        rs.getLong("rank_points"), Role.visible(rs.getString("role"), true))).list();
        return db.sql("SELECT a.*, " + AllianceService.IMAGES + " FROM alliances a WHERE a.id = :id").param("id", id).query((rs, i) -> new Detail(id,
                rs.getString("name"), rs.getString("tag"), rs.getString("description"), rs.getString("rules"),
                rs.getString("notice"), rs.getLong("treasury"), rs.getInt("tax_percent"),
                Sql.instant(rs, "created_at"), members, buildings.ofAlliance(id),
                treasury.statementOf(id, Long.MAX_VALUE), ranks.of(id), rs.getString("color"), rs.getString("motto"),
                rs.getString("welcome"), rs.getBoolean("applications"), rs.getObject("logo", UUID.class),
                rs.getObject("banner", UUID.class))).optional();
    }

    @Transactional
    public long create(String name, String tag, String description, long leaderId) {
        requireFree(leaderId);
        long id;
        try {
            id = db.sql("INSERT INTO alliances (name, tag, description, created_by) "
                            + "VALUES (:name, :tag, :description, :user) RETURNING id")
                    .param("name", name.trim()).param("tag", tag.trim()).param("description", description.trim())
                    .param("user", leaderId).query(Long.class).single();
        } catch (DuplicateKeyException e) {
            throw AllianceService.taken();
        }
        ranks.createDefaults(id);
        alliances.addMember(id, leaderId, Rank.Kind.LEADER);
        return id;
    }

    @Transactional
    public void update(long id, Profile p, String notice) {
        lock(id);
        try {
            alliances.store(id, p);
            db.sql("UPDATE alliances SET notice = :notice WHERE id = :id").param("notice", notice.trim()).param("id", id).update();
        } catch (DuplicateKeyException e) {
            throw AllianceService.taken();
        }
        alliances.touch(id);
    }

    /** Nimmt einen Spieler auf. Einen bisherigen Verbund verlässt er dabei. */
    @Transactional
    public void addMember(long id, long userId) {
        Long previous = memberships.of(userId).map(Membership::allianceId).orElse(null);
        if (previous != null && previous == id) {
            throw ApiException.conflict("Der Spieler gehört diesem Verbund schon an.");
        }
        // Beide Verbünde in fester Reihenfolge sperren.
        Set<Long> locks = new TreeSet<>(Set.of(id));
        if (previous != null) {
            locks.add(previous);
        }
        locks.forEach(this::lock);
        if (previous != null) {
            leave(userId, previous);
        }
        alliances.addMember(id, userId, Rank.Kind.MEMBER);
    }

    @Transactional
    public void removeMember(long userId) {
        long id = memberships.require(userId).allianceId();
        lock(id);
        leave(userId, id);
    }

    private void leave(long userId, long id) {
        if (member(id, userId).rank().leads()) {
            throw ApiException.conflict("Der Spieler leitet seinen Verbund. Übertrage zuerst die Leitung oder löse "
                    + "den Verbund auf.");
        }
        alliances.removeMembers(id, Set.of(userId), false);
        alliances.touch(id);
    }

    /** Mit dem obersten bekommt die bisherige Leitung den nächsten darunter. */
    @Transactional
    public void setRank(long userId, long rankId) {
        long id = memberships.require(userId).allianceId();
        lock(id);
        Membership member = member(id, userId);
        Rank rank = ranks.find(id, rankId);
        if (member.rank().id() == rankId) {
            return;
        }
        if (member.rank().leads()) {
            throw ApiException.conflict("Übertrage die Leitung, indem du sie einem anderen Mitglied gibst.");
        }
        if (rank.leads()) {
            db.sql("UPDATE alliance_members SET rank_id = :rank, leader = false WHERE alliance_id = :id AND leader")
                    .param("rank", ranks.second(id).id()).param("id", id).update();
        }
        alliances.storeRank(userId, rank);
        alliances.touch(id);
    }

    @Transactional
    public void setRanks(long id, AllianceRanks.Request request) {
        lock(id);
        ranks.store(id, request);
    }

    @Transactional
    public void book(long id, long amount, String reason) {
        lock(id);
        treasury.bookByTeam(id, amount, reason);
    }

    @Transactional
    public void setTax(long id, int percent) {
        lock(id);
        db.sql("UPDATE alliances SET tax_percent = :percent WHERE id = :id").param("percent", percent)
                .param("id", id).update();
        alliances.touch(id);
    }

    @Transactional
    public void dissolve(long id) {
        lock(id);
        alliances.dissolveLocked(id);
    }

    /**
     * Überführt Mitglieder, Kasse und Gebäude von {@code source} nach {@code target} und löst {@code source} auf.
     * Dessen Großlagen enden, freigegebene Einsätze gehen an ihre Besitzer zurück.
     */
    @Transactional
    public void merge(long target, long source) {
        if (target == source) {
            throw ApiException.badRequest("Wähle zwei verschiedene Verbünde.");
        }
        new TreeSet<>(Set.of(target, source)).forEach(this::lock);
        List<Long> moving = memberships.memberIds(source);
        if (memberships.memberIds(target).size() + moving.size() > settings.getLong("alliance.maxMembers")) {
            throw ApiException.conflict("Zusammen hätten die Verbünde zu viele Mitglieder.");
        }
        // Transporte halten die Mitgliedschaft fest. Ohne diese Sperre könnten sich beide gegenseitig blockieren.
        db.sql("SELECT user_id FROM alliance_members WHERE alliance_id = :id ORDER BY user_id FOR UPDATE")
                .param("id", source).query(Long.class).list();
        buildings.requireNoArrivals(source);
        List<Long> taken = db.sql("UPDATE buildings SET alliance_id = :target WHERE alliance_id = :source RETURNING id")
                .param("target", target).param("source", source).query(Long.class).list();
        db.sql("UPDATE clinic_groups SET alliance_id = :target WHERE alliance_id = :source").param("target", target).param("source", source).update();
        String name = db.sql("SELECT name FROM alliances WHERE id = :id").param("id", source).query(String.class)
                .single();
        // Erst auflösen, denn dabei folgen die Einsatzsperren. Die Kassen kommen wie überall zuletzt.
        projects.merge(target, source);
        long amount = ads.close(source) + projects.close(source) + alliances.dissolveLocked(source);
        // Wer nur mit seinem Verbund umzieht, bekommt kein Startpaket.
        moving.forEach(userId -> db.sql("INSERT INTO alliance_starters (alliance_id, user_id, amount) VALUES (:alliance, :user, 0) ON CONFLICT DO NOTHING")
                .param("alliance", target).param("user", userId).update());
        moving.forEach(userId -> alliances.addMember(target, userId, Rank.Kind.MEMBER));
        if (amount > 0) {
            treasury.bookByTeam(target, amount, "Zusammenlegung mit " + name);
        }
        alliances.touch(target);
        taken.forEach(id -> events.publishEvent(new AllianceBuildingChanged(target, id)));
    }

    private void lock(long id) {
        memberships.lockAlliance(id);
        db.sql("SELECT id FROM alliances WHERE id = :id").param("id", id).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Verbund nicht gefunden."));
    }

    private Membership member(long id, long userId) {
        return memberships.of(userId).filter(m -> m.allianceId() == id)
                .orElseThrow(() -> ApiException.conflict("Der Spieler hat den Verbund gerade gewechselt."));
    }

    private void requireFree(long userId) {
        if (memberships.of(userId).isPresent()) {
            throw ApiException.conflict("Der Spieler gehört schon einem Verbund an.");
        }
    }
}
