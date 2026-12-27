package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Projekte, Booster, Zuschüsse, Startpaket und Wochenziele aus der Verbundskasse. */
class AllianceFundsTest extends AdminFixtures {

    private static final String FUNDS = "/api/v1/alliance/funds";

    @BeforeEach
    void newcomersMayAsk() {
        settings.set("alliance.grantMinDays", 0);
    }

    @AfterEach
    void restore() {
        settings.set("alliance.grantMinDays", 3);
        settings.set("alliance.grantPerWeek", 1_000_000);
        settings.set("alliance.projectPrice", 200_000);
        settings.set("feature.allianceFunds", true);
        settings.set("alliance.goalMinimum", 10);
    }

    private JsonNode funds(Client client) {
        Response response = client.get(FUNDS);
        ok(response);
        return response.body();
    }

    /** Füllt die Kasse und lässt den Kontoauszug dabei stimmen. */
    private void fill(long alliance, long amount) {
        db.sql("UPDATE alliances SET treasury = treasury + :amount WHERE id = :id").param("amount", amount).param("id", alliance).update();
        db.sql("INSERT INTO alliance_transactions (alliance_id, amount, reason) VALUES (:id, :amount, 'Test')").param("id", alliance)
                .param("amount", amount).update();
    }

    private void balanced(long alliance, long treasury) {
        assertThat(treasury(alliance)).isEqualTo(treasury);
        assertThat(bookedSum(alliance)).isEqualTo(treasury);
    }

    private Response pay(Client client, String kind, int stage, long amount) {
        return client.post(FUNDS + "/projects/" + kind, Map.of("stage", stage, "amount", amount));
    }

    private Response ask(Client client, String type, long amount) {
        return client.post(FUNDS + "/grants", Map.of("vehicleType", type, "amount", amount, "reason", "Für die Wache"));
    }

    private long grant(Client asking, Client leader, String type, long amount) {
        ok(ask(asking, type, amount));
        long id = value("SELECT id FROM alliance_grants WHERE user_id = :id AND state = 'OPEN'", asking.id, Long.class);
        ok(put(leader, FUNDS + "/grants/" + id, Map.of("approve", true)));
        return id;
    }

    private String grantState(long id) {
        return value("SELECT state FROM alliance_grants WHERE id = :id", id, String.class);
    }

    private void due(String job, long id) {
        db.sql("UPDATE jobs SET run_at = now() WHERE type = :type AND ref_id = :id").param("type", job).param("id", id).update();
    }

    @Test
    void projectsMakeAllMembersFasterForGood() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        Client member = members.get(1);
        long alliance = allianceOf(leader);
        fill(alliance, 1_000_000);

        assertThat(pay(member, "WORK", 1, 1000).status()).as("ohne Recht").isEqualTo(403);
        ok(pay(leader, "WORK", 1, 150_000));
        balanced(alliance, 850_000);
        assertThat(member.get("/api/v1/world").body().at("/rewards/projects")).isEmpty();

        // Zu viel wird nicht abgebucht, die Stufe kostet genau ihren Preis.
        Response done = pay(leader, "WORK", 1, 900_000);
        ok(done);
        balanced(alliance, 800_000);
        JsonNode work = done.body().get("projects").get(3);
        assertThat(work.get("stage").asInt()).isEqualTo(1);
        assertThat(work.get("price").asLong()).isEqualTo(600_000);
        assertThat(member.get("/api/v1/world").body().at("/rewards/projects/WORK").asDouble()).isEqualTo(1.02);
        assertThat(pay(leader, "WORK", 1, 1000).status()).as("Stufe schon fertig").isEqualTo(409);
        assertThat(value("SELECT count(*) FROM inbox_messages WHERE user_id = :id AND title LIKE 'Verbandsprojekt%'", member.id, Long.class)).isEqualTo(1);

        long mission = mission(member, 5100, 100);
        ok(member.alarm(mission, vehicle(member, home(member))));
        eventually().untilAsserted(() -> assertThat(value("SELECT coalesce(EXTRACT(EPOCH FROM work_ends_at - now()), 0) FROM missions WHERE id = :id", mission, Double.class))
                .isBetween(4900.0, 5001.0));

