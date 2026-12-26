package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.SeedLoader;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.core.io.ClassPathResource;

/** Inhalts-Editoren: Prüfung, Versionen, Entwürfe, Import und Export. */
class AdminContentTest extends AdminFixtures {

    @Autowired
    SeedLoader loader;

    private static final String TEMPLATES = ADMIN + "/content/mission-templates";

    private ObjectNode item(Client admin, String kind, String key) {
        for (JsonNode i : admin.get(ADMIN + "/content/" + kind).body()) {
            if (i.get("key").asText().equals(key)) {
                return (ObjectNode) i.get("data");
            }
        }
        throw new AssertionError(key);
    }

    private Response save(Client admin, String kind, ObjectNode data, boolean active) {
        return put(admin, ADMIN + "/content/" + kind + "/" + data.get("key").asText(),
                Map.of("data", data, "active", active));
    }

    @ParameterizedTest
    @ValueSource(strings = {"mission-templates", "vehicle-types", "building-types", "trainings"})
    void exportEqualsTheSeedFileAndCanBeImportedAgain(String kind) throws IOException {
        Client editor = admin(Role.CONTENT_EDITOR);
        JsonNode exported = editor.get(ADMIN + "/content/" + kind + "/export").body();
        JsonNode seed = mapper.readTree(new ClassPathResource("seed/" + kind + ".json").getInputStream());
        Map<String, JsonNode> byKey = new java.util.HashMap<>();
        exported.forEach(n -> byKey.put(n.get("key").asText(), n));
        for (JsonNode n : seed) {
            ObjectNode expected = n.deepCopy();
            // Weggelassen wird, was der Vorgabe entspricht.
            expected.properties().removeIf(e -> List.of("escalations", "reinforcements", "patients", "prisoners",
                    "capacity").contains(e.getKey()) && e.getValue().isEmpty());
            assertThat(normal(byKey.get(n.get("key").asText()))).isEqualTo(normal(expected));
        }
        ok(editor.post(ADMIN + "/content/" + kind + "/import", Map.of("items", exported)));
        assertThat(editor.get(ADMIN + "/content/" + kind + "/export").body()).isEqualTo(exported);
    }

    /** Zahlen ohne Unterschied zwischen 1 und 1.0. */
    private Object normal(JsonNode n) {
        if (n.isNumber()) {
            return n.decimalValue().stripTrailingZeros().toPlainString();
        }
        if (n.isArray()) {
            return java.util.stream.StreamSupport.stream(n.spliterator(), false).map(this::normal).toList();
        }
        if (n.isObject()) {
            Map<String, Object> map = new java.util.TreeMap<>();
            n.fields().forEachRemaining(e -> map.put(e.getKey(), normal(e.getValue())));
            return map;
        }
        return n.asText();
    }

    @Test
    void draftsBecomeActiveAndKeepTheirHistory() {
        Client editor = admin(Role.CONTENT_EDITOR);
        ObjectNode data = item(editor, "mission-templates", "b1-muellbehaelter").put("key", "test-" + editor.name)
                .put("keyword", "Testlage");
        ok(save(editor, "mission-templates", data, false));
        String key = data.get("key").asText();
        assertThat(catalog.missionTemplate(key)).isEmpty();
        ok(save(editor, "mission-templates", data.put("credits", 999), true));
        assertThat(catalog.missionTemplate(key).orElseThrow().credits()).isEqualTo(999);

        ok(editor.post(TEMPLATES + "/bulk", Map.of("keys", List.of(key), "creditsPercent", 10)));
        assertThat(catalog.missionTemplate(key).orElseThrow().credits()).isEqualTo(1099);
        JsonNode versions = editor.get(TEMPLATES + "/" + key + "/versions").body();
        assertThat(versions).hasSize(2);
        assertThat(versions.at("/0/data/credits").asLong()).isEqualTo(999);
        assertThat(versions.at("/1/active").asBoolean()).isFalse();

        assertThat(delete(editor, TEMPLATES + "/" + key).status()).as("aktiv").isEqualTo(409);
        ok(save(editor, "mission-templates", data, false));
        ok(delete(editor, TEMPLATES + "/" + key));
        assertThat(delete(editor, TEMPLATES + "/b1-muellbehaelter").status()).as("mitgeliefert").isEqualTo(409);
    }

    @Test
    void brokenContentIsRejectedWithAReadableMessage() {
        Client editor = admin(Role.CONTENT_EDITOR);
        ObjectNode template = item(editor, "mission-templates", "b1-muellbehaelter");
        Response negative = save(editor, "mission-templates", template.deepCopy().put("credits", -1), true);
        assertThat(negative.status()).isEqualTo(400);
        assertThat(negative.body().get("message").asText()).startsWith("b1-muellbehaelter: credits: ");

        ObjectNode loop = item(editor, "mission-templates", "b1-schuppen");
        loop.putArray("escalations").addObject().put("template", "b1-muellbehaelter").put("probability", 0.1)
                .put("afterSeconds", 100);
        assertThat(save(editor, "mission-templates", loop, true).body().get("message").asText()).contains("im Kreis");

        ObjectNode vehicle = item(editor, "vehicle-types", "lf-20");
        assertThat(save(editor, "vehicle-types", vehicle.deepCopy().put("minCrew", 50), true).status()).isEqualTo(400);
        assertThat(save(editor, "vehicle-types", vehicle.deepCopy().put("org", "police"), true).status()).isEqualTo(400);
        assertThat(put(editor, ADMIN + "/content/vehicle-types/anders", Map.of("data", vehicle, "active", true))
                .status()).isEqualTo(400);
        assertThat(editor.get(ADMIN + "/content/users").status()).isEqualTo(404);
    }

