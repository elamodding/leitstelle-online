package de.leitstellelive.users;

import de.leitstellelive.core.Sql;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Protokoll der Anmeldungen, Grundlage für IP-Suche und Hinweise auf Mehrfachkonten. */
@Component
public class LoginLog {

    public enum Kind { REGISTER, LOGIN, FAILED, ADMIN, RESET }

    public record Entry(Kind kind, String ip, String userAgent, Instant createdAt) {
    }

    private static final int KEEP_DAYS = 90;

    private final JdbcClient db;

    LoginLog(JdbcClient db) {
        this.db = db;
    }

    /** @param userId fehlt bei Fehlversuchen mit unbekanntem Namen */
    public void add(Long userId, Kind kind, HttpServletRequest request) {
        String agent = request.getHeader("User-Agent");
        db.sql("INSERT INTO login_log (user_id, kind, ip, user_agent) VALUES (:user, :kind, :ip, left(:agent, 300))")
                .param("user", userId, Types.BIGINT).param("kind", kind.name()).param("ip", request.getRemoteAddr())
                .param("agent", agent == null ? "" : agent).update();
    }

    public List<Entry> latest(long userId) {
        return db.sql("SELECT kind, ip, user_agent, created_at FROM login_log WHERE user_id = :user "
                        + "ORDER BY id DESC LIMIT 30").param("user", userId)
                .query((rs, i) -> new Entry(Kind.valueOf(rs.getString(1)), rs.getString(2), rs.getString(3),
                        Sql.instant(rs, "created_at"))).list();
    }

    @Scheduled(fixedDelay = 6 * 3_600_000, initialDelay = 120_000)
    void deleteOld() {
        db.sql("DELETE FROM login_log WHERE created_at < :limit")
                .param("limit", Sql.ts(Instant.now().minus(Duration.ofDays(KEEP_DAYS)))).update();
    }
}
