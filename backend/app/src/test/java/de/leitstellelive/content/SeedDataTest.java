package de.leitstellelive.content;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SeedDataTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @ParameterizedTest(name = "{0} matches its schema")
    @ValueSource(strings = {"vehicle-types", "building-types", "mission-templates", "vehicle-roles"})
    void seedMatchesSchema(String name) throws IOException {
        var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(read("seed/schema/" + name + ".schema.json"));
        assertThat(schema.validate(read("seed/" + name + ".json"))).isEmpty();
    }

    @Test
    void everyRequiredRoleIsProvidedByAVehicleType() throws IOException {
        Set<String> provided = new HashSet<>();
        read("seed/vehicle-types.json")
                .forEach(v -> v.path("capabilities").path("roles").forEach(r -> provided.add(r.asText())));
        Set<String> required = new HashSet<>();
        read("seed/mission-templates.json").forEach(m -> {
            collectRoles(m.get("requirements"), required);
            m.path("reinforcements").forEach(r -> collectRoles(r.get("requirements"), required));
        });
        assertThat(required).isNotEmpty();
        assertThat(provided).containsAll(required);
    }

    @Test
    void everyEscalationTargetExists() throws IOException {
        Map<String, List<String>> targets = escalationTargets();
        assertThat(targets.values()).anyMatch(list -> !list.isEmpty());
        targets.forEach((key, list) -> assertThat(targets.keySet()).as(key).containsAll(list));
    }

    @Test
    void escalationsContainNoCycle() throws IOException {
        Map<String, List<String>> targets = escalationTargets();
        Set<String> acyclic = new HashSet<>();
        targets.keySet().forEach(key -> assertNoCycle(key, targets, new LinkedHashSet<>(), acyclic));
    }

    @ParameterizedTest(name = "probabilities of {0} add up to at most 1")
    @ValueSource(strings = {"escalations", "reinforcements"})
    void probabilitiesAddUpToAtMostOne(String field) throws IOException {
        read("seed/mission-templates.json").forEach(m -> {
            BigDecimal sum = BigDecimal.ZERO;
            for (JsonNode entry : m.path(field)) {
                sum = sum.add(entry.get("probability").decimalValue());
            }
            assertThat(sum).as(m.get("key").asText()).isLessThanOrEqualTo(BigDecimal.ONE);
        });
    }

    private static void collectRoles(JsonNode requirements, Set<String> roles) {
        requirements.forEach(r -> {
            if (r.get("type").asText().equals("vehicle")) {
                roles.add(r.get("role").asText());
            }
        });
    }

    private static Map<String, List<String>> escalationTargets() throws IOException {
        Map<String, List<String>> targets = new HashMap<>();
        read("seed/mission-templates.json").forEach(m -> {
            List<String> list = new ArrayList<>();
            m.path("escalations").forEach(e -> list.add(e.get("template").asText()));
            targets.put(m.get("key").asText(), list);
        });
        return targets;
    }

    private static void assertNoCycle(String key, Map<String, List<String>> targets, Set<String> path,
                                      Set<String> acyclic) {
        if (acyclic.contains(key)) {
            return;
        }
        assertThat(path.add(key)).as("escalation cycle %s -> %s", path, key).isTrue();
        targets.getOrDefault(key, List.of()).forEach(next -> assertNoCycle(next, targets, path, acyclic));
        path.remove(key);
        acyclic.add(key);
    }

    private static JsonNode read(String path) throws IOException {
        try (InputStream in = SeedDataTest.class.getClassLoader().getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            return MAPPER.readTree(in);
        }
    }
}
