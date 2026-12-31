package de.leitstellelive.admin;

import de.leitstellelive.graphics.GalleryService;
import de.leitstellelive.missions.OwnMissions;
import de.leitstellelive.sounds.SoundGallery;
import com.sun.management.OperatingSystemMXBean;
import com.zaxxer.hikari.HikariDataSource;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.system.ServerUsage;
import de.leitstellelive.users.SessionUser;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Kennzahlen, Verlauf und Systemzustand für das Dashboard. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/dashboard")
@Requires(Permission.DASHBOARD)
class DashboardController {

    /** @param alarmsPerMinute Durchschnitt der letzten fünf Minuten */
    record Tiles(int online, long players, long registeredToday, long registeredWeek, long openMissions,
                 double alarmsPerMinute, long alliances, long openReports, long openTickets,
                 long creditsTotal) {
    }

    record Sample(Instant at, int online, int openMissions, long creditsTotal) {
    }

    record Hour(Instant at, long missions) {
    }

    /** @param routingMs Antwortzeit des Routing-Dienstes, {@code null} wenn er nicht antwortet */
    record SystemState(String version, Instant startedAt, double cpu, long memoryUsed, long memoryTotal,
                       long heapUsed, long heapMax, int dbActive, int dbMax, int webSockets, long jobsOverdue,
                       Long routingMs, long requests, long errors) {
    }

    /** @param heat Orte der offenen Einsätze als [lat, lon] */
    record Dashboard(Tiles tiles, List<Sample> samples, List<Hour> missionsPerHour, List<double[]> heat,
                     SystemState system) {
    }

    private static final int KEEP_DAYS = 800;

    /** Einsätze {@code m} von Social-Media-Konten zählen nirgends mit. */
    private static final String COUNTED = "NOT EXISTS (SELECT 1 FROM users s WHERE s.id = m.user_id AND s.social)";

    private final JdbcClient db;
    private final ModerationService moderation;
    private final GalleryService gallery;
    private final OwnMissions ownMissions;
    private final SoundGallery sounds;
    private final Presence presence;
    private final JobService jobs;
    private final RoutingClient routing;
    private final RequestStats requests;
    private final HikariDataSource pool;
    private final String version;

    DashboardController(JdbcClient db, Presence presence, JobService jobs, RoutingClient routing,
                        RequestStats requests, HikariDataSource pool, @Value("${app.version}") String version,
                        ModerationService moderation, GalleryService gallery, OwnMissions ownMissions, SoundGallery sounds) {
        this.ownMissions = ownMissions;
        this.sounds = sounds;
        this.moderation = moderation;
        this.gallery = gallery;
        this.db = db;
        this.presence = presence;
        this.jobs = jobs;
        this.routing = routing;
        this.requests = requests;
        this.pool = pool;
        this.version = version;
    }

