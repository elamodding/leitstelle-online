package de.leitstellelive.admin;

import de.leitstellelive.aao.AaoSharing;
import de.leitstellelive.core.GameEvents.AaoChanged;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.forum.ForumWriter;
import de.leitstellelive.missions.GlobalMissions;
import de.leitstellelive.alliances.AllianceAdminService;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Rank;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionDeleted;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.ProfileChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.missions.MissionView;
import de.leitstellelive.staff.PersonnelRepository.Member;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.users.ExternalLogins;
import de.leitstellelive.users.LoginLog;
import de.leitstellelive.users.Role;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleTrade;
import java.time.Instant;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Spielersuche, Detailansicht und Änderungen am Konto. */
@Service
public class PlayerService {

    public record Row(long id, String name, String email, Role role, long credits, long rankPoints, String alliance, int buildings,
                      int vehicles, Instant createdAt, Instant lastSeen, Instant bannedUntil, boolean social, boolean online) {
    }

    /**
     * @param secondFactor eine Authenticator-App ist eingerichtet
     * @param password     das Konto hat ein Passwort
     * @param logins       Anbieter, mit denen es sich anmelden kann
     * @param social       Social-Media-Account: unbegrenzt Geld, kein Verbund, zählt in keiner Statistik
     */
    public record Account(long id, String name, String email, Role role, long credits, long rankPoints,
                          Instant createdAt, Instant lastSeen, Instant bannedUntil,
                          String banReason, Instant mutedUntil, String notes, boolean secondFactor,
                          boolean emailVerified, boolean password, List<String> logins, boolean social) {
    }

    public record AllianceRef(long id, String name, String tag, Rank rank) {
    }

    /** Anderes Konto mit gleicher IP-Adresse, ein Hinweis auf Mehrfachkonten. */
    public record Related(long id, String name, Instant bannedUntil, List<String> ips) {
    }

    public record Detail(Account account, AllianceRef alliance, List<Building> buildings, List<Vehicle> vehicles,
                         List<Member> personnel, List<MissionView> missions,
                         List<EconomyService.Entry> transactions, List<LoginLog.Entry> logins,
                         List<Related> related, List<ModerationService.Warning> warnings, boolean online) {
    }

    private static final int PAGE = 50;

    private final JdbcClient db;
    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final PersonnelService personnel;
    private final MissionService missions;
    private final GlobalMissions globals;
    private final EconomyService economy;
    private final LoginLog logins;
    private final ExternalLogins external;
    private final Memberships memberships;
    private final AllianceAdminService alliances;
    private final BoosterService boosters;
    private final VehicleTrade trade;
    private final ApplicationEventPublisher events;
    /** Fehlt in den Befehlen der Konsole, dort ist niemand verbunden. */
    private final ObjectProvider<Presence> presence;

    private final ForumWriter forum;

    PlayerService(JdbcClient db, BuildingService buildings, VehicleRepository vehicles, PersonnelService personnel,
                  MissionService missions, GlobalMissions globals, EconomyService economy, LoginLog logins,
                  ExternalLogins external, Memberships memberships,
                  AllianceAdminService alliances, BoosterService boosters, VehicleTrade trade, ApplicationEventPublisher events, ObjectProvider<Presence> presence,
                  ForumWriter forum) {
        this.forum = forum;
        this.presence = presence;
        this.db = db;
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.personnel = personnel;
        this.missions = missions;
        this.globals = globals;
        this.economy = economy;
        this.logins = logins;
        this.external = external;
        this.memberships = memberships;
        this.alliances = alliances;
        this.boosters = boosters;
        this.trade = trade;
        this.events = events;
    }

    /** @param query Teil von Name oder E-Mail-Adresse, genaue Nummer oder IP-Adresse */
    enum Filter {
        ALL("true"), ONLINE("u.id = ANY (:online)"), ACTIVE("u.last_seen > now() - interval '7 days'"), AWAY("coalesce(u.last_seen, u.created_at) < now() - interval '30 days'"),
        NEW("u.created_at > now() - interval '7 days'"), TEAM("u.role <> 'PLAYER'"), BANNED("u.banned_until > now()"), MUTED("u.muted_until > now()"),
        WARNED("EXISTS (SELECT 1 FROM warnings w WHERE w.user_id = u.id)"), SOCIAL("u.social"), LONELY("m.user_id IS NULL AND NOT u.social"),
        EMPTY("NOT EXISTS (SELECT 1 FROM buildings b WHERE b.user_id = u.id)"), UNCONFIRMED("u.email IS NOT NULL AND u.email_verified_at IS NULL");

        private final String condition;

        Filter(String condition) {
            this.condition = condition;
        }
    }

