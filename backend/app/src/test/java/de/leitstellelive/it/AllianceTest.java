package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Gründen, Suchen, Beitreten, Ränge, Austritt, Auflösung und Kasse. */
class AllianceTest extends AllianceFixtures {

    @Test
    void foundingCostsCreditsAndMakesTheFounderLeader() {
        Client player = settled();
        long before = credits(player);
        String name = allianceName();

        Response response = found(player, "  " + name + "  ", "Ab12");

        // Das Kürzel kann aus früheren Läufen vergeben sein.
        if (response.status() == 409) {
            response = found(player, name, tag());
        }
        ok(response);
        assertThat(response.body().get("name").asText()).isEqualTo(name);
        assertThat(response.body().at("/rank/kind").asText()).isEqualTo("LEADER");
        assertThat(response.body().get("treasury").asLong()).isZero();
        assertThat(response.body().get("members")).hasSize(1);
        assertThat(credits(player)).isEqualTo(before - 25_000);
    }

    @Test
    void foundingNeedsEnoughCreditsAndAStationForTheFirstVehicle() {
        Client poor = player();
        station(poor);
        db.sql("UPDATE users SET credits = 24999 WHERE id = :id").param("id", poor.id).update();
        assertThat(found(poor, allianceName(), tag()).status()).isEqualTo(409);
        assertThat(credits(poor)).isEqualTo(24_999);

        // Nach der Gründung bliebe nichts für das erste Fahrzeug.
        db.sql("UPDATE users SET credits = 25001 WHERE id = :id").param("id", poor.id).update();
        assertThat(found(poor, allianceName(), tag()).status()).isEqualTo(409);
        assertThat(credits(poor)).isEqualTo(25_001);
        assertThat(allianceOf(poor)).isZero();
    }

    @Test
    void nameAndTagAreUniqueIgnoringCase() {
        Client first = settled();
        String name = allianceName();
        String tag = tag();
        ok(found(first, name, tag));
        Client second = settled();
        long before = credits(second);

        assertThat(found(second, name.toUpperCase(), tag()).status()).isEqualTo(409);
        assertThat(found(second, "  " + name.toLowerCase(), tag()).status()).isEqualTo(409);
        assertThat(found(second, allianceName(), tag.toUpperCase()).status()).isEqualTo(409);
        assertThat(credits(second)).isEqualTo(before);
        assertThat(allianceOf(second)).isZero();
    }

    @Test
    void parallelFoundingWithTheSameNameChargesOnlyTheWinner() {
        List<Client> players = List.of(settled(), settled());
        String name = allianceName();
        List<Long> before = players.stream().map(this::credits).toList();

        List<Integer> status = parallel(2, i -> found(players.get(i), name, tag()).status());

        assertThat(status).containsExactlyInAnyOrder(200, 409);
        int loser = status.indexOf(409);
        assertThat(credits(players.get(loser))).isEqualTo(before.get(loser));
        assertThat(allianceOf(players.get(loser))).isZero();
    }

    @Test
    void membersCannotFoundASecondAlliance() {
        List<Client> a = alliance(2);
        for (Client client : a) {
            assertThat(found(client, allianceName(), tag()).status()).isEqualTo(409);
        }
    }

    @Test
    void invalidInputIsRejected() {
        Client player = settled();
        long before = credits(player);
        for (String name : List.of("", "ab", "x".repeat(41), "a\u0007bcd", "   ")) {
            assertThat(found(player, name, tag()).status()).as(name).isEqualTo(400);
        }
        for (String tag : List.of("", "a", "abcdefg", "a b", "a-b", " ab ")) {
            assertThat(found(player, allianceName(), tag).status()).as(tag).isEqualTo(400);
        }
        assertThat(player.post("/api/v1/alliances", Map.of("name", allianceName(), "tag", tag())).status())
                .isEqualTo(400);
        assertThat(player.post("/api/v1/alliances",
                Map.of("name", allianceName(), "tag", tag(), "description", "x".repeat(1001))).status())
                .isEqualTo(400);
        assertThat(credits(player)).isEqualTo(before);
    }

    /** Die Mindestlänge gilt für den Namen, wie er gespeichert wird. */
    @Test
    void nameLengthIsCheckedAfterTrimming() {
        Client player = settled();
        assertThat(found(player, "  " + tag().charAt(0) + "  ", tag()).status()).isEqualTo(400);
        found(player);
        assertThat(put(player, "/api/v1/alliance/profile",
                Map.of("name", " x  ", "tag", tag(), "description", "", "rules", "")).status()).isEqualTo(400);
    }