        ok(leave(member));
        assertThat(member.get("/api/v1/world").body().at("/rewards/projects")).isEmpty();
    }

    @Test
    void theTreasuryBuysBoostersButNoneForCredits() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        long alliance = allianceOf(leader);
        fill(alliance, 100_000);
        JsonNode offer = funds(leader).get("boosters");
        assertThat(offer.get("kinds").toString()).doesNotContain("CREDITS");
        long price = offer.get("pricePerHour").asLong();
        assertThat(price).isEqualTo(24_000);

        assertThat(leader.post(FUNDS + "/boosters", Map.of("kind", "CREDITS", "hours", 1, "price", price)).status()).isEqualTo(400);
        assertThat(leader.post(FUNDS + "/boosters", Map.of("kind", "WORK", "hours", 2, "price", price)).status()).isEqualTo(409);
        ok(leader.post(FUNDS + "/boosters", Map.of("kind", "WORK", "hours", 2, "price", 2 * price)));
        balanced(alliance, 52_000);
        JsonNode active = members.get(1).get("/api/v1/world").body().at("/rewards/active");
        assertThat(active).hasSize(1);
        assertThat(active.at("/0/scope").asText()).isEqualTo("ALLIANCE");
        // Reicht das Geld nicht, startet auch kein Booster.
        assertThat(leader.post(FUNDS + "/boosters", Map.of("kind", "BUILD", "hours", 3, "price", 3 * price)).status()).isEqualTo(409);
        assertThat(members.get(1).get("/api/v1/world").body().at("/rewards/active")).hasSize(1);
    }

    @Test
    void aGrantIsTakenOffThePriceOfTheVehicle() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        Client member = members.get(1);
        long alliance = allianceOf(leader);
        fill(alliance, 50_000);
        db.sql("UPDATE users SET credits = 5000000 WHERE id = :id").param("id", member.id).update();
        vehicle(member, home(member));
        long cost = catalog.vehicleTypes().stream().filter(t -> t.key().equals("lf-20")).findFirst().orElseThrow().cost();
        assertThat(ask(member, "lf-20", cost * 10).status()).as("mehr als der Preis").isEqualTo(400);

        long id = grant(member, leader, "lf-20", 5_000);
        balanced(alliance, 45_000);
        assertThat(ask(member, "lf-20", 100).status()).as("nur ein Antrag").isEqualTo(409);
        // Ein anderes Fahrzeug löst ihn nicht ein.
        vehicle(member, home(member), "kdow");
        assertThat(grantState(id)).isEqualTo("APPROVED");

        // Mit dem Zuschuss reicht auch ein Guthaben unter dem Kaufpreis.
        db.sql("UPDATE users SET credits = :credits WHERE id = :id").param("credits", cost - 5_000).param("id", member.id).update();
        vehicle(member, home(member));
        assertThat(credits(member)).isZero();
        assertThat(grantState(id)).isEqualTo("USED");
        balanced(alliance, 45_000);
    }

    @Test
    void unusedGrantsGoBackIntoTheTreasury() {
        List<Client> members = alliance(4);
        Client leader = members.get(0);
        long alliance = allianceOf(leader);
        fill(alliance, 50_000);
        long given = grant(members.get(1), leader, "lf-20", 5_000);
        long late = grant(members.get(2), leader, "lf-20", 6_000);
        long left = grant(members.get(3), leader, "lf-20", 7_000);
        balanced(alliance, 32_000);

        assertThat(delete(members.get(2), FUNDS + "/grants/" + given).status()).as("fremder Antrag").isEqualTo(404);
        ok(delete(members.get(1), FUNDS + "/grants/" + given));
        balanced(alliance, 37_000);
        db.sql("UPDATE alliance_grants SET valid_until = now() WHERE id = :id").param("id", late).update();
        due("alliance.grant", late);
        eventually().untilAsserted(() -> assertThat(grantState(late)).isEqualTo("EXPIRED"));
        balanced(alliance, 43_000);
        ok(leave(members.get(3)));
        assertThat(grantState(left)).isEqualTo("WITHDRAWN");
        balanced(alliance, 50_000);
    }

    @Test
    void newMembersGetTheStarterPackageOnce() {
        Client leader = alliance(1).get(0);
        long alliance = allianceOf(leader);
        fill(alliance, 15_000);
        assertThat(put(leader, FUNDS + "/starter", Map.of("credits", 1_000_000)).status()).isEqualTo(400);
        ok(put(leader, FUNDS + "/starter", Map.of("credits", 10_000)));

        Client member = settled();
        long before = credits(member);
        join(leader, member);
        assertThat(credits(member)).isEqualTo(before + 10_000);
        balanced(alliance, 5_000);
        ok(leave(member));
        db.sql("DELETE FROM alliance_requests").update();
        fill(alliance, 10_000);
        ok(leader.post("/api/v1/alliance/invitations", Map.of("name", member.name)));
        ok(member.post("/api/v1/alliances/" + alliance + "/join", null));
        assertThat(credits(member)).isEqualTo(before + 10_000);

        // Reicht die Kasse nicht, gibt es nichts.
        ok(pay(leader, "BUILD", 1, 10_000));
        Client late = settled();
        long had = credits(late);
        join(leader, late);
        assertThat(credits(late)).isEqualTo(had);
        balanced(alliance, 5_000);
    }

    @Test
    void theWeeklyGoalPaysTheBestAndReturnsTheRest() {
        List<Client> members = alliance(3);
        Client leader = members.get(0);
        long alliance = allianceOf(leader);
        fill(alliance, 100_000);
        Map<String, Object> goal = new HashMap<>(Map.of("kind", "TASKS", "minimum", 2, "pool", 60_000, "places", 3));
        assertThat(leader.post(FUNDS + "/goals", goal).status()).as("zu leicht").isEqualTo(400);
        settings.set("alliance.goalMinimum", 1);
        ok(leader.post(FUNDS + "/goals", goal));
        balanced(alliance, 40_000);
        assertThat(leader.post(FUNDS + "/goals", goal).status()).as("schon eins").isEqualTo(409);

        long[] done = {1, 3, 2};
        for (int i = 0; i < 3; i++) {
            // Auch unbezahlte Aufgaben zählen.
            long mission = mission(members.get(i), 600, 100);
            db.sql("INSERT INTO mission_boards (mission_id, theme, needs, since, started_at, next_shift_at) VALUES (:id, 'FIRE', '{1}', now(), now(), now() + interval '1 day')")
                    .param("id", mission).update();
            db.sql("INSERT INTO mission_tasks (mission_id, kind, state, user_id, done_at) SELECT :id, 'WATER', 'DONE', :user, now() FROM generate_series(1, :n)")
                    .param("id", mission).param("user", members.get(i).id).param("n", done[i]).update();
        }
        long id = value("SELECT id FROM alliance_goals WHERE alliance_id = :id", alliance, Long.class);
        JsonNode running = funds(leader).at("/goals/0/standings");
        assertThat(running.at("/0/name").asText()).isEqualTo(members.get(1).name);
        assertThat(running.at("/2/place").asInt()).isZero();
        long first = credits(members.get(1));
        db.sql("UPDATE alliance_goals SET ends_at = now() WHERE id = :id").param("id", id).update();
        due("alliance.goal", id);
        eventually().untilAsserted(() -> assertThat(treasury(alliance)).isEqualTo(50_000));
        balanced(alliance, 50_000);
        assertThat(credits(members.get(1))).isEqualTo(first + 30_000);
        assertThat(funds(leader).at("/goals/0/state").asText()).isEqualTo("DONE");
        assertThat(funds(leader).at("/goals/0/standings")).hasSize(2);
    }

    @Test
    void theTeamSeesAndEndsEverything() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        long alliance = allianceOf(leader);
        fill(alliance, 100_000);
        long grant = grant(members.get(1), leader, "lf-20", 5_000);
        ok(leader.post(FUNDS + "/goals", Map.of("kind", "MISSIONS", "minimum", 10, "pool", 20_000, "places", 1)));
        long goal = value("SELECT id FROM alliance_goals WHERE alliance_id = :id", alliance, Long.class);

        Client admin = admin(Role.ADMIN);
        String path = ADMIN + "/alliances/" + alliance + "/funds";
        assertThat(admin.get(path).body().get("grants")).hasSize(1);
        ok(delete(admin, path + "/grants/" + grant));
        ok(delete(admin, path + "/goals/" + goal));
        balanced(alliance, 100_000);
        assertThat(delete(admin, path + "/goals/" + goal).status()).isEqualTo(404);
        ok(put(admin, path + "/projects/BUILD", Map.of("stage", 3)));
        assertThat(leader.get("/api/v1/world").body().at("/rewards/projects/BUILD").asDouble()).isEqualTo(1.06);
        assertThat(audit(admin, "alliance", alliance).findValuesAsText("action")).contains("Zuschuss beendet", "Wochenziel beendet", "Verbandsprojekt geändert");
    }

    @Test
    void mergingAndDissolvingKeepTheMoney() {
        Client target = alliance(1).get(0);
        Client source = alliance(1).get(0);
        long into = allianceOf(target);
        long from = allianceOf(source);
        fill(from, 300_000);
        ok(pay(source, "STAFF", 1, 200_000));
        ok(pay(source, "WORK", 1, 30_000));
        ok(source.post(FUNDS + "/goals", Map.of("kind", "HELP", "minimum", 10, "pool", 20_000, "places", 1)));
        ok(put(target, FUNDS + "/starter", Map.of("credits", 100)));
        ok(admin(Role.ADMIN).post(ADMIN + "/alliances/" + into + "/merge", Map.of("sourceId", from)));
        balanced(into, 100_000);
        assertThat(source.get("/api/v1/world").body().at("/rewards/projects/STAFF").asDouble()).isEqualTo(1.02);
    }

    @Test
    void switchedOffNothingWorksAndNothingCounts() {
        Client leader = alliance(1).get(0);
        long alliance = allianceOf(leader);
        fill(alliance, 500_000);
        ok(pay(leader, "WORK", 1, 200_000));
        settings.set("feature.allianceFunds", false);
        assertThat(leader.get("/api/v1/world").body().at("/rewards/projects")).isEmpty();
        assertThat(pay(leader, "WORK", 2, 1000).status()).isEqualTo(409);
        assertThat(ask(leader, "lf-20", 1000).status()).isEqualTo(409);
        assertThat(put(leader, FUNDS + "/starter", Map.of("credits", 5)).status()).isEqualTo(409);
        assertThat(leader.post(FUNDS + "/goals", Map.of("kind", "HELP", "minimum", 10, "pool", 20_000, "places", 1)).status()).isEqualTo(409);
    }

    @Test
    void grantsNeedSomeDaysInTheAllianceAndHaveAWeeklyLimit() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        Client member = members.get(1);
        long alliance = allianceOf(leader);
        fill(alliance, 50_000);
        settings.set("alliance.grantMinDays", 3);
        assertThat(ask(member, "lf-20", 5_000).status()).isEqualTo(409);
        db.sql("UPDATE alliance_members SET joined_at = now() - interval '4 days' WHERE user_id = :id").param("id", member.id).update();
        settings.set("alliance.grantPerWeek", 8_000);
        long id = grant(member, leader, "lf-20", 5_000);
        db.sql("UPDATE alliance_grants SET state = 'USED' WHERE id = :id").param("id", id).update();
        assertThat(ask(member, "lf-20", 3_001).status()).isEqualTo(409);
        ok(ask(member, "lf-20", 3_000));
    }

    @Test
    void aCheaperProjectCanBeFinishedAndALevelSetByTheTeamReturnsTheMoney() {
        Client leader = alliance(1).get(0);
        long alliance = allianceOf(leader);
        fill(alliance, 300_000);
        ok(pay(leader, "BUILD", 1, 150_000));
        settings.set("alliance.projectPrice", 100_000);
        ok(pay(leader, "BUILD", 1, 1));
        balanced(alliance, 200_000);
        assertThat(funds(leader).at("/projects/1/stage").asInt()).isEqualTo(1);
        ok(pay(leader, "BUILD", 2, 40_000));
        ok(put(admin(Role.ADMIN), ADMIN + "/alliances/" + alliance + "/funds/projects/BUILD", Map.of("stage", 5)));
        balanced(alliance, 200_000);
    }

    @Test
    void exercisesDoNotCountForTheWeeklyGoal() {
        Client leader = alliance(1).get(0);
        long alliance = allianceOf(leader);
        fill(alliance, 50_000);
        ok(leader.post(FUNDS + "/goals", Map.of("kind", "MISSIONS", "minimum", 10, "pool", 1_000, "places", 1)));
        long real = mission(leader, 600, 100);
        long exercise = mission(leader, 600, 100);
        db.sql("UPDATE missions SET state = 'DONE', finished_at = now(), special = CASE WHEN id = :exercise THEN 'EXERCISE' ELSE special END WHERE id IN (:real, :exercise)")
                .param("real", real).param("exercise", exercise).update();
        assertThat(funds(leader).at("/goals/0/standings/0/count").asInt()).isEqualTo(1);
    }

    @Test
    void boostersOfTheTreasurySurviveTheirBuyer() {
        List<Client> members = alliance(2);
        Client leader = members.get(0);
        Client buyer = members.get(1);
        fill(allianceOf(leader), 100_000);
        ok(leader.post(FUNDS + "/boosters", Map.of("kind", "WORK", "hours", 1, "price", 24_000)));
        db.sql("UPDATE boosters SET user_id = :id WHERE user_id = :leader AND scope = 'ALLIANCE'").param("id", buyer.id).param("leader", leader.id).update();
        assertThat(delete(admin(Role.OWNER), ADMIN + "/players/" + buyer.id).status()).isLessThan(300);
        assertThat(leader.get("/api/v1/world").body().at("/rewards/active")).hasSize(1);
    }

    @Test
    void leavingLocksMissionsBeforeTheTreasury() throws Exception {
        var early = de.leitstellelive.missions.SharedMissions.class.getDeclaredMethod("onRemoved", de.leitstellelive.core.GameEvents.AllianceMembersRemoved.class);
        assertThat(early.getAnnotation(org.springframework.core.annotation.Order.class).value()).isZero();
    }
}
