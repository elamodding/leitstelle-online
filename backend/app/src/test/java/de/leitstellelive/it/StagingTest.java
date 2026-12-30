package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.Role;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Bereitstellungsräume der Spieler und der globale vor einer geplanten Großschadenslage. */
class StagingTest extends AdminFixtures {

    private static final String FIRE = "gl-vegetationsbrand";
    private static final String PATH = "/api/v1/staging";
    private static final LatLon MUNICH = new LatLon(48.1372, 11.5755);

    @BeforeEach
    @AfterEach
    void reset() {
        db.sql("UPDATE missions SET state = 'EXPIRED', finished_at = now() WHERE global AND state = 'OPEN'").update();
        db.sql("DELETE FROM staging_areas WHERE user_id IS NULL").update();
        db.sql("DELETE FROM jobs WHERE type IN ('staging.open', 'staging.close', 'staging.announce', 'deployment.start')").update();
        settings.set("staging.max", 3);
        settings.set("feature.staging", true);
        settings.set("global.stagingHours", 12);
        settings.set("missions.maxRoadKm", 250);
        travelMillis = 200;
    }

    private Response create(Client client, String name, LatLon at) {
        return client.post(PATH, Map.of("name", name, "position", at));
    }

    private long area(Client client) {
        Response response = create(client, "Raum Süd", MUNICH);
        ok(response);
        return response.body().get("id").asLong();
    }

    private Response send(Client client, long area, Long... vehicles) {
        return client.post(PATH + "/" + area + "/send", Map.of("vehicleIds", List.of(vehicles)));
    }

    private Response recallFrom(Client client, long area, Long... vehicles) {
        return client.post(PATH + "/" + area + "/recall", Map.of("vehicleIds", List.of(vehicles)));
    }

    private Response dissolve(Client client, long area) {
        return client.send("DELETE", PATH + "/" + area, null, true);
    }

    private Optional<Long> stagingOf(long vehicle) {
        return Optional.ofNullable(db.sql("SELECT staging_id FROM vehicles WHERE id = :id").param("id", vehicle).query((rs, i) -> {
            long id = rs.getLong(1);
            return new Long[] {rs.wasNull() ? null : id};
        }).single()[0]);
    }

    private double lat(long vehicle) {
        return value("SELECT ST_Y(geom::geometry) FROM vehicles WHERE id = :id", vehicle, Double.class);
    }

    private void awaitAt(long vehicle, LatLon place) {
        eventually().untilAsserted(() -> {
            assertThat(vehicleStatus(vehicle).call()).isEqualTo(2);
            assertThat(lat(vehicle)).isCloseTo(place.lat(), Offset.offset(0.0001));
        });
    }

    private void awaitHome(Client client, long vehicle) {
        awaitAt(vehicle, new LatLon(value("SELECT ST_Y(geom::geometry) FROM buildings WHERE id = :id", home(client), Double.class), 0));
        assertThat(stagingOf(vehicle)).isEmpty();
    }

    @Test
    void vehiclesWaitFarAwayDriveToMissionsAndComeBack() {
        Client client = settled();
        long vehicle = vehicle(client, home(client));
        long area = area(client);
        assertThat(client.get("/api/v1/state").body().at("/stagingAreas/0/name").asText()).isEqualTo("Raum Süd");

        Response sent = send(client, area, vehicle);
        ok(sent);
        assertThat(sent.body().get("sent").get(0).asLong()).isEqualTo(vehicle);
        assertThat(vehicleStatus(vehicle)).satisfies(s -> assertThat(s.call()).isIn(1, 2));
        awaitAt(vehicle, MUNICH);
        assertThat(stagingOf(vehicle)).contains(area);
        int crew = crew(vehicle);
        assertThat(crew).isPositive();

        // Der Einsatz liegt bei Berlin, erreichbar ist er von dort nur ohne Entfernungsgrenze.
        settings.set("missions.maxRoadKm", 1000);
        long mission = mission(client, 1, 1000);
        ok(client.alarm(mission, vehicle));
        eventually().until(() -> missionState(mission).equals("DONE"));
        awaitAt(vehicle, MUNICH);
        assertThat(stagingOf(vehicle)).contains(area);
        assertThat(crew(vehicle)).isEqualTo(crew);

        assertThat(dissolve(client, area).status()).isEqualTo(204);
        awaitHome(client, vehicle);
        assertThat(client.get("/api/v1/state").body().get("stagingAreas")).isEmpty();
    }

