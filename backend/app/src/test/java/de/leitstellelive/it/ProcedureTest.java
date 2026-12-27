package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog.Procedure;
import de.leitstellelive.content.Extra;
import de.leitstellelive.missions.MissionDevelopment;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Besondere Abläufe: Abschnitte vor der Arbeit, Zusatzhilfe, Amtshilfe, Kolonne und Überraschungen. */
class ProcedureTest extends StaffFixtures {

    @org.springframework.beans.factory.annotation.Autowired
    private de.leitstellelive.missions.MissionGenerator generator;
    private Client player;

    @Autowired
    MissionDevelopment development;

    @BeforeEach
    void defaults() {
        travelMillis = 50;
        player = rich();
        settings.set("feature.procedures", true);
        settings.set("procedure.closureSeconds", 180);
        settings.set("procedure.closurePoliceSeconds", 120);
        settings.set("procedure.closureRailSeconds", 60);
        settings.set("aid.seconds", 300);
        settings.set("aid.liaisonSeconds", 120);
        settings.set("aid.convoySpeed", 1.25);
        settings.set("missions.extraBonus", 0.1);
        settings.set("missions.breathingSpeed", 0.2);
    }

    private long special(String org, String requirements, int seconds, Procedure procedure, List<Extra> extras, List<Escalation> escalations) {
        var template = new MissionTemplate(catalog.missionTemplates().get(0).id(), "test", "Testeinsatz", "Test", org, requirements, seconds, 1000,
                mapper.createObjectNode(), List.of("ADDRESS"), 1, escalations, List.of(), PersonGroup.NONE, PersonGroup.NONE, null,
                List.of(), procedure, extras);
        return missions.create(player.id, template, SCENE, "Teststraße 1");
    }

    private JsonNode view(long mission) {
        return missionView(player, mission);
    }

    /** Lässt den laufenden Abschnitt sofort enden. */
    private void skipPhase(long mission) {
        db.sql("""
                UPDATE missions SET phases_json = (SELECT jsonb_agg(CASE WHEN p->>'endsAt' IS NOT NULL
                    THEN jsonb_set(p, '{endsAt}', to_jsonb(to_char(now() at time zone 'UTC' - interval '1 second', 'YYYY-MM-DD"T"HH24:MI:SS"Z"'))) ELSE p END ORDER BY n)
                    FROM jsonb_array_elements(phases_json) WITH ORDINALITY x(p, n)) WHERE id = :id""").param("id", mission).update();
        missions.phase(mission);
    }

    private List<String> reports(long mission) {
        return db.sql("SELECT text FROM mission_reports WHERE mission_id = :id ORDER BY id").param("id", mission).query(String.class).list();
    }

    private long car() {
        return vehicle(player, station(player));
    }

    /** Kaserne ohne den langen Weg dorthin. */
    private long barracks(String... extensions) {
        long id = station(player);
        db.sql("UPDATE buildings SET type_id = (SELECT id FROM building_types WHERE key = 'kaserne'), bonus_slots = 20, extensions_json = :e::jsonb WHERE id = :id")
                .param("e", mapper.valueToTree(List.of(extensions)).toString()).param("id", id).update();
        return id;
    }

    private Instant departs(long vehicle) {
        return db.sql("SELECT depart_at FROM vehicles WHERE id = :id").param("id", vehicle).query(OffsetDateTime.class).single().toInstant();
    }

    private Instant arrives(long vehicle) {
        return db.sql("SELECT arrive_at FROM vehicles WHERE id = :id").param("id", vehicle).query(OffsetDateTime.class).single().toInstant();
    }

