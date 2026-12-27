package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.core.GameEvents.CampaignFinished;
import de.leitstellelive.quests.QuestCounter;
import de.leitstellelive.users.Role;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;

/** Missionen: Auswahl, Fortschritt, Abholen und Verwaltung. */
class QuestTest extends AdminFixtures {

    private static final String PATH = "/api/v1/quests";
    private static final String PLAN = ADMIN + "/quests";

    @Autowired
    QuestCounter counter;
    @Autowired
    ApplicationEventPublisher events;

    @BeforeEach
    void onlyRegular() {
        holidaysOff();
    }

    @AfterEach
    void restore() {
        db.sql("DELETE FROM holiday_plans").update();
        db.sql("DELETE FROM quest_plan").update();
        settings.set("feature.quests", true);
    }

    private static JsonNode round(JsonNode overview, String period) {
        for (JsonNode round : overview.get("rounds")) {
            if (round.get("period").asText().equals(period)) {
                return round;
            }
        }
        throw new AssertionError(period + " fehlt: " + overview);
    }

    private JsonNode quests(Client client) {
        return client.get(PATH).body();
    }

    /** Ersetzt die gezogenen Missionen eines Zeitraums durch bekannte mit je 1000 Credits. */
    private void fix(Client client, String period, String metric, String org, int target) {
        quests(client);
        db.sql("DELETE FROM player_quests WHERE user_id = :id AND period = :period").param("id", client.id).param("period", period).update();
        add(client, period, metric, org, target);
    }

    private void add(Client client, String period, String metric, String org, int target) {
        db.sql("INSERT INTO player_quests (user_id, period, metric, org, target, quest_json) VALUES (:id, :period, :metric, :org, :target, "
                        + "jsonb_build_object('metric', :metric::text, 'org', :org::text, 'target', :target::int, 'credits', 1000, 'boosters', '[]'::jsonb))")
                .param("id", client.id).param("period", period).param("metric", metric).param("org", org, java.sql.Types.VARCHAR).param("target", target)
                .update();
    }

    private void finish(Client client, String period) {
        db.sql("UPDATE player_quests SET progress = target WHERE user_id = :id AND period = :period").param("id", client.id).param("period", period)
                .update();
    }

    /** Das Fahrzeug ist schon frei, bevor der Server den Einsatz zum Zählen weitergibt. */
    private void counted(Client client, String period) {
        eventually().pollInterval(java.time.Duration.ofMillis(200)).until(() -> progress(client, period) > 0);
    }

    private int progress(Client client, String period) {
        counter.flush();
        return round(quests(client), period).at("/quests/0/progress").asInt();
    }

    private long lf(Client client) {
        return vehicle(client, home(client));
    }

    private Response claim(Client client, Object id) {
        return client.post(PATH + (id == null ? "" : "/" + id) + "/claim", null);
    }

    @Test
    void everyoneGetsAnOwnSelectionThatFits() {
        Client player = settled();
        // Die eben gebaute Wache zählt schon mit, sonst käme sie erst zwischen den beiden Abfragen dazu.
        counter.flush();
        JsonNode overview = quests(player);

        assertThat(round(overview, "DAY").get("quests")).hasSize(3);
        assertThat(round(overview, "WEEK").get("quests")).hasSize(7);
        assertThat(round(overview, "MONTH").get("quests")).hasSize(10);
        List<String> metrics = new ArrayList<>();
        overview.get("rounds").forEach(r -> r.get("quests").forEach(q -> metrics.add(q.at("/quest/metric").asText())));
        assertThat(metrics).as("ohne Verbund").doesNotContain("HELPED", "SHARED", "MAJORS");
        assertThat(quests(player)).isEqualTo(overview);

        settings.set("feature.quests", false);
        assertThat(quests(player).get("enabled").asBoolean()).isFalse();
        assertThat(claim(player, null).status()).isEqualTo(409);
    }

