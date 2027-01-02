package de.leitstellelive.content;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.CatalogChanged;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bearbeitet die Spielinhalte in der Datenbank. Ein- und Ausgabe haben genau das Format der Seed-Dateien und werden
 * gegen dieselben Schemas geprüft, dazu kommen Querverweise (Rollen, Lehrgänge, Eskalationsziele).
 */
@Service
public class ContentService {

    /** Feld einer Seed-Datei und seine Spalte. {@code fallback} gilt, wenn das Feld fehlt, {@code null} = Pflicht. */
    private record Field(String name, String column, String type, String fallback) {
        static Field of(String name, String column, String type) {
            return new Field(name, column, type, null);
        }

        static Field json(String name, String column, String fallback) {
            return new Field(name, column, "jsonb", fallback);
        }
    }

    public enum Kind {
        MISSION_TEMPLATES("mission-templates", "mission_templates", "missions", "template_id",
                Field.of("keyword", "keyword", "text"), Field.of("description", "description", "text"),
                Field.of("org", "org", "text"), Field.json("requirements", "requirements_json", null),
                Field.of("durationSeconds", "duration_seconds", "int"), Field.of("credits", "credits", "bigint"),
                Field.json("unlock", "unlock_json", null), Field.json("locationTypes", "location_types_json", null),
                Field.of("weight", "weight", "int"), new Field("season", "season", "text", "null"),
                Field.json("escalations", "escalations_json", "[]"),
                Field.json("reinforcements", "reinforcements_json", "[]"),
                Field.json("patients", "patients_json", "{}"), Field.json("prisoners", "prisoners_json", "{}"),
                Field.json("call", "call_json", "null"),
                Field.json("weather", "weather_json", "[]"), Field.json("procedure", "procedure_json", "null"),
                Field.json("extras", "extras_json", "[]"), Field.json("site", "site_json", "null"),
                new Field("major", "major", "boolean", "false")),
        VEHICLE_TYPES("vehicle-types", "vehicle_types", "vehicles", "type_id",
                Field.of("name", "name", "text"), Field.of("shortName", "short_name", "text"),
                Field.of("org", "org", "text"), Field.of("minCrew", "min_crew", "int"),
                Field.of("maxCrew", "max_crew", "int"), Field.of("radioCode", "radio_code", "text"),
                Field.of("speedFactor", "speed_factor", "double precision"), Field.of("cost", "cost", "bigint"),
                Field.json("allowedBuildings", "allowed_building_types_json", null),
                Field.json("requiredTrainings", "required_trainings_json", null),
                Field.json("capabilities", "capabilities_json", null), Field.of("icon", "icon", "text")),
        EQUIPMENT_TYPES("equipment-types", "equipment_types", "equipment", "type_id",
                Field.of("name", "name", "text"), Field.of("shortName", "short_name", "text"),
                Field.of("kind", "kind", "text"), Field.of("cost", "cost", "bigint"),
                new Field("size", "size", "int", "0"), Field.json("carriers", "carriers_json", null),
                Field.json("allowedBuildings", "allowed_building_types_json", null),
                new Field("minCrew", "min_crew", "int", "0"),
                Field.json("requiredTrainings", "required_trainings_json", "[]"),
                Field.json("capabilities", "capabilities_json", null)),
        BUILDING_TYPES("building-types", "building_types", "buildings", "type_id",
                Field.of("name", "name", "text"), Field.of("org", "org", "text"),
                Field.of("cost", "base_cost", "bigint"), Field.of("baseSlots", "base_slots", "int"),
                Field.of("icon", "icon", "text"), Field.json("capacity", "properties_json", "{}"),
                Field.json("extensions", "extensions_json", null)),
        TRAININGS("trainings", "trainings", "courses", "training_id",
                Field.of("name", "name", "text"), Field.of("org", "org", "text"),
                Field.of("durationMinutes", "duration_minutes", "int"), Field.of("cost", "cost", "bigint"),
                Field.of("school", "school", "text"), Field.json("alsoAt", "also_at_json", "[]"), Field.of("description", "description", "text"),
                Field.json("requires", "requires_json", "[]"));

        private final String path;
        private final String table;
        private final String usedIn;
        private final String usedColumn;
        private final List<Field> fields;

