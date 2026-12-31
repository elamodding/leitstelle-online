package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.admin.TotpCodes;
import de.leitstellelive.users.Role;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Zugang zum Admin-Bereich: Rolle, zweiter Faktor, Rechte, Audit-Log. */
class AdminAccessTest extends AdminFixtures {

    private static final List<String> SUPPORT = List.of("DASHBOARD", "LIVE_VIEW", "PLAYERS_VIEW", "TICKETS", "TICKETS_ANSWER");

    @AfterEach
    void restoreSupport() {
        db.sql("DELETE FROM role_permissions WHERE role = 'SUPPORT'").update();
        SUPPORT.forEach(p -> db.sql("INSERT INTO role_permissions VALUES ('SUPPORT', :p)").param("p", p).update());
    }

    @Test
    void playersSeeNoAdminArea() {
        Client player = player();
        assertThat(player.get(ADMIN + "/session").status()).isEqualTo(404);
        assertThat(player.get(ADMIN + "/players").status()).isEqualTo(404);
        assertThat(player.get(ADMIN + "/gibt-es-nicht").status()).isEqualTo(404);
    }

    @Test
    void everythingNeedsTheSecondFactor() {
        Client owner = staff(Role.OWNER);
        assertThat(owner.get(ADMIN + "/players").status()).isEqualTo(428);
        assertThat(owner.post(ADMIN + "/session/setup", Map.of("password", "falsch")).status()).isEqualTo(403);
        String secret = enrol(owner);
        ok(owner.get(ADMIN + "/players"));

        // Nach einer neuen Anmeldung ist wieder ein Code nötig, der alte gilt nicht noch einmal.
        ok(login(owner));
        assertThat(owner.get(ADMIN + "/players").status()).isEqualTo(428);
        assertThat(owner.post(ADMIN + "/session/setup", Map.of("password", PASSWORD)).status()).isEqualTo(409);
        assertThat(owner.post(ADMIN + "/session/verify", Map.of("code", "000000")).status()).isEqualTo(403);
        ok(owner.post(ADMIN + "/session/verify", Map.of("code", TotpCodes.next(secret))));
        assertThat(owner.post(ADMIN + "/session/verify", Map.of("code", TotpCodes.next(secret))).status())
                .isEqualTo(403);
    }

