package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.missions.TransportService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class TransportTest extends PersonFixtures {

    private static void ok(Response response) {
        assertThat(response.status()).as("%s", response.body()).isBetween(200, 299);
    }

    @Autowired
    TransportService transports;
    @Autowired
    TransactionTemplate tx;

    @Test
    void helicoptersOnlyLandWithPad() {
        Client player = rich();
        for (int i = 0; i < 5; i++) {
            building(player, "feuerwache", "Wache " + i);
        }
        long rtw = vehicle(player, building(player, "rettungswache", "Rettung"), "rtw");
        long helicopter = vehicle(player, building(player, "luftrettungsstation", "Christoph"), "rth");
        long hospital = building(player, "krankenhaus", "Klinik");
        // Alles liegt neben der Einsatzstelle, sonst dauert der Flug zu lange für einen Test.
        for (String table : List.of("buildings", "vehicles")) {
            db.sql("UPDATE " + table + " SET geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography WHERE user_id = :id")
                    .param("lon", SCENE.lon()).param("lat", SCENE.lat()).param("id", player.id).update();
        }
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        ok(player.alarm(mission, helicopter));
        awaitStatus(helicopter, 5);
        JsonNode options = options(player, helicopter).body();
        assertThat(options.get("destinations")).isEmpty();
        assertThat(options.get("noPad").asInt()).isEqualTo(1);
        assertThat(depart(player, helicopter, hospital).status()).isEqualTo(409);

        // Der RTW übernimmt, der Hubschrauber wird frei.
        ok(player.alarm(mission, rtw));
        awaitStatus(rtw, 5);
        assertThat(status(helicopter)).isEqualTo(4);
        assertThat(openRequests(helicopter)).isZero();
        assertThat(options(player, rtw).body().get("destinations")).hasSize(1);
        assertThat(options(player, rtw).body().get("noPad").asInt()).isZero();
        ok(depart(player, rtw, hospital));

        db.sql("UPDATE buildings SET extensions_json = '[\"hubschrauberlandeplatz\"]' WHERE id = :id").param("id", hospital).update();
        awaitStatus(helicopter, 2);
        long second = mission(player, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        ok(player.alarm(second, helicopter));
        awaitStatus(helicopter, 5);
        assertThat(options(player, helicopter).body().get("destinations")).hasSize(1);
        ok(depart(player, helicopter, hospital));
        eventually().until(() -> state(second).equals("ADMITTED"));
    }

    /** Der ITH verlegt wie ein ITW. Fehlt überall der Landeplatz, übernimmt ein ITW am Boden. */
    @Test
    void theIntensiveCareHelicopterTransfersLikeAnIntensiveCareAmbulance() {
        Client player = rich();
        for (int i = 0; i < 5; i++) {
            building(player, "feuerwache", "Wache " + i);
        }
        long station = building(player, "rettungswache", "Rettung");
        vehicle(player, station, "rtw");
        db.sql("UPDATE buildings SET level = 2 WHERE id = :id").param("id", station).update();
        long itw = vehicle(player, station, "itw");
        long ith = vehicle(player, building(player, "luftrettungsstation", "Christoph"), "ith");
        long hospital = building(player, "krankenhaus", "Klinik");
        for (String table : List.of("buildings", "vehicles")) {
            db.sql("UPDATE " + table + " SET geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography WHERE user_id = :id")
                    .param("lon", SCENE.lon()).param("lat", SCENE.lat()).param("id", player.id).update();
        }
        PersonGroup transfer = new PersonGroup(1, 1, 1, "ITW", List.of("Chirurgie"), 1, 1, 1);
        String needs = "[{\"type\": \"vehicle\", \"role\": \"ITH\", \"count\": 1}]";
        long mission = mission(player, needs, 1, 1000, transfer, PersonGroup.NONE);
        ok(player.alarm(mission, ith));
        awaitStatus(ith, 5);
        assertThat(options(player, ith).body().get("noPad").asInt()).isEqualTo(1);
        ok(player.alarm(mission, itw));
        awaitStatus(itw, 5);
        ok(depart(player, itw, hospital));

        db.sql("UPDATE buildings SET extensions_json = '[\"hubschrauberlandeplatz\"]' WHERE id = :id").param("id", hospital).update();
        awaitStatus(ith, 2);
        long second = mission(player, needs, 1, 1000, transfer, PersonGroup.NONE);
        ok(player.alarm(second, ith));
        awaitStatus(ith, 5);
        ok(depart(player, ith, hospital));
        eventually().until(() -> state(second).equals("ADMITTED"));
    }

    /** Ein RTW nimmt nur einen Patienten. Der andere bleibt beim Hubschrauber und liegt nicht allein da. */
    @Test
    void ambulanceTakesOverOnlyWhomItCanCarry() {
        Client player = rich();
        for (int i = 0; i < 5; i++) {
            building(player, "feuerwache", "Wache " + i);
        }
        long rtw = vehicle(player, building(player, "rettungswache", "Rettung"), "rtw");
        long base = building(player, "luftrettungsstation", "Christoph");
        long first = vehicle(player, base, "rth");
        building(player, "krankenhaus", "Klinik");
        for (String table : List.of("buildings", "vehicles")) {
            db.sql("UPDATE " + table + " SET geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography WHERE user_id = :id")
                    .param("lon", SCENE.lon()).param("lat", SCENE.lat()).param("id", player.id).update();
        }
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patients(2, 1, 1), PersonGroup.NONE);
        ok(player.alarm(mission, first));
        awaitStatus(first, 5);
        ok(player.alarm(mission, rtw));
        awaitStatus(rtw, 5);
        // Der zweite Patient hatte noch niemanden, ihn nimmt der RTW. Der Hubschrauber behält seinen.
        assertThat(db.sql("SELECT vehicle_id FROM mission_persons WHERE mission_id = :id").param("id", mission).query(Long.class).list())
                .containsExactlyInAnyOrder(first, rtw);
        assertThat(status(first)).isEqualTo(5);
        assertThat(openRequests(first)).isEqualTo(1);
    }

    @Test
    void patientIsTreatedTransportedAdmittedAndDischarged() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        long before = credits(player);
        assertThat(persons(mission, "needs_transport")).containsExactly("true");

        player.alarm(mission, rtw);
        eventually().until(() -> state(mission).equals("TREATING"));
        awaitStatus(rtw, 5);
        assertThat(state(mission)).isEqualTo("READY");
        assertThat(openRequests(rtw)).isEqualTo(1);
        JsonNode radio = player.get("/api/v1/state").body().get("radio");
        assertThat(radio).anyMatch(r -> r.get("status").asInt() == 5 && !r.get("handled").asBoolean()
                && r.get("vehicleId").asLong() == rtw);

        Response options = options(player, rtw);
        assertThat(options.status()).isEqualTo(200);
        assertThat(options.body().get("destinations")).hasSize(1);
        JsonNode target = options.body().get("destinations").get(0);
        assertThat(target.get("buildingId").asLong()).isEqualTo(hospital);
        assertThat(target.get("suitable").asBoolean()).isTrue();
        // Chirurgie bringt 15 % Aufschlag auf 300 Credits.
        assertThat(target.get("credits").asLong()).isEqualTo(345);
        assertThat(target.get("free").asInt()).isEqualTo(8);
        assertThat(target.get("capacity").asInt()).isEqualTo(8);
        // 130 s Grundfahrzeit, RTW (1,05) mit Sonderrechten (1,5).
        assertThat(target.get("seconds").asLong()).isEqualTo(Math.round(130 / (1.05 * 1.5)));
        assertThat(target.get("meters").asLong()).isEqualTo(1000);

        travelMillis = 2_000;
        assertThat(depart(player, rtw, hospital).status()).isEqualTo(204);
        assertThat(status(rtw)).isEqualTo(7);
        assertThat(occupied(hospital)).isEqualTo(1);
        assertThat(openRequests(rtw)).isZero();
        assertThat(player.get("/api/v1/state").body().get("radio"))
                .noneMatch(r -> r.get("status").asInt() == 5);
        awaitStatus(rtw, 8);
        eventually().until(() -> state(mission).equals("ADMITTED"));
        eventually().until(vehicleStatus(rtw), s -> s == 1 || s == 2);

        eventually().until(() -> missionState(mission).equals("DONE"));
        // 500 davon für den ersten Aufstieg.
        assertThat(credits(player)).isEqualTo(before + 1000 + 345 + 500);
        assertThat(occupied(hospital)).isEqualTo(1);
        assertThat(radioStatuses(rtw)).containsSubsequence(3, 4, 5, 7, 8, 1);

        // Liegezeit ablaufen lassen.
        db.sql("UPDATE clinic_cases SET ends_at = now() WHERE person_id IN (SELECT id FROM mission_persons WHERE mission_id = :id)").param("id", mission).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'person.leave' AND ref_id IN "
                + "(SELECT id FROM mission_persons WHERE mission_id = :id)").param("id", mission).update();
        eventually().until(() -> state(mission).equals("DONE"));
        assertThat(occupied(hospital)).isZero();
    }

    @Test
    void wrongDepartmentPaysHalfAndSuitableDestinationsComeFirst() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long plain = building(player, "krankenhaus", "Ohne");
        long cardio = building(player, "krankenhaus", "Mit");
        assertThat(player.post("/api/v1/buildings/" + cardio + "/extensions",
                java.util.Map.of("key", "kardiologie")).status()).isEqualTo(200);
        long police = building(player, "polizeirevier", "Revier");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Kardiologie", 0, 1, 0), PersonGroup.NONE);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);

        JsonNode destinations = options(player, rtw).body().get("destinations");
        assertThat(destinations).extracting(d -> d.get("buildingId").asLong()).containsExactly(cardio, plain)
                .doesNotContain(police);
        assertThat(destinations.get(1).get("suitable").asBoolean()).isFalse();
        assertThat(destinations).as("mit 50 % Aufschlag, ohne Abteilung die Hälfte")
                .extracting(d -> d.get("credits").asLong()).containsExactly(450L, 150L);

        // Ein volles passendes Haus rückt hinter ein freies unpassendes.
        fill(player, mission, cardio, 10);
        JsonNode full = options(player, rtw).body().get("destinations");
        assertThat(full).extracting(d -> d.get("buildingId").asLong()).containsExactly(plain, cardio);
        assertThat(full.get(1).get("free").asInt()).isZero();

        long before = credits(player);
        assertThat(depart(player, rtw, plain).status()).isEqualTo(204);
        eventually().until(() -> persons(mission, "state").get(0).equals("ADMITTED"));
        assertThat(credits(player)).isEqualTo(before + 150);
    }

    @Test
    void patientsWithoutTransportAreTreatedOneAfterAnotherByTheSameAmbulance() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = mission(player, NONE_REQUIRED, 1, 100, patients(2, 0, 1), PersonGroup.NONE);
        long before = credits(player);
        player.alarm(mission, rtw);

        eventually().until(() -> state(mission).equals("TREATING,WAITING"));
        eventually().until(() -> state(mission).equals("DONE,TREATING"));
        eventually().until(() -> missionState(mission).equals("DONE"));
        assertThat(state(mission)).isEqualTo("DONE,DONE");
        assertThat(radioStatuses(rtw)).doesNotContain(5);
        assertThat(radioTexts(rtw)).filteredOn(t -> t.endsWith("vor Ort versorgt, kein Transport")).hasSize(2);
        // 100 Credits für den Einsatz und je 100 für die Versorgung vor Ort.
        eventually().until(() -> credits(player) == before + 300);
    }

    @Test
    void doctorIsRequiredAndRecallingHimKeepsTheRemainingTime() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long nef = vehicle(player, station, "nef");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 1, 0, 6), PersonGroup.NONE);
        assertThat(persons(mission, "needs_doctor")).containsExactly("true");
        long total = Long.parseLong(persons(mission, "treatment_ms").get(0));

        player.alarm(mission, rtw);
        awaitStatus(rtw, 4);
        assertThat(state(mission)).isEqualTo("WAITING");
        JsonNode view = missionView(player, mission);
        assertThat(requirement(view, "requirements", "Notarzt").get("present").asInt()).isZero();
        assertThat(requirement(view, "requirements", "Notarzt").get("required").asInt()).isEqualTo(1);

        player.alarm(mission, nef);
        eventually().until(() -> state(mission).equals("TREATING"));
        Instant started = Instant.now();
        eventually().until(() -> Duration.between(started, Instant.now()).toMillis() > 1_000);
        assertThat(player.recall(mission, nef).status()).isEqualTo(204);
        assertThat(state(mission)).isEqualTo("WAITING");
        assertThat(persons(mission, "treated_until")).containsExactly("-");
        long remaining = Long.parseLong(persons(mission, "remaining_ms").get(0));
        assertThat(remaining).isBetween(1L, total - 900);

        // Der alte Job läuft ins Leere.
        eventually().during(Duration.ofMillis(total)).until(() -> state(mission).equals("WAITING"));
        player.alarm(mission, nef);
        eventually().until(() -> state(mission).equals("TREATING"));
        double open = db.sql("SELECT extract(epoch FROM treated_until - now())::float8 * 1000 FROM mission_persons "
                + "WHERE mission_id = :id").param("id", mission).query(Double.class).single();
        assertThat((long) open).isBetween(remaining - 1_500, remaining + 100);
        eventually().until(() -> state(mission).equals("DONE"));
    }

    @Test
    void recallingAWaitingAmbulanceAnswersTheRequestAndTheNextOneIsReadyAtOnce() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long first = vehicle(player, station, "rtw");
        long second = vehicle(player, station, "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 1, 3), PersonGroup.NONE);
        player.alarm(mission, first);
        awaitStatus(first, 5);

        assertThat(player.recall(mission, first).status()).isEqualTo(204);

        assertThat(state(mission)).isEqualTo("WAITING");
        assertThat(openRequests(first)).isZero();
        assertThat(options(player, first).status()).isEqualTo(409);
        assertThat(depart(player, first, hospital).status()).isEqualTo(409);

        Instant alarmed = Instant.now();
        player.alarm(mission, second);
        awaitStatus(second, 5);
        // Nur die Anfahrt, keine zweite Versorgung von rund 3 s.
        assertThat(Duration.between(alarmed, Instant.now()).toMillis()).isLessThan(2_000);
    }

    @Test
    void missionStaysOpenUntilNobodyWaitsAndAWaitingAmbulanceCannotBeRedirected() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 500, patient("Chirurgie", 0, 1, 0), PersonGroup.NONE);
        long other = mission(player, NONE_REQUIRED, 600, 100, PersonGroup.NONE, PersonGroup.NONE);
        long before = credits(player);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);
        eventually().until(() -> workEndsAt(mission) == null
                && value("SELECT work_remaining_ms FROM missions WHERE id = :id", mission, Long.class) == 0);
        assertThat(missionState(mission)).isEqualTo("OPEN");
        assertThat(credits(player)).isEqualTo(before);

        Response redirect = player.redirect(other, rtw);
        assertThat(redirect.body().get("alarmed")).isEmpty();
        assertThat(redirect.body().get("rejected")).hasSize(1);
        assertThat(player.get("/api/v1/missions/" + other + "/travel-times").body()).isEmpty();
        assertThat(status(rtw)).isEqualTo(5);

        travelMillis = 30_000;
        assertThat(depart(player, rtw, hospital).status()).isEqualTo(204);
        // Der Einsatz endet schon bei der Abfahrt, die Fahrt geht weiter.
        assertThat(missionState(mission)).isEqualTo("DONE");
        assertThat(status(rtw)).isEqualTo(7);
        assertThat(credits(player)).isEqualTo(before + 500);
        // Auf Transportfahrt ist das Fahrzeug nicht alarmierbar.
        assertThat(player.redirect(other, rtw).body().get("alarmed")).isEmpty();
    }

    @Test
    void finishedMissionWithWaitingPatientDoesNotExpire() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = mission(player, NONE_REQUIRED, 1, 500, patient("Chirurgie", 0, 0, 600), PersonGroup.NONE);
        db.sql("UPDATE missions SET work_remaining_ms = 0 WHERE id = :id").param("id", mission).update();

        assertThat(missions.expire(mission)).isNotNull();

        assertThat(missionState(mission)).isEqualTo("OPEN");
        assertThat(status(rtw)).isEqualTo(2);
    }

    @Test
    void transportingAmbulanceStillCountsForTheTemplateButNotForTheNextPatient() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        String oneRtw = "[{\"type\":\"vehicle\",\"role\":\"RTW\",\"count\":1}]";
        long mission = mission(player, oneRtw, 600, 100, patients(2, 1, 0), PersonGroup.NONE);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);
        Instant endsAt = workEndsAt(mission);
        assertThat(endsAt).isNotNull();

        travelMillis = 30_000;
        depart(player, rtw, hospital);

        assertThat(workEndsAt(mission)).isEqualTo(endsAt);
        JsonNode view = missionView(player, mission);
        for (String field : List.of("requirements", "withEnroute")) {
            JsonNode status = view.get(field).get(0);
            assertThat(status.get("present").asInt()).as(field).isEqualTo(1);
            assertThat(status.get("required").asInt()).as(field).isEqualTo(2);
        }
        assertThat(view.get("helpfulTypes").get(0)).isNotEmpty();
    }

    @Test
    void transportedVehicleCountsOnceEvenAfterReturningAndBeingRecalled() {
        Client player = rich();
        long police = building(player, "polizeirevier", "Revier");
        long car = vehicle(player, police, "fustw");
        long mission = mission(player, ONE_FUSTW, 600, 100, PersonGroup.NONE,
                new PersonGroup(2, 2, 1, null, null, 0, 0, 0));
        player.alarm(mission, car);
        awaitStatus(car, 5);
        depart(player, car, police);
        eventually().until(vehicleStatus(car), s -> s == 2);
        Instant endsAt = workEndsAt(mission);
        assertThat(endsAt).isNotNull();

        travelMillis = 60_000;
        assertThat(player.alarm(mission, car).body().get("alarmed")).hasSize(1);
        JsonNode view = missionView(player, mission);
        assertThat(requirement(view, "requirements", "Funkstreifen").get("present").asInt()).isEqualTo(1);
        assertThat(requirement(view, "withEnroute", "Funkstreifen").get("present").asInt()).isEqualTo(1);

        player.recall(mission, car);

        assertThat(workEndsAt(mission)).isEqualTo(endsAt);
        assertThat(requirement(missionView(player, mission), "requirements", "Funkstreifen").get("present").asInt())
                .isEqualTo(1);
    }

    @Test
    void returningVehicleIsNotCountedTwiceAgainstTheTemplate() {
        Client player = rich();
        long police = building(player, "polizeirevier", "Revier");
        long car = vehicle(player, police, "fustw");
        vehicle(player, police, "fustw");
        String two = "[{\"type\":\"vehicle\",\"role\":\"FUSTW\",\"count\":2}]";
        long mission = mission(player, two, 600, 100, PersonGroup.NONE,
                new PersonGroup(2, 2, 1, null, null, 0, 0, 0));
        player.alarm(mission, car);
        awaitStatus(car, 5);
        depart(player, car, police);
        eventually().until(vehicleStatus(car), s -> s == 2);

        player.alarm(mission, car);
        awaitStatus(car, 5);

        assertThat(workEndsAt(mission)).isNull();
        assertThat(requirement(missionView(player, mission), "requirements", "Funkstreifen").get("present").asInt())
                .isEqualTo(1);
    }

    @Test
    void recallAfterTheEndTimeButBeforeTheFinishJobCompletesTheMission() {
        Client player = rich();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, ONE_LF, 2, 100, PersonGroup.NONE, PersonGroup.NONE);
        long before = credits(player);
        overdue(player, mission, vehicle);

        assertThat(player.recall(mission, vehicle).status()).isEqualTo(204);

        assertThat(missionState(mission)).isEqualTo("DONE");
        assertThat(credits(player)).isEqualTo(before + 100);
    }

    @Test
    void recallAfterTheEndTimeKeepsWorkDoneWhileSomeoneWaits() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = mission(player, NONE_REQUIRED, 2, 100, patient("Chirurgie", 0, 0, 600), PersonGroup.NONE);
        overdue(player, mission, rtw);

        player.recall(mission, rtw);

        assertThat(missionState(mission)).isEqualTo("OPEN");
        assertThat(workEndsAt(mission)).isNull();
        assertThat(value("SELECT work_remaining_ms FROM missions WHERE id = :id", mission, Long.class)).isZero();
    }

    /** Die Arbeitszeit ist abgelaufen, der Abschluss-Job aber noch nicht gelaufen. */
    private void overdue(Client player, long mission, long vehicle) {
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        db.sql("DELETE FROM jobs WHERE type = 'mission.finish' AND ref_id = :id").param("id", mission).update();
        eventually().until(() -> workEndsAt(mission).isBefore(Instant.now().minusMillis(100)));
    }

    @Test
    void parallelHandOverIsPaidOnce() throws Exception {
        settings.set("transport.handoverSeconds", 3000);
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 100, patient("Chirurgie", 0, 1, 0), PersonGroup.NONE);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);
        depart(player, rtw, hospital);
        awaitStatus(rtw, 8);
        eventually().until(() -> missionState(mission).equals("DONE"));
        long person = value("SELECT id FROM mission_persons WHERE mission_id = :id", mission, Long.class);
        long before = credits(player);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var calls = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            // Beide Aufrufe warten auf dieselbe Einsatzsperre.
            tx.executeWithoutResult(s -> {
                db.sql("SELECT id FROM missions WHERE id = :id FOR UPDATE").param("id", mission)
                        .query(Long.class).single();
                calls.add(pool.submit(() -> transports.handOver(person)));
                calls.add(pool.submit(() -> transports.handOver(person)));
                var until = Instant.now().plusMillis(700);
                eventually().until(() -> Instant.now().isAfter(until));
            });
            for (var call : calls) {
                call.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdown();
        }
        assertThat(credits(player)).isEqualTo(before + 345);
    }

    @Test
    void prisonerIsTakenToACellByPatrolCar() {
        Client player = rich();
        long police = building(player, "polizeirevier", "Revier");
        long car = vehicle(player, police, "fustw");
        building(player, "krankenhaus", "Klinik");
        long mission = mission(player, ONE_FUSTW, 1, 100, PersonGroup.NONE,
                new PersonGroup(1, 1, 1, null, null, 0, 0, 0));
        long before = credits(player);
        assertThat(persons(mission, "kind")).containsExactly("PRISONER");
        player.alarm(mission, car);
        awaitStatus(car, 5);

        JsonNode options = options(player, car).body();
        assertThat(options.at("/destinations/0/credits").asLong()).isEqualTo(200);
        assertThat(options.get("destinations")).extracting(d -> d.get("buildingId").asLong()).containsExactly(police);
        assertThat(options.at("/destinations/0/capacity").asInt()).isEqualTo(3);
        // Ohne Sonderrechte, da hilft auch ein flottes Fahrzeug nicht.
        assertThat(options.at("/destinations/0/seconds").asLong()).isEqualTo(130);

        assertThat(depart(player, car, police).status()).isEqualTo(204);
        eventually().until(() -> state(mission).equals("ADMITTED"));
        eventually().until(() -> missionState(mission).equals("DONE"));
        assertThat(credits(player)).isEqualTo(before + 100 + 200);
        assertThat(occupied(police)).isEqualTo(1);
        assertThat(radioTexts(car)).anyMatch(t -> t.startsWith("Gefangener aufgenommen"));
    }

    @Test
    void fullForeignAndUnsuitableBuildingsAreRejected() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long police = building(player, "polizeirevier", "Revier");
        Client stranger = rich();
        long foreign = building(stranger, "krankenhaus", "Fremd");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 1, 0), PersonGroup.NONE);
        assertThat(options(player, rtw).status()).isEqualTo(409);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);

        assertThat(options(stranger, rtw).status()).isEqualTo(404);
        assertThat(depart(stranger, rtw, foreign).status()).isEqualTo(404);
        assertThat(depart(player, rtw, foreign).status()).isEqualTo(404);
        assertThat(depart(player, rtw, 999_999_999L).status()).isEqualTo(404);
        assertThat(depart(player, rtw, police).status()).isEqualTo(400);
        fill(player, mission, hospital, 8);
        assertThat(depart(player, rtw, hospital).status()).isEqualTo(409);
        assertThat(status(rtw)).isEqualTo(5);
        assertThat(openRequests(rtw)).isEqualTo(1);
        assertThat(occupied(hospital)).isEqualTo(8);
    }

    @Test
    void lastBedIsGivenOnlyOnce() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long first = vehicle(player, station, "rtw");
        long second = vehicle(player, station, "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long a = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 1, 0), PersonGroup.NONE);
        long b = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 1, 0), PersonGroup.NONE);
        player.alarm(a, first);
        player.alarm(b, second);
        awaitStatus(first, 5);
        awaitStatus(second, 5);
        fill(player, a, hospital, 7);
        meetAtRouting();

        List<Integer> statuses = both(() -> depart(player, first, hospital).status(),
                () -> depart(player, second, hospital).status());

        assertThat(statuses).containsExactlyInAnyOrder(204, 409);
        assertThat(occupied(hospital)).isEqualTo(8);
    }

    @Test
    void answeringTheSameRequestTwiceConflicts() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 600, 100, patient("Chirurgie", 0, 1, 0), PersonGroup.NONE);
        player.alarm(mission, rtw);
        awaitStatus(rtw, 5);
        travelMillis = 30_000;
        meetAtRouting();

        List<Integer> statuses = both(() -> depart(player, rtw, hospital).status(),
                () -> depart(player, rtw, hospital).status());

        assertThat(statuses).containsExactlyInAnyOrder(204, 409);
        assertThat(depart(player, rtw, hospital).status()).isEqualTo(409);
        assertThat(occupied(hospital)).isEqualTo(1);
        assertThat(radioStatuses(rtw)).filteredOn(s -> s == 7).hasSize(1);
    }

    /** Beide Anfragen haben geprüft, bevor eine speichert. */
    private void meetAtRouting() {
        var barrier = new CyclicBarrier(2);
        routing.routes = (from, to) -> {
            barrier.await(5, TimeUnit.SECONDS);
            return Optional.of(route(from, to));
        };
    }

    private static List<Integer> both(Supplier<Integer> a, Supplier<Integer> b) {
        var pool = Executors.newFixedThreadPool(2);
        try {
            var x = CompletableFuture.supplyAsync(a, pool);
            var y = CompletableFuture.supplyAsync(b, pool);
            return List.of(x.join(), y.join());
        } finally {
            pool.shutdown();
        }
    }

    private long openRequests(long vehicle) {
        return value("SELECT count(*) FROM radio_messages WHERE vehicle_id = :id AND status = 5 AND NOT handled",
                vehicle, Long.class);
    }

    private List<Integer> radioStatuses(long vehicle) {
        return db.sql("SELECT status FROM radio_messages WHERE vehicle_id = :id ORDER BY id").param("id", vehicle)
                .query(Integer.class).list();
    }

    private List<String> radioTexts(long vehicle) {
        return db.sql("SELECT text FROM radio_messages WHERE vehicle_id = :id ORDER BY id").param("id", vehicle)
                .query(String.class).list();
    }
}
