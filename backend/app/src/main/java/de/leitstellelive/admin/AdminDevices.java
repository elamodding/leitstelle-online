package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.LoginLog;
import de.leitstellelive.users.SessionUser;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gemerkte Geräte: In diesem Browser gilt der zweite Faktor einige Tage lang weiter. Die normale Anmeldung im Spiel ersetzt das nicht, und ein anderes Konto
 * hat davon nichts. Neues Passwort, anderer Rang, geänderte Rechte oder ein zurückgesetzter zweiter Faktor machen alle Einträge ungültig.
 */
@Service
public class AdminDevices {

    /** @param current der Browser, aus dem gerade gefragt wird */
    record Device(long id, String userAgent, String ip, Instant createdAt, Instant lastUsedAt, Instant expiresAt, boolean current) {
    }

    private static final String COOKIE = "LLDEVICE";
    private static final int MOST = 10;
    /** Merkt sich in der Sitzung, welcher Eintrag sie bestätigt hat. */
    static final String DEVICE = "adminDevice";
    /** Verkürzt das Team die Dauer, gilt das auch für schon gemerkte Geräte. */
    private static final String VALID = " d.expires_at > now() AND d.created_at > now() - make_interval(days => :days) "
            + "AND d.session_version = (SELECT session_version FROM users WHERE id = d.user_id) ";

    private final JdbcClient db;
    private final GameSettings settings;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final LoginLog logins;
    private final boolean secure;
    private final SecureRandom random = new SecureRandom();

    AdminDevices(JdbcClient db, GameSettings settings, AuditService audit, LoginLog logins, ApplicationEventPublisher events, @Value("${server.servlet.session.cookie.secure:false}") boolean secure) {
        this.db = db;
        this.settings = settings;
        this.audit = audit;
        this.events = events;
        this.logins = logins;
        this.secure = secure;
    }

    /** So viele Tage gilt ein gemerktes Gerät, 0 = ausgeschaltet. */
    int days() {
        return (int) settings.getLong("admin.deviceDays");
    }

    @Transactional
    public void remember(SessionUser user, HttpServletRequest request, HttpServletResponse response) {
        int days = days();
        if (days == 0) {
            return;
        }
        token(request).ifPresent(old -> db.sql("DELETE FROM admin_devices WHERE token_hash = :hash").param("hash", hash(old)).update());
        db.sql("DELETE FROM admin_devices d WHERE d.user_id = :user AND (NOT (" + VALID + ") OR d.id IN (SELECT id FROM admin_devices WHERE user_id = :user "
                + "ORDER BY last_used_at DESC, id DESC OFFSET :most))").param("user", user.id()).param("days", days).param("most", MOST - 1).update();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String agent = request.getHeader(HttpHeaders.USER_AGENT);
        db.sql("INSERT INTO admin_devices (user_id, token_hash, session_version, user_agent, ip, expires_at) "
                        + "VALUES (:user, :hash, :version, left(:agent, 300), :ip, now() + make_interval(days => :days))").param("user", user.id())
                .param("hash", hash(token)).param("version", user.version()).param("agent", agent == null ? "" : agent).param("ip", request.getRemoteAddr())
                .param("days", days).update();
        audit.log(user, "Gerät für den Admin-Bereich gemerkt", target(user.id()), Map.of("days", days));
        request.getSession().setAttribute(DEVICE, hash(token));
        cookie(response, token, Duration.ofDays(days));
    }

    /** Die Sitzung ist bestätigt. War es über ein gemerktes Gerät, endet das, sobald jemand das Gerät abmeldet. */
    public boolean verified(HttpSession session) {
        if (session == null || !AdminAccess.isVerified(session.getAttribute(AdminAccess.VERIFIED_AT))) {
            return false;
        }
        if (session.getAttribute(DEVICE) instanceof String device
                && !db.sql("SELECT EXISTS (SELECT 1 FROM admin_devices WHERE token_hash = :hash)").param("hash", device).query(Boolean.class).single()) {
            session.removeAttribute(AdminAccess.VERIFIED_AT);
            session.removeAttribute(DEVICE);
            return false;
        }
        return true;
    }

