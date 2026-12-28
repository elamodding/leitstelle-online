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

    /** Eine vertauschte oder erfundene Lage gäbe einer ganzen Gegend das falsche Kennwort. */
    @Test
    void everyWordLiesInItsState() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var states = new de.leitstellelive.geo.FederalStates(mapper);
        mapper.readTree(getClass().getResourceAsStream("/seed/callsigns.json")).forEach(s -> {
            assertThat(s.get("words").has("police")).as(s.get("key").asText()).isTrue();
            s.get("words").forEach(list -> list.forEach(w -> assertThat(near(states, w.get("lat").asDouble(), w.get("lon").asDouble()))
                    .as(w.toString()).contains(s.get("key").asText())));
        });
    }

    /** Die Grenzen im Spiel sind vereinfacht, Orte direkt an einer Landesgrenze dürfen ein paar Kilometer danebenliegen. */
    private static java.util.Set<String> near(de.leitstellelive.geo.FederalStates states, double lat, double lon) {
        var found = new java.util.HashSet<String>();
        for (double north : new double[]{-0.04, 0, 0.04}) {
            for (double east : new double[]{-0.06, 0, 0.06}) {
                states.at(new de.leitstellelive.routing.LatLon(lat + north, lon + east)).ifPresent(found::add);
            }
        }
        return found;
    }
}
