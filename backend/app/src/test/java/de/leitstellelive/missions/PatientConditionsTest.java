package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.Json;
import de.leitstellelive.missions.EmergencyCalls.Question;
import de.leitstellelive.missions.PatientConditions.Vitals;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class PatientConditionsTest {

    private PatientConditions conditions;
    private PatientDetails details;

    @BeforeEach
    void load() throws IOException {
        Json json = new Json(new ObjectMapper().findAndRegisterModules());
        conditions = new PatientConditions(json);
        details = new PatientDetails(json);
    }

    @Test
    void childrenOnlyGetConditionsTheyCanHave() {
        assertThat(Stream.generate(() -> conditions.draw("x", "Zusammenstoß", List.of("Innere Medizin", "Kardiologie", "Chirurgie"), true, true, null)).limit(500))
                .allMatch(PatientConditions.Condition::affectsChildren).noneMatch(c -> c.key().equals("heart-attack"));
        assertThat(conditions.affectChildren(List.of("Chirurgie"))).isTrue();
        assertThat(conditions.affectChildren(List.of("Kardiochirurgie"))).isFalse();
    }

    @Test
    void childrenInDepartmentsForAdultsAndTeenagersGetSomethingFitting() {
        for (String department : List.of("Urologie", "Kardiochirurgie", "Gynäkologie")) {
            assertThat(conditions.draw("", "", List.of(department), true, true, null)).as(department).isNotNull().matches(c -> c.onlyChildren() || c.affectsChildren());
        }
        for (String department : List.of("Psychiatrie", "Kinder- und Jugendpsychiatrie")) {
            assertThat(conditions.draw("", "", List.of(department), true, true, null)).as(department).matches(PatientConditions.Condition::onlyChildren);
        }
    }

    @Test
    void ageOfThePersonLimitsTheConditions() {
        assertThat(Stream.generate(() -> conditions.draw("", "hat Fieber, bellender Husten", List.of("Pädiatrie"), true, true, 12)).limit(300))
                .allMatch(c -> c.suits(12));
        // Mutter und Neugeborenes gehören zum selben Einsatz.
        List<String> departments = List.of("Gynäkologie", "Pädiatrie");
        assertThat(conditions.draw("rd64-baby-sturzgeburt", "", departments, false, false, 30).key()).isEqualTo("birth");
        assertThat(conditions.draw("rd64-baby-sturzgeburt", "", departments, true, true, 0).key()).isEqualTo("newborn");
    }

    /** Ohne passendes Wort soll niemand unter 18 ein beliebiges Krankheitsbild für Erwachsene bekommen. */
    @Test
    void childrenWithoutAMatchingWordAreJustUnwell() {
        for (int age : List.of(2, 8, 13, 14, 17)) {
            for (String department : List.of("Innere Medizin", "Pädiatrie")) {
                assertThat(Stream.generate(() -> conditions.draw("", "", List.of(department), true, true, age)).limit(200)).as(department + " " + age)
                        .extracting(PatientConditions.Condition::key).isSubsetOf(age < 14 ? "sick-child" : "exhausted-teen", age < 12 ? "sick-child" : "fainting");
            }
        }
    }

    @Test
    void childrenInjuredInAnAccidentAreNotJustSick() {
        assertThat(Stream.generate(() -> conditions.draw("", "Bus im Graben", List.of("Pädiatrie", "Unfallchirurgie"), true, true, 8)).limit(300))
                .noneMatch(PatientConditions.Condition::illness);
    }

    /** Was im Text ein Kind ist, muss auch eines sein. */
    @Test
    void missionsAboutChildrenHaveChildrenAsPatients() throws IOException {
        Pattern about = Pattern.compile("\\b(Kind|Kinder|Baby|Säugling|Kleinkind\\w*|Schulbus|Schüler|Jugendliche\\w*|Junge|Mädchen|Frühchen|\\w+jährige[rs]?)\\b");
        // Hier sind Kinder nur in der Nähe oder unter vielen Betroffenen.
        Set<String> mixed = Set.of("bpa-bruecke-wurf", "was64-regatta-gewitter", "rd64-bt-gasgeruch-schule", "rd64-psnv-sturmschaden");
        for (JsonNode mission : new ObjectMapper().readTree(new ClassPathResource("seed/mission-templates.json").getInputStream())) {
            String key = mission.get("key").asText();
            if (mission.path("patients").path("max").asInt() > 0 && !mixed.contains(key)
                    && about.matcher(mission.get("keyword").asText() + ' ' + mission.get("description").asText()).find()) {
                assertThat(details.ages(key, false).or(() -> details.ages(key, true))).as(key).isPresent();
                assertThat(Stream.of(details.ages(key, false), details.ages(key, true)).flatMap(Optional::stream)).as(key).anyMatch(a -> a.minAge() < 18);
            }
        }
        assertThat(details.ages("rd64-baby-sturzgeburt", false).orElseThrow().minAge()).isEqualTo(20);
        assertThat(details.ages("rd64-baby-sturzgeburt", true).orElseThrow().maxAge()).isZero();
        assertThat(details.ages("rd-brustschmerz", true)).isEmpty();
    }

    @Test
    void withoutWardAdultsNeverGetAChildrensDisease() {
        assertThat(Stream.generate(() -> conditions.draw("", "Sturz auf den Kopf, Husten", List.of(), true, false, null)).limit(500))
                .noneMatch(PatientConditions.Condition::onlyChildren);
    }

    @Test
    void smallChildrenHaveAFasterPulseAndLowerPressure() {
        var condition = conditions.find("bruises");
        Vitals adult = conditions.vitals(condition, 7, 40);
        Vitals child = conditions.vitals(condition, 7, 4);
        assertThat(adult).usingRecursiveComparison().isEqualTo(conditions.vitals(condition, 7, null));
        assertThat(child.pulse()).isGreaterThan(adult.pulse());
        assertThat(child.pressure()[0]).isLessThan(adult.pressure()[0]);
        assertThat(child.oxygen()).isEqualTo(adult.oxygen());
        // Die Werte dieses Krankheitsbilds gelten schon für Kinder.
        assertThat(conditions.vitals(conditions.find("croup"), 7, 3)).usingRecursiveComparison().isEqualTo(conditions.vitals(conditions.find("croup"), 7, null));
    }

    @Test
    void callerNamesTheAgeOfThePatient() {
        assertThat(details.answers("rd-brustschmerz", 1, 61).get(Question.AGE)).contains("61");
        assertThat(details.answers("unbekannt", 3, 8).get(Question.AGE)).contains("8");
        assertThat(details.answers("unbekannt", 1, 0).get(Question.AGE)).doesNotContain("0", "{");
    }
}
