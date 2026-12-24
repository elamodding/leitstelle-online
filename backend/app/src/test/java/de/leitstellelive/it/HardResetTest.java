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
        long before = credits(player);

        hardReset.reset(HardReset.parse(List.of("missions")));

        assertThat(count("missions")).isZero();
        assertThat(count("radio_messages")).isZero();
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(credits(player)).isEqualTo(before);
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
        db.sql("UPDATE buildings SET premium_paid = 15 WHERE user_id = :id").param("id", rich.id).update();

        hardReset.reset(HardReset.parse(List.of("buildings")));

        assertThat(count("buildings") + count("vehicles") + count("personnel")).isZero();
        assertThat(credits(poor)).isEqualTo(150_000);
        assertThat(credits(rich)).isEqualTo(wealth);
        assertThat(value("SELECT premium_currency FROM users WHERE id = :id", rich.id, Long.class)).isEqualTo(15);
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

        hardReset.reset(HardReset.parse(List.of("players")));
        assertThat(count("alliances")).isZero();
        assertThat(count("users WHERE role = 'PLAYER'")).isZero();
        assertThat(owner.get(SYSTEM).status()).as("Team bleibt angemeldet").isEqualTo(200);
        assertThat(members.get(0).get("/api/v1/state").status()).isEqualTo(401);
    }

    @Test
    void everythingLeavesAFreshGame() throws IOException {
        Client player = alliance(1).get(0);
        player.alarm(mission(player, 600, 100), vehicle(player, station(player)));
        hardReset.reset(HardReset.parse(HardReset.choices().stream().map(HardReset.Choice::key).toList()));
        List<String> kept = List.of("places", "addresses", "terrain", "role_permissions", "flyway_schema_history",
                "spatial_ref_sys", "jobs", "admin_audit_log", "ai_settings");
        for (String table : db.sql("SELECT tablename FROM pg_tables WHERE schemaname = 'public'").query(String.class)
                .list()) {
            if (!kept.contains(table)) {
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
