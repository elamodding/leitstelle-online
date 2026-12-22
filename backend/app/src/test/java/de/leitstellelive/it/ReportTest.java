package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Rückmeldungen im Einsatzverlauf. */
class ReportTest extends IntegrationTest {

    @Test
    void reportsAppearInStateWithAuthorNewestFirst() {
        Client player = player();
        long mission = mission(player, 30, 100);
        long version = missionView(player, mission).get("version").asLong();

        assertThat(player.report(mission, "  Erste Lage  ").status()).isEqualTo(204);
        assertThat(player.report(mission, "Zweite Lage").status()).isEqualTo(204);

        JsonNode view = missionView(player, mission);
        assertThat(view.get("reports")).extracting(r -> r.get("text").asText())
                .containsExactly("Zweite Lage", "Erste Lage");
        assertThat(view.get("reports")).allSatisfy(r -> {
            assertThat(r.get("author").asText()).isEqualTo(player.name);
            assertThat(r.hasNonNull("createdAt")).isTrue();
        });
        assertThat(view.get("version").asLong()).isGreaterThan(version);
    }

    @Test
    void emptyAndTooLongReportsAreRejected() {
        Client player = player();
        long mission = mission(player, 30, 100);

        assertThat(player.report(mission, "").status()).isEqualTo(400);
        assertThat(player.report(mission, "   \n ").status()).isEqualTo(400);
        assertThat(player.post("/api/v1/missions/" + mission + "/reports", Map.of()).status()).isEqualTo(400);
        assertThat(player.report(mission, "x".repeat(501)).status()).isEqualTo(400);
        assertThat(missionView(player, mission).get("reports")).isEmpty();

        assertThat(player.report(mission, "x".repeat(500)).status()).isEqualTo(204);
    }

    @Test
    void foreignMissionIsNotFound() {
        Client owner = player();
        long mission = mission(owner, 30, 100);
        Client intruder = player();

        assertThat(intruder.report(mission, "Hallo").status()).isEqualTo(404);
        assertThat(missionView(owner, mission).get("reports")).isEmpty();
    }

    @Test
    void finishedMissionTakesNoReports() {
        Client player = player();
        long mission = mission(player, 30, 100);
        db.sql("UPDATE missions SET state = 'DONE', finished_at = now() WHERE id = :id").param("id", mission).update();

        assertThat(player.report(mission, "zu spät").status()).isEqualTo(409);
    }

    @Test
    void controlCharactersAreRejected() {
        Client player = player();
        long mission = mission(player, 30, 100);

        assertThat(player.report(mission, "a\u0000b").status()).isEqualTo(400);
        assertThat(player.report(mission, "a\u0007b").status()).isEqualTo(400);
        assertThat(missionView(player, mission).get("reports")).isEmpty();
    }

    @Test
    void reportsAreRateLimitedPerPlayer() {
        Client player = player();
        long mission = mission(player, 30, 100);
        for (int i = 0; i < 20; i++) {
            assertThat(player.report(mission, "Meldung " + i).status()).isEqualTo(204);
        }

        assertThat(player.report(mission, "eine zu viel").status()).isEqualTo(429);

        Client other = player();
        assertThat(other.report(mission(other, 30, 100), "geht noch").status()).isEqualTo(204);
    }
}
