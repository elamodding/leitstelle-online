package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;

/** Letzter Schritt jeder Anmeldung, egal womit sich jemand ausgewiesen hat. */
@Component
@ConditionalOnWebApplication
public class SignIn {

    /** Sitzungswert: Nur Adressen darunter sind erreichbar. */
    static final String AREA = "onlyArea";

    private final SecurityContextRepository contexts;
    private final IpBlocks blocks;
    private final LoginLog logins;

    SignIn(SecurityContextRepository contexts, IpBlocks blocks, LoginLog logins) {
        this.contexts = contexts;
        this.blocks = blocks;
        this.logins = logins;
    }

    /** Wie {@link #login}, die Sitzung gilt aber nur für diesen Teil der Schnittstelle, etwa das Forum unter eigener Adresse. */
    public void loginOnly(String area, UserService.Login login, HttpServletRequest request, HttpServletResponse response) {
        login(login, request, response);
        request.getSession().setAttribute(AREA, area);
    }

    /** Lehnt gesperrte Konten und Anschlüsse ab. */
    public void login(UserService.Login login, HttpServletRequest request, HttpServletResponse response) {
        Instant bannedUntil = login.bannedUntil();
        if (bannedUntil != null && bannedUntil.isAfter(Instant.now())) {
            String reason = login.banReason();
            throw new ApiException(HttpStatus.FORBIDDEN, "Dein Konto ist "
                    + (bannedUntil.isBefore(UserService.FOREVER) ? "gesperrt bis "
                    + DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Berlin"))
                    .format(bannedUntil) + " Uhr." : "dauerhaft gesperrt.")
                    + (reason == null ? "" : " Grund: " + reason));
        }
        if (!login.role().isStaff() && blocks.isBlocked(request.getRemoteAddr())) {
            throw new ApiException(HttpStatus.FORBIDDEN, IpBlocks.MESSAGE);
        }
        logins.add(login.id(), LoginLog.Kind.LOGIN, request);
        start(new SessionUser(login.id(), login.role(), login.sessionVersion()), request, response);
    }

    /**
     * Zurück ins eigene Konto, wenn eine temporäre Sitzung von selbst geendet hat. Der Browser behält seine Anmeldung, sonst landeten Anfragen, die er
     * gleichzeitig geschickt hat, auf der Anmeldeseite.
     */
    void resume(SessionUser user, HttpServletRequest request, HttpServletResponse response) {
        store(user, request, response);
    }

    public void start(SessionUser user, HttpServletRequest request, HttpServletResponse response) {
        // Immer eine neue Sitzung: gegen Session-Fixation, und die Bestätigung des zweiten Faktors gilt nicht weiter.
        HttpSession previous = request.getSession(false);
        if (previous != null) {
            previous.invalidate();
        }
        request.getSession(true);
        store(user, request, response);
    }

    private void store(SessionUser user, HttpServletRequest request, HttpServletResponse response) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, List.of()));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
    }
}
