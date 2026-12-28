package de.leitstellelive.wiki;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.site.Markup;
import de.leitstellelive.site.SearchSite;
import de.leitstellelive.site.SubsitePages;
import de.leitstellelive.site.SubsitePages.Shown;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.wiki.Wiki.Entry;
import de.leitstellelive.wiki.Wiki.Page;
import de.leitstellelive.wiki.Wiki.Section;
import de.leitstellelive.wiki.WikiReader.Filter;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Das Wiki, wie es Suchmaschinen und Vorschauen sehen: dieselbe Seite wie im Browser, aber schon mit Inhalt. */
@RestController
@ConditionalOnWebApplication
@RequestMapping(WikiSite.PATH)
class WikiSite {

    static final String PATH = "/api/v1/site/wiki";
    private static final String NAME = "Leitstelle-Live Wiki";
    private static final String ABOUT = "Alle Fahrzeuge, Gebäude, Lehrgänge und Einsätze aus Leitstelle-Live mit Preisen, Bedarf und Anleitungen, immer auf dem Stand des Spiels.";

    private final WikiReader reader;
    private final WikiIndex index;
    private final SubsitePages site;
    private final SearchSite game;
    private final Json json;

    WikiSite(WikiReader reader, WikiIndex index, SubsitePages site, SearchSite game, Json json) {
        this.reader = reader;
        this.index = index;
        this.site = site;
        this.game = game;
        this.json = json;
    }

    private boolean indexed() {
        return reader.options().open() && game.content().indexed();
    }

    @GetMapping("/robots.txt")
    ResponseEntity<String> robots() {
        return site.robots(Subsites.WIKI, indexed(), "/suche");
    }

    @GetMapping("/sitemap.xml")
    ResponseEntity<String> sitemap() {
        if (!indexed()) {
            return ResponseEntity.notFound().build();
        }
        List<SubsitePages.Place> places = new ArrayList<>(List.of(new SubsitePages.Place("/", null)));
        for (Section section : Section.values()) {
            places.add(new SubsitePages.Place("/" + section.key, null));
            index.now().of(section).forEach(e -> places.add(new SubsitePages.Place(e.path(), null)));
        }
        return site.sitemap(Subsites.WIKI, places);
    }

    @GetMapping({"", "/**"})
    ResponseEntity<String> page(HttpServletRequest request, @RequestParam(name = "seite", defaultValue = "1") String number) throws IOException {
        String path = request.getServletPath().substring(PATH.length());
        return site.answer(Subsites.WIKI, NAME, indexed(), show(path.isEmpty() ? "/" : path, number.matches("\\d{1,4}") ? Integer.parseInt(number) : 1));
    }

    private Shown show(String path, int number) {
        boolean open = reader.options().open();
        if (path.equals("/")) {
            return new Shown(200, "Leitstelle-Live Wiki: Fahrzeuge, Einsätze und Anleitungen", ABOUT, "/", true, open ? home() : "");
        }
        if (path.equals("/suche") || !open) {
            return new Shown(200, NAME, ABOUT, path, false, "");
        }
        String[] parts = path.substring(1).split("/", -1);
        Section section = Section.of(parts[0]);
        try {
            if (section != null && (parts.length == 1 || parts.length == 2 && parts[1].isEmpty())) {
                return list(section, number);
            }
            if (section != null && parts.length == 2) {
                return entry(section, reader.page(parts[0], parts[1]));
            }
        } catch (ApiException e) {
            // Dieselbe Antwort wie bei einem Pfad, den es nie gab.
        }
        return new Shown(404, "Nicht gefunden – " + NAME, ABOUT, path, false, "");
    }

    private String home() {
        StringBuilder html = new StringBuilder("<h1>Leitstelle-Live Wiki</h1>\n<p>" + ABOUT + "</p>\n<ul>\n");
        reader.info().sections().forEach(s -> html.append("<li>").append(SubsitePages.link("/" + s.key(), s.title())).append(' ').append(Markup.escape(s.about())).append("</li>\n"));
        html.append("</ul>\n<h2>Anleitungen</h2>\n");
        entries(html, index.now().of(Section.GUIDES));
        return html.toString();
    }

