package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.users.Role;
import de.leitstellelive.vehicles.Journeys;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Häufigkeit neuer Einsätze, Arbeitstempo und die Bremsen dazu. */
class TempoTest extends AdminFixtures {

    @Autowired
    Journeys journeys;

    @Autowired
    MissionGenerator generator;

    @AfterEach
    void restore() {
        Map.of("weather.slowdown", 0.2, "game.maxSpeed", 5, "missions.workFactor", 1, "routing.speedFactor", 1,
                "night.missionsFactor", nightFactor).forEach(settings::set);
    }

    private double nightFactor;

    @BeforeEach
    void remember() {
        nightFactor = settings.getDouble("night.missionsFactor");
    }

    private Response tempo(Client client, double speed, int maxOpen, boolean pauseAway) {
        return put(client, "/api/v1/me/tempo", Map.of("speed", speed, "maxOpen", maxOpen, "pauseAway", pauseAway));
    }

    private double workSpeed(long mission) {
        return value("SELECT work_speed FROM missions WHERE id = :id", mission, Double.class);
    }

    private int missions(Client client) {
        return value("SELECT count(*) FROM missions WHERE user_id = :id", client.id, Integer.class);
    }

    /** Ein Lauf von Hand. Den eigenen Job des Spielers gibt es dabei nicht. */
    private Instant run(Client client) {
        db.sql("DELETE FROM jobs WHERE type = 'mission.generate' AND ref_id = :id").param("id", client.id).update();
        return generator.run(client.id);
    }

    @Test
    void playersChooseTheirTempoWithinTheLimits() {
        Client player = player();
        JsonNode saved = tempo(player, 0.25, 5, true).body();
        assertThat(saved.get("gameSpeed").asDouble()).isEqualTo(0.25);
        assertThat(saved.at("/tempo/maxOpen").asInt()).isEqualTo(5);
        assertThat(saved.at("/tempo/pauseAway").asBoolean()).isTrue();

        assertThat(tempo(player, 1.1, 0, false).status()).as("keine Stufe").isEqualTo(400);
        assertThat(tempo(player, 1, -1, false).status()).isEqualTo(400);
        assertThat(tempo(player, 10, 0, false).status()).as("über der Grenze").isEqualTo(409);

        Client owner = admin(Role.OWNER);
        ok(put(owner, ADMIN + "/system/settings", Map.of("game.maxSpeed", 10)));
        ok(tempo(player, 10, 0, false));
        ok(put(owner, ADMIN + "/system/settings", Map.of("game.maxSpeed", 2)));
        ok(tempo(player, 10, 3, false));
    }

