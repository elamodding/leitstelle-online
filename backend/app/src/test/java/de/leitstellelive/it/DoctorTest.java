package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.routing.LatLon;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Notarzt vom Krankenhaus abholen und Begleitung schwer Verletzter. */
class DoctorTest extends StaffFixtures {

    private static final LatLon CLINIC = new LatLon(52.525, 13.410);

    @BeforeEach
    void hospitalOnTheMap() {
        settings.set("transport.doctorSeconds", 1);
        db.sql("INSERT INTO terrain (kind, name, geom) VALUES ('HOSPITAL', 'Testklinik', "
                + "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography)")
                .param("lon", CLINIC.lon()).param("lat", CLINIC.lat()).update();
    }

    @AfterEach
    void removeHospital() {
        settings.set("transport.doctorSeconds", 45);
        db.sql("DELETE FROM terrain WHERE name = 'Testklinik'").update();
    }

    /** NEF ohne Notarzt auf der Wache, aber mit einem Notfallsanitäter. */
    private long withoutDoctor(Client player) {
        long station = building(player, "rettungswache", "Wache");
        vehicle(player, station, "rtw");
        db.sql("UPDATE personnel SET trainings_json = '[]' WHERE building_id = :id").param("id", station).update();
        long nef = bought(player, station, "nef");
        staff(station, 2);
        train(freeOf(station).subList(0, 1), "notfallsanitaeter");
        return nef;
    }

    private Response pickup(Client client, long vehicle, boolean on) {
        return client.send("PUT", "/api/v1/vehicles/" + vehicle + "/doctor", Map.of("pickup", on), true);
    }

