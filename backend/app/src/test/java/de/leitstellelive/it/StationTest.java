package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.buildings.DutyPlan;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.staff.SalaryService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Wachenbau mit erstem Fahrzeug, Freiwillige und Berufsfeuerwehr, Ausrückzeit und Gehälter. */
class StationTest extends StaffFixtures {

    @Autowired
    SalaryService salaries;

    @Autowired
    MissionService operations;

    @Autowired
    de.leitstellelive.missions.MissionGenerator generator;

    @AfterEach
    void restoreTurnout() {
        settings.set("volunteer.turnoutMinSeconds", 45);
        settings.set("volunteer.turnoutMaxSeconds", 120);
        settings.set("volunteer.available", 0.6);
        settings.set("turnout.prealertMinutes", 15);
    }

    private Response build(Client client, String type, String vehicle, boolean volunteer) {
        Map<String, Object> body = new HashMap<>(Map.of("type", type, "name", "Wache", "lat", BERLIN.lat(),
                "lon", BERLIN.lon(), "volunteer", volunteer));
        if (vehicle != null) {
            body.put("vehicle", vehicle);
        }
        return client.post("/api/v1/buildings", body);
    }

    private long volunteers(Client client, String vehicle) {
        Response response = build(client, "feuerwache", vehicle, true);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        long id = response.body().get("id").asLong();
        onDuty(id, false);
        return id;
    }

    /** Sucht eine Zahl, mit der gerade Dienst ist oder nicht, der Test läuft ja zu jeder Tageszeit. */
    private void onDuty(long station, boolean duty) {
        Instant soon = Instant.now().plusSeconds(60);
        long seed = java.util.stream.LongStream.range(0, 100_000).filter(s -> DutyPlan.onDuty(s, Instant.now()) == duty
                && DutyPlan.onDuty(s, soon) == duty).findFirst().orElse(-1);
        org.junit.jupiter.api.Assumptions.assumeTrue(seed >= 0, "zu dieser Zeit gibt es keine Dienste");
        db.sql("UPDATE buildings SET duty_seed = :seed WHERE id = :id").param("seed", seed).param("id", station)
                .update();
    }

    private JsonNode building(Client client, long id) {
        for (JsonNode b : client.get("/api/v1/state").body().get("buildings")) {
            if (b.get("id").asLong() == id) {
                return b;
            }
        }
        throw new AssertionError("Gebäude fehlt");
    }

    private static void ok(Response response) {
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
    }

    private long only(long station) {
        return value("SELECT id FROM vehicles WHERE building_id = :id", station, Long.class);
    }

    private Response staffing(Client client, long station, boolean volunteer) {
        return client.send("PUT", "/api/v1/buildings/" + station + "/staffing", Map.of("volunteer", volunteer), true);
    }

    private Instant departAt(long vehicle) {
        return value("SELECT depart_at FROM vehicles WHERE id = :id", vehicle, java.time.OffsetDateTime.class)
                .toInstant();
    }

    @Test
    void newStationHasOneSlotAndItsFirstVehicle() {
        Client player = player();

        Response response = build(player, "feuerwache", "mlf", true);

        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(response.body().get("slots").asInt()).isEqualTo(1);
        assertThat(response.body().get("volunteer").asBoolean()).isTrue();
        long station = response.body().get("id").asLong();
        assertThat(status(only(station))).isEqualTo(2);
        assertThat(crew(only(station))).isEqualTo(6);
        assertThat(credits(player)).isEqualTo(150_000 - 50_000 - 8_500);
        assertThat(player.buy(station, "tsf").status()).isEqualTo(409);

        Response raised = player.post("/api/v1/buildings/" + station + "/level", null);
        assertThat(raised.body().get("slots").asInt()).isEqualTo(2);
        assertThat(player.buy(station, "tsf").status()).isEqualTo(200);
    }

    @Test
    void firstVehicleIsLimitedToFireEnginesAndFailsTogetherWithTheStation() {
        Client player = player();
        assertThat(build(player, "feuerwache", "rw", false).status()).isEqualTo(400);
        assertThat(build(player, "feuerwache", "gibt-es-nicht", false).status()).isEqualTo(400);
        assertThat(build(player, "rettungswache", "tsf", false).status()).isEqualTo(400);
        assertThat(build(player, "polizeirevier", null, true).status()).isEqualTo(400);
        db.sql("UPDATE users SET credits = 55000 WHERE id = :id").param("id", player.id).update();
        assertThat(build(player, "feuerwache", "hlf-20", false).status()).isEqualTo(409);

        assertThat(value("SELECT count(*) FROM buildings WHERE user_id = :id", player.id, Long.class)).isZero();
        assertThat(credits(player)).isEqualTo(55_000);
        assertThat(build(player, "feuerwache", "tsf", false).status()).isEqualTo(200);
        assertThat(credits(player)).isEqualTo(500);
    }

    @Test
    void ownerSeesWhenVolunteersAreOnDuty() {
        Client player = player();
        long volunteers = volunteers(player, "lf-20");
        long career = build(player, "rettungswache", "rtw", false).body().get("id").asLong();

        JsonNode duties = player.get("/api/v1/buildings/" + volunteers + "/duties").body();
        assertThat(duties.size()).isPositive();
        for (JsonNode duty : duties) {
            assertThat(Instant.parse(duty.get("to").asText())).isAfter(Instant.now()).isAfter(Instant.parse(duty.get("from").asText()));
        }
        // Eine Berufswache ist immer besetzt, und fremde Pläne gehen niemanden etwas an.
        assertThat(player.get("/api/v1/buildings/" + career + "/duties").status()).isEqualTo(404);
        assertThat(player().get("/api/v1/buildings/" + volunteers + "/duties").status()).isEqualTo(404);
    }

    @Test
    void thwGrowsItsAreaAndGetsMoreMissions() {
        Client player = rich();
        long station = building(player, "thw-ortsverband", "Ortsverband");
        long before = limit(player, station);
        assertThat(player.post("/api/v1/buildings/" + station + "/extensions", Map.of("key", "einsatzgebiet-2")).status()).as("erst Stufe 1").isEqualTo(409);
        db.sql("UPDATE buildings SET extensions_json = '[\"einsatzgebiet-1\", \"einsatzgebiet-2\"]' WHERE id = :id").param("id", station).update();

        assertThat(limit(player, station)).isEqualTo(before + 4);
        long fire = station(player);
        List<Double> reach = java.util.stream.DoubleStream.generate(() -> extraRadius(player, station, "thw")).limit(200).boxed().toList();
        assertThat(reach).allMatch(r -> r >= 0 && r <= 17_000).anyMatch(r -> r > 10_000);
        assertThat(extraRadius(player, station, "fire")).as("Brand mit dem THW").isZero();
        assertThat(extraRadius(player, fire, "fire")).isZero();
    }

    private double extraRadius(Client client, long station, String org) {
        return generator.extraRadius(generator.generating(client.id).stream().filter(b -> b.id() == station).findFirst().orElseThrow(),
                catalog.missionTemplates().stream().filter(t -> t.org().equals(org)).findFirst().orElseThrow());
    }

    private long limit(Client client, long station) {
        for (JsonNode row : client.get("/api/v1/statistics/stations?days=1").body()) {
            if (row.get("buildingId").asLong() == station) {
                return row.get("limit").asLong();
            }
        }
        throw new AssertionError("Wache fehlt");
    }

