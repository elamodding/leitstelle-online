package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.missions.Operations;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Freigegebene Einsätze, Vergütung, Austritt mit laufenden Einsätzen und Transporte. */
class SharedMissionTest extends AllianceFixtures {

    @Autowired
    private Operations operations;

    private long shared(Client owner, String requirements, int seconds, long credits) {
        long mission = mission(owner, requirements, seconds, credits, List.of(), List.of());
        ok(share(owner, mission));
        return mission;
    }

    private long lf(Client client) {
        return vehicle(client, home(client));
    }

    private void awaitHome(long... vehicleIds) {
        for (long id : vehicleIds) {
            eventually().until(vehicleStatus(id), s -> s == 1 || s == 2);
        }
    }

    /** Losschicken allein bringt nach einem Update nichts, außer das Team stellt es so ein. Dann zählen auch Helfer, die noch fahren. */
    @Test
    void vehiclesOnTheirWayEarnNothingWhenAnUpdateEndsTheMission() {
        var group = alliance(2);
        Client owner = group.get(0);
        Client helper = group.get(1);
        long truck = lf(helper);
        for (int percent : List.of(0, 50)) {
            long mission = shared(owner, THREE_LF, 600, 1000);
            travelMillis = 600_000;
            try {
                ok(helper.alarm(mission, truck));
            } finally {
                travelMillis = 600;
            }
            settings.set("updates.enrouteShare", percent);
            try {
                operations.wrapUp(mission);
            } finally {
                settings.set("updates.enrouteShare", 0);
            }
            assertThat(missionState(mission)).isEqualTo(percent == 0 ? "EXPIRED" : "DONE");
            assertThat(paid(mission)).isEqualTo(percent * 10);
            assertThat(paidTo(mission, helper) > 0).isEqualTo(percent > 0);
            awaitHome(truck);
        }
    }

    @Test
    void anUpdatePaysForTheWorkDone() {
        Client player = settled();
        long truck = lf(player);
        assertThat(afterUpdate(player, truck, "[]", 400, false)).as("anteilig").isBetween(590L, 610L);
        assertThat(afterUpdate(player, truck, "[]", 400, true)).as("Absicherung nach Zeit").isBetween(590L, 610L);
        assertThat(afterUpdate(player, truck, "[]", 950, false)).as("kaum begonnen").isZero();
        assertThat(afterUpdate(player, truck, "[]", 0, false)).as("Arbeit fertig").isEqualTo(1000);
        assertThat(afterUpdate(player, truck, THREE_LF, 400, false)).as("nachgefordert, vorher gearbeitet").isBetween(590L, 610L);
        assertThat(afterUpdate(player, truck, THREE_LF, 1000, false)).as("es fehlen Fahrzeuge").isZero();

        long left = mission(player, 1000, 1000);
        db.sql("UPDATE missions SET work_remaining_ms = 400000 WHERE id = :id").param("id", left).update();
        operations.wrapUp(left);
        assertThat(paid(left)).as("niemand mehr dort").isZero();
        long waiting = mission(player, 1000, 1000);
        db.sql("UPDATE missions SET work_remaining_ms = 0 WHERE id = :id").param("id", waiting).update();
        operations.wrapUp(waiting);
        assertThat(paid(waiting)).as("fertig, nur der Transport fehlt noch").isEqualTo(1000);
    }

    /** Eine Gleissperrung schafft das erste Fahrzeug allein. Dafür gibt es nichts, solange die übrigen fehlen. */
    @Test
    void phasesCountOnlyWithAllForces() {
        Client player = settled();
        long truck = lf(player);
        String closed = "[{\"kind\":\"CLOSURE\",\"totalMs\":1000000,\"remainingMs\":0,\"speed\":1}]";
        for (String requirements : List.of(THREE_LF, THREE_LF.replace("3", "1"))) {
            long mission = mission(player, requirements, 1000, 1000, List.of(), List.of());
            onSite(player, mission, truck);
            db.sql("UPDATE missions SET work_ends_at = NULL, work_remaining_ms = 1000000, phases_json = :phases::jsonb WHERE id = :id")
                    .param("phases", closed).param("id", mission).update();
            operations.wrapUp(mission);
            assertThat(paid(mission)).isEqualTo(requirements.equals(THREE_LF) ? 0 : 500);
            awaitHome(truck);
        }
    }