    @Test
    void theTrackIsClosedBeforeTheWorkBegins() {
        long car = car();
        long mission = special("fire", ONE_LF, 300, Procedure.CLOSURE, List.of(), List.of());
        assertThat(view(mission).get("phases").get(0).get("kind").asText()).isEqualTo("CLOSURE");
        player.alarm(mission, car);
        awaitStatus(car, 4);
        eventually().untilAsserted(() -> assertThat(view(mission).get("phases").get(0).has("endsAt")).isTrue());
        assertThat(view(mission).has("workEndsAt")).isFalse();
        Instant end = Instant.parse(view(mission).get("phases").get(0).get("endsAt").asText());
        assertThat(Duration.between(Instant.now(), end).toSeconds()).as("ohne Polizei").isBetween(165L, 180L);
        assertThat(value("SELECT count(*) FROM missions WHERE id = :id AND jsonb_path_exists(phases_json, '$[*] ? (@.endsAt != null)')", mission, Long.class)).isEqualTo(1);

        player.recall(mission, car);
        assertThat(view(mission).get("phases").get(0).has("endsAt")).as("ohne Kräfte ruht es").isFalse();
        awaitStatus(car, 2);
        player.alarm(mission, car);
        awaitStatus(car, 4);
        eventually().untilAsserted(() -> assertThat(view(mission).get("phases").get(0).has("endsAt")).isTrue());
        skipPhase(mission);
        assertThat(view(mission).has("workEndsAt")).isTrue();
        assertThat(Duration.between(Instant.now(), workEndsAt(mission)).toSeconds()).as("die volle Arbeit").isBetween(290L, 300L);
        assertThat(reports(mission)).anyMatch(r -> r.contains("gesperrt"));
    }

    @Test
    void theBombIsDefusedOnlyWithEveryoneThere() {
        long car = car();
        long second = vehicle(player, value("SELECT building_id FROM vehicles WHERE id = :id", car, Long.class), "elw-1");
        long mission = special("eod", "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":1},{\"type\":\"vehicle\",\"role\":\"ELW1\",\"count\":1}]", 1000,
                Procedure.BOMB, List.of(), List.of());
        assertThat(view(mission).get("phases")).hasSize(3);
        assertThat(view(mission).get("workRemainingMs").asLong()).isEqualTo(150_000);
        player.alarm(mission, car);
        awaitStatus(car, 4);
        eventually().untilAsserted(() -> assertThat(view(mission).get("phases").get(0).has("endsAt")).isTrue());
        skipPhase(mission);
        skipPhase(mission);
        assertThat(view(mission).get("phases").get(2).has("endsAt")).as("es fehlt noch jemand").isFalse();
        player.alarm(mission, second);
        awaitStatus(second, 4);
        eventually().untilAsserted(() -> assertThat(view(mission).get("phases").get(2).has("endsAt")).isTrue());
        skipPhase(mission);
        assertThat(view(mission).has("workEndsAt")).isTrue();
        assertThat(reports(mission)).anyMatch(r -> r.contains("entschärft"));
    }

    @Test
    void additionalHelpPaysExtra() {
        long car = car();
        long station = building(player, "rettungswache", "Rettungswache");
        vehicle(player, station, "rtw");
        db.sql("UPDATE buildings SET extensions_json = '[\"krisenintervention\"]', bonus_slots = 20 WHERE id = :id").param("id", station).update();
        long helper = vehicle(player, station, "psnv-wagen");
        long mission = special("fire", ONE_LF, 1, null, List.of(Extra.PSNV), List.of());
        assertThat(view(mission).get("extras").get(0).get("there").asBoolean()).isFalse();
        long before = earned(player);
        player.alarm(mission, car, helper);
        eventually().untilAsserted(() -> assertThat(missionState(mission)).isEqualTo("DONE"));
        assertThat(earned(player) - before).isEqualTo(1100);

        long plain = special("fire", ONE_LF, 1, null, List.of(Extra.PSNV), List.of());
        awaitStatus(car, 2);
        long then = earned(player);
        player.alarm(plain, car);
        eventually().untilAsserted(() -> assertThat(missionState(plain)).as("geht auch ohne").isEqualTo("DONE"));
        assertThat(earned(player) - then).isEqualTo(1000);
    }

