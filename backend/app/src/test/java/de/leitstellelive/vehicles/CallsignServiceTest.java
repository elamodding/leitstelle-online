package de.leitstellelive.vehicles;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class CallsignServiceTest {

    private static final Map<String, String> VALUES = Map.of("ort", "Bad $1 Ort", "wache", "3", "kennung", "83",
            "typ", "RTW", "nr", "12");

    @Test
    void placeholdersArePaddedOnlyAsFarAsNeeded() {
        assertThat(CallsignService.fill("Rettung {ort} {wache:2}/{kennung}-{nr:2} {typ}", VALUES))
                .isEqualTo("Rettung Bad $1 Ort 03/83-12 RTW");
        assertThat(CallsignService.fill("{nr}-{nr:4}", VALUES)).isEqualTo("12-0012");
    }

    /** Vertippte Fahrzeugtypen in der Vorlage fielen sonst niemandem auf. */
    @Test
    void theSeedKnowsEveryVehicleTypeItNames() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var types = new java.util.HashSet<String>();
        mapper.readTree(getClass().getResourceAsStream("/seed/vehicle-types.json")).forEach(t -> types.add(t.get("key").asText()));
        var schemes = mapper.readTree(getClass().getResourceAsStream("/seed/callsigns.json"));
        assertThat(schemes).hasSize(16);
        schemes.forEach(s -> assertThat(types).as(s.get("name").asText()).containsAll(() -> s.get("codes").fieldNames()));
    }
}
