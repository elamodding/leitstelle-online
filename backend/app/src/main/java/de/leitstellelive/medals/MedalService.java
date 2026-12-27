package de.leitstellelive.medals;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MedalsEarned;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.medals.MedalPlan.Medal;
import de.leitstellelive.medals.MedalPlan.Metric;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Verleiht Auszeichnungen. Wer gerade gespielt hat, wird alle paar Minuten geprüft, eine einmal verliehene bleibt für immer. */
@Service
public class MedalService {

    public record Earned(Medal medal, Instant earnedAt) {
    }

    /** @param value bisher erreicht, 0 bei Auszeichnungen von Hand */
    public record Progress(Medal medal, Instant earnedAt, long value) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(MedalService.class);
    private static final TypeReference<MedalPlan> PLAN = new TypeReference<>() {
    };
    private static final String OWN = "FROM missions m WHERE m.user_id = :user AND m.state = 'DONE' AND NOT m.major AND m.dispatcher IS NULL "
            + "AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE') ";
    private static final String DAYS = "WITH days AS (SELECT (m.finished_at AT TIME ZONE 'Europe/Berlin')::date AS day, count(*) AS n " + OWN + "GROUP BY 1) ";
    /** Fremde Einsätze, an denen ein eigenes Fahrzeug wirklich angekommen ist. */
    private static final String ELSEWHERE = "SELECT count(DISTINCT m.id) FROM mission_vehicles mv JOIN missions m ON m.id = mv.mission_id "
            + "WHERE mv.user_id = :user AND m.state = 'DONE' AND (mv.state = 'ON_SITE' OR mv.transported OR mv.released_at >= mv.arrive_at) ";

    private static final Set<Metric> FROM_MISSIONS = Set.of(Metric.MISSIONS, Metric.HELPED, Metric.MAJORS, Metric.SHARED, Metric.PERSONS, Metric.CALLS, Metric.BEST_DAY, Metric.STREAK);

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final EconomyService economy;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    MedalService(JdbcClient db, Json json, GameSettings settings, EconomyService economy, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.economy = economy;
        this.events = events;
        this.tx = tx;
    }

    public boolean enabled() {
        return settings.getBoolean("feature.medals");
    }

