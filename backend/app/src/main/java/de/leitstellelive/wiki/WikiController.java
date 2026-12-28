package de.leitstellelive.wiki;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.wiki.WikiReader.Filter;
import de.leitstellelive.wiki.WikiReader.Hits;
import de.leitstellelive.wiki.WikiReader.Info;
import de.leitstellelive.wiki.WikiReader.Listing;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Das Wiki für alle, ohne Anmeldung. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/wiki")
class WikiController {

    /** Großzügig für alle, die blättern und tippen. Es bremst nur Programme, die den Server beschäftigen. */
    private static final int PER_MINUTE = 240;

    private final WikiReader reader;
    private final RateLimiter limiter;

    WikiController(WikiReader reader, RateLimiter limiter) {
        this.reader = reader;
        this.limiter = limiter;
    }

    @GetMapping
    Info info() {
        return reader.info();
    }

    @GetMapping("/suche")
    List<Hits> search(@RequestParam(defaultValue = "") String q, HttpServletRequest request) {
        open();
        limit(request);
        return reader.search(q);
    }

    @GetMapping("/{section}")
    Listing list(@PathVariable String section, @RequestParam(required = false) String org, @RequestParam(required = false) String gruppe, @RequestParam(required = false) String art,
                 @RequestParam(required = false) String q, @RequestParam(required = false) Integer sort, @RequestParam(defaultValue = "false") boolean ab, @RequestParam(defaultValue = "1") int seite, HttpServletRequest request) {
        open();
        limit(request);
        return reader.list(section, new Filter(org, gruppe, art, q, sort, ab, seite));
    }

    @GetMapping("/{section}/{key}")
    Wiki.Page page(@PathVariable String section, @PathVariable String key) {
        open();
        return reader.page(section, key);
    }

    private void limit(HttpServletRequest request) {
        limiter.check("wiki:" + RateLimiter.network(request.getRemoteAddr()), PER_MINUTE, Duration.ofMinutes(1));
    }

    private void open() {
        if (!reader.options().open()) {
            throw ApiException.forbidden("Das Wiki ist zurzeit geschlossen.");
        }
    }
}
