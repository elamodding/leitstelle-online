package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** AAO-Vorlagen für Verbund und Freunde. */
class AaoSharingTest extends AllianceFixtures {

    private static Map<String, Object> item(String key, int count) {
        return Map.of("kind", "role", "key", key, "count", count);
    }

    private static Map<String, Object> preset(String name, String share, Object... more) {
        Map<String, Object> body = new HashMap<>(Map.of("name", name, "color", "#ff0000", "items", List.of(item("LF", 2)), "share", share));
        for (int i = 0; i < more.length; i += 2) {
            body.put((String) more[i], more[i + 1]);
        }
        return body;
    }

    private long create(Client client, Map<String, Object> body) {
        Response response = client.post("/api/v1/aao", body);
        ok(response);
        return response.body().get(response.body().size() - 1).get("id").asLong();
    }

    private JsonNode shared(Client client) {
        return client.get("/api/v1/aao/shared").body();
    }

    private JsonNode own(Client client) {
        return client.get("/api/v1/state").body().get("aao");
    }

    private Response adopt(Client client, boolean follow, Long... ids) {
        return client.post("/api/v1/aao/shared/adopt", Map.of("ids", List.of(ids), "follow", follow));
    }

    @Test
    void onlyTheAllianceSeesWhatIsSharedWithIt() {
        List<Client> members = alliance(2);
        Client owner = members.get(0);
        Client stranger = settled();
        create(owner, preset("Geheim", "none"));
        long id = create(owner, preset("B2", "alliance", "words", List.of("brand")));

        JsonNode seen = shared(members.get(1));
        assertThat(seen).hasSize(1);
        assertThat(seen.at("/0/name").asText()).isEqualTo("B2");
        assertThat(seen.at("/0/owner").asText()).isEqualTo(owner.name);
        assertThat(seen.at("/0/followed").asBoolean()).isFalse();
        assertThat(shared(owner)).isEmpty();
        assertThat(shared(stranger)).isEmpty();
        assertThat(adopt(stranger, true, id).status()).isEqualTo(404);
        assertThat(adopt(stranger, false, id).status()).isEqualTo(404);
    }

    @Test
    void friendsSeeItOnlyWhenTheyAreMeantAndHaveAccepted() {
        Client owner = settled();
        Client friend = settled();
        ok(owner.post("/api/v1/friends", Map.of("name", friend.name)));
        create(owner, preset("Verbund", "alliance"));
        long id = create(owner, preset("Freunde", "friends"));
        assertThat(shared(friend)).isEmpty();
        ok(friend.post("/api/v1/friends/" + owner.id, null));
        assertThat(shared(friend)).hasSize(1);
        assertThat(shared(friend).at("/0/friend").asBoolean()).isTrue();
        ok(adopt(friend, true, id));

        // Nach dem Ende der Freundschaft bleibt der letzte Stand als eigene Vorlage.
        ok(delete(friend, "/api/v1/friends/" + owner.id));
        assertThat(shared(friend)).isEmpty();
        assertThat(own(friend).get(0).has("source")).isFalse();
        ok(put(owner, "/api/v1/aao/" + id, preset("Neu", "friends")));
        assertThat(own(friend).at("/0/name").asText()).isEqualTo("Freunde");
    }

    @Test
    void followersGetChangesButKeepTheirOwnSettings() {
        List<Client> members = alliance(2);
        Client owner = members.get(0);
        Client follower = members.get(1);
        create(follower, preset("Eigene", "none", "hotkey", 1));
        Map<String, Object> here = new HashMap<>(item("LF", 1));
        here.put("buildingId", home(owner));
        long id = create(owner, preset("B2", "alliance", "items", List.of(here, item("LF", 2)), "direct", true, "folder", "Brand"));

        Response adopted = adopt(follower, true, id);

        ok(adopted);
        JsonNode mine = adopted.body().get(1);
        assertThat(mine.at("/source/owner").asText()).isEqualTo(owner.name);
        assertThat(mine.get("hotkey").asInt()).isEqualTo(2);
        assertThat(mine.get("direct").asBoolean()).as("Sofort alarmieren stellt jeder selbst ein").isFalse();
        assertThat(mine.get("items")).as("Ohne Wachen, zusammengezählt").isEqualTo(mapper.valueToTree(List.of(item("LF", 3))));
        assertThat(shared(follower).at("/0/followed").asBoolean()).isTrue();
        assertThat(adopt(follower, true, id).body()).as("Zweimal folgen geht nicht").hasSize(2);

        // Nur Taste, Gruppe und Verhalten sind die eigenen.
        long copy = mine.get("id").asLong();
        ok(put(follower, "/api/v1/aao/" + copy, preset("Anders", "alliance", "hotkey", 5, "folder", "Meins", "direct", true, "follow", true)));
        ok(put(owner, "/api/v1/aao/" + id, preset("B3", "alliance", "items", List.of(item("DLK", 1)), "orgs", List.of("fire"))));
        mine = own(follower).get(1);
        assertThat(mine.get("name").asText()).isEqualTo("B3");
        assertThat(mine.get("items")).isEqualTo(mapper.valueToTree(List.of(item("DLK", 1))));
        assertThat(mine.at("/orgs/0").asText()).isEqualTo("fire");
        assertThat(mine.get("hotkey").asInt()).isEqualTo(5);
        assertThat(mine.get("folder").asText()).isEqualTo("Meins");
        assertThat(mine.get("direct").asBoolean()).isTrue();
        assertThat(mine.get("share").asText()).isEqualTo("none");

        // Zieht der Besitzer sie zurück, bleibt der letzte Stand.
        ok(put(owner, "/api/v1/aao/" + id, preset("B4", "none")));
        mine = own(follower).get(1);
        assertThat(mine.get("name").asText()).isEqualTo("B3");
        assertThat(mine.has("source")).isFalse();
    }

