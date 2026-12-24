package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class AuthTest extends IntegrationTest {

    @Test
    void registerStartsSessionAndLoginWorksFromNewClient() {
        Client first = player();
        assertThat(first.cookie("LLSESSION")).isNotNull();
        assertThat(first.get("/api/v1/me").body().get("name").asText()).isEqualTo(first.name);

        Client second = new Client();
        var login = second.post("/api/v1/auth/login", Map.of("login", first.name, "password", PASSWORD));
        assertThat(login.status()).isEqualTo(200);
        assertThat(second.get("/api/v1/me").status()).isEqualTo(200);
    }

    @Test
    void postWithoutCsrfTokenIsForbidden() {
        Client anonymous = new Client();
        assertThat(anonymous.send("POST", "/api/v1/auth/login",
                Map.of("login", "x", "password", "y"), false).status()).isEqualTo(403);
        Client loggedIn = player();
        assertThat(loggedIn.send("PUT", "/api/v1/me/speed", Map.of("speed", 0), false).status()).isEqualTo(403);
    }

    @Test
    void anonymousRequestIsUnauthorized() {
        assertThat(new Client().get("/api/v1/state").status()).isEqualTo(401);
    }

    @Test
    void wrongPasswordOrUnknownUserIsUnauthorized() {
        Client player = player();
        Client other = new Client();
        assertThat(other.post("/api/v1/auth/login", Map.of("login", player.name, "password", "falsches-passwort"))
                .status()).isEqualTo(401);
        assertThat(other.post("/api/v1/auth/login", Map.of("login", uniqueName(), "password", PASSWORD))
                .status()).isEqualTo(401);
        assertThat(other.get("/api/v1/me").status()).isEqualTo(401);
    }

    @Test
    void tooManyAttemptsNameTheWaitingTimeAndASuccessStartsAgain() {
        Client player = player();
        Client other = new Client();
        Map<String, String> wrong = Map.of("login", player.name, "password", "falsches-passwort");
        Map<String, String> right = Map.of("login", player.name, "password", PASSWORD);
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 7; i++) {
                assertThat(other.post("/api/v1/auth/login", wrong).status()).isEqualTo(401);
            }
            assertThat(other.post("/api/v1/auth/login", right).status()).isEqualTo(200);
        }
        for (int i = 0; i < 8; i++) {
            other.post("/api/v1/auth/login", wrong);
        }
        var blocked = other.post("/api/v1/auth/login", right);
        assertThat(blocked.status()).isEqualTo(429);
        assertThat(blocked.body().get("message").asText()).isEqualTo("Zu viele Anfragen. Bitte warte noch 15 Minuten.");
    }

    @Test
    void duplicateNameIsRejectedCaseInsensitively() {
        Client player = player();
        var response = new Client().post("/api/v1/auth/register", Map.of("name", player.name.toUpperCase(),
                "email", uniqueName() + "@example.org", "password", PASSWORD));
        assertThat(response.status()).isEqualTo(409);
    }

    @Test
    void newPasswordEndsAllSessionsButKeepsRole() {
        Client player = player();
        assertThat(users.resetPassword(player.name, "ganz-neues-passwort")).isTrue();
        assertThat(player.get("/api/v1/me").status()).isEqualTo(401);

        Client again = new Client();
        assertThat(again.post("/api/v1/auth/login", Map.of("login", player.name, "password", PASSWORD))
                .status()).isEqualTo(401);
        assertThat(again.post("/api/v1/auth/login", Map.of("login", player.name, "password", "ganz-neues-passwort"))
                .status()).isEqualTo(200);
        assertThat(again.get("/api/v1/me").body().get("role").asText()).isEqualTo("PLAYER");
    }

    @Test
    void banEndsRunningSession() {
        Client player = player();
        db.sql("UPDATE users SET banned_until = now() + interval '1 day' WHERE id = :id").param("id", player.id).update();
        assertThat(player.get("/api/v1/me").status()).isEqualTo(401);
    }
}
