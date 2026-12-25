package de.leitstellelive.missions;

import de.leitstellelive.core.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Setzt Lagemeldungen aus den Bausteinen in {@code seed/situation-reports.json} zusammen. Was darin über Personen und
 * fehlende Kräfte steht, stammt immer aus dem Einsatz selbst.
 */
@Component
class ReportTexts {

    /**
     * @param orgs     Organisationen, für deren Einsätze das Thema gilt
     * @param words    Teile des Stichworts, leer = passt auf jedes
     * @param first    Schilderungen kurz nach der Ankunft
     * @param progress Schilderungen im weiteren Verlauf
     */
    record Topic(String key, List<String> orgs, List<String> words, List<String> first, List<String> progress) {
        boolean matches(String org, String keyword) {
            return orgs.contains(org) && (words.isEmpty() || words.stream().anyMatch(keyword::contains));
        }
    }

    /** @param topics das erste passende gilt, das letzte je Organisation hat keine Stichworte */
    record Texts(List<String> openings, List<String> onePerson, List<String> severalPersons, List<String> missing,
                 List<String> enough, List<Topic> topics) {
    }

    private final Texts texts;

    ReportTexts(Json json) throws IOException {
        try (var in = new ClassPathResource("seed/situation-reports.json").getInputStream()) {
            texts = json.read(new String(in.readAllBytes(), StandardCharsets.UTF_8), Texts.class);
        }
    }

    Texts texts() {
        return texts;
    }

    Topic topic(String org, String keyword) {
        String lower = keyword.toLowerCase(Locale.GERMAN);
        return texts.topics.stream().filter(t -> t.matches(org, lower)).findFirst()
                .orElseGet(() -> texts.topics.get(texts.topics.size() - 1));
    }

    /** @param persons Personen, die an der Einsatzstelle versorgt werden oder darauf warten */
    String compose(String org, String keyword, String address, boolean progress, long persons, List<String> missing, boolean opening) {
        Topic topic = topic(org, keyword);
        List<String> parts = new ArrayList<>();
        if (opening) {
            parts.add(pick(texts.openings).replace("{ort}", address));
        }
        parts.add(pick(progress ? topic.progress : topic.first));
        if (persons > 0) {
            parts.add(persons == 1 ? pick(texts.onePerson)
                    : pick(texts.severalPersons).replace("{anzahl}", String.valueOf(persons)));
        }
        parts.add(missing.isEmpty() ? pick(texts.enough)
                : pick(texts.missing).replace("{kräfte}", String.join(", ", missing)));
        return String.join(" ", parts);
    }

    private static String pick(List<String> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }
}
