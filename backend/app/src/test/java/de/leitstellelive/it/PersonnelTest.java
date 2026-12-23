package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Personal: Grundausstattung, Einstellen, Entlassen, Einteilen, Verlegen und Einsatzhistorie. */
class PersonnelTest extends StaffFixtures {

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
            assertThat(p.get("trainings")).isEmpty();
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
    void vehicleWithoutEnoughPeopleIsStatusSixAndCannotBeAlarmed() {
        Client player = player();
        long station = station(player);
        bought(player, station, "lf-20");

        long second = bought(player, station, "lf-20");

        assertThat(status(second)).isEqualTo(6);
        assertThat(crew(second)).isZero();
        assertThat(crewOf(second)).isEmpty();
        assertThat(freeOf(station)).hasSize(3);
        long mission = mission(player, 30, 100);
        Response alarm = player.alarm(mission, second);
        assertThat(alarm.status()).isEqualTo(200);
        assertThat(alarm.body().get("alarmed")).isEmpty();
        assertThat(alarm.body().get("rejected").get(0).asLong()).isEqualTo(second);
        assertThat(status(second)).isEqualTo(6);
    }

    @Test
    void hiringCostsCreditsPerPersonAndIsBooked() {
        Client player = player();
        long station = station(player);
        long before = credits(player);

        assertThat(hire(player, station, 3).status()).isEqualTo(204);

        assertThat(staffOf(station)).hasSize(15);
        assertThat(credits(player)).isEqualTo(before - 3 * settings.getLong("economy.hireCost"));
        assertThat(db.sql("SELECT amount FROM transactions WHERE user_id = :u AND reason LIKE 'Einstellung: 3 %'")
                .param("u", player.id).query(Long.class).single())
                .isEqualTo(-3 * settings.getLong("economy.hireCost"));
    }

    @Test
    void hiringStopsAtStationCapacityAndValidatesTheCount() {
        Client player = rich();
        long station = station(player);
        assertThat(hire(player, station, 0).status()).isEqualTo(400);
        assertThat(hire(player, station, 51).status()).isEqualTo(400);
        assertThat(hire(player, station, 29).status()).isEqualTo(409);
        assertThat(staffOf(station)).hasSize(12);

        assertThat(hire(player, station, 28).status()).isEqualTo(204);
        long balance = credits(player);
        assertThat(hire(player, station, 1).status()).isEqualTo(409);

        assertThat(staffOf(station)).hasSize(40);
        assertThat(credits(player)).isEqualTo(balance);
    }

    @Test
    void hiringWithoutCreditsChangesNothing() {
        Client player = player();
        long station = station(player);
        bought(player, station, "lf-20");
        db.sql("UPDATE users SET credits = 299 WHERE id = :id").param("id", player.id).update();

        assertThat(hire(player, station, 1).status()).isEqualTo(409);

        assertThat(staffOf(station)).hasSize(12);
        assertThat(credits(player)).isEqualTo(299);
    }

    @Test
    void firstVehicleMustStayAffordableWhileHiring() {
        Client player = player();
        long station = station(player);
        // Das günstigste Löschfahrzeug kostet 6.500.
        db.sql("UPDATE users SET credits = 6800 WHERE id = :id").param("id", player.id).update();

        assertThat(hire(player, station, 1).status()).isEqualTo(204);
        Response refused = hire(player, station, 1);

        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body().get("message").asText()).contains("erstes Fahrzeug");
        assertThat(credits(player)).isEqualTo(6500);
        assertThat(staffOf(station)).hasSize(13);

        bought(player, station, "tsf-w");
        db.sql("UPDATE users SET credits = 300 WHERE id = :id").param("id", player.id).update();
        assertThat(hire(player, station, 1).status()).isEqualTo(204);
    }

    @Test
    void parallelHiringNeverExceedsCapacity() {
        Client player = rich();
        long station = station(player);
        player.get("/api/v1/config");
        long before = credits(player);

        List<Integer> statuses = parallel(8, i -> hire(player, station, 10).status());

        assertThat(statuses).filteredOn(s -> s == 204).hasSize(2);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(6);
        assertThat(staffOf(station)).hasSize(32);
        assertThat(credits(player)).isEqualTo(before - 20 * settings.getLong("economy.hireCost"));
    }

    @Test
    void dismissalKeepsTheMinimumStaff() {
        Client player = rich();
        long station = station(player);
        assertThat(dismiss(player, station, staffOf(station).subList(0, 1)).status()).isEqualTo(409);
        assertThat(hire(player, station, 2).status()).isEqualTo(204);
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
        hire(player, base, 1);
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
        hire(player, station, 2);
        long stranger = staffOf(foreign).get(0);

        assertThat(dismiss(player, station, List.of(stranger)).status()).isEqualTo(404);
        assertThat(dismiss(player, station, List.of(staffOf(station).get(0), stranger)).status()).isEqualTo(404);
        assertThat(dismiss(player, foreign, List.of(stranger)).status()).isEqualTo(404);
        assertThat(staffOf(station)).hasSize(14);
        assertThat(staffOf(foreign)).hasSize(12);
    }

    @Test
    void dismissingCrewLowersTheCrewAndSetsStatusSix() {
        Client player = rich();
        long station = station(player);
        long vehicle = bought(player, station, "lf-20");
        hire(player, station, 4);

        assertThat(dismiss(player, station, crewOf(vehicle).subList(0, 4)).status()).isEqualTo(204);

        assertThat(crew(vehicle)).isEqualTo(5);
        assertThat(status(vehicle)).isEqualTo(6);
        assertThat(staffOf(station)).hasSize(12);
    }

    @Test
    void crewOfAVehicleUnderWayCannotBeChanged() {
        Client player = rich();
        long station = station(player);
        long vehicle = bought(player, station, "lf-20");
        hire(player, station, 2);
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
        assertThat(five.body().get("status").asInt()).isEqualTo(6);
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
        assertThat(status(vehicle)).isEqualTo(6);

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
                .contains("mindestens 2", "davon 2 mit Gefahrgut");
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
        assertThat(hire(intruder, station, 1).status()).isEqualTo(404);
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
        hire(player, crowded, 20);
        hire(player, crowded, 8);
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
}