    /** Mit Drohne reichen zwei Piloten, auch ohne Atemschutz. Ohne sie braucht niemand die Ausbildung. */
    @Test
    void volunteersTakeTheDroneCarrierEitherWay() {
        settings.set("volunteer.available", 1);
        settings.set("volunteer.turnoutMinSeconds", 0);
        settings.set("volunteer.turnoutMaxSeconds", 0);
        Client player = rich();
        long station = volunteers(player, "lf-20");
        db.sql("UPDATE buildings SET extensions_json = '[\"drohneneinheit\"]' WHERE id = :id").param("id", station).update();
        long vehicle = bought(player, station, "mtf-drohne");
        db.sql("UPDATE personnel SET vehicle_id = NULL, trainings_json = '[]' WHERE building_id = :id").param("id", station).update();
        List<Long> people = staffOf(station);
        train(people.subList(0, 4), "agt");

        ok(player.send("PUT", "/api/v1/vehicles/" + vehicle + "/drone", Map.of("drone", false), true));
        assertThat(status(vehicle)).isEqualTo(2);
        long transport = mission(player, "[{\"type\":\"vehicle\",\"role\":\"MTF\",\"count\":1}]", 1, 100, List.of(), List.of());
        travelMillis = 100;
        ok(player.alarm(transport, vehicle));
        eventually().until(() -> missionState(transport).equals("DONE"));
        awaitStatus(vehicle, 2);

        ok(player.send("PUT", "/api/v1/vehicles/" + vehicle + "/drone", Map.of("drone", true), true));
        assertThat(status(vehicle)).isEqualTo(6);
        train(people.subList(4, 6), "drohne");
        ok(player.send("PUT", "/api/v1/vehicles/" + vehicle + "/drone", Map.of("drone", true), true));
        assertThat(status(vehicle)).isEqualTo(2);
        long search = mission(player, "[{\"type\":\"vehicle\",\"role\":\"DROHNE\",\"count\":1}]", 1, 100, List.of(), List.of());
        ok(player.alarm(search, vehicle));
        eventually().until(() -> missionState(search).equals("DONE"));
    }

    @Test
    void volunteersNeedTimeBeforeTheirVehicleLeaves() {
        settings.set("volunteer.turnoutMinSeconds", 60);
        settings.set("volunteer.turnoutMaxSeconds", 90);
        Client player = player();
        long vehicle = only(volunteers(player, "lf-20"));
        long mission = mission(player, 30, 100);
        routing.matrices = (from, to) -> from.stream()
                .map(f -> new de.leitstellelive.routing.RoutingClient.TravelTime(1000, 600)).toList();
        JsonNode times = player.get("/api/v1/missions/" + mission + "/travel-times").body();
        assertThat(times.get(0).get("seconds").asLong()).isGreaterThanOrEqualTo(75);

        Instant before = Instant.now();
        assertThat(player.alarm(mission, vehicle).body().get("alarmed")).hasSize(1);

        assertThat(status(vehicle)).isEqualTo(3);
        assertThat(Duration.between(before, departAt(vehicle)).toSeconds()).isBetween(59L, 92L);
        assertThat(value("SELECT arrive_at > depart_at FROM vehicles WHERE id = :id", vehicle, Boolean.class)).isTrue();
        // Die Hilfsfrist läuft ab dem Alarm, nicht erst ab der Abfahrt.
        assertThat(value("SELECT alarmed_at < now() FROM mission_vehicles WHERE vehicle_id = :id", vehicle,
                Boolean.class)).isTrue();
    }

    @Test
    void volunteersDriveToTheirStationOnRoads() {
        settings.set("volunteer.available", 1);
        settings.set("volunteer.turnoutMinSeconds", 60);
        settings.set("volunteer.turnoutMaxSeconds", 60);
        Client player = player();
        long station = volunteers(player, "lf-20");
        long vehicle = only(station);
        assertThat(building(player, station).has("muster")).isFalse();
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Weg", 5));

        player.alarm(mission(player, 30, 100), vehicle);

        JsonNode view = building(player, station);
        assertThat(view.get("duty").asBoolean()).isFalse();
        assertThat(view.toString()).doesNotContain("seed", "homes");
        Instant ready = Instant.parse(view.at("/muster/readyAt").asText());
        assertThat(Duration.between(ready, departAt(vehicle)).abs()).isLessThan(Duration.ofMillis(5));
        JsonNode responders = view.at("/muster/responders");
        assertThat(responders).hasSize(9).allSatisfy(r -> {
            Instant depart = Instant.parse(r.get("departAt").asText());
            Instant arrive = Instant.parse(r.get("arriveAt").asText());
            assertThat(depart).isAfter(Instant.parse(view.at("/muster/alarmedAt").asText())).isBefore(arrive);
            assertThat(arrive).isBefore(ready);
            assertThat(r.at("/route/points").size()).isGreaterThan(1);
        });

        // Für den nächsten Alarm fahren weitere Leute an, mit eigener Ausrückzeit.
        db.sql("UPDATE buildings SET bonus_slots = 3 WHERE id = :id").param("id", station).update();
        personnel.grant(station, 6, List.of());
        long second = bought(player, station, "tsf");
        Instant later = Instant.now();
        player.alarm(mission(player, 30, 100), second);
        assertThat(Duration.between(later, departAt(second)).toSeconds()).isBetween(59L, 62L);
        JsonNode after = building(player, station);
        assertThat(after.at("/muster/responders")).hasSize(9 + crew(second));
        assertThat(Duration.between(Instant.parse(after.at("/muster/readyAt").asText()), departAt(second)).abs())
                .isLessThan(Duration.ofMillis(5));
    }

    /** Auf der Wache sind sie schon, der Weg zum Fahrzeug braucht trotzdem einen Moment. */
    @Test
    void professionalsNeedAMomentToo() {
        settings.set("turnout.fireMinSeconds", 20);
        settings.set("turnout.fireMaxSeconds", 40);
        settings.set("turnout.emsMinSeconds", 5);
        settings.set("turnout.emsMaxSeconds", 5);
        Client player = player();
        db.sql("UPDATE users SET credits = 500000 WHERE id = :id").param("id", player.id).update();
        long station = build(player, "feuerwache", "lf-20", false).body().get("id").asLong();
        long ambulance = only(build(player, "rettungswache", "rtw", false).body().get("id").asLong());
        travelMillis = 60_000;
        Instant before = Instant.now();
        player.alarm(mission(player, 30, 100), only(station), ambulance);
        assertThat(Duration.between(before, departAt(only(station))).toMillis()).isBetween(19_900L, 43_000L);
        assertThat(Duration.between(before, departAt(ambulance)).toMillis()).isBetween(4_900L, 8_000L);
        assertThat(building(player, station).has("muster")).isFalse();

        // Verlegen und gleich alarmieren spart die Ausrückzeit nicht.
        long other = build(player, "feuerwache", "lf-20", false).body().get("id").asLong();
        long moved = only(other);
        db.sql("UPDATE buildings SET bonus_slots = 3 WHERE id = :id").param("id", station).update();
        Instant start = Instant.now();
        Response relocated = player.send("PUT", "/api/v1/vehicles/" + moved + "/station", Map.of("buildingId", station), true);
        assertThat(relocated.status()).as("%s", relocated.body()).isEqualTo(200);
        player.alarm(mission(player, 30, 100), moved);
        assertThat(Duration.between(start, departAt(moved)).toMillis()).isBetween(19_900L, 43_000L);
    }

