package de.leitstellelive.admin;

import de.leitstellelive.ranks.RankService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.LoginLog;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Zugang zum Admin-Bereich. Zusätzlich zur normalen Anmeldung ist ein Einmalcode nötig, er gilt zwölf Stunden für
 * diese Sitzung. Beim ersten Mal wird die Authenticator-App eingerichtet. Auf Wunsch
 * merkt sich der Server das Gerät, siehe {@link AdminDevices}.
 */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/session")
class AdminSessionController {

    /**
     * @param enrolled   eine Authenticator-App ist eingerichtet
     * @param staffRanks Teamränge mit ihren Namen
     * @param ranks      Ränge der Spieler für Zielgruppen und Anzeigen
     * @param deviceDays so viele Tage lässt sich ein Gerät merken, 0 = gar nicht
     */
    record Session(long id, String name, Role role, boolean enrolled, boolean verified, Set<Permission> permissions,
                   List<RankService.StaffRank> staffRanks, List<RankService.Rank> ranks, int deviceDays) {
    }

    record Setup(String secret, String uri) {
    }

    record PasswordRequest(@NotNull(message = "Bitte gib dein Passwort ein.")
                           @Size(max = 200, message = "Eingabe zu lang.") String password) {
    }

    record CodeRequest(@NotNull(message = "Bitte gib den Code ein.")
                       @Pattern(regexp = "\\d{6}", message = "Der Code hat sechs Ziffern.") String code, boolean remember) {
    }

    private static final String PENDING_SECRET = "adminPendingSecret";

    private final UserService users;
    private final AdminAccess access;
    private final RateLimiter limiter;
    private final LoginLog logins;
    private final RankService ranks;
    private final ApplicationEventPublisher events;
    private final AdminDevices devices;

    AdminSessionController(UserService users, AdminAccess access, RateLimiter limiter, LoginLog logins,
                           RankService ranks, ApplicationEventPublisher events, AdminDevices devices) {
        this.devices = devices;
        this.ranks = ranks;
        this.events = events;
        this.users = users;
        this.access = access;
        this.limiter = limiter;
        this.logins = logins;
    }

    @GetMapping
    Session session(@AuthenticationPrincipal SessionUser user, HttpServletRequest request) {
        HttpSession session = request.getSession();
        if (!devices.verified(session) && user.role().isStaff()) {
            devices.recognise(user, request);
        }
        return state(user, session);
    }

    private Session state(SessionUser user, HttpSession session) {
        boolean verified = devices.verified(session);
        return new Session(user.id(), users.profile(user.id()).name(), user.role(),
                users.secondFactor(user.id()).secret() != null, verified,
                verified ? access.permissions(user.role()) : Set.of(),
                ranks.staff(), ranks.all(), devices.days());
    }

    /** Beginnt die Einrichtung. Das Passwort wird noch einmal verlangt, falls eine Sitzung in fremde Hände gerät. */
    @PostMapping("/setup")
    Setup setup(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody PasswordRequest body,
                HttpSession session) {
        limit(user);
        if (users.secondFactor(user.id()).secret() != null) {
            throw ApiException.conflict("Der zweite Faktor ist schon eingerichtet.");
        }
        if (!users.isPassword(user.id(), body.password)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Das Passwort ist falsch. Hast du noch keins, bestätige in den Einstellungen "
                    + "des Spiels eine E-Mail-Adresse und lege es mit „Passwort vergessen?“ fest, oder lass dir vom Owner eins geben.");
        }
        String secret = Totp.newSecret();
        session.setAttribute(PENDING_SECRET, secret);
        return new Setup(secret, "otpauth://totp/Leitstelle-Live:" + java.net.URLEncoder.encode(
                users.profile(user.id()).name(), java.nio.charset.StandardCharsets.UTF_8)
                + "?secret=" + secret + "&issuer=Leitstelle-Live");
    }

    @PostMapping("/verify")
    Session verify(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CodeRequest body,
                   HttpServletRequest request, HttpServletResponse response) {
        limit(user);
        HttpSession session = request.getSession();
        UserService.SecondFactor factor = users.secondFactor(user.id());
        String pending = (String) session.getAttribute(PENDING_SECRET);
        String secret = factor.secret() != null ? factor.secret() : pending;
        if (secret == null) {
            throw ApiException.conflict("Richte zuerst die Authenticator-App ein.");
        }
        long step = Totp.match(secret, body.code, factor.step(), System.currentTimeMillis())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "Der Code ist falsch oder abgelaufen."));
        if (!users.useSecondFactor(user.id(), secret, step)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Der Code wurde schon benutzt. Warte auf den nächsten.");
        }
        limiter.reset(attempts(user));
        session.removeAttribute(PENDING_SECRET);
        session.removeAttribute(AdminDevices.DEVICE);
        session.setAttribute(AdminAccess.VERIFIED_AT, System.currentTimeMillis());
        logins.add(user.id(), LoginLog.Kind.ADMIN, request);
        if (body.remember) {
            devices.remember(user, request, response);
        }
        return state(user, session);
    }

    /** Verlässt den Admin-Bereich, die Anmeldung im Spiel bleibt bestehen. */
    @DeleteMapping
    void leave(@AuthenticationPrincipal SessionUser user, HttpSession session) {
        session.removeAttribute(AdminAccess.VERIFIED_AT);
        session.removeAttribute(AdminDevices.DEVICE);
        events.publishEvent(new AdminLeft(user.id()));
    }

    private void limit(SessionUser user) {
        limiter.check(attempts(user), 8, Duration.ofMinutes(15));
    }

    private static String attempts(SessionUser user) {
        return "admin-factor:" + user.id();
    }
}
