package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CommunicationTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/communication";

    @AfterEach
    void reset() {
        db.sql("DELETE FROM announcements").update();
        db.sql("DELETE FROM popups").update();
        db.sql("DELETE FROM news").update();
        settings.set("feature.tickets", true);
    }

    private static Map<String, Object> announcement(Map<String, Object> changes) {
        Map<String, Object> result = new HashMap<>(Map.of("text", "Wartung heute Abend", "level", "INFO",
                "audience", "ALL", "startAt", Instant.now().minusSeconds(60).toString(),
                "endAt", Instant.now().plusSeconds(600).toString()));
        result.putAll(changes);
        return result;
    }

    private JsonNode announce(Client admin, Map<String, Object> changes) {
        Response response = admin.send("PUT", PATH + "/announcements/0", announcement(changes), true);
        ok(response);
        return response.body();
    }

    private static List<String> banners(Client client) {
        return client.get("/api/v1/world").body().get("banners").findValuesAsText("text");
    }

    private long rank(String name) {
        return db.sql("SELECT id FROM player_ranks WHERE name = :name").param("name", name).query(Long.class).single();
    }

    @Test
    void messagesReachOnlyTheChosenRanks() {
        Client admin = admin(Role.ADMIN);
        Client low = player();
        Client high = player();
        db.sql("UPDATE users SET rank_points = 200000 WHERE id = :id").param("id", high.id).update();
        ok(admin.post(PATH + "/messages", Map.of("title", "Hallo", "text", "Für Oberdisponenten", "rankFrom", rank("Oberdisponent"),
                "rankTo", rank("Oberdisponent"))));
        eventually().until(() -> high.get("/api/v1/inbox").body().size() == 1);
        assertThat(low.get("/api/v1/inbox").body()).isEmpty();
    }

    @Test
    void announcementsReachOnlyTheirAudienceWhileTheyRun() {
        Client admin = admin(Role.ADMIN);
        List<Client> a = alliance(2);
        long alliance = value("SELECT alliance_id FROM alliance_members WHERE user_id = :id", a.get(0).id, Long.class);
        announce(admin, Map.of("text", "Alle"));
        announce(admin, Map.of("text", "Warnung", "level", "WARNING"));
        announce(admin, Map.of("text", "Verbund", "audience", "ALLIANCE", "allianceId", alliance));
        announce(admin, Map.of("text", "Einsteiger", "audience", "LEVEL", "rankFrom", rank("Neuling"), "rankTo", rank("Jungdisponent")));
        announce(admin, Map.of("text", "Profis", "audience", "LEVEL", "rankFrom", rank("Lageführer")));
        announce(admin, Map.of("text", "Später", "startAt", Instant.now().plusSeconds(60).toString()));

        assertThat(banners(a.get(1))).containsExactly("Warnung", "Alle", "Verbund", "Einsteiger");
        Client other = player();
        assertThat(banners(other)).containsExactly("Warnung", "Alle", "Einsteiger");
        db.sql("UPDATE users SET rank_points = 49999 WHERE id = :id").param("id", other.id).update();
        assertThat(banners(other)).contains("Einsteiger");
        db.sql("UPDATE users SET rank_points = 50000 WHERE id = :id").param("id", other.id).update();
        assertThat(banners(other)).containsExactly("Warnung", "Alle");
        db.sql("UPDATE users SET rank_points = 1600000 WHERE id = :id").param("id", other.id).update();
        assertThat(banners(other)).containsExactly("Warnung", "Alle", "Profis");

        assertThat(admin.send("PUT", PATH + "/announcements/0", announcement(Map.of("audience", "ALLIANCE")), true)
                .status()).isEqualTo(400);
        assertThat(admin.send("PUT", PATH + "/announcements/0", announcement(Map.of("audience", "LEVEL")), true)
                .status()).isEqualTo(400);
    }

    private static Map<String, Object> popup(Map<String, Object> changes) {
        Map<String, Object> result = announcement(Map.of("title", "Großes Update", "text", "**Neu**: Pop-ups"));
        result.putAll(changes);
        return result;
    }

    private static List<String> popups(Client client) {
        return client.get("/api/v1/world").body().get("popups").findValuesAsText("title");
    }

    @Test
    void popupsOpenOnceForEveryoneTheyAreMeantFor() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        Client other = player();
        Response saved = admin.send("PUT", PATH + "/popups/0", popup(Map.of("button", "Ansehen", "link", "https://example.org/neu")), true);
        ok(saved);
        long id = saved.body().get("id").asLong();
        assertThat(saved.body().get("reach").asLong()).isGreaterThanOrEqualTo(3);
        ok(admin.send("PUT", PATH + "/popups/0", popup(Map.of("title", "Später", "startAt", Instant.now().plusSeconds(60).toString())), true));
        ok(admin.send("PUT", PATH + "/popups/0", popup(Map.of("title", "Profis", "audience", "LEVEL", "rankFrom", rank("Lageführer"))), true));

        assertThat(popups(player)).containsExactly("Großes Update");
        assertThat(player.get("/api/v1/world").body().at("/popups/0/link").asText()).isEqualTo("https://example.org/neu");
        ok(player.post("/api/v1/news/popups/" + id + "/read", null));
        ok(player.post("/api/v1/news/popups/" + id + "/read", null));
        assertThat(popups(player)).isEmpty();
        assertThat(popups(other)).containsExactly("Großes Update");
        assertThat(value("SELECT count(*) FROM popup_reads WHERE popup_id = :id", id, Long.class)).isEqualTo(1);

        ok(admin.send("PUT", PATH + "/popups/" + id, popup(Map.of("title", "Berichtigt")), true));
        assertThat(popups(player)).as("schon geschlossen").isEmpty();
        ok(admin.send("PUT", PATH + "/popups/" + id, popup(Map.of("title", "Berichtigt", "again", true)), true));
        assertThat(popups(player)).containsExactly("Berichtigt");
        assertThat(player.get("/api/v1/world").body().at("/popups/0/round").asInt()).as("geht auch im offenen Spiel wieder auf").isEqualTo(1);
        ok(delete(admin, PATH + "/popups/" + id));
        assertThat(popups(player)).isEmpty();

        assertThat(admin.send("PUT", PATH + "/popups/0", popup(Map.of("button", "Ansehen")), true).status()).as("Knopf ohne Link").isEqualTo(400);
        assertThat(admin.send("PUT", PATH + "/popups/0", popup(Map.of("button", "Ansehen", "link", "javascript:alert(1)")), true).status()).isEqualTo(400);
        assertThat(player.send("PUT", PATH + "/popups/0", popup(Map.of()), true).status()).isEqualTo(404);
    }

    private static Map<String, Object> question(String kind, List<String> options, boolean comment) {
        return Map.of("text", "Wie gefällt dir das Update?", "kind", kind, "options", options, "comment", comment);
    }

    private static Map<String, Object> reply(Integer rating, List<Integer> picks, String text) {
        Map<String, Object> result = new HashMap<>();
        result.put("rating", rating);
        result.put("picks", picks);
        result.put("text", text);
        return result;
    }

    @org.springframework.beans.factory.annotation.Autowired
    de.leitstellelive.news.NewYearGreeting greeting;

    @Test
    void theTeamWishesEveryoneAHappyNewYear() {
        var zone = java.time.ZoneId.of("Europe/Berlin");
        // Weit weg vom echten Jahreswechsel, damit der Test an jedem Tag dasselbe tut.
        Instant midnight = java.time.LocalDate.of(2090, 1, 1).atStartOfDay(zone).toInstant();
        String count = "SELECT count(*) FROM popups WHERE new_year = 2090";
        try {
            greeting.run(midnight.minus(java.time.Duration.ofDays(8)));
            assertThat(db.sql(count).query(Long.class).single()).as("noch zu früh").isZero();
            db.sql("INSERT INTO special_rewards (title, text, start_at, end_at, credits) VALUES ('Silvester 2090', '', '2090-01-01 00:00 Europe/Berlin', '2090-01-01 12:00 Europe/Berlin', 1)").update();
            greeting.run(midnight.minus(java.time.Duration.ofDays(6)));
            assertThat(db.sql("SELECT text FROM popups WHERE new_year = 2090").query(String.class).single()).contains("bis zum 1. Januar, 12:00 Uhr ein Geschenk");
            greeting.run(midnight.minusSeconds(60));
            assertThat(db.sql("SELECT start_at FROM popups WHERE new_year = 2090").query((rs, i) -> rs.getTimestamp(1).toInstant()).single()).isEqualTo(midnight);
            Client player = player();
            assertThat(popups(player)).as("erst um Mitternacht").isEmpty();

            settings.set("feature.newYear", false);
            greeting.run(midnight.minusSeconds(60));
            assertThat(db.sql(count).query(Long.class).single()).as("abgeschaltet").isZero();
            settings.set("feature.newYear", true);
            greeting.run(midnight.plusSeconds(60));
            db.sql("UPDATE popups SET start_at = now() - interval '1 minute' WHERE new_year = 2090").update();
            JsonNode shown = player.get("/api/v1/world").body().at("/popups/0");
            assertThat(shown.get("title").asText()).isEqualTo("Frohes neues Jahr 2090!");
            assertThat(shown.get("text").asText()).contains("Das ganze Team", "Euer Team");
            assertThat(shown.get("wish").asBoolean()).isTrue();

            db.sql("DELETE FROM popups").update();
            greeting.run(midnight.plusSeconds(120));
            assertThat(db.sql(count).query(Long.class).single()).as("vom Team gelöscht").isZero();
        } finally {
            settings.set("feature.newYear", true);
            settings.set("newYear.last", 0);
            db.sql("DELETE FROM special_rewards WHERE title = 'Silvester 2090'").update();
        }
    }

    @Test
    void playersAnswerTheQuestionOfAPopup() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        Client other = player();
        Response saved = admin.send("PUT", PATH + "/popups/0", popup(Map.of("question", question("STARS", List.of(), true))), true);
        ok(saved);
        long id = saved.body().get("id").asLong();
        String path = "/api/v1/news/popups/" + id + "/answer";
        assertThat(player.get("/api/v1/world").body().at("/popups/0/question/kind").asText()).isEqualTo("STARS");

        assertThat(player.post(path, reply(null, null, "ohne Sterne")).status()).isEqualTo(400);
        assertThat(player.post(path, reply(6, null, null)).status()).isEqualTo(400);
        ok(player.post(path, reply(4, null, "  Schön flüssig  ")));
        assertThat(popups(player)).as("beantwortet ist auch geschlossen").isEmpty();
        assertThat(player.post(path, reply(1, null, null)).status()).as("nur einmal").isEqualTo(409);
        ok(other.post(path, reply(1, null, null)));

        JsonNode results = admin.get(PATH + "/popups/" + id + "/answers").body();
        assertThat(results.get("total").asLong()).isEqualTo(2);
        assertThat(results.get("average").asDouble()).isEqualTo(2.5);
        assertThat(results.at("/counts/3/count").asLong()).isEqualTo(1);
        assertThat(results.at("/counts/3/share").asInt()).isEqualTo(50);
        JsonNode written = admin.get(PATH + "/popups/" + id + "/answers?written=true").body();
        assertThat(written.get("found").asLong()).isEqualTo(1);
        assertThat(written.at("/answers/0/text").asText()).isEqualTo("Schön flüssig");
        assertThat(written.at("/answers/0/name").asText()).isEqualTo(player.name);
        assertThat(admin.get(PATH + "/popups/" + id + "/answers?value=1").body().at("/answers/0/name").asText()).isEqualTo(other.name);
        assertThat(player.get(PATH + "/popups/" + id + "/answers").status()).isEqualTo(404);

        assertThat(admin.send("PUT", PATH + "/popups/" + id, popup(Map.of("question", question("SCALE", List.of(), true))), true).status())
                .as("vorhandene Antworten passten nicht mehr").isEqualTo(409);
        ok(admin.send("PUT", PATH + "/popups/" + id, popup(Map.of("again", true, "question", question("STARS", List.of(), false))), true));
        ok(player.post(path, reply(5, null, "fällt weg")));
        results = admin.get(PATH + "/popups/" + id + "/answers").body();
        assertThat(results.get("total").asLong()).as("ersetzt die alte Antwort").isEqualTo(2);
        assertThat(results.get("written").asLong()).isZero();
    }

    @Test
    void questionsOfferChoicesAndText() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        assertThat(admin.send("PUT", PATH + "/popups/0", popup(Map.of("question", question("CHOICE", List.of("nur eine"), false))), true).status()).isEqualTo(400);
        assertThat(admin.send("PUT", PATH + "/popups/0", popup(Map.of("question", question("MULTI", List.of("a", "a"), false))), true).status()).isEqualTo(400);
        long multi = admin.send("PUT", PATH + "/popups/0", popup(Map.of("question", question("MULTI", List.of("Karte", "Funk", "Wachen"), false))), true).body().get("id").asLong();
        long text = admin.send("PUT", PATH + "/popups/0", popup(Map.of("question", question("TEXT", List.of(), false))), true).body().get("id").asLong();
        String path = "/api/v1/news/popups/";
        assertThat(player.post(path + multi + "/answer", reply(null, List.of(3), null)).status()).isEqualTo(400);
        ok(player.post(path + multi + "/answer", reply(null, List.of(2, 0), null)));
        assertThat(admin.get(PATH + "/popups/" + multi + "/answers").body().at("/answers/0/said").asText()).isEqualTo("Karte, Wachen");
        assertThat(player.post(path + text + "/answer", reply(null, null, " ")).status()).isEqualTo(400);
        ok(player.post(path + text + "/answer", reply(null, null, "Mehr Wachen")));
        assertThat(admin.get(PATH + "/popups/" + text + "/answers").body().at("/answers/0/text").asText()).isEqualTo("Mehr Wachen");
    }

    @Test
    void newsStayDraftsUntilPublished() {
        Client admin = admin(Role.ADMIN);
        Client player = player();
        Response draft = admin.send("PUT", PATH + "/news/0", Map.of("title", "Neu", "text", "Text", "published", false),
                true);
        ok(draft);
        long id = draft.body().get("id").asLong();
        assertThat(player.get("/api/v1/news").body()).isEmpty();
        assertThat(player.get("/api/v1/world").body().has("newsAt")).isFalse();

        ok(admin.send("PUT", PATH + "/news/" + id, Map.of("title", "Neu", "text", "Text", "published", true), true));

        assertThat(player.get("/api/v1/news").body().at("/0/title").asText()).isEqualTo("Neu");
        assertThat(player.get("/api/v1/world").body().has("newsAt")).isTrue();
        ok(admin.send("DELETE", PATH + "/news/" + id, null, true));
        assertThat(player.get("/api/v1/news").body()).isEmpty();
        assertThat(audit(admin, "news", id)).hasSize(3);
    }

    @Test
    void messagesGoToSelectedPlayersOnly() {
        Client admin = admin(Role.ADMIN);
        Client one = player();
        Client other = player();
        Map<String, Object> body = Map.of("title", "Hallo", "text", "Nur für dich", "names",
                List.of(one.name.toUpperCase(), one.name));

        Response sent = admin.post(PATH + "/messages", body);

        ok(sent);
        assertThat(sent.body().get("count").asInt()).isEqualTo(1);
        eventually().until(() -> one.get("/api/v1/inbox").body().size() == 1);
        assertThat(other.get("/api/v1/inbox").body()).isEmpty();
        assertThat(admin.post(PATH + "/messages", Map.of("title", "x", "text", "y", "names", List.of("niemand-da")))
                .body().get("message").asText()).contains("niemand-da");
        assertThat(admin(Role.MODERATOR).post(PATH + "/messages", body).status()).isEqualTo(403);
    }

    @Test
    void ticketsOfAPlayerStayWithTheSupport() {
        Client player = player();
        int refused = 0;
        for (Role role : List.of(Role.SUPPORT, Role.EVENT_MANAGER, Role.DEVELOPER, Role.ADMIN)) {
            Client staff = admin(role);
            boolean allowed = staff.get(ADMIN + "/session").body().get("permissions").toString().contains("\"TICKETS\"");
            refused += allowed ? 0 : 1;
            for (String path : List.of("/tickets/counts", "/tickets/players/" + player.id)) {
                assertThat(staff.get(ADMIN + path).status() == 200).as(role + path).isEqualTo(allowed);
            }
        }
        assertThat(refused).isPositive();
    }

    @Test
    void ticketGoesBackAndForthWithoutShowingNotes() {
        Client player = player();
        Response created = player.post("/api/v1/tickets", Map.of("category", "BUG", "subject", "Karte leer",
                "text", "Ich sehe nichts."));
        ok(created);
        long id = created.body().at("/ticket/id").asLong();
        Client support = admin(Role.SUPPORT);
        assertThat(support.get(ADMIN + "/tickets?q=" + player.name).body()).hasSize(1);
        assertThat(support.get(ADMIN + "/tickets?category=BUG&order=OLDEST&q=" + player.name).body()).hasSize(1);
        assertThat(support.get(ADMIN + "/tickets?category=ACCOUNT&q=" + player.name).body()).isEmpty();
        assertThat(support.get(ADMIN + "/tickets/counts").body().at("/states/OPEN").asLong()).isPositive();
        assertThat(support.get(ADMIN + "/tickets/players/" + player.id).body()).hasSize(1);

        ok(support.send("PUT", ADMIN + "/tickets/" + id, Map.of("state", "IN_PROGRESS", "assigneeId", support.id), true));
        ok(support.post(ADMIN + "/tickets/" + id + "/messages", Map.of("text", "Verdacht: Cache", "note", true)));
        assertThat(player.get("/api/v1/world").body().get("unreadTickets").asInt()).isZero();
        ok(support.post(ADMIN + "/tickets/" + id + "/messages", Map.of("text", "Bitte neu laden.", "note", false)));

        assertThat(player.get("/api/v1/world").body().get("unreadTickets").asInt()).isEqualTo(1);
        JsonNode thread = player.get("/api/v1/tickets/" + id).body();
        assertThat(thread.get("messages")).hasSize(2);
        assertThat(thread.at("/messages/1/author").asText()).isEqualTo("Team");
        assertThat(thread.toString()).doesNotContain(support.name).doesNotContain("Cache");
        assertThat(player.get("/api/v1/tickets").body().toString()).doesNotContain(support.name);
        assertThat(player.get("/api/v1/world").body().get("unreadTickets").asInt()).isZero();

        // Nur der genannte Wert ändert sich.
        JsonNode done = support.send("PUT", ADMIN + "/tickets/" + id, Map.of("state", "DONE"), true).body();
        assertThat(done.at("/ticket/assigneeId").asLong()).isEqualTo(support.id);
        done = support.send("PUT", ADMIN + "/tickets/" + id, Map.of("assigneeId", 0), true).body();
        assertThat(done.at("/ticket/assigneeId").isMissingNode() || done.at("/ticket/assigneeId").isNull()).isTrue();
        assertThat(done.at("/ticket/state").asText()).isEqualTo("DONE");
        ok(player.post("/api/v1/tickets/" + id + "/messages", Map.of("text", "Hilft nicht.")));
        assertThat(support.get(ADMIN + "/tickets/" + id).body().at("/ticket/state").asText()).isEqualTo("OPEN");
        assertThat(support.get(ADMIN + "/tickets/" + id).body().get("messages")).hasSize(4);
    }

    @Test
    void ticketsArePrivateLimitedAndCanBeSwitchedOff() {
        Client player = player();
        Map<String, String> ticket = Map.of("category", "QUESTION", "subject", "Frage", "text", "Wie geht das?");
        long id = 0;
        for (int i = 0; i < 5; i++) {
            Response created = player.post("/api/v1/tickets", ticket);
            ok(created);
            id = created.body().at("/ticket/id").asLong();
        }
        assertThat(player.post("/api/v1/tickets", ticket).status()).isEqualTo(409);
        Client stranger = player();
        assertThat(stranger.get("/api/v1/tickets/" + id).status()).isEqualTo(404);
        assertThat(stranger.post("/api/v1/tickets/" + id + "/messages", Map.of("text", "Hallo")).status()).isEqualTo(404);
        assertThat(admin(Role.SUPPORT).send("PUT", ADMIN + "/tickets/" + id, Map.of("state", "OPEN", "assigneeId",
                stranger.id), true).status()).isEqualTo(400);
        settings.set("feature.tickets", false);
        assertThat(stranger.post("/api/v1/tickets", ticket).status()).isEqualTo(403);
    }

    @Test
    void addedPlayersReadAndAnswerUntilTheyLeave() {
        Client player = player();
        Client friend = player();
        Client stranger = player();
        Client support = admin(Role.SUPPORT);
        long id = player.post("/api/v1/tickets", Map.of("category", "BUG", "subject", "Zu zweit", "text", "Wir sehen nichts.")).body().at("/ticket/id").asLong();
        String path = "/api/v1/tickets/" + id;
        ok(support.post(ADMIN + "/tickets/" + id + "/messages", Map.of("text", "Verdacht: Cache", "note", true)));

        assertThat(stranger.post(path + "/players", Map.of("name", stranger.name)).status()).isEqualTo(404);
        assertThat(player.post(path + "/players", Map.of("name", "niemand-da")).status()).isEqualTo(404);
        assertThat(player.post(path + "/players", Map.of("name", player.name)).status()).isEqualTo(409);
        ok(player.post(path + "/players", Map.of("name", friend.name.toUpperCase())));
        assertThat(player.post(path + "/players", Map.of("name", friend.name)).status()).isEqualTo(409);

        assertThat(unread(friend)).isEqualTo(1);
        JsonNode seen = friend.get(path).body();
        assertThat(seen.toString()).contains("Wir sehen nichts", player.name).doesNotContain("Cache", support.name);
        assertThat(unread(friend)).isZero();
        assertThat(friend.get("/api/v1/tickets").body()).hasSize(1);

        // Jede Antwort gilt für alle anderen als neu.
        ok(friend.post(path + "/messages", Map.of("text", "Bei mir auch.")));
        assertThat(unread(friend)).isZero();
        assertThat(unread(player)).isEqualTo(1);
        ok(player.get(path));
        ok(support.post(ADMIN + "/tickets/" + id + "/messages", Map.of("text", "Wir schauen.", "note", false)));
        assertThat(unread(friend)).isEqualTo(1);
        assertThat(unread(player)).isEqualTo(1);

        // Hinzufügen und entfernen darf nur der Ersteller, verlassen jeder selbst.
        assertThat(friend.post(path + "/players", Map.of("name", stranger.name)).status()).isEqualTo(403);
        assertThat(friend.send("DELETE", path + "/players/" + player.id, null, true).status()).isEqualTo(403);
        ok(support.post(ADMIN + "/tickets/" + id + "/players", Map.of("name", stranger.name)));
        assertThat(friend.send("DELETE", path + "/players/" + stranger.id, null, true).status()).isEqualTo(403);
        ok(friend.send("DELETE", path + "/players/" + friend.id, null, true));
        assertThat(friend.get(path).status()).isEqualTo(404);
        assertThat(unread(friend)).isZero();
        ok(player.send("DELETE", path + "/players/" + stranger.id, null, true));
        assertThat(stranger.post(path + "/messages", Map.of("text", "Noch da?")).status()).isEqualTo(404);
        assertThat(player.get(path).body().get("players")).isEmpty();
    }

    private static int unread(Client client) {
        return client.get("/api/v1/world").body().get("unreadTickets").asInt();
    }
}
