package de.leitstellelive.site;

import de.leitstellelive.core.Json;
import de.leitstellelive.legal.LegalPages;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Seiten der Websites neben dem Spiel, wie sie Suchmaschinen und Vorschauen sehen: dieselbe Datei wie im Browser, aber schon mit Inhalt. Nginx reicht jeden
 * Pfad ihrer Adresse, zu dem es keine Datei gibt, hierher weiter.
 */
@Component
public class SubsitePages {

    /** @param status 404, wenn es die Seite nicht gibt, @param indexed ob Suchmaschinen genau diese Seite aufnehmen sollen */
    public record Shown(int status, String title, String description, String path, boolean indexed, String body, String picture) {

        public Shown(int status, String title, String description, String path, boolean indexed, String body) {
            this(status, title, description, path, indexed, body, null);
        }
    }

    /** @param changed letzte Änderung, {@code null} = unbekannt */
    public record Place(String path, Instant changed) {
    }

    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);
    private static final MediaType TEXT = new MediaType("text", "plain", StandardCharsets.UTF_8);
    private static final String APP = "<div id=\"app\"></div>";

    private final Subsites sites;
    private final LegalPages legal;
    private final Path web;

    SubsitePages(Subsites sites, LegalPages legal, @Value("${app.web-dir}") String web) {
        this.sites = sites;
        this.legal = legal;
        this.web = Path.of(web);
    }

    /** Adresse ohne Schrägstrich am Ende. */
    public Optional<String> address(String site) {
        return sites.url(site);
    }

    /** @param hidden Pfade, die Suchmaschinen nicht lesen sollen */
    public ResponseEntity<String> robots(String site, boolean indexed, String... hidden) {
        StringBuilder text = new StringBuilder("User-agent: *\nDisallow: /api/\nAllow: /api/v1/icons/\nAllow: /api/v1/news/web/bild/\n");
        for (String path : hidden) {
            text.append("Disallow: ").append(path).append('\n');
        }
        return reply(200, TEXT, text + (indexed ? sites.url(site).map(u -> "\nSitemap: " + u + "/sitemap.xml\n").orElse("") : ""));
    }

    public ResponseEntity<String> sitemap(String site, List<Place> places) {
        if (sites.url(site).isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        String address = Markup.escape(sites.url(site).get());
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        for (Place place : places) {
            xml.append("<url><loc>").append(address).append(Markup.escape(place.path)).append("</loc>")
                    .append(place.changed == null ? "" : "<lastmod>" + place.changed + "</lastmod>").append("</url>\n");
        }
        return reply(200, MediaType.APPLICATION_XML, xml.append("</urlset>\n").toString());
    }

    /**
     * @param site    Schlüssel der Website, so heißt auch ihre Datei
     * @param name    Name der Website
     * @param indexed ob Suchmaschinen die Website überhaupt aufnehmen dürfen
     */
    public ResponseEntity<String> answer(String site, String name, boolean indexed, Shown page) throws IOException {
        String head = PageHead.of(name, page.title, page.description, page.indexed && indexed, sites.url(site).orElse(null), page.path, page.picture);
        String html = Files.readString(web.resolve(site + ".html"), StandardCharsets.UTF_8).replaceFirst("<title>[^<]*</title>", Matcher.quoteReplacement(head
                // Wer die Seite im Browser öffnet, soll den Text nicht kurz aufblitzen sehen.
                + "<style>.vorab{max-width:960px;margin:0 auto;padding:32px 20px;opacity:0;animation:vorab 0s 1.5s forwards}@keyframes vorab{to{opacity:1}}</style>"));
        return reply(page.status, HTML, page.body.isEmpty() ? html : html.replace(APP, "<div id=\"app\"><div class=\"vorab\">" + page.body + legal.outsideHtml() + "</div></div>"));
    }

    /** Zum Abonnieren in einem Feedreader. */
    public ResponseEntity<String> feed(String xml) {
        return reply(200, new MediaType("application", "rss+xml", StandardCharsets.UTF_8), xml);
    }

    private static ResponseEntity<String> reply(int status, MediaType type, String body) {
        return ResponseEntity.status(status).contentType(type).cacheControl(CacheControl.noCache()).body(body);
    }

    public static String slug(String text) {
        String slug = text.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return slug.length() > 70 ? slug.substring(0, 70).replaceAll("-$", "") : slug;
    }

    public static String link(String path, String text) {
        return "<a href=\"" + Markup.escape(path) + "\">" + Markup.escape(text) + "</a>";
    }

    /** Pfad einer Seite in einer Liste mit mehreren. */
    public static String numbered(String path, int page) {
        return page > 1 ? path + "?seite=" + page : path;
    }

    /** Links zur vorigen und nächsten Seite, leer bei nur einer. */
    public static String pages(String path, int now, int count) {
        if (count < 2) {
            return "";
        }
        return "<p>" + (now > 1 ? link(numbered(path, now - 1), "Vorige Seite") + " " : "") + "Seite " + now + " von " + count
                + (now < count ? " " + link(numbered(path, now + 1), "Nächste Seite") : "") + "</p>\n";
    }

    /** Angaben für Suchmaschinen nach schema.org. */
    public static String data(Json json, Map<String, ?> data) {
        return "<script type=\"application/ld+json\">" + json.write(data).replace("<", "\\u003c") + "</script>\n";
    }
}
