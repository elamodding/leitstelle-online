package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;

class SystemTest extends AdminFixtures {

    private static final String SYSTEM = ADMIN + "/system";

    @Value("${app.task-requests}")
    Path requests;
    @Value("${app.task-status}")
    Path status;

    @AfterEach
    void reset() throws IOException {
        settings.set("system.maintenance", false);
        settings.set("system.maintenanceAt", null);
        db.sql("DELETE FROM ip_blocks").update();
        Files.deleteIfExists(requests.resolve("request"));
        Files.deleteIfExists(status);
    }

    @Test
    void plannedMaintenanceStartsByItselfAndKeepsTheTeamInside() {
        Client owner = admin(Role.OWNER);
        Client player = player();
        assertThat(owner.post(SYSTEM + "/maintenance", Map.of("enabled", true, "at",
                Instant.now().minusSeconds(60).toString())).status()).isEqualTo(400);

        ok(owner.post(SYSTEM + "/maintenance", Map.of("enabled", true, "at", Instant.now().plusSeconds(2).toString())));

        assertThat(player.get("/api/v1/world").body().has("maintenanceAt")).isTrue();
        eventually().until(() -> player.get("/api/v1/world").status() == 503);
        assertThat(owner.get("/api/v1/world").status()).isEqualTo(200);
        ok(owner.post(SYSTEM + "/maintenance", Map.of("enabled", false)));
        assertThat(player.get("/api/v1/world").status()).isEqualTo(200);
        assertThat(admin(Role.ADMIN).get(SYSTEM).status()).as("nur der Owner, wenn er nichts anderes festlegt")
                .isEqualTo(403);
    }

    @Test
    void cancelledMaintenanceDoesNotStart() throws InterruptedException {
        Client owner = admin(Role.OWNER);
        ok(owner.post(SYSTEM + "/maintenance", Map.of("enabled", true, "at", Instant.now().plusSeconds(1).toString())));
        ok(owner.post(SYSTEM + "/maintenance", Map.of("enabled", false)));
        Thread.sleep(1500);

        assertThat(player().get("/api/v1/world").body().has("maintenanceAt")).isFalse();
    }

    @Test
    void failedJobsAreListedAndRestarted() {
        Client owner = admin(Role.OWNER);
        db.sql("INSERT INTO jobs (type, ref_id, run_at, attempts, last_error) "
                + "VALUES ('test.hangt', 1, now() + interval '5 minutes', 9, 'kaputt')").update();
        try {
            JsonNode stuck = owner.get(SYSTEM).body().get("stuck");
            assertThat(stuck).anySatisfy(j -> assertThat(j.get("error").asText()).isEqualTo("kaputt"));

            assertThat(owner.post(SYSTEM + "/jobs/restart", null).body().get("count").asInt()).isPositive();
            // Ohne Handler schlägt der Job gleich wieder fehl, diesmal mit dem echten Grund.
            eventually().until(() -> db.sql("SELECT last_error FROM jobs WHERE type = 'test.hangt'").query(String.class)
                    .optional().filter(e -> e.contains("Handler")).isPresent());
        } finally {
            db.sql("DELETE FROM jobs WHERE type = 'test.hangt'").update();
        }
    }

    @Test
    void serverTasksWriteOneRequestAndRestoreNeedsConfirmation() throws IOException {
        Client owner = admin(Role.OWNER);
        assertThat(owner.get(SYSTEM).body().at("/tasks/available").asBoolean()).isFalse();
        assertThat(owner.post(SYSTEM + "/backup", null).status()).isEqualTo(409);
        Files.createDirectories(requests);
        String name = "db-2026-12-01_041700.dump";
        Files.writeString(status, "{\"state\":\"DONE\",\"task\":\"backup\",\"backups\":[{\"name\":\"" + name
                + "\",\"size\":5,\"createdAt\":\"2026-12-01T04:17:00Z\"}]}");

        assertThat(owner.get(SYSTEM).body().at("/tasks/status/backups/0/name").asText()).isEqualTo(name);
        assertThat(owner.post(SYSTEM + "/restore", Map.of("name", name, "confirm", "ja")).status()).isEqualTo(400);
        for (String bad : List.of("../../etc/passwd", "db-2026-12-02_041700.dump", name + " --yes")) {
            assertThat(owner.post(SYSTEM + "/restore", Map.of("name", bad, "confirm", bad)).status()).isEqualTo(404);
        }
        ok(owner.post(SYSTEM + "/restore", Map.of("name", name, "confirm", name)));

        assertThat(Files.readString(requests.resolve("request"))).isEqualTo("restore " + name);
        assertThat(owner.post(SYSTEM + "/backup", null).status()).as("schon ein Auftrag").isEqualTo(409);
        assertThat(audit(owner, "system", 0)).isEmpty();
        assertThat(owner.get(ADMIN + "/audit?type=system&target=restore").body()).isNotEmpty();
    }

