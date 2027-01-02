package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/** Wer bekommt welche Live-Ereignisse? */
class AllianceLiveTest extends AllianceFixtures {

    @Autowired
    SimpUserRegistry registry;
    @Autowired
    de.leitstellelive.economy.EconomyService economy;
    @Autowired
    org.springframework.transaction.support.TransactionTemplate transaction;

    private final WebSocketStompClient stomp = new WebSocketStompClient(new StandardWebSocketClient(roomy()));
    private int sentinels;

    /** Ein Browser nimmt größere Nachrichten an als die Vorgabe von Tomcat. */
    private static jakarta.websocket.WebSocketContainer roomy() {
        var container = jakarta.websocket.ContainerProvider.getWebSocketContainer();
        container.setDefaultMaxTextMessageBufferSize(1 << 20);
        return container;
    }

    @AfterEach
    void stop() {
        stomp.stop();
    }

    private final class Inbox {
        final Client client;
        final List<JsonNode> events = new CopyOnWriteArrayList<>();

        Inbox(Client client) throws Exception {
            this.client = client;
            stomp.setInboundMessageSizeLimit(1 << 20);
            var headers = new WebSocketHttpHeaders();
            headers.add("Cookie", "LLSESSION=" + client.cookie("LLSESSION"));
            var session = stomp.connectAsync("ws://127.0.0.1:" + port + "/ws", headers,
                    new StompSessionHandlerAdapter() { }).get(5, TimeUnit.SECONDS);
            session.subscribe("/user/queue/state", new StompFrameHandler() {
                @Override
                public Type getPayloadType(StompHeaders h) {
                    return byte[].class;
                }

                @Override
                public void handleFrame(StompHeaders h, Object payload) {
                    try {
                        events.add(mapper.readTree(new String((byte[]) payload, StandardCharsets.UTF_8)));
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                }
            });
            eventually().until(() -> {
                var user = registry.getUser(Long.toString(client.id));
                return user != null && user.getSessions().stream().anyMatch(s -> !s.getSubscriptions().isEmpty());
            });
        }

        List<JsonNode> of(String type) {
            return events.stream().filter(e -> e.get("type").asText().equals(type)).map(e -> e.get("data")).toList();
        }

        /** Wartet, bis alles angekommen ist, was bisher an diesen Spieler ging. */
        void drain() {
            int distance = List.of(1, 5, 10, 20, 40, 100).get(sentinels++ % 6);
            int before = of("me.updated").size();
            ok(put(client, "/api/v1/me/settings", Map.of("maxDistanceKm", distance,
                    "allianceRadio", state(client).at("/me/settings/allianceRadio").asBoolean())));
            eventually().until(() -> of("me.updated").size() > before);
        }

        void clear() {
            drain();
            events.clear();
        }
    }

    private static final List<String> ALLIANCE_TYPES = List.of("mission.shared", "mission.created",
            "mission.updated", "mission.withdrawn", "mission.finished", "alliance.vehicle", "alliance.radio",
            "alliance.updated", "alliance.treasury", "alliance.building", "alliance.buildingRemoved", "chat.message", "building.updated");

    private static void assertNothing(Inbox inbox) {
        assertThat(inbox.events).extracting(e -> e.get("type").asText()).doesNotContainAnyElementsOf(ALLIANCE_TYPES);
    }

    @Test
    void promotionsReachThePlayerAndRefreshTheAlliance() throws Exception {
        List<Client> a = alliance(2);
        Inbox own = new Inbox(a.get(0));
        Inbox other = new Inbox(a.get(1));
        own.clear();
        other.clear();

        transaction.executeWithoutResult(s -> economy.book(a.get(0).id, 7_500, "Einsatz", "mission", null));

        eventually().until(() -> own.of("rank.reached").size() == 1);
        long reached = db.sql("SELECT id FROM player_ranks ORDER BY points OFFSET 4 LIMIT 1").query(Long.class).single();
        assertThat(own.of("rank.reached").get(0).get("rankId").asLong()).isEqualTo(reached);
        assertThat(own.of("rank.reached").get(0).get("reward").asLong()).isEqualTo(5_000);
        own.drain();
        assertThat(own.of("credits.changed")).last().satisfies(d -> assertThat(d.get("rankPoints").asLong()).isEqualTo(7_500));
        eventually().until(() -> !other.of("alliance.updated").isEmpty());
        assertThat(other.of("rank.reached")).isEmpty();
    }