    @Test
    void rememberedDevicesNeedNoNewCode() {
        Client owner = admin(Role.OWNER);
        Client moderator = staff(Role.MODERATOR);
        Response setup = moderator.post(ADMIN + "/session/setup", Map.of("password", PASSWORD));
        ok(setup);
        String secret = setup.body().get("secret").asText();
        Response verified = moderator.post(ADMIN + "/session/verify", Map.of("code", TotpCodes.current(secret), "remember", true));
        ok(verified);
        assertThat(verified.body().get("deviceDays").asInt()).isEqualTo(30);
        String token = moderator.cookie("LLDEVICE");
        assertThat(token).hasSize(43);
        assertThat(value("SELECT token_hash FROM admin_devices WHERE user_id = :id", moderator.id, String.class)).isNotEqualTo(token);

        // Neue Anmeldung im selben Browser: gleich beim ersten Aufruf wieder bestätigt.
        ok(login(moderator));
        ok(moderator.get(ADMIN + "/devices"));
        ok(login(moderator));
        assertThat(moderator.get(ADMIN + "/session").body().get("verified").asBoolean()).isTrue();
        JsonNode devices = moderator.get(ADMIN + "/devices").body();
        assertThat(devices).hasSize(1);
        assertThat(devices.get(0).get("current").asBoolean()).isTrue();

        // Ein anderer Browser und ein anderes Konto haben nichts davon.
        Client other = new Client();
        ok(other.post("/api/v1/auth/login", Map.of("login", moderator.name, "password", PASSWORD)));
        assertThat(other.get(ADMIN + "/devices").status()).isEqualTo(428);
        Client stranger = staff(Role.MODERATOR);
        java.net.HttpCookie stolen = new java.net.HttpCookie("LLDEVICE", token);
        stolen.setPath("/");
        stolen.setVersion(0);
        stranger.cookies.getCookieStore().add(java.net.URI.create("http://127.0.0.1/"), stolen);
        assertThat(stranger.get(ADMIN + "/devices").status()).isEqualTo(428);

        // Abgelaufen, ausgeschaltet oder abgemeldet gilt es nicht mehr.
        db.sql("UPDATE admin_devices SET expires_at = now() - interval '1 minute' WHERE user_id = :id").param("id", moderator.id).update();
        ok(login(moderator));
        assertThat(moderator.get(ADMIN + "/devices").status()).isEqualTo(428);
        db.sql("UPDATE admin_devices SET expires_at = now() + interval '5 days' WHERE user_id = :id").param("id", moderator.id).update();
        settings.set("admin.deviceDays", 0);
        try {
            assertThat(moderator.get(ADMIN + "/devices").status()).isEqualTo(428);
        } finally {
            settings.set("admin.deviceDays", 30);
        }
        ok(moderator.get(ADMIN + "/devices"));

        // Abgemeldet endet auch die offene Sitzung, die das Gerät bestätigt hat.
        ok(delete(moderator, ADMIN + "/devices"));
        assertThat(moderator.get(ADMIN + "/devices").status()).isEqualTo(428);
        assertThat(moderator.get(ADMIN + "/session").body().get("verified").asBoolean()).isFalse();
        db.sql("UPDATE users SET totp_step = 0 WHERE id = :id").param("id", moderator.id).update();
        ok(moderator.post(ADMIN + "/session/verify", Map.of("code", TotpCodes.current(secret), "remember", true)));
        JsonNode members = owner.get(ADMIN + "/team").body().get("members");
        assertThat(members).anyMatch(m -> m.get("id").asLong() == moderator.id && m.get("devices").asInt() == 1);
        assertThat(delete(moderator, ADMIN + "/team/" + owner.id + "/devices").status()).isEqualTo(403);
        ok(delete(owner, ADMIN + "/team/" + moderator.id + "/devices"));
        assertThat(moderator.get(ADMIN + "/devices").status()).isEqualTo(401);
        ok(login(moderator));
        assertThat(moderator.get(ADMIN + "/devices").status()).isEqualTo(428);
        assertThat(audit(owner, "player", moderator.id).toString()).contains("Gerät für den Admin-Bereich gemerkt", "Gemerkte Geräte abgemeldet");

        // Ein anderer Rang meldet alle Geräte ab, ein neues Passwort genauso.
        ok(moderator.post(ADMIN + "/session/verify", Map.of("code", TotpCodes.next(secret), "remember", true)));
        users.setRole(moderator.id, Role.ADMIN);
        ok(login(moderator));
        assertThat(moderator.get(ADMIN + "/devices").status()).isEqualTo(428);
    }

    @Test
    void rolesOnlyDoWhatTheirPermissionsAllow() {
        Client support = admin(Role.SUPPORT);
        Client player = player();
        ok(support.get(ADMIN + "/players/" + player.id));
        assertThat(support.post(ADMIN + "/players/" + player.id + "/money", Map.of("currency", "CREDITS", "mode",
                "ADD", "amount", 5, "reason", "x")).status()).isEqualTo(403);
        assertThat(support.get(ADMIN + "/team").status()).isEqualTo(403);
        assertThat(support.get(ADMIN + "/content/mission-templates").status()).isEqualTo(403);
    }

