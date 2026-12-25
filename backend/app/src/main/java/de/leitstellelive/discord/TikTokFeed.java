package de.leitstellelive.discord;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Liest die neuesten Videos eines Accounts aus der Profil-Einbettung, die TikTok für fremde Webseiten anbietet. Sie braucht weder
 * Schlüssel noch Anmeldung. Ihr Aufbau ist nicht zugesichert, deshalb hängt das Lesen nur an Kennung und Beschreibung.
 */
@Component
class TikTokFeed {

    /** @param cover Adresse des Vorschaubilds oder leer */
    record Video(String id, String account, String title, String cover) {

        /** Die vorderen 32 Bit einer Kennung sind der Zeitpunkt, zu dem das Video entstand. */
        Instant createdAt() {
            return Instant.ofEpochSecond(Long.parseLong(id) >>> 32);
        }

        String link() {
            return "https://www.tiktok.com/@" + account + "/video/" + id;
        }
    }

    record Image(String name, byte[] bytes) {
    }

    static final String ACCOUNT = "[A-Za-z0-9_.]{2,24}";
    /** Passt immer in einen {@code long}. */
    private static final String NUMBER = "[1-8]\\d{16,18}";
    private static final String BLOCKED = "TikTok hat keine Videoliste geliefert. Prüfe den Namen, private Accounts gehen nicht. "
            + "Der Bot versucht es weiter.";
    private static final Pattern ID = Pattern.compile(NUMBER);
    private static final Pattern SCRIPT = Pattern.compile("<script[^>]*type=\"application/json\"[^>]*>(.*?)</script>", Pattern.DOTALL);
    private static final Pattern LINK = Pattern.compile("https://(?:www\\.|m\\.)?tiktok\\.com/@(" + ACCOUNT + ")/(?:video|photo)/(" + NUMBER + ")(?:[/?#].*)?");
    private static final Pattern SHORT = Pattern.compile("https://(?:(?:vm|vt)\\.tiktok\\.com/|www\\.tiktok\\.com/t/)[A-Za-z0-9]{5,20}/?(?:\\?.*)?");
    /** Von anderen Adressen lädt der Bot keine Bilder. */
    private static final Pattern IMAGES = Pattern.compile("https://[a-z0-9.-]+\\.(?:tiktokcdn(?:-[a-z]+)?|ibyteimg|muscdn)\\.com/.*");
    /** Andere Formate zeigt Discord nicht an, dann bleibt die Meldung ohne Bild. */
    private static final Map<String, String> FORMATS = Map.of("image/jpeg", "jpg", "image/png", "png", "image/webp", "webp");
    private static final int MAX_IMAGE = 8_000_000;
    /** Für die ganze Antwort. Link, Beschreibung und Bild müssen zusammen fertig sein, bevor der Webserver nach 30 Sekunden abbricht. */
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final ObjectMapper mapper;
    private final String url;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    TikTokFeed(ObjectMapper mapper, @Value("${app.tiktok-url}") String url) {
        this.mapper = mapper;
        this.url = url;
    }

    /** Neueste zuerst. */
    List<Video> latest(String account) {
        HttpResponse<byte[]> answer = get(url + "/embed/@" + account);
        String page = new String(answer.body(), StandardCharsets.UTF_8);
        // Bei unbekannten Namen antwortet die Einbettung mit 400.
        if (answer.statusCode() == 404 || answer.statusCode() == 400) {
            throw ApiException.conflict("Diesen Account findet TikTok nicht, oder er ist privat.");
        }
        if (answer.statusCode() != 200) {
            throw ApiException.conflict("TikTok antwortet mit Fehler " + answer.statusCode() + ".");
        }
        Map<String, Video> found = new LinkedHashMap<>();
        boolean known = false;
        Matcher scripts = SCRIPT.matcher(page);
        while (scripts.find()) {
            try {
                JsonNode data = mapper.readTree(scripts.group(1));
                collect(data, account, found);
                known |= hasList(data);
            } catch (JsonProcessingException e) {
                // Ein anderes Skript der Seite.
            }
        }
        Matcher links = Pattern.compile("/@" + Pattern.quote(account) + "/video/(" + NUMBER + ")", Pattern.CASE_INSENSITIVE).matcher(page);
        while (links.find()) {
            found.putIfAbsent(links.group(1), new Video(links.group(1), account, "", ""));
        }
        // Ein neuer Account ohne Videos ist kein Fehler.
        if (found.isEmpty() && !known) {
            throw ApiException.conflict(BLOCKED);
        }
        List<Video> result = new ArrayList<>(found.values());
        result.sort(Comparator.comparingLong((Video v) -> Long.parseLong(v.id)).reversed());
        return result;
    }

