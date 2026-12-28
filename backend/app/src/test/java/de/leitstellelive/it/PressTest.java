package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.system.Changelog;
import de.leitstellelive.users.Role;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@DirtiesContext
class PressTest extends AdminFixtures {

    private static final String WEB = "/api/v1/news/web";
    private static final String NEWS = ADMIN + "/communication/news/";
    private static final String MANAGE = ADMIN + "/news-site";
    private static final String SITE = "https://news.example.org";

    @Autowired
    ApplicationEventPublisher changed;

    @DynamicPropertySource
    static void web(DynamicPropertyRegistry registry) throws IOException {
        Path web = Files.createTempDirectory("web");
        Files.writeString(web.resolve("index.html"), "<head><title>x</title></head><body><div id=\"app\"></div></body>");
        Files.writeString(web.resolve("news.html"), "<head><title>News</title></head><body><div id=\"app\"></div></body>");
        registry.add("app.web-dir", web::toString);
    }

    @BeforeEach
    void empty() {
        db.sql("DELETE FROM news").update();
        db.sql("DELETE FROM events").update();
        settings.set("newsSite.open", true);
        settings.set("sites.news.address", "");
        settings.set("sites.news.shown", "AUTO");
        changed.publishEvent(new WorldChanged());
    }

    @AfterEach
    void reset() {
        empty();
    }

    private JsonNode web(String path) {
        Response response = new Client().get(WEB + path);
        ok(response);
        return response.body();
    }

    private HttpResponse<byte[]> raw(String path) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private String page(String path) throws Exception {
        return new String(raw("/api/v1/site/news" + path).body(), StandardCharsets.UTF_8);
    }

    private long article(Client owner, long id, String title, String text, boolean published, boolean onSite, boolean pinned) {
        Response saved = owner.send("PUT", NEWS + id, Map.of("title", title, "text", text, "published", published, "onSite", onSite, "pinned", pinned), true);
        ok(saved);
        return saved.body().get("id").asLong();
    }

    private static List<String> titles(JsonNode entries) {
        return StreamSupport.stream(entries.spliterator(), false).map(e -> e.get("title").asText()).toList();
    }

    @Test
    void everyUpdateHasAPageWithoutTheNotesForTheTeam() {
        List<Changelog.Section> all = Changelog.read();
        JsonNode first = web("/liste?art=updates");
        assertThat(first.get("total").asInt()).isEqualTo(all.size());
        assertThat(first.get("entries").get(0).get("title").asText()).isEqualTo("Version " + all.get(0).version());
        for (Changelog.Section section : all) {
            JsonNode page = web("/updates/" + section.version());
            assertThat(page.get("text").asText()).as(section.version()).isNotBlank().doesNotContain("### Für das Team", "### Für Betreiber");
            assertThat(page.get("entry").get("teaser").asText()).as(section.version()).isNotBlank().doesNotContain("###", "**");
        }
        assertThat(web("/updates/" + all.get(1).version()).at("/newer/title").asText()).isEqualTo("Version " + all.get(0).version());
        assertThat(web("/updates/" + all.get(all.size() - 1).version()).has("older")).isFalse();
        assertThat(all.get(0).date()).isNotNull();
        assertThat(new Client().get(WEB + "/updates/99.0.0").status()).isEqualTo(404);
        assertThat(new Client().get(WEB + "/quatsch/1").status()).isEqualTo(404);
        assertThat(new Client().get(WEB + "/liste?art=quatsch").status()).isEqualTo(404);
    }

