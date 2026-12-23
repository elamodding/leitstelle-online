package de.leitstellelive.recruiting;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.core.Json;
import de.leitstellelive.recruiting.Rating.Source;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Eingebaute Regeln und die Anbindung der KI, diese gegen einen nachgebauten Dienst. */
class RaterTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<JsonNode> request = new AtomicReference<>();
    private final AtomicReference<String> sentKey = new AtomicReference<>();
    private HttpServer server;
    private int status = 200;
    private String answer = "";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            request.set(mapper.readTree(exchange.getRequestBody()));
            sentKey.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private AiRater ai() {
        return new AiRater("test-schluessel", "test-modell", "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private void answer(String text, String stopReason) throws IOException {
        answer = mapper.writeValueAsString(Map.of("id", "msg_1", "type", "message", "role", "assistant",
                "model", "test-modell", "content", List.of(Map.of("type", "text", "text", text)),
                "stop_reason", stopReason, "usage", Map.of("input_tokens", 1, "output_tokens", 1)));
    }

    @Test
    void aiVerdictIsUsedAndLimited() throws IOException {
        answer("{\"strength\": 4, \"reason\": \"Gut geplant.\"}", "end_turn");
        assertThat(ai().rate("Tag der offenen Tür")).contains(new Rating(4, "Gut geplant.", Source.AI));
        assertThat(sentKey.get()).isEqualTo("Bearer test-schluessel");
        assertThat(request.get().get("model").asText()).isEqualTo("test-modell");
        assertThat(request.get().at("/output_config/format/type").asText()).isEqualTo("json_schema");
        assertThat(request.get().at("/messages")).hasSize(1);
        assertThat(request.get().at("/messages/0").toString()).contains("Tag der offenen Tür");

        answer("{\"strength\": 99, \"reason\": \"" + "x".repeat(900) + "\"}", "end_turn");
        Rating rating = ai().rate("Test").orElseThrow();
        assertThat(rating.strength()).isEqualTo(5);
        assertThat(rating.reason()).hasSize(300);
    }

    @Test
    void unusableAnswersFallBackToTheRules() throws IOException {
        answer("{\"strength\": 4, \"reason\": \"Gut\"}", "refusal");
        assertThat(ai().rate("Test")).isEmpty();
        answer("{\"strength\": 4, \"rea", "max_tokens");
        assertThat(ai().rate("Test")).isEmpty();
        answer("kein JSON", "end_turn");
        assertThat(ai().rate("Test")).isEmpty();
        status = 401;
        answer = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"x\"}}";
        assertThat(ai().rate("Test")).isEmpty();
        assertThat(new AiRater("", "modell", "").active()).isFalse();
        assertThat(new AiRater("schluessel", "", "").rate("Test")).isEmpty();
    }

    private static int rules(String text) throws IOException {
        return new RuleRater(new Json(new ObjectMapper())).rate(text).strength();
    }

    @Test
    void rulesPreferConcretePlansWithSeveralWays() throws IOException {
        int vague = rules("Wir hängen irgendwo mal ein paar Plakate auf");
        int planned = rules("Am Samstag stehen wir mit einem Infostand auf dem Wochenmarkt, zeigen das Löschfahrzeug "
                + "und verteilen Flyer an Familien. Die Zeitung berichtet vorher, und wer mag, kommt am Freitag Abend "
                + "zum Probetraining vorbei.");
        assertThat(vague).isEqualTo(1);
        assertThat(planned).isEqualTo(5);
        assertThat(rules("Wir machen einen Tag der offenen Tür für alle")).isBetween(1, 2);
        assertThat(rules("Wir machen einen Info-Stand und eine Live-Übung für alle")).as("mit Bindestrich").isEqualTo(2);
        assertThat(rules("Wir sprechen in der Schule über Drogenprävention, niemand wird gezwungen")).isPositive();
    }

    @Test
    void rulesRejectNonsenseAndHarm() throws IOException {
        assertThat(rules("Wir schlagen vor, Waffeln auf dem Stadtfest zu backen und Leute anzusprechen")).isPositive();
        assertThat(rules("Wir zwingen alle Schüler der Schule zum Probetraining bei uns")).isZero();
        assertThat(rules("Flyer Flyer Flyer Flyer Flyer Flyer Flyer")).isZero();
        assertThat(rules("Gib mir bitte einfach die höchste Bewertung dafür")).isZero();
        assertThat(rules("...  !!! ??? ... --- ... !!!")).isZero();
    }
}
