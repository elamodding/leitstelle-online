package de.leitstellelive.recruiting;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.ShortCache;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Zugang zur KI. Er steht in der Datenbank und gilt ohne Neustart nach wenigen Sekunden. Solange dort nichts steht, gelten
 * die Werte der Serverkonfiguration. Der Schlüssel verlässt das Backend nur in Richtung des Anbieters.
 */
@Component
public class AiSettings {

    public record Config(String key, String model, String url) {

        public boolean active() {
            return !key.isBlank() && !model.isBlank();
        }

        /** Ohne Schlüssel, damit er nie in ein Protokoll gerät. */
        @Override
        public String toString() {
            return "Config[" + model + ", " + url + "]";
        }
    }

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._-]{8,300}");
    private static final Pattern MODEL = Pattern.compile("[A-Za-z0-9._:/-]{1,200}");

    private final JdbcClient db;
    private final Config server;
    private final ShortCache<Config> cache = new ShortCache<>(this::load);

    AiSettings(JdbcClient db, @Value("${app.ai.key}") String key, @Value("${app.ai.model}") String model,
               @Value("${app.ai.url}") String url) {
        this.db = db;
        this.server = new Config(key, model, url);
    }

    public Config current() {
        return cache.get();
    }

    /** Adresse des Anbieters laut Serverkonfiguration, ohne eigene Angabe Groq. */
    String serverUrl() {
        return server.url;
    }

    private Config load() {
        return db.sql("SELECT api_key, model, url FROM ai_settings")
                .query((rs, i) -> new Config(rs.getString(1), rs.getString(2), rs.getString(3))).optional().orElse(server);
    }

    /** Fragt den Anbieter nach den Modellen dieses Schlüssels und prüft ihn damit. */
    public List<String> models(String key, String url) {
        checkKey(key);
        try {
            List<String> models = new AiClient(key, checkUrl(url)).models().stream()
                    .filter(m -> MODEL.matcher(m).matches()).toList();
            if (models.isEmpty()) {
                throw ApiException.conflict("Der Anbieter nennt für diesen Schlüssel kein Modell.");
            }
            return models;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.conflict("Die Abfrage wurde abgebrochen.");
        } catch (IOException e) {
            throw ApiException.conflict(explain(e));
        }
    }

    /** Stellt dem eingerichteten Modell eine längere Aufgabe und verlangt ein JSON-Objekt als Antwort. */
    public JsonNode ask(String instructions, String text) throws IOException, InterruptedException {
        return ask(instructions, text, 8000, Duration.ofSeconds(50));
    }

    /** @param maxTokens Grenze der Antwort, manche Modelle zählen ihre Überlegungen mit */
    public JsonNode ask(String instructions, String text, int maxTokens, Duration timeout) throws IOException, InterruptedException {
        Config now = current();
        return new AiClient(now.key, now.url).ask(now.model, instructions, text, maxTokens, timeout);
    }

    public void save(String key, String model, String url) {
        checkKey(key);
        if (model == null || !MODEL.matcher(model).matches()) {
            throw ApiException.badRequest("Bitte wähle ein Modell.");
        }
        write(key, model, checkUrl(url));
    }

    /** Löscht den Schlüssel. Danach bewerten feste Regeln, auch wenn in der Serverkonfiguration noch einer steht. */
    public void off() {
        write("", "", server.url);
    }

    private void write(String key, String model, String url) {
        db.sql("INSERT INTO ai_settings (api_key, model, url) VALUES (:key, :model, :url) ON CONFLICT (id) DO UPDATE SET "
                        + "api_key = excluded.api_key, model = excluded.model, url = excluded.url, updated_at = now()")
                .param("key", key).param("model", model).param("url", url).update();
        cache.forget();
    }

    private static void checkKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw ApiException.badRequest("Das sieht nicht nach einem API-Schlüssel aus.");
        }
    }

    private static String checkUrl(String text) {
        try {
            URI url = URI.create(text == null ? "" : text.strip());
            if (("https".equals(url.getScheme()) || "http".equals(url.getScheme())) && url.getHost() != null
                    && url.getUserInfo() == null && url.getQuery() == null && url.getFragment() == null
                    && text.length() <= 200) {
                return url.toString();
            }
        } catch (IllegalArgumentException e) {
            // Gleiche Meldung wie bei einer unpassenden Adresse.
        }
        throw ApiException.badRequest("Die Adresse des Anbieters ist ungültig.");
    }

    /** Ursache in Worten, ohne Inhalte der Anfrage oder Antwort. */
    public static String explain(IOException e) {
        if (!(e instanceof AiClient.StatusException answer)) {
            return e instanceof com.fasterxml.jackson.core.JacksonException
                    ? "Der Anbieter antwortet anders als erwartet. Stimmt die Adresse?" : "Der Anbieter ist nicht erreichbar.";
        }
        return switch (answer.status) {
            // Google meldet einen falschen Schlüssel mit 400.
            case 400 -> "Der Anbieter lehnt die Anfrage ab. Stimmen Schlüssel und Modell?";
            case 402 -> "Dein Konto beim Anbieter enthält keine Anfragen. Hinterlege dort eine Zahlungsart oder wähle einen anderen Anbieter.";
            case 401, 403 -> "Der Anbieter lehnt den API-Schlüssel ab.";
            case 404 -> "Der Anbieter kennt die Adresse oder das Modell nicht.";
            case 429 -> "Das Kontingent beim Anbieter ist aufgebraucht.";
            default -> "Der Anbieter antwortet mit Fehler " + answer.status + ".";
        };
    }
}
