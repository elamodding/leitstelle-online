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
    void missionsCountForTopicsNightsAndHolidays() {
        Client player = settled();
        for (String keyword : List.of("Hochwasser in einer Ortschaft", "S-Bahn mit Rauch im Abteil", "Strohballen brennen")) {
            for (String at : List.of("2026-12-25 23:30", "2026-12-26 04:00", "2026-12-29 12:00", "2026-12-30 12:00")) {
                db.sql("INSERT INTO missions (user_id, org, keyword, description, requirements_json, credits, duration_seconds, geom, address, state, work_remaining_ms, created_at, finished_at) VALUES (:user, 'fire', "
                                + ":keyword, 'Test', '[]', 100, 60, ST_SetSRID(ST_MakePoint(13, 51), 4326)::geography, 'Weg 1', 'DONE', 0, now(), (:at || ' Europe/Berlin')::timestamptz)")
                        .param("user", player.id).param("keyword", keyword).param("at", at).update();
            }
        }
        for (String kind : List.of("PATIENT", "PATIENT", "PRISONER")) {
            db.sql("INSERT INTO mission_persons (mission_id, user_id, kind, name, role, state, treatment_ms, remaining_ms, needs_transport) SELECT id, user_id, :kind, 'Test', 'RTW', 'DONE', 0, 0, false FROM missions "
                    + "WHERE user_id = :user").param("kind", kind).param("user", player.id).update();
        }
        java.util.Map<String, Long> values = new java.util.HashMap<>();
        medals.progress(player.id).forEach(p -> values.put(p.medal().key(), p.value()));
        assertThat(values).containsEntry("missions-1", 12L).containsEntry("fire-1", 12L).containsEntry("ems-1", 0L).containsEntry("flood-1", 4L).containsEntry("rail-1", 4L)
                .containsEntry("farm-1", 4L).containsEntry("house-2", 8L).containsEntry("nights-1", 6L).containsEntry("weekends-1", 3L).containsEntry("holidays-1", 6L)
                .containsEntry("variety-1", 3L).containsEntry("service-fire-1", 4L).containsEntry("service-ems-1", 0L).containsEntry("service-1", 4L).containsEntry("friends-1", 0L)
                .containsEntry("patients-1", 24L).containsEntry("prisoners-1", 12L);
    }

    @Test
    void aChangedPlanGetsTheNewMedalsOnce() {
        Client owner = admin(Role.OWNER);
        String path = "/api/v1/admin/medals";
        JsonNode list = owner.get(path).body().path("medals");
        List<Object> plan = new ArrayList<>();
        list.forEach(m -> {
            if (m.path("key").asText().startsWith("missions-")) {
                plan.add(m);
            }
        });
        int kept = plan.size();
        ok(owner.send("PUT", path, Map.of("medals", plan), true));
        assertThat(owner.get(path).body().path("medals")).hasSize(kept);
        // So sieht eine Liste aus, die das Team vor den neuen Auszeichnungen geändert hat.
        db.sql("UPDATE medal_plan SET edition = 1").update();
        assertThat(owner.get(path).body().path("medals").findValuesAsText("key")).contains("missions-1", "missions-grand-1", "flood-1", "founder").doesNotContain("fire-1").doesNotHaveDuplicates();
        ok(owner.send("PUT", path, Map.of("medals", plan), true));
        assertThat(owner.get(path).body().path("medals")).hasSize(kept);
        ok(owner.send("DELETE", path, null, true));
        assertThat(owner.get(path).body().path("medals")).hasSize(list.size());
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
