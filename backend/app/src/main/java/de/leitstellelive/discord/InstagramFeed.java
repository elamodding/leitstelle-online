package de.leitstellelive.discord;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordInstagram.Account;
import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Liest die eigenen Beiträge über die offizielle Schnittstelle „Instagram API with Instagram Login“. Sie verlangt einen Business- oder
 * Creator-Account und einen Zugangsschlüssel, der 60 Tage gilt und sich vorher verlängern lässt.
 */
@Component
class InstagramFeed {

    /** @param image Adresse des Bilds oder leer */
    record Post(String id, String text, String link, String image, Instant createdAt) {
    }

    record Renewed(String token, Instant expiresAt) {
        @Override
        public String toString() {
            return "Renewed[" + expiresAt + "]";
        }
    }

    static final Duration VALID = Duration.ofDays(60);
    private static final String VERSION = "/v25.0/";
    private static final String FIELDS = "id,caption,media_type,permalink,thumbnail_url,media_url,timestamp";
    private static final int COUNT = 12;
    private static final Pattern ID = Pattern.compile("[0-9_]{1,60}");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,30}");
    private static final Pattern LINK = Pattern.compile("https://(?:www\\.)?instagram\\.com/[A-Za-z0-9_./-]{1,200}");
    /** Von anderen Adressen lädt der Bot keine Bilder. */
    private static final Pattern IMAGES = Pattern.compile("https://[a-z0-9.-]+\\.(?:cdninstagram\\.com|fbcdn\\.net)/.*");
    /** Zum Beispiel „2026-12-29T18:00:00+0000“. */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss[XXX][XX]");

    private final FeedHttp http = new FeedHttp("Instagram");
    private final ObjectMapper mapper;
    private final String url;

    InstagramFeed(ObjectMapper mapper, @Value("${app.instagram-url}") String url) {
        this.mapper = mapper;
        this.url = url;
    }

    /** Wem der Schlüssel gehört. */
    Account account(String token) {
        JsonNode answer = get(VERSION + "me?fields=user_id,username", token);
        JsonNode me = answer.path("data").isArray() ? answer.path("data").path(0) : answer;
        Account account = new Account(me.path("user_id").asText(), me.path("username").asText());
        if (!ID.matcher(account.id()).matches() || !NAME.matcher(account.name()).matches()) {
            throw unreadable();
        }
        return account;
    }

    /** Neueste zuerst. */
    List<Post> latest(String accountId, String token) {
        JsonNode answer = get(VERSION + accountId + "/media?limit=" + COUNT + "&fields=" + FIELDS, token);
        if (!answer.path("data").isArray()) {
            throw unreadable();
        }
        List<Post> posts = new ArrayList<>();
        for (JsonNode node : answer.get("data")) {
            String id = node.path("id").asText();
            String link = node.path("permalink").asText();
            Optional<Instant> at = time(node.path("timestamp").asText());
            if (ID.matcher(id).matches() && LINK.matcher(link).matches() && at.isPresent()) {
                // Bei Videos ist media_url das Video selbst.
                String image = node.path(node.path("media_type").asText().equals("VIDEO") ? "thumbnail_url" : "media_url").asText();
                posts.add(new Post(id, node.path("caption").asText().strip(), link, image, at.get()));
            }
        }
        posts.sort(Comparator.comparing(Post::createdAt).reversed());
        return posts;
    }

    /** Verlängert einen Schlüssel, der mindestens einen Tag alt ist, wieder auf 60 Tage. */
    Renewed renew(String token) {
        JsonNode answer = get("/refresh_access_token?grant_type=ig_refresh_token", token);
        String fresh = answer.path("access_token").asText();
        long seconds = answer.path("expires_in").asLong();
        if (!DiscordInstagram.TOKEN.matcher(fresh).matches() || seconds <= 0) {
            throw unreadable();
        }
        return new Renewed(fresh, Instant.now().plusSeconds(Math.min(seconds, VALID.toSeconds())));
    }

    Optional<FeedHttp.Image> image(Post post) {
        return IMAGES.matcher(post.image).matches() || post.image.startsWith(url + "/") ? http.image(post.image, "instagram") : Optional.empty();
    }

    private JsonNode get(String path, String token) {
        HttpResponse<byte[]> answer = http.get(url + path + (path.contains("?") ? "&" : "?") + "access_token=" + URLEncoder.encode(token, StandardCharsets.UTF_8));
        JsonNode body;
        try {
            body = mapper.readTree(answer.body());
        } catch (IOException e) {
            throw unreadable();
        }
        if (answer.statusCode() == 200 && body != null && !body.has("error")) {
            return body;
        }
        int code = body == null ? 0 : body.path("error").path("code").asInt();
        switch (code) {
            case 190 -> throw ApiException.conflict("Instagram nimmt den Zugangsschlüssel nicht an. Erzeuge bei Meta einen neuen und trage ihn hier ein.");
            case 4, 17, 32, 613 -> throw ApiException.conflict("Instagram lässt gerade keine weiteren Abfragen zu. Der Bot versucht es später wieder.");
            case 10, 200 -> throw ApiException.conflict("Dem Zugangsschlüssel fehlt die Berechtigung „instagram_business_basic“. Erzeuge ihn neu.");
            default -> throw ApiException.conflict("Instagram antwortet mit Fehler " + answer.statusCode() + (code == 0 ? "." : ", Nummer " + code + "."));
        }
    }

    private static Optional<Instant> time(String text) {
        try {
            return Optional.of(OffsetDateTime.parse(text, TIME).toInstant());
        } catch (DateTimeException e) {
            return Optional.empty();
        }
    }

    private static ApiException unreadable() {
        return ApiException.conflict("Instagram hat eine unverständliche Antwort geschickt. Der Bot versucht es weiter.");
    }
}
