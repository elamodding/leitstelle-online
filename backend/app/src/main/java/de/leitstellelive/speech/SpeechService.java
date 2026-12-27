package de.leitstellelive.speech;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.RateLimiter;
import java.io.IOException;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

/**
 * Lässt Sätze am Telefon von echten Stimmen sprechen und hebt die Aufnahmen auf. Klappt das nicht oder ist die Grenze des
 * Monats erreicht, gibt es keine Aufnahme, dann spricht der Browser des Spielers.
 */
@Service
public class SpeechService {

    /** @param error Ursache in Worten, {@code null} bei Erfolg */
    public record Attempt(Instant at, String error) {
    }

    /** @param month verbrauchte Zeichen in diesem Monat */
    public record Usage(long month, long clips, long bytes) {
    }

    private static final Logger log = LoggerFactory.getLogger(SpeechService.class);
    private static final int MAX_LENGTH = 600;
    /** Mehr gleichzeitig erlauben die kleinen Tarife nicht. */
    private static final int PARALLEL = 3;
    private static final long PAUSE_MILLIS = 60_000;
    /** Rufnummern spricht man Ziffer für Ziffer. */
    private static final Pattern PHONE = Pattern.compile("\\b(\\d{3,5}) (\\d{3,4}) (\\d{2,6})\\b");

    private final JdbcClient db;
    private final SpeechSettings speech;
    private final GameSettings settings;
    private final RateLimiter limiter;
    private final Semaphore lines = new Semaphore(PARALLEL);
    /** Aufnahmen, die gerade entstehen, nach ihrem Hash */
    private final ConcurrentMap<String, CompletableFuture<Optional<byte[]>>> recording = new ConcurrentHashMap<>();
    private volatile long pausedUntil;
    private volatile Attempt last;

    SpeechService(JdbcClient db, SpeechSettings speech, GameSettings settings, RateLimiter limiter) {
        this.db = db;
        this.speech = speech;
        this.settings = settings;
        this.limiter = limiter;
    }

    public boolean active() {
        return settings.getBoolean("feature.phoneVoice") && speech.current().active();
    }

    public Attempt last() {
        return last;
    }

    public Usage usage() {
        return db.sql("SELECT coalesce((SELECT characters FROM speech_usage WHERE month = date_trunc('month', now())::date), 0), count(*), "
                + "coalesce(sum(length(audio)), 0) FROM speech_clips").query((rs, i) -> new Usage(rs.getLong(1), rs.getLong(2), rs.getLong(3))).single();
    }

    /**
     * Darf nicht in einer Transaktion laufen, die Antwort des Anbieters kann einige Sekunden dauern.
     *
     * @param seed der gleiche Wert ergibt die gleiche Stimme
     * @return Aufnahme als MP3, leer, wenn es gerade keine gibt
     */
    public Optional<byte[]> say(long userId, Speaker speaker, long seed, String text) {
        SpeechSettings.Config config = speech.current();
        if (!active() || text.isBlank() || text.length() > MAX_LENGTH) {
            return Optional.empty();
        }
        List<String> voices = config.voicesOf(speaker);
        if (voices.isEmpty()) {
            return Optional.empty();
        }
        String voice = voices.get((int) Math.floorMod(seed, (long) voices.size()));
        String spoken = spoken(text);
        String hash = hash(voice + "|" + config.model() + "|" + spoken);
        Optional<byte[]> known = db.sql("UPDATE speech_clips SET used_at = now() WHERE hash = :hash RETURNING audio").param("hash", hash)
                .query((rs, i) -> rs.getBytes(1)).optional();
        if (known.isPresent() || System.currentTimeMillis() < pausedUntil) {
            return known;
        }
        // Zwei Geräte desselben Spielers fragen gleichzeitig: Nur eines lässt aufnehmen, das andere wartet mit.
        CompletableFuture<Optional<byte[]>> mine = new CompletableFuture<>();
        CompletableFuture<Optional<byte[]>> running = recording.putIfAbsent(hash, mine);
        if (running != null) {
            return running.join();
        }
        Optional<byte[]> audio = Optional.empty();
        try {
            audio = record(userId, config, voice, spoken, hash);
            return audio;
        } finally {
            recording.remove(hash);
            mine.complete(audio);
        }
    }