    @Test
    void withoutADoctorTheVehicleFetchesOneAtTheHospital() {
        Client player = rich();
        long nef = withoutDoctor(player);
        assertThat(status(nef)).isEqualTo(6);
        long before = credits(player);

        Response on = pickup(player, nef, true);

        assertThat(on.status()).as("%s", on.body()).isEqualTo(200);
        assertThat(on.body().get("status").asInt()).isEqualTo(2);
        assertThat(crew(nef)).isEqualTo(1);
        travelMillis = 1_500;
        long mission = mission(player, NONE_REQUIRED, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        assertThat(player.alarm(mission, nef).body().get("alarmed")).hasSize(1);
        assertThat(value("SELECT doctor_due IS NOT NULL FROM vehicles WHERE id = :id", nef, Boolean.class)).isTrue();
        assertThat(value("SELECT route_json::text FROM vehicles WHERE id = :id", nef, String.class))
                .contains("13.41,").contains("52.525");
        assertThat(credits(player)).isEqualTo(before);

        awaitStatus(nef, 4);
        assertThat(crew(nef)).isEqualTo(2);
        assertThat(trained(nef, "notarzt")).isEqualTo(1);
        assertThat(credits(player)).isEqualTo(before - 500);

        // Mit dem Notarzt an Bord geht es direkt weiter, zurück auf der Wache ist er wieder weg.
        travelMillis = 100;
        assertThat(player.post("/api/v1/missions/" + mission + "/recall", Map.of("vehicleIds", java.util.List.of(nef))).status())
                .isLessThan(300);
        awaitStatus(nef, 2);
        assertThat(crew(nef)).isEqualTo(1);
        assertThat(trained(nef, "notarzt")).isZero();
        assertThat(credits(player)).isEqualTo(before - 500);
        assertThat(pickup(player, nef, false).body().get("status").asInt()).isEqualTo(6);
    }

    @Test
    void recalledBeforeTheHospitalItCostsNothing() {
        Client player = rich();
        long nef = withoutDoctor(player);
        pickup(player, nef, true);
        long before = credits(player);
        travelMillis = 60_000;
        long mission = mission(player, NONE_REQUIRED, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        player.alarm(mission, nef);
        player.post("/api/v1/missions/" + mission + "/recall", Map.of("vehicleIds", java.util.List.of(nef)));

        assertThat(value("SELECT doctor_due IS NULL FROM vehicles WHERE id = :id", nef, Boolean.class)).isTrue();
        assertThat(crew(nef)).isEqualTo(1);
        assertThat(credits(player)).isEqualTo(before);
    }

    @Test
    void withoutCreditsOrHospitalItStaysAtTheStation() {
        Client player = rich();
        long nef = withoutDoctor(player);
        pickup(player, nef, true);
        long mission = mission(player, NONE_REQUIRED, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        db.sql("UPDATE users SET credits = 499 WHERE id = :id").param("id", player.id).update();
        assertThat(player.alarm(mission, nef).status()).isEqualTo(409);
        db.sql("UPDATE users SET credits = 500 WHERE id = :id").param("id", player.id).update();
        removeHospital();
        assertThat(player.alarm(mission, nef).body().get("rejected")).hasSize(1);
        assertThat(status(nef)).isEqualTo(2);
    }

    @Test
    void creditsMustCoverEveryPickupUnderWay() {
        Client player = rich();
        long first = withoutDoctor(player);
        long second = withoutDoctor(player);
        pickup(player, first, true);
        pickup(player, second, true);
        db.sql("UPDATE users SET credits = 900 WHERE id = :id").param("id", player.id).update();
        travelMillis = 60_000;
        long mission = mission(player, NONE_REQUIRED, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        assertThat(player.alarm(mission, first).body().get("alarmed")).hasSize(1);
        assertThat(player.alarm(mission, second).status()).isEqualTo(409);
        assertThat(status(second)).isEqualTo(2);
    }

    @Test
    void volunteersFetchADoctorWhileTheirOwnIsAway() {
        Client player = rich();
        long nef = withoutDoctor(player);
        long station = value("SELECT building_id FROM vehicles WHERE id = :id", nef, Long.class);
        long rtw = value("SELECT id FROM vehicles WHERE building_id = :id AND id <> " + nef, station, Long.class);
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        train(staffOf(station), "notfallsanitaeter");
        long doctor = staffOf(station).get(0);
        train(java.util.List.of(doctor), "notarzt");
        pickup(player, nef, true);
        assertThat(trained(nef, "notarzt")).isEqualTo(1);
        db.sql("UPDATE vehicles SET status = 4 WHERE id = :id").param("id", rtw).update();
        db.sql("UPDATE personnel SET vehicle_id = " + rtw + " WHERE id = :id").param("id", doctor).update();

        travelMillis = 60_000;
        long mission = mission(player, NONE_REQUIRED, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        assertThat(player.alarm(mission, nef).body().get("alarmed")).hasSize(1);
        assertThat(value("SELECT doctor_due IS NOT NULL FROM vehicles WHERE id = :id", nef, Boolean.class)).isTrue();
        assertThat(trained(nef, "notarzt")).isZero();
    }

    @Test
    void withoutTheirDoctorVolunteersDriveToAStagingArea() {
        Client player = rich();
        long nef = withoutDoctor(player);
        long station = value("SELECT building_id FROM vehicles WHERE id = :id", nef, Long.class);
        long rtw = value("SELECT id FROM vehicles WHERE building_id = :id AND id <> " + nef, station, Long.class);
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        train(staffOf(station), "notfallsanitaeter");
        long doctor = staffOf(station).get(0);
        train(java.util.List.of(doctor), "notarzt");
        pickup(player, nef, true);
        db.sql("UPDATE vehicles SET status = 4 WHERE id = :id").param("id", rtw).update();
        db.sql("UPDATE personnel SET vehicle_id = " + rtw + " WHERE id = :id").param("id", doctor).update();

        long area = player.post("/api/v1/staging", java.util.Map.of("name", "Festplatz", "position", java.util.Map.of("lat", 48.1372, "lon", 11.5755))).body().get("id").asLong();
        assertThat(player.post("/api/v1/staging/" + area + "/send", java.util.Map.of("vehicleIds", java.util.List.of(nef))).body().get("sent")).hasSize(1);
        assertThat(crew(nef)).as("ein Platz bleibt frei").isEqualTo(1);
    }

    @Test
    void onlyVehiclesThatNeedADoctorCanFetchOne() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        assertThat(pickup(player, rtw, true).status()).isEqualTo(400);
        assertThat(pickup(rich(), rtw, true).status()).isEqualTo(404);
    }

    @Test
    void volunteersFetchADoctorToo() {
        Client player = rich();
        long nef = withoutDoctor(player);
        long station = value("SELECT building_id FROM vehicles WHERE id = :id", nef, Long.class);
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        train(staffOf(station), "notfallsanitaeter");
        assertThat(pickup(player, nef, true).body().get("status").asInt()).isEqualTo(2);
        long mission = mission(player, NONE_REQUIRED, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        // Je nach Uhrzeit hat die Wache Dienst, dann gilt die zweite Spanne.
        settings.set("volunteer.dutyMinSeconds", 0);
        settings.set("volunteer.dutyMaxSeconds", 1);
        settings.set("volunteer.turnoutMinSeconds", 0);
        settings.set("volunteer.turnoutMaxSeconds", 1);
        try {
            player.alarm(mission, nef);
            awaitStatus(nef, 4);
        } finally {
            settings.set("volunteer.dutyMinSeconds", 10);
            settings.set("volunteer.dutyMaxSeconds", 25);
            settings.set("volunteer.turnoutMinSeconds", 60);
            settings.set("volunteer.turnoutMaxSeconds", 180);
        }
        assertThat(crew(nef)).isEqualTo(2);
        assertThat(trained(nef, "notarzt")).isEqualTo(1);
    }

    @Test
    void theDoctorAccompaniesSeriouslyInjuredPatients() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long nef = vehicle(player, station, "nef");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 100, patient("Chirurgie", 1, 1, 0), PersonGroup.NONE);
        player.alarm(mission, rtw, nef);
        awaitStatus(rtw, 5);
        assertThat(options(player, rtw).body().get("escort").asText())
                .isEqualTo(value("SELECT callsign FROM vehicles WHERE id = :id", nef, String.class));

        travelMillis = 1_000;
        assertThat(depart(player, rtw, hospital).status()).isEqualTo(204);
        assertThat(status(nef)).isEqualTo(7);
        awaitStatus(nef, 8);
        eventually().until(vehicleStatus(nef), s -> s == 1 || s == 2);
        eventually().until(() -> missionState(mission).equals("DONE"));
    }

    @Test
    void aPatrolAccompaniesInjuredPrisoners() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long car = vehicle(player, building(player, "polizeirevier", "Revier"), "fustw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 100, patient("Chirurgie", 0, 1, 0), PersonGroup.NONE);
        db.sql("UPDATE mission_persons SET detained = true WHERE mission_id = :id").param("id", mission).update();
        assertThat(player.alarm(mission, rtw, car).body().get("alarmed")).hasSize(2);
        awaitStatus(rtw, 5);
        awaitStatus(car, 4);
        travelMillis = 1_000;
        assertThat(depart(player, rtw, hospital).status()).isEqualTo(204);
        assertThat(status(car)).isEqualTo(7);
        awaitStatus(car, 8);
        eventually().until(vehicleStatus(car), s -> s == 1 || s == 2);
        eventually().until(() -> missionState(mission).equals("DONE"));
    }

    @Test
    void theLastDoctorStaysWhileSomeoneStillNeedsThem() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long nef = vehicle(player, station, "nef");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 100,
                new PersonGroup(2, 2, 1, null, java.util.List.of("Chirurgie"), 1, 1, 0), PersonGroup.NONE);
        db.sql("UPDATE mission_persons SET treatment_ms = 60000, remaining_ms = 60000 WHERE id = "
                + "(SELECT max(id) FROM mission_persons WHERE mission_id = :id)").param("id", mission).update();
        player.alarm(mission, rtw, nef);
        awaitStatus(rtw, 5);
        assertThat(options(player, rtw).body().path("escort").asText("")).isEmpty();
        assertThat(depart(player, rtw, hospital).status()).isEqualTo(204);
        assertThat(status(nef)).isEqualTo(4);
    }

    private record Trip(Client player, long rtw, long nef, long mission, long person) {
    }

    /** Der RTW steht beim Patienten, das NEF braucht noch zehn Minuten. */
    private Trip farDoctor(int treatmentMillis) {
        routing.matrices = (from, to) -> from.stream().map(f -> new de.leitstellelive.routing.RoutingClient.TravelTime(1000, travelMillis)).toList();
        settings.set("transport.rendezvousSeconds", 1);
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long nef = vehicle(player, station, "nef");
        building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 100, patient("Chirurgie", 1, 1, 0), PersonGroup.NONE);
        db.sql("UPDATE mission_persons SET treatment_ms = :ms, remaining_ms = :ms WHERE mission_id = :id").param("ms", treatmentMillis).param("id", mission).update();
        player.alarm(mission, rtw);
        awaitStatus(rtw, 4);
        travelMillis = 600_000;
        player.alarm(mission, nef);
        travelMillis = 2_000;
        return new Trip(player, rtw, nef, mission, value("SELECT id FROM mission_persons WHERE mission_id = :id", mission, Long.class));
    }

