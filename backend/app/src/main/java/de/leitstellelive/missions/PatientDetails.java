package de.leitstellelive.missions;

import de.leitstellelive.core.Json;
import de.leitstellelive.missions.EmergencyCalls.Question;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Was ein Anrufer über den Patienten weiß: Alter, Zustand, Vorerkrankungen, Medikamente ({@code seed/patient-details.json}). */
@Component
class PatientDetails {

    static final Set<Question> QUESTIONS = Set.of(Question.AGE, Question.CONSCIOUSNESS, Question.BREATHING,
            Question.HISTORY, Question.MEDICATION);

    /** Vorerkrankung mit der dazu passenden Antwort nach Medikamenten, nur in diesem Altersbereich. */
    record Illness(int minAge, int maxAge, String history, String medication) {
    }

    record Profile(List<String> age, List<String> consciousness, List<String> breathing) {
    }

    /** @param illness feste Vorerkrankung, wenn das Meldebild schon eine nennt */
    record Hint(String profile, int minAge, int maxAge, Illness illness) {
    }

    record Details(Map<String, Profile> profiles, List<String> severalAges, List<Illness> illnesses,
                   Hint standard, Map<String, Hint> templates) {
    }

    private final Details details;

    PatientDetails(Json json) throws IOException {
        try (var in = new ClassPathResource("seed/patient-details.json").getInputStream()) {
            details = json.read(new String(in.readAllBytes(), StandardCharsets.UTF_8), Details.class);
        }
    }

    Details details() {
        return details;
    }

    Map<Question, String> answers(String templateKey, long injured) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Hint hint = details.templates.getOrDefault(templateKey, details.standard);
        Profile profile = details.profiles.get(hint.profile);
        int age = random.nextInt(hint.minAge, hint.maxAge + 1);
        Illness illness = hint.illness != null ? hint.illness : pick(details.illnesses.stream()
                .filter(i -> age >= i.minAge && age <= i.maxAge).toList());
        Map<Question, String> answers = new EnumMap<>(Question.class);
        answers.put(Question.AGE, pick(injured > 1 ? details.severalAges : profile.age)
                .replace("{alter}", String.valueOf(age)));
        answers.put(Question.CONSCIOUSNESS, pick(profile.consciousness));
        answers.put(Question.BREATHING, pick(profile.breathing));
        answers.put(Question.HISTORY, illness.history);
        answers.put(Question.MEDICATION, illness.medication);
        return answers;
    }

    private static <T> T pick(List<T> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }
}
