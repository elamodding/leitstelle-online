package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.discord.DiscordBot;
import de.leitstellelive.it.FakeDiscord.Call;
import de.leitstellelive.users.Role;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.util.ReflectionTestUtils;

class DiscordTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/discord";
    private static final String LENA = "310000000000000001";
    private static final String MOD = "320000000000000001";

    @Value("${app.discord-url}")
    String url;
    @Value("${app.discord-gateway}")
    String gateway;
    @Autowired
    DiscordBot bot;
    private FakeDiscord discord;
    private Client owner;

    @BeforeEach
    void start() throws Exception {
        clearAll();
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
            clearAll();
        }
    }

    private void clearAll() {
        for (String table : List.of("discord_settings", "discord_objects", "discord_tickets", "discord_posts")) {
            db.sql("DELETE FROM " + table).update();
        }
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
    }

    private void setup() {
        build(false);
        assertThat(state().get("bot").get("progress").toString()).endsWith("\"Fertig.\"]");
    }

    private void rebuild() {
        build(true);
        assertThat(state().get("bot").get("progress").toString()).endsWith("\"Fertig.\"]");
    }

    private void build(boolean reset) {
        ok(owner.post(PATH + "/setup", Map.of("reset", reset, "server", FakeDiscord.GUILD)));
        eventually().pollInterval(Duration.ofMillis(400)).until(() -> !state().get("bot").get("running").asBoolean());
    }

    private String refusedRebuild() {
        build(true);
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

        assertThat(discord.role("Leitung")).isNotNull();
        assertThat(discord.role("THW").get("permissions").asLong()).isZero();
        assertThat(discord.channel("willkommen")).isNotNull();
        assertThat(discord.channel("allgemein")).isNotNull();
        assertThat(hidden(discord.channel("ticket-protokoll"))).isTrue();
        assertThat(hidden(discord.channel("team-chat"))).isTrue();
        assertThat(hidden(discord.channel("allgemein"))).isFalse();
        int channels = discord.channels.size();
        int roles = discord.roles.size();
        long messages = discord.messages.values().stream().mapToLong(List::size).sum();

        setup();

        assertThat(discord.channels).hasSize(channels);
        assertThat(discord.roles).hasSize(roles);
        assertThat(discord.messages.values().stream().mapToLong(List::size).sum()).isEqualTo(messages);
    }

    @Test
    void aTicketRunsFromOpeningToTheTranscript() throws Exception {
        connect();
        setup();
        String panel = discord.channel("ticket-eröffnen").get("id").asText();
        String mod = discord.role("Moderation").get("id").asText();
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

    @Test
    void membersPickOnlyHarmlessRoles() throws Exception {
        connect();
        setup();
        String panel = discord.channel("rollen").get("id").asText();
        click(LENA, List.of(), panel, "role:THW");
        eventually().until(() -> discord.calls.stream().anyMatch(c -> c.method().equals("PUT")
                && c.path().endsWith("/members/" + LENA + "/roles/" + discord.role("THW").get("id").asText())));
        discord.calls.clear();
        click(LENA, List.of(), panel, "role:Leitung");
        expectReply("steht nicht mehr zur Wahl");
        assertThat(discord.calls).noneMatch(c -> c.method().equals("PUT"));
    }

    @Test
    void newsAndVersionsArePostedOnce() {
        connect();
        setup();
        db.sql("INSERT INTO discord_posts (kind, ref) VALUES ('release', '0.0.1')").update();
        db.sql("INSERT INTO news (title, text, author, published_at) VALUES ('Früher', 'Alt', 'Team', now() - interval '1 day'), "
                + "('Wartung am Abend', 'Um 22 Uhr', 'Team', now())").update();
        try {
            ReflectionTestUtils.invokeMethod(bot, "post");
            ReflectionTestUtils.invokeMethod(bot, "post");
        } finally {
            db.sql("DELETE FROM news WHERE title IN ('Früher', 'Wartung am Abend')").update();
        }

        assertThat(posts("ankündigungen")).singleElement().satisfies(m -> assertThat(m.toString()).contains("Wartung am Abend"));
        assertThat(posts("updates")).singleElement().satisfies(m -> assertThat(m.toString()).contains("ist da"));
    }

    private List<ObjectNode> posts(String channel) {
        return discord.messages.getOrDefault(discord.channel(channel).get("id").asText(), List.of());
    }

    @Test
    void setupStopsWithoutPermissionsBeforeCreatingAnything() {
        discord.botPermissions = 1024;
        connect();
        build(false);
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
        discord.roles.put("260000000000000002", foreignRole("260000000000000002", "Leitung"));
        discord.roles.put("260000000000000003", foreignRole("260000000000000003", "Anderer Bot").put("managed", true));
        foreignChannel("270000000000000001", "alter-kanal");
        foreignChannel("270000000000000002", "🚨 Leitstelle").put("type", 4);
        connect();
        rebuild();

        assertThat(discord.channels).doesNotContainKeys("270000000000000001", "270000000000000002");
        assertThat(discord.roles).doesNotContainKeys("260000000000000001", "260000000000000002").containsKey("260000000000000003");
        String lead = discord.role("Leitung").get("id").asText();
        assertThat(discord.calls).anyMatch(c -> c.method().equals("PUT")
                && c.path().endsWith("/members/" + FakeDiscord.OWNER + "/roles/" + lead));
        assertThat(discord.calls).filteredOn(c -> c.method().equals("PATCH")
                && c.path().endsWith("/roles/" + FakeDiscord.GUILD)).singleElement()
                .satisfies(c -> assertThat(mapper.readTree(c.body()).get("permissions").asLong() & 1024).isNotZero());
        int channels = discord.channels.size();
        openTicket("Geht verloren");
        expectReply("Dein Ticket ist offen");

        rebuild();

        assertThat(discord.channels).hasSize(channels);
        assertThat(state().get("tickets")).isEmpty();
        assertThat(discord.role("Leitung").get("id").asText()).isNotEqualTo(lead);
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
        discord.roles.put("260000000000000001", foreignRole("260000000000000001", "Chef").put("position", 95));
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
        assertThat(owner.post(PATH + "/setup", Map.of("reset", true)).status()).isEqualTo(409);
        assertThat(owner.post(PATH + "/setup", Map.of("reset", true, "server", "210000000000000001")).status()).isEqualTo(409);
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
        discord.messages.values().stream().flatMap(List::stream).forEach(m -> {
            assertThat(m.get("content").asText()).isEmpty();
            assertThat(m.get("embeds")).hasSize(1);
        });
        JsonNode welcome = posts("willkommen").get(0).get("embeds").get(0);
        assertThat(welcome.get("title").asText()).isEqualTo("🚨 Willkommen in der Leitstelle!");
        assertThat(welcome.get("color").asInt()).isEqualTo(0xE3141B);

        // Ein früherer Text ohne Embed wird ersetzt.
        discord.calls.clear();
        setup();
        assertThat(discord.calls).filteredOn(c -> c.method().equals("PATCH")).isNotEmpty().allSatisfy(c -> {
            assertThat(mapper.readTree(c.body()).path("content").asText("fehlt")).isEmpty();
            assertThat(mapper.readTree(c.body()).get("embeds")).hasSize(1);
        });
    }

    @Test
    void existingRolesNeverOpenTicketsOrPrivateChannels() {
        discord.roles.put("260000000000000001", foreignRole("260000000000000001", "Leitung"));
        discord.roles.put("260000000000000002", foreignRole("260000000000000002", "THW"));
        ObjectNode secret = mapper.createObjectNode().put("id", "270000000000000001").put("type", 0).put("name", "geheim")
                .put("position", 0).put("guild_id", FakeDiscord.GUILD);
        secret.withArray("permission_overwrites").addObject().put("id", "260000000000000002").put("type", 0).put("allow", "1024")
                .put("deny", "0");
        discord.channels.put("270000000000000001", secret);
        connect();
        setup();
        assertThat(discord.roles.values()).filteredOn(r -> FakeDiscord.plain(r).equals("Leitung")).hasSize(2);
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

    @Test
    void optionsAreChecked() {
        ObjectNode options = (ObjectNode) state().get("options");
        assertThat(owner.send("PUT", PATH + "/options", options, true).status()).isEqualTo(200);
        options.withArray("roles").add("Leitung");
        assertThat(owner.send("PUT", PATH + "/options", options, true).status()).isEqualTo(400);
        options.set("roles", mapper.createArrayNode().add("Ost"));
        options.put("layout", "allgemein: ohne Bereich");
        Response refused = owner.send("PUT", PATH + "/options", options, true);
        assertThat(refused.body().get("message").asText()).contains("Zeile 1");
        options.put("layout", "# Neu (team)\nintern: x\n+ Runde");
        ok(owner.send("PUT", PATH + "/options", options, true));
        assertThat(state().get("options").get("roles").get(0).asText()).isEqualTo("Ost");
    }
}
