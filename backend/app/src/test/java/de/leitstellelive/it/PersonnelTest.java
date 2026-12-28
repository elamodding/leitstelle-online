package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.buildings.DutyPlan;
import de.leitstellelive.staff.StandbyLeaders;
import de.leitstellelive.staff.VolunteerCrews;
import de.leitstellelive.vehicles.Turnout;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/** Personal: Grundausstattung, Einstellen, Entlassen, Einteilen, Verlegen und Einsatzhistorie. */
class PersonnelTest extends StaffFixtures {

    @Autowired
    VolunteerCrews crews;
    @Autowired
    VehicleRepository vehicles;
    @Autowired
    TransactionTemplate tx;
    @Autowired
    StandbyLeaders standby;
    @Autowired
    Turnout turnout;

    private static void ok(Response response) {
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
    }

    @Test
    void newStationGetsBaseStaff() {
        Client player = player();
        long station = station(player);

        assertThat(staffOf(station)).hasSize(12);
        assertThat(freeOf(station)).hasSize(12);
        JsonNode staff = player.get("/api/v1/personnel").body();
        assertThat(staff).hasSize(12).allSatisfy(p -> {
            assertThat(p.get("buildingId").asLong()).isEqualTo(station);
            assertThat(p.get("name").asText()).contains(" ");
            assertThat(p.get("trainings").toString()).isEqualTo("[\"agt\"]");
        });
    }

    @Test
    void doctorBaseBringsATrainedDoctor() {
        Client player = rich();
        station(player);
        long base = building(player, "notarztstandort", "Notarzt");

        assertThat(db.sql("SELECT trainings_json::text FROM personnel WHERE building_id = :id ORDER BY id")
                .param("id", base).query(String.class).list()).containsExactly("[\"notarzt\"]", "[]");
    }

    @Test
    void purchaseCrewsTheVehicleAutomatically() {
        Client player = player();
        long station = station(player);

        long vehicle = bought(player, station, "lf-20");

        assertThat(crewOf(vehicle)).hasSize(9);
        assertThat(crew(vehicle)).isEqualTo(9);
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(freeOf(station)).hasSize(3);
    }

