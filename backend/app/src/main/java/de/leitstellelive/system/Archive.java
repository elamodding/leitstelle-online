package de.leitstellelive.system;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.medals.MedalService;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Löscht nachts beendete Einsätze und Buchungen nach {@code archive.months} Monaten. Was Laufbahn, Auszeichnungen und Verbundzahlen
 * daraus zählen, bleibt in den Tabellen {@code archived_…} als Summe stehen. Jede Zahl steht damit genau einmal irgendwo.
 */
@Component
public class Archive {

    /** Kürzer geht nicht, die Statistik der Spieler vergleicht 30 Tage mit den 30 davor. */
    private static final int LEAST_MONTHS = 3;
    private static final int MISSIONS = 500;
    private static final int BOOKINGS = 2_000;
    /** Höchstens so viele Portionen je Nacht, der Rest folgt in der nächsten. */
    private static final int ROUNDS = 200;

    private static final Logger LOG = LoggerFactory.getLogger(Archive.class);
    private static final String DAY = "(m.finished_at AT TIME ZONE 'Europe/Berlin')::date";
    /** Eigene Einsätze der Laufbahn, siehe ActivityStatistics. */
    private static final String COUNTED = "m.id IN (:ids) AND NOT m.major AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE') ";
    /** Davon die für Auszeichnungen, siehe MedalService. */
    private static final String OWN = COUNTED + "AND m.state = 'DONE' AND m.dispatcher IS NULL ";
    /** Einsätze, an denen ein Fahrzeug des Spielers wirklich angekommen ist, siehe MedalService. */
    private static final String ARRIVED = "FROM mission_vehicles mv JOIN missions m ON m.id = mv.mission_id WHERE m.id IN (:ids) AND m.state = 'DONE' AND mv.user_id IS NOT NULL "
            + "AND (mv.state = 'ON_SITE' OR mv.transported OR mv.released_at >= mv.arrive_at) ";
    /** Aus Käufen berechnen sich Verkaufspreis und Erstattung beim Abriss. Sie bleiben, solange es das Gekaufte gibt. */
    private static final String PURCHASE = "(t.ref_type IN ('building', 'vehicle-order') AND EXISTS (SELECT 1 FROM buildings x WHERE x.id = t.ref_id) "
            + "OR t.ref_type IN ('vehicle', 'trade') AND EXISTS (SELECT 1 FROM vehicles x WHERE x.id = t.ref_id) "
            + "OR t.ref_type = 'equipment' AND EXISTS (SELECT 1 FROM equipment x WHERE x.id = t.ref_id))";

    private final JdbcClient db;
    private final GameSettings settings;
    private final TransactionTemplate tx;

    Archive(JdbcClient db, GameSettings settings, TransactionTemplate tx) {
        this.db = db;
        this.settings = settings;
        this.tx = tx;
    }

    /** Wie lange es wirklich dauert, wenn {@code set} eingestellt ist. */
    public static long months(long set) {
        return Math.max(LEAST_MONTHS, set);
    }

    /** Was davor beendet oder gebucht wurde, wird gelöscht, {@code null}: nichts. */
    public static Instant limit(GameSettings settings) {
        long months = settings.getLong("archive.months");
        return months <= 0 ? null : Sql.now().atZone(ZoneOffset.UTC).minusMonths(months(months)).toInstant();
    }

    @Scheduled(cron = "0 23 3 * * *", zone = "Europe/Berlin")
    public void run() {
        Instant limit = limit(settings);
        if (limit == null) {
            return;
        }
        long missions = rounds("Einsätze", () -> missions(limit));
        // Behaltene Käufe liegen sonst bei jeder Portion wieder vorn.
        AtomicLong last = new AtomicLong();
        long bookings = rounds("Buchungen", () -> bookings(limit, last)) + rounds("Verbundsbuchungen", () -> allianceBookings(limit));
        if (missions + bookings > 0) {
            LOG.info("Nach Ablauf der Frist gelöscht: {} Einsätze und {} Buchungen", missions, bookings);
        }
    }