    @Test
    void searchFindsByNameAndTagWithoutWildcards() {
        Client leader = settled();
        String name = allianceName();
        String tag = tag();
        ok(found(leader, name, tag));

        JsonNode byName = leader.get("/api/v1/alliances?q=" + name.substring(8).toUpperCase()).body();
        assertThat(byName).hasSize(1);
        assertThat(byName.get(0).get("name").asText()).isEqualTo(name);
        assertThat(byName.get(0).get("leader").asText()).isEqualTo(leader.name);
        assertThat(byName.get(0).get("members").asInt()).isEqualTo(1);
        assertThat(leader.get("/api/v1/alliances?q=" + tag.toUpperCase()).body())
                .anyMatch(n -> n.get("name").asText().equals(name));
        assertThat(player().get("/api/v1/alliances?q=%25").body()).isEmpty();
        assertThat(player().get("/api/v1/alliances?q=_").body()).isEmpty();
        assertThat(player().get("/api/v1/alliances").body()).isNotEmpty();
    }

    @Test
    void applicationsAreShownOnlyToThoseWhoHandleThemAndCanBeAcceptedOrRejected() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long id = allianceOf(leader);
        Client accepted = settled();
        Client rejected = settled();

        Response applied = apply(accepted, id);
        ok(applied);
        assertThat(applied.body()).hasSize(1);
        assertThat(applied.body().get(0).get("kind").asText()).isEqualTo("APPLICATION");
        ok(apply(rejected, id));
        assertThat(apply(rejected, id).status()).isEqualTo(409);

        assertThat(state(leader).at("/alliance/requests")).hasSize(2);
        assertThat(state(member).at("/alliance/requests")).isEmpty();
        assertThat(accept(member, accepted).status()).isEqualTo(403);
        assertThat(delete(member, "/api/v1/alliance/requests/" + rejected.id).status()).isEqualTo(403);
        // Ohne Einladung führt kein Weg direkt hinein.
        assertThat(accepted.post("/api/v1/alliances/" + id + "/join", null).status()).isEqualTo(404);

        ok(accept(leader, accepted));
        ok(delete(leader, "/api/v1/alliance/requests/" + rejected.id));

