package de.leitstellelive.vehicles;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.geo.FederalStates;
import de.leitstellelive.routing.LatLon;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Funkrufnamen nach Landesschema. Ein Muster besteht aus Text und Platzhaltern: {@code {ort}}, {@code {wache}} (Nummer
 * der Wache), {@code {kennung}} (Funkkennung des Typs), {@code {typ}} (Kurzname) und {@code {nr}} (laufende Nummer).
 * {@code {wache:2}} füllt Zahlen mit Nullen auf.
 */
@Service
public class CallsignService {

    /** @param patterns Muster je Organisation, dazu eigene für SEG und Hubschrauber */
    public record Scheme(String key, String name, Map<String, String> patterns) {
    }

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]*)}");
    private static final Pattern KNOWN = Pattern.compile("ort|typ|kennung|(wache|nr)(:[1-4])?");
    private static final Set<String> ORGS = Set.of("fire", "ems", "police", "thw", "seg", "water", "mountain", "sea",
            "air", "police-air");
    private static final String DEFAULT = "Florian {ort} {wache}/{kennung}-{nr}";
    private static final int MAX_LENGTH = 60;
    private static final TypeReference<Map<String, String>> PATTERNS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final FederalStates states;

    CallsignService(JdbcClient db, Json json, FederalStates states) {
        this.db = db;
        this.json = json;
        this.states = states;
    }

    public List<Scheme> schemes() {
        return db.sql("SELECT * FROM callsign_schemes ORDER BY name").query((rs, i) -> new Scheme(rs.getString("key"),
                rs.getString("name"), json.read(rs.getString("patterns_json"), PATTERNS))).list();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(String key, Map<String, String> patterns) {
        if (!patterns.keySet().equals(ORGS)) {
            throw ApiException.badRequest("Jede Organisation braucht genau ein Muster.");
        }
        patterns.values().forEach(CallsignService::check);
        if (db.sql("UPDATE callsign_schemes SET patterns_json = :patterns::jsonb WHERE key = :key")
                .param("patterns", json.write(patterns)).param("key", key).update() == 0) {
            throw ApiException.notFound("Dieses Schema gibt es nicht.");
        }
    }

    private static void check(String pattern) {
        if (pattern == null || pattern.isBlank() || pattern.length() > 80) {
            throw ApiException.badRequest("Ein Muster braucht zwischen 1 und 80 Zeichen.");
        }
        Matcher matcher = PLACEHOLDER.matcher(pattern);
        boolean numbered = false;
        while (matcher.find()) {
            if (!KNOWN.matcher(matcher.group(1)).matches()) {
                throw ApiException.badRequest("Unbekannter Platzhalter: " + matcher.group());
            }
            numbered |= matcher.group(1).startsWith("nr");
        }
        if (!numbered || PLACEHOLDER.matcher(pattern).replaceAll("").matches(".*[{}].*")) {
            throw ApiException.badRequest("Das Muster braucht den Platzhalter {nr} und nur vollständige Klammern.");
        }
    }

    String suggest(long userId, LatLon station, VehicleType type, String place, long stationNumber, long number) {
        String chosen = db.sql("SELECT coalesce(settings_json ->> 'callsignScheme', '') FROM users WHERE id = :id")
                .param("id", userId).query(String.class).single();
        // Ein unbekanntes Schema gilt wie keines: Dann entscheidet die Lage der Wache.
        String pattern = db.sql("SELECT patterns_json ->> :org FROM callsign_schemes WHERE key IN (:chosen, :state) "
                        + "ORDER BY key = :chosen DESC LIMIT 1")
                .param("org", type.callsignGroup()).param("chosen", chosen)
                .param("state", states.at(station).orElse("")).query(String.class).optional().orElse(DEFAULT);
        String result = fill(pattern, Map.of("ort", place, "typ", type.shortName(), "kennung", type.radioCode(),
                "wache", Long.toString(stationNumber), "nr", Long.toString(number)));
        // Nur der Ortsname kann sehr lang sein, die Nummern am Ende müssen bleiben.
        return result.length() <= MAX_LENGTH ? result : fill(pattern, Map.of(
                "ort", place.substring(0, Math.max(1, place.length() - (result.length() - MAX_LENGTH))).trim(),
                "typ", type.shortName(), "kennung", type.radioCode(), "wache", Long.toString(stationNumber),
                "nr", Long.toString(number)));
    }

    static String fill(String pattern, Map<String, String> values) {
        return PLACEHOLDER.matcher(pattern).replaceAll(match -> {
            String[] parts = match.group(1).split(":");
            String value = values.getOrDefault(parts[0], "");
            int width = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            return Matcher.quoteReplacement("0".repeat(Math.max(0, width - value.length())) + value);
        });
    }
}