    /** Jede Portion für sich. Scheitert eine, bleibt sie vollständig stehen, und die nächste Nacht versucht es wieder. */
    private long rounds(String what, IntSupplier batch) {
        long sum = 0;
        try {
            for (int i = 0; i < ROUNDS; i++) {
                Integer done = tx.execute(s -> batch.getAsInt());
                if (done == null || done == 0) {
                    break;
                }
                sum += done;
            }
        } catch (RuntimeException e) {
            LOG.warn("Alte {} nicht vollständig gelöscht", what, e);
        }
        return sum;
    }

    private int missions(Instant limit) {
        // Wer gerade in der Übungsstadt spielt, bekommt danach seinen alten Stand zurück. So lange bleibt alles, wie es ist.
        List<Long> ids = db.sql("SELECT m.id FROM missions m WHERE m.state <> 'OPEN' AND m.finished_at < :limit "
                        + "AND NOT EXISTS (SELECT 1 FROM users u WHERE u.id = m.user_id AND u.practice_json IS NOT NULL) "
                        + "AND NOT EXISTS (SELECT 1 FROM vehicles v WHERE v.current_mission_id = m.id) AND NOT EXISTS (SELECT 1 FROM vehicle_queue q WHERE q.mission_id = m.id) "
                        + "AND NOT EXISTS (SELECT 1 FROM dropped_containers c WHERE c.mission_id = m.id) ORDER BY m.finished_at LIMIT " + MISSIONS + " FOR UPDATE OF m SKIP LOCKED")
                .param("limit", Sql.ts(limit)).query(Long.class).list();
        if (ids.isEmpty()) {
            return 0;
        }
        for (String sum : List.of(
                "INSERT INTO archived_days AS a (user_id, day, org, done, own) SELECT m.user_id, " + DAY + ", m.org, count(*), count(*) FILTER (WHERE m.dispatcher IS NULL) FROM missions m WHERE " + COUNTED
                        + "AND m.state = 'DONE' GROUP BY 1, 2, 3 ON CONFLICT (user_id, day, org) DO UPDATE SET done = a.done + excluded.done, own = a.own + excluded.own",
                "INSERT INTO archived_keywords AS a (user_id, org, keyword, n, shared, calls, guards, chases, nights, weekends, holidays) SELECT x.user_id, " + MedalService.TALLY + " FROM (SELECT m.user_id, " + MedalService.TRAITS
                        + " FROM missions m WHERE " + OWN + ") x GROUP BY x.user_id, org, keyword ON CONFLICT (user_id, org, keyword) DO UPDATE SET n = a.n + excluded.n, shared = a.shared + excluded.shared, "
                        + "calls = a.calls + excluded.calls, guards = a.guards + excluded.guards, chases = a.chases + excluded.chases, nights = a.nights + excluded.nights, "
                        + "weekends = a.weekends + excluded.weekends, holidays = a.holidays + excluded.holidays",
                "INSERT INTO archived_players AS a (user_id, finished, expired) SELECT m.user_id, count(*) FILTER (WHERE m.state = 'DONE'), count(*) FILTER (WHERE m.state = 'EXPIRED' AND NOT m.major "
                        + "AND coalesce(m.special, '') NOT IN ('TEST', 'EXERCISE')) FROM missions m WHERE m.id IN (:ids) GROUP BY 1 "
                        + "ON CONFLICT (user_id) DO UPDATE SET finished = a.finished + excluded.finished, expired = a.expired + excluded.expired",
                "INSERT INTO archived_players AS a (user_id, helped, majors, events) SELECT mv.user_id, count(DISTINCT m.id) FILTER (WHERE m.user_id <> mv.user_id AND NOT m.major), "
                        + "count(DISTINCT m.id) FILTER (WHERE m.major AND m.alliance_event_id IS NULL), count(DISTINCT m.id) FILTER (WHERE m.alliance_event_id IS NOT NULL) " + ARRIVED + "GROUP BY 1 "
                        + "ON CONFLICT (user_id) DO UPDATE SET helped = a.helped + excluded.helped, majors = a.majors + excluded.majors, events = a.events + excluded.events",
                "INSERT INTO archived_players AS a (user_id, patients, prisoners) SELECT m.user_id, count(*) FILTER (WHERE p.kind <> 'PRISONER'), count(*) FILTER (WHERE p.kind = 'PRISONER') "
                        + "FROM mission_persons p JOIN missions m ON m.id = p.mission_id WHERE " + OWN + "GROUP BY 1 "
                        + "ON CONFLICT (user_id) DO UPDATE SET patients = a.patients + excluded.patients, prisoners = a.prisoners + excluded.prisoners",
                "INSERT INTO archived_alliances AS a (alliance_id, missions, majors) SELECT m.alliance_id, count(*) FILTER (WHERE NOT m.major OR m.alliance_event_id IS NOT NULL), "
                        + "count(*) FILTER (WHERE m.major AND m.alliance_event_id IS NULL) FROM missions m WHERE m.id IN (:ids) AND m.alliance_id IS NOT NULL AND m.state = 'DONE' GROUP BY 1 "
                        + "ON CONFLICT (alliance_id) DO UPDATE SET missions = a.missions + excluded.missions, majors = a.majors + excluded.majors",
                "UPDATE alliance_events e SET archived_missions = e.archived_missions + x.n, archived_done = e.archived_done + x.done, archived_credits = e.archived_credits + x.credits "
                        + "FROM (SELECT m.alliance_event_id AS id, count(*) AS n, count(*) FILTER (WHERE m.state = 'DONE') AS done, coalesce(sum(m.credits) FILTER (WHERE m.state = 'DONE'), 0) AS credits "
                        + "FROM missions m WHERE m.id IN (:ids) AND m.alliance_event_id IS NOT NULL GROUP BY 1) x WHERE x.id = e.id",
                // Sonst meldete der Bot auf Discord, das Team habe diese Großlage gerade beendet.
                "INSERT INTO discord_posts (kind, ref) SELECT 'global-end', p.ref FROM discord_posts p JOIN missions m ON m.id::text = p.ref WHERE p.kind = 'global-start' AND m.id IN (:ids) "
                        + "ON CONFLICT DO NOTHING",
                "DELETE FROM missions WHERE id IN (:ids)")) {
            db.sql(sum).params(Map.of("ids", ids)).update();
        }
        return ids.size();
    }

