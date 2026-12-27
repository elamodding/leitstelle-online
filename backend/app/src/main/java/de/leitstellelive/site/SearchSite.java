package de.leitstellelive.site;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.system.Changelog;
import de.leitstellelive.users.SiteAddress;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Was Suchmaschinen und Vorschauen vom Spiel sehen: Startseite mit Text, Neuigkeiten, Sitemap und robots.txt. */
@Component
public class SearchSite {

    public static final String NEWS = "/neuigkeiten";
    private static final String PICTURE = "/vorschau.png";
    private static final String APP = "<div id=\"app\"></div>";
    /** So viele Versionen stehen unter Neuigkeiten. */
    private static final int VERSIONS = 15;

    /**
     * @param text     Beschreibung auf der Anmeldeseite, mit einfachen Formatierungen
     * @param code     Bestätigung der Google Search Console, leer ohne
     * @param indexed  Suchmaschinen dürfen die Seite aufnehmen
     */
    public record Content(String title, String description, String text, String code, boolean indexed) {
    }

    private final GameSettings settings;
    private final SiteAddress address;
    private final Json json;
    private final Path index;

    SearchSite(GameSettings settings, SiteAddress address, Json json, @Value("${app.web-dir}") String web) {
        this.settings = settings;
        this.address = address;
        this.json = json;
        this.index = Path.of(web, "index.html");
    }

    public Content content() {
        return new Content(settings.get("site.title").asText(), settings.get("site.description").asText(), settings.get("site.text").asText(),
                settings.get("site.code").asText(), settings.getBoolean("site.indexed"));
    }

    public void save(Content content) {
        settings.set("site.title", content.title);
        settings.set("site.description", content.description);
        settings.set("site.text", content.text);
        settings.set("site.code", content.code);
        settings.set("site.indexed", content.indexed);
    }

    /** Adresse des Spiels ohne Schrägstrich am Ende. */
    public Optional<String> url() {
        return address.known().map(u -> u.replaceAll("/+$", ""));
    }

    /** Die ausgelieferte Startseite, ergänzt um alles für Suchmaschinen. Jedes Mal frisch gelesen, denn ein Update tauscht sie aus. */
    String home() throws IOException {
        Content content = content();
        String page = Files.readString(index, StandardCharsets.UTF_8);
        String body = "<div id=\"app\"><div class=\"vorab\"><h1>" + Markup.escape(content.title) + "</h1>\n" + Markup.html(content.text, 2)
                + "<p><a href=\"" + NEWS + "\">Neuigkeiten</a></p></div></div>";
        return page.replaceFirst("<title>[^<]*</title>", Matcher.quoteReplacement(head(content, content.title, content.description, "/")
                        // Wer schon spielt, soll den Text nicht kurz aufblitzen sehen.
                        + "<style>.vorab{max-width:720px;margin:0 auto;padding:32px 20px;opacity:0;animation:vorab 0s 1.5s forwards}@keyframes vorab{to{opacity:1}}</style>"
                        + data(content)))
                .replace(APP, body);
    }

