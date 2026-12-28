package de.leitstellelive.users;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Beendet Sitzungen, wenn das Konto gesperrt ist oder Passwort bzw. Rolle seit der Anmeldung geändert wurden. */
class SessionCheckFilter extends OncePerRequestFilter {

    private final UserService users;
    private final ObjectProvider<SignIn> signIn;

    SessionCheckFilter(UserService users, ObjectProvider<SignIn> signIn) {
        this.users = users;
        this.signIn = signIn;
    }

    private static boolean within(String area, String path) {
        return path.equals(area) || path.startsWith(area + "/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SessionUser user && !users.isSessionValid(user)) {
            // Nach einer temporären Sitzung geht es im eigenen Konto weiter, solange dessen Anmeldung noch gilt.
            Role role = user.owner() == null ? null : users.role(user.owner(), user.version());
            if (role != null) {
                signIn.getObject().resume(new SessionUser(user.owner(), role, user.version()), request, response);
                if (!"GET".equals(request.getMethod()) && !request.getRequestURI().startsWith("/api/v1/auth/")) {
                    // Gemeint war die Kopie, nicht das eigene Konto.
                    SecurityConfig.message(response, 409, "Die temporäre Sitzung ist beendet. Du bist wieder in deinem eigenen Account.");
                    return;
                }
            } else {
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                SecurityContextHolder.clearContext();
            }
        }
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(SignIn.AREA) instanceof String area && !within(area, request.getRequestURI())) {
            SecurityContextHolder.clearContext();
        }
        chain.doFilter(request, response);
    }
}
