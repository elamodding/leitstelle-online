package de.leitstellelive.creators;

import de.leitstellelive.creators.CreatorService.Offer;
import de.leitstellelive.creators.CreatorService.Own;
import de.leitstellelive.creators.CreatorService.Reward;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Creator-Codes für Spieler: eigener Stand, Prüfen vor der Registrierung und das Nachtragen. */
@RestController
@ConditionalOnWebApplication
public class CreatorController {

    /** Geht ohne Anmeldung, für die Registrierung. */
    public static final String OFFER = "/api/v1/auth/creator";

    record CodeRequest(@NotBlank(message = "Bitte gib den Creator-Code ein.") @Size(max = 40, message = "Eingabe zu lang.") String code) {
    }

    record Asked(boolean ask) {
    }

    private final CreatorService creators;
    private final RateLimiter limiter;

    CreatorController(CreatorService creators, RateLimiter limiter) {
        this.creators = creators;
        this.limiter = limiter;
    }

    @GetMapping(OFFER)
    Offer offer(@RequestParam String code, HttpServletRequest request) {
        limiter.check("creator:" + RateLimiter.network(request.getRemoteAddr()), 60, Duration.ofMinutes(15));
        return creators.offer(code);
    }

    @GetMapping("/api/v1/creator")
    List<Own> own(@AuthenticationPrincipal SessionUser user) {
        return creators.own(user.id());
    }

    /** Einmal je Öffnen der Seite. Zählt mit, wenn gefragt wird. */
    @PostMapping("/api/v1/creator/ask")
    Asked ask(@AuthenticationPrincipal SessionUser user) {
        return new Asked(creators.ask(user.id()));
    }

    @DeleteMapping("/api/v1/creator/ask")
    void decline(@AuthenticationPrincipal SessionUser user) {
        creators.decline(user.id());
    }

    @PostMapping("/api/v1/creator/redeem")
    Reward redeem(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CodeRequest body) {
        limiter.check("creator-redeem:" + user.id(), 20, Duration.ofMinutes(15));
        return creators.redeem(user.id(), body.code);
    }
}
