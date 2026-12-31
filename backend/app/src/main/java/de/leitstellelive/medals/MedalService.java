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
    private static final String DAYS = "WITH live AS (SELECT (m.finished_at AT TIME ZONE 'Europe/Berlin')::date AS day, count(*) AS n " + OWN + "GROUP BY 1), "
            // Gelöschte Einsätze stehen nur noch als Summe da, siehe Archive. Ein Tag kann in beiden Teilen vorkommen.
            + "days AS (SELECT day, sum(n) AS n FROM (SELECT day, n FROM live UNION ALL SELECT day, own FROM archived_days WHERE user_id = :user AND own > 0) b GROUP BY day) ";
    /** Fremde Einsätze, an denen ein eigenes Fahrzeug wirklich angekommen ist. */
    private static final String ELSEWHERE = "SELECT count(DISTINCT m.id) FROM mission_vehicles mv JOIN missions m ON m.id = mv.mission_id "
            + "WHERE mv.user_id = :user AND m.state = 'DONE' AND (mv.state = 'ON_SITE' OR mv.transported OR mv.released_at >= mv.arrive_at) ";

    /** Was {@link #TRAITS} je Organisation und Stichwort ergibt. */
    public static final String TALLY = "org, keyword, count(*) AS n, count(*) FILTER (WHERE shared) AS shared, count(*) FILTER (WHERE correct) AS calls, "
            + "count(*) FILTER (WHERE guard) AS guards, count(*) FILTER (WHERE chase) AS chases, "
            + "count(*) FILTER (WHERE extract(hour FROM at) >= 22 OR extract(hour FROM at) < 6) AS nights, count(*) FILTER (WHERE extract(isodow FROM at) > 5) AS weekends, "
            + "count(*) FILTER (WHERE to_char(at, 'MMDD') IN ('1224', '1225', '1226', '1231', '0101')) AS holidays";
    /** Was an einem Einsatz {@code m} für Auszeichnungen zählt. */
    public static final String TRAITS = "m.org, m.keyword, m.alliance_id IS NOT NULL AS shared, m.call_correct AS correct, m.guard, m.flight_json IS NOT NULL AS chase, "
            + "m.finished_at AT TIME ZONE 'Europe/Berlin' AS at";

    private static final Set<Metric> FROM_MISSIONS = Set.of(Metric.MISSIONS, Metric.HELPED, Metric.MAJORS, Metric.SHARED, Metric.PERSONS, Metric.CALLS, Metric.BEST_DAY, Metric.STREAK,
            Metric.DUTY_DAYS, Metric.NIGHTS, Metric.WEEKENDS, Metric.HOLIDAYS, Metric.GUARDS, Metric.CHASES, Metric.PATIENTS, Metric.PRISONERS, Metric.VARIETY, Metric.EVENTS);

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
        return db.sql("SELECT plan_json, edition FROM medal_plan").query((rs, i) -> {
            MedalPlan plan = json.read(rs.getString("plan_json"), PLAN);
            return rs.getInt("edition") < MedalPlan.EDITION ? plan.extended() : plan;
        }).optional().orElse(MedalPlan.DEFAULT);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(MedalPlan plan) {
        Set<String> keys = new HashSet<>();
        if (plan.medals().stream().anyMatch(m -> !keys.add(m.key()))) {
            throw ApiException.badRequest("Zwei Auszeichnungen haben denselben Schlüssel.");
        }
        db.sql("INSERT INTO medal_plan (plan_json, edition) VALUES (:plan::jsonb, :edition) ON CONFLICT (id) DO UPDATE SET plan_json = excluded.plan_json, "
                        + "edition = excluded.edition").param("plan", json.write(plan)).param("edition", MedalPlan.EDITION).update();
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
        Counter counter = new Counter(userId);
        return plan().medals().stream().map(m -> new Progress(m, earned.get(m.key()), counter.of(m))).toList();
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
        Counter counter = new Counter(userId);
        List<Medal> fresh = new ArrayList<>();
        for (Medal medal : plan().medals()) {
            // Gezählt wird nur, was noch fehlt.
            if (!earned.containsKey(medal.key()) && medal.metric() != Metric.MANUAL
                    && counter.of(medal) >= medal.target()) {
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

    /** Stand eines Spielers. Jede Zahl entsteht erst, wenn eine Auszeichnung sie braucht, und dann nur einmal. */
    private class Counter {

        private final long userId;
        private final Map<String, Long> values = new HashMap<>();
        /** Eigene Einsätze je Organisation und Stichwort, das Stichwort schon vorbereitet zum Suchen. */
        private final Map<String, Map<String, Long>> keywords = new HashMap<>();
        private boolean counted;
        private boolean personsCounted;
        private boolean daysCounted;

        Counter(long userId) {
            this.userId = userId;
        }

        long of(Medal medal) {
            String key = medal.metric() + ":" + medal.org();
            return switch (medal.metric()) {
                case MISSIONS -> {
                    count();
                    yield medal.words() == null ? values.getOrDefault(key, 0L) : values.computeIfAbsent(key + ":" + medal.words(), k -> matching(medal));
                }
                case SHARED, CALLS, NIGHTS, WEEKENDS, HOLIDAYS, GUARDS, CHASES, VARIETY -> {
                    count();
                    yield values.getOrDefault(key, 0L);
                }
                case PATIENTS, PRISONERS, PERSONS -> {
                    persons();
                    yield values.getOrDefault(key, 0L);
                }
                case DUTY_DAYS -> {
                    days();
                    yield values.getOrDefault(key, 0L);
                }
                default -> values.computeIfAbsent(key, k -> value(userId, medal.metric()));
            };
        }

        private long matching(Medal medal) {
            List<String> terms = Topic.terms(medal.words());
            return keywords.entrySet().stream().filter(e -> medal.org() == null || medal.org().equals(e.getKey())).flatMap(e -> e.getValue().entrySet().stream())
                    .filter(e -> terms.stream().anyMatch(e.getKey()::contains)).mapToLong(Map.Entry::getValue).sum();
        }

        private void days() {
            if (daysCounted) {
                return;
            }
            daysCounted = true;
            db.sql("SELECT org, count(DISTINCT day) AS n FROM (SELECT DISTINCT m.org, (m.finished_at AT TIME ZONE 'Europe/Berlin')::date AS day " + OWN
                    + "UNION SELECT org, day FROM archived_days WHERE user_id = :user AND own > 0) x GROUP BY GROUPING SETS ((org), ())").param("user", userId).query(rs -> {
                values.put(Metric.DUTY_DAYS + ":" + rs.getString("org"), rs.getLong("n"));
            });
        }

        private void persons() {
            if (personsCounted) {
                return;
            }
            personsCounted = true;
            db.sql("SELECT p.kind, count(*) AS n FROM mission_persons p WHERE p.mission_id IN (SELECT m.id " + OWN + ") GROUP BY p.kind UNION ALL "
                    + "SELECT k.kind, k.n FROM archived_players a, LATERAL (VALUES ('PATIENT', a.patients), ('PRISONER', a.prisoners)) k(kind, n) WHERE a.user_id = :user").param("user", userId).query(rs -> {
                String kind = rs.getString("kind");
                values.merge(Metric.PERSONS + ":null", rs.getLong("n"), Long::sum);
                values.merge((kind.equals("PRISONER") ? Metric.PRISONERS : Metric.PATIENTS) + ":null", rs.getLong("n"), Long::sum);
            });
        }

        /** Was sich aus den eigenen Einsätzen zählen lässt, auf einmal. Bei vielen Einsätzen dauert jeder Durchgang. */
        private void count() {
            if (counted) {
                return;
            }
            counted = true;
            Set<String> different = new HashSet<>();
            db.sql("SELECT " + TALLY + " FROM (SELECT " + TRAITS + " " + OWN + ") x GROUP BY org, keyword UNION ALL "
                            + "SELECT org, keyword, n, shared, calls, guards, chases, nights, weekends, holidays FROM archived_keywords WHERE user_id = :user")
                    .param("user", userId).query(rs -> {
                        String org = rs.getString("org");
                        String keyword = Topic.plain(rs.getString("keyword"));
                        long n = rs.getLong("n");
                        different.add(keyword);
                        keywords.computeIfAbsent(org, k -> new HashMap<>()).merge(keyword, n, Long::sum);
                        values.merge(Metric.MISSIONS + ":" + org, n, Long::sum);
                        values.merge(Metric.MISSIONS + ":null", n, Long::sum);
                        values.merge(Metric.SHARED + ":null", rs.getLong("shared"), Long::sum);
                        values.merge(Metric.CALLS + ":null", rs.getLong("calls"), Long::sum);
                        values.merge(Metric.GUARDS + ":null", rs.getLong("guards"), Long::sum);
                        values.merge(Metric.CHASES + ":null", rs.getLong("chases"), Long::sum);
                        values.merge(Metric.NIGHTS + ":null", rs.getLong("nights"), Long::sum);
                        values.merge(Metric.WEEKENDS + ":null", rs.getLong("weekends"), Long::sum);
                        values.merge(Metric.HOLIDAYS + ":null", rs.getLong("holidays"), Long::sum);
                    });
            values.put(Metric.VARIETY + ":null", (long) different.size());
        }
    }

    /** Zählt dazu, was von gelöschten Einsätzen übrig ist. */
    private static String archived(String column, String count) {
        return "SELECT (" + count + ") + coalesce((SELECT " + column + " FROM archived_players WHERE user_id = :user), 0)";
    }

    private long value(long userId, Metric metric) {
        String sql = switch (metric) {
            case HELPED -> archived("helped", ELSEWHERE + "AND m.user_id <> :user AND NOT m.major");
            case MAJORS -> archived("majors", ELSEWHERE + "AND m.major AND m.alliance_event_id IS NULL");
            case EVENTS -> archived("events", ELSEWHERE + "AND m.alliance_event_id IS NOT NULL");
            case QUESTS -> "SELECT (SELECT count(*) FROM transactions WHERE user_id = :user AND ref_type = 'quest') + (SELECT coalesce(sum(quests), 0) FROM archived_income WHERE user_id = :user)::bigint";
            case TRAINED -> "SELECT count(*) FROM personnel WHERE user_id = :user AND trainings_json NOT IN ('[]'::jsonb, '{}'::jsonb)";
            case VETERAN -> "SELECT coalesce(max(missions), 0) FROM personnel WHERE user_id = :user";
            case FRIENDS -> "SELECT count(*) FROM friendships WHERE accepted_at IS NOT NULL AND :user IN (from_id, to_id)";
            case BEST_DAY -> DAYS + "SELECT coalesce(max(n), 0)::bigint FROM days";
            case STREAK -> DAYS + "SELECT coalesce(max(n), 0) FROM (SELECT count(*) AS n FROM (SELECT day - (row_number() OVER (ORDER BY day))::int AS run "
                    + "FROM days) x GROUP BY run) y";
            case MEMBER_DAYS -> "SELECT extract(day FROM now() - created_at)::bigint FROM users WHERE id = :user";
            case ALLIANCE_DAYS -> "SELECT coalesce(max(extract(day FROM now() - joined_at)::bigint), 0) FROM alliance_members WHERE user_id = :user";
            case POINTS -> "SELECT rank_points FROM users WHERE id = :user";
            case BUILDINGS -> "SELECT count(*) FROM buildings WHERE user_id = :user AND alliance_id IS NULL";
            case VEHICLES -> "SELECT count(*) FROM vehicles WHERE user_id = :user";
            case STAFF -> "SELECT count(*) FROM personnel WHERE user_id = :user";
            case ORGS -> "SELECT count(DISTINCT t.org) FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id WHERE v.user_id = :user";
            // Alles andere zählt der Counter selbst.
            case MISSIONS, SHARED, CALLS, NIGHTS, WEEKENDS, HOLIDAYS, GUARDS, CHASES, VARIETY, PATIENTS, PRISONERS, PERSONS, DUTY_DAYS, MANUAL -> "SELECT 0 WHERE :user > 0";
        };
        return db.sql(sql).param("user", userId).query(Long.class).single();
    }
}