    @Test
    void theThwIsVolunteerOrProfessional() {
        settings.set("volunteer.turnoutMinSeconds", 60);
        settings.set("volunteer.turnoutMaxSeconds", 60);
        Client player = player();
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(p.lat(), p.lon(), "Weg", 5));
        Map<String, Object> body = new HashMap<>(Map.of("type", "thw-ortsverband", "name", "OV", "lat", BERLIN.lat(),
                "lon", BERLIN.lon(), "volunteer", true, "area", "bergung", "vehicle", "gkw"));
        Response built = client(player, body);
        assertThat(built.status()).as("%s", built.body()).isEqualTo(200);
        assertThat(built.body().get("volunteer").asBoolean()).isTrue();
        long station = built.body().get("id").asLong();
        onDuty(station, false);
        player.alarm(mission(player, 30, 100), only(station));
        assertThat(departAt(only(station))).isAfter(Instant.now().plusSeconds(50));
        assertThat(building(player, station).at("/muster/responders")).isNotEmpty();
        // Atemschutz gibt es nur bei der Feuerwehr, die Rückmeldung nennt ihn hier nicht.
        assertThat(player.get("/api/v1/state").body().get("radio").toString()).doesNotContain("Atemschutz");

        body.put("volunteer", false);
        assertThat(client(player(), body).body().get("volunteer").asBoolean()).isFalse();
    }

    private Response client(Client client, Map<String, Object> body) {
        return client.post("/api/v1/buildings", body);
    }

    @Test
    void duringADutyPeopleAreAlreadyThere() {
        Client player = player();
        long station = volunteers(player, "lf-20");
        onDuty(station, true);
        assertThat(building(player, station).get("duty").asBoolean()).isTrue();
        Instant before = Instant.now();
        player.alarm(mission(player, 30, 100), only(station));
        assertThat(Duration.between(before, departAt(only(station))).toSeconds()).isBetween(9L, 27L);
        assertThat(building(player, station).has("muster")).isFalse();
        assertThat(player.get("/api/v1/state").body().get("radio").toString()).contains("gerade Dienst");
    }

    private Response prealert(Client client, boolean on, Long... ids) {
        return client.send("PUT", "/api/v1/vehicles/prealert", Map.of("vehicleIds", List.of(ids), "on", on), true);
    }

    /** Voralarm: Die Ausrückzeit läuft schon vor dem Alarm und gilt höchstens 15 Minuten. */
    @Test
    void aPrealertedCrewLeavesAtOnceForFifteenMinutes() {
        settings.set("turnout.fireMinSeconds", 40);
        settings.set("turnout.fireMaxSeconds", 40);
        travelMillis = 60_000;
        Client player = player();
        long vehicle = only(build(player, "feuerwache", "lf-20", false).body().get("id").asLong());
        assertThat(prealert(player(), true, vehicle).status()).isEqualTo(404);

        Instant start = Instant.now();
        Response called = prealert(player, true, vehicle);
        assertThat(called.status()).as("%s", called.body()).isEqualTo(200);
        JsonNode state = called.body().get(0).get("prealert");
        assertThat(Duration.between(start, Instant.parse(state.get("readyAt").asText())).toSeconds()).isBetween(39L, 43L);
        assertThat(Duration.between(start, Instant.parse(state.get("until").asText())).toSeconds()).isBetween(899L, 903L);
        assertThat(prealert(player, true, vehicle).status()).as("verlängern geht nicht").isEqualTo(409);

        // Mitten in der Vorbereitung bleibt nur der Rest.
        player.alarm(mission(player, 30, 100), vehicle);
        assertThat(Duration.between(start, departAt(vehicle)).toSeconds()).isBetween(39L, 43L);
        assertThat(value("SELECT prealert_until IS NULL FROM vehicles WHERE id = :id", vehicle, Boolean.class)).as("mit der Abfahrt vorbei").isTrue();

        long second = only(build(player, "feuerwache", "lf-20", false).body().get("id").asLong());
        prealert(player, true, second);
        db.sql("UPDATE vehicles SET prealert_ready = now() - interval '1 minute' WHERE id = :id").param("id", second).update();
        player.alarm(mission(player, 30, 100), second);
        assertThat(Duration.between(Instant.now(), departAt(second)).toMillis()).as("schon bereit").isLessThan(500L);
    }

    @Test
    void aPrealertEndsByItselfAndByHand() {
        settings.set("turnout.fireMinSeconds", 40);
        settings.set("turnout.fireMaxSeconds", 40);
        travelMillis = 60_000;
        Client player = player();
        long vehicle = only(build(player, "feuerwache", "lf-20", false).body().get("id").asLong());
        prealert(player, true, vehicle);
        Response cancelled = prealert(player, false, vehicle);
        assertThat(cancelled.status()).isEqualTo(200);
        assertThat(cancelled.body().get(0).has("prealert")).isFalse();

        assertThat(prealert(player, true, vehicle).status()).isEqualTo(200);
        db.sql("UPDATE vehicles SET prealert_ready = now() - interval '14 minutes', prealert_until = now() - interval '1 second' WHERE id = :id").param("id", vehicle).update();
        assertThat(player.get("/api/v1/state").body().get("vehicles").get(0).has("prealert")).isFalse();
        Instant now = Instant.now();
        player.alarm(mission(player, 30, 100), vehicle);
        assertThat(Duration.between(now, departAt(vehicle)).toSeconds()).as("abgelaufen, also wieder die volle Zeit").isBetween(39L, 43L);

        settings.set("turnout.prealertMinutes", 0);
        assertThat(prealert(player, true, vehicle).status()).isEqualTo(409);
    }

    /** Bei Ehrenamtlichen fahren die Leute schon beim Voralarm zur Wache. */
    @Test
    void prealertedVolunteersDriveToTheirStation() {
        settings.set("volunteer.available", 1);
        settings.set("volunteer.turnoutMinSeconds", 60);
        settings.set("volunteer.turnoutMaxSeconds", 60);
        travelMillis = 60_000;
        Client player = player();
        long station = volunteers(player, "lf-20");
        long vehicle = only(station);
        Instant start = Instant.now();
        assertThat(prealert(player, true, vehicle).status()).isEqualTo(200);
        assertThat(building(player, station).has("muster")).isTrue();
        player.alarm(mission(player, 30, 100), vehicle);
        assertThat(Duration.between(start, departAt(vehicle)).toSeconds()).isBetween(58L, 64L);
    }

    /** Steht eine Besatzung bereit, sind alle Leute da, auch für die übrigen Fahrzeuge. Im Dienst ändert ein Voralarm daran nichts. */
    @Test
    void aReadyCrewMeansEveryoneIsThere() {
        settings.set("volunteer.available", 0.1);
        travelMillis = 60_000;
        Client player = player();
        long station = volunteers(player, "lf-20");
        long vehicle = only(station);
        int seats = value("SELECT least(count(*), 9) FROM personnel WHERE building_id = :id", station, Integer.class);
        for (int i = 0; i < 4; i++) {
            Response called = prealert(player, true, vehicle);
            assertThat(called.status()).as("%s", called.body()).isEqualTo(200);
            db.sql("UPDATE vehicles SET prealert_ready = now() - interval '1 minute' WHERE id = :id").param("id", vehicle).update();
            long mission = mission(player, 30, 100);
            player.alarm(mission, vehicle);
            assertThat(value("SELECT crew FROM vehicles WHERE id = :id", vehicle, Integer.class)).isEqualTo(seats);
            assertThat(player.recall(mission, vehicle).status()).isLessThan(300);
            // Die Rückfahrt beginnt erst mit einem eigenen Auftrag und überschriebe sonst den Stand auf der Wache.
            eventually().until(() -> value("SELECT status = 2 OR arrive_at IS NOT NULL FROM vehicles WHERE id = :id", vehicle, Boolean.class));
            db.sql("UPDATE vehicles v SET status = 2, geom = b.geom, arrive_at = NULL, depart_at = NULL, route_json = NULL FROM buildings b WHERE b.id = v.building_id AND v.id = :id").param("id", vehicle).update();
        }
    }

    @Test
    void outOfServiceEndsThePrealert() {
        Client player = player();
        long vehicle = only(build(player, "feuerwache", "lf-20", false).body().get("id").asLong());
        assertThat(prealert(player, true, vehicle).status()).isEqualTo(200);
        for (boolean out : new boolean[] {true, false}) {
            Response changed = player.send("PUT", "/api/v1/vehicles/" + vehicle + "/service", Map.of("outOfService", out), true);
            assertThat(changed.status()).as("%s", changed.body()).isLessThan(300);
        }
        assertThat(value("SELECT prealert_until IS NULL FROM vehicles WHERE id = :id", vehicle, Boolean.class)).isTrue();
    }

    @Test
    void redirectAndRecallDoNotSkipTheWait() {
        settings.set("volunteer.turnoutMinSeconds", 60);
        settings.set("volunteer.turnoutMaxSeconds", 60);
        travelMillis = 60_000;
        Client player = player();
        long vehicle = only(volunteers(player, "lf-20"));
        long first = mission(player, 30, 100);
        long second = mission(player, 30, 100);
        player.alarm(first, vehicle);
        Instant departure = departAt(vehicle);

        assertThat(player.redirect(second, vehicle).body().get("alarmed")).hasSize(1);
        assertThat(Duration.between(departure, departAt(vehicle)).abs()).isLessThan(Duration.ofSeconds(1));

        assertThat(player.recall(second, vehicle).status()).isLessThan(300);
        Instant now = Instant.now();
        assertThat(player.alarm(first, vehicle).body().get("alarmed")).hasSize(1);
        assertThat(departAt(vehicle)).isAfter(now.plusSeconds(55));
    }

    @Test
    void aRelocatedVehicleCannotBeAlarmedBeforeItArrives() {
        settings.set("volunteer.turnoutMinSeconds", 60);
        settings.set("volunteer.turnoutMaxSeconds", 60);
        travelMillis = 60_000;
        Client player = player();
        db.sql("UPDATE users SET credits = 500000 WHERE id = :id").param("id", player.id).update();
        long vehicle = only(volunteers(player, "lf-20"));
        long target = build(player, "feuerwache", null, true).body().get("id").asLong();

        assertThat(player.send("PUT", "/api/v1/vehicles/" + vehicle + "/station", Map.of("buildingId", target), true)
                .status()).isLessThan(300);
        assertThat(status(vehicle)).isEqualTo(1);
        // Es wird ohne Leute überführt, die neue Wache kann noch nicht einsteigen.
        assertThat(player.alarm(mission(player, 30, 100), vehicle).body().get("alarmed")).isEmpty();
        assertThat(status(vehicle)).isEqualTo(1);
    }

    /** Sonst ließe sich so lange abbrechen und neu alarmieren, bis genug Leute kommen. */
    @Test
    void recallingACrewThatCannotLeaveKeepsThePause() {
        settings.set("volunteer.turnoutMinSeconds", 2);
        settings.set("volunteer.turnoutMaxSeconds", 2);
        travelMillis = 1_000;
        Client player = player();
        long vehicle = only(volunteers(player, "lf-20"));
        long mission = mission(player, 30, 100);
        player.alarm(mission, vehicle);
        db.sql("UPDATE vehicles SET crew_trainings_json = '{\"agt\": 1}' WHERE id = :id").param("id", vehicle).update();

        assertThat(player.recall(mission, vehicle).status()).isLessThan(300);
        assertThat(radio(vehicle, 5, "%icht ausrückefähig%")).isEqualTo(1);
        eventually().until(() -> status(vehicle) == 6);
        assertThat(player.alarm(mission, vehicle).body().get("alarmed")).isEmpty();
    }

    /** Vor dem Update unbesetzte Fahrzeuge sind danach einsatzbereit, ohne dass jemand zugeteilt war. */
    @Test
    void settlingCoversVehiclesWithoutACrew() {
        Client player = player();
        long vehicle = only(volunteers(player, "lf-20"));
        db.sql("UPDATE vehicles SET status = 6, crew = 0, crew_trainings_json = '{}' WHERE id = :id").param("id", vehicle).update();
        personnel.settleVolunteers();
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(crew(vehicle)).isEqualTo(9);
    }

    /** Wer mitfährt, entscheidet sich beim Alarm. Zurück auf der Wache gehört niemand mehr zum Fahrzeug. */
    @Test
    void everyAlarmDrawsARandomVolunteerCrew() {
        quickTurnout();
        settings.set("volunteer.available", 0.5);
        travelMillis = 3_000;
        Client player = player();
        long station = volunteers(player, "lf-20");
        long vehicle = only(station);
        assertThat(crewOf(vehicle)).as("keine feste Besatzung").isEmpty();
        assertThat(crew(vehicle)).isEqualTo(9);
        long mission = mission(player, 30, 100);

        player.alarm(mission, vehicle);
        List<Long> crew = crewOf(vehicle);
        assertThat(crew).hasSizeBetween(4, 9);
        assertThat(crew(vehicle)).isEqualTo(crew.size());
        assertThat(agt(vehicle)).isEqualTo(crew.size());
        eventually().until(() -> radio(vehicle, 3, "%" + crew.size() + " AGT%") == 1);

        player.recall(mission, vehicle);
        eventually().until(() -> status(vehicle) == 2);
        assertThat(crewOf(vehicle)).isEmpty();
        assertThat(crew(vehicle)).isEqualTo(9);
    }

    @Test
    void withoutTwoBreathingApparatusWearersTheVehicleStaysAtHome() {
        settings.set("volunteer.turnoutMinSeconds", 1);
        settings.set("volunteer.turnoutMaxSeconds", 1);
        settings.set("volunteer.available", 1);
        travelMillis = 60_000;
        Client player = player();
        long station = volunteers(player, "lf-20");
        long vehicle = only(station);
        long mission = mission(player, 30, 100);
        assertThat(player.alarm(mission, vehicle).body().get("alarmed")).hasSize(1);
        // Bis auf eine Person kommt niemand mit Atemschutz.
        db.sql("UPDATE vehicles SET crew_trainings_json = '{\"agt\": 1}' WHERE id = :id").param("id", vehicle).update();
        db.sql("INSERT INTO jobs (type, ref_id, run_at) VALUES ('vehicle.notReady', :id, now() + interval '1 second')")
                .param("id", vehicle).update();

        eventually().until(() -> status(vehicle) == 6);
        assertThat(radio(vehicle, 5, "%icht ausrückefähig%")).isEqualTo(1);
        assertThat(value("SELECT current_mission_id IS NULL FROM vehicles WHERE id = :id", vehicle, Boolean.class)).isTrue();
        assertThat(value("SELECT state FROM mission_vehicles WHERE vehicle_id = :id", vehicle, String.class))
                .isEqualTo("RELEASED");
        assertThat(crewOf(vehicle)).isEmpty();
        assertThat(value("SELECT unavailable_until BETWEEN now() + interval '4 minutes' AND now() + interval '5 minutes' "
                + "FROM vehicles WHERE id = :id", vehicle, Boolean.class)).isTrue();
        assertThat(player.alarm(mission, vehicle).body().get("alarmed")).isEmpty();
        assertThat(outOfService(player, vehicle, false).body().get("status").asInt()).as("die Pause bleibt").isEqualTo(6);

        db.sql("UPDATE vehicles SET unavailable_until = now() - interval '1 second' WHERE id = :id").param("id", vehicle).update();
        operations.readyAgain(vehicle);
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(radio(vehicle, 2, "%")).isEqualTo(1);
    }

    /** Zu zweit reicht es rechnerisch, aber beide müssen AGT sein. */
    @Test
    void aStationWithoutBreathingApparatusWearersIsNotReady() {
        Client player = player();
        long station = volunteers(player, "lf-20");
        long vehicle = only(station);
        db.sql("UPDATE personnel SET trainings_json = '[]' WHERE building_id = :id AND id > (SELECT min(id) FROM personnel "
                + "WHERE building_id = :id)").param("id", station).update();
        personnel.refresh(vehicle);
        assertThat(status(vehicle)).isEqualTo(6);
        train(staffOf(station).subList(1, 2), "agt");
        personnel.refresh(vehicle);
        assertThat(status(vehicle)).isEqualTo(2);
    }

    @Test
    void vehiclesOfOneAlarmShareTheVolunteers() {
        quickTurnout();
        settings.set("volunteer.available", 1);
        travelMillis = 60_000;
        Client player = player();
        long station = volunteers(player, "lf-20");
        long first = only(station);
        db.sql("UPDATE buildings SET bonus_slots = 3 WHERE id = :id").param("id", station).update();
        long second = bought(player, station, "tsf");
        long third = bought(player, station, "tsf");
        long mission = mission(player, 30, 100);

        assertThat(player.alarm(mission, first, second).body().get("alarmed")).hasSize(2);
        assertThat(crewOf(first).size() + crewOf(second).size()).isEqualTo(staffOf(station).size());
        assertThat(agt(first)).isGreaterThanOrEqualTo(2);
        assertThat(agt(second)).isGreaterThanOrEqualTo(2);

        // Für das dritte ist niemand mehr da.
        player.alarm(mission, third);
        eventually().until(() -> status(third) == 6);
        assertThat(status(first)).isEqualTo(3);
    }

    @Test
    void crewsAreOnlyPlannedAtProfessionalStations() {
        Client player = player();
        long station = volunteers(player, "lf-20");
        long vehicle = only(station);
        assertThat(assign(player, vehicle, staffOf(station)).status()).isEqualTo(409);
        assertThat(auto(player, vehicle).status()).isEqualTo(409);

        assertThat(staffing(player, station, false).status()).isEqualTo(200);
        assertThat(crewOf(vehicle)).hasSize(9);
        db.sql("UPDATE buildings SET volunteer_changed_at = now() - interval '25 hours' WHERE id = :id")
                .param("id", station).update();
        assertThat(staffing(player, station, true).status()).isEqualTo(200);
        assertThat(crewOf(vehicle)).isEmpty();
        assertThat(status(vehicle)).isEqualTo(2);
    }

    private void quickTurnout() {
        settings.set("volunteer.turnoutMinSeconds", 0);
        settings.set("volunteer.turnoutMaxSeconds", 0);
    }

    private long radio(long vehicle, int status, String text) {
        return db.sql("SELECT count(*) FROM radio_messages WHERE vehicle_id = :id AND status = :status AND text LIKE :text")
                .param("id", vehicle).param("status", status).param("text", text).query(Long.class).single();
    }

    private int agt(long vehicle) {
        return value("SELECT (crew_trainings_json ->> 'agt')::int FROM vehicles WHERE id = :id", vehicle, Integer.class);
    }

    @Test
    void professionalsLeaveAtOnce() {
        Client player = player();
        Response station = build(player, "feuerwache", "lf-20", false);
        long vehicle = only(station.body().get("id").asLong());
        travelMillis = 60_000;
        player.alarm(mission(player, 30, 100), vehicle);
        assertThat(departAt(vehicle)).isBeforeOrEqualTo(Instant.now().plusSeconds(1));
    }

    @Test
    void switchingNeedsAllVehiclesAtHomeAndHasACooldown() {
        Client player = player();
        long station = volunteers(player, "lf-20");
        long vehicle = only(station);
        long mission = mission(player, 30, 100);
        player.alarm(mission, vehicle);
        assertThat(staffing(player, station, false).status()).isEqualTo(409);
        db.sql("UPDATE vehicles SET status = 2, current_mission_id = NULL, route_json = NULL, depart_at = NULL, "
                + "arrive_at = NULL WHERE id = :id").param("id", vehicle).update();
        assertThat(staffing(rich(), station, false).status()).isEqualTo(404);

        Response switched = staffing(player, station, false);
        assertThat(switched.status()).isEqualTo(200);
        assertThat(switched.body().get("volunteer").asBoolean()).isFalse();
        assertThat(Instant.parse(switched.body().get("staffingLockedUntil").asText())).isAfter(Instant.now());
        assertThat(staffing(player, station, true).status()).isEqualTo(409);

        db.sql("UPDATE buildings SET volunteer_changed_at = now() - interval '25 hours' WHERE id = :id")
                .param("id", station).update();
        assertThat(staffing(player, station, true).status()).isEqualTo(200);
        assertThat(value("SELECT count(*) FROM jobs WHERE type = 'staff.salary' AND ref_id = :id", player.id,
                Long.class)).isEqualTo(1);
    }

    @Test
    void professionalsArePaidEvenWhileThePlayerIsAway() {
        Client player = player();
        long station = station(player);
        assertThat(value("SELECT count(*) FROM jobs WHERE type = 'staff.salary' AND ref_id = :id", player.id,
                Long.class)).isEqualTo(1);
        long credits = credits(player);
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();

        // Ohne Fahrzeug ist noch nichts zu zahlen.
        assertThat(salaries.run(player.id)).isAfter(Instant.now());
        assertThat(credits(player)).isEqualTo(credits);

        bought(player, station, "tsf-w");
        credits = credits(player);
        salaries.run(player.id);
        assertThat(credits(player)).isEqualTo(credits - 12 * 20);
        salaries.run(player.id);
        assertThat(credits(player)).as("derselbe Abschnitt nur einmal").isEqualTo(credits - 12 * 20);

        periodPassed(player);
        db.sql("UPDATE users SET credits = 50 WHERE id = :id").param("id", player.id).update();
        salaries.run(player.id);
        assertThat(credits(player)).isZero();

        periodPassed(player);
        db.sql("UPDATE users SET credits = 1000, last_seen = now() - interval '3 days' WHERE id = :id")
                .param("id", player.id).update();
        salaries.run(player.id);
        assertThat(credits(player)).isEqualTo(1000 - 12 * 20);
    }

    /** Jede hauptamtliche Wache zählt, nicht nur die mit einer Wahl beim Bau. */
    @Test
    void policeIsPaidAndWaterRescueIsNot() {
        Client player = player();
        long police = building(player, "polizeirevier", "Revier");
        bought(player, police, "fustw");
        int officers = value("SELECT count(*) FROM personnel WHERE building_id = :id", police, Integer.class);
        assertThat(officers).isPositive();
        long credits = credits(player);
        assertThat(salaries.run(player.id)).isBetween(Instant.now().plusSeconds(4 * 3600 - 60), Instant.now().plusSeconds(4 * 3600));
        assertThat(credits(player)).isEqualTo(credits - officers * 20L);

        // Ein Krankenhaus hat erst mit der eigenen Rettungswache Personal.
        String become = "UPDATE buildings SET type_id = (SELECT id FROM building_types WHERE key = 'krankenhaus'), extensions_json = CAST(:built AS jsonb) WHERE id = :id";
        db.sql(become).param("built", "[]").param("id", police).update();
        assertThat(salaries.run(player.id)).isNull();
        db.sql(become).param("built", "[\"rettungswache\"]").param("id", police).update();
        periodPassed(player);
        long rest = credits(player);
        assertThat(salaries.run(player.id)).isNotNull();
        assertThat(credits(player)).isEqualTo(rest - officers * 20L);

        db.sql("UPDATE buildings SET type_id = (SELECT id FROM building_types WHERE key = 'wasserrettungswache'), extensions_json = '[]' WHERE id = :id").param("id", police).update();
        assertThat(salaries.run(player.id)).isNull();
    }

    private void periodPassed(Client player) {
        db.sql("UPDATE transactions SET created_at = created_at - interval '4 hours' WHERE user_id = :id")
                .param("id", player.id).update();
    }

    @Test
    void volunteersGetNoSalary() {
        Client player = player();
        volunteers(player, "tsf");
        assertThat(value("SELECT count(*) FROM jobs WHERE type = 'staff.salary' AND ref_id = :id", player.id,
                Long.class)).isZero();
        db.sql("UPDATE users SET last_seen = now() WHERE id = :id").param("id", player.id).update();
        long credits = credits(player);
        assertThat(salaries.run(player.id)).isNull();
        assertThat(credits(player)).isEqualTo(credits);
    }

    @Test
    void everyStarterIsABasicVehicle() {
        List<String> starters = catalog.vehicleTypes().stream().filter(t -> t.isStarter() && t.org().equals("fire"))
                .map(t -> t.shortName()).toList();
        assertThat(starters).contains("TSF", "TSF-L", "TSF-W", "KLF", "MLF", "LF 10", "LF 20", "HLF 10", "HLF 20", "TLF 3000")
                .hasSize(19);
        assertThat(catalog.vehicleTypes().stream().filter(t -> t.isStarter())).allMatch(t -> t.isBasic());
        assertThat(catalog.vehicleTypes().stream().filter(t -> t.isStarter() && List.of("ems", "police")
                .contains(t.org()))).extracting(t -> t.key()).containsExactlyInAnyOrder("rtw", "fustw", "wsp-streife");
    }

    private Response thw(Client client, String area, String vehicle) {
        Map<String, Object> body = new HashMap<>(Map.of("type", "thw-ortsverband", "name", "OV", "lat", BERLIN.lat(),
                "lon", BERLIN.lon()));
        body.put("area", area);
        body.put("vehicle", vehicle);
        return client.post("/api/v1/buildings", body);
    }

    @Test
    void rescueAndPoliceStationsStartWithTheirOnlyVehicle() {
        for (var start : Map.of("rettungswache", "rtw", "polizeirevier", "fustw").entrySet()) {
            Client player = player();
            Response response = build(player, start.getKey(), start.getValue(), false);
            assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
            assertThat(status(only(response.body().get("id").asLong()))).isEqualTo(2);
        }
        // Den RTW gibt es in der Feuerwache erst mit der Erweiterung.
        assertThat(build(player(), "feuerwache", "rtw", false).status()).isEqualTo(400);
        assertThat(build(player(), "notarztstandort", "nef", false).status()).isEqualTo(400);
    }

    /** Zwei Notfallsanitäter bringt eine neue Rettungswache mit, für den dritten RTW braucht es einen Lehrgang. */
    @Test
    void everyAmbulanceNeedsAParamedic() {
        Client player = player();
        long station = build(player, "rettungswache", "rtw", false).body().get("id").asLong();
        db.sql("UPDATE buildings SET bonus_slots = 5 WHERE id = :id").param("id", station).update();
        db.sql("UPDATE users SET credits = 1000000 WHERE id = :id").param("id", player.id).update();
        for (int i = 0; i < 2; i++) {
            db.sql("INSERT INTO personnel (user_id, building_id, name) VALUES (:user, :building, 'Neu')").param("user", player.id)
                    .param("building", station).update();
        }
        long second = player.buy(station, "rtw").body().get("id").asLong();
        assertThat(status(second)).isEqualTo(2);
        long third = player.buy(station, "rtw").body().get("id").asLong();
        assertThat(status(third)).isEqualTo(6);
        JsonNode nobody = player.post("/api/v1/buildings/" + station + "/crew/auto", Map.of()).body();
        assertThat(nobody.get("crewed").asInt()).isZero();
        assertThat(nobody.get("open").get(0).asLong()).isEqualTo(third);
        Response refused = player.post("/api/v1/vehicles/" + third + "/crew/auto", Map.of());
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body().toString()).contains("Notfallsanitäter");
        db.sql("UPDATE personnel SET trainings_json = '[\"notfallsanitaeter\"]' WHERE building_id = :id AND name = 'Neu'").param("id", station).update();
        assertThat(player.post("/api/v1/vehicles/" + third + "/crew/auto", Map.of()).status()).isEqualTo(200);
        assertThat(status(third)).isEqualTo(2);
        db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
        db.sql("UPDATE vehicles SET crew = 0, crew_trainings_json = '{}', status = 6 WHERE building_id = :id").param("id", station).update();
        assertThat(player().post("/api/v1/buildings/" + station + "/crew/auto", Map.of()).status()).isEqualTo(404);
        JsonNode all = player.post("/api/v1/buildings/" + station + "/crew/auto", Map.of()).body();
        assertThat(all.get("crewed").asInt()).isEqualTo(3);
        assertThat(all.get("open")).isEmpty();
        assertThat(List.of(status(second), status(third))).containsOnly(2);
    }

    /** Der Knopf verteilt gerecht: erst überall die Mindestbesatzung, dann der Rest. Außer Dienst bleibt alles, die Reserve ist zuletzt dran. */
    @Test
    void theButtonSharesThePeopleAmongTheVehicles() {
        Client player = player();
        long station = build(player, "feuerwache", "lf-20", false).body().get("id").asLong();
        db.sql("UPDATE buildings SET bonus_slots = 5 WHERE id = :id").param("id", station).update();
        db.sql("UPDATE users SET credits = 5000000 WHERE id = :id").param("id", player.id).update();
        long first = only(station);
        long second = player.buy(station, "lf-20").body().get("id").asLong();
        long spare = player.buy(station, "lf-20").body().get("id").asLong();
        long off = player.buy(station, "lf-20").body().get("id").asLong();
        db.sql("DELETE FROM personnel WHERE building_id = :id").param("id", station).update();
        people(player, station, 13);
        db.sql("UPDATE vehicles SET crew = 0, crew_trainings_json = '{}', status = 6, reserve = id = :spare, out_of_service = id = :off "
                + "WHERE building_id = :id").param("spare", spare).param("off", off).param("id", station).update();
        JsonNode result = player.post("/api/v1/buildings/" + station + "/crew/auto", Map.of()).body();
        assertThat(result.get("crewed").asInt()).isEqualTo(2);
        assertThat(result.get("open")).hasSize(1);
        assertThat(result.get("open").get(0).asLong()).isEqualTo(spare);
        assertThat(List.of(crew(first), crew(second), crew(spare), crew(off))).containsExactly(6, 6, 1, 0);
        people(player, station, 11);
        JsonNode rest = player.post("/api/v1/buildings/" + station + "/crew/auto", Map.of()).body();
        assertThat(rest.get("crewed").asInt()).isOne();
        assertThat(rest.get("open")).isEmpty();
        assertThat(List.of(crew(first), crew(second), crew(spare), crew(off))).containsExactly(6, 6, 9, 0);

        long volunteers = volunteers(player, "lf-20");
        assertThat(player.post("/api/v1/buildings/" + volunteers + "/crew/auto", Map.of()).status()).isEqualTo(409);
    }

    /** Ein neuer RTW holt den Notfallsanitäter nicht von einem Wagen, der danach nur noch halb besetzt wäre. */
    @Test
    void aNewAmbulanceDoesNotHalveAnotherCrew() {
        Client player = player();
        long station = build(player, "rettungswache", "rtw", false).body().get("id").asLong();
        db.sql("UPDATE buildings SET bonus_slots = 5 WHERE id = :id").param("id", station).update();
        db.sql("UPDATE users SET credits = 1000000 WHERE id = :id").param("id", player.id).update();
        long transport = player.buy(station, "ktw").body().get("id").asLong();
        assertThat(crew(transport)).isEqualTo(2);
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id AND vehicle_id IS NULL", station, Long.class)).isZero();
        long second = player.buy(station, "rtw").body().get("id").asLong();
        assertThat(List.of(crew(transport), crew(second), status(second))).containsExactly(2, 0, 6);
        JsonNode nobody = player.post("/api/v1/buildings/" + station + "/crew/auto", Map.of()).body();
        assertThat(nobody.get("crewed").asInt()).isZero();
        assertThat(nobody.get("open").get(0).asLong()).isEqualTo(second);
        assertThat(crew(transport)).isEqualTo(2);
        // Kommen zwei Leute dazu, rückt einer davon auf dem Krankentransportwagen nach.
        people(player, station, 2);
        assertThat(player.post("/api/v1/buildings/" + station + "/crew/auto", Map.of()).body().get("open")).isEmpty();
        assertThat(List.of(crew(transport), crew(second), status(second))).containsExactly(2, 2, 2);
    }

    /** Der Knopf nimmt keinem Fahrzeug jemanden weg, ohne dass dort wieder jemand sitzt, und zuerst sind die an der Reihe, die ausrücken können. */
    @Test
    void theButtonLeavesNoOtherVehicleShort() {
        Client player = player();
        long station = build(player, "rettungswache", "rtw", false).body().get("id").asLong();
        db.sql("UPDATE buildings SET bonus_slots = 5 WHERE id = :id").param("id", station).update();
        db.sql("UPDATE users SET credits = 1000000 WHERE id = :id").param("id", player.id).update();
        long ambulance = only(station);
        long transport = player.buy(station, "ktw").body().get("id").asLong();
        String paramedic = "UPDATE personnel SET trainings_json = CASE WHEN id = (SELECT min(id) FROM personnel WHERE vehicle_id = :on) "
                + "THEN '[\"notfallsanitaeter\"]'::jsonb ELSE '[]' END WHERE building_id = :id";
        // Der RTW hat zwei Leute, aber der einzige Notfallsanitäter sitzt auf dem Krankentransportwagen: Die beiden tauschen.
        db.sql(paramedic).param("on", transport).param("id", station).update();
        db.sql("UPDATE vehicles SET status = 6, crew_trainings_json = '{}' WHERE id = :id").param("id", ambulance).update();
        JsonNode swapped = player.post("/api/v1/buildings/" + station + "/crew/auto", Map.of()).body();
        assertThat(swapped.get("crewed").asInt()).isOne();
        assertThat(swapped.get("open")).isEmpty();
        assertThat(List.of(crew(ambulance), status(ambulance), crew(transport), status(transport))).containsExactly(2, 2, 2, 2);

        // Nach Dienstschluss fährt der RTW nicht. Dann bleibt der Notfallsanitäter, wo er ist.
        db.sql(paramedic).param("on", transport).param("id", station).update();
        db.sql("UPDATE personnel SET vehicle_id = NULL WHERE vehicle_id = :id").param("id", ambulance).update();
        db.sql("UPDATE vehicles SET status = 6, crew = 0, crew_trainings_json = '{}', duty_json = :duty::jsonb WHERE id = :id")
                .param("duty", "{\"days\": [{\"day\": " + LocalDate.now().plusDays(3).getDayOfWeek().getValue() + ", \"from\": \"06:00\", \"to\": \"07:00\"}]}").param("id", ambulance).update();
        long first = value("SELECT min(id) FROM personnel WHERE vehicle_id = :id", transport, Long.class);
        player.post("/api/v1/buildings/" + station + "/crew/auto", Map.of());
        assertThat(value("SELECT vehicle_id FROM personnel WHERE id = :id", first, Long.class)).isEqualTo(transport);

        // Zwei Löschfahrzeuge mit Mindestbesatzung geben ihre Fachleute nicht für ein drittes Fahrzeug her.
        long fire = build(player, "feuerwache", "lf-20", false).body().get("id").asLong();
        db.sql("UPDATE buildings SET bonus_slots = 5 WHERE id = :id").param("id", fire).update();
        long one = only(fire);
        long two = player.buy(fire, "lf-20").body().get("id").asLong();
        db.sql("DELETE FROM personnel WHERE building_id = :id").param("id", fire).update();
        people(player, fire, 12);
        db.sql("UPDATE personnel p SET vehicle_id = CASE WHEN n.place <= 6 THEN :one::bigint ELSE :two::bigint END, trainings_json = CASE WHEN n.place IN (1, 7) "
                + "THEN '[\"gefahrgut\"]'::jsonb ELSE '[]' END FROM (SELECT id, row_number() OVER (ORDER BY id) AS place FROM personnel WHERE building_id = :id) n "
                + "WHERE n.id = p.id").param("one", one).param("two", two).param("id", fire).update();
        db.sql("UPDATE vehicles SET crew = 6, crew_trainings_json = '{\"gefahrgut\": 1}', status = 2 WHERE building_id = :id").param("id", fire).update();
        long hazmat = db.sql("INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, geom) SELECT b.user_id, b.id, t.id, 'GW-G', 0, 6, b.geom "
                + "FROM buildings b, vehicle_types t WHERE b.id = :id AND t.key = 'gw-gefahrgut' RETURNING id").param("id", fire).query(Long.class).single();
        JsonNode kept = player.post("/api/v1/buildings/" + fire + "/crew/auto", Map.of()).body();
        assertThat(kept.get("open").get(0).asLong()).isEqualTo(hazmat);
        assertThat(List.of(crew(one), crew(two), crew(hazmat))).containsExactly(6, 6, 0);
        // Sitzt auf dem zweiten einer mehr, genügt ein Nachrücker, und er kommt zum ersten.
        people(player, fire, 2);
        db.sql("UPDATE personnel SET vehicle_id = :two WHERE id = (SELECT max(id) FROM personnel WHERE building_id = :id)").param("two", two).param("id", fire).update();
        db.sql("UPDATE vehicles SET crew = 7 WHERE id = :two").param("two", two).update();
        assertThat(player.post("/api/v1/buildings/" + fire + "/crew/auto", Map.of()).body().get("open")).isEmpty();
        assertThat(List.of(crew(one), crew(two), crew(hazmat))).containsExactly(6, 6, 2);
    }

    private void people(Client player, long station, int count) {
        for (int i = 0; i < count; i++) {
            db.sql("INSERT INTO personnel (user_id, building_id, name) VALUES (:user, :building, 'Neu')").param("user", player.id)
                    .param("building", station).update();
        }
    }

    /** Jeder Fachbereich muss einen neuen Spieler tragen: Fahrzeug einsatzbereit, bezahlbar und mit eigenen Einsätzen. */
    @Test
    void everyAreaOfTheThwIsAPlayableStart() {
        var station = catalog.buildingTypes().stream().filter(t -> t.key().equals("thw-ortsverband")).findFirst()
                .orElseThrow();
        assertThat(station.capacity().startAreas()).hasSize(7);
        for (var area : station.capacity().startAreas()) {
            for (String vehicle : area.vehicles()) {
                Client player = player();
                Response response = thw(player, area.key(), vehicle);
                assertThat(response.status()).as("%s %s", vehicle, response.body()).isEqualTo(200);
                assertThat(response.body().get("extensions").findValuesAsText("key").size()
                        + response.body().get("extensions").size()).isEqualTo(area.extension() == null ? 0 : 1);
                assertThat(status(only(response.body().get("id").asLong()))).as(vehicle).isEqualTo(2);
                assertThat(generator.possible(player.id)).as(vehicle).hasSizeGreaterThanOrEqualTo(7);
                assertThat(credits(player)).isGreaterThan(40_000);
            }
        }
    }

    /** Mit jeder Organisation kann man anfangen: bezahlbar, sofort einsatzbereit und mit genug eigenen Einsätzen. */
    @Test
    void everyOrganisationIsAPlayableStart() {
        db.sql("INSERT INTO terrain (kind, name, geom) SELECT k, 'Startgelände', ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography "
                + "FROM unnest(ARRAY['WATER', 'MOUNTAIN', 'COAST']) k").param("lat", BERLIN.lat()).param("lon", BERLIN.lon()).update();
        try {
            for (var type : catalog.buildingTypes().stream().filter(t -> t.capacity().firstStation()).toList()) {
                String vehicle = catalog.vehicleTypes().stream().filter(v -> v.isStarter() && v.allowedBuildings().contains(type.key())
                        && type.unlocking(v.key()).isEmpty()).findFirst().orElseThrow().key();
                Client player = player();
                Response response = build(player, type.key(), vehicle, false);
                assertThat(response.status()).as("%s %s", type.key(), response.body()).isEqualTo(200);
                long station = response.body().get("id").asLong();
                assertThat(status(only(station))).as(type.key()).isEqualTo(2);
                assertThat(generator.possible(player.id)).as(type.key()).hasSizeGreaterThanOrEqualTo(10);
                assertThat(credits(player)).as(type.key()).isGreaterThanOrEqualTo(10_000);
                // Alle weiteren gibt es erst mit genug fertigen Gebäuden.
                db.sql("UPDATE users SET credits = 1000000 WHERE id = :id").param("id", player.id).update();
                if (type.capacity().minBuildings() > 1) {
                    assertThat(build(player, type.key(), vehicle, false).status()).as(type.key()).isEqualTo(409);
                }
            }
        } finally {
            db.sql("DELETE FROM terrain WHERE name = 'Startgelände'").update();
        }
    }

    @Test
    void theFirstSeaRescueStationBringsItsBoatAndTheFirstBarracksAreCheaper() {
        Client sea = player();
        db.sql("INSERT INTO terrain (kind, name, geom) VALUES ('COAST', 'Startgelände', "
                + "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography)").param("lat", BERLIN.lat()).param("lon", BERLIN.lon()).update();
        try {
            long station = build(sea, "seenotrettungsstation", "kuestenfahrzeug", false).body().get("id").asLong();
            assertThat(credits(sea)).isEqualTo(150_000 - 80_000 - 17_000 - 13_000);
            assertThat(value("SELECT count(*) FROM equipment WHERE building_id = :id AND bought_in = :id AND vehicle_id IS NOT NULL", station, Long.class))
                    .as("das Boot hängt am Fahrzeug").isEqualTo(1);
            // Wer es sich anders überlegt, bekommt alles zurück und fängt mit einer anderen Organisation neu an.
            assertThat(sea.send("DELETE", "/api/v1/buildings/" + station + "?fee=0", null, true).status()).isLessThan(300);
            assertThat(credits(sea)).isEqualTo(150_000);
        } finally {
            db.sql("DELETE FROM terrain WHERE name = 'Startgelände'").update();
        }
        assertThat(build(sea, "kaserne", "bw-wolf", false).status()).isEqualTo(200);
        assertThat(credits(sea)).isEqualTo(150_000 - 130_000 - 7_000);
    }

    @Test
    void theAreaIsCheckedAndOnlyFreeOnce() {
        Client player = player();
        assertThat(thw(player, null, "gkw").status()).isEqualTo(400);
        assertThat(thw(player, "gibt-es-nicht", "gkw").status()).isEqualTo(400);
        assertThat(thw(player, "bergung", "mzgw-sb").status()).isEqualTo(400);
        assertThat(thw(player, "schwere-bergung", "gkw").status()).isEqualTo(400);
        assertThat(build(player, "feuerwache", "gkw", false).status()).isEqualTo(400);
        assertThat(thw(player, "schwere-bergung", "mzgw-sb").status()).isEqualTo(200);

        db.sql("UPDATE users SET credits = 1000000 WHERE id = :id").param("id", player.id).update();
        assertThat(thw(player, "elektro", "lkw-7-lbw-e").status()).isEqualTo(409);
        assertThat(credits(player)).isEqualTo(1_000_000);
        assertThat(thw(player, "bergung", "gkw").status()).isEqualTo(200);
    }

    @Test
    void theSpecialistsOfTheFirstVehicleStay() {
        Client player = player();
        long station = thw(player, "schwere-bergung", "mzgw-sb").body().get("id").asLong();
        staff(station, 5);
        List<Long> trained = db.sql("SELECT id FROM personnel WHERE building_id = :id AND trainings_json <> '[]'")
                .param("id", station).query(Long.class).list();
        assertThat(trained).isNotEmpty();
        assertThat(dismiss(player, station, trained).status()).isEqualTo(409);
    }
}
