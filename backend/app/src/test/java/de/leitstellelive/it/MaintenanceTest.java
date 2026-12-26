package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

class MaintenanceTest extends IntegrationTest {

    @Autowired
    ApplicationContext context;

    @AfterEach
    void end() {
        settings.set("system.maintenance", false);
    }

    @Test
    void maintenanceLocksOutPlayersButNotStaff() {
        Client player = player();
        Client staff = player();
        db.sql("UPDATE users SET role = 'ADMIN' WHERE id = :id").param("id", staff.id).update();
        // Die Rolle steht in der Sitzung, deshalb neu anmelden.
        assertThat(staff.post("/api/v1/auth/login", Map.of("login", staff.name, "password", PASSWORD)).status())
                .isEqualTo(200);

        settings.set("system.maintenance", true);

        var blocked = player.get("/api/v1/state");
        assertThat(blocked.status()).isEqualTo(503);
        assertThat(blocked.body().get("maintenance").asBoolean()).isTrue();
        assertThat(player.build(BERLIN).status()).isEqualTo(503);
        assertThat(new Client().register().status()).isEqualTo(503);
        assertThat(player.get("/api/v1/config").status()).isEqualTo(200);
        assertThat(staff.get("/api/v1/state").status()).isEqualTo(200);
    }

    /** Der Installer meldet ein Update, danach steht es bis zum Neustart im Stand jedes Spielers. */
    @Test
    void theInstallerAnnouncesAnUpdate() throws Exception {
        Client player = player();
        assertThat(player.get("/api/v1/state").body().get("world").hasNonNull("updateAt")).isFalse();
        assertThat(announce("falsch", true)).isEqualTo(403);
        Object controller = context.getBean("internalController");
        ReflectionTestUtils.setField(controller, "token", "test-token");
        try {
            assertThat(announce("test-token", true)).isEqualTo(200);
            assertThat(player.get("/api/v1/state").body().get("world").hasNonNull("updateAt")).isTrue();
            assertThat(announce("test-token", false)).isEqualTo(200);
            assertThat(player.get("/api/v1/state").body().get("world").hasNonNull("updateAt")).isFalse();
        } finally {
            ReflectionTestUtils.setField(controller, "token", "");
        }
    }

    private int announce(String token, boolean soon) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/internal/update?soon=" + soon))
                .header("X-Internal-Token", token).POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }
}
