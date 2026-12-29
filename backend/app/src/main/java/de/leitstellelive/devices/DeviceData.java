package de.leitstellelive.devices;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Technische Daten der Geräte, auf denen gespielt wird. Gespeichert wird nur, was der Spieler erlaubt hat. */
@Service
public class DeviceData {

    /** So lange bleibt ein Gerät gespeichert, auf dem niemand mehr spielt. Steht auch in der Datenschutzerklärung. */
    public static final int KEEP_DAYS = 180;
    /** Wer das Fenster ohne Antwort schließt, wird erst dann wieder gefragt. */
    private static final int ASK_AGAIN_DAYS = 14;
    private static final int MAX_DEVICES = 10;

    enum Kind { COMPUTER, TABLET, PHONE }

    /**
     * Was der Browser über ein Gerät verrät.
     *
     * @param gpu      Name der Grafikkarte, {@code null} wenn der Browser ihn verschweigt
     * @param memoryGb gerundeter Arbeitsspeicher, {@code null} wenn der Browser ihn verschweigt
     * @param fps      gemessene Bilder je Sekunde, {@code null} ohne Messung
     */
    record Device(Kind kind, String system, String browser, String gpu, Integer cores, Double memoryGb, int width, int height, double ratio, String quality, Integer fps) {
    }

    record Stored(UUID id, Device device, Instant seenAt) {
    }

    /**
     * @param available das Team fragt zurzeit danach
     * @param allowed   Antwort des Spielers, {@code null} ohne
     */
    record State(boolean available, Boolean allowed, List<Stored> devices) {
    }

    private final JdbcClient db;
    private final GameSettings settings;

    DeviceData(JdbcClient db, GameSettings settings) {
        this.db = db;
        this.settings = settings;
    }

    /** Zustimmen kann nur, wer nachlesen kann, worum es geht. Vorher fragt das Spiel nicht und nimmt nichts an. */
    private boolean available() {
        return wanted() && settings.getBoolean("legal.privacyOpen");
    }

    private boolean wanted() {
        return settings.getBoolean("feature.deviceData");
    }

    /** Ob die Datenschutzerklärung davon sprechen muss, auch schon in der Vorschau. Gespeichertes bleibt auch nach dem Abschalten noch eine Weile. */
    public boolean inUse() {
        return wanted() || db.sql("SELECT EXISTS (SELECT 1 FROM device_reports)").query(Boolean.class).single();
    }

    State of(long userId) {
        Boolean allowed = db.sql("SELECT allowed FROM device_consents WHERE user_id = :user AND allowed IS NOT NULL").param("user", userId).query(Boolean.class).optional().orElse(null);
        return new State(available(), allowed, db.sql("SELECT * FROM device_reports WHERE user_id = :user ORDER BY seen_at DESC").param("user", userId).query(DeviceData::stored).list());
    }

    private static Stored stored(ResultSet rs, int row) throws SQLException {
        return new Stored(rs.getObject("device", UUID.class), new Device(Kind.valueOf(rs.getString("kind")), rs.getString("system"), rs.getString("browser"), rs.getString("gpu"),
                rs.getObject("cores", Integer.class), rs.getObject("memory_gb", Double.class), rs.getInt("width"), rs.getInt("height"), rs.getDouble("ratio"), rs.getString("quality"),
                rs.getObject("fps", Integer.class)), rs.getObject("seen_at", OffsetDateTime.class).toInstant());
    }

    /** Merkt sich, dass jetzt gefragt wird. @return ob das Spiel fragen soll. Wer geantwortet hat, wird nie wieder gefragt */
    boolean ask(long userId) {
        return available() && db.sql("INSERT INTO device_consents (user_id) VALUES (:user) ON CONFLICT (user_id) DO UPDATE SET asked_at = now() "
                        + "WHERE device_consents.allowed IS NULL AND device_consents.asked_at < now() - make_interval(days => " + ASK_AGAIN_DAYS + ")")
                .param("user", userId).update() > 0;
    }

    /** Erlauben geht nur, solange das Team danach fragt, Ablehnen und Zurücknehmen immer. */
    @Transactional
    public void answer(long userId, boolean allowed) {
        if (allowed && !available()) {
            throw ApiException.conflict("Technische Daten werden gerade nicht erhoben.");
        }
        db.sql("INSERT INTO device_consents (user_id, allowed, answered_at) VALUES (:user, :allowed, now()) "
                + "ON CONFLICT (user_id) DO UPDATE SET allowed = excluded.allowed, answered_at = now()").param("user", userId).param("allowed", allowed).update();
        if (!allowed) {
            db.sql("DELETE FROM device_reports WHERE user_id = :user").param("user", userId).update();
        }
    }

    /** Ohne neue Messung bleibt die letzte stehen. */
    @Transactional
    public void report(long userId, UUID id, Device device) {
        // Die Sperre hält eine gleichzeitige Rücknahme auf, sonst bliebe danach doch noch eine Zeile stehen.
        boolean allowed = available() && db.sql("SELECT allowed FROM device_consents WHERE user_id = :user AND allowed FOR UPDATE").param("user", userId).query(Boolean.class).optional().isPresent();
        if (!allowed) {
            throw ApiException.conflict("Dafür fehlt deine Zustimmung.");
        }
        db.sql("""
                        INSERT INTO device_reports (user_id, device, kind, system, browser, gpu, cores, memory_gb, width, height, ratio, quality, fps)
                        VALUES (:user, :id, :kind, :system, :browser, :gpu, :cores, :memory, :width, :height, :ratio, :quality, :fps)
                        ON CONFLICT (user_id, device) DO UPDATE SET kind = excluded.kind, system = excluded.system, browser = excluded.browser, gpu = excluded.gpu, cores = excluded.cores,
                            memory_gb = excluded.memory_gb, width = excluded.width, height = excluded.height, ratio = excluded.ratio, quality = excluded.quality,
                            fps = coalesce(excluded.fps, device_reports.fps), seen_at = now()""")
                .param("user", userId).param("id", id).param("kind", device.kind.name()).param("system", device.system).param("browser", device.browser).param("gpu", device.gpu)
                .param("cores", device.cores).param("memory", device.memoryGb).param("width", device.width).param("height", device.height).param("ratio", device.ratio)
                .param("quality", device.quality).param("fps", device.fps).update();
        db.sql("DELETE FROM device_reports WHERE user_id = :user AND device NOT IN (SELECT device FROM device_reports WHERE user_id = :user ORDER BY seen_at DESC LIMIT " + MAX_DEVICES + ")")
                .param("user", userId).update();
    }

    @Scheduled(cron = "0 45 4 * * *")
    void clean() {
        db.sql("DELETE FROM device_reports WHERE seen_at < now() - make_interval(days => " + KEEP_DAYS + ")").update();
    }
}
