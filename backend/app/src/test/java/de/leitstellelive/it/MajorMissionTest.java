package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Großlagen des Verbunds. */
class MajorMissionTest extends AllianceFixtures {

    private static final String FIRE = "gl-vegetationsbrand";

    private long major(Client client, String template) {
        Response response = startMajor(client, template);
        ok(response);
        return response.body().get("id").asLong();
    }

    /** Die echten Anforderungen brauchen Dutzende Fahrzeuge, für den Abschluss reichen hier drei LF. */
    private void simplify(long mission) {
        db.sql("UPDATE missions SET requirements_json = :r::jsonb, work_remaining_ms = 1500, reinforcement_json = NULL WHERE id = :id")
                .param("r", THREE_LF).param("id", mission).update();
    }

    private long majors(long alliance) {
        return value("SELECT count(*) FROM missions WHERE alliance_id = :id AND major", alliance, Long.class);
    }

    @Test
    void startingNeedsRightAndEnoughMembers() {
        Client leader = alliance(1).get(0);
        assertThat(startMajor(leader, FIRE).status()).isEqualTo(409);
        assertThat(startMajor(settled(), FIRE).status()).isEqualTo(409);
        Client member = settled();
        join(leader, member);
        assertThat(startMajor(member, FIRE).status()).isEqualTo(403);
        ok(rank(leader, member, "TRAINING"));
        major(member, FIRE);
        assertThat(majors(allianceOf(leader))).isEqualTo(1);
    }

    @Test
    void inputIsValidated() {
        Client leader = alliance(2).get(0);
        assertThat(startMajor(leader, "gibt-es-nicht").status()).isEqualTo(400);
        assertThat(startMajor(leader, "").status()).isEqualTo(400);
        for (double[] position : new double[][] {{48.8566, 2.3522}, {91, 13}, {52, 181}}) {
            assertThat(leader.post("/api/v1/alliance/major-missions",
                    Map.of("template", FIRE, "lat", position[0], "lon", position[1])).status()).isEqualTo(400);
        }
        assertThat(majors(allianceOf(leader))).isZero();
    }

    @Test
    void oneAtATimeAndThenACooldown() {
        Client leader = alliance(2).get(0);
        long mission = major(leader, FIRE);
        settings.set("alliance.majorCooldownMinutes", 0);
        assertThat(startMajor(leader, FIRE).status()).isEqualTo(409);
        ok(abortMajor(leader, mission));
        settings.set("alliance.majorCooldownMinutes", 240);
        assertThat(startMajor(leader, FIRE).status()).isEqualTo(409);
        assertThat(state(leader).at("/alliance/majorAvailableAt").asText()).isNotEmpty();
        settings.set("alliance.majorCooldownMinutes", 0);
        major(leader, FIRE);
    }

    @Test
    void parallelStartsCreateOnlyOne() {
        List<Client> a = alliance(2);
        ok(rank(a.get(0), a.get(1), "CO_LEADER"));

        List<Integer> status = parallel(2, i -> startMajor(a.get(i), FIRE).status());

        assertThat(status).containsExactlyInAnyOrder(200, 409);
        assertThat(majors(allianceOf(a.get(0)))).isEqualTo(1);
    }

    @Test
    void allMembersSeeItAndOutsidersDoNot() {
        List<Client> a = alliance(2);
        long mission = major(a.get(0), FIRE);

        for (Client client : a) {
            JsonNode view = missionView(client, mission);
            assertThat(view.get("major").asBoolean()).isTrue();
            assertThat(view.get("allianceId").asLong()).isEqualTo(allianceOf(a.get(0)));
        }
        Client outsider = settled();
        long vehicle = vehicle(outsider, home(outsider));
        assertThat(outsider.alarm(mission, vehicle).status()).isEqualTo(404);
        assertThat(stateIds(outsider, "missions")).doesNotContain(mission);
        assertThat(share(a.get(0), mission).status()).isEqualTo(404);
        Client foreign = settled();
        found(foreign);
        assertThat(abortMajor(foreign, mission).status()).isEqualTo(404);
        assertThat(abortMajor(a.get(1), mission).status()).isEqualTo(403);
        assertThat(missionState(mission)).isEqualTo("OPEN");
    }

