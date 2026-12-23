package de.leitstellelive.core;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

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
        snapshot = new Snapshot(Map.of(), 0);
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

    private JsonNode get(String key) {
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