    @Test
    void ownerChangesPermissionsAndRoles() {
        Client owner = admin(Role.OWNER);
        Client support = admin(Role.SUPPORT);
        ok(put(owner, ADMIN + "/team/roles/SUPPORT", Map.of("permissions", List.of("DASHBOARD", "AUDIT"))));
        ok(put(owner, ADMIN + "/team/roles/SUPPORT", Map.of("permissions", List.of())));
        // Alle Sitzungen dieser Rolle sind beendet.
        assertThat(support.get(ADMIN + "/players").status()).isEqualTo(401);
        assertThat(put(owner, ADMIN + "/team/roles/OWNER", Map.of("permissions", List.of())).status()).isEqualTo(400);

        ok(put(owner, ADMIN + "/players/" + support.id + "/role", Map.of("role", "PLAYER")));
        ok(login(support));
        assertThat(support.get(ADMIN + "/session").status()).isEqualTo(404);
        assertThat(audit(owner, "player", support.id).get(0).get("action").asText()).isEqualTo("Rolle geändert");
        assertThat(put(owner, ADMIN + "/players/" + owner.id + "/role", Map.of("role", "PLAYER")).status())
                .isEqualTo(409);

        Client admin = admin(Role.ADMIN);
        assertThat(put(admin, ADMIN + "/players/" + support.id + "/role", Map.of("role", "ADMIN")).status())
                .isEqualTo(403);
        assertThat(admin.post(ADMIN + "/players/" + owner.id + "/password", null).status()).isEqualTo(403);
    }

    @Test
    void theLiveViewCanBeReadOnly() {
        Client support = admin(Role.SUPPORT);
        ok(support.get(ADMIN + "/live"));
        ok(support.get(ADMIN + "/deployments"));
        ok(support.get(ADMIN + "/targets?q=x"));
        assertThat(support.post(ADMIN + "/deployments", Map.of()).status()).isEqualTo(403);
        assertThat(support.send("PUT", ADMIN + "/missions/1/requirements", Map.of(), true).status()).isEqualTo(403);
        assertThat(support.post(ADMIN + "/missions/1/finish", Map.of("reward", true)).status()).isEqualTo(403);
        assertThat(delete(support, ADMIN + "/missions/1").status()).isEqualTo(403);

        // Wer nur beenden darf, erstellt trotzdem nichts.
        Client owner = admin(Role.OWNER);
        ok(put(owner, ADMIN + "/team/roles/SUPPORT", Map.of("permissions", List.of("LIVE_FINISH"))));
        Client finisher = admin(Role.SUPPORT);
        ok(finisher.get(ADMIN + "/live"));
        assertThat(finisher.post(ADMIN + "/deployments", Map.of()).status()).isEqualTo(403);
        assertThat(delete(finisher, ADMIN + "/missions/0").status()).isEqualTo(404);

        // Mit dem Erstellen allein entsteht kein Bereitstellungsraum.
        ok(put(owner, ADMIN + "/team/roles/SUPPORT", Map.of("permissions", List.of("LIVE_CREATE"))));
        Response room = admin(Role.SUPPORT).post(ADMIN + "/deployments", Map.of("audience", "GLOBAL", "place", "POINT",
                "point", Map.of("lat", 51.05, "lon", 13.74), "template", "gl-vegetationsbrand", "count", 1, "special", "ADMIN", "scale", 1, "stagingId", 1));
        assertThat(room.status()).isEqualTo(403);
        assertThat(room.body().toString()).contains("Bereitstellungsräume");
    }

    @Test
    void changingAlwaysIncludesLooking() {
        Client owner = admin(Role.OWNER);
        ok(put(owner, ADMIN + "/team/roles/SUPPORT", Map.of("permissions", List.of("TICKETS_ANSWER", "ALLIANCES_MONEY"))));
        JsonNode team = owner.get(ADMIN + "/team").body();
        assertThat(team.at("/roles/SUPPORT")).extracting(JsonNode::asText)
                .containsExactlyInAnyOrder("TICKETS", "TICKETS_ANSWER", "ALLIANCES", "ALLIANCES_MONEY");
        assertThat(team.get("permissions")).hasSize(de.leitstellelive.admin.Permission.values().length)
                .allSatisfy(p -> assertThat(p.get("area").asText()).isNotBlank())
                .allSatisfy(p -> assertThat(p.get("hint").asText()).isNotBlank())
                .anySatisfy(p -> {
                    assertThat(p.get("key").asText()).isEqualTo("LIVE_CREATE");
                    assertThat(p.get("area").asText()).isEqualTo("Live-Leitstand");
                    assertThat(p.get("needs").asText()).isEqualTo("LIVE_VIEW");
                });
    }

