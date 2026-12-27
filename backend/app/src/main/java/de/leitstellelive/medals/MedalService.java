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
    private static final String ELSEWHERE = "SELECT count(DISTINCT m.id) FROM vehicles v JOIN mission_vehicles mv ON mv.vehicle_id = v.id JOIN missions m ON m.id = mv.mission_id "
            + "WHERE v.user_id = :user AND m.state = 'DONE' AND (mv.state = 'ON_SITE' OR mv.transported OR mv.released_at >= mv.arrive_at) ";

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
        Map<String, Instant> earned = earned(userId);
        return plan().medals().stream().filter(m -> earned.containsKey(m.key())).map(m -> new Earned(m, earned.get(m.key())))
                .sorted((a, b) -> b.earnedAt.compareTo(a.earnedAt)).toList();
    }

    /** Alle Auszeichnungen mit dem eigenen Stand. */
    public List<Progress> progress(long userId) {
        Map<String, Instant> earned = earned(userId);
        Map<String, Long> values = new HashMap<>();
        return plan().medals().stream().map(m -> new Progress(m, earned.get(m.key()), values.computeIfAbsent(m.metric() + ":" + m.org(), k -> value(userId, m)))).toList();
    }

    private Map<String, Instant> earned(long userId) {
        Map<String, Instant> result = new HashMap<>();
        db.sql("SELECT medal, earned_at FROM user_medals WHERE user_id = :user").param("user", userId).query(rs -> {
            result.put(rs.getString(1), Sql.instant(rs, "earned_at"));
        });
        return result;
    }

    /** Wie viele Spieler jede Auszeichnung haben. */
    public Map<String, Long> holders() {
        Map<String, Long> result = new HashMap<>();
        db.sql("SELECT medal, count(*) FROM user_medals GROUP BY medal").query(rs -> {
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
        Map<String, Instant> earned = earned(userId);
        Map<String, Long> values = new HashMap<>();
        List<Medal> fresh = new ArrayList<>();
        for (Medal medal : plan().medals()) {
            // Gezählt wird nur, was noch fehlt.
            if (!earned.containsKey(medal.key()) && medal.metric() != Metric.MANUAL
                    && values.computeIfAbsent(medal.metric() + ":" + medal.org(), k -> value(userId, medal)) >= medal.target()) {
                fresh.add(medal);
            }
        }
        return fresh.isEmpty() ? fresh : tx.execute(s -> give(userId, fresh));
    }

    /** @return die davon wirklich neu verliehenen */
    @Transactional
    public List<Medal> give(long userId, List<Medal> medals) {
        List<Medal> given = medals.stream().filter(m -> db.sql("INSERT INTO user_medals (user_id, medal) VALUES (:user, :medal) ON CONFLICT DO NOTHING")
                .param("user", userId).param("medal", m.key()).update() > 0).toList();
        long credits = given.stream().mapToLong(Medal::credits).sum();
        if (credits > 0) {
            economy.book(userId, credits, given.size() == 1 ? "Auszeichnung: " + given.get(0).name() : given.size() + " Auszeichnungen", "medal", null);
        }
        if (!given.isEmpty()) {
            events.publishEvent(new MedalsEarned(userId, given.stream().map(Medal::name).toList(), credits));
        }
        return given;
    }

    /** Die Credits dafür behält der Spieler. */
    @Transactional
    public boolean take(long userId, String key) {
        return db.sql("DELETE FROM user_medals WHERE user_id = :user AND medal = :medal").param("user", userId).param("medal", key).update() > 0;
    }

    private long value(long userId, Medal medal) {
        String sql = switch (medal.metric()) {
            case MISSIONS -> "SELECT count(*) " + OWN + (medal.org() == null ? "" : "AND m.org = :org");
            case HELPED -> ELSEWHERE + "AND m.user_id <> :user AND NOT m.major";
            case MAJORS -> ELSEWHERE + "AND m.major AND m.alliance_event_id IS NULL";
            case SHARED -> "SELECT count(*) " + OWN + "AND m.alliance_id IS NOT NULL";
            case PERSONS -> "SELECT count(*) FROM mission_persons p WHERE p.mission_id IN (SELECT m.id " + OWN + ")";
            case CALLS -> "SELECT count(*) " + OWN + "AND m.call_correct";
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
            case MANUAL -> "SELECT 0 WHERE :user > 0";
        };
        var statement = db.sql(sql).param("user", userId);
        return (sql.contains(":org") ? statement.param("org", medal.org()) : statement).query(Long.class).single();
    }
}
