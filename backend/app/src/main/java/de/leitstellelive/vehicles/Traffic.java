package de.leitstellelive.vehicles;

import de.leitstellelive.core.GameEvents.TrafficChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.routing.RoutingClient.SnappedPoint;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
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
 * Staus und Sperrungen auf echten Straßen, nur auf Autobahnen und in Innenstädten. Auf den Autobahnen sind es im Schnitt so
 * viele zugleich wie in Wirklichkeit: 2025 zählte der ADAC rund 478.000 Staustunden, das sind etwa 55 zu jeder Zeit. Um eine Sperrung führt der Weg herum, im Stau geht es langsam voran, mit
 * Blaulicht durch die Rettungsgasse etwas schneller. Gleich für alle Spieler, betroffen sind Fahrten, die danach beginnen.
 */
@Component
public class Traffic {

    public enum Kind { JAM, CLOSURE }

    /**
     * @param radius   Meter um die Stelle, in denen der Verkehr steht
     * @param motorway auf der Autobahn, Straßen daneben bleiben frei
     */
    public record Obstacle(long id, Kind kind, double lat, double lon, int radius, String street, boolean motorway, Instant endsAt) {
        LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(Traffic.class);
    private static final double METERS_PER_DEGREE = 111_320;
    private static final double NEARBY = 15_000;
    private static final double MAX_SNAP = 250;
    /** So weit von der Wache liegt eine Innenstadt höchstens, damit dort etwas entsteht. */
    private static final double CITY_REACH = 25_000;
    private static final int MAX_TOTAL = 1000;
    /** Je Minute kommen höchstens so viele Staus auf Autobahnen dazu. */
    private static final int MAX_NEW = 100;
    /** Langsamer fährt im freien Verkehr niemand auf der Autobahn, solche Stücke gehören zu Straßen daneben. */
    private static final double MOTORWAY_KMH = 72;
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** Verlauf eines Werktags je Stunde: Berufsverkehr am Morgen und am Nachmittag, nachts fast nichts. */
    private static final double[] WORKDAY = {.15, .1, .1, .1, .2, .6, 1.5, 2.6, 2.3, 1.4, 1.2, 1.2, 1.3, 1.5, 2, 2.8, 3.1, 2.7, 1.7, .9, .5, .35, .25, .2};
    /** Am Wochenende reisen die meisten zwischen Vormittag und Abend. */
    private static final double[] WEEKEND = {.15, .1, .1, .1, .1, .1, .15, .2, .4, .7, 1.1, 1.3, 1.2, 1.1, 1.2, 1.3, 1.3, 1.2, .9, .6, .35, .25, .2, .15};
    /** Freitags kommt der Reiseverkehr dazu. */
    private static final double FRIDAY = 1.25;
    /** Mittel über die Woche, damit die Einstellung wirklich der Durchschnitt ist. */
    private static final double MEAN = ((4 + FRIDAY) * Arrays.stream(WORKDAY).sum() + 2 * Arrays.stream(WEEKEND).sum()) / (7 * 24);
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
                rs.getBoolean("motorway"), Sql.instant(rs, "ends_at"))).list();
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
            if (jam.kind == Kind.JAM && near(planned, jam)) {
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

    /** Grobe Prüfung vorweg, damit viele Staus nicht jede Fahrt langsam berechnen lassen. */
    private static boolean near(Route route, Obstacle o) {
        double reach = (o.radius + route.distance()) / METERS_PER_DEGREE;
        double[] start = route.points()[0];
        return Math.abs(start[1] - o.lat) <= reach && Math.abs(start[0] - o.lon) * Math.cos(Math.toRadians(o.lat)) <= reach;
    }

    /** Verlängert die Zeit auf dem Stück, das im Stau liegt. */
    static Route slowed(Route route, Obstacle jam, double loss) {
        double[][] p = route.points();
        long[] times = route.times().clone();
        double lost = 0;
        for (int i = 1; i < p.length; i++) {
            long millis = route.times()[i] - route.times()[i - 1];
            if (!jam.motorway || millis > 0 && distance(at(p[i - 1]), at(p[i])) / millis * 3600 >= MOTORWAY_KMH) {
                lost += millis * inside(p[i - 1], p[i], jam) * loss;
            }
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

    private static LatLon at(double[] point) {
        return new LatLon(point[1], point[0]);
    }

    private static double distance(LatLon a, LatLon b) {
        return Math.hypot((a.lat() - b.lat()) * METERS_PER_DEGREE, (a.lon() - b.lon()) * METERS_PER_DEGREE * Math.cos(Math.toRadians(a.lat())));
    }

    /** Räumt Vergangenes weg und lässt Neues entstehen: auf den Autobahnen im ganzen Land und in den Innenstädten der Spieler. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void minute() {
        boolean changed = db.sql("DELETE FROM traffic_events WHERE ends_at <= now()").update() > 0;
        if (settings.getBoolean("feature.traffic")) {
            changed |= fillMotorways(ZonedDateTime.now(ZONE));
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

    /** So viele Staus gibt es zu dieser Zeit auf den Autobahnen, wenn es im Schnitt der Woche {@code average} sind. */
    static int expected(double average, ZonedDateTime time) {
        DayOfWeek day = time.getDayOfWeek();
        boolean weekend = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
        double[] hours = weekend ? WEEKEND : WORKDAY;
        double part = time.getMinute() / 60.0;
        double now = hours[time.getHour()] * (1 - part) + hours[(time.getHour() + 1) % 24] * part;
        return (int) Math.round(average * now * (day == DayOfWeek.FRIDAY ? FRIDAY : 1) / MEAN);
    }

    /** Füllt die Staus auf den Autobahnen bis zur Zahl auf, die zu dieser Uhrzeit üblich ist. */
    boolean fillMotorways(ZonedDateTime time) {
        long there = db.sql("SELECT count(*) FROM traffic_events WHERE motorway").query(Long.class).single();
        long missing = Math.min(MAX_NEW, expected(settings.getDouble("traffic.motorwayJams"), time) - there);
        if (missing <= 0) {
            return false;
        }
        // Gleichmäßig um den Mittelwert verteilt. Je Feld von etwa vier Kilometern entsteht höchstens einer, und keiner, wo schon einer steht.
        return db.sql("""
                        INSERT INTO traffic_events (kind, lat, lon, radius, street, motorway, ends_at)
                        SELECT 'JAM', ST_Y(p.geom::geometry), ST_X(p.geom::geometry), greatest(100, :length * 500 * (0.3 + 1.4 * random()))::int,
                               coalesce(nullif(p.name, ''), 'Autobahn'), true, now() + make_interval(secs => 60 * :minutes * (0.3 + 1.4 * random()))
                        FROM (SELECT DISTINCT ON (floor(ST_Y(r.geom::geometry) * 30), floor(ST_X(r.geom::geometry) * 20)) r.name, r.geom
                              FROM (SELECT name, geom FROM pois WHERE kind = 'MOTORWAY' ORDER BY random() LIMIT :missing) r) p
                        WHERE NOT EXISTS (SELECT 1 FROM traffic_events t WHERE t.motorway
                              AND abs(t.lat - ST_Y(p.geom::geometry)) < 0.03 AND abs(t.lon - ST_X(p.geom::geometry)) < 0.05)""")
                .param("length", settings.getDouble("traffic.motorwayLength")).param("minutes", settings.getDouble("traffic.motorwayMinutes"))
                .param("missing", missing).update() > 0;
    }

    /** Eine Innenstadt in der Nähe, größere kommen öfter dran. */
    private record City(LatLon center, long population) {
        /** So weit reicht die Innenstadt: 600 Meter in der Kleinstadt, gut 3 Kilometer in der Millionenstadt. */
        double reach() {
            return Math.min(3500, Math.max(600, 3.2 * Math.sqrt(population)));
        }
    }

    boolean arise(LatLon home) {
        List<Obstacle> now = load();
        if (now.size() >= MAX_TOTAL || now.stream().filter(o -> !o.motorway && distance(o.position(), home) < NEARBY).count() >= settings.getLong("traffic.maxNearby")) {
            return false;
        }
        City city = db.sql("""
                        SELECT ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon, population FROM places
                        WHERE population >= :smallest AND kind IN ('city', 'town')
                          AND ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :reach)
                        ORDER BY power(random(), 1.0 / sqrt(population + 1)) DESC LIMIT 1""")
                .param("smallest", settings.getLong("traffic.cityPopulation")).param("lat", home.lat()).param("lon", home.lon()).param("reach", CITY_REACH)
                .query((rs, i) -> new City(new LatLon(rs.getDouble("lat"), rs.getDouble("lon")), rs.getLong("population"))).optional().orElse(null);
        if (city == null) {
            return false;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double angle = random.nextDouble(2 * Math.PI);
        double far = city.reach() * Math.sqrt(random.nextDouble());
        LatLon point = new LatLon(city.center.lat() + far * Math.sin(angle) / METERS_PER_DEGREE,
                city.center.lon() + far * Math.cos(angle) / METERS_PER_DEGREE / Math.cos(Math.toRadians(city.center.lat())));
        SnappedPoint road = routing.snap(point).filter(s -> s.distance() < MAX_SNAP && s.street() != null && !s.street().isBlank()).orElse(null);
        if (road == null) {
            return false;
        }
        boolean closure = random.nextDouble() * 100 < settings.getDouble("traffic.closureShare");
        long longest = Math.max(1, settings.getLong("traffic.maxMinutes"));
        db.sql("INSERT INTO traffic_events (kind, lat, lon, radius, street, ends_at) VALUES (:kind, :lat, :lon, :radius, :street, :end)")
                .param("kind", (closure ? Kind.CLOSURE : Kind.JAM).name()).param("lat", road.lat()).param("lon", road.lon())
                .param("radius", closure ? 15 : random.nextInt(150, 450)).param("street", road.street())
                .param("end", Sql.ts(Sql.now().plusSeconds(random.nextLong(longest * 20, longest * 60 + 1)))).update();
        cachedUntil = 0;
        return true;
    }
}
