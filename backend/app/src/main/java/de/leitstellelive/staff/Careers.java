package de.leitstellelive.staff;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.users.InboxService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Laufbahn des Personals: Einsätze bringen Dienstgrade, die Jahre bringen den Ruhestand. Wer geht, arbeitet vorher seine
 * Nachfolge ein, deshalb bleiben Platz im Fahrzeug und Ausbildungen erhalten. Nur der Dienstgrad beginnt von vorn.
 */
@Service
public class Careers {

    private static final Logger log = LoggerFactory.getLogger(Careers.class);
    static final String FEATURE = "feature.careers";
    /** Liste der Dienstgrade je Organisation, der niedrigste zuerst. */
    public static final String RANKS = "texts.ranks.";
    private static final int BATCH = 500;

    private record Step(long userId, String org, boolean volunteer, int missions) {
    }

    private record Leaving(long id, long userId, long buildingId, String name, String org, boolean volunteer, int missions, int age) {
    }

    private final JdbcClient db;
    private final GameSettings settings;
    private final EconomyService economy;
    private final InboxService inbox;
    private final BuildingService buildings;
    private final TransactionTemplate tx;
    private final Queue<Long> finished = new ConcurrentLinkedQueue<>();

    Careers(JdbcClient db, GameSettings settings, EconomyService economy, InboxService inbox, BuildingService buildings, TransactionTemplate tx) {
        this.db = db;
        this.settings = settings;
        this.economy = economy;
        this.inbox = inbox;
        this.buildings = buildings;
        this.tx = tx;
    }

    boolean active() {
        return settings.getBoolean(FEATURE);
    }

    /** Lebensjahre: So viele Tage im Spiel machen ein Jahr aus. */
    int age(int startAge, Instant hiredAt) {
        return startAge + (int) (Duration.between(hiredAt, Sql.now()).toDays() / Math.max(1, settings.getLong("staff.yearDays")));
    }

    /** Jeder weitere Dienstgrad braucht mehr Einsätze als der davor: das Einfache, Vierfache, Neunfache … */
    String rank(String org, boolean volunteer, int missions) {
        List<String> names = settings.getStrings(RANKS + (volunteer && org.equals("fire") ? "volunteer" : org));
        return names.isEmpty() ? null : names.get(level(names.size(), missions));
    }

    private int level(int ranks, int missions) {
        long step = Math.max(1, settings.getLong("staff.rankMissions"));
        return (int) Math.min(ranks - 1, Math.floor(Math.sqrt((double) missions / step)));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionFinished event) {
        if (event.success() && active()) {
            finished.add(event.missionId());
        }
    }

    /** Wer am Einsatzort war, bekommt den Einsatz angerechnet. Befördert wird sofort, dafür gibt es eine kleine Prämie. */
    @Scheduled(fixedDelayString = "${app.careers-pause:1500}")
    public synchronized void flush() {
        for (Long next = finished.poll(); next != null; next = finished.poll()) {
            long missionId = next;
            try {
                tx.executeWithoutResult(status -> credit(missionId));
            } catch (RuntimeException e) {
                log.warn("Einsatz {} nicht für die Laufbahn gezählt", missionId, e);
            }
        }
    }

    private void credit(long missionId) {
        // In fester Reihenfolge gesperrt, sonst blockierten sich zwei Einsätze derselben Wache.
        List<Step> steps = db.sql("""
                        WITH crew AS (
                            SELECT p.id FROM personnel p WHERE p.vehicle_id IN (
                                SELECT mv.vehicle_id FROM mission_vehicles mv JOIN missions m ON m.id = mv.mission_id
                                WHERE mv.mission_id = :id AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')
                                    AND (mv.state = 'ON_SITE' OR mv.transported OR mv.released_at >= mv.arrive_at))
                                AND p.course_id IS NULL AND p.trip_vehicle_id IS NULL ORDER BY p.id FOR UPDATE)
                        UPDATE personnel p SET missions = p.missions + 1 FROM crew, buildings b, building_types t
                        WHERE p.id = crew.id AND b.id = p.building_id AND t.id = b.type_id
                        RETURNING p.user_id, t.org, b.volunteer, p.missions""").param("id", missionId)
                .query((rs, i) -> new Step(rs.getLong(1), rs.getString(2), rs.getBoolean(3), rs.getInt(4))).list();
        Map<Long, Integer> promoted = new TreeMap<>();
        for (Step step : steps) {
            int ranks = settings.getStrings(RANKS + (step.volunteer && step.org.equals("fire") ? "volunteer" : step.org)).size();
            if (ranks > 0 && level(ranks, step.missions) > level(ranks, step.missions - 1)) {
                promoted.merge(step.userId, 1, Integer::sum);
            }
        }
        long bonus = settings.getLong("staff.promotionCredits");
        if (bonus > 0) {
            promoted.forEach((userId, count) -> economy.book(userId, bonus * count,
                    count == 1 ? "Beförderung einer Einsatzkraft" : "Beförderung von " + count + " Einsatzkräften", "promotion", missionId));
        }
    }

