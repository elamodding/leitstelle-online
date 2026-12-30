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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Das Forum im Web: schreiben, lesen, anmelden, verwalten und was Suchmaschinen sehen. Discord prüft DiscordForumTest. */
@DirtiesContext
class ForumTest extends AdminFixtures {

    private static final String FORUM = "/api/v1/forum";
    private static final String MANAGE = ADMIN + "/forum";
    private static final String STATE = "abcdefghijklmnopqrstuvwx";
    private static final String SITE = "https://forum.example.org";

    private long board;

    @DynamicPropertySource
    static void web(DynamicPropertyRegistry registry) throws IOException {
        Path web = Files.createTempDirectory("web");
        Files.writeString(web.resolve("index.html"), "<head><title>x</title></head><body><div id=\"app\"></div></body>");
        Files.writeString(web.resolve("forum.html"), "<head><title>Forum</title></head><body><div id=\"app\"></div></body>");
        registry.add("app.web-dir", web::toString);
    }

    @BeforeEach
    void start() {
        reset();
        board = db.sql("SELECT id FROM forum_boards WHERE NOT team_only ORDER BY position LIMIT 1").query(Long.class).single();
    }

    @AfterEach
    void reset() {
        db.sql("DELETE FROM forum_topics").update();
        db.sql("DELETE FROM forum_boards WHERE name LIKE 'Prüf%'").update();
        settings.set("forum.open", true);
        settings.set("forum.guests", true);
        settings.set("forum.minAgeHours", 0);
        settings.set("sites.forum.address", "");
        settings.set("sites.forum.shown", "AUTO");
    }

    private long open(Client client, String title, String text) {
        Response response = client.post(FORUM + "/boards/" + board + "/topics", Map.of("title", title, "text", text));
        ok(response);
        return response.body().get("id").asLong();
    }

    private Response reply(Client client, long topic, String text) {
        return client.post(FORUM + "/topics/" + topic + "/posts", Map.of("text", text));
    }

    private JsonNode topic(Client client, long id) {
        Response response = client.get(FORUM + "/topics/" + id + "?page=1");
        ok(response);
        return response.body();
    }

    private static Response change(Client client, String method, String path, Object body) {
        return client.send(method, path, body, true);
    }

