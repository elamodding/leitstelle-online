package de.leitstellelive.insights;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.system.Archive;
import jakarta.annotation.PreDestroy;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Auswertungen für das Team, nach Themen. Jede bleibt kurz gespeichert, denn über ein Jahr sind manche Abfragen groß. */
@Service
public class Insights {

    public enum Topic {
        PLAYERS("Spieler", PlayerSheet::fill),
        MISSIONS("Einsätze", MissionSheet::fill),
        ECONOMY("Wirtschaft", EconomySheet::fill),
        FLEET("Gebäude und Fahrzeuge", FleetSheet::fill),
        STAFF("Personal", StaffSheet::fill),
        ALLIANCES("Verbünde", AllianceSheet::fill),
        COMMUNITY("Community", CommunitySheet::fill),
        SUPPORT("Support und Team", SupportSheet::fill),
        DEVICES("Geräte", DeviceSheet::fill),
        SERVER("Server", ServerSheet::fill);

        private final String label;
        private final Consumer<Sheet> fill;

        Topic(String label, Consumer<Sheet> fill) {
            this.label = label;
            this.fill = fill;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public String label() {
            return label;
        }
    }

    private record Key(Topic topic, int days) {
    }

    private record Kept(Report report, long until) {
    }

    /** Wählbare Zeiträume in Tagen. */
    public static final List<Integer> DAYS = List.of(1, 7, 30, 90, 365, 730);

    /** So lange wartet eine Anfrage auf die Auswertung. Der Webserver davor bricht nach 30 Sekunden ab. */
    private static final int WAIT_SECONDS = 15;
    private static final String CANCELLED = "57014";

    private final JdbcClient db;
    private final GameSettings settings;
    private final TransactionTemplate reading;
    private final Map<Key, Kept> kept = new ConcurrentHashMap<>();
    private final Map<Key, Future<Report>> running = new ConcurrentHashMap<>();
    /** Immer nur eine zugleich, sonst fehlen dem Spiel Verbindungen zur Datenbank. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "insights");
        thread.setDaemon(true);
        return thread;
    });

    Insights(JdbcClient db, PlatformTransactionManager transactions, GameSettings settings) {
        this.settings = settings;
        this.db = db;
        reading = new TransactionTemplate(transactions);
        reading.setReadOnly(true);
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    /**
     * @param fresh ohne den gespeicherten Stand zu nehmen
     * @return leer, solange noch gerechnet wird. Dann später noch einmal fragen, ohne {@code fresh}.
     */
    public Optional<Report> report(Topic topic, int days, boolean fresh) {
        Key key = new Key(topic, days);
        Kept old = kept.get(key);
        if (old != null && !fresh && old.until > System.currentTimeMillis()) {
            return Optional.of(old.report);
        }
        // Wer gleichzeitig fragt, wartet auf dieselbe Auswertung, statt sie noch einmal zu rechnen.
        Future<Report> future = running.computeIfAbsent(key, k -> worker.submit(() -> {
            try {
                return build(k);
            } finally {
                running.remove(k);
            }
        }));
        try {
            return Optional.of(future.get(WAIT_SECONDS, TimeUnit.SECONDS));
        } catch (TimeoutException e) {
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (ExecutionException e) {
            if (NestedExceptionUtils.getRootCause(e) instanceof SQLException cause && CANCELLED.equals(cause.getSQLState())) {
                throw ApiException.conflict("Diese Auswertung dauert zu lange. Nimm einen kürzeren Zeitraum.");
            }
            throw new IllegalStateException("Auswertung " + key + " gescheitert", e.getCause());
        }
    }

    private Report build(Key key) {
        long start = System.currentTimeMillis();
        Report report = reading.execute(status -> {
            db.sql("SET LOCAL statement_timeout = '60s'").update();
            Sheet sheet = new Sheet(db, Period.last(key.days), Archive.limit(settings));
            key.topic.fill.accept(sheet);
            return sheet.report();
        });
        // Was lange dauert, bleibt länger gültig.
        long now = System.currentTimeMillis();
        kept.put(key, new Kept(report, now + Math.max(60_000, (now - start) * 60)));
        return report;
    }
}
