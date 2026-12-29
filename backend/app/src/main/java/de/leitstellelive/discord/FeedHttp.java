package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Kurze Abrufe bei TikTok und Instagram. Weiterleitungen folgt es nicht, und in Fehlern steht nie die Adresse, denn sie kann einen Zugangsschlüssel enthalten. */
final class FeedHttp {

    record Image(String name, byte[] bytes) {
    }

    /** Andere Formate zeigt Discord nicht an, dann bleibt die Meldung ohne Bild. */
    private static final Map<String, String> FORMATS = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");
    private static final int MAX_IMAGE = 8_000_000;
    /** Für die ganze Antwort. Alles zu einer Meldung muss fertig sein, bevor der Webserver nach 30 Sekunden abbricht. */
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String site;

    /** @param site Name für Fehlertexte, zum Beispiel „TikTok“ */
    FeedHttp(String site) {
        this.site = site;
    }

    HttpResponse<byte[]> get(String address) {
        CompletableFuture<HttpResponse<byte[]>> answer = null;
        try {
            answer = http.sendAsync(HttpRequest.newBuilder(URI.create(address)).timeout(TIMEOUT).header("Accept-Language", "de")
                    .header("Accept", "text/html, application/json, image/jpeg, image/webp, image/png")
                    .header("User-Agent", "Mozilla/5.0 (compatible; Leitstelle-Live)").build(), FeedHttp::limited);
            return answer.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | IllegalArgumentException e) {
            // Unten steht, was das Team davon wissen muss.
        } catch (TimeoutException e) {
            answer.cancel(true);
        }
        throw ApiException.conflict(site + " ist vom Server aus gerade nicht erreichbar.");
    }

    /** Die Adressen der Bilder laufen nach einiger Zeit ab, deshalb lädt der Bot das Bild zu Discord hoch. */
    Optional<Image> image(String address, String name) {
        try {
            HttpResponse<byte[]> answer = get(address);
            byte[] bytes = answer.body();
            String type = FORMATS.get(answer.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT).replaceFirst("\\s*;.*", ""));
            return answer.statusCode() == 200 && bytes.length > 0 && bytes.length <= MAX_IMAGE && type != null
                    ? Optional.of(new Image(name + "." + type, bytes)) : Optional.empty();
        } catch (ApiException e) {
            return Optional.empty();
        }
    }

    private static HttpResponse.BodySubscriber<byte[]> limited(HttpResponse.ResponseInfo info) {
        return info.headers().firstValueAsLong("Content-Length").orElse(0) > MAX_IMAGE ? HttpResponse.BodySubscribers.replacing(new byte[0])
                : HttpResponse.BodySubscribers.ofByteArray();
    }
}
