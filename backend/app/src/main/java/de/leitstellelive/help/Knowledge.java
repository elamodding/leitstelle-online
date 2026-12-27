package de.leitstellelive.help;

import de.leitstellelive.core.GameEvents.CatalogChanged;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.help.Piece.Source;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sucht zu einer Frage heraus, was das Spiel darüber weiß. Mehr als eine Auswahl passt nicht in eine Anfrage an die KI. */
@Component
public class Knowledge {

    /** @param titles was enthalten ist, zum Nachsehen für das Team */
    public record Selection(String text, List<String> titles) {
    }

    /** @param counts wie oft jeder Wortstamm vorkommt, in der Überschrift zählt er mehrfach */
    private record Entry(Piece piece, Map<String, Double> counts, double length) {
    }

    private record Hit(Piece piece, double score) {
    }

    private record Index(Instant until, List<Entry> entries, Map<String, List<Integer>> places, String always) {
    }

    /** Preise hängen auch an Aktionen, die von selbst beginnen und enden. */
    private static final Duration FRESH = Duration.ofMinutes(5);
    private static final int CHARS = 9000;
    private static final int SHORT = 4;
    private static final double TITLE = 3;
    /** Ein Wort, das nur als Teil eines längeren vorkommt, wie „Einsatz“ in „Einsatzliste“. */
    private static final double PART = 0.45;
    private static final int PART_LENGTH = 5;
    /** Was weniger als diesen Anteil des besten Treffers erreicht, hilft nicht mehr. */
    private static final double WORTH = 0.2;

    private final List<KnowledgeSource> sources;
    /** Zählt Änderungen. Ein Stand, der davor begonnen wurde, gilt nicht mehr. */
    private final AtomicLong changes = new AtomicLong();
    private volatile Index index;

    Knowledge(List<KnowledgeSource> sources) {
        this.sources = sources;
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onWorld(WorldChanged event) {
        changes.incrementAndGet();
        index = null;
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onCatalog(CatalogChanged event) {
        changes.incrementAndGet();
        index = null;
    }

    /** Ein „Danke“ oder „Hallo“ statt einer Frage. */
    public static boolean smallTalk(String question) {
        return Words.smallTalk(question);
    }

    /**
     * @param before die vorige Frage, sonst leer. Kurze Rückfragen wie „Und was kostet das?“ brauchen sie
     * @param notes  Hinweise des Teams, sie gehen vor
     */
    public Selection about(String question, String before, List<String> notes) {
        Set<String> words = Words.asked(question);
        if (words.size() < SHORT) {
            words.addAll(Words.asked(before));
        }
        Index now = index();
        List<Entry> all = new ArrayList<>(now.entries);
        notes.forEach(n -> all.add(entry(new Piece(Source.NOTE, "Hinweis des Teams", n, 2.5))));
        List<Hit> hits = search(words, all, now);
        double least = hits.isEmpty() ? 0 : hits.get(0).score * WORTH;
        Map<Source, List<Piece>> chosen = new EnumMap<>(Source.class);
        int length = now.always.length();
        for (Hit hit : hits) {
            List<Piece> same = chosen.computeIfAbsent(hit.piece.source(), s -> new ArrayList<>());
            int size = hit.piece.title().length() + hit.piece.text().length() + 5;
            if (hit.score >= least && same.size() < hit.piece.source().most && length + size <= CHARS) {
                same.add(hit.piece);
                length += size;
            }
        }
        String text = chosen.entrySet().stream().filter(e -> !e.getValue().isEmpty()).map(e -> "# " + e.getKey().label() + "\n"
                + e.getValue().stream().map(p -> "- " + p.title() + ": " + p.text()).collect(Collectors.joining("\n"))).collect(Collectors.joining("\n\n"));
        return new Selection((now.always + "\n\n" + text).strip(),
                chosen.entrySet().stream().flatMap(e -> e.getValue().stream().map(p -> e.getKey().label() + ": " + p.title())).toList());
    }

    private static List<Hit> search(Set<String> words, List<Entry> all, Index now) {
        double[] scores = new double[all.size()];
        for (String word : words) {
            Map<Integer, Double> found = new HashMap<>();
            for (Map.Entry<String, List<Integer>> known : now.places.entrySet()) {
                double match = match(word, known.getKey());
                if (match > 0) {
                    known.getValue().forEach(i -> found.merge(i, match * now.entries.get(i).counts.get(known.getKey()), Double::sum));
                }
            }
            for (int i = now.entries.size(); i < all.size(); i++) {
                for (Map.Entry<String, Double> own : all.get(i).counts.entrySet()) {
                    double match = match(word, own.getKey());
                    if (match > 0) {
                        found.merge(i, match * own.getValue(), Double::sum);
                    }
                }
            }
            double rare = Math.log(1 + (double) all.size() / Math.max(1, found.size()));
            // Mehrfach dasselbe Wort bringt immer weniger, in langen Texten sowieso.
            found.forEach((i, count) -> scores[i] += rare * count / (count + 0.8 + 0.7 * all.get(i).length / 40));
        }
        List<Hit> hits = new ArrayList<>();
        for (int i = 0; i < scores.length; i++) {
            if (scores[i] > 0) {
                hits.add(new Hit(all.get(i).piece, scores[i] * all.get(i).piece.weight()));
            }
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed());
        return hits;
    }

    private static double match(String asked, String known) {
        if (asked.equals(known)) {
            return 1;
        }
        return asked.length() >= PART_LENGTH && known.contains(asked) || known.length() >= PART_LENGTH && asked.contains(known) ? PART : 0;
    }

    private Index index() {
        Index now = index;
        if (now == null || Instant.now().isAfter(now.until)) {
            long before = changes.get();
            List<Entry> entries = sources.stream().flatMap(s -> s.pieces().stream()).map(Knowledge::entry).toList();
            Map<String, List<Integer>> places = new HashMap<>();
            for (int i = 0; i < entries.size(); i++) {
                int place = i;
                entries.get(i).counts.keySet().forEach(w -> places.computeIfAbsent(w, k -> new ArrayList<>()).add(place));
            }
            now = new Index(Instant.now().plus(FRESH), entries, places, sources.stream().map(KnowledgeSource::always).filter(a -> !a.isEmpty()).collect(Collectors.joining("\n")));
            index = now;
            if (changes.get() != before) {
                index = null;
            }
        }
        return now;
    }

    private static Entry entry(Piece piece) {
        Map<String, Double> counts = new HashMap<>();
        Words.of(piece.title()).forEach(w -> counts.merge(w, TITLE, Double::sum));
        List<String> body = Words.of(piece.text());
        body.forEach(w -> counts.merge(w, 1.0, Double::sum));
        return new Entry(piece, counts, body.size());
    }
}
