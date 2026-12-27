package de.leitstellelive.medals;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.medals.MedalPlan.Medal;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class TopicTest {

    private static boolean matches(String words, String keyword) {
        return Topic.terms(words).stream().anyMatch(Topic.plain(keyword)::contains);
    }

    @Test
    void wordsMatchAtTheirBeginningInsideOrWhole() {
        assertThat(matches("bahn", "Bahnunfall am Morgen")).isTrue();
        assertThat(matches("bahn", "Autobahn gesperrt")).isFalse();
        assertThat(matches("*bahn", "Autobahn gesperrt")).isTrue();
        assertThat(matches("=eis", "Person auf zu dünnem Eis")).isTrue();
        assertThat(matches("=eis", "Eiserne Kugel im Container")).isFalse();
        assertThat(matches("s bahn", "Rucksack in der S-Bahn")).isTrue();
        assertThat(matches(" , *, =", "Irgendwas")).isFalse();
    }

    /** Eine Medaille, für die es kaum Einsätze gibt, bekäme niemand. */
    @ParameterizedTest
    @EnumSource
    void everyTopicHasMissions(Topic topic) throws IOException {
        JsonNode seed = new ObjectMapper().readTree(Path.of("../../seed/mission-templates.json").toFile());
        long count = StreamSupport.stream(seed.spliterator(), false).filter(t -> matches(topic.words, t.path("keyword").asText())).count();
        assertThat(count).isBetween(12L, 400L);
    }

    @Test
    void similarWordsDoNotCount() {
        assertThat(matches(Topic.CRIME.words, "Radlader im Steinbruch umgestürzt")).isFalse();
        assertThat(matches(Topic.CRIME.words, "Wassereinbruch auf Segelyacht")).isFalse();
        assertThat(matches(Topic.ANIMAL.words, "Schwangere mit hohem Risiko")).isFalse();
        assertThat(matches(Topic.ANIMAL.words, "Verlegung in die Rehaklinik")).isFalse();
        assertThat(matches(Topic.ANIMAL.words, "Schwan auf der Fahrbahn")).isTrue();
        assertThat(matches(Topic.RAIL.words, "Bedrohliche Lage in einem Lokal")).isFalse();
    }

    @Test
    void theDefaultPlanFitsTheRulesOfTheAdminPanel() {
        List<Medal> medals = MedalPlan.DEFAULT.medals();
        assertThat(medals).hasSizeBetween(250, 800).extracting(Medal::key).doesNotHaveDuplicates().allMatch(k -> k.matches("[a-z0-9-]{2,40}"));
        assertThat(medals).extracting(Medal::name).doesNotHaveDuplicates().allMatch(n -> n.length() <= 60);
        assertThat(medals).allMatch(m -> m.text().length() <= 200 && !m.text().contains("%") && m.ribbon().matches("#[0-9a-f]{6}"))
                .allMatch(m -> m.stripe() == null || m.stripe().matches("#[0-9a-f]{6}")).allMatch(m -> m.words() == null || m.words().length() <= 500);
    }
}
