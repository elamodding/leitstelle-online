package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.forum.ForumReader.Board;
import de.leitstellelive.forum.ForumReader.Post;
import de.leitstellelive.forum.ForumReader.Topic;
import de.leitstellelive.forum.ForumReader.TopicPage;
import de.leitstellelive.site.Markup;
import de.leitstellelive.site.PageHead;
import de.leitstellelive.site.SearchSite;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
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

    private static final MediaType HTML = new MediaType("text", "html", StandardCharsets.UTF_8);
    private static final MediaType TEXT = new MediaType("text", "plain", StandardCharsets.UTF_8);
    private static final String NAME = "Leitstelle-Live Forum";
    private static final String ABOUT = "Fragen, Ideen und Neuigkeiten rund um Leitstelle-Live, die kostenlose Einsatz-Simulation im Browser.";
    private static final String APP = "<div id=\"app\"></div>";
    private static final Pattern PAGE = Pattern.compile("/(bereich|thema)/(\\d{1,18})(?:-[^/]*)?/?");
    private static final int IN_SITEMAP = 5_000;

    /** @param status 404, wenn es die Seite nicht gibt */
    private record Page(int status, String title, String description, String path, boolean indexed, String body) {
    }

    private final ForumReader reader;
    private final ForumAccess access;
    private final ForumSite site;
    private final SearchSite game;
    private final Json json;
    private final Path file;

    ForumPages(ForumReader reader, ForumAccess access, ForumSite site, SearchSite game, Json json, @Value("${app.web-dir}") String web) {
        this.reader = reader;
        this.access = access;
        this.site = site;
        this.game = game;
        this.json = json;
        this.file = Path.of(web, "forum.html");
    }

    @GetMapping("/robots.txt")
    ResponseEntity<String> robots() {
        return answer(200, TEXT, "User-agent: *\nDisallow: /api/\nDisallow: /suche\nDisallow: /anmelden\n"
                + (open() ? site.address().map(u -> "\nSitemap: " + u + "/sitemap.xml\n").orElse("") : ""));
    }

    @GetMapping("/sitemap.xml")
    ResponseEntity<String> sitemap() {
        if (!open() || site.address().isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        String address = Markup.escape(site.address().get());
        StringBuilder xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n<url><loc>")
                .append(address).append("/</loc></url>\n");
        for (Board board : reader.home(null).boards()) {
            xml.append("<url><loc>").append(address).append(path("bereich", board.id(), board.name())).append("</loc></url>\n");
        }
        for (Topic topic : reader.newest(IN_SITEMAP)) {
            xml.append("<url><loc>").append(address).append(path("thema", topic.id(), topic.title())).append("</loc><lastmod>").append(topic.lastAt()).append("</lastmod></url>\n");
        }
        return answer(200, MediaType.APPLICATION_XML, xml.append("</urlset>\n").toString());
    }

    @GetMapping({"", "/**"})
    ResponseEntity<String> page(HttpServletRequest request, @RequestParam(name = "seite", defaultValue = "1") String number) throws IOException {
        String path = request.getServletPath().substring("/api/v1/site/forum".length());
        Page page = page(path.isEmpty() ? "/" : path, number.matches("\\d{1,6}") ? Integer.parseInt(number) : 1);
        String head = PageHead.of(NAME, page.title, page.description, page.indexed && open(), site.address().orElse(null), page.path);
        String html = Files.readString(file, StandardCharsets.UTF_8).replaceFirst("<title>[^<]*</title>", Matcher.quoteReplacement(head
                        // Wer die Seite im Browser öffnet, soll den Text nicht kurz aufblitzen sehen.
                        + "<style>.vorab{max-width:960px;margin:0 auto;padding:32px 20px;opacity:0;animation:vorab 0s 1.5s forwards}@keyframes vorab{to{opacity:1}}</style>"));
        return answer(page.status, HTML, page.body.isEmpty() ? html : html.replace(APP, "<div id=\"app\"><div class=\"vorab\">" + page.body + "</div></div>"));
    }

    /** Ob Suchmaschinen hier etwas aufnehmen dürfen. */
    private boolean open() {
        ForumAccess.Options options = access.options();
        return options.open() && options.guests() && game.content().indexed();
    }

    private Page page(String path, int number) {
        ForumAccess.Options options = access.options();
        boolean readable = options.open() && options.guests();
        Matcher matcher = PAGE.matcher(path);
        if (path.equals("/")) {
            return new Page(200, "Leitstelle-Live Forum: Fragen, Ideen und Austausch", ABOUT, "/", true, readable ? home() : "");
        }
        if (path.equals("/suche") || path.equals("/anmelden")) {
            return new Page(200, NAME, ABOUT, path, false, "");
        }
        if (matcher.matches()) {
            if (!readable) {
                return new Page(200, NAME, ABOUT, path, false, "");
            }
            try {
                long id = Long.parseLong(matcher.group(2));
                return matcher.group(1).equals("thema") ? topic(id, number) : board(id, number);
            } catch (ApiException e) {
                return new Page(404, "Nicht gefunden – " + NAME, ABOUT, path, false, "");
            }
        }
        return new Page(404, "Nicht gefunden – " + NAME, ABOUT, path, false, "");
    }

    private String home() {
        ForumReader.Home home = reader.home(null);
        StringBuilder html = new StringBuilder("<h1>Leitstelle-Live Forum</h1>\n<p>" + Markup.escape(ABOUT) + "</p>\n<h2>Bereiche</h2>\n<ul>\n");
        home.boards().forEach(b -> html.append("<li>").append(link(path("bereich", b.id(), b.name()), b.name())).append(' ').append(Markup.escape(b.description())).append("</li>\n"));
        return html.append("</ul>\n<h2>Neueste Beiträge</h2>\n").append(list(home.latest())).toString();
    }

    private Page board(long id, int number) {
        ForumReader.BoardPage page = reader.topics(id, number, null);
        String path = path("bereich", id, page.board().name());
        return new Page(200, page.board().name() + numbered(page.page()) + " – " + NAME, page.board().description().isEmpty() ? ABOUT : page.board().description(),
                path + query(page.page()), true, "<p>" + link("/", "Forum") + "</p>\n<h1>" + Markup.escape(page.board().name()) + "</h1>\n<p>"
                + Markup.escape(page.board().description()) + "</p>\n" + list(page.topics()) + pages(page.page(), page.pages(), n -> path + query(n)));
    }

    private Page topic(long id, int number) {
        TopicPage page = reader.topic(id, Math.max(1, number), null);
        Topic topic = page.topic();
        String path = path("thema", id, topic.title());
        StringBuilder html = new StringBuilder("<p>" + link("/", "Forum") + " › " + link(path("bereich", topic.boardId(), topic.board()), topic.board())
                + "</p>\n<h1>" + Markup.escape(topic.title()) + "</h1>\n");
        for (Post post : page.posts()) {
            html.append("<article><p><strong>").append(Markup.escape(post.author().name())).append("</strong>, <time datetime=\"").append(post.createdAt()).append("\">")
                    .append(post.createdAt().toString(), 0, 10).append("</time></p>\n")
                    .append(post.deleted() ? "<p>Dieser Beitrag wurde gelöscht.</p>\n" : Markup.html(post.text(), 3)).append("</article>\n");
        }
        html.append(pages(page.page(), page.pages(), n -> path + query(n))).append(data(page, path));
        String text = page.posts().isEmpty() ? "" : ForumReader.excerpt(page.posts().get(0).text().replaceAll("[#*_~`>|]", ""), "");
        return new Page(200, topic.title() + numbered(page.page()) + " – " + NAME, text.length() < 20 ? ABOUT : text, path + query(page.page()), true, html.toString());
    }

    /** Das Thema in der Form, die Suchmaschinen für Foren auswerten. */
    private String data(TopicPage page, String path) {
        String address = site.address().orElse("");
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
        return "<script type=\"application/ld+json\">" + json.write(topic).replace("<", "\\u003c") + "</script>\n";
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
        topics.forEach(t -> html.append("<li>").append(link(path("thema", t.id(), t.title()), t.title())).append(", ").append(Markup.escape(t.author().name())).append(", ")
                .append(t.replies()).append(t.replies() == 1 ? " Antwort" : " Antworten").append("</li>\n"));
        return html.append("</ul>\n").toString();
    }

    private static String pages(int now, int count, IntFunction<String> path) {
        if (count < 2) {
            return "";
        }
        return "<p>" + (now > 1 ? link(path.apply(now - 1), "Vorige Seite") + " " : "") + "Seite " + now + " von " + count
                + (now < count ? " " + link(path.apply(now + 1), "Nächste Seite") : "") + "</p>\n";
    }

    private static String numbered(int page) {
        return page > 1 ? ", Seite " + page : "";
    }

    private static String query(int page) {
        return page > 1 ? "?seite=" + page : "";
    }

    private static String link(String path, String text) {
        return "<a href=\"" + Markup.escape(path) + "\">" + Markup.escape(text) + "</a>";
    }

    /** Lesbarer Pfad. Es zählt nur die Zahl, der Rest darf sich ändern. */
    static String path(String kind, long id, String name) {
        String slug = name.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        return "/" + kind + "/" + id + (slug.isEmpty() ? "" : "-" + (slug.length() > 60 ? slug.substring(0, 60).replaceAll("-$", "") : slug));
    }

    private static ResponseEntity<String> answer(int status, MediaType type, String body) {
        return ResponseEntity.status(status).contentType(type).cacheControl(CacheControl.noCache()).body(body);
    }
}
