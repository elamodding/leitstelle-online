package de.leitstellelive.geo;

import de.leitstellelive.core.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Echte Wachen und Schulen aus OpenStreetMap zum Einblenden auf der Karte. Die Arten vergibt {@code PoiKinds} im Routing-Modul. */
@RestController
class RealStationController {

    private static final Map<String, List<String>> GROUPS = Map.of("fire", List.of("FIRE_STATION"), "ems", List.of("RESCUE_STATION"),
            "police", List.of("POLICE_STATION"), "thw", List.of("THW_SITE"), "water", List.of("WATER_RESCUE"), "mountain", List.of("MOUNTAIN_RESCUE"),
            "hospital", List.of("HOSPITAL_SITE"));
    /** Schulen für Einsatzkräfte erkennt nur ihr Name, eingetragen sind sie als Schule, Hochschule oder Wache. */
    private static final String ACADEMY = "coalesce(name, '') ~* '(feuerwehr|brandschutz|rettungs|notfallsanit|polizei|katastrophenschutz|bevölkerungsschutz|zivilschutz|zivile verteidigung|"
            + "\\mthw\\M|technisches hilfswerk|bergwacht|\\mzoll|zollverwaltung).*(schule|akademie|ausbildungszentrum|bildungszentrum|ausbildungsstätte|institut)\\M"
            + "|(schule|akademie|institut|bildungszentrum)\\M.*(feuerwehr|brandschutz|rettungsdienst|notfallmedizin|polizei|katastrophenschutz|bevölkerungsschutz|zollverwaltung)' "
            + "AND name !~* 'kinder|fahrschule|grundschule|gesamtschule|realschule|hauptschule|gymnasium|förderschule|zoll(ern|st|haus|verein|hof|amt|weg|platz)'";
    /** Bedingung je Art. */
    private static final Map<String, String> SCHOOLS = Map.of(
            "academy", "kind IN ('SCHOOL', 'UNIVERSITY', 'FIRE_STATION', 'RESCUE_STATION', 'POLICE_STATION', 'THW_SITE', 'WATER_RESCUE', 'MOUNTAIN_RESCUE') AND " + ACADEMY,
            "school", "kind = 'SCHOOL' AND NOT (" + ACADEMY + ")");
    private static final Duration KEEP = Duration.ofHours(6);
    private static final String EMPTY = "[]";

    private record Answer(String body, Instant until) {
    }

    private final JdbcClient db;
    private final Map<String, Answer> known = new ConcurrentHashMap<>();

    RealStationController(JdbcClient db) {
        this.db = db;
    }

    /** Je Wache Breite, Länge und Name, falls sie einen hat. */
    @GetMapping(value = "/api/v1/real-stations/{group}", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<String> stations(@PathVariable String group) {
        String where = SCHOOLS.getOrDefault(group, "kind IN (:kinds)");
        if (!GROUPS.containsKey(group) && !SCHOOLS.containsKey(group)) {
            throw ApiException.notFound("Diese Art von Wachen gibt es nicht.");
        }
        Answer answer = known.compute(group, (key, old) -> old != null && old.until.isAfter(Instant.now()) ? old : load(where, GROUPS.getOrDefault(group, List.of())));
        // Nach einem Update liest der Server die Orte vielleicht gerade erst ein.
        boolean empty = answer.body.equals(EMPTY);
        return ResponseEntity.ok().cacheControl(empty ? CacheControl.noStore() : CacheControl.maxAge(Duration.ofDays(1)).cachePrivate()).body(answer.body);
    }

    private Answer load(String where, List<String> kinds) {
        var query = db.sql("SELECT coalesce(json_agg(json_build_array(round(ST_Y(geom::geometry)::numeric, 5), round(ST_X(geom::geometry)::numeric, 5), name)), '[]')::text "
                + "FROM pois WHERE " + where);
        String body = (kinds.isEmpty() ? query : query.param("kinds", kinds)).query(String.class).single();
        return new Answer(body, Instant.now().plus(body.equals(EMPTY) ? Duration.ofMinutes(1) : KEEP));
    }
}
