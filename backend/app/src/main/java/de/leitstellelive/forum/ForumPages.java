package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.forum.ForumReader.Board;
import de.leitstellelive.forum.ForumReader.Post;
import de.leitstellelive.forum.ForumReader.Topic;
import de.leitstellelive.forum.ForumReader.TopicPage;
import de.leitstellelive.site.Markup;
import de.leitstellelive.site.SearchSite;
import de.leitstellelive.site.SubsitePages;
import de.leitstellelive.site.SubsitePages.Place;
import de.leitstellelive.site.SubsitePages.Shown;
import de.leitstellelive.site.Subsites;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Das Forum, wie es Suchmaschinen und Vorschauen sehen: dieselbe Seite wie im Browser, aber schon mit Inhalt. Nginx reicht jeden Pfad der Forumsadresse, zu dem es
 * keine Datei gibt, hierher weiter. Ohne Zugang für Gäste bleibt die Seite leer.
 */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/site/forum")
class ForumPages {

    private static final String NAME = "Leitstelle-Live Forum";
    private static final String ABOUT = "Fragen, Ideen und Neuigkeiten rund um Leitstelle-Live, die kostenlose Einsatz-Simulation im Browser.";
    private static final Pattern PAGE = Pattern.compile("/(bereich|thema)/(\\d{1,18})(?:-[^/]*)?/?");
    private static final int IN_SITEMAP = 5_000;

    private final ForumReader reader;
    private final ForumAccess access;
    private final SubsitePages site;
    private final SearchSite game;
    private final Json json;

    ForumPages(ForumReader reader, ForumAccess access, SubsitePages site, SearchSite game, Json json) {
        this.reader = reader;
        this.access = access;
        this.site = site;
        this.game = game;
        this.json = json;
    }

    @GetMapping("/robots.txt")
    ResponseEntity<String> robots() {
        return site.robots(Subsites.FORUM, open(), "/suche", "/anmelden");
    }

    @GetMapping("/sitemap.xml")
    ResponseEntity<String> sitemap() {
        if (!open()) {
            return ResponseEntity.notFound().build();
        }
        List<Place> places = new ArrayList<>(List.of(new Place("/", null)));
        reader.home(null).boards().forEach(b -> places.add(new Place(path("bereich", b.id(), b.name()), null)));
        reader.newest(IN_SITEMAP).forEach(t -> places.add(new Place(path("thema", t.id(), t.title()), t.lastAt())));
        return site.sitemap(Subsites.FORUM, places);
    }

    @GetMapping({"", "/**"})
    ResponseEntity<String> page(HttpServletRequest request, @RequestParam(name = "seite", defaultValue = "1") String number) throws IOException {
        String path = request.getServletPath().substring("/api/v1/site/forum".length());
        return site.answer(Subsites.FORUM, NAME, open(), page(path.isEmpty() ? "/" : path, number.matches("\\d{1,6}") ? Integer.parseInt(number) : 1));
    }

    /** Ob Suchmaschinen hier etwas aufnehmen dürfen. */
    private boolean open() {
        ForumAccess.Options options = access.options();
        return options.open() && options.guests() && game.content().indexed();
    }

    private Shown page(String path, int number) {
        ForumAccess.Options options = access.options();
        boolean readable = options.open() && options.guests();
        Matcher matcher = PAGE.matcher(path);
        if (path.equals("/")) {
            return new Shown(200, "Leitstelle-Live Forum: Fragen, Ideen und Austausch", ABOUT, "/", true, readable ? home() : "");
        }
        if (path.equals("/suche") || path.equals("/anmelden")) {
            return new Shown(200, NAME, ABOUT, path, false, "");
        }
        if (matcher.matches()) {
            if (!readable) {
                return new Shown(200, NAME, ABOUT, path, false, "");
            }
            try {
                long id = Long.parseLong(matcher.group(2));
                return matcher.group(1).equals("thema") ? topic(id, number) : board(id, number);
            } catch (ApiException e) {
                return new Shown(404, "Nicht gefunden – " + NAME, ABOUT, path, false, "");
            }
        }
        return new Shown(404, "Nicht gefunden – " + NAME, ABOUT, path, false, "");
    }

    private String home() {
        ForumReader.Home home = reader.home(null);
        StringBuilder html = new StringBuilder("<h1>Leitstelle-Live Forum</h1>\n<p>" + Markup.escape(ABOUT) + "</p>\n<h2>Bereiche</h2>\n<ul>\n");
        home.boards().forEach(b -> html.append("<li>").append(SubsitePages.link(path("bereich", b.id(), b.name()), b.name())).append(' ').append(Markup.escape(b.description())).append("</li>\n"));
        return html.append("</ul>\n<h2>Neueste Beiträge</h2>\n").append(list(home.latest())).toString();
    }

