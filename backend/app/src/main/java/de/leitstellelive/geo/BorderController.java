package de.leitstellelive.geo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.time.Duration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Grenzen für die Karte. Solange die Kreise noch nicht eingelesen sind, gibt es nur die mitgelieferten Umrisse der Länder. */
@RestController
class BorderController {

    /** Vier Nachkommastellen, wie in {@link GeodataImporter}. */
    private static final double PRECISION = 10_000;

    private final JdbcClient db;
    private final String states;

    BorderController(JdbcClient db, ObjectMapper mapper) throws IOException {
        this.db = db;
        ObjectNode result = mapper.createObjectNode();
        ArrayNode regions = result.putArray("regions");
        ArrayNode lines = result.putArray("lines");
        try (var in = new ClassPathResource("seed/geo/states.geojson").getInputStream()) {
            for (JsonNode state : mapper.readTree(in).get("features")) {
                JsonNode largest = null;
                for (JsonNode polygon : state.at("/geometry/coordinates")) {
                    for (JsonNode ring : polygon) {
                        lines.addObject().put("kinds", "STATE").put("path", encode(ring));
                        largest = largest == null || ring.size() > largest.size() ? ring : largest;
                    }
                }
                regions.addObject().put("kind", "STATE").put("name", state.at("/properties/name").asText())
                        .put("lat", middle(largest, 1)).put("lon", middle(largest, 0));
            }
        }
        states = result.toString();
    }

    private static double middle(JsonNode ring, int axis) {
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (JsonNode point : ring) {
            min = Math.min(min, point.get(axis).asDouble());
            max = Math.max(max, point.get(axis).asDouble());
        }
        return Math.round((min + max) / 2 * PRECISION) / PRECISION;
    }

    /** Wie {@code ST_AsEncodedPolyline}: Abstände zum Punkt davor, je fünf Bit ein Zeichen. */
    private static String encode(JsonNode ring) {
        StringBuilder out = new StringBuilder();
        long lat = 0;
        long lon = 0;
        for (JsonNode point : ring) {
            long nextLat = Math.round(point.get(1).asDouble() * PRECISION);
            long nextLon = Math.round(point.get(0).asDouble() * PRECISION);
            append(out, nextLat - lat);
            append(out, nextLon - lon);
            lat = nextLat;
            lon = nextLon;
        }
        return out.toString();
    }

    private static void append(StringBuilder out, long value) {
        long rest = value < 0 ? ~(value << 1) : value << 1;
        while (rest >= 0x20) {
            out.append((char) ((0x20 | rest & 0x1f) + 63));
            rest >>= 5;
        }
        out.append((char) (rest + 63));
    }

    /** Nach einem Update liegt bis zum nächsten Einlesen noch der alte Stand vor, den soll kein Browser aufheben. */
    private static boolean complete(String data) {
        return data.contains("\"SEAT\"") || data.contains("\"TOWN\"");
    }

    @GetMapping(value = "/api/v1/borders", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<String> borders() {
        var known = db.sql("SELECT data_json FROM borders LIMIT 1").query(String.class).optional();
        return ResponseEntity.ok().cacheControl(known.filter(BorderController::complete).isPresent() ? CacheControl.maxAge(Duration.ofDays(1)).cachePrivate() : CacheControl.noStore())
                .body(known.orElse(states));
    }
}
