package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.creators.CreatorService;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.IdentityProvider.Identity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Registrieren und Anmelden über Discord und Google. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1")
public class ExternalAuthController {

    record Page(String url) {
    }

    /** @param password nur zum Verbinden, wenn das Konto eins hat */
    record StartRequest(String password) {
    }

    /**
     * Wer sich beim Anbieter ausgewiesen hat und noch kein Konto besitzt.
     *
     * @param name Vorschlag für den Spielernamen
     */
    record Pending(String provider, String name, String email) {
    }

    record RegisterRequest(@NotNull(message = "Bitte gib einen Spielernamen ein.")
                           @Pattern(regexp = "[\\p{L}\\p{N}_.-]{3,24}",
                                   message = "Der Name braucht 3 bis 24 Zeichen: Buchstaben, Ziffern, Punkt, Binde- oder Unterstrich.")
                           String name,
                           @Size(max = 40, message = "Der Creator-Code ist zu lang.") String creator) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(ExternalAuthController.class);
    private static final String NONCE = "externalNonce";
    private static final String CONNECT = "externalConnect";
    private static final String PENDING = "externalIdentity";

    private final List<IdentityProvider> providers;
    private final ExternalLogins links;
    private final UserService users;
    private final SignIn signIn;
    private final LoginLog logins;
    private final RateLimiter limiter;
    private final GameSettings settings;
    private final TextFilter filter;
    private final CreatorService creators;
    private final SecureRandom random = new SecureRandom();

    ExternalAuthController(List<IdentityProvider> providers, ExternalLogins links, UserService users, SignIn signIn, LoginLog logins,
                           RateLimiter limiter, GameSettings settings, TextFilter filter, CreatorService creators) {
        this.providers = providers;
        this.links = links;
        this.users = users;
        this.signIn = signIn;
        this.logins = logins;
        this.limiter = limiter;
        this.settings = settings;
        this.filter = filter;
        this.creators = creators;
    }

