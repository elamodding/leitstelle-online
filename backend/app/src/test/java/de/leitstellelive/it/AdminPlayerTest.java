package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.admin.UpdateFinish;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.users.Role;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Spieler verwalten: Geld, Konto, Gebäude, Fahrzeuge, Personal, Massenaktionen. */
class AdminPlayerTest extends AdminFixtures {

    @Autowired
    private UpdateFinish updates;

    private Response money(Client admin, Client player, String mode, long amount) {
        return admin.post(ADMIN + "/players/" + player.id + "/money",
                Map.of("mode", mode, "amount", amount, "reason", "Ausgleich"));
    }

    @Test
    void moneyNeedsAReasonAndShowsUpInTheStatement() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        long before = credits(player);
        ok(money(admin, player, "ADD", 1000));
        ok(money(admin, player, "SUBTRACT", 400));
        assertThat(credits(player)).isEqualTo(before + 600);
        ok(money(admin, player, "SET", 77));
        assertThat(credits(player)).isEqualTo(77);
        assertThat(money(admin, player, "SUBTRACT", 78).status()).isEqualTo(409);
        assertThat(admin.post(ADMIN + "/players/" + player.id + "/money", Map.of("mode", "ADD",
                "amount", 1, "reason", " ")).status()).isEqualTo(400);

