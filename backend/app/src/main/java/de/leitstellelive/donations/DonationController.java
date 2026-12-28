package de.leitstellelive.donations;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SiteAddress;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Spendenseite für alle, ohne Anmeldung. Wer spendet, speichert das Spiel nicht. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/donation")
class DonationController {

    /** @param page fehlt, solange die Seite geschlossen ist, @param paypal fehlt, solange PayPal nicht eingerichtet ist */
    record Info(boolean open, String game, String forum, Donations.Page page, PayPal.Offer paypal) {
    }

    record Amount(long cents) {
    }

    record Order(String order) {
    }

    record Forward(String url) {
    }

    private final Donations donations;
    private final PayPal paypal;
    private final RateLimiter limiter;
    private final Subsites sites;
    private final SiteAddress game;

    DonationController(Donations donations, PayPal paypal, RateLimiter limiter, Subsites sites, SiteAddress game) {
        this.donations = donations;
        this.paypal = paypal;
        this.limiter = limiter;
        this.sites = sites;
        this.game = game;
    }

    @GetMapping
    Info info() {
        boolean open = donations.open();
        return new Info(open, game.known().orElse(null), sites.linked(Subsites.FORUM).orElse(null), open ? donations.shown() : null, open ? paypal.offer() : null);
    }

    /** Beginnt eine Spende. Die Antwort nennt die Seite bei PayPal, auf der es weitergeht. */
    @PostMapping("/paypal")
    Forward begin(@RequestBody Amount body, HttpServletRequest request) {
        limiter.check("donation:" + RateLimiter.network(request.getRemoteAddr()), 10, Duration.ofMinutes(10));
        if (!donations.open()) {
            throw ApiException.forbidden("Die Spendenseite ist zurzeit geschlossen.");
        }
        return new Forward(paypal.begin(body.cents));
    }

    /** Nach der Rückkehr von PayPal, erst hier wird abgebucht. */
    @PostMapping("/paypal/finish")
    PayPal.Result finish(@RequestBody Order body, HttpServletRequest request) {
        limiter.check("donation-finish:" + RateLimiter.network(request.getRemoteAddr()), 30, Duration.ofMinutes(10));
        return paypal.finish(body.order);
    }
}
