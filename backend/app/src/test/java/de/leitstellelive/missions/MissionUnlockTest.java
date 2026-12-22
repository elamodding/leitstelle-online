package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MissionUnlockTest {

    @Test
    void emptyConditionIsAlwaysUnlocked() throws Exception {
        assertThat(MissionGenerator.isUnlocked(json("{}"), Map.of(), 0)).isTrue();
    }

    @Test
    void requiresBuildingsAndVehiclesTogether() throws Exception {
        JsonNode unlock = json("{\"buildings\":{\"feuerwache\":2},\"vehicles\":3}");
        assertThat(MissionGenerator.isUnlocked(unlock, Map.of("feuerwache", 2), 3)).isTrue();
        assertThat(MissionGenerator.isUnlocked(unlock, Map.of("feuerwache", 1), 3)).isFalse();
        assertThat(MissionGenerator.isUnlocked(unlock, Map.of("feuerwache", 2), 2)).isFalse();
        assertThat(MissionGenerator.isUnlocked(unlock, Map.of(), 10)).isFalse();
    }

    private static JsonNode json(String text) throws Exception {
        return new ObjectMapper().readTree(text);
    }
}