    @Test
    void draftsAndArticlesForTheGameStayAwayFromTheWebsite() {
        Client owner = admin(Role.OWNER);
        long draft = article(owner, 0, "Entwurf", "Geheim", false, true, false);
        long inside = article(owner, 0, "Nur im Spiel", "Intern", true, false, false);
        long open = article(owner, 0, "Für alle: Größe!", "# Titel\n\nHallo **Welt**, [hier](https://example.org) entlang.", true, true, false);
        long pinned = article(owner, 0, "Wichtig", "Bitte lesen", true, true, true);
        article(owner, 0, "Danach", "Neuer", true, true, false);

        assertThat(titles(web("/liste?art=ankuendigungen").get("entries"))).containsExactly("Wichtig", "Danach", "Für alle: Größe!");
        assertThat(titles(web("/liste").get("entries"))).startsWith("Wichtig");
        for (long hidden : List.of(draft, inside)) {
            assertThat(new Client().get(WEB + "/ankuendigungen/" + hidden).status()).isEqualTo(404);
        }
        JsonNode page = web("/ankuendigungen/" + open + "-anderer-titel");
        assertThat(page.at("/entry/path").asText()).isEqualTo("/ankuendigungen/" + open + "-fuer-alle-groesse");
        assertThat(page.at("/entry/teaser").asText()).isEqualTo("Hallo Welt, hier entlang.");
        assertThat(page.get("author").asText()).isNotBlank();
        // Im Spiel stehen weiterhin alle.
        assertThat(titles(player().get("/api/v1/news").body())).contains("Nur im Spiel", "Wichtig").doesNotContain("Entwurf");

        // Anheften ändert den Text nicht und gilt deshalb nicht als Überarbeitung.
        db.sql("UPDATE news SET published_at = now() - interval '2 days', updated_at = now() - interval '2 days' WHERE id = :id").param("id", pinned).update();
        article(owner, pinned, "Wichtig", "Bitte lesen", true, true, false);
        assertThat(web("/ankuendigungen/" + pinned).has("changedAt")).isFalse();
        article(owner, pinned, "Wichtig", "Bitte genau lesen", true, true, true);
        assertThat(web("/ankuendigungen/" + pinned).has("changedAt")).isTrue();

        article(owner, pinned, "Wichtig", "Bitte lesen", false, true, true);
        assertThat(new Client().get(WEB + "/ankuendigungen/" + pinned).status()).isEqualTo(404);
    }

