package de.leitstellelive.site;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;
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
    private final Subsites sites;

    SiteController(SearchSite site, Subsites sites) {
        this.site = site;
        this.sites = sites;
    }

    @GetMapping("/page")
    ResponseEntity<String> home() throws IOException {
        return answer(HTML, site.home());
    }

    /** Heißt nicht „news“, denn darunter steht die News-Website. */
    @GetMapping("/changelog")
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

    /** Adressen der anderen Websites, nur solange sie erreichbar sind. */
    @GetMapping("/links")
    Map<String, String> links() {
        return Subsites.KEYS.stream().filter(k -> sites.linked(k).isPresent()).collect(Collectors.toMap(k -> k, k -> sites.url(k).orElseThrow()));
    }

    /** Damit erkennt der Server, ob eine Adresse wirklich zu ihm führt. */
    @GetMapping("/mark")
    ResponseEntity<String> mark() {
        return answer(TEXT, sites.mark());
    }

    private static ResponseEntity<String> answer(MediaType type, String body) {
        return ResponseEntity.ok().contentType(type).cacheControl(CacheControl.noCache()).body(body);
    }
}