    private HttpResponse<String> page(String path) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/site/forum" + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void playersWriteAnswerAndSeeWhatIsNew() {
        Client anna = player();
        Client bert = player();
        long id = open(anna, "Wohin mit der Drehleiter?", "Hat jemand **Erfahrung**?");
        assertThat(bert.get(FORUM).body().get("latest").get(0).get("unread").asBoolean()).isTrue();
        long version = bert.get(FORUM + "/version?topic=" + id).body().get("version").asLong();
        Response place = reply(bert, id, "In die Innenstadt.");
        ok(place);
        assertThat(place.body().get("topicId").asLong()).isEqualTo(id);
        assertThat(bert.get(FORUM + "/version?topic=" + id).body().get("version").asLong()).isGreaterThan(version);
        // Wer das Thema eröffnet hat, folgt ihm und bekommt eine Nachricht im Spiel.
        assertThat(value("SELECT count(*) FROM inbox_messages WHERE user_id = :id AND title LIKE '%Forum%'", anna.id, Long.class)
                + value("SELECT count(*) FROM inbox_messages WHERE user_id = :id AND text LIKE '%Drehleiter%'", anna.id, Long.class)).isPositive();
        JsonNode posts = topic(anna, id).get("posts");
        assertThat(posts).hasSize(2);
        assertThat(posts.get(0).get("mine").asBoolean()).isTrue();
        assertThat(posts.get(1).get("mine").asBoolean()).isFalse();
        ok(anna.post(FORUM + "/topics/" + id + "/read/" + posts.get(1).get("id").asLong(), null));
        assertThat(anna.get(FORUM).body().get("latest").get(0).get("unread").asBoolean()).isFalse();
        assertThat(anna.get(FORUM + "/search?q=Innenstadt").body().get(0).get("topicId").asLong()).isEqualTo(id);
    }

    @Test
    void onlyAuthorsAndModeratorsChangeSomething() {
        Client anna = player();
        Client bert = player();
        Client team = staff(Role.MODERATOR);
        long id = open(anna, "Erstes Thema", "Mein Text");
        // Ohne zweiten Faktor ist auch das Team nur Mitspieler.
        assertThat(team.get(FORUM + "/info").body().get("me").get("locked").asBoolean()).isTrue();
        assertThat(change(team, "PUT", FORUM + "/topics/" + id, Map.of("pinned", true)).status()).isEqualTo(403);
        enrol(team);
        assertThat(team.get(FORUM + "/info").body().get("me").get("moderates").asBoolean()).isTrue();
        reply(bert, id, "Eine Antwort");
        long answer = topic(anna, id).get("posts").get(1).get("id").asLong();
        assertThat(change(anna, "PUT", FORUM + "/posts/" + answer, Map.of("text", "Übernommen")).status()).isEqualTo(403);
        assertThat(change(bert, "DELETE", FORUM + "/topics/" + id, null).status()).isEqualTo(403);
        assertThat(change(anna, "DELETE", FORUM + "/topics/" + id, null).status()).isEqualTo(409);
        assertThat(change(anna, "PUT", FORUM + "/topics/" + id, Map.of("pinned", true)).status()).isEqualTo(403);
        ok(change(bert, "PUT", FORUM + "/posts/" + answer, Map.of("text", "Geänderte Antwort")));
        ok(change(team, "PUT", FORUM + "/topics/" + id, Map.of("pinned", true, "closed", true)));
        assertThat(reply(bert, id, "Noch etwas").status()).isEqualTo(409);
        ok(reply(team, id, "Das Team darf noch."));
        ok(change(team, "DELETE", FORUM + "/posts/" + answer, null));
        assertThat(topic(bert, id).get("posts")).hasSize(2);
        assertThat(topic(bert, id).get("posts").toString()).doesNotContain("Geänderte");
        ok(change(team, "DELETE", FORUM + "/topics/" + id, null));
        assertThat(anna.get(FORUM + "/topics/" + id).status()).isEqualTo(404);
        Client owner = admin(Role.OWNER);
        long above = open(owner, "Vom Owner", "Bleibt stehen");
        assertThat(change(team, "DELETE", FORUM + "/topics/" + above, null).status()).isEqualTo(403);
        assertThat(change(team, "PUT", FORUM + "/topics/" + above, Map.of("closed", true)).status()).isEqualTo(403);
        ok(change(team, "PUT", FORUM + "/topics/" + above, Map.of("pinned", true)));
        assertThat(audit(owner, "forum", id).toString()).contains("Thema im Forum gelöscht", "Beitrag im Forum gelöscht");
    }

    @Test
    void theLoginComesFromTheGameAndWorksOnlyOnce() {
        settings.set("sites.forum.address", SITE);
        Client game = player();
        Response allowed = game.post(FORUM + "/code", Map.of("state", STATE, "path", "/thema/5-x?seite=2"));
        ok(allowed);
        String url = allowed.body().get("url").asText();
        assertThat(url).startsWith(SITE + "/anmelden?code=").contains("state=" + STATE).endsWith("weiter=%2Fthema%2F5-x%3Fseite%3D2");
        String code = url.replaceAll(".*code=([^&]+).*", "$1");
        Client web = new Client();
        assertThat(web.get(FORUM + "/info").body().has("me")).isFalse();
        ok(web.post(FORUM + "/login", Map.of("code", code, "state", STATE)));
        assertThat(web.get(FORUM + "/info").body().get("me").get("id").asLong()).isEqualTo(game.id);
        assertThat(new Client().post(FORUM + "/login", Map.of("code", code, "state", STATE)).status()).isEqualTo(400);
        // Die Sitzung gilt nur für das Forum.
        assertThat(web.get("/api/v1/state").status()).isEqualTo(401);
        assertThat(web.get(ADMIN + "/session").status()).isEqualTo(401);
        ok(web.get(FORUM));
        ok(web.get("/api/v1/config"));
        assertThat(web.post("/api/v1/auth/logout", null).status()).isEqualTo(204);
        assertThat(web.get(FORUM + "/info").body().has("me")).isFalse();
        // Die Bestätigung durch den zweiten Faktor kommt mit, der Admin-Bereich bleibt trotzdem zu.
        Client team = admin(Role.MODERATOR);
        String third = team.post(FORUM + "/code", Map.of("state", STATE, "path", "/")).body().get("url").asText().replaceAll(".*code=([^&]+).*", "$1");
        ok(web.post(FORUM + "/login", Map.of("code", third, "state", STATE)));
        assertThat(web.get(FORUM + "/info").body().get("me").get("moderates").asBoolean()).isTrue();
        assertThat(web.get(ADMIN + "/session").status()).isEqualTo(401);
        // Ein Code aus einem fremden Fenster passt nicht, und fremde Seiten sind kein Ziel.
        String second = game.post(FORUM + "/code", Map.of("state", STATE, "path", "//boese.example")).body().get("url").asText();
        assertThat(second).endsWith("weiter=%2F");
        assertThat(new Client().post(FORUM + "/login", Map.of("code", second.replaceAll(".*code=([^&]+).*", "$1"), "state", STATE.replace('a', 'z'))).status()).isEqualTo(400);
        assertThat(new Client().post(FORUM + "/code", Map.of("state", STATE, "path", "/")).status()).isEqualTo(401);
    }

    @Test
    void theTeamDecidesWhoReads() throws Exception {
        Client owner = admin(Role.OWNER);
        Client anna = player();
        long id = open(anna, "Nur für uns", "Geheimnis im Text");
        assertThat(new Client().get(FORUM + "/topics/" + id).status()).isEqualTo(200);
        ok(change(owner, "PUT", MANAGE + "/options", Map.of("open", true, "guests", false, "discord", true, "discordNames", true)));
        assertThat(new Client().get(FORUM + "/topics/" + id).status()).isEqualTo(401);
        assertThat(page("/thema/" + id).body()).doesNotContain("Geheimnis", "Nur für uns").contains("noindex");
        ok(anna.get(FORUM + "/topics/" + id));
        ok(change(owner, "PUT", MANAGE + "/options", Map.of("open", false, "guests", true, "discord", true, "discordNames", true)));
        assertThat(anna.get(FORUM + "/topics/" + id).status()).isEqualTo(403);
        ok(owner.get(FORUM + "/topics/" + id));
        assertThat(admin(Role.SUPPORT).get(ADMIN + "/forum").status()).isIn(200, 403);
        assertThat(anna.get(MANAGE).status()).isIn(401, 403, 404);
    }

    @Test
    void searchEnginesGetThePagesWithTheirContent() throws Exception {
        settings.set("sites.forum.address", SITE);
        Client anna = player();
        long id = open(anna, "Löschzug <b>richtig</b> aufstellen", "Mein **Plan** für </script><script>alert(1)</script> alle");
        HttpResponse<String> topic = page("/thema/" + id);
        assertThat(topic.statusCode()).isEqualTo(200);
        assertThat(topic.body()).contains("Löschzug &lt;b&gt;richtig", "<strong>Plan</strong>", "DiscussionForumPosting", SITE + "/thema/" + id + "-", "rel=\"canonical\"")
                .doesNotContain("<script>alert");
        assertThat(page("").body()).contains("Bereiche", "/thema/" + id);
        assertThat(page("/bereich/" + board).body()).contains("/thema/" + id);
        assertThat(page("/thema/999999999").statusCode()).isEqualTo(404);
        assertThat(page("/gibtesnicht").statusCode()).isEqualTo(404);
        assertThat(page("/robots.txt").body()).contains("Disallow: /api/", SITE + "/sitemap.xml");
        assertThat(page("/sitemap.xml").body()).contains(SITE + "/thema/" + id);
    }

    @Test
    void boardsAreManagedAndKeepOrLoseTheirTopics() {
        Client owner = admin(Role.OWNER);
        ok(owner.post(MANAGE + "/boards", new LinkedHashMap<>(Map.of("name", "Prüfbereich", "description", "", "teamOnly", true, "synced", false, "channel", ""))));
        long id = value("SELECT id FROM forum_boards WHERE name = 'Prüfbereich' AND :id = 0", 0L, Long.class);
        Client anna = player();
        assertThat(anna.post(FORUM + "/boards/" + id + "/topics", Map.of("title", "Darf ich?", "text", "Wohl nicht")).status()).isEqualTo(403);
        ok(change(owner, "PUT", MANAGE + "/boards/" + id, Map.of("name", "Prüfbereich 2", "description", "Neu", "teamOnly", false, "synced", false, "channel", "")));
        long own = board;
        board = id;
        long topic = open(anna, "Zieht gleich um", "Hallo zusammen");
        board = own;
        List<Long> order = new java.util.ArrayList<>();
        owner.get(MANAGE).body().get("boards").forEach(b -> order.add(b.get("id").asLong()));
        order.sort(java.util.Comparator.reverseOrder());
        ok(owner.post(MANAGE + "/boards/order", Map.of("ids", order)));
        assertThat(anna.get(FORUM).body().get("boards").get(0).get("id").asLong()).isEqualTo(order.get(0));
        // Ohne neuen Bereich muss die Zahl der Themen stimmen, die dabei verschwinden.
        assertThat(change(owner, "DELETE", MANAGE + "/boards/" + id, null).status()).isEqualTo(409);
        ok(change(owner, "DELETE", MANAGE + "/boards/" + id + "?topics=1&into=" + own, null));
        assertThat(topic(anna, topic).get("topic").get("boardId").asLong()).isEqualTo(own);
        ok(owner.post(MANAGE + "/boards/order", Map.of("ids", order.stream().filter(b -> b != id).sorted().toList())));
    }

    @Test
    void theAddressIsCheckedBeforeTheGameLinksToIt() {
        Client owner = admin(Role.OWNER);
        assertThat(change(owner, "PUT", MANAGE + "/address", Map.of("address", "forum ohne Punkt", "shown", "AUTO")).status()).isEqualTo(400);
        ok(change(owner, "PUT", MANAGE + "/address", Map.of("address", "http://127.0.0.1:" + port, "shown", "AUTO")));
        ok(owner.post(MANAGE + "/address/check", null));
        assertThat(owner.get(MANAGE).body().get("site").get("reachable").asBoolean()).isTrue();
        assertThat(owner.get("/api/v1/site/links").body().get("forum").asText()).isEqualTo("http://127.0.0.1:" + port);
        ok(change(owner, "PUT", MANAGE + "/address", Map.of("address", "http://127.0.0.1:" + port, "shown", "OFF")));
        assertThat(owner.get("/api/v1/site/links").body().has("forum")).isFalse();
    }

    @Test
    void topicsCarryTheMarksOfTheirBoard() {
        Client owner = admin(Role.OWNER);
        Client anna = player();
        List<Map<String, Object>> marks = List.of(Map.of("name", "Frage", "emoji", "❓", "team", false, "server", false), Map.of("name", "Erledigt", "emoji", "", "team", true, "server", false));
        ok(owner.post(MANAGE + "/boards", Map.of("name", "Prüfmarken", "description", "", "teamOnly", false, "synced", false, "channel", "", "tags", marks, "tagRequired", true)));
        long own = board;
        board = value("SELECT id FROM forum_boards WHERE name = 'Prüfmarken' AND :id = 0", 0L, Long.class);
        JsonNode shown = anna.get(FORUM + "/boards/" + board).body().get("board");
        assertThat(shown.get("tagRequired").asBoolean()).isTrue();
        long question = shown.get("tags").get(0).get("id").asLong();
        long solved = shown.get("tags").get(1).get("id").asLong();
        String path = FORUM + "/boards/" + board + "/topics";
        assertThat(anna.post(path, Map.of("title", "Ohne Marke", "text", "Fehlt noch")).status()).isEqualTo(400);
        assertThat(anna.post(path, Map.of("title", "Selbst erledigt", "text", "Geht nicht", "tags", List.of(solved))).status()).isEqualTo(403);
        Response opened = anna.post(path, Map.of("title", "Mit Marke", "text", "So geht es", "tags", List.of(question)));
        ok(opened);
        long id = opened.body().get("id").asLong();
        ok(change(owner, "PUT", FORUM + "/topics/" + id, Map.of("tags", List.of(question, solved))));
        // Die Markierung des Teams bleibt, auch wenn der Verfasser seine wegnimmt.
        ok(change(anna, "PUT", FORUM + "/topics/" + id, Map.of("tags", List.of())));
        assertThat(topic(anna, id).get("topic").get("tags").findValuesAsText("name")).containsExactly("Erledigt");
        assertThat(change(player(), "PUT", FORUM + "/topics/" + id, Map.of("tags", List.of(question))).status()).isEqualTo(403);
        assertThat(anna.get(FORUM + "/boards/" + board + "?tag=" + solved).body().get("topics")).hasSize(1);
        assertThat(anna.get(FORUM + "/boards/" + board + "?tag=" + question).body().get("topics")).isEmpty();
        assertThat(anna.get(FORUM + "/boards/" + board + "?tag=" + question).body().get("count").asLong()).isZero();
        assertThat(anna.get(FORUM + "/boards/" + board).body().get("count").asLong()).isEqualTo(1);
        assertThat(audit(owner, "forum", id).toString()).contains("Thema im Forum geändert", "Erledigt");

        Map<String, Object> draft = new LinkedHashMap<>(Map.of("name", "Prüfmarken", "description", "", "teamOnly", false, "synced", false, "channel", "", "tagRequired", false));
        draft.put("tags", List.of(Map.of("name", "Frage", "emoji", "abc", "team", false, "server", false)));
        assertThat(change(owner, "PUT", MANAGE + "/boards/" + board, draft).status()).isEqualTo(400);
        for (String wrong : List.of("€", "→", "①", "■", "7")) {
            draft.put("tags", List.of(Map.of("name", "Frage", "emoji", wrong, "team", false, "server", false)));
            assertThat(change(owner, "PUT", MANAGE + "/boards/" + board, draft).status()).as(wrong).isEqualTo(400);
        }
        // Inzwischen kam eine dazu, das alte Formular darf sie nicht löschen.
        draft.put("tags", List.of());
        draft.put("tagsBefore", List.of(Map.of("id", question, "name", "Frage", "emoji", "❓", "team", false, "server", false)));
        assertThat(change(owner, "PUT", MANAGE + "/boards/" + board, draft).status()).isEqualTo(409);
        draft.remove("tagsBefore");
        draft.put("tags", List.of(Map.of("name", "Frage", "emoji", "", "team", false, "server", false), Map.of("name", "frage", "emoji", "", "team", false, "server", false)));
        assertThat(change(owner, "PUT", MANAGE + "/boards/" + board, draft).status()).isEqualTo(400);
        // Gleichnamige bleiben beim Umzug erhalten.
        long old = board;
        ok(owner.post(MANAGE + "/boards", Map.of("name", "Prüfziel", "description", "", "teamOnly", false, "synced", false, "channel", "", "tags",
                List.of(Map.of("name", "erledigt", "emoji", "🇩🇪", "team", true, "server", false)))));
        long target = value("SELECT id FROM forum_boards WHERE name = 'Prüfziel' AND :id = 0", 0L, Long.class);
        ok(change(owner, "PUT", FORUM + "/topics/" + id, Map.of("board", target)));
        assertThat(topic(anna, id).get("topic").get("tags").findValuesAsText("name")).containsExactly("erledigt");
        draft.put("tags", List.of());
        ok(change(owner, "PUT", MANAGE + "/boards/" + old, draft));
        assertThat(anna.get(FORUM + "/boards/" + old).body().get("board").get("tags")).isEmpty();
        board = own;
    }

    @Test
    void theAuthorConfirmsThatATopicIsDone() {
        Client anna = player();
        Client bert = player();
        Client team = admin(Role.MODERATOR);
        long id = open(anna, "Ist das fertig?", "Eine Frage");
        String path = FORUM + "/topics/" + id + "/closing";
        assertThat(change(anna, "PUT", path, null).status()).isEqualTo(403);
        assertThat(anna.post(path, Map.of("close", true)).status()).isEqualTo(409);
        ok(change(team, "PUT", path, null));
        assertThat(change(team, "PUT", path, null).status()).isEqualTo(409);
        assertThat(value("SELECT count(*) FROM inbox_messages WHERE user_id = :id AND title LIKE 'Ist dein Thema%'", anna.id, Long.class)).isEqualTo(1);
        assertThat(topic(anna, id).has("closing")).isTrue();
        assertThat(topic(anna, id).get("closing").has("by")).isFalse();
        assertThat(topic(team, id).get("closing").get("by").asText()).isEqualTo(team.name);
        assertThat(topic(bert, id).has("closing")).isFalse();
        assertThat(bert.post(path, Map.of("close", true)).status()).isEqualTo(403);
        ok(anna.post(path, Map.of("close", false)));
        assertThat(topic(anna, id).get("topic").get("closed").asBoolean()).isFalse();
        assertThat(value("SELECT count(*) FROM inbox_messages WHERE user_id = :id AND title = 'Thema im Forum bleibt offen'", team.id, Long.class)).isEqualTo(1);
        ok(change(team, "PUT", path, null));
        ok(change(team, "DELETE", path, null));
        assertThat(anna.post(path, Map.of("close", true)).status()).isEqualTo(409);
        ok(change(team, "PUT", path, null));
        ok(anna.post(path, Map.of("close", true)));
        // Geschlossen heißt: lesen ja, schreiben nein.
        assertThat(topic(bert, id).get("topic").get("closed").asBoolean()).isTrue();
        assertThat(topic(new Client(), id).get("posts")).hasSize(1);
        assertThat(reply(anna, id, "Doch noch etwas").status()).isEqualTo(409);
        assertThat(change(team, "PUT", path, null).status()).isEqualTo(409);
        assertThat(audit(admin(Role.OWNER), "forum", id).toString()).contains("Im Forum gefragt, ob das Thema fertig ist", "zurückgezogen");
    }

    @Test
    void reportedPostsReachTheModeration() {
        Client anna = player();
        Client bert = player();
        Client team = admin(Role.MODERATOR);
        long id = open(anna, "Ein Thema", "Guter Text");
        reply(bert, id, "Eine Gemeinheit");
        long post = topic(anna, id).get("posts").get(1).get("id").asLong();
        ok(anna.post(FORUM + "/posts/" + post + "/report", Map.of("text", "Beleidigt mich")));
        assertThat(bert.post(FORUM + "/posts/" + post + "/report", Map.of("text", "Ich mich selbst")).status()).isEqualTo(400);
        JsonNode cases = team.get(ADMIN + "/moderation/reports").body().get("posts");
        assertThat(cases).hasSize(1);
        // Dieselbe Meldung zweimal zählt einmal.
        ok(anna.post(FORUM + "/posts/" + post + "/report", Map.of("text", "Noch einmal")));
        assertThat(cases.get(0).get("text").asText()).isEqualTo("Eine Gemeinheit");
        assertThat(cases.get(0).get("reporters").get(0).get("reason").asText()).isEqualTo("Beleidigt mich");
        ok(team.post(ADMIN + "/moderation/posts/" + post + "/resolve", Map.of("delete", true, "measure", "WARN", "reason", "Bitte freundlich bleiben")));
        assertThat(team.get(ADMIN + "/moderation/reports").body().get("posts")).isEmpty();
        assertThat(topic(anna, id).get("posts")).hasSize(1);
        Client owner = admin(Role.OWNER);
        assertThat(audit(owner, "forum", id).toString()).contains("Gemeldeten Beitrag im Forum gelöscht", "Eine Gemeinheit");
        // Nach einer erledigten Meldung kommt eine neue wieder an.
        reply(bert, id, "Grenzwertig");
        long next = topic(anna, id).get("posts").get(1).get("id").asLong();
        ok(anna.post(FORUM + "/posts/" + next + "/report", Map.of("text", "Schon wieder")));
        ok(team.post(ADMIN + "/moderation/posts/" + next + "/resolve", Map.of("delete", false, "measure", "NONE", "reason", "")));
        assertThat(team.get(ADMIN + "/moderation/reports").body().get("posts")).isEmpty();
        ok(anna.post(FORUM + "/posts/" + next + "/report", Map.of("text", "Er hört nicht auf")));
        assertThat(team.get(ADMIN + "/moderation/reports").body().get("posts").get(0).get("reporters").get(0).get("reason").asText()).isEqualTo("Er hört nicht auf");
        // Eine fremde Adresse bekäme die Codes der Anmeldung, darum darf das nicht jeder.
        assertThat(change(team, "PUT", MANAGE + "/address", Map.of("address", "https://boese.example", "shown", "ON")).status()).isEqualTo(403);
        assertThat(detail(owner, bert).get("warnings").toString()).contains("Bitte freundlich bleiben");
    }
}
