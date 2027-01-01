package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Klinikbetrieb: Aufnahme, eigene Patienten, Verlegung und Abrechnung. */
class ClinicsTest extends AdminFixtures {

    @AfterEach
    void defaults() {
        settings.set("feature.clinics", true);
        settings.set("feature.preannounce", true);
        settings.set("clinic.walkInMinutes", 15);
        settings.set("clinic.walkInsPerHour", 0);
    }

    @Test
    void theClinicTreatsWhomTheAmbulanceBrings() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = deliver(player, hospital, "Chirurgie");

        JsonNode detail = detail(player, hospital);
        JsonNode patient = detail.get("patients").get(0);
        assertThat(patient.get("origin").asText()).isEqualTo("RESCUE");
        assertThat(patient.get("suitable").asBoolean()).isTrue();
        assertThat(patient.get("steps").size()).isGreaterThan(1);
        assertThat(detail.get("rooms")).anySatisfy(r -> assertThat(r.get("busy").asInt()).isEqualTo(1));
        assertThat(detail.get("days").get(0).get("rescue").asInt()).isEqualTo(1);
        assertThat(player.get("/api/v1/buildings/" + hospital + "/persons").body().get(0).get("leavesAt").asText().substring(0, 19))
                .isEqualTo(patient.get("endsAt").asText().substring(0, 19));