    @Test
    void onlyTheOwnerClearsTheAuditLog() {
        Client owner = admin(Role.OWNER);
        db.sql("INSERT INTO admin_audit_log (admin_name, action, target_type, created_at) VALUES ('Alt', 'Probe alt', 'probe', now() - interval '40 days'), "
                + "('Neu', 'Probe neu', 'probe', now() - interval '20 days'), ('Spiel', 'Update nachts von selbst gestartet', 'probe', now() - interval '1 day')").update();
        assertThat(admin(Role.ADMIN).send("DELETE", ADMIN + "/audit?days=0", null, true).status()).isEqualTo(403);
        assertThat(owner.send("DELETE", ADMIN + "/audit?days=-1", null, true).status()).isEqualTo(400);
        assertThat(owner.send("DELETE", ADMIN + "/audit", null, true).status()).isEqualTo(400);

        ok(owner.send("DELETE", ADMIN + "/audit?days=30", null, true));
        assertThat(owner.get(ADMIN + "/audit?type=probe").body().findValuesAsText("adminName")).containsExactly("Spiel", "Neu");
        ok(owner.send("DELETE", ADMIN + "/audit?days=0", null, true));
        // Es bleibt, wer geleert hat, und was das nächtliche Update zum Zählen braucht.
        assertThat(owner.get(ADMIN + "/audit").body().findValuesAsText("action")).containsExactly("Audit-Log geleert", "Audit-Log geleert", "Update nachts von selbst gestartet");
        db.sql("DELETE FROM admin_audit_log WHERE target_type = 'probe'").update();
    }

    @Test
    void onlyTheOwnerRestoresEvenWithTheSystemPermission() {
        Client owner = admin(Role.OWNER);
        JsonNode before = owner.get(ADMIN + "/team").body().at("/roles/ADMIN");
        List<String> permissions = new java.util.ArrayList<>();
        before.forEach(p -> permissions.add(p.asText()));
        List<String> more = new java.util.ArrayList<>(permissions);
        more.add("SYSTEM");
        try {
            ok(owner.send("PUT", ADMIN + "/team/roles/ADMIN", Map.of("permissions", more), true));
            Client admin = admin(Role.ADMIN);
            ok(admin.get(SYSTEM));
            assertThat(admin.post(SYSTEM + "/restore", Map.of("name", "x", "confirm", "x")).status()).isEqualTo(403);
            assertThat(admin.post(SYSTEM + "/routing", null).status()).isEqualTo(403);
        } finally {
            ok(owner.send("PUT", ADMIN + "/team/roles/ADMIN", Map.of("permissions", permissions), true));
        }
    }

    @Test
    void blockedAddressesKeepPlayersOutButNotTheTeam() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        String path = ADMIN + "/security/blocks";
        for (String bad : List.of("127.0.0.1", "127.0.0.0/24", "10.0.0.0/8", "leitstelle.example", "300.1.1.1",
                "10.0.0.0/33", "::/0", "abcd")) {
            assertThat(admin.post(path, Map.of("network", bad, "reason", "Test")).status()).as(bad).isIn(400, 409);
        }
        ok(admin.post(path, Map.of("network", "203.0.113.0/24", "reason", "Angriffe")));
        ok(admin.post(path, Map.of("network", "2001:DB8::/48", "reason", "Angriffe")));
        assertThat(admin.post(path, Map.of("network", "203.0.113.0/24", "reason", "doppelt")).status()).isEqualTo(409);
        db.sql("UPDATE ip_blocks SET until_at = now() - interval '1 day' WHERE network = '203.0.113.0/24'").update();
        ok(admin.post(path, Map.of("network", "203.0.113.0/24", "reason", "erneut")));
        ok(player.get("/api/v1/me"));

        // Die eigene Adresse lässt sich nur an der Oberfläche vorbei sperren.
        db.sql("INSERT INTO ip_blocks (network, reason, created_by) VALUES ('127.0.0.1', 'Test', 'Test')").update();
        List<JsonNode> blocks = admin.get(path).body().findParents("network");
        long own = blocks.stream().filter(b -> b.get("network").asText().equals("127.0.0.1")).findFirst().orElseThrow()
                .get("id").asLong();
        // Der Zwischenspeicher gilt höchstens fünf Sekunden.
        eventually().until(() -> player.get("/api/v1/me").status() == 401);
        assertThat(login(player).status()).isEqualTo(403);
        assertThat(new Client().register().status()).isEqualTo(403);
        assertThat(new Client().get("/api/v1/state").body().get("message").asText()).isEqualTo("Bitte melde dich an.");
        ok(login(admin));

