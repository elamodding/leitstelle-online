package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.leitstellelive.content.SeedLoader;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.system.HardReset;
import de.leitstellelive.system.HardReset.Part;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

/** Hard-Reset mit Auswahl. */
class HardResetTest extends AdminFixtures {

    private static final String SYSTEM = ADMIN + "/system";

    @Autowired
    HardReset hardReset;
    @Autowired
    SeedLoader seeds;
    @Value("${app.task-requests}")
    Path requests;
    @Value("${app.task-status}")
    Path status;

    @AfterEach
    void restore() throws IOException {
        Files.deleteIfExists(requests.resolve("request"));
        Files.deleteIfExists(status);
        seeds.run(null);
        settings.forget();
    }

    private long count(String table) {
        return db.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }

    @Test
    void missionsAloneBringVehiclesHomeAndKeepEverythingElse() {
        Client player = player();
        long station = station(player);
        long vehicle = vehicle(player, station);
        player.alarm(mission(player, 600, 100), vehicle);
        awaitStatus(vehicle, 4);
        // Ein Behälter, der noch an einer Einsatzstelle steht, ist danach wieder auf der Wache.
        db.sql("INSERT INTO equipment (user_id, building_id, type_id) SELECT :user, :id, id FROM equipment_types WHERE kind = 'CONTAINER' LIMIT 1").param("user", player.id).param("id", station).update();
        db.sql("INSERT INTO dropped_containers (equipment_id, geom, address, usable_types, dropped_at) SELECT e.id, b.geom, 'Weg 1', '{}', now() "
                + "FROM equipment e JOIN buildings b ON b.id = e.building_id WHERE b.id = :id").param("id", station).update();

        // Und eines wird gerade umgerüstet, obwohl seine Leute noch eine Pause haben.
        long refitted = vehicle(player, station);
        db.sql("INSERT INTO refits (vehicle_id, user_id, building_id, targets_json, cost, started_at, ends_at) VALUES (:v, :u, :b, '{\"TANK\":10}', 500, now(), now() + interval '1 hour')")
                .param("v", refitted).param("u", player.id).param("b", station).update();
        long before = credits(player);
        db.sql("UPDATE vehicles SET status = 6, unavailable_until = now() + interval '1 minute' WHERE id = :v").param("v", refitted).update();

        hardReset.reset(HardReset.parse(List.of("missions")));

        assertThat(status(refitted)).isEqualTo(6);
        assertThat(count("dropped_containers")).isZero();
        assertThat(count("equipment")).isEqualTo(1);

        assertThat(count("missions")).isZero();
        assertThat(count("radio_messages")).isZero();
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(credits(player)).isEqualTo(before);
        hardReset.reset(HardReset.parse(List.of("credits")));
        assertThat(value("SELECT cost FROM refits WHERE vehicle_id = :id", refitted, Long.class)).as("nichts mehr zu erstatten").isZero();
        assertThat(count("buildings")).isPositive();
        assertThat(player.alarm(mission(player, 600, 100), vehicle).status()).isEqualTo(200);
    }

    @Test
    void withoutBuildingsEveryoneCanStartAgain() {
        Client poor = player();
        station(poor);
        db.sql("UPDATE users SET credits = 7 WHERE id = :id").param("id", poor.id).update();
        Client rich = rich();
        station(rich);
        long wealth = credits(rich);

        hardReset.reset(HardReset.parse(List.of("buildings")));

        assertThat(count("buildings") + count("vehicles") + count("personnel")).isZero();
        assertThat(credits(poor)).isEqualTo(150_000);
        assertThat(credits(rich)).isEqualTo(wealth);
        assertThat(value("SELECT sum(amount) FROM transactions WHERE user_id = :id AND reason = 'Neuanfang'", poor.id,
                Long.class)).isEqualTo(149_993);
        assertThat(poor.build(BERLIN).status()).isEqualTo(200);
    }