        Kind(String path, String table, String usedIn, String usedColumn, Field... fields) {
            this.path = path;
            this.table = table;
            this.usedIn = usedIn;
            this.usedColumn = usedColumn;
            this.fields = List.of(fields);
        }

        public String path() {
            return path;
        }

        public static Kind of(String path) {
            return Arrays.stream(values()).filter(k -> k.path.equals(path)).findFirst()
                    .orElseThrow(() -> ApiException.notFound("Diese Inhalte gibt es nicht."));
        }
    }

    /**
     * @param active {@code false} ist ein Entwurf oder ein nicht mehr angebotener Typ
     * @param used   so oft kommt der Inhalt im Spiel gerade vor
     */
    public record Item(String key, boolean active, long used, JsonNode data) {
    }

    /** @param active {@code null} lässt den Zustand unverändert, neue Inhalte werden dann Entwürfe */
    public record Change(JsonNode data, Boolean active) {
    }

    public record Version(long id, String adminName, Instant createdAt, boolean active, JsonNode data) {
    }

    private record Doc(boolean active, JsonNode data) {
    }

    private static final int MAX_ERRORS = 5;

    private final JdbcClient db;
    private final Json json;
    private final Catalog catalog;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final Map<Kind, JsonSchema> schemas = new EnumMap<>(Kind.class);