        JsonNode detail = detail(admin, player);
        assertThat(detail.at("/transactions/0/reason").asText()).isEqualTo("Admin-Buchung: Ausgleich");
        JsonNode entry = audit(admin, "player", player.id).get(0);
        assertThat(entry.get("before").asLong()).isEqualTo(before + 600);
        assertThat(entry.get("after").asLong()).isEqualTo(77);
        assertThat(entry.get("reason").asText()).isEqualTo("Ausgleich");
    }

    @Test
    void searchFindsNameMailNumberAndAddress() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        for (String query : List.of(player.name.toUpperCase(), player.name + "@example", "" + player.id)) {
            Response found = admin.get(ADMIN + "/players?q=" + query);
            assertThat(found.body()).as(query).anyMatch(p -> p.get("id").asLong() == player.id);
        }
        assertThat(admin.get(ADMIN + "/players?q=127.0.0.1").body()).isNotEmpty();
        assertThat(detail(admin, player).get("related")).isNotEmpty();
    }

    @Test
    void theListTellsHowManyPlayersEachChoiceFinds() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        JsonNode counts = admin.get(ADMIN + "/players/counts?q=" + player.name).body();
        assertThat(counts.get("ALL").asLong()).isEqualTo(1);
        assertThat(counts.get("EMPTY").asLong()).isEqualTo(1);
        assertThat(counts.get("BANNED").asLong()).isZero();
        assertThat(admin.get(ADMIN + "/players?filter=NEW&q=" + player.name).body()).hasSize(1);
        assertThat(detail(admin, player).get("online").asBoolean()).isFalse();
        assertThat(player.get(ADMIN + "/players/counts").status()).isEqualTo(404);
    }

    @Test
    void bookingsCanBeFilteredAndAddedUp() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        String path = ADMIN + "/players/" + player.id;
        ok(admin.post(path + "/money", Map.of("mode", "ADD", "amount", 700, "reason", "Glückwunsch")));
        ok(admin.post(path + "/money", Map.of("mode", "SUBTRACT", "amount", 300, "reason", "Korrektur")));
        assertThat(admin.get(path + "/transactions?sign=-1").body()).hasSize(1).first()
                .satisfies(t -> assertThat(t.get("amount").asLong()).isEqualTo(-300));
        assertThat(admin.get(path + "/transactions?q=wunsch").body()).hasSize(1);
        assertThat(admin.get(path + "/transactions?sign=-1&q=wunsch").body()).isEmpty();
        JsonNode balance = admin.get(path + "/balance").body();
        assertThat(balance.at("/spans/0/days").asInt()).isEqualTo(1);
        assertThat(balance.at("/spans/0/expense").asLong()).isEqualTo(300);
        assertThat(balance.at("/spans/2/income").asLong()).isGreaterThanOrEqualTo(700);
        assertThat(balance.get("parts")).anySatisfy(p -> {
            assertThat(p.get("count").asInt()).isEqualTo(2);
            assertThat(p.get("income").asLong()).isEqualTo(700);
        });
    }

    @Test
    void newPasswordWorksOnceShown() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        String password = admin.post(ADMIN + "/players/" + player.id + "/password", null).body().get("password").asText();
        assertThat(player.get("/api/v1/state").status()).isEqualTo(401);
        ok(player.post("/api/v1/auth/login", Map.of("login", player.name, "password", password)));
        assertThat(audit(admin, "player", player.id).toString()).doesNotContain(password);

        ok(put(admin, ADMIN + "/players/" + player.id + "/login",
                Map.of("name", player.name + "neu", "email", player.name + "neu@example.org")));
        assertThat(put(admin, ADMIN + "/players/" + player.id + "/login",
                Map.of("name", admin.name, "email", "a@example.org")).status()).isEqualTo(409);
    }

    @Test
    void messagesReachTheInbox() {
        Client admin = admin(Role.MODERATOR);
        Client player = player();
        ok(admin.post(ADMIN + "/players/" + player.id + "/messages", Map.of("title", "Hallo", "text", "Willkommen")));
        assertThat(state(player).get("inboxUnread").asInt()).isEqualTo(1);
        JsonNode message = player.get("/api/v1/inbox").body().get(0);
        assertThat(message.get("text").asText()).isEqualTo("Willkommen");
        ok(player.post("/api/v1/inbox/read", null));
        assertThat(state(player).get("inboxUnread").asInt()).isZero();
        ok(delete(player, "/api/v1/inbox/" + message.get("id").asLong()));
        assertThat(player.get("/api/v1/inbox").body()).isEmpty();
    }

    @Test
    void buildingsCanBeCreatedChangedMovedAndDeleted() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        long before = credits(player);
        Response built = admin.post(ADMIN + "/buildings", Map.of("userId", player.id, "type", "krankenhaus",
                "name", "Klinik", "lat", BERLIN.lat(), "lon", BERLIN.lon()));
        ok(built);
        long hospital = built.body().get("id").asLong();
        assertThat(credits(player)).isEqualTo(before);

        String extension = catalog.buildingTypes().stream().filter(t -> t.key().equals("krankenhaus")).findFirst()
                .orElseThrow().extensions().get(0).key();
        ok(put(admin, ADMIN + "/buildings/" + hospital,
                Map.of("name", "Uniklinik", "level", 3, "extensions", List.of(extension))));
        assertThat(put(admin, ADMIN + "/buildings/" + hospital,
                Map.of("name", "Uniklinik", "level", 3, "extensions", List.of("gibt-es-nicht"))).status()).isEqualTo(400);
        ok(put(admin, ADMIN + "/buildings/" + hospital + "/position", Map.of("lat", SCENE.lat(), "lon", SCENE.lon())));
        JsonNode building = detail(admin, player).at("/buildings/0");
        assertThat(building.get("name").asText()).isEqualTo("Uniklinik");
        assertThat(building.get("extensions").get(0).asText()).isEqualTo(extension);
        assertThat(building.get("lat").asDouble()).isCloseTo(SCENE.lat(), org.assertj.core.data.Offset.offset(1e-6));

        ok(delete(admin, ADMIN + "/buildings/" + hospital));
        assertThat(detail(admin, player).get("buildings")).isEmpty();
        assertThat(audit(admin, "player", player.id)).hasSize(4);
    }

    @Test
    void vehiclesCanBeAddedMovedAndRemoved() {
        Client admin = admin(Role.ADMIN);
        Client player = rich();
        long first = station(player);
        long second = station(player, SCENE);
        Response added = admin.post(ADMIN + "/vehicles", Map.of("buildingId", first, "type", "lf-20"));
        ok(added);
        long vehicle = added.body().get("id").asLong();
        ok(put(admin, ADMIN + "/vehicles/" + vehicle + "/callsign", Map.of("callsign", "Florian Test 1")));
        ok(put(admin, ADMIN + "/vehicles/" + vehicle + "/station", Map.of("buildingId", second)));
        JsonNode seen = detail(admin, player).at("/vehicles/0");
        assertThat(seen.get("callsign").asText()).isEqualTo("Florian Test 1");
        assertThat(seen.get("buildingId").asLong()).isEqualTo(second);
        assertThat(delete(admin, ADMIN + "/vehicles/" + vehicle).status()).as("unterwegs").isEqualTo(409);
        ok(admin.post(ADMIN + "/vehicles/" + vehicle + "/reset", null));
        ok(delete(admin, ADMIN + "/vehicles/" + vehicle));
        assertThat(detail(admin, player).get("vehicles")).isEmpty();
    }

    @Test
    void personnelGetsHiredTrainedAndCoursesFinish() {
        Client admin = admin(Role.ADMIN);
        Client player = rich();
        long station = station(player);
        int before = detail(admin, player).get("personnel").size();
        ok(admin.post(ADMIN + "/personnel", Map.of("buildingId", station, "count", 3, "trainings",
                List.of("zugfuehrer"))));
        assertThat(detail(admin, player).get("personnel")).hasSize(before + 3);
        assertThat(admin.post(ADMIN + "/personnel", Map.of("buildingId", station, "count", 3, "trainings",
                List.of("diensthund"))).status()).isEqualTo(400);

        Response taught = admin.post(ADMIN + "/players/" + player.id + "/trainings", Map.of("trainings", List.of("zugfuehrer", "agt")));
        assertThat(taught.body().get("count").asInt()).isGreaterThanOrEqualTo(before);
        assertThat(detail(admin, player).get("personnel"))
                .allMatch(p -> p.get("trainings").toString().contains("zugfuehrer") && p.get("trainings").toString().contains("agt"));
        assertThat(admin.post(ADMIN + "/players/" + player.id + "/trainings", Map.of("trainings", List.of())).status()).isEqualTo(400);
        long someone = detail(admin, player).at("/personnel/0/id").asLong();
        assertThat(admin.post(ADMIN + "/players/" + player.id + "/trainings", Map.of("trainings", List.of("gefahrgut", "zugfuehrer"), "ids", List.of(someone)))
                .body().get("count").asInt()).isEqualTo(1);

        long school = building(player, "feuerwehrschule", "Schule");
        List<Long> two = db.sql("SELECT id FROM personnel WHERE building_id = :id AND NOT trainings_json @> '[\"gefahrgut\"]' ORDER BY id LIMIT 2")
                .param("id", station).query(Long.class).list();
        ok(course(player, school, "gefahrgut", two));
        assertThat(admin.post(ADMIN + "/players/" + player.id + "/courses/finish", null).body().get("count").asInt())
                .isEqualTo(1);
        assertThat(db.sql("SELECT count(*) FROM personnel WHERE id IN (:ids) AND trainings_json @> '[\"gefahrgut\"]'")
                .param("ids", two).query(Long.class).single()).isEqualTo(2);
    }

    @Test
    void majorMissionsSurviveTheAccountOfTheirStarter() {
        Client admin = admin(Role.ADMIN);
        List<Client> group = alliance(3);
        Client leader = group.get(0);
        Client starter = group.get(1);
        Client helper = group.get(2);
        ok(rank(leader, starter, "CO_LEADER"));
        Response started = startMajor(starter, catalog.majorTemplates().get(0).key());
        ok(started);
        long mission = started.body().get("id").asLong();
        long vehicle = vehicle(helper, home(helper));
        travelMillis = 60_000;
        ok(helper.alarm(mission, vehicle));

        ok(delete(admin, ADMIN + "/players/" + starter.id));

        assertThat(missionState(mission)).isEqualTo("OPEN");
        assertThat(value("SELECT user_id FROM missions WHERE id = :id", mission, Long.class)).isEqualTo(leader.id);
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", vehicle, Long.class))
                .isEqualTo(mission);
    }

    @Test
    void accountsStayWhileTheyTransportForOthers() {
        Client admin = admin(Role.ADMIN);
        List<Client> group = alliance(2);
        Client owner = group.get(0);
        Client helper = group.get(1);
        vehicle(owner, building(owner, "rettungswache", "Rettung"), "rtw");
        long hospital = building(owner, "krankenhaus", "Klinik");
        long rtw = vehicle(helper, building(helper, "rettungswache", "Rettung"), "rtw");
        long mission = mission(owner, "[]", 1, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        ok(share(owner, mission));
        travelMillis = 100;
        ok(helper.alarm(mission, rtw));
        awaitStatus(rtw, 5);
        travelMillis = 3_000;
        ok(depart(helper, rtw, hospital));

        assertThat(delete(admin, ADMIN + "/players/" + helper.id).status()).isEqualTo(409);
        eventually().until(() -> state(mission).equals("ADMITTED"));
        ok(delete(admin, ADMIN + "/players/" + helper.id));
    }

    @Test
    void whispersStayPrivateInTheReadOnlyView() {
        Client admin = admin(Role.SUPPORT);
        List<Client> group = alliance(2);
        ok(say(group.get(0), "für alle", null));
        ok(say(group.get(0), "nur für dich", group.get(1).id));
        String chat = admin.get(ADMIN + "/players/" + group.get(1).id + "/state").body().get("chat").toString();
        assertThat(chat).contains("für alle").doesNotContain("nur für dich");
        assertThat(chatTexts(group.get(1))).contains("nur für dich");
    }

    @Test
    void outdatedRestrictionsAreRejected() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        String path = ADMIN + "/players/" + player.id + "/account";
        Map<String, Object> shown = Map.of("notes", "");
        ok(put(admin, path, Map.of("notes", "", "mutedUntil", "2099-01-01T00:00:00Z", "before", shown)));
        assertThat(put(admin, path, Map.of("notes", "Notiz", "before", shown)).status()).isEqualTo(409);
        assertThat(detail(admin, player).at("/account/mutedUntil").asText()).startsWith("2099");
        ok(put(admin, path, Map.of("notes", "Notiz", "before",
                Map.of("notes", "", "mutedUntil", "2099-01-01T00:00:00Z"))));
    }

    @Test
    void nobodyLiftsTheirOwnMute() {
        Client admin = admin(Role.ADMIN);
        String path = ADMIN + "/players/" + admin.id + "/account";
        db.sql("UPDATE users SET muted_until = '2099-01-01T00:00:00Z' WHERE id = :id").param("id", admin.id).update();

        assertThat(put(admin, path, Map.of("notes", "")).status()).isEqualTo(409);
        ok(put(admin, path, Map.of("notes", "Notiz", "mutedUntil", "2099-01-01T00:00:00Z")));
    }

    @Test
    void deletingAnAccountRemovesEverythingPersonal() {
        Client admin = admin(Role.ADMIN);
        List<Client> group = alliance(2);
        Client member = group.get(1);
        long vehicle = vehicle(member, home(member));
        long mission = mission(member, 300, 100);
        travelMillis = 60_000;
        ok(member.alarm(mission, vehicle));
        ok(money(admin, member, "ADD", 1));
        assertThat(delete(admin, ADMIN + "/players/" + group.get(0).id).status()).as("Leitung mit Mitgliedern")
                .isEqualTo(409);
        db.sql("INSERT INTO admin_audit_log (admin_name, action, target_type, target_id, after_json) VALUES ('Test', 'Creator-Code angelegt', 'creator', '1', "
                + "jsonb_build_object('userId', :id::bigint, 'owner', :name::text))").param("id", member.id).param("name", member.name).update();
        ok(delete(admin, ADMIN + "/players/" + member.id));
        assertThat(admin.get(ADMIN + "/players/" + member.id).status()).isEqualTo(404);
        assertThat(member.get("/api/v1/state").status()).isEqualTo(401);
        assertThat(audit(admin, "player", member.id).toString()).doesNotContain(member.name);
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE after_json ->> 'owner' = :name").param("name", member.name).query(Long.class).single()).isZero();

        // Als einziges Mitglied geht der Verbund mit unter.
        long alliance = allianceOf(group.get(0));
        ok(delete(admin, ADMIN + "/players/" + group.get(0).id));
        assertThat(db.sql("SELECT count(*) FROM alliances WHERE id = :id").param("id", alliance).query(Long.class)
                .single()).isZero();
        assertThat(delete(admin, ADMIN + "/players/" + admin.id).status()).isEqualTo(409);
    }

    @Test
    void bulkActionsReachEveryMemberOnce() {
        Client admin = admin(Role.ADMIN);
        List<Client> group = alliance(2);
        long alliance = allianceOf(group.get(0));
        List<Long> before = group.stream().map(this::credits).toList();
        assertThat(admin.get(ADMIN + "/bulk/count?allianceId=" + alliance).body().get("count").asInt()).isEqualTo(2);
        ok(admin.post(ADMIN + "/bulk", Map.of("action", "CREDITS", "allianceId", alliance, "amount", 10_000,
                "text", "Weihnachtsgeschenk")));
        ok(admin.post(ADMIN + "/bulk", Map.of("action", "TRAINING", "allianceId", alliance, "training", "zugfuehrer",
                "text", "Geschenk")));
        ok(admin.post(ADMIN + "/bulk", Map.of("action", "MESSAGE", "allianceId", alliance, "title", "Hallo",
                "text", "Frohes Fest")));
        eventually().untilAsserted(() -> {
            JsonNode latest = admin.get(ADMIN + "/bulk").body();
            for (int i = 0; i < 3; i++) {
                assertThat(latest.get(i).get("done").asInt()).isEqualTo(2);
                assertThat(latest.get(i).has("finishedAt")).isTrue();
            }
        });
        assertThat(group.stream().map(this::credits).toList())
                .isEqualTo(before.stream().map(c -> c + 10_000).toList());
        assertThat(state(group.get(1)).get("inboxUnread").asInt()).isEqualTo(1);
        assertThat(admin.post(ADMIN + "/bulk", Map.of("action", "CREDITS", "amount", -5, "text", "x")).status())
                .isEqualTo(400);
    }

    @Test
    void allVehiclesOfChosenPlayersStandReadyAgain() {
        Client admin = admin(Role.ADMIN);
        Client player = settled();
        Client other = settled();
        long station = home(player);
        long driving = vehicle(player, station);
        long resting = vehicle(player, station);
        long foreign = vehicle(other, home(other));
        long id = mission(player, 300, 1000);
        travelMillis = 60_000;
        ok(player.alarm(id, driving));
        ok(other.alarm(mission(other, 300, 1000), foreign));
        awaitStatus(driving, 3);
        awaitStatus(foreign, 3);
        db.sql("UPDATE vehicles SET out_of_service = true, status = 6 WHERE id = :id").param("id", resting).update();
        String count = ADMIN + "/bulk/count?action=VEHICLES";
        assertThat(admin.get(count + "&userIds=" + player.id).body().get("count").asInt()).isEqualTo(1);
        assertThat(admin.get(count + "&userIds=" + player.id + "," + other.id).body().get("count").asInt()).isEqualTo(2);
        assertThat(admin.post(ADMIN + "/bulk", Map.of("action", "VEHICLES", "amount", 0, "text", "x", "userIds", List.of())).status()).isEqualTo(400);
        assertThat(admin.post(ADMIN + "/bulk", Map.of("action", "VEHICLES", "amount", 0, "text", "x", "allianceId", 1, "userIds", List.of(player.id))).status()).isEqualTo(400);
        assertThat(player.post(ADMIN + "/bulk", Map.of("action", "VEHICLES", "amount", 0, "text", "x")).status()).isIn(401, 403, 404);

        ok(admin.post(ADMIN + "/bulk", Map.of("action", "VEHICLES", "amount", 0, "text", "Störung", "userIds", List.of(player.id))));
        eventually().untilAsserted(() -> {
            JsonNode run = admin.get(ADMIN + "/bulk").body().get(0);
            assertThat(run.get("request").get("userIds")).hasSize(1);
            assertThat(run.has("finishedAt")).isTrue();
            assertThat(run.get("done").asInt()).isEqualTo(1);
            assertThat(run.get("skipped").asInt()).isZero();
        });
        assertThat(status(driving)).isEqualTo(2);
        assertThat(missionView(player, id).get("vehicleIds")).as("der Einsatz bleibt offen").isEmpty();
        assertThat(status(resting)).as("vom Spieler außer Dienst").isEqualTo(6);
        assertThat(status(foreign)).as("anderer Spieler").isEqualTo(3);
        ok(player.alarm(id, driving));
    }

    @Test
    void openMissionsEndTogetherWithOrWithoutReward() {
        Client admin = admin(Role.ADMIN);
        List<Client> group = alliance(2);
        long alliance = allianceOf(group.get(0));
        Client outsider = player();
        group.forEach(member -> mission(member, 300, 1000));
        mission(group.get(0), 300, 1000);
        long foreign = mission(outsider, 300, 1000);
        List<Long> before = group.stream().map(this::credits).toList();
        String count = ADMIN + "/bulk/count?action=MISSIONS";
        assertThat(admin.get(count + "&allianceId=" + alliance).body().get("count").asInt()).isEqualTo(3);
        assertThat(admin.post(ADMIN + "/bulk", Map.of("action", "MISSIONS", "allianceId", alliance, "amount", 0, "text", "Störung")).status())
                .as("ohne Wahl der Belohnung").isEqualTo(400);

        assertThat(admin.get(count + "&userIds=" + group.get(0).id).body().get("count").asInt()).as("nur dieser Spieler").isEqualTo(2);
        endMissions(admin, Map.of("action", "MISSIONS", "allianceId", alliance, "amount", 0, "text", "Störung", "reward", true), 3);
        assertThat(openMissions(alliance)).isZero();
        // 500 davon für den ersten Aufstieg.
        assertThat(credits(group.get(0))).isEqualTo(before.get(0) + 2500);
        assertThat(credits(group.get(1))).isEqualTo(before.get(1) + 1500);
        assertThat(db.sql("SELECT state FROM missions WHERE id = :id").param("id", foreign).query(String.class).single()).isEqualTo("OPEN");
        assertThat(admin.post(ADMIN + "/bulk", Map.of("action", "MISSIONS", "allianceId", alliance, "amount", 0, "text", "x", "reward", true))
                .status()).as("nichts offen").isEqualTo(409);

        // Eine Großlage gehört ihrem Verbund und eine globale niemandem, auch wenn ein Mitglied sie gestartet hat.
        long world = mission(group.get(0), 300, 1000);
        db.sql("UPDATE missions SET major = true WHERE id = :id").param("id", world).update();
        assertThat(admin.get(count + "&allianceId=" + alliance).body().get("count").asInt()).isZero();
        db.sql("UPDATE missions SET alliance_id = :alliance WHERE id = :id").param("alliance", alliance).param("id", world).update();
        assertThat(admin.get(count + "&allianceId=" + alliance).body().get("count").asInt()).as("Großlage des Verbunds").isEqualTo(1);
        db.sql("DELETE FROM missions WHERE id = :id").param("id", world).update();

        mission(group.get(1), 300, 1000);
        endMissions(admin, Map.of("action", "MISSIONS", "allianceId", alliance, "amount", 0, "text", "Störung", "reward", false), 1);
        assertThat(openMissions(alliance)).isZero();
        assertThat(credits(group.get(1))).isEqualTo(before.get(1) + 1500);
    }

    @Test
    void anUpdateEndsAllMissionsOnceAndPaysThoseInProgress() {
        db.sql("UPDATE missions SET state = 'EXPIRED' WHERE state = 'OPEN'").update();
        Client player = settled();
        long truck = vehicle(player, value("SELECT id FROM buildings WHERE user_id = :id", player.id, Long.class));
        long before = credits(player);
        long first = mission(player, 300, 1000);
        db.sql("UPDATE vehicles SET status = 4, current_mission_id = :mission WHERE id = :id").param("mission", first).param("id", truck).update();
        db.sql("UPDATE missions SET work_remaining_ms = 0 WHERE id = :id").param("id", first).update();
        long ignored = mission(player, 300, 1000);
        updates.run("99.0.0");
        eventually().untilAsserted(() -> assertThat(value("SELECT state FROM missions WHERE id = :id", first, String.class)).isEqualTo("DONE"));
        eventually().untilAsserted(() -> assertThat(value("SELECT state FROM missions WHERE id = :id", ignored, String.class)).isEqualTo("EXPIRED"));
        // 500 für den ersten Aufstieg.
        assertThat(credits(player)).as("nur der begonnene Einsatz").isEqualTo(before + 1500);

        long second = mission(player, 300, 1000);
        updates.run("99.0.0");
        assertThat(value("SELECT count(*) FROM bulk_actions WHERE finished_at IS NULL AND id > :id", 0, Long.class)).as("Neustart ohne Update").isZero();
        settings.set("updates.finishMissions", false);
        try {
            updates.run("99.0.1");
        } finally {
            settings.set("updates.finishMissions", true);
        }
        updates.run("99.0.1");
        assertThat(value("SELECT count(*) FROM bulk_actions WHERE finished_at IS NULL AND id > :id", 0, Long.class)).as("abgeschaltet").isZero();
        assertThat(value("SELECT state FROM missions WHERE id = :id", second, String.class)).isEqualTo("OPEN");
    }

    @Test
    void anUpdateKeepsMajorAndGlobalMissionsButEndsTheRest() {
        db.sql("UPDATE missions SET state = 'EXPIRED' WHERE state = 'OPEN'").update();
        List<Client> group = alliance(2);
        Client player = group.get(0);
        long alliance = value("SELECT alliance_id FROM alliance_members WHERE user_id = :id", player.id, Long.class);
        long truck = vehicle(player, value("SELECT id FROM buildings WHERE user_id = :id LIMIT 1", player.id, Long.class));
        long event = db.sql("INSERT INTO alliance_events (alliance_id, name, lat, lon, radius, started_at, ends_at) "
                + "VALUES (:id, 'Fest', 52.5, 13.4, 5000, now(), now() + interval '1 hour') RETURNING id").param("id", alliance).query(Long.class).single();
        long major = mission(player, 300, 1000);
        db.sql("UPDATE missions SET major = true, alliance_id = :alliance WHERE id = :id").param("alliance", alliance).param("id", major).update();
        db.sql("UPDATE vehicles SET status = 4, current_mission_id = :mission WHERE id = :id").param("mission", major).param("id", truck).update();
        long world = mission(player, 300, 1000);
        db.sql("UPDATE missions SET major = true WHERE id = :id").param("id", world).update();
        long shared = mission(player, 300, 1000);
        db.sql("UPDATE missions SET alliance_id = :alliance WHERE id = :id").param("alliance", alliance).param("id", shared).update();
        long festival = mission(player, 300, 1000);
        db.sql("UPDATE missions SET major = true, alliance_id = :alliance, alliance_event_id = :event WHERE id = :id")
                .param("alliance", alliance).param("event", event).param("id", festival).update();
        long own = mission(player, 300, 1000);

        updates.run("98.0.0");
        eventually().untilAsserted(() -> assertThat(value("SELECT count(*) FROM bulk_actions WHERE finished_at IS NULL AND id > :id", 0, Long.class)).isZero());
        for (long ended : List.of(shared, festival, own)) {
            assertThat(value("SELECT state FROM missions WHERE id = :id", ended, String.class)).isEqualTo("EXPIRED");
        }
        for (long kept : List.of(major, world)) {
            assertThat(value("SELECT state FROM missions WHERE id = :id", kept, String.class)).isEqualTo("OPEN");
        }
        assertThat(value("SELECT current_mission_id FROM vehicles WHERE id = :id", truck, Long.class)).as("bleibt vor Ort").isEqualTo(major);

        updates.run("98.0.1");
        assertThat(value("SELECT count(*) FROM bulk_actions WHERE finished_at IS NULL AND id > :id", 0, Long.class)).as("nichts zu beenden").isZero();
        db.sql("UPDATE vehicles SET status = 2, current_mission_id = NULL WHERE id = :id").param("id", truck).update();
        db.sql("DELETE FROM missions WHERE id IN (:ids)").param("ids", List.of(major, world)).update();
    }

    private void endMissions(Client admin, Map<String, Object> request, int expected) {
        ok(admin.post(ADMIN + "/bulk", request));
        eventually().untilAsserted(() -> {
            JsonNode run = admin.get(ADMIN + "/bulk").body().get(0);
            assertThat(run.has("finishedAt")).isTrue();
            assertThat(run.get("done").asInt()).isEqualTo(expected);
            assertThat(run.get("total").asInt()).isEqualTo(expected);
        });
    }

    private long openMissions(long alliance) {
        return db.sql("SELECT count(*) FROM missions m JOIN alliance_members a ON a.user_id = m.user_id WHERE a.alliance_id = :id AND m.state = 'OPEN'")
                .param("id", alliance).query(Long.class).single();
    }

    @Test
    void viewingAsPlayerShowsTheirState() {
        Client support = admin(Role.SUPPORT);
        Client player = settled();
        JsonNode state = support.get(ADMIN + "/players/" + player.id + "/state").body();
        assertThat(state.at("/me/name").asText()).isEqualTo(player.name);
        assertThat(state.get("buildings")).hasSize(1);
    }
}
