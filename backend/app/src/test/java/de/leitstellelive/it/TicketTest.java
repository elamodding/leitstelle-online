package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.users.Role;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/** Tickets: Bilder, Warten auf den Spieler, Bewertung, Sammeltickets und was das Team damit macht. */
class TicketTest extends AdminFixtures {

    private static final String GAME = "/api/v1/tickets";
    private static final String TEAM = ADMIN + "/tickets";

    @Autowired
    ApplicationContext context;
    @Autowired
    TicketService tickets;

    @AfterEach
    void defaults() {
        settings.set("tickets.images", 4);
        settings.set("tickets.waitDays", 7);
        settings.set("tickets.remindDays", 3);
        settings.set("feature.ticketRating", true);
    }

    private long open(Client player, String subject) {
        Response created = player.post(GAME, Map.of("category", "BUG", "subject", subject, "text", "Es geht nicht."));
        ok(created);
        return created.body().at("/ticket/id").asLong();
    }

    private JsonNode put(Client support, long id, Map<String, ?> values) {
        Response response = support.send("PUT", TEAM + "/" + id, values, true);
        ok(response);
        return response.body();
    }

    private Response upload(Client client, String path, int width, int height) throws IOException, InterruptedException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", out);
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).header("Content-Type", "image/png")
                .header("X-XSRF-TOKEN", client.cookie("XSRF-TOKEN")).POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build();
        HttpResponse<String> response = client.http.send(request, HttpResponse.BodyHandlers.ofString());
        return new Response(response.statusCode(), response.body().isEmpty() ? null : mapper.readTree(response.body()));
    }

    private String image(Client client, String path) throws IOException, InterruptedException {
        Response response = upload(client, path, 60, 40);
        ok(response);
        return response.body().get("id").asText();
    }

    private HttpResponse<byte[]> load(Client client, String path) throws IOException, InterruptedException {
        return client.http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    /** Lässt die Zeit vergehen und den stündlichen Helfer laufen. */
    private void care() {
        ReflectionTestUtils.invokeMethod(context.getBean("ticketCare"), "run");
    }

    private static List<String> texts(JsonNode list, String field) {
        return StreamSupport.stream(list.spliterator(), false).map(n -> n.path(field).asText()).toList();
    }

    @Test
    void picturesAreOnlySeenByThoseWhoTakePart() throws Exception {
        Client player = player();
        Client stranger = player();
        Client support = admin(Role.SUPPORT);
        String image = image(player, GAME + "/images");
        String path = GAME + "/images/" + image;
        assertThat(load(player, path).statusCode()).isEqualTo(200);
        assertThat(load(stranger, path).statusCode()).as("noch nicht abgeschickt").isEqualTo(404);
        assertThat(stranger.post(GAME, Map.of("category", "BUG", "subject", "x", "text", "y", "images", List.of(image))).status()).as("fremdes Bild").isEqualTo(400);
        // So viele Angaben kommen zusammen, wenn der Spieler auch das Ruckeln gemessen hat.
        Map<String, String> tech = new java.util.HashMap<>(Map.of("Browser", "Testbrowser"));
        for (int i = 1; i < 20; i++) tech.put("Messung " + i, "38");

        Response created = player.post(GAME, Map.of("category", "BUG", "subject", "Mit Bild", "text", "Siehe Bild", "images", List.of(image),
                "tech", tech));
        ok(created);
        long id = created.body().at("/ticket/id").asLong();
        assertThat(created.body().at("/messages/0/images/0/width").asInt()).isEqualTo(60);
        assertThat(created.body().at("/tech/Browser").asText()).isEqualTo("Testbrowser");
        Response again = player.post(GAME + "/" + id + "/messages", Map.of("text", "Neu gemessen", "tech", Map.of("Messung", "60")));
        ok(again);
        assertThat(again.body().get("tech").toString()).isEqualTo("{\"Messung\":\"60\"}");
        assertThat(db.sql("SELECT tech_json ->> 'Messung 1' || (SELECT tech_json ->> 'Messung' FROM ticket_messages WHERE ticket_id = :id ORDER BY id DESC LIMIT 1) "
                + "FROM ticket_messages WHERE ticket_id = :id ORDER BY id LIMIT 1").param("id", id).query(String.class).single()).isEqualTo("3860");
        HttpResponse<byte[]> loaded = load(support, TEAM + "/images/" + image);
        assertThat(loaded.statusCode()).isEqualTo(200);
        assertThat(loaded.headers().firstValue("Content-Type").orElse("")).startsWith("image/");
        assertThat(load(stranger, path).statusCode()).isEqualTo(404);

        // Bilder an internen Notizen sieht kein Spieler, die an Antworten schon. Ein Bild allein genügt als Nachricht.
        String secret = image(support, TEAM + "/images");
        ok(support.post(TEAM + "/" + id + "/messages", Map.of("text", "Nur für uns", "note", true, "images", List.of(secret))));
        assertThat(load(player, GAME + "/images/" + secret).statusCode()).isEqualTo(404);
        String shown = image(support, TEAM + "/images");
        ok(support.post(TEAM + "/" + id + "/messages", Map.of("text", "", "note", false, "images", List.of(shown))));
        assertThat(load(player, GAME + "/images/" + shown).statusCode()).isEqualTo(200);
        assertThat(player.get(GAME + "/" + id).body().toString()).contains(shown).doesNotContain(secret);

        assertThat(player.post(GAME + "/" + id + "/messages", Map.of("text", " ", "images", List.of())).status()).as("leer").isEqualTo(400);
        assertThat(player.post(GAME + "/" + id + "/messages", Map.of("text", "noch mal", "images", List.of(image))).status()).as("schon benutzt").isEqualTo(400);
        settings.set("tickets.images", 1);
        List<String> two = List.of(image(player, GAME + "/images"), image(player, GAME + "/images"));
        assertThat(player.post(GAME + "/" + id + "/messages", Map.of("text", "zwei", "images", two)).status()).isEqualTo(400);
        settings.set("tickets.images", 0);
        assertThat(upload(player, GAME + "/images", 60, 40).status()).isEqualTo(403);

        // Bilder aus längst erledigten Tickets verschwinden, die Texte bleiben.
        settings.set("tickets.images", 4);
        put(support, id, Map.of("state", "DONE"));
        db.sql("UPDATE tickets SET closed_at = now() - interval '200 days' WHERE id = :id").param("id", id).update();
        db.sql("UPDATE ticket_images SET created_at = now() - interval '2 days' WHERE uploader_id = :id AND message_id IS NULL").param("id", player.id).update();
        care();
        assertThat(load(support, TEAM + "/images/" + image).statusCode()).isEqualTo(404);
        assertThat(load(player, GAME + "/images/" + two.get(0)).statusCode()).isEqualTo(404);
        assertThat(player.get(GAME + "/" + id).body().toString()).contains("Siehe Bild");
    }

    @Test
    void aWaitingTicketRemindsAndClosesUnlessThePlayerAnswers() {
        Client player = player();
        Client support = admin(Role.SUPPORT);
        long silent = open(player, "Ohne Antwort");
        long answered = open(player, "Mit Antwort");
        for (long id : List.of(silent, answered)) {
            Response sent = support.post(TEAM + "/" + id + "/messages", Map.of("text", "Welcher Browser?", "note", false, "then", "WAITING"));
            ok(sent);
            assertThat(sent.body().at("/ticket/state").asText()).isEqualTo("WAITING");
            assertThat(sent.body().at("/ticket/needsAnswer").asBoolean()).isFalse();
            assertThat(player.get(GAME + "/" + id).body().has("closes")).isTrue();
        }
        ok(player.post(GAME + "/" + answered + "/messages", Map.of("text", "Firefox")));
        assertThat(player.get(GAME + "/" + answered).body().at("/ticket/state").asText()).isNotEqualTo("WAITING");
        assertThat(support.get(TEAM + "/" + answered).body().at("/ticket/needsAnswer").asBoolean()).isTrue();

        care();
        assertThat(player.get(GAME + "/" + silent).body().get("messages")).hasSize(2);
        db.sql("UPDATE tickets SET waiting_since = now() - interval '4 days' WHERE id = :id").param("id", silent).update();
        care();
        care();
        JsonNode reminded = player.get(GAME + "/" + silent).body();
        assertThat(reminded.get("messages")).as("nur eine Erinnerung").hasSize(3);
        assertThat(reminded.at("/messages/2/kind").asText()).isEqualTo("SYSTEM");
        db.sql("UPDATE tickets SET waiting_since = now() - interval '8 days', reminded_at = now() - interval '4 days' WHERE id = :id").param("id", silent).update();
        care();
        JsonNode closed = player.get(GAME + "/" + silent).body();
        assertThat(closed.at("/ticket/state").asText()).isEqualTo("DONE");
        assertThat(closed.has("closes")).isFalse();
        assertThat(player.get(GAME + "/" + answered).body().at("/ticket/state").asText()).isNotEqualTo("DONE");
        // Eine Antwort öffnet es wieder.
        ok(player.post(GAME + "/" + silent + "/messages", Map.of("text", "Jetzt aber")));
        assertThat(player.get(GAME + "/" + silent).body().at("/ticket/state").asText()).isEqualTo("OPEN");
    }

    @Test
    void thePlayerClosesReopensAndRates() {
        Client player = player();
        Client friend = player();
        Client support = admin(Role.SUPPORT);
        long id = open(player, "Hat sich erledigt");
        String path = GAME + "/" + id;
        ok(player.post(path + "/players", Map.of("name", friend.name)));
        assertThat(player.post(path + "/rating", Map.of("stars", 5, "text", "")).status()).as("noch offen").isEqualTo(409);
        assertThat(friend.post(path + "/close", null).status()).isEqualTo(403);
        assertThat(player().post(path + "/close", null).status()).isEqualTo(404);
        assertThat(player.post(path + "/close", null).body().at("/ticket/state").asText()).isEqualTo("DONE");
        assertThat(player.post(path + "/reopen", null).body().at("/ticket/state").asText()).isEqualTo("OPEN");
        assertThat(support.get(TEAM + "/" + id).body().at("/ticket/needsAnswer").asBoolean()).as("das Team erfährt davon").isTrue();
        ok(player.post(path + "/close", null));
        assertThat(friend.post(path + "/rating", Map.of("stars", 1, "text", "")).status()).isEqualTo(403);
        assertThat(player.post(path + "/rating", Map.of("stars", 6, "text", "")).status()).isEqualTo(400);
        ok(player.post(path + "/rating", Map.of("stars", 4, "text", "Schnell geholfen")));
        JsonNode seen = support.get(TEAM + "/" + id).body();
        assertThat(seen.at("/ticket/rating").asInt()).isEqualTo(4);
        assertThat(seen.at("/ticket/ratingText").asText()).isEqualTo("Schnell geholfen");
        assertThat(seen.get("events").size()).isGreaterThanOrEqualTo(3);
        settings.set("feature.ticketRating", false);
        assertThat(player.post(path + "/rating", Map.of("stars", 2, "text", "")).status()).isEqualTo(403);
    }

    @Test
    void whatTheAiHandsOverWaitsForTheTeam() {
        Client player = player();
        Client support = admin(Role.SUPPORT);
        long id = open(player, "Fehler auf der Karte");
        db.sql("INSERT INTO ticket_messages (ticket_id, author, kind, text) VALUES (:id, 'KI', 'AI', 'Versuch es so.')").param("id", id).update();
        assertThat(support.get(TEAM + "/" + id).body().at("/ticket/needsAnswer").asBoolean()).as("die KI kümmert sich").isFalse();
        db.sql("UPDATE tickets SET ai_off = true WHERE id = :id").param("id", id).update();
        assertThat(support.get(TEAM + "/" + id).body().at("/ticket/needsAnswer").asBoolean()).isTrue();
        assertThat(tickets.overdue(24)).noneMatch(t -> t.id() == id);
        db.sql("UPDATE ticket_messages SET created_at = now() - interval '30 hours' WHERE ticket_id = :id").param("id", id).update();
        assertThat(tickets.overdue(24)).anyMatch(t -> t.id() == id);
        tickets.nudged(List.of(id));
        assertThat(tickets.overdue(24)).noneMatch(t -> t.id() == id);
    }

    @Test
    void withoutRemindersWaitingTicketsStillClose() {
        Client player = player();
        Client support = admin(Role.SUPPORT);
        long id = open(player, "Erinnert und dann still");
        put(support, id, Map.of("state", "WAITING"));
        db.sql("UPDATE tickets SET waiting_since = now() - interval '20 days', reminded_at = now() WHERE id = :id").param("id", id).update();
        care();
        assertThat(player.get(GAME + "/" + id).body().at("/ticket/state").asText()).as("erst einen Tag nach der Erinnerung").isEqualTo("WAITING");
        settings.set("tickets.remindDays", 0);
        care();
        assertThat(player.get(GAME + "/" + id).body().at("/ticket/state").asText()).isEqualTo("DONE");
    }

    @Test
    void whatTheTeamNotesStaysWithTheTeam() {
        Client player = player();
        Client support = admin(Role.SUPPORT);
        long id = open(player, "Dringend bitte");
        JsonNode changed = put(support, id, Map.of("priority", "URGENT", "addLabel", " Karte ", "assigneeId", support.id));
        assertThat(changed.at("/ticket/priority").asText()).isEqualTo("URGENT");
        assertThat(texts(changed.get("events"), "actor")).contains(support.name);
        put(support, id, Map.of("addLabel", "Karte"));
        put(support, id, Map.of("addLabel", "Unsinn"));
        put(support, id, Map.of("addLabel", "Handy"));
        assertThat(put(support, id, Map.of("removeLabel", "Unsinn")).at("/ticket/labels").toString()).isEqualTo("[\"Handy\",\"Karte\"]");
        String seen = player.get(GAME + "/" + id).body() + player.get(GAME).body().toString();
        assertThat(seen).doesNotContain("URGENT", "Handy", support.name, "events");

        assertThat(support.get(TEAM + "?priority=URGENT&label=Handy&assignee=" + support.id + "&q=" + player.name).body()).hasSize(1);
        assertThat(support.get(TEAM + "?assignee=0&q=" + player.name).body()).isEmpty();
        assertThat(support.get(TEAM + "?needsAnswer=true&order=PRIORITY&q=" + player.name).body()).hasSize(1);
        assertThat(support.get(TEAM + "/counts").body().at("/load/urgent").asLong()).isPositive();
        assertThat(support.get(TEAM + "/options").body().get("labels").toString()).contains("Handy");
        assertThat(support.send("PUT", TEAM + "/" + id, Map.of("priority", "SOFORT"), true).status()).isEqualTo(400);
        assertThat(support.send("PUT", TEAM + "/" + id, Map.of("addLabel", "x".repeat(80)), true).status()).isEqualTo(400);
    }

    @Test
    void collectedTicketsGetTheSameAnswer() {
        Client first = player();
        Client second = player();
        Client third = player();
        Client support = admin(Role.SUPPORT);
        long main = open(first, "Karte ist weg");
        long same = open(second, "Karte weg");
        long done = open(third, "Keine Karte");
        assertThat(support.send("PUT", TEAM + "/" + main, Map.of("parentId", main), true).status()).isEqualTo(400);
        Response bulk = support.post(TEAM + "/bulk", Map.of("ids", List.of(same, done), "parentId", main, "addLabel", "Karte"));
        ok(bulk);
        assertThat(bulk.body().get("changed").asInt()).isEqualTo(2);
        assertThat(support.send("PUT", TEAM + "/" + main, Map.of("parentId", same), true).status()).as("keine Ketten").isEqualTo(409);
        put(support, done, Map.of("state", "DONE"));
        assertThat(support.get(TEAM + "/" + main).body().get("related")).hasSize(2);
        assertThat(second.get(GAME + "/" + same).body().toString()).as("andere Spieler bleiben verborgen").doesNotContain(first.name, "parentId");

        ok(support.post(TEAM + "/" + main + "/messages", Map.of("text", "Ist behoben.", "note", false, "then", "DONE", "related", true)));
        assertThat(first.get(GAME + "/" + main).body().toString()).contains("Ist behoben.", "\"DONE\"");
        assertThat(second.get(GAME + "/" + same).body().toString()).contains("Ist behoben.", "\"DONE\"");
        assertThat(third.get(GAME + "/" + done).body().toString()).as("war schon erledigt").doesNotContain("Ist behoben.");
        // Eine interne Notiz geht nie an andere Tickets.
        ok(second.post(GAME + "/" + same + "/reopen", null));
        assertThat(support.post(TEAM + "/" + main + "/messages", Map.of("text", "Nur hier", "note", true, "related", true)).status()).isEqualTo(400);
        ok(support.post(TEAM + "/" + main + "/messages", Map.of("text", "Nur hier", "note", true)));
        assertThat(support.get(TEAM + "/" + same).body().toString()).doesNotContain("Nur hier");
        put(support, same, Map.of("parentId", 0));
        assertThat(support.get(TEAM + "/" + main).body().get("related")).hasSize(1);
    }

    @Test
    void theTeamSeesWhoElseIsThereAndSharesTemplates() {
        Client player = player();
        Client support = admin(Role.SUPPORT);
        Client other = admin(Role.SUPPORT);
        long id = open(player, "Zu zweit");
        assertThat(support.post(TEAM + "/" + id + "/presence", Map.of("typing", true)).body().get("others")).isEmpty();
        JsonNode seen = other.post(TEAM + "/" + id + "/presence", Map.of("typing", false)).body();
        assertThat(texts(seen.get("others"), "name")).containsExactly(support.name);
        assertThat(seen.at("/others/0/typing").asBoolean()).isTrue();

        Map<String, String> template = Map.of("title", "Cache leeren", "category", "BUG", "text", "Hallo {spieler}, bitte neu laden.");
        assertThat(support.get(TEAM + "/options").body().get("templates")).isNotEmpty();
        assertThat(support.post(TEAM + "/templates", template).status()).as("ohne Recht für Inhalte").isEqualTo(403);
        Client owner = admin(Role.OWNER);
        Response saved = owner.post(TEAM + "/templates", template);
        ok(saved);
        JsonNode own = StreamSupport.stream(saved.body().spliterator(), false).filter(t -> t.get("title").asText().equals("Cache leeren")).findFirst().orElseThrow();
        String path = TEAM + "/templates/" + own.get("id").asLong();
        ok(owner.send("PUT", path, Map.of("title", "Neu laden", "text", "Bitte neu laden."), true));
        assertThat(texts(support.get(TEAM + "/options").body().get("templates"), "title")).contains("Neu laden").doesNotContain("Cache leeren");
        ok(delete(owner, path));
        assertThat(delete(owner, path).status()).isEqualTo(404);
        assertThat(player.get(TEAM + "/" + id).status()).isEqualTo(404);
        assertThat(player.get(TEAM + "/images/00000000-0000-0000-0000-000000000000").status()).isEqualTo(404);
    }

    @Test
    void answeringADoneTicketCountsAgainstTheLimit() {
        Client player = player();
        long most = settings.getLong("tickets.maxOpen");
        try {
            settings.set("tickets.maxOpen", 1);
            long done = open(player, "Erledigt");
            ok(player.post(GAME + "/" + done + "/messages", Map.of("text", "Noch etwas.")));
            ok(player.post(GAME + "/" + done + "/close", null));
            long current = open(player, "Neu");
            assertThat(player.post(GAME + "/" + done + "/messages", Map.of("text", "Doch noch nicht.")).status()).isEqualTo(409);
            ok(player.post(GAME + "/" + current + "/messages", Map.of("text", "Das hier läuft ja.")));
            ok(player.post(GAME + "/" + current + "/close", null));
            ok(player.post(GAME + "/" + done + "/messages", Map.of("text", "Jetzt aber.")));
        } finally {
            settings.set("tickets.maxOpen", most);
        }
    }
}
