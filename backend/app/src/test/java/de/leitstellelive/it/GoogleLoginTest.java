package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.users.LoginSettings;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

/** Registrieren und Anmelden mit Google, das hier ein kleiner Server im Test spielt. */
class GoogleLoginTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/login-setup";
    private static final String ID = "12345-abc.apps.googleusercontent.com";
    private static final String SECRET = "nur-fuer-tests-kein-secret";
    private static final String CALLBACK = "/api/v1/auth/google/callback?code=gut&state=";

    @Autowired
    LoginSettings logins;
    @Value("${app.google-token-url}")
    private String url;
    private HttpServer google;
    private Client owner;
    /** Wer bei Google zustimmt. */
    private volatile String subject;
    private volatile String email;
    private volatile boolean verified = true;

    @BeforeEach
    void start() throws IOException {
        google = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), URI.create(url).getPort()), 0);
        google.createContext("/token", e -> {
            String body = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            boolean fits = body.contains("client_secret=" + SECRET) && body.contains("code=gut") && body.contains("client_id=" + ID);
            answer(e, fits ? 200 : 400, fits ? "{\"access_token\":\"nur-kurz\"}" : "{\"error\":\"invalid_grant\"}");
        });
        google.createContext("/user", e -> answer(e, 200, "{\"sub\":\"" + subject + "\",\"name\":\"Lena M\u00fcller!\",\"email\":\"" + email
                + "\",\"email_verified\":" + verified + "}"));
        google.start();
        subject = "sub-" + uniqueName();
        email = subject + "@example.org";
        owner = admin(Role.OWNER);
        ObjectNode options = (ObjectNode) owner.get(ADMIN + "/discord").body().get("options");
        options.put("gameUrl", "https://spiel.example.org");
        ok(owner.send("PUT", ADMIN + "/discord/options", options, true));
    }

    @AfterEach
    void stop() {
        google.stop(0);
        logins.save(new LoginSettings.Config(true, true, "", ""));
        db.sql("DELETE FROM discord_settings").update();
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private void configure() {
        ok(owner.send("PUT", PATH, Map.of("discord", true, "google", true, "googleId", ID, "googleSecret", SECRET), true));
    }

    private String begin(Client client, String path) {
        Response page = client.post(path, Map.of("password", PASSWORD));
        ok(page);
        return page.body().get("url").asText().replaceAll(".*[?&]state=([^&]+).*", "$1");
    }

    private String through(Client client) throws Exception {
        return location(client, CALLBACK + begin(client, "/api/v1/auth/external/google"));
    }

    private String location(Client client, String path) throws Exception {
        var answer = client.http.send(java.net.http.HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(answer.statusCode()).as("%s", answer.body()).isEqualTo(302);
        return answer.headers().firstValue("Location").orElseThrow();
    }

    @Test
    void ownerSetsItUpAndNeverSeesTheSecretAgain() {
        assertThat(admin(Role.ADMIN).get(PATH).status()).isEqualTo(403);
        assertThat(new Client().get("/api/v1/config").body().get("logins")).isEmpty();
        assertThat(new Client().post("/api/v1/auth/external/google", null).status()).as("nicht eingerichtet").isEqualTo(409);
        assertThat(owner.get(PATH).body().get("redirect").asText()).isEqualTo("https://spiel.example.org/api/v1/auth/google/callback");
        assertThat(owner.send("PUT", PATH, Map.of("google", true, "googleId", "falsch", "googleSecret", SECRET), true).status()).isEqualTo(400);
        assertThat(owner.send("PUT", PATH, Map.of("google", true, "googleId", ID), true).status()).as("ohne Secret").isEqualTo(400);
        configure();
        Response kept = owner.send("PUT", PATH, Map.of("discord", true, "google", true, "googleId", ID, "googleSecret", ""), true);
        ok(kept);
        assertThat(kept.body().toString()).doesNotContain(SECRET).contains("\"hasSecret\":true", "GOOGLE");
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE concat(before_json, after_json) LIKE '%" + SECRET + "%'")
                .query(Long.class).single()).isZero();
        assertThat(new Client().get("/api/v1/config").body().get("logins").toString()).isEqualTo("[\"GOOGLE\"]");
        ok(owner.send("PUT", PATH, Map.of("discord", true, "google", false, "googleId", ID), true));
        assertThat(new Client().get("/api/v1/config").body().get("logins")).isEmpty();
    }

    @Test
    void newPlayersOnlyChooseTheirName() throws Exception {
        configure();
        Client client = new Client();
        assertThat(client.post("/api/v1/auth/register/external", Map.of("name", client.name)).status()).as("ohne Google").isEqualTo(409);
        String nonce = begin(client, "/api/v1/auth/external/google");
        assertThat(location(new Client(), CALLBACK + nonce)).as("fremde Sitzung").isEqualTo("/?anmeldung=fehler");
        assertThat(location(client, CALLBACK + nonce)).isEqualTo("/?anmeldung=neu");
        assertThat(client.get("/api/v1/me").status()).as("noch kein Konto").isEqualTo(401);
        var pending = client.get("/api/v1/auth/external").body().get("pending");
        assertThat(pending.get("name").asText()).isEqualTo("Lena_M\u00fcller");
        assertThat(pending.get("email").asText()).isEqualTo(email);

        assertThat(client.post("/api/v1/auth/register/external", Map.of("name", "x")).status()).isEqualTo(400);
        assertThat(client.post("/api/v1/auth/register/external", Map.of("name", owner.name)).status()).as("vergeben").isEqualTo(409);
        ok(client.post("/api/v1/auth/register/external", Map.of("name", client.name)));
        assertThat(client.get("/api/v1/me").body().get("name").asText()).isEqualTo(client.name);
        var account = client.get("/api/v1/me/account").body();
        assertThat(account.get("verified").asBoolean()).isTrue();
        assertThat(account.get("password").asBoolean()).isFalse();
        assertThat(account.get("reward").asLong()).as("nur über Discord").isZero();

        // Ohne Passwort kommt niemand über das Formular hinein, und der letzte Weg bleibt.
        for (String typed : new String[] {"", PASSWORD}) {
            assertThat(new Client().post("/api/v1/auth/login", Map.of("login", client.name, "password", typed)).status()).isEqualTo(401);
        }
        assertThat(client.send("DELETE", "/api/v1/me/logins/google", null, true).status()).isEqualTo(409);

        Client again = new Client();
        assertThat(through(again)).isEqualTo("/");
        assertThat(again.get("/api/v1/me").body().get("name").asText()).isEqualTo(client.name);
        // Das erste eigene Passwort nimmt den Anbieter nicht weg.
        users.setPassword(client.get("/api/v1/me").body().path("id").asLong(again.get("/api/v1/me").body().get("id").asLong()), PASSWORD);
        assertThat(through(new Client())).isEqualTo("/");
        db.sql("UPDATE users SET banned_until = now() + interval '1 day', ban_reason = 'Test' WHERE name = :name").param("name", client.name).update();
        Client banned = new Client();
        assertThat(through(banned)).isEqualTo("/?anmeldung=grund");
        assertThat(banned.get("/api/v1/auth/external").body().get("error").asText()).contains("gesperrt", "Test");
        assertThat(banned.get("/api/v1/auth/external").body().has("error")).as("nur einmal").isFalse();
        assertThat(banned.get("/api/v1/me").status()).isEqualTo(401);
    }

    @Test
    void anExistingAccountIsNeverTakenOverButCanBeConnected() throws Exception {
        configure();
        Client player = player();
        email = player.name + "@example.org";
        Client stranger = new Client();
        assertThat(through(stranger)).isEqualTo("/?anmeldung=neu");
        Response refused = stranger.post("/api/v1/auth/register/external", Map.of("name", stranger.name));
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body().get("message").asText()).contains("schon ein Konto");

        assertThat(player.post("/api/v1/me/logins/google", Map.of("password", "falsch-falsch")).status()).isEqualTo(400);
        assertThat(location(player, CALLBACK + begin(player, "/api/v1/me/logins/google"))).isEqualTo("/?anmeldung=verbunden");
        assertThat(player.get("/api/v1/me/account").body().get("logins").toString()).isEqualTo("[\"GOOGLE\"]");
        Client other = player();
        assertThat(location(other, CALLBACK + begin(other, "/api/v1/me/logins/google"))).as("gehört schon jemandem").isEqualTo("/?anmeldung=grund");
        Client again = new Client();
        assertThat(through(again)).isEqualTo("/");
        assertThat(again.get("/api/v1/me").body().get("name").asText()).isEqualTo(player.name);
        assertThat(owner.get(ADMIN + "/players/" + player.id).body().at("/account/logins").toString()).contains("GOOGLE");
        // Ein neues Passwort sperrt auch jemanden aus, der seinen eigenen Zugang angehängt hat.
        users.setPassword(player.id, "ganz-neues-passwort");
        assertThat(through(new Client())).isEqualTo("/?anmeldung=neu");
    }

    @Test
    void unconfirmedAddressesAndClosedRegistrationCount() throws Exception {
        configure();
        verified = false;
        Client client = new Client();
        assertThat(through(client)).isEqualTo("/?anmeldung=neu");
        assertThat(client.get("/api/v1/auth/external").body().get("pending").has("email")).isFalse();
        settings.set("system.registrationOpen", false);
        try {
            assertThat(client.post("/api/v1/auth/register/external", Map.of("name", client.name)).status()).isEqualTo(403);
            assertThat(through(new Client())).isEqualTo("/?anmeldung=geschlossen");
        } finally {
            settings.set("system.registrationOpen", true);
        }
        assertThat(location(client, "/api/v1/auth/google/callback?error=access_denied&state=" + begin(client, "/api/v1/auth/external/google")))
                .isEqualTo("/?anmeldung=abgebrochen");
    }
}
