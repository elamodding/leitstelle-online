package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceFundsChanged;
import de.leitstellelive.core.GameEvents.AllianceMembersRemoved;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.users.InboxService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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
 * Wochenziele: Die Kasse legt eine Prämie bereit, nach einer Woche teilen sie sich die fleißigsten Mitglieder. Plätze,
 * die niemand erreicht hat, gehen zurück in die Kasse.
 */
@Service
public class WeeklyGoals implements JobHandler {

    static final String JOB = "alliance.goal";
    public static final List<Integer> PLACES = List.of(1, 3, 5, 10);

    public enum Kind {
        /** Eigene abgeschlossene Einsätze, ohne Großlagen, Übungen und Probeläufe. */
        MISSIONS("Einsätze abschließen", "SELECT m.user_id, count(*) FROM missions m WHERE m.state = 'DONE' AND NOT m.major AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE') AND m.finished_at >= :from AND m.finished_at < :to "
                + "AND m.user_id IN (:users) GROUP BY m.user_id"),
        /** Einsätze anderer, für die es eine Vergütung gab. */
        HELP("Bei Einsätzen anderer helfen", "SELECT t.user_id, count(DISTINCT t.ref_id) FROM transactions t JOIN missions m ON m.id = t.ref_id AND (m.user_id <> t.user_id OR m.major OR m.global) "
                + "WHERE t.ref_type = 'mission' AND t.amount > 0 AND t.created_at >= :from AND t.created_at < :to AND t.user_id IN (:users) GROUP BY t.user_id"),
        /** Alle gelösten, auch die über der Grenze für bezahlte. */
        TASKS("Aufgaben der Lagetafel lösen", "SELECT t.user_id, count(*) FROM mission_tasks t JOIN missions m ON m.id = t.mission_id "
                + "WHERE coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE') AND t.done_at >= :from AND t.done_at < :to AND t.user_id IN (:users) GROUP BY t.user_id");

        private final String label;
        private final String count;

        Kind(String label, String count) {
            this.label = label;
            this.count = count;
        }
    }

    public enum State { RUNNING, DONE, CANCELLED }

    /** @param place 0, solange der Mindestwert nicht erreicht ist */
    public record Standing(long userId, String name, int count, int place, long amount) {
    }

    /**
     * @param minimum   so viel muss jemand mindestens schaffen
     * @param standings bei einem laufenden Ziel alle mit mindestens einem Treffer, sonst die Gewinner
     */
    public record Goal(long id, long allianceId, Kind kind, String label, int minimum, long pool, int places, State state,
                       Instant startsAt, Instant endsAt, List<Standing> standings) {
    }

