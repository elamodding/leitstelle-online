package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceFundsChanged;
import de.leitstellelive.core.GameEvents.AllianceMembersRemoved;
import de.leitstellelive.core.GameEvents.MembershipChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Zuschüsse der Verbundskasse: ein Startpaket für neue Mitglieder und Geld für ein bestimmtes Fahrzeug. Mit der Zusage
 * liegt das Geld bereit und wird beim Kauf dieses Fahrzeugs angerechnet. Wird es nicht gebraucht, geht es zurück.
 *
 * <p>Reihenfolge der Sperren: Verbund → Konto → Zuschuss → Kasse.
 */
@Service
public class VehicleGrants implements JobHandler {

    static final String JOB = "alliance.grant";
    private static final String FEATURE = "feature.allianceFunds";

    public enum State { OPEN, APPROVED, USED, REJECTED, EXPIRED, WITHDRAWN }

    /** @param validUntil bis dahin muss das Fahrzeug gekauft sein */
    public record Grant(long id, long allianceId, long userId, String name, String vehicleType, String vehicle, long amount,
                        String reason, State state, String decidedBy, Instant createdAt, Instant validUntil) {
    }

    private static final String SELECT = """
            SELECT g.*, u.name, t.key AS type_key, t.short_name, d.name AS decider FROM alliance_grants g JOIN users u ON u.id = g.user_id
                JOIN vehicle_types t ON t.id = g.vehicle_type_id LEFT JOIN users d ON d.id = g.decided_by
            """;

