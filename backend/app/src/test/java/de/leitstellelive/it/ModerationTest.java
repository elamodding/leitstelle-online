package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ModerationTest extends AdminFixtures {

    private static final String MODERATION = ADMIN + "/moderation";

    @AfterEach
    void reset() {
        settings.set("moderation.words", List.of());
        settings.set("feature.chat", true);
    }

    private static Map<String, Object> measure(String measure, Integer days, String reason, boolean delete) {
        Map<String, Object> body = new HashMap<>(Map.of("measure", measure, "delete", delete));
        body.put("reason", reason);
        if (days != null) {
            body.put("until", Instant.now().plusSeconds(days * 86_400L).toString());
        }
        return body;
    }

    private long message(Client author, String text) {
        ok(say(author, text, null));
        return value("SELECT max(id) FROM chat_messages WHERE user_id = :id", author.id, Long.class);
    }

    private JsonNode messageCase(Client moderator, long message) {
        for (JsonNode c : moderator.get(MODERATION + "/reports").body().get("messages")) {
            if (c.get("messageId").asLong() == message) {
                return c;
            }
        }
        return null;
    }

    @Test
    void reportedMessageComesWithContextAndLeadsToAWarning() {
        List<Client> a = alliance(2);
        Client author = a.get(1);
        message(a.get(0), "Vorher");
        long bad = message(author, "Unschön");
        message(a.get(0), "Danach");
        ok(a.get(0).post("/api/v1/chat/" + bad + "/report", null));
        Client moderator = admin(Role.MODERATOR);

        JsonNode found = messageCase(moderator, bad);
        assertThat(found.get("context")).hasSize(3);
        assertThat(found.at("/context/1/reported").asBoolean()).isTrue();
        assertThat(found.at("/subject/id").asLong()).isEqualTo(author.id);
        assertThat(found.at("/reporters/0/name").asText()).isEqualTo(a.get(0).name);

        ok(moderator.post(MODERATION + "/messages/" + bad + "/resolve", measure("WARN", null, "Bitte freundlich", true)));

        assertThat(messageCase(moderator, bad)).isNull();
        assertThat(value("SELECT deleted_by IS NOT NULL FROM chat_messages WHERE id = :id", bad, Boolean.class)).isTrue();
        assertThat(author.get("/api/v1/inbox").body().get(0).get("title").asText()).isEqualTo("Verwarnung");
        JsonNode warnings = detail(moderator, author).get("warnings");
        assertThat(warnings).hasSize(1);
        assertThat(warnings.at("/0/adminName").asText()).isEqualTo(moderator.name);
        assertThat(moderator.post(MODERATION + "/messages/" + bad + "/resolve", measure("NONE", null, "", false))
                .status()).isEqualTo(409);

        ok(moderator.send("DELETE", MODERATION + "/players/" + author.id + "/warnings/" + warnings.at("/0/id").asLong(),
                null, true));
        assertThat(detail(moderator, author).get("warnings")).isEmpty();
        assertThat(audit(admin(Role.OWNER), "player", author.id)).hasSize(2);
    }

    @Test
    void contextOfAPublicMessageNeverContainsWhispers() {
        List<Client> a = alliance(3);
        ok(say(a.get(0), "Geheim", a.get(1).id));
        long bad = message(a.get(2), "Öffentlich");
        ok(a.get(0).post("/api/v1/chat/" + bad + "/report", null));

        JsonNode found = messageCase(admin(Role.MODERATOR), bad);

        assertThat(found.get("context")).hasSize(1);
    }

    @Test
    void muteAndBanAreLimitedToThirtyDaysAndNeverShortened() {
        Client player = player();
        Client moderator = admin(Role.MODERATOR);
        String path = MODERATION + "/players/" + player.id;

        assertThat(moderator.post(path, measure("BAN", 31, "zu lang", false)).status()).isEqualTo(400);
        assertThat(moderator.post(path, measure("BAN", null, "ohne Ende", false)).status()).isEqualTo(400);
        assertThat(moderator.post(path, measure("MUTE", 1, " ", false)).status()).isEqualTo(400);
        assertThat(moderator.post(path, measure("NONE", null, "", false)).status()).isEqualTo(400);
        ok(moderator.post(path, measure("MUTE", 5, "Spam", false)));
        ok(moderator.post(path, measure("MUTE", 1, "Spam", false)));
        assertThat(value("SELECT muted_until > now() + interval '4 days' FROM users WHERE id = :id", player.id,
                Boolean.class)).isTrue();

        ok(moderator.post(path, measure("BAN", 2, "Beleidigung", false)));

        assertThat(player.get("/api/v1/me").status()).isEqualTo(401);
        Response login = login(player);
        assertThat(login.status()).isEqualTo(403);
        assertThat(login.body().get("message").asText()).contains("Beleidigung");
    }

    @Test
    void moderatorsCannotPunishHigherRanksOrThemselves() {
        Client moderator = admin(Role.MODERATOR);
        Client boss = staff(Role.ADMIN);

        assertThat(moderator.post(MODERATION + "/players/" + boss.id, measure("WARN", null, "x", false)).status())
                .isEqualTo(403);
        assertThat(moderator.post(MODERATION + "/players/" + moderator.id, measure("WARN", null, "x", false)).status())
                .isEqualTo(409);
        assertThat(admin(Role.SUPPORT).get(MODERATION + "/reports").status()).isEqualTo(403);
    }

    private static int openReports(Client admin) {
        return admin.get("/api/v1/admin/dashboard").body().at("/tiles/openReports").asInt();
    }

    @Test
    void nobodyDecidesCasesAboutThemselvesOrEqualRanks() {
        Client one = admin(Role.MODERATOR);
        Client other = admin(Role.MODERATOR);
        Map<String, Object> reason = Map.of("reason", "Name");
        // Dort zählen auch Grafiken, Töne und Einsätze mit, die andere Tests eingereicht haben.
        int before = openReports(other);
        assertThat(player().post("/api/v1/players/" + one.id + "/report", reason).status()).isEqualTo(204);

        for (Client moderator : List.of(one, other)) {
            assertThat(subjects(moderator)).doesNotContain(one.id);
            assertThat(openReports(moderator)).isEqualTo(before);
            assertThat(moderator.post(MODERATION + "/profiles/" + one.id + "/resolve", measure("NONE", null, "", false))
                    .status()).isIn(403, 409);
        }
        Client boss = admin(Role.ADMIN);
        assertThat(subjects(boss)).contains(one.id);
        assertThat(openReports(boss)).isGreaterThan(before);
        ok(boss.post(MODERATION + "/players/" + one.id, measure("WARN", null, "Bitte lassen", false)));
        long warning = value("SELECT max(id) FROM warnings WHERE user_id = :id", one.id, Long.class);
        assertThat(one.send("DELETE", MODERATION + "/players/" + one.id + "/warnings/" + warning, null, true).status())
                .isEqualTo(409);
        ok(boss.post(MODERATION + "/profiles/" + one.id + "/resolve", measure("NONE", null, "", false)));
    }

    private static List<Long> subjects(Client moderator) {
        List<Long> result = new ArrayList<>();
        moderator.get(MODERATION + "/reports").body().get("profiles")
                .forEach(c -> result.add(c.at("/subject/id").asLong()));
        return result;
    }

    @Test
    void profileReportsAreCollectedAndResolvedTogether() {
        Client bad = player();
        Client one = player();
        String report = "/api/v1/players/" + bad.id + "/report";
        assertThat(one.post(report, Map.of("reason", "Name ist beleidigend")).status()).isEqualTo(204);
        assertThat(one.post(report, Map.of("reason", "noch einmal")).status()).isEqualTo(204);
        assertThat(player().post(report, Map.of("reason", "Sehe ich auch so")).status()).isEqualTo(204);
        assertThat(bad.post(report, Map.of("reason", "ich")).status()).isEqualTo(400);
        assertThat(one.post("/api/v1/players/999999999/report", Map.of("reason", "wer")).status()).isEqualTo(404);
        Client moderator = admin(Role.MODERATOR);

        JsonNode found = null;
        for (JsonNode c : moderator.get(MODERATION + "/reports").body().get("profiles")) {
            if (c.at("/subject/id").asLong() == bad.id) {
                found = c;
            }
        }
        assertThat(found.get("reporters")).hasSize(2);
        assertThat(found.at("/reporters/0/reason").asText()).isEqualTo("Name ist beleidigend");

        ok(moderator.post(MODERATION + "/profiles/" + bad.id + "/resolve", measure("NONE", null, "", false)));
        assertThat(moderator.post(MODERATION + "/profiles/" + bad.id + "/resolve", measure("NONE", null, "", false))
                .status()).isEqualTo(409);
    }

    @Test
    void wordFilterMasksChatAndRejectsNames() {
        Client moderator = admin(Role.MODERATOR);
        ok(moderator.send("PUT", MODERATION + "/words", Map.of("words", List.of("Blödwort", " quatsch* ", "")), true));
        assertThat(moderator.send("PUT", MODERATION + "/words", Map.of("words", List.of("*a*")), true).status())
                .isEqualTo(400);
        List<Client> a = alliance(2);

        long id = message(a.get(0), "So ein BLÖDWORT, Quatschkram, aber kein Blödworte");

        assertThat(value("SELECT text FROM chat_messages WHERE id = :id", id, String.class))
                .isEqualTo("So ein ********, *******kram, aber kein Blödworte");
        assertThat(a.get(0).post("/api/v1/buildings", Map.of("type", "feuerwache", "name", "Blödwort", "lat", 52.5,
                "lon", 13.4)).status()).isEqualTo(400);
        assertThat(new Client().post("/api/v1/auth/register", Map.of("name", "quatschkopf", "email", "q@example.org",
                "password", PASSWORD)).status()).isEqualTo(400);
    }

    @Test
    void repeatedMessagesCountAsSpamAndTheChatCanBeSwitchedOff() {
        List<Client> a = alliance(2);
        ok(say(a.get(0), "Hallo", null));
        ok(say(a.get(0), "hallo", null));
        assertThat(say(a.get(0), "HALLO ", null).status()).isEqualTo(429);
        ok(say(a.get(0), "Etwas anderes", null));

        settings.set("feature.chat", false);
        assertThat(say(a.get(0), "Noch da?", null).status()).isEqualTo(403);
    }
}
