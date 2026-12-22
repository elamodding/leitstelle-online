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

    record SpeedRequest(@Min(value = 0, message = "Ungültige Geschwindigkeit.")
                        @Max(value = 2, message = "Ungültige Geschwindigkeit.") int speed) {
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

    /** Spielgeschwindigkeit: 0 = Pause, 1 = normal, 2 = doppelte Einsatzrate. */
    @PutMapping("/speed")
    UserService.Profile speed(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody SpeedRequest body) {
        users.setGameSpeed(user.id(), body.speed);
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
