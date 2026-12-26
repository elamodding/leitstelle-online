package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Lehrgänge: Start, Ende über den Job und alle Ablehnungen. */
class CourseTest extends StaffFixtures {

    private static final long GEFAHRGUT_COST = 3_500;

    @AfterEach
    void normalDuration() {
        settings.set("trainings.durationFactor", 1.0);
    }

    /** Der Lehrgang dauert damit nur die Mindestzeit von einer Sekunde. */
    private void shortCourses() {
        settings.set("trainings.durationFactor", 0.000001);
    }

    private long school(Client client) {
        return building(client, "feuerwehrschule", "Schule");
    }

    private long courses(long school) {
        return value("SELECT count(*) FROM courses WHERE building_id = :id", school, Long.class);
    }

    private long gefahrgutHolders(long station) {
        return value("SELECT count(*) FROM personnel WHERE building_id = :id AND jsonb_exists(trainings_json, 'gefahrgut')",
                station, Long.class);
    }

    @Test
    void startChargesPerParticipantAndLeavesTheVehicleShortStaffed() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long vehicle = bought(player, station, "lf-20");
        List<Long> participants = crewOf(vehicle).subList(0, 4);
        long before = credits(player);

        Response response = course(player, school, "gefahrgut", participants);

        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(credits(player)).isEqualTo(before - 4 * GEFAHRGUT_COST);
        assertThat(crew(vehicle)).isEqualTo(5);
        assertThat(status(vehicle)).as("unterbesetzt, aber einsatzbereit").isEqualTo(2);
        assertThat(crewOf(vehicle)).hasSize(9);
        JsonNode running = response.body().get("courses");
        assertThat(running).hasSize(1);
        assertThat(running.get(0).get("training").asText()).isEqualTo("gefahrgut");
        assertThat(running.get(0).get("participants").asInt()).isEqualTo(4);
        assertThat(Instant.parse(running.get(0).get("endsAt").asText())).isAfter(Instant.now().plusSeconds(3_600));
        assertThat(player.get("/api/v1/personnel").body())
                .filteredOn(p -> participants.contains(p.get("id").asLong()))
                .allSatisfy(p -> {
                    assertThat(p.get("course").asText()).isEqualTo("gefahrgut");
                    assertThat(p.hasNonNull("courseEndsAt")).isTrue();
                });
        assertThat(player.alarm(mission(player, 30, 100), vehicle).body().get("alarmed")).hasSize(1);
    }

    @Test
    void finishedCourseGrantsTheTrainingAndRestoresTheVehicle() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long vehicle = bought(player, station, "lf-20");
        shortCourses();

        assertThat(course(player, school, "gefahrgut", crewOf(vehicle)).status()).isEqualTo(200);
        assertThat(status(vehicle)).isEqualTo(6);

        awaitStatus(vehicle, 2);
        assertThat(crew(vehicle)).isEqualTo(9);
        assertThat(trained(vehicle, "gefahrgut")).isEqualTo(9);
        assertThat(gefahrgutHolders(station)).isEqualTo(9);
        assertThat(courses(school)).isZero();
        awaitBack(player);
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id AND course_id IS NOT NULL",
                station, Long.class)).isZero();
    }

    private Response waiting(Client client, long school, List<Long> ids, int minutes) {
        return client.post("/api/v1/buildings/" + school + "/courses", Map.of("training", "gefahrgut", "ids", ids, "vehicleIds", carriers(ids),
                "waitMinutes", minutes));
    }

    @Test
    void theSchoolWaitsUpToADayUnlessTheOrganiserBeginsEarlier() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long vehicle = bought(player, station, "lf-20");
        assertThat(waiting(player, school, crewOf(vehicle), 1441).status()).isEqualTo(400);

        JsonNode open = waiting(player, school, crewOf(vehicle), 1440).body().get("courses").get(0);
        Instant start = Instant.parse(open.get("startsAt").asText());
        Instant end = Instant.parse(open.get("endsAt").asText());
        assertThat(start).isAfter(Instant.now().plus(Duration.ofHours(23)));

        String begin = "/api/v1/courses/" + open.get("id").asLong() + "/start";
        assertThat(player().post(begin, null).status()).isEqualTo(404);
        eventually().until(() -> value("SELECT count(*) FROM vehicles WHERE course_id = :id AND arrive_at IS NOT NULL",
                open.get("id").asLong(), Long.class) == 0);
        Response begun = player.post(begin, null);
        assertThat(begun.status()).as("%s", begun.body()).isEqualTo(200);
        JsonNode running = begun.body().get("courses").get(0);
        assertThat(Instant.parse(running.get("startsAt").asText())).isBefore(Instant.now().plusSeconds(1));
        assertThat(Duration.between(Instant.parse(running.get("startsAt").asText()), Instant.parse(running.get("endsAt").asText())))
                .isEqualTo(Duration.between(start, end));
        assertThat(player.post(begin, null).status()).isEqualTo(409);
    }

    @Test
    void theLongestWaitIsASetting() {
        Client player = rich();
        long vehicle = bought(player, station(player), "lf-20");
        long school = school(player);
        settings.set("trainings.maxWaitHours", 2);
        try {
            assertThat(waiting(player, school, crewOf(vehicle), 240).body().toString()).contains("höchstens 2 Stunden");
        } finally {
            settings.set("trainings.maxWaitHours", 24);
        }
    }

    @Test
    void trainingOfAVehicleUnderWayCountsAfterItsReturn() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long vehicle = bought(player, station, "lf-20");
        long mission = mission(player, 600, 100);
        travelMillis = 100;
        shortCourses();
        assertThat(course(player, school, "gefahrgut", crewOf(vehicle).subList(0, 2)).status()).isEqualTo(200);
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(player.alarm(mission, vehicle).body().get("alarmed")).hasSize(1);

        eventually().until(() -> courses(school) == 0);
        assertThat(gefahrgutHolders(station)).isEqualTo(2);
        assertThat(status(vehicle)).isIn(3, 4);
        assertThat(crew(vehicle)).isEqualTo(7);
        assertThat(trained(vehicle, "gefahrgut")).isZero();

        awaitStatus(vehicle, 4);
        assertThat(player.recall(mission, vehicle).status()).isLessThan(300);
        awaitStatus(vehicle, 2);
        // Die beiden fahren mit einem eigenen Fahrzeug von der Schule zurück.
        awaitBack(player);
        assertThat(crew(vehicle)).isEqualTo(9);
        assertThat(trained(vehicle, "gefahrgut")).isEqualTo(2);
    }

    @Test
    void duplicateFinishJobIsHarmless() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        shortCourses();
        assertThat(course(player, school, "gefahrgut", staffOf(station).subList(0, 2)).status()).isEqualTo(200);
        long id = value("SELECT id FROM courses WHERE building_id = :id", school, Long.class);
        db.sql("INSERT INTO jobs (type, ref_id, run_at) SELECT type, ref_id, run_at FROM jobs "
                + "WHERE type = 'course.finish' AND ref_id = :id").param("id", id).update();

        eventually().until(() -> value("SELECT count(*) FROM jobs WHERE type = 'course.finish' AND ref_id = :id",
                id, Long.class) == 0);

        assertThat(courses(school)).isZero();
        assertThat(db.sql("SELECT trainings_json::text FROM personnel WHERE id IN (:ids)")
                .param("ids", staffOf(station).subList(0, 2)).query(String.class).list())
                .containsOnly("[\"agt\", \"gefahrgut\"]");
    }

    @Test
    void courseNeedsTheRightSchoolAndKnownTraining() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long emsSchool = building(player, "rettungsschule", "RD-Schule");
        List<Long> one = staffOf(station).subList(0, 1);
        long before = credits(player);

        assertThat(course(player, emsSchool, "gefahrgut", one).status()).isEqualTo(400);
        assertThat(course(player, station, "gefahrgut", one).status()).isEqualTo(400);
        assertThat(course(player, school, "gibtsnicht", one).status()).isEqualTo(400);

        assertThat(credits(player)).isEqualTo(before);
        assertThat(freeOf(station)).hasSize(12);
        assertThat(course(player, school, "notfallsanitaeter", one).status()).isEqualTo(200);
    }

    @Test
    void courseRejectsOtherOrganisationAndForeignPeopleOrSchools() {
        Client player = rich();
        Client other = rich();
        long station = station(player);
        long ems = building(player, "rettungswache", "Rettung");
        long school = school(player);
        long foreignStation = station(other);
        long foreignSchool = school(other);
        List<Long> one = staffOf(station).subList(0, 1);

        assertThat(course(player, school, "gefahrgut", staffOf(ems).subList(0, 1)).status()).isEqualTo(404);
        assertThat(course(player, school, "gefahrgut", staffOf(foreignStation).subList(0, 1)).status())
                .isEqualTo(404);
        assertThat(course(player, foreignSchool, "gefahrgut", one).status()).isEqualTo(404);
        assertThat(courses(school)).isZero();
        assertThat(courses(foreignSchool)).isZero();
    }

    @Test
    void classroomsAndSeatsAreLimited() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        List<Long> people = staffOf(station);

        assertThat(course(player, school, "gefahrgut", people.subList(0, 11)).status()).isEqualTo(400);
        assertThat(course(player, school, "gefahrgut", List.of()).status()).isEqualTo(400);
        assertThat(course(player, school, "gefahrgut", people.subList(0, 10)).status()).isEqualTo(200);
        assertThat(course(player, school, "taucher", people.subList(10, 11)).status()).isEqualTo(200);
        long balance = credits(player);
        assertThat(course(player, school, "taucher", people.subList(11, 12)).status()).isEqualTo(409);

        assertThat(courses(school)).isEqualTo(2);
        assertThat(credits(player)).isEqualTo(balance);
    }

    @Test
    void parallelStartsDoNotOverbookClassrooms() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        List<Long> people = staffOf(station);
        player.get("/api/v1/config");

        List<Integer> statuses = parallel(5,
                i -> course(player, school, "gefahrgut", List.of(people.get(i))).status());

        assertThat(statuses).filteredOn(s -> s == 200).hasSize(2);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(3);
        assertThat(courses(school)).isEqualTo(2);
        assertThat(freeOf(station)).hasSize(10);
    }

    @Test
    void busyOrAlreadyTrainedPeopleAreRejected() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        List<Long> people = staffOf(station);
        train(people.subList(1, 2), "gefahrgut");
        assertThat(course(player, school, "taucher", people.subList(0, 1)).status()).isEqualTo(200);
        long balance = credits(player);

        assertThat(course(player, school, "gefahrgut", people.subList(0, 1)).status()).isEqualTo(409);
        assertThat(course(player, school, "gefahrgut", people.subList(1, 3)).status()).isEqualTo(409);

        assertThat(credits(player)).isEqualTo(balance);
        assertThat(courses(school)).isEqualTo(1);
        assertThat(freeOf(station)).contains(people.get(2));
    }

    @Test
    void peopleOfAVehicleUnderWayCannotStartACourse() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long vehicle = bought(player, station, "lf-20");
        travelMillis = 60_000;
        player.alarm(mission(player, 30, 100), vehicle);
        long balance = credits(player);

        assertThat(course(player, school, "gefahrgut", crewOf(vehicle).subList(0, 1)).status()).isEqualTo(409);

        assertThat(courses(school)).isZero();
        assertThat(credits(player)).isEqualTo(balance);
    }

    @Test
    void participantsCannotBeDismissedMovedOrReassigned() {
        Client player = rich();
        long station = station(player);
        long target = station(player, SCENE);
        long school = school(player);
        long vehicle = bought(player, station, "lf-20");
        long second = bought(player, station, "tsf-w");
        staff(station, 5);
        List<Long> participant = crewOf(vehicle).subList(0, 1);
        List<Long> freeParticipant = freeOf(station).subList(0, 1);
        train(freeParticipant, "agt");
        assertThat(course(player, school, "gefahrgut", List.of(participant.get(0), freeParticipant.get(0))).status())
                .isEqualTo(200);
        assertThat(status(vehicle)).isEqualTo(2);

        assertThat(dismiss(player, station, participant).status()).isEqualTo(409);
        assertThat(dismiss(player, station, freeParticipant).status()).isEqualTo(409);
        assertThat(relocate(player, vehicle, target).status()).isEqualTo(409);
        assertThat(assign(player, second, freeParticipant).status()).isEqualTo(409);

        assertThat(staffOf(station)).hasSize(17).containsAll(participant);
        assertThat(value("SELECT building_id FROM vehicles WHERE id = :id", vehicle, Long.class)).isEqualTo(station);
        assertThat(staffOf(target)).hasSize(12);
    }

    @Test
    void courseWithoutEnoughCreditsChangesNothing() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long vehicle = bought(player, station, "lf-20");
        db.sql("UPDATE users SET credits = :c WHERE id = :id").param("c", GEFAHRGUT_COST * 4 - 1)
                .param("id", player.id).update();

        assertThat(course(player, school, "gefahrgut", crewOf(vehicle).subList(0, 4)).status()).isEqualTo(409);

        assertThat(courses(school)).isZero();
        assertThat(crew(vehicle)).isEqualTo(9);
        assertThat(status(vehicle)).isEqualTo(2);
        assertThat(credits(player)).isEqualTo(GEFAHRGUT_COST * 4 - 1);
    }
}
