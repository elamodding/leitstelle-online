package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class MaintenanceTest extends IntegrationTest {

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
}
