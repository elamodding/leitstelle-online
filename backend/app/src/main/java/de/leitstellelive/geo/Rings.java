package de.leitstellelive.geo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.routing.LatLon;
import java.util.ArrayList;
import java.util.List;

/** Fläche aus äußeren Ringen und Löchern. Die Gerade-Ungerade-Regel behandelt beides richtig. */
final class Rings {

    private final List<double[][]> rings = new ArrayList<>();

    /** @param geometry MultiPolygon im GeoJSON-Format */
    Rings(ObjectMapper mapper, JsonNode geometry) {
        if (!geometry.path("type").asText().equals("MultiPolygon")) {
            throw new IllegalStateException("Erwartet wird ein MultiPolygon");
        }
        for (JsonNode polygon : geometry.get("coordinates")) {
            for (JsonNode ring : polygon) {
                rings.add(mapper.convertValue(ring, double[][].class));
            }
        }
    }

    boolean contains(LatLon p) {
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