    /** Spricht einen Satz zur Probe und meldet Fehler. Er zählt mit. */
    public byte[] sample(String voice, String model, String key, String text) {
        try {
            byte[] audio = speech.client(key).speak(voice, model, spoken(text));
            count(text.length());
            return audio;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.conflict("Die Abfrage wurde abgebrochen.");
        } catch (IOException e) {
            throw ApiException.conflict(SpeechSettings.explain(e));
        }
    }

    private boolean allowed(long userId) {
        try {
            limiter.check("speech:" + userId, (int) settings.getLong("speech.perPlayerDay"), Duration.ofDays(1));
            return true;
        } catch (ApiException e) {
            return false;
        }
    }

    private Optional<byte[]> record(long userId, SpeechSettings.Config config, String voice, String text, String hash) {
        if (!lines.tryAcquire()) {
            return Optional.empty();
        }
        try {
            if (!reserve(text.length())) {
                return Optional.empty();
            }
            if (!allowed(userId)) {
                count(-text.length());
                return Optional.empty();
            }
            try {
                byte[] audio = speech.client(config.key()).speak(voice, config.model(), text);
                db.sql("INSERT INTO speech_clips (hash, audio) VALUES (:hash, :audio) ON CONFLICT (hash) DO NOTHING").param("hash", hash)
                        .param("audio", audio).update();
                last = new Attempt(Sql.now(), null);
                return Optional.of(audio);
            } catch (IOException e) {
                // Bricht die Antwort erst später ab, kann der Anbieter die Zeichen trotzdem berechnen.
                if (e instanceof SpeechClient.StatusException || e instanceof ConnectException || e instanceof HttpConnectTimeoutException) {
                    count(-text.length());
                }
                last = new Attempt(Sql.now(), SpeechSettings.explain(e));
                pausedUntil = System.currentTimeMillis() + PAUSE_MILLIS;
                log.warn("Keine Stimme von ElevenLabs: {}", e.getMessage());
                return Optional.empty();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } finally {
            lines.release();
        }
    }

    /** Zählt vor der Anfrage, damit gleichzeitige die Grenze nicht überschreiten. */
    private boolean reserve(int characters) {
        long limit = settings.getLong("speech.monthlyCharacters");
        return characters <= limit && db.sql("INSERT INTO speech_usage AS u (month, characters) VALUES (date_trunc('month', now())::date, :n) "
                        + "ON CONFLICT (month) DO UPDATE SET characters = u.characters + :n WHERE u.characters + :n <= :limit")
                .param("n", characters).param("limit", limit).update() == 1;
    }

    private void count(int characters) {
        db.sql("INSERT INTO speech_usage AS u (month, characters) VALUES (date_trunc('month', now())::date, greatest(0, :n)) "
                + "ON CONFLICT (month) DO UPDATE SET characters = greatest(0, u.characters + :n)").param("n", characters).update();
    }

    /** Löscht alle Aufnahmen, etwa nach einem Wechsel der Stimmen. */
    public void clear() {
        db.sql("DELETE FROM speech_clips").update();
    }

    /** Was lange niemand gehört hat, macht Platz. */
    void tidy() {
        db.sql("DELETE FROM speech_clips WHERE used_at < now() - make_interval(days => CAST(:days AS int))")
                .param("days", settings.getLong("speech.keepDays")).update();
    }

    static String spoken(String text) {
        return PHONE.matcher(text).replaceAll(m -> digits(m.group(1)) + ", " + digits(m.group(2)) + ", " + digits(m.group(3)));
    }

    private static String digits(String number) {
        return String.join(" ", number.split(""));
    }

    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Component
    @ConditionalOnWebApplication
    static class Cleaner {

        private final SpeechService service;

        Cleaner(SpeechService service) {
            this.service = service;
        }

        @Scheduled(cron = "0 40 4 * * *")
        void run() {
            service.tidy();
        }
    }
}
