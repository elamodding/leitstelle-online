package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Persönliche Einstellungen. */
class SettingsTest extends IntegrationTest {

    @Test
    void newAccountHasDefaults() {
        assertSettings(player().get("/api/v1/me").body(), 50);
    }

    @Test
    void validValuesAreStored() {
        Client player = player();

        Response response = put(player, Map.of("maxDistanceKm", 10));

        assertThat(response.status()).isEqualTo(200);
        assertSettings(response.body(), 10);
        assertSettings(player.get("/api/v1/me").body(), 10);
        assertSettings(player.get("/api/v1/state").body().get("me"), 10);
    }

    @Test
    void invalidOrMissingValuesBecomeDefaults() {
        Client player = player();
        put(player, Map.of("maxDistanceKm", 10));

        assertSettings(put(player, Map.of("maxDistanceKm", 7)).body(), 50);
        put(player, Map.of("maxDistanceKm", 10));
        assertSettings(put(player, Map.of()).body(), 50);
        assertSettings(put(player, Map.of("maxDistanceKm", 400)).body(), 250);
        put(player, Map.of());
        assertSettings(player.get("/api/v1/me").body(), 50);
    }

    @Test
    void savingKeepsOtherStoredSettings() {
        Client player = player();
        db.sql("UPDATE users SET settings_json = '{\"andere\":1}' WHERE id = :id").param("id", player.id).update();

        assertThat(put(player, Map.of("maxDistanceKm", 100)).status()).isEqualTo(200);

        assertThat(value("SELECT (settings_json->>'andere')::int FROM users WHERE id = :id", player.id, Integer.class))
                .isEqualTo(1);
        assertSettings(player.get("/api/v1/me").body(), 100);
    }

    @Test
    void settingsNeedCsrfToken() {
        Client player = player();
        assertThat(player.send("PUT", "/api/v1/me/settings", Map.of("maxDistanceKm", 10), false).status())
                .isEqualTo(403);
    }

    private static Response put(Client client, Object body) {
        return client.send("PUT", "/api/v1/me/settings", body, true);
    }

    private static void assertSettings(JsonNode profile, int ground) {
        assertThat(profile.at("/settings/maxDistanceKm").asInt()).isEqualTo(ground);
    }
}