    public MedalPlan plan() {
        return db.sql("SELECT plan_json FROM medal_plan").query(String.class).optional().map(p -> json.read(p, PLAN)).orElse(MedalPlan.DEFAULT);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(MedalPlan plan) {
        Set<String> keys = new HashSet<>();
        if (plan.medals().stream().anyMatch(m -> !keys.add(m.key()))) {
            throw ApiException.badRequest("Zwei Auszeichnungen haben denselben Schlüssel.");
        }
        db.sql("INSERT INTO medal_plan (plan_json) VALUES (:plan::jsonb) ON CONFLICT (id) DO UPDATE SET plan_json = excluded.plan_json")
                .param("plan", json.write(plan)).update();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void restore() {
        db.sql("DELETE FROM medal_plan").update();
    }

    /** Verliehene, die es noch gibt, neueste zuerst. */
    public List<Earned> of(long userId) {
        Map<String, Instant> earned = earned(userId, false);
        return plan().medals().stream().filter(m -> earned.containsKey(m.key())).map(m -> new Earned(m, earned.get(m.key())))
                .sorted((a, b) -> b.earnedAt.compareTo(a.earnedAt)).toList();
    }

    /** Alle Auszeichnungen mit dem eigenen Stand. */
    public List<Progress> progress(long userId) {
        Map<String, Instant> earned = earned(userId, false);
        Map<String, Long> values = own(userId);
        return plan().medals().stream().map(m -> new Progress(m, earned.get(m.key()), values.computeIfAbsent(m.metric() + ":" + m.org(), k -> value(userId, m.metric())))).toList();
    }

    private Map<String, Instant> earned(long userId, boolean withRevoked) {
        Map<String, Instant> result = new HashMap<>();
        db.sql("SELECT medal, earned_at FROM user_medals WHERE user_id = :user AND (:all OR revoked_at IS NULL)").param("user", userId).param("all", withRevoked).query(rs -> {
            result.put(rs.getString(1), Sql.instant(rs, "earned_at"));
        });
        return result;
    }

    /** Wie viele Spieler jede Auszeichnung haben. */
    public Map<String, Long> holders() {
        Map<String, Long> result = new HashMap<>();
        db.sql("SELECT medal, count(*) FROM user_medals WHERE revoked_at IS NULL GROUP BY medal").query(rs -> {
            result.put(rs.getString(1), rs.getLong(2));
        });
        return result;
    }

    @Scheduled(fixedDelayString = "${app.medals-pause:600000}", initialDelayString = "${app.medals-pause:600000}")
    public void check() {
        if (!enabled()) {
            return;
        }
        // Wer in der Übungsstadt oder einer temporären Sitzung spielt, bekommt nichts Bleibendes.
        for (long user : db.sql("SELECT id FROM users WHERE last_seen > now() - interval '30 minutes' AND NOT social AND session_owner_id IS NULL "
                + "AND practice_json IS NULL").query(Long.class).list()) {
            try {
                check(user);
            } catch (RuntimeException e) {
                LOG.warn("Auszeichnungen von Spieler {} nicht geprüft", user, e);
            }
        }
    }

    /** Verleiht alles, was jemand inzwischen geschafft hat. */
    public List<Medal> check(long userId) {
        // Was das Team genommen hat, kommt nicht von selbst wieder.
        Map<String, Instant> earned = earned(userId, true);
        Map<String, Long> values = own(userId);
        List<Medal> fresh = new ArrayList<>();
        for (Medal medal : plan().medals()) {
            // Gezählt wird nur, was noch fehlt.
            if (!earned.containsKey(medal.key()) && medal.metric() != Metric.MANUAL
                    && values.computeIfAbsent(medal.metric() + ":" + medal.org(), k -> value(userId, medal.metric())) >= medal.target()) {
                fresh.add(medal);
            }
        }
        return fresh.isEmpty() ? fresh : tx.execute(s -> give(userId, fresh));
    }

    /** Eine genommene gibt es ohne Credits zurück, die hat der Spieler behalten. @return die davon wirklich verliehenen */
    @Transactional
    public List<Medal> give(long userId, List<Medal> medals) {
        List<Medal> back = medals.stream().filter(m -> db.sql("UPDATE user_medals SET revoked_at = NULL WHERE user_id = :user AND medal = :medal AND revoked_at IS NOT NULL")
                .param("user", userId).param("medal", m.key()).update() > 0).toList();
        if (!back.isEmpty()) {
            events.publishEvent(new MedalsEarned(userId, back.stream().map(Medal::name).toList(), 0));
        }
        List<Medal> given = medals.stream().filter(m -> db.sql("INSERT INTO user_medals (user_id, medal) VALUES (:user, :medal) ON CONFLICT DO NOTHING")
                .param("user", userId).param("medal", m.key()).update() > 0).toList();
        long credits = given.stream().mapToLong(Medal::credits).sum();
        if (credits > 0) {
            economy.book(userId, credits, given.size() == 1 ? "Auszeichnung: " + given.get(0).name() : given.size() + " Auszeichnungen", "medal", null);
        }
        if (!given.isEmpty()) {
            events.publishEvent(new MedalsEarned(userId, given.stream().map(Medal::name).toList(), credits));
        }
        return Stream.concat(back.stream(), given.stream()).toList();
    }

    /** Die Credits dafür behält der Spieler. */
    @Transactional
    public boolean take(long userId, String key) {
        return db.sql("UPDATE user_medals SET revoked_at = now() WHERE user_id = :user AND medal = :medal AND revoked_at IS NULL").param("user", userId).param("medal", key).update() > 0;
    }

    /** Nach dem Löschen aller Einsätze: Was auf ihnen beruht, lässt sich neu verdienen. Alles andere bleibt. */
    @Transactional
    public void forgetMissions() {
        List<String> keys = plan().medals().stream().filter(m -> FROM_MISSIONS.contains(m.metric())).map(Medal::key).toList();
        if (!keys.isEmpty()) {
            db.sql("DELETE FROM user_medals WHERE medal IN (:keys)").param("keys", keys).update();
        }
    }

    /** Was sich aus den eigenen Einsätzen zählen lässt, auf einmal. Bei vielen Einsätzen dauert jeder Durchgang. */
    private Map<String, Long> own(long userId) {
        Map<String, Long> result = new HashMap<>();
        db.sql("SELECT m.org, count(*) AS n, count(*) FILTER (WHERE m.alliance_id IS NOT NULL) AS shared, count(*) FILTER (WHERE m.call_correct) AS calls " + OWN + "GROUP BY m.org")
                .param("user", userId).query(rs -> {
                    result.put(Metric.MISSIONS + ":" + rs.getString("org"), rs.getLong("n"));
                    result.merge(Metric.MISSIONS + ":null", rs.getLong("n"), Long::sum);
                    result.merge(Metric.SHARED + ":null", rs.getLong("shared"), Long::sum);
                    result.merge(Metric.CALLS + ":null", rs.getLong("calls"), Long::sum);
                });
        return result;
    }

    private long value(long userId, Metric metric) {
        String sql = switch (metric) {
            case HELPED -> ELSEWHERE + "AND m.user_id <> :user AND NOT m.major";
            case MAJORS -> ELSEWHERE + "AND m.major AND m.alliance_event_id IS NULL";
            case PERSONS -> "SELECT count(*) FROM mission_persons p WHERE p.mission_id IN (SELECT m.id " + OWN + ")";
            case BEST_DAY -> DAYS + "SELECT coalesce(max(n), 0) FROM days";
            case STREAK -> DAYS + "SELECT coalesce(max(n), 0) FROM (SELECT count(*) AS n FROM (SELECT day - (row_number() OVER (ORDER BY day))::int AS run "
                    + "FROM days) x GROUP BY run) y";
            case MEMBER_DAYS -> "SELECT extract(day FROM now() - created_at)::bigint FROM users WHERE id = :user";
            case ALLIANCE_DAYS -> "SELECT coalesce(max(extract(day FROM now() - joined_at)::bigint), 0) FROM alliance_members WHERE user_id = :user";
            case POINTS -> "SELECT rank_points FROM users WHERE id = :user";
            case BUILDINGS -> "SELECT count(*) FROM buildings WHERE user_id = :user AND alliance_id IS NULL";
            case VEHICLES -> "SELECT count(*) FROM vehicles WHERE user_id = :user";
            case STAFF -> "SELECT count(*) FROM personnel WHERE user_id = :user";
            case ORGS -> "SELECT count(DISTINCT t.org) FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id WHERE v.user_id = :user";
            // Die ersten drei zählt own(). Fehlt dort etwas, gibt es noch keine.
            case MISSIONS, SHARED, CALLS, MANUAL -> "SELECT 0 WHERE :user > 0";
        };
        return db.sql(sql).param("user", userId).query(Long.class).single();
    }
}
