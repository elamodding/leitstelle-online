package de.leitstellelive.forum;

import de.leitstellelive.site.Subsites;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Adresse des Forums für Links von außen. */
@Service
public class ForumSite {

    private final Subsites sites;

    ForumSite(Subsites sites) {
        this.sites = sites;
    }

    /** Vollständige Adresse einer Seite des Forums, leer, solange es nicht erreichbar ist. */
    public Optional<String> link(String path) {
        return sites.linked(Subsites.FORUM).map(u -> u + path);
    }

    Optional<String> address() {
        return sites.url(Subsites.FORUM);
    }
}
