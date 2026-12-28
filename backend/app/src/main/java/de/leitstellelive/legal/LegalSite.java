package de.leitstellelive.legal;

import de.leitstellelive.legal.LegalPages.Draft;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Öffentlich, auch während der Wartung. Nginx reicht {@code /impressum} und {@code /datenschutz} hierher weiter. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/site")
class LegalSite {

    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);

    private final LegalPages pages;
    private final LegalView view;

    LegalSite(LegalPages pages, LegalView view) {
        this.pages = pages;
        this.view = view;
    }

    /** Links für das Spiel und alle Websites, nur zu veröffentlichten Seiten. */
    @GetMapping("/legal")
    Map<String, String> links() {
        return pages.links();
    }

    @GetMapping("/impressum")
    ResponseEntity<String> imprint() {
        Draft draft = pages.draft();
        return draft.imprintOpen() ? answer(200, view.imprint(draft)) : answer(404, view.missing("Impressum"));
    }

    @GetMapping("/datenschutz")
    ResponseEntity<String> privacy() {
        Draft draft = pages.draft();
        return draft.privacyOpen() ? answer(200, view.privacy(draft)) : answer(404, view.missing("Datenschutzerklärung"));
    }

    private static ResponseEntity<String> answer(int status, String html) {
        return ResponseEntity.status(status).contentType(HTML).cacheControl(CacheControl.noCache()).body(html);
    }
}