    private final JdbcClient db;
    private final Memberships memberships;
    private final TreasuryService treasury;
    private final EconomyService economy;
    private final GameSettings settings;
    private final InboxService inbox;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    WeeklyGoals(JdbcClient db, Memberships memberships, TreasuryService treasury, EconomyService economy, GameSettings settings,
                InboxService inbox, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.memberships = memberships;
        this.treasury = treasury;
        this.economy = economy;
        this.settings = settings;
        this.inbox = inbox;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Das laufende und das letzte beendete Ziel. */
    public List<Goal> of(long allianceId) {
        return db.sql("(SELECT * FROM alliance_goals WHERE alliance_id = :id AND state = 'RUNNING') UNION ALL "
                        + "(SELECT * FROM alliance_goals WHERE alliance_id = :id AND state = 'DONE' ORDER BY id DESC LIMIT 1)")
                .param("id", allianceId).query(this::map).list().stream().map(this::withStandings).toList();
    }

    private Goal withStandings(Goal g) {
        List<Standing> standings = g.state == State.RUNNING ? standings(g) : db.sql("SELECT w.user_id, u.name, w.count, w.place, w.amount "
                        + "FROM alliance_goal_winners w JOIN users u ON u.id = w.user_id WHERE w.goal_id = :id ORDER BY w.place, lower(u.name)")
                .param("id", g.id).query((rs, i) -> new Standing(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getLong(5))).list();
        return new Goal(g.id, g.allianceId, g.kind, g.label, g.minimum, g.pool, g.places, g.state, g.startsAt, g.endsAt, standings);
    }

    private List<Standing> standings(Goal goal) {
        List<Long> members = memberships.memberIds(goal.allianceId);
        if (members.isEmpty()) {
            return List.of();
        }
        List<Standing> counts = new ArrayList<>();
        db.sql("WITH done(user_id, n) AS (" + goal.kind.count + ") SELECT d.user_id, u.name, d.n FROM done d JOIN users u ON u.id = d.user_id WHERE NOT u.social")
                .param("from", Sql.ts(goal.startsAt)).param("to", Sql.ts(goal.endsAt)).param("users", members)
                .query(rs -> { counts.add(new Standing(rs.getLong(1), rs.getString(2), rs.getInt(3), 0, 0)); });
        return ranked(counts, goal.minimum, goal.pool, goal.places);
    }

    /**
     * Verteilt die Prämie. Bei drei Plätzen bekommt der erste drei Teile, der zweite zwei und der dritte einen. Wer
     * gleich viel geschafft hat, steht auf demselben Platz und teilt sich, was für diese Plätze vorgesehen ist.
     */
    static List<Standing> ranked(List<Standing> counts, int minimum, long pool, int places) {
        List<Standing> sorted = counts.stream().sorted(Comparator.comparingInt(Standing::count).reversed()
                .thenComparing(s -> s.name.toLowerCase(Locale.ROOT))).toList();
        long parts = places * (places + 1L) / 2;
        List<Standing> result = new ArrayList<>();
        for (int first = 0, next; first < sorted.size(); first = next) {
            int count = sorted.get(first).count;
            next = first;
            long share = 0;
            while (next < sorted.size() && sorted.get(next).count == count) {
                share += Math.max(0, places - next);
                next++;
            }
            boolean reached = count >= minimum;
            for (Standing s : sorted.subList(first, next)) {
                result.add(new Standing(s.userId, s.name, count, reached ? first + 1 : 0, reached ? pool * share / parts / (next - first) : 0));
            }
        }
        return result;
    }

    @Transactional
    public void start(long userId, Kind kind, int minimum, long pool, int places) {
        if (!settings.getBoolean("feature.allianceFunds")) {
            throw ApiException.conflict("Wochenziele sind zurzeit abgeschaltet.");
        }
        if (!PLACES.contains(places)) {
            throw ApiException.badRequest("Es gibt 1, 3, 5 oder 10 Plätze.");
        }
        // Beides bremst Zweitkonten, die ihr Startgeld über die Prämie an ein Hauptkonto weiterreichen.
        if (minimum < settings.getLong("alliance.goalMinimum")) {
            throw ApiException.badRequest("Das Ziel muss mindestens " + settings.getLong("alliance.goalMinimum") + " verlangen.");
        }
        if (pool > settings.getLong("alliance.goalMaxPool")) {
            throw ApiException.badRequest("Die Prämie darf höchstens " + String.format(Locale.GERMAN, "%,d", settings.getLong("alliance.goalMaxPool")) + " Credits betragen.");
        }
        long allianceId = memberships.require(userId, Right.FINANCE).allianceId();
        memberships.lockAlliance(allianceId);
        Membership me = memberships.holdWith(userId, Right.FINANCE);
        if (me.allianceId() != allianceId) {
            throw ApiException.conflict("Du hast den Verbund gewechselt.");
        }
        if (db.sql("SELECT EXISTS (SELECT 1 FROM alliance_goals WHERE alliance_id = :id AND state = 'RUNNING')").param("id", allianceId)
                .query(Boolean.class).single()) {
            throw ApiException.conflict("Es läuft schon ein Wochenziel.");
        }
        Instant now = Sql.now();
        Instant end = now.plus(Duration.ofDays(settings.getLong("alliance.goalDays")));
        long id = db.sql("INSERT INTO alliance_goals (alliance_id, user_id, kind, minimum, pool, places, starts_at, ends_at) "
                        + "VALUES (:alliance, :user, :kind, :minimum, :pool, :places, :start, :end) RETURNING id")
                .param("alliance", allianceId).param("user", userId).param("kind", kind.name()).param("minimum", minimum).param("pool", pool)
                .param("places", places).param("start", Sql.ts(now)).param("end", Sql.ts(end)).query(Long.class).single();
        treasury.book(allianceId, userId, -pool, "Prämie für das Wochenziel „" + kind.label + "“");
        jobs.schedule(JOB, id, end);
        events.publishEvent(new AllianceFundsChanged(allianceId));
    }

    @Transactional
    public void cancel(long userId, long id) {
        long allianceId = memberships.holdWith(userId, Right.FINANCE).allianceId();
        abort(id, allianceId);
    }

    /** Bricht das Ziel ab, die Prämie geht zurück in die Kasse. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Goal abort(long id, long allianceId) {
        Goal goal = db.sql("UPDATE alliance_goals SET state = 'CANCELLED' WHERE id = :id AND alliance_id = :alliance AND state = 'RUNNING' RETURNING *")
                .param("id", id).param("alliance", allianceId).query(this::map).optional()
                .orElseThrow(() -> ApiException.notFound("Dieses Wochenziel läuft nicht mehr."));
        treasury.bookBack(allianceId, goal.pool, "Wochenziel „" + goal.label + "“ abgebrochen");
        events.publishEvent(new AllianceFundsChanged(allianceId));
        return goal;
    }

    /** Mit dem Verbund endet auch sein Ziel. Erst nach den Einsätzen, denn die Kasse wird immer zuletzt gesperrt. */
    @EventListener
    void on(AllianceMembersRemoved event) {
        if (event.dissolved()) {
            running(event.allianceId()).ifPresent(g -> abort(g, event.allianceId()));
        }
    }

    private Optional<Long> running(long allianceId) {
        return db.sql("SELECT id FROM alliance_goals WHERE alliance_id = :id AND state = 'RUNNING'").param("id", allianceId).query(Long.class).optional();
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long id) {
        tx.executeWithoutResult(status -> finish(id));
        return null;
    }

    private void finish(long id) {
        Long allianceId = db.sql("SELECT alliance_id FROM alliance_goals WHERE id = :id AND state = 'RUNNING' AND ends_at <= :now").param("id", id)
                .param("now", Sql.ts(Sql.now())).query(Long.class).optional().orElse(null);
        if (allianceId == null) {
            return;
        }
        memberships.lockAlliance(allianceId);
        Goal goal = db.sql("UPDATE alliance_goals SET state = 'DONE' WHERE id = :id AND state = 'RUNNING' RETURNING *").param("id", id).query(this::map)
                .optional().orElse(null);
        if (goal == null) {
            return;
        }
        List<Standing> winners = standings(goal).stream().filter(s -> s.amount > 0).sorted(Comparator.comparingLong(Standing::userId)).toList();
        long left = goal.pool;
        for (Standing w : winners) {
            db.sql("INSERT INTO alliance_goal_winners (goal_id, user_id, place, count, amount) VALUES (:goal, :user, :place, :count, :amount)")
                    .param("goal", id).param("user", w.userId).param("place", w.place).param("count", w.count).param("amount", w.amount).update();
            economy.book(w.userId, w.amount, "Prämie für das Wochenziel des Verbunds, Platz " + w.place, "alliance", allianceId);
            inbox.send(w.userId, "Wochenziel geschafft", "Platz " + w.place + " beim Wochenziel „" + goal.label + "“ mit "
                    + String.format(Locale.GERMAN, "%,d", w.count) + ". Dein Verbund zahlt dir " + String.format(Locale.GERMAN, "%,d", w.amount) + " Credits.");
            left -= w.amount;
        }
        if (left > 0) {
            treasury.bookBack(allianceId, left, "Rest der Prämie für das Wochenziel „" + goal.label + "“");
        }
        events.publishEvent(new AllianceFundsChanged(allianceId));
    }

    private Goal map(ResultSet rs, int row) throws SQLException {
        Kind kind = Kind.valueOf(rs.getString("kind"));
        return new Goal(rs.getLong("id"), rs.getLong("alliance_id"), kind, kind.label, rs.getInt("minimum"), rs.getLong("pool"), rs.getInt("places"),
                State.valueOf(rs.getString("state")), Sql.instant(rs, "starts_at"), Sql.instant(rs, "ends_at"), List.of());
    }
}