    /** Volle Flaschen vor Ort: Die Trupps arbeiten schneller und der Einsatz zahlt mehr. */
    @Test
    void freshAirSpeedsUpTheWork() {
        long car = car();
        long station = value("SELECT building_id FROM vehicles WHERE id = :id", car, Long.class);
        long supply = vehicle(player, station, "gw-atemschutz");
        long mission = special("fire", ONE_LF, 300, null, List.of(Extra.BREATHING), List.of());
        player.alarm(mission, car);
        awaitStatus(car, 4);
        eventually().untilAsserted(() -> assertThat(Duration.between(Instant.now(), workEndsAt(mission)).toSeconds()).isBetween(285L, 300L));
        player.alarm(mission, supply);
        awaitStatus(supply, 4);
        eventually().untilAsserted(() -> assertThat(Duration.between(Instant.now(), workEndsAt(mission)).toSeconds()).isBetween(235L, 250L));
        assertThat(view(mission).get("extras").get(0).get("there").asBoolean()).isTrue();

        // Wer ihn gleich mitschickt, muss nichts nachliefern.
        db.sql("UPDATE missions SET reinforcement_json = :r::jsonb WHERE id = :id").param("id", mission)
                .param("r", "{\"probability\": 1, \"text\": \"Nachschub\", \"requirements\": [{\"type\": \"vehicle\", \"role\": \"GWA\", \"count\": 1}], \"credits\": 500}").update();
        development.reinforce(mission);
        assertThat(view(mission).get("credits").asLong()).isEqualTo(1000);
        assertThat(view(mission).get("requirements")).hasSize(1);

        long plain = special("fire", ONE_LF, 300, null, List.of(), List.of());
        long other = vehicle(player, station);
        long second = vehicle(player, station, "gw-atemschutz");
        player.alarm(plain, other, second);
        awaitStatus(other, 4);
        awaitStatus(second, 4);
        assertThat(Duration.between(Instant.now(), workEndsAt(plain)).toSeconds()).as("ohne Atemschutz kein Vorteil").isGreaterThan(280);
    }

    @Test
    void theArmyWaitsForItsApproval() {
        long base = barracks("feldjaeger", "aufklaerungstrupp");
        long truck = vehicle(player, base, "bw-lkw-5t");
        long mission = special("fire", ONE_LF, 300, null, List.of(), List.of());
        Instant now = Instant.now();
        player.alarm(mission, truck);
        assertThat(Duration.between(now, departs(truck)).toSeconds()).isBetween(295L, 302L);
        assertThat(view(mission).has("aidUntil")).isTrue();
        assertThat(reports(mission)).anyMatch(r -> r.contains("Amtshilfe"));

        long own = special("bundeswehr", ONE_LF, 300, null, List.of(), List.of());
        long second = vehicle(player, base, "bw-lkw-5t");
        player.alarm(own, second);
        assertThat(Duration.between(Instant.now(), departs(second)).toSeconds()).as("eigene Einsätze").isLessThan(5);
        assertThat(view(own).has("aidUntil")).isFalse();
    }

    @Test
    void militaryPoliceLeadTheConvoy() {
        long base = barracks("feldjaeger");
        long lead = vehicle(player, base, "bw-feldjaeger");
        long first = vehicle(player, base, "bw-lkw-5t");
        long second = vehicle(player, base, "bw-wolf");
        travelMillis = 600_000;
        long mission = special("bundeswehr", ONE_LF, 300, null, List.of(), List.of());
        player.alarm(mission, first, lead, second);
        assertThat(departs(lead)).isBefore(departs(first));
        assertThat(departs(first)).isBefore(departs(second));
        long trip = Duration.between(departs(lead), arrives(lead)).toMillis();
        assertThat(Duration.between(departs(second), arrives(second)).toMillis()).isCloseTo(trip, org.assertj.core.data.Offset.offset(5L));
    }

