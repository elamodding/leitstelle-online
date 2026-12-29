package de.leitstellelive.jobs;

import static de.leitstellelive.core.Sql.ts;

import jakarta.annotation.PreDestroy;
import de.leitstellelive.realtime.WebSocketConfig;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Führt fällige Jobs aus. Ein Job wird für 60 Sekunden reserviert. Stürzt der Server ab, wird er danach
 * erneut ausgeführt. Fehler führen zu Wiederholungen mit wachsendem Abstand (höchstens 5 Minuten).
 */
@Component
@ConditionalOnWebApplication
class JobWorker {

    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);
    private static final int THREADS = 8;

    private record Job(long id, String type, long refId, int attempts, OffsetDateTime claim) {
    }

    private final JdbcClient db;
    private final Map<String, JobHandler> handlers;
    private final ExecutorService pool = Executors.newFixedThreadPool(THREADS);
    /** Begrenzt reservierte Jobs, damit keine Reservierung in der Warteschlange abläuft. */
    private final Semaphore slots = new Semaphore(THREADS * 4);

    JobWorker(JdbcClient db, List<JobHandler> handlers) {
        this.db = db;
        this.handlers = handlers.stream().collect(Collectors.toMap(JobHandler::type, Function.identity()));
    }

    @Scheduled(fixedDelay = 150, scheduler = WebSocketConfig.PULSE)
    void poll() {
        int free = slots.drainPermits();
        if (free == 0) {
            return;
        }
        List<Job> jobs = List.of();
        try {
            jobs = claim(free);
        } finally {
            slots.release(free - jobs.size());
        }
        jobs.forEach(job -> pool.execute(() -> {
            try {
                execute(job);
            } finally {
                slots.release();
            }
        }));
    }

    private List<Job> claim(int limit) {
        Instant now = Instant.now();
        return db.sql("""
                        UPDATE jobs SET claimed_until = :until, attempts = attempts + 1
                        WHERE id IN (SELECT id FROM jobs
                                     WHERE run_at <= :now AND (claimed_until IS NULL OR claimed_until < :now)
                                     ORDER BY run_at LIMIT :limit FOR UPDATE SKIP LOCKED)
                        RETURNING id, type, ref_id, attempts, claimed_until""")
                .param("until", ts(now.plusSeconds(60))).param("now", ts(now)).param("limit", limit)
                .query((rs, i) -> new Job(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getInt(4),
                        rs.getObject(5, OffsetDateTime.class))).list();
    }

    private void execute(Job job) {
        try {
            JobHandler handler = handlers.get(job.type);
            if (handler == null) {
                throw new IllegalStateException("Kein Handler für Job-Typ " + job.type);
            }
            Instant next = handler.run(job.refId);
            if (next == null) {
                db.sql("DELETE FROM jobs WHERE id = :id AND claimed_until = :claim")
                        .param("id", job.id).param("claim", job.claim).update();
            } else {
                reschedule(job, next, 0, null);
            }
        } catch (Exception e) {
            Duration delay = Duration.ofSeconds(Math.min(300, 1L << Math.min(job.attempts, 9)));
            log.warn("Job {} ({}, Ref {}) fehlgeschlagen, Versuch {}, erneut in {} s: {}",
                    job.id, job.type, job.refId, job.attempts, delay.toSeconds(), e.toString());
            log.debug("Details", e);
            try {
                reschedule(job, Instant.now().plus(delay), job.attempts, e.toString());
            } catch (Exception dbError) {
                // Datenbank nicht erreichbar: Die Reservierung läuft ab, der Job startet dann von selbst neu.
                log.error("Job {} konnte nicht neu geplant werden", job.id, dbError);
            }
        }
    }

    /** Nur solange die eigene Reservierung gilt. Sonst wurde der Job inzwischen neu geplant oder übernommen. */
    private void reschedule(Job job, Instant at, int attempts, String error) {
        db.sql("UPDATE jobs SET run_at = :at, claimed_until = NULL, attempts = :n, last_error = :error "
                        + "WHERE id = :id AND claimed_until = :claim")
                .param("at", ts(at)).param("n", attempts).param("error", error).param("id", job.id)
                .param("claim", job.claim).update();
    }

    @PreDestroy
    void stop() throws InterruptedException {
        pool.shutdown();
        pool.awaitTermination(10, TimeUnit.SECONDS);
    }
}