    /** Ungültige Einträge enthalten noch Adresse und Browser, die braucht niemand mehr. */
    @Scheduled(fixedDelay = 6 * 3_600_000, initialDelay = 150_000)
    void deleteOld() {
        db.sql("DELETE FROM admin_devices d WHERE d.expires_at <= now() OR d.session_version <> (SELECT session_version FROM users WHERE id = d.user_id)").update();
    }

    /** Bestätigt die Sitzung, wenn dieser Browser für dieses Konto gemerkt ist. */
    @Transactional
    public boolean recognise(SessionUser user, HttpServletRequest request) {
        int days = days();
        Optional<String> token = token(request);
        if (days == 0 || token.isEmpty() || user.owner() != null) {
            return false;
        }
        if (db.sql("UPDATE admin_devices d SET last_used_at = now(), ip = :ip WHERE d.token_hash = :hash AND d.user_id = :user AND" + VALID)
                .param("ip", request.getRemoteAddr()).param("hash", hash(token.get())).param("user", user.id()).param("days", days).update() == 0) {
            return false;
        }
        request.getSession().setAttribute(AdminAccess.VERIFIED_AT, System.currentTimeMillis());
        request.getSession().setAttribute(DEVICE, hash(token.get()));
        logins.add(user.id(), LoginLog.Kind.ADMIN, request);
        return true;
    }

    List<Device> of(long user, HttpServletRequest request) {
        String mine = token(request).map(AdminDevices::hash).orElse("");
        return db.sql("SELECT * FROM admin_devices d WHERE d.user_id = :user AND" + VALID + "ORDER BY d.last_used_at DESC, d.id DESC").param("user", user).param("days", days())
                .query((rs, i) -> new Device(rs.getLong("id"), rs.getString("user_agent"), rs.getString("ip"), Sql.instant(rs, "created_at"),
                        Sql.instant(rs, "last_used_at"), Sql.instant(rs, "expires_at"), rs.getString("token_hash").equals(mine))).list();
    }

    /** Gültige gemerkte Geräte je Teammitglied. */
    Map<Long, Integer> counts() {
        Map<Long, Integer> result = new java.util.HashMap<>();
        db.sql("SELECT d.user_id, count(*) AS n FROM admin_devices d WHERE" + VALID + "GROUP BY d.user_id").param("days", days())
                .query(rs -> {
                    result.put(rs.getLong("user_id"), rs.getInt("n"));
                });
        return result;
    }

    /** @param device {@code null} für alle */
    @Transactional
    public void forget(SessionUser admin, long user, Long device) {
        int gone = db.sql("DELETE FROM admin_devices WHERE user_id = :user AND (CAST(:id AS bigint) IS NULL OR id = :id)").param("user", user)
                .param("id", device, java.sql.Types.BIGINT).update();
        if (gone > 0) {
            audit.log(admin, "Gemerkte Geräte abgemeldet", target(user), Map.of("devices", gone));
            // Offene Leitstände trennen sich. Wer noch bestätigt ist, verbindet sich von selbst neu.
            events.publishEvent(new AdminLeft(user));
        }
    }

    private Target target(long user) {
        return new Target("player", user, db.sql("SELECT name FROM users WHERE id = :id").param("id", user).query(String.class).single());
    }

    private void cookie(HttpServletResponse response, String value, Duration age) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, value).httpOnly(true).secure(secure).sameSite("Strict").path("/api/v1/admin")
                .maxAge(age).build().toString());
    }

    private static Optional<String> token(HttpServletRequest request) {
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (COOKIE.equals(cookie.getName()) && cookie.getValue().matches("[A-Za-z0-9_-]{43}")) {
                    return Optional.of(cookie.getValue());
                }
            }
        }
        return Optional.empty();
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
