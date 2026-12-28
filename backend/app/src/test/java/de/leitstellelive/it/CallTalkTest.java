package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.recruiting.AiSettings;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.ApplicationContext;

/** Eigene Fragen an den Anrufer, mit einer nachgebauten KI und ohne. */
class CallTalkTest extends AllianceFixtures {

    private static final String ADDRESS = "Teststraße 1";

    @Autowired
    AiSettings ai;
    @Autowired
    StringRedisTemplate redis;
    @Autowired
    ApplicationContext context;
    private HttpServer provider;
    private volatile JsonNode sent;
    private volatile int status = 200;
    private volatile Object answer = Map.of();
    private final AtomicInteger requests = new AtomicInteger();

    @BeforeEach
    void startProvider() throws IOException {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", exchange -> {
            String asked = mapper.readTree(exchange.getRequestBody()).at("/messages/1/content").asText();
            // Offene Tickets anderer Tests fragen dieselbe KI, gezählt werden nur Notrufe.
            if (asked.contains("\"gespraech\"")) {
                requests.incrementAndGet();
                sent = mapper.readTree(asked);
            }
            byte[] body = mapper.writeValueAsString(Map.of("choices", List.of(Map.of("finish_reason", "stop",
                    "message", Map.of("content", mapper.writeValueAsString(answer)))))).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        provider.start();
        ai.save("test-schluessel", "test-modell", "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1");
        ReflectionTestUtils.setField(context.getBean("callerVoice"), "pausedUntil", 0L);
        redis.delete("leitstelle:rate:callai");
    }

    @AfterEach
    void stopProvider() {
        provider.stop(0);
        ai.off();
        db.sql("DELETE FROM ai_settings").update();
        settings.set("calls.ai", true);
        settings.set("calls.aiPerDay", 1000);
        settings.set("calls.maxTurns", 20);
        settings.set("feature.callTalk", true);
        redis.delete("leitstelle:rate:callai");
    }

    private MissionTemplate template(String key) {
        return catalog.missionTemplates().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
    }

    private long call(Client client) {
        long mission = missions.create(client.id, template("rd-fahrradsturz"), SCENE, ADDRESS,
                List.of(template("rd-fahrradsturz"), template("b1-muellbehaelter"), template("h1-baum")));
        ok(client.post("/api/v1/missions/" + mission + "/call/answer", null));
        return mission;
    }

    private Response say(Client client, long mission, String text) {
        return client.post("/api/v1/missions/" + mission + "/call/talk", Map.of("text", text));
    }

    private JsonNode answers(Client client, long mission) {
        return missionView(client, mission).at("/call/answers");
    }

    @Test
    void theAiPlaysTheCallerWithinTheFacts() {
        Client player = player();
        long mission = call(player);
        ok(player.post("/api/v1/missions/" + mission + "/call/questions", Map.of("question", "WHAT")));
        answer = Map.of("antwort", "Er atmet, aber er stöhnt ganz schlimm!", "themen", List.of("BREATHING", "QUATSCH"));
        ok(say(player, mission, "Atmet er normal?"));

        assertThat(sent.at("/fakten/LOCATION").asText()).contains(ADDRESS);
        assertThat(sent.at("/gespraech")).hasSize(2);
        assertThat(sent.at("/disponent").asText()).isEqualTo("Atmet er normal?");
        assertThat(sent.toString()).as("kein Name des Spielers, keine Lösung").doesNotContain(player.name, "rd-fahrradsturz");
        JsonNode reply = answers(player, mission).get(1);
        assertThat(reply.get("text").asText()).isEqualTo("Er atmet, aber er stöhnt ganz schlimm!");
        assertThat(reply.get("said").asText()).isEqualTo("Atmet er normal?");
        assertThat(reply.get("topics")).extracting(JsonNode::asText).containsExactly("BREATHING");
        assertThat(missionView(player, mission).get("address").asText()).as("Ort noch unbekannt").isEmpty();
    }

    @Test
    void theLocationCountsOnlyWithTheAddress() {
        Client player = player();
        long first = call(player);
        answer = Map.of("antwort", "Hier an der Ecke, kommen Sie schnell!", "themen", List.of("LOCATION"));
        ok(say(player, first, "Wo sind Sie?"));
        assertThat(answers(player, first).get(0).get("text").asText()).contains("an der Ecke", ADDRESS);
        assertThat(missionView(player, first).get("address").asText()).isEqualTo(ADDRESS);

        long second = call(player);
        answer = Map.of("antwort", "Wir stehen vor der teststraße 1.", "themen", List.of());
        ok(say(player, second, "Wo sind Sie?"));
        assertThat(missionView(player, second).get("address").asText()).isEqualTo(ADDRESS);
        ok(player.post("/api/v1/missions/" + second + "/call/classification", Map.of("template", "h1-baum")));
    }

    @Test
    void fixedAnswersStepInWhenTheAiFails() {
        Client player = player();
        long mission = call(player);
        status = 429;
        ok(say(player, mission, "Wo genau ist das?"));
        ok(say(player, mission, "Tralala"));
        assertThat(requests).as("nach dem Fehler ist Pause").hasValue(1);
        assertThat(answers(player, mission).get(0).get("text").asText()).contains(ADDRESS);
        assertThat(settings.getStrings("texts.call.misheard")).contains(answers(player, mission).get(1).get("text").asText());
    }

    @Test
    void uselessAnswersAndLimitsLeadToFixedAnswers() {
        Client player = player();
        long mission = call(player);
        answer = Map.of("antwort", "x".repeat(500));
        ok(say(player, mission, "Wo genau ist das?"));
        assertThat(requests).hasValue(1);
        assertThat(answers(player, mission).get(0).get("text").asText()).contains(ADDRESS);
        settings.set("calls.aiPerDay", 1);
        ok(say(player, mission, "Wo genau ist das?"));
        settings.set("calls.aiPerDay", 1000);
        settings.set("calls.ai", false);
        ok(say(player, mission, "Wo genau ist das?"));
        assertThat(requests).hasValue(1);

        settings.set("calls.maxTurns", 3);
        assertThat(say(player, mission, "Und sonst?").status()).isEqualTo(409);
        settings.set("feature.callTalk", false);
        assertThat(say(player, mission, "Und sonst?").status()).isEqualTo(409);
    }

    @Test
    void onlyTheOwnerTalksAndOnlyDuringTheCall() {
        Client player = player();
        long mission = call(player);
        assertThat(say(player(), mission, "Hallo?").status()).isEqualTo(404);
        assertThat(say(player, mission, " ").status()).isEqualTo(400);
        assertThat(say(player, mission, "x".repeat(201)).status()).isEqualTo(400);
        ok(player.post("/api/v1/missions/" + mission + "/call/questions", Map.of("question", "LOCATION")));
        ok(player.post("/api/v1/missions/" + mission + "/call/classification", Map.of("template", "h1-baum")));
        assertThat(say(player, mission, "Hallo?").status()).isEqualTo(409);
        assertThat(requests).hasValue(0);
    }
}
