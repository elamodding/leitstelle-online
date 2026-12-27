package de.leitstellelive.vehicles;

import de.leitstellelive.core.GameEvents.TrafficChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.routing.RoutingClient.SnappedPoint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Staus und Sperrungen auf echten Straßen. Um eine Sperrung führt der Weg herum, im Stau geht es langsam voran, mit
 * Blaulicht durch die Rettungsgasse etwas schneller. Gleich für alle Spieler, betroffen sind Fahrten, die danach beginnen.
 */
@Component
public class Traffic {

    public enum Kind { JAM, CLOSURE }

    public record Obstacle(long id, Kind kind, double lat, double lon, int radius, String street, Instant endsAt) {
        LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(Traffic.class);
    private static final double METERS_PER_DEGREE = 111_320;
    private static final double MIN_RADIUS = 1000;
    private static final double MAX_RADIUS = 9000;
    private static final double NEARBY = 15_000;
    private static final double MAX_SNAP = 250;
    private static final int MAX_TOTAL = 400;
    /** Weiter lohnt es sich nicht, eine Umleitung zu rechnen: Die Kolonne wird an der Sperrung vorbeigelotst. */
    private static final double MAX_DETOUR = 120_000;
    private static final long WAVED_THROUGH_MS = 180_000;
    /** So nah gilt man als an der Sperrung stehend. */
    private static final double NEAR_CLOSURE = 60;
    private static final long CACHE_MS = 5000;
    /** So viel vom Zeitverlust bleibt mit Blaulicht übrig. */
    private static final double LANE_SHARE = 0.35;

    private final JdbcClient db;
    private final GameSettings settings;
    private final RoutingClient routing;
    private final ApplicationEventPublisher events;
    private volatile List<Obstacle> cached = List.of();
    private volatile long cachedUntil;

    Traffic(JdbcClient db, GameSettings settings, RoutingClient routing, ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.routing = routing;
        this.events = events;
    }

    public List<Obstacle> current() {
        if (!settings.getBoolean("feature.traffic")) {
            return List.of();
        }
        long now = System.currentTimeMillis();
        if (now > cachedUntil) {
            cached = load();
            cachedUntil = now + CACHE_MS;
        }
        return cached;
    }

    private List<Obstacle> load() {
        return db.sql("SELECT * FROM traffic_events WHERE ends_at > now() ORDER BY id").query((rs, i) -> new Obstacle(rs.getLong("id"),
                Kind.valueOf(rs.getString("kind")), rs.getDouble("lat"), rs.getDouble("lon"), rs.getInt("radius"), rs.getString("street"),
                Sql.instant(rs, "ends_at"))).list();
    }

    /** Der Weg, wie er mit den Staus und Sperrungen von jetzt aussieht. */
    Route through(Route planned, LatLon from, LatLon to, boolean emergency) {
        List<Obstacle> all = current();
        if (all.isEmpty()) {
            return planned;
        }
        // Wer an der Sperrung steht oder genau dorthin muss, kommt durch.
        List<Obstacle> closures = all.stream().filter(o -> o.kind == Kind.CLOSURE && distance(o.position(), from) > NEAR_CLOSURE
                && distance(o.position(), to) > NEAR_CLOSURE).toList();
        Route route = closures.stream().noneMatch(o -> crossing(planned, o) >= 0) ? planned : around(planned, from, to, closures);
        double loss = Math.max(0, settings.getDouble("traffic.jamFactor") - 1) * (emergency ? LANE_SHARE : 1);
        for (Obstacle jam : all) {
            if (jam.kind == Kind.JAM) {
                route = slowed(route, jam, loss);
            }
        }
        return route;
    }

    private Route around(Route planned, LatLon from, LatLon to, List<Obstacle> closures) {
        if (planned.distance() <= MAX_DETOUR) {
            LatLon middle = new LatLon((from.lat() + to.lat()) / 2, (from.lon() + to.lon()) / 2);
            Optional<Route> detour = routing.detour(from, to, closures.stream().filter(o -> distance(o.position(), middle) < planned.distance())
                    .limit(20).map(Obstacle::position).toList());
            if (detour.isPresent() && detour.get().timeMs() < planned.timeMs() + 10 * WAVED_THROUGH_MS) {
                return detour.get();
            }
        }
        Route route = planned;
        for (Obstacle o : closures) {
            int at = crossing(route, o);
            if (at >= 0) {
                route = route.haltAt(at, WAVED_THROUGH_MS);
            }
        }
        return route;
    }

    /** Erster Stützpunkt vor der Stelle oder -1. */
    private static int crossing(Route route, Obstacle o) {
        double[][] p = route.points();
        for (int i = 1; i < p.length; i++) {
            if (inside(p[i - 1], p[i], o) > 0) {
                return i - 1;
            }
        }
        return -1;
    }

