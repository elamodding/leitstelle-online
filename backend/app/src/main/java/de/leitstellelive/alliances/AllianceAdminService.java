package de.leitstellelive.alliances;

import de.leitstellelive.users.Role;
import de.leitstellelive.alliances.AllianceService.Member;
import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceBuildingChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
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
                         List<Building> buildings, List<TreasuryService.Entry> transactions) {
    }

    public record Profile(String name, String tag, String description, String rules, String notice) {
    }

    private final JdbcClient db;
    private final AllianceService alliances;
    private final Memberships memberships;
    private final TreasuryService treasury;
    private final AllianceAds ads;
    private final BuildingService buildings;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;

    AllianceAdminService(JdbcClient db, AllianceService alliances, Memberships memberships, TreasuryService treasury, AllianceAds ads,
                         BuildingService buildings, GameSettings settings, ApplicationEventPublisher events) {
        this.db = db;
        this.alliances = alliances;
        this.memberships = memberships;
        this.treasury = treasury;
        this.ads = ads;
        this.buildings = buildings;
        this.settings = settings;
        this.events = events;
    }

    public List<Row> list(String query, int page) {
        return db.sql("""
                        SELECT a.id, a.name, a.tag, a.treasury, a.tax_percent, a.created_at,
                               (SELECT u.name FROM alliance_members m JOIN users u ON u.id = m.user_id
                                WHERE m.alliance_id = a.id AND m.rank = 'LEADER') AS leader,
                               (SELECT count(*) FROM alliance_members m WHERE m.alliance_id = a.id) AS members,
                               (SELECT count(*) FROM alliance_members m JOIN users u ON u.id = m.user_id
                                WHERE m.alliance_id = a.id AND u.last_seen > now() - interval '7 days') AS active,
                               (SELECT count(*) FROM missions x WHERE x.alliance_id = a.id AND x.state = 'OPEN') AS missions
                        FROM alliances a WHERE strpos(lower(a.name || ' ' || a.tag || ' ' || a.id), :query) > 0
                        ORDER BY members DESC, a.id LIMIT 50 OFFSET :offset""")
                .param("query", query.trim().toLowerCase()).param("offset", page * 50)
                .query((rs, i) -> new Row(rs.getLong("id"), rs.getString("name"), rs.getString("tag"),
                        rs.getString("leader"), rs.getInt("members"), rs.getInt("active"), rs.getLong("treasury"),
                        rs.getInt("tax_percent"), rs.getInt("missions"), Sql.instant(rs, "created_at"))).list();
    }

    @Transactional(readOnly = true)
    public Optional<Detail> find(long id) {
        List<Member> members = db.sql("SELECT u.id, u.name, m.rank, m.joined_at, u.last_seen, u.rank_points, u.role FROM alliance_members m "
                        + "JOIN users u ON u.id = m.user_id WHERE m.alliance_id = :id ORDER BY lower(u.name)")
                .param("id", id).query((rs, i) -> new Member(rs.getLong(1), rs.getString(2),
                        Rank.valueOf(rs.getString(3)), Sql.instant(rs, "joined_at"), Sql.instant(rs, "last_seen"),
                        rs.getLong(6), Role.visible(rs.getString(7), true)))
                .list().stream().sorted(Comparator.comparing(Member::rank)).toList();
        return db.sql("SELECT * FROM alliances WHERE id = :id").param("id", id).query((rs, i) -> new Detail(id,
                rs.getString("name"), rs.getString("tag"), rs.getString("description"), rs.getString("rules"),
                rs.getString("notice"), rs.getLong("treasury"), rs.getInt("tax_percent"),
                Sql.instant(rs, "created_at"), members, buildings.ofAlliance(id),
                treasury.statementOf(id, Long.MAX_VALUE))).optional();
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
        alliances.addMember(id, leaderId, Rank.LEADER);
        return id;
    }

    @Transactional
    public void update(long id, Profile p) {
        lock(id);
        try {
            db.sql("UPDATE alliances SET name = :name, tag = :tag, description = :description, rules = :rules, "
                            + "notice = :notice WHERE id = :id")
                    .params(Map.of("name", p.name.trim(), "tag", p.tag.trim(), "description", p.description.trim(),
                            "rules", p.rules.trim(), "notice", p.notice.trim(), "id", id)).update();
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
        alliances.addMember(id, userId, Rank.MEMBER);
    }

    @Transactional
    public void removeMember(long userId) {
        long id = memberships.require(userId).allianceId();
        lock(id);
        leave(userId, id);
    }

    private void leave(long userId, long id) {
        if (member(id, userId).rank() == Rank.LEADER) {
            throw ApiException.conflict("Der Spieler leitet seinen Verbund. Übertrage zuerst die Leitung oder löse "
                    + "den Verbund auf.");
        }
        alliances.removeMembers(id, Set.of(userId), false);
        alliances.touch(id);
    }

    /** Mit {@link Rank#LEADER} wird die bisherige Leitung zur Co-Leitung. */
    @Transactional
    public void setRank(long userId, Rank rank) {
        long id = memberships.require(userId).allianceId();
        lock(id);
        Membership member = member(id, userId);
        if (member.rank() == rank) {
            return;
        }
        if (member.rank() == Rank.LEADER) {
            throw ApiException.conflict("Übertrage die Leitung, indem du sie einem anderen Mitglied gibst.");
        }
        if (rank == Rank.LEADER) {
            db.sql("UPDATE alliance_members SET rank = 'CO_LEADER' WHERE alliance_id = :id AND rank = 'LEADER'")
                    .param("id", id).update();
        }
        alliances.storeRank(userId, rank);
        alliances.touch(id);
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
        String name = db.sql("SELECT name FROM alliances WHERE id = :id").param("id", source).query(String.class)
                .single();
        // Erst auflösen, denn dabei folgen die Einsatzsperren. Die Kassen kommen wie überall zuletzt.
        long amount = ads.close(source) + alliances.dissolveLocked(source);
        moving.forEach(userId -> alliances.addMember(target, userId, Rank.MEMBER));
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