    @Test
    void teamSetsTheTempoForEveryone() {
        settings.set("missions.workFactor", 3);
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 600, 100);
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        assertThat(workSpeed(mission)).isEqualTo(3);
    }

    /** Wie in der Migration V57: Wer schneller gearbeitet hat, macht mit dem gemeinsamen Tempo weiter. */
    @Test
    void runningWorkSwitchesToTheCommonPace() {
        settings.set("missions.workFactor", 3);
        Client player = player();
        long mission = mission(player, 600, 100);
        player.alarm(mission, vehicle(player, station(player)));
        eventually().until(() -> workEndsAt(mission) != null);
        double before = Duration.between(Instant.now(), workEndsAt(mission)).toMillis();
        settings.set("missions.workFactor", 1);
        db.sql("INSERT INTO jobs (type, ref_id, run_at) VALUES ('mission.pace', :id, now())").param("id", player.id).update();
        eventually().until(() -> workSpeed(mission) == 1);
        assertThat(Duration.between(Instant.now(), workEndsAt(mission)).toMillis() / before).isBetween(2.8, 3.1);
    }

    @Test
    void theIntervalFollowsTheChosenSpeed() {
        Client player = player();
        vehicle(player, station(player));
        double interval = settings.getDouble("missions.intervalSeconds");
        settings.set("night.missionsFactor", 1);
        ok(tempo(player, 0.25, 0, false));
        assertThat(Duration.between(Instant.now(), run(player)).toSeconds() / interval).isBetween(2.7, 5.3);
        ok(tempo(player, 5, 0, false));
        assertThat(Duration.between(Instant.now(), run(player)).toSeconds() / interval).isBetween(0.1, 0.3);
        ok(tempo(player, 0, 0, false));
        assertThat(run(player)).isNull();
    }

    /** Auch bearbeitete Einsätze zählen, sonst wächst die Liste über die eigene Grenze hinaus. */
    @Test
    void theOwnLimitCountsAllOpenMissions() {
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
        Client player = player();
        long vehicle = vehicle(player, station(player));
        ok(tempo(player, 1, 2, false));
        long first = mission(player, 600, 100);
        mission(player, 600, 100);
        int before = missions(player);
        assertThat(run(player)).as("der nächste Versuch steht fest").isNotNull();
        assertThat(missions(player)).isEqualTo(before);

        player.alarm(first, vehicle);
        run(player);
        assertThat(missions(player)).as("alarmiert ist nicht erledigt").isEqualTo(before);

        db.sql("UPDATE missions SET special = 'ADMIN' WHERE id = :id").param("id", first).update();
        run(player);
        assertThat(missions(player)).as("Extras vom Team belegen keinen Platz").isEqualTo(before + 1);
        run(player);
        assertThat(missions(player)).isEqualTo(before + 1);
    }

    @Test
    void nothingNewForThoseWhoLeft() {
        Client player = player();
        vehicle(player, station(player));
        db.sql("UPDATE users SET last_seen = now() - interval '4 minutes' WHERE id = :id").param("id", player.id).update();
        assertThat(run(player)).as("sonst geht es noch etwas weiter").isNotNull();
        db.sql("UPDATE users SET pause_away = true WHERE id = :id").param("id", player.id).update();
        assertThat(run(player)).isNull();
    }

    @Test
    void theServerSpeedsUpAllTrips() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, 600, 100);
        routing.routes = (from, to) -> java.util.Optional.of(de.leitstellelive.routing.Route.straight(from, to, 1));
        settings.set("routing.speedFactor", 2);
        player.alarm(mission, vehicle);
        double fast = seconds(vehicle);
        long slow = vehicle(player, value("SELECT building_id FROM vehicles WHERE id = :id", vehicle, Long.class));
        settings.set("routing.speedFactor", 1);
        player.alarm(mission, slow);
        assertThat(seconds(slow) / fast).isBetween(1.9, 2.1);
    }

    private double seconds(long vehicle) {
        return value("SELECT extract(epoch FROM arrive_at - depart_at)::float8 FROM vehicles WHERE id = :id", vehicle, Double.class);
    }

    /** Mit echtem Anfahren und Bremsen passt auch die Schätzung vor dem Alarmieren zur späteren Fahrt. */
    @Test
    void estimatesMatchTheRealTrip() {
        settings.set("speed.capped", true);
        settings.set("speed.smooth", true);
        settings.set("weather.slowdown", 0);
        // 4 km durch die Stadt, der Routing-Dienst rechnet mit 45 km/h. Alle 250 Meter eine Kreuzung.
        double[][] points = new double[17][];
        long[] times = new long[17];
        for (int i = 0; i < 17; i++) {
            points[i] = new double[] {13.4, 52.5 + i * 250 / 111_195.0};
            times[i] = i * 20_000L;
        }
        routing.routes = (from, to) -> Optional.of(new Route(4000, times[16], points, times, java.util.stream.IntStream.range(1, 16).toArray(), false));
        routing.matrices = (from, to) -> from.stream().map(p -> new RoutingClient.TravelTime(4000, times[16])).toList();
        for (String key : List.of("nef", "rtw", "lf-20", "dlk-23", "abs-kran")) {
            var type = catalog.vehicleTypes().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
            for (boolean lights : new boolean[] {true, false}) {
                Route route = journeys.route(0, type, SCENE, BERLIN, lights).orElseThrow();
                long guess = journeys.times(0, List.of(new Journeys.Start(type, SCENE)), BERLIN, lights).get(0).seconds();
                assertThat(route.smooth()).isTrue();
                assertThat((double) guess * 1000 / route.timeMs()).as(key + lights + " " + route.timeMs()).isBetween(0.85, 1.25);
                assertThat(4000 * 3600.0 / route.timeMs()).as("im Schnitt " + key + lights).isBetween(lights ? 48.0 : 42.0, lights ? 75.0 : 50.0);
            }
        }
    }

    @Test
    void heavyVehiclesKeepUpWithTheTrafficOnTheMotorway() {
        settings.set("speed.capped", true);
        settings.set("weather.slowdown", 0);
        // 50 km mit 100 km/h.
        routing.matrices = (from, to) -> from.stream().map(p -> new RoutingClient.TravelTime(50_000, 1_800_000)).toList();
        for (String key : List.of("abs-tieflader", "abs-kran", "abs-plateau", "mobilkran", "ktw")) {
            var type = catalog.vehicleTypes().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
            long seconds = journeys.times(0, List.of(new Journeys.Start(type, SCENE)), SCENE, false).get(0).seconds();
            assertThat(50_000 * 3.6 / seconds).as(key).isBetween(79.0, 101.0);
        }
    }

    /** Bezahltes Umrüsten kommt auf das Höchsttempo obendrauf, auch wenn das Fahrzeug schon am Anschlag fährt. */
    @Test
    void refitsMakeEvenTheFastestTripsFaster() {
        settings.set("speed.capped", true);
        settings.set("weather.slowdown", 0);
        routing.matrices = (from, to) -> from.stream().map(p -> new RoutingClient.TravelTime(50_000, 3_600_000)).toList();
        var nef = catalog.vehicleTypes().stream().filter(t -> t.key().equals("nef")).findFirst().orElseThrow();
        var refitted = catalog.typeOf(new Catalog.Fitted() {
            @Override
            public long typeId() {
                return nef.id();
            }

            @Override
            public boolean drone() {
                return false;
            }

            @Override
            public Map<Catalog.Refit, Integer> refits() {
                return Map.of(Catalog.Refit.SPEED, 10);
            }

            @Override
            public boolean post() {
                return false;
            }
        });
        double before = journeys.times(0, List.of(new Journeys.Start(nef, SCENE)), SCENE, true).get(0).seconds();
        double after = journeys.times(0, List.of(new Journeys.Start(refitted, SCENE)), SCENE, true).get(0).seconds();
        assertThat(before / after).isBetween(1.08, 1.12);
    }
}
