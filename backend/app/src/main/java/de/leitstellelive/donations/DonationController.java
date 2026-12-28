package de.leitstellelive.donations;

import de.leitstellelive.site.Subsites;
import de.leitstellelive.users.SiteAddress;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Spendenseite für alle, ohne Anmeldung. Wer spendet, erfährt das Spiel nicht. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/donation")
class DonationController {

    /** @param page fehlt, solange die Seite geschlossen ist */
    record Info(boolean open, String game, String forum, Donations.Page page) {
    }

    private final Donations donations;
    private final Subsites sites;
    private final SiteAddress game;

    DonationController(Donations donations, Subsites sites, SiteAddress game) {
        this.donations = donations;
        this.sites = sites;
        this.game = game;
    }

    @GetMapping
    Info info() {
        boolean open = donations.open();
        return new Info(open, game.known().orElse(null), sites.linked(Subsites.FORUM).orElse(null), open ? donations.shown() : null);
    }
}
