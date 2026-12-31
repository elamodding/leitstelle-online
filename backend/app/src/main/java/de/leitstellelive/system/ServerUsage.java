package de.leitstellelive.system;

import com.sun.management.OperatingSystemMXBean;
import de.leitstellelive.core.Sql;
import java.io.File;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Misst Prozessor, Speicher, Festplatte und Datenbank und bewahrt den Verlauf auf. */
@Component
@ConditionalOnWebApplication
public class ServerUsage {

    /**
     * @param cpu    Auslastung in Prozent, {@code null} wenn das System sie nicht nennt
     * @param memory belegter Arbeitsspeicher ohne den Zwischenspeicher für Dateien, den das System jederzeit hergibt
     * @param heap   Speicher des Spiels selbst
     */
    public record Sample(Instant at, Double cpu, long memory, long memoryTotal, long heap, long heapMax, long disk, long diskTotal,
                         long database) {
    }

    public record Table(String name, long size) {
    }

    public record Usage(Sample now, List<Sample> samples, List<Table> tables) {
    }

    private static final int KEEP_DAYS = 800;
    private static final int POINTS = 300;
    private static final int TABLES = 8;
    private static final Path MEMORY = Path.of("/proc/meminfo");
    private static final File DISK = new File("/var/lib");

    private final JdbcClient db;

    ServerUsage(JdbcClient db) {
        this.db = db;
    }

    /** Alle fünf Minuten, das Zeitfenster als Schlüssel verhindert doppelte Werte nach einem Neustart. */
    @Scheduled(cron = "30 */5 * * * *")
    void sample() {
        Sample s = measure();
        db.sql("INSERT INTO server_samples VALUES (:at, :cpu, :memory, :memoryTotal, :heap, :heapMax, :disk, :diskTotal, :database) "
                        + "ON CONFLICT DO NOTHING").param("at", Sql.ts(Instant.ofEpochSecond(s.at.getEpochSecond() / 300 * 300)))
                .param("cpu", s.cpu, java.sql.Types.REAL).param("memory", s.memory).param("memoryTotal", s.memoryTotal)
                .param("heap", s.heap).param("heapMax", s.heapMax).param("disk", s.disk).param("diskTotal", s.diskTotal)
                .param("database", s.database).update();
        db.sql("DELETE FROM server_samples WHERE at < :limit").param("limit", Sql.ts(s.at.minus(Duration.ofDays(KEEP_DAYS)))).update();
    }

    private Sample measure() {
        var os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        double cpu = os.getCpuLoad();
        long total = os.getTotalMemorySize();
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        return new Sample(Sql.now(), cpu < 0 ? null : cpu * 100, memoryUsed(), total, heap.getUsed(), heap.getMax(),
                DISK.getTotalSpace() - DISK.getUsableSpace(), DISK.getTotalSpace(),
                db.sql("SELECT pg_database_size(current_database())").query(Long.class).single());
    }

    /** Wirklich belegter Arbeitsspeicher des ganzen Servers. */
    public static long memoryUsed() {
        var os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        return os.getTotalMemorySize() - available(os.getFreeMemorySize());
    }

    /** Java zählt den Zwischenspeicher für Dateien als belegt, der Kern kennt den wirklich verfügbaren Speicher. */
    private static long available(long fallback) {
        try {
            Map<String, Long> values = new HashMap<>();
            for (String line : Files.readAllLines(MEMORY)) {
                String[] parts = line.split("\\s+");
                if (parts.length == 3) {
                    values.put(parts[0], Long.parseLong(parts[1]) * 1024);
                }
            }
            return values.getOrDefault("MemAvailable:", fallback);
        } catch (IOException | NumberFormatException e) {
            return fallback;
        }
    }

    /** @param days Zeitraum bis jetzt, längere Zeiträume fassen mehrere Messungen zu einem Mittelwert zusammen */
    public Usage usage(int days) {
        long seconds = Math.max(300, Duration.ofDays(days).toSeconds() / POINTS);
        List<Sample> samples = db.sql("""
                        SELECT to_timestamp(floor(extract(epoch FROM at) / :step) * :step) AS slot, avg(cpu_percent) AS cpu,
                            avg(memory_used)::bigint AS memory, max(memory_total) AS memory_total, avg(heap_used)::bigint AS heap,
                            max(heap_max) AS heap_max, avg(disk_used)::bigint AS disk, max(disk_total) AS disk_total,
                            avg(database)::bigint AS database
                        FROM server_samples WHERE at >= :since GROUP BY slot ORDER BY slot""")
                .param("step", seconds).param("since", Sql.ts(Sql.now().minus(Duration.ofDays(days))))
                .query((rs, i) -> new Sample(Sql.instant(rs, "slot"), rs.getObject("cpu") == null ? null : rs.getDouble("cpu"),
                        rs.getLong("memory"), rs.getLong("memory_total"), rs.getLong("heap"), rs.getLong("heap_max"), rs.getLong("disk"),
                        rs.getLong("disk_total"), rs.getLong("database"))).list();
        List<Table> tables = db.sql("SELECT relname, pg_total_relation_size(relid) AS size FROM pg_statio_user_tables "
                        + "ORDER BY size DESC LIMIT :limit").param("limit", TABLES)
                .query((rs, i) -> new Table(rs.getString(1), rs.getLong(2))).list();
        return new Usage(measure(), samples, tables);
    }

    /** Räumt den Speicher des Spiels auf und gibt Ungenutztes an das System zurück. */
    public Sample clean() {
        System.gc();
        return measure();
    }
}