    /** Verlängert die Zeit auf dem Stück, das im Stau liegt. */
    static Route slowed(Route route, Obstacle jam, double loss) {
        double[][] p = route.points();
        long[] times = route.times().clone();
        double lost = 0;
        for (int i = 1; i < p.length; i++) {
            lost += (route.times()[i] - route.times()[i - 1]) * inside(p[i - 1], p[i], jam) * loss;
            times[i] += Math.round(lost);
        }
        return lost == 0 ? route : new Route(route.distance(), times[times.length - 1], p, times, route.junctions(), route.emergency());
    }

    /** Anteil der Strecke von a nach b, der im Kreis um die Stelle liegt. */
    static double inside(double[] a, double[] b, Obstacle o) {
        double scale = Math.cos(Math.toRadians(o.lat)) * METERS_PER_DEGREE;
        double ax = (a[0] - o.lon) * scale;
        double ay = (a[1] - o.lat) * METERS_PER_DEGREE;
        double dx = (b[0] - a[0]) * scale;
        double dy = (b[1] - a[1]) * METERS_PER_DEGREE;
        double length = dx * dx + dy * dy;
        if (length == 0) {
            return 0;
        }
        double half = (ax * dx + ay * dy) / length;
        double root = half * half - (ax * ax + ay * ay - (double) o.radius * o.radius) / length;
        return root <= 0 ? 0 : Math.max(0, Math.min(1, -half + Math.sqrt(root)) - Math.max(0, -half - Math.sqrt(root)));
    }

    private static double distance(LatLon a, LatLon b) {
        return Math.hypot((a.lat() - b.lat()) * METERS_PER_DEGREE, (a.lon() - b.lon()) * METERS_PER_DEGREE * Math.cos(Math.toRadians(a.lat())));
    }

    /** Räumt Vergangenes weg und lässt in der Nähe der Spieler, die gerade da sind, Neues entstehen. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void minute() {
        boolean changed = db.sql("DELETE FROM traffic_events WHERE ends_at <= now()").update() > 0;
        if (settings.getBoolean("feature.traffic")) {
            double chance = settings.getDouble("traffic.perHour") / 60;
            List<LatLon> near = db.sql("""
                            SELECT DISTINCT ON (u.id) ST_Y(b.geom::geometry), ST_X(b.geom::geometry) FROM users u JOIN buildings b ON b.user_id = u.id
                            WHERE u.last_seen > now() - interval '15 minutes' ORDER BY u.id, random()""")
                    .query((rs, i) -> new LatLon(rs.getDouble(1), rs.getDouble(2))).list();
            for (LatLon home : near) {
                if (ThreadLocalRandom.current().nextDouble() < chance) {
                    try {
                        changed |= arise(home);
                    } catch (RuntimeException e) {
                        log.warn("Keine Verkehrsstörung angelegt: {}", e.getMessage());
                        break;
                    }
                }
            }
        }
        if (changed) {
            cachedUntil = 0;
            events.publishEvent(new TrafficChanged());
        }
    }

    boolean arise(LatLon home) {
        List<Obstacle> now = load();
        if (now.size() >= MAX_TOTAL || now.stream().filter(o -> distance(o.position(), home) < NEARBY).count() >= settings.getLong("traffic.maxNearby")) {
            return false;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(2 * Math.PI);
        double far = random.nextDouble(MIN_RADIUS, MAX_RADIUS);
        LatLon point = new LatLon(home.lat() + far * Math.sin(angle) / METERS_PER_DEGREE,
                home.lon() + far * Math.cos(angle) / METERS_PER_DEGREE / Math.cos(Math.toRadians(home.lat())));
        SnappedPoint road = routing.snap(point).filter(s -> s.distance() < MAX_SNAP && s.street() != null && !s.street().isBlank()).orElse(null);
        if (road == null) {
            return false;
        }
        boolean closure = random.nextDouble() * 100 < settings.getDouble("traffic.closureShare");
        long longest = Math.max(1, settings.getLong("traffic.maxMinutes"));
        db.sql("INSERT INTO traffic_events (kind, lat, lon, radius, street, ends_at) VALUES (:kind, :lat, :lon, :radius, :street, :end)")
                .param("kind", (closure ? Kind.CLOSURE : Kind.JAM).name()).param("lat", road.lat()).param("lon", road.lon())
                .param("radius", closure ? 15 : random.nextInt(200, 700)).param("street", road.street())
                .param("end", Sql.ts(Sql.now().plusSeconds(random.nextLong(longest * 20, longest * 60 + 1)))).update();
        cachedUntil = 0;
        return true;
    }
}
