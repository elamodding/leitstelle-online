package de.leitstellelive.jobs;

import static de.leitstellelive.core.Sql.ts;

import java.time.Instant;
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

    public long overdue(Instant before) {
        return db.sql("SELECT count(*) FROM jobs WHERE run_at < :t").param("t", ts(before)).query(Long.class).single();
    }
}
