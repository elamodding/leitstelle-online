package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.missions.CrewCalls;
import de.leitstellelive.recruiting.AiSettings;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

/** Einzelruf: Eine Besatzung fragt nach, wo die Verstärkung bleibt. */
class CrewCallTest extends AllianceFixtures {

    @Autowired
    CrewCalls calls;
    @Autowired
    AiSettings ai;
    @Autowired
    ApplicationContext context;
    private HttpServer provider;

    @BeforeEach
    void always() {
        settings.set("crewCalls.share", 1);
    }

    @AfterEach
    void restore() {
        settings.set("crewCalls.share", 0);
        settings.set("crewCalls.pauseMinutes", 20);
        settings.set("feature.crewCalls", true);
        settings.set("crewCalls.recorded", true);
        if (provider != null) {
            provider.stop(0);
            ai.off();
            db.sql("DELETE FROM ai_settings").update();
        }
    }

    /** Ein Fahrzeug steht an einer Einsatzstelle, an der noch weitere fehlen. */
    private long[] waiting(Client player) {
        long station = station(player);
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long mission = mission(player, 600, 100);
        db.sql("UPDATE missions SET requirements_json = '[{\"type\": \"vehicle\", \"role\": \"LF\", \"count\": 3}]' WHERE id = :id")
                .param("id", mission).update();
        db.sql("UPDATE users SET settings_json = settings_json || '{\"tutorial\": false}' WHERE id = :id").param("id", player.id).update();
        travelMillis = 200;
        ok(player.alarm(mission, first));
        eventually().until(vehicleStatus(first), s -> s == 4);
        return new long[] {mission, first, second};
    }

    private JsonNode open(Client player) {
        return state(player).path("crewCall");
    }

    private Response say(Client player, long call, String text) {
        return player.post("/api/v1/crew-calls/" + call + "/say", Map.of("text", text));
    }

    @Test
    void nobodyIsComingAndTheHonestAnswerCounts() {
        Client player = rich();
        long[] scene = waiting(player);
        calls.consider(scene[1]);
        JsonNode call = open(player);
        assertThat(player.get("/api/v1/crew-calls/" + call.path("id").asLong() + "/voice/0").status()).as("klingelt noch").isEqualTo(404);
        assertThat(call.path("state").asText()).as("%s", missionView(player, scene[0]).get("requirements")).isEqualTo("RINGING");
        assertThat(call.get("opening").asText()).as("vor dem Abheben unbekannt").isEmpty();
        long id = call.get("id").asLong();
        assertThat(say(player, id, "Hallo").status()).isEqualTo(409);
        assertThat(player().post("/api/v1/crew-calls/" + id + "/answer", null).status()).isEqualTo(404);

        call = player.post("/api/v1/crew-calls/" + id + "/answer", null).body();
        assertThat(call.get("opening").asText()).isNotBlank().doesNotContain("{");
        assertThat(player.get("/api/v1/crew-calls/" + id + "/voice/0").status()).as("ohne echte Stimmen spricht der Browser").isEqualTo(204);
        assertThat(player.get("/api/v1/crew-calls/" + id + "/voice/1").status()).isEqualTo(404);
        assertThat(player().get("/api/v1/crew-calls/" + id + "/voice/0").status()).isEqualTo(404);
        assertThat(call.get("options")).hasSize(3);
        assertThat(say(player, id, "Moment, ich schaue nach.").body().get("state").asText()).isEqualTo("ACTIVE");
        assertThat(say(player, id, "In 5 Minuten").body().get("state").asText()).as("falsche Zeit").isEqualTo("ACTIVE");
        long before = credits(player);
        JsonNode done = say(player, id, "Noch niemand, ich alarmiere sofort nach.").body();
        assertThat(done.get("state").asText()).isEqualTo("DONE");
        assertThat(done.get("rating").asText()).isEqualTo("RIGHT");
        assertThat(credits(player)).isEqualTo(before + 250);
        assertThat(open(player).isMissingNode() || open(player).isNull()).isTrue();
        assertThat(missionView(player, scene[0]).get("reports").toString()).contains("Einzelruf mit der Leitstelle");
        assertThat(say(player, id, "Noch etwas").status()).isEqualTo(409);
        calls.consider(scene[1]);
        assertThat(value("SELECT count(*) FROM crew_calls WHERE user_id = :id", player.id, Integer.class)).as("nur einmal je Einsatz").isEqualTo(1);
    }

