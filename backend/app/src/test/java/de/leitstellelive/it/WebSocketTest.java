package de.leitstellelive.it;

import de.leitstellelive.users.Role;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

class WebSocketTest extends AdminFixtures {

    @Autowired
    SimpUserRegistry registry;

    private final WebSocketStompClient stomp = new WebSocketStompClient(new StandardWebSocketClient());

    @AfterEach
    void stop() {
        stomp.stop();
    }

    /** Sammelt ERROR-Frames und Verbindungsabbrüche. */
    private static final class Errors extends StompSessionHandlerAdapter {
        final List<Object> seen = new CopyOnWriteArrayList<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            seen.add("ERROR " + headers.getFirst("message"));
        }

        @Override
        public void handleTransportError(StompSession session, Throwable exception) {
            seen.add(exception);
        }

        @Override
        public void handleException(StompSession s, StompCommand c, StompHeaders h, byte[] p, Throwable e) {
            seen.add(e);
        }
    }

    private StompSession connect(Client client, Errors errors) throws Exception {
        var headers = new WebSocketHttpHeaders();
        headers.add("Cookie", "LLSESSION=" + client.cookie("LLSESSION"));
        return stomp.connectAsync("ws://127.0.0.1:" + port + "/ws", headers, errors).get(5, TimeUnit.SECONDS);
    }

    private static StompFrameHandler frames(Consumer<String> consumer) {
        return new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return byte[].class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                consumer.accept(new String((byte[]) payload, StandardCharsets.UTF_8));
            }
        };
    }

    @Test
    void alarmPushesVehicleRouteToOwnQueue() throws Exception {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 30, 100);
        travelMillis = 30_000;
        List<String> messages = new CopyOnWriteArrayList<>();
        connect(player, new Errors()).subscribe("/user/queue/state", frames(messages::add));
        // Erst alarmieren, wenn der Server das Abonnement kennt.
        eventually().until(() -> {
            var user = registry.getUser(Long.toString(player.id));
            return user != null && user.getSessions().stream().anyMatch(s -> !s.getSubscriptions().isEmpty());
        });

        player.alarm(mission, vehicle);

        eventually().untilAsserted(() -> assertThat(messages).anySatisfy(text -> {
            var message = mapper.readTree(text);
            assertThat(message.get("type").asText()).isEqualTo("vehicle.route");
            assertThat(message.at("/data/id").asLong()).isEqualTo(vehicle);
            assertThat(message.at("/data/route/points")).hasSize(2);
        }));
    }

    @Test
    void theListShowsWhoIsPlayingUnlessTheyHide() throws Exception {
        Client player = player();
        Client other = player();
        Client away = player();
        connect(player, new Errors());
        connect(other, new Errors());
        eventually().untilAsserted(() -> assertThat(online(player).findValuesAsText("userId")).startsWith(Long.toString(player.id))
                .contains(Long.toString(other.id)).doesNotContain(Long.toString(away.id)));
        var before = online(player);
        assertThat(before.get("hours")).hasSize(24);
        assertThat(before.at("/peak/online").asInt()).isGreaterThanOrEqualTo(before.get("count").asInt());

        db.sql("UPDATE users SET settings_json = settings_json || '{\"showOnline\": false}' WHERE id = :id").param("id", other.id).update();
        var after = online(player);
        assertThat(after.findValuesAsText("userId")).doesNotContain(Long.toString(other.id));
        assertThat(after.get("hidden").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(online(other).findValuesAsText("userId")).as("sich selbst sieht man").contains(Long.toString(other.id));

        settings.set("feature.onlineList", false);
        try {
            assertThat(player.get("/api/v1/online").status()).isEqualTo(404);
        } finally {
            settings.set("feature.onlineList", true);
        }
    }

    private com.fasterxml.jackson.databind.JsonNode online(Client client) {
        Response response = client.get("/api/v1/online");
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body();
    }

    @Test
    void sendIsRejected() throws Exception {
        Errors errors = new Errors();
        StompSession session = connect(player(), errors);
        session.send("/topic/global", "x".getBytes(StandardCharsets.UTF_8));
        eventually().until(() -> !errors.seen.isEmpty() && !session.isConnected());
    }

    @Test
    void foreignSubscriptionsAreRejected() throws Exception {
        Client victim = player();
        for (String destination : List.of("/user/" + victim.id + "/queue/state", "/queue/state", "/queue/**")) {
            Errors errors = new Errors();
            StompSession session = connect(player(), errors);
            session.subscribe(destination, frames(m -> { }));
            eventually().alias(destination).until(() -> !errors.seen.isEmpty() && !session.isConnected());
        }
    }

    @Test
    void passwordResetAndBanCloseOpenConnectionsButNotValidOnes() throws Exception {
        Client reset = player();
        Client banned = player();
        Client valid = player();
        Client expiredBan = player();
        db.sql("UPDATE users SET banned_until = now() - interval '1 minute' WHERE id = :id")
                .param("id", expiredBan.id).update();
        StompSession resetSession = connect(reset, new Errors());
        StompSession bannedSession = connect(banned, new Errors());
        StompSession expiredBanSession = connect(expiredBan, new Errors());
        List<String> messages = new CopyOnWriteArrayList<>();
        StompSession validSession = connect(valid, new Errors());
        validSession.subscribe("/user/queue/state", frames(messages::add));

        assertThat(users.resetPassword(reset.name, "ganz-neues-passwort")).isTrue();
        db.sql("UPDATE users SET banned_until = now() + interval '1 day' WHERE id = :id")
                .param("id", banned.id).update();

        // Geprüft wird alle 10 Sekunden.
        await().atMost(Duration.ofSeconds(15)).until(() -> !resetSession.isConnected()
                && !bannedSession.isConnected());
        assertThat(expiredBanSession.isConnected()).isTrue();
        assertThat(validSession.isConnected()).isTrue();
        valid.send("PUT", "/api/v1/me/settings", Map.of("maxDistanceKm", 10), true);
        eventually().until(() -> messages.stream().anyMatch(m -> m.contains("me.updated")));
    }

    @Test
    void adminTopicNeedsRoleSecondFactorAndPermission() throws Exception {
        for (Client client : List.of(player(), staff(Role.ADMIN), admin(Role.CONTENT_EDITOR))) {
            Errors errors = new Errors();
            StompSession session = connect(client, errors);
            session.subscribe("/topic/admin", frames(m -> { }));
            eventually().until(() -> !errors.seen.isEmpty() && !session.isConnected());
        }

        Client support = admin(Role.SUPPORT);
        List<String> messages = new CopyOnWriteArrayList<>();
        StompSession live = connect(support, new Errors());
        live.subscribe("/topic/admin", frames(messages::add));
        eventually().until(() -> !registry.findSubscriptions(s -> s.getDestination().equals("/topic/admin")).isEmpty());
        Client player = settled();
        long mission = mission(player, 30, 100);
        eventually().untilAsserted(() -> assertThat(messages).anySatisfy(text -> {
            var message = mapper.readTree(text);
            assertThat(message.get("type").asText()).isEqualTo("mission");
            assertThat(message.at("/data/id").asLong()).isEqualTo(mission);
            assertThat(message.at("/data/owner").asText()).isEqualTo(player.name);
        }));

        // Wer den Admin-Bereich verlässt, sieht auch die Lage nicht mehr.
        assertThat(live.isConnected()).isTrue();
        ok(delete(support, ADMIN + "/session"));
        eventually().until(() -> !live.isConnected());
    }
}