    @Test
    void completionIsSharedByVehiclesWithoutOwnerShare() {
        List<Client> a = alliance(3);
        Client starter = a.get(0);
        Client one = a.get(1);
        Client two = a.get(2);
        long first = vehicle(one, home(one));
        long second = vehicle(two, home(two));
        long third = vehicle(two, home(two));
        long mission = major(starter, FIRE);
        long credits = value("SELECT credits FROM missions WHERE id = :id", mission, Long.class);
        assertThat(credits).isEqualTo(26_000);
        simplify(mission);
        long starterBefore = credits(starter);
        long oneBefore = credits(one);
        long twoBefore = credits(two);
        travelMillis = 100;

        ok(one.alarm(mission, first));
        ok(two.alarm(mission, second, third));
        eventually().until(() -> missionState(mission).equals("DONE"));

        assertThat(credits(starter)).isEqualTo(starterBefore);
        // 26000 zu 1:2, der Rundungsrest geht an den ersten Beteiligten.
        long smaller = credits(one) - oneBefore;
        long larger = credits(two) - twoBefore;
        assertThat(smaller + larger).isEqualTo(26_000);
        assertThat(smaller).isIn(8666L, 8667L);
        assertThat(larger).isIn(17_333L, 17_334L);
        assertThat(abortMajor(starter, mission).status()).isEqualTo(409);
    }

    @Test
    void abortingPaysNothingAndSendsVehiclesHome() {
        List<Client> a = alliance(2);
        long vehicle = vehicle(a.get(1), home(a.get(1)));
        long mission = major(a.get(0), FIRE);
        travelMillis = 100;
        ok(a.get(1).alarm(mission, vehicle));
        awaitStatus(vehicle, 4);
        long before = credits(a.get(1));

        ok(abortMajor(a.get(0), mission));

        assertThat(missionState(mission)).isEqualTo("EXPIRED");
        assertThat(credits(a.get(1))).isEqualTo(before);
        eventually().until(vehicleStatus(vehicle), s -> s == 1 || s == 2);
        assertThat(abortMajor(a.get(0), mission).status()).isEqualTo(409);
        assertThat(a.get(1).alarm(mission, vehicle).status()).isEqualTo(409);
    }

    @Test
    void leavingTakesVehiclesOutButTheMajorGoesOn() {
        List<Client> a = alliance(3);
        Client leader = a.get(0);
        Client starter = a.get(1);
        ok(rank(leader, starter, "CO_LEADER"));
        long vehicle = vehicle(starter, home(starter));
        long mission = major(starter, FIRE);
        travelMillis = 100;
        ok(starter.alarm(mission, vehicle));
        awaitStatus(vehicle, 4);

        ok(leave(starter));

        assertThat(missionState(mission)).isEqualTo("OPEN");
        assertThat(assigned(mission, starter)).isZero();
        assertThat(stateIds(starter, "missions")).doesNotContain(mission);
        assertThat(starter.alarm(mission, vehicle).status()).isEqualTo(404);
        assertThat(starter.report(mission, "x").status()).isEqualTo(404);
        assertThat(stateIds(leader, "missions")).contains(mission);
    }

    @Test
    void dissolvingEndsTheMajorWithoutPayment() {
        List<Client> a = alliance(2);
        long vehicle = vehicle(a.get(1), home(a.get(1)));
        long mission = major(a.get(0), FIRE);
        travelMillis = 100;
        ok(a.get(1).alarm(mission, vehicle));
        awaitStatus(vehicle, 4);
        long before = credits(a.get(1));

        ok(dissolve(a.get(0)));

        assertThat(missionState(mission)).isEqualTo("EXPIRED");
        assertThat(credits(a.get(1))).isEqualTo(before);
        eventually().until(vehicleStatus(vehicle), s -> s == 1 || s == 2);
        for (Client client : a) {
            assertThat(stateIds(client, "missions")).doesNotContain(mission);
        }
    }

    @Test
    void patientsAreTransportedOnlyIfTheAllianceHasAHospital() {
        Client without = alliance(2).get(0);
        long first = major(without, "gl-bahnunfall");
        assertThat(persons(first, "needs_transport")).hasSizeGreaterThanOrEqualTo(10).containsOnly("false");

        Client with = alliance(2).get(0);
        allianceBuilding(with, "krankenhaus");
        long second = major(with, "gl-bahnunfall");
        assertThat(persons(second, "needs_transport")).contains("true");
    }
}