    enum Sort {
        SEEN("u.last_seen"), NAME("lower(u.name)"), CREATED("u.created_at"), CREDITS("u.credits"), RANK("u.rank_points"), BUILDINGS("buildings"), VEHICLES("vehicles"),
        ALLIANCE("lower(a.name)"), NUMBER("u.id");

        private final String column;

        Sort(String column) {
            this.column = column;
        }
    }

    /** Wer gerade eine Verbindung zum Spiel offen hat. */
    private Set<Long> online() {
        return presence.stream().flatMap(p -> p.online().stream()).collect(Collectors.toSet());
    }

    /** Ohne die Kopien, mit denen Social-Media-Accounts spielen. */
    private static final String MATCHES = """
            FROM users u LEFT JOIN alliance_members m ON m.user_id = u.id
                LEFT JOIN alliances a ON a.id = m.alliance_id
            WHERE u.session_owner_id IS NULL AND (strpos(lower(u.name), :query) > 0 OR strpos(lower(u.email), :query) > 0
                OR u.id::text = :query OR u.id IN (SELECT l.user_id FROM login_log l WHERE l.ip = :query))""";

    /** Zahl der Treffer je Auswahl. */
    Map<Filter, Long> counts(String query) {
        String columns = Arrays.stream(Filter.values()).map(f -> "count(*) FILTER (WHERE " + f.condition + ")").collect(Collectors.joining(", "));
        return db.sql("SELECT " + columns + " " + MATCHES).param("online", online().toArray(Long[]::new)).param("query", query.trim().toLowerCase())
                .query((rs, i) -> {
                    Map<Filter, Long> counts = new EnumMap<>(Filter.class);
                    for (Filter filter : Filter.values()) {
                        counts.put(filter, rs.getLong(filter.ordinal() + 1));
                    }
                    return counts;
                }).single();
    }

    List<Row> search(String query, int page, Filter filter, Sort sort, boolean ascending) {
        Set<Long> online = online();
        return db.sql("""
                        SELECT u.*, a.name AS alliance,
                               (SELECT count(*) FROM buildings b WHERE b.user_id = u.id) AS buildings,
                               (SELECT count(*) FROM vehicles v WHERE v.user_id = u.id) AS vehicles
                        """ + MATCHES + " AND " + filter.condition + " ORDER BY " + sort.column + (ascending ? " ASC" : " DESC") + " NULLS LAST, u.id LIMIT :limit OFFSET :offset")
                .param("online", online.toArray(Long[]::new))
                .param("query", query.trim().toLowerCase()).param("limit", PAGE).param("offset", page * PAGE)
                .query((rs, i) -> new Row(rs.getLong("id"), rs.getString("name"), rs.getString("email"),
                        Role.valueOf(rs.getString("role")), rs.getLong("credits"), rs.getLong("rank_points"), rs.getString("alliance"),
                        rs.getInt("buildings"), rs.getInt("vehicles"), Sql.instant(rs, "created_at"),
                        Sql.instant(rs, "last_seen"), Sql.instant(rs, "banned_until"), rs.getBoolean("social"), online.contains(rs.getLong("id")))).list();
    }

    Account account(long id) {
        return db.sql("SELECT * FROM users WHERE id = :id").param("id", id).query((rs, i) -> new Account(id,
                rs.getString("name"), rs.getString("email"), Role.valueOf(rs.getString("role")),
                rs.getLong("credits"), rs.getLong("rank_points"),
                Sql.instant(rs, "created_at"), Sql.instant(rs, "last_seen"), Sql.instant(rs, "banned_until"),
                rs.getString("ban_reason"), Sql.instant(rs, "muted_until"), rs.getString("admin_notes"),
                rs.getString("totp_secret") != null, rs.getTimestamp("email_verified_at") != null,
                !rs.getString("password_hash").isEmpty(), external.of(id), rs.getBoolean("social"))).optional()
                .orElseThrow(() -> ApiException.notFound("Spieler nicht gefunden."));
    }