    /** Halb geschaffte Arbeit an der kleinen Lage bringt keinen Anteil an der höheren Vergütung, solange Kräfte fehlen. */
    @Test
    void aWorsenedMissionNeedsTheNewForces() {
        Client player = settled();
        long truck = lf(player);
        for (boolean begun : List.of(false, true)) {
            long mission = mission(player, THREE_LF.replace("3", "1"), 1000, 1000, List.of(), List.of());
            onSite(player, mission, truck);
            assertThat(value("SELECT begun FROM missions WHERE id = :id", mission, Boolean.class)).isTrue();
            db.sql("UPDATE missions SET begun = :begun, requirements_json = :requirements::jsonb, work_ends_at = NULL, work_remaining_ms = 500000 WHERE id = :id")
                    .param("begun", begun).param("requirements", THREE_LF).param("id", mission).update();
            operations.wrapUp(mission);
            assertThat(paid(mission)).isEqualTo(begun ? 500 : 0);
            awaitHome(truck);
        }
    }

    /** Einsatz über 1000 Sekunden und Credits. @param rest Sekunden Arbeit, die noch fehlen, 0 = fertig */
    private long afterUpdate(Client player, long truck, String requirements, int rest, boolean guard) {
        long mission = mission(player, requirements, 1000, 1000, List.of(), List.of());
        onSite(player, mission, truck);
        db.sql("UPDATE missions SET guard = :guard, begun = :rest < 1000, work_speed = 1, work_ends_at = NULL, work_remaining_ms = :rest * 1000 WHERE id = :id")
                .param("guard", guard).param("rest", rest).param("id", mission).update();
        operations.wrapUp(mission);
        assertThat(missionState(mission)).isEqualTo(paid(mission) > 0 ? "DONE" : "EXPIRED");
        awaitHome(truck);
        return paid(mission);
    }

    private void onSite(Client player, long mission, long truck) {
        travelMillis = 100;
        try {
            ok(player.alarm(mission, truck));
        } finally {
            travelMillis = 600;
        }
        awaitStatus(truck, 4);
    }

    private long paid(long mission) {
        return db.sql("SELECT coalesce(sum(amount), 0) FROM transactions WHERE ref_type = 'mission' AND ref_id = :id").param("id", mission).query(Long.class).single();
    }

    private long paidTo(long mission, Client player) {
        return db.sql("SELECT coalesce(sum(amount), 0) FROM transactions WHERE ref_type = 'mission' AND ref_id = :id AND user_id = :user").param("id", mission)
                .param("user", player.id).query(Long.class).single();
    }

    @Test
    void onlyTheOwnerSharesAnOpenMission() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        long mission = mission(owner, 30, 100);
        assertThat(share(a.get(1), mission).status()).isEqualTo(404);
        assertThat(share(settled(), mission).status()).isEqualTo(409);
        assertThat(stateIds(a.get(1), "missions")).doesNotContain(mission);

        ok(share(owner, mission));
        ok(share(owner, mission));

        JsonNode view = missionView(a.get(1), mission);
        assertThat(view.get("ownerId").asLong()).isEqualTo(owner.id);
        assertThat(view.get("allianceId").asLong()).isEqualTo(allianceOf(owner));

