package de.leitstellelive.newsletter;

import de.leitstellelive.newsletter.NewsletterService.State;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class NewsletterController {

    /** Geht ohne Anmeldung, der geheime Schlüssel aus der E-Mail genügt. */
    public static final String UNSUBSCRIBE = "/api/v1/newsletter/unsubscribe";

    record ActiveRequest(@NotNull(message = "Die Angabe fehlt, ob du den Newsletter möchtest.") Boolean active) {
    }

    /** @param credits gutgeschrieben, negativ wenn sie zurückgehen */
    record Saved(State newsletter, long credits) {
    }

    /** @param credits so viele nimmt das Abbestellen dem Konto wieder weg */
    record Loss(long credits) {
    }

    private final NewsletterService newsletter;

    NewsletterController(NewsletterService newsletter) {
        this.newsletter = newsletter;
    }

    @GetMapping("/api/v1/newsletter")
    State state(@AuthenticationPrincipal SessionUser user) {
        return newsletter.state(user.id());
    }

    @PutMapping("/api/v1/newsletter")
    Saved save(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody ActiveRequest body) {
        long credits = newsletter.subscribe(user.id(), body.active);
        return new Saved(newsletter.state(user.id()), credits);
    }

    /** Nur per POST: Manche Mailserver öffnen jeden Link zur Prüfung und würden sonst ungefragt abmelden. */
    @PostMapping(UNSUBSCRIBE)
    Loss unsubscribe(@RequestParam String token) {
        return new Loss(newsletter.unsubscribe(token));
    }

    @GetMapping(UNSUBSCRIBE)
    Loss preview(@RequestParam String token) {
        return new Loss(newsletter.preview(token).loss());
    }
}
