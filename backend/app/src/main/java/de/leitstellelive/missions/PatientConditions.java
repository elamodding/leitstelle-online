package de.leitstellelive.missions;

import de.leitstellelive.core.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Krankheitsbilder und Maßnahmen der Patienten ({@code seed/patient-conditions.json}). */
@Component
class PatientConditions {

    /** Zügig transportieren oder erst vor Ort stabilisieren. */
    enum Course { GO, STAY }

    /**
     * @param words    Muster, das am Wortanfang im Meldebild stehen muss, leer = passt immer
     * @param severity übliche Sichtungskategorie, 1 = rot bis 3 = grün
     * @param right    die zwei passenden Maßnahmen
     * @param wrong    drei unpassende
     * @param pulse    von und bis, ebenso die übrigen Werte
     */
    record Condition(String key, String name, List<String> departments, String words, int severity, String findings,
                     List<String> right, List<String> wrong, Course course, int[] pulse, int[] pressure, int[] oxygen, int[] pain) {
    }

    /** @param templates feste Krankheitsbilder einzelner Einsatzvorlagen */
    private record File(Map<String, String> measures, List<Condition> conditions, Map<String, List<String>> templates) {
    }

    record Measure(String key, String name) {
    }

    /** @param pressure oberer und unterer Blutdruck, 0 ohne Kreislauf */
    record Vitals(int pulse, int[] pressure, int oxygen, int pain) {
    }

    private final File file;
    private final Map<String, Condition> byKey;
    private final Map<String, Pattern> patterns;

    PatientConditions(Json json) throws IOException {
        try (var in = new ClassPathResource("seed/patient-conditions.json").getInputStream()) {
            file = json.read(new String(in.readAllBytes(), StandardCharsets.UTF_8), File.class);
        }
        byKey = file.conditions.stream().collect(Collectors.toMap(Condition::key, Function.identity()));
        patterns = file.conditions.stream().filter(c -> c.words != null).collect(Collectors.toMap(Condition::key,
                c -> Pattern.compile("\\b(?:" + c.words + ")", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS)));
    }

    /** Unbekannte Schlüssel stammen aus einer anderen Version. */
    Condition find(String key) {
        return key == null ? null : byKey.get(key);
    }

    /**
     * Ein Krankheitsbild, das zu Meldebild und Fachabteilungen passt. Leichte sind häufiger als schwere.
     *
     * @param further nicht die erste Person dieses Einsatzes. Ohne feste Krankheitsbilder kommen dann auch allgemeine vor,
     *                sonst hätten alle dasselbe
     */
    Condition draw(String template, String text, List<String> departments, boolean further) {
        List<Condition> fitting = file.conditions.stream().filter(c -> departments.isEmpty()
                || c.departments.stream().anyMatch(departments::contains)).toList();
        List<String> fixed = file.templates.getOrDefault(template, List.of());
        List<Condition> found = Stream.<List<Condition>>of(
                        fitting.stream().filter(c -> fixed.contains(c.key)).toList(),
                        fitting.stream().filter(c -> c.words != null && patterns.get(c.key).matcher(text).find()).toList(),
                        fitting.stream().filter(c -> c.words == null).toList())
                .filter(l -> !l.isEmpty()).findFirst().orElse(fitting);
        if (found.isEmpty()) {
            return null;
        }
        Stream<Condition> general = further && fixed.isEmpty()
                ? fitting.stream().filter(c -> c.words == null && !found.contains(c)) : Stream.empty();
        List<Condition> weighted = Stream.concat(found.stream(), general).flatMap(c -> Collections.nCopies(c.severity, c).stream()).toList();
        return weighted.get(ThreadLocalRandom.current().nextInt(weighted.size()));
    }

    /** Maßnahmen zur Auswahl, für dieselbe Person immer in derselben Reihenfolge. */
    List<Measure> choices(Condition condition, long personId) {
        List<Measure> result = new ArrayList<>(Stream.concat(condition.right.stream(), condition.wrong.stream())
                .map(k -> new Measure(k, file.measures.get(k))).toList());
        Collections.shuffle(result, new Random(personId));
        return result;
    }

    /** Messwerte, für dieselbe Person immer gleich. */
    Vitals vitals(Condition condition, long personId) {
        Random random = new Random(personId * 31);
        // Der erste Wert naher Startwerte ist kaum zufällig.
        random.nextInt();
        int upper = between(random, condition.pressure);
        return new Vitals(between(random, condition.pulse), new int[] {upper, Math.round(upper * 0.62f)},
                between(random, condition.oxygen), between(random, condition.pain));
    }

    private static int between(Random random, int[] range) {
        return range[0] + random.nextInt(range[1] - range[0] + 1);
    }
}
