package de.leitstellelive.system;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.discord.DiscordLogin;
import de.leitstellelive.newsletter.NewsletterController;
import de.leitstellelive.users.SessionUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Sperrt im Wartungsmodus alle Spieler-Anfragen. Teammitglieder bleiben im Spiel. */
@Component
public class MaintenanceFilter extends OncePerRequestFilter {

    private final GameSettings settings;

    MaintenanceFilter(GameSettings settings) {
        this.settings = settings;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (isPlayerRequest(request) && settings.getBoolean("system.maintenance")) {
            // Diesen Weg geht der Browser als Seite. Das Spiel zeigt dann selbst, dass gewartet wird.
            if (request.getServletPath().equals(DiscordLogin.CALLBACK)) {
                DiscordLogin.toGame(response);
                return;
            }
            response.setStatus(503);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(
                    "{\"message\":\"Leitstelle-Live wird gerade gewartet. Bitte versuche es später erneut.\",\"maintenance\":true}");
            return;
        }
        chain.doFilter(request, response);
    }

    /** Anmeldung und Konfiguration bleiben erreichbar, damit sich das Team anmelden kann, Forum und Wiki laufen weiter, und wer den Newsletter abbestellt, soll nie warten. */
    private static boolean isPlayerRequest(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path.startsWith("/api/v1/auth/register")) {
            return true;
        }
        if (!path.startsWith("/api/v1/") || path.equals("/api/v1/config") || path.startsWith("/api/v1/site/") || path.startsWith("/api/v1/forum") || path.startsWith("/api/v1/wiki") || path.startsWith("/api/v1/news/web") || path.startsWith("/api/v1/donation") || path.equals(NewsletterController.UNSUBSCRIBE) || path.startsWith("/api/v1/auth/")) {
            return false;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof SessionUser user && !user.role().isStaff();
    }
}