    @Transactional(readOnly = true)
    public Detail detail(long id) {
        Account account = account(id);
        AllianceRef alliance = db.sql("SELECT a.id, a.name, a.tag, " + Rank.COLUMNS + " FROM alliance_members m JOIN alliance_ranks k ON k.id = m.rank_id "
                        + "JOIN alliances a ON a.id = m.alliance_id WHERE m.user_id = :id").param("id", id)
                .query((rs, i) -> new AllianceRef(rs.getLong(1), rs.getString(2), rs.getString(3),
                        Rank.read(rs))).optional().orElse(null);
        List<ModerationService.Warning> warnings = db.sql("SELECT * FROM warnings WHERE user_id = :id ORDER BY id DESC")
                .param("id", id).query((rs, i) -> new ModerationService.Warning(rs.getLong("id"),
                        rs.getString("admin_name"), rs.getString("reason"), Sql.instant(rs, "created_at"))).list();
        List<Related> related = db.sql("""
                        SELECT u.id, u.name, u.banned_until, string_agg(DISTINCT network_of(o.ip), ' ') AS ips
                        FROM (SELECT DISTINCT network_of(ip) AS network FROM login_log WHERE user_id = :id AND kind <> 'FAILED') mine
                            JOIN login_log o ON network_of(o.ip) = mine.network AND o.user_id <> :id AND o.kind <> 'FAILED'
                            JOIN users u ON u.id = o.user_id
                        GROUP BY u.id ORDER BY u.id LIMIT 20""").param("id", id)
                .query((rs, i) -> new Related(rs.getLong("id"), rs.getString("name"),
                        Sql.instant(rs, "banned_until"), List.of(rs.getString("ips").split(" ")))).list();
        return new Detail(account, alliance, buildings.ofUser(id), vehicles.ofUser(id), personnel.ofUser(id),
                missions.openVisibleTo(id).stream().filter(m -> m.ownerId() == id && !m.major()).toList(),
                economy.statement(id, Long.MAX_VALUE), logins.latest(id), related, warnings, online().contains(id));
    }

