package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.mail.MailSettings;
import de.leitstellelive.users.Role;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Mailversand und „Passwort vergessen“ per E-Mail, mit einem kleinen Mailserver im Test. */
class MailTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/mail";
    private static final String FRESH = "ganz-neues-passwort";

    @Autowired
    MailSettings mail;
    private final List<String> received = new CopyOnWriteArrayList<>();
    private ServerSocket server;

    @BeforeEach
    void start() throws IOException {
        server = new ServerSocket(0);
        Thread thread = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket socket = server.accept()) {
                    talk(socket);
                } catch (IOException e) {
                    // Der Test ist zu Ende.
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    @AfterEach
    void stop() throws IOException {
        server.close();
        mail.off();
    }

    private void talk(Socket socket) throws IOException {
        var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        var out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        out.print("220 test\r\n");
        out.flush();
        for (String line = in.readLine(); line != null; line = in.readLine()) {
            if (line.equals("DATA")) {
                out.print("354 los\r\n");
                out.flush();
                StringBuilder text = new StringBuilder();
                for (line = in.readLine(); !line.equals("."); line = in.readLine()) {
                    text.append(line).append('\n');
                }
                // Lange Zeilen kommen umbrochen an.
                received.add(text.toString().replace("=\n", ""));
            }
            out.print(line.equals("QUIT") ? "221 ok\r\n" : "250 ok\r\n");
            out.flush();
        }
    }

    private Map<String, Object> body(String security, String username, String password) {
        return new HashMap<>(Map.of("host", "127.0.0.1", "port", server.getLocalPort(), "security", security, "username", username,
                "password", password, "sender", "spiel@example.org"));
    }

    private List<String> mails(String word) {
        return received.stream().filter(m -> m.contains(word)).toList();
    }

    /** Nach dem Registrieren geht zusätzlich eine Mail zum Bestätigen der Adresse hinaus. */
    private String code(int count) {
        return code("angefordert", count);
    }

    private String code(String word, int count) {
        eventually().until(() -> mails(word).size() == count);
        String mail = mails(word).get(count - 1);
        Matcher code = Pattern.compile("(?m)^([A-Z0-9]{8})$").matcher(mail);
        assertThat(code.find()).as(mail).isTrue();
        return code.group(1);
    }

    private String ask(String login) {
        return new Client().post("/api/v1/auth/forgot", Map.of("login", login)).body().get("request").asText();
    }

    private Response reset(String login, String request, String code) {
        return new Client().post("/api/v1/auth/reset", Map.of("login", login, "request", request, "code", code, "password", FRESH));
    }

    @Test
    void ownerConfiguresTheServerAndNeverSeesThePasswordAgain() {
        Client owner = admin(Role.OWNER);
        assertThat(admin(Role.ADMIN).get(PATH).status()).isEqualTo(403);
        assertThat(owner.get(PATH).body().get("active").asBoolean()).isFalse();
        assertThat(owner.post(PATH + "/test", Map.of("to", "a@example.org")).status()).isEqualTo(409);

        assertThat(owner.send("PUT", PATH, body("NONE", "ich", "streng-geheim"), true).status()).as("offen übertragen").isEqualTo(400);
        Response saved = owner.send("PUT", PATH, body("STARTTLS", "ich", "streng-geheim"), true);
        ok(saved);
        assertThat(saved.body().toString()).doesNotContain("streng-geheim").contains("\"hasPassword\":true");
        ok(owner.send("PUT", PATH, body("TLS", "ich", ""), true));
        assertThat(mail.current().orElseThrow().password()).isEqualTo("streng-geheim");
        var elsewhere = body("TLS", "ich", "");
        elsewhere.put("host", "anderswo.example.org");
        assertThat(owner.send("PUT", PATH, elsewhere, true).status()).as("anderer Server, neues Passwort").isEqualTo(400);
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE concat(before_json, after_json) LIKE '%streng-geheim%'")
                .query(Long.class).single()).isZero();
        assertThat(owner.post(PATH + "/test", Map.of("to", "a@example.org")).body().get("message").asText()).contains("Mailserver");

        ok(owner.send("PUT", PATH, body("NONE", "", ""), true));
        ok(owner.post(PATH + "/test", Map.of("to", "a@example.org")));
        assertThat(received).hasSize(1);
        ok(owner.post(PATH + "/test", Map.of("to", "a@example.org", "christmas", true)));
        ok(owner.post(PATH + "/test", Map.of("to", "a@example.org", "christmas", false)));
        assertThat(received.get(1)).contains("text/plain", "text/html", "Frohe Weihnachten");
        assertThat(received.get(2)).contains("MUSTER24").doesNotContain("Frohe Weihnachten");
        ok(owner.send("DELETE", PATH, null, true));
        assertThat(mail.current()).isEmpty();
    }

    @Test
    void forgottenPasswordIsResetByMail() {
        mail.save(new MailSettings.Config("127.0.0.1", server.getLocalPort(), MailSettings.Security.NONE, "", "", "spiel@example.org"));
        Client player = player();
        Client other = new Client();
        // Ob es das Konto gibt, verrät die Antwort nicht.
        Response unknown = other.post("/api/v1/auth/forgot", Map.of("login", uniqueName()));
        Response known = other.post("/api/v1/auth/forgot", Map.of("login", player.name + "@example.org"));
        assertThat(known.status()).isEqualTo(200).isEqualTo(unknown.status());
        String first = code(1);
        String request = ask(player.name);
        String code = code(2);
        assertThat(received).allMatch(m -> m.contains("To: " + player.name + "@example.org"));

        assertThat(reset(player.name, request, first).status()).as("Code einer anderen Anforderung").isEqualTo(400);
        assertThat(reset(player().name, request, code).status()).as("fremdes Konto").isEqualTo(400);
        assertThat(player.get("/api/v1/me").status()).isEqualTo(200);
        ok(reset(player.name, request, code.substring(0, 4).toLowerCase() + " " + code.substring(4)));
        assertThat(player.get("/api/v1/me").status()).as("alte Sitzung").isEqualTo(401);
        assertThat(other.post("/api/v1/auth/login", Map.of("login", player.name, "password", PASSWORD)).status()).isEqualTo(401);
        ok(other.post("/api/v1/auth/login", Map.of("login", player.name, "password", FRESH)));
        assertThat(reset(player.name, known.body().get("request").asText(), first).status()).as("ältere Codes verfallen").isEqualTo(400);
        assertThat(reset(player.name, request, code).status()).as("nur einmal").isEqualTo(400);
    }

    @Test
    void codesExpireAndTolerateFewTries() {
        mail.save(new MailSettings.Config("127.0.0.1", server.getLocalPort(), MailSettings.Security.NONE, "", "", "spiel@example.org"));
        Client player = player();
        String request = ask(player.name);
        String code = code(1);
        String foreign = ask(player.name);
        String second = code(2);
        for (int i = 0; i < 5; i++) {
            assertThat(reset(player.name, foreign, "FALSCH22").status()).isEqualTo(400);
        }
        assertThat(reset(player.name, foreign, second).status()).as("zu viele Versuche").isEqualTo(400);
        db.sql("UPDATE password_resets SET expires_at = now() - interval '1 second' WHERE user_id = :id").param("id", player.id).update();
        assertThat(reset(player.name, request, code).status()).as("abgelaufen").isEqualTo(400);
        db.sql("UPDATE password_resets SET expires_at = now() + interval '1 minute' WHERE user_id = :id").param("id", player.id).update();
        // Wer nur den Namen kennt, stört die Anforderung des Spielers nicht.
        ok(reset(player.name, request, code));
    }

    private void on() {
        mail.save(new MailSettings.Config("127.0.0.1", server.getLocalPort(), MailSettings.Security.NONE, "", "", "spiel@example.org"));
    }

    @Test
    void anAddressCountsOnlyAfterItsCodeAndPaysOnce() {
        Client player = player();
        String account = "/api/v1/me/account";
        assertThat(player.get(account).body().get("available").asBoolean()).isFalse();
        assertThat(player.send("PUT", "/api/v1/me/email", Map.of("email", player.name + "@example.org"), true).status()).as("ohne Mailversand").isEqualTo(409);
        on();
        // Wie nach dem Registrieren über Discord: keine Adresse, kein Passwort, Credits stehen aus.
        db.sql("UPDATE users SET email = NULL, email_bonus = 'OPEN' WHERE id = :id").param("id", player.id).update();
        assertThat(player.get(account).body().get("reward").asLong()).isEqualTo(10_000);
        assertThat(player.send("PUT", "/api/v1/me/email", Map.of("email", "keine adresse", "password", PASSWORD), true).status()).isEqualTo(400);
        Client other = player();
        assertThat(player.send("PUT", "/api/v1/me/email", Map.of("email", other.name + "@EXAMPLE.org", "password", PASSWORD), true).status()).as("vergeben").isEqualTo(409);
        String mine = "a-" + player.name + "@example.org";
        assertThat(player.send("PUT", "/api/v1/me/email", Map.of("email", mine), true).status()).as("ohne Passwort").isEqualTo(400);
        ok(player.send("PUT", "/api/v1/me/email", Map.of("email", mine, "password", PASSWORD), true));
        eventually().until(() -> received.stream().anyMatch(m -> m.contains("To: " + mine)));
        String mail = received.stream().filter(m -> m.contains("To: " + mine)).findFirst().orElseThrow();
        Matcher found = Pattern.compile("(?m)^([A-Z0-9]{8})$").matcher(mail);
        assertThat(found.find()).isTrue();
        String code = found.group(1);
        assertThat(player.get(account).body().has("email")).as("noch nicht bestätigt").isFalse();
        assertThat(player.post("/api/v1/me/email/confirm", Map.of("code", "AAAAAAAA")).status()).isEqualTo(400);
        assertThat(other.post("/api/v1/me/email/confirm", Map.of("code", code)).status()).as("fremdes Konto").isEqualTo(400);
        long before = credits(player);
        Response done = player.post("/api/v1/me/email/confirm", Map.of("code", code.toLowerCase()));
        ok(done);
        assertThat(done.body().get("credits").asLong()).isEqualTo(10_000);
        assertThat(credits(player)).isEqualTo(before + 10_000);
        assertThat(done.body().at("/account/verified").asBoolean()).isTrue();
        assertThat(player.post("/api/v1/me/email/confirm", Map.of("code", code)).status()).as("nur einmal").isEqualTo(400);

        // Eine andere Adresse braucht das Passwort, bringt nichts mehr ein, und die alte erfährt davon.
        String next = "b-" + player.name + "@example.org";
        assertThat(player.send("PUT", "/api/v1/me/email", Map.of("email", next), true).status()).as("ohne Passwort").isEqualTo(400);
        ok(player.send("PUT", "/api/v1/me/email", Map.of("email", next, "password", PASSWORD), true));
        eventually().until(() -> received.stream().anyMatch(m -> m.contains("To: " + next)));
        found = Pattern.compile("(?m)^([A-Z0-9]{8})$").matcher(received.stream().filter(m -> m.contains("To: " + next)).findFirst().orElseThrow());
        assertThat(found.find()).isTrue();
        assertThat(player.post("/api/v1/me/email/confirm", Map.of("code", found.group(1))).body().get("credits").asLong()).isZero();
        eventually().until(() -> received.stream().filter(m -> m.contains("To: " + mine)).count() == 2);
        assertThat(credits(player)).isEqualTo(before + 10_000);
    }

    @Test
    void registeringSendsACodeForTheAddress() {
        on();
        Client player = player();
        String code = code("Einstellungen", 1);
        assertThat(mails("Einstellungen").get(0)).contains("Willkommen in der Leitstelle", "Hallo " + player.name);
        ok(player.post("/api/v1/me/email/confirm", Map.of("code", code)));
        assertThat(player.get("/api/v1/me/account").body().get("verified").asBoolean()).isTrue();
        assertThat(player.get("/api/v1/me/account").body().get("reward").asLong()).isZero();
    }
}
