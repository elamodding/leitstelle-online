package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.donations.Donations;
import de.leitstellelive.donations.PayPal;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.users.SessionUser;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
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

    record State(boolean open, Donations.Page page, PayPalState paypal, Subsites.State site) {
    }

    /** Das Secret verlässt den Server nie, auch nicht ins Audit-Log. */
    record PayPalState(boolean active, boolean test, String clientId, boolean hasSecret, String brand, List<Integer> amounts) {
    }

    record PayPalDraft(boolean active, boolean test, String clientId, String secret, String brand, List<Integer> amounts) {
    }

    record Draft(boolean open, Donations.Page page) {
    }

    record Address(String address, Subsites.Shown shown) {
    }

    private final Donations donations;
    private final PayPal paypal;
    private final TransactionTemplate transaction;
    private final Subsites sites;
    private final AuditService audit;

    DonationAdminController(Donations donations, PayPal paypal, TransactionTemplate transaction, Subsites sites, AuditService audit) {
        this.donations = donations;
        this.paypal = paypal;
        this.transaction = transaction;
        this.sites = sites;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        return new State(donations.open(), donations.page(), paypalState(), sites.state(Subsites.DONATION));
    }

    private PayPalState paypalState() {
        PayPal.Config now = paypal.current();
        return new PayPalState(now.active(), now.test(), now.clientId(), !now.secret().isEmpty(), now.brand(), now.amounts());
    }

    /** PayPal prüft den Zugang vor dem Speichern, die Anfrage läuft deshalb außerhalb der Transaktion. */
    @PutMapping("/paypal")
    State paypal(@AuthenticationPrincipal SessionUser admin, @RequestBody PayPalDraft body) {
        if (!body.active) {
            keepOneWay();
        }
        PayPal.Config checked = paypal.check(new PayPal.Config(body.active, body.test, body.clientId, body.secret, body.brand, body.amounts));
        boolean secret = body.secret != null && !body.secret.isBlank();
        transaction.executeWithoutResult(t -> {
            PayPalState before = paypalState();
            paypal.save(checked);
            audit.log(admin, secret ? "PayPal für Spenden geändert, mit neuem Secret" : "PayPal für Spenden geändert", new Target("donation", "paypal", null), null, before, paypalState());
        });
        return state();
    }

    @DeleteMapping("/paypal")
    @Transactional
    public State removePaypal(@AuthenticationPrincipal SessionUser admin) {
        keepOneWay();
        PayPalState before = paypalState();
        paypal.remove();
        audit.log(admin, "PayPal für Spenden entfernt", new Target("donation", "paypal", null), null, before, paypalState());
        return state();
    }

    private void keepOneWay() {
        if (donations.open() && donations.page().ways().isEmpty()) {
            throw ApiException.conflict("PayPal ist der einzige Weg auf der geöffneten Spendenseite. Trag einen anderen ein oder schließ sie zuerst.");
        }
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
        boolean ready = paypal.ready();
        sites.save(Subsites.DONATION, body.address, body.shown);
        if (ready && !paypal.ready()) {
            keepOneWay();
        }
        audit.log(admin, "Adresse der Spendenseite geändert", new Target("donation", "website", null), null, new Address(before.typed(), before.shown()), body);
        return state();
    }

    @PostMapping("/address/check")
    Subsites.State check() {
        return sites.check(Subsites.DONATION);
    }
}
