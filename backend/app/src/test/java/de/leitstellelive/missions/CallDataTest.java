package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import de.leitstellelive.core.Json;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** Texte für Lagemeldungen und Patientenangaben: vollständig und passend zu den Einsatzvorlagen. */
class CallDataTest {

    private final ObjectMapper mapper = JsonMapper.builder().findAndAddModules().build();
    private final Json json = new Json(mapper);

    private JsonNode templates() throws IOException {
        return mapper.readTree(new ClassPathResource("seed/mission-templates.json").getInputStream());
    }

    @Test
    void everyMissionFindsATopicOfItsOrganisation() throws IOException {
        ReportTexts texts = new ReportTexts(json);
        Set<String> used = new HashSet<>();
        for (JsonNode t : templates()) {
            ReportTexts.Topic topic = texts.topic(t.get("org").asText(), t.get("keyword").asText());
            assertThat(topic.orgs()).as(t.get("key").asText()).contains(t.get("org").asText());
            used.add(topic.key());
        }
        assertThat(texts.texts().topics()).allSatisfy(t -> {
            assertThat(t.first()).hasSizeGreaterThanOrEqualTo(3);
            assertThat(t.progress()).hasSizeGreaterThanOrEqualTo(3);
        });
        assertThat(used).hasSizeGreaterThan(15);
        assertThat(texts.topic("fire", "Großbrand Lagerhalle").key()).isEqualTo("fire");
        assertThat(texts.topic("mountain", "Gleitschirm im Baum").key()).isEqualTo("mountain");
    }

    @Test
    void reportsContainTheRealNeeds() throws IOException {
        ReportTexts texts = new ReportTexts(json);
        for (int i = 0; i < 50; i++) {
            assertThat(texts.compose("fire", "Kellerbrand", "Am Markt 3", i % 2 == 0, 2, List.of("1 Drehleiter"), true))
                    .contains("Am Markt 3", "2 Personen", "1 Drehleiter").doesNotContain("{");
            assertThat(texts.compose("ems", "Atemnot", "Am Markt 3", false, 0, List.of(), true)).doesNotContain("{");
        }
    }

    @Test
    void patientDetailsBelongToKnownTemplatesAndProfiles() throws IOException {
        PatientDetails.Details details = new PatientDetails(json).details();
        Set<String> keys = new HashSet<>();
        templates().forEach(t -> keys.add(t.get("key").asText()));
        assertThat(keys).containsAll(details.templates().keySet());
        assertThat(details.profiles()).containsKey(details.standard().profile());
        assertThat(details.templates().values()).allSatisfy(h -> {
            assertThat(details.profiles()).containsKey(h.profile());
            assertThat(h.minAge()).isLessThanOrEqualTo(h.maxAge());
        });
    }
}
