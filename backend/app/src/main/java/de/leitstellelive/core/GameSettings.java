package de.leitstellelive.core;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.StreamSupport;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Spieleinstellungen aus der Datenbank, im Speicher für wenige Sekunden zwischengespeichert. */
@Component
public class GameSettings {

    private final JdbcClient db;
    private final Json json;
    private volatile JsonNode standards;
    private final ShortCache<Map<String, JsonNode>> cache = new ShortCache<>(this::load);

    public GameSettings(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
    }

    /**
     * Legt neue Einstellungen an, bevor irgendetwas sie liest. Nach einem Update laufen Zeitpläne und Aufträge schon,
     * während der SeedLoader noch die übrigen Inhalte einspielt.
     */
    @PostConstruct
    void addNew() throws IOException {
        standards().fields().forEachRemaining(e -> db.sql("INSERT INTO game_settings (key, value_json) VALUES (:key, :value::jsonb) ON CONFLICT DO NOTHING")
                .param("key", e.getKey()).param("value", e.getValue().toString()).update());
        forget();
    }

    private JsonNode standards() throws IOException {
        if (standards == null) {
            try (InputStream in = new ClassPathResource("seed/settings.json").getInputStream()) {
                standards = json.read(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonNode.class);
            }
        }
        return standards;
    }

    /** Vorgabe des Spiels, unabhängig davon, was das Team eingestellt hat. */
    public JsonNode standard(String key) {
        try {
            return standards().get(key);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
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
    }

    /** Verwirft den Zwischenspeicher. */
    public void forget() {
        cache.forget();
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

    /** Kinder heißen heute anders als ihre Großeltern. */
    public String randomChildName() {
        return pick(getStrings("texts.childFirstNames")) + " " + pick(getStrings("texts.lastNames"));
    }

    private static String pick(List<String> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }

    public List<String> getStrings(String key) {
        return StreamSupport.stream(get(key).spliterator(), false).map(JsonNode::asText).toList();
    }

    public JsonNode get(String key) {
        JsonNode node = cache.get().get(key);
        if (node == null) {
            throw new IllegalStateException("Spieleinstellung fehlt: " + key);
        }
        return node;
    }

    private Map<String, JsonNode> load() {
        Map<String, JsonNode> values = new HashMap<>();
        db.sql("SELECT key, value_json FROM game_settings").query(rs -> {
            values.put(rs.getString(1), json.read(rs.getString(2), JsonNode.class));
        });
        return values;
    }
}
