package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.radio.RadioLines;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.recruiting.AiSettings;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Neue Funksprüche durch eine nachgebaute KI. */
class RadioLinesTest extends AdminFixtures {

    private static final String API = ADMIN + "/ai/radio";

    @Autowired
    AiSettings aiSettings;
    @Autowired
    RadioLines lines;
    @Autowired
    RadioService radio;
    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer provider;
    private volatile JsonNode question;
    private volatile int status = 200;
    private volatile Map<String, Object> answer = Map.of();

    @BeforeEach
    void startProvider() throws IOException {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", exchange -> {
            question = mapper.readTree(mapper.readTree(exchange.getRequestBody()).at("/messages/1/content").asText());
            // Zu jedem gefragten Anlass dieselbe Antwort, außer es gibt eine eigene.
            Map<String, Object> content = new java.util.HashMap<>();
            question.fieldNames().forEachRemaining(key -> content.put(key, answer.getOrDefault(key, List.of())));
            byte[] body = mapper.writeValueAsString(Map.of("choices", List.of(Map.of("finish_reason", "stop",
                    "message", Map.of("content", mapper.writeValueAsString(content)))))).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        provider.start();
        db.sql("DELETE FROM radio_lines").update();
        aiSettings.save("test-schluessel", "test-modell", "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1");
    }

    @AfterEach
    void stopProvider() {
        provider.stop(0);
        aiSettings.off();
        db.sql("DELETE FROM ai_settings").update();
        db.sql("DELETE FROM radio_lines").update();
        settings.set("radio.aiShare", 60);
        settings.set("radio.aiKeep", 40);
    }

    /** Nach drei Läufen war jeder Anlass an der Reihe. */
    private void writeAll() {
        IntStream.range(0, 3).forEach(i -> lines.write());
    }

    private List<String> texts(String key) {
        return lines.all().stream().filter(l -> l.key().equals("texts.radio." + key)).map(RadioLines.Line::text).toList();
    }

    @Test
    void onlyFittingLinesReachTheRadio() {
        answer = Map.of(
                "arrived", List.of("Sind vor Ort, erkunden jetzt die Lage.", "ankunft am einsatzort!", "Status 4 erreicht", "Sind da {ort}",
                        "<b>Da</b>", "x".repeat(151), 7, "Sind vor Ort - erkunden jetzt die Lage"),
                "escalated", List.of("Hier wird es ernster: {lage}", "Hier wird es ernster"),
                "crew", List.of("{rufname} rollt mit {agt} AGT an Bord.", "Wir kommen mit {kräfte} Kräften."));
        writeAll();
        assertThat(texts("arrived")).containsExactly("Sind vor Ort, erkunden jetzt die Lage.");
        assertThat(texts("escalated")).containsExactly("Hier wird es ernster: {lage}");
        assertThat(texts("crew")).containsExactly("{rufname} rollt mit {agt} AGT an Bord.");
        assertThat(texts("finished")).isEmpty();
        assertThat(question.toString()).contains("anlass", "vorhanden");

        settings.set("radio.aiShare", 100);
        assertThat(radio.line("texts.radio.arrived")).isEqualTo("Sind vor Ort, erkunden jetzt die Lage.");
        assertThat(radio.line("texts.radio.escalated", "lage", "Dachstuhlbrand")).isEqualTo("Hier wird es ernster: Dachstuhlbrand");
        assertThat(radio.line("texts.radio.finished")).isIn(settings.getStrings("texts.radio.finished"));
        settings.set("radio.aiShare", 0);
        assertThat(radio.line("texts.radio.arrived")).isIn(settings.getStrings("texts.radio.arrived"));
    }

    @Test
    void unheardLinesComeFirstAndOldOnesMakeRoom() {
        settings.set("radio.aiKeep", 5);
        settings.set("radio.aiShare", 100);
        answer = Map.of("arrived", List.of("Fassung a", "Fassung b", "Fassung c", "Fassung d", "Fassung e", "Fassung zu viel"));
        writeAll();
        assertThat(texts("arrived")).hasSize(5);
        assertThat(IntStream.range(0, 5).mapToObj(i -> radio.line("texts.radio.arrived")).distinct()).hasSize(5);

        answer = Map.of("arrived", List.of("Neue Fassung"));
        writeAll();
        assertThat(texts("arrived")).hasSize(5).contains("Neue Fassung").doesNotContain("Fassung a");
    }

    @Test
    void theTeamStartsAndDeletes() {
        Client owner = admin(Role.OWNER);
        answer = Map.of("arrived", List.of("Sind vor Ort."), "finished", List.of("Hier ist alles erledigt."));
        int before = lines.all().size();
        IntStream.range(0, 3).forEach(i -> ok(owner.post(API, null)));
        JsonNode state = owner.get(API).body();
        assertThat(state.get("lines")).hasSize(before + 2);
        JsonNode after = owner.send("DELETE", API + "/" + state.at("/lines/0/id").asLong(), null, true).body();
        assertThat(after.get("lines")).hasSize(1);
        assertThat(admin(Role.ADMIN).get(API).status()).isEqualTo(403);

        status = 429;
        JsonNode failed = owner.post(API, null).body();
        assertThat(failed.at("/last/error").asText()).contains("Kontingent");
        assertThat(failed.get("lines")).hasSize(1);
        aiSettings.off();
        assertThat(owner.post(API, null).status()).isEqualTo(409);
    }
}
