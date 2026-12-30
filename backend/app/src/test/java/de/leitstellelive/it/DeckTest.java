package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;

@Import(DeckTest.Pressed.class)
class DeckTest extends IntegrationTest {

    @TestConfiguration
    static class Pressed {
        static final List<de.leitstellelive.core.GameEvents.DeckCommand> SEEN = new java.util.concurrent.CopyOnWriteArrayList<>();

        @EventListener
        void on(de.leitstellelive.core.GameEvents.DeckCommand e) {
            SEEN.add(e);
        }
    }

    private static final String TAB = "0123456789abcdef";

    @AfterEach
    void reset() {
        settings.set("feature.streamDeck", "true");
        settings.set("system.maintenance", "false");
        Pressed.SEEN.clear();
    }

    /** Das Plugin: kein Cookie, nur der Schlüssel. */
    private Response deck(String method, String path, Object body, String key) {
        try {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).header("Content-Type", "application/json")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
            if (key != null) {
                request.header("Authorization", "Bearer " + key);
            }
            var response = HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
            return new Response(response.statusCode(), response.body().isBlank() ? null : mapper.readTree(response.body()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonNode ok(Response response) {
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body();
    }

    private String code(Client player) {
        return ok(player.post("/api/v1/me/deck/code", null)).get("code").asText();
    }

    private Response pair(String code) {
        return deck("POST", "/api/v1/deck/pair", Map.of("code", code, "name", "Büro-PC"), null);
    }

    private String key(Client player) {
        return ok(pair(code(player))).get("key").asText();
    }

    private int state(String key) {
        return deck("GET", "/api/v1/deck/state", null, key).status();
    }

    private static Map<String, Object> view(long idle, Long mission) {
        Map<String, Object> view = new HashMap<>(Map.of("idle", idle, "selected", 2, "missing", 1, "open", 5, "lacking", 3, "muted", false, "volume", 80));
        view.put("mission", mission);
        return view;
    }

    private void show(Client player, String tab, long idle, Long mission) {
        assertThat(player.send("PUT", "/api/v1/me/deck/view/" + tab, view(idle, mission), true).status()).isEqualTo(204);
    }

    @Test
    void aCodeConnectsOnceAndTheKeyOnlyOpensTheDeck() {
        Client player = player();
        String code = code(player);
        JsonNode paired = ok(pair(code.toLowerCase().substring(0, 4) + " " + code.substring(4)));
        assertThat(paired.get("player").asText()).isEqualTo(player.name);
        String key = paired.get("key").asText();
        assertThat(pair(code).status()).isEqualTo(400);
        assertThat(ok(deck("GET", "/api/v1/deck/state", null, key)).get("player").asText()).isEqualTo(player.name);

        assertThat(deck("GET", "/api/v1/me", null, key).status()).isEqualTo(401);
        assertThat(deck("GET", "/api/v1/me/deck", null, key).status()).isEqualTo(401);
        assertThat(deck("POST", "/api/v1/me/deck/code", null, key).status()).isIn(401, 403);
        assertThat(db.sql("SELECT key_hash FROM deck_devices WHERE user_id = :id").param("id", player.id).query(String.class).single()).hasSize(64).isNotEqualTo(key);
        assertThat(ok(player.get("/api/v1/me/deck")).at("/devices/0/name").asText()).isEqualTo("Büro-PC");
        assertThat(player.get("/api/v1/me/deck").body().toString()).doesNotContain(key);
    }

    @Test
    void theSessionOfTheBrowserDoesNotCount() {
        Client player = player();
        assertThat(player.get("/api/v1/deck/state").status()).isEqualTo(401);
        assertThat(player.post("/api/v1/deck/press", Map.of("action", "mission.next")).status()).isEqualTo(401);
        assertThat(state(null)).isEqualTo(401);
        assertThat(state("x".repeat(43))).isEqualTo(401);
    }

    @Test
    void oldCodesAreRefused() {
        Client player = player();
        String first = code(player);
        String second = code(player);
        assertThat(pair(first).status()).isEqualTo(400);
        db.sql("UPDATE deck_codes SET expires_at = now() - interval '1 second' WHERE user_id = :id").param("id", player.id).update();
        assertThat(pair(second).status()).isEqualTo(400);
        String third = code(player);
        db.sql("UPDATE users SET session_version = session_version + 1 WHERE id = :id").param("id", player.id).update();
        assertThat(pair(third).status()).isEqualTo(400);
        assertThat(deck("POST", "/api/v1/deck/pair", Map.of("code", second, "name", "<b>"), null).status()).isEqualTo(400);
    }

    @Test
    void aRemovedDeviceABanAndANewPasswordEndTheConnection() {
        Client player = player();
        Client other = player();
        String key = key(player);
        long id = ok(player.get("/api/v1/me/deck")).at("/devices/0/id").asLong();
        assertThat(other.send("DELETE", "/api/v1/me/deck/" + id, null, true).status()).isEqualTo(404);
        assertThat(state(key)).isEqualTo(200);
        assertThat(ok(player.send("DELETE", "/api/v1/me/deck/" + id, null, true)).get("devices")).isEmpty();
        assertThat(state(key)).isEqualTo(401);

        String second = key(player);
        db.sql("UPDATE users SET banned_until = now() + interval '1 hour' WHERE id = :id").param("id", player.id).update();
        assertThat(state(second)).isEqualTo(401);
        db.sql("UPDATE users SET banned_until = NULL WHERE id = :id").param("id", player.id).update();
        assertThat(state(second)).isEqualTo(200);
        db.sql("UPDATE users SET session_version = session_version + 1 WHERE id = :id").param("id", player.id).update();
        assertThat(state(second)).isEqualTo(401);
    }

    @Test
    void theDeckCanDisconnectItself() {
        Client player = player();
        String key = key(player);
        assertThat(deck("DELETE", "/api/v1/deck/device", null, key).status()).isEqualTo(204);
        assertThat(state(key)).isEqualTo(401);
        assertThat(ok(player.get("/api/v1/me/deck")).get("devices")).isEmpty();
    }

    @Test
    void theTeamCanSwitchItOffAndMaintenanceHolds() {
        Client player = player();
        String key = key(player);
        settings.set("system.maintenance", "true");
        assertThat(state(key)).isEqualTo(503);
        settings.set("system.maintenance", "false");
        settings.set("feature.streamDeck", "false");
        assertThat(state(key)).isEqualTo(409);
        assertThat(player.post("/api/v1/me/deck/code", null).status()).isEqualTo(409);
        assertThat(ok(player.get("/api/v1/me/deck")).get("available").asBoolean()).isFalse();
    }

    @Test
    void showsNumbersAndOnlyOwnVehicles() {
        Client player = player();
        Client other = player();
        long mine = vehicle(player, station(player));
        long foreign = vehicle(other, station(other));
        String key = key(player);
        JsonNode state = ok(deck("GET", "/api/v1/deck/state?vehicles=" + mine + "," + foreign, null, key));
        assertThat(state.get("vehicles")).hasSize(1);
        assertThat(state.at("/vehicles/0/id").asLong()).isEqualTo(mine);
        assertThat(state.at("/vehicles/0/org").asText()).isEqualTo("fire");
        assertThat(state.at("/fms/fire").elements().next().asInt()).isEqualTo(1);
        assertThat(state.get("credits").asLong()).isEqualTo(value("SELECT credits FROM users WHERE id = :id", player.id, Long.class));
        assertThat(state.get("browser").asBoolean()).isFalse();
        assertThat(ok(deck("GET", "/api/v1/deck/options", null, key)).get("vehicles")).hasSize(1);
        assertThat(ok(deck("GET", "/api/v1/deck/state", null, key)).get("vehicles")).isEmpty();
    }

    @Test
    void keysReachTheWindowThatWasUsedLast() {
        Client player = player();
        String key = key(player);
        Map<String, String> press = Map.of("action", "mission.preset", "value", "7");
        assertThat(deck("POST", "/api/v1/deck/press", press, key).status()).isEqualTo(409);

        show(player, "fedcba9876543210", 0, null);
        // Ein im Hintergrund geöffnetes Fenster übernimmt die Tasten nicht, auch wenn es sich später meldet.
        show(player, TAB, 60_000, 9L);
        assertThat(ok(deck("GET", "/api/v1/deck/state", null, key)).at("/view/mission").isMissingNode() || ok(deck("GET", "/api/v1/deck/state", null, key)).at("/view/mission").isNull()).isTrue();
        assertThat(deck("POST", "/api/v1/deck/press", press, key).status()).isEqualTo(204);
        show(player, TAB, 0, 9L);
        assertThat(ok(deck("GET", "/api/v1/deck/state", null, key)).at("/view/mission").asLong()).isEqualTo(9);
        assertThat(deck("POST", "/api/v1/deck/press", Map.of("action", "call.answer"), key).status()).isEqualTo(204);
        assertThat(Pressed.SEEN).extracting(e -> e.tab() + " " + e.action() + " " + e.value()).containsExactly("fedcba9876543210 mission.preset 7", TAB + " call.answer null");

        assertThat(player.send("DELETE", "/api/v1/me/deck/view/" + TAB, null, true).status()).isEqualTo(204);
        assertThat(player.send("DELETE", "/api/v1/me/deck/view/fedcba9876543210", null, true).status()).isEqualTo(204);
        assertThat(ok(deck("GET", "/api/v1/deck/state", null, key)).get("browser").asBoolean()).isFalse();
        assertThat(deck("POST", "/api/v1/deck/press", Map.of("action", "a b"), key).status()).isEqualTo(400);
    }

    @Test
    void thereIsALimitPerAccount() {
        Client player = player();
        key(player);
        db.sql("INSERT INTO deck_devices (user_id, key_hash, name, session_version) SELECT :id, 'x' || :id || '-' || n, 'PC', 0 FROM generate_series(1, 9) n").param("id", player.id).update();
        assertThat(player.post("/api/v1/me/deck/code", null).status()).isEqualTo(409);
    }
}