    @Test
    void understaffedVehicleMayLeaveButAnEmptyOneMayNot() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "lf-20");

        long thin = bought(player, station, "lf-20");
        assertThat(crew(thin)).isEqualTo(3);
        assertThat(status(thin)).isEqualTo(2);
        assertThat(player.alarm(mission(player, 30, 100), thin).body().get("alarmed").get(0).asLong()).isEqualTo(thin);

        long second = bought(player, station, "lf-20");
        assertThat(status(second)).isEqualTo(6);
        assertThat(crew(second)).isZero();
        assertThat(crewOf(second)).isEmpty();
        long mission = mission(player, 30, 100);
        Response alarm = player.alarm(mission, second);
        assertThat(alarm.status()).isEqualTo(200);
        assertThat(alarm.body().get("alarmed")).isEmpty();
        assertThat(alarm.body().get("rejected").get(0).asLong()).isEqualTo(second);
        assertThat(status(second)).isEqualTo(6);
    }

    @Test
    void dismissalKeepsTheMinimumStaff() {
        Client player = rich();
        long station = station(player);
        assertThat(dismiss(player, station, staffOf(station).subList(0, 1)).status()).isEqualTo(409);
        staff(station, 2);
        train(staffOf(station), "agt");
        assertThat(dismiss(player, station, staffOf(station).subList(0, 3)).status()).isEqualTo(409);
        assertThat(staffOf(station)).hasSize(14);

        assertThat(dismiss(player, station, staffOf(station).subList(0, 2)).status()).isEqualTo(204);

        assertThat(staffOf(station)).hasSize(12);
    }

    @Test
    void dismissalKeepsTheTrainingsOfTheBaseStaff() {
        Client player = rich();
        station(player);
        long base = building(player, "notarztstandort", "Notarzt");
        staff(base, 1);
        List<Long> doctor = staffOf(base).subList(0, 1);

        Response refused = dismiss(player, base, doctor);

        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body().get("message").asText()).contains("1 Notarzt");
        assertThat(staffOf(base)).hasSize(3).containsAll(doctor);
        train(staffOf(base).subList(1, 2), "notarzt");
        assertThat(dismiss(player, base, doctor).status()).isEqualTo(204);
    }

    @Test
    void dismissingAForeignPersonIsNotFound() {
        Client player = rich();
        Client other = rich();
        long station = station(player);
        long foreign = station(other);
        staff(station, 2);
        long stranger = staffOf(foreign).get(0);

        assertThat(dismiss(player, station, List.of(stranger)).status()).isEqualTo(404);
        assertThat(dismiss(player, station, List.of(staffOf(station).get(0), stranger)).status()).isEqualTo(404);
        assertThat(dismiss(player, foreign, List.of(stranger)).status()).isEqualTo(404);
        assertThat(staffOf(station)).hasSize(14);
        assertThat(staffOf(foreign)).hasSize(12);
    }

    @Test
    void dismissingCrewLowersTheCrew() {
        Client player = rich();
        long station = station(player);
        long vehicle = bought(player, station, "lf-20");
        staff(station, 4);
        train(freeOf(station), "agt");

        assertThat(dismiss(player, station, crewOf(vehicle).subList(0, 4)).status()).isEqualTo(204);

        assertThat(crew(vehicle)).isEqualTo(5);
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(staffOf(station)).hasSize(12);
    }

    @Test
    void crewOfAVehicleUnderWayCannotBeChanged() {
        Client player = rich();
        long station = station(player);
        long vehicle = bought(player, station, "lf-20");
        staff(station, 2);
        List<Long> crew = crewOf(vehicle);
        travelMillis = 60_000;
        player.alarm(mission(player, 30, 100), vehicle);

        assertThat(assign(player, vehicle, crew.subList(0, 6)).status()).isEqualTo(409);
        assertThat(auto(player, vehicle).status()).isEqualTo(409);
        assertThat(outOfService(player, vehicle, true).status()).isEqualTo(409);
        assertThat(dismiss(player, station, crew.subList(0, 1)).status()).isEqualTo(409);

        assertThat(crewOf(vehicle)).isEqualTo(crew);
        assertThat(staffOf(station)).hasSize(14);
        assertThat(status(vehicle)).isEqualTo(3);
    }

    @Test
    void crewCanBeSetAndStatusFollows() {
        Client player = player();
        long station = station(player);
        long vehicle = bought(player, station, "lf-20");
        List<Long> all = staffOf(station);

        Response five = assign(player, vehicle, all.subList(7, 12));
        assertThat(five.status()).isEqualTo(200);
        assertThat(five.body().get("crew").asInt()).isEqualTo(5);
        assertThat(five.body().get("status").asInt()).as("unterbesetzt, aber einsatzbereit").isEqualTo(2);
        assertThat(crewOf(vehicle)).containsExactlyElementsOf(all.subList(7, 12));

        assertThat(assign(player, vehicle, all.subList(0, 6)).body().get("status").asInt()).isEqualTo(2);
        assertThat(assign(player, vehicle, List.of()).body().get("crew").asInt()).isZero();
        assertThat(status(vehicle)).isEqualTo(6);
    }

    @Test
    void crewIsLimitedToSeatsAndOwnFreePeople() {
        Client player = rich();
        long station = station(player);
        long otherStation = station(player, SCENE);
        long first = bought(player, station, "lf-20");
        long second = bought(player, station, "tsf-w");
        List<Long> crew = crewOf(first);

        assertThat(assign(player, first, staffOf(station).subList(0, 10)).status()).isEqualTo(400);
        assertThat(assign(player, second, crew.subList(0, 3)).status()).isEqualTo(409);
        assertThat(assign(player, first, staffOf(otherStation).subList(0, 1)).status()).isEqualTo(404);
        assertThat(assign(player, first, List.of(Long.MAX_VALUE)).status()).isEqualTo(404);
        assertThat(crewOf(first)).isEqualTo(crew);
    }

    @Test
    void autoAssignSparesSpecialists() {
        Client player = player();
        long station = station(player);
        long vehicle = bought(player, station, "lf-20");
        assign(player, vehicle, List.of());
        List<Long> specialists = staffOf(station).subList(0, 3);
        train(specialists, "gefahrgut");

        Response response = auto(player, vehicle);

        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body().get("crew").asInt()).isEqualTo(9);
        assertThat(crewOf(vehicle)).doesNotContainAnyElementsOf(specialists);
    }

    @Test
    void autoAssignPicksRequiredSpecialists() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "tsf-w");
        long special = bought(player, station, "gw-gefahrgut");
        assertThat(status(special)).isEqualTo(6);
        List<Long> specialists = freeOf(station).subList(3, 5);
        train(specialists, "gefahrgut");

        assertThat(auto(player, special).status()).isEqualTo(200);

        assertThat(crewOf(special)).hasSize(3).containsAll(specialists);
        assertThat(trained(special, "gefahrgut")).isEqualTo(2);
        assertThat(status(special)).isEqualTo(2);
    }

    @Test
    void autoAssignTakesOnlyTheNeededSeatsOfCourseParticipants() {
        Client player = rich();
        long station = station(player);
        long school = building(player, "feuerwehrschule", "Schule");
        long vehicle = bought(player, station, "lf-20");
        List<Long> participants = crewOf(vehicle).subList(0, 4);
        assertThat(course(player, school, "gefahrgut", participants).status()).isEqualTo(200);
        assertThat(crew(vehicle)).isEqualTo(5);

        // Drei freie Kräfte: Drei Teilnehmer geben ihren Platz ab, einer behält ihn.
        Response response = auto(player, vehicle);

        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(response.body().get("crew").asInt()).isEqualTo(8);
        assertThat(response.body().get("status").asInt()).isEqualTo(2);
        assertThat(crewOf(vehicle)).hasSize(9);
        assertThat(crewOf(vehicle).stream().filter(participants::contains)).hasSize(1);
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id AND course_id IS NOT NULL",
                station, Long.class)).isEqualTo(4);
    }

    @Test
    void autoAssignSwapsInARequiredSpecialistWhenAllSeatsAreTaken() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "tsf-w");
        long special = bought(player, station, "gw-gefahrgut");
        List<Long> people = freeOf(station);
        assign(player, special, people.subList(0, 3));
        train(people.subList(3, 5), "gefahrgut");

        Response response = auto(player, special);

        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(response.body().get("status").asInt()).isEqualTo(2);
        assertThat(crewOf(special)).hasSize(3).containsAll(people.subList(3, 5));
    }

    @Test
    void failedAutoAssignNamesTheNeedAndChangesNothing() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "tsf-w");
        long special = bought(player, station, "gw-gefahrgut");
        train(freeOf(station).subList(0, 1), "gefahrgut");
        List<Long> manual = freeOf(station).subList(1, 2);
        assign(player, special, manual);

        Response response = auto(player, special);

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.body().get("message").asText())
                .contains("mindestens 2 mit Gefahrgut");
        assertThat(crewOf(special)).isEqualTo(manual);
        assertThat(crew(special)).isEqualTo(1);
        assertThat(status(special)).isEqualTo(6);
    }

    @Test
    void vehicleCanBeTakenOutOfServiceAndBack() {
        Client player = player();
        long vehicle = bought(player, station(player), "lf-20");

        Response out = outOfService(player, vehicle, true);
        assertThat(out.status()).isEqualTo(200);
        assertThat(out.body().get("status").asInt()).isEqualTo(6);
        assertThat(out.body().get("outOfService").asBoolean()).isTrue();
        assertThat(crew(vehicle)).isEqualTo(9);
        assertThat(player.alarm(mission(player, 30, 100), vehicle).body().get("alarmed")).isEmpty();
        // Eine neue Einteilung nimmt das Fahrzeug nicht wieder in Dienst.
        assertThat(auto(player, vehicle).body().get("status").asInt()).isEqualTo(6);

        Response back = outOfService(player, vehicle, false);
        assertThat(back.body().get("status").asInt()).isEqualTo(2);
        assertThat(back.body().get("outOfService").asBoolean()).isFalse();
    }

    @Test
    void foreignVehiclesAndStationsAreNotFound() {
        Client owner = rich();
        Client intruder = rich();
        long station = station(owner);
        long vehicle = bought(owner, station, "lf-20");
        long own = station(intruder);
        List<Long> crew = crewOf(vehicle);

        assertThat(assign(intruder, vehicle, List.of()).status()).isEqualTo(404);
        assertThat(auto(intruder, vehicle).status()).isEqualTo(404);
        assertThat(outOfService(intruder, vehicle, true).status()).isEqualTo(404);
        assertThat(relocate(intruder, vehicle, own).status()).isEqualTo(404);
        assertThat(relocate(owner, vehicle, own).status()).isEqualTo(404);
        assertThat(dismiss(intruder, station, freeOf(station).subList(0, 1)).status()).isEqualTo(404);

        assertThat(crewOf(vehicle)).isEqualTo(crew);
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(staffOf(station)).hasSize(12);
        assertThat(intruder.get("/api/v1/personnel").body())
                .allSatisfy(p -> assertThat(p.get("buildingId").asLong()).isEqualTo(own));
    }

    @Test
    void relocationDrivesToTheNewStationWithItsCrew() {
        Client player = rich();
        long source = station(player);
        long target = station(player, SCENE);
        long vehicle = bought(player, source, "lf-20");
        List<Long> crew = crewOf(vehicle);
        travelMillis = 1_500;

        Response response = relocate(player, vehicle, target);

        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(response.body().get("status").asInt()).isEqualTo(1);
        assertThat(response.body().get("buildingId").asLong()).isEqualTo(target);
        eventually().until(() -> value("SELECT count(*) FROM vehicles WHERE id = :id AND status = 1 "
                + "AND route_json IS NOT NULL", vehicle, Long.class) == 1);
        awaitStatus(vehicle, 2);
        assertThat(value("SELECT ST_Y(geom::geometry) FROM vehicles WHERE id = :id", vehicle, Double.class))
                .isEqualTo(SCENE.lat());
        assertThat(crewOf(vehicle)).isEqualTo(crew);
        assertThat(staffOf(target)).hasSize(21).containsAll(crew);
        assertThat(staffOf(source)).hasSize(3);
        assertThat(crew(vehicle)).isEqualTo(9);
    }

    @Test
    void relocationChecksStatusBuildingSlotsAndPersonnelLimit() {
        Client player = rich();
        long source = station(player);
        long full = station(player, SCENE);
        long crowded = station(player, SCENE);
        long ems = building(player, "rettungswache", "Rettung");
        long vehicle = bought(player, source, "lf-20");
        for (int i = 0; i < 4; i++) {
            bought(player, full, "tsf-w");
        }
        staff(crowded, 20);
        staff(crowded, 8);
        List<Long> crew = crewOf(vehicle);

        assertThat(relocate(player, vehicle, source).status()).isEqualTo(400);
        assertThat(relocate(player, vehicle, ems).status()).isEqualTo(400);
        assertThat(relocate(player, vehicle, full).status()).isEqualTo(409);
        assertThat(relocate(player, vehicle, crowded).status()).isEqualTo(409);
        outOfService(player, vehicle, true);
        assertThat(relocate(player, vehicle, crowded).status()).isEqualTo(409);

        assertThat(value("SELECT building_id FROM vehicles WHERE id = :id", vehicle, Long.class)).isEqualTo(source);
        assertThat(crewOf(vehicle)).isEqualTo(crew);
        assertThat(staffOf(source)).containsAll(crew);
        assertThat(staffOf(crowded)).hasSize(40);
    }

    @Test
    void opposingParallelRelocationsFinishWithoutDeadlock() {
        Client player = rich();
        long a = station(player);
        long b = station(player, SCENE);
        long first = bought(player, a, "tsf-w");
        long second = bought(player, b, "tsf-w");
        travelMillis = 50;
        player.get("/api/v1/config");

        for (int round = 0; round < 6; round++) {
            long toFirst = round % 2 == 0 ? b : a;
            long toSecond = round % 2 == 0 ? a : b;

            List<Response> responses = parallel(2,
                    i -> i == 0 ? relocate(player, first, toFirst) : relocate(player, second, toSecond));

            for (Response response : responses) {
                assertThat(response.status()).as("Runde %s: %s", round, response.body()).isEqualTo(200);
            }
            awaitStatus(first, 2);
            awaitStatus(second, 2);
            assertThat(staffOf(toFirst)).containsAll(crewOf(first));
            assertThat(staffOf(toSecond)).containsAll(crewOf(second));
        }
    }

    @Test
    void historyShowsOwnMissionsNewestFirstAndNothingForForeignVehicles() {
        Client owner = player();
        long vehicle = bought(owner, station(owner), "lf-20");
        long first = mission(owner, 30, 100);
        long second = mission(owner, 30, 100);
        travelMillis = 60_000;
        owner.alarm(first, vehicle);
        owner.redirect(second, vehicle);

        Response history = owner.get("/api/v1/vehicles/" + vehicle + "/missions");

        assertThat(history.status()).isEqualTo(200);
        List<Long> missionIds = new ArrayList<>();
        history.body().forEach(e -> missionIds.add(e.get("missionId").asLong()));
        assertThat(missionIds).containsExactly(second, first);
        assertThat(history.body().get(0).get("keyword").asText()).isEqualTo("Testeinsatz");
        assertThat(history.body().get(0).get("address").asText()).isEqualTo("Teststraße 1");
        assertThat(history.body().get(0).get("alarmedAt").asText()).isNotBlank();
        // Fremde Fahrzeuge liefern wie unbekannte eine leere Liste.
        Response foreign = player().get("/api/v1/vehicles/" + vehicle + "/missions");
        assertThat(foreign.status()).isEqualTo(200);
        assertThat(foreign.body()).isEmpty();
    }

    private long droneStation(Client player) {
        long station = station(player);
        db.sql("UPDATE buildings SET extensions_json = '[\"drohneneinheit\"]' WHERE id = :id").param("id", station).update();
        // Zuerst verlangt das Spiel ein Löschfahrzeug. Danach sind wieder zwölf frei.
        bought(player, station, "lf-20");
        staff(station, 9);
        return station;
    }

    /** Das MTF Drohne: mit Drohne zu zweit und mit Ausbildung, ohne sie als Mannschaftstransporter zu elft. */
    @Test
    void theDroneCarrierRidesWithOrWithoutItsDrone() {
        Client player = rich();
        long station = droneStation(player);
        train(freeOf(station).subList(5, 7), "drohne");
        long vehicle = bought(player, station, "mtf-drohne");
        assertThat(crew(vehicle)).isEqualTo(2);
        assertThat(trained(vehicle, "drohne")).isEqualTo(2);
        assertThat(status(vehicle)).isEqualTo(2);

        JsonNode without = player.send("PUT", "/api/v1/vehicles/" + vehicle + "/drone", Map.of("drone", false), true).body();
        assertThat(without.get("drone").asBoolean()).isFalse();
        assertThat(without.get("crew").asInt()).isEqualTo(11);
        assertThat(freeOf(station)).hasSize(1);

        // Die Einteilung bleibt, neben der Drohne fahren aber nur die beiden mit der Ausbildung mit.
        JsonNode with = player.send("PUT", "/api/v1/vehicles/" + vehicle + "/drone", Map.of("drone", true), true).body();
        assertThat(with.get("crew").asInt()).isEqualTo(2);
        assertThat(with.at("/trainings/drohne").asInt()).isEqualTo(2);
        assertThat(crewOf(vehicle)).hasSize(11);

        long engine = value("SELECT min(id) FROM vehicles WHERE building_id = :id", station, Long.class);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + engine + "/drone", Map.of("drone", false), true).status()).isEqualTo(400);
    }

    @Test
    void withoutTheDroneNobodyNeedsTheTraining() {
        Client player = rich();
        long station = droneStation(player);
        long vehicle = bought(player, station, "mtf-drohne");
        assertThat(status(vehicle)).isEqualTo(6);

        ok(player.send("PUT", "/api/v1/vehicles/" + vehicle + "/drone", Map.of("drone", false), true));

        assertThat(status(vehicle)).isEqualTo(2);
        long search = mission(player, "[{\"type\":\"vehicle\",\"role\":\"DROHNE\",\"count\":1}]", 1, 100, List.of(), List.of());
        long transport = mission(player, "[{\"type\":\"vehicle\",\"role\":\"MTF\",\"count\":1}]", 1, 100, List.of(), List.of());
        travelMillis = 100;
        ok(player.alarm(search, vehicle));
        awaitStatus(vehicle, 4);
        assertThat(player.send("PUT", "/api/v1/vehicles/" + vehicle + "/drone", Map.of("drone", true), true).status()).isEqualTo(409);
        assertThat(missionState(search)).isEqualTo("OPEN");
        assertThat(player.recall(search, vehicle).status()).isEqualTo(204);
        ok(player.alarm(transport, vehicle));
        eventually().until(() -> missionState(transport).equals("DONE"));
        awaitStatus(vehicle, 2);
    }

    @Test
    void theOnlyPlatoonLeaderMovesFromTheFireEngineToTheCommandCar() {
        Client player = rich();
        long station = station(player);
        long engine = bought(player, station, "lf-20");
        long leader = crewOf(engine).get(0);
        train(List.of(leader), "zugfuehrer");

        long command = bought(player, station, "elw-1");

        assertThat(status(command)).isEqualTo(2);
        assertThat(crewOf(command)).contains(leader);
        assertThat(status(engine)).isEqualTo(2);
        assertThat(crew(engine)).as("freie Kräfte rücken nach").isEqualTo(9);
    }

    @Test
    void aNewEngineLeavesSpecialistsToTheVehiclesThatWaitForThem() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "tsf-w");
        long special = bought(player, station, "gw-gefahrgut");
        assertThat(status(special)).isEqualTo(6);
        staff(station, 5);
        List<Long> one = freeOf(station).subList(0, 1);
        train(one, "gefahrgut");

        long engine = bought(player, station, "lf-20");

        assertThat(crew(engine)).isEqualTo(9);
        assertThat(crewOf(engine)).doesNotContainAnyElementsOf(one);
    }

    @Test
    void aReturningLeaderTakesTheWaitingCommandCar() {
        Client player = rich();
        long station = station(player);
        long engine = bought(player, station, "lf-20");
        train(crewOf(engine).subList(0, 1), "zugfuehrer");
        player.alarm(mission(player, 1, 100), engine);
        assertThat(status(engine)).isEqualTo(3);
        long command = bought(player, station, "elw-1");
        assertThat(status(command)).as("der Zugführer ist unterwegs").isEqualTo(6);

        eventually().until(() -> status(command) == 2);

        assertThat(status(engine)).isEqualTo(2);
    }

    @Test
    void volunteersLeaveTheLeaderToTheCommandCar() {
        Client player = rich();
        long station = station(player);
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        staff(station, 8);
        train(freeOf(station), "agt");
        long engine = bought(player, station, "lf-20");
        long command = bought(player, station, "elw-1");
        List<Long> leader = staffOf(station).subList(0, 1);
        train(leader, "zugfuehrer");
        personnel.settleVolunteers();
        travelMillis = 50;
        for (int i = 0; i < 6; i++) {
            db.sql("UPDATE vehicles SET status = 2, crew = 9, current_mission_id = NULL WHERE id = :id").param("id", engine).update();
            db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
            tx.executeWithoutResult(s -> crews.draw(station, List.of(vehicles.find(engine).orElseThrow()), false));
            assertThat(crewOf(engine)).isNotEmpty().doesNotContainAnyElementsOf(leader);
            db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
            tx.executeWithoutResult(s -> crews.draw(station, List.of(vehicles.find(engine).orElseThrow(), vehicles.find(command).orElseThrow()), false));
            assertThat(crewOf(command)).containsAll(leader);
        }
    }

    @Test
    void theUnitOfTheVehicleComesAndLeadersTakeTurnsOnWatch() {
        Client player = rich();
        long station = station(player);
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        staff(station, 12);
        long gkw = db.sql("SELECT id FROM vehicle_types WHERE key = 'gkw'").query(Long.class).single();
        long tz = db.sql("SELECT id FROM vehicle_types WHERE key = 'mtw-tz'").query(Long.class).single();
        long engine = bought(player, station, "lf-20");
        long command = bought(player, station, "mtf");
        db.sql("UPDATE vehicles SET type_id = :type WHERE id = :id").param("type", gkw).param("id", engine).update();
        db.sql("UPDATE vehicles SET type_id = :type WHERE id = :id").param("type", tz).param("id", command).update();
        db.sql("UPDATE buildings SET type_id = (SELECT id FROM building_types WHERE key = 'thw-ortsverband') WHERE id = :id").param("id", station).update();
        List<Long> leaders = staffOf(station).subList(0, 2);
        train(leaders, "thw-zugfuehrung");
        personnel.settleVolunteers();
        List<Vehicle> alone = List.of(vehicles.find(engine).orElseThrow());
        List<Vehicle> both = List.of(alone.get(0), vehicles.find(command).orElseThrow());
        for (int i = 0; i < 10; i++) {
            db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
            tx.executeWithoutResult(s -> crews.draw(station, alone, false));
            assertThat(crewOf(engine)).hasSizeGreaterThanOrEqualTo(6).doesNotContainAnyElementsOf(leaders);
        }
        db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
        JsonNode watch = player.get("/api/v1/buildings/" + station + "/watch").body();
        assertThat(watch).hasSize(1);
        String name = watch.at("/0/name").asText();
        Instant until = Instant.parse(watch.at("/0/until").asText());
        assertThat(watch.at("/0/next").asText()).as("wechseln sich ab").isNotBlank().isNotEqualTo(name);
        assertThat(until).isBetween(Instant.now(), Instant.now().plus(Duration.ofHours(24)));
        assertThat(standby.led(Map.of(station, both), Instant.now())).as("nur das Führungsfahrzeug").containsExactly(command);

        // Während eines Dienstes sind ohnehin alle da, der Test soll aber zu jeder Uhrzeit gelten.
        long quiet = LongStream.range(0, 10_000).filter(seed -> !DutyPlan.onDuty(seed, Instant.now()) && !DutyPlan.onDuty(seed, Instant.now().plusSeconds(120))).findFirst().orElseThrow();
        db.sql("UPDATE buildings SET duty_seed = :seed WHERE id = :id").param("seed", quiet).param("id", station).update();
        tx.executeWithoutResult(s -> {
            Map<Long, Turnout.Delay> delays = turnout.roll(both, Instant.now());
            assertThat(delays.get(command).kind()).isEqualTo(Turnout.Kind.WATCH);
            assertThat(delays.get(engine).time()).isGreaterThan(delays.get(command).time());
            assertThat(Turnout.shared(delays, List.of(command, engine))).isEqualTo(delays.get(engine));
            crews.draw(station, both, false);
        });
        assertThat(db.sql("SELECT name FROM personnel WHERE vehicle_id = :id").param("id", command).query(String.class).list()).contains(name);
        db.sql("UPDATE vehicles SET status = 3 WHERE id = :id").param("id", command).update();
        assertThat(player.get("/api/v1/buildings/" + station + "/watch").body().at("/0/name").asText("")).as("der Nächste springt ein").isNotEqualTo(name);

        settings.set("volunteer.watchHours", 0);
        try {
            assertThat(player.get("/api/v1/buildings/" + station + "/watch").body()).isEmpty();
        } finally {
            settings.set("volunteer.watchHours", 24);
        }
        assertThat(player().get("/api/v1/buildings/" + station + "/watch").status()).isEqualTo(404);
    }

    @Test
    void leadersWithSeveralTrainingsStayForTheVehicleThatNeedsThem() {
        Client player = rich();
        long station = station(player);
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        staff(station, 6);
        long pump = bought(player, station, "lf-20");
        long command = bought(player, station, "mtf");
        long radio = bought(player, station, "mtf");
        become(pump, "lkw-pumpe");
        become(command, "mtw-tz");
        become(radio, "fuekw-thw");
        db.sql("UPDATE vehicles SET status = 2 WHERE building_id = :id").param("id", station).update();
        db.sql("UPDATE buildings SET type_id = (SELECT id FROM building_types WHERE key = 'thw-ortsverband') WHERE id = :id").param("id", station).update();
        List<Long> staff = staffOf(station);
        long leader = staff.get(0);
        long both = staff.get(1);
        train(List.of(leader, both), "thw-zugfuehrung");
        train(List.of(both), "fuehrung-kommunikation");
        train(List.of(leader), "hochleistungspumpen");
        train(staff.subList(2, 6), "hochleistungspumpen");
        for (int i = 0; i < 20; i++) {
            db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
            tx.executeWithoutResult(s -> crews.draw(station, List.of(vehicles.find(pump).orElseThrow()), true));
            assertThat(crewOf(pump)).as("Pumpen können auch die anderen").isNotEmpty().doesNotContain(leader, both);
            db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
            tx.executeWithoutResult(s -> crews.draw(station, List.of(vehicles.find(command).orElseThrow()), true));
            assertThat(crewOf(command)).as("Der FüKW behält seine Führungskraft").isNotEmpty().doesNotContain(both);
        }
    }

    private void become(long vehicle, String type) {
        db.sql("UPDATE vehicles SET type_id = (SELECT id FROM vehicle_types WHERE key = :key) WHERE id = :id").param("key", type).param("id", vehicle).update();
    }

    @Test
    void specialVehiclesDoNotTakeTheVolunteersFromTheEngine() {
        Client player = rich();
        long station = station(player);
        db.sql("UPDATE buildings SET volunteer = true, level = 5 WHERE id = :id").param("id", station).update();
        staff(station, 12);
        train(freeOf(station), "agt");
        long engine = bought(player, station, "lf-20");
        List<Long> commands = List.of(bought(player, station, "elw-1"), bought(player, station, "elw-1"), bought(player, station, "elw-1"));
        train(staffOf(station).subList(0, 3), "zugfuehrer");
        personnel.settleVolunteers();
        List<Long> all = new java.util.ArrayList<>(commands);
        all.add(engine);
        db.sql("UPDATE vehicles SET status = 2 WHERE id IN (:ids)").param("ids", all).update();
        assertThat(crews.dependable(vehicles.ofBuilding(station))).anySatisfy(v -> {
            assertThat(v.id()).isEqualTo(engine);
            assertThat(v.crew()).isGreaterThanOrEqualTo(6);
        });
    }
}
