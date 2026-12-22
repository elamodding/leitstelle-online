package de.leitstellelive.jobs;

import java.time.Instant;

/**
 * Bearbeitet eine Art geplanter Jobs. Handler müssen idempotent sein: Sie prüfen den aktuellen Zustand und
 * ignorieren veraltete Jobs, denn nach einem Absturz kann ein Job erneut laufen.
 */
public interface JobHandler {

    String type();

    /** @return Zeitpunkt der nächsten Ausführung oder {@code null}, wenn der Job erledigt ist */
    Instant run(long refId) throws Exception;
}
