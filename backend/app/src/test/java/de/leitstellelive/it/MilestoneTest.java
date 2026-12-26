package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.milestones.MilestoneService;
import de.leitstellelive.milestones.MilestoneService.Type;
import de.leitstellelive.users.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Meilensteine der Gemeinschaft: erreichen, abholen und in der Verwaltung ändern. */
class MilestoneTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/milestones";

    @Autowired
    MilestoneService milestones;

    @BeforeEach
    @AfterEach
    void clear() {
        db.sql("DELETE FROM special_rewards WHERE id IN (SELECT reward_id FROM milestones)").update();
        db.sql("DELETE FROM milestones").update();
        db.sql("DELETE FROM milestone_plan").update();
    }

    private long rewards() {
        return db.sql("SELECT count(*) FROM special_rewards s JOIN milestones m ON m.reward_id = s.id").query(Long.class).single();
    }

    @Test
    void everyPlayerClaimsTheRewardOnce() {
        Client player = player();
        milestones.reach(Type.ONLINE, 9);
        assertThat(milestones.reached()).isEmpty();

        milestones.reach(Type.ONLINE, 10);
        milestones.reach(Type.ONLINE, 14);

        assertThat(milestones.reached()).singleElement().satisfies(m -> {
            assertThat(m.count()).isEqualTo(10);
            assertThat(m.skipped()).isFalse();
        });
        long reward = milestones.reached().get(0).rewardId();
        assertThat(player.get("/api/v1/world").body().at("/rewards/specials").toString()).contains("10 Spieler gleichzeitig");
        long before = credits(player);
        ok(player.post("/api/v1/rewards/specials/" + reward + "/claim", null));
        assertThat(player.post("/api/v1/rewards/specials/" + reward + "/claim", null).status()).isEqualTo(409);
        assertThat(credits(player)).isEqualTo(before + 10_000);
        assertThat(milestones.reached().get(0).claims()).isEqualTo(1);
    }

    @Test
    void onlyTheHighestCountsWhenSeveralAreReachedAtOnce() {
        milestones.reach(Type.PLAYERS, 110);

        assertThat(milestones.reached()).hasSize(4);
        assertThat(milestones.reached()).filteredOn(m -> !m.skipped()).singleElement().satisfies(m -> assertThat(m.count()).isEqualTo(100));
        assertThat(rewards()).isEqualTo(1);
        milestones.reach(Type.PLAYERS, 80);
        milestones.reach(Type.PLAYERS, 110);
        assertThat(milestones.reached()).hasSize(4);
    }

    @Test
    void theAdministrationChangesAndRestoresTheStages() {
        Client admin = admin(Role.ADMIN);
        JsonNode overview = admin.get(PATH).body();
        ObjectNode plan = overview.get("plan").deepCopy();
        assertThat(plan.at("/online/stages/0/count").asInt()).isEqualTo(10);

        ((ObjectNode) plan.at("/online/stages/0")).put("count", 3).put("credits", 777);
        ok(admin.send("PUT", PATH, plan, true));
        milestones.reach(Type.ONLINE, 3);
        assertThat(db.sql("SELECT credits FROM special_rewards WHERE id = :id").param("id", milestones.reached().get(0).rewardId())
                .query(Long.class).single()).isEqualTo(777);

        ((ObjectNode) plan.at("/online/stages/0")).put("count", 15);
        assertThat(admin.send("PUT", PATH, plan, true).body().toString()).contains("dieselbe Anzahl");
        assertThat(admin.send("DELETE", PATH, null, true).body().at("/plan/online/stages/0/count").asInt()).isEqualTo(10);
        assertThat(player().get(PATH).status()).isEqualTo(404);
    }
}