    private com.fasterxml.jackson.databind.JsonNode offer(Trip trip) {
        return trip.player.get("/api/v1/persons/" + trip.person).body().path("rendezvous");
    }

    private int agree(Trip trip, com.fasterxml.jackson.databind.JsonNode offer) {
        return trip.player.post("/api/v1/persons/" + trip.person + "/rendezvous", Map.of("buildingId", offer.get("clinicId").asLong())).status();
    }

    private String state(Trip trip) {
        return value("SELECT state FROM mission_persons WHERE id = :id", trip.person, String.class);
    }

    @AfterEach
    void usualRendezvous() {
        settings.set("transport.rendezvousSeconds", 45);
    }

    @Test
    void theAmbulanceMeetsTheDoctorOnTheWayToTheHospital() {
        Trip trip = farDoctor(500);
        assertThat(state(trip)).as("ohne Notarzt fängt niemand an").isEqualTo("WAITING");
        var offer = offer(trip);
        assertThat(offer.get("savedSeconds").asLong()).as(offer.toString()).isBetween(200L, 600L);
        assertThat(offer.get("place").asText()).isNotBlank();
        assertThat(offer.get("clinic").asText()).isEqualTo("Klinik");

        assertThat(agree(trip, offer)).isEqualTo(204);
        assertThat(agree(trip, offer)).as("nur einmal").isEqualTo(409);
        awaitStatus(trip.rtw, 7);
        assertThat(status(trip.nef)).isEqualTo(7);
        assertThat(value("SELECT doctor_due IS NOT NULL FROM vehicles WHERE id = :id", trip.rtw, Boolean.class)).isTrue();
        eventually().until(() -> value("SELECT doctor_due IS NULL FROM vehicles WHERE id = :id", trip.rtw, Boolean.class));
        awaitStatus(trip.rtw, 8);
        awaitStatus(trip.nef, 8);
        eventually().until(vehicleStatus(trip.nef), s -> s == 1 || s == 2);
        eventually().until(() -> missionState(trip.mission).equals("DONE"));
    }

