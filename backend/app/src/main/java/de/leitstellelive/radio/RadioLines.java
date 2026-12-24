package de.leitstellelive.radio;

import java.util.concurrent.atomic.AtomicBoolean;
import de.leitstellelive.core.ApiException;
import java.util.HashMap;
import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.ShortCache;
import de.leitstellelive.core.Sql;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.recruiting.AiSettings;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Wählt den Wortlaut der Funksprüche. Neben den festen Texten des Teams gibt es Fassungen, die eine KI von Zeit zu Zeit neu
 * schreibt. Ohne KI oder bei einem Ausfall bleibt es bei dem, was schon da ist. An den Anbieter gehen nur Textbausteine, nie
 * Daten von Spielern.
 */
@Component
public class RadioLines {

    /** @param key Schlüssel der festen Texte, zu denen der Funkspruch gehört */
    public record Line(long id, String key, String text, Instant createdAt) {
    }

    /** @param error Ursache in Worten, {@code null} bei Erfolg */
    public record Run(Instant at, int added, String error) {
    }

    /** Alle Funksprüche mit ihrem Anlass, so wie ihn die KI erfährt. */
    private static final Map<String, String> OCCASIONS = new LinkedHashMap<>();

    static {
        OCCASIONS.put("accepted", "Das Fahrzeug bestätigt den Alarm und rückt aus.");
        OCCASIONS.put("turnout", "Die Wache bestätigt den Alarm, die Ehrenamtlichen sind noch auf dem Weg zur Wache.");
        OCCASIONS.put("duty", "Die Ehrenamtlichen bestätigen den Alarm, sie sind gerade beim Übungsdienst auf der Wache und rücken gleich aus.");
        OCCASIONS.put("escort", "Der Notarzt fährt beim Transport eines Patienten ins Krankenhaus mit.");
        OCCASIONS.put("doctor", "Das Fahrzeug hat am Krankenhaus einen Notarzt abgeholt und fährt weiter zur Einsatzstelle.");
        OCCASIONS.put("crew", "Eine Freiwillige Feuerwehr meldet auf der Anfahrt ihre Stärke und ihre Atemschutzgeräteträger (AGT).");
        OCCASIONS.put("crewOther", "Ehrenamtliche von THW oder Rettungsdienst melden auf der Anfahrt ihre Stärke.");
        OCCASIONS.put("notReady", "Eine Freiwillige Feuerwehr kann nicht ausrücken, weil sich zu wenige passende Kräfte gefunden haben.");
        OCCASIONS.put("notReadyOther", "Ehrenamtliche können nicht ausrücken, weil sich zu wenige passende Kräfte gefunden haben.");
        OCCASIONS.put("readyAgain", "Ein vorher nicht ausrückefähiges Fahrzeug steht wieder einsatzbereit auf der Wache.");
        OCCASIONS.put("request", "Sprechwunsch: Das Fahrzeug möchte eine Lagemeldung abgeben.");
        OCCASIONS.put("arrived", "Das Fahrzeug ist an der Einsatzstelle angekommen, die Lage ist noch nicht erkundet.");
        OCCASIONS.put("aborted", "Der Einsatz wurde für dieses Fahrzeug abgebrochen, es kehrt um.");
        OCCASIONS.put("finished", "Der Einsatz ist beendet, das Fahrzeug rückt ein.");
        OCCASIONS.put("escalated", "Die Lage hat sich verschlimmert.");
        OCCASIONS.put("reinforcement", "Das Fahrzeug fordert weitere Kräfte nach.");
        OCCASIONS.put("callWrong", "Vor Ort ist die Lage anders, als der Notruf vermuten ließ.");
        OCCASIONS.put("handedOver", "Die Übergabe am Krankenhaus oder in der Zelle ist beendet, das Fahrzeug ist wieder frei.");
    }

