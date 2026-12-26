package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.GoogleIdentity;
import de.leitstellelive.users.IdentityProvider;
import de.leitstellelive.users.LoginSettings;
import de.leitstellelive.users.LoginSettings.Config;
import de.leitstellelive.users.SessionUser;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Anmelden über Discord und Google einrichten. Nur für den Owner, das Secret wird nie zurückgegeben. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/login-setup")
@Requires
class LoginSettingsController {

    /**
     * @param redirect gehört in der Google Cloud Console zu den autorisierten Weiterleitungen, {@code null} ohne Adresse des Spiels
     * @param ready    Anbieter, die auf der Anmeldeseite gerade erscheinen
     */
    record State(boolean discord, boolean google, String googleId, boolean hasSecret, String redirect, List<String> ready) {
    }

    /** @param googleSecret leer, um das gespeicherte zu behalten */
    record SaveRequest(boolean discord, boolean google, String googleId, String googleSecret) {
        @Override
        public String toString() {
            return "SaveRequest[" + discord + ", " + google + ", " + googleId + "]";
        }
    }

    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{5,150}\\.apps\\.googleusercontent\\.com");
    private static final Pattern SECRET = Pattern.compile("[A-Za-z0-9_-]{10,200}");

    private final LoginSettings settings;
    private final GoogleIdentity google;
    private final List<IdentityProvider> providers;
    private final AuditService audit;

    LoginSettingsController(LoginSettings settings, GoogleIdentity google, List<IdentityProvider> providers, AuditService audit) {
        this.settings = settings;
        this.google = google;
        this.providers = providers;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        Config now = settings.current();
        return new State(now.discord(), now.google(), now.googleId(), !now.googleSecret().isEmpty(), google.redirect().orElse(null),
                providers.stream().filter(IdentityProvider::ready).map(IdentityProvider::key).sorted().toList());
    }

    @PutMapping
    @Transactional
    public State save(@AuthenticationPrincipal SessionUser admin, @RequestBody SaveRequest body) {
        Config before = settings.current();
        String id = body.googleId == null ? "" : body.googleId.strip();
        String secret = body.googleSecret == null ? "" : body.googleSecret.strip();
        if (!id.isEmpty() && !ID.matcher(id).matches()) {
            throw ApiException.badRequest("Die Client-ID endet auf „.apps.googleusercontent.com“. Kopiere sie vollständig aus der Google Cloud Console.");
        }
        if (id.isEmpty()) {
            secret = "";
        } else if (secret.isEmpty()) {
            secret = id.equals(before.googleId()) ? before.googleSecret() : "";
            if (secret.isEmpty()) {
                throw ApiException.badRequest("Bitte gib auch das Client-Secret ein.");
            }
        } else if (!SECRET.matcher(secret).matches()) {
            throw ApiException.badRequest("Das sieht nicht nach einem Client-Secret aus.");
        }
        settings.save(new Config(body.discord, body.google, id, secret));
        audit.log(admin, "Anmeldung über Anbieter geändert", new Target("system", "logins", null), null, visible(before), visible(settings.current()));
        return state();
    }

    /** Für das Protokoll, ohne Secret. */
    private static Object visible(Config config) {
        return Map.of("discord", config.discord(), "google", config.google(), "googleId", config.googleId());
    }
}
