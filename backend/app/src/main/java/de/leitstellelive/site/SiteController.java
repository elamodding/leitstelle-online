package de.leitstellelive.site;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Öffentliche Seiten. Nginx reicht {@code /}, {@code /neuigkeiten}, {@code /robots.txt} und {@code /sitemap.xml} hierher weiter. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/site")
class SiteController {

    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);
    private static final MediaType TEXT = new MediaType("text", "plain", StandardCharsets.UTF_8);

    private final SearchSite site;

    SiteController(SearchSite site) {
        this.site = site;
    }

    @GetMapping("/page")
    ResponseEntity<String> home() throws IOException {
        return answer(HTML, site.home());
    }

    @GetMapping("/news")
    ResponseEntity<String> news() {
        return answer(HTML, site.news());
    }

    @GetMapping("/robots")
    ResponseEntity<String> robots() {
        return answer(TEXT, site.robots());
    }

    @GetMapping("/sitemap")
    ResponseEntity<String> sitemap() {
        return site.sitemap().map(s -> answer(MediaType.APPLICATION_XML, s)).orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Beschreibung unter der Anmeldung. */
    @GetMapping("/intro")
    Map<String, String> intro() {
        return Map.of("text", site.content().text());
    }

    private static ResponseEntity<String> answer(MediaType type, String body) {
        return ResponseEntity.ok().contentType(type).cacheControl(CacheControl.noCache()).body(body);
    }
}
