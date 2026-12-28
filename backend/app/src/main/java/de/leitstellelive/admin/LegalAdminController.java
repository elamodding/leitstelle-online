package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.legal.LegalPages;
import de.leitstellelive.legal.LegalPages.Draft;
import de.leitstellelive.legal.LegalView;
import de.leitstellelive.users.SessionUser;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Impressum und Datenschutzerklärung, nur für den Owner. Er haftet für die Angaben, und bis zur Veröffentlichung geht seine Anschrift niemanden sonst etwas an. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/legal")
@Requires
class LegalAdminController {

    /** @param links veröffentlichte Seiten mit ihrer Adresse */
    record State(Draft draft, Map<String, String> links, LegalView.Preview preview) {
    }

    /** @param changed welche Angaben sich geändert haben, ohne ihren Inhalt */
    record Logged(boolean imprintOpen, boolean privacyOpen, List<String> changed) {
    }

    private final LegalPages pages;
    private final LegalView view;
    private final AuditService audit;

    LegalAdminController(LegalPages pages, LegalView view, AuditService audit) {
        this.pages = pages;
        this.view = view;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        Draft draft = pages.draft();
        return new State(draft, pages.links(), view.preview(draft));
    }

    @PutMapping
    @Transactional
    public State save(@AuthenticationPrincipal SessionUser admin, @RequestBody Draft body) {
        Draft before = pages.draft();
        pages.save(body);
        Draft after = pages.draft();
        audit.log(admin, "Impressum und Datenschutz geändert", new Target("legal", "website", null), null, new Logged(before.imprintOpen(), before.privacyOpen(), List.of()),
                new Logged(after.imprintOpen(), after.privacyOpen(), LegalPages.changed(before, after)));
        return state();
    }

    /** So sähen die Seiten mit den eingetippten Angaben aus. Speichert nichts. */
    @PostMapping("/preview")
    LegalView.Preview preview(@RequestBody Draft body) {
        return view.preview(LegalPages.clean(body));
    }
}
