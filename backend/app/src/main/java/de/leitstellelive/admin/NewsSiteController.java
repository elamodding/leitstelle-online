package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.press.PressReader;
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

/** Ob die News-Website offen ist und unter welcher Adresse sie steht. Ihre Artikel sind die Neuigkeiten. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/news-site")
@Requires(Permission.COMMUNICATION)
class NewsSiteController {

    record Options(boolean open) {
    }

    record State(boolean open, Subsites.State site) {
    }

    record Address(String address, Subsites.Shown shown) {
    }

    private final PressReader reader;
    private final Subsites sites;
    private final AuditService audit;

    NewsSiteController(PressReader reader, Subsites sites, AuditService audit) {
        this.reader = reader;
        this.sites = sites;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        return new State(reader.open(), sites.state(Subsites.NEWS));
    }

    @PutMapping("/options")
    @Requires(Permission.COMMUNICATION_NEWS)
    @Transactional
    public State options(@AuthenticationPrincipal SessionUser admin, @RequestBody Options body) {
        Options before = new Options(reader.open());
        reader.open(body.open);
        audit.log(admin, "News-Website eingestellt", new Target("news", "website", null), null, before, body);
        return state();
    }

    @PutMapping("/address")
    @Requires(Permission.SYSTEM_SETTINGS)
    @Transactional
    public State address(@AuthenticationPrincipal SessionUser admin, @RequestBody Address body) {
        Subsites.State before = sites.state(Subsites.NEWS);
        sites.save(Subsites.NEWS, body.address, body.shown);
        audit.log(admin, "Adresse der News-Website geändert", new Target("news", "website", null), null, new Address(before.typed(), before.shown()), body);
        return state();
    }

    @PostMapping("/address/check")
    Subsites.State check() {
        return sites.check(Subsites.NEWS);
    }
}