    private Shown list(Section section, int number) {
        WikiReader.Listing list = reader.list(section.key, new Filter(null, null, null, null, null, false, number));
        String path = "/" + section.key;
        StringBuilder html = new StringBuilder("<p>" + SubsitePages.link("/", "Wiki") + "</p>\n<h1>" + Markup.escape(section.title) + "</h1>\n<p>" + Markup.escape(section.about) + "</p>\n");
        entries(html, list.entries());
        html.append(SubsitePages.pages(path, list.page(), list.pages()));
        return new Shown(200, section.title + (list.page() > 1 ? ", Seite " + list.page() : "") + " – " + NAME, section.about, SubsitePages.numbered(path, list.page()), true, html.toString());
    }

    private static void entries(StringBuilder html, List<Entry> entries) {
        html.append("<ul>\n");
        entries.forEach(e -> html.append("<li>").append(SubsitePages.link(e.path(), e.title())).append(e.name().isEmpty() ? "" : " " + Markup.escape(e.name())).append("</li>\n"));
        html.append("</ul>\n");
    }

    private Shown entry(Section section, Page page) {
        String full = page.name().isEmpty() ? page.title() : page.title() + ": " + page.name();
        StringBuilder html = new StringBuilder("<p>" + SubsitePages.link("/", "Wiki") + " › " + SubsitePages.link("/" + section.key, section.title) + "</p>\n<h1>" + Markup.escape(full) + "</h1>\n")
                .append(Markup.html(page.text(), 2));
        if (!page.facts().isEmpty()) {
            html.append("<dl>\n");
            page.facts().forEach(f -> html.append("<dt>").append(Markup.escape(f.label())).append("</dt><dd>").append(linked(f.path(), f.value())).append("</dd>\n"));
            html.append("</dl>\n");
        }
        page.notes().forEach(n -> html.append("<h2>").append(Markup.escape(n.title())).append("</h2>\n").append(Markup.html(n.text(), 3)));
        for (Wiki.Block block : page.blocks()) {
            html.append("<h2>").append(Markup.escape(block.title())).append("</h2>\n").append(block.text() == null ? "" : "<p>" + Markup.escape(block.text()) + "</p>\n").append("<ul>\n");
            block.items().forEach(i -> html.append("<li>").append(linked(i.path(), i.text())).append(i.links().isEmpty() ? "" : ": " + i.links().stream().map(l -> linked(l.path(), l.text())).collect(Collectors.joining(", ")))
                    .append(i.note() == null || i.note().isEmpty() ? "" : " " + Markup.escape(i.note())).append("</li>\n"));
            html.append("</ul>\n");
        }
        html.append(crumbs(section, page));
        return new Shown(200, full + " (" + section.one + ") – " + NAME, about(section, page), page.path(), true, html.toString());
    }

    /** Verweise mit Filter sind nur für Menschen, Suchmaschinen fänden darüber zu viele fast gleiche Seiten. */
    private static String linked(String path, String text) {
        return path == null || path.contains("?") ? Markup.escape(text) : SubsitePages.link(path, text);
    }

    private static String about(Section section, Page page) {
        String text = page.text().replaceAll("[#*_~`>|]", "").replaceAll("\\s+", " ").strip();
        if (text.length() < 40) {
            text = (text + " " + section.one + " in Leitstelle-Live. " + page.facts().stream().limit(4).map(f -> f.label() + ": " + f.value()).collect(Collectors.joining(". ")) + ".").strip();
        }
        return text.length() > 160 ? text.substring(0, 157).replaceAll("\\s+\\S*$", "") + " …" : text;
    }

    private String crumbs(Section section, Page page) {
        String address = site.address(Subsites.WIKI).orElse("");
        List<Map<String, Object>> steps = new ArrayList<>();
        for (String[] step : new String[][] {{"Wiki", "/"}, {section.title, "/" + section.key}, {page.title(), page.path()}}) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("@type", "ListItem");
            item.put("position", steps.size() + 1);
            item.put("name", step[0]);
            item.put("item", address + step[1]);
            steps.add(item);
        }
        return SubsitePages.data(json, Map.of("@context", "https://schema.org", "@type", "BreadcrumbList", "itemListElement", steps));
    }
}
