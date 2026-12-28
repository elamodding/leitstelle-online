package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@DirtiesContext
class WikiTest extends AdminFixtures {

    private static final String WIKI = "/api/v1/wiki";
    private static final String MANAGE = ADMIN + "/wiki";
    private static final String SITE = "https://wiki.example.org";

    @DynamicPropertySource
    static void web(DynamicPropertyRegistry registry) throws IOException {
        Path web = Files.createTempDirectory("web");
        Files.writeString(web.resolve("index.html"), "<head><title>x</title></head><body><div id=\"app\"></div></body>");
        Files.writeString(web.resolve("wiki.html"), "<head><title>Wiki</title></head><body><div id=\"app\"></div></body>");
        registry.add("app.web-dir", web::toString);
    }

    @AfterEach
    void reset() {
        db.sql("DELETE FROM wiki_articles").update();
        settings.set("wiki.open", true);
        settings.set("wiki.surprises", true);
        settings.set("sites.wiki.address", "");
        settings.set("sites.wiki.shown", "AUTO");
    }

    /** Ohne Anmeldung. */
    private JsonNode wiki(String path) {
        Response response = new Client().get(WIKI + path);
        ok(response);
        return response.body();
    }

    private HttpResponse<String> page(String path) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/site/wiki" + path)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static Response change(Client client, String method, String path, Object body) {
        return client.send(method, path, body, true);
    }

    private static Map<String, Object> draft(String title, String text, String subject, boolean visible) {
        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("title", title);
        draft.put("text", text);
        draft.put("subject", subject);
        draft.put("visible", visible);
        return draft;
    }

    private static List<String> texts(JsonNode list, String field) {
        return StreamSupport.stream(list.spliterator(), false).map(n -> n.path(field).asText()).toList();
    }

    @Test
    void everyEntryHasAPageAndEveryLinkLeadsSomewhere() {
        List<String> broken = new ArrayList<>();
        Map<String, Boolean> known = new LinkedHashMap<>();
        Client guest = new Client();
        for (JsonNode part : wiki("").get("sections")) {
            String section = part.get("key").asText();
            assertThat(part.get("entries").asInt()).as(section).isPositive();
            int pages = wiki("/" + section).get("pages").asInt();
            // Von den Einsätzen reicht eine Seite je Hundert, sie sind alle gleich gebaut.
            for (int i = 1; i <= pages; i++) {
                redis.delete(redis.keys("leitstelle:rate:*"));
                JsonNode entries = wiki("/" + section + "?seite=" + i).get("entries");
                for (int k = 0; k < entries.size(); k += section.equals("einsaetze") ? 20 : 1) {
                    String path = entries.get(k).get("path").asText();
                    Response page = guest.get(WIKI + path);
                    if (page.status() != 200) {
                        broken.add(path + ": " + page.status());
                        continue;
                    }
                    List<String> links = new ArrayList<>(texts(page.body().get("facts"), "path"));
                    page.body().get("blocks").forEach(b -> {
                        links.add(b.path("more").path("path").asText());
                        b.get("items").forEach(item -> {
                            links.add(item.path("path").asText());
                            links.addAll(texts(item.get("links"), "path"));
                        });
                    });
                    for (String link : links) {
                        if (!link.isEmpty() && !link.equals("null") && !known.computeIfAbsent(link, l -> {
                            Response target = guest.get(WIKI + l);
                            return target.status() == 200 && (!l.contains("?") || target.body().get("total").asInt() > 0);
                        })) {
                            broken.add(path + " -> " + link);
                        }
                    }
                }
            }
        }
        assertThat(broken).isEmpty();
    }

    @Test
    void listsFilterSortAndSearch() {
        JsonNode fire = wiki("/fahrzeuge?org=fire&sort=1&ab=true");
        List<Long> prices = StreamSupport.stream(fire.get("entries").spliterator(), false).map(e -> e.get("values").get(1).asLong()).toList();
        assertThat(prices).isSortedAccordingTo((a, b) -> Long.compare(b, a)).isNotEmpty();
        assertThat(texts(fire.get("entries"), "org")).containsOnly("fire");

        JsonNode ladder = wiki("/einsaetze?art=DLK");
        assertThat(ladder.get("total").asInt()).isPositive().isLessThan(wiki("/einsaetze").get("total").asInt());
        assertThat(texts(wiki("/fahrzeuge?art=DLK").get("entries"), "title")).anyMatch(t -> t.startsWith("DLK"));
        assertThat(texts(ladder.get("tags"), "kind")).contains("Fahrzeug", "Ausbildung", "Gebäude");

        assertThat(wiki("/suche?q=lf20").get(0).get("entries").get(0).get("title").asText()).isEqualTo("LF 20");
        assertThat(wiki("/suche?q=x")).isEmpty();
        assertThat(wiki("/fahrzeuge?sort=99&seite=9999").get("page").asInt()).isEqualTo(wiki("/fahrzeuge").get("pages").asInt());
        assertThat(new Client().get(WIKI + "/quatsch").status()).isEqualTo(404);
        assertThat(new Client().get(WIKI + "/fahrzeuge/quatsch").status()).isEqualTo(404);
    }

    @Test
    void pagesFollowTheGame() {
        String vehicle = wiki("/fahrzeuge?art=DLK").get("entries").get(0).get("path").asText();
        JsonNode page = wiki(vehicle);
        assertThat(texts(page.get("facts"), "label")).contains("Preis", "Besatzung");
        assertThat(texts(page.get("blocks"), "title")).contains("Zu kaufen in", "Zählt am Einsatzort als", "Wird gebraucht bei");

        double before = settings.getDouble("economy.missionCreditsFactor");
        String mission = wiki("/einsaetze").get("entries").get(0).get("path").asText();
        String paid = value(wiki(mission), "Vergütung");
        try {
            settings.set("economy.missionCreditsFactor", before * 3);
            assertThat(value(wiki(mission), "Vergütung")).isEqualTo(paid);
            ok(admin(Role.OWNER).post(MANAGE + "/articles", draft("Baut neu auf", "x", null, false)));
            assertThat(value(wiki(mission), "Vergütung")).isNotEqualTo(paid);
        } finally {
            settings.set("economy.missionCreditsFactor", before);
        }
    }

    private static String value(JsonNode page, String label) {
        return StreamSupport.stream(page.get("facts").spliterator(), false).filter(f -> f.get("label").asText().equals(label)).findFirst().orElseThrow().get("value").asText();
    }

    @Test
    void theTeamAddsGuidesAndHints() {
        Client owner = admin(Role.OWNER);
        Response guide = owner.post(MANAGE + "/articles", draft("Tipps für Neue", "Bau **zuerst** eine Wache", null, true));
        ok(guide);
        String path = "/anleitungen/t" + guide.body().get("article").get("id").asLong() + "-tipps-fuer-neue";
        assertThat(wiki(path).get("text").asText()).contains("**zuerst**");
        assertThat(wiki(path).get("group").asText()).isEqualTo("Vom Team");

        String vehicle = wiki("/fahrzeuge").get("entries").get(0).get("path").asText();
        Response hint = owner.post(MANAGE + "/articles", draft("Hinweis", "Lohnt sich früh", vehicle.substring(1), true));
        ok(hint);
        assertThat(hint.body().get("about").asText()).isNotEmpty();
        assertThat(texts(wiki(vehicle).get("notes"), "text")).containsExactly("Lohnt sich früh");
        long id = hint.body().get("article").get("id").asLong();
        ok(change(owner, "PUT", MANAGE + "/articles/" + id, draft("Hinweis", "Lohnt sich früh", vehicle.substring(1), false)));
        assertThat(wiki(vehicle).get("notes")).isEmpty();
        assertThat(owner.get(MANAGE).body().get("articles")).hasSize(2);
        ok(change(owner, "DELETE", MANAGE + "/articles/" + id, null));

        assertThat(owner.post(MANAGE + "/articles", draft("", "x", null, true)).status()).isEqualTo(400);
        assertThat(owner.post(MANAGE + "/articles", draft("x", "x", "../admin", true)).status()).isEqualTo(400);
        assertThat(player().post(MANAGE + "/articles", draft("x", "x", null, true)).status()).isIn(401, 403, 404);
        assertThat(change(admin(Role.MODERATOR), "PUT", MANAGE + "/address", Map.of("address", "https://boese.example", "shown", "ON")).status()).isEqualTo(403);
    }

    @Test
    void closingAndSurprisesAreUpToTheTeam() throws Exception {
        Client owner = admin(Role.OWNER);
        ok(change(owner, "PUT", MANAGE + "/options", Map.of("open", true, "surprises", false)));
        String key = db.sql("SELECT key FROM mission_templates WHERE jsonb_array_length(escalations_json) > 0 AND key NOT LIKE 'test%' ORDER BY id LIMIT 1").query(String.class).single();
        assertThat(texts(wiki("/einsaetze/" + key).get("blocks"), "title")).contains("Bedarf").doesNotContain("Kann sich ausweiten zu", "Mögliche Nachforderung");
        ok(change(owner, "PUT", MANAGE + "/options", Map.of("open", false, "surprises", true)));
        assertThat(wiki("").get("open").asBoolean()).isFalse();
        for (String path : List.of("/fahrzeuge", "/einsaetze/" + key, "/suche?q=lf")) {
            assertThat(new Client().get(WIKI + path).status()).as(path).isEqualTo(403);
        }
        assertThat(page("/fahrzeuge").body()).contains("noindex").doesNotContain("<li>");
        assertThat(owner.get(MANAGE + "/search?q=lf").body()).isNotEmpty();
    }

    /** Wert einer Angabe auf einer Seite, leer, wenn sie fehlt. */
    private String fact(String path, String label) {
        return StreamSupport.stream(wiki(path).get("facts").spliterator(), false).filter(f -> f.path("label").asText().equals(label)).map(f -> f.path("value").asText()).findFirst().orElse("");
    }

    @Test
    void whatIsSwitchedOffInTheGameIsNotPromisedInTheWiki() {
        assertThat(texts(wiki("/einsaetze").get("groups"), "label")).contains("Großlage");
        assertThat(fact("/fahrzeuge/lf-20", "Umrüsten")).contains("%");
        settings.set("feature.majorMissions", false);
        settings.set("feature.refits", false);
        try {
            ok(admin(Role.OWNER).post(MANAGE + "/articles", draft("Neu", "Text", null, true)));
            assertThat(texts(wiki("/einsaetze").get("groups"), "label")).doesNotContain("Großlage");
            assertThat(fact("/fahrzeuge/lf-20", "Umrüsten")).isEmpty();
        } finally {
            settings.set("feature.majorMissions", true);
            settings.set("feature.refits", true);
        }
    }

    @Test
    void guardsSayHowLongTheyCanTake() {
        settings.set("guard.longShare", 0.6);
        String guard = db.sql("SELECT key FROM mission_templates WHERE active AND key = 'seg-sanitaetsdienst'").query(String.class).single();
        assertThat(fact("/einsaetze/" + guard, "Lange Absicherung")).contains("in 60 % der Fälle 60 bis 180 Minuten", "mehr je Fahrzeug und Minute");
        assertThat(fact("/fahrzeuge/lf-20", "Lange Absicherung")).isEmpty();
    }

    @Test
    void searchEnginesGetThePagesWithTheirContent() throws Exception {
        settings.set("sites.wiki.address", SITE);
        Client owner = admin(Role.OWNER);
        ok(owner.post(MANAGE + "/articles", draft("Gefährlich <b>", "</script><script>alert(1)</script>", null, true)));
        long id = db.sql("SELECT max(id) FROM wiki_articles").query(Long.class).single();
        assertThat(page("/anleitungen/t" + id + "-gefaehrlich-b").body()).contains("Gefährlich &lt;b&gt;").doesNotContain("<script>alert");
        String vehicle = wiki("/fahrzeuge").get("entries").get(0).get("path").asText();
        assertThat(page(vehicle).body()).contains("<dt>Preis</dt>", "BreadcrumbList", SITE + vehicle, "rel=\"canonical\"", "href=\"/gebaeude/").doesNotContain("?art=");
        assertThat(page("").body()).contains("href=\"/fahrzeuge\"", "href=\"/anleitungen/");
        assertThat(page("/einsaetze?seite=2").body()).contains("Vorige Seite", "Nächste Seite");
        assertThat(page("/fahrzeuge/quatsch").statusCode()).isEqualTo(404);
        assertThat(page("/quatsch").statusCode()).isEqualTo(404);
        assertThat(page("/robots.txt").body()).contains("Disallow: /api/", SITE + "/sitemap.xml");
        assertThat(page("/sitemap.xml").body()).contains(SITE + vehicle, SITE + "/einsaetze/").hasSizeGreaterThan(100_000);
    }
}