    @Test
    void sharedMissionsReachMembersButNobodyElse() throws Exception {
        List<Client> a = alliance(3);
        Client owner = a.get(0);
        Client member = a.get(1);
        Client removed = a.get(2);
        long own = vehicle(owner, home(owner));
        Client outsider = settled();
        long mission = mission(owner, THREE_LF, 600, 100, List.of(), List.of());
        travelMillis = 100;
        ok(owner.alarm(mission, own));
        awaitStatus(own, 4);
        ok(kick(owner, removed));
        Inbox memberInbox = new Inbox(member);
        Inbox removedInbox = new Inbox(removed);
        Inbox outsiderInbox = new Inbox(outsider);

        ok(share(owner, mission));

        memberInbox.drain();
        assertThat(memberInbox.of("mission.shared")).anyMatch(d -> d.get("id").asLong() == mission);
        assertThat(memberInbox.of("alliance.vehicle")).anyMatch(d -> d.get("id").asLong() == own);
        memberInbox.clear();

        ok(owner.recall(mission, own));

        memberInbox.drain();
        assertThat(memberInbox.of("mission.updated")).anyMatch(d -> d.get("id").asLong() == mission
                && d.get("vehicleIds").isEmpty());
        removedInbox.drain();
        outsiderInbox.drain();
        assertNothing(removedInbox);
        assertNothing(outsiderInbox);
    }

    @Test
    void theMapShowsBuildingsAndMovingVehiclesOfMembers() throws Exception {
        List<Client> a = alliance(3);
        Client owner = a.get(0);
        Client member = a.get(1);
        Client removed = a.get(2);
        Client outsider = settled();
        long own = vehicle(owner, home(owner));
        ok(kick(owner, removed));
        Inbox memberInbox = new Inbox(member);
        Inbox removedInbox = new Inbox(removed);
        Inbox outsiderInbox = new Inbox(outsider);
        travelMillis = 60_000;

        ok(owner.alarm(mission(owner, 30, 100), own));
        long built = building(owner, "rettungswache", "Neubau");

        memberInbox.drain();
        List<JsonNode> seen = new ArrayList<>(memberInbox.of("alliance.vehicle"));
        assertThat(seen).anyMatch(d -> d.get("id").asLong() == own && d.hasNonNull("route"));
        member.get("/api/v1/alliance/map").body().get("vehicles").forEach(seen::add);
        // Besatzung und Einsatz gehen andere nichts an, solange der Einsatz nicht freigegeben ist.
        assertThat(seen).allSatisfy(d -> {
            assertThat(d.get("crew").asInt()).isZero();
            assertThat(d.hasNonNull("missionId")).isFalse();
            assertThat(d.get("trainings")).isEmpty();
            assertThat(d.get("equipment")).isEmpty();
        });
        assertThat(memberInbox.of("alliance.building")).anySatisfy(d -> {
            assertThat(d.get("id").asLong()).isEqualTo(built);
            assertThat(d.get("userId").asLong()).isEqualTo(owner.id);
            assertThat(d.has("personnel")).isFalse();
        });
        JsonNode map = member.get("/api/v1/alliance/map").body();
        assertThat(map.get("buildings").findValuesAsText("id")).contains(Long.toString(built),
                Long.toString(home(owner)));
        assertThat(map.get("vehicles").findValuesAsText("id")).contains(Long.toString(own));
        assertThat(state(member).get("allianceBuildings").findValuesAsText("id")).contains(Long.toString(built));

        ok(delete(owner, "/api/v1/buildings/" + built + "?fee=1000000000"));
        memberInbox.drain();
        assertThat(memberInbox.of("alliance.buildingRemoved")).anyMatch(d -> d.get("id").asLong() == built);

        for (Inbox inbox : List.of(removedInbox, outsiderInbox)) {
            inbox.drain();
            assertNothing(inbox);
            assertThat(inbox.client.get("/api/v1/alliance/map").body().get("buildings")).isEmpty();
        }
    }

    @Test
    void designsReachTheAllianceAndNobodyElse() throws Exception {
        List<Client> members = alliance(2);
        Inbox artist = new Inbox(members.get(0));
        Inbox comrade = new Inbox(members.get(1));
        Inbox stranger = new Inbox(settled());
        ok(put(members.get(0), "/api/v1/graphics/choice", Map.of()));
        for (Inbox inbox : List.of(artist, comrade)) {
            inbox.drain();
            assertThat(inbox.of("graphics.changed")).hasSize(1);
        }
        assertNothing(stranger);
    }