    @Test
    void missionsCountForEveryoneInvolved() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        Client helper = a.get(1);
        fix(owner, "DAY", "MISSIONS", "fire", 2);
        fix(owner, "WEEK", "SHARED", null, 1);
        fix(owner, "MONTH", "DAYS", null, 5);
        fix(helper, "DAY", "HELPED", null, 1);
        fix(helper, "WEEK", "ARRIVALS", null, 5);
        fix(helper, "MONTH", "MISSIONS", "police", 5);
        long mission = mission(owner, "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":2}]", 1, 1000, List.of(), List.of());
        ok(share(owner, mission));
        long own = lf(owner);
        long helping = lf(helper);
        travelMillis = 100;
        owner.alarm(mission, own);
        helper.alarm(mission, helping);
        eventually().until(vehicleStatus(own), s -> s == 1 || s == 2);
        eventually().until(vehicleStatus(helping), s -> s == 1 || s == 2);
        counted(owner, "DAY");
        counted(helper, "DAY");

        assertThat(progress(owner, "DAY")).isEqualTo(1);
        assertThat(progress(owner, "WEEK")).isEqualTo(1);
        assertThat(progress(owner, "MONTH")).isEqualTo(1);
        assertThat(progress(helper, "DAY")).isEqualTo(1);
        assertThat(progress(helper, "WEEK")).isEqualTo(1);
        assertThat(progress(helper, "MONTH")).isZero();
    }

    @Test
    void refundedPurchasesNoLongerCount() {
        calm();
        Client player = rich();
        fix(player, "DAY", "VEHICLES", null, 1);
        fix(player, "WEEK", "BUILT", null, 3);
        settings.set("construction.timeFactor", 0);
        // Erst jetzt bauen: Wird die Wache vorher fertig, zählt sie für die alten Missionen.
        long home = station(player);
        vehicle(player, home);
        assertThat(progress(player, "DAY")).isEqualTo(1);
        // Fertig wird der Bau in einem anderen Thread, die Meldung kann einen Moment später kommen.
        counted(player, "WEEK");
        assertThat(progress(player, "WEEK")).as("ohne Bauzeit ist es sofort fertig").isEqualTo(1);
        ok(player.send("DELETE", "/api/v1/buildings/" + home + "?fee=0", null, true));
        assertThat(progress(player, "DAY")).isZero();
        assertThat(progress(player, "WEEK")).isZero();
    }

    @Test
    void aCancelledOrderDoesNotCount() {
        Client player = settled();
        fix(player, "DAY", "VEHICLES", null, 3);
        settings.set("construction.timeFactor", 1);
        ok(player.post("/api/v1/buildings", java.util.Map.of("type", "feuerwache", "name", "Wache Kurz", "lat", 51.3, "lon", 9.5, "vehicle", "lf-20")));
        assertThat(progress(player, "DAY")).isEqualTo(1);
        long station = db.sql("SELECT max(id) FROM buildings WHERE user_id = :id").param("id", player.id).query(Long.class).single();
        assertThat(db.sql("SELECT count(*) FROM constructions WHERE building_id = :id").param("id", station).query(Integer.class).single()).as("noch im Bau").isEqualTo(1);
        ok(player.send("DELETE", "/api/v1/buildings/" + station + "?fee=0", null, true));
        assertThat(progress(player, "DAY")).isZero();
        settings.set("construction.timeFactor", 0);

        long home = home(player);
        vehicle(player, home);
        db.sql("UPDATE transactions SET created_at = created_at - interval '2 days' WHERE user_id = :id AND ref_type = 'vehicle'").param("id", player.id).update();
        assertThat(progress(player, "DAY")).isEqualTo(1);
        ok(player.send("DELETE", "/api/v1/buildings/" + home + "?fee=0", null, true));
        assertThat(progress(player, "DAY")).as("gekauft vor diesem Zeitraum").isEqualTo(1);
    }

    @Test
    void recalledVehiclesDoNotCount() {
        Client player = settled();
        fix(player, "DAY", "ARRIVALS", "fire", 5);
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":1}]", 1, 1000, List.of(), List.of());
        long home = home(player);
        long first = vehicle(player, home);
        long second = vehicle(player, home);
        travelMillis = 60_000;
        player.alarm(mission, second);
        ok(player.post("/api/v1/missions/" + mission + "/recall", java.util.Map.of("vehicleIds", List.of(second))));
        travelMillis = 100;
        player.alarm(mission, first);
        eventually().until(vehicleStatus(first), s -> s == 1 || s == 2);
        counted(player, "DAY");
        assertThat(progress(player, "DAY")).isEqualTo(1);
    }

    @Test
    void rewardsArePaidOnceAndTheBonusComesWithTheLast() {
        Client player = player();
        fix(player, "DAY", "RECRUITED", null, 2);
        // Wer erst spät in der Woche anfängt, bekäme weniger.
        db.sql("UPDATE quest_rounds SET bonus_json = bonus_json || '{\"credits\": 30000, \"random\": true}' WHERE user_id = :id AND period = 'WEEK'")
                .param("id", player.id).update();
        add(player, "DAY", "BUILT", null, 1);
        fix(player, "WEEK", "DAILIES", null, 2);
        fix(player, "MONTH", "WEEKLIES", null, 3);
        events.publishEvent(new CampaignFinished(player.id, 0, "Wache", 5, 0));
        assertThat(progress(player, "DAY")).as("nie mehr als das Ziel").isEqualTo(2);
        long before = credits(player);
        JsonNode day = round(quests(player), "DAY").get("quests");

        assertThat(claim(player, day.get(1).get("id").asLong()).status()).as("noch nicht geschafft").isEqualTo(409);
        ok(claim(player, day.get(0).get("id").asLong()));
        assertThat(claim(player, day.get(0).get("id").asLong()).status()).isEqualTo(409);
        assertThat(credits(player)).isEqualTo(before + 1000);
        assertThat(progress(player, "WEEK")).isEqualTo(1);

        finish(player, "DAY");
        Response all = claim(player, null);
        ok(all);
        // Der Bonus für den Tag, und die Woche ist dadurch gleich mit fertig.
        assertThat(all.body().get("credits").asLong()).isEqualTo(1000 + 5000 + 1000 + 30_000);
        assertThat(all.body().get("boosters")).hasSize(1);
        assertThat(credits(player)).isEqualTo(before + 38_000);
        assertThat(progress(player, "MONTH")).isEqualTo(1);
        assertThat(claim(player, null).status()).isEqualTo(409);
        assertThat(claim(player(), day.get(0).get("id").asLong()).status()).as("fremde Mission").isEqualTo(409);
    }

    @Test
    void finishedQuestsArePaidWhenThePeriodEnds() {
        Client player = player();
        fix(player, "DAY", "BUILT", null, 1);
        add(player, "DAY", "VEHICLES", null, 1);
        db.sql("UPDATE player_quests SET progress = 1 WHERE user_id = :id AND metric = 'BUILT' AND period = 'DAY'").param("id", player.id).update();
        fix(player, "WEEK", "DAILIES", null, 5);
        db.sql("UPDATE quest_rounds SET starts = starts - 1 WHERE user_id = :id AND period = 'DAY'").param("id", player.id).update();
        long before = credits(player);

        assertThat(round(quests(player), "DAY").get("quests")).hasSize(3).allMatch(q -> q.get("progress").asInt() == 0);
        assertThat(credits(player)).as("ohne Bonus").isEqualTo(before + 1000);
        assertThat(progress(player, "WEEK")).isEqualTo(1);
    }

    @Test
    void theAdministrationChangesThePlan() {
        Client admin = admin(Role.ADMIN);
        ObjectNode plan = admin.get(PLAN).body().get("plan").deepCopy();
        ((ObjectNode) plan.get("daily")).put("count", 1);
        ObjectNode only = ((ObjectNode) plan.at("/daily/quests/0")).put("title", "Tu was").put("credits", 42);
        ((ObjectNode) plan.get("daily")).putArray("quests").add(only);
        ok(admin.send("PUT", PLAN, plan, true));

        assertThat(round(quests(player()), "DAY").get("quests")).singleElement()
                .satisfies(q -> assertThat(q.at("/quest/title").asText()).isEqualTo("Tu was"));
        assertThat(admin.get(PLAN).body().at("/stats/0/players").asInt()).isPositive();

        only.put("credits", 0);
        assertThat(admin.send("PUT", PLAN, plan, true).status()).isEqualTo(400);
        only.put("credits", 1).put("org", "quatsch");
        assertThat(admin.send("PUT", PLAN, plan, true).status()).isEqualTo(400);
        only.remove("org");
        only.put("metric", "DAILIES");
        assertThat(admin.send("PUT", PLAN, plan, true).status()).isEqualTo(400);
        only.put("metric", "DAYS").put("target", 2);
        assertThat(admin.send("PUT", PLAN, plan, true).status()).isEqualTo(400);
        assertThat(admin.send("DELETE", PLAN, null, true).body().at("/plan/daily/count").asInt()).isEqualTo(3);
        assertThat(player().get(PLAN).status()).isEqualTo(404);
    }
}
