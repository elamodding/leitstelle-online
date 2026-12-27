package de.leitstellelive.routing;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Zugriff auf den Routing-Dienst mit Redis-Cache. Für Bodenfahrzeuge gibt es absichtlich keine Luftlinie als Ersatz:
 * Ist der Dienst nicht erreichbar, schlägt die Aktion mit einer klaren Meldung fehl.
 */
@Component
public class RoutingClient {

    public record TravelTime(double distance, long timeMs) {
    }

    public record SnappedPoint(double lat, double lon, String street, double distance) {
    }

    /**
     * @param factor Tempo der Fahrzeuge an diesem Standort im Vergleich zur berechneten Fahrzeit
     * @param delay  Sekunden bis zum Ausrücken
     */
    public record Source(double lat, double lon, double factor, int delay, double top) {
    }

    /**
     * Erreichbare Straßen als Raster aus Zellen der Web-Mercator-Karte.
     *
     * @param zoom  die Weltkarte ist {@code 2^zoom} Zellen breit
     * @param cells je Zelle drei Werte hintereinander: x, y und kürzeste Fahrzeit in Sekunden
     */
    public record Coverage(int zoom, int[] cells) {
    }

    private static final Logger log = LoggerFactory.getLogger(RoutingClient.class);
    /** Kurz, weil Einsatzorte fast immer einmalig sind und jede Route mehrere Kilobyte belegt. */
    private static final Duration CACHE_TTL = Duration.ofHours(1);
    private static final Duration COVERAGE_TTL = Duration.ofMinutes(2);

    private final RestClient http;
    private final StringRedisTemplate redis;
    private final Json json;

    public RoutingClient(@Value("${app.routing-url}") String url, StringRedisTemplate redis, Json json) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().baseUrl(url).requestFactory(factory).build();
        this.redis = redis;
        this.json = json;
    }

    /** Route ohne Sonderrechte-Faktor. Leer, wenn es keine Straßenverbindung gibt. */
    public Optional<Route> route(LatLon from, LatLon to) {
        String key = String.format(Locale.ROOT, "leitstelle:route:%.5f,%.5f;%.5f,%.5f",
                from.lat(), from.lon(), to.lat(), to.lon());
        String cached = cacheGet(key);
        if (cached != null) {
            return Optional.of(json.read(cached, Route.class));
        }
        Optional<Route> route = call(() -> http.get()
                .uri("/route?fromLat={a}&fromLon={b}&toLat={c}&toLon={d}", from.lat(), from.lon(), to.lat(), to.lon())
                .retrieve().body(Route.class));
        route.ifPresent(r -> cachePut(key, json.write(r), CACHE_TTL));
        return route;
    }

    /** Route um gesperrte Stellen herum. Leer, wenn es keine gibt. */
    public Optional<Route> detour(LatLon from, LatLon to, List<LatLon> closed) {
        return call(() -> http.post().uri("/detour").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("from", from, "to", to, "closed", closed)).retrieve().body(Route.class));
    }

    /** Fahrzeiten mehrerer Startpunkte zu einem Ziel. Nicht erreichbare Startpunkte ergeben {@code null}. */
    public List<TravelTime> matrix(List<LatLon> from, LatLon to) {
        if (from.isEmpty()) {
            return List.of();
        }
        return call(() -> http.post().uri("/matrix").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("from", from, "to", to)).retrieve().body(TravelTime[].class))
                .map(Arrays::asList).orElseThrow(RoutingClient::unavailable);
    }

    /**
     * Bereiche, die von mindestens einem Standort in der Zeit erreichbar sind.
     *
     * @param userId nur sein letztes Ergebnis bleibt im Cache, denn es kann ein Megabyte groß sein
     */
    public Coverage coverage(long userId, List<Source> sources, int seconds) {
        if (sources.isEmpty()) {
            return new Coverage(0, new int[0]);
        }
        Map<String, Object> request = Map.of("sources", sources, "seconds", seconds);
        String key = "leitstelle:coverage:" + userId;
        String input = seconds + json.write(sources) + "\n";
        String cached = cacheGet(key);
        if (cached != null && cached.startsWith(input)) {
            return json.read(cached.substring(input.length()), Coverage.class);
        }
        Coverage coverage = call(() -> http.post().uri("/coverage").contentType(MediaType.APPLICATION_JSON)
                .body(request).retrieve().body(Coverage.class)).orElseThrow(RoutingClient::unavailable);
        cachePut(key, input + json.write(coverage), COVERAGE_TTL);
        return coverage;
    }

    public Optional<SnappedPoint> snap(LatLon point) {
        return call(() -> http.get().uri("/snap?lat={a}&lon={b}", point.lat(), point.lon())
                .retrieve().body(SnappedPoint.class));
    }

    public Optional<JsonNode> health() {
        try {
            return Optional.ofNullable(http.get().uri("/health").retrieve().body(JsonNode.class));
        } catch (RestClientException e) {
            return Optional.empty();
        }
    }

    private <T> Optional<T> call(java.util.function.Supplier<T> request) {
        try {
            return Optional.ofNullable(request.get());
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            log.error("Routing-Dienst nicht erreichbar: {}", e.getMessage());
            throw unavailable();
        }
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "Die Routenberechnung ist gerade nicht erreichbar. Bitte versuche es gleich noch einmal.");
    }

    private String cacheGet(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (DataAccessException e) {
            log.warn("Routen-Cache nicht lesbar: {}", e.getMessage());
            return null;
        }
    }

    private void cachePut(String key, String value, Duration ttl) {
        try {
            redis.opsForValue().set(key, value, ttl);
        } catch (DataAccessException e) {
            log.warn("Routen-Cache nicht schreibbar: {}", e.getMessage());
        }
    }
}