    /** Sonst entstehen alle Fahrten im selben Augenblick, und bei einer großen Lage bricht der Server zusammen. */
    @Test
    void vehiclesLeaveOneAfterTheOther() {
        settings.set("speed.departGap", 2);
        try {
            Client player = settled();
            long station = home(player);
            Long[] cars = {vehicle(player, station), vehicle(player, station), vehicle(player, station)};
            long mission = mission(player, 60, 100);
            long area = area(player);

            travelMillis = 600_000;
            ok(player.alarm(mission, cars));
            assertThat(gaps("SELECT depart_at FROM vehicles WHERE current_mission_id = :id ORDER BY depart_at", mission)).containsExactly(2L, 2L);

            // Noch auf der Wache: Der Abbruch hält sie nicht zusätzlich auf.
            ok(player.recall(mission, cars));
            eventually().until(() -> value("SELECT count(*) FROM vehicles WHERE building_id = :id AND (status = 2 OR arrive_at IS NOT NULL)", station, Long.class) == 3);

            travelMillis = 100;
            ok(player.alarm(mission, cars));
            eventually().until(() -> value("SELECT count(*) FROM vehicles WHERE building_id = :id AND status = 4", station, Long.class) == 3);
            travelMillis = 600_000;
            ok(player.recall(mission, cars));
            assertThat(gaps("SELECT run_at FROM jobs WHERE type = 'vehicle.return' AND ref_id IN (SELECT id FROM vehicles WHERE building_id = :id) ORDER BY run_at", station))
                    .hasSizeGreaterThanOrEqualTo(1).containsOnly(2L);
            eventually().until(() -> value("SELECT count(*) FROM vehicles WHERE building_id = :id AND arrive_at IS NOT NULL", station, Long.class) == 3);

            // Auf der Rückfahrt rollen sie schon und halten nicht noch einmal an.
            ok(send(player, area, cars));
            assertThat(gaps("SELECT depart_at FROM vehicles WHERE staging_id = :id ORDER BY depart_at", area)).containsExactly(0L, 0L);
        } finally {
            settings.set("speed.departGap", 0);
        }
    }

    /** Ganze Sekunden zwischen aufeinanderfolgenden Zeitpunkten. */
    private List<Long> gaps(String sql, long id) {
        List<Instant> times = db.sql(sql).param("id", id).query((rs, i) -> rs.getTimestamp(1).toInstant()).list();
        return java.util.stream.IntStream.range(1, times.size()).mapToObj(i -> Math.round(Duration.between(times.get(i - 1), times.get(i)).toMillis() / 1000.0)).toList();
    }

    @Test
    void theStationCannotUseVehiclesThatAreAway() {
        Client client = settled();
        long station = home(client);
        long vehicle = vehicle(client, station);
        long area = area(client);
        ok(send(client, area, vehicle));
        awaitAt(vehicle, MUNICH);

        int crew = crew(vehicle);
        assertThat(assign(client, vehicle, List.of()).status()).isGreaterThanOrEqualTo(400);
        assertThat(relocate(client, vehicle, station(client, MUNICH)).status()).isGreaterThanOrEqualTo(400);
        assertThat(client.send("DELETE", "/api/v1/vehicles/" + vehicle, null, true).status()).isGreaterThanOrEqualTo(400);
        assertThat(client.send("DELETE", "/api/v1/buildings/" + station, null, true).status()).isGreaterThanOrEqualTo(400);
        assertThat(outOfService(client, vehicle, true).status()).isEqualTo(409);
        assertThat(crew(vehicle)).isEqualTo(crew);
        assertThat(lat(vehicle)).isCloseTo(MUNICH.lat(), Offset.offset(0.0001));

        ok204(recallFrom(client, area, vehicle));
        awaitHome(client, vehicle);
        assertThat(recallFrom(client, area, vehicle).status()).isEqualTo(409);
    }

