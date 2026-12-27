package de.leitstellelive.quests;

import de.leitstellelive.core.GameEvents.CampaignFinished;
import de.leitstellelive.core.GameEvents.CourseFinished;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.PurchaseRefunded;
import de.leitstellelive.core.GameEvents.VehicleBought;
import de.leitstellelive.core.GameEvents.WorkDone;
import de.leitstellelive.quests.QuestPlan.Metric;
import de.leitstellelive.quests.QuestService.Count;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sammelt, was Spieler leisten, und verbucht es kurz darauf in eigenen Transaktionen. So warten Einsätze nie auf Missionen, und viele
 * Ankünfte auf einmal ergeben eine einzige Änderung. Stürzt der Server ab, fehlen höchstens die letzten Sekunden.
 */
@Component
@ConditionalOnWebApplication
public class QuestCounter {

    private static final Logger log = LoggerFactory.getLogger(QuestCounter.class);
    private static final int BIG = 4;

    private record Finished(long ownerId, String org, boolean shared, boolean major, boolean event, boolean automatic, boolean callCorrect, int persons) {
    }

    private final Queue<Object> waiting = new ConcurrentLinkedQueue<>();
    private final JdbcClient db;
    private final QuestService quests;

    QuestCounter(JdbcClient db, QuestService quests) {
        this.db = db;
        this.quests = quests;
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionFinished e) {
        if (e.success()) {
            waiting.add(e);
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CourseFinished e) {
        waiting.add(e);
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CampaignFinished e) {
        waiting.add(e);
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(WorkDone e) {
        waiting.add(e);
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(VehicleBought e) {
        waiting.add(e);
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(PurchaseRefunded e) {
        waiting.add(e);
    }

    @Scheduled(fixedDelayString = "${app.quests-pause:1500}")
    public synchronized void flush() {
        Map<Long, List<Count>> counts = new TreeMap<>();
        for (Object event = waiting.poll(); event != null; event = waiting.poll()) {
            try {
                collect(event, counts);
            } catch (RuntimeException e) {
                log.warn("Fortschritt für Missionen nicht gezählt", e);
            }
        }
        counts.forEach((userId, list) -> {
            try {
                quests.count(userId, list);
            } catch (RuntimeException e) {
                log.warn("Fortschritt für Missionen nicht verbucht, Spieler {}", userId, e);
            }
        });
    }

    private void collect(Object event, Map<Long, List<Count>> counts) {
        if (event instanceof MissionFinished e) {
            finished(e, counts);
        } else if (event instanceof CourseFinished e) {
            put(counts, e.userId(), Metric.TRAINED, null, e.participants());
        } else if (event instanceof CampaignFinished e) {
            put(counts, e.userId(), Metric.RECRUITED, null, e.joined());
        } else if (event instanceof WorkDone e) {
            put(counts, e.userId(), Metric.BUILT, null, 1);
        } else if (event instanceof VehicleBought e) {
            put(counts, e.userId(), Metric.VEHICLES, null, 1);
        } else if (event instanceof PurchaseRefunded e) {
            put(counts, e.userId(), Metric.BUILT, null, -e.works());
            e.vehicles().forEach(at -> counts.computeIfAbsent(e.userId(), id -> new ArrayList<>()).add(new Count(Metric.VEHICLES, null, -1, at)));
        }
    }

    private void finished(MissionFinished e, Map<Long, List<Count>> counts) {
        Finished mission = db.sql("SELECT user_id, org, alliance_id IS NOT NULL AS shared, major, alliance_event_id IS NOT NULL AS event, dispatcher IS NOT NULL AS automatic, "
                        + "coalesce(call_correct, false) AS correct, (SELECT count(*) FROM mission_persons p WHERE p.mission_id = m.id) AS persons "
                        + "FROM missions m WHERE id = :id AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')").param("id", e.missionId())
                .query((rs, i) -> new Finished(rs.getLong("user_id"), rs.getString("org"), rs.getBoolean("shared"), rs.getBoolean("major"), rs.getBoolean("event"),
                        rs.getBoolean("automatic"), rs.getBoolean("correct"), rs.getInt("persons"))).optional().orElse(null);
        if (mission == null) {
            return;
        }
        // Jedes Fahrzeug zählt einmal, und nur, wenn es wirklich dort war. Alarmieren und zurückrufen bringt nichts.
        Map<Long, Map<String, Integer>> vehicles = new TreeMap<>();
        db.sql("SELECT v.user_id, t.org, count(DISTINCT v.id) FROM mission_vehicles mv JOIN vehicles v ON v.id = mv.vehicle_id "
                        + "JOIN vehicle_types t ON t.id = v.type_id WHERE mv.mission_id = :id "
                        + "AND (mv.state = 'ON_SITE' OR mv.transported OR mv.released_at >= mv.arrive_at) GROUP BY 1, 2")
                .param("id", e.missionId()).query(rs -> {
                    vehicles.computeIfAbsent(rs.getLong(1), id -> new TreeMap<>()).put(rs.getString(2), rs.getInt(3));
                });
        e.credits().forEach((userId, credits) -> {
            boolean own = userId == mission.ownerId && !mission.major;
            // Was Disponenten allein erledigen, ist nicht die Leistung des Spielers.
            if (credits <= 0 || own && mission.automatic) {
                return;
            }
            put(counts, userId, Metric.MISSIONS, mission.org, 1);
            put(counts, userId, Metric.EARNED, null, credits);
            put(counts, userId, Metric.PERSONS, null, mission.persons);
            Map<String, Integer> arrived = vehicles.getOrDefault(userId, Map.of());
            arrived.forEach((org, number) -> put(counts, userId, Metric.ARRIVALS, org, number));
            put(counts, userId, Metric.BIG, null, arrived.values().stream().mapToInt(n -> n).sum() >= BIG ? 1 : 0);
            put(counts, userId, Metric.MAJORS, null, mission.major && !mission.event ? 1 : 0);
            put(counts, userId, Metric.HELPED, null, own || mission.major && !mission.event ? 0 : 1);
            put(counts, userId, Metric.SHARED, null, own && mission.shared ? 1 : 0);
            put(counts, userId, Metric.CALLS, null, own && mission.callCorrect ? 1 : 0);
        });
    }

    private static void put(Map<Long, List<Count>> counts, long userId, Metric metric, String org, long amount) {
        if (amount != 0) {
            counts.computeIfAbsent(userId, id -> new ArrayList<>()).add(new Count(metric, org, amount, null));
        }
    }
}