    private IdentityProvider provider(String key) {
        return providers.stream().filter(p -> p.key().equalsIgnoreCase(key)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diesen Anbieter gibt es nicht."));
    }

    /** Beginnt die Anmeldung. Antwort: die Seite des Anbieters. */
    @PostMapping("/auth/external/{key}")
    Page start(@PathVariable String key, HttpServletRequest request) {
        limiter.check("external:" + RateLimiter.network(request.getRemoteAddr()), 20, Duration.ofMinutes(15));
        return page(provider(key), request.getSession(true), null);
    }

    /** Verbindet einen Anbieter mit dem eigenen Konto. Das Passwort schützt davor, dass jemand an einer offenen Sitzung seinen Zugang anhängt. */
    @PostMapping("/me/logins/{key}")
    Page connect(@AuthenticationPrincipal SessionUser user, @PathVariable String key, @RequestBody StartRequest body, HttpServletRequest request) {
        limiter.check("external-connect:" + user.id(), 10, Duration.ofMinutes(15));
        users.requireOwner(user.id(), body.password, request.getSession());
        return page(provider(key), request.getSession(true), user.id());
    }

    @DeleteMapping("/me/logins/{key}")
    void disconnect(@AuthenticationPrincipal SessionUser user, @PathVariable String key) {
        links.disconnect(user.id(), provider(key).key());
    }

    private Page page(IdentityProvider provider, HttpSession session, Long userId) {
        if (!provider.ready()) {
            throw ApiException.conflict("Das geht gerade nicht. Versuche es später noch einmal.");
        }
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        session.setAttribute(NONCE, provider.key() + ":" + nonce);
        session.setAttribute(CONNECT, userId);
        return new Page(provider.page(nonce));
    }

    @GetMapping("/auth/google/callback")
    ResponseEntity<Void> google(@AuthenticationPrincipal SessionUser user, HttpServletRequest request, HttpServletResponse response,
                                @RequestParam(defaultValue = "") String code, @RequestParam(defaultValue = "") String state) {
        return finish("GOOGLE", user, request, response, code, state);
    }

    /** Hat diese Sitzung eine Anmeldung bei dem Anbieter begonnen? */
    public boolean expects(String key, HttpServletRequest request, String state) {
        HttpSession session = request.getSession(false);
        return session != null && !state.isEmpty() && (key + ":" + state).equals(session.getAttribute(NONCE));
    }

    /** Hierher schickt der Anbieter den Browser zurück. Der Zufallswert zeigt, dass der Spieler selbst begonnen hat. */
    public ResponseEntity<Void> finish(String key, SessionUser user, HttpServletRequest request, HttpServletResponse response,
                                       String code, String state) {
        if (!expects(key, request, state)) {
            return back("fehler");
        }
        HttpSession session = request.getSession(false);
        Long connecting = (Long) session.getAttribute(CONNECT);
        session.removeAttribute(NONCE);
        session.removeAttribute(CONNECT);
        if (code.isEmpty()) {
            return back("abgebrochen");
        }
        try {
            IdentityProvider provider = provider(key);
            Optional<Identity> identity = provider.ready() ? provider.identify(code) : Optional.empty();
            if (identity.isEmpty()) {
                return back("fehler");
            }
            if (connecting != null) {
                // In der Zwischenzeit könnte sich jemand anderes angemeldet haben.
                if (user == null || user.id() != connecting) {
                    return back("fehler");
                }
                links.connect(user.id(), identity.get());
                return back("verbunden");
            }
            Optional<Long> known = links.user(identity.get());
            if (known.isPresent()) {
                signIn.login(users.login(known.get()), request, response);
                return back("");
            }
            if (!settings.getBoolean("system.registrationOpen")) {
                return back("geschlossen");
            }
            provider.checkNew(identity.get());
            session.setAttribute(PENDING, identity.get());
            return back("neu");
        } catch (ApiException e) {
            // Sperre oder Konflikt: Der Browser zeigt die Antwort als Seite, deshalb holt sich das Spiel den Grund ab.
            HttpSession now = request.getSession(true);
            now.setAttribute("externalError", e.getMessage());
            return back("grund");
        } catch (RuntimeException e) {
            LOG.warn("Anmelden über {} fehlgeschlagen", key, e);
            return back("fehler");
        }
    }

    private static ResponseEntity<Void> back(String result) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(result.isEmpty() ? "/" : "/?anmeldung=" + result)).build();
    }

    record Result(String error, Pending pending) {
    }

    /** Warum die Anmeldung nicht ging, oder für wen der Name noch fehlt. */
    @GetMapping("/auth/external")
    Result result(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            return new Result(null, null);
        }
        String error = (String) session.getAttribute("externalError");
        session.removeAttribute("externalError");
        return new Result(error, session.getAttribute(PENDING) instanceof Identity i ? new Pending(i.provider(), suggest(i.name()), i.email()) : null);
    }

    private static String suggest(String name) {
        String clean = name.strip().replaceAll("\\s+", "_").replaceAll("[^\\p{L}\\p{N}_.-]", "");
        return clean.length() < 3 ? "" : clean.substring(0, clean.offsetByCodePoints(0, Math.min(24, clean.codePointCount(0, clean.length()))));
    }

    @PostMapping("/auth/register/external")
    UserService.Profile register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute(PENDING) instanceof Identity identity)) {
            throw ApiException.conflict("Das hat zu lange gedauert. Beginne bitte noch einmal.");
        }
        if (!settings.getBoolean("system.registrationOpen")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Die Registrierung ist zurzeit geschlossen.");
        }
        filter.requireClean(body.name);
        limiter.check("register:" + RateLimiter.network(request.getRemoteAddr()), 10, Duration.ofHours(1));
        provider(identity.provider()).checkNew(identity);
        SessionUser user = creators.join(body.creator, () -> links.register(body.name, identity));
        logins.add(user.id(), LoginLog.Kind.REGISTER, request);
        signIn.start(user, request, response);
        try {
            provider(identity.provider()).registered(user.id(), identity);
        } catch (RuntimeException e) {
            // Das Konto steht schon, verknüpfen geht auch danach.
            LOG.warn("Nach dem Registrieren über {}", identity.provider(), e);
        }
        return users.profile(user.id());
    }
}