    @GetMapping
    Dashboard dashboard(@AuthenticationPrincipal SessionUser admin) {
        Tiles tiles = db.sql("""
                        SELECT (SELECT count(*) FROM users WHERE NOT social) AS players,
                               (SELECT count(*) FROM users WHERE NOT social AND created_at >=
                                    date_trunc('day', now() AT TIME ZONE 'Europe/Berlin') AT TIME ZONE 'Europe/Berlin') AS today,
                               (SELECT count(*) FROM users WHERE NOT social AND created_at >= now() - interval '7 days') AS week,
                               (SELECT count(*) FROM missions m WHERE state = 'OPEN'
                                    AND NOT EXISTS (SELECT 1 FROM users s WHERE s.id = m.user_id AND s.social)) AS missions,
                               (SELECT count(*) FROM mission_vehicles
                                WHERE alarmed_at >= now() - interval '5 minutes' AND NOT EXISTS (SELECT 1 FROM vehicles f
                                    JOIN users s ON s.id = f.user_id WHERE f.id = vehicle_id AND s.social)) / 5.0 AS alarms,
                               (SELECT count(*) FROM alliances) AS alliances,
                               (SELECT count(*) FROM tickets WHERE state <> 'DONE') AS tickets,
                               (SELECT coalesce(sum(credits), 0) FROM users WHERE NOT social) AS credits""")
                .query((rs, i) -> new Tiles(presence.onlineCount(), rs.getLong("players"), rs.getLong("today"),
                        rs.getLong("week"), rs.getLong("missions"), rs.getDouble("alarms"), rs.getLong("alliances"),
                        moderation.countOpen(admin.role()) + gallery.countOpen(ModerationService.below(admin.role()))
                                + ownMissions.countOpen(ModerationService.below(admin.role())) + sounds.countOpen(ModerationService.below(admin.role())), rs.getLong("tickets"), rs.getLong("credits"))).single();
        List<Sample> samples = db.sql("SELECT * FROM stats_samples WHERE at >= now() - interval '7 days' ORDER BY at")
                .query((rs, i) -> new Sample(Sql.instant(rs, "at"), rs.getInt("online"), rs.getInt("open_missions"),
                        rs.getLong("credits_total"))).list();
        List<Hour> hours = db.sql("""
                        SELECT h.at, count(m.id) AS n
                        FROM generate_series(date_trunc('hour', now()) - interval '167 hours', date_trunc('hour', now()),
                                 interval '1 hour') AS h(at)
                            LEFT JOIN missions m ON m.created_at >= h.at AND m.created_at < h.at + interval '1 hour'
                                AND NOT EXISTS (SELECT 1 FROM users s WHERE s.id = m.user_id AND s.social)
                        GROUP BY h.at ORDER BY h.at""")
                .query((rs, i) -> new Hour(Sql.instant(rs, "at"), rs.getLong("n"))).list();
        List<double[]> heat = db.sql("SELECT ST_Y(geom::geometry), ST_X(geom::geometry) FROM missions m "
                + "WHERE state = 'OPEN' AND " + COUNTED).query((rs, i) -> new double[] {rs.getDouble(1), rs.getDouble(2)}).list();
        return new Dashboard(tiles, samples, hours, heat, system());
    }

    private SystemState system() {
        var os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        var heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long start = System.nanoTime();
        Long routingMs = routing.health().isPresent() ? (System.nanoTime() - start) / 1_000_000 : null;
        RequestStats.Numbers numbers = requests.last15Minutes();
        return new SystemState(version, Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime()),
                Math.max(0, os.getCpuLoad()), ServerUsage.memoryUsed(),
                os.getTotalMemorySize(), heap.getUsed(), heap.getMax(), pool.getHikariPoolMXBean() == null ? 0
                : pool.getHikariPoolMXBean().getActiveConnections(), pool.getMaximumPoolSize(),
                presence.connectionCount(), jobs.overdue(Instant.now().minusSeconds(5)), routingMs,
                numbers.requests(), numbers.errors());
    }

    /** Alle fünf Minuten, das Zeitfenster als Schlüssel verhindert doppelte Werte nach einem Neustart. */
    @Scheduled(cron = "0 */5 * * * *")
    void sample() {
        long slot = Instant.now().getEpochSecond() / 300 * 300;
        long[] load = requests.drain();
        db.sql("INSERT INTO stats_samples (at, online, open_missions, credits_total, requests, errors, millis) SELECT :at, :online, (SELECT count(*) FROM missions m WHERE state = 'OPEN' AND " + COUNTED + "), "
                        + "(SELECT coalesce(sum(credits), 0) FROM users WHERE NOT social), :requests, :errors, :millis ON CONFLICT DO NOTHING")
                .param("requests", load[0]).param("errors", load[1]).param("millis", load[2])
                .param("at", Sql.ts(Instant.ofEpochSecond(slot))).param("online", presence.onlineCount()).update();
        db.sql("DELETE FROM stats_samples WHERE at < :limit")
                .param("limit", Sql.ts(Instant.now().minus(Duration.ofDays(KEEP_DAYS)))).update();
    }
}
