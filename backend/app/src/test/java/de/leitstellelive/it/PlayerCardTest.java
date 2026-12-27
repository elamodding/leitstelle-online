package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.medals.MedalPlan.Medal;
import de.leitstellelive.medals.MedalService;
import java.util.ArrayList;
import de.leitstellelive.users.Role;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Profile, Auszeichnungen und Freundesliste. */
class PlayerCardTest extends AdminFixtures {

    @Autowired
    private MedalService medals;

    private long balance(Client player) {
        return value("SELECT credits FROM users WHERE id = :id", player.id, Long.class);
    }

    @Test
    void medalsAreGivenOnceAndShownToOthers() {
        Client player = settled();
        assertThat(medals.check(player.id)).extracting(Medal::metric).doesNotContain(de.leitstellelive.medals.MedalPlan.Metric.MEMBER_DAYS);
        db.sql("UPDATE users SET created_at = now() - interval '40 days' WHERE id = :id").param("id", player.id).update();
        long before = balance(player);
        List<Medal> given = medals.check(player.id);
        assertThat(given).isNotEmpty();
        assertThat(balance(player) - before).isEqualTo(given.stream().mapToLong(Medal::credits).sum());
        assertThat(medals.check(player.id)).isEmpty();
        assertThat(medals.take(player.id, given.get(0).key())).isTrue();
        assertThat(medals.of(player.id)).extracting(e -> e.medal().key()).doesNotContain(given.get(0).key());
        assertThat(medals.check(player.id)).as("Genommenes kommt nicht von selbst wieder").isEmpty();
        long kept = balance(player);
        assertThat(medals.give(player.id, List.of(given.get(0)))).hasSize(1);
        assertThat(balance(player)).as("ohne zweite Prämie").isEqualTo(kept);

        Client other = settled();
        JsonNode card = other.get("/api/v1/players/" + player.id).body();
        assertThat(card.path("name").asText()).isEqualTo(player.name);
        assertThat(card.path("medals").findValuesAsText("name")).contains(given.get(0).name());
        assertThat(card.has("email")).isFalse();
        assertThat(card.path("buildings").asInt()).isPositive();
        assertThat(other.get("/api/v1/players/999999").status()).isEqualTo(404);
        assertThat(player.get("/api/v1/medals").body()).hasSize(medals.plan().medals().size());

        db.sql("UPDATE users SET settings_json = settings_json || '{\"showOnline\": false}' WHERE id = :id").param("id", player.id).update();
        assertThat(other.get("/api/v1/players/" + player.id).body().hasNonNull("online")).isFalse();
    }

    @Test
    void theTeamChangesAndGivesMedals() {
        Client owner = admin(Role.OWNER);
        Client player = settled();
        String path = "/api/v1/admin/medals";
        JsonNode list = owner.get(path).body().path("medals");
        List<Object> plan = new ArrayList<>();
        list.forEach(plan::add);
        plan.add(Map.of("key", "sommerfest", "name", "Sommerfest", "text", "Dabei gewesen", "metric", "MANUAL", "target", 1, "shape", "ROUND", "metal", "GOLD",
                "ribbon", "#E3121B", "credits", 5000));
        ok(owner.send("PUT", path, Map.of("medals", plan), true));
        plan.add(plan.get(0));
        assertThat(owner.send("PUT", path, Map.of("medals", plan), true).status()).isEqualTo(400);

        long before = balance(player);
        ok(owner.post(path + "/players/" + player.id + "/sommerfest", null));
        assertThat(owner.post(path + "/players/" + player.id + "/sommerfest", null).status()).isEqualTo(409);
        assertThat(balance(player) - before).isEqualTo(5000);
        assertThat(owner.get(path).body().at("/holders/sommerfest").asInt()).isEqualTo(1);
        ok(owner.send("DELETE", path + "/players/" + player.id + "/sommerfest", null, true));
        assertThat(player.get("/api/v1/players/" + player.id).body().path("medals").findValuesAsText("name")).doesNotContain("Sommerfest");
        ok(owner.send("DELETE", path, null, true));
        assertThat(owner.get(path).body().path("medals")).hasSize(list.size());
        assertThat(player.get(path).status()).isEqualTo(404);
    }

    @Test
    void friendsAskAcceptAndPart() {
        Client anna = settled();
        Client ben = settled();
        assertThat(anna.post("/api/v1/friends", Map.of("name", anna.name)).status()).isEqualTo(400);
        assertThat(anna.post("/api/v1/friends", Map.of("name", "gibtesnicht")).status()).isEqualTo(404);
        Response asked = anna.post("/api/v1/friends", Map.of("name", ben.name.toUpperCase(java.util.Locale.ROOT)));
        ok(asked);
        assertThat(asked.body().at("/0/state").asText()).isEqualTo("OUTGOING");
        assertThat(asked.body().get(0).hasNonNull("online")).isFalse();
        assertThat(anna.post("/api/v1/friends/" + ben.id, null).status()).isEqualTo(409);
        assertThat(ben.get("/api/v1/friends").body().at("/0/state").asText()).isEqualTo("INCOMING");
        // Eine Gegenanfrage nimmt an.
        Response accepted = ben.post("/api/v1/friends/" + anna.id, null);
        ok(accepted);
        assertThat(accepted.body().at("/0/state").asText()).isEqualTo("FRIEND");
        assertThat(accepted.body().get(0).hasNonNull("online")).isTrue();
        ok(anna.send("DELETE", "/api/v1/friends/" + ben.id, null, true));
        assertThat(ben.get("/api/v1/friends").body()).isEmpty();

        ok(ben.send("PUT", "/api/v1/players/" + anna.id + "/ignored", Map.of("ignored", true), true));
        assertThat(anna.post("/api/v1/friends/" + ben.id, null).status()).isEqualTo(409);
        assertThat(ben.get("/api/v1/friends").body()).isEmpty();
    }
}