    @Test
    void recallingAVehicleOnAMissionOnlyChangesWhereItGoesAfterwards() {
        Client client = settled();
        long vehicle = vehicle(client, home(client));
        long area = area(client);
        ok(send(client, area, vehicle));
        awaitAt(vehicle, MUNICH);
        settings.set("missions.maxRoadKm", 1000);
        long mission = mission(client, 60, 1000);
        ok(client.alarm(mission, vehicle));
        eventually().until(vehicleStatus(vehicle), s -> s == 4);

        assertThat(dissolve(client, area).status()).isEqualTo(204);
        assertThat(vehicleStatus(vehicle)).satisfies(s -> assertThat(s.call()).isEqualTo(4));
        ok(client.recall(mission, vehicle));
        awaitHome(client, vehicle);
    }

    @Test
    void onlyOwnFreeVehiclesWithARoadThere() {
        Client client = settled();
        Client other = settled();
        long vehicle = vehicle(client, home(client));
        long foreign = vehicle(other, home(other));
        long area = area(client);
        assertThat(send(client, area, foreign).status()).isEqualTo(404);
        assertThat(send(other, area, foreign).status()).isEqualTo(404);
        assertThat(dissolve(other, area).status()).isEqualTo(404);
        assertThat(other.send("PATCH", PATH + "/" + area, Map.of("name", "Meiner"), true).status()).isEqualTo(404);
        ok(client.send("PATCH", PATH + "/" + area, Map.of("name", "Raum Nord"), true));

        routing.routes = (from, to) -> Optional.empty();
        JsonNode result = send(client, area, vehicle).body();
        assertThat(result.get("sent")).isEmpty();
        assertThat(result.get("rejected").get(0).asLong()).isEqualTo(vehicle);
        assertThat(stagingOf(vehicle)).isEmpty();
    }

    @Test
    void theNumberIsLimitedAndTheTeamCanSwitchItOff() {
        Client client = settled();
        settings.set("staging.max", 1);
        area(client);
        assertThat(create(client, "Zweiter", MUNICH).status()).isEqualTo(409);
        assertThat(create(client, "Ausland", new LatLon(48.85, 2.35)).status()).isEqualTo(400);
        settings.set("staging.max", 3);
        settings.set("feature.staging", false);
        assertThat(create(client, "Zweiter", MUNICH).status()).isEqualTo(409);
    }

    private Map<String, Object> global(Instant at, LatLon staging) {
        Map<String, Object> request = new HashMap<>(Map.of("audience", "GLOBAL", "place", "POINT", "point", SCENE, "template", FIRE,
                "count", 1, "bonus", 0, "special", "ADMIN", "activeOnly", false, "scale", 1));
        request.put("at", at == null ? null : at.toString());
        request.put("staging", staging);
        return request;
    }

