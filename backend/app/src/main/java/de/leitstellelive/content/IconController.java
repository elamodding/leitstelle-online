package de.leitstellelive.content;

import de.leitstellelive.core.ApiException;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Liefert hochgeladene Symbole aus. Eine Nummer steht immer für dasselbe Bild, der Browser darf es behalten. */
@RestController
class IconController {

    private final IconService icons;

    IconController(IconService icons) {
        this.icons = icons;
    }

    @GetMapping("/api/v1/icons/{id:\\d{1,18}}.png")
    ResponseEntity<byte[]> icon(@PathVariable long id) {
        byte[] png = icons.png(id).orElseThrow(() -> ApiException.notFound("Dieses Symbol gibt es nicht."));
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable()).body(png);
    }
}
