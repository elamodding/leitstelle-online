package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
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
    void windowLayoutIsKeptAndCleaned() {
        Client player = player();
        assertThat(player.get("/api/v1/me").body().at("/settings/layout").isMissingNode()).isTrue();

        JsonNode layout = put(player, Map.of("layout", Map.of(
                "left", List.of(Map.of("key", "missions", "size", 900, "collapsed", true), Map.of("key", "<b>")),
                "bottom", List.of(Map.of("key", "chat", "size", -3), Map.of("key", "missions")),
                "floating", List.of(Map.of("key", "stations", "x", 7, "y", -1, "width", 0, "height", 0.5), Map.of("key", "chat")),
                "menu", "oben",
                "hidden", List.of("radio", "chat"), "leftWidth", 99999))).body().at("/settings/layout");

        assertThat(layout.at("/left").toString()).isEqualTo("[{\"key\":\"missions\",\"size\":20.0,\"collapsed\":true}]");
        assertThat(layout.at("/bottom").toString()).isEqualTo("[{\"key\":\"chat\",\"size\":0.05,\"collapsed\":false}]");
        assertThat(layout.at("/floating").toString()).isEqualTo("[{\"key\":\"stations\",\"x\":1.0,\"y\":0.0,"
                + "\"width\":0.05,\"height\":0.5,\"collapsed\":false}]");
        assertThat(layout.at("/menu").asText()).isEqualTo("left");
        assertThat(layout.at("/hidden").toString()).isEqualTo("[\"radio\"]");
        assertThat(layout.at("/leftWidth").asInt()).isEqualTo(3000);
        assertThat(layout.at("/rightWidth").asInt()).isEqualTo(360);

        // Wer andere Einstellungen speichert und die Anordnung weglässt, behält sie.
        put(player, Map.of("maxDistanceKm", 10));
        assertThat(player.get("/api/v1/me").body().at("/settings/layout")).isEqualTo(layout);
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
