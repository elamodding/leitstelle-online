package de.leitstellelive.press;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.news.NewsService;
import de.leitstellelive.press.PressReader.Info;
import de.leitstellelive.press.PressReader.Listing;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Die News-Website für alle, ohne Anmeldung. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/news/web")
class PressController {

    private final PressReader reader;

    PressController(PressReader reader) {
        this.reader = reader;
    }

    @GetMapping
    Info info() {
        return reader.info();
    }

    @GetMapping("/liste")
    Listing list(@RequestParam(required = false) String art, @RequestParam(defaultValue = "1") int seite) {
        open();
        return reader.list(art, seite);
    }

    @GetMapping("/{kind}/{key}")
    Press.Page page(@PathVariable String kind, @PathVariable String key) {
        open();
        return reader.page(kind, key);
    }

    /** Die Adresse trägt den Stand des Bilds, ein neues hat also eine andere. */
    @GetMapping("/bild/{id}")
    ResponseEntity<byte[]> picture(@PathVariable long id) {
        open();
        NewsService.Picture picture = reader.picture(id).orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht."));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(picture.mediaType())).cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate()).body(picture.data());
    }

    private void open() {
        if (!reader.open()) {
            throw ApiException.forbidden("Die News-Seite ist zurzeit geschlossen.");
        }
    }
}
