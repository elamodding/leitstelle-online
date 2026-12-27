package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.users.Role;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class RankTest extends AdminFixtures {

    private static final String RANKS = ADMIN + "/ranks";

    @Autowired
    EconomyService economy;
    @Autowired
    TransactionTemplate transaction;

    @AfterEach
    void restoreRanks() {
        ok(admin(Role.OWNER).post(RANKS + "/restore", Map.of()));
        db.sql("DELETE FROM staff_ranks").update();
        db.sql("DELETE FROM announcements").update();
    }

    private void earn(Client client, long amount, String refType) {
        transaction.executeWithoutResult(s -> economy.book(client.id, amount, "Test", refType, null));
    }

    private JsonNode me(Client client) {
        return client.get("/api/v1/me").body();
    }

    private static Map<String, Object> ranks(JsonNode list) {
        return Map.of("ranks", list);
    }

    @Test
    void earningsPromoteOnceAndSpendingNeverDemotes() {
        Client client = player();
        long start = me(client).get("credits").asLong();
        earn(client, 2_499, "mission");
        assertThat(me(client).get("rankPoints").asLong()).isEqualTo(2_499);
        assertThat(me(client).get("credits").asLong()).isEqualTo(start + 2_499 + 500);

        // Prämien und Gutschriften des Teams bringen keine Punkte.
        earn(client, 1_000_000, "admin");
        assertThat(me(client).get("rankPoints").asLong()).isEqualTo(2_499);

        // Drei Ränge auf einmal: 1.000, 1.500 und 2.000 Credits Prämie. Davor gab es 500 für den ersten.
        earn(client, 5_001, "person");
        assertThat(me(client).get("rankPoints").asLong()).isEqualTo(7_500);
        long rich = start + 2_499 + 1_000_000 + 5_001 + 5_000;
        assertThat(me(client).get("credits").asLong()).isEqualTo(rich);
        assertThat(db.sql("SELECT reason FROM transactions WHERE user_id = :id AND ref_type = 'rank' ORDER BY id").param("id", client.id)
                .query(String.class).list()).containsExactly("Beförderung: Schnupperkraft", "Beförderung: Praktikant", "Beförderung: Telefonlehrling", "Beförderung: Funkschüler");

        earn(client, -500_000, "building");
        assertThat(me(client).get("rankPoints").asLong()).isEqualTo(7_500);
        earn(client, 1, "mission");
        assertThat(me(client).get("credits").asLong()).isEqualTo(rich - 499_999);
    }

    @Test
    void theTeamEditsRanksAndReferencesMoveDown() {
        Client admin = admin(Role.ADMIN);
        assertThat(admin(Role.MODERATOR).get(RANKS).status()).isEqualTo(403);
        assertThat(player().get(RANKS).status()).isEqualTo(404);
        ArrayNode list = (ArrayNode) admin.get(RANKS).body().get("ranks");
        assertThat(list).hasSizeGreaterThanOrEqualTo(20);
        long second = list.get(1).get("id").asLong();
        ok(admin.send("PUT", ADMIN + "/communication/announcements/0", Map.of("text", "Hallo", "level", "INFO", "audience", "LEVEL",
                "rankFrom", second, "startAt", Instant.now().minusSeconds(5).toString(), "endAt", Instant.now().plusSeconds(600).toString()), true));

        // Eine Rundnachricht, die gerade noch läuft.
        long bulk = db.sql("INSERT INTO bulk_actions (created_by, request_json, total) VALUES (:admin, jsonb_build_object('action', "
                + "'MESSAGE', 'title', 'x', 'text', 'y', 'amount', 0, 'rankTo', :rank::bigint), 200) RETURNING id").param("admin", admin.id).param("rank", second)
                .query(Long.class).single();

        // Schwellen tauschen, einen Rang streichen, einen anlegen.
        long first = list.get(0).get("id").asLong();
        list.remove(1);
        long points = list.get(1).get("points").asLong();
        ((ObjectNode) list.get(1)).put("points", list.get(2).get("points").asLong());
        ((ObjectNode) list.get(2)).put("points", points);
        list.addObject().put("name", "Ganz oben").put("icon", "🌟").put("color", "#abcdef").put("points", 99_999_999_999L).put("reward", 5);
        JsonNode saved = admin.send("PUT", RANKS, ranks(list), true).body();
        assertThat(saved.get("ranks").findValuesAsText("name")).endsWith("Ganz oben").doesNotContain("Schnupperkraft");
        assertThat(saved.get("ranks").get(1).get("name").asText()).isEqualTo("Telefonlehrling");
        assertThat(db.sql("SELECT rank_from FROM announcements WHERE text = 'Hallo'").query(Long.class).single()).isEqualTo(first);
        assertThat(db.sql("SELECT (request_json ->> 'rankTo')::bigint FROM bulk_actions WHERE id = :id").param("id", bulk).query(Long.class).single())
                .isEqualTo(first);
        db.sql("DELETE FROM bulk_actions WHERE id = :id").param("id", bulk).update();
        assertThat(player().get("/api/v1/world").body().get("ranks").findValuesAsText("name")).contains("Ganz oben");
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE action = 'Ränge geändert' AND admin_id = :id").param("id", admin.id)
                .query(Long.class).single()).isEqualTo(1);

        // Wer von einem alten Stand ausgeht, überschreibt nichts, und ein gestrichener Rang trifft niemanden mehr.
        assertThat(admin.send("PUT", RANKS, Map.of("ranks", saved.get("ranks"), "loaded", list), true).status()).isEqualTo(409);
        ok(admin.send("PUT", RANKS, Map.of("ranks", saved.get("ranks"), "loaded", saved.get("ranks")), true));
        assertThat(admin.post(ADMIN + "/communication/messages", Map.of("title", "Hallo", "text", "Text", "rankTo", second)).status())
                .isEqualTo(409);
        assertThat(db.sql("SELECT count(*) FROM users u WHERE " + de.leitstellelive.ranks.RankService.between("NULL::bigint", ":gone"))
                .param("gone", second).query(Long.class).single()).isZero();

        // Fehlerhafte Listen.
        ((ObjectNode) list.get(0)).put("points", 1);
        assertThat(admin.send("PUT", RANKS, ranks(list), true).status()).isEqualTo(400);
        ((ObjectNode) list.get(0)).put("points", 0).put("color", "red");
        assertThat(admin.send("PUT", RANKS, ranks(list), true).status()).isEqualTo(400);
        ((ObjectNode) list.get(0)).put("color", "#112233").put("id", second);
        assertThat(admin.send("PUT", RANKS, ranks(list), true).status()).isEqualTo(409);

        JsonNode restored = admin.post(RANKS + "/restore", Map.of()).body();
        assertThat(restored.get("ranks")).hasSize(50);
        assertThat(restored.get("ranks").findValues("discord")).filteredOn(JsonNode::asBoolean).hasSize(20);
        assertThat(restored.get("ranks").get(0).get("id").asLong()).isEqualTo(first);
        assertThat(restored.get("ranks").get(1).get("name").asText()).isEqualTo("Schnupperkraft");
    }

    /** Zielgruppen meinen nach dem Wiederherstellen weiter dieselben Spieler, auch wenn vorher viel weniger Ränge da waren. */
    @Test
    void restoringKeepsTheNumbersOfRanksWithTheSamePoints() {
        Client admin = admin(Role.OWNER);
        JsonNode before = admin.get(RANKS).body().get("ranks");
        ArrayNode few = mapper.createArrayNode().add(before.get(0)).add(before.get(20)).add(before.get(49));
        ok(admin.send("PUT", RANKS, ranks(few), true));
        JsonNode restored = admin.post(RANKS + "/restore", Map.of()).body().get("ranks");
        assertThat(restored).hasSize(50);
        for (int i : List.of(0, 20, 49)) {
            assertThat(restored.get(i)).isEqualTo(before.get(i));
        }
    }

    @Test
    void settingPointsNeedsTheRightAndPaysNoReward() {
        Client admin = admin(Role.ADMIN);
        Client client = player();
        long credits = me(client).get("credits").asLong();
        String path = ADMIN + "/players/" + client.id + "/rank-points";
        assertThat(admin(Role.SUPPORT).send("PUT", path, Map.of("points", 5, "reason", "x"), true).status()).isEqualTo(403);
        assertThat(admin.send("PUT", path, Map.of("points", 5, "reason", ""), true).status()).isEqualTo(400);
        ok(admin.send("PUT", path, Map.of("points", 65_000, "reason", "Alter Spielstand"), true));
        earn(client, 10, "mission");
        assertThat(me(client).get("rankPoints").asLong()).isEqualTo(65_010);
        assertThat(me(client).get("credits").asLong()).isEqualTo(credits + 10);
        assertThat(audit(admin, "player", client.id).findValuesAsText("action")).contains("Rangpunkte geändert");
    }

    @Test
    void theOwnerRenamesStaffRanksAndEachHasItsRights() {
        Client owner = admin(Role.OWNER);
        String path = ADMIN + "/team/roles/TRIAL_SUPPORT/look";
        assertThat(admin(Role.DEPUTY_OWNER).send("PUT", path, Map.of("name", "Neu", "color", "#112233"), true).status()).isEqualTo(403);
        ok(owner.send("PUT", path, Map.of("name", "Schnuppersupport", "color", "#112233"), true));
        assertThat(owner.send("PUT", path, Map.of("name", "Moderator", "color", "#112233"), true).status()).isEqualTo(409);
        assertThat(owner.send("PUT", ADMIN + "/team/roles/PLAYER/look", Map.of("name", "x", "color", "#112233"), true).status()).isEqualTo(400);

        Client trial = admin(Role.TRIAL_SUPPORT);
        JsonNode session = trial.get(ADMIN + "/session").body();
        assertThat(session.get("permissions").toString()).contains("TICKETS", "PLAYERS_VIEW").doesNotContain("PLAYERS_ACCOUNT");
        assertThat(session.get("staffRanks").findValuesAsText("name")).contains("Schnuppersupport");
        assertThat(session.get("staffRanks").findValuesAsText("area").stream().distinct().toList())
                .containsExactly("Inhalte", "Community", "Support", "Moderation", "Technik", "Leitung und Administration");
        for (Role role : List.of(Role.HEAD_SUPPORT, Role.HEAD_ADMIN, Role.DEPUTY_OWNER, Role.DEVELOPER, Role.EVENT_MANAGER)) {
            assertThat(admin(role).get(ADMIN + "/session").body().get("permissions")).isNotEmpty();
        }

        // Der höhere Rang entscheidet, wer wen verwalten darf.
        Client head = admin(Role.HEAD_ADMIN);
        Client admin = admin(Role.ADMIN);
        Map<String, Object> body = Map.of("points", 1, "reason", "Test");
        ok(head.send("PUT", ADMIN + "/players/" + admin.id + "/rank-points", body, true));
        assertThat(admin.send("PUT", ADMIN + "/players/" + head.id + "/rank-points", body, true).status()).isEqualTo(403);
    }

    @Test
    void theAllianceSeesRanksAndTheTeam() {
        List<Client> members = alliance(2);
        db.sql("UPDATE users SET rank_points = 70000, role = 'DESIGNER' WHERE id = :id").param("id", members.get(1).id).update();
        JsonNode list = members.get(0).get("/api/v1/alliance").body().get("members");
        assertThat(list.findValuesAsText("rankPoints")).contains("70000");
        assertThat(list.findValuesAsText("staff")).contains("DESIGNER");
    }
}
