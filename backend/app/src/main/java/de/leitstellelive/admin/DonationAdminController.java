package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.donations.Donations;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.users.SessionUser;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Spendenseite. Nur der Owner ändert sie, denn sonst könnte jemand aus dem Team Spenden auf sein eigenes Konto umleiten. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/donation")
@Requires
class DonationAdminController {

    record State(boolean open, Donations.Page page, Subsites.State site) {
    }

    record Draft(boolean open, Donations.Page page) {
    }

    record Address(String address, Subsites.Shown shown) {
    }

    private final Donations donations;
    private final Subsites sites;
    private final AuditService audit;

    DonationAdminController(Donations donations, Subsites sites, AuditService audit) {
        this.donations = donations;
        this.sites = sites;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        return new State(donations.open(), donations.page(), sites.state(Subsites.DONATION));
    }

    @PutMapping
    @Transactional
    public State save(@AuthenticationPrincipal SessionUser admin, @RequestBody Draft body) {
        if (body.page == null) {
            throw ApiException.badRequest("Der Inhalt der Seite fehlt.");
        }
        Draft before = new Draft(donations.open(), donations.page());
        donations.save(body.open, body.page);
        audit.log(admin, "Spendenseite geändert", new Target("donation", "website", null), null, before, new Draft(donations.open(), donations.page()));
        return state();
    }

    @PutMapping("/address")
    @Transactional
    public State address(@AuthenticationPrincipal SessionUser admin, @RequestBody Address body) {
        Subsites.State before = sites.state(Subsites.DONATION);
        sites.save(Subsites.DONATION, body.address, body.shown);
        audit.log(admin, "Adresse der Spendenseite geändert", new Target("donation", "website", null), null, new Address(before.typed(), before.shown()), body);
        return state();
    }

    @PostMapping("/address/check")
    Subsites.State check() {
        return sites.check(Subsites.DONATION);
    }
}
