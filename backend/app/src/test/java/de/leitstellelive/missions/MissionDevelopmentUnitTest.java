package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class MissionDevelopmentUnitTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private record Entry(String name, double probability) {
    }

    @Test
    void mergeAddsSameKindsAndAppendsNewOnesWithoutTouchingTheInput() {
        String base = "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":2},"
                + "{\"type\":\"capability\",\"key\":\"water\",\"label\":\"Liter\",\"amount\":1500},"
                + "{\"type\":\"personnel\",\"org\":\"fire\",\"count\":6}]";
        JsonNode requirements = json(base);
        JsonNode additions = json("[{\"type\":\"capability\",\"key\":\"water\",\"label\":\"Liter\",\"amount\":500},"
                + "{\"type\":\"vehicle\",\"role\":\"DLK\",\"count\":1},"
                + "{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":1},"
                + "{\"type\":\"personnel\",\"org\":\"ems\",\"count\":2}]");

        // Als Text verglichen: merge rechnet mit long, der Parser liefert int.
        assertThat(MissionDevelopment.merge(requirements, additions).toString()).isEqualTo(json(
                "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":3},"
                        + "{\"type\":\"capability\",\"key\":\"water\",\"label\":\"Liter\",\"amount\":2000},"
                        + "{\"type\":\"personnel\",\"org\":\"fire\",\"count\":6},"
                        + "{\"type\":\"vehicle\",\"role\":\"DLK\",\"count\":1},"
                        + "{\"type\":\"personnel\",\"org\":\"ems\",\"count\":2}]").toString());
        assertThat(requirements).isEqualTo(json(base));
    }

    @Test
    void rollPicksByCumulativeProbability() {
        var entries = List.of(new Entry("a", 0.2), new Entry("b", 0.3));
        assertThat(roll(entries, 0.0)).isEqualTo("a");
        assertThat(roll(entries, 0.19)).isEqualTo("a");
        assertThat(roll(entries, 0.2)).isEqualTo("b");
        assertThat(roll(entries, 0.49)).isEqualTo("b");
        assertThat(roll(entries, 0.51)).isNull();
        assertThat(roll(entries, 0.999)).isNull();
    }

    @Test
    void rollHandlesEmptyListAndCertainty() {
        assertThat(roll(List.of(), 0.0)).isNull();
        assertThat(roll(List.of(new Entry("a", 1.0)), Math.nextDown(1.0))).isEqualTo("a");
        assertThat(roll(List.of(new Entry("never", 0.0)), 0.0)).isNull();
    }

    private static String roll(List<Entry> entries, double ticket) {
        Entry entry = MissionDevelopment.roll(entries, Entry::probability, ticket);
        return entry == null ? null : entry.name();
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