    @Test
    void aPictureIsPublicOnlyWithItsArticle() throws Exception {
        Client owner = admin(Role.OWNER);
        long id = article(owner, 0, "Mit Bild", "Text", false, true, false);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1600, 800, BufferedImage.TYPE_INT_RGB), "png", png);
        HttpResponse<String> saved = owner.http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + NEWS + id + "/image"))
                .header("Content-Type", "image/png")
                .header("X-XSRF-TOKEN", owner.cookie("XSRF-TOKEN")).POST(HttpRequest.BodyPublishers.ofByteArray(png.toByteArray())).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(saved.statusCode()).as(saved.body()).isEqualTo(200);
        assertThat(saved.body()).contains("imageAt");
        assertThat(raw(WEB + "/bild/" + id).statusCode()).isEqualTo(404);
        article(owner, id, "Mit Bild", "Text", true, true, false);
        String image = web("/ankuendigungen/" + id).at("/entry/image").asText();
        HttpResponse<byte[]> shown = raw(image);
        assertThat(shown.statusCode()).isEqualTo(200);
        assertThat(ImageIO.read(new ByteArrayInputStream(shown.body())).getWidth()).isEqualTo(1200);
        settings.set("sites.news.address", SITE);
        assertThat(page("/ankuendigungen/" + id)).contains("og:image\" content=\"" + SITE + image.replace("&", "&amp;"));
        ok(owner.send("DELETE", NEWS + id + "/image", null, true));
        assertThat(web("/ankuendigungen/" + id).get("entry").has("image")).isFalse();
        assertThat(raw(WEB + "/bild/" + id).statusCode()).isEqualTo(404);
    }

    @Test
    void comingEventsAppearOnlyWhenTheTeamAnnouncesThem() {
        db.sql("INSERT INTO events (name, description, theme, start_at, end_at, credits_percent, goal, reward_credits, announced) VALUES "
                + "('Geheim', '', 'NONE', now() + interval '1 day', now() + interval '2 days', 10, 0, 0, false), "
                + "('Bald', 'Freut euch', 'NONE', now() + interval '3 days', now() + interval '4 days', 10, 0, 0, true), "
                + "('Jetzt', '', 'STORM', now() - interval '1 hour', now() + interval '1 hour', 20, 1500, 25000, false), "
                + "('Damals', 'Schön war es', 'NONE', now() - interval '9 days', now() - interval '8 days', 0, 0, 0, false)").update();
        changed.publishEvent(new WorldChanged());

        assertThat(titles(web("").get("now"))).containsExactly("Jetzt", "Bald");
        assertThat(titles(web("/liste?art=events").get("entries"))).containsExactlyInAnyOrder("Bald", "Jetzt", "Damals");
        long secret = db.sql("SELECT id FROM events WHERE name = 'Geheim'").query(Long.class).single();
        assertThat(new Client().get(WEB + "/events/" + secret).status()).isEqualTo(404);
        long now = db.sql("SELECT id FROM events WHERE name = 'Jetzt'").query(Long.class).single();
        JsonNode event = web("/events/" + now + "-jetzt");
        assertThat(event.at("/entry/phase").asText()).isEqualTo("RUNNING");
        assertThat(event.get("facts").toString()).contains("+20 % Credits für Einsätze", "25.000 Credits Belohnung für 1.500 abgeschlossene Einsätze");
    }

    @Test
    void closedTheWebsiteShowsNothing() throws Exception {
        Client owner = admin(Role.OWNER);
        ok(owner.send("PUT", MANAGE + "/options", Map.of("open", false), true));
        assertThat(web("").get("open").asBoolean()).isFalse();
        assertThat(web("").get("now")).isEmpty();
        for (String path : List.of("/liste", "/updates/0.98.0", "/bild/1")) {
            assertThat(new Client().get(WEB + path).status()).as(path).isEqualTo(403);
        }
        assertThat(page("/updates/0.98.0")).contains("noindex").doesNotContain("Fahrzeug");
        assertThat(raw("/api/v1/site/news/sitemap.xml").statusCode()).isEqualTo(404);
        assertThat(player().get(MANAGE).status()).isIn(403, 404);
    }

    @Test
    void searchEnginesAndFeedReadersGetEverything() throws Exception {
        settings.set("sites.news.address", SITE);
        Client owner = admin(Role.OWNER);
        long id = article(owner, 0, "Böse <b> & \u0007Co", "</script><script>alert(1)</script>", true, true, false);
        String path = "/ankuendigungen/" + id + "-boese-b-co";
        assertThat(page(path)).contains("Böse &lt;b&gt;", "NewsArticle", "rel=\"canonical\" href=\"" + SITE + path).doesNotContain("<script>alert");
        assertThat(page("")).contains("href=\"" + path + "\"", "href=\"/updates\"");
        assertThat(page("/updates?seite=2")).contains("Vorige Seite", "Nächste Seite");
        assertThat(raw("/api/v1/site/news/updates/99.0.0").statusCode()).isEqualTo(404);
        assertThat(page("/sitemap.xml")).contains(SITE + path, SITE + "/updates/0.98.0");
        assertThat(page("/robots.txt")).contains(SITE + "/sitemap.xml", "Allow: /api/v1/news/web/bild/");
        HttpResponse<byte[]> feed = raw("/api/v1/site/news/feed.xml");
        assertThat(feed.headers().firstValue("Content-Type").orElse("")).startsWith("application/rss+xml");
        var items = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(feed.body())).getElementsByTagName("item");
        assertThat(items.getLength()).isEqualTo(30);
        assertThat(items.item(0).getTextContent()).contains("Böse <b> & Co", SITE + path);
    }
}
