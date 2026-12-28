package de.leitstellelive.press;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.press.Press.Entry;
import de.leitstellelive.press.Press.Kind;
import de.leitstellelive.press.Press.Page;
import de.leitstellelive.press.Press.Story;
import de.leitstellelive.site.Markup;
import de.leitstellelive.site.SearchSite;
import de.leitstellelive.site.SubsitePages;
import de.leitstellelive.site.SubsitePages.Place;
import de.leitstellelive.site.SubsitePages.Shown;
import de.leitstellelive.site.Subsites;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Die News-Website, wie sie Suchmaschinen und Vorschauen sehen, dazu der Feed zum Abonnieren. */
@RestController
@ConditionalOnWebApplication
@RequestMapping(PressSite.PATH)
class PressSite {

    static final String PATH = "/api/v1/site/news";
    private static final String NAME = "Leitstelle-Live News";
    private static final String ABOUT = "Updates, Events und Ankündigungen zu Leitstelle-Live, der kostenlosen Einsatz-Simulation im Browser.";
    private static final int IN_FEED = 30;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMANY).withZone(ZoneId.of("Europe/Berlin"));

    private final PressReader reader;
    private final SubsitePages site;
    private final SearchSite game;
    private final Json json;

    PressSite(PressReader reader, SubsitePages site, SearchSite game, Json json) {
        this.reader = reader;
        this.site = site;
        this.game = game;
        this.json = json;
    }

    private boolean indexed() {
        return reader.open() && game.content().indexed();
    }

    @GetMapping("/robots.txt")
    ResponseEntity<String> robots() {
        return site.robots(Subsites.NEWS, indexed());
    }

    @GetMapping("/sitemap.xml")
    ResponseEntity<String> sitemap() {
        if (!indexed()) {
            return ResponseEntity.notFound().build();
        }
        List<Place> places = new ArrayList<>(List.of(new Place("/", null)));
        for (Kind kind : Kind.values()) {
            places.add(new Place("/" + kind.key, null));
        }
        Instant now = Instant.now();
        reader.stories().forEach(s -> places.add(new Place(s.entry().path(), s.changedAt() != null ? s.changedAt() : s.entry().at() == null || s.entry().at().isAfter(now) ? null : s.entry().at())));
        return site.sitemap(Subsites.NEWS, places);
    }

    /** Neueste Meldungen als RSS. */
    @GetMapping("/feed.xml")
    ResponseEntity<String> feed() {
        String address = site.address(Subsites.NEWS).orElse(null);
        if (address == null || !reader.open()) {
            return ResponseEntity.notFound().build();
        }
        String root = Markup.escape(address);
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<rss version=\"2.0\" xmlns:atom=\"http://www.w3.org/2005/Atom\"><channel>\n<title>" + NAME + "</title>\n<link>" + root
                + "/</link>\n<description>" + ABOUT + "</description>\n<language>de</language>\n<atom:link href=\"" + root + "/feed.xml\" rel=\"self\" type=\"application/rss+xml\" />\n");
        for (Story story : reader.stories().stream().limit(IN_FEED).toList()) {
            Entry entry = story.entry();
            String link = root + Markup.escape(entry.path());
            xml.append("<item><title>").append(safe(entry.title())).append("</title><link>").append(link).append("</link><guid isPermaLink=\"false\">").append(Markup.escape(id(entry))).append("</guid>")
                    .append("<category>").append(entry.kind().one).append("</category>")
                    .append(entry.at() == null || entry.at().isAfter(Instant.now()) ? "" : "<pubDate>" + DateTimeFormatter.RFC_1123_DATE_TIME.format(entry.at().atOffset(ZoneOffset.UTC)) + "</pubDate>")
                    .append("<description>").append(safe(entry.teaser())).append("</description></item>\n");
        }
        return site.feed(xml.append("</channel></rss>\n").toString());
    }

    /** Bleibt gleich, auch wenn das Team den Titel ändert. */
    private static String id(Entry entry) {
        return entry.kind() == Kind.UPDATE ? entry.path() : entry.path().replaceFirst("-.*", "");
    }

    /** Steuerzeichen aus einem eingefügten Text machten den ganzen Feed unlesbar. */
    private static String safe(String text) {
        return Markup.escape(text.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\uFFFE\\uFFFF]", ""));
    }

    @GetMapping({"", "/**"})
    ResponseEntity<String> page(HttpServletRequest request, @RequestParam(name = "seite", defaultValue = "1") String number) throws IOException {
        String path = request.getServletPath().substring(PATH.length());
        return site.answer(Subsites.NEWS, NAME, indexed(), show(path.isEmpty() ? "/" : path, number.matches("\\d{1,4}") ? Integer.parseInt(number) : 1));
    }

    private Shown show(String path, int number) {
        if (!reader.open()) {
            return new Shown(200, NAME, ABOUT, path, false, "");
        }
        String[] parts = path.substring(1).replaceFirst("/$", "").split("/", -1);
        try {
            if (path.equals("/") || parts.length == 1 && Kind.of(parts[0]) != null) {
                return list(path.equals("/") ? null : Kind.of(parts[0]), number);
            }
            if (parts.length == 2 && Kind.of(parts[0]) != null) {
                return story(reader.page(parts[0], parts[1]));
            }
        } catch (ApiException e) {
            // Dieselbe Antwort wie bei einem Pfad, den es nie gab.
        }
        return new Shown(404, "Nicht gefunden – " + NAME, ABOUT, path, false, "");
    }

    private Shown list(Kind kind, int number) {
        PressReader.Listing list = reader.list(kind == null ? null : kind.key, number);
        String path = kind == null ? "/" : "/" + kind.key;
        String title = kind == null ? NAME : kind.title + " – " + NAME;
        StringBuilder html = new StringBuilder(kind == null ? "<h1>" + NAME + "</h1>\n<p>" + ABOUT + "</p>\n<p>" : "<p>" + SubsitePages.link("/", "News") + "</p>\n<h1>" + kind.title + "</h1>\n<p>" + kind.about + "</p>\n<p>");
        for (Kind k : Kind.values()) {
            html.append(SubsitePages.link("/" + k.key, k.title)).append(' ');
        }
        html.append("</p>\n<ul>\n");
        list.entries().forEach(e -> html.append("<li><h2>").append(SubsitePages.link(e.path(), e.title())).append("</h2><p>").append(e.at() == null ? "" : DAY.format(e.at()) + ". ").append(Markup.escape(e.teaser())).append("</p></li>\n"));
        html.append("</ul>\n").append(SubsitePages.pages(path, list.page(), list.pages()));
        return new Shown(200, list.page() > 1 ? title + ", Seite " + list.page() : title, kind == null ? ABOUT : kind.about, SubsitePages.numbered(path, list.page()), true, html.toString());
    }

    private Shown story(Page page) {
        Entry entry = page.entry();
        StringBuilder html = new StringBuilder("<p>" + SubsitePages.link("/", "News") + " › " + SubsitePages.link("/" + entry.kind().key, entry.kind().title) + "</p>\n<h1>" + Markup.escape(entry.title()) + "</h1>\n");
        if (entry.at() != null) {
            html.append("<p>").append(DAY.format(entry.at())).append(entry.until() == null ? "" : " bis " + DAY.format(entry.until())).append("</p>\n");
        }
        if (entry.image() != null) {
            html.append("<img src=\"").append(Markup.escape(entry.image())).append("\" alt=\"\" />\n");
        }
        html.append(Markup.html(page.text(), 2));
        if (!page.facts().isEmpty()) {
            html.append("<ul>\n");
            page.facts().forEach(f -> html.append("<li>").append(Markup.escape(f)).append("</li>\n"));
            html.append("</ul>\n");
        }
        for (Press.Neighbor near : new Press.Neighbor[] {page.newer(), page.older()}) {
            html.append(near == null ? "" : "<p>" + SubsitePages.link(near.path(), near.title()) + "</p>\n");
        }
        String about = entry.teaser().length() > 160 ? entry.teaser().substring(0, 157).replaceAll("\\s+\\S*$", "") + " …" : entry.teaser();
        return new Shown(200, entry.title() + " – " + NAME, about.isEmpty() ? ABOUT : about, entry.path(), true, html + data(page), entry.image());
    }

    private String data(Page page) {
        Entry entry = page.entry();
        String address = site.address(Subsites.NEWS).orElse("");
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("@context", "https://schema.org");
        // Google versteht unter „Event“ Treffen zu einer festen Zeit, ein Bonuswochenende ist keins.
        data.put("@type", "NewsArticle");
        data.put("headline", entry.title());
        data.put("description", entry.teaser());
        data.put("mainEntityOfPage", address + entry.path());
        if (entry.at() != null && !entry.at().isAfter(Instant.now())) {
            data.put("datePublished", entry.at().toString());
            data.put("dateModified", (page.changedAt() == null ? entry.at() : page.changedAt()).toString());
        }
        if (entry.image() != null) {
            data.put("image", address + entry.image());
        }
        data.put("author", page.author() == null ? Map.of("@type", "Organization", "name", "Leitstelle-Live") : Map.of("@type", "Person", "name", page.author()));
        return SubsitePages.data(json, data);
    }
}
