package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.recruiting.AiSettings;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

/** Seite „Server und KI“: Aufträge, Auskünfte und Einrichtung der KI. */
class ServerTest extends AdminFixtures {

    private static final String SERVER = ADMIN + "/server";
    private static final String AI = ADMIN + "/ai";
    private static final String KEY = "gsk_geheimer-Schluessel.1234";

    @Value("${app.task-requests}")
    Path requests;
    @Value("${app.task-status}")
    Path status;
    @Autowired
    AiSettings aiSettings;
    private final List<String> sentKeys = new ArrayList<>();
    private HttpServer provider;
    private String url;

    @BeforeEach
    void prepareServer() throws IOException {
        Files.createDirectories(requests);
        Files.writeString(status, "{\"backups\":[]}");
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/models", exchange -> {
            sentKeys.add(exchange.getRequestHeaders().getFirst("Authorization"));
            boolean known = sentKeys.get(sentKeys.size() - 1).equals("Bearer " + KEY);
            answer(exchange, known ? 200 : 401, "{\"data\":[{\"id\":\"b/modell\"},{\"id\":\"a-modell\"},{\"id\":\"<script>\"}]}");
        });
        provider.createContext("/v1/chat/completions", exchange -> answer(exchange, 200, "{\"choices\":[{\"finish_reason\":\"stop\","
                + "\"message\":{\"content\":\"{\\\"strength\\\":4,\\\"reason\\\":\\\"Gut geplant.\\\"}\"}}]}"));
        provider.start();
        url = "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1";
    }

    private static void answer(com.sun.net.httpserver.HttpExchange exchange, int code, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    @AfterEach
    void cleanUp() throws IOException {
        provider.stop(0);
        // Legt den Zustand ohne KI an und verwirft den Zwischenspeicher.
        aiSettings.off();
        db.sql("DELETE FROM ai_settings").update();
        for (Path file : List.of(requests.resolve("request"), requests.resolve("info"), status, status.resolveSibling("info"))) {
            Files.deleteIfExists(file);
        }
    }

    private String order(Response response) throws IOException {
        ok(response);
        String text = Files.readString(requests.resolve("request"));
        Files.delete(requests.resolve("request"));
        return text;
    }

    @Test
    void ordersReachTheServerAndBadValuesDoNot() throws IOException {
        Client owner = admin(Role.OWNER);
        assertThat(order(owner.post(SERVER + "/restart", null))).isEqualTo("restart");
        assertThat(order(owner.post(SERVER + "/memory", Map.of("app", 4, "routing", 6)))).isEqualTo("memory 4 6");
        assertThat(order(owner.post(SERVER + "/setup", Map.of("domain", "Spiel.Example.de", "email", "a@example.de", "port", 80))))
                .isEqualTo("setup spiel.example.de a@example.de 80");
        assertThat(order(owner.post(SERVER + "/setup", Map.of("domain", "", "email", "", "port", 8090))))
                .isEqualTo("setup keine - 8090");
        String region = "https://download.geofabrik.de/europe/germany/bremen-latest.osm.pbf";
        assertThat(order(owner.post(ADMIN + "/system/routing", Map.of("url", region)))).isEqualTo("routing " + region);
        assertThat(order(owner.post(ADMIN + "/system/routing", null))).isEqualTo("routing");

        for (Map<String, Object> bad : List.<Map<String, Object>>of(
                Map.of("domain", "spiel.example.de", "email", "", "port", 80),
                Map.of("domain", "spiel example.de", "email", "a@example.de", "port", 80),
                Map.of("domain", "spiel.example.de\nrestore", "email", "a@example.de", "port", 80),
                Map.of("domain", "-x.example.de", "email", "a@example.de", "port", 80),
                Map.of("domain", "spiel.example.de", "email", "--purge@example.de", "port", 80),
                Map.of("domain", "", "email", "", "port", 5432), Map.of("domain", "", "email", "", "port", 443))) {
            assertThat(owner.post(SERVER + "/setup", bad).status()).as(bad.toString()).isEqualTo(400);
        }
        assertThat(owner.post(SERVER + "/memory", Map.of("app", 0, "routing", 6)).status()).isEqualTo(400);
        for (String bad : List.of("https://boese.example/x-latest.osm.pbf", region + " --purge", "file:///etc/passwd")) {
            assertThat(owner.post(ADMIN + "/system/routing", Map.of("url", bad)).status()).as(bad).isEqualTo(400);
        }
        assertThat(owner.post(SERVER + "/update", null).status()).as("GitHub nicht erreichbar").isEqualTo(409);
        assertThat(Files.exists(requests.resolve("request"))).isFalse();
        assertThat(owner.get(ADMIN + "/audit?type=system&target=setup").body()).hasSize(2);
    }

    @Test
    void theServerAnswersWithItsStateAndLogs() throws Exception {
        // Von früheren Tests kann eine Anfrage liegen, auf die niemand geantwortet hat.
        Files.deleteIfExists(requests.resolve("info"));
        Client owner = admin(Role.OWNER);
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        Thread root = new Thread(() -> {
            // Steht für leitstelle-live info. Die erste Antwort gehört zu einer alten Anfrage.
            try {
                Files.writeString(status.resolveSibling("info"), "0000000000000000\nalt");
                while (!Thread.interrupted()) {
                    Path request = requests.resolve("info");
                    if (Files.exists(request)) {
                        String[] parts = Files.readString(request).split(" ");
                        Files.delete(request);
                        asked.add(parts[1]);
                        Files.writeString(status.resolveSibling("info"), parts[0] + "\n"
                                + (parts[1].equals("status") ? "{\"domain\":\"spiel.example.de\"}" : "Zeile 1\nZeile 2"));
                    }
                    Thread.sleep(20);
                }
            } catch (IOException | InterruptedException e) {
                // Ende des Tests
            }
        });
        root.start();
        try {
            JsonNode state = owner.get(SERVER).body();
            assertThat(state.at("/server/domain").asText()).isEqualTo("spiel.example.de");
            assertThat(state.at("/tasks/available").asBoolean()).isTrue();
            assertThat(owner.get(SERVER + "/logs/INSTALL").body().get("text").asText()).isEqualTo("Zeile 1\nZeile 2");
            assertThat(owner.get(SERVER + "/logs/passwd").status()).isBetween(400, 404);
            assertThat(asked).containsExactly("status", "log-install");
        } finally {
            root.interrupt();
            root.join();
        }
    }

    @Test
    void aiIsSetUpWithoutEverShowingTheKey() {
        Client owner = admin(Role.OWNER);
        assertThat(owner.get(AI).body().get("active").asBoolean()).isFalse();
        assertThat(owner.post(AI + "/test", Map.of("text", "Tag der offenen Tür")).status()).isEqualTo(409);
        assertThat(owner.post(AI + "/models", Map.of("key", "falscher-schluessel", "url", url)).body().get("message").asText())
                .contains("lehnt den API-Schlüssel ab");
        for (String bad : List.of("file:///etc/passwd", "ftp://x.example", "https://a:b@x.example", "kein url")) {
            assertThat(owner.post(AI + "/models", Map.of("key", KEY, "url", bad)).status()).as(bad).isEqualTo(400);
        }
        assertThat(owner.post(AI + "/models", Map.of("key", KEY, "url", url)).body().toString())
                .isEqualTo("[\"a-modell\",\"b/modell\"]");

        Response saved = owner.send("PUT", AI, Map.of("key", KEY, "url", url, "model", "b/modell"), true);
        ok(saved);
        assertThat(saved.body().get("active").asBoolean()).isTrue();
        assertThat(aiSettings.current().key()).isEqualTo(KEY);
        JsonNode result = owner.post(AI + "/test", Map.of("text", "Tag der offenen Tür")).body();
        assertThat(result.at("/rating/strength").asInt()).isEqualTo(4);

        // Ohne neuen Schlüssel geht der gespeicherte nur an dieselbe Adresse.
        ok(owner.post(AI + "/models", Map.of("key", "", "url", url)));
        sentKeys.clear();
        assertThat(owner.post(AI + "/models", Map.of("key", "", "url", url + "/")).status()).isEqualTo(400);
        assertThat(sentKeys).isEmpty();

        String everything = owner.get(AI).body() + owner.get(ADMIN + "/audit?type=system&target=ai").body().toString();
        assertThat(everything).contains("b/modell").doesNotContain(KEY);
        ok(owner.send("DELETE", AI, null, true));
        assertThat(owner.get(AI).body().get("hasKey").asBoolean()).isFalse();
        assertThat(aiSettings.current().active()).isFalse();
    }

    @Test
    void onlyTheOwnerSeesServerAndAi() {
        Client admin = admin(Role.ADMIN);
        for (String path : List.of(SERVER, SERVER + "/logs/APP", SERVER + "/release", AI)) {
            assertThat(admin.get(path).status()).as(path).isEqualTo(403);
        }
        for (String path : List.of(SERVER + "/restart", SERVER + "/update", AI + "/test")) {
            assertThat(admin.post(path, Map.of("text", "x")).status()).as(path).isEqualTo(403);
        }
        assertThat(admin.post(ADMIN + "/team/members", member("Neu." + admin.id, "ADMIN")).status()).isEqualTo(403);
    }

    @Test
    void ownerCreatesTeamAccounts() {
        Client owner = admin(Role.OWNER);
        String name = "Neu." + owner.id;
        assertThat(owner.post(ADMIN + "/team/members", member(name, "PLAYER")).status()).isEqualTo(400);
        assertThat(owner.post(ADMIN + "/team/members", member("x", "SUPPORT")).status()).isEqualTo(400);
        Response created = owner.post(ADMIN + "/team/members", member(name, "SUPPORT"));
        ok(created);
        assertThat(owner.post(ADMIN + "/team/members", member(name, "SUPPORT")).status()).isEqualTo(409);

        Client fresh = new Client();
        ok(fresh.post("/api/v1/auth/login", Map.of("login", name, "password", created.body().get("password").asText())));
        assertThat(audit(owner, "player", created.body().get("id").asLong()).get(0).get("action").asText())
                .isEqualTo("Teamkonto angelegt");
        assertThat(audit(owner, "player", created.body().get("id").asLong()).toString())
                .doesNotContain(created.body().get("password").asText());
    }

    private static Map<String, Object> member(String name, String role) {
        return Map.of("login", Map.of("name", name, "email", name + "@example.org"), "role", role);
    }

    @Test
    void theOwnerPlansAnUpdateAndPlayersSeeIt() {
        Client owner = admin(Role.OWNER);
        Client player = player();
        java.time.Instant at = java.time.Instant.now().plusSeconds(7200).truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        ok(owner.send("PUT", SERVER + "/update/plan", Map.of("at", at.toString()), true));
        assertThat(owner.get(SERVER).body().path("plannedAt").asText()).isEqualTo(at.toString());
        assertThat(player.get("/api/v1/world").body().path("plannedUpdateAt").asText()).isEqualTo(at.toString());
        assertThat(owner.send("PUT", SERVER + "/update/plan", Map.of("at", "2020-01-01T00:00:00Z"), true).status()).isEqualTo(400);
        ok(owner.send("PUT", SERVER + "/update/plan", Map.of(), true));
        assertThat(owner.get(SERVER).body().has("plannedAt")).isFalse();
    }
}