        long before = credits(player);
        finish(hospital);
        eventually().until(() -> detail(player, hospital).get("discharged").size() == 1);
        // Das Bett wird erst frei, wenn auch die Klinik fertig ist.
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'person.leave' AND ref_id IN (SELECT id FROM mission_persons WHERE mission_id = :id)").param("id", mission).update();
        eventually().until(() -> occupied(hospital) == 0);
        assertThat(credits(player)).as("bezahlt wurde schon bei der Übergabe").isEqualTo(before);
        assertThat(detail(player, hospital).get("overview").get("rating").asInt()).isEqualTo(71);
    }

    @Test
    void childrenAndPsychiatricPatientsAreTreated() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        db.sql("UPDATE buildings SET extensions_json = '[\"paediatrie\", \"psychiatrie\", \"kinder-jugendpsychiatrie\"]' WHERE id = :id").param("id", hospital).update();
        long child = deliver(player, hospital, "Pädiatrie");
        long adult = deliver(player, hospital, "Psychiatrie");
        long teen = deliver(player, hospital, "Kinder- und Jugendpsychiatrie");
        String age = "SELECT age FROM mission_persons WHERE mission_id = :id";
        // Manche Krankheitsbilder der Kinderklinik gelten bis 17 Jahre.
        assertThat(value(age, child, Integer.class)).isBetween(0, 17);
        assertThat(value(age, adult, Integer.class)).isBetween(18, 95);
        assertThat(value(age, teen, Integer.class)).isBetween(12, 17);
        JsonNode detail = detail(player, hospital);
        assertThat(detail.get("rooms").toString()).contains("THERAPY");
        assertThat(detail.get("patients")).hasSize(3).allSatisfy(p -> {
            assertThat(p.get("suitable").asBoolean()).isTrue();
            assertThat(p.hasNonNull("age")).isTrue();
        });
    }

    @Test
    void theBedStaysTakenUntilTheClinicIsDone() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = deliver(player, hospital, "Chirurgie");
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'person.leave' AND ref_id IN (SELECT id FROM mission_persons WHERE mission_id = :id)").param("id", mission).update();
        eventually().until(() -> value("SELECT count(*) FROM jobs WHERE type = 'person.leave' AND run_at > now() + interval '1 minute' AND ref_id IN "
                + "(SELECT id FROM mission_persons WHERE mission_id = :id)", mission, Long.class) == 1);
        assertThat(occupied(hospital)).isEqualTo(1);
    }

    @Test
    void patientsComeOnTheirOwnAndArePaidHourly() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Stadtklinik");
        walkIn(hospital);
        JsonNode detail = detail(player, hospital);
        assertThat(detail.get("patients").get(0).get("origin").asText()).isEqualTo("WALK_IN");
        assertThat(occupied(hospital)).as("Betten bleiben für Einsätze frei").isZero();

        finish(hospital);
        eventually().until(() -> detail(player, hospital).get("overview").get("pending").asLong() > 0);
        long pending = detail(player, hospital).get("overview").get("pending").asLong();
        long before = credits(player);
        db.sql("UPDATE clinics SET settle_at = now() WHERE building_id = :id").param("id", hospital).update();
        eventually().until(() -> credits(player) > before);
        assertThat(credits(player)).isEqualTo(before + pending);
        JsonNode overview = detail(player, hospital).get("overview");
        assertThat(overview.get("pending").asLong()).isZero();
        assertThat(overview.hasNonNull("settleAt")).isFalse();
    }

    @Test
    void allianceClinicsPayIntoTheTreasury() {
        Client leader = rich();
        building(leader, "rettungswache", "Wache");
        found(leader);
        long hospital = allianceBuilding(leader, "krankenhaus");
        walkIn(hospital);
        finish(hospital);
        eventually().until(() -> value("SELECT pending FROM clinics WHERE building_id = :id", hospital, Long.class) > 0);
        long pending = value("SELECT pending FROM clinics WHERE building_id = :id", hospital, Long.class);
        long own = credits(leader);
        db.sql("UPDATE clinics SET settle_at = now() WHERE building_id = :id").param("id", hospital).update();
        eventually().until(() -> value("SELECT count(*) FROM alliance_transactions WHERE building_id = :id AND amount = " + pending, hospital, Long.class) == 1);
        assertThat(credits(leader)).isEqualTo(own);
    }

    @Test
    void withoutTheDepartmentTheOwnAmbulanceTransfers() {
        Client player = rich();
        long from = building(player, "krankenhaus", "Klein");
        long to = building(player, "krankenhaus", "Herzklinik");
        extend(player, from, "verlegungsdienst");
        extend(player, to, "kardiologie");
        long mission = deliver(player, from, "Kardiologie");
        assertThat(detail(player, from).get("patients").get(0).get("suitable").asBoolean()).isFalse();

        travelMillis = 2_000;
        db.sql("UPDATE clinic_cases SET transfer_due = now() WHERE building_id = :id").param("id", from).update();
        eventually().until(() -> occupied(to) == 1);
        assertThat(occupied(from)).isZero();
        eventually().until(() -> detail(player, to).get("patients").size() == 1);
        JsonNode patient = detail(player, to).get("patients").get(0);
        assertThat(patient.get("transferred").asBoolean()).isTrue();
        assertThat(patient.get("suitable").asBoolean()).isTrue();
        assertThat(patient.get("steps").get(0).get("text").asText()).isEqualTo("Übernahme aus: Klein");
        JsonNode trip = detail(player, from).get("overview").get("trips").get(0);
        assertThat(trip.get("back").asBoolean()).as("der Krankenwagen fährt leer zurück").isTrue();
        assertThat(detail(player, to).get("overview").get("trips")).isEmpty();
        db.sql("UPDATE clinic_trips SET back_at = now() WHERE building_id = :id").param("id", from).update();
        eventually().until(() -> detail(player, from).get("overview").get("trips").isEmpty());
        assertThat(state(mission)).isEqualTo("ADMITTED");
    }

    @Test
    void theTargetVanishesOnTheWay() {
        Client player = rich();
        long from = building(player, "krankenhaus", "Klein");
        long to = building(player, "krankenhaus", "Herzklinik");
        extend(player, from, "verlegungsdienst");
        extend(player, to, "kardiologie");
        walkIn(from);
        db.sql("UPDATE clinic_cases SET department = 'Kardiologie', suitable = false, transfer_due = now() WHERE building_id = :id").param("id", from).update();
        travelMillis = 600_000;
        eventually().until(() -> value("SELECT count(*) FROM clinic_trips WHERE building_id = :id", from, Long.class) == 1);
        db.sql("DELETE FROM buildings WHERE id = :id").param("id", to).update();
        clinics.tidy();
        assertThat(detail(player, from).get("patients").size()).isEqualTo(1);
    }

    @Test
    void onlyOwnersAndTheirAllianceSeeTheClinic() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        assertThat(player.get("/api/v1/clinics").body()).extracting(c -> c.get("id").asLong()).containsExactly(hospital);
        assertThat(rich().get("/api/v1/clinics/" + hospital).status()).isEqualTo(404);
    }

    @Test
    void switchedOffEverythingIsAsBefore() {
        settings.set("feature.clinics", false);
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = deliver(player, hospital, "Chirurgie");
        assertThat(detail(player, hospital).get("patients")).isEmpty();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'person.leave' AND ref_id IN (SELECT id FROM mission_persons WHERE mission_id = :id)").param("id", mission).update();
        eventually().until(() -> occupied(hospital) == 0);
    }

    /** Ein RTW wartet mit einem Patienten, der den Schockraum braucht. */
    private long waiting(Client player, long rtw) {
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 1, 0), PersonGroup.NONE);
        db.sql("UPDATE mission_persons SET condition_key = 'polytrauma', severity = 1 WHERE mission_id = :id").param("id", mission).update();
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);
        return mission;
    }

    private JsonNode destination(Client player, long rtw, long hospital) {
        for (JsonNode d : options(player, rtw).body().get("destinations")) {
            if (d.get("buildingId").asLong() == hospital) {
                return d;
            }
        }
        throw new AssertionError("Ziel fehlt");
    }

    @Test
    void severePatientsAreAnnouncedAndTheRoomIsKept() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        long station = building(player, "rettungswache", "Wache");
        long first = vehicle(player, station, "rtw");
        long second = vehicle(player, station, "rtw");
        long mission = waiting(player, first);
        waiting(player, second);
        JsonNode target = destination(player, first, hospital);
        assertThat(target.get("room").get("label").asText()).isEqualTo("Schockraum");
        assertThat(target.get("room").get("free").asBoolean()).isTrue();

        travelMillis = 60_000;
        assertThat(depart(player, first, hospital).status()).isEqualTo(204);
        assertThat(detail(player, hospital).get("incoming").get(0).get("room").asText()).isEqualTo("Schockraum");
        assertThat(player.get("/api/v1/state").body().get("radio").toString()).contains("Voranmeldung: Schockraum steht bereit");
        assertThat(destination(player, second, hospital).get("room").get("free").asBoolean()).as("Das Haus hat nur einen Schockraum").isFalse();
        // Der zweite ist früher da, der Schockraum bleibt trotzdem für den angemeldeten frei.
        travelMillis = 1_000;
        assertThat(depart(player, second, hospital).status()).isEqualTo(204);
        awaitStatus(second, 2);
        JsonNode steps = detail(player, hospital).get("patients").get(0).get("steps");
        for (JsonNode step : steps) {
            if (step.get("station").asText().equals("SHOCK")) {
                assertThat(java.time.Instant.parse(step.get("start").asText())).isAfter(java.time.Instant.now().plusSeconds(120));
            }
        }
        settings.set("transport.handoverSeconds", 1000);
        try {
            db.sql("UPDATE jobs SET run_at = now() WHERE type = 'vehicle.arrive' AND ref_id = :id").param("id", first).update();
            db.sql("UPDATE vehicles SET arrive_at = now() WHERE id = :id").param("id", first).update();
            awaitStatus(first, 8);
            assertThat(value("SELECT count(*) FROM jobs WHERE type = 'person.handover' AND run_at BETWEEN now() + interval '8 minutes' AND now() + interval '8 minutes 30 seconds' "
                    + "AND ref_id IN (SELECT id FROM mission_persons WHERE mission_id = :id)", mission, Long.class)).as("halbe Zeit").isEqualTo(1);
        } finally {
            settings.set("transport.handoverSeconds", 0);
        }
    }

    @Test
    void closedClinicsComeLastButStillTakePatients() {
        Client player = rich();
        long near = building(player, "krankenhaus", "Nah");
        long other = building(player, "krankenhaus", "Andere");
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        waiting(player, rtw);
        String path = "/api/v1/clinics/" + near + "/closure";
        assertThat(player.send("PUT", path, Map.of("minutes", 45), true).status()).isEqualTo(400);
        assertThat(rich().send("PUT", path, Map.of("minutes", 60), true).status()).isEqualTo(404);
        Response closed = player.send("PUT", path, Map.of("minutes", 60), true);
        assertThat(closed.status()).isEqualTo(200);
        assertThat(closed.body().get("overview").get("closure").get("reason").asText()).isNotBlank();
        assertThat(options(player, rtw).body().get("destinations")).extracting(d -> d.get("buildingId").asLong()).containsExactly(other, near);
        clinics.trouble(other);
        assertThat(detail(player, other).get("overview").hasNonNull("closure")).as("sonst wäre keine mehr offen").isFalse();

        travelMillis = 60_000;
        assertThat(depart(player, rtw, near).status()).as("noch nichts von der Abmeldung gewusst").isEqualTo(409);
        assertThat(player.post("/api/v1/vehicles/" + rtw + "/transport", Map.of("buildingId", near, "forced", true)).status()).isEqualTo(204);
        assertThat(player.get("/api/v1/state").body().get("radio").toString()).contains("Zwangsbelegung");
        assertThat(player.send("DELETE", path, null, true).body().get("overview").hasNonNull("closure")).isFalse();
        clinics.trouble(other);
        assertThat(detail(player, other).get("overview").hasNonNull("closure")).isTrue();
        settings.set("feature.preannounce", false);
        assertThat(detail(player, other).get("overview").hasNonNull("closure")).isFalse();
        assertThat(player.send("PUT", path, Map.of("minutes", 60), true).status()).isEqualTo(409);
    }

    @org.springframework.beans.factory.annotation.Autowired
    private de.leitstellelive.clinics.ClinicOperations clinics;

    private long deliver(Client player, long hospital, String department) {
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient(department, 0, 1, 0), PersonGroup.NONE);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);
        assertThat(depart(player, rtw, hospital).status()).isEqualTo(204);
        eventually().until(() -> state(mission).equals("ADMITTED"));
        return mission;
    }

    private void extend(Client player, long building, String key) {
        assertThat(player.post("/api/v1/buildings/" + building + "/extensions", Map.of("key", key)).status()).isEqualTo(200);
    }

    /** Lässt genau einen Patienten von selbst kommen. */
    private void walkIn(long hospital) {
        clinics.tidy();
        db.sql("UPDATE clinics SET next_arrival = now() + interval '1 hour'").update();
        db.sql("UPDATE clinics SET next_arrival = now() WHERE building_id = :id").param("id", hospital).update();
        settings.set("clinic.walkInsPerHour", 1);
        eventually().until(() -> value("SELECT count(*) FROM clinic_cases WHERE building_id = :id", hospital, Long.class) == 1);
        settings.set("clinic.walkInsPerHour", 0);
    }

    private void finish(long hospital) {
        db.sql("UPDATE clinic_cases SET ends_at = now() WHERE building_id = :id").param("id", hospital).update();
    }

    private JsonNode detail(Client player, long hospital) {
        Response response = player.get("/api/v1/clinics/" + hospital);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body();
    }
}