    /** Mit der vollen Strecke bekäme jedes Mitglied je Fahrzeug ein halbes Megabyte. */
    @Test
    void othersGetAShortenedRoute() throws Exception {
        List<Client> a = alliance(2);
        long own = vehicle(a.get(0), home(a.get(0)));
        routing.routes = (from, to) -> {
            double[][] points = new double[9000][];
            long[] times = new long[points.length];
            for (int i = 0; i < points.length; i++) {
                double part = i / (points.length - 1.0);
                points[i] = new double[] {from.lon() + (to.lon() - from.lon()) * part + Math.sin(i / 3.0) * 0.001, from.lat() + (to.lat() - from.lat()) * part};
                times[i] = i * 100L;
            }
            return java.util.Optional.of(new de.leitstellelive.routing.Route(90_000, times[times.length - 1], points, times, new int[0], false, 1, false));
        };
        Inbox inbox = new Inbox(a.get(1));

        ok(a.get(0).alarm(mission(a.get(0), 30, 100), own));

        inbox.drain();
        List<JsonNode> seen = new ArrayList<>(inbox.of("alliance.vehicle"));
        a.get(1).get("/api/v1/alliance/map").body().get("vehicles").forEach(seen::add);
        assertThat(seen).filteredOn(d -> d.get("id").asLong() == own && d.hasNonNull("route")).hasSizeGreaterThanOrEqualTo(2)
                .allSatisfy(d -> assertThat(d.at("/route/points").size()).isBetween(2, 500));
        assertThat(value("SELECT jsonb_array_length(route_json::jsonb -> 'points') FROM vehicles WHERE id = :id", own, Integer.class)).isBetween(501, 2000);
    }

    /** Hunderte lange Strecken machten den Spielstand über 40 Megabyte groß, und der Server hatte bei vielen Spielern keinen Speicher mehr. */
    @Test
    void manyVehiclesShareTheRoomForTheirRoutes() throws Exception {
        List<Client> a = alliance(2);
        long vehicle = vehicle(a.get(0), home(a.get(0)));
        db.sql("""
                INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, depart_at, arrive_at, geom, route_json)
                SELECT v.user_id, v.building_id, v.type_id, 'Kolonne ' || n, 1, 3, now(), now() + interval '2 hours', v.geom,
                       jsonb_build_object('distance', 90000, 'timeMs', 7200000,
                           'points', (SELECT jsonb_agg(jsonb_build_array(10 + i * 0.001, 50 + sin(i / 5.0) * 0.02) ORDER BY i) FROM generate_series(0, 1999) i),
                           'times', (SELECT jsonb_agg(i * 3600 ORDER BY i) FROM generate_series(0, 1999) i))
                FROM vehicles v, generate_series(1, 200) n WHERE v.id = :id""").param("id", vehicle).update();

        for (int round = 0; round < 2; round++) {
            JsonNode mine = a.get(0).get("/api/v1/state").body().get("vehicles");
            JsonNode theirs = a.get(1).get("/api/v1/state").body().get("allianceVehicles");
            for (JsonNode vehicles : List.of(mine, theirs)) {
                List<JsonNode> column = new ArrayList<>();
                vehicles.forEach(v -> {
                    if (v.get("callsign").asText().startsWith("Kolonne")) {
                        column.add(v);
                    }
                });
                assertThat(column).hasSize(200).allSatisfy(v -> assertThat(v.at("/route/points").size()).isBetween(100, 300));
                assertThat(column).allSatisfy(v -> assertThat(v.at("/route/points/" + (v.at("/route/points").size() - 1) + "/0").asDouble()).isEqualTo(11.999));
                assertThat(column).as("so weit neben der Straße").allSatisfy(v -> assertThat(v.at("/route/deviation").asDouble()).isBetween(5.0, 2000.0));
            }
        }

        // Aus der Nähe holt sich die Karte die genauen Strecken. Die sehen nur die, die auch das Fahrzeug sehen.
        List<Long> column = db.sql("SELECT id FROM vehicles WHERE user_id = :id AND callsign LIKE 'Kolonne%' ORDER BY id LIMIT 51").param("id", a.get(0).id).query(Long.class).list();
        String few = ids(column.subList(0, 50));
        for (Client player : a) {
            // Auf einem langsamen Rechner sind sie inzwischen schon ein Stück gefahren, und das wird nur noch grob verschickt.
            db.sql("UPDATE vehicles SET depart_at = now(), arrive_at = now() + interval '2 hours' WHERE user_id = :id AND callsign LIKE 'Kolonne%'").param("id", a.get(0).id).update();
            JsonNode ways = ways(player, few);
            assertThat(ways).hasSize(50).allSatisfy(w -> {
                // Die nächsten fünf Minuten genau, alle 3,6 Sekunden ein Stützpunkt, der Rest grob.
                JsonNode times = w.at("/route/times");
                for (int i = 0; i <= 83; i++) {
                    assertThat(times.get(i).asInt()).isEqualTo(i * 3600);
                }
                assertThat(times.size()).isBetween(85, 200);
                assertThat(times.get(times.size() - 1).asInt()).isEqualTo(1999 * 3600);
                assertThat(w.get("exactMs").asLong()).isEqualTo(300_000);
                assertThat(w.has("version")).isTrue();
            });
            JsonNode whole = ways(player, ids(column.subList(0, 5)) + "&whole=true");
            assertThat(whole).hasSize(5).allSatisfy(w -> {
                assertThat(w.at("/route/points").size()).isEqualTo(2000);
                assertThat(w.at("/route/deviation").asDouble()).isZero();
                assertThat(w.has("exactMs")).isFalse();
            });
            assertThat(ways(player, few + "&meters=100").at("/0/route/points").size()).as("von weitem genügt weniger").isLessThan(75);
        }
        assertThat(ways(settled(), few)).isEmpty();
        assertThat(a.get(0).get("/api/v1/routes?ids=" + ids(column)).status()).isEqualTo(400);
        assertThat(a.get(0).get("/api/v1/routes?whole=true&ids=" + ids(column.subList(0, 6))).status()).isEqualTo(400);
        settings.set("feature.allianceMap", false);
        try {
            assertThat(ways(a.get(0), few)).hasSize(50);
            assertThat(ways(a.get(1), few)).as("ohne gemeinsame Karte").isEmpty();
            long shared = mission(a.get(0), 30, 100);
            db.sql("UPDATE missions SET alliance_id = (SELECT alliance_id FROM alliance_members WHERE user_id = :user) WHERE id = :id").param("user", a.get(0).id).param("id", shared).update();
            db.sql("UPDATE vehicles SET current_mission_id = :mission WHERE id = :id").param("mission", shared).param("id", column.get(0)).update();
            assertThat(ways(a.get(1), few).findValuesAsText("id")).as("beim gemeinsamen Einsatz").containsExactly(column.get(0).toString());
        } finally {
            settings.set("feature.allianceMap", true);
        }
    }

