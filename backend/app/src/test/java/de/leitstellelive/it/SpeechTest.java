package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.speech.Speaker;
import de.leitstellelive.speech.SpeechService;
import de.leitstellelive.speech.SpeechSettings;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

/** Echte Stimmen am Telefon, mit einem nachgebauten ElevenLabs. */
class SpeechTest extends AdminFixtures {

    private static final String SPEECH = ADMIN + "/speech";
    private static final String KEY = "sk_geheimer-Schluessel1234";
    private static final String CLIPS = "SELECT count(*) FROM speech_clips";

    @Autowired
    SpeechSettings speech;
    @Autowired
    SpeechService service;
    @Autowired
    StringRedisTemplate redis;
    /** Die Kopfzeilen kommen, der Inhalt nie. */
    private static final int STALLED = -1;
    private HttpServer provider;
    private String before;
    private volatile int status = 200;
    /** Stimme und Text jeder Anfrage */
    private final List<String> spoken = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startProvider() throws IOException {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            int code = KEY.equals(exchange.getRequestHeaders().getFirst("xi-api-key")) ? status : 401;
            String answer = "{}";
            if (path.endsWith("/voices")) {
                answer = "{\"voices\":[{\"voice_id\":\"anna1\",\"name\":\"Anna\",\"labels\":{\"gender\":\"female\"}},{\"voice_id\":\"tom1\",\"name\":\"Tom\"}]}";
            } else if (path.endsWith("/models")) {
                answer = "[{\"model_id\":\"eleven_flash_v2_5\",\"name\":\"Flash\",\"can_do_text_to_speech\":true,\"languages\":[{\"language_id\":\"de\"}]},"
                        + "{\"model_id\":\"eleven_en\",\"name\":\"Englisch\",\"can_do_text_to_speech\":true,\"languages\":[{\"language_id\":\"en\"}]}]";
            } else if (code == 200) {
                JsonNode body = mapper.readTree(exchange.getRequestBody());
                spoken.add(path.replaceAll(".*/", "") + ": " + body.get("text").asText());
                // Der Test-Browser liest jede Antwort als JSON.
                answer = "\"ton " + spoken.size() + "\"";
            }
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            if (code == STALLED) {
                exchange.sendResponseHeaders(200, 1000);
                exchange.getResponseBody().flush();
                return;
            }
            exchange.sendResponseHeaders(code, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        provider.start();
        before = (String) ReflectionTestUtils.getField(speech, "url");
        ReflectionTestUtils.setField(speech, "url", "http://127.0.0.1:" + provider.getAddress().getPort());
        ReflectionTestUtils.setField(service, "pausedUntil", 0L);
        clear();
    }

    private void clear() {
        speech.off();
        db.sql("DELETE FROM speech_clips").update();
        db.sql("DELETE FROM speech_usage").update();
    }

    @AfterEach
    void stopProvider() {
        provider.stop(0);
        ReflectionTestUtils.setField(speech, "url", before);
        settings.set("speech.monthlyCharacters", 100_000);
        settings.set("speech.perPlayerDay", 100);
        settings.set("feature.phoneVoice", true);
        clear();
    }

    private void setUp(Client owner) {
        ok(owner.send("PUT", SPEECH, Map.of("key", KEY, "model", "eleven_flash_v2_5", "voices",
                Map.of("FEMALE", List.of("anna1"), "MALE", List.of("tom1"))), true));
    }

    private MissionTemplate template(String key) {
        return catalog.missionTemplates().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
    }

    private long call(Client client) {
        return missions.create(client.id, template("rd-fahrradsturz"), SCENE, "Teststraße 1",
                List.of(template("rd-fahrradsturz"), template("b1-muellbehaelter"), template("h1-baum")));
    }

    private Response voice(Client client, long mission, int line) {
        return client.get("/api/v1/missions/" + mission + "/call/voice/" + line);
    }

    @Test
    void onlyTheOwnerSetsItUpAndNobodySeesTheKey() {
        Client owner = admin(Role.OWNER);
        assertThat(admin(Role.ADMIN).get(SPEECH).status()).isEqualTo(403);
        assertThat(owner.get(SPEECH).body().get("active").asBoolean()).isFalse();
        assertThat(owner.post(SPEECH + "/choices", Map.of("key", "falscher-schluessel")).status()).isEqualTo(409);
        assertThat(owner.post(SPEECH + "/choices", Map.of("key", "")).status()).isEqualTo(400);
        JsonNode choices = owner.post(SPEECH + "/choices", Map.of("key", KEY)).body();
        assertThat(choices.get("models")).as("nur, was Deutsch kann").hasSize(1);
        assertThat(choices.get("voices")).hasSize(2);
        assertThat(owner.send("PUT", SPEECH, Map.of("key", KEY, "model", "m", "voices", Map.of("MALE", List.of("../x"))), true).status()).isEqualTo(400);
        assertThat(owner.send("PUT", SPEECH, Map.of("key", KEY, "model", "m", "voices", Map.of("MALE", List.of())), true).status()).isEqualTo(400);
        assertThat(owner.send("PUT", SPEECH, Map.of("key", KEY, "model", "m", "voices", Map.of("CREW", List.of("tom1"))), true).status())
                .as("für Anrufer fehlte die Stimme").isEqualTo(400);
        assertThat(owner.post(SPEECH + "/sample", Map.of("key", "schluessel\nmit-umbruch", "model", "m", "voice", "tom1", "text", "Hallo")).status()).isEqualTo(400);
        setUp(owner);
        assertThat(owner.get(SPEECH).body().toString()).contains("anna1").doesNotContain(KEY);
        assertThat(db.sql("SELECT string_agg(a::text, '') FROM admin_audit_log a WHERE action LIKE 'Stimmen%'").query(String.class).single())
                .doesNotContain(KEY);
        assertThat(owner.get("/api/v1/world").body().at("/features/realVoices").asBoolean()).isTrue();
        assertThat(owner.post(SPEECH + "/sample", Map.of("model", "eleven_flash_v2_5", "voice", "tom1", "text", "Hallo")).status()).isEqualTo(200);
        assertThat(spoken).containsExactly("tom1: Hallo");
        ok(owner.send("DELETE", SPEECH, null, true));
        assertThat(owner.get("/api/v1/world").body().at("/features/realVoices").asBoolean()).isFalse();
    }

    @Test
    void theCallerIsRecordedOnceAndOnlyForThePlayerOnTheLine() {
        setUp(admin(Role.OWNER));
        Client player = player();
        long mission = call(player);
        assertThat(voice(player, mission, 0).status()).as("es klingelt noch").isEqualTo(404);
        ok(player.post("/api/v1/missions/" + mission + "/call/answer", null));
        assertThat(missionView(player, mission).at("/call/speaker").asText()).isIn("FEMALE", "MALE", "CHILD");
        assertThat(voice(player, mission, 0).body().asText()).isEqualTo("ton 1");
        assertThat(voice(player, mission, 0).body().asText()).as("aufgehoben").isEqualTo("ton 1");
        assertThat(voice(player, mission, 1).status()).as("noch nicht gefragt").isEqualTo(404);
        assertThat(voice(player(), mission, 0).status()).isEqualTo(404);
        ok(player.post("/api/v1/missions/" + mission + "/call/questions", Map.of("question", "CALLBACK")));
        assertThat(voice(player, mission, 1).status()).isEqualTo(200);
        assertThat(spoken).hasSize(2);
        assertThat(spoken.get(1)).as("Rufnummer in Ziffern, gleiche Stimme").contains("0 1 7 6, 0 4 0 6").startsWith(spoken.get(0).replaceAll(":.*", ":"));
        assertThat(db.sql("SELECT characters FROM speech_usage").query(Long.class).single())
                .isEqualTo(spoken.stream().mapToLong(s -> s.length() - s.indexOf(": ") - 2).sum());
    }

    @Test
    void twoDevicesPayOnce() {
        setUp(admin(Role.OWNER));
        long user = player().id;
        List<byte[]> heard = IntStream.range(0, 3).parallel()
                .mapToObj(i -> service.say(user, Speaker.MALE, 1, "Wir brauchen hier dringend Hilfe.").orElseThrow()).toList();
        assertThat(heard).allSatisfy(h -> assertThat(h).isEqualTo(heard.get(0)));
        assertThat(spoken).hasSize(1);
    }

    @Test
    void aStalledAnswerDoesNotBlockForever() {
        setUp(admin(Role.OWNER));
        status = STALLED;
        assertThat(service.say(player().id, Speaker.MALE, 1, "Hallo?")).isEmpty();
        assertThat(service.last().error()).contains("nicht erreichbar");
        assertThat(service.usage().month()).as("vielleicht schon berechnet").isEqualTo(6);
    }

    @Test
    void limitsAndFailuresLeaveItToTheBrowser() {
        Client player = player();
        long mission = call(player);
        ok(player.post("/api/v1/missions/" + mission + "/call/answer", null));
        assertThat(voice(player, mission, 0).status()).as("nicht eingerichtet").isEqualTo(204);
        setUp(admin(Role.OWNER));
        settings.set("speech.monthlyCharacters", 3);
        assertThat(voice(player, mission, 0).status()).isEqualTo(204);
        assertThat(spoken).isEmpty();
        settings.set("speech.monthlyCharacters", 100_000);
        status = 500;
        assertThat(voice(player, mission, 0).status()).isEqualTo(204);
        assertThat(service.usage().month()).as("Fehler kosten nichts").isZero();
        assertThat(service.last().error()).contains("500");
        status = 200;
        assertThat(voice(player, mission, 0).status()).as("kurze Pause").isEqualTo(204);
        ReflectionTestUtils.setField(service, "pausedUntil", 0L);
        settings.set("speech.perPlayerDay", 1);
        redis.delete("leitstelle:rate:speech:" + player.id);
        assertThat(voice(player, mission, 0).status()).isEqualTo(200);
        ok(player.post("/api/v1/missions/" + mission + "/call/questions", Map.of("question", "WHAT")));
        assertThat(voice(player, mission, 1).status()).as("Tagesgrenze").isEqualTo(204);
        assertThat(voice(player, mission, 0).status()).as("Aufgehobenes geht immer").isEqualTo(200);
        db.sql("UPDATE speech_clips SET used_at = now() - interval '61 days'").update();
        ReflectionTestUtils.invokeMethod(service, "tidy");
        assertThat(db.sql(CLIPS).query(Long.class).single()).isZero();
    }
}