    String news() {
        Content content = content();
        List<Changelog.Section> sections = Changelog.read();
        StringBuilder text = new StringBuilder();
        for (Changelog.Section section : sections.subList(0, Math.min(VERSIONS, sections.size()))) {
            text.append("<section><h2>Version ").append(Markup.escape(section.version())).append("</h2>\n").append(Markup.html(section.text(), 3)).append("</section>\n");
        }
        return """
                <!doctype html>
                <html lang="de">
                <head>
                <meta charset="utf-8" />
                <meta name="viewport" content="width=device-width, initial-scale=1" />
                <meta name="color-scheme" content="dark" />
                <link rel="icon" type="image/svg+xml" href="/favicon.svg" />
                %s
                <style>
                body { margin: 0; background: #0d0d0d; color: #e8e6e3; font: 16px/1.6 Barlow, 'Segoe UI', Roboto, Arial, sans-serif; }
                main { max-width: 760px; margin: 0 auto; padding: 32px 20px 64px; }
                h1, h2, h3, h4 { line-height: 1.25; }
                section { border-top: 1px solid #333; margin-top: 32px; }
                a { color: #fff; }
                .start { display: inline-block; background: #e3121b; border-radius: 4px; padding: 10px 18px; font-weight: 600; text-decoration: none; }
                li { margin: 4px 0; }
                </style>
                </head>
                <body><main>
                <h1>Neuigkeiten bei Leitstelle-Live</h1>
                <p>%s</p>
                <p><a class="start" href="/">Zum Spiel</a></p>
                %s</main></body>
                </html>
                """.formatted(head(content, "Neuigkeiten und Updates bei Leitstelle-Live", "Alle Neuerungen im Browserspiel Leitstelle-Live, Version für Version erklärt.", NEWS),
                Markup.escape(content.description), text);
    }

    String robots() {
        // Eine gesperrte Seite dürfte Google nicht lesen und sähe dann auch „noindex“ nicht. Deshalb bleibt sie lesbar.
        return "User-agent: *\nDisallow: /admin\nDisallow: /api/\n" + url().filter(u -> content().indexed).map(u -> "\nSitemap: " + u + "/sitemap.xml\n").orElse("");
    }

    Optional<String> sitemap() {
        return url().filter(u -> content().indexed).map(u -> "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n"
                + "<url><loc>" + Markup.escape(u) + "/</loc></url>\n<url><loc>" + Markup.escape(u + NEWS) + "</loc></url>\n</urlset>\n");
    }

    private String head(Content content, String title, String description, String path) {
        StringBuilder head = new StringBuilder("<title>" + Markup.escape(title) + "</title>\n");
        meta(head, "name", "description", description);
        meta(head, "name", "robots", content.indexed ? "index, follow, max-image-preview:large" : "noindex");
        if (!content.code.isEmpty()) {
            meta(head, "name", "google-site-verification", content.code);
        }
        meta(head, "property", "og:type", "website");
        meta(head, "property", "og:site_name", "Leitstelle-Live");
        meta(head, "property", "og:locale", "de_DE");
        meta(head, "property", "og:title", title);
        meta(head, "property", "og:description", description);
        meta(head, "name", "twitter:card", "summary_large_image");
        url().ifPresent(u -> {
            head.append("<link rel=\"canonical\" href=\"").append(Markup.escape(u + path)).append("\" />\n");
            meta(head, "property", "og:url", u + path);
            meta(head, "property", "og:image", u + PICTURE);
            meta(head, "property", "og:image:width", "1200");
            meta(head, "property", "og:image:height", "630");
        });
        return head.toString();
    }

    private static void meta(StringBuilder head, String kind, String name, String value) {
        head.append("<meta ").append(kind).append("=\"").append(name).append("\" content=\"").append(Markup.escape(value)).append("\" />\n");
    }

    /** Angaben zum Spiel in der Form, die Suchmaschinen auswerten. */
    private String data(Content content) {
        Map<String, Object> game = new LinkedHashMap<>();
        game.put("@context", "https://schema.org");
        game.put("@type", List.of("VideoGame", "WebApplication"));
        game.put("name", "Leitstelle-Live");
        game.put("description", content.description);
        game.put("inLanguage", "de");
        game.put("genre", "Simulation");
        game.put("playMode", "MultiPlayer");
        game.put("applicationCategory", "GameApplication");
        game.put("operatingSystem", "Browser");
        game.put("offers", Map.of("@type", "Offer", "price", "0", "priceCurrency", "EUR"));
        url().ifPresent(u -> {
            game.put("url", u + "/");
            game.put("image", u + PICTURE);
        });
        return "<script type=\"application/ld+json\">" + json.write(game).replace("<", "\\u003c") + "</script>\n";
    }
}