    @Test
    void theAreaOfAGlobalMissionOpensTwelveHoursBefore() {
        Client admin = admin(Role.ADMIN);
        Client client = settled();
        long vehicle = vehicle(client, home(client));
        Instant start = Instant.now().plus(Duration.ofHours(12)).plusSeconds(60);
        ok(admin.post(ADMIN + "/deployments", global(start, MUNICH)));
        long area = db.sql("SELECT id FROM staging_areas WHERE user_id IS NULL").query(Long.class).single();
        JsonNode coming = shown(client, area);
        assertThat(Instant.parse(coming.get("opensAt").asText())).as("angekündigt, aber noch zu").isAfter(Instant.now());
        assertThat(coming.get("startsAt").asText()).isNotEmpty();
        assertThat(send(client, area, vehicle).status()).isEqualTo(404);

        db.sql("UPDATE staging_areas SET opens_at = now() WHERE id = :id").param("id", area).update();
        JsonNode shown = client.get("/api/v1/state").body().at("/stagingAreas/0");
        assertThat(shown.get("id").asLong()).isEqualTo(area);
        assertThat(shown.get("startsAt").asText()).isNotEmpty();
        ok(send(client, area, vehicle));
        awaitAt(vehicle, MUNICH);
        assertThat(dissolve(client, area).status()).as("den globalen löst niemand selbst auf").isEqualTo(404);

        // Solange eine andere läuft, wartet sie, und niemand muss heimfahren.
        settings.set("global.max", 0);
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'deployment.start'").update();
        eventually().until(() -> db.sql("SELECT run_at > now() + interval '1 minute' AND run_at < now() + interval '3 minutes' FROM jobs WHERE type = 'deployment.start'")
                .query(Boolean.class).single());
        assertThat(stagingOf(vehicle)).contains(area);
        settings.set("global.max", 1);

        // Die Lage beginnt und endet, danach fahren alle heim.
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'deployment.start'").update();
        long mission = eventually().until(() -> db.sql("SELECT id FROM missions WHERE global AND state = 'OPEN'").query(Long.class).optional(),
                Optional::isPresent).get();
        assertThat(stagingOf(vehicle)).contains(area);
        eventually().until(() -> db.sql("SELECT current_mission_id FROM vehicles WHERE id = :id").param("id", vehicle).query(Long.class).optional()
                .filter(id -> id == mission).isPresent());
        ok204(admin.send("DELETE", ADMIN + "/missions/" + mission, null, true));
        awaitHome(client, vehicle);
        eventually().until(() -> db.sql("SELECT count(*) FROM staging_areas WHERE id = :id").param("id", area).query(Integer.class).single() == 0);
    }

    @Test
    void theTeamFetchesAVehicleBackToItsStation() {
        Client admin = admin(Role.ADMIN);
        Client client = settled();
        long vehicle = vehicle(client, home(client));
        long area = area(client);
        ok(send(client, area, vehicle));
        awaitAt(vehicle, MUNICH);
        ok204(admin.post(ADMIN + "/vehicles/" + vehicle + "/recall", Map.of()));
        awaitHome(client, vehicle);

        ok(send(client, area, vehicle));
        awaitAt(vehicle, MUNICH);
        ok204(admin.post(ADMIN + "/vehicles/" + vehicle + "/reset", Map.of()));
        awaitHome(client, vehicle);

        // Auch auf dem Weg dorthin geht es zur Wache.
        travelMillis = 60_000;
        ok(send(client, area, vehicle));
        travelMillis = 100;
        ok204(admin.post(ADMIN + "/vehicles/" + vehicle + "/recall", Map.of()));
        assertThat(stagingOf(vehicle)).isEmpty();
        awaitHome(client, vehicle);
    }

    @Test
    void cancellingThePlanDissolvesItsArea() {
        Client admin = admin(Role.ADMIN);
        Response planned = admin.post(ADMIN + "/deployments", global(Instant.now().plus(Duration.ofHours(20)), MUNICH));
        ok(planned);
        long id = db.sql("SELECT deployment_id FROM staging_links").query(Long.class).single();
        ok204(admin.send("DELETE", ADMIN + "/deployments/" + id, null, true));
        eventually().until(() -> db.sql("SELECT count(*) FROM staging_areas WHERE user_id IS NULL").query(Integer.class).single() == 0);
    }

    private long running(Client admin, Map<String, Object> request) {
        ok(admin.post(ADMIN + "/deployments", request));
        return eventually().until(() -> db.sql("SELECT id FROM missions WHERE global AND state = 'OPEN' ORDER BY id DESC LIMIT 1").query(Long.class).optional(),
                Optional::isPresent).get();
    }

    private void awaitGone(long area) {
        eventually().until(() -> db.sql("SELECT count(*) FROM staging_areas WHERE id = :id").param("id", area).query(Integer.class).single() == 0);
    }