    /** Setzt die Punkte für den Rang. Prämien löst das nie aus, auch später nicht für die übersprungenen Ränge. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void setRankPoints(long id, long points) {
        db.sql("UPDATE users SET rank_points = :points, rank_rewarded = greatest(rank_rewarded, :points) WHERE id = :id")
                .param("points", points).param("id", id).update();
        events.publishEvent(new ProfileChanged(id));
        memberships.of(id).ifPresent(m -> events.publishEvent(new AllianceChanged(m.allianceId())));
    }

    /** Bucht mit Begründung, sichtbar im Kontoauszug des Spielers. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bookCredits(long id, long amount, String reason) {
        if (account(id).social()) {
            throw ApiException.conflict("Ein Social-Media-Account kann unbegrenzt ausgeben, sein Kontostand bleibt immer gleich.");
        }
        long credits = db.sql("SELECT credits FROM users WHERE id = :id FOR UPDATE").param("id", id)
                .query(Long.class).optional().orElseThrow(() -> ApiException.notFound("Spieler nicht gefunden."));
        if (amount < 0 && credits + amount < 0) {
            throw ApiException.conflict("So viele Credits hat der Spieler nicht (Kontostand " + credits + ").");
        }
        if (amount != 0) {
            economy.book(id, amount, "Admin-Buchung: " + reason.trim(), "admin", null);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void rename(long id, String name, String typed) {
        String email = typed == null || typed.isBlank() ? null : typed.trim();
        if (email == null && account(id).email() != null) {
            throw ApiException.badRequest("Die E-Mail-Adresse fehlt.");
        }
        boolean renamed = !name.trim().equals(account(id).name());
        try {
            db.sql("UPDATE users SET name = :name, email = :email, email_verified_at = CASE WHEN lower(email) = lower(:email) "
                            + "THEN email_verified_at END WHERE id = :id").param("name", name.trim())
                    .param("email", email, java.sql.Types.VARCHAR).param("id", id).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Name oder E-Mail-Adresse ist bereits vergeben.");
        }
        if (renamed) {
            forum.renamed(id);
        }
        events.publishEvent(new ProfileChanged(id));
    }

    /** Sperren, Stummschaltung und Notizen. {@code null} hebt eine Frist auf. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restrict(long id, Instant bannedUntil, String banReason, Instant mutedUntil, String notes) {
        db.sql("UPDATE users SET banned_until = :banned, ban_reason = :reason, muted_until = :muted, "
                        + "admin_notes = :notes, "
                        // Eine Sperre beendet auch laufende Sitzungen.
                        + "session_version = session_version + CASE WHEN CAST(:banned AS timestamptz) > now() "
                        + "THEN 1 ELSE 0 END WHERE id = :id")
                .param("banned", Sql.ts(bannedUntil), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .param("reason", banReason, java.sql.Types.VARCHAR)
                .param("muted", Sql.ts(mutedUntil), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .param("notes", notes).param("id", id).update();
    }

    /** Befristete Sperre. Eine längere bleibt samt Grund bestehen, laufende Sitzungen enden. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void ban(long id, Instant until, String reason) {
        db.sql("UPDATE users SET banned_until = greatest(banned_until, :until), "
                        + "ban_reason = CASE WHEN banned_until > :until THEN ban_reason ELSE :reason END, "
                        + "session_version = session_version + 1 WHERE id = :id")
                .param("until", Sql.ts(until)).param("reason", reason).param("id", id).update();
    }

    /**
     * Löscht das Konto mit allem, was dazugehört (DSGVO). Zwischen ihm und anderen Spielern darf gerade kein Transport
     * laufen, sonst hinge das fremde Fahrzeug oder die fremde Person fest. Großlagen gehören dem Verbund und gehen an
     * dessen Leitung über.
     */
    @Transactional
    public void delete(long id) {
        trade.settle(id);
        // Wie beim Eingeben eines Creator-Codes: erst der Code, dann das Konto.
        db.sql("SELECT id FROM creator_codes WHERE user_id = :id ORDER BY id FOR UPDATE").param("id", id).query(Long.class).list();
        boosters.endAll(id);
        memberships.of(id).ifPresent(m -> {
            if (m.rank().leads() && memberships.memberIds(m.allianceId()).size() == 1) {
                alliances.dissolve(m.allianceId());
            } else {
                alliances.removeMember(id);
            }
        });
        // Alle betroffenen Einsätze auf einmal und aufsteigend, wie beim Alarmieren. Sonst blockierten sich beide gegenseitig.
        db.sql("""
                        SELECT id FROM missions m WHERE state = 'OPEN' AND (user_id = :id OR global AND EXISTS (
                            SELECT 1 FROM vehicles v WHERE v.user_id = :id AND (v.current_mission_id = m.id
                                OR EXISTS (SELECT 1 FROM vehicle_queue q WHERE q.vehicle_id = v.id AND q.mission_id = m.id))))
                        ORDER BY id FOR UPDATE""").param("id", id).query(Long.class).list();
        globals.leave(id);
        handOverMajors(id);
        // Erst sperren: Danach kann kein Transport zu diesen Gebäuden oder aus diesen Einsätzen mehr beginnen.
        List<Long> open = db.sql("SELECT id FROM missions WHERE user_id = :id AND state = 'OPEN' ORDER BY id FOR UPDATE")
                .param("id", id).query(Long.class).list();
        // Wer gerade Fahrzeuge in einen Bereitstellungsraum schickt, sperrt erst den Raum, dann die Wachen.
        db.sql("SELECT id FROM staging_areas WHERE user_id = :id ORDER BY id FOR UPDATE").param("id", id).query(Long.class).list();
        db.sql("SELECT id FROM buildings WHERE user_id = :id ORDER BY id FOR UPDATE").param("id", id)
                .query(Long.class).list();
        if (db.sql("""
                        SELECT EXISTS (SELECT 1 FROM mission_persons p JOIN vehicles v ON v.id = p.vehicle_id
                            LEFT JOIN buildings b ON b.id = p.building_id
                            WHERE p.state IN ('TRANSPORT', 'HANDOVER')
                                AND (v.user_id <> :id AND (p.user_id = :id OR b.user_id = :id)
                                    OR v.user_id = :id AND p.user_id <> :id))""")
                .param("id", id).query(Boolean.class).single()) {
            throw ApiException.conflict("Zwischen diesem Konto und anderen Spielern laufen noch Transporte. Versuche "
                    + "es in ein paar Minuten noch einmal.");
        }
        forum.forget(id);
        AaoSharing.release(db, id).forEach(follower -> events.publishEvent(new AaoChanged(follower)));
        db.sql("DELETE FROM users WHERE id = :id").param("id", id).update();
        open.forEach(mission -> events.publishEvent(new MissionDeleted(Set.of(id), mission)));
    }

    /** Eine Großlage nennt als Besitzer nur, wer sie gestartet hat. Sie läuft für den Verbund weiter. */
    private void handOverMajors(long id) {
        List<Long> majors = db.sql("SELECT id FROM missions WHERE user_id = :id AND major AND alliance_id IS NOT NULL "
                + "ORDER BY id FOR UPDATE").param("id", id).query(Long.class).list();
        for (long mission : majors) {
            long leader = db.sql("SELECT a.user_id FROM alliance_members a JOIN missions m "
                            + "ON m.alliance_id = a.alliance_id WHERE m.id = :mission AND a.leader")
                    .param("mission", mission).query(Long.class).single();
            db.sql("UPDATE missions SET user_id = :leader, version = version + 1 WHERE id = :mission")
                    .param("leader", leader).param("mission", mission).update();
            db.sql("UPDATE mission_persons SET user_id = :leader WHERE mission_id = :mission")
                    .param("leader", leader).param("mission", mission).update();
            events.publishEvent(new MissionUpdated(leader, mission));
        }
    }

    /** Sperrt das Konto bis zum Ende der Transaktion, damit zwischen Lesen und Ändern nichts dazwischenkommt. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(long id) {
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
    }
}