    @Test
    void onlySomeVehiclesAreOnStandby() {
        settings.set("aid.standby", 1);
        long base = barracks();
        long first = vehicle(player, base, "bw-lkw-5t");
        long second = vehicle(player, base, "bw-lkw-5t");
        assertThat(value("SELECT standby FROM vehicles WHERE id = :id", first, Boolean.class)).isTrue();
        assertThat(value("SELECT standby FROM vehicles WHERE id = :id", second, Boolean.class)).isFalse();
        assertThat(player.send("PUT", "/api/v1/vehicles/" + second + "/standby", Map.of("standby", true), true).status()).isEqualTo(409);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + first + "/standby", Map.of("standby", false), true).status()).isEqualTo(200);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + second + "/standby", Map.of("standby", true), true).status()).isEqualTo(200);
        assertThat(rich().send("PUT", "/api/v1/vehicles/" + second + "/standby", Map.of("standby", false), true).status()).isEqualTo(404);
        settings.set("turnout.bundeswehrMinSeconds", 300);
        settings.set("turnout.bundeswehrMaxSeconds", 300);
        long mission = special("bundeswehr", ONE_LF, 300, null, List.of(), List.of());
        player.alarm(mission, first, second);
        assertThat(Duration.between(departs(second), departs(first)).toSeconds()).isBetween(298L, 302L);
        settings.set("aid.standby", 6);
    }

    private static final String TWO_LF = ONE_LF.replace("\"count\":1", "\"count\":2");

    private JsonNode onMap(long vehicle) {
        for (JsonNode v : player.get("/api/v1/state").body().get("vehicles")) {
            if (v.get("id").asLong() == vehicle) {
                return v;
            }
        }
        throw new AssertionError("Fahrzeug fehlt");
    }

    /** Zum Einsatz geht es sofort, überallhin sonst mit 60 km/h. */
    private void chaseRoads() {
        settings.set("procedure.chaseSeconds", 60);
        settings.set("procedure.chaseMaxSeconds", 600);
        routing.routes = (from, to) -> java.util.Optional.of(de.leitstellelive.routing.Route.straight(from, to, to.equals(SCENE) ? 1_000_000 : 60));
    }

    private double fromScene(JsonNode mission) {
        return Math.hypot(mission.get("lat").asDouble() - SCENE.lat(), mission.get("lon").asDouble() - SCENE.lon());
    }

    @Test
    void patrolsFollowTheFleeingCarUntilItStops() {
        chaseRoads();
        long first = car();
        long second = car();
        long mission = special("police", TWO_LF, 300, Procedure.CHASE, List.of(), List.of());
        player.alarm(mission, first);
        eventually().untilAsserted(() -> assertThat(view(mission).hasNonNull("flight")).isTrue());
        JsonNode chasing = onMap(first);
        assertThat(chasing.get("status").asInt()).isEqualTo(4);
        assertThat(chasing.get("route").get("emergency").asBoolean()).isTrue();
        Instant end = Instant.parse(view(mission).get("flight").get("arriveAt").asText());
        assertThat(Instant.parse(chasing.get("arriveAt").asText())).isAfter(end);
        assertThat(view(mission).get("phases").get(0).has("endsAt")).as("einer allein stoppt ihn nicht").isFalse();

        // Der Weg der Flucht steht fest, die zweite Streife braucht jetzt auch zum fahrenden Wagen keine Zeit.
        routing.routes = (from, to) -> java.util.Optional.of(de.leitstellelive.routing.Route.straight(from, to, 1_000_000));
        player.alarm(mission, second);
        eventually().untilAsserted(() -> assertThat(view(mission).get("phases").get(0).hasNonNull("endsAt")).isTrue());
        // So, als wären beide schon eine Weile unterwegs.
        for (String at : List.of("departAt", "arriveAt")) {
            db.sql("UPDATE missions SET flight_json = jsonb_set(flight_json, ARRAY[:at], to_jsonb(to_char((flight_json->>:at)::timestamptz at time zone 'UTC' - interval '100 seconds', "
                    + "'YYYY-MM-DD\"T\"HH24:MI:SS.MS\"Z\"'))) WHERE id = :id").param("at", at).param("id", mission).update();
        }
        db.sql("UPDATE vehicles SET depart_at = depart_at - interval '98 seconds', arrive_at = arrive_at - interval '98 seconds' WHERE id IN (:ids)")
                .param("ids", List.of(first, second)).update();
        skipPhase(mission);
        assertThat(view(mission).hasNonNull("flight")).isFalse();
        assertThat(fromScene(view(mission))).isGreaterThan(0.005);
        assertThat(reports(mission)).contains("Der Wagen ist gestoppt.");
        eventually().untilAsserted(() -> {
            assertThat(onMap(first).get("status").asInt()).isEqualTo(4);
            assertThat(onMap(second).get("status").asInt()).isEqualTo(4);
            assertThat(view(mission).hasNonNull("workEndsAt")).isTrue();
        });
        assertThat(onMap(first).hasNonNull("route")).isFalse();
        assertThat(onMap(first).get("lat").asDouble()).isCloseTo(view(mission).get("lat").asDouble(), org.assertj.core.data.Offset.offset(1e-4));
    }

    @Test
    void theDriverGivesUpAtTheEndOfHisWay() {
        chaseRoads();
        settings.set("procedure.chaseMaxSeconds", 1);
        long car = car();
        long mission = special("police", TWO_LF, 300, Procedure.CHASE, List.of(), List.of());
        player.alarm(mission, car);
        eventually().untilAsserted(() -> assertThat(reports(mission)).contains("Der Fahrer gibt auf und hält von selbst an."));
        JsonNode view = view(mission);
        assertThat(view.hasNonNull("flight")).isFalse();
        assertThat(view.hasNonNull("workEndsAt")).as("eine Streife fehlt").isFalse();
        assertThat(fromScene(view)).isGreaterThan(0);
    }

    /** Der Fluchtweg endet in einer Sackgasse und führt dieselbe Straße zurück. */
    @Test
    void whoStandsBehindTheStoppedCarStaysThere() {
        chaseRoads();
        settings.set("procedure.chaseSeconds", 600);
        double[] turn = {SCENE.lon() + 0.02, SCENE.lat()};
        double[] stop = {SCENE.lon() + 0.01, SCENE.lat()};
        var way = new de.leitstellelive.routing.Route(3000, 90_000, new double[][] {{SCENE.lon(), SCENE.lat()}, turn, stop}, new long[] {0, 60_000, 90_000});
        long car = car();
        long mission = special("police", TWO_LF, 300, Procedure.CHASE, List.of(), List.of());
        player.alarm(mission, car);
        eventually().untilAsserted(() -> assertThat(view(mission).hasNonNull("flight")).isTrue());
        Instant start = Instant.now().minusSeconds(200).truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
        db.sql("UPDATE missions SET flight_json = :f::jsonb WHERE id = :id").param("id", mission)
                .param("f", mapper.valueToTree(java.util.Map.of("route", way, "departAt", start.toString(), "arriveAt", start.plusSeconds(90).toString(), "over", false)).toString()).update();
        db.sql("UPDATE vehicles SET route_json = NULL, depart_at = NULL, arrive_at = NULL, geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography WHERE id = :id")
                .param("lon", stop[0]).param("lat", stop[1]).param("id", car).update();
        missions.chase(mission);
        assertThat(reports(mission)).contains("Der Fahrer gibt auf und hält von selbst an.");
        assertThat(onMap(car).get("status").asInt()).isEqualTo(4);
        assertThat(onMap(car).hasNonNull("route")).isFalse();
    }

    @Test
    void guardsLastByTheClockAndPayForIt() {
        settings.set("guard.longShare", 1.0);
        settings.set("guard.fleet", 1);
        settings.set("guard.minMinutes", 90);
        settings.set("guard.maxMinutes", 90);
        settings.set("guard.creditsPerMinute", 10);
        assertThat(view(special("fire", TWO_LF, 300, Procedure.GUARD, List.of(), List.of())).get("durationSeconds").asInt()).as("zu wenige Fahrzeuge").isEqualTo(300);
        car();
        car();
        long mission = special("fire", TWO_LF, 300, Procedure.GUARD, List.of(), List.of());
        JsonNode view = view(mission);
        assertThat(view.get("guard").asBoolean()).isTrue();
        assertThat(view.get("durationSeconds").asInt()).isEqualTo(5400);
        assertThat(view.get("credits").asLong()).isEqualTo(1000 + 90 * 2 * 10);
        // Läuft sie, macht sie Platz für den nächsten Einsatz.
        db.sql("UPDATE missions SET building_id = (SELECT min(id) FROM buildings WHERE user_id = :u) WHERE id = :id").param("u", player.id).param("id", mission).update();
        assertThat(generator.open(player.id).values()).containsExactly(1L);
        db.sql("UPDATE missions SET work_ends_at = now() + interval '1 hour' WHERE id = :id").param("id", mission).update();
        assertThat(generator.open(player.id)).isEmpty();
        settings.set("guard.longShare", 0.0);
        assertThat(view(special("fire", TWO_LF, 300, Procedure.GUARD, List.of(), List.of())).get("durationSeconds").asInt()).isEqualTo(300);
    }

    @Test
    void aFalseAlarmShowsOnArrival() {
        long car = car();
        long mission = special("fire", ONE_LF, 300, null, List.of(Extra.TOW), List.of());
        db.sql("UPDATE missions SET surprise = 'FALSE' WHERE id = :id").param("id", mission).update();
        assertThat(view(mission).has("surprise")).as("verrät nichts").isFalse();
        player.alarm(mission, car);
        awaitStatus(car, 4);
        eventually().untilAsserted(() -> assertThat(view(mission).get("keyword").asText()).isEqualTo("Fehlalarm"));
        assertThat(view(mission).get("credits").asLong()).isEqualTo(400);
        assertThat(view(mission).get("requirements")).isEmpty();
        assertThat(Duration.between(Instant.now(), workEndsAt(mission)).toSeconds()).isBetween(50L, 60L);

        long milder = special("fire", ONE_LF, 300, null, List.of(), List.of());
        db.sql("UPDATE missions SET surprise = 'MILD' WHERE id = :id").param("id", milder).update();
        long other = car();
        player.alarm(milder, other);
        awaitStatus(other, 4);
        eventually().untilAsserted(() -> assertThat(view(milder).get("credits").asLong()).isEqualTo(750));
        assertThat(view(milder).get("keyword").asText()).isEqualTo("Testeinsatz");
    }

    @Test
    void surplusVehiclesGoHome() {
        travelMillis = 600_000;
        long needed = car();
        long extra = vehicle(player, value("SELECT building_id FROM vehicles WHERE id = :id", needed, Long.class), "lf-20");
        long mission = special("fire", ONE_LF, 300, null, List.of(), List.of());
        player.alarm(mission, needed, extra);
        assertThat(player.post("/api/v1/missions/" + mission + "/recall-surplus", Map.of()).body().get("vehicles").asInt()).isEqualTo(1);
        assertThat(db.sql("SELECT count(*) FROM vehicles WHERE id IN (:ids) AND status = 3").param("ids", List.of(needed, extra)).query(Integer.class).single()).isEqualTo(1);
        assertThat(player.post("/api/v1/missions/" + mission + "/recall-surplus", Map.of()).body().get("vehicles").asInt()).isZero();
    }

    @Test
    void withoutLightsTheTripTakesLonger() {
        travelMillis = 600_000;
        long car = car();
        long mission = special("fire", ONE_LF, 300, null, List.of(), List.of());
        assertThat(player.send("POST", "/api/v1/missions/" + mission + "/alarm", Map.of("vehicleIds", List.of(car), "lights", false), true).status())
                .isEqualTo(200);
        long slow = Duration.between(departs(car), arrives(car)).toMillis();
        long other = car();
        player.alarm(mission, other);
        long fast = Duration.between(departs(other), arrives(other)).toMillis();
        assertThat(slow).isGreaterThan(fast);
    }
}