    private JsonNode shown(Client client, long area) {
        for (JsonNode node : client.get("/api/v1/state").body().get("stagingAreas")) {
            if (node.get("id").asLong() == area) {
                return node;
            }
        }
        return null;
    }

    @Test
    void aRunningGlobalMissionGetsANewOrAnExistingArea() {
        Client admin = admin(Role.ADMIN);
        Client client = settled();
        Client other = settled();
        long vehicle = vehicle(client, home(client));
        long mission = running(admin, global(null, null));
        assertThat(client.post(ADMIN + "/staging", Map.of("name", "Meiner", "position", MUNICH)).status()).isEqualTo(404);

        // Neu, direkt für die laufende Lage.
        Response created = admin.post(ADMIN + "/staging", Map.of("name", "Sammelplatz", "position", MUNICH, "missionId", mission));
        ok(created);
        long first = created.body().get("id").asLong();
        assertThat(shown(client, first).get("missionIds").get(0).asLong()).isEqualTo(mission);
        ok(client.post(PATH + "/" + first + "/send", Map.of("vehicleIds", List.of(vehicle), "emergency", true)));
        awaitAt(vehicle, MUNICH);

        // Alle sehen, wessen Fahrzeuge dort stehen.
        JsonNode guests = other.get(PATH + "/" + first + "/vehicles").body();
        assertThat(guests).hasSize(1);
        assertThat(guests.get(0).get("id").asLong()).isEqualTo(vehicle);
        assertThat(guests.get(0).get("owner").asText()).isNotEmpty();
        assertThat(admin.get(ADMIN + "/staging").body().findValues("callsign")).isNotEmpty();
        assertThat(other.get(PATH + "/" + area(client) + "/vehicles").status()).as("eigene Räume bleiben privat").isEqualTo(404);

        // Ein vorhandener, der auch ohne Lage steht. Der alte schließt, und alle fahren heim.
        long second = admin.post(ADMIN + "/staging", Map.of("name", "Dauerplatz", "position", MUNICH)).body().get("id").asLong();
        ok204(admin.send("PUT", ADMIN + "/missions/" + mission + "/staging", Map.of("stagingId", second), true));
        awaitGone(first);
        awaitHome(client, vehicle);
        assertThat(shown(client, second).get("missionIds").get(0).asLong()).isEqualTo(mission);

        // Er überlebt das Ende der Lage, bis das Team ihn auflöst.
        ok204(admin.send("DELETE", ADMIN + "/missions/" + mission, null, true));
        eventually().until(() -> shown(client, second).get("missionIds").isEmpty());
        eventually().until(() -> db.sql("SELECT count(*) FROM jobs WHERE type = 'staging.close'").query(Integer.class).single() == 0);
        assertThat(shown(client, second)).isNotNull();
        assertThat(admin.send("PUT", ADMIN + "/missions/" + mission + "/staging", Map.of("stagingId", second), true).status()).isEqualTo(409);
        ok204(admin.send("DELETE", ADMIN + "/staging/" + second, null, true));
        awaitGone(second);
    }

    @Test
    void twoGlobalMissionsShareAnArea() {
        Client admin = admin(Role.ADMIN);
        Client client = settled();
        long mission = running(admin, global(null, MUNICH));
        long area = db.sql("SELECT id FROM staging_areas WHERE user_id IS NULL").query(Long.class).single();
        assertThat(shown(client, area)).as("ohne Vorlauf sofort offen").isNotNull();

        Map<String, Object> next = global(Instant.now().plus(Duration.ofHours(1)), null);
        next.put("stagingId", 999_999_999L);
        assertThat(admin.post(ADMIN + "/deployments", next).status()).isEqualTo(404);
        next.put("stagingId", area);
        Response planned = admin.post(ADMIN + "/deployments", next);
        ok(planned);

        ok204(admin.send("DELETE", ADMIN + "/missions/" + mission, null, true));
        eventually().until(() -> db.sql("SELECT count(*) FROM jobs WHERE type = 'staging.close'").query(Integer.class).single() == 0);
        assertThat(shown(client, area).get("startsAt").asText()).isNotEmpty();
        ok204(admin.send("DELETE", ADMIN + "/deployments/" + planned.body().get("id").asLong(), null, true));
        awaitGone(area);
    }

