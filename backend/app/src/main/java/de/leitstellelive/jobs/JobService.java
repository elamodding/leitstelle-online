package de.leitstellelive.jobs;

import static de.leitstellelive.core.Sql.instant;
import static de.leitstellelive.core.Sql.ts;

import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Plant Jobs. Läuft in der Transaktion des Aufrufers, Zustand und Folge-Job sind also immer konsistent. */
@Service
public class JobService {

    private final JdbcClient db;

    public JobService(JdbcClient db) {
        this.db = db;
    }

    public void schedule(String type, long refId, Instant runAt) {
        db.sql("INSERT INTO jobs (type, ref_id, run_at) VALUES (:type, :ref, :at)")
                .param("type", type).param("ref", refId).param("at", ts(runAt)).update();
    }

    /** Plant den Job nur, wenn für diese Referenz noch keiner existiert. */
    public void scheduleUnique(String type, long refId, Instant runAt) {
        db.sql("INSERT INTO jobs (type, ref_id, run_at, unique_key) VALUES (:type, :ref, :at, :key) "
                        + "ON CONFLICT (unique_key) DO NOTHING")
                .param("type", type).param("ref", refId).param("at", ts(runAt))
                .param("key", type + ":" + refId).update();
    }

    /** Setzt den Termin neu, auch wenn der Job gerade läuft. Dessen eigener neuer Termin gilt dann nicht mehr. */
    public void replaceUnique(String type, long refId, Instant runAt) {
        db.sql("INSERT INTO jobs (type, ref_id, run_at, unique_key) VALUES (:type, :ref, :at, :key) "
                        + "ON CONFLICT (unique_key) DO UPDATE SET run_at = excluded.run_at, claimed_until = NULL, "
                        + "attempts = 0, last_error = NULL")
                .param("type", type).param("ref", refId).param("at", ts(runAt))
                .param("key", type + ":" + refId).update();
    }

    /** Zieht einen noch nicht laufenden Job vor, falls er später geplant ist. */
    public void pullForward(String type, long refId, Instant latest) {
        db.sql("UPDATE jobs SET run_at = :at WHERE unique_key = :key AND run_at > :at AND claimed_until IS NULL")
                .param("at", ts(latest)).param("key", type + ":" + refId).update();
    }

    /** Verwirft einen mit {@link #scheduleUnique} geplanten, noch nicht laufenden Job. */
    public void cancelUnique(String type, long refId) {
        db.sql("DELETE FROM jobs WHERE unique_key = :key AND claimed_until IS NULL")
                .param("key", type + ":" + refId).update();
    }

    /** @param failed wartet nach einem Fehler auf den nächsten Versuch */
    public record Summary(String type, long count, long overdue, long failed, Instant next) {
    }

    public record Stuck(long id, String type, long refId, Instant runAt, int attempts, String error) {
    }

    public List<Summary> summary() {
        return db.sql("SELECT type, count(*) AS n, count(*) FILTER (WHERE run_at < now() - interval '1 minute') AS overdue, "
                        + "count(*) FILTER (WHERE last_error IS NOT NULL) AS failed, min(run_at) AS next FROM jobs "
                        + "GROUP BY type ORDER BY type")
                .query((rs, i) -> new Summary(rs.getString("type"), rs.getLong("n"), rs.getLong("overdue"),
                        rs.getLong("failed"), instant(rs, "next"))).list();
    }

    /** Überfällige und gescheiterte Jobs. */
    public List<Stuck> stuck(Instant before) {
        return db.sql("SELECT * FROM jobs WHERE run_at < :before OR last_error IS NOT NULL ORDER BY run_at LIMIT 50")
                .param("before", ts(before)).query((rs, i) -> new Stuck(rs.getLong("id"), rs.getString("type"),
                        rs.getLong("ref_id"), instant(rs, "run_at"), rs.getInt("attempts"), rs.getString("last_error")))
                .list();
    }

    /** Lässt hängende Jobs sofort neu laufen. Wer gerade noch arbeitet, behält seine Reservierung. */
    public int restart(Instant before) {
        return db.sql("UPDATE jobs SET run_at = now(), claimed_until = NULL, attempts = 0, last_error = NULL "
                        + "WHERE (run_at < :before OR last_error IS NOT NULL) "
                        + "AND (claimed_until IS NULL OR claimed_until < now())")
                .param("before", ts(before)).update();
    }

    public long overdue(Instant before) {
        return db.sql("SELECT count(*) FROM jobs WHERE run_at < :t").param("t", ts(before)).query(Long.class).single();
    }
}