    private Shown board(long id, int number) {
        ForumReader.BoardPage page = reader.topics(id, number, null);
        String path = path("bereich", id, page.board().name());
        return new Shown(200, page.board().name() + numbered(page.page()) + " – " + NAME, page.board().description().isEmpty() ? ABOUT : page.board().description(),
                SubsitePages.numbered(path, page.page()), true, "<p>" + SubsitePages.link("/", "Forum") + "</p>\n<h1>" + Markup.escape(page.board().name()) + "</h1>\n<p>"
                + Markup.escape(page.board().description()) + "</p>\n" + list(page.topics()) + SubsitePages.pages(path, page.page(), page.pages()));
    }

    private Shown topic(long id, int number) {
        TopicPage page = reader.topic(id, Math.max(1, number), null);
        Topic topic = page.topic();
        String path = path("thema", id, topic.title());
        StringBuilder html = new StringBuilder("<p>" + SubsitePages.link("/", "Forum") + " › " + SubsitePages.link(path("bereich", topic.boardId(), topic.board()), topic.board())
                + "</p>\n<h1>" + Markup.escape(topic.title()) + "</h1>\n");
        for (Post post : page.posts()) {
            html.append("<article><p><strong>").append(Markup.escape(post.author().name())).append("</strong>, <time datetime=\"").append(post.createdAt()).append("\">")
                    .append(post.createdAt().toString(), 0, 10).append("</time></p>\n")
                    .append(post.deleted() ? "<p>Dieser Beitrag wurde gelöscht.</p>\n" : Markup.html(post.text(), 3)).append("</article>\n");
        }
        html.append(SubsitePages.pages(path, page.page(), page.pages())).append(data(page, path));
        String text = page.posts().isEmpty() ? "" : ForumReader.excerpt(page.posts().get(0).text().replaceAll("[#*_~`>|]", ""), "");
        return new Shown(200, topic.title() + numbered(page.page()) + " – " + NAME, text.length() < 20 ? ABOUT : text, SubsitePages.numbered(path, page.page()), true, html.toString());
    }

    /** Das Thema in der Form, die Suchmaschinen für Foren auswerten. */
    private String data(TopicPage page, String path) {
        String address = site.address(Subsites.FORUM).orElse("");
        List<Map<String, Object>> answers = page.posts().stream().filter(p -> !p.deleted() && !p.opening()).map(this::item).toList();
        Map<String, Object> topic = page.posts().stream().filter(p -> p.opening() && !p.deleted()).findFirst().map(this::item).orElseGet(LinkedHashMap::new);
        topic.put("@context", "https://schema.org");
        topic.put("@type", "DiscussionForumPosting");
        topic.put("headline", page.topic().title());
        topic.put("url", address + path);
        topic.putIfAbsent("datePublished", page.topic().createdAt().toString());
        topic.putIfAbsent("author", Map.of("@type", "Person", "name", page.topic().author().name()));
        topic.put("interactionStatistic", Map.of("@type", "InteractionCounter", "interactionType", "https://schema.org/CommentAction", "userInteractionCount", page.topic().replies()));
        topic.put("comment", answers);
        return SubsitePages.data(json, topic);
    }

    private Map<String, Object> item(Post post) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("@type", "Comment");
        item.put("text", post.text());
        item.put("datePublished", post.createdAt().toString());
        item.put("author", Map.of("@type", "Person", "name", post.author().name()));
        return item;
    }

    private static String list(List<Topic> topics) {
        StringBuilder html = new StringBuilder("<ul>\n");
        topics.forEach(t -> html.append("<li>").append(SubsitePages.link(path("thema", t.id(), t.title()), t.title())).append(", ").append(Markup.escape(t.author().name())).append(", ")
                .append(t.replies()).append(t.replies() == 1 ? " Antwort" : " Antworten").append("</li>\n"));
        return html.append("</ul>\n").toString();
    }

    private static String numbered(int page) {
        return page > 1 ? ", Seite " + page : "";
    }

    /** Lesbarer Pfad. Es zählt nur die Zahl, der Rest darf sich ändern. */
    static String path(String kind, long id, String name) {
        String slug = name.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        return "/" + kind + "/" + id + (slug.isEmpty() ? "" : "-" + (slug.length() > 60 ? slug.substring(0, 60).replaceAll("-$", "") : slug));
    }
}
