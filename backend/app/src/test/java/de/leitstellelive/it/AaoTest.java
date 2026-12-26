package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Alarm- und Ausrückeordnung. */
class AaoTest extends IntegrationTest {

    private static final Map<String, Object> LF = item("role", "LF", 2);
    private static final Map<String, Object> DLK = item("type", "dlk-23", 1);

    private static Map<String, Object> item(String kind, String key, int count) {
        return Map.of("kind", kind, "key", key, "count", count);
    }

    private static Map<String, Object> preset(String name, Integer hotkey, String color, List<?> items) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("hotkey", hotkey);
        body.put("color", color);
        body.put("items", items);
        return body;
    }

    private static Map<String, Object> preset(String name, Integer hotkey) {
        return preset(name, hotkey, "#ff0000", List.of(LF));
    }

    private Response create(Client client, Object body) {
        return client.post("/api/v1/aao", body);
    }

    private Response update(Client client, long id, Object body) {
        return client.send("PUT", "/api/v1/aao/" + id, body, true);
    }

    private Response delete(Client client, long id) {
        return client.send("DELETE", "/api/v1/aao/" + id, null, true);
    }

    private Response order(Client client, List<Long> ids) {
        return client.send("PUT", "/api/v1/aao/order", Map.of("ids", ids), true);
    }

    private static List<String> names(JsonNode presets) {
        List<String> result = new ArrayList<>();
        presets.forEach(p -> result.add(p.get("name").asText()));
        return result;
    }

    private JsonNode aao(Client client) {
        return client.get("/api/v1/state").body().get("aao");
    }

    @Test
    void presetsCanBeCreatedChangedAndDeleted() {
        Client player = player();

        Response created = create(player, preset("  B2  ", 2, "#A1b2C3", List.of(LF, DLK)));

        assertThat(created.status()).as("%s", created.body()).isEqualTo(200);
        JsonNode first = created.body().get(0);
        assertThat(first.get("name").asText()).isEqualTo("B2");
        assertThat(first.get("hotkey").asInt()).isEqualTo(2);
        assertThat(first.get("color").asText()).isEqualTo("#A1b2C3");
        assertThat(first.get("items")).isEqualTo(mapper.valueToTree(List.of(LF, DLK)));

        long id = first.get("id").asLong();
        Response changed = update(player, id, preset("B3", 2, "#000000", List.of(DLK)));
        assertThat(changed.status()).isEqualTo(200);
        assertThat(changed.body()).hasSize(1);
        assertThat(changed.body().get(0).get("name").asText()).isEqualTo("B3");
        assertThat(changed.body().get(0).get("items")).hasSize(1);

        Response deleted = delete(player, id);
        assertThat(deleted.status()).isEqualTo(200);
        assertThat(deleted.body()).isEmpty();
        assertThat(delete(player, id).status()).isEqualTo(404);
        assertThat(update(player, id, preset("B3", null)).status()).isEqualTo(404);
    }

    @Test
    void orderCanBeChangedAndNeedsAllPresets() {
        Client player = player();
        create(player, preset("A", null));
        create(player, preset("B", null));
        JsonNode all = create(player, preset("C", null)).body();
        assertThat(names(all)).containsExactly("A", "B", "C");
        long a = all.get(0).get("id").asLong();
        long b = all.get(1).get("id").asLong();
        long c = all.get(2).get("id").asLong();

        Response reordered = order(player, List.of(c, a, b));

        assertThat(reordered.status()).isEqualTo(200);
        assertThat(names(reordered.body())).containsExactly("C", "A", "B");
        assertThat(order(player, List.of(c, a)).status()).isEqualTo(409);
        assertThat(order(player, List.of(c, a, a)).status()).isEqualTo(409);
        assertThat(order(player, List.of(c, a, b, b)).status()).isEqualTo(409);
        assertThat(names(create(player, preset("D", null)).body())).containsExactly("C", "A", "B", "D");
    }

    @Test
    void hotkeyCanOnlyBeUsedOnce() {
        Client player = player();
        create(player, preset("A", 1));
        JsonNode both = create(player, preset("B", 2)).body();
        long b = both.get(1).get("id").asLong();

        assertThat(create(player, preset("C", 1)).status()).isEqualTo(409);
        Response taken = update(player, b, preset("B", 1));
        assertThat(taken.status()).isEqualTo(409);
        assertThat(taken.body().get("message").asText()).contains("Taste 1", "A");
        assertThat(update(player, b, preset("B neu", 2)).status()).isEqualTo(200);
        assertThat(create(player, preset("C", null)).status()).isEqualTo(200);
        assertThat(create(player, preset("D", null)).status()).isEqualTo(200);
        // Die Taste eines anderen Spielers stört nicht.
        assertThat(create(player(), preset("A", 1)).status()).isEqualTo(200);
    }

    @Test
    void invalidInputIsRejected() {
        Client player = player();
        for (String color : new String[] {"red", "#fff", "#12345g", null}) {
            assertThat(create(player, preset("A", null, color, List.of(LF))).status()).as("Farbe %s", color)
                    .isEqualTo(400);
        }
        assertThat(create(player, preset(" ", null)).status()).isEqualTo(400);
        assertThat(create(player, preset("x".repeat(31), null)).status()).isEqualTo(400);
        assertThat(create(player, preset("A", 0)).status()).isEqualTo(400);
        assertThat(create(player, preset("A", 10)).status()).isEqualTo(400);
        assertThat(create(player, preset("A", null, "#ff0000", List.of())).status()).isEqualTo(400);
        assertThat(create(player, preset("A", null, "#ff0000", List.of(item("role", "LF", 0)))).status())
                .isEqualTo(400);
        assertThat(create(player, preset("A", null, "#ff0000", List.of(item("role", "LF", 51)))).status())
                .isEqualTo(400);
        assertThat(aao(player)).isEmpty();
    }

    @Test
    void unknownAndRepeatedVehicleKindsAreRejected() {
        Client player = player();
        for (Map<String, Object> unknown : List.of(item("role", "XYZ", 1), item("type", "LF", 1),
                item("role", "lf-20", 1), item("other", "LF", 1))) {
            assertThat(create(player, preset("A", null, "#ff0000", List.of(unknown))).status()).as("%s", unknown)
                    .isEqualTo(400);
        }
        assertThat(create(player, preset("A", null, "#ff0000", List.of(LF, item("role", "LF", 1)))).status())
                .isEqualTo(400);
        // Funktion und Fahrzeugtyp sind verschiedene Arten.
        assertThat(create(player, preset("A", null, "#ff0000", List.of(LF, item("type", "lf-20", 1)))).status())
                .isEqualTo(200);
    }

    @Test
    void presetsKnowAlternativesStationsAndWhenTheyFit() throws Exception {
        Client player = player();
        long station = station(player);
        Map<String, Object> either = new HashMap<>(LF);
        either.put("or", List.of(Map.of("kind", "type", "key", "dlk-23")));
        either.put("buildingId", station);
        Map<String, Object> body = preset("Feuer", 1, "#ff0000", List.of(either, LF));
        body.putAll(Map.of("folder", " Brand ", "words", List.of("brand", " Rauch "), "orgs", List.of("fire"), "fillUp", true, "direct", true));

        Response created = create(player, body);

        assertThat(created.status()).as("%s", created.body()).isEqualTo(200);
        JsonNode saved = aao(player).get(0);
        assertThat(saved.get("folder").asText()).isEqualTo("Brand");
        assertThat(saved.get("words")).extracting(JsonNode::asText).containsExactly("brand", "Rauch");
        assertThat(saved.get("orgs")).extracting(JsonNode::asText).containsExactly("fire");
        assertThat(saved.get("fillUp").asBoolean()).isTrue();
        assertThat(saved.get("direct").asBoolean()).isTrue();
        assertThat(saved.get("items").get(0)).isEqualTo(mapper.readTree(mapper.writeValueAsString(either)));
        assertThat(saved.get("items").get(1)).isEqualTo(mapper.valueToTree(LF));

        long foreign = station(player());
        for (Map<String, Object> wrong : List.<Map<String, Object>>of(Map.of("buildingId", foreign), Map.of("or", List.of(Map.of("kind", "role", "key", "XYZ"))),
                Map.of("or", List.of(Map.of("kind", "role", "key", "LF"))))) {
            Map<String, Object> bad = new HashMap<>(LF);
            bad.putAll(wrong);
            assertThat(create(player, preset("X", null, "#ff0000", List.of(bad))).status()).as("%s", wrong).isEqualTo(400);
        }
        Map<String, Object> org = preset("X", null);
        org.put("orgs", List.of("army"));
        assertThat(create(player, org).status()).isEqualTo(400);
        assertThat(aao(player)).hasSize(1);
    }

    @Test
    void numberOfPresetsIsLimited() {
        Client player = player();
        // 49 direkt, sonst greift vorher die Anfragebegrenzung je Spieler.
        db.sql("INSERT INTO aao_presets (user_id, name, color, requirements_json, sort) "
                        + "SELECT :u, 'V' || i, '#ff0000', '[]', i FROM generate_series(1, 49) i")
                .param("u", player.id).update();
        assertThat(create(player, preset("fünfzig", null)).status()).isEqualTo(200);

        assertThat(create(player, preset("zu viel", null)).status()).isEqualTo(409);

        JsonNode all = aao(player);
        assertThat(all).hasSize(50);
        assertThat(update(player, all.get(0).get("id").asLong(), preset("geändert", null)).status()).isEqualTo(200);
    }

    @Test
    void foreignPresetsAreNotFound() {
        Client owner = player();
        Client intruder = player();
        long id = create(owner, preset("A", 1)).body().get(0).get("id").asLong();

        assertThat(update(intruder, id, preset("Meins", null)).status()).isEqualTo(404);
        assertThat(delete(intruder, id).status()).isEqualTo(404);
        assertThat(order(intruder, List.of(id)).status()).isEqualTo(409);

        assertThat(names(aao(owner))).containsExactly("A");
        assertThat(aao(intruder)).isEmpty();
    }

    @Test
    void stateContainsThePresetsInOrder() {
        Client player = player();
        assertThat(aao(player)).isEmpty();
        IntStream.rangeClosed(1, 3).forEach(i -> create(player, preset("V" + i, i)));

        JsonNode state = aao(player);

        assertThat(names(state)).containsExactly("V1", "V2", "V3");
        assertThat(state.get(2).get("hotkey").asInt()).isEqualTo(3);
        assertThat(state.get(0).get("items").get(0).get("key").asText()).isEqualTo("LF");
    }
}
