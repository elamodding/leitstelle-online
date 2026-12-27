package de.leitstellelive.routing;

import com.graphhopper.util.shapes.GHPoint;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Interne HTTP-Schnittstelle, nur auf 127.0.0.1 erreichbar. */
@RestController
class RoutingController {

    record Coordinate(double lat, double lon) {
        GHPoint toPoint() {
            return new GHPoint(lat, lon);
        }
    }

    record MatrixRequest(List<Coordinate> from, Coordinate to) {
    }

    record DetourRequest(Coordinate from, Coordinate to, List<Coordinate> closed) {
    }

    record CoverageRequest(List<CoverageMap.Source> sources, int seconds) {
    }

    private final RouteEngine engine;

    RoutingController(RouteEngine engine) {
        this.engine = engine;
    }

    @GetMapping("/route")
    ResponseEntity<RouteEngine.Route> route(@RequestParam double fromLat, @RequestParam double fromLon,
                                            @RequestParam double toLat, @RequestParam double toLon) {
        return ResponseEntity.of(engine.route(new GHPoint(fromLat, fromLon), new GHPoint(toLat, toLon)));
    }

    /** Route um gesperrte Stellen herum. */
    @PostMapping("/detour")
    ResponseEntity<RouteEngine.Route> detour(@RequestBody DetourRequest request) {
        return ResponseEntity.of(engine.route(request.from().toPoint(), request.to().toPoint(),
                request.closed().stream().map(Coordinate::toPoint).toList()));
    }

    @PostMapping("/matrix")
    List<RouteEngine.TravelTime> matrix(@RequestBody MatrixRequest request) {
        return engine.matrix(request.from().stream().map(Coordinate::toPoint).toList(), request.to().toPoint());
    }

    @PostMapping("/coverage")
    CoverageMap.Result coverage(@RequestBody CoverageRequest request) {
        return engine.coverage(request.sources(), request.seconds());
    }

    @GetMapping("/snap")
    ResponseEntity<RouteEngine.SnappedPoint> snap(@RequestParam double lat, @RequestParam double lon) {
        return ResponseEntity.of(engine.snap(new GHPoint(lat, lon)));
    }

    @GetMapping("/health")
    Map<String, Object> health() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "ok");
        result.put("dataDate", engine.dataDate());
        return result;
    }
}
