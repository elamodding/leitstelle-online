package de.leitstellelive.users;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Anmelden mit Google (OpenID Connect). Das Zugriffstoken dient nur der einen Frage nach der Person und wird nicht gespeichert. */
@Component
public class GoogleIdentity implements IdentityProvider {

    public static final String CALLBACK = "/api/v1/auth/google/callback";
    private static final Logger LOG = LoggerFactory.getLogger(GoogleIdentity.class);

    private final LoginSettings settings;
    private final SiteAddress address;
    private final ObjectMapper mapper;
    private final String tokenUrl;
    private final String userUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    GoogleIdentity(LoginSettings settings, SiteAddress address, ObjectMapper mapper, @Value("${app.google-token-url}") String tokenUrl,
                   @Value("${app.google-user-url}") String userUrl) {
        this.settings = settings;
        this.address = address;
        this.mapper = mapper;
        this.tokenUrl = tokenUrl;
        this.userUrl = userUrl;
    }

    @Override
    public String key() {
        return "GOOGLE";
    }

    @Override
    public String label() {
        return "Google";
    }

    /** Diese Adresse gehört in der Google Cloud Console zu den autorisierten Weiterleitungen. */
    public Optional<String> redirect() {
        return address.known().map(u -> u + CALLBACK);
    }

    @Override
    public boolean ready() {
        LoginSettings.Config config = settings.current();
        return config.google() && !config.googleId().isEmpty() && !config.googleSecret().isEmpty() && redirect().isPresent();
    }

    @Override
    public String page(String nonce) {
        return "https://accounts.google.com/o/oauth2/v2/auth?" + form(Map.of("client_id", settings.current().googleId(),
                "response_type", "code", "scope", "openid email profile", "redirect_uri", redirect().orElseThrow(), "state", nonce,
                "prompt", "select_account"));
    }

    @Override
    public Optional<Identity> identify(String code) {
        LoginSettings.Config config = settings.current();
        try {
            JsonNode token = ask(HttpRequest.newBuilder(URI.create(tokenUrl)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form(Map.of("client_id", config.googleId(), "client_secret", config.googleSecret(),
                            "grant_type", "authorization_code", "code", code, "redirect_uri", redirect().orElseThrow())))));
            if (token == null) {
                return Optional.empty();
            }
            JsonNode user = ask(HttpRequest.newBuilder(URI.create(userUrl))
                    .header("Authorization", "Bearer " + token.path("access_token").asText()));
            if (user == null || !user.path("sub").asText().matches("[\\w.-]{1,255}")) {
                return Optional.empty();
            }
            String email = user.path("email_verified").asBoolean() ? user.path("email").asText() : "";
            return Optional.of(new Identity(key(), user.get("sub").asText(), user.path("name").asText(email),
                    email.isEmpty() || email.length() > 200 ? null : email));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            LOG.warn("Google antwortet beim Anmelden nicht: {}", e.toString());
        }
        return Optional.empty();
    }

    private JsonNode ask(HttpRequest.Builder request) throws IOException, InterruptedException {
        HttpResponse<String> answer = http.send(request.timeout(Duration.ofSeconds(10)).build(), HttpResponse.BodyHandlers.ofString());
        if (answer.statusCode() == 200) {
            return mapper.readTree(answer.body());
        }
        // Zum Beispiel ein falsches Secret oder eine nicht eingetragene Weiterleitung. Der Text nennt keine Geheimnisse.
        LOG.warn("Google lehnt die Anmeldung ab: {}", answer.statusCode());
        return null;
    }

    private static String form(Map<String, String> values) {
        return values.entrySet().stream().map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }
}