    /** Verabschiedet, wer das Alter erreicht hat und gerade auf der Wache ist. */
    @Scheduled(fixedDelayString = "${app.retirement-pause:3600000}", initialDelayString = "${app.retirement-pause:600000}")
    public void retire() {
        if (!active()) {
            return;
        }
        List<Leaving> due = db.sql("""
                        SELECT p.id, p.user_id, p.building_id, p.name, t.org, b.volunteer, p.missions, p.start_age, p.hired_at
                        FROM personnel p JOIN buildings b ON b.id = p.building_id JOIN building_types t ON t.id = b.type_id
                            LEFT JOIN vehicles v ON v.id = p.vehicle_id
                        WHERE p.course_id IS NULL AND p.trip_vehicle_id IS NULL AND (v.id IS NULL OR v.status IN (2, 6) AND NOT v.school_trip AND v.staging_id IS NULL)
                            AND p.hired_at <= now() - make_interval(days => ((:age - p.start_age) * :year)::integer)
                        ORDER BY p.user_id, p.id LIMIT :batch""").param("age", settings.getLong("staff.retireAge")).param("year", Math.max(1, settings.getLong("staff.yearDays")))
                .param("batch", BATCH).query((rs, i) -> new Leaving(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4), rs.getString(5), rs.getBoolean(6),
                        rs.getInt(7), age(rs.getInt(8), Sql.instant(rs, "hired_at")))).list();
        Map<Long, List<Leaving>> byUser = new TreeMap<>();
        due.forEach(l -> byUser.computeIfAbsent(l.userId, id -> new ArrayList<>()).add(l));
        byUser.forEach((userId, list) -> {
            try {
                tx.executeWithoutResult(status -> farewell(userId, list));
            } catch (RuntimeException e) {
                log.warn("Ruhestand für Spieler {} nicht verbucht", userId, e);
            }
        });
    }

    private void farewell(long userId, List<Leaving> leaving) {
        List<String> lines = new ArrayList<>();
        Map<Long, String> stations = new TreeMap<>();
        leaving.stream().map(Leaving::buildingId).distinct().sorted().forEach(id -> buildings.lock(id).ifPresent(b -> {
            stations.put(id, b.name());
            buildings.changed(b);
        }));
        for (Leaving person : leaving) {
            String successor = settings.randomName();
            if (db.sql("UPDATE personnel SET name = :name, start_age = 18 + floor(random() * 10)::integer, hired_at = now(), missions = 0 WHERE id = :id AND building_id = :building")
                    .param("name", successor).param("id", person.id).param("building", person.buildingId).update() == 1) {
                String rank = rank(person.org, person.volunteer, person.missions);
                lines.add(person.name + " (" + person.age + (rank == null ? "" : ", " + rank) + ", " + person.missions + " Einsätze), " + stations.get(person.buildingId)
                        + ". Nachfolge: " + successor + ".");
            }
        }
        if (!lines.isEmpty()) {
            int shown = Math.min(30, lines.size());
            inbox.send(userId, lines.size() == 1 ? "Verabschiedung in den Ruhestand" : lines.size() + " Verabschiedungen in den Ruhestand",
                    String.join("\n", lines.subList(0, shown)) + (lines.size() > shown ? "\nund " + (lines.size() - shown) + " weitere." : "")
                            + "\n\nDie Nachfolge ist eingearbeitet: Ausbildungen und Platz im Fahrzeug bleiben erhalten.");
        }
    }
}
