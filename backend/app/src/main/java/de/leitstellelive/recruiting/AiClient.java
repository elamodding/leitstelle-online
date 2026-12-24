package de.leitstellelive.recruiting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

/**
 * Schmaler Zugang zu einem Sprachmodell über die verbreitete Schnittstelle „chat/completions“. Google Gemini,
 * Mistral und Groq bieten sie an, ebenso eine eigene KI auf dem Server.
 */
class AiClient {

    /** Der Dienst hat mit einem Fehler geantwortet. */
    static class StatusException extends IOException {
        final int status;

        StatusException(int status) {
            super("HTTP " + status);
            this.status = status;
        }
    }

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final int MAX_TOKENS = 3000;

    private final ObjectMapper mapper = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String key;
    private final String url;

    /** @param url Adresse bis vor {@code /chat/completions} */
    AiClient(String key, String url) {
        this.key = key;
        this.url = url.replaceAll("/+$", "");
    }

    /** @return Kennungen der Modelle, die dieser Schlüssel nutzen darf */
    List<String> models() throws IOException, InterruptedException {
        JsonNode data = send(request("/models").GET().build()).path("data");
        return StreamSupport.stream(data.spliterator(), false).filter(m -> m.path("active").asBoolean(true))
                .map(m -> m.path("id").asText().replaceFirst("^models/", "")).distinct().sorted().toList();
    }

    /** Verlangt ein JSON-Objekt als Antwort. Leer, wenn das Modell nicht regulär fertig wurde. */
    JsonNode ask(String model, String instructions, String text) throws IOException, InterruptedException {
        return ask(model, instructions, text, MAX_TOKENS, TIMEOUT);
    }

    /** @param maxTokens Grenze der Antwort, manche Modelle zählen ihre Überlegungen mit */
    JsonNode ask(String model, String instructions, String text, int maxTokens, Duration timeout) throws IOException, InterruptedException {
        String body = mapper.writeValueAsString(Map.of("model", model, "max_tokens", maxTokens,
                "response_format", Map.of("type", "json_object"),
                "messages", List.of(Map.of("role", "system", "content", instructions),
                        Map.of("role", "user", "content", text))));
        JsonNode choice = send(request("/chat/completions").timeout(timeout).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build()).path("choices").path(0);
        return choice.path("finish_reason").asText().equals("stop")
                ? mapper.readTree(choice.path("message").path("content").asText()) : mapper.missingNode();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(url + path)).timeout(TIMEOUT).header("Authorization", "Bearer " + key);
    }

    private JsonNode send(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new StatusException(response.statusCode());
        }
        return mapper.readTree(response.body());
    }
}
