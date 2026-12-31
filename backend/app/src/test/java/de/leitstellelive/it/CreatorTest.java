package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CreatorTest extends AdminFixtures {

    private static final String TEAM = ADMIN + "/creators";
    private static final Map<String, Object> BOOSTER = Map.of("kind", "CREDITS", "scope", "PLAYER", "factor", 2, "minutes", 60);

    private Client admin;
    private Client creator;
    private long start;

    @BeforeEach
    @AfterEach
    void clean() {
        db.sql("DELETE FROM creator_codes").update();
        db.sql("DELETE FROM creator_plan").update();
        settings.set("feature.creatorCodes", true);
        settings.set("creator.asks", 3);
        // Alle Tests teilen sich eine Adresse, sonst griffe die Begrenzung der Registrierungen.
        redis.delete(redis.keys("*register*"));
    }

    @BeforeEach
    void people() {
        admin = admin(Role.ADMIN);
        creator = player();
        start = settings.getLong("economy.startCredits");
    }

    private static Map<String, Object> reward(long credits, long points, Object... boosters) {
        return Map.of("credits", credits, "points", points, "boosters", List.of(boosters));
    }

    private static Map<String, Object> stage(int count, Map<String, Object> reward) {
        return Map.of("count", count, "reward", reward);
    }

    private static Map<String, Object> code(String code, long userId, boolean active, Object... stages) {
        return Map.of("code", code, "userId", userId, "active", active, "note", "Kanal", "plan",
                Map.of("welcome", reward(700, 40, BOOSTER), "stages", List.of(stages)));
    }

    private JsonNode create(String code, Object... stages) {
        Response saved = put(admin, TEAM + "/0", code(code, creator.id, true, stages));
        ok(saved);
        return saved.body();
    }

    private Response register(Client client, String code) {
        String name = "c" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return client.post("/api/v1/auth/register", Map.of("name", name, "email", name + "@example.org", "password", PASSWORD, "creator", code));
    }

    private long count(String sql, long id) {
        return db.sql(sql).param("id", id).query(Long.class).single();
    }

    private long credits(long id) {
        return count("SELECT credits FROM users WHERE id = :id", id);
    }

    private long points(long id) {
        return count("SELECT rank_points FROM users WHERE id = :id", id);
    }

    @Test
    void bothSidesGetTheirRewards() {
        create("Blaulicht", stage(3, reward(3000, 0)), stage(1, reward(1000, 20, BOOSTER)));
        assertThat(creator.get("/api/v1/world").body().get("creator").asBoolean()).isTrue();
        assertThat(new Client().get("/api/v1/config").body().get("creatorCodes").asBoolean()).isTrue();
        JsonNode offer = new Client().get("/api/v1/auth/creator?code=%20blaulicht").body();
        assertThat(offer.get("code").asText()).isEqualTo("Blaulicht");
        assertThat(offer.at("/reward/credits").asLong()).isEqualTo(700);

        Response first = register(new Client(), "BLAULICHT ");
        ok(first);
        long fan = first.body().get("id").asLong();
        assertThat(credits(fan)).isEqualTo(start + 700);
        assertThat(points(fan)).isEqualTo(40);
        assertThat(count("SELECT count(*) FROM boosters WHERE user_id = :id", fan)).isEqualTo(1);
        assertThat(credits(creator.id)).isEqualTo(start + 1000);
        assertThat(points(creator.id)).isEqualTo(20);
        assertThat(count("SELECT count(*) FROM inbox_messages WHERE user_id = :id", creator.id)).isEqualTo(1);

        ok(register(new Client(), "blaulicht"));
        assertThat(credits(creator.id)).as("noch keine neue Stufe").isEqualTo(start + 1000);
        ok(register(new Client(), "blaulicht"));
        assertThat(credits(creator.id)).isEqualTo(start + 4000);

        JsonNode own = creator.get("/api/v1/creator").body().get(0);
        assertThat(own.get("registrations").asInt()).isEqualTo(3);
        assertThat(own.at("/steps/0/count").asInt()).as("geordnet").isEqualTo(1);
        assertThat(own.at("/steps/1/reachedAt").isTextual()).isTrue();
        assertThat(own.toString()).as("keine Namen").doesNotContain(first.body().get("name").asText());
    }

    @Test
    void aWrongCodeRegistersNobody() {
        create("Echt", stage(1, reward(1, 0)));
        long before = count("SELECT count(*) + 0 * :id FROM users", 0);
        assertThat(register(new Client(), "Falsch").status()).isEqualTo(400);
        assertThat(count("SELECT count(*) + 0 * :id FROM users", 0)).isEqualTo(before);
        settings.set("feature.creatorCodes", false);
        assertThat(register(new Client(), "Echt").status()).isEqualTo(400);
        ok(register(new Client(), " "));
    }

    @Test
    void newPlayersCannotEnterACodeLater() {
        create("Spaet", stage(1, reward(100, 0)));
        Client late = player();
        assertThat(late.post("/api/v1/creator/ask", Map.of()).body().get("ask").asBoolean()).isFalse();
        assertThat(late.post("/api/v1/creator/redeem", Map.of("code", "Spaet")).status()).isEqualTo(409);
    }

    @Test
    void oldPlayersAreAskedThreeTimes() {
        Client old = player();
        db.sql("UPDATE users SET creator_asks = 0 WHERE id IN (:ids)").param("ids", List.of(old.id, creator.id)).update();
        assertThat(ask(old)).as("noch kein Code im Umlauf").isFalse();
        create("Alt", stage(1, reward(100, 0)));
        assertThat(ask(creator)).as("nicht für den eigenen").isFalse();
        assertThat(old.post("/api/v1/creator/redeem", Map.of("code", "Alt")).status()).as("erst fragen").isEqualTo(409);
        assertThat(IntStream.range(0, 5).mapToObj(i -> ask(old)).toList()).containsExactly(true, true, true, false, false);

        ok(old.post("/api/v1/creator/redeem", Map.of("code", "alt")));
        assertThat(credits(old.id)).isEqualTo(start + 700);
        assertThat(old.post("/api/v1/creator/redeem", Map.of("code", "alt")).status()).isEqualTo(409);
        assertThat(credits(creator.id)).isEqualTo(start + 100);

        Client other = player();
        db.sql("UPDATE users SET creator_asks = 0 WHERE id = :id").param("id", other.id).update();
        assertThat(ask(other)).isTrue();
        ok(delete(other, "/api/v1/creator/ask"));
        assertThat(ask(other)).isFalse();
        assertThat(other.post("/api/v1/creator/redeem", Map.of("code", "alt")).status()).isEqualTo(409);
    }

    private boolean ask(Client client) {
        return client.post("/api/v1/creator/ask", Map.of()).body().get("ask").asBoolean();
    }

    @Test
    void ownCodesDoNotCount() {
        create("Selbst", stage(1, reward(100, 0)));
        db.sql("UPDATE users SET creator_asks = 1, creator_asked_at = now() WHERE id = :id").param("id", creator.id).update();
        assertThat(creator.post("/api/v1/creator/redeem", Map.of("code", "Selbst")).status()).isEqualTo(409);
        assertThat(credits(creator.id)).isEqualTo(start);
    }

    @Test
    void simultaneousRegistrationsPayAStageOnce() throws Exception {
        create("Schnell", stage(1, reward(1000, 0)), stage(4, reward(5000, 0)));
        CountDownLatch go = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(4);
        try {
            var all = IntStream.range(0, 4).mapToObj(i -> pool.submit(() -> {
                Client client = new Client();
                go.await();
                return register(client, "Schnell").status();
            })).toList();
            go.countDown();
            for (var one : all) {
                assertThat(one.get()).isEqualTo(200);
            }
        } finally {
            pool.shutdown();
        }
        assertThat(credits(creator.id)).isEqualTo(start + 6000);
    }

    @Test
    void theTeamManagesCodes() {
        long id = create("Team", stage(1, reward(100, 0))).get("id").asLong();
        assertThat(put(admin, TEAM + "/0", code("TEAM", creator.id, true, stage(1, reward(1, 0)))).status()).as("doppelt").isEqualTo(409);
        assertThat(put(admin, TEAM + "/0", code("Zwei", creator.id, true, stage(1, reward(0, 0)))).status()).as("leere Stufe").isEqualTo(400);
        assertThat(put(admin, TEAM + "/0", code("Zwei", creator.id, true, stage(2, reward(1, 0)), stage(2, reward(1, 0)))).status()).isEqualTo(400);
        assertThat(put(admin, TEAM + "/0", code("Ä b", creator.id, true, stage(1, reward(1, 0)))).status()).isEqualTo(400);

        long fan = register(new Client(), "Team").body().get("id").asLong();
        ok(register(new Client(), "Team"));
        ok(put(admin, TEAM + "/" + id, code("Team2", creator.id, false, stage(1, reward(999, 0)), stage(2, reward(50, 0)))));
        assertThat(credits(creator.id)).as("alte Stufe bleibt, neue gibt es sofort").isEqualTo(start + 150);
        assertThat(register(new Client(), "Team2").status()).as("abgeschaltet").isEqualTo(400);

        assertThat(admin.get(TEAM + "/" + id + "/players").body()).hasSize(2);
        ok(delete(admin, TEAM + "/" + id + "/players/" + fan));
        assertThat(admin.get(TEAM).body().at("/codes/0/registrations").asInt()).isEqualTo(1);

        assertThat(admin.get(TEAM).body().at("/plan/stages")).extracting(s -> s.get("count").asInt())
                .containsExactly(1, 3, 5, 10, 15, 20, 25, 50, 75, 100, 200, 500, 1000);
        ok(put(admin, TEAM + "/plan", Map.of("welcome", reward(5, 0), "stages", List.of(stage(1, reward(6, 0))))));
        assertThat(admin.get(TEAM).body().at("/plan/welcome/credits").asLong()).isEqualTo(5);

        ok(delete(admin, TEAM + "/" + id));
        assertThat(count("SELECT count(*) FROM creator_uses WHERE user_id = :id", fan)).as("bleibt vermerkt").isEqualTo(1);
        assertThat(admin(Role.MODERATOR).get(TEAM).status()).isEqualTo(403);
        assertThat(creator.get(TEAM).status()).isEqualTo(404);
        assertThat(count("SELECT count(*) + 0 * :id FROM admin_audit_log WHERE target_type = 'creator' AND target_id = '" + id + "'", 0)).isGreaterThanOrEqualTo(4);
    }

    @Test
    void ownersAndRights() {
        Client helper = admin(Role.MODERATOR);
        db.sql("INSERT INTO role_permissions (role, permission) VALUES ('MODERATOR', 'CREATORS'), ('MODERATOR', 'CREATORS_EDIT') ON CONFLICT DO NOTHING").update();
        try {
            ok(helper.get(ADMIN + "/targets?q=" + creator.name));
            assertThat(put(helper, TEAM + "/0", code("Eigen", helper.id, true, stage(1, reward(1, 0)))).status()).isEqualTo(403);
            Response saved = put(helper, TEAM + "/0", code("Fest", creator.id, true, stage(1, reward(1, 0))));
            ok(saved);
            String path = TEAM + "/" + saved.body().get("id").asLong();
            ok(put(helper, path + "/active", Map.of("active", false)));
            assertThat(new Client().get("/api/v1/config").body().get("creatorCodes").asBoolean()).isFalse();
            ok(put(helper, path + "/active", Map.of("active", true)));
            ok(register(new Client(), "Fest"));
            assertThat(put(helper, path, code("Fest", player().id, true, stage(1, reward(1, 0)))).status()).as("bleibt beim Spieler").isEqualTo(409);
            assertThat(helper.get(path + "/players").body().at("/0/shared").asBoolean()).isTrue();
        } finally {
            db.sql("DELETE FROM role_permissions WHERE role = 'MODERATOR' AND permission LIKE 'CREATORS%'").update();
        }
    }

    @Test
    void theOfferEndsADayAfterTheQuestion() {
        create("Frist", stage(1, reward(1, 0)));
        Client old = player();
        db.sql("UPDATE users SET creator_asks = 3, creator_asked_at = now() - interval '2 days' WHERE id = :id").param("id", old.id).update();
        assertThat(old.post("/api/v1/creator/redeem", Map.of("code", "Frist")).status()).isEqualTo(409);
    }

    @Test
    void rankPointsSurviveThePractice() {
        create("Uebung", stage(1, reward(100, 55)));
        db.sql("UPDATE users SET practice_json = '{\"credits\": 10, \"rankPoints\": 5, \"rankRewarded\": 5, \"transaction\": 0}' WHERE id = :id")
                .param("id", creator.id).update();
        ok(register(new Client(), "Uebung"));
        assertThat(count("SELECT (practice_json ->> 'rankPoints')::bigint FROM users WHERE id = :id", creator.id)).isEqualTo(60);
    }
}
