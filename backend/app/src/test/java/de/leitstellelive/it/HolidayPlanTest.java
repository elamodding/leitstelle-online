package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.users.Role;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Feiertage: Verwaltung, Gestaltung, Figuren und eigene Missionen. */
class HolidayPlanTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/holidays";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Europe/Berlin"));

    private Client admin;
    @Autowired
    private MissionGenerator generator;

    @BeforeEach
    void team() {
        admin = admin(Role.ADMIN);
    }

    @AfterEach
    void restore() {
        db.sql("DELETE FROM holiday_plans").update();
    }

    private static int day(LocalDate date) {
        return date.getMonthValue() * 100 + date.getDayOfMonth();
    }

    private ObjectNode plan(String key) {
        for (JsonNode row : admin.get(PATH).body().get("holidays")) {
            if (row.get("key").asText().equals(key)) {
                return row.get("plan").deepCopy();
            }
        }
        throw new AssertionError(key);
    }

    private Response save(String key, ObjectNode plan) {
        return admin.send("PUT", PATH + "/" + key, plan, true);
    }

    /** Läuft von gestern bis morgen. */
    private ObjectNode today(String key) {
        return plan(key).put("enabled", true).put("from", day(TODAY.minusDays(1))).put("to", day(TODAY.plusDays(1)));
    }

    private static JsonNode festive(JsonNode overview) {
        for (JsonNode round : overview.get("rounds")) {
            if (round.get("period").asText().equals("HOLIDAY")) {
                return round;
            }
        }
        return null;
    }

    private JsonNode quests(Client client) {
        return client.get("/api/v1/quests").body();
    }

    private Response grab(Client client) {
        return client.post("/api/v1/quests/catch", null);
    }

    private long caught(JsonNode overview) {
        return festive(overview).at("/quests/0/progress").asLong();
    }

    private void waited(Client client) {
        db.sql("UPDATE quest_rounds SET caught_at = caught_at - interval '19 seconds' WHERE user_id = :id").param("id", client.id).update();
    }

    @Test
    void aHolidayBringsItsLookAndMissionsAndPaysAtTheEnd() {
        Client player = player();
        assertThat(festive(quests(player))).isNull();
        assertThat(grab(player).status()).isEqualTo(409);

        JsonNode saved = save("NEW_YEAR", today("NEW_YEAR")).body();
        assertThat(saved.get("active").asText()).isEqualTo("NEW_YEAR");
        JsonNode phase = new Client().get("/api/v1/config").body().at("/holidays/0");
        assertThat(phase.get("key").asText()).isEqualTo("NEW_YEAR");
        assertThat(phase.get("catchSeconds").asInt()).isEqualTo(30);

        JsonNode round = festive(quests(player));
        assertThat(round.get("holiday").asText()).isEqualTo("NEW_YEAR");
        assertThat(round.get("endsAt").asText()).isEqualTo(TODAY.plusDays(2).atStartOfDay(ZoneId.of("Europe/Berlin")).toInstant().toString());
        assertThat(round.at("/quests/0/quest/metric").asText()).isEqualTo("CATCH");
        assertThat(round.get("quests")).as("ohne Feuerwehr").hasSize(4);

        assertThat(caught(grab(player).body())).isEqualTo(1);
        assertThat(caught(grab(player).body())).as("so schnell kommt keine zweite").isEqualTo(1);
        waited(player);
        JsonNode second = grab(player).body();
        assertThat(caught(second)).isEqualTo(2);
        assertThat(festive(second).at("/quests/1/progress").asLong()).as("zählt für jede Stufe").isEqualTo(2);

        db.sql("UPDATE player_quests SET progress = target WHERE user_id = :id AND period = 'NEW_YEAR' AND target = 10").param("id", player.id).update();
        long before = credits(player);
        ok(save("NEW_YEAR", plan("NEW_YEAR").put("from", day(TODAY.minusDays(3))).put("to", day(TODAY.minusDays(1)))));
        assertThat(festive(quests(player))).isNull();
        assertThat(credits(player)).as("nachträglich gutgeschrieben").isEqualTo(before + 5000);
        assertThat(quests(player)).isNotNull();
        assertThat(credits(player)).isEqualTo(before + 5000);

        ok(save("NEW_YEAR", today("NEW_YEAR")));
        JsonNode longer = festive(quests(player));
        assertThat(longer.at("/quests/0/claimed").asBoolean()).as("verlängert, aber kein zweites Mal").isTrue();
        assertThat(longer.at("/quests/1/progress").asLong()).as("weiter, wo es aufgehört hat").isEqualTo(2);
        assertThat(credits(player)).isEqualTo(before + 5000);

        db.sql("UPDATE quest_rounds SET starts = starts - 365 WHERE user_id = :id AND period = 'NEW_YEAR'").param("id", player.id).update();
        assertThat(caught(quests(player))).as("nächstes Jahr von vorn").isZero();
    }

    @Test
    void aHolidayEndsForThePlayerWhenAnotherOneCoversTheRest() {
        ok(save("MAY", today("MAY")));
        ok(save("CHRISTMAS", plan("CHRISTMAS").put("enabled", true).put("from", day(TODAY.plusDays(1))).put("to", day(TODAY.plusDays(3)))));
        assertThat(festive(quests(player())).get("endsAt").asText())
                .isEqualTo(TODAY.plusDays(1).atStartOfDay(ZoneId.of("Europe/Berlin")).toInstant().toString());
    }

    @Test
    void anInterruptedHolidayKeepsItsProgress() {
        Client player = player();
        ok(save("MAY", today("MAY")));
        assertThat(caught(grab(player).body())).isEqualTo(1);
        ok(save("CHRISTMAS", today("CHRISTMAS")));
        assertThat(festive(quests(player)).get("holiday").asText()).isEqualTo("CHRISTMAS");
        ok(save("CHRISTMAS", plan("CHRISTMAS").put("enabled", false)));
        assertThat(festive(quests(player)).get("holiday").asText()).isEqualTo("MAY");
        assertThat(caught(quests(player))).isEqualTo(1);
    }

    private List<String> generated(Client player, int count) {
        db.sql("DELETE FROM missions WHERE user_id = :id").param("id", player.id).update();
        for (int i = 0; i < count; i++) {
            generator.run(player.id);
        }
        return db.sql("SELECT t.season FROM missions m JOIN mission_templates t ON t.id = m.template_id WHERE m.user_id = :id").param("id", player.id)
                .query((rs, i) -> String.valueOf(rs.getString(1))).list();
    }

    @Test
    void missionsOfTheHolidayComeOnlyWhileItRuns() {
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(BERLIN.lat(), BERLIN.lon(), "Teststraße", 5));
        Client player = player();
        vehicle(player, station(player));
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        assertThat(generated(player, 5)).isNotEmpty().containsOnly("null");
        assertThat(player.get("/api/v1/missions/possible?filter=ALL&q=Weihnachtsmann%20steckt").body().get("total").asInt()).isZero();

        ok(save("CHRISTMAS", today("CHRISTMAS").put("missionPercent", 100)));
        assertThat(generated(player, 5)).isNotEmpty().containsOnly("Weihnachten");
        JsonNode santa = player.get("/api/v1/missions/possible?filter=ALL&q=Weihnachtsmann%20steckt").body().at("/entries/0");
        assertThat(santa.get("key").asText()).isEqualTo("fest-weihnacht-kamin");
        assertThat(santa.get("holiday").asText()).isEqualTo("Weihnachten");

        ok(save("CHRISTMAS", today("CHRISTMAS").put("missionPercent", 50)));
        assertThat(IntStream.range(0, 25).boxed().flatMap(i -> generated(player, 2).stream())).as("ein Teil, nicht alle").contains("null", "Weihnachten");

        ok(save("CHRISTMAS", today("CHRISTMAS").put("missionPercent", 0)));
        assertThat(generated(player, 5)).isNotEmpty().containsOnly("null");
        assertThat(save("CHRISTMAS", plan("CHRISTMAS").put("missionPercent", 101)).status()).isEqualTo(400);
        ObjectNode old = plan("CHRISTMAS");
        old.remove("missionPercent");
        assertThat(save("CHRISTMAS", old).status()).as("Seite aus einer älteren Version").isEqualTo(400);
        for (JsonNode row : admin.get(PATH).body().get("holidays")) {
            assertThat(row.get("missions")).as(row.get("name").asText()).hasSizeGreaterThanOrEqualTo(3);
        }
    }

    @Test
    void theTeamChangesEverythingAndResetsIt() {
        assertThat(save("CHRISTMAS", plan("CHRISTMAS").put("from", 1332)).status()).isEqualTo(400);
        assertThat(save("CHRISTMAS", plan("CHRISTMAS").put("from", 201).put("to", 1201)).status()).as("zu lang").isEqualTo(400);
        assertThat(save("CHRISTMAS", plan("CHRISTMAS").put("from", 229).put("to", 228)).status()).as("ein ganzes Jahr").isEqualTo(400);
        assertThat(save("CHRISTMAS", plan("CHRISTMAS").put("catchSeconds", 5)).status()).isEqualTo(400);
        assertThat(save("EASTER", plan("EASTER").put("from", 3).put("to", 1)).status()).isEqualTo(400);
        ObjectNode wrong = plan("MAY");
        ((ObjectNode) wrong.at("/quests/quests/0")).put("metric", "DAILIES");
        assertThat(save("MAY", wrong).status()).isEqualTo(400);
        ((ObjectNode) wrong.at("/quests/quests/0")).put("metric", "DAYS").put("target", 3);
        assertThat(save("MAY", wrong).status()).as("nur zwei Tage").isEqualTo(400);
        assertThat(save("QUATSCH", plan("MAY")).status()).isEqualTo(400);

        ObjectNode bare = today("WINTER");
        ((ObjectNode) bare.get("quests")).putArray("quests");
        ok(save("WINTER", bare.put("decoration", false)));
        assertThat(festive(quests(player()))).as("ohne Missionen").isNull();
        assertThat(new Client().get("/api/v1/config").body().at("/holidays/0/decoration").asBoolean()).isFalse();
        ok(admin.send("DELETE", PATH + "/WINTER", null, true));
        assertThat(plan("WINTER").get("from").asInt()).isEqualTo(1101);
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE admin_id = :id AND action IN ('Feiertag geändert', 'Feiertag zurückgesetzt')")
                .param("id", admin.id).query(Integer.class).single()).isEqualTo(2);
        assertThat(player().get(PATH).status()).isEqualTo(404);

        ObjectNode quests = admin.get(ADMIN + "/quests").body().get("plan").deepCopy();
        ((ObjectNode) quests.at("/daily/quests/0")).put("metric", "CATCH");
        assertThat(admin.send("PUT", ADMIN + "/quests", quests, true).status()).isEqualTo(400);
    }
}