    @Test
    void withoutTheDoctorTheRendezvousIsOff() {
        Trip trip = farDoctor(60_000);
        assertThat(agree(trip, offer(trip))).isEqualTo(204);
        assertThat(state(trip)).isEqualTo("TREATING");
        trip.player.post("/api/v1/missions/" + trip.mission + "/recall", Map.of("vehicleIds", java.util.List.of(trip.nef)));
        assertThat(state(trip)).isEqualTo("WAITING");
        assertThat(value("SELECT rendezvous FROM mission_persons WHERE id = :id", trip.person, Boolean.class)).isFalse();
        assertThat(status(trip.rtw)).isEqualTo(4);
        assertThat(offer(trip).isMissingNode() || offer(trip).isNull()).isTrue();
    }

    @Test
    void surplusAndPostsRespectTheRendezvous() {
        Trip trip = farDoctor(60_000);
        assertThat(agree(trip, offer(trip))).isEqualTo(204);
        trip.player.post("/api/v1/missions/" + trip.mission + "/recall-surplus", Map.of());
        assertThat(status(trip.nef)).as("wird unterwegs gebraucht").isEqualTo(3);
        assertThat(state(trip)).isEqualTo("TREATING");

        // Der Rettungswagen muss weg: Ohne Notarzt ist niemand fertig versorgt.
        db.sql("UPDATE mission_persons SET treated_until = now() WHERE id = :id").param("id", trip.person).update();
        trip.player.post("/api/v1/missions/" + trip.mission + "/recall", Map.of("vehicleIds", java.util.List.of(trip.rtw)));
        assertThat(state(trip)).isEqualTo("WAITING");
        assertThat(value("SELECT remaining_ms FROM mission_persons WHERE id = :id", trip.person, Long.class)).isPositive();
    }

    @Test
    void everyDoctorIsPromisedOnlyOnce() {
        Trip trip = farDoctor(60_000);
        db.sql("INSERT INTO mission_persons (user_id, mission_id, kind, name, department, needs_doctor, needs_transport, role, treatment_ms, remaining_ms, assessed) "
                + "SELECT user_id, mission_id, kind, 'Zweiter', department, true, true, role, 60000, 60000, true FROM mission_persons WHERE id = :id").param("id", trip.person).update();
        assertThat(offer(trip).path("clinicId").isNumber()).as("auf den einzigen wartet noch jemand").isFalse();
        db.sql("UPDATE mission_persons SET rendezvous = true, state = 'TREATING', vehicle_id = :vehicle WHERE name = 'Zweiter' AND mission_id = :id").param("id", trip.mission).param("vehicle", trip.nef).update();
        assertThat(offer(trip).path("clinicId").isNumber()).as("der einzige ist versprochen").isFalse();
    }

    @Test
    void noRendezvousWhenItIsSwitchedOffOrTheDoctorIsNear() {
        Trip trip = farDoctor(500);
        settings.set("transport.rendezvous", false);
        try {
            assertThat(offer(trip).path("clinicId").isNumber()).isFalse();
        } finally {
            settings.set("transport.rendezvous", true);
        }
        assertThat(offer(trip).path("clinicId").isNumber()).isTrue();
        db.sql("UPDATE vehicles SET arrive_at = now() + interval '3 minutes' WHERE id = :id").param("id", trip.nef).update();
        assertThat(offer(trip).path("clinicId").isNumber()).isFalse();
    }
}