    /** Der Raum steht schon lange offen, zu jeder Lage braucht es trotzdem einen eigenen Aufruf. */
    @Test
    void everyPlannedMissionCallsForItselfEvenIfTheAreaIsAlreadyOpen() {
        Client admin = admin(Role.ADMIN);
        Client client = settled();
        ok(admin.post(ADMIN + "/staging", Map.of("name", "Dauerhaft", "position", MUNICH)));
        long area = db.sql("SELECT id FROM staging_areas WHERE user_id IS NULL").query(Long.class).single();
        assertThat(shown(client, area).get("calls")).isEmpty();

        Map<String, Object> later = global(Instant.now().plus(Duration.ofHours(20)), null);
        later.put("stagingId", area);
        Response planned = admin.post(ADMIN + "/deployments", later);
        ok(planned);
        assertThat(db.sql("SELECT run_at BETWEEN now() + interval '7 hours' AND now() + interval '9 hours' FROM jobs WHERE type = 'staging.announce'")
                .query(Boolean.class).single()).as("zwölf Stunden vor dem Beginn").isTrue();
        assertThat(shown(client, area).get("calls")).as("offen, aber noch zu früh").isEmpty();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'staging.announce'").update();
        eventually().until(() -> shown(client, area).get("calls").size() == 1);

        // Eine zweite, die früher beginnt, ruft selbst auf, und zwar sofort.
        Map<String, Object> sooner = global(Instant.now().plus(Duration.ofHours(5)), null);
        sooner.put("stagingId", area);
        ok(admin.post(ADMIN + "/deployments", sooner));
        eventually().until(() -> db.sql("SELECT count(*) FROM staging_links WHERE staging_id = :id AND announced_at IS NOT NULL").param("id", area)
                .query(Integer.class).single() == 2);
        JsonNode calls = shown(client, area).get("calls");
        assertThat(calls).as("beide, die nächste zuerst").hasSize(2);
        Instant next = Instant.parse(calls.get(0).get("startsAt").asText());
        assertThat(next).isEqualTo(Instant.parse(shown(client, area).get("startsAt").asText()).truncatedTo(ChronoUnit.MILLIS))
                .isBefore(calls.get(1).get("startsAt").asText());

        // Eine abgesagte ruft niemanden mehr.
        Map<String, Object> third = global(Instant.now().plus(Duration.ofHours(30)), null);
        third.put("stagingId", area);
        long cancelled = admin.post(ADMIN + "/deployments", third).body().get("id").asLong();
        ok204(admin.send("DELETE", ADMIN + "/deployments/" + cancelled, null, true));
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'staging.announce'").update();
        eventually().until(() -> db.sql("SELECT count(*) FROM jobs WHERE type = 'staging.announce'").query(Integer.class).single() == 0);
        db.sql("UPDATE deployments SET state = 'CANCELLED' WHERE state = 'PLANNED'").update();
    }

    @Test
    void vehiclesDriveThereWithOrWithoutBlueLights() {
        Client client = settled();
        long vehicle = vehicle(client, home(client));
        long area = area(client);
        travelMillis = 60_000;
        for (boolean emergency : new boolean[] {true, false}) {
            ok(client.post(PATH + "/" + area + "/send", Map.of("vehicleIds", List.of(vehicle), "emergency", emergency)));
            assertThat(value("SELECT coalesce((route_json ->> 'emergency')::boolean, false) FROM vehicles WHERE id = :id", vehicle, Boolean.class)).isEqualTo(emergency);
            ok204(recallFrom(client, area, vehicle));
        }
    }

    private static void ok204(Response response) {
        assertThat(response.status()).as("%s", response.body()).isBetween(200, 299);
    }
}