    private static void collect(JsonNode node, String account, Map<String, Video> found) {
        String id = node.path("id").asText();
        if (node.isObject() && ID.matcher(id).matches() && node.has("desc")) {
            found.putIfAbsent(id, new Video(id, account, node.path("desc").asText().strip(), cover(node)));
            return;
        }
        node.forEach(child -> collect(child, account, found));
    }

    private static String cover(JsonNode video) {
        for (String key : List.of("originCoverUrl", "coverUrl", "cover")) {
            if (!video.path(key).asText().isBlank()) {
                return video.get(key).asText();
            }
        }
        return "";
    }

    private static boolean hasList(JsonNode node) {
        if (node.path("videoList").isArray()) {
            return true;
        }
        for (JsonNode child : node) {
            if (hasList(child)) {
                return true;
            }
        }
        return false;
    }

    /** Ein einzelnes Video zu einem Link, wie ihn „Teilen“ in der App liefert. */
    Video byLink(String typed) {
        String link = typed == null ? "" : typed.strip();
        if (SHORT.matcher(link).matches()) {
            link = get(link).headers().firstValue("Location").orElse("");
        }
        Matcher match = LINK.matcher(link);
        if (!match.matches()) {
            throw ApiException.badRequest("Das ist kein Link zu einem TikTok-Video.");
        }
        Video plain = new Video(match.group(2), match.group(1), "", "");
        try {
            HttpResponse<byte[]> answer = get(url + "/oembed?url=" + URLEncoder.encode(plain.link(), StandardCharsets.UTF_8));
            JsonNode info = mapper.readTree(answer.body());
            if (answer.statusCode() == 200 && info.hasNonNull("title")) {
                return new Video(plain.id, plain.account, info.get("title").asText().strip(), info.path("thumbnail_url").asText());
            }
        } catch (ApiException | IOException e) {
            // Vielleicht steht es in der Liste.
        }
        try {
            // Nicht zu jedem Video nennt TikTok hier den Titel. Bei den neuesten hilft die Liste des Accounts.
            return latest(plain.account).stream().filter(v -> v.id.equals(plain.id)).findFirst().orElse(plain);
        } catch (ApiException e) {
            return plain;
        }
    }

    /** Die Adressen der Bilder laufen nach Stunden ab, deshalb lädt der Bot das Bild zu Discord hoch. */
    Optional<Image> image(Video video) {
        if (!IMAGES.matcher(video.cover).matches() && !video.cover.startsWith(url + "/")) {
            return Optional.empty();
        }
        try {
            HttpResponse<byte[]> answer = get(video.cover);
            byte[] bytes = answer.body();
            String type = FORMATS.get(answer.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT).replaceFirst("\\s*;.*", ""));
            return answer.statusCode() == 200 && bytes.length > 0 && bytes.length <= MAX_IMAGE && type != null
                    ? Optional.of(new Image("tiktok." + type, bytes)) : Optional.empty();
        } catch (ApiException e) {
            return Optional.empty();
        }
    }

    private HttpResponse<byte[]> get(String address) {
        CompletableFuture<HttpResponse<byte[]>> answer = null;
        try {
            answer = http.sendAsync(HttpRequest.newBuilder(URI.create(address)).timeout(TIMEOUT).header("Accept-Language", "de")
                    .header("Accept", "text/html, application/json, image/jpeg, image/webp, image/png")
                    .header("User-Agent", "Mozilla/5.0 (compatible; Leitstelle-Live)").build(), TikTokFeed::limited);
            return answer.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | IllegalArgumentException e) {
            // Unten steht, was das Team davon wissen muss.
        } catch (TimeoutException e) {
            answer.cancel(true);
        }
        throw ApiException.conflict("TikTok ist vom Server aus gerade nicht erreichbar.");
    }

    private static HttpResponse.BodySubscriber<byte[]> limited(HttpResponse.ResponseInfo info) {
        return info.headers().firstValueAsLong("Content-Length").orElse(0) > MAX_IMAGE ? HttpResponse.BodySubscribers.replacing(new byte[0])
                : HttpResponse.BodySubscribers.ofByteArray();
    }
}