    private static final String PREFIX = "texts.radio.";
    private static final int MAX_LENGTH = 150;
    /** So viele Anlässe je Anfrage, damit die Antwort in die Grenzen des Modells passt. */
    private static final int PER_RUN = 8;
    private static final int PER_OCCASION = 5;
    private static final Duration RETRY = Duration.ofHours(1);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\p{L}+}");
    /** Außerhalb der Platzhalter keine Zahlen, die KI kennt weder Stärke noch Lage. */
    private static final Pattern PLAIN = Pattern.compile("[\\p{L} .,:;!?„“\"'()/–-]+");
    private static final String INSTRUCTIONS = """
            Du schreibst kurze Funksprüche für ein Leitstellen-Spiel auf Deutsch. Fahrzeuge von Feuerwehr, Rettungsdienst, Polizei und \
            THW melden sich damit bei der Leitstelle. Die Nachricht enthält ein JSON-Objekt: zu jedem Schlüssel den Anlass \
            („anlass“) und Funksprüche, die es schon gibt („vorhanden“).

            Schreibe zu jedem Schlüssel fünf neue Funksprüche, die sich im Wortlaut deutlich von den vorhandenen und voneinander \
            unterscheiden: mal knapp und dienstlich, mal etwas persönlicher, so wie echte Besatzungen reden.

            Regeln:
            - höchstens 120 Zeichen, ein bis zwei Sätze
            - Platzhalter in geschweiften Klammern setzt das Spiel ein. Verwende genau dieselben wie einer der vorhandenen Funksprüche \
              zu diesem Schlüssel, unverändert geschrieben, und keine anderen
            - keine Zahlen, Straßen, Orte, Namen oder Funkrufnamen und nichts über die Lage, was nicht aus dem Anlass folgt
            - die Funksprüche müssen für jede dieser Organisationen passen, wenn der Anlass keine nennt
            - ernst und respektvoll, keine Witze über Verletzte, keine Emojis

            Antworte nur mit einem JSON-Objekt: zu jedem Schlüssel eine Liste der neuen Funksprüche.""";

    private static final Logger log = LoggerFactory.getLogger(RadioLines.class);

    private final JdbcClient db;
    private final GameSettings settings;
    private final AiSettings ai;
    private final TextFilter filter;
    private final Json json;
    private final ShortCache<Map<String, List<Line>>> cache = new ShortCache<>(this::load);
    /** Wie oft ein Funkspruch seit dem Start zu hören war. Der seltenste kommt als Nächster. */
    private final Map<Long, Integer> uses = new ConcurrentHashMap<>();
    /** Wie oft die KI seit dem Start nach einem Anlass gefragt wurde. */
    private final Map<String, Integer> asked = new HashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "funksprueche");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean writing = new AtomicBoolean();
    private volatile Run last;

    RadioLines(JdbcClient db, GameSettings settings, AiSettings ai, TextFilter filter, Json json) {
        this.db = db;
        this.settings = settings;
        this.ai = ai;
        this.filter = filter;
        this.json = json;
    }

    /** Ein Funkspruch mit noch nicht ersetzten Platzhaltern. */
    public String pick(String key) {
        List<Line> written = settings.getBoolean("radio.ai") ? cache.get().getOrDefault(key, List.of()) : List.of();
        if (written.isEmpty() || ThreadLocalRandom.current().nextInt(100) >= settings.getLong("radio.aiShare")) {
            return settings.text(key);
        }
        List<Line> mixed = new ArrayList<>(written);
        Collections.shuffle(mixed);
        Line line = mixed.stream().min(Comparator.comparingInt(l -> uses.getOrDefault(l.id, 0))).orElseThrow();
        uses.merge(line.id, 1, Integer::sum);
        return line.text;
    }

    /** Die neuesten zuerst. */
    public List<Line> all() {
        return db.sql("SELECT id, key, text, created_at FROM radio_lines ORDER BY id DESC")
                .query((rs, i) -> new Line(rs.getLong(1), rs.getString(2), rs.getString(3), Sql.instant(rs, "created_at"))).list();
    }

    /** Der letzte Versuch seit dem Start oder {@code null}. */
    public Run last() {
        return last;
    }

    /** @return der gelöschte Text oder {@code null} */
    public String delete(long id) {
        String text = db.sql("DELETE FROM radio_lines WHERE id = :id RETURNING text").param("id", id).query(String.class)
                .optional().orElse(null);
        cache.forget();
        return text;
    }

    private Map<String, List<Line>> load() {
        Map<String, List<Line>> lines = all().stream().collect(Collectors.groupingBy(Line::key));
        Set<Long> known = lines.values().stream().flatMap(List::stream).map(Line::id).collect(Collectors.toSet());
        uses.keySet().retainAll(known);
        return lines;
    }

    /** Schreibt nur, wenn gerade gespielt wird, sonst kostete es Kontingent für nichts. */
    @Scheduled(fixedDelay = 300_000, initialDelay = 120_000)
    void writeWhenDue() {
        if (!writing.get() && due(Sql.now())) {
            worker.execute(this::write);
        }
    }

    boolean due(Instant now) {
        if (!settings.getBoolean("radio.ai") || !ai.current().active()
                || last != null && last.error != null && last.at.plus(RETRY).isAfter(now)) {
            return false;
        }
        Instant written = db.sql("SELECT created_at FROM radio_lines ORDER BY id DESC LIMIT 1")
                .query((rs, i) -> Sql.instant(rs, "created_at")).optional().orElse(Instant.EPOCH);
        if (last != null && last.at.isAfter(written)) {
            written = last.at;
        }
        Instant heard = db.sql("SELECT created_at FROM radio_messages ORDER BY id DESC LIMIT 1")
                .query((rs, i) -> Sql.instant(rs, "created_at")).optional().orElse(Instant.EPOCH);
        return heard.isAfter(now.minus(Duration.ofHours(1)))
                && !written.plus(Duration.ofHours(settings.getLong("radio.aiHours"))).isAfter(now);
    }

    /** Lässt für die Anlässe mit den wenigsten eigenen Funksprüchen neue schreiben. Nur mit eingerichteter KI sinnvoll. */
    public Run write() {
        if (!writing.compareAndSet(false, true)) {
            throw ApiException.conflict("Die KI schreibt gerade schon neue Funksprüche. Sieh gleich noch einmal nach.");
        }
        try {
            return ask();
        } finally {
            writing.set(false);
        }
    }

    private Run ask() {
        Run run;
        try {
            Map<String, List<Line>> written = load();
            List<String> occasions = new ArrayList<>(OCCASIONS.keySet());
            // Reihum, auch wenn das Modell zu einem Anlass nichts Brauchbares liefert.
            occasions.sort(Comparator.<String>comparingInt(o -> asked.getOrDefault(o, 0)).thenComparing(o -> newest(written.get(PREFIX + o))));
            occasions = occasions.subList(0, PER_RUN);
            occasions.forEach(o -> asked.merge(o, 1, Integer::sum));
            Map<String, Object> question = new LinkedHashMap<>();
            for (String occasion : occasions) {
                question.put(occasion, Map.of("anlass", OCCASIONS.get(occasion), "vorhanden", known(PREFIX + occasion, written).limit(20).toList()));
            }
            JsonNode answer = ai.ask(INSTRUCTIONS, json.write(question));
            int added = 0;
            for (String occasion : occasions) {
                added += add(PREFIX + occasion, answer.path(occasion), known(PREFIX + occasion, written).toList());
            }
            cache.forget();
            run = new Run(Instant.now(), added, added == 0 ? "Das Modell liefert keine brauchbaren Funksprüche." : null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            run = new Run(Instant.now(), 0, "Die Abfrage wurde abgebrochen.");
        } catch (IOException e) {
            run = new Run(Instant.now(), 0, AiSettings.explain(e));
        } catch (IllegalArgumentException e) {
            run = new Run(Instant.now(), 0, "Schlüssel oder Adresse des Anbieters sind ungültig.");
        }
        if (run.error != null) {
            log.warn("Neue Funksprüche durch die KI gescheitert: {}", run.error);
        }
        last = run;
        return run;
    }

    private static long newest(List<Line> lines) {
        return lines == null ? 0 : lines.stream().mapToLong(Line::id).max().orElse(0);
    }

    /** Feste Texte des Teams zuerst, dann die geschriebenen. */
    private Stream<String> known(String key, Map<String, List<Line>> written) {
        return Stream.concat(settings.getStrings(key).stream(), written.getOrDefault(key, List.of()).stream().map(Line::text));
    }

    private int add(String key, JsonNode suggestions, List<String> known) {
        // Nur Platzhalter, die in dieser Zusammenstellung schon ein fester Text des Teams verwendet.
        Set<Set<String>> allowed = settings.getStrings(key).stream().map(RadioLines::placeholders).collect(Collectors.toSet());
        Set<String> taken = known.stream().map(RadioLines::normal).collect(Collectors.toSet());
        int added = 0;
        for (JsonNode suggestion : suggestions) {
            String text = suggestion.asText().strip();
            if (added < PER_OCCASION && suggestion.isTextual() && !text.isEmpty() && text.length() <= MAX_LENGTH
                    && PLAIN.matcher(PLACEHOLDER.matcher(text).replaceAll("x")).matches() && allowed.contains(placeholders(text))
                    && filter.mask(text).equals(text) && taken.add(normal(text))) {
                added += db.sql("INSERT INTO radio_lines (key, text) VALUES (:key, :text) ON CONFLICT DO NOTHING")
                        .param("key", key).param("text", text).update();
            }
        }
        // Die ältesten machen Platz, so bleibt der Funk abwechslungsreich.
        db.sql("DELETE FROM radio_lines WHERE key = :key AND id NOT IN (SELECT id FROM radio_lines WHERE key = :key "
                + "ORDER BY id DESC LIMIT :keep)").param("key", key).param("keep", settings.getLong("radio.aiKeep")).update();
        return added;
    }

    private static Set<String> placeholders(String text) {
        return PLACEHOLDER.matcher(text).results().map(MatchResult::group).collect(Collectors.toSet());
    }

    private static String normal(String text) {
        return text.toLowerCase(Locale.GERMAN).replaceAll("[^\\p{L}{}]+", " ").strip();
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }
}
