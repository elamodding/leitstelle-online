package de.leitstellelive.users;

import de.leitstellelive.economy.EconomyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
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

    record TempoRequest(double speed, double work, @Min(value = 0, message = "Ungültige Grenze.")
                        @Max(value = 100, message = "Ungültige Grenze.") int maxWaiting, boolean pauseAway) {
    }

    private final UserService users;
    private final EconomyService economy;

    MeController(UserService users, EconomyService economy) {
        this.users = users;
        this.economy = economy;
    }

    @GetMapping
    UserService.Profile me(@AuthenticationPrincipal SessionUser user) {
        return users.profile(user.id());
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
        users.setTempo(user.id(), body.speed, new UserService.Tempo(body.work, body.maxWaiting, body.pauseAway));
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
