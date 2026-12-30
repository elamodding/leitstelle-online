package de.leitstellelive.deck;

import de.leitstellelive.users.SessionUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Anmeldung des Stream Decks. Unter {@code /api/v1/deck/} zählt nur der Schlüssel im Kopf der Anfrage, eine Sitzung im Browser gilt dort nicht.
 * Deshalb braucht dieser Bereich auch keinen Schutz vor untergeschobenen Formularen: Den Kopf kann keine fremde Seite setzen.
 */
public class DeckFilter extends OncePerRequestFilter {

    static final String BEARER = "Bearer ";
    /** Länge eines echten Schlüssels, alles andere braucht keine Abfrage. */
    private static final int KEY_LENGTH = 43;

    private final DeckDevices devices;

    public DeckFilter(DeckDevices devices) {
        this.devices = devices;
    }

    /** Derselbe Bereich hier und in der Ausnahme vom CSRF-Schutz. */
    public static boolean covers(HttpServletRequest request) {
        return request.getServletPath().startsWith("/api/v1/deck/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        if (covers(request)) {
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            String header = request.getHeader("Authorization");
            if (header != null && header.startsWith(BEARER) && header.length() == BEARER.length() + KEY_LENGTH) {
                devices.owner(header.substring(BEARER.length())).ifPresent((SessionUser user) ->
                        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of())));
            }
            SecurityContextHolder.setContext(context);
        }
        chain.doFilter(request, response);
    }
}
