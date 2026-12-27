package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.site.SearchSite;
import de.leitstellelive.site.SearchSite.Content;
import de.leitstellelive.users.SessionUser;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Titel, Beschreibung und Text für Suchmaschinen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/site")
@Requires
class SiteAdminController {

    private static final Pattern TAG = Pattern.compile("content\\s*=\\s*[\"']([^\"']+)[\"']");
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_=-]{10,100}");

    /** @param url Adresse des Spiels, {@code null}, solange keine bekannt ist */
    record State(Content content, String url) {
    }

    private final SearchSite site;
    private final AuditService audit;

    SiteAdminController(SearchSite site, AuditService audit) {
        this.site = site;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        return new State(site.content(), site.url().orElse(null));
    }

    @PutMapping
    @Transactional
    public State save(@AuthenticationPrincipal SessionUser admin, @RequestBody Content body) {
        Content before = site.content();
        Content next = new Content(text(body.title(), "Der Titel", 120), text(body.description(), "Die Beschreibung", 320), text(body.text(), "Der Text", 10_000),
                code(body.code()), body.indexed());
        site.save(next);
        audit.log(admin, "Texte für Suchmaschinen geändert", new Target("system", "site", null), null, before, next);
        return state();
    }

    private static String text(String value, String name, int max) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || text.length() > max) {
            throw ApiException.badRequest(name + " braucht 1 bis " + max + " Zeichen.");
        }
        return text;
    }

    /** Google zeigt den ganzen Meta-Tag an, davon zählt nur der Code. */
    private static String code(String value) {
        String text = value == null ? "" : value.strip();
        Matcher tag = TAG.matcher(text);
        String code = (tag.find() ? tag.group(1) : text).strip().replaceFirst("^google-site-verification=", "");
        if (!code.isEmpty() && !CODE.matcher(code).matches()) {
            throw ApiException.badRequest("Das sieht nicht nach dem Code von Google aus. Kopiere den ganzen Meta-Tag aus der Search Console hierher.");
        }
        return code;
    }
}
