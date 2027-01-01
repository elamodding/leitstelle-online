package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Begrenzt Aktionen und Abfragen pro Spieler (Schutz vor Bots und Fehlern im Client). */
@Configuration
class WebConfig implements WebMvcConfigurer {

    /** Das ist in einer temporären Sitzung mit der Kopie eines anderen Kontos erlaubt: spielen, aber nichts, was andere sehen oder was bleibt. */
    private static final Pattern PLAYABLE = Pattern.compile("/api/v1/((auth|social/session|buildings|vehicles|missions|radio|crew-calls|persons"
            + "|equipment|aao|courses)(/.*)?|me/(speed|tempo|settings))");

    /**
     * Bilder und Töne zählen getrennt: Mit einem großen Grafikpack lädt die Karte weit über hundert auf einmal. Der Browser behält sie danach.
     */
    private static final Pattern IMAGE = Pattern.compile("/api/v1/(icons/.*|[a-z-]+/(images|files)/[0-9a-f-]+|[a-z]+-images/[0-9a-f-]+"
            + "|admin/discord/art/emojis/[\\w.]+)");

    /** Die Karte holt sich laufend genaue Strecken nach, in ihrem eigenen Takt von höchstens 50 in zehn Sekunden je Fenster. */
    private static final Pattern ROUTES = Pattern.compile("/api/v1/(admin/(live|players/\\d+)/)?routes");

    private final RateLimiter limiter;

    WebConfig(RateLimiter limiter) {
        this.limiter = limiter;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.getPrincipal() instanceof SessionUser user) {
                    boolean read = request.getMethod().equals("GET");
                    if (!read && user.owner() != null && !PLAYABLE.matcher(request.getServletPath()).matches()) {
                        throw ApiException.conflict("In der temporären Sitzung geht das nicht. Beende sie zuerst.");
                    }
                    if (read && IMAGE.matcher(request.getServletPath()).matches()) {
                        limiter.check("image:" + user.id(), 2000, Duration.ofSeconds(10));
                    } else if (read && ROUTES.matcher(request.getServletPath()).matches()) {
                        limiter.check("routes:" + user.id(), 120, Duration.ofSeconds(10));
                    } else if (request.getServletPath().startsWith("/api/v1/deck/") || request.getServletPath().startsWith("/api/v1/me/deck/view/")) {
                        // Das Stream Deck fragt laufend ab und der Browser meldet ihm jede Änderung, das soll das Spiel im Browser nicht ausbremsen.
                        limiter.check("deck:" + user.id(), 150, Duration.ofSeconds(10));
                    } else {
                        limiter.check((read ? "read:" : "write:") + user.id(), read ? 100 : 40, Duration.ofSeconds(10));
                    }
                }
                return true;
            }
        }).addPathPatterns("/api/v1/**");
    }
}