        Client loner = settled();
        long own = mission(loner, 30, 100);
        assertThat(share(loner, own).status()).isEqualTo(409);
        db.sql("UPDATE missions SET state = 'DONE' WHERE id = :id").param("id", own).update();
        found(loner);
        assertThat(share(loner, own).status()).isEqualTo(409);
    }

    @Test
    void theOwnerMakesAMissionPrivateAgain() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        Client helper = a.get(1);
        long mission = shared(owner, THREE_LF, 600, 1000);
        long helping = lf(helper);
        travelMillis = 100;
        helper.alarm(mission, helping);
        awaitStatus(helping, 4);
        db.sql("UPDATE mission_vehicles SET transported = true WHERE mission_id = :id").param("id", mission).update();
        assertThat(delete(owner, "/api/v1/missions/" + mission + "/share").status()).as("Anteil des Helfers").isEqualTo(409);
        db.sql("UPDATE mission_vehicles SET transported = false WHERE mission_id = :id").param("id", mission).update();
        assertThat(delete(helper, "/api/v1/missions/" + mission + "/share").status()).isEqualTo(404);

        ok(delete(owner, "/api/v1/missions/" + mission + "/share"));
        ok(delete(owner, "/api/v1/missions/" + mission + "/share"));

        assertThat(missionView(owner, mission).hasNonNull("allianceId")).isFalse();
        assertThat(stateIds(helper, "missions")).doesNotContain(mission);
        awaitHome(helping);
        assertThat(share(owner, mission).status()).as("gleich wieder freigeben").isEqualTo(409);
        db.sql("UPDATE missions SET shared_changed_at = now() - interval '2 minutes' WHERE id = :id").param("id", mission).update();
        ok(share(owner, mission));
        assertThat(stateIds(helper, "missions")).contains(mission);
    }

    @Test
    void untouchedMissionsDisappearSharedOnesLater() {
        Client owner = alliance(1).get(0);
        long own = mission(owner, THREE_LF, 600, 1000, List.of(), List.of());
        long given = shared(owner, THREE_LF, 600, 1000);
        long worked = mission(owner, THREE_LF, 600, 1000, List.of(), List.of());
        long car = lf(owner);
        travelMillis = 100;
        owner.alarm(worked, car);
        awaitStatus(car, 4);
        ok(owner.post("/api/v1/missions/" + worked + "/recall", Map.of("vehicleIds", List.of(car))));
        awaitHome(car);

        assertThat(missions.expire(own)).as("noch frisch").isNotNull();
        db.sql("UPDATE missions SET created_at = now() - interval '13 hours', shared_changed_at = shared_changed_at - interval '13 hours' "
                + "WHERE id IN (:ids)").param("ids", List.of(own, given, worked)).update();
        assertThat(missions.expire(own)).isNull();
        assertThat(missions.expire(worked)).as("gerade noch bearbeitet").isNotNull();
        assertThat(missions.expire(given)).as("freigegeben").isNotNull();
        assertThat(stateIds(owner, "missions")).contains(given, worked).doesNotContain(own);
        db.sql("UPDATE missions SET created_at = now() - interval '49 hours', shared_changed_at = now() - interval '49 hours' WHERE id = :id")
                .param("id", given).update();
        assertThat(missions.expire(given)).isNull();
    }

    @Test
    void ownerSeesAndDismissesFollowUpsOfOthers() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        Client helper = a.get(1);
        long helping = lf(helper);
        long busy = mission(helper, 600, 100);
        long mission = shared(owner, THREE_LF, 600, 1000);
        travelMillis = 100;
        helper.alarm(busy, helping);
        awaitStatus(helping, 4);

        assertThat(helper.followUp(mission, helping).body().get("queued")).hasSize(1);
        JsonNode queued = missionView(owner, mission).get("queued");
        assertThat(queued.get(0).get("id").asLong()).isEqualTo(helping);
        assertThat(queued.get(0).get("userId").asLong()).isEqualTo(helper.id);

        ok(owner.post("/api/v1/missions/" + mission + "/recall", Map.of("vehicleIds", List.of(helping))));
        assertThat(missionView(owner, mission).get("queued")).isEmpty();
        assertThat(status(helping)).isEqualTo(4);

        // Wer den Verbund verlässt, nimmt auch seine weiteralarmierten Fahrzeuge mit.
        helper.followUp(mission, helping);
        ok(leave(helper));
        assertThat(missionView(owner, mission).get("queued")).isEmpty();
        assertThat(status(helping)).isEqualTo(4);
    }

    @Test
    void membersSeeAndAlarmOutsidersGetNotFound() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        Client helper = a.get(1);
        long helping = lf(helper);
        long mission = shared(owner, THREE_LF, 600, 1000);
        travelMillis = 100;

        assertThat(helper.get("/api/v1/missions/" + mission + "/travel-times").status()).isEqualTo(200);
        Response response = helper.alarm(mission, helping);
        ok(response);
        assertThat(response.body().get("alarmed")).hasSize(1);
        awaitStatus(helping, 4);

        JsonNode view = missionView(owner, mission);
        assertThat(view.get("vehicleIds").get(0).asLong()).isEqualTo(helping);
        assertThat(stateIds(owner, "allianceVehicles")).containsExactly(helping);
        assertThat(stateIds(owner, "vehicles")).doesNotContain(helping);
        assertThat(stateIds(helper, "allianceVehicles")).isEmpty();

        Client outsider = settled();
        long foreign = lf(outsider);
        Client otherAlliance = settled();
        found(otherAlliance);
        long otherVehicle = lf(otherAlliance);
        for (var entry : Map.of(outsider, foreign, otherAlliance, otherVehicle).entrySet()) {
            Client client = entry.getKey();
            assertThat(client.alarm(mission, entry.getValue()).status()).isEqualTo(404);
            assertThat(client.recall(mission, helping).status()).isEqualTo(404);
            assertThat(client.report(mission, "x").status()).isEqualTo(404);
            assertThat(client.get("/api/v1/missions/" + mission + "/travel-times").status()).isEqualTo(404);
            assertThat(share(client, mission).status()).isIn(404, 409);
            assertThat(stateIds(client, "missions")).doesNotContain(mission);
            assertThat(stateIds(client, "allianceVehicles")).isEmpty();
        }
        // Fremde Fahrzeuge darf auch die Besitzerin nicht alarmieren.
        long idle = lf(helper);
        assertThat(owner.alarm(mission, idle).status()).isEqualTo(404);
        assertThat(status(idle)).isEqualTo(2);
    }

    /** Der Besitzer darf auch fremde entlassen, sonst könnte ein abwesender Helfer den Einsatz blockieren. */
    @Test
    void helpersRecallOwnVehiclesAndTheOwnerAll() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        Client helper = a.get(1);
        long mine = lf(owner);
        long theirs = lf(helper);
        long mission = shared(owner, THREE_LF, 600, 100);
        travelMillis = 100;
        ok(owner.alarm(mission, mine));
        ok(helper.alarm(mission, theirs));
        awaitStatus(mine, 4);
        awaitStatus(theirs, 4);

        ok(helper.recall(mission, mine));
        assertThat(status(mine)).isEqualTo(4);
        ok(owner.recall(mission, theirs));

        assertThat(status(mine)).isEqualTo(4);
        assertThat(assigned(mission, helper)).isZero();
        awaitHome(theirs);
    }

    @Test
    void rewardIsSplitBetweenOwnerAndHelpersByNeededVehicles() {
        List<Client> a = alliance(3);
        Client owner = a.get(0);
        Client helper = a.get(1);
        Client bystander = a.get(2);
        long own = lf(owner);
        long first = lf(helper);
        long second = lf(helper);
        long useless = vehicle(bystander, building(bystander, "rettungswache", "RW"), "rtw");
        long mission = shared(owner, THREE_LF, 2, 1000);
        long ownerBefore = credits(owner);
        long helperBefore = credits(helper);
        long bystanderBefore = credits(bystander);
        travelMillis = 300;

        ok(bystander.alarm(mission, useless));
        ok(helper.alarm(mission, first, second));
        ok(owner.alarm(mission, own));
        eventually().until(() -> missionState(mission).equals("DONE"));

        // Besitzeranteil 500, die anderen 500 nach Fahrzeugen (1 zu 2), der Rest geht an die Besitzerin.
        assertThat(credits(helper) - helperBefore).isEqualTo(333);
        assertThat(credits(owner) - ownerBefore).isEqualTo(667);
        assertThat(credits(bystander)).isEqualTo(bystanderBefore);
        awaitHome(own, first, second, useless);
    }

    /** Der Einsatzleitwagen erfüllt hier nichts, bringt mit seinem Zugführer aber 10 % mehr und zählt deshalb mit. */
    @Test
    void whoSendsThePlatoonLeaderGetsAShare() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        Client helper = a.get(1);
        long first = lf(owner);
        long second = lf(owner);
        long base = building(helper, "feuerwache", "Führung");
        vehicle(helper, base, "lf-20");
        long command = vehicle(helper, base, "elw-1");
        db.sql("UPDATE vehicles SET status = 2, crew = 2, crew_trainings_json = '{\"zugfuehrer\": 1}' WHERE id = :id").param("id", command).update();
        long mission = shared(owner, "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":2}]", 2, 1000);
        long ownerBefore = credits(owner);
        long helperBefore = credits(helper);
        travelMillis = 300;

        ok(helper.alarm(mission, command));
        awaitStatus(command, 4);
        ok(owner.alarm(mission, first, second));
        eventually().until(() -> missionState(mission).equals("DONE"));

        // 1100 insgesamt: 550 fest, der Rest nach Fahrzeugen 1 zu 2.
        assertThat(credits(helper) - helperBefore).isEqualTo(183);
        assertThat(credits(owner) - ownerBefore).isEqualTo(917);
        awaitHome(first, second, command);
    }

    /** Wer überzählige Fahrzeuge nachschickt, verkleinert damit nicht den Anteil der anderen. */
    @Test
    void surplusVehiclesDoNotDiluteTheReward() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        Client helper = a.get(1);
        long own = lf(owner);
        long first = lf(helper);
        long second = lf(helper);
        long mission = shared(owner, ONE_LF, 3, 1000);
        long helperBefore = credits(helper);
        travelMillis = 100;
        ok(owner.alarm(mission, own));
        awaitStatus(own, 4);

        ok(helper.alarm(mission, first, second));
        eventually().until(() -> missionState(mission).equals("DONE"));

        assertThat(credits(helper)).isEqualTo(helperBefore);
        awaitHome(own, first, second);
    }

    @Test
    void parallelAlarmsAndCrossedRedirectsDoNotDeadlock() {
        List<Client> a = alliance(2);
        Client x = a.get(0);
        Client y = a.get(1);
        travelMillis = 60_000;
        long[] xs = {lf(x), lf(x), lf(x)};
        long[] ys = {lf(y), lf(y), lf(y)};
        long one = shared(x, THREE_LF, 600, 100);
        long two = shared(y, THREE_LF, 600, 100);

        List<Integer> first = parallel(2, i -> i == 0 ? x.alarm(one, xs[0], xs[1], xs[2]).status()
                : y.alarm(one, ys[0], ys[1], ys[2]).status());

        assertThat(first).containsOnly(200);
        assertThat(assigned(one, x)).isEqualTo(3);
        assertThat(assigned(one, y)).isEqualTo(3);
        ok(y.redirect(two, ys[0], ys[1], ys[2]));
        for (int round = 0; round < 8; round++) {
            boolean even = round % 2 == 0;
            List<Response> responses = parallel(2, i -> i == 0
                    ? x.redirect(even ? two : one, xs[0], xs[1], xs[2])
                    : y.redirect(even ? one : two, ys[0], ys[1], ys[2]));
            responses.forEach(r -> {
                assertThat(r.status()).as("%s", r.body()).isEqualTo(200);
                assertThat(r.body().get("alarmed")).hasSize(3);
            });
        }
    }

    @Test
    void aHelperWhoLeavesOrIsRemovedTakesTheVehiclesAlong() {
        List<Client> a = alliance(3);
        Client owner = a.get(0);
        Client leaver = a.get(1);
        Client removed = a.get(2);
        long own = lf(owner);
        long leaving = lf(leaver);
        long kicked = lf(removed);
        long mission = shared(owner, THREE_LF, 600, 100);
        travelMillis = 100;
        ok(owner.alarm(mission, own));
        ok(leaver.alarm(mission, leaving));
        ok(removed.alarm(mission, kicked));
        awaitStatus(kicked, 4);
        awaitStatus(leaving, 4);
        eventually().until(() -> workEndsAt(mission) != null);

        ok(leave(leaver));
        ok(kick(owner, removed));

        awaitHome(leaving, kicked);
        assertThat(assigned(mission, owner)).isEqualTo(1);
        assertThat(workEndsAt(mission)).isNull();
        assertThat(stateIds(leaver, "missions")).doesNotContain(mission);
        assertThat(leaver.alarm(mission, leaving).status()).isEqualTo(404);
        assertThat(missionView(owner, mission).get("allianceId").asLong()).isEqualTo(allianceOf(owner));
    }

    @Test
    void aLeavingOwnerTakesTheMissionAlong() {
        List<Client> a = alliance(3);
        Client leader = a.get(0);
        Client owner = a.get(1);
        Client helper = a.get(2);
        long own = lf(owner);
        long helping = lf(helper);
        long mission = shared(owner, THREE_LF, 600, 100);
        travelMillis = 100;
        ok(owner.alarm(mission, own));
        ok(helper.alarm(mission, helping));
        awaitStatus(helping, 4);

        ok(leave(owner));

        awaitHome(helping);
        assertThat(assigned(mission, owner)).isEqualTo(1);
        assertThat(missionView(owner, mission).has("allianceId")).isFalse();
        assertThat(stateIds(leader, "missions")).doesNotContain(mission);
        assertThat(stateIds(helper, "missions")).doesNotContain(mission);
        assertThat(helper.alarm(mission, helping).status()).isEqualTo(404);
    }

    @Test
    void dissolvingSendsForeignVehiclesHomeAndMakesMissionsPrivate() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long leaderVehicle = lf(leader);
        long memberVehicle = lf(member);
        long mission = shared(member, THREE_LF, 600, 100);
        travelMillis = 100;
        ok(leader.alarm(mission, leaderVehicle));
        ok(member.alarm(mission, memberVehicle));
        awaitStatus(leaderVehicle, 4);

        ok(dissolve(leader));

        awaitHome(leaderVehicle);
        assertThat(assigned(mission, member)).isEqualTo(1);
        assertThat(missionState(mission)).isEqualTo("OPEN");
        assertThat(missionView(member, mission).has("allianceId")).isFalse();
    }

    @Test
    void leavingAndAlarmingAtTheSameTimeLeavesNoForeignVehicleBehind() {
        Client owner = alliance(1).get(0);
        long mission = shared(owner, THREE_LF, 600, 100);
        travelMillis = 60_000;
        for (int round = 0; round < 8; round++) {
            Client helper = settled();
            join(owner, helper);
            long vehicle = lf(helper);

            List<Integer> status = parallel(2, i -> i == 0 ? helper.alarm(mission, vehicle).status()
                    : leave(helper).status());

            assertThat(status.get(0)).isIn(200, 404);
            assertThat(status.get(1)).isEqualTo(204);
            assertThat(assigned(mission, helper)).as("Runde %d", round).isZero();
        }
    }

    @Test
    void ownerLeavingWhileHelpersAlarmLeavesNoForeignVehicleBehind() {
        Client leader = alliance(1).get(0);
        Client helper = settled();
        join(leader, helper);
        travelMillis = 60_000;
        long vehicle = lf(helper);
        for (int round = 0; round < 6; round++) {
            Client owner = settled();
            join(leader, owner);
            long mission = shared(owner, THREE_LF, 600, 100);

            List<Integer> status = parallel(2, i -> i == 0 ? helper.alarm(mission, vehicle).status()
                    : leave(owner).status());

            assertThat(status.get(0)).isIn(200, 404);
            assertThat(status.get(1)).isEqualTo(204);
            assertThat(assigned(mission, helper)).as("Runde %d", round).isZero();
        }
    }

    private record Rescue(Client owner, Client helper, long mission, long rtw, long ownHospital) {
    }

    /** Ein freigegebener Einsatz mit einem Patienten, zu dem das Mitglied seinen RTW schickt. */
    private Rescue rescue(boolean ownerHasHospital, Client owner, Client helper) {
        vehicle(owner, building(owner, "rettungswache", "Rettung"), "rtw");
        long hospital = ownerHasHospital ? building(owner, "krankenhaus", "Privatklinik") : 0;
        long rtw = vehicle(helper, building(helper, "rettungswache", "Rettung"), "rtw");
        long mission = mission(owner, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        assertThat(persons(mission, "needs_transport")).containsExactly("true");
        ok(share(owner, mission));
        travelMillis = 100;
        ok(helper.alarm(mission, rtw));
        awaitStatus(rtw, 5);
        return new Rescue(owner, helper, mission, rtw, hospital);
    }

    @Test
    void helpersTransportToOwnAllianceOrMissionOwnerBuildingsAndEarnTheFee() {
        List<Client> a = alliance(3);
        Client owner = a.get(0);
        Client helper = a.get(1);
        ok(tax(owner, 10));
        long id = allianceOf(owner);
        long shared = allianceBuilding(owner, "krankenhaus");
        long mine = building(helper, "krankenhaus", "Helferklinik");
        Rescue r = rescue(true, owner, helper);

        Response options = options(helper, r.rtw());
        ok(options);
        Map<Long, String> owners = new java.util.HashMap<>();
        options.body().get("destinations")
                .forEach(d -> owners.put(d.get("buildingId").asLong(), d.get("owner").asText()));
        assertThat(owners).containsExactlyInAnyOrderEntriesOf(
                Map.of(mine, "OWN", shared, "ALLIANCE", r.ownHospital(), "MISSION"));
        // Ein Mitglied ohne das Recht „Sprechwünsche“ beantwortet keine fremden.
        assertThat(depart(a.get(2), r.rtw(), r.ownHospital()).status()).isEqualTo(404);
        Client foreign = settled();
        found(foreign);
        long foreignHospital = allianceBuilding(foreign, "krankenhaus");
        assertThat(depart(helper, r.rtw(), foreignHospital).status()).isEqualTo(404);
        long before = credits(helper);
        long ownerBefore = credits(owner);
        long treasury = treasury(id);

        ok(depart(helper, r.rtw(), r.ownHospital()));
        eventually().until(() -> state(r.mission()).equals("ADMITTED"));
        eventually().until(() -> missionState(r.mission()).equals("DONE"));

        // 345 für den Transport (mit Aufschlag der Fachabteilung) und die halbe Einsatzvergütung als Helfer-Anteil, jeweils abzüglich 10 %.
        assertThat(credits(helper) - before).isEqualTo(311 + 450);
        assertThat(credits(owner) - ownerBefore).isEqualTo(450);
        assertThat(treasury(id) - treasury).isEqualTo(34 + 50 + 50);
    }

    @Test
    void transportToAnAllianceHospitalBlocksDissolvingUntilItArrived() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long hospital = allianceBuilding(leader, "krankenhaus");
        Rescue r = rescue(false, member, leader);
        long id = allianceOf(leader);
        travelMillis = 4_000;
        ok(depart(leader, r.rtw(), hospital));

        Response response = dissolve(leader);

        assertThat(response.status()).isEqualTo(409);
        assertThat(allianceOf(member)).isEqualTo(id);
        assertThat(value("SELECT alliance_id FROM missions WHERE id = :id", r.mission(), Long.class)).isEqualTo(id);
        eventually().until(() -> state(r.mission()).equals("ADMITTED"));
        eventually().until(() -> missionState(r.mission()).equals("DONE"));
        ok(dissolve(leader));
        assertThat(persons(r.mission(), "building_id")).containsExactly("-");
        // Die Liegezeit endet ohne das Gebäude.
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'person.leave' AND ref_id IN "
                + "(SELECT id FROM mission_persons WHERE mission_id = :id)").param("id", r.mission()).update();
        eventually().until(() -> state(r.mission()).equals("DONE"));
    }

    @Test
    void leavingKeepsARunningTransportValid() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long hospital = allianceBuilding(leader, "krankenhaus");
        Rescue r = rescue(false, leader, member);
        travelMillis = 2_000;
        ok(depart(member, r.rtw(), hospital));
        long before = credits(member);

        ok(leave(member));

        assertThat(status(r.rtw())).isEqualTo(7);
        eventually().until(() -> state(r.mission()).equals("ADMITTED"));
        assertThat(credits(member) - before).isGreaterThanOrEqualTo(300);
        eventually().until(vehicleStatus(r.rtw()), s -> s == 1 || s == 2);
    }

    @Test
    void anOwnerWhoLosesTheOnlyHospitalStillFinishesTheMission() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client owner = a.get(1);
        allianceBuilding(leader, "krankenhaus");
        long rtw = vehicle(owner, building(owner, "rettungswache", "Rettung"), "rtw");
        long mission = mission(owner, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        assertThat(persons(mission, "needs_transport")).containsExactly("true");
        travelMillis = 100;
        ok(owner.alarm(mission, rtw));
        awaitStatus(rtw, 5);
        long before = credits(owner);

        ok(leave(owner));

        eventually().until(() -> missionState(mission).equals("DONE"));
        // 500 davon für den ersten Aufstieg.
        assertThat(credits(owner) - before).isEqualTo(1500);
        awaitHome(rtw);
        assertThat(value("SELECT count(*) FROM radio_messages WHERE vehicle_id = :id AND status = 5 AND NOT handled",
                rtw, Long.class)).isZero();
    }

    /** Der RTW eines Helfers wartet noch auf ein Ziel, wenn der Besitzer mit dem Austritt alle Betten verliert. */
    @Test
    void aHelpersAmbulanceIsFreeAgainWhenTheOwnerLosesTheOnlyHospital() {
        List<Client> a = alliance(3);
        Client owner = a.get(1);
        Client helper = a.get(2);
        allianceBuilding(a.get(0), "krankenhaus");
        vehicle(owner, building(owner, "rettungswache", "Rettung"), "rtw");
        long rtw = vehicle(helper, building(helper, "rettungswache", "Hilfe"), "rtw");
        long mission = mission(owner, NONE_REQUIRED, 60, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        ok(share(owner, mission));
        travelMillis = 100;
        ok(helper.alarm(mission, rtw));
        awaitStatus(rtw, 5);

        ok(leave(owner));

        awaitHome(rtw);
        assertThat(persons(mission, "state")).containsExactly("DONE");
    }

    @Test
    void privateCareRulesIgnoreForeignAllianceHospitals() {
        Client leader = alliance(1).get(0);
        allianceBuilding(leader, "krankenhaus");
        Client outsider = settled();
        vehicle(outsider, building(outsider, "rettungswache", "Rettung"), "rtw");
        List<Long> missionIds = new ArrayList<>();
        missionIds.add(mission(outsider, NONE_REQUIRED, 60, 100, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE));

        assertThat(persons(missionIds.get(0), "needs_transport")).containsExactly("false");
    }
}
