package de.leitstellelive.recruiting;

import de.leitstellelive.core.Json;
import de.leitstellelive.recruiting.Rating.Source;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Bewertet eine Aktion ohne KI, anhand der Stichworte aus {@code seed/recruiting-rules.json}: Welche Wege nennt der
 * Text, und wie genau beschreibt er sie?
 */
@Component
class RuleRater {

    /** @param topics Wege der Werbung, jeweils mit gleichbedeutenden Stichworten */
    record Rules(List<List<String>> topics, List<String> details, List<String> harmful) {
    }

    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final int MIN_WORDS = 6;
    private static final int LONG_TEXT = 25;

    private final Rules rules;

    RuleRater(Json json) throws IOException {
        try (var in = new ClassPathResource("seed/recruiting-rules.json").getInputStream()) {
            Rules raw = json.read(new String(in.readAllBytes(), StandardCharsets.UTF_8), Rules.class);
            rules = new Rules(raw.topics.stream().map(RuleRater::plain).toList(), plain(raw.details), plain(raw.harmful));
        }
    }

    Rating rate(String text) {
        String[] words = SEPARATORS.split(text.toLowerCase(Locale.GERMAN));
        String plain = " " + String.join(" ", words) + " ";
        if (rules.harmful.stream().anyMatch(w -> plain.contains(" " + w))) {
            return new Rating(0, "Mit Druck, Täuschung oder Gefahren gewinnt ihr niemanden für die Feuerwehr.",
                    Source.RULES);
        }
        Set<String> distinct = new TreeSet<>(List.of(words));
        if (words.length < MIN_WORDS || distinct.size() * 2 < words.length) {
            return new Rating(0, "Das ist zu knapp. Beschreibe, was ihr macht, wo es stattfindet und wen ihr ansprecht.",
                    Source.RULES);
        }
        int topics = count(rules.topics.stream().map(group -> group.stream().anyMatch(plain::contains)).toList());
        int details = count(rules.details.stream().map(plain::contains).toList());
        if (topics == 0) {
            return details < 2 ? new Rating(0, "Daraus geht nicht hervor, wie ihr neue Leute erreicht. "
                    + "Nenne eine konkrete Aktion, zum Beispiel einen Tag der offenen Tür.", Source.RULES)
                    : new Rating(1, "Eine Idee ist erkennbar, aber nicht, wie ihr damit neue Leute erreicht.",
                    Source.RULES);
        }
        int strength = 1 + Math.min(2, topics - 1) + (details >= 2 ? 1 : 0) + (words.length >= LONG_TEXT ? 1 : 0);
        return new Rating(strength, switch (strength) {
            case 1 -> "Ein guter Ansatz. Mit genaueren Angaben zu Ort, Zeit und Zielgruppe wirkt er stärker.";
            case 2 -> "Eine brauchbare Aktion. Kombiniere sie mit weiteren Wegen, um mehr Leute zu erreichen.";
            case 3 -> "Eine gute Aktion, die einige Leute ansprechen wird.";
            case 4 -> "Eine starke Aktion mit klarem Plan.";
            default -> "Eine sehr überzeugende Aktion: mehrere Wege, genau geplant.";
        }, Source.RULES);
    }

    /** Schreibt Stichworte wie den Text, z. B. „info-stand“ als „info stand“. */
    private static List<String> plain(List<String> keywords) {
        return keywords.stream().map(k -> SEPARATORS.matcher(k).replaceAll(" ")).toList();
    }

    private static int count(List<Boolean> hits) {
        return (int) hits.stream().filter(h -> h).count();
    }
}