    @Test
    void aPartOfTheHelpDoesNotSettleTheQuestion() {
        Client player = rich();
        long[] scene = waiting(player);
        calls.consider(scene[1]);
        long id = open(player).get("id").asLong();
        assertThat(player.post("/api/v1/crew-calls/" + id + "/answer", null).body().get("opening").asText()).contains("2 ");
        ok(player.alarm(scene[0], scene[2]));
        eventually().until(vehicleStatus(scene[2]), s -> s == 4);
        JsonNode answer = say(player, id, "Die müssten inzwischen bei Ihnen sein.").body();
        assertThat(answer.get("state").asText()).as("eines fehlt noch immer").isEqualTo("ACTIVE");
        assertThat(say(player, id, "Es ist leider niemand frei.").body().get("rating").asText()).isEqualTo("RIGHT");
    }

    @Test
    void missedCallsEndByThemselves() {
        Client player = rich();
        long[] scene = waiting(player);
        calls.consider(scene[1]);
        long id = open(player).get("id").asLong();
        assertThat(calls.expire(id)).as("klingelt noch").isNotNull();
        db.sql("UPDATE crew_calls SET expires_at = now() - interval '1 second' WHERE id = :id").param("id", id).update();
        assertThat(calls.expire(id)).isNull();
        assertThat(value("SELECT state FROM crew_calls WHERE id = :id", id, String.class)).isEqualTo("MISSED");
        assertThat(player.post("/api/v1/crew-calls/" + id + "/answer", null).body().get("state").asText()).isEqualTo("MISSED");
    }

    /** @param recorded ab Werk bewertet die KI nur, gesprochen wird ein Satz, zu dem es eine Aufnahme gibt */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theAiJudgesWithTheRealSituation(boolean recorded) throws IOException {
        settings.set("crewCalls.recorded", recorded);
        JsonNode[] sent = new JsonNode[1];
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/chat/completions", exchange -> {
            sent[0] = mapper.readTree(mapper.readTree(exchange.getRequestBody()).at("/messages/1/content").asText());
            byte[] body = mapper.writeValueAsString(Map.of("choices", List.of(Map.of("finish_reason", "stop", "message", Map.of("content",
                    mapper.writeValueAsString(Map.of("bewertung", "richtig", "antwort", "Danke, dann halten wir durch. Ende.", "ende", true)))))))
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        provider.start();
        ai.save("test-schluessel", "test-modell", "http://127.0.0.1:" + provider.getAddress().getPort() + "/v1");
        ReflectionTestUtils.setField(context.getBean("callerVoice"), "pausedUntil", 0L);
        Client player = rich();
        long[] scene = waiting(player);
        calls.consider(scene[1]);
        long id = open(player).get("id").asLong();
        ok(player.post("/api/v1/crew-calls/" + id + "/answer", null));
        travelMillis = 600_000;
        ok(player.alarm(scene[0], scene[2]));
        JsonNode done = say(player, id, "Das zweite Fahrzeug kommt in zehn Minuten").body();
        String reply = done.at("/talk/0/reply").asText();
        assertThat(reply.equals("Danke, dann halten wir durch. Ende.")).isNotEqualTo(recorded);
        assertThat(settings.getStrings("texts.crew.right").contains(reply)).isEqualTo(recorded);
        assertThat(done.get("rating").asText()).isEqualTo("RIGHT");
        assertThat(sent[0].at("/lage/alle_auf_anfahrt_mit_minuten")).hasSize(1);
        assertThat(sent[0].toString()).as("kein Konto").doesNotContain(player.name);
    }

    @Test
    void switchedOffNobodyCalls() {
        settings.set("feature.crewCalls", false);
        Client player = rich();
        long[] scene = waiting(player);
        calls.consider(scene[1]);
        assertThat(value("SELECT count(*) FROM crew_calls WHERE user_id = :id", player.id, Integer.class)).isZero();
    }
}
