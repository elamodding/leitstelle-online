package de.leitstellelive.funds;

import de.leitstellelive.alliances.AllianceProjects;
import de.leitstellelive.alliances.VehicleGrants;
import de.leitstellelive.alliances.WeeklyGoals;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Ausgaben der eigenen Verbundskasse. Jede Änderung antwortet mit dem neuen Stand. */
@RestController
@RequestMapping("/api/v1/alliance/funds")
class FundsController {

    private static final long MOST = 1_000_000_000;
    private static final String TOO_MUCH = "Das ist zu viel auf einmal.";
    private static final String TOO_LITTLE = "Bitte gib mindestens 1 an.";

    record PayRequest(@Min(1) int stage, @Min(value = 1, message = TOO_LITTLE) @Max(value = MOST, message = TOO_MUCH) long amount) {
    }

    record BoosterRequest(@NotNull(message = "Der Booster fehlt.") BoosterService.Kind kind, int hours, long price) {
    }

    record GrantRequest(@NotBlank(message = "Das Fahrzeug fehlt.") String vehicleType,
                        @Min(value = 1, message = TOO_LITTLE) @Max(value = MOST, message = TOO_MUCH) long amount,
                        @NotNull(message = "Die Begründung fehlt.") @Size(max = 300, message = "Die Begründung darf höchstens 300 Zeichen haben.")
                        @Pattern(regexp = "[\\P{Cntrl}\\n\\r]*", message = "Steuerzeichen sind nicht erlaubt.") String reason) {
    }

    record DecisionRequest(boolean approve) {
    }

    record StarterRequest(@Min(value = 0, message = "Der Betrag darf nicht negativ sein.") long credits) {
    }

    record GoalRequest(@NotNull(message = "Das Ziel fehlt.") WeeklyGoals.Kind kind,
                       @Min(value = 1, message = TOO_LITTLE) @Max(value = 100_000, message = "Das schafft niemand in einer Woche.") int minimum,
                       @Min(value = 100, message = "Die Prämie muss mindestens 100 Credits betragen.") @Max(value = MOST, message = TOO_MUCH) long pool, int places) {
    }

    private final FundsService funds;
    private final AllianceProjects projects;
    private final VehicleGrants grants;
    private final WeeklyGoals goals;
    private final RateLimiter limiter;

    FundsController(FundsService funds, AllianceProjects projects, VehicleGrants grants, WeeklyGoals goals, RateLimiter limiter) {
        this.funds = funds;
        this.projects = projects;
        this.grants = grants;
        this.goals = goals;
        this.limiter = limiter;
    }

    @GetMapping
    FundsService.View view(@AuthenticationPrincipal SessionUser user) {
        return funds.of(user.id());
    }

    @PostMapping("/projects/{kind}")
    FundsService.View pay(@AuthenticationPrincipal SessionUser user, @PathVariable AllianceProjects.Kind kind, @Valid @RequestBody PayRequest body) {
        projects.pay(user.id(), kind, body.stage, body.amount);
        return funds.of(user.id());
    }

    @PostMapping("/boosters")
    FundsService.View booster(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody BoosterRequest body) {
        funds.buyBooster(user.id(), body.kind, body.hours, body.price);
        return funds.of(user.id());
    }

    @PostMapping("/grants")
    FundsService.View ask(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody GrantRequest body) {
        limiter.check("alliance-grant:" + user.id(), 20, Duration.ofHours(1));
        grants.ask(user.id(), body.vehicleType, body.amount, body.reason);
        return funds.of(user.id());
    }

    @PutMapping("/grants/{id}")
    FundsService.View decide(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody DecisionRequest body) {
        grants.decide(user.id(), id, body.approve);
        return funds.of(user.id());
    }

    /** Eigenen Antrag zurückziehen oder auf die Zusage verzichten. */
    @DeleteMapping("/grants/{id}")
    FundsService.View withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        grants.withdraw(user.id(), id);
        return funds.of(user.id());
    }

    @PutMapping("/starter")
    FundsService.View starter(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody StarterRequest body) {
        grants.setStarter(user.id(), body.credits);
        return funds.of(user.id());
    }

    @PostMapping("/goals")
    FundsService.View goal(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody GoalRequest body) {
        goals.start(user.id(), body.kind, body.minimum, body.pool, body.places);
        return funds.of(user.id());
    }

    @DeleteMapping("/goals/{id}")
    FundsService.View cancel(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        goals.cancel(user.id(), id);
        return funds.of(user.id());
    }
}
