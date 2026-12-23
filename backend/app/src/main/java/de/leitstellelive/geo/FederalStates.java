package de.leitstellelive.geo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.routing.LatLon;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Bundesländer mit vereinfachten Grenzen, für die Funkrufnamen genau genug. */
@Component
public class FederalStates {

    /** Suchradien in Grad für Punkte, die durch die Vereinfachung knapp außerhalb liegen. */
    private static final double[] OFFSETS = {0, 0.01, 0.03, 0.08};

    private final Map<String, Rings> states = new LinkedHashMap<>();

    public FederalStates(ObjectMapper mapper) throws IOException {
        try (var in = new ClassPathResource("seed/geo/states.geojson").getInputStream()) {
            for (JsonNode feature : mapper.readTree(in).get("features")) {
                states.put(feature.at("/properties/key").asText(), new Rings(mapper, feature.get("geometry")));
            }
        }
    }

    /** Kürzel des Landes, z. B. „BY“. Leer weit außerhalb Deutschlands. */
    public Optional<String> at(LatLon p) {
        for (double offset : OFFSETS) {
            for (int direction = 0; direction < (offset == 0 ? 1 : 8); direction++) {
                double angle = direction * Math.PI / 4;
                LatLon probe = new LatLon(p.lat() + offset * Math.sin(angle), p.lon() + offset * Math.cos(angle));
                for (var state : states.entrySet()) {
                    if (state.getValue().contains(probe)) {
                        return Optional.of(state.getKey());
                    }
                }
            }
        }
        return Optional.empty();
    }
}
