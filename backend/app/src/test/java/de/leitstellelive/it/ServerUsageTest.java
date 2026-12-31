package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.system.ServerUsage;
import de.leitstellelive.users.Role;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

class ServerUsageTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/server";

    @Autowired
    ServerUsage usage;

    @BeforeEach
    void clean() {
        db.sql("DELETE FROM server_samples").update();
    }

    @Test
    void samplesAreKeptForTwoYearsAndAveragedOverLongPeriods() {
        db.sql("INSERT INTO server_samples SELECT now() - n * interval '5 minutes', 50, 2000, 8000, 300, 1000, 10, 100, 7 "
                + "FROM generate_series(1, 2100) n").update();
        db.sql("INSERT INTO server_samples VALUES (now() - interval '801 days', NULL, 1, 1, 1, 1, 1, 1, 1)").update();
        ReflectionTestUtils.invokeMethod(usage, "sample");
        ReflectionTestUtils.invokeMethod(usage, "sample");
        assertThat(db.sql("SELECT count(*) FROM server_samples WHERE at < now() - interval '800 days'").query(Long.class).single()).isZero();

        Client owner = admin(Role.OWNER);
        JsonNode day = owner.get(PATH + "/usage").body();
        assertThat(day.get("samples").size()).isBetween(286, 290);
        assertThat(day.get("samples").get(0).get("memory").asLong()).isEqualTo(2000);
        assertThat(day.get("now").get("memoryTotal").asLong()).isGreaterThan(day.get("now").get("memory").asLong()).isPositive();
        // Die Übersicht zählt den Zwischenspeicher des Systems genauso wenig mit wie „Auslastung“.
        assertThat(owner.get(ADMIN + "/dashboard").body().at("/system/memoryUsed").asLong())
                .isCloseTo(day.get("now").get("memory").asLong(), within(1L << 30));
        assertThat(day.get("tables")).hasSize(8);
        assertThat(owner.get(PATH + "/usage?days=7").body().get("samples").size()).isLessThan(310);
        assertThat(owner.get(PATH + "/usage?days=91").status()).isEqualTo(400);
    }

    @Test
    void onlyTheOwnerSeesAndCleansTheMemory() {
        Client owner = admin(Role.OWNER);
        Response cleaned = owner.post(PATH + "/clean", Map.of());
        ok(cleaned);
        assertThat(cleaned.body().get("heap").asLong()).isPositive();
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE action = 'Speicher des Spiels aufgeräumt'").query(Long.class).single())
                .isPositive();
        Client other = admin(Role.ADMIN);
        assertThat(other.get(PATH + "/usage").status()).isEqualTo(403);
        assertThat(other.post(PATH + "/clean", Map.of()).status()).isEqualTo(403);
    }
}