    ContentService(JdbcClient db, Json json, Catalog catalog, ApplicationEventPublisher events,
                   TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.catalog = catalog;
        this.events = events;
        this.tx = tx;
        var factory = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);
        var config = SchemaValidatorsConfig.builder().locale(Locale.GERMAN).build();
        for (Kind kind : Kind.values()) {
            schemas.put(kind, factory.getSchema(resource("schema/" + kind.path + ".schema"), config));
        }
    }

    private JsonNode resource(String name) {
        try (InputStream in = new ClassPathResource("seed/" + name + ".json").getInputStream()) {
            return json.read(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), JsonNode.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<Item> list(Kind kind) {
        Map<String, Long> used = db.sql("SELECT t.key, count(*) FROM " + kind.table + " t JOIN " + kind.usedIn
                        + " u ON u." + kind.usedColumn + " = t.id GROUP BY t.key")
                .query((rs, i) -> Map.entry(rs.getString(1), rs.getLong(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return docs(kind).entrySet().stream().map(e -> new Item(e.getKey(), e.getValue().active,
                used.getOrDefault(e.getKey(), 0L), e.getValue().data)).toList();
    }

    private Map<String, Doc> docs(Kind kind) {
        String object = kind.fields.stream().map(f -> "'" + f.name + "', " + f.column)
                .collect(Collectors.joining(", "));
        Map<String, Doc> result = new LinkedHashMap<>();
        db.sql("SELECT key, active, jsonb_build_object('key', key, " + object + ") FROM " + kind.table
                + " ORDER BY id").query(rs -> {
                    ObjectNode raw = (ObjectNode) json.read(rs.getString(3), JsonNode.class);
                    result.put(rs.getString(1), new Doc(rs.getBoolean(2), clean(kind, raw)));
                });
        return result;
    }

    /** Feste Reihenfolge der Felder, weggelassen wird, was der Vorgabe entspricht. */
    private ObjectNode clean(Kind kind, ObjectNode raw) {
        ObjectNode result = JsonNodeFactory.instance.objectNode();
        result.set("key", raw.get("key"));
        for (Field f : kind.fields) {
            JsonNode value = raw.path(f.name);
            if (!value.isNull() && !value.isMissingNode()
                    && (f.fallback == null || !value.toString().equals(f.fallback))) {
                result.set(f.name, value);
            }
        }
        return result;
    }

    /** Alle Inhalte einer Art im Format der Seed-Datei. */
    public JsonNode export(Kind kind) {
        ArrayNode result = JsonNodeFactory.instance.arrayNode();
        docs(kind).values().forEach(d -> result.add(d.data));
        return result;
    }

    public List<Version> versions(Kind kind, String key) {
        return db.sql("SELECT id, admin_name, created_at, data_json FROM content_versions "
                        + "WHERE kind = :kind AND key = :key ORDER BY id DESC LIMIT 50")
                .param("kind", kind.path).param("key", key).query((rs, i) -> {
                    JsonNode stored = json.read(rs.getString(4), JsonNode.class);
                    return new Version(rs.getLong(1), rs.getString(2), Sql.instant(rs, "created_at"),
                            stored.path("active").asBoolean(), stored.path("data"));
                }).list();
    }

    /**
     * Speichert alle Änderungen oder keine. Jeder bisherige Stand kommt in den Versionsverlauf.
     *
     * @param inTransaction läuft in derselben Transaktion, für das Audit-Log
     */
    public void save(Kind kind, List<Change> changes, String adminName, Runnable inTransaction) {
        save(kind, () -> changes, adminName, inTransaction);
    }

    /** Wie oben, {@code changes} wird erst gelesen, wenn niemand anders mehr Inhalte ändern kann. */
    public void save(Kind kind, Supplier<List<Change>> changes, String adminName, Runnable inTransaction) {
        tx.executeWithoutResult(status -> {
            // Eine Bearbeitung nach der anderen, sonst passen gleichzeitig geprüfte Verweise am Ende nicht zusammen.
            db.sql("LOCK TABLE content_versions IN SHARE ROW EXCLUSIVE MODE").update();
            Map<String, Doc> before = docs(kind);
            Map<Kind, Map<String, Doc>> all = new EnumMap<>(Kind.class);
            for (Kind k : Kind.values()) {
                all.put(k, k == kind ? new LinkedHashMap<>(before) : docs(k));
            }
            Set<String> changed = new HashSet<>();
            for (Change change : changes.get()) {
                String key = change.data.path("key").asText();
                validateSchema(kind, change.data);
                if (!changed.add(key)) {
                    throw ApiException.badRequest("Der Schlüssel " + key + " kommt doppelt vor.");
                }
                Doc old = before.get(key);
                all.get(kind).put(key, new Doc(change.active != null ? change.active : old != null && old.active,
                        change.data));
            }
            ReferenceCheck check = new ReferenceCheck(all);
            changed.forEach(key -> check.run(kind, key, before.get(key)));
            check.overall();
            check.failIfAny();
            for (String key : changed) {
                Doc old = before.get(key);
                if (old != null) {
                    if (kind == Kind.BUILDING_TYPES) {
                        requireUsedExtensions(key, all.get(kind).get(key).data);
                    }
                    addVersion(kind, key, old, adminName);
                }
                store(kind, key, all.get(kind).get(key));
            }
            inTransaction.run();
        });
        catalog.reload();
        events.publishEvent(new CatalogChanged());
    }

    private void addVersion(Kind kind, String key, Doc doc, String adminName) {
        db.sql("INSERT INTO content_versions (kind, key, data_json, admin_name) "
                        + "VALUES (:kind, :key, :data::jsonb, :admin)")
                .param("kind", kind.path).param("key", key).param("data", json.write(doc)).param("admin", adminName)
                .update();
    }

    private void store(Kind kind, String key, Doc doc) {
        String columns = kind.fields.stream().map(Field::column).collect(Collectors.joining(", "));
        String values = kind.fields.stream().map(f -> "CAST(:" + f.name + " AS " + f.type + ")")
                .collect(Collectors.joining(", "));
        String updates = kind.fields.stream().map(f -> f.column + " = excluded." + f.column)
                .collect(Collectors.joining(", "));
        var statement = db.sql("INSERT INTO " + kind.table + " (key, active, " + columns + ") VALUES (:key, :active, "
                        + values + ") ON CONFLICT (key) DO UPDATE SET active = excluded.active, " + updates)
                .param("key", key).param("active", doc.active);
        for (Field f : kind.fields) {
            JsonNode value = doc.data.path(f.name);
            String text = value.isMissingNode() ? f.fallback : value.isTextual() && !"jsonb".equals(f.type)
                    ? value.asText() : value.toString();
            statement = statement.param(f.name, "null".equals(text) && "text".equals(f.type) && value.isMissingNode()
                    ? null : text, java.sql.Types.VARCHAR);
        }
        statement.update();
    }

    /** Löscht einen Entwurf, der nirgends vorkommt. Mitgelieferte Inhalte kämen beim nächsten Start zurück. */
    public void delete(Kind kind, String key, Runnable inTransaction) {
        if (Stream.of(resource(kind.path)).flatMap(all -> stream(all)).anyMatch(n -> key.equals(n.path("key").asText()))) {
            throw ApiException.conflict("Mitgelieferte Inhalte lassen sich nur deaktivieren.");
        }
        tx.executeWithoutResult(status -> {
            db.sql("LOCK TABLE content_versions IN SHARE ROW EXCLUSIVE MODE").update();
            Map<Kind, Map<String, Doc>> all = new EnumMap<>(Kind.class);
            for (Kind k : Kind.values()) {
                all.put(k, docs(k));
            }
            Doc doc = all.get(kind).remove(key);
            if (doc == null) {
                throw ApiException.notFound("Diesen Inhalt gibt es nicht.");
            }
            if (doc.active) {
                throw ApiException.conflict("Nur Entwürfe lassen sich löschen.");
            }
            ReferenceCheck check = new ReferenceCheck(all);
            all.forEach((k, docs) -> docs.keySet().forEach(other -> check.run(k, other, null)));
            check.failIfAny();
            try {
                db.sql("DELETE FROM " + kind.table + " WHERE key = :key").param("key", key).update();
            } catch (DataIntegrityViolationException e) {
                throw ApiException.conflict("Dieser Inhalt wird im Spiel schon benutzt. Lass ihn als Entwurf stehen.");
            }
            inTransaction.run();
        });
        catalog.reload();
        events.publishEvent(new CatalogChanged());
    }

    /** Prüft einen einzelnen, nicht gespeicherten Einsatz, etwa aus dem Live-Leitstand. */
    public void checkMission(JsonNode data) {
        validateSchema(Kind.MISSION_TEMPLATES, data);
        Map<Kind, Map<String, Doc>> all = new EnumMap<>(known());
        String key = data.path("key").asText();
        Map<String, Doc> missions = new HashMap<>(all.get(Kind.MISSION_TEMPLATES));
        missions.put(key, new Doc(true, data));
        all.put(Kind.MISSION_TEMPLATES, missions);
        ReferenceCheck check = new ReferenceCheck(all);
        check.run(Kind.MISSION_TEMPLATES, key, null);
        check.failIfAny();
    }

    /** Alle Inhalte, bis der Katalog neu lädt. Spieler prüfen beim Speichern ihrer Einsätze oft dagegen. Nicht verändern. */
    private Map<Kind, Map<String, Doc>> known() {
        Object snapshot = catalog.snapshot();
        Known now = known;
        if (now == null || now.snapshot != snapshot) {
            Map<Kind, Map<String, Doc>> all = new EnumMap<>(Kind.class);
            for (Kind k : Kind.values()) {
                all.put(k, docs(k));
            }
            now = new Known(snapshot, all);
            known = now;
        }
        return now.all;
    }

    private record Known(Object snapshot, Map<Kind, Map<String, Doc>> all) {
    }

    private volatile Known known;

    private void validateSchema(Kind kind, JsonNode data) {
        var errors = schemas.get(kind).validate(JsonNodeFactory.instance.arrayNode().add(data));
        if (!errors.isEmpty()) {
            fail(data.path("key").asText(""), errors.stream()
                    .map(e -> e.getInstanceLocation().toString().replaceFirst("^/0/?", "")
                            + ": " + e.getError()).toList());
        }
    }

    private static void fail(String key, Collection<String> errors) {
        throw ApiException.badRequest((key.isEmpty() ? "" : key + ": ")
                + errors.stream().distinct().limit(MAX_ERRORS).collect(Collectors.joining("; ")));
    }

    private void requireUsedExtensions(String type, JsonNode data) {
        Set<String> known = stream(data.path("extensions")).map(e -> e.path("key").asText())
                .collect(Collectors.toSet());
        db.sql("SELECT DISTINCT e FROM buildings b JOIN building_types t ON t.id = b.type_id "
                        + "CROSS JOIN jsonb_array_elements_text(b.extensions_json) e WHERE t.key = :type "
                        + "UNION SELECT c.key FROM constructions c JOIN buildings b ON b.id = c.building_id "
                        + "JOIN building_types t ON t.id = b.type_id WHERE t.key = :type AND c.key IS NOT NULL")
                .param("type", type).query(String.class).list().stream().filter(e -> !known.contains(e)).findFirst()
                .ifPresent(e -> {
                    throw ApiException.conflict("Die Erweiterung " + e + " haben Spieler schon gebaut. "
                            + "Sie lässt sich nicht entfernen.");
                });
        Set<String> centers = stream(data.path("extensions")).filter(e -> e.path("controlCenter").asBoolean())
                .map(e -> e.path("key").asText()).collect(Collectors.toSet());
        if (!data.path("capacity").path("controlCenter").asBoolean() && db.sql("SELECT b.extensions_json FROM buildings b "
                        + "JOIN building_types t ON t.id = b.type_id WHERE t.key = :type AND EXISTS (SELECT 1 FROM dispatchers d WHERE d.building_id = b.id)")
                .param("type", type).query(String.class).list().stream()
                .anyMatch(e -> stream(json.read(e, JsonNode.class)).map(JsonNode::asText).noneMatch(centers::contains))) {
            throw ApiException.conflict("In diesen Gebäuden arbeiten Disponenten. Sie müssen eine Leitstelle bleiben.");
        }
    }

    private static Stream<JsonNode> stream(JsonNode node) {
        return java.util.stream.StreamSupport.stream(node.spliterator(), false);
    }

    /** Prüft Verweise zwischen den Inhalten und sammelt verständliche Fehlermeldungen. */
    private final class ReferenceCheck {

        private final Map<Kind, Map<String, Doc>> all;
        private final Set<String> roles = catalog.roles().stream().map(Catalog.VehicleRole::key)
                .collect(Collectors.toSet());
        private final Set<String> errors = new java.util.LinkedHashSet<>();
        private String current;

        ReferenceCheck(Map<Kind, Map<String, Doc>> all) {
            this.all = all;
        }

        void failIfAny() {
            if (!errors.isEmpty()) {
                fail("", errors);
            }
        }

        private void require(boolean ok, String message) {
            if (!ok) {
                errors.add(current + ": " + message);
            }
        }

        private static boolean contains(JsonNode list, String key) {
            for (JsonNode entry : list) {
                if (entry.asText().equals(key)) {
                    return true;
                }
            }
            return false;
        }

        private void known(Kind kind, String key, String what) {
            require(all.get(kind).containsKey(key), what + " " + key + " gibt es nicht.");
        }

        /** @param old bisheriger Stand, {@code null} bei neuen Inhalten */
        void run(Kind kind, String key, Doc old) {
            current = key;
            JsonNode data = all.get(kind).get(key).data;
            if (old != null && kind == Kind.EQUIPMENT_TYPES) {
                require(old.data.path("kind").equals(data.path("kind")),
                        "Die Art der Ausrüstung lässt sich nachträglich nicht ändern.");
            } else if (old != null && kind != Kind.MISSION_TEMPLATES) {
                require(old.data.path("org").equals(data.path("org")),
                        "Die Organisation lässt sich nachträglich nicht ändern.");
            }
            switch (kind) {
                case MISSION_TEMPLATES -> mission(key, data);
                case VEHICLE_TYPES -> vehicle(data);
                case EQUIPMENT_TYPES -> equipment(key, data);
                case BUILDING_TYPES -> building(data);
                case TRAININGS -> {
                    known(Kind.BUILDING_TYPES, data.path("school").asText(), "Das Gebäude");
                    data.path("alsoAt").forEach(s -> known(Kind.BUILDING_TYPES, s.asText(), "Das Gebäude"));
                    data.path("requires").forEach(r -> known(Kind.TRAININGS, r.asText(), "Den Lehrgang"));
                    require(!builds(key, key, new HashSet<>()), "Die Voraussetzungen führen im Kreis.");
                }
            }
        }

        /** Ohne Grundfahrzeug könnte niemand mehr mit einer Organisation anfangen. */
        void overall() {
            current = "Fahrzeugtypen";
            // Die übrigen Organisationen lassen sich auch ganz abschalten.
            Catalog.BASIC_ROLES.forEach((org, role) -> require(Organization.of(org).optional() || all.get(Kind.VEHICLE_TYPES).values().stream()
                            .anyMatch(d -> d.active && org.equals(d.data.path("org").asText())
                                    && stream(d.data.path("capabilities").path("roles"))
                                    .anyMatch(r -> role.equals(r.asText()))),
                    "Mindestens ein aktives Fahrzeug muss die Funktion " + role + " haben."));
        }

        private void mission(String key, JsonNode data) {
            requirements(data.path("requirements"));
            for (String field : List.of("escalations", "reinforcements")) {
                BigDecimal sum = BigDecimal.ZERO;
                for (JsonNode n : data.path(field)) {
                    sum = sum.add(n.path("probability").decimalValue());
                    if (n.has("requirements")) {
                        requirements(n.get("requirements"));
                    }
                }
                require(sum.compareTo(BigDecimal.ONE) <= 0, "Die Wahrscheinlichkeiten ergeben zusammen über 100 %.");
            }
            data.path("escalations").forEach(e -> known(Kind.MISSION_TEMPLATES, e.path("template").asText(),
                    "Die Vorlage"));
            require(!reaches(key, key, new HashSet<>()), "Die Eskalationen führen im Kreis.");
            for (JsonNode similar : data.path("call").path("similar")) {
                known(Kind.MISSION_TEMPLATES, similar.asText(), "Die ähnliche Vorlage");
                require(!similar.asText().equals(key), "Die Vorlage kann nicht zu sich selbst ähnlich sein.");
            }
            require(!data.has("call") || !data.has("patients") || data.path("call").has("injuries"),
                    "Das Meldebild braucht einen Text zu den Verletzungen.");
            data.path("unlock").path("buildings").fieldNames()
                    .forEachRemaining(b -> known(Kind.BUILDING_TYPES, b, "Das Gebäude"));
            data.path("unlock").path("anyBuildings").forEach(b -> known(Kind.BUILDING_TYPES, b.asText(), "Das Gebäude"));
            data.path("unlock").path("extensions").forEach(e -> require(all.get(Kind.BUILDING_TYPES).values().stream()
                            .flatMap(b -> stream(b.data.path("extensions"))).anyMatch(x -> x.path("key").equals(e)),
                    "Die Erweiterung " + e.asText() + " gibt es in keinem Gebäude."));
            Set<String> departments = all.get(Kind.BUILDING_TYPES).values().stream().map(Doc::data)
                    .flatMap(b -> Stream.concat(stream(b.path("capacity").path("departments")),
                            stream(b.path("extensions")).flatMap(e -> stream(e.path("departments")))))
                    .map(JsonNode::asText).collect(Collectors.toSet());
            for (String field : List.of("patients", "prisoners")) {
                JsonNode group = data.path(field);
                require(group.path("min").asInt() <= group.path("max").asInt(),
                        "Die Mindestzahl an Personen ist größer als die Höchstzahl.");
                if (group.has("role")) {
                    role(group.get("role").asText());
                }
                group.path("departments").forEach(d -> require(departments.contains(d.asText()),
                        "Die Fachrichtung " + d.asText() + " gibt es in keinem Krankenhaus."));
            }
        }

        private void requirements(JsonNode list) {
            for (JsonNode r : list) {
                switch (r.path("type").asText()) {
                    case "vehicle" -> role(r.path("role").asText());
                    case "training" -> known(Kind.TRAININGS, r.path("key").asText(), "Den Lehrgang");
                    default -> {
                    }
                }
            }
        }

        private void role(String role) {
            require(roles.contains(role), "Die Fahrzeugfunktion " + role + " gibt es nicht.");
        }

        private boolean builds(String from, String target, Set<String> seen) {
            Doc doc = all.get(Kind.TRAININGS).get(from);
            return doc != null && seen.add(from) && stream(doc.data.path("requires"))
                    .map(JsonNode::asText).anyMatch(n -> n.equals(target) || builds(n, target, seen));
        }

        private boolean reaches(String from, String target, Set<String> seen) {
            Doc doc = all.get(Kind.MISSION_TEMPLATES).get(from);
            return doc != null && seen.add(from) && stream(doc.data.path("escalations"))
                    .map(e -> e.path("template").asText()).anyMatch(n -> n.equals(target) || reaches(n, target, seen));
        }

        private void vehicle(JsonNode data) {
            require(data.path("minCrew").asInt() <= data.path("maxCrew").asInt(),
                    "Die Mindestbesatzung ist größer als die Höchstbesatzung.");
            data.path("allowedBuildings").forEach(b -> {
                known(Kind.BUILDING_TYPES, b.asText(), "Das Gebäude");
                Doc building = all.get(Kind.BUILDING_TYPES).get(b.asText());
                require(building == null || building.data.path("org").equals(data.path("org"))
                                || stream(building.data.path("extensions")).flatMap(e -> stream(e.path("unlocks")))
                                .anyMatch(data.path("key")::equals),
                        "Das Gebäude " + b.asText() + " gehört zu einer anderen Organisation. Dort geht das nur mit "
                                + "einer Erweiterung, die das Fahrzeug freischaltet.");
            });
            int needed = 0;
            for (JsonNode need : data.path("requiredTrainings")) {
                known(Kind.TRAININGS, need.path("key").asText(), "Den Lehrgang");
                needed = Math.max(needed, need.path("count").asInt());
            }
            require(needed <= data.path("maxCrew").asInt(), "So viele Ausgebildete passen nicht in das Fahrzeug.");
            data.path("capabilities").path("roles").forEach(r -> role(r.asText()));
        }

        private void equipment(String key, JsonNode data) {
            require(!all.get(Kind.VEHICLE_TYPES).containsKey(key), "Diesen Schlüssel hat schon ein Fahrzeug.");
            boolean module = "MODULE".equals(data.path("kind").asText());
            require(!module || data.path("size").asInt() > 0, "Ein Rollcontainer braucht eine Größe.");
            data.path("carriers").forEach(c -> {
                Doc container = all.get(Kind.EQUIPMENT_TYPES).get(c.asText());
                require(all.get(Kind.VEHICLE_TYPES).containsKey(c.asText()) || module && container != null
                                && "CONTAINER".equals(container.data.path("kind").asText()),
                        "Das Trägerfahrzeug " + c.asText() + " gibt es nicht.");
            });
            data.path("allowedBuildings").forEach(b -> known(Kind.BUILDING_TYPES, b.asText(), "Das Gebäude"));
            data.path("requiredTrainings")
                    .forEach(n -> known(Kind.TRAININGS, n.path("key").asText(), "Den Lehrgang"));
            data.path("capabilities").path("roles").forEach(r -> role(r.asText()));
            data.path("capabilities").path("untrainedRoles").forEach(r -> role(r.asText()));
        }

        private void placeable(JsonNode types) {
            types.forEach(t -> require(all.get(Kind.VEHICLE_TYPES).containsKey(t.asText())
                            || all.get(Kind.EQUIPMENT_TYPES).containsKey(t.asText()),
                    "Das Fahrzeug oder die Ausrüstung " + t.asText() + " gibt es nicht."));
        }

        private void building(JsonNode data) {
            BiConsumer<JsonNode, String> unique = (list, message) -> require(stream(list)
                    .map(e -> e.path("key").asText()).distinct().count() == list.size(), message);
            unique.accept(data.path("extensions"), "Eine Erweiterung kommt doppelt vor.");
            int staff = 0;
            for (JsonNode s : data.path("capacity").path("staff")) {
                staff += s.path("count").asInt();
                s.path("trainings").forEach(t -> known(Kind.TRAININGS, t.asText(), "Den Lehrgang"));
            }
            require(staff <= data.path("capacity").path("personnel").asInt(),
                    "Das Grundpersonal passt nicht in das Gebäude.");
            require(!data.path("capacity").has("levels") || data.path("baseSlots").asInt() > 0,
                    "Ausbaustufen gibt es nur bei Gebäuden mit Stellplätzen.");
            require(data.path("capacity").path("beds").asInt() > 0 || !data.path("capacity").has("clinic") && stream(data.path("extensions")).noneMatch(x -> x.has("clinic")),
                    "Bereiche für den Klinikbetrieb gibt es nur bei Gebäuden mit Betten.");
            require(data.path("capacity").path("controlCenter").asBoolean() || stream(data.path("extensions")).anyMatch(x -> x.path("controlCenter").asBoolean())
                            || stream(data.path("extensions")).noneMatch(x -> x.has("control")),
                    "Ausstattung für Disponenten gibt es nur bei Gebäuden mit Leitstelle.");
            // Nur Erweiterungen, die weiter oben stehen: So kann keine auf sich selbst warten.
            Set<String> earlier = new HashSet<>();
            for (JsonNode extension : data.path("extensions")) {
                extension.path("requires").forEach(r -> require(earlier.contains(r.asText()), "Die Erweiterung "
                        + extension.path("key").asText() + " setzt " + r.asText()
                        + " voraus, das muss weiter oben in der Liste stehen."));
                placeable(extension.path("unlocks"));
                extension.path("bays").forEach(b -> placeable(b.path("types")));
                extension.path("trained").forEach(n -> known(Kind.TRAININGS, n.path("key").asText(), "Den Lehrgang"));
                if (extension.has("countsAs")) {
                    known(Kind.BUILDING_TYPES, extension.get("countsAs").asText(), "Das Gebäude");
                }
                if (extension.has("teaches")) {
                    known(Kind.BUILDING_TYPES, extension.get("teaches").asText(), "Die Schule");
                    require(data.path("capacity").path("classrooms").asInt() > 0,
                            "Weitere Lehrgänge kann nur eine Schule anbieten.");
                }
                require(!extension.path("controlCenter").asBoolean() || data.path("baseSlots").asInt() > 0,
                        "Eine Leitstelle als Erweiterung gibt es nur bei Wachen.");
                require(!extension.path("atBuild").asBoolean() || data.path("baseSlots").asInt() > 0 && extension.path("requires").isEmpty()
                                && extension.path("perBuildings").asInt() + extension.path("minBeds").asInt() == 0 && !extension.has("countsAs") && !extension.path("controlCenter").asBoolean(),
                        "Beim Bau wählbar ist nur eine Erweiterung einer Wache, die nichts voraussetzt, nicht wie ein anderes Gebäude zählt und keine Leitstelle ist.");
                require(extension.path("extraRadius").asInt() + extension.path("extraMissions").asInt() == 0 || data.path("baseSlots").asInt() > 0,
                        "Ein größeres Einsatzgebiet und mehr Einsätze gibt es nur bei Wachen.");
                require(!extension.has("specialization") || earlier.contains(extension.get("specialization").asText()),
                        "Die Spezialisierung " + extension.path("key").asText()
                                + " braucht ihre Erweiterung weiter oben in der Liste.");
                earlier.add(extension.path("key").asText());
            }
            boolean first = data.path("capacity").path("firstStation").asBoolean();
            require(!first || data.path("baseSlots").asInt() > 0 && !"ALLIANCE".equals(data.path("capacity").path("owner").asText()),
                    "Als erstes Gebäude geht nur eine Wache mit Stellplätzen, die ein Spieler bauen darf.");
            require(!first || !data.path("capacity").has("needs"), "Ein erstes Gebäude kann kein anderes voraussetzen.");
            for (JsonNode item : data.path("capacity").path("startEquipment")) {
                known(Kind.EQUIPMENT_TYPES, item.asText(), "Die Ausrüstung");
                if (!all.get(Kind.EQUIPMENT_TYPES).containsKey(item.asText())) {
                    continue;
                }
                JsonNode type = all.get(Kind.EQUIPMENT_TYPES).get(item.asText()).data;
                require("TRAILER".equals(type.path("kind").asText()) && contains(type.path("allowedBuildings"), current),
                        type.path("name").asText() + " kann nicht zum Start dazugehören. Es muss ein Anhänger sein, der in dieses Gebäude darf.");
                require(all.get(Kind.VEHICLE_TYPES).entrySet().stream().anyMatch(v -> contains(type.path("carriers"), v.getKey())
                                && v.getValue().data.path("capabilities").path("starter").asBoolean() && contains(v.getValue().data.path("allowedBuildings"), current)),
                        type.path("name").asText() + ": Kein erstes Fahrzeug dieser Wache kann das ziehen.");
            }
            JsonNode areas = data.path("capacity").path("startAreas");
            unique.accept(areas, "Ein Fachbereich kommt doppelt vor.");
            for (JsonNode area : areas) {
                require(!area.has("extension") || earlier.contains(area.get("extension").asText()),
                        "Die Erweiterung zum Fachbereich " + area.path("name").asText() + " gibt es nicht.");
                require(stream(data.path("extensions")).noneMatch(x -> x.path("controlCenter").asBoolean()
                        && x.path("key").asText().equals(area.path("extension").asText())), "Eine Leitstelle kann nicht zum Fachbereich gehören.");
                for (JsonNode vehicle : area.path("vehicles")) {
                    known(Kind.VEHICLE_TYPES, vehicle.asText(), "Das Fahrzeug");
                    if (!all.get(Kind.VEHICLE_TYPES).containsKey(vehicle.asText())) {
                        continue;
                    }
                    JsonNode type = all.get(Kind.VEHICLE_TYPES).get(vehicle.asText()).data;
                    require(type.path("capabilities").path("starter").asBoolean()
                                    && contains(type.path("allowedBuildings"), current),
                            type.path("name").asText() + " ist hier kein erstes Fahrzeug. Setze beim Fahrzeug den Haken "
                                    + "und erlaube dieses Gebäude.");
                }
            }
        }
    }
}