    /** Die Karte fragt laufend nach genauen Strecken, das darf das übrige Spiel nicht ausbremsen. */
    @Test
    void exactRoutesHaveTheirOwnLimit() {
        Client player = settled();
        int status = 200;
        // Auf einem langsamen Rechner beginnt zwischendurch eine neue Minute, und es wird von vorn gezählt.
        for (int i = 0; i < 400 && status == 200; i++) {
            status = player.get("/api/v1/routes?ids=1").status();
        }
        assertThat(status).isEqualTo(429);
        ok(player.get("/api/v1/state"));
    }

    private JsonNode ways(Client client, String ids) {
        Response response = client.get("/api/v1/routes?ids=" + ids);
        ok(response);
        return response.body();
    }

    private static String ids(List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
    }

    @Test
    void theMapOfMembersCanBeSwitchedOff() throws Exception {
        List<Client> a = alliance(2);
        long own = vehicle(a.get(0), home(a.get(0)));
        settings.set("feature.allianceMap", false);
        try {
            Inbox inbox = new Inbox(a.get(1));
            travelMillis = 60_000;
            ok(a.get(0).alarm(mission(a.get(0), 30, 100), own));
            building(a.get(0), "rettungswache", "Neubau");
            inbox.drain();
            assertThat(inbox.of("alliance.vehicle")).isEmpty();
            assertThat(inbox.of("alliance.building")).isEmpty();
            JsonNode map = a.get(1).get("/api/v1/alliance/map").body();
            assertThat(map.get("buildings")).isEmpty();
            assertThat(map.get("vehicles")).isEmpty();
        } finally {
            settings.set("feature.allianceMap", true);
        }
    }

    @Test
    void chatReachesMembersAndWhispersOnlyTheTwo() throws Exception {
        List<Client> a = alliance(4);
        Client leader = a.get(0);
        Client to = a.get(1);
        Client bystander = a.get(2);
        Client removed = a.get(3);
        ok(kick(leader, removed));
        Inbox sender = new Inbox(leader);
        Inbox recipient = new Inbox(to);
        Inbox other = new Inbox(bystander);
        Inbox gone = new Inbox(removed);

        ok(say(leader, "an alle", null));
        ok(say(leader, "nur du", to.id));
        long whisper = lastMessage(leader);
        ok(delete(leader, "/api/v1/chat/" + whisper));

        for (Inbox inbox : List.of(sender, recipient, other, gone)) {
            inbox.drain();
        }
        for (Inbox inbox : List.of(sender, recipient)) {
            assertThat(inbox.of("chat.message")).extracting(d -> d.get("text").asText())
                    .containsExactly("an alle", "nur du", "");
            assertThat(inbox.of("chat.message").get(2).get("deleted").asBoolean()).isTrue();
        }
        assertThat(other.of("chat.message")).extracting(d -> d.get("text").asText()).containsExactly("an alle");
        assertNothing(gone);
    }

