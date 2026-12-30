package de.leitstellelive.system;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Lässt nur so viele Spielstände gleichzeitig entstehen, wie in den Speicher passen. Nach einem Neustart fragen alle Spieler zugleich.
 * Ohne Grenze geht der Speicher aus, der Server startet neu, und alle fragen wieder zugleich.
 */
@Component
public class Snapshots {

    private static final Logger log = LoggerFactory.getLogger(Snapshots.class);
    /** So viel Speicher ist je Spielstand eingeplant, der gerade entsteht. */
    private static final long BYTES_EACH = 256L << 20;
    private static final int MOST = 12;
    /** Wer länger warten müsste, fragt von selbst noch einmal. Sonst belegen die Wartenden alle Verbindungen. */
    private static final int WAITING = 100;
    private static final long PATIENCE_SECONDS = 20;

    private final ObjectMapper mapper;
    private final Semaphore places;
    private final long patienceMillis;

    @Autowired
    Snapshots(ObjectMapper mapper) {
        this(mapper, places(Runtime.getRuntime().maxMemory()), TimeUnit.SECONDS.toMillis(PATIENCE_SECONDS));
    }

    Snapshots(ObjectMapper mapper, int places, long patienceMillis) {
        this.mapper = mapper;
        this.places = new Semaphore(places, true);
        this.patienceMillis = patienceMillis;
    }

    /** Ein Drittel des Speichers bleibt für das Spiel selbst und die gemerkten Strecken. */
    static int places(long heap) {
        return (int) Math.max(2, Math.min(MOST, heap / 3 * 2 / BYTES_EACH));
    }

    /** Erstellt den Spielstand und schreibt ihn gleich fertig, damit nur die Antwort im Speicher bleibt, bis sie übertragen ist. */
    public ResponseEntity<byte[]> answer(Supplier<?> snapshot) {
        enter();
        try {
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(mapper.writeValueAsBytes(snapshot.get()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        } finally {
            places.release();
        }
    }

    private void enter() {
        try {
            if (places.getQueueLength() < WAITING && places.tryAcquire(patienceMillis, TimeUnit.MILLISECONDS)) {
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        log.warn("Zu viele Spielstände auf einmal gefragt, {} warten noch", places.getQueueLength());
        throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Gerade laden sehr viele Spieler gleichzeitig. Das Spiel versucht es gleich von selbst noch einmal.");
    }
}
