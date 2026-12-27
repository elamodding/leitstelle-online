package de.leitstellelive.speech;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.StreamSupport;

/** Schmaler Zugang zu ElevenLabs: Stimmen und Modelle auflisten, einen Satz sprechen lassen. */
class SpeechClient {

    /** Der Dienst hat mit einem Fehler geantwortet. */
    static class StatusException extends IOException {
        final int status;

        StatusException(int status) {
            super("HTTP " + status);
            this.status = status;
        }
    }

    private static final Duration TIMEOUT = Duration.ofSeconds(12);
    /** Kleine Dateien, am Telefon klingt mehr ohnehin nicht durch. */
    private static final String FORMAT = "mp3_22050_32";
    private static final int MAX_BYTES = 2_000_000;
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private final ObjectMapper mapper = new ObjectMapper();
    private final String url;
    private final String key;

    SpeechClient(String url, String key) {
        this.url = url;
        this.key = key;
    }

    List<SpeechSettings.Voice> voices() throws IOException, InterruptedException {
        return list(json("/v1/voices").path("voices")).stream().map(v -> new SpeechSettings.Voice(v.path("voice_id").asText(),
                v.path("name").asText(), v.at("/labels/gender").asText(""), v.at("/labels/age").asText(""),
                v.at("/labels/language").asText(""))).toList();
    }

    List<SpeechSettings.Model> models() throws IOException, InterruptedException {
        return list(json("/v1/models")).stream().filter(m -> m.path("can_do_text_to_speech").asBoolean())
                .filter(m -> list(m.path("languages")).stream().anyMatch(l -> l.path("language_id").asText().equals("de")))
                .map(m -> new SpeechSettings.Model(m.path("model_id").asText(), m.path("name").asText())).toList();
    }

    byte[] speak(String voice, String model, String text) throws IOException, InterruptedException {
        Map<String, Object> body = new HashMap<>(Map.of("text", text, "model_id", model));
        // Andere Modelle erkennen die Sprache selbst und lehnen die Angabe ab.
        if (model.endsWith("_v2_5")) {
            body.put("language_code", "de");
        }
        HttpResponse<byte[]> response = send(request("/v1/text-to-speech/" + voice + "?output_format=" + FORMAT)
                .header("Content-Type", "application/json").header("Accept", "audio/mpeg")
                .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body))).build(), HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) {
            throw new StatusException(response.statusCode());
        }
        if (response.body().length == 0 || response.body().length > MAX_BYTES) {
            throw new IOException("Unerwartete Größe der Aufnahme");
        }
        return response.body();
    }

    /** Das Zeitlimit der Anfrage endet mit den Kopfzeilen, hier gilt es für die ganze Antwort. */
    private static <T> HttpResponse<T> send(HttpRequest request, HttpResponse.BodyHandler<T> handler) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<T>> answer = HTTP.sendAsync(request, handler);
        try {
            return answer.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new IOException("Zeitüberschreitung", e);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof IOException cause ? cause : new IOException("Anfrage fehlgeschlagen", e.getCause());
        } finally {
            answer.cancel(true);
        }
    }

    private static List<JsonNode> list(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).toList();
    }

    private JsonNode json(String path) throws IOException, InterruptedException {
        HttpResponse<String> response = send(request(path).GET().build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new StatusException(response.statusCode());
        }
        return mapper.readTree(response.body());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(url + path)).timeout(TIMEOUT).header("xi-api-key", key);
    }
}
