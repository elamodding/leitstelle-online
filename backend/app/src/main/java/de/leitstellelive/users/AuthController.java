package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.creators.CreatorService;
import de.leitstellelive.moderation.TextFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/auth")
class AuthController {

    record RegisterRequest(
            @NotNull(message = "Bitte gib einen Spielernamen ein.")
            @Pattern(regexp = "[\\p{L}\\p{N}_.-]{3,24}",
                    message = "Der Name braucht 3 bis 24 Zeichen: Buchstaben, Ziffern, Punkt, Binde- oder Unterstrich.")
            String name,
            @NotBlank(message = "Bitte gib eine E-Mail-Adresse ein.")
            @Email(message = "Die E-Mail-Adresse ist ungültig.")
            @Size(max = 200, message = "Die E-Mail-Adresse ist zu lang.")
            String email,
            @NotNull(message = "Bitte gib ein Passwort ein.")
            @Size(min = 10, message = "Das Passwort braucht mindestens 10 Zeichen.")
            String password,
            @Size(max = 40, message = "Der Creator-Code ist zu lang.") String creator) {
    }

    record LoginRequest(@NotBlank(message = "Bitte gib Name oder E-Mail-Adresse ein.")
                        @Size(max = 200, message = "Eingabe zu lang.") String login,
                        @NotNull(message = "Bitte gib dein Passwort ein.")
                        @Size(max = 200, message = "Eingabe zu lang.") String password) {
    }

    record ForgotRequest(@NotBlank(message = "Bitte gib Name oder E-Mail-Adresse ein.")
                         @Size(max = 200, message = "Eingabe zu lang.") String login) {
    }

    /** @param request gehört zusammen mit dem Code in die nächste Anfrage */
    record Forgot(String request) {
    }

    record ResetRequest(@NotBlank(message = "Bitte gib Name oder E-Mail-Adresse ein.")
                        @Size(max = 200, message = "Eingabe zu lang.") String login,
                        @NotNull(message = "Fordere bitte einen neuen Code an.") @Size(max = 40, message = "Eingabe zu lang.") String request,
                        @NotBlank(message = "Bitte gib den Code ein.") @Size(max = 40, message = "Eingabe zu lang.") String code,
                        @NotNull(message = "Bitte gib ein Passwort ein.")
                        @Size(min = 10, max = 72, message = "Das Passwort braucht 10 bis 72 Zeichen.") String password) {
    }

    private final PasswordReset resets;
    private final UserService users;
    private final PasswordEncoder passwords;
    private final SignIn signIn;
    private final EmailConfirm confirm;
    private final RateLimiter limiter;
    private final GameSettings settings;
    private final LoginLog logins;
    private final TextFilter filter;
    private final CreatorService creators;
    /** Vergleichswert für unbekannte Namen, damit die Antwortzeit nichts verrät. */
    private final String dummyHash;

    AuthController(PasswordReset resets, UserService users, PasswordEncoder passwords, SignIn signIn, EmailConfirm confirm,
                   RateLimiter limiter, GameSettings settings, LoginLog logins, TextFilter filter,
                   CreatorService creators) {
        this.resets = resets;
        this.users = users;
        this.passwords = passwords;
        this.signIn = signIn;
        this.confirm = confirm;
        this.limiter = limiter;
        this.settings = settings;
        this.logins = logins;
        this.filter = filter;
        this.creators = creators;
        this.dummyHash = passwords.encode("unbekanntes-konto");
    }

    @PostMapping("/register")
    UserService.Profile register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request,
                                 HttpServletResponse response) {
        if (!settings.getBoolean("system.registrationOpen")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Die Registrierung ist zurzeit geschlossen.");
        }
        checkPasswordLength(body.password);
        filter.requireClean(body.name);
        limiter.check("register:" + RateLimiter.network(request.getRemoteAddr()), 10, Duration.ofHours(1));
        SessionUser user = creators.join(body.creator, () -> users.register(body.name, body.email, body.password, Role.PLAYER));
        logins.add(user.id(), LoginLog.Kind.REGISTER, request);
        signIn.start(user, request, response);
        confirm.welcome(user.id(), body.email);
        return users.profile(user.id());
    }

    @PostMapping("/login")
    UserService.Profile login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
                              HttpServletResponse response) {
        String network = RateLimiter.network(request.getRemoteAddr());
        limiter.check("login-ip:" + network, 30, Duration.ofMinutes(15));
        String attempts = "login-name:" + network + ":" + body.login.trim().toLowerCase(Locale.ROOT);
        limiter.check(attempts, 8, Duration.ofMinutes(15));
        var login = users.findLogin(body.login);
        String hash = login.map(UserService.Login::passwordHash).filter(h -> !h.isEmpty()).orElse(dummyHash);
        boolean matches = body.password.getBytes(StandardCharsets.UTF_8).length <= 72
                && passwords.matches(body.password, hash);
        if (!matches || login.isEmpty()) {
            logins.add(login.map(UserService.Login::id).orElse(null), LoginLog.Kind.FAILED, request);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Name oder Passwort ist falsch.");
        }
        signIn.login(login.get(), request, response);
        limiter.reset(attempts);
        return users.profile(login.get().id());
    }

    /** Antwortet immer gleich, damit niemand herausfindet, wer hier ein Konto hat. */
    @PostMapping("/forgot")
    Forgot forgot(@Valid @RequestBody ForgotRequest body, HttpServletRequest request) {
        String network = RateLimiter.network(request.getRemoteAddr());
        limiter.check("forgot:" + network, 5, Duration.ofMinutes(15));
        return new Forgot(resets.request(body.login, network));
    }

    @PostMapping("/reset")
    void reset(@Valid @RequestBody ResetRequest body, HttpServletRequest request) {
        checkPasswordLength(body.password);
        String network = RateLimiter.network(request.getRemoteAddr());
        limiter.check("reset:" + network, 20, Duration.ofMinutes(15));
        logins.add(resets.redeem(body.login, body.request, body.code, body.password), LoginLog.Kind.RESET, request);
        // Wer sich vorher zu oft vertippt hat, kommt mit dem neuen Passwort gleich hinein.
        limiter.reset("login-name:" + network + ":" + body.login.trim().toLowerCase(Locale.ROOT));
    }

    /** BCrypt verarbeitet höchstens 72 Bytes. */
    static void checkPasswordLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Das Passwort ist zu lang (höchstens 72 Zeichen).");
        }
    }
}
