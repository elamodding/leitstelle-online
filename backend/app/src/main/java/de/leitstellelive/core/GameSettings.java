package de.leitstellelive.core;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.StreamSupport;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Spieleinstellungen aus der Datenbank, im Speicher für wenige Sekunden zwischengespeichert. */
@Component
public class GameSettings {

    private static final long CACHE_MILLIS = 5_000;

    private record Snapshot(Map<String, JsonNode> values, long loadedAt) {
    }

    private final JdbcClient db;
    private final Json json;
    private volatile Snapshot snapshot = new Snapshot(Map.of(), 0);

    public GameSettings(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
    }

    public long getLong(String key) {
        return get(key).asLong();
    }

    public double getDouble(String key) {
        return get(key).asDouble();
    }

    public boolean getBoolean(String key) {
        return get(key).asBoolean();
    }

    public void set(String key, Object value) {
        db.sql("INSERT INTO game_settings (key, value_json) VALUES (:key, :value::jsonb) "
                        + "ON CONFLICT (key) DO UPDATE SET value_json = excluded.value_json")
                .param("key", key).param("value", json.write(value)).update();
        forget();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            // Zwischen Schreiben und Commit kann eine andere Anfrage wieder den alten Stand geladen haben.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    forget();
                }
            });
        }
    }

    /** Verwirft den Zwischenspeicher. */
    public void forget() {
        snapshot = new Snapshot(Map.of(), 0);
    }

    /** Einer der hinterlegten Texte, {@code {name}} darin wird durch {@code value} ersetzt. */
    public String text(String key, String name, String value) {
        return pick(getStrings(key)).replace("{" + name + "}", value);
    }

    public String text(String key) {
        return pick(getStrings(key));
    }

    /** Zeitpunkt oder {@code null}. */
    public Instant getInstant(String key) {
        JsonNode node = get(key);
        return node.isNull() ? null : Instant.parse(node.asText());
    }

    /** Zufälliger Name aus den Namenslisten. */
    public String randomName() {
        return pick(getStrings("texts.firstNames")) + " " + pick(getStrings("texts.lastNames"));
    }

    private static String pick(List<String> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }

    public List<String> getStrings(String key) {
        return StreamSupport.stream(get(key).spliterator(), false).map(JsonNode::asText).toList();
    }

    public JsonNode get(String key) {
        Snapshot current = snapshot;
        if (current.loadedAt == 0 || System.currentTimeMillis() - current.loadedAt > CACHE_MILLIS) {
            Map<String, JsonNode> values = new HashMap<>();
            db.sql("SELECT key, value_json FROM game_settings").query(rs -> {
                values.put(rs.getString(1), json.read(rs.getString(2), JsonNode.class));
            });
            current = new Snapshot(values, System.currentTimeMillis());
            snapshot = current;
        }
        JsonNode node = current.values.get(key);
        if (node == null) {
            throw new IllegalStateException("Spieleinstellung fehlt: " + key);
        }
        return node;
    }
}