    @Test
    void creditsAndAlliancesAndPlayersAreSeparate() {
        Client owner = admin(Role.OWNER);
        List<Client> members = alliance(2);
        ok(donate(members.get(0), 50_000));
        hardReset.reset(HardReset.parse(List.of("credits")));
        assertThat(credits(members.get(0))).isEqualTo(150_000);
        assertThat(treasury(allianceOf(members.get(0)))).isZero();

        // Ein Spieler fährt gerade ein Fahrzeug des Teams.
        long base = building(owner, "feuerwache", "Teamwache");
        long lent = owner.buy(base, "lf-20").body().get("id").asLong();
        long home = value("SELECT id FROM buildings WHERE user_id = :id LIMIT 1", members.get(0).id, Long.class);
        db.sql("INSERT INTO vehicle_loans (vehicle_id, owner_id, home_id, borrower_id, ends_at) VALUES (:v, :o, :h, :b, now() + interval '1 day')")
                .param("v", lent).param("o", owner.id).param("h", base).param("b", members.get(0).id).update();
        db.sql("UPDATE vehicles SET user_id = :u, building_id = :b WHERE id = :v").param("u", members.get(0).id).param("b", home).param("v", lent).update();
        hardReset.reset(HardReset.parse(List.of("players")));
        assertThat(value("SELECT building_id FROM vehicles WHERE id = :id AND user_id = " + owner.id, lent, Long.class)).isEqualTo(base);
        assertThat(count("alliances")).isZero();
        assertThat(count("users WHERE role = 'PLAYER'")).isZero();
        assertThat(owner.get(SYSTEM).status()).as("Team bleibt angemeldet").isEqualTo(200);
        assertThat(members.get(0).get("/api/v1/state").status()).isEqualTo(401);
    }

    @Test
    void everythingLeavesAFreshGame() throws IOException {
        Client player = alliance(1).get(0);
        player.alarm(mission(player, 600, 100), vehicle(player, station(player)));
        db.sql("INSERT INTO global_missions_state (last_started) VALUES (now()) ON CONFLICT DO NOTHING").update();
        hardReset.reset(HardReset.parse(HardReset.choices().stream().map(HardReset.Choice::key).toList()));
        List<String> kept = List.of("places", "addresses", "streets", "terrain", "pois", "role_permissions", "flyway_schema_history",
                "spatial_ref_sys", "player_ranks", "jobs", "admin_audit_log", "ai_settings",
                "special_rewards", "newsletter_state", "forum_boards", "forum_tags", "ticket_templates",
                // Merkzettel für den Bot: Verknüpfungen aus anderen Tests räumt er auf Discord erst danach auf.
                "discord_leftovers");
        for (String table : db.sql("SELECT tablename FROM pg_tables WHERE schemaname = 'public'").query(String.class)
                .list()) {
            if (table.equals("game_settings")) {
                assertThat(db.sql("SELECT key FROM game_settings").query(String.class).list()).as("Impressum und Datenschutzerklärung bleiben")
                        .containsExactlyInAnyOrder("legal.imprintOpen", "legal.privacyOpen", "legal.imprint", "legal.privacy");
            } else if (!kept.contains(table)) {
                assertThat(count(table)).as(table).isZero();
            }
        }
        assertThat(db.sql("SELECT action FROM admin_audit_log").query(String.class).list())
                .containsExactly("Hard-Reset ausgeführt");
        assertThat(db.sql("SELECT api_key || model FROM ai_settings").query(String.class).single())
                .as("KI abgeschaltet, auch wenn in der Serverkonfiguration noch ein Schlüssel steht").isEmpty();
        seeds.run(null);
        prepare();
        assertThat(station(player())).isPositive();
    }

    @Test
    void selectionIsCheckedAndCompleted() {
        assertThat(HardReset.parse(List.of("players"))).containsExactlyInAnyOrder(Part.MISSIONS, Part.ALLIANCES,
                Part.PLAYERS);
        for (List<String> bad : List.of(List.<String>of(), List.of("alles"), List.of("missions", "x; DROP"))) {
            assertThatThrownBy(() -> HardReset.parse(bad)).isInstanceOf(ApiException.class);
        }
    }

    @Test
    void onlyTheOwnerOrdersItWithTheRightWord() throws IOException {
        Client owner = admin(Role.OWNER);
        Files.createDirectories(requests);
        Files.writeString(status, "{\"state\":\"DONE\",\"task\":\"backup\",\"backups\":[]}");
        assertThat(owner.get(SYSTEM).body().get("resetParts")).hasSize(Part.values().length);
        Map<String, Object> body = Map.of("parts", List.of("buildings", "chats"), "confirm", "LÖSCHEN");
        assertThat(admin(Role.ADMIN).post(SYSTEM + "/reset", body).status()).isEqualTo(403);
        assertThat(owner.post(SYSTEM + "/reset", Map.of("parts", List.of("chats"), "confirm", "ja")).status())
                .isEqualTo(400);
        assertThat(owner.post(SYSTEM + "/reset", Map.of("parts", List.of(), "confirm", "LÖSCHEN")).status())
                .isEqualTo(400);
        ok(owner.post(SYSTEM + "/reset", body));
        assertThat(Files.readString(requests.resolve("request"))).isEqualTo("reset missions,buildings,chats");
        assertThat(count("buildings")).as("das Backend löscht nichts selbst").isNotNegative();
    }
}
