package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;

/** Notizen, ignorierte Spieler, Mehrfachkauf und die Liste möglicher Einsätze. */
class PlayAidTest extends StaffFixtures {

    private Response note(Client player, String kind, long id, String text) {
        return player.send("PUT", "/api/v1/notes", Map.of("kind", kind, "refId", id, "text", text), true);
    }

    private JsonNode state(Client player) {
        return player.get("/api/v1/state").body();
    }

    @Test
    void keepsNotesPrivateAndRemovesEmptyOnes() {
        Client player = rich();
        Client other = rich();
        long station = building(player, "feuerwache", "Notizwache");
        assertThat(note(player, "BUILDING", station, "  Tor klemmt ").status()).isEqualTo(204);
        assertThat(note(player, "BUILDING", station, "Tor repariert").status()).isEqualTo(204);
        assertThat(state(player).get("notes")).hasSize(1);
        assertThat(state(player).get("notes").get(0).get("text").asText()).isEqualTo("Tor repariert");
        assertThat(note(other, "BUILDING", station, "fremd").status()).isEqualTo(404);
        assertThat(state(other).get("notes")).isEmpty();
        assertThat(note(player, "BUILDING", station, "x".repeat(501)).status()).isEqualTo(400);
        assertThat(note(player, "BUILDING", station, " ").status()).isEqualTo(204);
        assertThat(state(player).get("notes")).isEmpty();
    }

    @Test
    void remembersIgnoredPlayers() {
        Client player = rich();
        long other = state(rich()).get("me").get("id").asLong();
        long own = state(player).get("me").get("id").asLong();
        assertThat(player.send("PUT", "/api/v1/players/" + other + "/ignored", Map.of("ignored", true), true).status()).isEqualTo(204);
        assertThat(player.send("PUT", "/api/v1/players/" + other + "/ignored", Map.of("ignored", true), true).status()).isEqualTo(204);
        assertThat(state(player).get("ignored")).hasSize(1);
        assertThat(player.send("PUT", "/api/v1/players/" + own + "/ignored", Map.of("ignored", true), true).status()).isEqualTo(400);
        assertThat(player.send("PUT", "/api/v1/players/99999999/ignored", Map.of("ignored", true), true).status()).isEqualTo(404);
        player.send("PUT", "/api/v1/players/" + other + "/ignored", Map.of("ignored", false), true);
        assertThat(state(player).get("ignored")).isEmpty();
    }

    @Test
    void buysSeveralVehiclesOrNone() {
        Client player = rich();
        long station = building(player, "feuerwache", "Großkauf");
        String path = "/api/v1/buildings/" + station + "/vehicles/several";
        long before = state(player).get("me").get("credits").asLong();
        assertThat(player.post(path, Map.of("type", "lf-20", "count", 20)).status()).isEqualTo(409);
        assertThat(state(player).get("vehicles")).isEmpty();
        assertThat(state(player).get("me").get("credits").asLong()).isEqualTo(before);
        Response bought = player.post(path, Map.of("type", "lf-20", "count", 2));
        assertThat(bought.status()).as("%s", bought.body()).isEqualTo(200);
        assertThat(bought.body()).hasSize(2);
        assertThat(state(player).get("vehicles")).hasSize(2);
        assertThat(player.post(path, Map.of("type", "lf-20", "count", 21)).status()).isEqualTo(400);
    }

    @Test
    void listsWhatIsMissingForAMission() {
        Client player = rich();
        long station = building(player, "feuerwache", "Listenwache");
        JsonNode none = player.get("/api/v1/missions/possible?filter=READY").body();
        assertThat(none.get("ready").asInt()).isZero();
        assertThat(none.get("all").asInt()).isGreaterThan(2000);
        bought(player, station, "lf-20");
        JsonNode ready = player.get("/api/v1/missions/possible?filter=READY&org=fire").body();
        assertThat(ready.get("entries")).isNotEmpty();
        assertThat(StreamSupport.stream(ready.get("entries").spliterator(), false).allMatch(e -> e.get("missing").isEmpty())).isTrue();
        JsonNode near = player.get("/api/v1/missions/possible?filter=NEAR&org=fire").body();
        assertThat(StreamSupport.stream(near.get("entries").spliterator(), false).allMatch(e -> !e.get("missing").isEmpty() && e.get("missing").size() <= 2)).isTrue();
        assertThat(player.get("/api/v1/missions/possible?filter=ALL&q=gibtesnicht").body().get("total").asInt()).isZero();
        assertThat(player.get("/api/v1/missions/possible?filter=ALL&offset=40").body().get("entries")).hasSize(40);
    }
}