    private int bookings(Instant limit, AtomicLong last) {
        List<Long> ids = db.sql("SELECT t.id FROM transactions t WHERE t.id > :last AND t.created_at < :limit AND " + PURCHASE + " IS NOT TRUE AND NOT EXISTS (SELECT 1 FROM users u WHERE u.id = t.user_id "
                        + "AND u.practice_json IS NOT NULL) ORDER BY t.id LIMIT " + BOOKINGS + " FOR UPDATE OF t SKIP LOCKED")
                .param("last", last.get()).param("limit", Sql.ts(limit)).query(Long.class).list();
        if (ids.isEmpty()) {
            return 0;
        }
        last.set(ids.get(ids.size() - 1));
        db.sql("INSERT INTO archived_income AS a (user_id, day, credits, quests) SELECT t.user_id, (t.created_at AT TIME ZONE 'Europe/Berlin')::date, "
                + "coalesce(sum(t.amount) FILTER (WHERE t.amount > 0 AND t.ref_type IN ('mission', 'person')), 0), count(*) FILTER (WHERE t.ref_type = 'quest') "
                + "FROM transactions t WHERE t.id IN (:ids) AND (t.amount > 0 AND t.ref_type IN ('mission', 'person') OR t.ref_type = 'quest') GROUP BY 1, 2 "
                + "ON CONFLICT (user_id, day) DO UPDATE SET credits = a.credits + excluded.credits, quests = a.quests + excluded.quests").param("ids", ids).update();
        return db.sql("DELETE FROM transactions WHERE id IN (:ids)").param("ids", ids).update();
    }

    private int allianceBookings(Instant limit) {
        return db.sql("DELETE FROM alliance_transactions WHERE id IN (SELECT t.id FROM alliance_transactions t WHERE t.created_at < :limit "
                        + "AND NOT (t.building_id IS NOT NULL AND EXISTS (SELECT 1 FROM buildings b WHERE b.id = t.building_id)) ORDER BY t.created_at LIMIT " + BOOKINGS + " FOR UPDATE OF t SKIP LOCKED)")
                .param("limit", Sql.ts(limit)).update();
    }
}
