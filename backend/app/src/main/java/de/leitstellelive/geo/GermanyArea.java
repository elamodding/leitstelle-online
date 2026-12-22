package de.leitstellelive.geo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.routing.LatLon;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Prüft, ob ein Punkt in Deutschland liegt (gleiche Grenze wie die Kartenmaske im Frontend). */
@Component
public class GermanyArea {

    /** Äußere Ringe und Löcher. Die Gerade-Ungerade-Regel behandelt beides richtig. */
    private final List<double[][]> rings = new ArrayList<>();

    public GermanyArea(ObjectMapper mapper) throws IOException {
        JsonNode geometry;
        try (var in = new ClassPathResource("seed/geo/germany.geojson").getInputStream()) {
            geometry = mapper.readTree(in).get("geometry");
        }
        if (!geometry.get("type").asText().equals("MultiPolygon")) {
            throw new IllegalStateException("germany.geojson muss ein MultiPolygon enthalten");
        }
        for (JsonNode polygon : geometry.get("coordinates")) {
            for (JsonNode ring : polygon) {
                rings.add(mapper.convertValue(ring, double[][].class));
            }
        }
    }

    public boolean contains(LatLon p) {
        boolean inside = false;
        for (double[][] ring : rings) {
            for (int i = 0, j = ring.length - 1; i < ring.length; j = i++) {
                double[] a = ring[i];
                double[] b = ring[j];
                if ((a[1] > p.lat()) != (b[1] > p.lat())
                        && p.lon() < (b[0] - a[0]) * (p.lat() - a[1]) / (b[1] - a[1]) + a[0]) {
                    inside = !inside;
                }
            }
        }
        return inside;
    }
}
