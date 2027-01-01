package de.leitstellelive.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Übernimmt neue Einträge aus seed/ in die Datenbank. Vorhandene Werte bleiben unangetastet, damit ein Update
 * keine im Admin-Bereich geänderten Werte überschreibt. Nur neu hinzugekommene, noch leere Spalten und Felder werden befüllt.
 */
@Component
@Order(0)
public class SeedLoader implements ApplicationRunner {

    private final JdbcClient db;
    private final ObjectMapper mapper;
    private final Catalog catalog;

    public SeedLoader(JdbcClient db, ObjectMapper mapper, Catalog catalog) {
        this.db = db;
        this.mapper = mapper;
        this.catalog = catalog;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws IOException {
        // Das meiste hat GameSettings schon angelegt. Nach einem Hard-Reset im laufenden Betrieb fehlt es aber wieder.
        read("settings").fields().forEachRemaining(e -> db.sql("INSERT INTO game_settings (key, value_json) "
                        + "VALUES (:key, :value::jsonb) ON CONFLICT DO NOTHING")
                .param("key", e.getKey()).param("value", e.getValue().toString()).update());
        each("vehicle-roles", n -> db.sql("INSERT INTO vehicle_roles VALUES (:key, :label, :plural) "
                        + "ON CONFLICT DO NOTHING")
                .param("key", text(n, "key")).param("label", text(n, "label"))
                .param("plural", text(n, "labelPlural")).update());
        each("trainings", n -> db.sql("""
                        INSERT INTO trainings (key, name, org, duration_minutes, cost, school, also_at_json, description, requires_json)
                        VALUES (:key, :name, :org, :minutes, :cost, :school, :alsoAt::jsonb, :description, :requires::jsonb)
                        ON CONFLICT (key) DO NOTHING""")
                .param("key", text(n, "key")).param("name", text(n, "name")).param("org", text(n, "org"))
                .param("minutes", n.get("durationMinutes").asInt()).param("cost", n.get("cost").asLong())
                .param("school", text(n, "school")).param("alsoAt", n.path("alsoAt").isMissingNode() ? "[]" : n.get("alsoAt").toString())
                .param("description", text(n, "description"))
                .param("requires", n.path("requires").isMissingNode() ? "[]" : n.get("requires").toString()).update());
        each("building-types", n -> db.sql("""
                        INSERT INTO building_types (key, name, org, base_cost, base_slots, extensions_json, icon,
                            properties_json)
                        VALUES (:key, :name, :org, :cost, :slots, :extensions::jsonb, :icon,
                            :properties::jsonb)
                        ON CONFLICT (key) DO UPDATE SET
                            properties_json = excluded.properties_json || building_types.properties_json
                        -- Im Editor geleerte Felder bleiben leer.
                        WHERE NOT EXISTS (SELECT 1 FROM content_versions v
                            WHERE v.kind = 'building-types' AND v.key = building_types.key)""")
                .param("key", text(n, "key")).param("name", text(n, "name")).param("org", text(n, "org"))
                .param("cost", n.get("cost").asLong()).param("slots", n.get("baseSlots").asInt())
                .param("extensions", n.get("extensions").toString()).param("icon", text(n, "icon"))
                .param("properties", object(n, "capacity")).update());
        each("vehicle-types", n -> db.sql("""
                        INSERT INTO vehicle_types (key, name, short_name, org, min_crew, max_crew, radio_code,
                            required_trainings_json, capabilities_json, speed_factor, cost,
                            allowed_building_types_json, icon)
                        VALUES (:key, :name, :short, :org, :min, :max, :radio, :trainings::jsonb,
                            :capabilities::jsonb, :speed, :cost, :buildings::jsonb, :icon)
                        ON CONFLICT (key) DO UPDATE SET required_trainings_json =
                            coalesce(vehicle_types.required_trainings_json, excluded.required_trainings_json)""")
                .param("key", text(n, "key")).param("name", text(n, "name")).param("short", text(n, "shortName"))
                .param("org", text(n, "org")).param("min", n.get("minCrew").asInt())
                .param("max", n.get("maxCrew").asInt()).param("radio", text(n, "radioCode"))
                .param("trainings", n.get("requiredTrainings").toString())
                .param("capabilities", n.get("capabilities").toString())
                .param("speed", n.get("speedFactor").asDouble()).param("cost", n.get("cost").asLong())
                .param("buildings", n.get("allowedBuildings").toString()).param("icon", text(n, "icon")).update());
        each("equipment-types", n -> db.sql("""
                        INSERT INTO equipment_types (key, name, short_name, kind, cost, size, carriers_json,
                            capabilities_json, min_crew, required_trainings_json, allowed_building_types_json)
                        VALUES (:key, :name, :short, :kind, :cost, :size, :carriers::jsonb, :capabilities::jsonb,
                            :min, :trainings::jsonb, :buildings::jsonb)
                        ON CONFLICT DO NOTHING""")
                .param("key", text(n, "key")).param("name", text(n, "name")).param("short", text(n, "shortName"))
                .param("kind", text(n, "kind")).param("cost", n.get("cost").asLong())
                .param("size", n.path("size").asInt()).param("carriers", n.get("carriers").toString())
                .param("capabilities", n.get("capabilities").toString()).param("min", n.path("minCrew").asInt())
                .param("trainings", n.path("requiredTrainings").isMissingNode() ? "[]"
                        : n.get("requiredTrainings").toString())
                .param("buildings", n.get("allowedBuildings").toString()).update());
        each("mission-templates", n -> db.sql("""
                        INSERT INTO mission_templates (key, keyword, description, org, requirements_json,
                            duration_seconds, credits, unlock_json, location_types_json, weight, season,
                            escalations_json, reinforcements_json, patients_json, prisoners_json, major,
                            call_json, weather_json, procedure_json, extras_json, site_json)
                        VALUES (:key, :keyword, :description, :org, :requirements::jsonb, :duration, :credits,
                            :unlock::jsonb, :locations::jsonb, :weight, :season, :escalations::jsonb,
                            :reinforcements::jsonb, :patients::jsonb, :prisoners::jsonb, :major,
                            :call::jsonb, :weather::jsonb, :procedure::jsonb, :extras::jsonb, :site::jsonb)
                        ON CONFLICT (key) DO UPDATE SET
                            escalations_json = coalesce(mission_templates.escalations_json,
                                excluded.escalations_json),
                            reinforcements_json = coalesce(mission_templates.reinforcements_json,
                                excluded.reinforcements_json),
                            patients_json = coalesce(mission_templates.patients_json, excluded.patients_json),
                            prisoners_json = coalesce(mission_templates.prisoners_json, excluded.prisoners_json),
                            call_json = coalesce(mission_templates.call_json, excluded.call_json),
                            weather_json = coalesce(mission_templates.weather_json, excluded.weather_json),
                            procedure_json = coalesce(mission_templates.procedure_json, excluded.procedure_json),
                            extras_json = coalesce(mission_templates.extras_json, excluded.extras_json)""")
                .param("key", text(n, "key")).param("keyword", text(n, "keyword"))
                .param("description", text(n, "description")).param("org", text(n, "org"))
                .param("requirements", n.get("requirements").toString())
                .param("duration", n.get("durationSeconds").asInt()).param("credits", n.get("credits").asLong())
                .param("unlock", n.get("unlock").toString()).param("locations", n.get("locationTypes").toString())
                .param("weight", n.get("weight").asInt()).param("season", n.path("season").asText(null))
                .param("escalations", n.path("escalations").isMissingNode() ? "[]" : n.get("escalations").toString())
                .param("reinforcements", n.path("reinforcements").isMissingNode() ? "[]"
                        : n.get("reinforcements").toString())
                .param("patients", object(n, "patients")).param("prisoners", object(n, "prisoners"))
                .param("major", n.path("major").asBoolean())
                .param("weather", n.has("weather") ? n.get("weather").toString() : "[]")
                .param("procedure", n.has("procedure") ? n.get("procedure").toString() : "null")
                .param("extras", n.has("extras") ? n.get("extras").toString() : "[]")
                .param("site", n.has("site") ? n.get("site").toString() : null)
                .param("call", n.has("call") ? n.get("call").toString() : "null").update());
        // Im Admin-Bereich geänderte Kennungen gehen vor, neue Fahrzeugtypen kommen dazu.
        each("callsigns", n -> db.sql("INSERT INTO callsign_schemes AS s (key, name, patterns_json, codes_json, words_json) VALUES (:key, :name, :patterns::jsonb, :codes::jsonb, :words::jsonb) "
                        + "ON CONFLICT (key) DO UPDATE SET codes_json = EXCLUDED.codes_json || s.codes_json, words_json = EXCLUDED.words_json || s.words_json")
                .param("key", text(n, "key")).param("name", text(n, "name"))
                .param("patterns", n.get("patterns").toString()).param("codes", object(n, "codes")).param("words", object(n, "words")).update());
        catalog.reload();
    }

    private JsonNode read(String name) throws IOException {
        try (InputStream in = new ClassPathResource("seed/" + name + ".json").getInputStream()) {
            return mapper.readTree(in);
        }
    }

    private void each(String name, Consumer<JsonNode> action) throws IOException {
        read(name).forEach(action);
    }

    private static String object(JsonNode node, String field) {
        return node.has(field) ? node.get(field).toString() : "{}";
    }

    private static String text(JsonNode node, String field) {
        return node.get(field).asText();
    }
}