    private final JdbcClient db;
    private final Memberships memberships;
    private final TreasuryService treasury;
    private final EconomyService economy;
    private final Prices prices;
    private final Catalog catalog;
    private final GameSettings settings;
    private final InboxService inbox;
    private final TextFilter filter;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    VehicleGrants(JdbcClient db, Memberships memberships, TreasuryService treasury, EconomyService economy, Prices prices, Catalog catalog,
                  GameSettings settings, InboxService inbox, TextFilter filter, JobService jobs, ApplicationEventPublisher events,
                  TransactionTemplate tx) {
        this.db = db;
        this.memberships = memberships;
        this.treasury = treasury;
        this.economy = economy;
        this.prices = prices;
        this.catalog = catalog;
        this.settings = settings;
        this.inbox = inbox;
        this.filter = filter;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Offene und zugesagte zuerst, danach die letzten erledigten. */
    public List<Grant> of(long allianceId) {
        return db.sql(SELECT + "WHERE g.alliance_id = :alliance ORDER BY g.state NOT IN ('OPEN', 'APPROVED'), g.id DESC LIMIT 60")
                .param("alliance", allianceId).query(this::map).list();
    }

    public Optional<Grant> find(long id) {
        return db.sql(SELECT + "WHERE g.id = :id").param("id", id).query(this::map).optional();
    }

    private VehicleType type(String key) {
        return catalog.vehicleTypes().stream().filter(t -> t.active() && t.key().equals(key)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Dieses Fahrzeug gibt es nicht zu kaufen."));
    }

    @Transactional
    public void ask(long userId, String typeKey, long amount, String reason) {
        requireEnabled();
        String text = reason.strip();
        filter.requireClean(text);
        VehicleType type = type(typeKey);
        long most = prices.vehicle(type.cost()) * settings.getLong("alliance.grantMaxPercent") / 100;
        if (amount < 1 || amount > most) {
            throw ApiException.badRequest("Für dieses Fahrzeug sind 1 bis " + credits(most) + " Credits Zuschuss möglich.");
        }
        Membership member = memberships.hold(userId).orElseThrow(Memberships::noAlliance);
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        requireSettled(userId);
        requireWeek(userId, amount);
        if (db.sql("SELECT EXISTS (SELECT 1 FROM alliance_grants WHERE user_id = :user AND state IN ('OPEN', 'APPROVED'))")
                .param("user", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Du hast schon einen Antrag laufen. Danach kannst du den nächsten stellen.");
        }
        db.sql("INSERT INTO alliance_grants (alliance_id, user_id, vehicle_type_id, amount, reason) VALUES (:alliance, :user, :type, :amount, :reason)")
                .param("alliance", member.allianceId()).param("user", userId).param("type", type.id()).param("amount", amount)
                .param("reason", text).update();
        events.publishEvent(new AllianceFundsChanged(member.allianceId()));
    }

    /** Beides bremst Zweitkonten, die ihr Geld über die Kasse an ein Hauptkonto weiterreichen. */
    private void requireSettled(long userId) {
        long days = settings.getLong("alliance.grantMinDays");
        if (!db.sql("SELECT joined_at <= now() - make_interval(days => CAST(:days AS int)) FROM alliance_members WHERE user_id = :user").param("days", days)
                .param("user", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Einen Zuschuss kannst du beantragen, sobald du " + days + (days == 1 ? " Tag" : " Tage") + " in diesem Verbund bist.");
        }
    }

    private void requireWeek(long userId, long amount) {
        long most = settings.getLong("alliance.grantPerWeek");
        long given = db.sql("SELECT coalesce(sum(amount), 0) FROM alliance_grants WHERE user_id = :user AND state IN ('APPROVED', 'USED') "
                + "AND decided_at > now() - interval '7 days'").param("user", userId).query(Long.class).single();
        if (given + amount > most) {
            throw ApiException.conflict("Je Mitglied sind in 7 Tagen höchstens " + credits(most) + " Credits Zuschuss möglich, zurzeit noch "
                    + credits(Math.max(0, most - given)) + ".");
        }
    }

    /** Was dem Spieler beim Kauf dieses Fahrzeugs zurzeit abgezogen wird, höchstens der Preis. */
    public long granted(long userId, String typeKey, long price) {
        return db.sql("SELECT least(g.amount, :price) FROM alliance_grants g JOIN vehicle_types t ON t.id = g.vehicle_type_id "
                        + "WHERE g.user_id = :user AND g.state = 'APPROVED' AND t.key = :type").param("price", price).param("user", userId)
                .param("type", typeKey).query(Long.class).optional().orElse(0L);
    }

    /** Sagt einen Zuschuss zu oder lehnt ihn ab. Den eigenen Antrag entscheidet jemand anderes, nur die Leitung darf ihn selbst zusagen. */
    @Transactional
    public void decide(long userId, long id, boolean approve) {
        requireEnabled();
        long allianceId = memberships.require(userId, Right.FINANCE).allianceId();
        memberships.lockAlliance(allianceId);
        Membership me = memberships.holdWith(userId, Right.FINANCE);
        Grant grant = find(id).filter(g -> g.allianceId == allianceId && me.allianceId() == allianceId)
                .orElseThrow(() -> ApiException.notFound("Diesen Antrag gibt es nicht."));
        if (grant.userId == userId && !me.rank().leads()) {
            throw ApiException.forbidden("Über deinen eigenen Antrag entscheidet jemand anderes.");
        }
        Instant until = Sql.now().plus(Duration.ofDays(settings.getLong("alliance.grantDays")));
        if (db.sql("UPDATE alliance_grants SET state = :state, decided_by = :user, decided_at = now(), valid_until = :until WHERE id = :id AND state = 'OPEN'")
                .param("state", approve ? "APPROVED" : "REJECTED").param("user", userId).param("until", approve ? Sql.ts(until) : null, java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .param("id", id).update() == 0) {
            throw ApiException.conflict("Darüber ist schon entschieden.");
        }
        if (approve) {
            treasury.book(allianceId, grant.userId, -grant.amount, "Zuschuss für " + grant.vehicle);
            jobs.schedule(JOB, id, until);
        }
        if (grant.userId != userId) {
            inbox.send(grant.userId, approve ? "Zuschuss zugesagt" : "Zuschuss abgelehnt", approve
                    ? "Dein Verbund gibt dir " + credits(grant.amount) + " Credits für das Fahrzeug " + grant.vehicle + " dazu. Der Betrag wird beim Kauf abgezogen. "
                    + "Kaufst du es nicht innerhalb von " + settings.getLong("alliance.grantDays") + " Tagen, geht das Geld in die Kasse zurück."
                    : "Dein Verbund hat den Zuschuss für das Fahrzeug " + grant.vehicle + " abgelehnt.");
        }
        events.publishEvent(new AllianceFundsChanged(allianceId));
    }

    /** Zieht den eigenen Antrag zurück oder verzichtet auf die Zusage. */
    @Transactional
    public void withdraw(long userId, long id) {
        Grant grant = find(id).filter(g -> g.userId == userId).orElseThrow(() -> ApiException.notFound("Diesen Antrag gibt es nicht."));
        if (!end(grant.id, State.WITHDRAWN)) {
            throw ApiException.conflict("Dieser Antrag ist schon erledigt.");
        }
    }

    /** Beendet einen Antrag durch das Team. Zugesagtes Geld geht zurück in die Kasse. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Grant cancel(long id) {
        Grant grant = find(id).orElseThrow(() -> ApiException.notFound("Diesen Antrag gibt es nicht."));
        if (!end(id, State.REJECTED)) {
            throw ApiException.conflict("Dieser Antrag ist schon erledigt.");
        }
        inbox.send(grant.userId, "Zuschuss beendet", "Das Spielteam hat " + (grant.state == State.APPROVED ? "deinen zugesagten Zuschuss" : "deinen Antrag auf einen Zuschuss")
                + " für das Fahrzeug " + grant.vehicle + " beendet." + (grant.state == State.APPROVED ? " Das Geld ist wieder in der Verbundskasse." : ""));
        return grant;
    }

    private boolean end(long id, State state) {
        Grant before = db.sql("SELECT id FROM alliance_grants WHERE id = :id AND state IN ('OPEN', 'APPROVED') FOR UPDATE").param("id", id)
                .query(Long.class).optional().flatMap(this::find).orElse(null);
        if (before == null) {
            return false;
        }
        db.sql("UPDATE alliance_grants SET state = :state WHERE id = :id").param("state", state.name()).param("id", id).update();
        if (before.state == State.APPROVED) {
            treasury.bookBack(before.allianceId, before.amount, "Zuschuss für " + before.vehicle + " nicht genutzt");
        }
        events.publishEvent(new AllianceFundsChanged(before.allianceId));
        return true;
    }

    /**
     * Beim Kauf: Schreibt dem Käufer einen zugesagten Zuschuss für diesen Typ gut. Ist das Fahrzeug inzwischen billiger,
     * geht der Rest in die Kasse zurück.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void redeem(long userId, String typeKey, long price, long vehicleId) {
        if (price <= 0) {
            return;
        }
        Grant known = db.sql(SELECT + "WHERE g.user_id = :user AND g.state = 'APPROVED' AND t.key = :type").param("user", userId).param("type", typeKey)
                .query(this::map).optional().orElse(null);
        if (known == null) {
            return;
        }
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        if (db.sql("UPDATE alliance_grants SET state = 'USED' WHERE id = :id AND state = 'APPROVED'").param("id", known.id).update() == 0) {
            return;
        }
        long amount = Math.min(known.amount, price);
        economy.book(userId, amount, "Zuschuss des Verbunds: " + known.vehicle, "vehicle", vehicleId);
        if (amount < known.amount) {
            treasury.bookBack(known.allianceId, known.amount - amount, "Zuschuss für " + known.vehicle + ", Rest");
        }
        events.publishEvent(new AllianceFundsChanged(known.allianceId));
    }

    @Transactional
    public void setStarter(long userId, long credits) {
        requireEnabled();
        long most = settings.getLong("alliance.starterMax");
        if (credits < 0 || credits > most) {
            throw ApiException.badRequest("Ein Startpaket darf höchstens " + credits(most) + " Credits haben.");
        }
        long allianceId = memberships.holdWith(userId, Right.FINANCE).allianceId();
        db.sql("UPDATE alliances SET starter_credits = :credits WHERE id = :id").param("credits", credits).param("id", allianceId).update();
        events.publishEvent(new AllianceFundsChanged(allianceId));
    }

    public long starter(long allianceId) {
        return db.sql("SELECT starter_credits FROM alliances WHERE id = :id").param("id", allianceId).query(Long.class).optional().orElse(0L);
    }

    /** Neues Mitglied: Jeder zählt je Verbund nur beim ersten Beitritt, auch wenn es gerade kein Startpaket gibt. */
    @EventListener
    void on(MembershipChanged event) {
        Membership member = memberships.of(event.userId()).orElse(null);
        if (member == null || db.sql("INSERT INTO alliance_starters (alliance_id, user_id, amount) VALUES (:alliance, :user, 0) ON CONFLICT DO NOTHING")
                .param("alliance", member.allianceId()).param("user", event.userId()).update() == 0 || member.rank().leads()
                || !settings.getBoolean(FEATURE)) {
            return;
        }
        long credits = Math.min(starter(member.allianceId()), settings.getLong("alliance.starterMax"));
        long today = db.sql("SELECT count(*) FROM alliance_starters WHERE alliance_id = :id AND amount > 0 AND created_at > now() - interval '1 day'")
                .param("id", member.allianceId()).query(Long.class).single();
        // Gesperrt, sonst gibt jemand das Geld dazwischen aus und der ganze Beitritt scheitert. Das Konto ist schon gesperrt.
        long balance = db.sql("SELECT treasury FROM alliances WHERE id = :id FOR UPDATE").param("id", member.allianceId()).query(Long.class).single();
        if (credits <= 0 || balance < credits || today >= settings.getLong("alliance.starterPerDay")) {
            return;
        }
        db.sql("UPDATE alliance_starters SET amount = :amount WHERE alliance_id = :alliance AND user_id = :user").param("amount", credits)
                .param("alliance", member.allianceId()).param("user", event.userId()).update();
        economy.book(event.userId(), credits, "Startpaket des Verbunds", "alliance", member.allianceId());
        treasury.book(member.allianceId(), event.userId(), -credits, "Startpaket für ein neues Mitglied");
        inbox.send(event.userId(), "Startpaket", "Dein neuer Verbund schenkt dir zum Einstieg " + credits(credits) + " Credits.");
    }

    /** Erst nach den Einsätzen: Das hier bucht in die Kasse, und die wird immer zuletzt gesperrt. */
    @EventListener
    void on(AllianceMembersRemoved event) {
        db.sql("SELECT id FROM alliance_grants WHERE alliance_id = :alliance AND user_id IN (:users) AND state IN ('OPEN', 'APPROVED') ORDER BY id")
                .param("alliance", event.allianceId()).param("users", event.userIds()).query(Long.class).list()
                .forEach(id -> end(id, State.WITHDRAWN));
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long id) {
        tx.executeWithoutResult(status -> find(id)
                .filter(g -> g.state == State.APPROVED && !g.validUntil.isAfter(Sql.now()) && end(id, State.EXPIRED))
                .ifPresent(g -> inbox.send(g.userId, "Zuschuss abgelaufen", "Der Zuschuss für das Fahrzeug " + g.vehicle
                        + " wurde nicht genutzt. Das Geld ist wieder in der Verbundskasse.")));
        return null;
    }

    private void requireEnabled() {
        if (!settings.getBoolean(FEATURE)) {
            throw ApiException.conflict("Zuschüsse sind zurzeit abgeschaltet.");
        }
    }

    private static String credits(long amount) {
        return String.format(Locale.GERMAN, "%,d", amount);
    }

    private Grant map(ResultSet rs, int row) throws SQLException {
        return new Grant(rs.getLong("id"), rs.getLong("alliance_id"), rs.getLong("user_id"), rs.getString("name"), rs.getString("type_key"),
                rs.getString("short_name"), rs.getLong("amount"), rs.getString("reason"), State.valueOf(rs.getString("state")),
                rs.getString("decider"), Sql.instant(rs, "created_at"), Sql.instant(rs, "valid_until"));
    }
}
