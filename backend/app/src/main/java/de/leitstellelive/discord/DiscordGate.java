package de.leitstellelive.discord;

import de.leitstellelive.core.ShortCache;
import de.leitstellelive.newsletter.NewsletterController;
import de.leitstellelive.users.SessionUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Ohne verknüpftes Discord-Konto geht es nicht ins Spiel. Das gilt nur, solange sich Konten auch verknüpfen lassen:
 * Ist kein Bot eingerichtet oder Discord gestört, bleibt das Spiel für alle offen. Laufende Einsätze sind nicht betroffen.
 */
@Component
@ConditionalOnWebApplication
public class DiscordGate extends OncePerRequestFilter {

    private final DiscordBot bot;
    private final JdbcClient db;
    private final ShortCache<Boolean> wanted;

    DiscordGate(DiscordBot bot, DiscordSettings settings, JdbcClient db) {
        this.bot = bot;
        this.db = db;
        wanted = new ShortCache<>(() -> {
            DiscordSettings.Link link = settings.options().link();
            return link.on() && link.required() && !settings.invite().isBlank();
        });
    }

    /** Muss man zurzeit verknüpft sein? */
    public boolean active() {
        return bot.online() && wanted.get();
    }

    /** Nach geänderten Einstellungen gilt sofort der neue Stand. */
    public void refresh() {
        wanted.forget();
    }

    /** Diese Konten kommen gerade nicht ins Spiel. */
    public Set<Long> blocked(Collection<Long> users) {
        if (users.isEmpty() || !active()) {
            return Set.of();
        }
        Set<Long> result = new HashSet<>(users);
        // Eine temporäre Sitzung gehört zu einem Konto, das schon im Spiel ist.
        db.sql("SELECT id FROM users WHERE id IN (:ids) AND session_owner_id IS NOT NULL").param("ids", users).query(Long.class).list()
                .forEach(result::remove);
        db.sql("SELECT user_id FROM discord_links WHERE user_id IN (:ids)").param("ids", users).query(Long.class).list()
                .forEach(result::remove);
        return result;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SessionUser user && belongsToGame(request.getServletPath(), user)
                && !blocked(Set.of(user.id())).isEmpty()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"message\":\"Verknüpfe zuerst dein Discord-Konto.\",\"discordRequired\":true}");
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * Anmeldung, das Verknüpfen selbst und der Admin-Bereich mit seinem Live-Kanal bleiben erreichbar.
     *
     * @param path entschlüsselter Pfad, nach dem auch die Controller zugeordnet werden. Der rohe ließe sich umschreiben
     */
    private static boolean belongsToGame(String path, SessionUser user) {
        if (path.equals("/ws")) {
            return !user.role().isStaff();
        }
        // Der Admin-Bereich zeigt damit eingereichte Grafiken, Töne und das Video-Fenster und sucht Orte.
        if (user.role().isStaff() && (path.startsWith("/api/v1/graphics/images/") || path.startsWith("/api/v1/sounds/files/") || path.startsWith("/api/v1/videos/") || path.equals("/api/v1/places"))) {
            return false;
        }
        return path.startsWith("/api/v1/") && !path.equals("/api/v1/config") && !path.startsWith("/api/v1/site/") && !path.equals("/api/v1/me")
                && !path.equals(NewsletterController.UNSUBSCRIBE)
                && !path.equals("/api/v1/forum") && !path.startsWith("/api/v1/forum/") && !path.startsWith("/api/v1/wiki") && !path.startsWith("/api/v1/news/web") && !path.startsWith("/api/v1/donation") && !path.equals("/api/v1/discord") && !path.startsWith("/api/v1/discord/")
                && !path.startsWith("/api/v1/auth/") && !path.startsWith("/api/v1/icons/")
                && !path.startsWith("/api/v1/admin/");
    }
}
