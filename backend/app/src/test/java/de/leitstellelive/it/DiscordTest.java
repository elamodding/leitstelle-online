package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.discord.DiscordBot;
import de.leitstellelive.discord.DiscordLinks;
import de.leitstellelive.it.FakeDiscord.Call;
import de.leitstellelive.milestones.MilestoneService;
import de.leitstellelive.users.Role;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.util.ReflectionTestUtils;

class DiscordTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/discord";
    private static final String LENA = "310000000000000001";
    private static final String MOD = "320000000000000001";
    private static final List<String> TEAM_VOICE = List.of("Team-Funk 1", "Team-Funk 2", "Teambesprechung", "Gespräch mit Spielern");

    @Value("${app.discord-url}")
    String url;
    @Value("${app.discord-gateway}")
    String gateway;
    @Value("${app.tiktok-url}")
    String tiktokUrl;
    @Value("${app.instagram-url}")
    String instagramUrl;
    @Autowired
    de.leitstellelive.discord.DiscordInstagram instagram;
    @Autowired
    ApplicationEventPublisher publisher;
    @Autowired
    DiscordLinks links;
    @Autowired
    DiscordBot bot;
    @Autowired
    de.leitstellelive.discord.DiscordAway reminder;
    @Autowired
    MilestoneService milestones;
    @Autowired
    de.leitstellelive.core.GameSettings game;
    private FakeDiscord discord;
    private Client owner;

    @BeforeEach
    void start() throws Exception {
        clearAll();
        // Dafür gibt es DiscordForumTest, hier stünden die Kanäle nur im Weg.
        transaction.executeWithoutResult(s -> game.set("forum.discord", false));
        discord = new FakeDiscord(URI.create(url).getPort(), URI.create(gateway).getPort());
        owner = admin(Role.OWNER);
    }

    @AfterEach
    void stop() throws Exception {
        try {
            owner.send("DELETE", PATH, null, true);
            eventually().until(() -> state().get("bot").get("status").asText().equals("OFF"));
        } finally {
            discord.close();
            transaction.executeWithoutResult(s -> game.set("forum.discord", true));
            clearAll();
        }
    }

    private void clearAll() {
        // Eine offene globale Lage stünde auch in den Einsatzlisten anderer Tests.
        db.sql("UPDATE missions SET state = 'EXPIRED', finished_at = now() WHERE global AND state = 'OPEN'").update();
        for (String table : List.of("discord_tasks", "discord_absences", "moderation_news", "team_applications", "discord_alliance_members", "discord_alliances", "discord_settings", "discord_objects", "discord_tickets", "discord_posts",
                "discord_links", "discord_restores", "discord_link_codes", "discord_game_tickets", "discord_incidents", "tickets", "discord_leftovers",
                "discord_members", "discord_rooms", "discord_quiz", "discord_alarms", "discord_giveaways", "discord_questions", "discord_link_rewards", "weekly_codes", "external_logins", "email_bonus_subjects")) {
            db.sql("DELETE FROM " + table).update();
        }
        db.sql("DELETE FROM staff_ranks").update();
        transaction.executeWithoutResult(s -> ranks.restore());
    }

    @org.springframework.beans.factory.annotation.Autowired
    de.leitstellelive.ranks.RankService ranks;
    @org.springframework.beans.factory.annotation.Autowired
    org.springframework.transaction.support.TransactionTemplate transaction;

    /**
     * Beim Trennen bricht JDA laufende Anfragen ab, ein Faden der alten Verbindung kann danach noch eine Ausnahme werfen.
     * Sie gehört nicht zum gerade laufenden Test.
     */
    static ConditionFactory eventually() {
        // Seltener nachsehen, sonst greift die Grenze für Anfragen je Konto.
        return IntegrationTest.eventually().pollInterval(Duration.ofMillis(200)).dontCatchUncaughtExceptions();
    }

    private JsonNode state() {
        Response response = owner.get(PATH);
        ok(response);
        return response.body();
    }

    private void connect() {
        ok(owner.send("PUT", PATH + "/token", Map.of("token", FakeDiscord.TOKEN), true));
        eventually().until(() -> state().get("bot").has("server")
                && state().get("bot").get("status").asText().equals("ONLINE"));
        // Die meisten Abläufe hier spielen auch Konten ohne Verknüpfung durch.
        require(false);
    }

    private void setup() {
        ObjectNode options = state().get("options").deepCopy();
        // Sonst bekämen auch die Verbünde aller anderen Tests einen Bereich.
        ((ObjectNode) options.get("alliances")).put("atOnce", false);
        // Sonst postet der Minutentakt des Bots irgendwann mitten im Test einen Code.
        ((ObjectNode) options.get("life").get("weeklyCode")).put("on", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        build("EXTEND");
        assertThat(state().get("bot").get("progress").toString()).endsWith("\"Fertig.\"]");
        // Die Rollen für Ränge kommen danach in Portionen, die für den niedrigsten zuletzt.
        eventually().until(() -> discord.role("Neuling") != null);
    }

    private void rebuild() {
        // Sonst bekämen auch die Verbünde aller anderen Tests einen Bereich.
        alliances(o -> o.put("atOnce", false));
        build("RESET");
        assertThat(state().get("bot").get("progress").toString()).endsWith("\"Fertig.\"]");
    }

    private void build(String mode) {
        ok(owner.post(PATH + "/setup", Map.of("mode", mode, "server", FakeDiscord.GUILD)));
        // Einmal je Stunde fragt der Bot vorher nach der Adresse des Servers. Hier antwortet niemand, das kostet ihn 8 Sekunden.
        eventually().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofMillis(400)).until(() -> !state().get("bot").get("running").asBoolean());
    }

    private String refusedRebuild() {
        build("RESET");
        return state().get("bot").get("progress").toString();
    }

    private List<Call> replies() {
        return discord.calls.stream().filter(c -> c.path().contains("/callback") || c.path().startsWith("/webhooks")).toList();
    }

    private void expectReply(String text) {
        eventually().untilAsserted(() -> assertThat(replies()).extracting(Call::body).anyMatch(b -> b.contains(text)));
        discord.calls.clear();
    }

    private void openTicket(String subject) throws Exception {
        String form = "{\"custom_id\": \"ticket:new:Fehler melden\", \"components\": ["
                + "{\"type\": 18, \"id\": 1, \"component\": {\"type\": 4, \"id\": 2, \"custom_id\": \"subject\", \"value\": \"" + subject + "\"}},"
                + "{\"type\": 18, \"id\": 3, \"component\": {\"type\": 4, \"id\": 4, \"custom_id\": \"text\", \"value\": \"Es geht nicht @everyone\"}}]}";
        discord.interact(5, LENA, List.of(), discord.channel("ticket-eröffnen").get("id").asText(), form);
    }

    private void click(String user, List<String> roles, String channel, String button) throws Exception {
        discord.interact(3, user, roles, channel, "{\"custom_id\": \"" + button + "\", \"component_type\": 2, \"id\": 1}");
    }


    /** Darf jemand ohne Rolle den Kanal sehen? */
    private static boolean hidden(ObjectNode channel) {
        for (JsonNode o : channel.path("permission_overwrites")) {
            if (o.get("id").asText().equals(FakeDiscord.GUILD)) {
                return (o.get("deny").asLong() & 1024) != 0;
            }
        }
        return false;
    }

    @Test
    void onlyTheOwnerConnectsTheBotAndTheTokenStaysSecret() {
        Client admin = admin(Role.ADMIN);
        assertThat(admin.get(PATH).status()).isEqualTo(403);
        assertThat(owner.send("PUT", PATH + "/token", Map.of("token", "falsch"), true).status()).isEqualTo(400);
        Response refused = owner.send("PUT", PATH + "/token", Map.of("token", FakeDiscord.TOKEN + "x"), true);
        assertThat(refused.status()).isEqualTo(400);
        assertThat(refused.body().get("message").asText()).contains("lehnt diesen Token ab");
        assertThat(state().get("bot").get("status").asText()).isEqualTo("OFF");

        connect();

        JsonNode state = state();
        assertThat(state.toString()).doesNotContain(FakeDiscord.TOKEN);
        assertThat(state.get("bot").get("status").asText()).isEqualTo("ONLINE");
        assertThat(state.get("bot").get("name").asText()).isEqualTo("Funkbot");
        assertThat(state.get("bot").get("server").asText()).isEqualTo(FakeDiscord.GUILD);
        assertThat(state.get("bot").get("invite").asText()).contains("client_id=" + FakeDiscord.BOT);
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE after_json::text LIKE '%GtEsTx%'")
                .query(Long.class).single()).isZero();
    }

    @Test
    void setupCreatesEverythingOnce() {
        connect();
        setup();

        assertThat(discord.role("Owner")).isNotNull();
        assertThat(discord.role("Leitung")).isNull();
        assertThat(discord.role("THW").get("permissions").asLong()).isZero();
        assertThat(discord.channel("willkommen")).isNotNull();
        assertThat(discord.channel("allgemein")).isNotNull();
        assertThat(hidden(discord.channel("ticket-protokoll"))).isTrue();
        assertThat(hidden(discord.channel("team-chat"))).isTrue();
        assertThat(hidden(discord.channel("allgemein"))).isFalse();
        int channels = discord.channels.size();
        int roles = discord.roles.size();

        setup();

        assertThat(discord.channels).hasSize(channels);
        assertThat(discord.roles).hasSize(roles);
        // Dazwischen kann der Bot im Minutentakt etwas Neues veröffentlichen. Doppelt darf nichts stehen.
        discord.messages.values().forEach(m -> assertThat(m.stream().map(x -> x.path("content") + " " + x.path("embeds")).toList()).doesNotHaveDuplicates());
    }

    @Test
    void aTicketRunsFromOpeningToTheTranscript() throws Exception {
        connect();
        setup();
        String panel = discord.channel("ticket-eröffnen").get("id").asText();
        String mod = discord.role("Moderator").get("id").asText();
        discord.calls.clear();
        click(LENA, List.of(), panel, "ticket:open:Fehler melden");
        expectReply("ticket:new:Fehler melden");

        openTicket("Karte leer");
        expectReply("Dein Ticket ist offen");
        JsonNode ticket = state().get("tickets").get(0);
        assertThat(ticket.get("subject").asText()).isEqualTo("Karte leer");
        String channel = ticket.get("channelId").asText();
        assertThat(hidden(discord.channels.get(channel))).isTrue();
        assertThat(discord.channels.get(channel).get("permission_overwrites").toString()).contains(LENA, mod);

        click(LENA, List.of(), channel, "ticket:claim");
        expectReply("nur das Team");
        click(MOD, List.of(mod), channel, "ticket:claim");
        expectReply("übernommen");
        assertThat(state().get("tickets").get(0).has("claimedBy")).isTrue();
        // Wer sich kümmert, steht vorn im Namen des Kanals.
        eventually().until(() -> discord.channels.get(channel).get("name").asText().matches("🎫┃.+-ticket-\\d{4}"));
        discord.write(channel, LENA, "Hier noch ein Hinweis");
        click("330000000000000001", List.of(), channel, "ticket:close");
        expectReply("nur das Team");

        discord.interact(5, MOD, List.of(mod), channel, "{\"custom_id\": \"ticket:closing\", \"components\": [{\"type\": 18, \"id\": 1, "
                + "\"component\": {\"type\": 4, \"id\": 2, \"custom_id\": \"reason\", \"value\": \"Behoben\"}}]}");
        eventually().until(() -> !discord.channels.containsKey(channel));
        String log = discord.channel("ticket-protokoll").get("id").asText();
        assertThat(discord.calls).filteredOn(c -> c.path().equals("/channels/" + log + "/messages")).last()
                .satisfies(c -> assertThat(c.body()).contains("Hier noch ein Hinweis", "Behoben", ".txt"));
        eventually().until(() -> state().get("tickets").isEmpty());
    }

    @Test
    void theNumberOfOpenTicketsIsLimitedAndDeletedChannelsCount() throws Exception {
        connect();
        setup();
        openTicket("Eins eins");
        expectReply("Dein Ticket ist offen");
        openTicket("Zwei zwei");
        expectReply("Dein Ticket ist offen");
        openTicket("Drei drei");
        expectReply("Du hast schon 2 offene Tickets");

        // Der Kanal verschwindet, während der Bot aus ist.
        discord.channels.remove(state().get("tickets").get(0).get("channelId").asText());
        ok(owner.post(PATH + "/reconnect", Map.of()));

        eventually().until(() -> state().get("tickets").size() == 1);
    }

    /** Discord nimmt je Nachricht höchstens fünf Reihen Knöpfe an. */
    @Test
    void manyRolesToPickMoveTheNotificationsToTheirOwnMessage() throws Exception {
        connect();
        ObjectNode options = state().get("options").deepCopy();
        ObjectNode many = options.deepCopy();
        many.putArray("roles");
        java.util.stream.IntStream.rangeClosed(1, 20).forEach(i -> ((com.fasterxml.jackson.databind.node.ArrayNode) many.get("roles")).add("Wahl " + i));
        ok(owner.send("PUT", PATH + "/options", many, true));
        setup();
        String channel = discord.channel("rollen").get("id").asText();
        assertThat(discord.messages.get(channel)).hasSize(2);
        assertThat(discord.messages.get(channel).get(0).toString()).contains("role:Wahl 20").doesNotContain("role:ping:");
        assertThat(discord.messages.get(channel).get(1).toString()).contains("role:ping:news", "role:ping:instagram");

        ok(owner.send("PUT", PATH + "/options", options, true));
        setup();
        eventually().until(() -> discord.messages.get(channel).size() == 1);
        assertThat(discord.messages.get(channel).get(0).toString()).contains("role:THW", "role:ping:instagram");
    }

    @Test
    void membersPickOnlyHarmlessRoles() throws Exception {
        connect();
        setup();
        String panel = discord.channel("rollen").get("id").asText();
        click(LENA, List.of(), panel, "role:THW");
        eventually().until(() -> discord.calls.stream().anyMatch(c -> c.method().equals("PUT")
                && c.path().endsWith("/members/" + LENA + "/roles/" + discord.role("THW").get("id").asText())));
        discord.calls.clear();
        click(LENA, List.of(), panel, "role:Owner");
        expectReply("steht nicht mehr zur Wahl");
        assertThat(discord.calls).noneMatch(c -> c.method().equals("PUT"));
    }

    @Test
    void newsAndVersionsArePostedOnce() {
        connect();
        setup();
        // Der Minutentakt kann sich die laufende Version schon gemerkt haben.
        db.sql("DELETE FROM discord_posts WHERE kind = 'release'").update();
        db.sql("INSERT INTO discord_posts (kind, ref) VALUES ('release', '0.46.0'), ('release', '0.9.0')").update();
        db.sql("INSERT INTO news (title, text, author, published_at) VALUES ('Früher', 'Alt', 'Team', now() - interval '1 day'), "
                + "('Wartung am Abend', 'Um 22 Uhr', 'Team', now())").update();
        db.sql("INSERT INTO news (title, text, author, published_at, on_site) VALUES ('Nur im Spiel', 'Intern', 'Team', now(), false)").update();
        Object running = ReflectionTestUtils.getField(bot, "version");
        ReflectionTestUtils.setField(bot, "version", "0.48.0");
        settings.set("sites.news.address", "https://news.example.org");
        settings.set("sites.news.shown", "ON");
        publisher.publishEvent(new WorldChanged());
        try {
            ReflectionTestUtils.invokeMethod(bot, "post");
            ReflectionTestUtils.invokeMethod(bot, "post");
        } finally {
            settings.set("sites.news.address", "");
            settings.set("sites.news.shown", "AUTO");
            ReflectionTestUtils.setField(bot, "version", running);
            db.sql("DELETE FROM news WHERE title IN ('Früher', 'Wartung am Abend', 'Nur im Spiel')").update();
        }

        assertThat(posts("ankündigungen")).singleElement().satisfies(m -> assertThat(m.toString()).contains("Wartung am Abend", "https://news.example.org/ankuendigungen/"));
        assertThat(posts("updates")).singleElement().satisfies(m -> assertThat(m.toString()).contains("ist da", "Version 0.48.0", "Version 0.47.0", "https://news.example.org/updates/0.48.0")
                .doesNotContain("Version 0.46.0"));
    }

    private void round() {
        ReflectionTestUtils.invokeMethod(bot, "post");
    }

    @Test
    void theBotThanksForAMilestoneOnce() {
        connect();
        setup();
        milestones.reach(MilestoneService.Type.ONLINE, 10);
        try {
            round();
            round();
            assertThat(posts("ankündigungen")).singleElement().satisfies(m -> assertThat(m.toString())
                    .contains("Danke! 10 Spieler gleichzeitig", "10.000 Credits", "<@&"));
        } finally {
            db.sql("DELETE FROM special_rewards WHERE id IN (SELECT reward_id FROM milestones)").update();
            db.sql("DELETE FROM milestones").update();
        }
    }

    @Test
    void eventsAreAnnouncedOnceAndTheEndOnlyAfterTheStart() {
        connect();
        setup();
        db.sql("INSERT INTO events (name, description, theme, start_at, end_at, credits_percent) VALUES "
                + "('Sturmwoche', 'Es weht', 'STORM', now() - interval '1 hour', now() + interval '1 hour', 20), "
                + "('Vorbei', 'Alt', 'NONE', now() - interval '2 days', now() - interval '1 day', 0)").update();
        try {
            round();
            round();
            assertThat(posts("events")).singleElement().satisfies(m ->
                    assertThat(m.toString()).contains("Sturmwoche hat begonnen", "20 % mehr Credits", "<@&"));
            db.sql("UPDATE events SET end_at = now() WHERE name = 'Sturmwoche'").update();
            round();
            round();
            assertThat(posts("events")).hasSize(2);
            assertThat(posts("events").toString()).contains("Sturmwoche ist vorbei").doesNotContain("Vorbei hat");
        } finally {
            db.sql("DELETE FROM events WHERE name IN ('Sturmwoche', 'Vorbei')").update();
        }
    }

    /** Auch wenn mehrere Lagen denselben Raum nutzen und er schon lange offen ist. */
    @Test
    void everyPlannedGlobalMissionIsAnnouncedOnceWhenItsAreaOpens() {
        connect();
        setup();
        settings.set("global.stagingHours", 2);
        Map<String, Object> plan = new java.util.HashMap<>(Map.of("audience", "GLOBAL", "place", "POINT", "point", SCENE, "template",
                "gl-vegetationsbrand", "count", 1, "bonus", 0, "special", "ADMIN", "activeOnly", false, "scale", 1));
        plan.put("staging", SCENE);
        plan.put("at", java.time.Instant.now().plusSeconds(3 * 3600).toString());
        ok(owner.post(ADMIN + "/deployments", plan));
        round();
        assertThat(opened()).as("noch zu").isEmpty();
        db.sql("UPDATE staging_areas SET opens_at = now(), keep = true WHERE user_id IS NULL").update();
        announceNow(1);
        round();
        round();
        assertThat(opened()).singleElement().satisfies(m -> assertThat(m.toString()).contains("beginnt <t:", "<@&"));

        // Dieselbe Fläche für die nächste Lage: Sie steht schon offen, gemeldet wird trotzdem.
        plan.remove("staging");
        plan.put("stagingId", db.sql("SELECT id FROM staging_areas WHERE user_id IS NULL").query(Long.class).single());
        plan.put("at", java.time.Instant.now().plusSeconds(5 * 3600).toString());
        ok(owner.post(ADMIN + "/deployments", plan));
        round();
        assertThat(opened()).as("noch zu früh").hasSize(1);
        announceNow(2);
        round();
        round();
        assertThat(opened()).hasSize(2);

        // Bleibt der Raum nach den Lagen stehen, öffnet er nicht noch einmal.
        db.sql("DELETE FROM staging_links").update();
        round();
        assertThat(opened()).hasSize(2);
        db.sql("UPDATE deployments SET state = 'CANCELLED' WHERE state = 'PLANNED'").update();
        db.sql("DELETE FROM staging_areas WHERE user_id IS NULL").update();
        settings.set("global.stagingHours", 12);
    }

    private List<?> opened() {
        return posts("großschadenslagen").stream().filter(m -> m.toString().contains("Bereitstellungsraum offen")).toList();
    }

    private void announceNow(int expected) {
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'staging.announce'").update();
        eventually().until(() -> db.sql("SELECT count(*) FROM staging_links WHERE announced_at IS NOT NULL").query(Integer.class).single() == expected);
    }

    @Test
    void globalMissionsAreAnnouncedWithTheirResult() {
        connect();
        setup();
        db.sql("UPDATE missions SET state = 'EXPIRED', finished_at = now() WHERE global AND state = 'OPEN'").update();
        Client helper = settled();
        long vehicle = vehicle(helper, home(helper));
        settings.set("global.stagingHours", 0);
        ok(owner.post(ADMIN + "/deployments", Map.of("audience", "GLOBAL", "place", "POINT", "point", SCENE, "template",
                "gl-vegetationsbrand", "count", 1, "bonus", 0, "special", "ADMIN", "activeOnly", false, "scale", 1)));
        long mission = eventually().until(() -> db.sql("SELECT id FROM missions WHERE global AND state = 'OPEN' "
                + "AND special IS NOT NULL").query(Long.class).optional(), java.util.Optional::isPresent).get();
        round();
        round();
        assertThat(posts("großschadenslagen")).singleElement().satisfies(m ->
                assertThat(m.toString()).contains("Großschadenslage: ", "26.000 Credits"));

        db.sql("UPDATE missions SET requirements_json = :r::jsonb, work_remaining_ms = 500, reinforcement_json = NULL WHERE id = :id")
                .param("r", "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":1}]").param("id", mission).update();
        travelMillis = 100;
        ok(helper.alarm(mission, vehicle));
        eventually().until(() -> missionState(mission).equals("DONE"));
        round();
        round();
        assertThat(posts("großschadenslagen")).hasSize(2);
        assertThat(posts("großschadenslagen").toString()).contains("Geschafft", "1 Spieler mit 1 ");
    }

    private Response book(Client client, String text, int days, long price) {
        return client.post("/api/v1/alliance/ads", Map.of("text", text, "days", days, "price", price));
    }

    @Test
    void allianceAdsArePaidByTheTreasuryAndSentOverTheDays() {
        Client leader = settled();
        long alliance = found(leader);
        Client member = settled();
        join(leader, member);
        ok(donate(leader, 100_000));
        String text = "Wir suchen Verstärkung für unseren *Verbund* im Norden.";
        assertThat(book(leader, text, 1, 10_000).status()).as("ohne Bot").isEqualTo(409);
        connect();
        setup();

        assertThat(book(member, text, 1, 10_000).status()).as("ohne Recht").isEqualTo(403);
        assertThat(book(leader, text, 4, 40_000).status()).as("zu lang").isEqualTo(400);
        assertThat(book(leader, text, 1, 1).status()).as("falscher Preis").isEqualTo(409);
        for (String bad : List.of("Kommt alle auf https://beispiel.test vorbei", "Unser Server ist discord.gg/abcdef hier",
                "Kommt zu <@123456789012345678> und spielt", "Alles Weitere unter bit.ly/abcdef",
                "Hallo @everyone, kommt zu uns", "Schreibt uns <mailto:wir@beispiel>")) {
            assertThat(book(member, bad, 1, 10_000).status()).as(bad).isEqualTo(400);
        }
        ok(book(leader, text, 1, 10_000));
        assertThat(treasury(alliance)).isEqualTo(90_000);
        assertThat(book(leader, text, 1, 10_000).status()).as("läuft schon").isEqualTo(409);
        eventually().until(() -> posts("verbandswerbung").size() == 1);
        assertThat(posts("verbandswerbung").toString()).contains("im Norden", "2 Mitglieder");
        round();
        assertThat(posts("verbandswerbung")).hasSize(1);
        assertThat(value("SELECT extract(epoch FROM next_at - created_at)::bigint / 60 FROM alliance_ads WHERE alliance_id = :id",
                alliance, Long.class)).isEqualTo(360);

        for (int i = 0; i < 5; i++) {
            db.sql("UPDATE alliance_ads SET next_at = now() WHERE alliance_id = :id").param("id", alliance).update();
            round();
        }
        eventually().untilAsserted(() -> assertThat(posts("verbandswerbung")).hasSize(4));
        assertThat(leader.get("/api/v1/alliance/ads").body().at("/ads/0/state").asText()).isEqualTo("DONE");

        // Mit der Adresse des Spiels bekommen auch die früheren den Knopf zum Beitreten.
        assertThat(posts("verbandswerbung").toString()).doesNotContain("?verbund=");
        ObjectNode options = state().get("options").deepCopy();
        assertThat(owner.send("PUT", PATH + "/options", options.deepCopy().put("gameUrl", "spiel.example.de/x"), true).status()).isEqualTo(400);
        ok(owner.send("PUT", PATH + "/options", options.put("gameUrl", "https://spiel.example.de"), true));
        round();
        String link = "https://spiel.example.de/?verbund=" + alliance;
        eventually().untilAsserted(() -> assertThat(posts("verbandswerbung")).hasSize(4).allMatch(m -> m.toString().contains(link)));
        ok(book(leader, text, 1, 10_000));
        db.sql("UPDATE alliance_ads SET next_at = now() WHERE alliance_id = :id AND state = 'RUNNING'").param("id", alliance).update();
        round();
        eventually().untilAsserted(() -> assertThat(posts("verbandswerbung")).hasSize(5).allMatch(m -> m.toString().contains(link)));
        assertThat(member.get("/api/v1/alliances/" + alliance).body().get("members").asInt()).isEqualTo(2);
        assertThat(member.get("/api/v1/alliances/999999").status()).isEqualTo(404);
    }

    @Test
    void theTeamStopsAnAdAndRefundsTheRest() {
        connect();
        setup();
        Client leader = settled();
        long alliance = found(leader);
        ok(donate(leader, 50_000));
        ok(book(leader, "Wir suchen Verstärkung für die Nachtschicht.", 2, 20_000));
        eventually().until(() -> posts("verbandswerbung").size() == 1);
        long ad = value("SELECT id FROM alliance_ads WHERE alliance_id = :id", alliance, Long.class);

        assertThat(leader.post(ADMIN + "/alliance-ads/" + ad + "/stop", Map.of("refund", true, "reason", "x")).status()).isEqualTo(404);
        ok(owner.post(ADMIN + "/alliance-ads/" + ad + "/stop", Map.of("refund", true, "reason", "Unpassend")));

        assertThat(treasury(alliance)).isEqualTo(30_000 + 17_500);
        assertThat(bookedSum(alliance)).isEqualTo(treasury(alliance));
        assertThat(delete(leader, "/api/v1/alliance/ads/" + ad).status()).isEqualTo(404);
        // Nach dem Ende ist wieder Platz, wer selbst beendet, bekommt nichts zurück.
        ok(book(leader, "Wir suchen Verstärkung für die Frühschicht.", 1, 10_000));
        // Beenden und neu buchen bringt keine zusätzliche Nachricht.
        round();
        assertThat(posts("verbandswerbung")).hasSize(1);
        long second = value("SELECT max(id) FROM alliance_ads WHERE alliance_id = :id", alliance, Long.class);
        ok(delete(leader, "/api/v1/alliance/ads/" + second));
        assertThat(treasury(alliance)).isEqualTo(37_500);
    }

    private List<ObjectNode> posts(String channel) {
        return discord.messages.getOrDefault(discord.channel(channel).get("id").asText(), List.of());
    }

    @Test
    void setupStopsWithoutPermissionsBeforeCreatingAnything() {
        discord.botPermissions = 1024;
        connect();
        build("EXTEND");
        assertThat(state().get("bot").get("progress").toString()).contains("fehlen Rechte");
        assertThat(discord.channels).isEmpty();
    }

    @Test
    void anotherServerDoesNotSilenceTheBot() throws Exception {
        connect();
        setup();
        discord.joinOther();
        eventually().until(() -> state().get("bot").get("servers").size() == 2);

        assertThat(state().get("bot").get("server").asText()).isEqualTo(FakeDiscord.GUILD);
        openTicket("Geht noch");
        expectReply("Dein Ticket ist offen");
    }

    @Test
    void anAreaCanBecomePrivateLater() {
        connect();
        setup();
        ObjectNode options = (ObjectNode) state().get("options");
        options.put("layout", options.get("layout").asText().replace("# 💡 Hilfe", "# 💡 Hilfe (team)"));
        ok(owner.send("PUT", PATH + "/options", options, true));
        discord.calls.clear();

        setup();

        for (String name : List.of("Hilfe", "fragen")) {
            String path = "/channels/" + discord.channel(name).get("id").asText() + "/permissions/" + FakeDiscord.GUILD;
            assertThat(discord.calls).filteredOn(c -> c.path().equals(path)).singleElement()
                    .satisfies(c -> assertThat(mapper.readTree(c.body()).get("deny").asLong() & 1024).isNotZero());
        }
        assertThat(state().get("bot").get("progress").toString()).contains("Kanal ❓┃fragen ist jetzt nur für das Team sichtbar");
    }

    @Test
    void aRenamedAreaKeepsItsChannels() {
        connect();
        setup();
        int channels = discord.channels.size();
        ObjectNode options = (ObjectNode) state().get("options");
        options.put("layout", options.get("layout").asText().replace("# 💡 Hilfe", "# 💡 hilfe ──"));
        ok(owner.send("PUT", PATH + "/options", options, true));

        setup();

        assertThat(discord.channels).hasSize(channels);
    }

    private ObjectNode foreignChannel(String id, String name) {
        ObjectNode channel = mapper.createObjectNode().put("id", id).put("type", 0).put("name", name).put("position", 0)
                .put("guild_id", FakeDiscord.GUILD);
        channel.putArray("permission_overwrites");
        discord.channels.put(id, channel);
        return channel;
    }

    @Test
    void rebuildingEmptiesTheServerFirst() throws Exception {
        discord.roles.put("260000000000000001", foreignRole("260000000000000001", "Alte Rolle"));
        discord.roles.put("260000000000000002", foreignRole("260000000000000002", "Owner"));
        discord.roles.put("260000000000000003", foreignRole("260000000000000003", "Anderer Bot").put("managed", true));
        foreignChannel("270000000000000001", "alter-kanal");
        foreignChannel("270000000000000002", "🚨 Leitstelle").put("type", 4);
        connect();
        rebuild();

        assertThat(discord.channels).doesNotContainKeys("270000000000000001", "270000000000000002");
        assertThat(discord.roles).doesNotContainKeys("260000000000000001", "260000000000000002").containsKey("260000000000000003");
        String lead = discord.role("Owner").get("id").asText();
        assertThat(discord.calls).filteredOn(c -> c.method().equals("PATCH")
                && c.path().endsWith("/roles/" + FakeDiscord.GUILD)).singleElement()
                .satisfies(c -> assertThat(mapper.readTree(c.body()).get("permissions").asLong() & 1024).isNotZero());
        int channels = discord.channels.size();
        openTicket("Geht verloren");
        expectReply("Dein Ticket ist offen");

        rebuild();

        assertThat(discord.channels).hasSize(channels);
        assertThat(state().get("tickets")).isEmpty();
        assertThat(discord.role("Owner").get("id").asText()).isNotEqualTo(lead);
        openTicket("Neu eröffnet");
        expectReply("Dein Ticket ist offen");
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE action = 'Leeren und Neuaufbau des Discord-Servers gestartet'")
                .query(Long.class).single()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void nothingIsDeletedWhenSomethingCouldNotBe() {
        foreignChannel("270000000000000001", "bleibt");
        foreignChannel("270000000000000002", "verborgen").withArray("permission_overwrites").addObject()
                .put("id", "250000000000000001").put("type", 0).put("allow", "0").put("deny", "1024");
        connect();
        assertThat(refusedRebuild()).contains("nichts gelöscht", "verborgen", "Administrator");
        discord.channels.remove("270000000000000002");
        discord.roles.put("260000000000000001", foreignRole("260000000000000001", "Chef").put("position", 205));
        reconnect();
        assertThat(refusedRebuild()).contains("nichts gelöscht", "Chef", "ganz nach oben");
        discord.community = true;
        reconnect();
        assertThat(refusedRebuild()).contains("nichts gelöscht", "Community");
        assertThat(discord.channels).containsOnlyKeys("270000000000000001");
        assertThat(discord.roles).containsOnlyKeys("260000000000000001");
    }

    @Test
    void anInterruptedRebuildLosesNoTickets() throws Exception {
        connect();
        setup();
        openTicket("Bleibt offen");
        expectReply("Dein Ticket ist offen");
        int roles = discord.roles.size();
        discord.keepChannels = true;
        assertThat(refusedRebuild()).contains("Discord hat abgebrochen", "bisher 0");
        assertThat(state().get("tickets")).hasSize(1);
        discord.keepChannels = false;
        setup();
        assertThat(discord.roles).hasSize(roles);
    }

    @Test
    void outdatedSettingsAndBorrowedRightsStopBeforeDeleting() {
        foreignChannel("270000000000000001", "bleibt");
        connect();
        assertThat(owner.post(PATH + "/setup", Map.of("mode", "RESET")).status()).isEqualTo(409);
        assertThat(owner.post(PATH + "/setup", Map.of("mode", "RESET", "server", "210000000000000001")).status()).isEqualTo(409);
        db.sql("UPDATE discord_settings SET options_json = jsonb_build_object('layout', E'# Neu\\n🚒 wache: a\\n🚑 wache: b')").update();
        assertThat(refusedRebuild()).contains("nichts geändert", "Kanal");
        db.sql("UPDATE discord_settings SET options_json = '{}'").update();

        discord.roles.put("260000000000000001", foreignRole("260000000000000001", "Bots")
                .put("permissions", String.valueOf(discord.botPermissions)));
        discord.extraBotRole = "260000000000000001";
        discord.botPermissions = 1024;
        reconnect();
        assertThat(refusedRebuild()).contains("nichts gelöscht", "Einladungslink");
        assertThat(discord.channels).containsOnlyKeys("270000000000000001");
        assertThat(discord.roles).containsOnlyKeys("260000000000000001");
    }

    @Test
    void ownNamesWithEmojisKeepWorkingAfterTheUpdate() throws Exception {
        connect();
        setup();
        db.sql("UPDATE discord_objects SET key = 'role:🔧 THW' WHERE key = 'role:THW'").update();
        db.sql("UPDATE discord_objects SET key = 'section:🔒 Team' WHERE key = 'section:Team'").update();
        String panel = discord.channel("rollen").get("id").asText();
        click(LENA, List.of(), panel, "role:🔧 THW");
        eventually().until(() -> discord.calls.stream().anyMatch(c -> c.method().equals("PUT") && c.path().contains("/members/")));
        int channels = discord.channels.size();
        int roles = discord.roles.size();
        setup();
        assertThat(discord.channels).hasSize(channels);
        assertThat(discord.roles).hasSize(roles);
    }

    private void reconnect() {
        ok(owner.post(PATH + "/reconnect", Map.of()));
        eventually().pollInterval(Duration.ofMillis(400)).until(() -> state().get("bot").get("progress").isEmpty() && state().get("bot").has("server")
                && state().get("bot").get("status").asText().equals("ONLINE"));
    }

    @Test
    void namesAndMessagesAreDesigned() throws Exception {
        connect();
        setup();
        assertThat(discord.channel("willkommen").get("name").asText()).isEqualTo("👋┃willkommen");
        assertThat(discord.role("Feuerwehr").toString()).contains("🚒 Feuerwehr", String.valueOf(0xE53935));
        // Nur diese Kanäle haben einen Banner. In anderen postet der Bot im Minutentakt dazwischen, dort ohne Bild.
        List<String> designed = List.of("willkommen", "regeln", "rollen", "konto-verknüpfen", "ticket-eröffnen");
        assertThat(designed).allSatisfy(name -> {
            JsonNode message = posts(name).get(0);
            assertThat(message.get("content").asText()).isEmpty();
            assertThat(message.get("embeds")).hasSize(2);
        });
        JsonNode welcome = posts("willkommen").get(0).get("embeds").get(1);
        assertThat(welcome.get("title").asText()).isEqualTo("🚨 Willkommen in der Leitstelle!");
        assertThat(welcome.get("color").asInt()).isEqualTo(0xE3141B);

        // Ein früherer Text ohne Embed wird ersetzt.
        discord.calls.clear();
        setup();
        assertThat(discord.calls).filteredOn(c -> c.method().equals("PATCH") && designed.stream()
                .anyMatch(name -> c.path().contains(discord.channel(name).get("id").asText() + "/messages/"))).isNotEmpty().allSatisfy(c -> {
            assertThat(c.body()).contains("\"content\":\"\"", "attachment://");
        });
    }

    @Test
    void existingRolesNeverOpenTicketsOrPrivateChannels() {
        discord.roles.put("260000000000000001", foreignRole("260000000000000001", "👑 Owner"));
        discord.roles.put("260000000000000002", foreignRole("260000000000000002", "THW"));
        ObjectNode secret = mapper.createObjectNode().put("id", "270000000000000001").put("type", 0).put("name", "geheim")
                .put("position", 0).put("guild_id", FakeDiscord.GUILD);
        secret.withArray("permission_overwrites").addObject().put("id", "260000000000000002").put("type", 0).put("allow", "1024")
                .put("deny", "0");
        discord.channels.put("270000000000000001", secret);
        connect();
        setup();
        assertThat(discord.roles.values()).filteredOn(r -> FakeDiscord.plain(r).equals("Owner")).hasSize(2);
        assertThat(discord.roles.values()).filteredOn(r -> FakeDiscord.plain(r).equals("THW")).hasSize(2);
    }

    private ObjectNode foreignRole(String id, String name) {
        ObjectNode role = mapper.createObjectNode().put("id", id).put("name", name).put("permissions", "0").put("position", 1)
                .put("color", 0).put("hoist", false).put("managed", false).put("mentionable", false);
        role.putObject("colors").put("primary_color", 0);
        return role;
    }

    @Test
    void aChannelThatCouldNotBeDeletedGoesAfterReconnecting() throws Exception {
        connect();
        setup();
        openTicket("Bleibt hängen");
        expectReply("Dein Ticket ist offen");
        String channel = state().get("tickets").get(0).get("channelId").asText();
        discord.keepChannels = true;
        discord.interact(5, LENA, List.of(), channel, "{\"custom_id\": \"ticket:closing\", \"components\": []}");
        expectReply("nicht geklappt");
        assertThat(discord.channels).containsKey(channel);

        discord.keepChannels = false;
        ok(owner.post(PATH + "/reconnect", Map.of()));
        eventually().until(() -> !discord.channels.containsKey(channel));
    }

    private JsonNode paint() {
        // Nach dem Einrichten räumt der Bot noch auf, so lange nimmt er keinen weiteren Auftrag an.
        eventually().atMost(Duration.ofSeconds(60)).until(() -> owner.post(PATH + "/art", Map.of()).status() != 409);
        eventually().atMost(Duration.ofSeconds(60)).until(() -> !owner.get(PATH + "/art").body().get("working").asBoolean());
        return owner.get(PATH + "/art").body();
    }

    @Test
    void emojisStickersAndTheProfileAreFilledIn() throws Exception {
        connect();
        discord.emojiSlots = 120;
        discord.emojis.add((ObjectNode) new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"id\": \"270000000000000001\", \"name\": \"eigenes\", "
                + "\"animated\": false, \"available\": true, \"managed\": false, \"require_colons\": true, \"roles\": []}"));

        JsonNode art = paint();

        // 119 freie Plätze für normale Emojis, für die animierten reicht es.
        assertThat(art.at("/emojis/done").asInt()).as(art.toString()).isEqualTo(239);
        assertThat(art.at("/emojis/all").asInt()).isEqualTo(500);
        assertThat(art.at("/emojis/full").asBoolean()).isTrue();
        assertThat(art.at("/stickers/done").asInt()).isEqualTo(59);
        assertThat(discord.stickers.get(0).get("tags").asText()).isEqualTo("wave");
        assertThat(discord.guildChanges.path("description").asText()).contains("Browserspiel");
        assertThat(discord.profile.at("/traits/0/label").asText()).isEqualTo("Blaulicht-Browserspiel");
        assertThat(art.get("notes").toString()).contains("Beschreibung des Servers gesetzt", "Eigenschaften des Servers gesetzt");

        // Von Hand gelöscht bleibt gelöscht, neue Plätze füllt der Bot.
        discord.emojiSlots = 251;
        String removed = discord.emojis.remove(1).get("name").asText();
        ObjectNode options = state().get("options").deepCopy();
        ((ObjectNode) options.get("look")).put("botText", "Neu");
        ok(owner.send("PUT", PATH + "/options", options, true));
        eventually().atMost(Duration.ofSeconds(60)).until(() -> owner.get(PATH + "/art").body().at("/emojis/done").asInt() == 499);
        eventually().until(() -> !owner.get(PATH + "/art").body().get("working").asBoolean());
        assertThat(owner.get(PATH + "/art").body().at("/emojis/missing").asInt()).isEqualTo(1);
        assertThat(discord.emojis).noneMatch(e -> e.get("name").asText().equals(removed)).anyMatch(e -> e.get("name").asText().equals("eigenes"));

        // Auch ein Neuaufbau löscht keine Emojis und vergisst nicht, was weg soll.
        rebuild();
        assertThat(db.sql("SELECT count(*) FROM discord_objects WHERE key LIKE 'emoji:%'").query(Long.class).single()).isEqualTo(500);

        // Erst der Knopf holt es zurück. Lässt Discord das Profil nicht zu, steht da, was zu tun ist.
        discord.profileClosed = true;
        assertThat(paint().get("notes").toString()).contains("von Hand");
        assertThat(discord.emojis).hasSize(501).anyMatch(e -> e.get("name").asText().equals(removed));
        assertThat(discord.stickers).hasSize(59);
    }

    private String written(String channel) {
        return posts(channel).get(posts(channel).size() - 1).toString();
    }

    @Test
    void theBotWritesWithTheEmojisOfTheServer() throws Exception {
        ObjectNode options = (ObjectNode) state().get("options");
        options.put("images", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        connect();
        setup();
        assertThat(written("willkommen")).contains("{\"name\":\"🎫\"}").doesNotContain("<:");
        JsonNode list = owner.get(PATH + "/art/emojis").body();
        assertThat(list).hasSize(500).noneMatch(e -> e.get("there").asBoolean());

        // Was schon lange in den Kanälen steht, wechselt von selbst. Eine von Hand gelöschte Nachricht hält das nicht auf.
        discord.messages.get(discord.channel("regeln").get("id").asText()).clear();
        // Ein Titelbild steht bei Discord nicht mehr unter den Anhängen, sobald die Nachricht es zeigt.
        ((ObjectNode) posts("rollen").get(0).get("embeds").get(0)).putObject("image").put("url", "https://cdn.discordapp.com/attachments/12/34/rollen.png?ex=6a");
        paint();
        eventually().until(() -> db.sql("SELECT count(*) FROM discord_objects WHERE key = 'icons'").query(Long.class).single() == 1);
        String ticket = discord.emojis.stream().filter(e -> e.get("name").asText().equals("a_ticket")).findFirst().orElseThrow().get("id").asText();
        assertThat(written("willkommen")).contains("{\"name\":\"a_ticket\",\"id\":\"" + ticket + "\",\"animated\":true}").doesNotContain("🎫");
        assertThat(posts("rollen").get(0).toString()).contains("attachment://rollen.png").doesNotContain("cdn.discordapp.com/attachments");
        assertThat(discord.channel("willkommen").get("name").asText()).contains("👋");
        list = owner.get(PATH + "/art/emojis").body();
        assertThat(list).allMatch(e -> e.get("there").asBoolean());
        assertThat(list).filteredOn(e -> e.get("name").asText().equals("a_ticket")).first()
                .satisfies(e -> assertThat(e.get("replaces").toString()).isEqualTo("[\"🎫\"]"));
        var picture = owner.http.send(java.net.http.HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/admin/discord/art/emojis/a_ticket.gif")).build(),
                java.net.http.HttpResponse.BodyHandlers.ofByteArray());
        assertThat(picture.statusCode()).isEqualTo(200);
        assertThat(new String(picture.body(), 0, 3, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("GIF");
        assertThat(owner.get(PATH + "/art/emojis/bilder.json").status()).isEqualTo(404);

        // Auch mit Bild, dann steckt der Text in einem Teil der Sendung.
        options = state().get("options").deepCopy();
        options.put("images", true);
        ok(owner.send("PUT", PATH + "/options", options, true));
        eventually().until(() -> !owner.get(PATH + "/art").body().get("working").asBoolean());
        discord.calls.clear();
        build("EXTEND");
        assertThat(discord.calls).anyMatch(c -> c.method().equals("PATCH") && c.body().contains("payload_json") && c.body().contains(ticket));

        // Gerade gelöscht: lieber das normale Emoji als gar keine Nachricht.
        options.put("images", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        eventually().until(() -> !owner.get(PATH + "/art").body().get("working").asBoolean());
        discord.emojis.removeIf(e -> e.get("name").asText().equals("a_ticket"));
        build("EXTEND");
        assertThat(written("willkommen")).contains("{\"name\":\"🎫\"}");

        // Ausgeschaltet kehren die normalen zurück.
        ((ObjectNode) options.get("look")).put("icons", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        eventually().untilAsserted(() -> assertThat(written("rollen") + written("willkommen") + written("konto-verknüpfen")).doesNotContain("\"animated\"", "<:", "<a:"));
    }

    @Test
    void optionsAreChecked() {
        ObjectNode options = (ObjectNode) state().get("options");
        assertThat(owner.send("PUT", PATH + "/options", options, true).status()).isEqualTo(200);
        options.withArray("roles").add("Verknüpft");
        assertThat(owner.send("PUT", PATH + "/options", options, true).status()).isEqualTo(400);
        options.set("roles", mapper.createArrayNode().add("Ost"));
        options.put("layout", "allgemein: ohne Bereich");
        Response refused = owner.send("PUT", PATH + "/options", options, true);
        assertThat(refused.body().get("message").asText()).contains("Zeile 1");
        options.put("layout", "# Neu (team)\nintern: x\n+ Runde");
        ok(owner.send("PUT", PATH + "/options", options, true));
        assertThat(state().get("options").get("roles").get(0).asText()).isEqualTo("Ost");
    }

    private String location(Client client, String path) throws Exception {
        var answer = client.http.send(java.net.http.HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(answer.statusCode()).as("%s", answer.body()).isEqualTo(302);
        return answer.headers().firstValue("Location").orElseThrow();
    }

    @Test
    void playersLinkWithOneClickOnDiscord() throws Exception {
        Client client = player();
        assertThat(owner.send("PUT", PATH + "/secret", Map.of("secret", FakeDiscord.SECRET), true).status()).as("ohne Bot").isEqualTo(409);
        connect();
        ObjectNode options = (ObjectNode) state().get("options");
        options.put("gameUrl", "https://spiel.example.org");
        ok(owner.send("PUT", PATH + "/options", options, true));
        assertThat(client.get("/api/v1/discord").body().get("login").asBoolean()).isFalse();
        assertThat(client.post("/api/v1/discord/login", null).status()).isEqualTo(409);
        assertThat(owner.send("PUT", PATH + "/secret", Map.of("secret", "zu kurz"), true).status()).isEqualTo(400);
        Response saved = owner.send("PUT", PATH + "/secret", Map.of("secret", FakeDiscord.SECRET), true);
        ok(saved);
        assertThat(saved.body().toString()).doesNotContain(FakeDiscord.SECRET);
        assertThat(saved.body().at("/login/redirect").asText()).isEqualTo("https://spiel.example.org/api/v1/discord/callback");
        assertThat(client.get("/api/v1/discord").body().get("login").asBoolean()).isTrue();

        String page = client.post("/api/v1/discord/login", null).body().get("url").asText();
        assertThat(page).startsWith("https://discord.com/oauth2/authorize?").contains("scope=identify", "client_id=" + FakeDiscord.BOT)
                .doesNotContain(FakeDiscord.SECRET);
        String nonce = page.replaceAll(".*[?&]state=([^&]+).*", "$1");
        String path = "/api/v1/discord/callback?code=gut&state=";
        assertThat(location(player(), path + nonce)).as("fremde Sitzung").isEqualTo("/?discord=fehler");
        assertThat(location(new Client(), path + nonce)).as("ohne Anmeldung").isEqualTo("/?discord=abgemeldet");
        discord.account = FakeDiscord.ABSENT;
        assertThat(location(client, path + nonce)).as("nicht auf dem Server").isEqualTo("/?discord=server");
        assertThat(client.get("/api/v1/discord").body().path("name").isTextual()).isFalse();
        discord.account = FakeDiscord.OAUTH;
        nonce = client.post("/api/v1/discord/login", null).body().get("url").asText().replaceAll(".*[?&]state=([^&]+).*", "$1");
        assertThat(location(client, path + "veraltet")).as("älterer Tab").isEqualTo("/?discord=fehler");
        long before = credits(client);
        assertThat(client.get("/api/v1/discord").body().get("reward").asLong()).isEqualTo(15_000);
        assertThat(location(client, path + nonce)).isEqualTo("/?discord=belohnt");
        assertThat(credits(client)).isEqualTo(before + 15_000);
        assertThat(client.get("/api/v1/discord").body().get("reward").asLong()).isZero();
        assertThat(client.get("/api/v1/discord").body().get("name").asText()).isEqualTo("lena.funk");
        assertThat(location(client, path + nonce)).as("nur einmal").isEqualTo("/?discord=fehler");

        client.post("/api/v1/discord/login", null);
        assertThat(location(client, "/api/v1/discord/callback?error=access_denied")).isEqualTo("/?discord=abgebrochen");
        settings.set("system.maintenance", true);
        assertThat(location(client, path + nonce)).as("Wartung").isEqualTo("/");
        settings.set("system.maintenance", false);
        ok(owner.send("PUT", PATH + "/secret", Map.of("secret", ""), true));
        assertThat(client.get("/api/v1/discord").body().get("login").asBoolean()).isFalse();
        // Der Weg mit dem Code bleibt.
        assertThat(client.post("/api/v1/discord/code", Map.of()).body().get("code").asText()).hasSize(8);
    }

    @org.springframework.beans.factory.annotation.Autowired
    de.leitstellelive.discord.DiscordRestore restore;

    /** Wer zustimmt, kommt nach einem Angriff auf Knopfdruck zurück, und die Zustimmung lässt sich überall zurückziehen. */
    @Test
    void membersWhoAgreedComeBackAtThePushOfAButton() throws Exception {
        connect();
        ObjectNode options = (ObjectNode) state().get("options");
        options.put("gameUrl", "https://spiel.example.org");
        ok(owner.send("PUT", PATH + "/options", options, true));
        assertThat(owner.get(PATH + "/restore").body().get("problem").asText()).contains("Client-Secret");
        ok(owner.send("PUT", PATH + "/secret", Map.of("secret", FakeDiscord.SECRET), true));
        assertThat(owner.get(PATH + "/restore").body().get("problem").asText()).contains("niemand zugestimmt");

        Client client = player();
        discord.joins = false;
        assertThat(link(client)).as("ohne Zustimmung").isEqualTo("/?discord=belohnt");
        assertThat(client.get("/api/v1/discord").body().get("restore").asText()).isEqualTo("ASK");
        assertThat(client.post("/api/v1/discord/reminder", null).body().get("restore").asBoolean()).isTrue();
        assertThat(client.post("/api/v1/discord/reminder", null).body().get("restore").asBoolean()).as("nicht gleich wieder").isFalse();
        discord.joins = true;
        assertThat(link(client)).isEqualTo("/?discord=erlaubt");
        Response account = client.get("/api/v1/discord");
        assertThat(account.body().get("restore").asText()).isEqualTo("ALLOWED");
        assertThat(account.body().toString() + owner.get(PATH + "/restore").body()).doesNotContain("dauer-");

        assertThat(admin(Role.ADMIN).send("POST", PATH + "/restore", Map.of("server", "Testleitstelle"), true).status()).isEqualTo(403);
        assertThat(owner.send("POST", PATH + "/restore", Map.of("server", "Anderer"), true).status()).isEqualTo(400);
        discord.leave(FakeDiscord.OAUTH, true);
        eventually().until(() -> db.sql("SELECT count(*) FROM discord_links WHERE left_at IS NOT NULL").query(Long.class).single() == 1);
        ok(owner.send("POST", PATH + "/restore", Map.of("server", "Testleitstelle"), true));
        JsonNode run = finished();
        assertThat(run.get("joined").asLong()).as(run.toString()).isEqualTo(1);
        assertThat(discord.gone).isEmpty();
        eventually().until(() -> db.sql("SELECT count(*) FROM discord_links WHERE left_at IS NULL").query(Long.class).single() == 1);
        assertThat(db.sql("SELECT refresh_token FROM discord_links").query(String.class).single()).isEqualTo(discord.consent);

        ok(owner.send("POST", PATH + "/restore", Map.of("server", "Testleitstelle"), true));
        assertThat(finished().get("present").asLong()).as("ist schon da").isEqualTo(1);

        discord.leave(FakeDiscord.OAUTH, false);
        discord.consent = null;
        ok(owner.send("POST", PATH + "/restore", Map.of("server", "Testleitstelle"), true));
        assertThat(finished().get("revoked").asLong()).as("auf Discord zurückgezogen").isEqualTo(1);
        assertThat(client.get("/api/v1/discord").body().get("restore").asText()).isEqualTo("ASK");

        assertThat(link(client)).isEqualTo("/?discord=erlaubt");
        db.sql("UPDATE discord_links SET restore_app = 'andere'").update();
        assertThat(owner.get(PATH + "/restore").body().get("problem").asText()).contains("anderen Bot-Anwendung");
        assertThat(client.get("/api/v1/discord").body().get("restore").asText()).as("fragt neu").isEqualTo("ASK");
        assertThat(owner.send("POST", PATH + "/restore", Map.of("server", "Testleitstelle"), true).status()).isEqualTo(409);
        assertThat(link(client)).isEqualTo("/?discord=erlaubt");

        db.sql("UPDATE discord_links SET discord_id = 310000000000000077").update();
        assertThat(link(client)).as("auf Discord mit einem anderen Konto angemeldet").isEqualTo("/?discord=anderes");
        assertThat(db.sql("SELECT discord_id FROM discord_links").query(Long.class).single()).isEqualTo(310000000000000077L);
        db.sql("UPDATE discord_links SET discord_id = :id").param("id", Long.parseLong(FakeDiscord.OAUTH)).update();

        Response withdrawn = client.send("DELETE", "/api/v1/discord/restore", null, true);
        assertThat(withdrawn.body().get("restore").asText()).isEqualTo("ASK");
        assertThat(withdrawn.body().get("name").asText()).as("bleibt verknüpft").isEqualTo("lena.funk");
        eventually().until(() -> discord.consent == null);

        settings.set("discord.restore", false);
        try {
            assertThat(client.post("/api/v1/discord/login", null).body().get("url").asText()).doesNotContain("guilds.join");
            assertThat(client.get("/api/v1/discord").body().get("restore").asText()).isEqualTo("OFF");
        } finally {
            settings.set("discord.restore", true);
        }
    }

    private String link(Client client) throws Exception {
        String page = client.post("/api/v1/discord/login", null).body().get("url").asText();
        assertThat(page).contains("scope=identify+guilds.join");
        return location(client, "/api/v1/discord/callback?code=gut&state=" + page.replaceAll(".*[?&]state=([^&]+).*", "$1"));
    }

    private JsonNode finished() {
        eventually().until(() -> owner.get(PATH + "/restore").body().at("/run/finishedAt").isTextual());
        return owner.get(PATH + "/restore").body().get("run");
    }

    /** Wer selbst geht, ist nicht mehr verknüpft. Nach einem Rauswurf oder wenn viele auf einmal fehlen, bleibt alles, wie es war. */
    @Test
    void leavingTheServerEndsTheLinkButAnAttackDoesNot() throws Exception {
        connect();
        setup();
        String kim = "310000000000000021";
        String max = "310000000000000022";
        Client lena = linked(LENA);
        Client second = linked(kim);
        Client third = linked(max);

        discord.leave(LENA, false);
        discord.leave(kim, true);
        discord.leave(max, false);
        eventually().until(() -> db.sql("SELECT count(*) FROM discord_links WHERE left_at IS NOT NULL").query(Long.class).single() == 3);
        discord.join(max);
        eventually().until(() -> db.sql("SELECT count(*) FROM discord_links WHERE left_at IS NOT NULL").query(Long.class).single() == 2);
        restore.tick();
        Thread.sleep(300);
        assertThat(isLinked(lena)).as("erst nach zehn Minuten").isTrue();
        db.sql("UPDATE discord_links SET left_at = left_at - interval '11 minutes' WHERE left_at IS NOT NULL").update();
        settings.set("discord.attackLeaves", 4);
        db.sql("UPDATE discord_departures SET left_at = now() - interval '11 minutes'").update();
        restore.tick();
        Thread.sleep(1000);
        assertThat(isLinked(lena)).as("zwei von vier, das könnte erst der Anfang sein").isTrue();
        settings.set("discord.attackLeaves", 15);
        settle();
        assertThat(isLinked(lena)).as("selbst gegangen").isFalse();
        assertThat(isLinked(second)).as("hinausgeworfen").isTrue();
        assertThat(isLinked(third)).as("wieder da").isTrue();

        settings.set("discord.attackLeaves", 3);
        try {
            Client fourth = linked(LENA);
            discord.join(LENA);
            // Ereignisse laufen im Bot nebeneinander, das Kommen muss vor dem Gehen verarbeitet sein.
            Thread.sleep(1000);
            discord.leave(max, false);
            discord.leave(LENA, false);
            eventually().until(() -> db.sql("SELECT count(*) FROM discord_links WHERE left_at IS NOT NULL").query(Long.class).single() == 3);
            // Der Bot war danach stundenlang weg. Mitgezählt hat auch, wessen Verknüpfung schon gelöst ist.
            db.sql("UPDATE discord_links SET left_at = now() - interval '5 hours' WHERE NOT left_kept").update();
            db.sql("UPDATE discord_departures SET left_at = now() - interval '5 hours 20 minutes'").update();
            settle();
            assertThat(isLinked(third)).as("Angriff").isTrue();
            assertThat(isLinked(fourth)).isTrue();
        } finally {
            settings.set("discord.attackLeaves", 15);
        }
    }

    private void settle() {
        eventually().until(() -> {
            restore.tick();
            return db.sql("SELECT count(*) FROM discord_links WHERE left_at < now() - interval '10 minutes' AND NOT left_kept").query(Long.class).single() == 0;
        });
    }

    private static boolean isLinked(Client client) {
        return client.get("/api/v1/discord").body().path("name").isTextual();
    }

    /** Der Code kommt als Direktnachricht und setzt das Passwort genau einmal. */
    @Test
    void forgottenPasswordIsResetByDirectMessage() throws Exception {
        connect();
        setup();
        Client player = linked(LENA);
        assertThat(new Client().get("/api/v1/config").body().get("passwordReset").toString()).contains("DISCORD");
        Client other = new Client();
        // Eine frische Verknüpfung reicht nicht, sie könnte aus einer fremden Hand stammen.
        ok(other.post("/api/v1/auth/forgot", Map.of("login", player.name)));
        eventually().until(() -> db.sql("SELECT count(*) FROM password_resets WHERE user_id = :id").param("id", player.id).query(Long.class).single() == 1);
        Thread.sleep(500);
        assertThat(discord.messages.values().stream().flatMap(List::stream).map(Object::toString)).noneMatch(m -> m.matches("(?s).*`[A-Z0-9]{8}`.*"));
        db.sql("UPDATE discord_links SET linked_at = now() - interval '8 days'").update();
        // Ohne Passwort bliebe eine Übernahme unbemerkt, deshalb zählt dort nur die Anmeldung über Discord.
        String hash = db.sql("SELECT password_hash FROM users WHERE id = :id").param("id", player.id).query(String.class).single();
        db.sql("UPDATE users SET password_hash = '' WHERE id = :id").param("id", player.id).update();
        ok(other.post("/api/v1/auth/forgot", Map.of("login", player.name)));
        eventually().until(() -> db.sql("SELECT count(*) FROM password_resets WHERE user_id = :id").param("id", player.id).query(Long.class).single() == 1);
        Thread.sleep(500);
        assertThat(discord.messages.values().stream().flatMap(List::stream).map(Object::toString)).noneMatch(m -> m.matches("(?s).*`[A-Z0-9]{8}`.*"));
        db.sql("UPDATE users SET password_hash = :hash WHERE id = :id").param("hash", hash).param("id", player.id).update();
        String request = other.post("/api/v1/auth/forgot", Map.of("login", player.name)).body().get("request").asText();
        String[] code = new String[1];
        eventually().until(() -> discord.messages.values().stream().flatMap(List::stream)
                .map(m -> java.util.regex.Pattern.compile("`([A-Z0-9]{8})`").matcher(m.toString())).filter(java.util.regex.Matcher::find)
                .peek(m -> code[0] = m.group(1)).findFirst().isPresent());

        ok(other.post("/api/v1/auth/reset", Map.of("login", player.name, "request", request, "code", code[0], "password", "ganz-neues-passwort")));

        assertThat(player.get("/api/v1/me").status()).as("alte Sitzung").isEqualTo(401);
        ok(other.post("/api/v1/auth/login", Map.of("login", player.name, "password", "ganz-neues-passwort")));
        assertThat(other.post("/api/v1/auth/reset", Map.of("login", player.name, "request", request, "code", code[0], "password", "noch-ein-passwort"))
                .status()).as("nur einmal").isEqualTo(400);
    }

    private Client linked(String discordId) throws Exception {
        Client client = player();
        JsonNode code = client.post("/api/v1/discord/code", Map.of()).body();
        command(discordId, List.of(), "verknuepfen", "{\"name\": \"code\", \"type\": 3, \"value\": \"" + code.get("code").asText().toLowerCase() + "\"}");
        expectReply("Verknüpft mit dem Spielkonto **" + client.name);
        return client;
    }

    private String linkCode(Client client, boolean fresh) {
        return client.post("/api/v1/discord/code", Map.of("fresh", fresh)).body().get("code").asText();
    }

    private void enter(String code) throws Exception {
        command(LENA, List.of(), "verknuepfen", "{\"name\": \"code\", \"type\": 3, \"value\": \"" + code + "\"}");
    }

    @Test
    void aLinkCodeStaysUntilTheNextAndRefusalsNameTheReason() throws Exception {
        connect();
        setup();
        Client client = player();
        String first = linkCode(client, false);
        assertThat(linkCode(client, false)).as("zweites Fenster").isEqualTo(first);
        assertThat(client.post("/api/v1/discord/code", null).body().get("code").asText()).as("älteres Spiel ohne Angabe").isEqualTo(first);
        String second = linkCode(client, true);
        assertThat(second).isNotEqualTo(first);
        enter(first);
        expectReply("gilt nur der neueste");

        db.sql("UPDATE discord_link_codes SET expires_at = now() - interval '1 minute'").update();
        ReflectionTestUtils.invokeMethod(links, "forgetCodes");
        enter(second);
        expectReply("Dieser Code ist abgelaufen");
        String third = linkCode(client, false);
        assertThat(third).as("ein abgelaufener kommt nicht wieder").isNotEqualTo(second);

        db.sql("INSERT INTO weekly_codes (code, credits) VALUES ('MELDER-23456', 0)").update();
        enter("Code: melder-23456");
        expectReply("Wochencode");
        db.sql("INSERT INTO deck_codes (user_id, code, session_version, expires_at) VALUES (:id, 'DECK2345', 0, now() + interval '5 minutes')").param("id", client.id).update();
        enter("DECK 2345");
        expectReply("Stream Deck");
        enter("?");
        expectReply("kein Code zum Verknüpfen");

        submit(LENA, List.of(), "link:code", "code", "Code: " + third.toLowerCase(java.util.Locale.ROOT).substring(0, 4) + " " + third.substring(4) + " bitte");
        expectReply("Verknüpft mit dem Spielkonto **" + client.name);
        enter(third);
        expectReply("schon mit dem Spielkonto **" + client.name);
    }

    /** Jedes Spielkonto und jedes Discord-Konto zählt nur einmal, auch nach dem Lösen. */
    @Test
    void linkingIsRewardedOnce() throws Exception {
        connect();
        setup();
        Client first = linked(LENA);
        long rich = credits(first);
        assertThat(db.sql("SELECT amount FROM transactions WHERE user_id = :id AND reason = 'Discord verknüpft'").param("id", first.id)
                .query(Long.class).list()).containsExactly(15_000L);
        first.send("DELETE", "/api/v1/discord", null, true);
        Client second = player();
        long before = credits(second);
        links.link(second.id, Long.parseLong(LENA), "lena");
        assertThat(credits(second)).as("Discord-Konto schon belohnt").isEqualTo(before);
        links.link(first.id, Long.parseLong(MOD), "mod");
        assertThat(credits(first)).as("Spielkonto schon belohnt").isEqualTo(rich);

        // Wer vor der Belohnung verknüpft war, bekommt sie beim Start, und nur einmal.
        db.sql("DELETE FROM discord_link_rewards").update();
        links.rewardEarlier();
        links.rewardEarlier();
        assertThat(credits(second)).isEqualTo(before + 15_000);
        assertThat(credits(first)).isEqualTo(rich + 15_000);
    }

    private String through(Client client) throws Exception {
        Response page = client.post("/api/v1/auth/external/discord", null);
        ok(page);
        return location(client, "/api/v1/discord/callback?code=gut&state=" + page.body().get("url").asText().replaceAll(".*[?&]state=([^&]+).*", "$1"));
    }

    @Test
    void playersRegisterWithDiscord() throws Exception {
        connect();
        setup();
        assertThat(new Client().get("/api/v1/config").body().get("logins").toString()).isEqualTo("[]");
        ObjectNode options = (ObjectNode) state().get("options");
        options.put("gameUrl", "https://spiel.example.org");
        ok(owner.send("PUT", PATH + "/options", options, true));
        ok(owner.send("PUT", PATH + "/secret", Map.of("secret", FakeDiscord.SECRET), true));
        assertThat(new Client().get("/api/v1/config").body().get("logins").toString()).isEqualTo("[\"DISCORD\"]");

        Client client = new Client();
        assertThat(through(client)).isEqualTo("/?anmeldung=neu");
        assertThat(client.get("/api/v1/auth/external").body().at("/pending/name").asText()).isEqualTo("lena.funk");
        Response done = client.post("/api/v1/auth/register/external", Map.of("name", client.name));
        ok(done);
        client.id = done.body().get("id").asLong();
        var account = client.get("/api/v1/me/account").body();
        assertThat(account.has("email")).isFalse();
        assertThat(account.get("reward").asLong()).isEqualTo(10_000);
        assertThat(client.get("/api/v1/discord").body().get("name").asText()).as("gleich verknüpft").isEqualTo("lena.funk");
        assertThat(db.sql("SELECT count(*) FROM transactions WHERE user_id = :id AND ref_type = 'discord'").param("id", client.id)
                .query(Long.class).single()).isEqualTo(1);

        Client again = new Client();
        assertThat(through(again)).isEqualTo("/");
        assertThat(again.get("/api/v1/me").body().get("name").asText()).isEqualTo(client.name);

        // Eine Verknüpfung allein genügt nicht, ein zweites Konto entsteht daraus aber auch nicht.
        db.sql("DELETE FROM external_logins").update();
        Client linked = new Client();
        assertThat(through(linked)).isEqualTo("/?anmeldung=grund");
        assertThat(linked.get("/api/v1/auth/external").body().get("error").asText()).contains("schon mit einem Spielkonto");
        // Mit demselben Discord noch einmal von vorn: keine zweite Belohnung für die Adresse.
        db.sql("DELETE FROM discord_links").update();
        Client twice = new Client();
        assertThat(through(twice)).isEqualTo("/?anmeldung=neu");
        ok(twice.post("/api/v1/auth/register/external", Map.of("name", twice.name)));
        assertThat(twice.get("/api/v1/me/account").body().get("reward").asLong()).isZero();
        // Nicht auf dem Server: Das Konto entsteht, verknüpft wird später.
        discord.account = FakeDiscord.ABSENT;
        Client absent = new Client();
        assertThat(through(absent)).isEqualTo("/?anmeldung=neu");
        ok(absent.post("/api/v1/auth/register/external", Map.of("name", absent.name)));
        assertThat(absent.get("/api/v1/discord").body().path("name").isTextual()).isFalse();
    }

    @Test
    void theWikiAnswersAndSuggestsWhileTyping() throws Exception {
        connect();
        setup();
        discord.calls.clear();
        String channel = discord.channel("allgemein").get("id").asText();
        discord.interact(4, LENA, List.of(), channel, "{\"id\": \"1\", \"name\": \"wiki\", \"type\": 1, \"options\": [{\"name\": \"suche\", \"type\": 3, \"value\": \"lf20\", \"focused\": true}]}");
        expectReply("/fahrzeuge/lf-20");
        command(LENA, List.of(), "wiki", "{\"name\": \"suche\", \"type\": 3, \"value\": \"/fahrzeuge/lf-20\"}");
        expectReply("Zählt am Einsatzort als");
        command(LENA, List.of(), "wiki", "{\"name\": \"suche\", \"type\": 3, \"value\": \"drehleiter\"}");
        expectReply("Besatzung");
        command(LENA, List.of(), "wiki", "{\"name\": \"suche\", \"type\": 3, \"value\": \"qqqxxx\"}");
        expectReply("Dazu steht nichts im Wiki");
        settings.set("wiki.open", false);
        try {
            command(LENA, List.of(), "wiki", "{\"name\": \"suche\", \"type\": 3, \"value\": \"lf20\"}");
            expectReply("zurzeit geschlossen");
        } finally {
            settings.set("wiki.open", true);
        }
    }

    private void command(String user, List<String> roles, String name, String... options) throws Exception {
        run(user, roles, name, "", options);
    }

    private void run(String user, List<String> roles, String name, String resolved, String... options) throws Exception {
        discord.interact(2, user, roles, discord.channel("allgemein").get("id").asText(), "{\"id\": \"1\", \"name\": \"" + name + "\", \"type\": 1, "
                + resolved + "\"options\": [" + String.join(", ", options) + "]}");
    }

    private String roleId(String name) {
        return discord.role(name).get("id").asText();
    }

    private String id(String channel) {
        return discord.channel(channel).get("id").asText();
    }

    private ObjectNode gameChannel() {
        return discord.channels.values().stream().filter(c -> c.get("name").asText().contains("spiel-")).findFirst().orElse(null);
    }

    private long gameTicket(Client client, String text) {
        Response created = client.post("/api/v1/tickets", Map.of("category", "BUG", "subject", "Karte bleibt leer", "text", text));
        ok(created);
        return db.sql("SELECT max(id) FROM tickets").query(Long.class).single();
    }

    private void require(boolean required) {
        ObjectNode options = (ObjectNode) state().get("options");
        ((ObjectNode) options.get("link")).put("required", required);
        ok(owner.send("PUT", PATH + "/options", options, true));
    }

    @Test
    void withoutALinkedAccountTheGameStaysClosed() throws Exception {
        Client client = player();
        connect();
        require(true);
        // Ohne Einladung käme niemand auf den Server.
        ok(client.get("/api/v1/state"));
        setup();

        eventually().untilAsserted(() -> assertThat(client.get("/api/v1/state").status()).isEqualTo(403));
        Response refused = client.post("/api/v1/buildings", Map.of());
        assertThat(refused.status()).isEqualTo(403);
        assertThat(refused.body().get("discordRequired").asBoolean()).isTrue();
        assertThat(client.get("/ws").body().get("discordRequired").asBoolean()).isTrue();
        ok(client.get("/api/v1/me"));
        assertThat(client.get("/api/v1/discord").body().get("required").asBoolean()).isTrue();
        // Ein umgeschriebener Pfad führt nicht vorbei.
        assertThat(client.get("/%61pi/v1/state").status()).isGreaterThanOrEqualTo(400);
        // Auch das Team spielt nur verknüpft, verwaltet aber weiter.
        assertThat(owner.get("/api/v1/state").status()).isEqualTo(403);
        ok(owner.get("/api/v1/places?q=Berlin"));
        assertThat(client.get("/api/v1/places?q=Berlin").status()).isEqualTo(403);
        // Die Absage kommt hier erst vom WebSocket, weil es keine echte Verbindung ist.
        assertThatThrownBy(() -> owner.get("/ws")).hasStackTraceContaining("'Can'");

        Client linked = linked(LENA);
        ok(linked.get("/api/v1/state"));
        ok(linked.send("DELETE", "/api/v1/discord", null, true));
        assertThat(linked.get("/api/v1/state").status()).isEqualTo(403);

        require(false);
        ok(client.get("/api/v1/state"));
        require(true);
        assertThat(client.get("/api/v1/state").status()).isEqualTo(403);

        // Ist der Bot weg, könnte sich niemand mehr verknüpfen.
        ok(owner.send("DELETE", PATH, null, true));
        eventually().until(() -> client.get("/api/v1/state").status() == 200);
    }

    @Test
    void aLinkedAccountGetsItsRolesAndLosesThemAgain() throws Exception {
        connect();
        setup();
        assertThat(player().get("/api/v1/discord").body().get("invite").asText()).isEqualTo("https://discord.gg/funk");
        command(LENA, List.of(), "verknuepfen", "{\"name\": \"code\", \"type\": 3, \"value\": \"FALSCH22\"}");
        expectReply("Diesen Code gibt es nicht");

        Client client = linked(LENA);

        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).contains(roleId("Neuling"), roleId("Verknüpft"))
                .doesNotContain(roleId("Nicht verknüpft"), roleId("TEAM")));
        assertThat(client.get("/api/v1/discord").body().get("name").asText()).isEqualTo("Lena");
        command(LENA, List.of(), "profil");
        expectReply("Nächster Rang");
        command(LENA, List.of(), "auszeichnungen");
        expectReply("Auszeichnungen von " + client.name);
        JsonNode portal = owner.get(PATH + "/portal").body();
        assertThat(portal.get("links").get(0).get("player").asText()).isEqualTo(client.name);

        // Aufstieg und Teamrang tauschen die Rollen aus.
        db.sql("UPDATE users SET rank_points = 65000, role = 'TRIAL_MODERATOR' WHERE id = :id").param("id", client.id).update();
        reconnect();
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA))
                .contains(roleId("Disponent"), roleId("Test-Moderator"), roleId("Verknüpft"), roleId("TEAM")).doesNotContain(roleId("Neuling")));

        // Dasselbe Discord-Konto gehört danach nur noch zum zweiten Spielkonto.
        Client second = linked(LENA);
        assertThat(client.get("/api/v1/discord").body().has("name")).isFalse();

        ok(second.send("DELETE", "/api/v1/discord", null, true));
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).containsExactlyInAnyOrderElementsOf(everyone()));
    }

    /** Das hat auch, wer nicht verknüpft ist. */
    private List<String> everyone() {
        return List.of(roleId("Nicht verknüpft"), roleId("LEITSTELLE"), roleId("AKTIVITÄT"), roleId("INTERESSEN"), roleId("BENACHRICHTIGUNGEN"));
    }

    @Test
    void rankRolesFollowTheGameAndPlayersNeverGetRights() {
        ObjectNode old = foreignRole("260000000000000009", "🌱 Einsteiger");
        discord.roles.put("260000000000000009", old);
        db.sql("INSERT INTO discord_objects (guild_id, key, discord_id) VALUES (:guild, 'level:BEGINNER', 260000000000000009)")
                .param("guild", Long.parseLong(FakeDiscord.GUILD)).update();
        connect();
        setup();
        assertThat(discord.role("Oberdisponent").get("permissions").asLong()).isZero();
        // Nur der Teil des Teams mit Tickets hat Rechte, die Leitung mehr als der Support.
        assertThat(discord.role("Admin-Leitung").get("permissions").asLong() & 4).isNotZero();
        assertThat(discord.role("Supporter").get("permissions").asLong() & 4).isZero();
        assertThat(discord.role("Supporter").get("permissions").asLong()).isNotZero();
        assertThat(discord.role("Grafikteam").get("permissions").asLong()).isZero();
        String known = roleId("Neuling");
        eventually().until(() -> !discord.roles.containsKey("260000000000000009"));

        // Änderungen im Admin-Bereich kommen ohne neue Verbindung an.
        com.fasterxml.jackson.databind.node.ArrayNode ranks = (com.fasterxml.jackson.databind.node.ArrayNode)
                owner.get(ADMIN + "/ranks").body().get("ranks");
        ((ObjectNode) ranks.get(0)).put("name", "Azubi").put("color", "#000000");
        ranks.remove(2);
        ok(owner.send("PUT", ADMIN + "/ranks", Map.of("ranks", ranks), true));
        ok(owner.send("PUT", ADMIN + "/team/roles/ADMIN/look", Map.of("name", "Chef vom Dienst", "color", "#123456"), true));

        eventually().untilAsserted(() -> {
            assertThat(discord.role("Azubi")).isNotNull();
            assertThat(roleId("Azubi")).isEqualTo(known);
            assertThat(discord.role("Chef vom Dienst")).isNotNull();
            assertThat(discord.role("Praktikant")).isNull();
        });

        // Vergisst das Spiel seine Rollen, übernimmt der Bot die vorhandenen, auch in Schwarz.
        int count = discord.roles.size();
        db.sql("DELETE FROM discord_objects WHERE key LIKE 'rank:%'").update();
        discord.calls.clear();
        reconnect();
        eventually().until(() -> db.sql("SELECT count(*) FROM discord_objects WHERE key LIKE 'rank:%'").query(Integer.class).single() == 19);
        assertThat(discord.roles).hasSize(count);
        assertThat(discord.calls).noneMatch(c -> c.method().equals("PATCH") && c.path().contains("/roles/"));
    }

    @Test
    void ticketsFromTheGameRunOnDiscordInBothDirections() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        long ticket = gameTicket(client, "Die Karte ist weiß");
        eventually().until(() -> gameChannel() != null && discord.messages.getOrDefault(gameChannel().get("id").asText(), List.of()).size() == 3);
        String channel = gameChannel().get("id").asText();
        assertThat(hidden(gameChannel())).isTrue();
        assertThat(gameChannel().get("permission_overwrites").toString()).contains(LENA, roleId("Supporter"));
        assertThat(discord.messages.get(channel).toString()).contains("Karte bleibt leer", "Die Karte ist weiß");

        // Vom Spieler auf Discord, vom Team mit Knopf, vom Team im Admin-Bereich.
        discord.write(channel, LENA, "Jetzt geht es wieder");
        eventually().until(() -> client.get("/api/v1/tickets/" + ticket).body().get("messages").size() == 2);
        discord.interact(5, MOD, List.of(roleId("Moderator")), channel, "{\"custom_id\": \"game:replying\", \"components\": [{\"type\": 18, "
                + "\"id\": 1, \"component\": {\"type\": 4, \"id\": 2, \"custom_id\": \"text\", \"value\": \"Danke, wir schauen\"}}]}");
        expectReply("Gesendet");
        ok(owner.post(ADMIN + "/tickets/" + ticket + "/messages", Map.of("text", "Interne Notiz", "note", true)));
        ok(owner.post(ADMIN + "/tickets/" + ticket + "/messages", Map.of("text", "Behoben in der Nacht", "note", false)));
        eventually().until(() -> discord.messages.get(channel).toString().contains("Behoben in der Nacht"));
        assertThat(discord.messages.get(channel).toString()).contains("Danke, wir schauen").doesNotContain("Interne Notiz");
        // Was auf Discord geschrieben wurde, wiederholt der Bot dort nicht.
        assertThat(discord.messages.get(channel)).filteredOn(m -> m.toString().contains("Jetzt geht es wieder")).hasSize(1);
        JsonNode seen = client.get("/api/v1/tickets/" + ticket).body().get("messages");
        assertThat(seen).hasSize(4);
        assertThat(seen.get(1).get("kind").asText()).isEqualTo("PLAYER");
        assertThat(seen.get(2).get("author").asText()).isEqualTo("Team");

        // Auf Discord steht dabei, wer aus dem Team geschrieben hat, im Spiel bleibt es bei „Team“.
        assertThat(discord.messages.get(channel).toString()).contains("🎧 " + owner.name + " · Team");
        assertThat(audits(ticket)).contains("Ticket beantwortet");

        // Fremde schreiben nichts ins Ticket und schließen es nicht.
        discord.write(channel, "330000000000000001", "Ich bin fremd");
        click("330000000000000001", List.of(), channel, "game:done");
        expectReply("nur das Team");
        click(MOD, List.of(roleId("Moderator")), channel, "game:claim");
        expectReply("übernommen");
        eventually().until(() -> discord.channels.get(channel).get("name").asText().matches("🎮┃.+-spiel-\\d{4}"));
        click(MOD, List.of(roleId("Moderator")), channel, "game:done");
        eventually().until(() -> !discord.channels.containsKey(channel));
        assertThat(client.get("/api/v1/tickets/" + ticket).body().toString()).contains("\"DONE\"").doesNotContain("Ich bin fremd");

        assertThat(audits(ticket)).containsSubsequence("Ticket beantwortet", "Ticket geändert", "Ticket geändert");

        // Eine neue Antwort im Spiel öffnet Ticket und Kanal wieder.
        ok(client.post("/api/v1/tickets/" + ticket + "/messages", Map.of("text", "Doch nicht", "tech", Map.of("Messung: Aussetzer", "201 in 20 s", "Browser", "Chrome"))));
        eventually().until(() -> gameChannel() != null
                && discord.messages.getOrDefault(gameChannel().get("id").asText(), List.of()).toString().contains("Doch nicht"));
        assertThat(discord.messages.get(gameChannel().get("id").asText()).toString()).contains("Gerät und Messung", "**Messung: Aussetzer:** 201 in 20 s");

        // Liest ein anderer Spieler mit, verschwinden die Angaben zum Gerät aus dem Kanal.
        Client friend = linked(LENA);
        db.sql("INSERT INTO ticket_players (ticket_id, user_id) VALUES (:ticket, :user)").param("ticket", ticket).param("user", friend.id).update();
        ok(client.post("/api/v1/tickets/" + ticket + "/messages", Map.of("text", "Noch einmal", "tech", Map.of("Browser", "Firefox"))));
        eventually().untilAsserted(() -> assertThat(discord.messages.get(gameChannel().get("id").asText()).toString())
                .contains("Noch einmal", "Doch nicht").doesNotContain("Gerät und Messung", "Firefox"));
    }

    @Test
    void whoReadsTicketsInTheGameSeesThemOnDiscordToo() throws Exception {
        connect();
        setup();
        Client member = linked(LENA);
        role(member, "TRIAL_SUPPORT");
        reconnect();
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).contains(roleId("Test-Supporter"), roleId("TEAM")));

        // Mit dem Teamrang geht auch der Zugang.
        role(member, "PLAYER");
        reconnect();
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).doesNotContain(roleId("Test-Supporter")));

        role(member, "TRIAL_SUPPORT");
        reconnect();
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).contains(roleId("Test-Supporter")));
        ok(member.send("DELETE", "/api/v1/discord", null, true));
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).containsExactlyInAnyOrderElementsOf(everyone()));
    }

    /** Bis 0.144 hingen die Rechte an eigenen Rollen neben den Teamrängen. */
    @Test
    void oldTeamRolesHandTheirRightsToTheRanksAndDisappear() {
        connect();
        setup();
        teamReady();
        long guild = Long.parseLong(FakeDiscord.GUILD);
        db.sql("DELETE FROM discord_objects WHERE starts_with(key, 'crew:')").update();
        String n = "26000000000000001";
        int i = 0;
        for (String old : List.of("lead", "mod", "support")) {
            String id = n + i++;
            discord.roles.put(id, foreignRole(id, "Alt " + old).put("permissions", old.equals("mod") ? "8192" : "0"));
            db.sql("INSERT INTO discord_objects (guild_id, key, discord_id) VALUES (:guild, :key, :id)").param("guild", guild).param("key", "staff:" + old)
                    .param("id", Long.parseLong(id)).update();
        }
        // Ein selbst angelegter Kanal, den nur die Moderation sieht, und der Team-Chat, in dem bisher nur die alten Rollen stehen.
        ObjectNode secret = foreignChannel("270000000000000009", "nur-moderation");
        secret.withArray("permission_overwrites").addObject().put("id", n + 1).put("type", 0).put("allow", "1024").put("deny", "0");
        discord.channel("team-chat").set("permission_overwrites", mapper.createArrayNode()
                .add(mapper.createObjectNode().put("id", FakeDiscord.GUILD).put("type", 0).put("allow", "0").put("deny", "1049600"))
                .add(mapper.createObjectNode().put("id", FakeDiscord.BOT).put("type", 1).put("allow", "1166336").put("deny", "0"))
                .add(mapper.createObjectNode().put("id", n + 2).put("type", 0).put("allow", "1024").put("deny", "0")));
        // In einen Kanal der Moderation kommt der Bot nicht hinein. Bis dahin bleiben die alten Rollen, alles andere geht trotzdem weiter.
        ObjectNode locked = foreignChannel("270000000000000010", "ohne-bot");
        locked.withArray("permission_overwrites").addObject().put("id", FakeDiscord.GUILD).put("type", 0).put("allow", "0").put("deny", "1024");
        locked.withArray("permission_overwrites").addObject().put("id", n + 1).put("type", 0).put("allow", "1024").put("deny", "0");
        reconnect();
        eventually().untilAsserted(() -> assertThat(discord.channel("team-chat").get("permission_overwrites").toString()).contains(roleId("Grafikteam")));
        assertThat(discord.roles).containsKeys(n + 0, n + 1, n + 2);

        locked.withArray("permission_overwrites").addObject().put("id", FakeDiscord.BOT).put("type", 1).put("allow", String.valueOf(1024 | 16 | 1 << 28)).put("deny", "0");
        reconnect();
        eventually().untilAsserted(() -> assertThat(discord.roles).doesNotContainKeys(n + 0, n + 1, n + 2));
        assertThat(discord.channel("ohne-bot").get("permission_overwrites").toString()).contains(roleId("Moderator"));
        assertThat(discord.role("Moderator").get("permissions").asLong()).as("wie die alte Rolle").isEqualTo(8192);
        assertThat(discord.channel("nur-moderation").get("permission_overwrites").toString()).contains(roleId("Moderator"), roleId("Senior-Moderator"))
                .doesNotContain(roleId("Owner"), roleId("Supporter"));
        // Alle im Team kommen in den Team-Chat, Tickets sieht weiter nur, wer sie bearbeitet.
        eventually().untilAsserted(() -> assertThat(discord.channel("team-chat").get("permission_overwrites").toString())
                .contains(roleId("Owner"), roleId("Moderator"), roleId("Supporter"), roleId("Grafikteam"), roleId("Test-Moderator"), FakeDiscord.BOT));
        assertThat(discord.channel("ticket-protokoll").get("permission_overwrites").toString()).contains(roleId("Supporter")).doesNotContain(roleId("Grafikteam"));
        assertThat(db.sql("SELECT count(*) FROM discord_objects WHERE starts_with(key, 'staff:')").query(Integer.class).single()).isZero();
    }

    /** Der Bot hat alle Rechte und Räume des Teams verteilt und fasst sie im Hintergrund nicht mehr an. */
    private void teamReady() {
        eventually().untilAsserted(() -> {
            assertThat(db.sql("SELECT count(*) FROM discord_objects WHERE key = 'crew:support:SUPPORT'").query(Integer.class).single()).isOne();
            assertThat(discord.channel("team-chat").get("permission_overwrites").toString()).contains(roleId("Test-Moderator"));
        });
        reconnect();
    }

    @Test
    void allModeratorsSeeEveryLogChannel() {
        connect();
        setup();
        teamReady();
        String trial = roleId("Test-Moderator");
        List<String> logs = List.of("ticket-übersicht", "ticket-protokoll", "moderation");
        for (String name : logs) {
            assertThat(discord.channel(name).get("permission_overwrites").toString()).as(name).contains(trial, roleId("Moderator"));
        }
        // Auf bestehenden Servern kommt der Zugang nach, auch in selbst angelegten Kanälen. Was von Hand gesperrt ist, bleibt zu.
        String area = discord.channel("moderation").get("parent_id").asText();
        ObjectNode own = foreignChannel("270000000000000011", "eigenes-protokoll");
        own.put("parent_id", area);
        own.withArray("permission_overwrites").addObject().put("id", FakeDiscord.GUILD).put("type", 0).put("allow", "0").put("deny", "1024");
        own.withArray("permission_overwrites").addObject().put("id", FakeDiscord.BOT).put("type", 1).put("allow", "1166336").put("deny", "0");
        drop(discord.channel("moderation"), trial);
        for (JsonNode o : discord.channel("ticket-protokoll").get("permission_overwrites")) {
            if (o.get("id").asText().equals(trial)) {
                ((ObjectNode) o).put("allow", "0").put("deny", "1024");
            }
        }
        reconnect();
        eventually().untilAsserted(() -> {
            assertThat(discord.channel("moderation").get("permission_overwrites").toString()).contains(trial);
            assertThat(discord.channel("eigenes-protokoll").get("permission_overwrites").toString()).contains(trial, roleId("Moderator"));
        });
        assertThat(discord.channel("ticket-protokoll").get("permission_overwrites")).as("von Hand gesperrt").anySatisfy(o -> {
            assertThat(o.get("id").asText()).isEqualTo(trial);
            assertThat(o.get("deny").asText()).isEqualTo("1024");
        });
        assertThat(discord.channel("ticket-protokoll").get("permission_overwrites").toString()).as("Content sieht keine Protokolle")
                .doesNotContain(roleId("Content-Team"));
    }

    /** Verliert ein Test-Moderator die Tickets, bleibt in den Protokollen auch stehen, was jemand von Hand eingestellt hat. */
    @Test
    void aTrialModeratorWithoutTicketsKeepsTheLogs() {
        db.sql("INSERT INTO role_permissions (role, permission) VALUES ('TRIAL_MODERATOR', 'TICKETS') ON CONFLICT DO NOTHING").update();
        try {
            connect();
            setup();
            teamReady();
            String trial = roleId("Test-Moderator");
            String tickets = discord.channels.values().stream().filter(c -> c.get("name").asText().contains("Tickets") && c.get("type").asInt() == 4)
                    .findFirst().orElseThrow().get("id").asText();
            eventually().untilAsserted(() -> assertThat(discord.channels.get(tickets).get("permission_overwrites").toString()).contains(trial));
            for (JsonNode o : discord.channel("moderation").get("permission_overwrites")) {
                if (o.get("id").asText().equals(trial)) {
                    ((ObjectNode) o).put("allow", "1024").put("deny", "2048");
                }
            }
            db.sql("DELETE FROM role_permissions WHERE role = 'TRIAL_MODERATOR' AND permission = 'TICKETS'").update();
            reconnect();
            eventually().untilAsserted(() -> assertThat(discord.channels.get(tickets).get("permission_overwrites").toString()).doesNotContain(trial));
            assertThat(discord.channel("moderation").get("permission_overwrites")).anySatisfy(o -> {
                assertThat(o.get("id").asText()).isEqualTo(trial);
                assertThat(o.get("deny").asText()).isEqualTo("2048");
            });
            assertThat(discord.channel("ticket-protokoll").get("permission_overwrites").toString()).contains(trial);
        } finally {
            db.sql("DELETE FROM role_permissions WHERE role = 'TRIAL_MODERATOR' AND permission = 'TICKETS'").update();
        }
    }

    private void drop(JsonNode channel, String role) {
        ArrayNode rights = (ArrayNode) channel.get("permission_overwrites");
        for (int i = rights.size() - 1; i >= 0; i--) {
            if (rights.get(i).get("id").asText().equals(role)) {
                rights.remove(i);
            }
        }
    }

    @Test
    void aRankWithoutTicketsLosesThemButKeepsItsBans() {
        connect();
        setup();
        teamReady();
        String supporter = roleId("Supporter");
        assertThat(discord.channel("ticket-protokoll").get("permission_overwrites").toString()).contains(supporter);
        for (JsonNode o : discord.channel("team-chat").get("permission_overwrites")) {
            if (o.get("id").asText().equals(supporter)) {
                ((ObjectNode) o).put("allow", "0").put("deny", "1024");
            }
        }
        db.sql("DELETE FROM role_permissions WHERE role = 'SUPPORT' AND permission = 'TICKETS'").update();
        try {
            reconnect();
            eventually().untilAsserted(() -> assertThat(discord.channel("ticket-protokoll").get("permission_overwrites").toString()).doesNotContain(supporter));
            assertThat(discord.role("Supporter").get("permissions").asLong()).isZero();
            assertThat(discord.channel("team-chat").get("permission_overwrites")).as("von Hand gesperrt").anySatisfy(o -> {
                assertThat(o.get("id").asText()).isEqualTo(supporter);
                assertThat(o.get("deny").asText()).isEqualTo("1024");
            });
        } finally {
            db.sql("INSERT INTO role_permissions (role, permission) VALUES ('SUPPORT', 'TICKETS') ON CONFLICT DO NOTHING").update();
        }
    }

    private void role(Client client, String role) {
        db.sql("UPDATE users SET role = :role WHERE id = :id").param("role", role).param("id", client.id).update();
    }

    @Test
    void theTeamAsksBackSetsPrioritiesAndSeesAllTicketsOnTheBoard() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        long ticket = gameTicket(client, "Die Karte ist weiß");
        eventually().until(() -> gameChannel() != null && discord.messages.getOrDefault(gameChannel().get("id").asText(), List.of()).size() == 3);
        String channel = gameChannel().get("id").asText();
        List<String> team = List.of(roleId("Moderator"));
        assertThat(hidden(discord.channel("ticket-übersicht"))).isTrue();

        // Dringlichkeit im Menü, nur für das Team.
        String urgent = "{\"custom_id\": \"game:priority\", \"component_type\": 3, \"id\": 1, \"values\": [\"URGENT\"]}";
        discord.interact(3, LENA, List.of(), channel, urgent);
        expectReply("nur das Team");
        discord.interact(3, MOD, team, channel, urgent);
        eventually().until(() -> owner.get(ADMIN + "/tickets/" + ticket).body().at("/ticket/priority").asText().equals("URGENT"));

        // Rückfrage: Antwort und Stand in einem Schritt.
        click(LENA, List.of(), channel, "game:wait");
        expectReply("nur das Team");
        click(MOD, team, channel, "game:wait");
        expectReply("game:then:WAITING");
        discord.interact(5, MOD, team, channel, "{\"custom_id\": \"game:then:WAITING\", \"components\": [{\"type\": 18, "
                + "\"id\": 1, \"component\": {\"type\": 4, \"id\": 2, \"custom_id\": \"text\", \"value\": \"Welcher Browser?\"}}]}");
        eventually().until(() -> client.get("/api/v1/tickets/" + ticket).body().at("/ticket/state").asText().equals("WAITING"));
        assertThat(client.get("/api/v1/tickets/" + ticket).body().toString()).contains("Welcher Browser?");

        // Bilder gehen in beide Richtungen, auch ohne Text.
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(60, 40, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", png);
        discord.write(channel, LENA, "", png.toByteArray());
        eventually().until(() -> client.get("/api/v1/tickets/" + ticket).body().at("/messages/2/images/0/width").asInt() == 60);
        assertThat(client.get("/api/v1/tickets/" + ticket).body().at("/ticket/state").asText()).as("die Antwort beendet das Warten").isNotEqualTo("WAITING");
        discord.calls.clear();
        java.util.UUID image = db.sql("INSERT INTO ticket_images (uploader_id, media_type, data, width, height) VALUES (:user, 'image/png', :data, 60, 40) RETURNING id")
                .param("user", client.id).param("data", png.toByteArray()).query(java.util.UUID.class).single();
        ok(client.post("/api/v1/tickets/" + ticket + "/messages", Map.of("text", "Aus dem Spiel", "images", List.of(image))));
        eventually().untilAsserted(() -> assertThat(discord.calls).extracting(Call::body).anyMatch(b -> b.contains("Aus dem Spiel") && b.contains("bild-1.png")));

        // Die Übersicht nennt alle offenen Tickets, und das Team wird an wartende Spieler einmal erinnert.
        db.sql("UPDATE ticket_messages SET created_at = now() - interval '30 hours' WHERE ticket_id = :id").param("id", ticket).update();
        minute();
        String board = id("ticket-übersicht");
        assertThat(discord.messages.get(board)).hasSize(1);
        assertThat(discord.messages.get(board).toString()).contains("🔴", "<#" + channel + ">", client.name);
        minute();
        assertThat(discord.messages.get(id("ticket-protokoll")).toString().split("wartet auf Antwort", -1)).as("eine Erinnerung").hasSize(2);

        discord.interact(5, MOD, team, channel, "{\"custom_id\": \"game:then:DONE\", \"components\": [{\"type\": 18, "
                + "\"id\": 1, \"component\": {\"type\": 4, \"id\": 2, \"custom_id\": \"text\", \"value\": \"Ist behoben\"}}]}");
        eventually().until(() -> !discord.channels.containsKey(channel));
        assertThat(client.get("/api/v1/tickets/" + ticket).body().toString()).contains("Ist behoben", "\"DONE\"");
        minute();
        assertThat(discord.messages.get(board)).hasSize(1);
        assertThat(discord.messages.get(board).toString()).contains("kein Ticket offen");
    }

    @Test
    void ticketsOpenedOnDiscordAppearInTheGame() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        openTicket("Knopf klemmt");
        expectReply("auch im Spiel");
        JsonNode ticket = client.get("/api/v1/tickets").body().get(0);
        assertThat(ticket.get("subject").asText()).isEqualTo("Knopf klemmt");
        assertThat(ticket.get("category").asText()).isEqualTo("BUG");
        String path = "/api/v1/tickets/" + ticket.get("id").asLong();
        assertThat(client.get(path).body().get("messages").toString()).contains("Es geht nicht @everyone");
        assertThat(db.sql("SELECT count(*) FROM discord_tickets").query(Long.class).single()).isZero();
        String channel = gameChannel().get("id").asText();
        assertThat(hidden(gameChannel())).isTrue();
        assertThat(allowed(channel, LENA)).isTrue();

        ok(client.post(path + "/messages", Map.of("text", "Noch etwas aus dem Spiel")));
        eventually().until(() -> discord.messages.get(channel).toString().contains("Noch etwas aus dem Spiel"));
        discord.write(channel, LENA, "Und von Discord");
        eventually().until(() -> client.get(path).body().get("messages").toString().contains("Und von Discord"));

        // Übernehmen kann nur das Team, abschließen auch, wer es eröffnet hat.
        click(LENA, List.of(), channel, "game:claim");
        expectReply("nur das Team");
        click(LENA, List.of(), channel, "game:done");
        eventually().until(() -> !discord.channels.containsKey(channel));
        assertThat(client.get(path).body().toString()).contains("\"DONE\"");

        // Tickets aus dem Spiel zählen mit. Vorgabe im Test sind zwei offene.
        openTicket("Zweites");
        expectReply("auch im Spiel");
        eventually().until(() -> gameChannel() != null);
        String second = gameChannel().get("id").asText();
        gameTicket(client, "Im Spiel geöffnet");
        openTicket("Zu viel");
        expectReply("Du hast schon 2 offene Tickets");
        assertThat(client.get("/api/v1/tickets").body()).hasSize(3);

        // Gesperrte Konten schreiben dem Team weiter, aber nur auf Discord.
        db.sql("UPDATE tickets SET state = 'DONE'").update();
        db.sql("UPDATE users SET banned_until = now() + interval '1 day' WHERE id = :id").param("id", client.id).update();
        openTicket("Warum gesperrt");
        expectReply("Dein Ticket ist offen");
        assertThat(db.sql("SELECT count(*) FROM discord_tickets").query(Long.class).single()).isEqualTo(1);
        assertThat(second).isNotEqualTo(channel);
    }

    private List<String> audits(long ticket) {
        return db.sql("SELECT action FROM admin_audit_log WHERE target_type = 'ticket' AND target_id = :id AND reason = 'Über Discord' ORDER BY id")
                .param("id", String.valueOf(ticket)).query(String.class).list();
    }

    private boolean allowed(String channel, String user) {
        return discord.channels.get(channel).get("permission_overwrites").toString().contains(user);
    }

    private String openGameChannel(Client client, String subject) {
        gameTicket(client, subject);
        eventually().until(() -> gameChannel() != null
                && discord.messages.getOrDefault(gameChannel().get("id").asText(), List.of()).toString().contains(subject));
        return gameChannel().get("id").asText();
    }

    @Test
    void anotherGameAccountEndsTheAccessToOldTickets() throws Exception {
        connect();
        setup();
        String channel = openGameChannel(linked(LENA), "Nur für mich");
        eventually().until(() -> allowed(channel, LENA));

        linked(LENA);

        eventually().until(() -> !allowed(channel, LENA));
    }

    @Test
    void addedPlayersGetIntoTheChannelAndOutAgain() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        Client friend = linked(MOD);
        String channel = openGameChannel(client, "Zu zweit");
        long ticket = client.get("/api/v1/tickets").body().get(0).get("id").asLong();
        assertThat(allowed(channel, MOD)).isFalse();
        ok(client.post("/api/v1/tickets/" + ticket + "/players", Map.of("name", friend.name)));
        eventually().until(() -> allowed(channel, MOD) && discord.messages.get(channel).toString().contains("hinzugefügt"));

        discord.write(channel, MOD, "Bei mir ist es auch so");
        eventually().until(() -> client.get("/api/v1/tickets/" + ticket).body().get("messages").size() == 2);
        JsonNode message = client.get("/api/v1/tickets/" + ticket).body().at("/messages/1");
        assertThat(message.get("kind").asText()).isEqualTo("PLAYER");
        assertThat(message.get("author").asText()).isEqualTo(friend.name);

        ok(client.send("DELETE", "/api/v1/tickets/" + ticket + "/players/" + friend.id, null, true));
        eventually().until(() -> !allowed(channel, MOD));
        assertThat(allowed(channel, LENA)).isTrue();
    }

    @Test
    void messagesWrittenDuringARestartArriveLater() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        String channel = openGameChannel(client, "Neustart");
        discord.offline = true;
        discord.write(channel, LENA, "Hört mich jemand?");
        discord.offline = false;

        reconnect();

        eventually().until(() -> db.sql("SELECT count(*) FROM ticket_messages WHERE text = 'Hört mich jemand?' AND kind = 'PLAYER'")
                .query(Long.class).single() == 1);
        ReflectionTestUtils.invokeMethod(bot, "reconcile");
        Thread.sleep(500);
        assertThat(db.sql("SELECT count(*) FROM ticket_messages").query(Long.class).single()).isEqualTo(2);
    }

    @Test
    void nothingStaysBehindWhenAnAccountOrTheMirrorGoes() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        eventually().until(() -> !discord.memberRoles.getOrDefault(LENA, List.of()).isEmpty());
        String channel = openGameChannel(client, "Lösch mich");
        db.sql("DELETE FROM users WHERE id = :id").param("id", client.id).update();
        ReflectionTestUtils.invokeMethod(bot, "unlinked");
        eventually().until(() -> !discord.channels.containsKey(channel) && !discord.memberRoles.get(LENA).contains(roleId("Verknüpft")));

        // Ohne den Abgleich verschwinden die Kanäle, mit ihm kommen sie samt Verlauf zurück.
        String second = openGameChannel(player(), "Bleibt im Spiel");
        ObjectNode options = (ObjectNode) state().get("options");
        ((ObjectNode) options.get("link")).put("mirror", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        eventually().until(() -> !discord.channels.containsKey(second));
        assertThat(gameChannel()).isNull();
        ((ObjectNode) options.get("link")).put("mirror", true);
        ok(owner.send("PUT", PATH + "/options", options, true));
        eventually().until(() -> gameChannel() != null
                && discord.messages.getOrDefault(gameChannel().get("id").asText(), List.of()).toString().contains("Bleibt im Spiel"));
    }

    @Test
    void aTicketClosesEvenWithoutTheLogAndADeadInviteIsReplaced() throws Exception {
        connect();
        setup();
        String channel = openGameChannel(player(), "Ohne Protokoll");
        discord.mute = id("ticket-protokoll");
        db.sql("UPDATE tickets SET state = 'DONE'").update();
        ReflectionTestUtils.invokeMethod(bot, "unlinked");
        eventually().until(() -> !discord.channels.containsKey(channel));
        discord.mute = null;

        discord.calls.clear();
        setup();
        assertThat(discord.calls).noneMatch(c -> c.path().endsWith("/invites"));
        discord.invitesGone = true;
        setup();
        assertThat(discord.calls).anyMatch(c -> c.method().equals("POST") && c.path().endsWith("/invites"));
    }

    @Test
    void aRemovedTicketChannelComesBackOnlyWithANewMessage() throws Exception {
        connect();
        setup();
        Client client = player();
        long ticket = gameTicket(client, "Ohne Discord");
        eventually().until(() -> gameChannel() != null
                && discord.messages.getOrDefault(gameChannel().get("id").asText(), List.of()).toString().contains("Ohne Discord"));
        discord.removeChannel(gameChannel().get("id").asText());
        eventually().until(() -> db.sql("SELECT hidden FROM discord_game_tickets").query(Boolean.class).single());
        ReflectionTestUtils.invokeMethod(bot, "mirror");
        assertThat(gameChannel()).isNull();

        ok(client.post("/api/v1/tickets/" + ticket + "/messages", Map.of("text", "Noch da?")));
        eventually().until(() -> gameChannel() != null);

        // Wer sich später verknüpft, bekommt Zugang.
        JsonNode code = client.post("/api/v1/discord/code", Map.of()).body();
        command(LENA, List.of(), "verknuepfen", "{\"name\": \"code\", \"type\": 3, \"value\": \"" + code.get("code").asText() + "\"}");
        eventually().until(() -> gameChannel().get("permission_overwrites").toString().contains(LENA));
        eventually().until(() -> db.sql("SELECT owner_id IS NOT NULL FROM discord_game_tickets").query(Boolean.class).single());
        ok(client.send("DELETE", "/api/v1/discord", null, true));
        eventually().until(() -> discord.calls.stream().anyMatch(c -> c.method().equals("DELETE") && c.path().endsWith("/permissions/" + LENA)));
    }

    @Test
    void violationsAreRemovedAndRepeatedOnesLeadToAPause() throws Exception {
        connect();
        setup();
        String channel = id("allgemein");
        discord.write(channel, LENA, "Hallo zusammen");
        String first = discord.messages.get(channel).get(discord.messages.get(channel).size() - 1).get("id").asText();
        discord.messages.get(channel).get(discord.messages.get(channel).size() - 1).put("content", "https://fremd.example");
        discord.preview(channel, first);
        discord.messages.get(channel).get(discord.messages.get(channel).size() - 1).put("content", "Hallo zusammen");
        discord.write(channel, LENA, "Kommt auf discord.gg/fremd");
        eventually().until(() -> discord.messages.get(channel).stream().noneMatch(m -> m.toString().contains("discord.gg/fremd")));
        assertThat(discord.messages.get(channel)).anyMatch(m -> m.get("content").asText().equals("Hallo zusammen"));
        eventually().until(() -> discord.messages.getOrDefault(id("moderation"), List.of()).size() == 1);
        assertThat(discord.memberChanges).isEmpty();
        discord.write(channel, LENA, "WARUM ANTWORTET MIR HIER KEINER");
        discord.write(channel, LENA, "https://discord.com/invite/abc");
        eventually().until(() -> discord.memberChanges.containsKey(LENA));
        eventually().until(() -> owner.get(PATH + "/portal").body().get("incidents").size() == 4);
        assertThat(discord.memberChanges.get(LENA).toString()).contains("communication_disabled_until");

        JsonNode incidents = owner.get(PATH + "/portal").body().get("incidents");
        assertThat(incidents).hasSize(4);
        assertThat(incidents.get(0).get("kind").asText()).isEqualTo("MUTE");
        ok(owner.send("DELETE", PATH + "/incidents/" + incidents.get(0).get("id").asLong(), null, true));
        assertThat(owner.get(PATH + "/portal").body().get("incidents")).hasSize(3);
    }

    @Test
    void theTeamWarnsAndCleansUpWithTheRightPermissions() throws Exception {
        connect();
        setup();
        String target = "\"resolved\": {\"users\": {\"" + LENA + "\": {\"id\": \"" + LENA + "\", \"username\": \"Lena\", \"discriminator\": \"0\"}}, "
                + "\"members\": {\"" + LENA + "\": {\"roles\": [], \"joined_at\": \"2026-12-01T12:00:00+00:00\", \"permissions\": \"0\", \"flags\": 0}}}, ";
        String who = "{\"name\": \"mitglied\", \"type\": 6, \"value\": \"" + LENA + "\"}";
        String why = "{\"name\": \"grund\", \"type\": 3, \"value\": \"Werbung per Direktnachricht\"}";
        run(MOD, List.of(roleId("Supporter")), "verwarnen", target, who, why);
        expectReply("fehlt dir das Recht");
        run(MOD, List.of(roleId("Moderator")), "verwarnen", target, who, why);
        expectReply("ist verwarnt");
        run(MOD, List.of(roleId("Moderator")), "verwarnungen", target, who);
        expectReply("Werbung per Direktnachricht");
        run(MOD, List.of(roleId("Moderator")), "stumm", target, who, why, "{\"name\": \"minuten\", \"type\": 4, \"value\": 15}");
        expectReply("15 Minuten Pause");
        String channel = id("allgemein");
        for (String text : List.of("eins", "zwei", "drei")) {
            discord.write(channel, MOD, text);
        }
        run(MOD, List.of(roleId("Moderator")), "aufraeumen", "", "{\"name\": \"anzahl\", \"type\": 4, \"value\": 2}");
        expectReply("2 Nachrichten gelöscht");
        assertThat(discord.messages.get(channel)).singleElement().satisfies(m -> assertThat(m.get("content").asText()).isEqualTo("eins"));
        run(LENA, List.of(), "aufraeumen", "", "{\"name\": \"anzahl\", \"type\": 4, \"value\": 2}");
        expectReply("fehlt dir das Recht");
        command(LENA, List.of(), "rangliste");
        expectReply("Rangliste");
    }

    @Test
    void newMembersAreWelcomed() throws Exception {
        connect();
        setup();
        discord.join(LENA);
        eventually().until(() -> !posts("neu-dabei").isEmpty());
        assertThat(posts("neu-dabei").get(0).toString()).contains("Willkommen, Lena!", "<@" + LENA + ">").doesNotContain("{name}", "{server}");
    }

    /** Namen aller Kanäle dieser Art, von oben nach unten. */
    private List<String> places(int type) {
        return discord.channels.values().stream().filter(c -> c.path("type").asInt() == type)
                .sorted(java.util.Comparator.comparingInt((ObjectNode c) -> c.get("position").asInt()).thenComparing(c -> c.get("id").asLong()))
                .map(FakeDiscord::plain).toList();
    }

    @Test
    void rightsAndLooksFollowTheSettings() throws Exception {
        // Der Minutentakt schreibt sonst mitten im Test die Zahl hinter „Mitglieder“.
        ReflectionTestUtils.setField(ReflectionTestUtils.getField(bot, "pulse"), "next", java.time.Instant.MAX);
        connect();
        setup();
        assertThat(discord.guildChanges.has("icon")).isFalse();
        ObjectNode options = (ObjectNode) state().get("options");
        ((ObjectNode) options.get("roleNames")).put("linked", "⭐ Angeschlossen #123456");
        ((ObjectNode) options.get("rights")).putArray("mod").add("MODERATE_MEMBERS");
        ((ObjectNode) options.get("look")).put("name", "Funkhaus");
        options.put("layout", options.get("layout").asText().replace("🎲┃off-topic: Alles andere", "🎲┃off-topic (lesen): Pause"));
        ok(owner.send("PUT", PATH + "/options", options, true));
        String old = roleId("Moderator");
        String linkedRole = roleId("Verknüpft");
        // So stand es vor 0.37.0: alles in einem Bereich, die Zahlen weiter unten und ohne Adresse.
        String news = id("ankündigungen");
        discord.channel("ankündigungen").set("parent_id", discord.channel("Leitstelle").get("id"));
        // Die Kanäle mit den Zahlen entstehen erst nach der Einrichtung.
        eventually().until(() -> discord.channel("Mitglieder") != null);
        discord.channel("Auf einen Blick").put("position", 700);
        discord.channel("Mitglieder").put("position", 800);
        discord.channel("willkommen").put("position", 900);
        options.put("gameUrl", "https://spiel.example.org");
        ((ObjectNode) options.get("roleNames")).put("ping:news", "N".repeat(95));
        ok(owner.send("PUT", PATH + "/options", options, true));
        // Erst jetzt, sonst sortiert der Bot im Hintergrund nach der Einrichtung noch darüber.
        discord.role("Verknüpft").put("position", 190);
        reconnect();

        build("STYLE");

        String progress = state().get("bot").get("progress").toString();
        assertThat(progress).endsWith("\"Fertig.\"]").contains("Banner fehlt noch", "Beschreibung des Servers gesetzt", "Rollen sortiert");
        assertThat(roleId("Moderator")).isEqualTo(old);
        assertThat(discord.role("Moderator").get("permissions").asLong()).isEqualTo(1L << 40);
        assertThat(roleId("Angeschlossen")).isEqualTo(linkedRole);
        assertThat(discord.guildChanges.get("name").asText()).isEqualTo("Funkhaus");
        assertThat(discord.guildChanges.get("icon").asText()).startsWith("data:image/png");
        assertThat(discord.guildChanges.get("verification_level").asInt()).isEqualTo(2);
        assertThat(discord.guildChanges.get("afk_channel_id").asText()).isEqualTo(id("Abwesend"));
        assertThat(discord.channel("off-topic").get("permission_overwrites")).hasSize(2 + db.sql("SELECT count(*) FROM discord_objects WHERE starts_with(key, 'crew:')").query(Integer.class).single());
        assertThat(discord.channel("off-topic").get("topic").asText()).isEqualTo("Pause");
        assertThat(progress).contains("Bereiche sortiert", "Kanäle sortiert", "Sprachkanäle sortiert");
        assertThat(places(4)).startsWith("Auf einen Blick", "Leitstelle", "Neuigkeiten", "Mitmachen", "Gemeinschaft")
                .endsWith("Funkkreise", "Eigene Funkkreise", "Team", "Teamzentrale", "Tickets", "Protokolle");
        assertThat(places(2)).startsWith("spiel.example.org", "Im Spiel", "Einsätze", "Mitglieder");
        assertThat(places(0)).startsWith("willkommen", "regeln", "alle-links", "rollen", "konto-verknüpfen", "ticket-eröffnen", "frag-die-ki", "ankündigungen", "updates");
        assertThat(discord.channel("ankündigungen").get("id").asText()).as("umgezogen, nicht neu").isEqualTo(news);
        assertThat(discord.channel("ankündigungen").get("parent_id").asText()).isEqualTo(id("Neuigkeiten"));
        assertThat(discord.channel("spiel.example.org").get("permission_overwrites")).anyMatch(o -> (o.get("deny").asLong() & 1L << 20) != 0);
        // Oben steht das Team, darunter alles andere.
        Call order = discord.calls.stream().filter(c -> c.method().equals("PATCH") && c.path().equals("/guilds/" + FakeDiscord.GUILD + "/roles"))
                .reduce((a, b) -> b).orElseThrow();
        Map<String, Integer> positions = new java.util.HashMap<>();
        mapper.readTree(order.body()).forEach(p -> positions.put(p.get("id").asText(), p.get("position").asInt()));
        assertThat(positions.get(roleId("Owner"))).isGreaterThan(positions.get(old));
        assertThat(positions.get(old)).isGreaterThan(positions.get(linkedRole));
        assertThat(positions.get("250000000000000001")).isGreaterThan(positions.get(roleId("Owner")));

        ((ObjectNode) options.get("rights")).putArray("everyone").add("BAN_MEMBERS");
        assertThat(owner.send("PUT", PATH + "/options", options, true).status()).isEqualTo(400);
        ((ObjectNode) options.get("rights")).putArray("everyone");
        ((ObjectNode) options.get("rights")).putArray("lead").add("ADMINISTRATOR");
        assertThat(owner.send("PUT", PATH + "/options", options, true).status()).isEqualTo(400);
    }

    @Test
    void oldSettingsGetTheNewDefaults() {
        connect();
        db.sql("UPDATE discord_settings SET options_json = '{\"maxOpen\": 4, \"guard\": {\"strikes\": 9}}'").update();
        JsonNode options = state().get("options");
        assertThat(options.get("maxOpen").asInt()).isEqualTo(4);
        assertThat(options.get("guard").get("strikes").asInt()).isEqualTo(9);
        assertThat(options.get("guard").get("messages").asInt()).isEqualTo(6);
        assertThat(options.get("roleNames")).hasSize(17);
        assertThat(options.get("life").get("quiz").get("questions")).isNotEmpty();
        ObjectNode incomplete = options.deepCopy();
        incomplete.remove("link");
        assertThat(owner.send("PUT", PATH + "/options", incomplete, true).status()).isEqualTo(400);
    }

    @Test
    void theTeamWritesThroughTheBot() {
        connect();
        setup();
        ok(owner.post(PATH + "/posts", Map.of("channel", id("ankündigungen"), "title", "Heute Abend", "text", "Großlage um 20 Uhr", "ping", "ping:news")));
        assertThat(posts("ankündigungen")).singleElement().satisfies(m -> assertThat(m.toString())
                .contains("Heute Abend", "<@&" + roleId("Neuigkeiten") + ">"));
        assertThat(owner.post(PATH + "/posts", Map.of("channel", "1", "title", "a", "text", "b")).status()).isEqualTo(400);
        assertThat(admin(Role.ADMIN).post(PATH + "/posts", Map.of("channel", "1", "title", "a", "text", "b")).status()).isEqualTo(403);
    }

    /** Kennungen enthalten den Zeitpunkt, zu dem das Video entstand. */
    private static String clip(Duration age, int number) {
        return String.valueOf((java.time.Instant.now().minus(age).getEpochSecond() << 32) + number);
    }

    private ObjectNode tiktok(ObjectNode options, String account, String ping) {
        ((ObjectNode) options.get("tiktok")).put("on", true).put("account", account).put("ping", ping);
        return options;
    }

    @Test
    void newTikToksArePostedOnceWithAPing() throws Exception {
        try (FakeTikTok site = new FakeTikTok(URI.create(tiktokUrl).getPort())) {
            connect();
            String old = clip(Duration.ofDays(2), 1);
            site.videos.add(site.video(old, "Schon lange online"));
            ok(owner.send("PUT", PATH + "/options", tiktok(state().get("options").deepCopy(), "leitstelle.live", "ping:tiktok"), true));
            setup();
            // Der Kanal darf noch leer sein, alte Videos zählen nicht als neu.
            Response first = owner.post(PATH + "/tiktok/check", Map.of());
            ok(first);
            assertThat(first.body().get("videos")).singleElement().satisfies(v -> assertThat(v.get("posted").asBoolean()).isFalse());
            assertThat(posts("tiktok")).isEmpty();

            db.sql("UPDATE discord_settings SET tiktok_since = now() - interval '1 hour'").update();
            String one = clip(Duration.ofMinutes(9), 2);
            String two = clip(Duration.ofMinutes(5), 3);
            site.videos.add(0, site.video(one, "Kran *kippt* um {account} @everyone"));
            site.videos.add(0, site.video(two, "Zweites Video"));
            // Diesmal über den Minutentakt.
            ReflectionTestUtils.setField(bot, "tiktokNext", java.time.Instant.MIN);
            round();
            eventually().untilAsserted(() -> assertThat(posts("tiktok")).hasSize(2));
            ok(owner.post(PATH + "/tiktok/check", Map.of()));

            assertThat(posts("tiktok")).hasSize(2);
            List<Call> sent = discord.calls.stream().filter(c -> c.path().equals("/channels/" + id("tiktok") + "/messages")
                    && c.method().equals("POST")).toList();
            String mention = "<@&" + roleId("Neue TikToks") + ">";
            assertThat(sent.get(0).body()).contains("Neues TikTok von @leitstelle.live", "um {account} @everyone", "attachment://tiktok.jpg",
                    "https://www.tiktok.com/@leitstelle.live/video/" + one).doesNotContain(mention, "Schon lange");
            assertThat(sent.get(1).body()).contains("Zweites Video", mention, "/video/" + two);
            JsonNode state = owner.get(PATH + "/tiktok").body();
            assertThat(state.has("error") || state.has("hint")).isFalse();
            assertThat(state.get("videos")).hasSize(3);
            assertThat(state.get("videos").get(0).get("posted").asBoolean()).isTrue();

            // Ein anderer Account bringt seine alten Videos nicht mit.
            ok(owner.send("PUT", PATH + "/options", tiktok(state().get("options").deepCopy(), "andere", ""), true));
            ok(owner.post(PATH + "/tiktok/check", Map.of()));
            assertThat(posts("tiktok")).hasSize(2);
        }
    }

    @Test
    void tikTokProblemsAreExplainedAndLinksWorkByHand() throws Exception {
        try (FakeTikTok site = new FakeTikTok(URI.create(tiktokUrl).getPort())) {
            connect();
            assertThat(owner.post(PATH + "/tiktok/check", Map.of()).status()).isEqualTo(409);
            ObjectNode options = tiktok(state().get("options").deepCopy(), "leitstelle.live", "everyone");
            ok(owner.send("PUT", PATH + "/options", options, true));
            assertThat(owner.post(PATH + "/tiktok/check", Map.of()).body().get("error").asText()).contains("Nur ergänzen");
            // Statt des eigenen Kanals geht auch jeder andere.
            setup();
            ((ObjectNode) options.get("tiktok")).put("channel", id("allgemein"));
            ok(owner.send("PUT", PATH + "/options", options, true));

            site.page = "<html>Bitte bestätige, dass du ein Mensch bist</html>";
            assertThat(owner.post(PATH + "/tiktok/check", Map.of()).body().get("error").asText()).contains("keine Videoliste");
            site.status = 404;
            assertThat(owner.post(PATH + "/tiktok/check", Map.of()).body().get("error").asText()).contains("nicht");

            String id = clip(Duration.ofDays(30), 4);
            assertThat(owner.post(PATH + "/tiktok/posts", Map.of("link", "https://example.org/@x/video/" + id)).status()).isEqualTo(400);
            assertThat(owner.post(PATH + "/tiktok/posts", Map.of("link", "https://www.tiktok.com/@x/video/9999999999999999999")).status()).isEqualTo(400);
            ok(owner.post(PATH + "/tiktok/posts", Map.of("link", "https://www.tiktok.com/@leitstelle.live/video/" + id + "?lang=de")));
            assertThat(posts("allgemein")).singleElement().satisfies(m -> assertThat(m.get("content").asText()).isEqualTo("@everyone"));
            assertThat(discord.calls).filteredOn(c -> c.path().equals("/channels/" + id("allgemein") + "/messages")).last()
                    .satisfies(c -> assertThat(c.body()).contains("@everyone", "Titel aus dem Link"));
            assertThat(admin(Role.ADMIN).get(PATH + "/tiktok").status()).isEqualTo(403);

            for (String bad : List.of("@name", "", "x")) {
                assertThat(owner.send("PUT", PATH + "/options", tiktok(options.deepCopy(), bad, ""), true).status()).isEqualTo(400);
            }
            assertThat(owner.send("PUT", PATH + "/options", tiktok(options.deepCopy(), "name", "linked"), true).status()).isEqualTo(400);
        }
    }

    private ObjectNode instagram(ObjectNode options, String ping) {
        ((ObjectNode) options.get("instagram")).put("on", true).put("ping", ping);
        return options;
    }

    @Test
    void instagramKeysFromUnifiedLoginGoToFacebookAndNeverExpire() throws Exception {
        String token = "EAA" + "b".repeat(60);
        try (FakeInstagram site = new FakeInstagram(URI.create(instagramUrl).getPort(), token)) {
            connect();
            setup();
            site.targets = "\"" + site.userId + "\", \"17841400000000002\"";
            Response several = owner.send("PUT", PATH + "/instagram/token", Map.of("token", token), true);
            assertThat(several.status()).isEqualTo(409);
            assertThat(several.body().toString()).contains("mehrere Instagram-Accounts");
            // Ohne Auskunft über sich selbst nennt die Facebook-Seite den Account.
            for (String targets : java.util.Arrays.asList(null, "\"" + site.userId + "\"")) {
                site.targets = targets;
                Response linked = owner.send("PUT", PATH + "/instagram/token", Map.of("token", token), true);
                ok(linked);
                assertThat(linked.body().get("account").asText()).isEqualTo("leitstelle.live");
                assertThat(linked.body().hasNonNull("expiresAt")).isFalse();
                assertThat(linked.body().get("renews").asBoolean()).isFalse();
            }
            site.posts.add(site.post("31", "IMAGE", "Aus Facebook", Instant.now().minusSeconds(60)));
            ok(owner.send("PUT", PATH + "/options", instagram(state().get("options").deepCopy(), ""), true));
            Response checked = owner.post(PATH + "/instagram/check", Map.of());
            ok(checked);
            assertThat(checked.body().at("/posts/0/id").asText()).isEqualTo("31");
            instagram.renew();
            assertThat(site.renewals).isZero();
        } finally {
            owner.send("DELETE", PATH + "/instagram/token", null, true);
        }
    }

    @Test
    void newInstagramPostsArePostedOnceWithAPing() throws Exception {
        String token = "IGAAtest" + "a1B2".repeat(20);
        try (FakeInstagram site = new FakeInstagram(URI.create(instagramUrl).getPort(), token)) {
            connect();
            setup();
            assertThat(owner.send("PUT", PATH + "/instagram/token", Map.of("token", "kurz"), true).status()).isEqualTo(400);
            Response wrong = owner.send("PUT", PATH + "/instagram/token", Map.of("token", token + "x"), true);
            assertThat(wrong.status()).isEqualTo(409);
            assertThat(wrong.body().toString()).contains("Zugangsschlüssel nicht an").doesNotContain(token);
            assertThat(admin(Role.ADMIN).get(PATH + "/instagram").status()).isEqualTo(403);
            assertThat(owner.post(PATH + "/instagram/check", Map.of()).body().toString()).contains("Verbinde zuerst");

            java.time.Instant now = java.time.Instant.now();
            site.posts.add(site.post("11", "IMAGE", "Schon lange online", now.minus(Duration.ofDays(2))));
            Response linked = owner.send("PUT", PATH + "/instagram/token", Map.of("token", " " + token + " "), true);
            ok(linked);
            assertThat(linked.body().get("account").asText()).isEqualTo("leitstelle.live");
            assertThat(linked.body().toString()).doesNotContain(token);
            assertThat(owner.post(PATH + "/instagram/check", Map.of()).body().toString()).contains("Schalte");
            ok(owner.send("PUT", PATH + "/options", instagram(state().get("options").deepCopy(), "ping:instagram"), true));
            // Den Kanal legt der Bot selbst an, alte Beiträge zählen nicht als neu.
            Response first = owner.post(PATH + "/instagram/check", Map.of());
            ok(first);
            assertThat(first.body().has("error")).isFalse();
            assertThat(first.body().get("posts")).singleElement().satisfies(v -> assertThat(v.get("posted").asBoolean()).isFalse());
            assertThat(posts("instagram")).isEmpty();

            db.sql("UPDATE discord_instagram SET since = now() - interval '1 hour'").update();
            site.posts.add(0, site.post("12", "VIDEO", "Kran *kippt* um {account} @everyone", now.minus(Duration.ofMinutes(9))));
            site.posts.add(0, site.post("13", "CAROUSEL_ALBUM", null, now.minus(Duration.ofMinutes(5))));
            // Diesmal über den Minutentakt.
            instagram.reset();
            round();
            eventually().untilAsserted(() -> assertThat(posts("instagram")).hasSize(2));
            ok(owner.post(PATH + "/instagram/check", Map.of()));
            assertThat(posts("instagram")).hasSize(2);
            List<Call> sent = discord.calls.stream().filter(c -> c.path().equals("/channels/" + id("instagram") + "/messages") && c.method().equals("POST")).toList();
            String mention = "<@&" + roleId("Neue Instagram-Beiträge") + ">";
            assertThat(sent.get(0).body()).contains("Neu auf Instagram von @leitstelle.live", "um {account} @everyone", "attachment://instagram.jpg",
                    "https://www.instagram.com/p/C12/").doesNotContain(mention);
            assertThat(sent.get(1).body()).contains(mention, "https://www.instagram.com/p/C13/");

            // Von Hand geht auch ein älterer.
            ok(owner.post(PATH + "/instagram/posts", Map.of("id", "11")));
            assertThat(posts("instagram")).hasSize(3);
            assertThat(owner.post(PATH + "/instagram/posts", Map.of("id", "99")).status()).isEqualTo(404);

            // Beiträge eines früheren Accounts gehören nicht zum neuen.
            String before = db.sql("SELECT account_id FROM discord_instagram").query(String.class).single();
            db.sql("UPDATE discord_instagram SET account_id = '999'").update();
            assertThat(owner.get(PATH + "/instagram").body().get("posts")).isEmpty();
            assertThat(owner.post(PATH + "/instagram/posts", Map.of("id", "11")).status()).isEqualTo(404);
            db.sql("UPDATE discord_instagram SET account_id = :id").param("id", before).update();

            // Der Schlüssel verlängert sich, bevor er abläuft.
            instagram.renew();
            assertThat(site.renewals).isZero();
            db.sql("UPDATE discord_instagram SET renew_at = now() - interval '1 minute', expires_at = now() + interval '2 days'").update();
            instagram.renew();
            instagram.renew();
            assertThat(site.renewals).isEqualTo(1);
            assertThat(db.sql("SELECT token FROM discord_instagram WHERE expires_at > now() + interval '59 days'").query(String.class).single()).isEqualTo(site.token);

            site.token = "anders";
            Response rejected = owner.post(PATH + "/instagram/check", Map.of());
            assertThat(rejected.body().get("error").asText()).contains("Erzeuge bei Meta einen neuen");
            JsonNode off = owner.send("DELETE", PATH + "/instagram/token", null, true).body();
            assertThat(off.has("account") || off.has("error")).isFalse();
            assertThat(off.get("posts")).isEmpty();
            assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE before_json::text || after_json::text LIKE '%IGAAtest%' OR after_json::text LIKE '%IGAAtest%'").query(Long.class).single()).isZero();
        }
    }

    @Test
    void theTeamHearsWhatIsNewInTheModeration() {
        connect();
        setup();
        Client bad = player();
        ok(player().post("/api/v1/players/" + bad.id + "/report", Map.of("reason", "Vertraulich")));
        eventually().untilAsserted(() -> assertThat(posts("moderation")).singleElement().satisfies(m ->
                assertThat(m.toString()).contains("Profil gemeldet", bad.name, "<@&" + roleId("Moderator") + ">").doesNotContain("Vertraulich")));
        Client colleague = admin(Role.MODERATOR);
        ok(player().post("/api/v1/players/" + colleague.id + "/report", Map.of("reason", "Vertraulich")));
        eventually().untilAsserted(() -> assertThat(posts("moderation")).hasSize(2));
        assertThat(posts("moderation").toString()).contains("Teammitglied").doesNotContain(colleague.name);
        round();
        assertThat(posts("moderation")).hasSize(2);
    }

    @Test
    void theTeamHearsAboutApplicationsWithoutNames() {
        connect();
        setup();
        Client player = player();
        ok(player.post("/api/v1/team-applications", Map.of("post", "support", "oldEnough", true, "answers", Map.of("vorstellung", "Vertraulich", "grund", "Vertraulich", "zeit", "Vertraulich"))));
        // Der Begrüßungstext des Kanals kann schon dastehen.
        eventually().untilAsserted(() -> assertThat(posts("bewerbungen")).filteredOn(m -> m.toString().contains("Neue Bewerbung für das Team")).singleElement().satisfies(m ->
                assertThat(m.toString()).contains("Support").doesNotContain("Vertraulich").doesNotContain(player.name)));
        round();
        assertThat(posts("bewerbungen")).as("nur einmal").filteredOn(m -> m.toString().contains("Neue Bewerbung für das Team")).hasSize(1);
        assertThat(posts("moderation")).isEmpty();
    }

    private void submit(String user, List<String> roles, String form, String... fields) throws Exception {
        StringBuilder parts = new StringBuilder();
        for (int i = 0; i < fields.length; i += 2) {
            parts.append(i == 0 ? "" : ",").append("{\"type\": 18, \"id\": ").append(i + 1).append(", \"component\": {\"type\": 4, \"id\": ").append(i + 2)
                    .append(", \"custom_id\": \"").append(fields[i]).append("\", \"value\": \"").append(fields[i + 1]).append("\"}}");
        }
        discord.interact(5, user, roles, id("team-übersicht"), "{\"custom_id\": \"" + form + "\", \"components\": [" + parts + "]}");
    }

    @Test
    void theTeamHasItsOwnRooms() throws Exception {
        connect();
        setup();
        for (String room : List.of("team-übersicht", "team-ankündigungen", "aufgaben", "bewerbungen", "abwesenheiten")) {
            assertThat(hidden(discord.channel(room))).as(room).isTrue();
        }
        teamVoice();
        minute();
        assertThat(posts("team-übersicht")).singleElement().satisfies(m -> assertThat(m.toString()).contains("Team-Übersicht", "Nichts offen", "Alle da", "staff:task:new"));
        List<String> mod = List.of(roleId("Moderator"));
        discord.calls.clear();
        click(LENA, List.of(), id("team-übersicht"), "staff:task:new");
        expectReply("Das kann nur das Team.");
        submit(LENA, List.of(), "staff:task:adding", "title", "Unbefugt", "text", "", "due", "");
        expectReply("Das kann nur das Team.");
        click(MOD, mod, id("team-übersicht"), "staff:task:new");
        expectReply("staff:task:adding");

        submit(MOD, mod, "staff:task:adding", "title", "Regeln prüfen", "text", "Bitte bald", "due", "31.02.");
        expectReply("gibt es nicht");
        submit(MOD, mod, "staff:task:adding", "title", "Regeln prüfen", "text", "Bitte bald", "due", "heute");
        expectReply("Die Aufgabe steht in");
        long task = db.sql("SELECT id FROM discord_tasks").query(Long.class).single();
        assertThat(posts("aufgaben")).hasSize(2).last().satisfies(m -> assertThat(m.toString()).contains("Regeln prüfen", "Bitte bald", "noch niemand", "staff:task:take:" + task));
        assertThat(posts("team-übersicht").toString()).contains("Regeln prüfen", "frei");

        click(MOD, mod, id("aufgaben"), "staff:task:take:" + task);
        expectReply("jetzt deine");
        click(MOD, mod, id("aufgaben"), "staff:task:take:" + task);
        expectReply("Darum kümmert sich schon");
        minute();
        minute();
        assertThat(posts("aufgaben").stream().filter(m -> m.toString().contains("Heute fällig"))).as("ab 9 Uhr, nur einmal")
                .hasSize(java.time.LocalTime.now(java.time.ZoneId.of("Europe/Berlin")).getHour() < 9 ? 0 : 1);
        click(MOD, mod, id("aufgaben"), "staff:task:done:" + task);
        expectReply("Erledigt");
        assertThat(posts("team-übersicht").toString()).contains("Nichts offen").doesNotContain("Regeln prüfen");
        click(MOD, mod, id("aufgaben"), "staff:task:open:" + task);
        expectReply("wieder offen");
        discord.erase(id("aufgaben"), db.sql("SELECT message_id::text FROM discord_tasks").query(String.class).single());
        eventually().until(() -> db.sql("SELECT count(*) FROM discord_tasks").query(Long.class).single() == 0);

        submit(MOD, mod, "staff:away:adding", "from", "morgen", "until", "heute", "reason", "");
        expectReply("liegt vor dem Anfang");
        submit(MOD, mod, "staff:away:adding", "from", "heute", "until", "übermorgen", "reason", "Urlaub");
        expectReply("Eingetragen bis");
        assertThat(posts("abwesenheiten")).hasSize(2).last().satisfies(m -> assertThat(m.toString()).contains("Urlaub"));
        assertThat(posts("team-übersicht").toString()).contains("🌴").doesNotContain("Alle da");
        // Neu angelegter Kanal: Der Bot schreibt die Einträge dort noch einmal.
        submit(MOD, mod, "staff:task:adding", "title", "Zieht um", "text", "", "due", "");
        expectReply("Die Aufgabe steht in");
        db.sql("UPDATE discord_tasks SET channel_id = 1").update();
        minute();
        assertThat(posts("aufgaben").stream().filter(m -> m.toString().contains("Zieht um"))).hasSize(2);
        click(MOD, mod, id("abwesenheiten"), "staff:away:back");
        expectReply("wieder da");
        assertThat(posts("abwesenheiten")).hasSize(1);
        assertThat(posts("team-übersicht").toString()).contains("Alle da");

        submit(MOD, mod, "staff:news:adding", "title", "Treffen", "text", "Sonntag um 20 Uhr");
        expectReply("Deine Ankündigung steht in");
        assertThat(posts("team-ankündigungen")).last().satisfies(m -> assertThat(m.toString()).contains("Treffen", "Sonntag um 20 Uhr", "<@&" + roleId("Moderator") + ">", "<@&" + roleId("Owner") + ">", "<@&" + roleId("Grafikteam") + ">"));
    }

    @Test
    void theTeamRoomsAppearOnServersSetUpEarlier() {
        connect();
        ObjectNode options = state().get("options").deepCopy();
        options.put("team", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        setup();
        minute();
        assertThat(discord.channel("aufgaben")).isNull();
        options = state().get("options").deepCopy();
        options.put("team", true);
        ok(owner.send("PUT", PATH + "/options", options, true));
        minute();
        assertThat(hidden(discord.channel("Teamzentrale"))).isTrue();
        assertThat(hidden(discord.channel("aufgaben"))).isTrue();
        assertThat(discord.channel("aufgaben").get("permission_overwrites").toString()).contains(roleId("Supporter"));
        teamVoice();
        int channels = discord.channels.size();
        minute();
        assertThat(discord.channels).hasSize(channels);
    }

    /** Auf einem Server, der die Teamzentrale bisher nur mit Textkanälen hat. */
    @Test
    void theTeamVoiceChannelsAreAddedOnceAndStayAwayWhenDeleted() throws Exception {
        connect();
        setup();
        for (String room : TEAM_VOICE) {
            discord.removeChannel(id(room));
        }
        db.sql("DELETE FROM discord_objects WHERE key LIKE 'voice:staff-%'").update();
        eventually().until(() -> {
            minute();
            return discord.channel("Gespräch mit Spielern") != null;
        });
        teamVoice();

        discord.removeChannel(id("Team-Funk 2"));
        idle();
        minute();
        minute();
        assertThat(discord.channel("Team-Funk 2")).as("bewusst gelöscht").isNull();
        assertThat(discord.channel("Team-Funk 1")).isNotNull();
    }

    @Test
    void talkingInTheTeamsRoomsBringsNoPoints() throws Exception {
        connect();
        setup();
        life(l -> ((ObjectNode) l.get("levels")).put("voice", 7));
        discord.voice(MOD, id("Team-Funk 1"));
        discord.voice(LENA, id("Team-Funk 1"));
        idle();
        minute();
        assertThat(db.sql("SELECT count(*) FROM discord_members WHERE voice_minutes > 0").query(Long.class).single()).isZero();
        discord.voice(MOD, id("Funkkreis 1"));
        discord.voice(LENA, id("Funkkreis 1"));
        eventually().until(() -> {
            minute();
            return db.sql("SELECT count(*) FROM discord_members WHERE voice_minutes > 0").query(Long.class).single() == 2;
        });
    }

    /** Nur das Team sieht und betritt sie. */
    private void teamVoice() {
        long see = 1L << 10 | 1L << 20;
        for (String room : TEAM_VOICE) {
            ObjectNode channel = discord.channel(room);
            assertThat(channel.get("type").asInt()).as(room).isEqualTo(2);
            assertThat(channel.get("parent_id").asText()).isEqualTo(id("Teamzentrale"));
            assertThat(channel.get("permission_overwrites")).anyMatch(o -> o.get("id").asText().equals(FakeDiscord.GUILD) && (o.get("deny").asLong() & see) == see);
            for (String role : List.of("Owner", "Moderator", "Supporter", "Grafikteam")) {
                assertThat(channel.get("permission_overwrites")).as(room + " " + role)
                        .anyMatch(o -> o.get("id").asText().equals(roleId(role)) && (o.get("allow").asLong() & see) == see);
            }
        }
    }

    /** Je Pause eine Nachricht, bis der Spieler sie abschaltet. */
    @Test
    void whoStaysAwayIsRemindedOncePerBreak() throws Exception {
        connect();
        setup();
        ObjectNode options = state().get("options").deepCopy();
        options.put("gameUrl", "https://spiel.example");
        ok(owner.send("PUT", PATH + "/options", options, true));
        Client client = linked(LENA);
        JsonNode account = client.get("/api/v1/discord").body();
        assertThat(account.get("awayDays").asInt()).isEqualTo(5);
        assertThat(account.get("away").asBoolean()).isTrue();

        assertThat(reminders()).as("gerade noch gespielt").isEmpty();
        away(client, 4);
        assertThat(reminders()).as("vier Tage").isEmpty();
        away(client, 6);
        assertThat(state("away").get("waiting").asInt()).isEqualTo(1);
        List<Call> first = reminders();
        assertThat(first).hasSize(1);
        assertThat(first.get(0).body()).contains("Zurück in die Leitstelle", "https://spiel.example", "away:off").doesNotContain("{name}", "{tage}");
        assertThat(reminders()).as("je Pause nur eine").hasSize(1);
        assertThat(state("away").get("reminded").asInt()).isEqualTo(1);
        assertThat(state("away").get("back").asInt()).isZero();

        // Gespielt und wieder weg: Dann kommt eine andere.
        db.sql("UPDATE discord_links SET away_sent_at = now() - interval '20 days'").update();
        away(client, 7);
        assertThat(state("away").get("back").asInt()).isEqualTo(1);
        List<Call> second = reminders();
        assertThat(second).hasSize(2);
        assertThat(second.get(1).body()).isNotEqualTo(first.get(0).body());

        discord.calls.clear();
        discord.clickPrivately(LENA, second.get(1).path().split("/")[2], "away:off");
        expectReply("erinnere dich nicht mehr");
        assertThat(client.get("/api/v1/discord").body().get("away").asBoolean()).isFalse();
        assertThat(state("away").get("off").asInt()).isEqualTo(1);
        db.sql("UPDATE discord_links SET away_sent_at = NULL").update();
        assertThat(reminders()).as("abgeschaltet").isEmpty();

        assertThat(client.send("PUT", "/api/v1/discord/away", Map.of("on", true), true).body().get("away").asBoolean()).isTrue();
        life(l -> ((ObjectNode) l.get("away")).put("on", false));
        assertThat(client.get("/api/v1/discord").body().get("awayDays").asInt()).isZero();
        assertThat(reminders()).as("vom Team abgeschaltet").isEmpty();
        life(l -> ((ObjectNode) l.get("away")).put("on", true));
        db.sql("UPDATE users SET banned_until = now() + interval '1 day' WHERE id = :id").param("id", client.id).update();
        assertThat(reminders()).as("gesperrt").isEmpty();
        db.sql("UPDATE users SET banned_until = NULL WHERE id = :id").param("id", client.id).update();
        assertThat(reminders()).hasSize(1);
    }

    @Test
    void aRefusedReminderBelongsToThatPlayerOrComesLater() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        away(client, 6);
        settings.set("system.maintenance", true);
        try {
            assertThat(reminders()).as("Wartung").isEmpty();
        } finally {
            settings.set("system.maintenance", false);
        }

        // Discord hält den Bot gerade für einen Werber: Der Spieler bleibt an der Reihe.
        discord.refuseReminder = 20026;
        assertThat(reminders()).hasSize(1);
        assertThat(state("away").get("waiting").asInt()).isEqualTo(1);
        assertThat(state("away").get("closed").asInt()).isZero();
        assertThat(reminders()).as("eine Stunde Ruhe").hasSize(1);
        ReflectionTestUtils.setField(reminder, "next", Instant.MIN);

        // Kein gemeinsamer Server mehr: Das hält die anderen nicht auf.
        discord.refuseReminder = 50278;
        assertThat(reminders()).hasSize(2);
        assertThat(state("away").get("waiting").asInt()).isZero();
        assertThat(state("away").get("closed").asInt()).isEqualTo(1);
        assertThat(ReflectionTestUtils.getField(reminder, "next")).isEqualTo(Instant.MIN);

        discord.refuseReminder = 0;
        db.sql("UPDATE discord_links SET away_sent_at = NULL").update();
        assertThat(reminders()).hasSize(3);
        assertThat(state("away").get("reminded").asInt()).isEqualTo(1);
    }

    @Test
    void theTeamTriesTheReminderOnItself() throws Exception {
        connect();
        setup();
        assertThat(owner.post(PATH + "/away/test", null).status()).as("nicht verknüpft").isEqualTo(409);
        db.sql("INSERT INTO discord_links (user_id, discord_id, discord_name) VALUES (:user, :id, 'Lena')").param("user", owner.id).param("id", Long.parseLong(LENA)).update();
        discord.calls.clear();
        ok(owner.post(PATH + "/away/test", null));
        assertThat(discord.calls).filteredOn(c -> c.body() != null && c.body().contains("away:off")).hasSize(1);
        assertThat(state("away").get("reminded").asInt()).as("die Probe zählt nicht").isZero();

        ObjectNode options = state().get("options").deepCopy();
        ((ObjectNode) options.get("life").get("away")).set("texts", mapper.valueToTree(List.of("Nur eine Überschrift")));
        assertThat(owner.send("PUT", PATH + "/options", options, true).status()).isEqualTo(400);
    }

    private JsonNode state(String part) {
        Response response = owner.get(PATH + "/" + part);
        ok(response);
        return response.body();
    }

    private void away(Client client, int days) {
        db.sql("UPDATE users SET last_seen = now() - make_interval(days => :days) WHERE id = :id").param("days", days).param("id", client.id).update();
    }

    /** Sieht nach, wer erinnert werden muss, unabhängig von der Uhrzeit. @return alle Erinnerungen seit dem letzten Leeren */
    private List<Call> reminders() {
        ReflectionTestUtils.invokeMethod(reminder, "remind", ReflectionTestUtils.getField(bot, "jda"));
        return discord.calls.stream().filter(c -> c.method().equals("POST") && c.path().endsWith("/messages") && c.body().contains("away:off")).toList();
    }

    /** Einmal in sieben Tagen, und nur ohne Verknüpfung. */
    @Test
    void theGameRemindsOfLinkingOnceAWeek() throws Exception {
        String path = "/api/v1/discord/reminder";
        Client client = player();
        assertThat(client.post(path, null).body().get("ask").asBoolean()).as("ohne Bot").isFalse();
        connect();
        setup();
        assertThat(client.post(path, null).body().get("ask").asBoolean()).isTrue();
        assertThat(client.post(path, null).body().get("ask").asBoolean()).isFalse();
        db.sql("UPDATE users SET discord_reminded_at = now() - interval '6 days 23 hours' WHERE id = :id").param("id", client.id).update();
        assertThat(client.post(path, null).body().get("ask").asBoolean()).isFalse();
        db.sql("UPDATE users SET discord_reminded_at = now() - interval '7 days 1 minute' WHERE id = :id").param("id", client.id).update();
        assertThat(client.post(path, null).body().get("ask").asBoolean()).isTrue();
        assertThat(linked(LENA).post(path, null).body().get("ask").asBoolean()).isFalse();
    }

    @Test
    void theTeamSeesNewRegistrations() {
        player();
        connect();
        setup();
        round();
        assertThat(hidden(discord.channel("registrierungen"))).isTrue();
        assertThat(posts("registrierungen")).isEmpty();

        Client lena = player();
        // Ohne auf den Minutentakt zu warten.
        eventually().untilAsserted(() -> assertThat(posts("registrierungen")).singleElement()
                .satisfies(m -> assertThat(m.toString()).contains("Neue Registrierung", lena.name).doesNotContain("@")));
        round();
        assertThat(posts("registrierungen")).hasSize(1);
        assertThat(posts("ankündigungen")).isEmpty();

        ObjectNode options = state().get("options").deepCopy();
        ok(owner.send("PUT", PATH + "/options", options.put("signups", false), true));
        player();
        round();
        ok(owner.send("PUT", PATH + "/options", options.put("signups", true), true));
        round();
        assertThat(posts("registrierungen")).hasSize(1);
    }

    @Test
    void theTeamReadsAnswersToPopupQuestions() {
        connect();
        ObjectNode options = state().get("options").deepCopy();
        ok(owner.send("PUT", PATH + "/options", options.put("feedback", false), true));
        setup();
        // So geht es Servern, die vor dieser Frage eingerichtet wurden: Der Kanal entsteht mit der ersten Antwort.
        ok(owner.send("PUT", PATH + "/options", options.put("feedback", true), true));
        Client lena = player();
        long id = db.sql("INSERT INTO popups (title, text, level, audience, start_at, end_at, question, question_kind, question_comment) VALUES ('Update', 'Neu', 'INFO', 'ALL', "
                + "now() - interval '1 hour', now() + interval '1 hour', 'Wie gefällt es dir?', 'STARS', true) RETURNING id").query(Long.class).single();
        ok(lena.post("/api/v1/news/popups/" + id + "/answer", java.util.Map.of("rating", 4, "text", "Schön **flüssig** [hier](https://example.org)")));
        minute();
        minute();
        assertThat(hidden(discord.channel("feedback"))).isTrue();
        assertThat(posts("feedback")).singleElement().satisfies(m -> assertThat(m.toString())
                .contains("Wie gefällt es dir?", lena.name, "★★★★☆ (4 von 5)", "Schön", "\\[hier]", "1 Antwort", "im Schnitt 4 von 5"));

        db.sql("UPDATE popups SET end_at = now() - interval '1 minute' WHERE id = :id").param("id", id).update();
        minute();
        minute();
        assertThat(posts("feedback")).hasSize(2);
        assertThat(posts("feedback").toString()).contains("Ergebnis: Wie gefällt es dir?", "4 Sterne", "(100 %)");
        assertThat(posts("ankündigungen")).isEmpty();
    }

    private void life(java.util.function.Consumer<ObjectNode> change) {
        ObjectNode options = state().get("options").deepCopy();
        change.accept((ObjectNode) options.get("life"));
        ok(owner.send("PUT", PATH + "/options", options, true));
    }

    private void minute() {
        ReflectionTestUtils.invokeMethod(bot, "tick");
        idle();
        round();
    }

    /** Wartet, bis der Bot alles abgearbeitet hat, was gerade ansteht. */
    private void idle() {
        try {
            ((java.util.concurrent.ExecutorService) ReflectionTestUtils.getField(bot, "worker")).submit(() -> {
            }).get(60, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String button(String channel, String prefix) {
        java.util.regex.Matcher found = java.util.regex.Pattern.compile("\"(" + prefix + "[^\"]*)\"").matcher(discord.calls.stream()
                .filter(c -> c.method().equals("POST") && c.path().equals("/channels/" + channel + "/messages")).map(Call::body)
                .filter(b -> b.contains("\"" + prefix)).reduce((a, b) -> b).orElseThrow());
        assertThat(found.find()).isTrue();
        return found.group(1);
    }

    @Test
    void everyoneGetsTheirRolesAndTheBotCrownsItself() throws Exception {
        String veteran = "340000000000000001";
        // War schon vor dem Bot da und hat noch keine Rolle.
        discord.memberRoles.put(veteran, List.of());
        discord.botPermissions = ~0L >>> 10;
        connect();
        setup();

        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(veteran)).containsExactlyInAnyOrderElementsOf(everyone()));
        String crest = roleId("Leitstellen-Bot");
        assertThat(discord.role("Leitstellen-Bot").get("permissions").asLong()).isEqualTo(8);
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(FakeDiscord.BOT)).containsExactly(crest));
        // „Alle Rechte“ gibt es als Rolle, aber der Bot gibt sie niemandem.
        String all = object("right:ADMINISTRATOR");
        assertThat(discord.memberRoles.values()).noneMatch(roles -> roles.contains(all));
        assertThat(discord.roles.values()).filteredOn(r -> !r.get("id").asText().equals(crest) && !r.get("id").asText().equals(all))
                .allMatch(r -> (r.path("permissions").asLong() & 8) == 0);

        discord.join(LENA);
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).containsExactlyInAnyOrderElementsOf(everyone()));

        rebuild();
        assertThat(roleId("Leitstellen-Bot")).as("bleibt beim Leeren, sonst verlöre der Bot unterwegs seine Rechte").isEqualTo(crest);
        assertThat(discord.roles.values()).filteredOn(r -> FakeDiscord.plain(r).equals("Leitstellen-Bot")).hasSize(1);
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).containsAll(everyone()));
    }

    @Test
    void withoutAdministratorTheBotSaysWhatIsMissing() {
        connect();
        setup();
        assertThat(state().get("bot").get("missing").toString()).contains("Administrator");
        assertThat(discord.role("Leitstellen-Bot")).isNull();
    }

    @Test
    void enteringTheDoorOpensAnOwnVoiceChannel() throws Exception {
        connect();
        setup();
        discord.voice(LENA, id("Kanal öffnen"));
        eventually().until(() -> discord.channel("Funkkreis Lena") != null);
        String room = id("Funkkreis Lena");
        assertThat(discord.channel("Funkkreis Lena").get("parent_id").asText()).isEqualTo(id("Eigene Funkkreise"));
        eventually().untilAsserted(() -> assertThat(posts("Funkkreis Lena").toString()).contains("<@" + LENA + ">"));

        discord.voice(MOD, room);
        click(MOD, List.of(), room, "room:lock");
        expectReply("Das kann nur, wem der Kanal gehört");
        click(LENA, List.of(), room, "room:lock");
        expectReply("Der Kanal ist geschlossen");
        assertThat(discord.channel("Funkkreis Lena").get("permission_overwrites")).anyMatch(o -> o.get("deny").asLong() == 1L << 20);

        discord.voice(LENA, null);
        eventually().untilAsserted(() -> {
            click(MOD, List.of(), room, "room:take");
            assertThat(replies()).extracting(Call::body).anyMatch(b -> b.contains("gehört jetzt dir"));
        });
        discord.voice(MOD, null);
        eventually().until(() -> !discord.channels.containsKey(room));
        assertThat(db.sql("SELECT count(*) FROM discord_rooms").query(Long.class).single()).isZero();
    }

    @Test
    void theThirdNameInTenMinutesIsRefusedWithoutAskingDiscord() throws Exception {
        connect();
        setup();
        discord.voice(LENA, id("Kanal öffnen"));
        eventually().until(() -> discord.channel("Funkkreis Lena") != null);
        String room = id("Funkkreis Lena");
        eventually().untilAsserted(() -> assertThat(posts("Funkkreis Lena").toString()).contains("<@" + LENA + ">"));
        discord.calls.clear();
        for (String name : List.of("Erster", "Zweiter")) {
            fill(room, "room:naming", "name", name);
            expectReply("heißt jetzt „" + name);
        }
        fill(room, "room:naming", "name", "Dritter");
        eventually().untilAsserted(() -> assertThat(replies()).extracting(Call::body).anyMatch(b -> b.contains("nur zwei neue Namen")));
        assertThat(discord.calls).noneMatch(c -> c.body().contains("Dritter"));
        fill(room, "room:sizing", "size", "4");
        expectReply("Der Kanal hat jetzt 4 Plätze");
    }

    private void fill(String room, String form, String field, String value) throws Exception {
        discord.interact(5, LENA, List.of(), room, "{\"custom_id\": \"" + form + "\", \"components\": [{\"type\": 18, \"id\": 1, \"component\": "
                + "{\"type\": 4, \"id\": 2, \"custom_id\": \"" + field + "\", \"value\": \"" + value + "\"}}]}");
    }

    @Test
    void everyRightHasItsOwnRoleBetweenTheTeamAndThePlayers() throws Exception {
        discord.roles.put("260000000000000001", foreignRole("260000000000000001", "🔨 Bannen"));
        discord.botPermissions = ~0L >>> 10;
        connect();
        setup();
        minute();
        assertThat(db.sql("SELECT count(*) FROM discord_objects WHERE key LIKE 'right:%'").query(Integer.class).single())
                .isEqualTo(state().get("grants").size());
        assertThat(discord.roles.get(object("right:BAN_MEMBERS")).get("permissions").asLong()).isEqualTo(1L << 2);
        assertThat(discord.roles.get(object("right:ADMINISTRATOR")).get("permissions").asLong()).isEqualTo(1L << 3);
        // Wer schon eine gleichnamige Rolle hatte, bekommt das Recht nicht ungefragt.
        assertThat(object("right:BAN_MEMBERS")).isNotEqualTo("260000000000000001");
        assertThat(discord.roles.get("260000000000000001").get("permissions").asLong()).isZero();
        // „Alle Rechte“ steht über „Rollen verwalten“, alles zusammen unter dem niedrigsten Teamrang und über den Spielern.
        int lowest = db.sql("SELECT key FROM discord_objects WHERE key LIKE 'team:%'").query(String.class).list().stream().mapToInt(this::position).min().orElseThrow();
        assertThat(List.of(lowest, position("sep:rights"), position("right:ADMINISTRATOR"), position("right:MANAGE_ROLES"), position("right:BAN_MEMBERS"),
                position("sep:game"))).isSortedAccordingTo(java.util.Comparator.reverseOrder()).doesNotHaveDuplicates();

        // Die Überschrift trägt nur, wer eine der Rollen hat.
        assertThat(discord.memberRoles.getOrDefault(LENA, List.of())).doesNotContain(object("sep:rights"));
        discord.setRoles(LENA, List.of(object("right:BAN_MEMBERS")));
        eventually().until(() -> discord.memberRoles.get(LENA).contains(object("sep:rights")));
        assertThat(discord.memberRoles.get(LENA)).contains(object("right:BAN_MEMBERS"));

        // Was das Team ändert oder löscht, bleibt so, bis jemand die Gestaltung anwendet.
        String kick = object("right:KICK_MEMBERS");
        discord.removeRole(kick);
        String mute = object("right:MODERATE_MEMBERS");
        discord.roles.get(mute).put("permissions", "0");
        reconnect();
        minute();
        assertThat(object("right:KICK_MEMBERS")).isEqualTo(kick);
        assertThat(discord.roles.get(mute).get("permissions").asLong()).isZero();
        build("STYLE");
        eventually().until(() -> db.sql("SELECT count(*) FROM discord_objects WHERE key = 'right:KICK_MEMBERS' AND discord_id::text <> :old")
                .param("old", kick).query(Integer.class).single() == 1);
        assertThat(discord.roles.get(object("right:KICK_MEMBERS")).get("permissions").asLong()).isEqualTo(1L << 1);
        assertThat(discord.roles.get(mute).get("permissions").asLong()).isEqualTo(1L << 40);

        // Nach einem Hard-Reset findet der Bot seine Rollen wieder, statt sie doppelt anzulegen.
        int roles = discord.roles.size();
        String ban = object("right:BAN_MEMBERS");
        db.sql("DELETE FROM discord_objects WHERE key LIKE 'right:%' OR key = 'sep:rights'").update();
        reconnect();
        minute();
        assertThat(object("right:BAN_MEMBERS")).isEqualTo(ban);
        assertThat(discord.roles).hasSize(roles);

        // Abgeschaltet behalten sie ihren Platz über den Spielern.
        ObjectNode options = state().get("options").deepCopy();
        options.put("rightRoles", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        build("STYLE");
        assertThat(discord.roles).hasSize(roles);
        assertThat(position("right:BAN_MEMBERS")).isGreaterThan(position("sep:game"));
    }

    @Test
    void withoutTheSwitchThereAreNoRolesForSingleRights() {
        connect();
        ObjectNode options = state().get("options").deepCopy();
        options.put("rightRoles", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        setup();
        minute();
        assertThat(db.sql("SELECT count(*) FROM discord_objects WHERE key LIKE 'right:%' OR key = 'sep:rights'").query(Integer.class).single()).isZero();
        assertThat(discord.role("Supporter").get("permissions").asLong()).as("Teamränge gibt es trotzdem").isNotZero();
    }

    @Test
    void rolesAreNotWrittenAgainWithoutNeed() {
        discord.memberRoles.put(LENA, List.of());
        connect();
        setup();
        ObjectNode options = state().get("options").deepCopy();
        ((ObjectNode) options.at("/life/levels")).putArray("roles").add("10 Stammbesetzung");
        ok(owner.send("PUT", PATH + "/options", options, true));
        minute();
        assertThat(discord.role("Stammbesetzung")).isNotNull();
        eventually().untilAsserted(() -> assertThat(discord.memberRoles.get(LENA)).containsAll(everyone()));
        minute();
        discord.calls.clear();
        minute();
        assertThat(discord.calls).noneMatch(c -> c.method().equals("PATCH") && (c.path().contains("/roles/") || c.path().contains("/members/")));
    }

    @Test
    void writingRaisesTheLevelAndPaysLinkedPlayers() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        long before = credits(client);
        life(l -> ((ObjectNode) l.get("levels")).put("message", 100).put("pause", 0));
        discord.write(id("allgemein"), LENA, "Guten Morgen zusammen");

        eventually().untilAsserted(() -> assertThat(posts("ruhmeshalle").toString()).contains("Stufe 1", "Anwärter"));
        assertThat(credits(client)).isEqualTo(before + 1000);
        // Ein gleichzeitiger Abgleich kann den Rang überschreiben, der nächste trägt ihn nach.
        eventually().untilAsserted(() -> {
            minute();
            assertThat(discord.memberRoles.get(LENA)).contains(roleId("Anwärter"));
        });
        // Was das Team unter sich schreibt, zählt nicht.
        discord.write(id("team-chat"), MOD, "Interne Notiz");
        // Zu schnell hintereinander zählt nur einmal.
        life(l -> ((ObjectNode) l.get("levels")).put("message", 5).put("pause", 3600));
        discord.write(id("allgemein"), LENA, "Und noch etwas");
        command(LENA, List.of(), "level");
        expectReply("Stufe 1");
        assertThat(db.sql("SELECT xp FROM discord_members").query(Long.class).list()).containsExactly(100L);
    }

    @Test
    void theDailyQuizIsAskedOnceAndRewardsRightAnswers() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        long before = credits(client);
        life(l -> {
            ((ObjectNode) l.get("quiz")).put("hour", 0).putArray("questions").add("Notruf? | 112 | 999");
            ((ObjectNode) l.get("levels")).put("credits", 0);
        });
        // Der Minutentakt des Bots kann inzwischen schon eine andere Frage gestellt haben.
        idle();
        db.sql("DELETE FROM discord_quiz").update();
        discord.messages.remove(id("quiz"));
        minute();
        eventually().until(() -> posts("quiz").size() == 1);
        minute();
        String question = button(id("quiz"), "quiz:");
        int right = db.sql("SELECT correct FROM discord_quiz").query(Integer.class).single();
        String prefix = question.substring(0, question.lastIndexOf(':') + 1);
        click(LENA, List.of(), id("quiz"), prefix + right);
        expectReply("Deine Antwort: **112**");
        click(LENA, List.of(), id("quiz"), prefix + (1 - right));
        expectReply("es zählt die erste Antwort");
        click(MOD, List.of(), id("quiz"), prefix + (1 - right));
        expectReply("Deine Antwort: **999**");
        assertThat(posts("quiz")).hasSize(1);

        db.sql("UPDATE discord_quiz SET posted_at = now() - interval '1 day'").update();
        minute();
        eventually().untilAsserted(() -> assertThat(credits(client)).isEqualTo(before + 2000));
        eventually().untilAsserted(() -> assertThat(db.sql("SELECT xp FROM discord_members WHERE discord_id = :id").param("id", Long.parseLong(LENA))
                .query(Long.class).single()).isEqualTo(100));
        eventually().until(() -> discord.calls.stream().anyMatch(c -> c.method().equals("PATCH") && c.body().contains("1 von 2 Antworten waren richtig")));
    }

    @Test
    void aGiveawayPaysItsWinnersOnce() throws Exception {
        connect();
        setup();
        Client client = linked(LENA);
        long before = credits(client);
        Map<String, Object> draft = new java.util.HashMap<>(Map.of("title", "Adventslos", "text", "Viel Glück", "credits", 5000, "winners", 3,
                "endsAt", java.time.Instant.now().plus(Duration.ofHours(1)).toString(),
                "booster", Map.of("kind", "WORK", "scope", "PLAYER", "factor", 2, "minutes", 30)));
        assertThat(admin(Role.ADMIN).post(PATH + "/giveaways", draft).status()).isEqualTo(403);
        Response started = owner.post(PATH + "/giveaways", draft);
        ok(started);
        assertThat(posts("gewinnspiele").toString()).contains("Adventslos", "5.000 Credits");
        String enter = button(id("gewinnspiele"), "gift:");
        click(MOD, List.of(), id("gewinnspiele"), enter);
        expectReply("Verknüpfe zuerst dein Spielkonto");
        click(LENA, List.of(), id("gewinnspiele"), enter);
        expectReply("Du bist dabei");

        db.sql("UPDATE discord_giveaways SET ends_at = now()").update();
        minute();
        minute();
        eventually().untilAsserted(() -> assertThat(posts("gewinnspiele")).hasSize(2));
        assertThat(credits(client)).isEqualTo(before + 5000);
        assertThat(db.sql("SELECT count(*) FROM boosters WHERE user_id = :id").param("id", client.id).query(Long.class).single()).isEqualTo(1);
        JsonNode row = owner.get(PATH + "/giveaways").body().get(0);
        assertThat(row.get("won").get(0).asText()).isEqualTo("Lena");
        click(LENA, List.of(), id("gewinnspiele"), enter);
        expectReply("ist vorbei");

        ok(owner.post(PATH + "/giveaways", draft));
        long second = owner.get(PATH + "/giveaways").body().get(0).get("id").asLong();
        ok(owner.send("DELETE", PATH + "/giveaways/" + second, null, true));
        assertThat(owner.send("DELETE", PATH + "/giveaways/" + second, null, true).status()).isEqualTo(409);
        draft.put("credits", 0);
        draft.remove("booster");
        assertThat(owner.post(PATH + "/giveaways", draft).status()).isEqualTo(400);
    }

    @Test
    void theFirstToTakeAnAlarmWins() throws Exception {
        connect();
        setup();
        String channel = id("allgemein");
        long alarm = db.sql("INSERT INTO discord_alarms (channel_id, message_id, text) VALUES (:channel, 1, 'Katze auf dem Baum') RETURNING id")
                .param("channel", Long.parseLong(channel)).query(Long.class).single();
        click(LENA, List.of(), channel, "alarm:" + alarm);
        expectReply("Du warst am schnellsten");
        click(MOD, List.of(), channel, "alarm:" + alarm);
        expectReply("Zu spät");
        assertThat(db.sql("SELECT xp FROM discord_members").query(Long.class).list()).containsExactly(50L);
    }

    @Test
    void suggestionsPollsAndCountersWork() throws Exception {
        connect();
        setup();
        String message = discord.write(id("vorschläge"), LENA, "Mehr Rettungshunde");
        eventually().until(() -> discord.calls.stream().filter(c -> c.path().contains(message + "/reactions/")).count() == 2
                && discord.calls.stream().anyMatch(c -> c.path().contains(message + "/threads") && c.body().contains("Mehr Rettungshunde")));
        command(MOD, List.of(), "umfrage", "{\"name\": \"frage\", \"type\": 3, \"value\": \"Wann üben wir?\"}",
                "{\"name\": \"antworten\", \"type\": 3, \"value\": \"Freitag | Samstag\"}");
        eventually().until(() -> replies().stream().anyMatch(c -> c.body().contains("\"poll\"") && c.body().contains("Samstag")));
        // Ein früherer Test kann die Zahlen gerade erst erneuert haben.
        ReflectionTestUtils.setField(ReflectionTestUtils.getField(bot, "pulse"), "next", java.time.Instant.MIN);
        minute();
        eventually().until(() -> discord.channel("Mitglieder: 2") != null);
        assertThat(discord.channel("Mitglieder: 2").get("permission_overwrites")).anyMatch(o -> (o.get("deny").asLong() & 1L << 20) != 0);
    }

    @Test
    void creatorsAreListedWithTheirCodeAndShortNumbers() {
        Object list = ReflectionTestUtils.getField(bot, "creatorList");
        db.sql("DELETE FROM creator_codes").update();
        Client creator = player();
        Client recruit = player();
        db.sql("INSERT INTO creator_codes (code, user_id, active, note, welcome_json, stages_json) "
                + "VALUES ('BLAULICHT', :id, true, 'geheime Notiz', '{}', '[]'), ('RUHT', :id, false, '', '{}', '[]')").param("id", creator.id).update();
        connect();
        setup();
        // Wie auf einem Server, der vor dem Update eingerichtet wurde.
        db.sql("DELETE FROM discord_objects WHERE key LIKE '%:creators%'").update();
        discord.channels.remove(discord.channel("creator").get("id").asText());
        ReflectionTestUtils.setField(list, "next", java.time.Instant.MIN);
        minute();
        assertThat(posts("creator")).singleElement().satisfies(m -> assertThat(m.toString()).contains(creator.name, "BLAULICHT", "Noch keine Spieler")
                .doesNotContain("RUHT", "geheime Notiz"));

        db.sql("INSERT INTO creator_uses (user_id, code_id, late) SELECT :user, id, false FROM creator_codes WHERE code = 'BLAULICHT'").param("user", recruit.id).update();
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", recruit.id).update();
        ReflectionTestUtils.setField(list, "next", java.time.Instant.MIN);
        minute();
        assertThat(posts("creator")).singleElement().satisfies(m -> assertThat(m.toString()).contains("1 Spieler · 1 neu und 1 aktiv"));
        db.sql("DELETE FROM creator_codes").update();
    }

    @Test
    void allLinksStandInOneChannelAndStayCurrent() {
        Object list = ReflectionTestUtils.getField(bot, "siteList");
        connect();
        setup();
        // Wie auf einem Server, der vor dem Update eingerichtet wurde.
        db.sql("DELETE FROM discord_objects WHERE key LIKE '%:sites'").update();
        discord.channels.remove(discord.channel("alle-links").get("id").asText());
        settings.set("sites.forum.address", "https://forum.spiel.example");
        settings.set("sites.forum.shown", "ON");
        settings.set("sites.wiki.shown", "OFF");
        settings.set("donation.open", false);
        settings.set("sites.donation.address", "https://spende.spiel.example");
        settings.set("sites.donation.shown", "ON");
        try {
            ReflectionTestUtils.setField(list, "next", java.time.Instant.MIN);
            minute();
            assertThat(posts("alle-links")).singleElement().satisfies(m -> assertThat(m.toString()).contains("https://forum.spiel.example").doesNotContain("spende.spiel", "Wiki"));
            settings.set("donation.open", true);
            ReflectionTestUtils.setField(list, "next", java.time.Instant.MIN);
            minute();
            assertThat(posts("alle-links")).singleElement().satisfies(m -> assertThat(m.toString()).contains("https://forum.spiel.example", "https://spende.spiel.example"));
        } finally {
            settings.set("sites.forum.address", "");
            settings.set("sites.donation.address", "");
            settings.set("donation.open", false);
            List.of("forum", "wiki", "donation").forEach(k -> settings.set("sites." + k + ".shown", "AUTO"));
        }
    }

    private JsonNode offer(Client client) {
        return client.get("/api/v1/world").body().path("discord");
    }

    private String shownCode(int index) {
        java.util.regex.Matcher found = java.util.regex.Pattern.compile("[A-Z]+-[A-Z2-9]{5}").matcher(posts("wochencode").get(index).toString());
        assertThat(found.find()).isTrue();
        return found.group();
    }

    @Test
    void theNewYearGreetingAlsoStandsOnDiscord() {
        connect();
        setup();
        String add = "INSERT INTO popups (title, text, level, audience, start_at, end_at, new_year) VALUES ('Frohes neues Jahr 2090!', 'Danke, dass ihr dabei seid!', 'INFO', 'ALL', "
                + "now() + interval '1 hour', now() + interval '2 days', 2090)";
        try {
            db.sql(add).update();
            minute();
            assertThat(posts("ankündigungen")).as("noch nicht Mitternacht").isEmpty();
            db.sql("UPDATE popups SET start_at = now() WHERE new_year = 2090").update();
            minute();
            minute();
            assertThat(posts("ankündigungen")).singleElement().satisfies(m -> assertThat(m.toString()).contains("Frohes neues Jahr 2090!", "Danke, dass ihr dabei seid!"));
        } finally {
            db.sql("DELETE FROM popups WHERE new_year = 2090").update();
        }
    }

    @Test
    void aNewCodeComesEveryWeekAndPaysEachPlayerOnce() throws Exception {
        String path = "/api/v1/discord/weekly-code";
        connect();
        setup();
        ObjectNode options = state().get("options").deepCopy();
        options.put("gameUrl", "https://spiel.example");
        ((ObjectNode) options.get("life").get("weeklyCode")).put("credits", 7_000).put("linkedOnly", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
        assertThat(discord.channel("wochencode")).as("wie auf einem Server, der vor dem Update eingerichtet wurde").isNull();
        Client lena = player();
        minute();
        assertThat(offer(lena).has("code")).isFalse();
        assertThat(lena.post(path, Map.of("code", "BLAULICHT-23456")).status()).isEqualTo(409);
        life(l -> ((ObjectNode) l.get("weeklyCode")).put("on", true));
        minute();
        minute();
        assertThat(posts("wochencode")).singleElement().satisfies(m -> assertThat(m.toString()).contains("Exklusiv", "7.000 Credits", "wochencode="));
        String first = shownCode(0);
        assertThat(offer(lena).get("open").asBoolean()).isTrue();
        assertThat(offer(lena).get("reward").asLong()).isEqualTo(15_000);
        assertThat(offer(lena).get("code").get("redeemed").asBoolean()).isFalse();
        assertThat(offer(lena).toString()).as("den Code gibt es nur auf Discord").doesNotContain(first);

        long before = credits(lena);
        assertThat(lena.post(path, Map.of("code", "BLAULICHT-23456")).status()).isEqualTo(400);
        assertThat(lena.post(path, Map.of()).status()).isEqualTo(400);
        Response paid = lena.post(path, Map.of("code", " " + first.toLowerCase(java.util.Locale.ROOT).replace("-", " ")));
        ok(paid);
        assertThat(paid.body().get("credits").asLong()).isEqualTo(7_000);
        assertThat(paid.body().get("offer").get("code").get("redeemed").asBoolean()).isTrue();
        assertThat(credits(lena)).isEqualTo(before + 7_000);
        assertThat(lena.post(path, Map.of("code", first)).status()).isEqualTo(409);
        assertThat(credits(lena)).isEqualTo(before + 7_000);

        // Eine Woche später: Der alte gilt nicht mehr und steht auch auf Discord als abgelaufen da.
        db.sql("UPDATE weekly_codes SET created_at = now() - interval '11 days'").update();
        minute();
        assertThat(posts("wochencode")).hasSize(2);
        assertThat(posts("wochencode").get(0).toString()).contains("abgelaufen").doesNotContain("wochencode=");
        String second = shownCode(1);
        assertThat(second).isNotEqualTo(first);
        assertThat(player().post(path, Map.of("code", first)).body().get("message").asText()).contains("abgelaufen");
        ok(lena.post(path, Map.of("code", second)));
        assertThat(credits(lena)).isEqualTo(before + 14_000);

        assertThat(admin(Role.ADMIN).post(PATH + "/codes", null).status()).isEqualTo(403);
        JsonNode now = owner.post(PATH + "/codes", null).body();
        assertThat(posts("wochencode")).hasSize(3);
        assertThat(now.get("codes").get(1).get("uses").asLong()).isEqualTo(1);

        assertThat(posts("wochencode").get(2).toString()).doesNotContain("Nur mit Verknüpfung");
        life(l -> ((ObjectNode) l.get("weeklyCode")).put("linkedOnly", true));
        String third = shownCode(2);
        assertThat(offer(lena).get("code").get("locked").asBoolean()).isTrue();
        discord.mute = id("wochencode");
        minute();
        discord.mute = "";
        assertThat(posts("wochencode").get(2).toString()).as("abgelehnt, er versucht es wieder").doesNotContain("Nur mit Verknüpfung");
        minute();
        assertThat(posts("wochencode")).as("die Nachricht zum laufenden Code wird geändert, nicht neu gesendet").hasSize(3);
        assertThat(posts("wochencode").get(2).toString()).contains("Nur mit Verknüpfung", "7.000 Credits", third, "wochencode=");
        assertThat(lena.post(path, Map.of("code", third)).status()).isEqualTo(409);
        ok(linked(LENA).post(path, Map.of("code", third)));
        // Dasselbe Discord-Konto schaltet den Code nicht für ein zweites Spielkonto frei.
        db.sql("DELETE FROM discord_links").update();
        assertThat(linked(LENA).post(path, Map.of("code", third)).status()).isEqualTo(409);

        // Ohne den Kanal könnte niemand mehr nachlesen: Im neuen steht gleich ein neuer Code.
        discord.channels.remove(discord.channel("wochencode").get("id").asText());
        connect();
        minute();
        assertThat(owner.get(PATH + "/codes").body().get("hint").asText()).contains("Nur ergänzen");
        db.sql("DELETE FROM discord_objects WHERE key = 'channel:codes'").update();
        minute();
        assertThat(posts("wochencode")).hasSize(1);
        third = shownCode(0);
        life(l -> ((ObjectNode) l.get("weeklyCode")).put("on", false));
        assertThat(player().post(path, Map.of("code", third)).status()).isEqualTo(409);
        assertThat(offer(lena).has("code")).isFalse();
        assertThat(owner.post(PATH + "/codes", null).status()).isEqualTo(409);
    }

    /** Lehnt Discord die Nachricht ab, gilt weiter der alte Code. */
    @Test
    void aCodeCountsOnlyOnceItIsOnDiscord() throws Exception {
        connect();
        setup();
        life(l -> ((ObjectNode) l.get("weeklyCode")).put("on", true));
        minute();
        minute();
        String first = shownCode(0);
        discord.mute = id("wochencode");
        assertThat(owner.post(PATH + "/codes", null).status()).isEqualTo(409);
        // Ab Werk nimmt das Spiel ihn nur von verknüpften Konten an.
        Client stranger = player();
        assertThat(offer(stranger).get("code").get("locked").asBoolean()).isTrue();
        Response refused = stranger.post("/api/v1/discord/weekly-code", Map.of("code", first));
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body().get("message").asText()).contains("Verknüpfe zuerst");
        assertThat(offer(stranger).get("code").get("redeemed").asBoolean()).isFalse();
        Client lena = linked(LENA);
        assertThat(offer(lena).get("code").get("locked").asBoolean()).isFalse();
        ok(lena.post("/api/v1/discord/weekly-code", Map.of("code", first)));
        discord.mute = "";
        ok(owner.post(PATH + "/codes", null));
        assertThat(posts("wochencode")).hasSize(2);
        assertThat(db.sql("SELECT count(*) FROM weekly_codes").query(Long.class).single()).as("der gescheiterte ging noch einmal hinaus").isEqualTo(2);
    }

    @Test
    void theWeekIsHonouredOnce() {
        connect();
        setup();
        db.sql("INSERT INTO discord_members (discord_id, name, xp, week_xp) VALUES (1, 'Fleißig', 80, 70)").update();
        db.sql("DELETE FROM discord_posts WHERE kind = 'week'").update();
        db.sql("INSERT INTO discord_posts (kind, ref) VALUES ('week', '2020-1')").update();
        net.dv8tion.jda.api.entities.Guild guild = ((java.util.Optional<net.dv8tion.jda.api.entities.Guild>)
                ReflectionTestUtils.<java.util.Optional<net.dv8tion.jda.api.entities.Guild>>invokeMethod(bot, "guild")).orElseThrow();
        boolean early = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Berlin")).getDayOfWeek() == java.time.DayOfWeek.MONDAY;
        ReflectionTestUtils.invokeMethod(bot, "week", guild);
        ReflectionTestUtils.invokeMethod(bot, "week", guild);
        if (!early) {
            assertThat(posts("ruhmeshalle")).singleElement().satisfies(m -> assertThat(m.toString()).contains("Fleißig", "70 Punkte"));
            assertThat(db.sql("SELECT week_xp FROM discord_members").query(Long.class).single()).isZero();
        }
    }

    private Client link(Client client, String discordId) {
        links.link(client.id, Long.parseLong(discordId), "d" + discordId);
        ReflectionTestUtils.invokeMethod(bot, "linked", Long.parseLong(discordId));
        return client;
    }

    private String part(long alliance, String key) {
        return db.sql("SELECT discord_id::text FROM discord_alliance_parts WHERE alliance_id = :id AND key = :key").param("id", alliance).param("key", key)
                .query(String.class).optional().orElse(null);
    }

    private String shown(long alliance, String room) {
        String channel = part(alliance, room);
        return channel == null ? "" : discord.messages.getOrDefault(channel, List.of()).toString();
    }

    private void alliances(java.util.function.Consumer<ObjectNode> change) {
        ObjectNode options = state().get("options").deepCopy();
        change.accept((ObjectNode) options.get("alliances"));
        ok(owner.send("PUT", PATH + "/options", options, true));
    }

    /** Der Bereich entsteht mit der Gründung. Einer, den niemand sieht, weicht dem eines Verbunds mit Mitgliedern auf dem Server. */
    @Test
    void newAlliancesGetTheirAreaAtOnceAndEmptyOnesMakeRoom() throws Exception {
        connect();
        setup();
        long first = allianceOf(alliance(1).get(0));
        alliances(o -> o.put("atOnce", true).put("max", 1));
        eventually().until(() -> part(first, "voice") != null && shown(first, "rules").contains("noch keine Regeln"));
        assertThat(hidden(discord.channels.get(part(first, "chat")))).isTrue();

        Client leader = alliance(2).get(0);
        long second = allianceOf(leader);
        minute();
        assertThat(part(second, "category")).isNull();
        assertThat(owner.get(PATH + "/portal").body().get("alliances").toString()).contains("Die eingestellte Höchstzahl von 1 Bereichen ist erreicht");

        link(leader, LENA);
        minute();
        assertThat(part(first, "category")).as("gerade erst leer").isNotNull();
        db.sql("UPDATE discord_alliances SET empty_since = now() - interval '2 hours' WHERE alliance_id = :id").param("id", first).update();
        minute();
        eventually().until(() -> part(second, "voice") != null && discord.memberRoles.getOrDefault(LENA, List.of()).contains(part(second, "role")));
        assertThat(part(first, "category")).isNull();
    }

    @Test
    void everyAllianceGetsItsOwnHiddenArea() throws Exception {
        connect();
        setup();
        List<Client> group = alliance(3);
        Client leader = group.get(0);
        long alliance = allianceOf(leader);
        ok(put(leader, "/api/v1/alliance/profile", Map.of("name", "Nordwache *9*", "tag", tag(), "description", "Test", "rules", "Seid nett", "motto", "Immer da",
                "color", "#112233")));
        ok(put(leader, "/api/v1/alliance/notice", Map.of("text", "Übung am Freitag")));
        link(leader, LENA);
        link(group.get(1), MOD);
        eventually().until(() -> shown(alliance, "overview").contains("Laufende Lehrgänge") && shown(alliance, "rules").contains("Seid nett")
                && shown(alliance, "news").contains("Übung am Freitag"));

        String role = part(alliance, "role");
        eventually().until(() -> discord.memberRoles.getOrDefault(LENA, List.of()).contains(role) && discord.memberRoles.getOrDefault(MOD, List.of()).contains(role));
        assertThat(discord.roles.get(role).get("permissions").asLong()).isZero();
        for (String key : List.of("category", "rules", "news", "chat", "overview", "missions", "board", "requests", "voice")) {
            assertThat(hidden(discord.channels.get(part(alliance, key)))).as(key).isTrue();
        }
        // Bewerbungen sieht nur, wer sie bearbeiten darf.
        assertThat(allowed(part(alliance, "requests"), LENA)).isTrue();
        assertThat(allowed(part(alliance, "requests"), MOD)).isFalse();
        assertThat(discord.channels.get(part(alliance, "requests")).get("permission_overwrites").toString()).doesNotContain(role);
        assertThat(shown(alliance, "overview")).contains("Mitglieder (3)", "Leitung", "<@" + LENA + ">", "Kasse");
        assertThat(leader.get("/api/v1/discord").body().get("alliance").asText()).endsWith("/" + part(alliance, "chat"));
        assertThat(group.get(2).get("/api/v1/discord").body().get("alliance").asText()).isEmpty();
        assertThat(owner.get(PATH + "/portal").body().get("alliances").toString()).contains("Nordwache", "\"linked\":2", "\"present\":2");

        int channels = discord.channels.size();
        minute();
        assertThat(discord.channels).hasSize(channels);

        // Neue Mitteilung, neue Nachricht mit Erwähnung.
        db.sql("UPDATE discord_alliance_parts SET changed_at = now() - interval '1 hour' WHERE key = 'news:last'").update();
        ok(put(leader, "/api/v1/alliance/notice", Map.of("text", "Doch am Samstag")));
        eventually().until(() -> shown(alliance, "news").contains("Doch am Samstag"));
        assertThat(discord.messages.get(part(alliance, "news"))).hasSize(2);
        assertThat(shown(alliance, "news")).contains("<@&" + role + ">");

        // Von Hand gelöscht kommt der Kanal samt Inhalt wieder.
        String rules = part(alliance, "rules");
        discord.removeChannel(rules);
        eventually().until(() -> !rules.equals(part(alliance, "rules")));
        minute();
        assertThat(shown(alliance, "rules")).contains("Seid nett");

        // Wer geht, verliert Rolle und Zugang.
        ok(delete(group.get(1), "/api/v1/alliance/members/" + group.get(1).id));
        eventually().until(() -> !discord.memberRoles.get(MOD).contains(role));

        alliances(o -> o.put("on", false));
        eventually().until(() -> !discord.roles.containsKey(role) && discord.channels.values().stream().noneMatch(c -> c.get("name").asText().contains("verbundschat")));
        assertThat(db.sql("SELECT count(*) FROM discord_alliances").query(Long.class).single()).isZero();
    }

    @Test
    void allianceRanksGetTheirOwnSectionOfRoles() throws Exception {
        connect();
        setup();
        List<Client> group = alliance(2);
        Client leader = group.get(0);
        long alliance = allianceOf(leader);
        link(leader, LENA);
        link(group.get(1), MOD);
        eventually().until(() -> ranked(LENA).size() == 1 && ranked(MOD).size() == 1);
        assertThat(ranked(LENA)).isNotEqualTo(ranked(MOD));

        // Unter den Teamrollen und unter eigener Überschrift.
        String rank = roleOf(LENA);
        String area = part(alliance, "role");
        // Gleich nach dem Einrichten sortiert der Bot noch die Teamränge, der nächste Takt bringt alles in die Reihe.
        minute();
        eventually().until(() -> {
            int head = position("sep:allyranks");
            int areas = position("sep:alliances");
            int levels = position("sep:levels");
            int own = discord.roles.get(rank).get("position").asInt();
            int ally = discord.roles.get(area).get("position").asInt();
            return levels < own && own < head && head < ally && ally < areas && areas < position("team:SUPPORT");
        });
        assertThat(discord.roles.get(rank).get("permissions").asLong()).isZero();
        eventually().until(() -> discord.memberRoles.get(LENA).contains(object("sep:allyranks")));

        // Befördert, umbenannt und wieder ausgetreten.
        long top = db.sql("SELECT id FROM alliance_ranks WHERE alliance_id = :id AND kind = 'CUSTOM' ORDER BY position LIMIT 1").param("id", alliance)
                .query(Long.class).single();
        db.sql("UPDATE alliance_ranks SET name = 'Zugführung' WHERE id = :id").param("id", top).update();
        db.sql("UPDATE alliance_members SET rank_id = :rank WHERE user_id = :id").param("rank", top).param("id", group.get(1).id).update();
        minute();
        eventually().until(() -> ranked(MOD).equals(List.of("🔰 Zugführung")));
        String kept = roleOf(MOD);
        db.sql("UPDATE alliance_ranks SET name = 'Wachleitung' WHERE id = :id").param("id", top).update();
        minute();
        eventually().until(() -> ranked(MOD).equals(List.of("🔰 Wachleitung"))
                && discord.roles.values().stream().noneMatch(r -> r.get("name").asText().contains("Zugführung")));
        // Beim Umbenennen bleibt die Rolle dieselbe. Von Hand genommen oder dazugegeben gleicht der Bot sie aus.
        assertThat(roleOf(MOD)).isEqualTo(kept);
        discord.setRoles(MOD, discord.memberRoles.get(MOD).stream().filter(r -> !r.equals(kept)).toList());
        eventually().until(() -> roleOf(MOD).equals(kept));
        discord.setRoles(MOD, java.util.stream.Stream.concat(discord.memberRoles.get(MOD).stream(), java.util.stream.Stream.of(rank)).toList());
        eventually().until(() -> ranked(MOD).equals(List.of("🔰 Wachleitung")));
        ok(delete(leader, "/api/v1/alliance/members/" + group.get(1).id));
        eventually().until(() -> ranked(MOD).isEmpty() && discord.roles.values().stream().noneMatch(r -> r.get("name").asText().contains("Wachleitung")));
        eventually().until(() -> !discord.memberRoles.get(MOD).contains(object("sep:allyranks")));

        // Eine von Hand gelöschte Rolle kommt wieder.
        discord.removeRole(rank);
        minute();
        eventually().until(() -> ranked(LENA).size() == 1 && !rank.equals(roleOf(LENA)));
    }

    /** Zwei Verbünde teilen sich die Rolle eines gleichnamigen Rangs. Löst sich einer auf, geben seine Leute sie ab. */
    @Test
    void aDissolvedAllianceTakesTheRanksBack() throws Exception {
        connect();
        setup();
        Client first = alliance(2).get(0);
        Client second = alliance(2).get(0);
        link(first, LENA);
        link(second, MOD);
        eventually().until(() -> ranked(LENA).size() == 1 && ranked(LENA).equals(ranked(MOD)));
        db.sql("DELETE FROM alliances WHERE id = :id").param("id", allianceOf(first)).update();
        minute();
        eventually().until(() -> ranked(LENA).isEmpty() && !discord.memberRoles.get(LENA).contains(object("sep:allyranks")));
        assertThat(ranked(MOD)).hasSize(1);
    }

    private List<String> ranked(String member) {
        return discord.memberRoles.getOrDefault(member, List.of()).stream().map(r -> discord.roles.get(r)).filter(java.util.Objects::nonNull)
                .map(r -> r.get("name").asText()).filter(n -> n.startsWith("🔰")).toList();
    }

    private String roleOf(String member) {
        return discord.memberRoles.get(member).stream().filter(r -> discord.roles.containsKey(r) && discord.roles.get(r).get("name").asText().startsWith("🔰"))
                .findFirst().orElse("");
    }

    private int position(String key) {
        return discord.roles.get(object(key)).get("position").asInt();
    }

    private String object(String key) {
        return db.sql("SELECT discord_id FROM discord_objects WHERE key = :key").param("key", key).query(String.class).single();
    }

    @Test
    void theAllianceChatRunsBothWays() throws Exception {
        connect();
        setup();
        List<Client> group = alliance(2);
        Client leader = group.get(0);
        Client member = group.get(1);
        long alliance = allianceOf(leader);
        ok(leader.post("/api/v1/chat", Map.of("text", "Steht schon länger da")));
        link(leader, LENA);
        eventually().until(() -> shown(alliance, "chat").contains("Schreiben"));
        String chat = part(alliance, "chat");

        ok(member.post("/api/v1/chat", Map.of("text", "Hallo @everyone")));
        ok(member.post("/api/v1/chat", Map.of("text", "Nur für dich", "recipientId", leader.id)));
        eventually().until(() -> shown(alliance, "chat").contains("Hallo @everyone"));
        assertThat(shown(alliance, "chat")).contains(member.name).doesNotContain("Nur für dich", "Steht schon länger da");
        assertThat(discord.calls).filteredOn(c -> c.body().contains("Hallo @everyone")).allMatch(c -> c.body().contains("\"parse\":[]"));

        String message = discord.write(chat, LENA, "Moin aus Discord");
        eventually().until(() -> state(member).get("chat").toString().contains("Moin aus Discord"));
        JsonNode last = state(member).get("chat");
        assertThat(last.toString()).contains("\"fromDiscord\":true");
        minute();
        assertThat(discord.messages.get(chat)).filteredOn(m -> m.toString().contains("Moin aus Discord")).hasSize(1);
        discord.erase(chat, message);
        eventually().until(() -> !state(member).get("chat").toString().contains("Moin aus Discord"));

        // Im Spiel gelöscht, dann auch auf Discord.
        long id = db.sql("SELECT id FROM chat_messages WHERE alliance_id = :id AND text = 'Hallo @everyone'").param("id", alliance).query(Long.class).single();
        ok(delete(leader, "/api/v1/chat/" + id));
        eventually().until(() -> !shown(alliance, "chat").contains("Hallo @everyone"));

        // Wer nicht dazugehört, schreibt nicht mit.
        discord.write(chat, MOD, "Fremder Text");
        eventually().until(() -> shown(alliance, "chat").contains("Nicht im Spiel angekommen"));
        assertThat(db.sql("SELECT count(*) FROM chat_messages WHERE text = 'Fremder Text'").query(Long.class).single()).isZero();

        discord.interact(5, LENA, List.of(), chat, "{\"custom_id\": \"ally:text\", \"components\": [{\"type\": 18, \"id\": 1, "
                + "\"component\": {\"type\": 4, \"id\": 2, \"custom_id\": \"text\", \"value\": \"Aus dem Formular\"}}]}");
        eventually().until(() -> shown(alliance, "chat").contains("Aus dem Formular"));

        // Ohne Verbindung geschrieben, danach nachgeholt.
        discord.offline = true;
        discord.write(chat, LENA, "Währenddessen");
        discord.offline = false;
        reconnect();
        eventually().until(() -> state(member).get("chat").toString().contains("Währenddessen"));

        // Kommt nach einer Lücke zuerst eine neue Nachricht an, gehen die älteren trotzdem nicht verloren.
        discord.offline = true;
        discord.write(chat, LENA, "In der Lücke");
        discord.offline = false;
        ReflectionTestUtils.invokeMethod(ReflectionTestUtils.getField(bot, "allianceChat"), "lost");
        discord.write(chat, LENA, "Gleich danach");
        eventually().until(() -> state(member).get("chat").toString().contains("Gleich danach"));
        minute();
        eventually().until(() -> state(member).get("chat").toString().contains("In der Lücke"));
        assertThat(db.sql("SELECT count(*) FROM chat_messages WHERE text = 'Gleich danach'").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void theAllianceRoleFollowsTheLinkedAccount() throws Exception {
        connect();
        setup();
        Client first = alliance(2).get(0);
        Client second = alliance(2).get(0);
        long one = allianceOf(first);
        long two = allianceOf(second);
        link(first, LENA);
        link(second, MOD);
        eventually().until(() -> part(one, "role") != null && part(two, "role") != null && discord.memberRoles.getOrDefault(LENA, List.of())
                .contains(part(one, "role")));

        // Dasselbe Discord-Konto mit einem anderen Spielkonto: nur noch die Rolle des neuen Verbunds.
        db.sql("DELETE FROM discord_links WHERE discord_id IN (:lena, :mod)").param("lena", Long.parseLong(LENA)).param("mod", Long.parseLong(MOD)).update();
        link(second, LENA);
        eventually().until(() -> discord.memberRoles.get(LENA).contains(part(two, "role")) && !discord.memberRoles.get(LENA).contains(part(one, "role")));

        // Von Hand genommen, während der Bot weg war.
        String role = part(two, "role");
        reconnectWithout(LENA, role);
        eventually().until(() -> discord.memberRoles.get(LENA).contains(role));
    }

    private void reconnectWithout(String member, String role) throws Exception {
        discord.memberRoles.put(member, new java.util.ArrayList<>(discord.memberRoles.get(member).stream().filter(r -> !r.equals(role)).toList()));
        reconnect();
    }

    @Test
    void datesAndPollsAreAnsweredOnDiscord() throws Exception {
        connect();
        setup();
        List<Client> group = alliance(2);
        Client leader = group.get(0);
        long alliance = allianceOf(leader);
        link(leader, LENA);
        eventually().until(() -> part(alliance, "board") != null);
        String path = "/api/v1/alliance/board";
        Response date = leader.post(path + "/dates", Map.of("title", "Gemeinsame Übung", "text", "", "startsAt", java.time.Instant.now().plusSeconds(7200).toString(), "minutes", 60));
        ok(date);
        long id = date.body().at("/dates/0/id").asLong();
        eventually().until(() -> shown(alliance, "board").contains("Gemeinsame Übung"));
        click(MOD, List.of(), part(alliance, "board"), "ally:date:" + id + ":YES");
        expectReply("Das kannst du in diesem Verbund nicht");
        click(LENA, List.of(), part(alliance, "board"), "ally:date:" + id + ":YES");
        expectReply("du bist dabei");
        assertThat(leader.get(path).body().at("/dates/0/mine").asText()).isEqualTo("YES");
        eventually().until(() -> shown(alliance, "board").contains("Dabei (1)"));

        List<String> options = java.util.stream.IntStream.rangeClosed(1, 7).mapToObj(n -> "Tag " + n).toList();
        Response poll = leader.post(path + "/polls", Map.of("question", "Welcher Tag?", "options", options, "multiple", true, "hours", 24));
        ok(poll);
        long vote = poll.body().at("/polls/0/id").asLong();
        eventually().until(() -> shown(alliance, "board").contains("Welcher Tag?"));
        click(LENA, List.of(), part(alliance, "board"), "ally:vote:" + vote + ":6");
        expectReply("Deine Stimme ist gezählt");
        assertThat(leader.get(path).body().at("/polls/0/options/6/votes").asInt()).isEqualTo(1);
        ok(leader.send("DELETE", path + "/dates/" + id, null, true));
        eventually().until(() -> !shown(alliance, "board").contains("Gemeinsame Übung"));
    }

    @Test
    void applicationsAndMissionsShowUpInTheArea() throws Exception {
        connect();
        setup();
        List<Client> group = alliance(2);
        Client leader = group.get(0);
        long alliance = allianceOf(leader);
        link(leader, LENA);
        link(group.get(1), MOD);
        eventually().until(() -> part(alliance, "requests") != null && allowed(part(alliance, "requests"), LENA));
        Client applicant = settled();
        ok(apply(applicant, alliance));
        eventually().until(() -> shown(alliance, "requests").contains(applicant.name));
        click(MOD, List.of(), part(alliance, "requests"), "ally:yes:" + applicant.id);
        expectReply("Das kannst du in diesem Verbund nicht");
        click(LENA, List.of(), part(alliance, "requests"), "ally:yes:" + applicant.id);
        expectReply("willkommen im Verbund");
        assertThat(allianceOf(applicant)).isEqualTo(alliance);
        eventually().until(() -> !shown(alliance, "requests").contains(applicant.name));

        long mission = mission(leader, THREE_LF, 60, 1000, List.of(), List.of());
        ok(leader.post("/api/v1/missions/" + mission + "/share", null));
        java.util.function.Supplier<String> list = () -> {
            // Als läge die letzte Änderung schon länger zurück.
            db.sql("UPDATE discord_alliance_parts SET changed_at = now() - interval '1 minute' WHERE key = 'missions:list'").update();
            minute();
            return shown(alliance, "missions");
        };
        eventually().until(() -> list.get().contains("Offen (1)"));
        String message = part(alliance, "missions:list");
        assertThat(shown(alliance, "missions")).contains("In Bearbeitung (0)", leader.name, "seit <t:");
        long car = vehicle(leader, station(leader));
        db.sql("UPDATE vehicles SET status = 3, current_mission_id = :mission WHERE id = :id").param("mission", mission).param("id", car).update();
        eventually().until(() -> list.get().contains("In Bearbeitung (1)"));
        assertThat(shown(alliance, "missions")).contains("Offen (0)", "1 auf Anfahrt");
        db.sql("UPDATE vehicles SET status = 2, current_mission_id = NULL WHERE id = :id").param("id", car).update();
        db.sql("UPDATE missions SET state = 'DONE', finished_at = now() WHERE id = :id").param("id", mission).update();
        eventually().until(() -> list.get().contains("In Bearbeitung (0)"));
        assertThat(shown(alliance, "missions")).contains("Offen (0)").doesNotContain("auf Anfahrt");
        assertThat(part(alliance, "missions:list")).as("immer dieselbe Nachricht").isEqualTo(message);

        // Aufgelöst, dann verschwindet alles.
        String role = part(alliance, "role");
        db.sql("DELETE FROM alliances WHERE id = :id").param("id", alliance).update();
        minute();
        eventually().until(() -> !discord.roles.containsKey(role));
        assertThat(db.sql("SELECT count(*) FROM discord_alliances").query(Long.class).single()).isZero();
    }

    @Test
    void theAiWritesANewQuizQuestionEveryDay() throws Exception {
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        com.sun.net.httpserver.HttpServer provider = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", exchange -> {
            String text = mapper.readTree(exchange.getRequestBody()).at("/messages/1/content").asText();
            // Zuerst eine Frage, die es schon gab, danach eine neue.
            Map<String, Object> answer = !text.startsWith("Thema") ? Map.of("answer", "Stativ")
                    : asked.incrementAndGet() == 1 ? Map.of("question", "Welche Nummer hat der Notruf in Europa?", "correct", "112", "wrong", List.of("911", "999"))
                    : Map.of("question", "Worauf steht ein Lichtmast ohne Fahrzeug?", "correct", "Stativ", "wrong", List.of("Leiter", "Kiste"));
            byte[] body = mapper.writeValueAsBytes(Map.of("choices", List.of(Map.of("finish_reason", "stop", "message",
                    Map.of("content", mapper.writeValueAsString(answer))))));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        provider.start();
        try {
            connect();
            setup();
            life(l -> ((ObjectNode) l.get("quiz")).put("hour", 0));
            idle();
            db.sql("DELETE FROM discord_quiz").update();
            db.sql("INSERT INTO discord_quiz (channel_id, question, answers_json, correct, posted_at, closed_at) VALUES "
                    + "(1, 'Welche Nummer hat der Notruf in Europa', '[\"112\",\"911\"]', 0, now() - interval '3 days', now())").update();
            discord.messages.remove(id("quiz"));
            ai.save("test-schluessel-1234567890", "modell", "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1");
            eventually().until(() -> {
                minute();
                return posts("quiz").toString().contains("Lichtmast");
            });
            assertThat(asked.get()).isEqualTo(2);
            assertThat(posts("quiz")).hasSize(1);
        } finally {
            db.sql("DELETE FROM ai_settings").update();
            ReflectionTestUtils.invokeMethod(ReflectionTestUtils.getField(ai, "cache"), "forget");
            provider.stop(0);
        }
    }

    /** Ein Anbieter, der sich merkt, was er gefragt wird. */
    private com.sun.net.httpserver.HttpServer provider(List<String> asked, java.util.function.Function<String, Map<String, Object>> reply) throws Exception {
        com.sun.net.httpserver.HttpServer provider = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", exchange -> {
            String text = mapper.readTree(exchange.getRequestBody()).at("/messages/1/content").asText();
            // Im Hintergrund fragt das Spiel dieselbe KI nach neuen Funksprüchen und Quizfragen, das zählt hier nicht mit.
            boolean background = text.contains("\"anlass\"") || text.startsWith("Thema: ");
            if (!background) {
                asked.add(text);
            }
            Map<String, Object> answer = background ? null : reply.apply(text.substring(text.indexOf("FRAGE\n") + 6));
            byte[] body = answer == null ? new byte[] {'{', '}'} : mapper.writeValueAsBytes(Map.of("choices", List.of(Map.of("finish_reason", "stop", "message",
                    Map.of("content", mapper.writeValueAsString(answer))))));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(answer == null ? 500 : 200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        provider.start();
        ai.save("test-schluessel-1234567890", "modell", "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1");
        return provider;
    }

    private void withoutAi(com.sun.net.httpserver.HttpServer provider) {
        db.sql("DELETE FROM ai_settings").update();
        ReflectionTestUtils.invokeMethod(ReflectionTestUtils.getField(ai, "cache"), "forget");
        provider.stop(0);
    }

    @Test
    void theAiAnswersQuestionsWithWhatTheGameKnows() throws Exception {
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        var provider = provider(asked, q -> q.contains("kaputt") ? null : q.contains("Kaffee") ? Map.of("answer", "Das weiß ich nicht. https://boese.example/x", "sure", false)
                : Map.of("answer", "Nach zwölf Stunden verschwinden sie.", "sure", true));
        try {
            connect();
            setup();
            String channel = id("frag-die-ki");
            minute();
            assertThat(posts("frag-die-ki").toString()).contains("ask:new").contains("90 Tage");
            // Das Recht zu schreiben steht nur noch bei den Verboten.
            assertThat(discord.channel("frag-die-ki").get("permission_overwrites")).anySatisfy(o -> {
                assertThat(o.get("id").asText()).isEqualTo(FakeDiscord.GUILD);
                assertThat(o.get("deny").asLong() & 2048).isEqualTo(2048);
                assertThat(o.get("allow").asLong() & 2048).isZero();
            });

            // Was trotzdem jemand schreibt, beantwortet die KI nicht.
            discord.write(channel, LENA, "Hört mich wer?");
            ask(channel, "Löschen sich Einsätze alleine wieder?");
            eventually().until(() -> posts("frag-die-ki").toString().contains("Nach zwölf Stunden"));
            assertThat(asked).hasSize(1);
            assertThat(asked.get(0)).contains("# Handbuch").contains("Löschen sich Einsätze von selbst").contains("48 Stunden").doesNotContain("Lena");
            ObjectNode sent = posts("frag-die-ki").get(posts("frag-die-ki").size() - 1);
            assertThat(sent.toString()).contains("ask:yes:").doesNotContain("ticket:open:");
            long first = db.sql("SELECT max(id) FROM discord_questions").query(Long.class).single();
            click(MOD, List.of(), channel, "ask:no:" + first);
            expectReply("Bewerten kann nur");
            click(LENA, List.of(), channel, "ask:no:" + first);
            expectReply("sieht sich die Antwort an");

            // Unsicher: ohne Link, dafür mit dem Weg zum Team. Die Rückfrage kennt die vorige.
            ask(channel, "Und Kaffee?");
            eventually().until(() -> posts("frag-die-ki").toString().contains("Das weiß ich nicht"));
            assertThat(asked.get(1)).contains("VERLAUF").contains("Nach zwölf Stunden");
            assertThat(posts("frag-die-ki").toString()).contains("ticket:open:").doesNotContain("boese.example");

            ask(channel, "Ist das Spiel kaputt?");
            eventually().until(() -> posts("frag-die-ki").toString().contains("gerade nicht antworten"));

            JsonNode list = owner.get(PATH + "/questions").body();
            assertThat(list).hasSize(3);
            assertThat(list.get(0).has("answer")).isFalse();
            assertThat(db.sql("SELECT count(*) FROM discord_questions WHERE counts").query(Integer.class).single()).as("Störungen zählen nicht").isEqualTo(2);
            assertThat(list.get(1).get("sure").asBoolean()).isFalse();
            assertThat(list.get(2).get("helpful").asBoolean()).isFalse();
            assertThat(delete(owner, PATH + "/questions/" + first).body()).hasSize(2);
            assertThat(delete(owner, PATH + "/questions/" + first).status()).isEqualTo(404);

            JsonNode trial = owner.post(PATH + "/questions/trial", Map.of("question", "Was kostet ein ELW 2?")).body();
            assertThat(trial.get("sources").toString()).contains("ELW 2");
            assertThat(owner.get(PATH + "/questions").body()).hasSize(2);
        } finally {
            withoutAi(provider);
        }
    }

    @Test
    void theAiHelpsInTicketsUntilTheTeamTakesOver() throws Exception {
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        var provider = provider(asked, q -> q.contains("geht wieder") ? Map.of("answer", "Schön, ich schließe das Ticket.", "solved", true)
                : Map.of("answer", "Lade die Seite einmal neu.", "solved", false));
        try {
            connect();
            setup();
            // Ohne verknüpftes Konto gibt es das Ticket nur auf Discord.
            openTicket("Karte leer");
            expectReply("Dein Ticket ist offen");
            String first = state().get("tickets").get(0).get("channelId").asText();
            eventually().until(() -> discord.messages.get(first).toString().contains("Lade die Seite einmal neu"));
            assertThat(asked.get(0)).contains("Betreff: Karte leer", "Es geht nicht").doesNotContain("Lena");
            assertThat(discord.messages.get(first).toString()).contains("KI-Hilfe", "kann sich irren");
            discord.write(first, LENA, "Danke, es geht wieder!");
            eventually().until(() -> !discord.channels.containsKey(first));
            assertThat(asked.get(1)).contains("Du: Lade die Seite einmal neu.", "Spieler: Danke, es geht wieder!");

            openTicket("Noch etwas");
            eventually().until(() -> state().get("tickets").size() == 1);
            String second = state().get("tickets").get(0).get("channelId").asText();
            eventually().until(() -> discord.messages.get(second).toString().contains("Lade die Seite einmal neu"));
            click(MOD, List.of(roleId("Moderator")), second, "ticket:claim");
            expectReply("übernommen");
            discord.write(second, LENA, "Es geht wieder nicht");
            Thread.sleep(4000);
            assertThat(asked).hasSize(3);
        } finally {
            withoutAi(provider);
        }
    }

    /** Fragen gehen nur über den Knopf. */
    private void ask(String channel, String question) throws Exception {
        click(LENA, List.of(), channel, "ask:new");
        discord.interact(5, LENA, List.of(), channel, "{\"custom_id\": \"ask:text\", \"components\": [{\"type\": 18, \"id\": 1, \"component\": "
                + "{\"type\": 4, \"id\": 2, \"custom_id\": \"text\", \"value\": \"" + question + "\"}}]}");
    }

    /** Nur die Nachricht mit dem Knopf bleibt. */
    @Test
    void oldQuestionsDisappearButTheButtonStays() throws Exception {
        connect();
        setup();
        String channel = id("frag-die-ki");
        minute();
        String intro = posts("frag-die-ki").get(0).get("id").asText();
        for (String text : List.of("Eine alte Frage", "Noch eine", "Ganz frisch")) {
            discord.write(channel, LENA, text);
        }
        // In der Kennung steckt der Zeitpunkt. Diese hier liegen im Jahr 2015.
        discord.messages.get(channel).get(1).put("id", "1001");
        discord.messages.get(channel).get(2).put("id", "1002");
        life(l -> ((ObjectNode) l.get("questions")).put("hours", 0));
        ReflectionTestUtils.setField(questions, "swept", java.time.Instant.EPOCH);
        minute();
        assertThat(posts("frag-die-ki")).hasSize(4);
        life(l -> ((ObjectNode) l.get("questions")).put("hours", 5));
        eventually().until(() -> {
            minute();
            return posts("frag-die-ki").size() == 2;
        });
        assertThat(posts("frag-die-ki").get(0).get("id").asText()).isEqualTo(intro);
        assertThat(posts("frag-die-ki").toString()).contains("nach 5 Stunden", "Ganz frisch");
    }

    @Test
    void questionsHaveALimitAndCanStayPrivate() throws Exception {
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        var provider = provider(asked, q -> Map.of("answer", "Antwort auf " + q, "sure", true));
        try {
            connect();
            setup();
            life(l -> ((ObjectNode) l.get("questions")).put("perHour", 2).putArray("notes").add("Freitags ist Bastelabend im Funkkreis."));
            String channel = id("frag-die-ki");
            command(LENA, List.of(), "frage", "{\"name\": \"text\", \"type\": 3, \"value\": \"Wann ist Bastelabend?\"}");
            expectReply("Antwort auf Wann ist Bastelabend?");
            assertThat(asked.get(0)).contains("# Hinweise des Teams").contains("Freitags ist Bastelabend");
            assertThat(posts("frag-die-ki").toString()).doesNotContain("Antwort auf");

            ask(channel, "Was ist ein RTW?");
            eventually().until(() -> posts("frag-die-ki").toString().contains("Antwort auf Was ist ein RTW?"));
            assertThat(posts("frag-die-ki").toString()).contains("fragt:");

            // Auch wenn aus der Antwort nichts wurde: Die KI hat gearbeitet, also zählt die Frage.
            db.sql("UPDATE discord_questions SET answer = NULL, created_at = now() - interval '10 minutes'").update();
            ask(channel, "Und noch eine Frage?");
            expectReply("schon 2 Fragen");
            assertThat(asked).hasSize(2);

            life(l -> ((ObjectNode) l.get("questions")).put("on", false));
            command(MOD, List.of(), "frage", "{\"name\": \"text\", \"type\": 3, \"value\": \"Was ist ein RTW?\"}");
            expectReply("zurzeit abgeschaltet");
        } finally {
            withoutAi(provider);
        }
    }

    @Autowired
    de.leitstellelive.recruiting.AiSettings ai;

    @Autowired
    de.leitstellelive.discord.DiscordQuestions questions;
}
