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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Liest die eigenen Beiträge über die offizielle Schnittstelle von Meta. Sie verlangt einen Business- oder Creator-Account und einen
 * Zugangsschlüssel. Davon gibt es zwei Arten: Ältere Apps erzeugen ihn mit „Instagram Login“, er gilt 60 Tage und lässt sich vorher
 * verlängern. Neue Apps bekommen ihn mit „Unified Login“ als Systemnutzer, er gilt für die Adresse von Facebook und läuft meist nie ab.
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
    /** So beginnen alle Schlüssel, die für die Adresse von Facebook gelten. */
    private static final String FACEBOOK_TOKEN = "EA";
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
    private final String facebookUrl;

    InstagramFeed(ObjectMapper mapper, @Value("${app.instagram-url}") String url, @Value("${app.facebook-url}") String facebookUrl) {
        this.mapper = mapper;
        this.url = url;
        this.facebookUrl = facebookUrl;
    }

    /** Wem der Schlüssel gehört. */
    Account account(String token) {
        if (!token.startsWith(FACEBOOK_TOKEN)) {
            return instagramAccount(token);
        }
        try {
            return facebookAccount(token);
        } catch (ApiException e) {
            try {
                return instagramAccount(token);
            } catch (ApiException other) {
                throw e;
            }
        }
    }

    private Account instagramAccount(String token) {
        JsonNode answer = get(false, VERSION + "me?fields=user_id,username", token);
        JsonNode me = answer.path("data").isArray() ? answer.path("data").path(0) : answer;
        return valid(new Account(me.path("user_id").asText(), me.path("username").asText(), false, Instant.now().plus(VALID)));
    }

    /** Der Schlüssel eines Systemnutzers gehört keinem Account, er nennt nur die freigegebenen. */
    private Account facebookAccount(String token) {
        Set<String> ids = new LinkedHashSet<>();
        long expires = 0;
        try {
            JsonNode about = get(true, VERSION + "debug_token?input_token=" + encoded(token), token).path("data");
            expires = about.path("expires_at").asLong();
            for (JsonNode scope : about.path("granular_scopes")) {
                if (scope.path("scope").asText().equals("instagram_basic")) {
                    scope.path("target_ids").forEach(id -> ids.add(id.asText()));
                }
            }
        } catch (ApiException e) {
            // Nicht jeder Schlüssel darf über sich selbst Auskunft geben. Dann bleibt der Weg über die Facebook-Seite.
        }
        if (ids.isEmpty()) {
            for (JsonNode page : get(true, VERSION + "me/accounts?fields=instagram_business_account", token).path("data")) {
                String id = page.path("instagram_business_account").path("id").asText();
                if (!id.isEmpty()) {
                    ids.add(id);
                }
            }
        }
        if (ids.isEmpty()) {
            throw ApiException.conflict("Zu diesem Schlüssel gehört kein Instagram-Account. Wähle bei Meta deinen Account und die Berechtigung „instagram_basic“ aus und erzeuge ihn neu.");
        }
        if (ids.size() > 1) {
            throw ApiException.conflict("Der Schlüssel gilt für mehrere Instagram-Accounts. Erzeuge bei Meta einen, der nur für deinen gilt.");
        }
        String id = ids.iterator().next();
        if (!ID.matcher(id).matches()) {
            throw unreadable();
        }
        JsonNode me = get(true, VERSION + id + "?fields=id,username", token);
        return valid(new Account(id, me.path("username").asText(), true, expires > 0 ? Instant.ofEpochSecond(expires) : null));
    }

    private static Account valid(Account account) {
        if (!ID.matcher(account.id()).matches() || !NAME.matcher(account.name()).matches()) {
            throw unreadable();
        }
        return account;
    }

    /** Neueste zuerst. */
    List<Post> latest(boolean facebook, String accountId, String token) {
        JsonNode answer = get(facebook, VERSION + accountId + "/media?limit=" + COUNT + "&fields=" + FIELDS, token);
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
        JsonNode answer = get(false, "/refresh_access_token?grant_type=ig_refresh_token", token);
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

    private static String encoded(String token) {
        return URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    private JsonNode get(boolean facebook, String path, String token) {
        HttpResponse<byte[]> answer = http.get((facebook ? facebookUrl : url) + path + (path.contains("?") ? "&" : "?") + "access_token=" + encoded(token));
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
            case 10, 200 -> throw ApiException.conflict("Dem Zugangsschlüssel fehlt die Berechtigung „" + (facebook ? "instagram_basic" : "instagram_business_basic")
                    + "“. Erzeuge ihn neu.");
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
