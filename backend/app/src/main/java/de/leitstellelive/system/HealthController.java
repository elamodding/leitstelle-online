package de.leitstellelive.system;

import de.leitstellelive.routing.RoutingClient;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Gesundheitsprüfung für Installer und Überwachung. Antwortet mit 503, wenn ein Baustein fehlt. */
@RestController
class HealthController {

    private final JdbcClient db;
    private final StringRedisTemplate redis;
    private final RoutingClient routing;
    private final String version;

    HealthController(JdbcClient db, StringRedisTemplate redis, RoutingClient routing,
                     @Value("${app.version}") String version) {
        this.db = db;
        this.redis = redis;
        this.routing = routing;
        this.version = version;
    }

    @GetMapping("/api/health")
    ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> result = new LinkedHashMap<>();
        boolean database = works(() -> db.sql("SELECT count(*) FROM building_types").query(Long.class).single());
        boolean cache = works(() -> redis.hasKey("leitstelle:health"));
        boolean roads = routing.health().isPresent();
        boolean ok = database && cache && roads;
        result.put("status", ok ? "ok" : "gestört");
        result.put("version", version);
        result.put("database", database);
        result.put("redis", cache);
        result.put("routing", roads);
        return ResponseEntity.status(ok ? 200 : 503).body(result);
    }

    private static boolean works(Runnable check) {
        try {
            check.run();
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
