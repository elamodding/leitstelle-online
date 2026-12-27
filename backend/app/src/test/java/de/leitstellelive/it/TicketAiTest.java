package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.recruiting.AiSettings;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Die KI antwortet in Tickets, bis das Team übernimmt. */
class TicketAiTest extends AdminFixtures {

    private static final String TEAM = "/api/v1/admin/tickets/";

    @Autowired
    private AiSettings ai;
    @Autowired
    private StringRedisTemplate redis;
    private HttpServer provider;
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private volatile Function<String, Map<String, Object>> answer = q -> Map.of("answer", "Antwort auf: " + q, "solved", false, "team", false);
    private Client player;

    @BeforeEach
    void startProvider() throws IOException {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", exchange -> {
            String text = mapper.readTree(exchange.getRequestBody()).at("/messages/1/content").asText();
            // Im Hintergrund fragt das Spiel dieselbe KI auch nach Funksprüchen.
            boolean ticket = text.contains("\n\nTICKET\n");
            if (ticket) {
                asked.add(text);
            }
            Map<String, Object> reply = ticket ? answer.apply(text.substring(text.lastIndexOf("\nSpieler: ") + 10)) : null;
            byte[] body = reply == null ? "{}".getBytes(StandardCharsets.UTF_8) : mapper.writeValueAsBytes(Map.of("choices", List.of(Map.of("finish_reason", "stop",
                    "message", Map.of("content", mapper.writeValueAsString(reply))))));
            exchange.sendResponseHeaders(reply == null ? 500 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        provider.start();
        ai.save("test-schluessel", "test-modell", "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1");
        redis.delete("leitstelle:rate:ticketai");
        // Tickets aus anderen Tests bekommen keine Antwort.
        db.sql("UPDATE tickets SET ai_off = true").update();
        player = player();
    }

    @AfterEach
    void stopProvider() {
        provider.stop(0);
        ai.off();
        db.sql("DELETE FROM ai_settings").update();
        settings.set("feature.ticketAi", true);
        settings.set("tickets.aiAnswers", 12);
        redis.delete("leitstelle:rate:ticketai");
    }

    private long ticket(String text) {
        return player.post("/api/v1/tickets", Map.of("category", "QUESTION", "subject", "Einsätze weg", "text", text)).body().at("/ticket/id").asLong();
    }

    private void write(Client client, long id, String text) {
        ok(client.post("/api/v1/tickets/" + id + "/messages", Map.of("text", text)));
    }

    private JsonNode thread(long id) {
        return player.get("/api/v1/tickets/" + id).body();
    }

    private int answers(long id) {
        return db.sql("SELECT count(*) FROM ticket_messages WHERE ticket_id = :id AND kind = 'AI'").param("id", id).query(Integer.class).single();
    }

    private boolean read(long id) {
        return db.sql("SELECT ai_seen >= (SELECT max(id) FROM ticket_messages WHERE ticket_id = :id AND kind = 'PLAYER') FROM tickets WHERE id = :id").param("id", id)
                .query(Boolean.class).single();
    }

    @Test
    void theAiTalksUntilTheProblemIsSolved() {
        assertThat(player.get("/api/v1/world").body().at("/features/ticketAi").asBoolean()).isTrue();
        long id = ticket("Löschen sich Einsätze alleine wieder?");
        eventually().until(() -> answers(id) == 1);
        assertThat(asked.get(0)).contains("Thema: Frage", "Betreff: Einsätze weg", "Löschen sich Einsätze von selbst").contains("SCHLIESSEN\nnein").doesNotContain(player.name);
        assertThat(player.get("/api/v1/world").body().get("unreadTickets").asInt()).isEqualTo(1);
        assertThat(thread(id).get("ai").asBoolean()).isTrue();
        JsonNode first = thread(id).at("/messages/1");
        assertThat(first.get("kind").asText()).isEqualTo("AI");
        assertThat(first.get("text").asText()).startsWith("Antwort auf: Löschen sich");

        // Eine Freundin im Ticket kann es nicht schließen, auch wenn die KI es so versteht.
        Client friend = player();
        ok(player.post("/api/v1/tickets/" + id + "/players", Map.of("name", friend.name)));
        answer = q -> Map.of("answer", "Prima, ich schließe.", "solved", true);
        write(friend, id, "Bei mir geht es, erledigt! Danke @Hilfsbereit, schreib an a.b@example.org");
        eventually().until(() -> answers(id) == 2);
        assertThat(asked.get(1)).contains("SCHLIESSEN\nnein", "Danke @jemand, schreib an [E-Mail]").doesNotContain("Hilfsbereit", "example.org");
        assertThat(thread(id).at("/ticket/state").asText()).isEqualTo("OPEN");

        write(player, id, "Danke, mein Problem ist gelöst.");
        eventually().until(() -> value("SELECT state FROM tickets WHERE id = :id", id, String.class).equals("DONE"));
        assertThat(asked.get(2)).contains("SCHLIESSEN\nja", "VERLAUF\nSpieler: Löschen sich", "\nDu: Antwort auf: Löschen sich", "\nSpieler: Danke, mein Problem ist gelöst.");
        assertThat(thread(id).at("/messages/5/text").asText()).isEqualTo("Prima, ich schließe.");

        // Eine neue Nachricht öffnet das Ticket wieder, und die KI hilft weiter.
        answer = q -> Map.of("answer", "Oh, was ist passiert?");
        write(player, id, "Doch nicht.");
        eventually().until(() -> answers(id) == 4);
        assertThat(thread(id).at("/ticket/state").asText()).isEqualTo("OPEN");
    }

    @Test
    void theAiFallsSilentOnceTheTeamTakesOver() throws Exception {
        Client support = admin(Role.SUPPORT);
        // Ein frisches Ticket gilt nie als gelöst, auch wenn die KI es behauptet.
        answer = q -> Map.of("answer", "Hallo!", "solved", true);
        long claimed = ticket("Hilfe");
        eventually().until(() -> answers(claimed) == 1);
        assertThat(thread(claimed).at("/ticket/state").asText()).isEqualTo("OPEN");
        ok(support.send("PUT", TEAM + claimed, Map.of("state", "IN_PROGRESS", "assigneeId", support.id), true));
        write(player, claimed, "Bist du noch da?");

        long answered = ticket("Hilfe");
        ok(support.post(TEAM + answered + "/messages", Map.of("text", "Ich sehe es mir an.", "note", false)));

        // Der Spieler möchte lieber mit Menschen sprechen.
        answer = q -> Map.of("answer", "Gern, das Team meldet sich.", "team", true);
        long human = ticket("Ich will einen Menschen!");
        eventually().until(() -> answers(human) == 1);
        write(player, human, "Hallo?");
        assertThat(thread(human).get("ai").asBoolean()).isFalse();
        assertThat(thread(claimed).get("ai").asBoolean()).isFalse();

        // Störung: Das Ticket bleibt einfach offen.
        answer = q -> null;
        long broken = ticket("Hilfe");
        eventually().until(() -> read(broken));
        Thread.sleep(4000);
        assertThat(answers(claimed)).isEqualTo(1);
        assertThat(answers(answered)).isZero();
        assertThat(answers(human)).isEqualTo(1);
        assertThat(answers(broken)).isZero();
        assertThat(thread(broken).at("/ticket/state").asText()).isEqualTo("OPEN");
        assertThat(asked).hasSize(3);
    }

    @Test
    void theAiKeepsToItsLimitsAndCanBeSwitchedOff() throws Exception {
        settings.set("tickets.aiAnswers", 1);
        long id = ticket("Eine Frage");
        eventually().until(() -> answers(id) == 1);
        write(player, id, "Noch eine Frage");
        eventually().until(() -> read(id));
        assertThat(answers(id)).isEqualTo(1);
        assertThat(thread(id).get("ai").asBoolean()).isFalse();

        // Einer allein verbraucht nicht die Antworten aller.
        settings.set("tickets.aiPerPlayer", 1);
        long second = ticket("Noch ein Ticket");
        eventually().until(() -> read(second));
        assertThat(answers(second)).isZero();
        settings.set("tickets.aiPerPlayer", 40);

        settings.set("feature.ticketAi", false);
        assertThat(player.get("/api/v1/world").body().at("/features/ticketAi").asBoolean()).isFalse();
        long quiet = ticket("Niemand da?");
        Thread.sleep(4000);
        assertThat(answers(quiet)).isZero();
        assertThat(asked).hasSize(1);
    }
}
