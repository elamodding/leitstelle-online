package de.leitstellelive.discord;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordLife.Question;
import de.leitstellelive.recruiting.AiSettings;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Lässt sich von der KI Quizfragen schreiben, die es noch nicht gab. Eine zweite Anfrage prüft die richtige Antwort. */
@Component
class DiscordQuizMaker {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordQuizMaker.class);
    private static final int ATTEMPTS = 5;
    /** So viele frühere Fragen sieht die KI. Verglichen wird danach mit allen. */
    private static final int SHOWN = 120;
    /** Ab diesem Anteil gemeinsamer Wörter gilt eine Frage als schon gestellt. */
    private static final double SAME = 0.6;
    private static final List<String> TOPICS = List.of("Fahrzeuge der Feuerwehr", "Löschmittel und Brandklassen", "Technische Hilfeleistung", "Atemschutz",
            "Knoten, Leinen und Leitern", "Geschichte der Feuerwehr", "Erste Hilfe", "Rettungsdienst und seine Fahrzeuge", "Notfallmedizin für Laien",
            "Krankenhaus und Notaufnahme", "Aufgaben und Fachgruppen des THW", "Geschichte und Aufbau des THW", "Pumpen, Strom und Beleuchtung im Einsatz",
            "Polizei und ihre Einheiten", "Verkehrssicherheit", "Sprechfunk, Funkalphabet und Statusmeldungen", "Leitstelle und Notruf",
            "Gefahrgut und Warntafeln", "Hochwasser und Unwetter", "Waldbrand", "Höhenrettung und Bergrettung", "Wasserrettung und Seenot",
            "Luftrettung", "Katastrophenschutz und Warnung der Bevölkerung", "Feuerwehr in anderen Ländern", "Rettungshunde", "Physik im Einsatz",
            "Rauchmelder und Brandschutz zu Hause");
    private static final String WRITE = """
            Du schreibst Quizfragen für Fans eines Spiels über Feuerwehr, Rettungsdienst, Polizei und THW in Deutschland.
            Schreibe genau eine Frage auf Deutsch zum genannten Thema. Sie hat genau eine eindeutig richtige Antwort, die sich mit Allgemeinwissen
            oder Fachwissen belegen lässt und sich nicht mit der Zeit ändert. Keine Fangfragen, keine Meinung, nichts Grausames, keine echten Unglücke
            mit Opfern. Die falschen Antworten klingen glaubhaft, sind aber eindeutig falsch. Die Antwort steht nicht schon in der Frage.
            Die Frage hat höchstens 200 Zeichen, jede Antwort höchstens 60.
            Sie fragt etwas anderes als alle Fragen unter „schon gestellt“, auch in anderen Worten.
            Antworte nur mit JSON: {"question": "...", "correct": "...", "wrong": ["...", "...", "..."]}""";
    private static final String CHECK = """
            Beantworte die Quizfrage. Wähle die eine richtige Antwort aus der Liste und gib ihren Wortlaut unverändert zurück.
            Ist keine oder mehr als eine Antwort richtig, gib einen leeren Text zurück.
            Antworte nur mit JSON: {"answer": "..."}""";

    private final AiSettings ai;
    /** Eigener Faden, denn der Bot soll nicht warten, bis die KI antwortet. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "discord-quiz");
        thread.setDaemon(true);
        return thread;
    });

    DiscordQuizMaker(AiSettings ai) {
        this.ai = ai;
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    boolean ready() {
        return ai.current().active();
    }

    /** @param asked alle früheren Fragen, die neueste zuerst. Leer, wenn die KI nicht antwortet oder nur Bekanntes liefert */
    CompletableFuture<Optional<Question>> write(List<String> asked) {
        return CompletableFuture.supplyAsync(() -> find(asked), worker).exceptionally(e -> {
            LOG.warn("Quizfrage der KI: {}", e.getMessage());
            return Optional.empty();
        });
    }

    private Optional<Question> find(List<String> asked) {
        List<String> known = new ArrayList<>(asked);
        for (int i = 0; i < ATTEMPTS; i++) {
            try {
                String topic = TOPICS.get(ThreadLocalRandom.current().nextInt(TOPICS.size()));
                Optional<Question> found = read(ai.ask(WRITE, "Thema: " + topic + "\n\nSchon gestellt:\n"
                        + known.stream().limit(SHOWN).map(q -> "- " + q).collect(Collectors.joining("\n"))));
                if (found.isEmpty()) {
                    continue;
                }
                Question question = found.get();
                if (known.stream().noneMatch(q -> same(q, question.text())) && right(question)) {
                    return found;
                }
                known.add(0, question.text());
            } catch (IOException e) {
                LOG.warn("Quizfrage der KI: {}", AiSettings.explain(e));
                return Optional.empty();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private boolean right(Question question) throws IOException, InterruptedException {
        String answer = ai.ask(CHECK, question.text() + "\n\n" + question.shuffled().stream().map(a -> "- " + a).collect(Collectors.joining("\n")))
                .path("answer").asText();
        return words(answer).equals(words(question.answers().get(0)));
    }

    /** Leer, wenn die Antwort der KI keine brauchbare Frage enthält. */
    static Optional<Question> read(JsonNode answer) {
        List<String> parts = new ArrayList<>(List.of(clean(answer.path("question")), clean(answer.path("correct"))));
        answer.path("wrong").forEach(w -> parts.add(clean(w)));
        if (parts.size() < 4 || new HashSet<>(parts.stream().map(p -> p.toLowerCase(Locale.ROOT)).toList()).size() != parts.size()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Question.of(String.join("|", parts.subList(0, Math.min(5, parts.size())))));
        } catch (ApiException e) {
            return Optional.empty();
        }
    }

    private static String clean(JsonNode text) {
        return text.asText().replaceAll("[\\s|*_`<>@]+", " ").strip();
    }

    /** Dieselbe Frage, auch mit etwas anderem Wortlaut. */
    static boolean same(String a, String b) {
        Set<String> first = words(a);
        Set<String> second = words(b);
        if (first.equals(second)) {
            return true;
        }
        Set<String> all = new HashSet<>(first);
        all.addAll(second);
        long common = first.stream().filter(second::contains).count();
        return (double) common / all.size() >= SAME;
    }

    private static Set<String> words(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")).filter(w -> !w.isEmpty()).collect(Collectors.toSet());
    }
}