    @Test
    void theOwnerDeletesATeamAccount() {
        Client owner = admin(Role.OWNER);
        Client leaver = admin(Role.ADMIN);
        Client player = player();
        // Spuren im Team: Einträge im Audit-Log und eine Sperre halten das Konto nicht fest.
        ok(put(leaver, ADMIN + "/players/" + player.id + "/account", Map.of("notes", "Notiz von mir")));
        Client deputy = admin(Role.DEPUTY_OWNER);
        assertThat(delete(leaver, ADMIN + "/players/" + deputy.id).status()).as("höherer Rang").isEqualTo(403);
        assertThat(delete(owner, ADMIN + "/players/" + owner.id).status()).as("eigenes Konto").isNotEqualTo(204);

        ok(delete(owner, ADMIN + "/players/" + leaver.id));
        assertThat(owner.get(ADMIN + "/team").body().get("members")).noneMatch(m -> m.get("id").asLong() == leaver.id);
        assertThat(value("SELECT count(*) FROM users WHERE id = :id", leaver.id, Long.class)).isZero();
        assertThat(leaver.get(ADMIN + "/session").status()).isEqualTo(401);
        assertThat(audit(owner, "player", player.id)).as("was es geändert hat, bleibt nachvollziehbar").isNotEmpty();
    }

    @Test
    void resettingTheSecondFactorEndsTheSessionAndAllowsANewSetup() {
        Client owner = admin(Role.OWNER);
        Client moderator = admin(Role.MODERATOR);
        ok(delete(owner, ADMIN + "/players/" + moderator.id + "/second-factor"));
        assertThat(moderator.get("/api/v1/state").status()).isEqualTo(401);
        ok(login(moderator));
        enrolAgain(moderator);
        assertThat(users.resetSecondFactor(moderator.name)).isTrue();
        assertThat(users.resetSecondFactor("gibt-es-nicht")).isFalse();
    }

    private void enrolAgain(Client client) {
        Response setup = client.post(ADMIN + "/session/setup", Map.of("password", PASSWORD));
        ok(setup);
        ok(client.post(ADMIN + "/session/verify",
                Map.of("code", TotpCodes.next(setup.body().get("secret").asText()))));
    }

    @Test
    void bansEndTheSessionAndNameTheReason() {
        Client moderator = admin(Role.MODERATOR);
        Client player = player();
        ok(put(moderator, ADMIN + "/players/" + player.id + "/account", Map.of("bannedUntil",
                Instant.now().plusSeconds(3600).toString(), "banReason", "Beleidigung", "notes", "Notiz")));
        assertThat(player.get("/api/v1/state").status()).isEqualTo(401);
        Response denied = login(player);
        assertThat(denied.status()).isEqualTo(403);
        assertThat(denied.body().get("message").asText()).contains("Beleidigung");
        assertThat(detail(moderator, player).get("account").get("notes").asText()).isEqualTo("Notiz");

        ok(put(moderator, ADMIN + "/players/" + player.id + "/account", Map.of("notes", "")));
        ok(login(player));
        assertThat(detail(moderator, player).get("logins").get(0).get("kind").asText()).isEqualTo("LOGIN");
    }

    @Test
    void mutedPlayersCannotWriteInTheChat() {
        Client admin = admin(Role.ADMIN);
        Client leader = settled();
        found(leader);
        ok(put(admin, ADMIN + "/players/" + leader.id + "/account",
                Map.of("mutedUntil", Instant.now().plusSeconds(600).toString(), "notes", "")));
        Response denied = say(leader, "Hallo", null);
        assertThat(denied.status()).isEqualTo(403);
        assertThat(denied.body().get("message").asText()).contains("stummgeschaltet");
    }
}