    @Test
    void clearedFieldsStayClearedAfterARestart() throws Exception {
        Client editor = admin(Role.CONTENT_EDITOR);
        ObjectNode original = item(editor, "building-types", "feuerwache").deepCopy();
        ObjectNode changed = original.deepCopy();
        assertThat(((ObjectNode) changed.get("capacity")).remove("staff")).isNotNull();
        try {
            ok(save(editor, "building-types", changed, true));
            loader.run(new DefaultApplicationArguments());
            assertThat(item(editor, "building-types", "feuerwache").get("capacity").has("staff")).isFalse();
        } finally {
            ok(save(editor, "building-types", original, true));
        }
    }

    @Test
    void inactiveVehiclesCannotBeBoughtButStayInTheGame() {
        Client editor = admin(Role.CONTENT_EDITOR);
        Client player = settled();
        long vehicle = vehicle(player, home(player));
        ObjectNode data = item(editor, "vehicle-types", "lf-20");
        try {
            ok(save(editor, "vehicle-types", data, false));
            assertThat(player.buy(home(player), "lf-20").status()).isEqualTo(409);
            assertThat(state(player).get("vehicles")).anyMatch(v -> v.get("id").asLong() == vehicle);
        } finally {
            ok(save(editor, "vehicle-types", data, true));
        }
    }

    @Test
    void transportsFromTestMissionsPayNothing() {
        Client editor = settled();
        long hospital = building(editor, "krankenhaus", "Klinik");
        long rtw = vehicle(editor, building(editor, "rettungswache", "Rettung"), "rtw");
        long mission = mission(editor, "[]", 1, 0, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        db.sql("UPDATE missions SET special = 'TEST' WHERE id = :id").param("id", mission).update();
        travelMillis = 100;
        ok(editor.alarm(mission, rtw));
        awaitStatus(rtw, 5);
        long before = credits(editor);
        ok(depart(editor, rtw, hospital));
        eventually().until(() -> state(mission).equals("ADMITTED"));
        assertThat(credits(editor)).isEqualTo(before);
    }

    @Test
    void testMissionAppearsAtTheEditorsOwnStation() {
        Client editor = admin(Role.CONTENT_EDITOR);
        db.sql("UPDATE users SET credits = 1000000 WHERE id = :id").param("id", editor.id).update();
        ObjectNode data = item(editor, "mission-templates", "b1-muellbehaelter").put("keyword", "Nur ein Test");
        assertThat(editor.post(TEMPLATES + "/test", Map.of("data", data)).status()).as("ohne Wache").isEqualTo(409);
        station(editor);
        ok(editor.post(TEMPLATES + "/test", Map.of("data", data, "position", SCENE)));
        eventually().untilAsserted(() -> assertThat(state(editor).get("missions"))
                .anyMatch(m -> m.get("keyword").asText().equals("Nur ein Test")
                        && m.get("special").asText().equals("TEST") && m.get("credits").asLong() == 0));
        assertThat(editor.post(TEMPLATES + "/test", Map.of("data", data.put("credits", 1_000_001))).status())
                .isEqualTo(400);
    }

    /** Sonst arbeiten Disponenten weiter, die niemand mehr entlassen kann. */
    @Test
    void aStaffedControlCenterStaysOne() {
        Client editor = admin(Role.ADMIN);
        Client player = player();
        long station = station(player);
        String path = ADMIN + "/buildings/" + station;
        ok(put(editor, path, Map.of("name", "Wache 1", "level", 0, "extensions", List.of("ils"))));
        assertThat(put(editor, ADMIN + "/buildings/" + station(player), Map.of("name", "Wache 2", "level", 0, "extensions", List.of("ils"))).status())
                .as("eine je Spieler").isEqualTo(409);
        db.sql("INSERT INTO dispatchers (building_id, name, hired_at, trained_at) VALUES (:id, 'Test', now(), now())").param("id", station).update();
        assertThat(put(editor, path, Map.of("name", "Wache 1", "level", 0, "extensions", List.of())).status()).isEqualTo(409);

        ObjectNode original = item(editor, "building-types", "feuerwache").deepCopy();
        ObjectNode changed = original.deepCopy();
        changed.withArray("extensions").forEach(e -> ((ObjectNode) e).remove("controlCenter"));
        assertThat(save(editor, "building-types", changed, true).status()).isEqualTo(409);
        ok(save(editor, "building-types", original, true));
        db.sql("DELETE FROM buildings WHERE id = :id").param("id", station).update();
    }
}