    @Test
    void radioFollowsTheSettingAndRespectsTheAlliance() throws Exception {
        List<Client> a = alliance(3);
        Client owner = a.get(0);
        Client listening = a.get(1);
        Client muted = a.get(2);
        ok(put(muted, "/api/v1/me/settings", Map.of("allianceRadio", false)));
        long vehicle = vehicle(owner, home(owner));
        long mission = mission(owner, THREE_LF, 600, 100, List.of(), List.of());
        Client outsider = settled();
        Inbox on = new Inbox(listening);
        Inbox off = new Inbox(muted);
        Inbox foreign = new Inbox(outsider);
        travelMillis = 60_000;

        ok(owner.alarm(mission, vehicle));

        on.drain();
        off.drain();
        foreign.drain();
        assertThat(on.of("alliance.radio")).anyMatch(d -> d.get("vehicleId").asLong() == vehicle);
        assertThat(off.of("alliance.radio")).isEmpty();
        assertThat(foreign.of("alliance.radio")).isEmpty();
        assertThat(state(listening).get("allianceRadio")).isNotEmpty();
        assertThat(state(muted).get("allianceRadio")).isEmpty();
        assertThat(state(outsider).get("allianceRadio")).isEmpty();
    }

    @Test
    void finishedConstructionIsReportedToItsOwner() throws Exception {
        settings.set("construction.timeFactor", 1);
        Client player = player();
        Inbox inbox = new Inbox(player);
        long station = player.build(BERLIN).body().get("id").asLong();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'building.construction' AND ref_id IN "
                + "(SELECT id FROM constructions WHERE building_id = :id)").param("id", station).update();
        eventually().until(() -> value("SELECT count(*) FROM constructions WHERE building_id = :id", station,
                Long.class) == 0);
        inbox.drain();
        assertThat(inbox.of("construction.finished")).singleElement()
                .satisfies(d -> assertThat(d.get("buildingId").asLong()).isEqualTo(station));
        assertThat(inbox.of("building.updated")).last().satisfies(d -> assertThat(d.get("slots").asInt()).isPositive());
    }

    @Test
    void changesToTheAllianceReachMembersWithTheirOwnView() throws Exception {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        Client applicant = settled();
        Inbox leaderInbox = new Inbox(leader);
        Inbox memberInbox = new Inbox(member);
        Inbox applicantInbox = new Inbox(applicant);

        ok(apply(applicant, allianceOf(leader)));
        ok(donate(leader, 100_000));
        ok(allianceBuild(leader, "krankenhaus"));

        leaderInbox.drain();
        memberInbox.drain();
        applicantInbox.drain();
        assertThat(leaderInbox.of("alliance.updated")).last().satisfies(d -> assertThat(d.get("requests")).hasSize(1));
        assertThat(memberInbox.of("alliance.updated")).last().satisfies(d -> assertThat(d.get("requests")).isEmpty());
        assertThat(memberInbox.of("alliance.treasury")).last()
                .satisfies(d -> assertThat(d.get("treasury").asLong()).isEqualTo(10_000));
        assertThat(memberInbox.of("building.updated")).isNotEmpty();
        assertThat(applicantInbox.of("alliance.requests")).hasSize(1);
        assertNothing(applicantInbox);

        ok(kick(leader, member));
        memberInbox.drain();
        assertThat(memberInbox.of("alliance.membership")).hasSize(1);
        memberInbox.clear();
        ok(put(leader, "/api/v1/alliance/notice", Map.of("text", "unter uns")));
        ok(donate(leader, 5));
        ok(say(leader, "unter uns", null));
        memberInbox.drain();
        assertNothing(memberInbox);
    }

    @Test
    void aLeavingOwnerWithdrawsTheMission() throws Exception {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client owner = a.get(1);
        long mission = mission(owner, 30, 100);
        ok(share(owner, mission));
        Inbox inbox = new Inbox(leader);

        ok(leave(owner));

        inbox.drain();
        assertThat(inbox.of("mission.withdrawn")).anyMatch(d -> d.get("id").asLong() == mission);
    }
}