    @Test
    void copiesAndDetachedPresetsStandAlone() {
        List<Client> members = alliance(2);
        Client owner = members.get(0);
        Client other = members.get(1);
        long first = create(owner, preset("A", "alliance"));
        long second = create(owner, preset("B", "alliance"));
        ok(adopt(other, false, first));
        ok(adopt(other, true, first, second));
        JsonNode mine = own(other);
        assertThat(mine).hasSize(3);
        assertThat(mine.get(0).has("source")).isFalse();
        // Ohne „follow“ gehört die Vorlage dem Spieler.
        ok(put(other, "/api/v1/aao/" + mine.get(1).get("id").asLong(), preset("Gelöst", "alliance")));
        ok(put(owner, "/api/v1/aao/" + first, preset("A neu", "alliance")));
        ok(delete(owner, "/api/v1/aao/" + second));
        mine = own(other);
        assertThat(mine).extracting(p -> p.get("name").asText()).containsExactly("A", "Gelöst", "B");
        assertThat(mine).noneMatch(p -> p.has("source"));
        assertThat(shared(owner)).extracting(p -> p.get("name").asText()).containsExactly("Gelöst");
    }

    @Test
    void leavingTheAllianceOrDemolishingAStationKeepsEverythingUsable() {
        List<Client> members = alliance(3);
        Client owner = members.get(0);
        Map<String, Object> here = new HashMap<>(item("LF", 1));
        here.put("buildingId", 999_999_999L);
        long id = create(owner, preset("B2", "none"));
        // So sieht die Vorlage nach dem Abriss der Wache aus.
        db.sql("UPDATE aao_presets SET requirements_json = :items::jsonb WHERE id = :id").param("items", mapper.valueToTree(List.of(here)).toString()).param("id", id).update();
        ok(put(owner, "/api/v1/aao/" + id + "/share", Map.of("share", "alliance")));
        ok(adopt(members.get(1), true, id));
        ok(adopt(members.get(2), true, id));
        assertThat(put(members.get(1), "/api/v1/aao/" + own(members.get(1)).at("/0/id").asLong() + "/share", Map.of("share", "alliance")).status()).isEqualTo(409);
        assertThat(put(members.get(1), "/api/v1/aao/" + id + "/share", Map.of("share", "none")).status()).isEqualTo(404);

        ok(delete(members.get(1), "/api/v1/alliance/members/" + members.get(1).id));
        assertThat(own(members.get(1)).at("/0/name").asText()).isEqualTo("B2");
        assertThat(own(members.get(1)).get(0).has("source")).isFalse();
        assertThat(own(members.get(2)).get(0).has("source")).isTrue();

        ok(put(owner, "/api/v1/aao/" + id + "/share", Map.of("share", "none")));
        assertThat(own(members.get(2)).get(0).has("source")).isFalse();
    }

    @Test
    void theWordFilterAlsoReadsGroupsOfSharedPresets() {
        Client owner = alliance(1).get(0);
        long id = create(owner, preset("A", "alliance"));
        settings.set("moderation.words", List.of("Blödwort"));
        assertThat(put(owner, "/api/v1/aao/" + id, preset("A", "none", "follow", true, "folder", "Blödwort")).status()).isEqualTo(400);
    }

    @Test
    void limitAndInputAreChecked() {
        List<Client> members = alliance(2);
        Client other = members.get(1);
        long first = create(members.get(0), preset("A", "alliance"));
        long second = create(members.get(0), preset("B", "alliance"));
        assertThat(members.get(0).post("/api/v1/aao", preset("X", "public")).status()).isEqualTo(400);
        assertThat(other.post("/api/v1/aao/shared/adopt", Map.of("ids", List.of(), "follow", true)).status()).isEqualTo(400);
        db.sql("INSERT INTO aao_presets (user_id, name, color, requirements_json, sort) SELECT :u, 'V' || i, '#ff0000', '[]', i FROM generate_series(1, 49) i")
                .param("u", other.id).update();
        assertThat(adopt(other, true, first, second).status()).isEqualTo(409);
        assertThat(own(other)).hasSize(49);
        ok(adopt(other, true, first));
    }
}
