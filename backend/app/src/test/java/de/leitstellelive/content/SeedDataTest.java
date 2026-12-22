package de.leitstellelive.content;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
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
        read("seed/mission-templates.json").forEach(m -> m.get("requirements").forEach(r -> {
            if (r.get("type").asText().equals("vehicle")) {
                required.add(r.get("role").asText());
            }
        }));
        assertThat(required).isNotEmpty();
        assertThat(provided).containsAll(required);
    }

    private static JsonNode read(String path) throws IOException {
        try (InputStream in = SeedDataTest.class.getClassLoader().getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            return MAPPER.readTree(in);
        }
    }
}
