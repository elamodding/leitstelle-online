package de.leitstellelive.missions;

import de.leitstellelive.content.Age;
import de.leitstellelive.core.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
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
     * @param minAge   jüngstes Alter, {@code null} = ohne Grenze, ebenso {@code maxAge}
     * @param words    Muster, das am Wortanfang im Meldebild stehen muss, leer = passt immer
     * @param severity übliche Sichtungskategorie, 1 = rot bis 3 = grün
     * @param right    die zwei passenden Maßnahmen
     * @param wrong    drei unpassende
     * @param illness  allgemeine Krankheit, die bei einem Unfall nicht vorkommt
     * @param infectious ansteckend, danach wird das Fahrzeug desinfiziert
     * @param pulse    von und bis, ebenso die übrigen Werte
     */
    record Condition(String key, String name, Integer minAge, Integer maxAge, List<String> departments, String words, int severity, String findings,
                     List<String> right, List<String> wrong, Course course, int[] pulse, int[] pressure, int[] oxygen, int[] pain, boolean illness, boolean infectious) {

        /** Kommt das in diesem Alter vor? */
        boolean suits(int age) {
            return (minAge == null || age >= minAge) && (maxAge == null || age <= maxAge);
        }

        /** Kann das ein Kind im Grundschulalter haben? */
        boolean affectsChildren() {
            return minAge == null || minAge <= 10;
        }

        /** Gibt es das nur bei Kindern? Dann gelten die Messwerte schon für sie. */
        boolean onlyChildren() {
            return maxAge != null && maxAge < Age.ADULT;
        }
    }

    /** @param templates feste Krankheitsbilder einzelner Einsatzvorlagen */
    private record File(Map<String, String> measures, List<Condition> conditions, Map<String, List<String>> templates) {
    }

    record Measure(String key, String name) {
    }

    /** @param pressure oberer und unterer Blutdruck, 0 ohne Kreislauf */
    record Vitals(int pulse, int[] pressure, int oxygen, int pain) {
    }

    private static final int FASTEST_PULSE = 200;
    private static final Set<String> SURGERY = Set.of("Chirurgie", "Unfallchirurgie", "Neurochirurgie");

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
     * @param child   nur Krankheitsbilder, die auch Kinder haben. Ohne Fachabteilung für Kinder keine, die es nur bei ihnen gibt
     * @param age     Alter der Person, {@code null} = noch offen. Dann richtet es sich nach dem Krankheitsbild
     */
    Condition draw(String template, String text, List<String> departments, boolean further, boolean child, Integer age) {
        List<Condition> possible = file.conditions.stream().filter(c -> departments.isEmpty()
                || c.departments.stream().anyMatch(departments::contains)).toList();
        boolean accident = departments.stream().anyMatch(SURGERY::contains) && !departments.contains("Innere Medizin");
        List<Condition> fitting = possible.stream().filter(c -> !accident || !c.illness)
                .filter(c -> age != null ? c.suits(age) : child ? c.affectsChildren() || c.onlyChildren() : !departments.isEmpty() || !c.onlyChildren()).toList();
        List<String> fixed = file.templates.getOrDefault(template, List.of());
        Optional<List<Condition>> known = Stream.<List<Condition>>of(
                        fitting.stream().filter(c -> fixed.contains(c.key)).toList(),
                        age == null ? List.of() : possible.stream().filter(c -> fixed.contains(c.key)).toList(),
                        fitting.stream().filter(c -> c.words != null && patterns.get(c.key).matcher(text).find()).toList(),
                        fitting.stream().filter(c -> c.words == null).toList())
                .filter(l -> !l.isEmpty()).findFirst();
        if (known.isEmpty() && child && (fitting.isEmpty() || !accident) && !departments.isEmpty() && departments.stream().noneMatch(Age::forChildren)) {
            // Was Kinder in dieser Fachabteilung haben, kennt nur die für Kinder.
            return draw(template, text, List.of(departments.contains("Psychiatrie") ? Age.YOUTH_PSYCHIATRY : Age.PAEDIATRICS), further, true, age);
        }
        List<Condition> found = known.orElse(fitting.isEmpty() ? possible : fitting);
        if (found.isEmpty()) {
            return null;
        }
        Stream<Condition> general = further && fixed.isEmpty()
                ? fitting.stream().filter(c -> c.words == null && !found.contains(c)) : Stream.empty();
        List<Condition> weighted = Stream.concat(found.stream(), general).flatMap(c -> Collections.nCopies(c.severity, c).stream()).toList();
        return weighted.get(ThreadLocalRandom.current().nextInt(weighted.size()));
    }

    /** Gibt es für eine dieser Fachabteilungen ein Krankheitsbild, das auch Kinder haben? */
    boolean affectChildren(List<String> departments) {
        return file.conditions.stream().anyMatch(c -> !c.onlyChildren() && c.affectsChildren() && c.departments.stream().anyMatch(departments::contains));
    }

    /** Maßnahmen zur Auswahl, für dieselbe Person immer in derselben Reihenfolge. */
    List<Measure> choices(Condition condition, long personId) {
        List<Measure> result = new ArrayList<>(Stream.concat(condition.right.stream(), condition.wrong.stream())
                .map(k -> new Measure(k, file.measures.get(k))).toList());
        Collections.shuffle(result, new Random(personId));
        return result;
    }

    /** Messwerte, für dieselbe Person immer gleich. Bei Kindern schlägt das Herz schneller, der Blutdruck ist niedriger. */
    Vitals vitals(Condition condition, long personId, Integer age) {
        Random random = new Random(personId * 31);
        // Der erste Wert naher Startwerte ist kaum zufällig.
        random.nextInt();
        int upper = between(random, condition.pressure);
        int pulse = between(random, condition.pulse);
        if (age != null && !condition.onlyChildren()) {
            pulse = Math.min(Math.max(FASTEST_PULSE, pulse), Math.round(pulse * (age < 1 ? 1.6f : age < 3 ? 1.4f : age < 6 ? 1.25f : age < 12 ? 1.1f : 1)));
            upper = Math.round(upper * (age < 1 ? 0.65f : age < 3 ? 0.72f : age < 6 ? 0.78f : age < 12 ? 0.86f : 1));
        }
        return new Vitals(pulse, new int[] {upper, Math.round(upper * 0.62f)},
                between(random, condition.oxygen), between(random, condition.pain));
    }

    private static int between(Random random, int[] range) {
        return range[0] + random.nextInt(range[1] - range[0] + 1);
    }
}
