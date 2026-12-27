package de.leitstellelive.insights;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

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

    private final JdbcClient db;
    private final Map<Key, Kept> kept = new ConcurrentHashMap<>();

    Insights(JdbcClient db) {
        this.db = db;
    }

    /** @param fresh ohne den gespeicherten Stand zu nehmen */
    public Report report(Topic topic, int days, boolean fresh) {
        // Wer gleichzeitig fragt, wartet auf dieselbe Auswertung, statt sie noch einmal zu rechnen.
        return kept.compute(new Key(topic, days), (key, old) -> {
            long now = System.currentTimeMillis();
            if (old != null && !fresh && old.until > now) {
                return old;
            }
            Sheet sheet = new Sheet(db, Period.last(days));
            topic.fill.accept(sheet);
            // Was lange dauert, bleibt länger gültig.
            long took = System.currentTimeMillis() - now;
            return new Kept(sheet.report(), now + took + Math.max(60_000, took * 60));
        }).report;
    }
}
