package de.leitstellelive.discord;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Verknüpfen über die Autorisierung von Discord (OAuth 2.0). Gefragt wird, wer der Spieler ist und ob der Bot ihn später auf einen Server
 * holen darf. Nur dafür bleibt ein Token zurück, siehe {@link DiscordRestore}.
 */
@Component
@ConditionalOnWebApplication
public class DiscordLogin {

    public static final String CALLBACK = "/api/v1/discord/callback";
    /** Erlaubt dem Bot, den Spieler auf einen Server zu setzen. */
    private static final String JOIN = "guilds.join";
    private static final Logger LOG = LoggerFactory.getLogger(DiscordLogin.class);

    /** @param refresh Token zum Zurückholen, {@code null} ohne Zustimmung */
    record Account(long id, String name, String refresh) {
        @Override
        public String toString() {
            return "Account[" + id + "]";
        }
    }

    /** Beide Werte sind {@code null}, wenn der Spieler die Zustimmung zurückgezogen hat. */
    record Renewal(String access, String refresh) {
        @Override
        public String toString() {
            return "Renewal[]";
        }
    }

    /**
     * @param secret   ein Client-Secret ist hinterlegt
     * @param redirect diese Adresse gehört im Entwicklerportal unter „Redirects“, {@code null}, solange die Adresse des Spiels fehlt
     */
    public record State(boolean secret, String redirect) {
    }

    private final DiscordBot bot;
    private final DiscordSettings settings;
    private final GameAddress address;
    private final ObjectMapper mapper;
    private final GameSettings game;
    private final String url;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final SecureRandom random = new SecureRandom();

    DiscordLogin(DiscordBot bot, DiscordSettings settings, GameAddress address, ObjectMapper mapper, GameSettings game, @Value("${app.discord-url}") String url) {
        this.bot = bot;
        this.settings = settings;
        this.address = address;
        this.mapper = mapper;
        this.game = game;
        this.url = url;
    }

    public State state() {
        return new State(settings.hasSecret(), redirect().orElse(null));
    }

    /** Zurück zum Spiel. Relativ, denn hinter dem Reverse-Proxy kennt der Server die Adresse von außen nicht. */
    public static void toGame(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_FOUND);
        response.setHeader("Location", "/");
    }

    private Optional<String> redirect() {
        return address.known().map(u -> u + CALLBACK);
    }

    boolean ready() {
        return settings.hasSecret() && bot.applicationId() != null && redirect().isPresent();
    }

    /** Zufallswert, der Hin- und Rückweg derselben Sitzung zuordnet. */
    String nonce() {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Seite von Discord, auf der der Spieler zustimmt. */
    String page(String nonce) {
        String application = bot.applicationId();
        if (application == null) {
            throw ApiException.conflict("Das geht gerade nicht. Nimm den Weg mit dem Code.");
        }
        return "https://discord.com/oauth2/authorize?" + form(Map.of("client_id", application, "response_type", "code",
                "scope", game.getBoolean(DiscordRestore.ON) ? "identify " + JOIN : "identify", "redirect_uri", redirect().orElseThrow(), "state", nonce));
    }

    /** Tauscht den Code gegen das Konto. Fragt Discord und gehört deshalb nicht in eine Transaktion. */
    Optional<Account> account(String code) {
        try {
            JsonNode token = ask(HttpRequest.newBuilder(URI.create(url + "/v10/oauth2/token"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("client_id", bot.applicationId(), "client_secret", settings.secret(),
                            "grant_type", "authorization_code", "code", code, "redirect_uri", redirect().orElseThrow())))));
            if (token == null) {
                return Optional.empty();
            }
            JsonNode user = ask(HttpRequest.newBuilder(URI.create(url + "/v10/users/@me"))
                    .header("Authorization", "Bearer " + token.path("access_token").asText()));
            return user == null || !user.path("id").asText().matches("\\d{1,19}") ? Optional.empty()
                    : Optional.of(new Account(user.get("id").asLong(), user.path("username").asText(),
                            List.of(token.path("scope").asText().split(" ")).contains(JOIN) && token.hasNonNull("refresh_token") ? token.get("refresh_token").asText() : null));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            LOG.warn("Discord antwortet beim Verknüpfen nicht: {}", e.toString());
        }
        return Optional.empty();
    }

    /**
     * Tauscht das Token gegen ein frisches, das alte gilt danach nicht mehr.
     *
     * @return {@code null}, wenn Discord gerade nicht antwortet oder die Anwendung nicht erkennt
     */
    Renewal renew(String token) {
        try {
            HttpResponse<String> answer = send(HttpRequest.newBuilder(URI.create(url + "/v10/oauth2/token")).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("client_id", bot.applicationId(), "client_secret", settings.secret(),
                            "grant_type", "refresh_token", "refresh_token", token)))));
            JsonNode body = mapper.readTree(answer.body());
            if (answer.statusCode() == 200 && body.hasNonNull("access_token") && body.hasNonNull("refresh_token")) {
                return new Renewal(body.get("access_token").asText(), body.get("refresh_token").asText());
            }
            if (body.path("error").asText().equals("invalid_grant")) {
                return new Renewal(null, null);
            }
            LOG.warn("Discord erneuert keine Zustimmung: {} {}", answer.statusCode(), body.path("error").asText());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            LOG.warn("Discord antwortet beim Erneuern der Zustimmung nicht: {}", e.toString());
        }
        return null;
    }

    /** Sagt auch Discord, dass die Zustimmung nicht mehr gilt. Bei uns ist das Token da schon gelöscht. */
    void revoke(String token) {
        if (!ready()) {
            return;
        }
        try {
            send(HttpRequest.newBuilder(URI.create(url + "/v10/oauth2/token/revoke")).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("client_id", bot.applicationId(), "client_secret", settings.secret(), "token", token)))));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            LOG.warn("Discord antwortet beim Zurückziehen der Zustimmung nicht: {}", e.toString());
        }
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.timeout(Duration.ofSeconds(10)).header("User-Agent", "DiscordBot (https://discord.com, 1.0)").build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode ask(HttpRequest.Builder request) throws IOException, InterruptedException {
        HttpResponse<String> answer = send(request);
        if (answer.statusCode() == 200) {
            return mapper.readTree(answer.body());
        }
        // Zum Beispiel ein falsches Secret oder eine Adresse, die im Entwicklerportal fehlt. Der Text nennt keine Geheimnisse.
        LOG.warn("Discord lehnt das Verknüpfen ab: {} {}", answer.statusCode(), mapper.readTree(answer.body()).path("error").asText());
        return null;
    }

    private static String form(Map<String, String> values) {
        return values.entrySet().stream().map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
