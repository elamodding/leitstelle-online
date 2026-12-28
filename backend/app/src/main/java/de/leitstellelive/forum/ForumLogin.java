package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.SignIn;
import de.leitstellelive.users.UserService;
import de.leitstellelive.users.Verified;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Anmelden im Forum mit dem Spielkonto. Beide haben eigene Adressen und damit eigene Sitzungen: Das Spiel stellt einen Code aus, der nur einmal, nur kurz und
 * nur in dem Browser gilt, der die Anmeldung begonnen hat. Er geht ausschließlich an die eingetragene Adresse des Forums.
 */
@Service
@ConditionalOnWebApplication
public class ForumLogin {

    private static final String PREFIX = "leitstelle:forum-login:";
    private static final Duration VALID = Duration.ofSeconds(60);

    private final StringRedisTemplate redis;
    private final ForumSite site;
    private final UserService users;
    private final SignIn signIn;
    private final RateLimiter limiter;
    private final SecureRandom random = new SecureRandom();

    ForumLogin(StringRedisTemplate redis, ForumSite site, UserService users, SignIn signIn, RateLimiter limiter) {
        this.redis = redis;
        this.site = site;
        this.users = users;
        this.signIn = signIn;
        this.limiter = limiter;
    }

    /**
     * @param state Zufallswert, den sich die Seite des Forums gemerkt hat
     * @param path  Seite, auf die es danach geht
     * @param verifiedAt Bestätigung durch den zweiten Faktor im Spiel, sie gilt im Forum bis zum selben Zeitpunkt
     * @return Adresse, zu der der Browser zurückkehrt
     */
    String allow(SessionUser user, String state, String path, Object verifiedAt) {
        if (user.owner() != null) {
            throw ApiException.forbidden("Beende zuerst die temporäre Sitzung, dann kannst du dich im Forum anmelden.");
        }
        requireState(state);
        String address = site.address().orElseThrow(() -> ApiException.conflict("Das Forum hat noch keine Adresse."));
        limiter.check("forum-login:" + user.id(), 20, Duration.ofMinutes(10));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        redis.opsForValue().set(PREFIX + code, user.id() + " " + user.version() + " " + state + " " + (Verified.valid(verifiedAt) ? verifiedAt : 0), VALID);
        String back = path != null && path.length() <= 200 && path.matches("/(?!/)[A-Za-z0-9/_.?=&%-]*") ? path : "/";
        return address + "/anmelden?code=" + code + "&state=" + state + "&weiter=" + URLEncoder.encode(back, StandardCharsets.UTF_8);
    }

    void start(String code, String state, HttpServletRequest request, HttpServletResponse response) {
        requireState(state);
        limiter.check("forum-login-ip:" + RateLimiter.network(request.getRemoteAddr()), 30, Duration.ofMinutes(10));
        String[] kept = code == null || !code.matches("[A-Za-z0-9_-]{43}") ? null : split(redis.opsForValue().getAndDelete(PREFIX + code));
        if (kept == null || !kept[2].equals(state)) {
            throw failed();
        }
        UserService.Login login = users.login(Long.parseLong(kept[0]));
        if (login.sessionVersion() != Integer.parseInt(kept[1])) {
            throw failed();
        }
        signIn.loginOnly("/api/v1/forum", login, request, response);
        long verifiedAt = Long.parseLong(kept[3]);
        if (verifiedAt > 0) {
            request.getSession().setAttribute(Verified.KEY, verifiedAt);
        }
    }

    private static String[] split(String value) {
        return value == null ? null : value.split(" ", 4);
    }

    private static ApiException failed() {
        return ApiException.badRequest("Die Anmeldung ist abgelaufen. Bitte versuche es noch einmal.");
    }

    private static void requireState(String state) {
        if (state == null || !state.matches("[A-Za-z0-9_-]{20,64}")) {
            throw failed();
        }
    }
}
