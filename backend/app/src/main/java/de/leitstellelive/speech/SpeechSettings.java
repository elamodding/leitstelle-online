package de.leitstellelive.speech;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.ShortCache;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Zugang zu ElevenLabs. Er steht in der Datenbank und gilt ohne Neustart nach wenigen Sekunden. Der Schlüssel verlässt das
 * Backend nur in Richtung des Anbieters.
 */
@Component
public class SpeechSettings {

    /** @param gender Angabe des Anbieters, kann leer sein */
    public record Voice(String id, String name, String gender, String age, String language) {
    }

    public record Model(String id, String name) {
    }

    /** @param voices Kennungen der Stimmen je Sprecher */
    public record Config(String key, String model, Map<Speaker, List<String>> voices) {

        static final Config OFF = new Config("", "", Map.of());

        public boolean active() {
            return !key.isBlank();
        }

        /** Ohne eigene Stimme springt eine andere ein. */
        List<String> voicesOf(Speaker speaker) {
            for (Speaker s : speaker == Speaker.CHILD ? List.of(speaker, Speaker.FEMALE, Speaker.MALE)
                    : List.of(speaker, Speaker.MALE, Speaker.FEMALE)) {
                if (!voices.getOrDefault(s, List.of()).isEmpty()) {
                    return voices.get(s);
                }
            }
            return List.of();
        }

        /** Ohne Schlüssel, damit er nie in ein Protokoll gerät. */
        @Override
        public String toString() {
            return "Config[" + model + ", " + voices + "]";
        }
    }

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._-]{8,300}");
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,100}");
    private static final int MAX_VOICES = 20;
    private static final TypeReference<Map<Speaker, List<String>>> VOICES = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final String url;
    private final ShortCache<Config> cache = new ShortCache<>(this::load);

    SpeechSettings(JdbcClient db, Json json, @Value("${app.speech.url:https://api.elevenlabs.io}") String url) {
        this.db = db;
        this.json = json;
        this.url = url;
    }

    public Config current() {
        return cache.get();
    }

    private Config load() {
        return db.sql("SELECT api_key, model, voices_json FROM speech_settings").query((rs, i) -> new Config(rs.getString(1), rs.getString(2),
                json.read(rs.getString(3), VOICES))).optional().orElse(Config.OFF);
    }

    SpeechClient client(String key) {
        // Ein Zeichen, das in keine Kopfzeile passt, stünde sonst samt Schlüssel in der Fehlermeldung.
        checkKey(key);
        return new SpeechClient(url, key);
    }

    public List<Voice> voices(String key) {
        return fetch(key, SpeechClient::voices);
    }

    public List<Model> models(String key) {
        return fetch(key, SpeechClient::models);
    }

    private interface Query<T> {
        List<T> of(SpeechClient client) throws IOException, InterruptedException;
    }

    private <T> List<T> fetch(String key, Query<T> query) {
        try {
            List<T> found = query.of(client(key));
            if (found.isEmpty()) {
                throw ApiException.conflict("Der Anbieter nennt für diesen Schlüssel nichts Passendes.");
            }
            return found;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.conflict("Die Abfrage wurde abgebrochen.");
        } catch (IOException e) {
            throw ApiException.conflict(explain(e));
        }
    }

    public void save(String key, String model, Map<Speaker, List<String>> voices) {
        checkKey(key);
        if (model == null || !ID.matcher(model).matches()) {
            throw ApiException.badRequest("Bitte wähle ein Modell.");
        }
        if (voices == null || voices.values().stream().allMatch(v -> v == null || v.isEmpty())) {
            throw ApiException.badRequest("Bitte wähle mindestens eine Stimme.");
        }
        if (voices.values().stream().anyMatch(v -> v == null || v.size() > MAX_VOICES || v.stream().anyMatch(id -> id == null || !ID.matcher(id).matches()))) {
            throw ApiException.badRequest("Die Auswahl der Stimmen ist ungültig, höchstens " + MAX_VOICES + " je Sprecher.");
        }
        if (Stream.of(Speaker.FEMALE, Speaker.MALE).allMatch(s -> voices.getOrDefault(s, List.of()).isEmpty())) {
            throw ApiException.badRequest("Bitte wähle mindestens eine Stimme für Anruferinnen oder Anrufer.");
        }
        db.sql("INSERT INTO speech_settings (api_key, model, voices_json) VALUES (:key, :model, :voices::jsonb) ON CONFLICT (id) DO UPDATE SET "
                        + "api_key = excluded.api_key, model = excluded.model, voices_json = excluded.voices_json, updated_at = now()")
                .param("key", key).param("model", model).param("voices", json.write(voices)).update();
        cache.forget();
    }

    public void off() {
        db.sql("DELETE FROM speech_settings").update();
        cache.forget();
    }

    private static void checkKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw ApiException.badRequest("Das sieht nicht nach einem API-Schlüssel aus.");
        }
    }

    /** Ursache in Worten, ohne Inhalte der Anfrage oder Antwort. */
    static String explain(IOException e) {
        if (!(e instanceof SpeechClient.StatusException answer)) {
            return e instanceof JacksonException ? "ElevenLabs antwortet anders als erwartet." : "ElevenLabs ist nicht erreichbar.";
        }
        return switch (answer.status) {
            case 400, 422 -> "ElevenLabs lehnt die Anfrage ab. Passen Modell und Stimme zusammen?";
            case 401 -> "ElevenLabs lehnt den API-Schlüssel ab, oder dein Guthaben ist aufgebraucht.";
            case 402, 403 -> "Dein Tarif oder Schlüssel bei ElevenLabs erlaubt das nicht.";
            case 404 -> "ElevenLabs kennt die Stimme oder das Modell nicht.";
            case 429 -> "Zu viele Anfragen auf einmal bei ElevenLabs.";
            default -> "ElevenLabs antwortet mit Fehler " + answer.status + ".";
        };
    }
}