        db.sql("DELETE FROM ip_blocks WHERE id = :id").param("id", own).update();
        eventually().until(() -> player.get("/api/v1/me").status() == 200);
    }

    @Test
    void loginLogShowsUnknownNamesAsFailuresWithoutTheTypedText() {
        Client admin = admin(Role.ADMIN);
        new Client().post("/api/v1/auth/login", Map.of("login", "gibt-es-nicht", "password", "falsches-passwort"));

        JsonNode failed = admin.get(ADMIN + "/security/logins?kind=FAILED").body();

        assertThat(failed.get(0).has("userId")).isFalse();
        assertThat(failed.toString()).doesNotContain("gibt-es-nicht");
        assertThat(admin.get(ADMIN + "/security/logins?kind=ADMIN&q=" + admin.name).body()).isNotEmpty();
        assertThat(admin.get(ADMIN + "/security/addresses").body().at("/0/accounts")).isNotEmpty();
    }

    @Test
    void suspicionsFindFastAndRegularReactions() {
        Client bot = player();
        Client human = player();
        for (Client c : List.of(bot, human)) {
            long vehicle = vehicle(c, station(c));
            db.sql("""
                    WITH m AS (INSERT INTO missions (user_id, org, keyword, description, requirements_json, credits,
                            duration_seconds, geom, address, state, work_remaining_ms, created_at)
                        SELECT :user, 'fire', 'Test', '', '[]', 0, 1, ST_MakePoint(13, 52)::geography, '', 'DONE', 0,
                            now() - n * interval '20 minutes' FROM generate_series(1, 40) n RETURNING id, created_at)
                    INSERT INTO mission_vehicles (mission_id, vehicle_id, state, alarmed_at, arrive_at)
                    SELECT id, :vehicle, 'RELEASED', created_at + CASE WHEN :bot THEN interval '0.4 seconds'
                        ELSE (5 + id % 37) * interval '1 second' END, now() FROM m""")
                    .param("user", c.id).param("vehicle", vehicle).param("bot", c == bot).update();
        }

        List<JsonNode> found = admin(Role.ADMIN).get(ADMIN + "/security/suspicions").body().findParents("kind");

        assertThat(found).anySatisfy(s -> {
            assertThat(s.get("userId").asLong()).isEqualTo(bot.id);
            assertThat(s.get("kind").asText()).isEqualTo("FAST");
        });
        assertThat(found).noneMatch(s -> s.get("userId").asLong() == human.id);
    }

    @Test
    void addressesOfOneIpv6ConnectionCountTogether() {
        List<Client> a = alliance(2);
        for (int i = 0; i < 2; i++) {
            db.sql("DELETE FROM login_log WHERE user_id = :id").param("id", a.get(i).id).update();
            db.sql("INSERT INTO login_log (user_id, ip, user_agent, kind) SELECT :id, :ip, 'Test', kind FROM login_log "
                            + "WHERE kind <> 'FAILED' LIMIT 1")
                    .param("id", a.get(i).id).param("ip", "2001:db8:7:7::" + (i + 1)).update();
        }
        // Die Liste zeigt die höchsten Einzahlungen zuerst.
        ok(a.get(1).post("/api/v1/alliance/donations", Map.of("amount", 1000)));
        Client admin = admin(Role.ADMIN);

        assertThat(admin.get(ADMIN + "/security/addresses").body().findValuesAsText("ip")).contains("2001:db8:7:7::/64");
        assertThat(admin.get(ADMIN + "/security/suspicions").body().findParents("kind")).anySatisfy(s ->
                assertThat(s.get("userId").asLong()).isEqualTo(a.get(1).id));
    }

    @Test
    void sharedAddressInOneAllianceIsReportedWithItsDonations() {
        List<Client> a = alliance(2);
        ok(a.get(1).post("/api/v1/alliance/donations", Map.of("amount", 1000)));

        List<JsonNode> found = admin(Role.ADMIN).get(ADMIN + "/security/suspicions").body().findParents("kind");

        assertThat(found).anySatisfy(s -> {
            assertThat(s.get("userId").asLong()).isEqualTo(a.get(1).id);
            assertThat(s.get("kind").asText()).isEqualTo("SHARED_IP");
            assertThat(s.get("detail").asText()).contains(a.get(0).name);
        });
    }

    @Test
    void textsNeedTheirPlaceholderAndCallsignsTheirNumber() {
        Client editor = admin(Role.CONTENT_EDITOR);
        List<String> before = settings.getStrings("texts.radio.escalated");
        String path = ADMIN + "/texts/texts.radio.escalated";
        assertThat(editor.send("PUT", path, Map.of("values", List.of("Lage ernst")), true).status()).isEqualTo(400);
        assertThat(editor.send("PUT", path, Map.of("values", List.of(" ")), true).status()).isEqualTo(400);
        assertThat(editor.send("PUT", ADMIN + "/texts/staff.salary", Map.of("values", List.of("1")), true).status())
                .isEqualTo(404);
        ok(editor.send("PUT", path, Map.of("values", List.of("Jetzt {lage}!")), true));
        assertThat(settings.text("texts.radio.escalated", "lage", "Vollbrand")).isEqualTo("Jetzt Vollbrand!");
        ok(editor.send("PUT", path, Map.of("values", before), true));

        JsonNode scheme = editor.get(ADMIN + "/callsigns").body().get("schemes").get(0);
        String callsigns = ADMIN + "/callsigns/" + scheme.get("key").asText();
        Map<String, String> patterns = new java.util.HashMap<>();
        scheme.get("patterns").fields().forEachRemaining(e -> patterns.put(e.getKey(), e.getValue().asText()));
        Map<String, String> codes = new java.util.HashMap<>();
        scheme.get("codes").fields().forEachRemaining(e -> codes.put(e.getKey(), e.getValue().asText()));
        ok(editor.send("PUT", callsigns, Map.of("patterns", patterns, "codes", codes), true));
        for (String bad : List.of("Florian {ort}", "Florian {stadt} {nr}", "Florian {nr", "{nr:9}")) {
            Map<String, String> changed = new java.util.HashMap<>(patterns);
            changed.put("fire", bad);
            assertThat(editor.send("PUT", callsigns, Map.of("patterns", changed, "codes", codes), true).status()).as(bad).isEqualTo(400);
        }
        Map<String, String> withDeleted = new java.util.HashMap<>(codes);
        withDeleted.put("raumschiff", "1");
        JsonNode saved = editor.send("PUT", callsigns, Map.of("patterns", patterns, "codes", withDeleted), true).body();
        assertThat(saved.get("schemes").get(0).get("codes").has("raumschiff")).as("Kennung eines gelöschten Typs fällt weg").isFalse();
        for (Map<String, String> bad : List.of(Map.of("lf-20", "<b>"), Map.of("lf-20", "1".repeat(21)))) {
            assertThat(editor.send("PUT", callsigns, Map.of("patterns", patterns, "codes", bad), true).status()).isEqualTo(400);
        }
        assertThat(editor.send("PUT", callsigns, Map.of("patterns", Map.of("fire", "{nr}"), "codes", codes), true).status()).isEqualTo(400);
    }

    @Test
    void uploadedIconIsServedPubliclyAndDeletedOnlyWhenUnused() throws Exception {
        Client editor = admin(Role.CONTENT_EDITOR);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(50, 50, BufferedImage.TYPE_INT_ARGB), "png", png);
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + ADMIN + "/icons?name=Drehleiter"))
                .header("Content-Type", "image/png").header("X-XSRF-TOKEN", editor.cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(png.toByteArray())).build();
        var uploaded = editor.http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(uploaded.statusCode()).as(uploaded.body()).isEqualTo(200);
        JsonNode icon = mapper.readTree(uploaded.body()).get(0);
        long id = icon.get("id").asLong();

        var image = new Client().http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port
                + "/api/v1/icons/" + id + ".png")).build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(image.statusCode()).isEqualTo(200);
        assertThat(image.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(image.headers().firstValue("Cache-Control").orElse("")).contains("immutable");

        String old = db.sql("SELECT icon FROM vehicle_types WHERE key = 'lf-20'").query(String.class).single();
        db.sql("UPDATE vehicle_types SET icon = :icon WHERE key = 'lf-20'").param("icon", icon.get("ref").asText()).update();
        assertThat(editor.send("DELETE", ADMIN + "/icons/" + id, null, true).status()).isEqualTo(409);
        db.sql("UPDATE vehicle_types SET icon = :icon WHERE key = 'lf-20'").param("icon", old).update();
        ok(editor.send("DELETE", ADMIN + "/icons/" + id, null, true));
        assertThat(new Client().get("/api/v1/icons/" + id + ".png").status()).isEqualTo(404);
    }
}
