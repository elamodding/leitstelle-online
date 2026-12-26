package de.leitstellelive.users;

import de.leitstellelive.economy.EconomyService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
class MeController {

    record SpeedRequest(double speed) {
    }

    record TempoRequest(double speed, @Min(value = 0, message = "Ungültige Grenze.")
                        @Max(value = 100, message = "Ungültige Grenze.") int maxWaiting, boolean pauseAway) {
    }

    /** @param password für eine andere Adresse als bisher, wenn das Konto eins hat */
    record EmailRequest(String email, String password) {
        @Override
        public String toString() {
            return "EmailRequest";
        }
    }

    record ConfirmRequest(@NotBlank(message = "Bitte gib den Code ein.") @Size(max = 40, message = "Eingabe zu lang.") String code) {
    }

    record Confirmed(EmailConfirm.State account, long credits) {
    }

    private final EmailConfirm confirm;
    private final RateLimiter limiter;
    private final UserService users;
    private final EconomyService economy;

    MeController(UserService users, EconomyService economy, EmailConfirm confirm, RateLimiter limiter) {
        this.confirm = confirm;
        this.limiter = limiter;
        this.users = users;
        this.economy = economy;
    }

    @GetMapping
    UserService.Profile me(@AuthenticationPrincipal SessionUser user) {
        return users.profile(user.id());
    }

    /** Adresse, Passwort und Anbieter des eigenen Kontos. */
    @GetMapping("/account")
    EmailConfirm.State account(@AuthenticationPrincipal SessionUser user) {
        return confirm.state(user.id());
    }

    /** Schickt einen Code an diese Adresse. Bis er eingegeben ist, bleibt die alte gültig. */
    @PutMapping("/email")
    EmailConfirm.State email(@AuthenticationPrincipal SessionUser user, @RequestBody EmailRequest body, HttpSession session) {
        String before = confirm.state(user.id()).email();
        if (before == null || !before.equalsIgnoreCase(body.email == null ? "" : body.email.strip())) {
            limiter.check("email-password:" + user.id(), 10, Duration.ofMinutes(15));
            users.requireOwner(user.id(), body.password, session);
        }
        confirm.request(user.id(), body.email);
        return confirm.state(user.id());
    }

    @PostMapping("/email/confirm")
    Confirmed confirm(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody ConfirmRequest body) {
        long credits = confirm.confirm(user.id(), body.code);
        return new Confirmed(confirm.state(user.id()), credits);
    }

    /** Spielgeschwindigkeit: 0 = Pause, 1 = normal, 2 = doppelt so viele neue Einsätze. */
    @PutMapping("/speed")
    UserService.Profile speed(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody SpeedRequest body) {
        users.setGameSpeed(user.id(), body.speed);
        return users.profile(user.id());
    }

    /** Alles rund um das Einsatztempo auf einmal. */
    @PutMapping("/tempo")
    UserService.Profile tempo(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody TempoRequest body) {
        users.setTempo(user.id(), body.speed, new UserService.Tempo(body.maxWaiting, body.pauseAway));
        return users.profile(user.id());
    }

    @PutMapping("/settings")
    UserService.Profile settings(@AuthenticationPrincipal SessionUser user, @RequestBody UserService.Settings body) {
        users.saveSettings(user.id(), body);
        return users.profile(user.id());
    }

    @GetMapping("/transactions")
    List<EconomyService.Entry> transactions(@AuthenticationPrincipal SessionUser user,
                                            @RequestParam(defaultValue = "9223372036854775807") long before) {
        return economy.statement(user.id(), before);
    }
}
