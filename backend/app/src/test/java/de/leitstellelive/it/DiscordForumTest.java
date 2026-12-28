package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.discord.DiscordBot;
import de.leitstellelive.discord.DiscordForum;
import de.leitstellelive.users.Role;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

/** Forum der Website und Forenkanäle auf Discord. */
class DiscordForumTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/discord";
    private static final String BOARDS = ADMIN + "/forum/boards";
    private static final String FORUM = "/api/v1/forum";
    private static final String LENA = "310000000000000001";
    /** Schreibt nur in einem Test, sonst hielte der Spamschutz die vielen Nachrichten für eine Flut. */
    private static final String TOM = "330000000000000001";
    private static final String ANNA = "340000000000000001";
    private static final String MOD = "320000000000000001";

    @Value("${app.discord-url}")
    String url;
    @Value("${app.discord-gateway}")
    String gateway;
    @Autowired
    DiscordBot bot;
    @Autowired
    DiscordForum forum;
    @Autowired
    GameSettings settings;
    @Autowired
    TransactionTemplate transaction;
    private FakeDiscord discord;
    private Client owner;
    private long board;

    @BeforeEach
    void start() throws Exception {
        clear();
        set("forum.minAgeHours", 0);
        discord = new FakeDiscord(URI.create(url).getPort(), URI.create(gateway).getPort());
        owner = admin(Role.OWNER);
        db.sql("UPDATE forum_boards SET synced = false").update();
        ok(owner.post(BOARDS, Map.of("name", "Testbereich", "description", "Nur zum Prüfen", "teamOnly", false, "synced", true)));
        board = value("SELECT id FROM forum_boards WHERE name = 'Testbereich'", 0L, Long.class);
    }

    @AfterEach
    void stop() throws Exception {
        try {
            owner.send("DELETE", PATH, null, true);
            eventually().until(() -> !forum.status().online());
        } finally {
            discord.close();
            clear();
            db.sql("UPDATE forum_boards SET synced = true").update();
            set("forum.minAgeHours", 0);
        }
    }

    private void set(String key, Object value) {
        transaction.executeWithoutResult(s -> settings.set(key, value));
    }

    private void clear() {
        for (String table : List.of("forum_gone", "forum_topics", "discord_settings", "discord_objects", "discord_links", "discord_members", "discord_incidents",
                "discord_alliance_members", "discord_alliances", "discord_link_rewards", "discord_posts", "discord_quiz", "discord_questions")) {
            db.sql("DELETE FROM " + table).update();
        }
        db.sql("DELETE FROM forum_boards WHERE name IN ('Testbereich', 'Zweiter')").update();
    }

    static ConditionFactory eventually() {
        return IntegrationTest.eventually().pollInterval(Duration.ofMillis(150)).dontCatchUncaughtExceptions();
    }

    /** Verbindet und richtet den Server ein, erst danach legt der Bot Forenkanäle an. */
    private String connect() {
        join();
        db.sql("INSERT INTO discord_objects (guild_id, key, discord_id) VALUES (:guild, 'text:welcome', 1)").param("guild", Long.parseLong(FakeDiscord.GUILD)).update();
        run();
        eventually().until(() -> channel() != null);
        // Ab hier ist der Kanal eingelesen, neue Nachrichten kommen sofort an.
        run();
        return channel();
    }

    private void join() {
        ok(owner.send("PUT", PATH + "/token", Map.of("token", FakeDiscord.TOKEN), true));
        // Einmal je Stunde fragt der Bot vorher nach der Adresse des Servers. Hier antwortet niemand, das kostet ihn 8 Sekunden.
        eventually().atMost(Duration.ofSeconds(25)).until(() -> forum.status().online());
        ObjectNode options = (ObjectNode) owner.get(PATH).body().get("options");
        ((ObjectNode) options.get("link")).put("required", false);
        ok(owner.send("PUT", PATH + "/options", options, true));
    }

    private void run() {
        ReflectionTestUtils.invokeMethod(bot, "forum");
        idle();
    }

    private void idle() {
        for (int i = 0; i < 3; i++) {
            try {
                ((java.util.concurrent.ExecutorService) ReflectionTestUtils.getField(bot, "worker")).submit(() -> { }).get(60, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private String channel() {
        return db.sql("SELECT coalesce(discord_channel::text, '') FROM forum_boards WHERE id = :id").param("id", board).query(String.class).single().transform(c -> c.isEmpty() ? null : c);
    }

    private long open(Client client, String title, String text) {
        var answer = client.post(FORUM + "/boards/" + board + "/topics", Map.of("title", title, "text", text));
        ok(answer);
        return answer.body().get("id").asLong();
    }

    private String thread(long topic) {
        eventually().until(() -> value("SELECT count(discord_thread) FROM forum_topics WHERE id = :id", topic, Long.class) == 1);
        return value("SELECT discord_thread::text FROM forum_topics WHERE id = :id", topic, String.class);
    }

    private JsonNode topic(Client client, long id) {
        var answer = client.get(FORUM + "/topics/" + id + "?page=1");
        ok(answer);
        return answer.body();
    }

    private long byTitle(String title) {
        eventually().until(() -> db.sql("SELECT count(*) FROM forum_topics WHERE title = :title").param("title", title).query(Long.class).single() == 1);
        return db.sql("SELECT id FROM forum_topics WHERE title = :title").param("title", title).query(Long.class).single();
    }

    private String shown(String thread) {
        return String.valueOf(discord.messages.get(thread));
    }

    @Test
    void whatIsWrittenOnTheWebsiteAppearsOnDiscord() {
        String channel = connect();
        assertThat(discord.channels.get(channel).get("type").asInt()).isEqualTo(15);
        assertThat(discord.channels.get(channel).get("topic").asText()).isEqualTo("Nur zum Prüfen");
        Client client = player();
        long id = open(client, "Frage zur Drehleiter", "Hallo @everyone, **wann** kommt sie?");

        String thread = thread(id);
        assertThat(discord.threads.get(thread).get("name").asText()).isEqualTo("Frage zur Drehleiter");
        assertThat(discord.threads.get(thread).get("parent_id").asText()).isEqualTo(channel);
        assertThat(shown(thread)).contains("**wann** kommt sie?", client.name);
        assertThat(discord.messages.get(thread).get(0).get("content").asText()).isEmpty();

        Client other = player();
        ok(other.post(FORUM + "/topics/" + id + "/posts", Map.of("text", "Morgen schon.")));
        eventually().until(() -> shown(thread).contains("Morgen schon."));
        long post = value("SELECT max(id) FROM forum_posts WHERE topic_id = :id", id, Long.class);
        ok(other.send("PUT", FORUM + "/posts/" + post, Map.of("text", "Doch erst übermorgen."), true));
        eventually().until(() -> shown(thread).contains("Doch erst übermorgen.") && !shown(thread).contains("Morgen schon."));
        ok(other.send("DELETE", FORUM + "/posts/" + post, null, true));
        eventually().until(() -> discord.messages.get(thread).size() == 1);

        ok(owner.send("PUT", FORUM + "/topics/" + id, Map.of("title", "Drehleiter geklärt", "closed", true), true));
        eventually().until(() -> discord.threads.get(thread).get("name").asText().equals("Drehleiter geklärt") && discord.locked(thread));
        ok(owner.send("DELETE", FORUM + "/topics/" + id, null, true));
        eventually().until(() -> !discord.threads.containsKey(thread));
        // Nichts davon kommt als Beitrag zurück.
        assertThat(value("SELECT count(*) FROM forum_topics WHERE :id > 0", 1, Long.class)).isEqualTo(1);
    }

    @Test
    void whatIsWrittenOnDiscordAppearsOnTheWebsite() throws Exception {
        String channel = connect();
        Client client = player();
        db.sql("INSERT INTO discord_links (user_id, discord_id, discord_name) VALUES (:user, :id, 'Lena')").param("user", client.id).param("id", Long.parseLong(LENA)).update();

        String thread = discord.post(channel, LENA, "Von unterwegs", "Geht das auch so?");
        long id = byTitle("Von unterwegs");
        JsonNode first = topic(client, id);
        assertThat(first.toString()).contains("Geht das auch so?", client.name);

        String message = discord.write(thread, MOD, "Ja, geht.");
        eventually().until(() -> topic(client, id).toString().contains("Ja, geht."));
        discord.edit(thread, message, "Ja, geht sogar gut.");
        eventually().until(() -> topic(client, id).toString().contains("Ja, geht sogar gut."));
        // Auf Discord Geschriebenes ändert man dort.
        long post = value("SELECT min(id) FROM forum_posts WHERE topic_id = :id", id, Long.class);
        assertThat(client.send("PUT", FORUM + "/posts/" + post, Map.of("text", "Neu"), true).status()).isEqualTo(409);
        discord.erase(thread, message);
        eventually().until(() -> !topic(client, id).toString().contains("Ja, geht sogar gut."));

        // Eine Antwort auf der Website landet im selben Beitrag und kommt nicht doppelt zurück.
        ok(client.post(FORUM + "/topics/" + id + "/posts", Map.of("text", "Danke euch!")));
        eventually().until(() -> shown(thread).contains("Danke euch!"));
        run();
        assertThat(value("SELECT count(*) FROM forum_posts WHERE topic_id = :id AND deleted_at IS NULL", id, Long.class)).isEqualTo(2);

        discord.changeThread(thread, "Von unterwegs (gelöst)", true, false);
        eventually().until(() -> topic(client, id).toString().contains("Von unterwegs (gelöst)"));
        assertThat(client.post(FORUM + "/topics/" + id + "/posts", Map.of("text", "Noch was")).status()).isEqualTo(409);
        discord.removeThread(thread);
        eventually().until(() -> client.get(FORUM + "/topics/" + id).status() == 404);
    }

    @Test
    void whatHappenedWithoutTheBotIsCaughtUp() throws Exception {
        String channel = connect();
        String thread = discord.post(channel, LENA, "Bekannt", "Anfang");
        long id = byTitle("Bekannt");
        String wrong = discord.write(thread, LENA, "Tippfehlre");
        String gone = discord.write(thread, LENA, "Kommt weg");
        Client client = player();
        eventually().until(() -> topic(client, id).toString().contains("Kommt weg"));

        discord.offline = true;
        discord.edit(thread, wrong, "Tippfehler");
        discord.erase(thread, gone);
        discord.write(thread, MOD, "Währenddessen");
        String old = discord.post(channel, MOD, "Schon archiviert", "Lange her");
        discord.write(old, LENA, "Antwort darauf");
        discord.changeThread(old, "Schon archiviert", false, true);
        String headless = discord.post(channel, MOD, "Ohne Anfang", "Wird gelöscht");
        discord.write(headless, LENA, "Ich antworte trotzdem");
        discord.erase(headless, headless);
        String lost = discord.post(channel, MOD, "Zu früh", "Auch weg");
        discord.offline = false;
        ReflectionTestUtils.invokeMethod(forum, "lost");
        // Kommt vor dem Nachholen eine neue Nachricht, geht trotzdem nichts verloren.
        discord.write(thread, LENA, "Gleich danach");
        idle();
        run();

        JsonNode now = topic(client, id);
        assertThat(now.toString()).contains("Tippfehler", "Währenddessen", "Gleich danach").doesNotContain("Tippfehlre", "Kommt weg");
        assertThat(value("SELECT count(*) FROM forum_posts WHERE topic_id = :id AND deleted_at IS NULL", id, Long.class)).isEqualTo(4);
        assertThat(topic(client, byTitle("Schon archiviert")).toString()).contains("Lange her", "Antwort darauf");
        assertThat(topic(client, byTitle("Ohne Anfang")).toString()).contains("Ich antworte trotzdem").doesNotContain("Wird gelöscht");

        // Eine Antwort öffnet einen archivierten Beitrag wieder.
        ok(client.post(FORUM + "/topics/" + byTitle("Schon archiviert") + "/posts", Map.of("text", "Immer noch aktuell")));
        eventually().until(() -> shown(old).contains("Immer noch aktuell"));
        assertThat(discord.threads.get(old).at("/thread_metadata/archived").asBoolean()).isFalse();

        long early = byTitle("Zu früh");
        discord.offline = true;
        discord.removeThread(lost);
        discord.offline = false;
        ReflectionTestUtils.invokeMethod(forum, "lost");
        run();
        assertThat(client.get(FORUM + "/topics/" + early).status()).isEqualTo(404);
    }

    @Test
    void whileTheExchangeIsOffDeletionsStayOnDiscord() throws Exception {
        String channel = connect();
        String thread = discord.post(channel, ANNA, "Bleibt hier", "Anfang");
        long id = byTitle("Bleibt hier");
        String answer = discord.write(thread, ANNA, "Bitte behalten");
        Client client = player();
        eventually().until(() -> topic(client, id).toString().contains("Bitte behalten"));
        String whole = discord.post(channel, ANNA, "Ganz weg", "Auf Discord");
        long second = byTitle("Ganz weg");

        exchange(channel, false);
        discord.erase(thread, answer);
        discord.removeThread(whole);
        Thread.sleep(300);
        idle();
        assertThat(topic(client, id).toString()).contains("Bitte behalten");
        ok(client.get(FORUM + "/topics/" + second));

        // Wieder eingeschaltet, kommt beides auf Discord noch einmal an.
        exchange(channel, true);
        ReflectionTestUtils.invokeMethod(forum, "lost");
        run();
        eventually().until(() -> shown(thread).contains("Bitte behalten"));
        assertThat(shown(thread(second))).contains("Auf Discord");
        assertThat(topic(client, id).toString()).contains("Bitte behalten");
        assertThat(value("SELECT discord_resumed FROM forum_boards WHERE id = :id", board, Boolean.class)).isFalse();
    }

    /** Ohne das Recht, Nachrichten zu lesen, holt der Bot nichts nach. Eine wartende Antwort darf das Thema trotzdem nicht löschen. */
    @Test
    void aWaitingAnswerBringsAMissingThreadBack() throws Exception {
        String channel = connect();
        String thread = discord.post(channel, TOM, "Antwort wartet", "Anfang auf Discord");
        long id = byTitle("Antwort wartet");
        exchange(channel, false);
        discord.removeThread(thread);
        Client client = player();
        ok(client.post(FORUM + "/topics/" + id + "/posts", Map.of("text", "Antwort im Web")));
        Object application = ReflectionTestUtils.getField(bot, "application");
        ReflectionTestUtils.setField(bot, "application", null);
        try {
            exchange(channel, true);
            run();
            eventually().until(() -> db.sql("SELECT coalesce(discord_thread, 0) FROM forum_topics WHERE id = :id").param("id", id).query(Long.class).single() > 0);
            run();
            eventually().until(() -> shown(thread(id)).contains("Antwort im Web"));
            assertThat(thread(id)).isNotEqualTo(thread);
            assertThat(shown(thread(id))).contains("Anfang auf Discord");
        } finally {
            ReflectionTestUtils.setField(bot, "application", application);
        }
    }

    private void exchange(String channel, boolean on) {
        ok(owner.send("PUT", BOARDS + "/" + board, Map.of("name", "Testbereich", "description", "Nur zum Prüfen", "teamOnly", false, "synced", on, "channel", channel), true));
        idle();
    }

    /** Das Nachholen endet auch dann, wenn die letzte Nachricht gelöscht ist oder viele Beiträge keinen Verfasser mehr haben. */
    @Test
    void catchingUpComesToAnEnd() throws Exception {
        String channel = connect();
        discord.offline = true;
        for (int i = 0; i < 18; i++) {
            String thread = discord.post(channel, MOD, "Leer " + i, "Weg");
            discord.erase(thread, thread);
        }
        String last = discord.post(channel, LENA, "Gegen Ende", "Text");
        discord.erase(last, discord.write(last, LENA, "Gleich gelöscht"));
        discord.offline = false;
        ReflectionTestUtils.invokeMethod(forum, "lost");
        run();
        byTitle("Gegen Ende");
        eventually().until(() -> ((java.util.Set<?>) ReflectionTestUtils.getField(forum, "current")).contains(Long.parseLong(channel)));
    }

    @Test
    void onlyTheTeamOpensTopicsInItsBoards() throws Exception {
        String channel = connect();
        db.sql("UPDATE forum_boards SET team_only = true WHERE id = :id").param("id", board).update();
        String thread = discord.post(channel, TOM, "Von irgendwem", "Ich bin nicht im Team");
        eventually().until(() -> shown(thread).contains("Nicht auf der Website angekommen"));
        db.sql("INSERT INTO discord_links (user_id, discord_id, discord_name) VALUES (:user, :id, 'Mod')").param("user", owner.id).param("id", Long.parseLong(MOD)).update();
        discord.post(channel, MOD, "Vom Team", "Wichtig");
        byTitle("Vom Team");
        assertThat(value("SELECT count(*) FROM forum_topics WHERE :id > 0", 1, Long.class)).isEqualTo(1);
    }

    @Test
    void movedTopicsAndDeletedChannels() throws Exception {
        String channel = connect();
        Client client = player();
        long id = open(client, "Falscher Bereich", "Gehört woanders hin");
        String thread = thread(id);
        discord.write(thread, LENA, "Stimmt");
        eventually().until(() -> topic(client, id).toString().contains("Stimmt"));
        ok(owner.post(BOARDS, Map.of("name", "Zweiter", "description", "", "teamOnly", true, "synced", true)));
        long second = value("SELECT id FROM forum_boards WHERE name = 'Zweiter'", 0L, Long.class);
        ok(owner.send("PUT", FORUM + "/topics/" + id, Map.of("board", second), true));
        run();
        eventually().until(() -> !discord.threads.containsKey(thread));
        String moved = thread(id);
        eventually().until(() -> shown(moved).contains("Gehört woanders hin") && shown(moved).contains("Stimmt"));
        String target = discord.threads.get(moved).get("parent_id").asText();
        assertThat(target).isNotEqualTo(channel);
        assertThat(discord.channels.get(target).get("permission_overwrites").toString()).contains(FakeDiscord.GUILD);

        // Von Hand gelöscht: Auf der Website bleibt alles, der Bereich gleicht nicht mehr ab.
        discord.removeChannel(target);
        eventually().until(() -> !value("SELECT synced FROM forum_boards WHERE id = :id", second, Boolean.class));
        run();
        assertThat(topic(client, id).toString()).contains("Stimmt");
        assertThat(discord.channel("zweiter")).isNull();

        // Ein selbst angelegter Kanal folgt dem Bereich.
        ok(owner.send("PUT", BOARDS + "/" + board, Map.of("name", "Testbereich", "description", "Neue Beschreibung", "teamOnly", false, "synced", true, "channel", channel), true));
        run();
        eventually().until(() -> discord.channels.get(channel).get("topic").asText().equals("Neue Beschreibung"));
    }

    @Test
    void mutedPlayersDoNotWriteThroughDiscord() throws Exception {
        String channel = connect();
        Client client = player();
        db.sql("INSERT INTO discord_links (user_id, discord_id, discord_name) VALUES (:user, :id, 'Lena')").param("user", client.id).param("id", Long.parseLong(TOM)).update();
        db.sql("UPDATE users SET muted_until = now() + interval '1 hour' WHERE id = :id").param("id", client.id).update();
        String thread = discord.post(channel, TOM, "Umweg", "Ich darf nicht");
        eventually().until(() -> shown(thread).contains("Nicht auf der Website angekommen"));
        assertThat(value("SELECT count(*) FROM forum_topics WHERE :id > 0", 1, Long.class)).isZero();
    }

    @Test
    void withoutSetupNothingIsCreated() {
        join();
        run();
        assertThat(discord.channels.values()).noneMatch(c -> c.get("type").asInt() == 15);
        JsonNode state = owner.get(ADMIN + "/forum").body();
        assertThat(state.get("discord").get("online").asBoolean()).isTrue();
        assertThat(state.get("discord").get("ready").asBoolean()).isFalse();
    }
}
