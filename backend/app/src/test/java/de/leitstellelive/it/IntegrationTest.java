package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog.Reinforcement;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.quests.Holiday;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.users.UserService;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** Gemeinsame Basis: ein Server für alle Klassen, Routing ersetzt, PostgreSQL und Redis sind echt. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
// Zusätze einzelner Tests gehören hierher. Eine eigene Konfiguration, auch als innere Klasse, startet einen zweiten Server,
// der den übrigen Tests die Aufträge wegnimmt.
@Import({FakeRouting.class, DeckCommands.class})
abstract class IntegrationTest {

    static final LatLon BERLIN = new LatLon(52.520, 13.405);
    static final LatLon SCENE = new LatLon(52.530, 13.420);
    static final String PASSWORD = "geheimes-passwort";
    static final String ONE_LF = "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":1}]";

    @LocalServerPort
    int port;
    @Autowired
    ObjectMapper mapper;
    @Autowired
    JdbcClient db;
    @Autowired
    StringRedisTemplate redis;
    @Autowired
    GameSettings settings;
    @Autowired
    UserService users;
    @Autowired
    Catalog catalog;
    @Autowired
    MissionService missions;
    @Autowired
    FakeRouting routing;

    /** Fahrzeit der Testroute vor Anwendung der Geschwindigkeitsfaktoren. */
    volatile long travelMillis = 600;

    /** Schaltet alle Feiertage ab, damit Missionen und Einsätze nicht vom Datum des Testlaufs abhängen. */
    void holidaysOff() {
        for (Holiday holiday : Holiday.values()) {
            db.sql("INSERT INTO holiday_plans (holiday, plan_json) VALUES (:key, :plan::jsonb) ON CONFLICT (holiday) DO UPDATE SET plan_json = excluded.plan_json")
                    .param("key", holiday.name()).param("plan", mapper.valueToTree(holiday.standard()).toString()).update();
        }
        db.sql("UPDATE holiday_plans SET plan_json = plan_json || '{\"enabled\": false}'").update();
    }

    @BeforeEach
    void prepare() {
        holidaysOff();
        Set<String> keys = redis.keys("leitstelle:rate:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
        settings.set("system.maintenance", false);
        // Unabhängig von der Uhrzeit, und Einsätze entstehen nur dann als Notruf, wenn ein Test das will.
        settings.set("night.from", 0);
        settings.set("night.to", 0);
        settings.set("calls.share", 0);
        settings.set("crewCalls.share", 0);
        settings.set("construction.timeFactor", 0);
        // Sonst begänne mitten in einem Test eine globale Großschadenslage.
        settings.set("global.auto", false);
        // Kein Zufall durch Wetter, Fehlalarme und Funde.
        settings.set("feature.weather", false);
        settings.set("feature.traffic", false);
        // Testfahrten dauern Millisekunden, egal wie weit es ist.
        settings.set("speed.departGap", 0);
        settings.set("speed.capped", false);
        settings.set("speed.smooth", false);
        settings.set("traffic.redLightShare", 0);
        settings.set("transport.detainedShare", 0);
        settings.set("feature.surprises", false);
        settings.set("guard.longShare", 0);
        settings.set("customs.findShare", 0);
        settings.set("clinic.walkInsPerHour", 0);
        settings.set("announce.closuresPerDay", 0);
        settings.set("watch.checkPercent", 0);
        settings.set("maintenance.breakdownPercent", 0);
        // Hauptamtliche rücken in den meisten Tests sofort aus.
        for (String org : List.of("fire", "ems", "police", "other", "bundeswehr", "standby")) {
            settings.set("turnout.containerSeconds", 0);
            settings.set("turnout." + org + "MinSeconds", 0);
            settings.set("turnout." + org + "MaxSeconds", 0);
        }
        // Ohne Straßenname und ohne Ortsdaten erzeugt der Generator keine zufälligen Einsätze.
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "", 5));
        routing.routes = (from, to) -> Optional.of(route(from, to));
        routing.matrices = (from, to) -> List.of();
        routing.coverages = (sources, seconds) -> new RoutingClient.Coverage(0, new int[0]);
    }

    /** Globale Lagen sehen alle Spieler, auch die des nächsten Tests in derselben Datenbank. */
    @AfterEach
    void endGlobalMissions() {
        db.sql("UPDATE missions SET state = 'EXPIRED', finished_at = now() WHERE global AND state = 'OPEN'").update();
    }

    Route route(LatLon from, LatLon to) {
        return new Route(1000, travelMillis, new double[][] {{from.lon(), from.lat()}, {to.lon(), to.lat()}},
                new long[] {0, travelMillis});
    }

    static ConditionFactory eventually() {
        return await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(40));
    }

    static String uniqueName() {
        return "t" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    record Response(int status, JsonNode body) {
    }

    /** Ein Browser-Ersatz mit eigenem Cookie-Speicher und CSRF-Header. */
    final class Client {
        final CookieManager cookies = new CookieManager();
        final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
        final String name = uniqueName();
        long id;

        String cookie(String cookieName) {
            return cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(cookieName))
                    .map(java.net.HttpCookie::getValue).findFirst().orElse(null);
        }

        Response send(String method, String path, Object body, boolean csrf) {
            try {
                var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                        .header("Content-Type", "application/json")
                        .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                                : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)));
                if (csrf && !method.equals("GET")) {
                    if (cookie("XSRF-TOKEN") == null) {
                        send("GET", "/api/v1/config", null, false);
                    }
                    request.header("X-XSRF-TOKEN", cookie("XSRF-TOKEN"));
                }
                var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
                String text = response.body();
                return new Response(response.statusCode(), text.isBlank() ? null : mapper.readTree(text));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        Response get(String path) {
            return send("GET", path, null, false);
        }

        Response post(String path, Object body) {
            return send("POST", path, body, true);
        }

        Response register() {
            Response response = post("/api/v1/auth/register",
                    Map.of("name", name, "email", name + "@example.org", "password", PASSWORD));
            if (response.status() == 200) {
                id = response.body().get("id").asLong();
            }
            return response;
        }

        /** Berufsfeuerwehr mit vier Stellplätzen, damit Tests ohne Umweg mehrere Fahrzeuge kaufen können. */
        Response build(LatLon at) {
            Response response = post("/api/v1/buildings",
                    Map.of("type", "feuerwache", "name", "Wache", "lat", at.lat(), "lon", at.lon()));
            if (response.status() == 200) {
                db.sql("UPDATE buildings SET bonus_slots = 3 WHERE id = :id")
                        .param("id", response.body().get("id").asLong()).update();
            }
            return response;
        }

        Response buy(long buildingId, String type) {
            return post("/api/v1/buildings/" + buildingId + "/vehicles", Map.of("type", type));
        }

        Response alarm(long missionId, Long... vehicleIds) {
            return post("/api/v1/missions/" + missionId + "/alarm", Map.of("vehicleIds", List.of(vehicleIds)));
        }

        Response redirect(long missionId, Long... vehicleIds) {
            return post("/api/v1/missions/" + missionId + "/alarm",
                    Map.of("vehicleIds", List.of(vehicleIds), "redirect", true));
        }

        Response followUp(long missionId, Long... vehicleIds) {
            return post("/api/v1/missions/" + missionId + "/alarm",
                    Map.of("vehicleIds", List.of(vehicleIds), "followUp", true));
        }

        Response report(long missionId, String text) {
            return post("/api/v1/missions/" + missionId + "/reports", Map.of("text", text));
        }

        Response recall(long missionId, Long... vehicleIds) {
            return post("/api/v1/missions/" + missionId + "/recall", Map.of("vehicleIds", List.of(vehicleIds)));
        }
    }

    Client player() {
        Client client = new Client();
        assertThat(client.register().status()).isEqualTo(200);
        return client;
    }

    long station(Client client) {
        Response response = client.build(BERLIN);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body().get("id").asLong();
    }

    long vehicle(Client client, long stationId) {
        return vehicle(client, stationId, "lf-20");
    }

    /** Testvorlage mit kurzer Dauer; die ID stammt von einer echten Vorlage (Fremdschlüssel). */
    long mission(Client client, int durationSeconds, long credits) {
        return mission(client, ONE_LF, durationSeconds, credits, List.of(), List.of());
    }

    long mission(Client client, String requirements, int durationSeconds, long credits, List<Escalation> escalations,
                 List<Reinforcement> reinforcements) {
        long templateId = catalog.missionTemplates().get(0).id();
        var template = new MissionTemplate(templateId, "test", "Testeinsatz", "Test", "fire", requirements,
                durationSeconds, credits, mapper.createObjectNode(), List.of("ADDRESS"), 1, escalations,
                reinforcements, PersonGroup.NONE, PersonGroup.NONE, null);
        return missions.create(client.id, template, SCENE, "Teststraße 1");
    }

    long vehicle(Client client, long stationId, String type) {
        VehicleType wanted = catalog.vehicleTypes().stream().filter(t -> t.key().equals(type)).findFirst().orElseThrow();
        // Volle Besatzung mit allen Pflichtausbildungen, unabhängig vom Grundpersonal der Wache.
        for (int i = 0; i < wanted.maxCrew(); i++) {
            db.sql("INSERT INTO personnel (user_id, building_id, name, trainings_json) "
                            + "VALUES (:user, :building, 'Testkraft', :trainings::jsonb)")
                    .param("user", client.id).param("building", stationId)
                    .param("trainings", i == 0 ? mapper.valueToTree(wanted.requiredTrainings().stream()
                            .map(Catalog.TrainingNeed::key).toList()).toString() : "[]").update();
        }
        Response response = client.buy(stationId, type);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(response.body().get("status").asInt()).isEqualTo(2);
        return response.body().get("id").asLong();
    }

    /** Der Einsatz so, wie ihn der Client aus dem Gesamtzustand liest. */
    JsonNode missionView(Client client, long missionId) {
        Response state = client.get("/api/v1/state");
        assertThat(state.status()).isEqualTo(200);
        for (JsonNode mission : state.body().get("missions")) {
            if (mission.get("id").asLong() == missionId) {
                return mission;
            }
        }
        throw new AssertionError("Einsatz " + missionId + " fehlt im Zustand");
    }

    Instant workEndsAt(long missionId) {
        return db.sql("SELECT work_ends_at FROM missions WHERE id = :id").param("id", missionId)
                .query((rs, i) -> Optional.ofNullable(rs.getObject(1, OffsetDateTime.class))
                        .map(OffsetDateTime::toInstant))
                .single().orElse(null);
    }

    <T> T value(String sql, long id, Class<T> type) {
        return db.sql(sql).param("id", id).query(type).single();
    }

    Callable<Integer> vehicleStatus(long vehicleId) {
        return () -> value("SELECT status FROM vehicles WHERE id = :id", vehicleId, Integer.class);
    }

    String missionState(long missionId) {
        return value("SELECT state FROM missions WHERE id = :id", missionId, String.class);
    }

    /** Kontostand ohne die Prämien für Aufstiege. */
    long earned(Client client) {
        return credits(client) - value("SELECT coalesce(sum(amount), 0) FROM transactions WHERE ref_type = 'rank' AND user_id = :id",
                client.id, Long.class);
    }

    long credits(Client client) {
        return value("SELECT credits FROM users WHERE id = :id", client.id, Long.class);
    }
}
