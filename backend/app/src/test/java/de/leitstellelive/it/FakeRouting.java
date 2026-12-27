package de.leitstellelive.it;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.Json;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Ersatz für den Routing-Dienst. Kein Mockito-Mock: Dessen Vorgaben gehen verloren, wenn Hintergrundaufträge ihn
 * gerade aufrufen. Ein Test setzt die Antworten, {@link IntegrationTest} vor jedem Test die üblichen.
 */
@Primary
class FakeRouting extends RoutingClient {

    interface Routes {
        Optional<Route> between(LatLon from, LatLon to) throws Exception;
    }

    interface Snaps {
        Optional<SnappedPoint> near(LatLon point);
    }

    interface Matrices {
        List<TravelTime> of(List<LatLon> from, LatLon to);
    }

    interface Coverages {
        Coverage of(List<Source> sources, int seconds);
    }

    volatile Routes routes;
    volatile Routes detours = (from, to) -> Optional.empty();
    volatile Snaps snaps;
    volatile Matrices matrices;
    volatile Coverages coverages;

    FakeRouting(StringRedisTemplate redis, Json json) {
        super("http://127.0.0.1:1", redis, json);
    }

    @Override
    public Optional<Route> route(LatLon from, LatLon to) {
        return call(() -> routes.between(from, to));
    }

    @Override
    public Optional<Route> detour(LatLon from, LatLon to, List<LatLon> closed) {
        return call(() -> detours.between(from, to));
    }

    @Override
    public Optional<SnappedPoint> snap(LatLon point) {
        return snaps.near(point);
    }

    @Override
    public List<TravelTime> matrix(List<LatLon> from, LatLon to) {
        return matrices.of(from, to);
    }

    @Override
    public Coverage coverage(long userId, List<Source> sources, int seconds) {
        return coverages.of(sources, seconds);
    }

    @Override
    public Optional<JsonNode> health() {
        return Optional.empty();
    }

    private static <T> T call(Callable<T> action) {
        try {
            return action.call();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