        assertThat(rankOf(accepted)).isEqualTo("MEMBER");
        assertThat(allianceOf(rejected)).isZero();
        assertThat(state(leader).at("/alliance/requests")).isEmpty();
        assertThat(state(rejected).get("allianceRequests")).isEmpty();
        assertThat(accept(leader, rejected).status()).isEqualTo(404);
    }

    @Test
    void invitationsCanBeAcceptedOrDeclined() {
        Client leader = settled();
        long id = found(leader);
        Client invited = settled();
        Client declined = settled();

        assertThat(invite(leader, "gibt-es-nicht-" + uniqueName()).status()).isEqualTo(404);
        ok(invite(leader, invited.name.toUpperCase()));
        ok(invite(leader, declined.name));
        assertThat(invite(leader, declined.name).status()).isEqualTo(409);
        // Eine Einladung kann der Verbund nicht selbst annehmen.
        assertThat(accept(leader, invited).status()).isEqualTo(404);
        assertThat(state(invited).get("allianceRequests").get(0).get("kind").asText()).isEqualTo("INVITATION");

        ok(delete(declined, "/api/v1/alliances/" + id + "/request"));
        assertThat(declined.post("/api/v1/alliances/" + id + "/join", null).status()).isEqualTo(404);
        ok(invited.post("/api/v1/alliances/" + id + "/join", null));

        assertThat(rankOf(invited)).isEqualTo("MEMBER");
        assertThat(invite(leader, invited.name).status()).isEqualTo(409);
    }

    @Test
    void joiningDropsAllOtherRequests() {
        Client first = settled();
        Client second = settled();
        Client third = settled();
        long a = found(first);
        long b = found(second);
        found(third);
        Client player = settled();
        ok(apply(player, a));
        ok(apply(player, b));
        ok(invite(third, player.name));

        ok(accept(first, player));

        assertThat(value("SELECT count(*) FROM alliance_requests WHERE user_id = :id", player.id, Long.class)).isZero();
        assertThat(accept(second, player).status()).isEqualTo(404);
        assertThat(state(second).at("/alliance/requests")).isEmpty();
        assertThat(apply(player, b).status()).isEqualTo(409);
    }

    @Test
    void atMostFiveOpenApplications() {
        List<Long> targets = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            targets.add(found(settled()));
        }
        Client player = settled();
        for (int i = 0; i < 5; i++) {
            ok(apply(player, targets.get(i)));
        }
        assertThat(apply(player, targets.get(5)).status()).isEqualTo(409);

        ok(delete(player, "/api/v1/alliances/" + targets.get(0) + "/request"));
        ok(apply(player, targets.get(5)));
    }

    @Test
    void parallelApplicationsKeepTheLimit() {
        List<Long> targets = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            targets.add(found(settled()));
        }
        Client player = settled();
        for (int round = 0; round < 5; round++) {
            calm();
            db.sql("DELETE FROM alliance_requests WHERE user_id = :id").param("id", player.id).update();

            parallel(8, i -> apply(player, targets.get(i)).status());

            assertThat(value("SELECT count(*) FROM alliance_requests WHERE user_id = :id", player.id, Long.class))
                    .isEqualTo(5);
        }
    }

    @Test
    void aFullAllianceAcceptsNobody() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        long id = allianceOf(leader);
        Client applicant = settled();
        Client invited = settled();
        ok(apply(applicant, id));
        ok(invite(leader, invited.name));
        settings.set("alliance.maxMembers", 2);

        assertThat(accept(leader, applicant).status()).isEqualTo(409);
        assertThat(invited.post("/api/v1/alliances/" + id + "/join", null).status()).isEqualTo(409);
        assertThat(allianceOf(applicant)).isZero();
        assertThat(allianceOf(invited)).isZero();
        assertThat(value("SELECT count(*) FROM alliance_requests WHERE alliance_id = :id", id, Long.class))
                .isEqualTo(2);
    }

    @Test
    void parallelAcceptancesNeverExceedTheLimit() {
        Client leader = settled();
        long id = found(leader);
        List<Client> applicants = List.of(settled(), settled(), settled(), settled());
        applicants.forEach(c -> ok(apply(c, id)));
        settings.set("alliance.maxMembers", 3);

        List<Integer> status = parallel(4, i -> accept(leader, applicants.get(i)).status());

        assertThat(status).containsExactlyInAnyOrder(200, 200, 409, 409);
        assertThat(value("SELECT count(*) FROM alliance_members WHERE alliance_id = :id", id, Long.class))
                .isEqualTo(3);
    }

    @Test
    void eachRankMayDoExactlyItsOwnThings() {
        List<Client> a = alliance(7);
        Client leader = a.get(0);
        long id = allianceOf(leader);
        ok(donate(leader, 1_000_000));
        settings.set("alliance.majorCooldownMinutes", 0);
        Map<String, List<String>> allowed = Map.of(
                "CO_LEADER", List.of("profile", "notice", "invite", "tax", "school", "hospital", "major", "rank"),
                "TRAINING", List.of("school", "major"),
                "FINANCE", List.of("tax", "school", "hospital"),
                "MODERATION", List.of("notice", "invite"),
                "MEMBER", List.of());
        Client actor = a.get(1);
        Client plain = a.get(2);
        for (var entry : allowed.entrySet()) {
            String role = entry.getKey();
            calm();
            ok(rank(leader, actor, role));
            Map<String, Response> results = new java.util.LinkedHashMap<>();
            results.put("profile", put(actor, "/api/v1/alliance/profile",
                    Map.of("name", allianceName(), "tag", tag(), "description", "d", "rules", "r")));
            results.put("notice", put(actor, "/api/v1/alliance/notice", Map.of("text", "Hinweis " + role)));
            results.put("invite", invite(actor, settled().name));
            results.put("tax", tax(actor, 5));
            results.put("school", allianceBuild(actor, "feuerwehrschule"));
            results.put("hospital", allianceBuild(actor, "krankenhaus"));
            Response major = startMajor(actor, "gl-vegetationsbrand");
            results.put("major", major);
            results.put("rank", rank(actor, plain, "MODERATION"));
            results.forEach((action, response) -> {
                if (entry.getValue().contains(action)) {
                    assertThat(response.status()).as("%s %s %s", role, action, response.body()).isBetween(200, 299);
                } else {
                    assertThat(response.status()).as("%s %s %s", role, action, response.body()).isEqualTo(403);
                }
            });
            assertThat(dissolve(actor).status()).as(role).isEqualTo(403);
            if (major.status() == 200) {
                ok(abortMajor(actor, major.body().get("id").asLong()));
            }
            ok(rank(leader, plain, "MEMBER"));
        }
        assertThat(allianceOf(leader)).isEqualTo(id);
    }

    @Test
    void ranksOnlyReachBelowTheOwnRank() {
        List<Client> a = alliance(6);
        Client leader = a.get(0);
        Client co = a.get(1);
        Client otherCo = a.get(2);
        Client moderator = a.get(3);
        Client training = a.get(4);
        Client member = a.get(5);
        ok(rank(leader, co, "CO_LEADER"));
        ok(rank(leader, otherCo, "CO_LEADER"));
        ok(rank(leader, moderator, "MODERATION"));
        ok(rank(leader, training, "TRAINING"));

        assertThat(rank(co, otherCo, "MEMBER").status()).isEqualTo(403);
        assertThat(rank(co, member, "CO_LEADER").status()).isEqualTo(403);
        assertThat(rank(co, member, "LEADER").status()).isEqualTo(403);
        assertThat(rank(co, leader, "MEMBER").status()).isEqualTo(403);
        assertThat(rank(co, co, "MEMBER").status()).isEqualTo(400);
        assertThat(rank(leader, leader, "MEMBER").status()).isEqualTo(400);
        assertThat(rank(leader, member, "KAISER").status()).isEqualTo(400);
        assertThat(kick(co, otherCo).status()).isEqualTo(403);
        assertThat(kick(co, leader).status()).isEqualTo(403);
        assertThat(kick(moderator, training).status()).isEqualTo(403);
        assertThat(kick(training, member).status()).isEqualTo(403);
        assertThat(kick(member, moderator).status()).isEqualTo(403);
        ok(rank(co, training, "FINANCE"));
        ok(kick(moderator, member));
        assertThat(rankOf(member)).isEqualTo("-");
        ok(kick(co, moderator));
        ok(leave(co));
    }

    @Test
    void leadershipIsHandedOverAndTheLeaderCannotLeave() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client next = a.get(1);
        assertThat(leave(leader).status()).isEqualTo(409);

        Response response = rank(leader, next, "LEADER");

        ok(response);
        assertThat(response.body().at("/rank/name").asText()).isEqualTo("Co-Leitung");
        assertThat(rankOf(next)).isEqualTo("LEADER");
        assertThat(dissolve(leader).status()).isEqualTo(403);
        ok(leave(leader));
        assertThat(state(leader).has("alliance")).isFalse();
        ok(dissolve(next));
    }

    @Test
    void dissolvingRemovesEverything() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        long id = allianceOf(leader);
        allianceBuilding(leader, "krankenhaus");
        ok(say(leader, "Hallo", null));
        Client applicant = settled();
        ok(apply(applicant, id));

        ok(dissolve(leader));

        for (String table : List.of("alliance_members", "alliance_requests", "alliance_transactions", "buildings",
                "chat_messages")) {
            assertThat(value("SELECT count(*) FROM " + table + " WHERE alliance_id = :id", id, Long.class))
                    .as(table).isZero();
        }
        assertThat(state(a.get(1)).has("alliance")).isFalse();
        assertThat(state(applicant).get("allianceRequests")).isEmpty();
        assertThat(apply(applicant, id).status()).isEqualTo(404);
    }

    @Test
    void outsidersCanNeitherSeeNorChangeAnAlliance() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long id = allianceOf(leader);
        long hospital = allianceBuilding(leader, "krankenhaus");
        Client applicant = settled();
        ok(apply(applicant, id));
        ok(say(leader, "geheim", null));
        long message = lastMessage(leader);
        long treasury = treasury(id);

        Client outsider = settled();
        assertThat(outsider.get("/api/v1/alliance").status()).isEqualTo(404);
        assertThat(outsider.get("/api/v1/alliance/transactions").status()).isEqualTo(409);
        for (Response response : List.of(dissolve(outsider), tax(outsider, 1), donate(outsider, 1),
                invite(outsider, applicant.name), accept(outsider, applicant), kick(outsider, member),
                rank(outsider, member, "MODERATION"), say(outsider, "x", null),
                allianceBuild(outsider, "krankenhaus"), allianceExtend(outsider, hospital, "kardiologie"),
                put(outsider, "/api/v1/alliance/notice", Map.of("text", "x")),
                delete(outsider, "/api/v1/chat/" + message))) {
            assertThat(response.status()).as("%s", response.body()).isEqualTo(409);
        }

        // Die Leitung eines anderen Verbunds hat hier ebenfalls nichts zu sagen.
        Client foreign = settled();
        found(foreign);
        assertThat(accept(foreign, applicant).status()).isEqualTo(404);
        assertThat(kick(foreign, member).status()).isEqualTo(404);
        assertThat(rank(foreign, member, "MODERATION").status()).isEqualTo(404);
        assertThat(allianceExtend(foreign, hospital, "kardiologie").status()).isEqualTo(404);
        assertThat(delete(foreign, "/api/v1/chat/" + message).status()).isEqualTo(404);
        assertThat(foreign.post("/api/v1/chat/" + message + "/report", null).status()).isEqualTo(404);
        assertThat(say(foreign, "x", member.id).status()).isEqualTo(404);
        ok(delete(foreign, "/api/v1/alliance/requests/" + applicant.id));
        assertThat(foreign.get("/api/v1/alliance/transactions").body()).isEmpty();
        assertThat(stateIds(foreign, "buildings")).doesNotContain(hospital);
        assertThat(state(foreign).at("/alliance/requests")).isEmpty();

        assertThat(rankOf(member)).isEqualTo("MEMBER");
        assertThat(treasury(id)).isEqualTo(treasury);
        assertThat(state(leader).at("/alliance/requests")).hasSize(1);
        assertThat(chatTexts(member)).containsExactly("geheim");
    }

    @Test
    void donationsFillTheTreasuryAndAppearInTheStatement() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long id = allianceOf(leader);
        long before = credits(member);

        Response response = donate(member, 5000);

        ok(response);
        assertThat(response.body().get("treasury").asLong()).isEqualTo(5000);
        assertThat(credits(member)).isEqualTo(before - 5000);
        JsonNode statement = leader.get("/api/v1/alliance/transactions").body();
        assertThat(statement).hasSize(1);
        assertThat(statement.get(0).get("member").asText()).isEqualTo(member.name);
        assertThat(statement.get(0).get("amount").asLong()).isEqualTo(5000);
        assertThat(leader.get("/api/v1/alliance/transactions?before=" + statement.get(0).get("id").asLong()).body())
                .isEmpty();
        for (long amount : new long[] {0, -5, 1_000_000_001}) {
            assertThat(donate(member, amount).status()).isEqualTo(400);
        }
        assertThat(donate(member, credits(member) + 1).status()).isEqualTo(409);
        assertThat(treasury(id)).isEqualTo(5000);
    }

    @Test
    void taxIsDeductedFromMissionRewardsAndCollectedPerDay() {
        List<Client> a = alliance(2);
        Client member = a.get(1);
        long id = allianceOf(member);
        assertThat(tax(a.get(0), 51).status()).isEqualTo(400);
        assertThat(tax(a.get(0), -1).status()).isEqualTo(400);
        ok(tax(a.get(0), 10));
        long vehicle = vehicle(member, home(member));
        long before = credits(member);

        for (int i = 0; i < 2; i++) {
            long mission = mission(member, 1, 1005);
            ok(member.alarm(mission, vehicle));
            eventually().until(() -> missionState(mission).equals("DONE"));
            if (i == 0) {
                ok(donate(a.get(0), 1));
            }
        }

        // Abgerundet: 100 von 1005. Dazu 500 für den ersten Aufstieg.
        assertThat(credits(member)).isEqualTo(before + 2 * 905 + 500);
        assertThat(treasury(id)).isEqualTo(201);
        JsonNode statement = member.get("/api/v1/alliance/transactions").body();
        // Die Zeile des Tages wächst und steht nach jeder Einnahme wieder oben.
        assertThat(statement).hasSize(2);
        assertThat(statement.get(0).get("taxDay").asText()).isNotEmpty();
        assertThat(statement.get(0).get("amount").asLong()).isEqualTo(200);
    }

    @Test
    void parallelDonationsAndSpendingKeepTheSumsRight() {
        List<Client> a = alliance(4);
        Client leader = a.get(0);
        long id = allianceOf(leader);

        List<Integer> donations = parallel(12, i -> donate(a.get(i % 4), 1000 + i).status());

        assertThat(donations).containsOnly(200);
        assertThat(treasury(id)).isEqualTo(12_000 + 66);
        assertThat(bookedSum(id)).isEqualTo(treasury(id));

        // Die Kasse reicht für genau eines der beiden Krankenhäuser.
        ok(donate(leader, 100_000 - treasury(id)));
        List<Integer> builds = parallel(2, i -> allianceBuild(leader, "krankenhaus").status());

        assertThat(builds).containsExactlyInAnyOrder(200, 409);
        assertThat(treasury(id)).isEqualTo(10_000);
        assertThat(bookedSum(id)).isEqualTo(10_000);
        assertThat(value("SELECT count(*) FROM buildings WHERE alliance_id = :id", id, Long.class)).isEqualTo(1);
    }

    @Test
    void parallelRewardsAndDonationsDoNotBlockEachOther() {
        List<Client> a = alliance(3);
        Client leader = a.get(0);
        long id = allianceOf(leader);
        ok(tax(leader, 50));
        List<Long> missionIds = new ArrayList<>();
        travelMillis = 300;
        for (Client client : a) {
            long vehicle = vehicle(client, home(client));
            long mission = mission(client, 1, 1000);
            missionIds.add(mission);
            ok(client.alarm(mission, vehicle));
        }

        for (int i = 0; i < 10; i++) {
            assertThat(parallel(3, n -> donate(a.get(n), 10).status())).containsOnly(200);
        }

        missionIds.forEach(m -> eventually().until(() -> missionState(m).equals("DONE")));
        assertThat(treasury(id)).isEqualTo(3 * 500 + 300);
        assertThat(bookedSum(id)).isEqualTo(treasury(id));
    }

    @Test
    void stateContainsTheAlliancePart() {
        List<Client> a = alliance(2);
        ok(say(a.get(0), "Willkommen", null));

        JsonNode state = state(a.get(1));

        assertThat(state.at("/alliance/members")).hasSize(2);
        assertThat(state.at("/alliance/rank/kind").asText()).isEqualTo("MEMBER");
        assertThat(state.at("/alliance/rights")).isEmpty();
        assertThat(state.get("allianceVehicles")).isEmpty();
        assertThat(state.get("chat")).hasSize(1);
        assertThat(state.at("/world/majorTemplates")).hasSize(76);
        assertThat(state.at("/world/majorTemplates/0/requirements")).isNotEmpty();
        assertThat(state.at("/world/limits/foundingCost").asLong()).isEqualTo(25_000);
        assertThat(state.at("/world/limits/maxMembers").asInt()).isEqualTo(50);
        assertThat(state.at("/world/limits/ownerShare").asDouble()).isEqualTo(0.5);

        JsonNode alone = state(settled());
        assertThat(alone.has("alliance")).isFalse();
        assertThat(alone.get("chat")).isEmpty();
        assertThat(alone.get("allianceRadio")).isEmpty();
    }

    /** Der angeklickte Ort zählt nicht: Im Chemiepark Marl brennt es in Marl. */
    @Test
    void someMajorMissionsAlwaysHappenAtTheSamePlace() {
        List<Client> members = alliance(2);
        JsonNode template = null;
        for (JsonNode t : state(members.get(0)).at("/world/majorTemplates")) {
            template = t.get("key").asText().equals("gl-marl-brand") ? t : template;
        }
        assertThat(template.at("/site/name").asText()).isEqualTo("Chemiepark Marl");

        routing.snaps = p -> java.util.Optional.of(new de.leitstellelive.routing.RoutingClient.SnappedPoint(p.lat(), p.lon(), "Werkstraße", 5));
        routing.matrices = (from, to) -> from.stream().map(p -> new de.leitstellelive.routing.RoutingClient.TravelTime(1000, 130_000)).toList();

        Response started = startMajor(members.get(0), "gl-marl-brand");

        ok(started);
        JsonNode mission = missionView(members.get(1), started.body().get("id").asLong());
        assertThat(mission.get("address").asText()).contains("Chemiepark Marl");
        assertThat(mission.at("/position/lat").asDouble(mission.path("lat").asDouble())).isBetween(51.66, 51.71);
    }

    @Test
    void whoIsMutedWritesNowhereInTheAlliance() {
        Client leader = settled();
        long alliance = found(leader);
        Client applicant = settled();
        db.sql("UPDATE users SET muted_until = now() + interval '1 day' WHERE id IN (:ids)").param("ids", java.util.List.of(leader.id, applicant.id)).update();
        assertThat(leader.send("PUT", "/api/v1/alliance/notice", Map.of("text", "Hallo"), true).status()).isEqualTo(403);
        assertThat(found(applicant, allianceName(), tag()).status()).isEqualTo(403);
        assertThat(applicant.post("/api/v1/alliances/" + alliance + "/application", Map.of("text", "Nehmt mich")).status()).isEqualTo(403);
        ok(applicant.post("/api/v1/alliances/" + alliance + "/application", Map.of("text", "")));
    }
}
