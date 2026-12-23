package de.leitstellelive.geo;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.routing.LatLon;
import java.io.IOException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Prüft, ob ein Punkt in Deutschland liegt (gleiche Grenze wie die Kartenmaske im Frontend). */
@Component
public class GermanyArea {

    private final Rings rings;

    public GermanyArea(ObjectMapper mapper) throws IOException {
        try (var in = new ClassPathResource("seed/geo/germany.geojson").getInputStream()) {
            rings = new Rings(mapper, mapper.readTree(in).get("geometry"));
        }
    }

    public boolean contains(LatLon p) {
        return rings.contains(p);
    }
}
