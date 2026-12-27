package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.staff.CourseService;
import de.leitstellelive.users.Role;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Ein Fahrzeug bringt die Teilnehmer zur Schule, wartet dort im Status 6 und fährt sie wieder heim. */
class CourseTripTest extends AdminFixtures {

    @Autowired
    CourseService courses;

    @AfterEach
    void normalDuration() {
        settings.set("trainings.durationFactor", 1.0);
    }

    private long school(Client client) {
        return building(client, "feuerwehrschule", "Schule");
    }

    private Response start(Client client, long school, String training, List<Long> ids, Long... vehicles) {
        return client.post("/api/v1/buildings/" + school + "/courses",
                Map.of("training", training, "ids", ids, "vehicleIds", List.of(vehicles)));
    }

    private JsonNode shown(Client client, long id) {
        return StreamSupport.stream(state(client).get("vehicles").spliterator(), false)
                .filter(v -> v.get("id").asLong() == id).findFirst().orElseThrow();
    }

    private boolean onTrip(long vehicle) {
        return value("SELECT school_trip FROM vehicles WHERE id = :id", vehicle, Boolean.class);
    }

    private long courseAt(long school) {
        return value("SELECT max(id) FROM courses WHERE building_id = :id", school, Long.class);
    }

    @Test
    void theVehicleDrivesThereWaitsAndComesBackBlockedAllTheTime() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long carrier = bought(player, station, "lf-20");
        long mission = mission(player, 600, 100);
        travelMillis = 1_500;
        List<Long> people = crewOf(carrier).subList(0, 6);

        JsonNode course = start(player, school, "gefahrgut", people, carrier).body().get("courses").get(0);

        JsonNode moving = shown(player, carrier);
        assertThat(moving.get("status").asInt()).isEqualTo(6);
        assertThat(moving.get("schoolTrip").asBoolean()).isTrue();
        assertThat(moving.hasNonNull("route")).isTrue();
        assertThat(Instant.parse(course.get("startsAt").asText())).as("erst nach der Ankunft")
                .isEqualTo(Instant.parse(moving.get("arriveAt").asText()));
        assertThat(player.alarm(mission, carrier).body().get("alarmed")).isEmpty();
        assertThat(relocate(player, carrier, station(player, SCENE)).status()).isEqualTo(409);
        assertThat(start(player, school, "taucher", crewOf(carrier).subList(6, 7), carrier).status()).isEqualTo(409);

        eventually().until(() -> value("SELECT arrive_at IS NULL FROM vehicles WHERE id = :id", carrier, Boolean.class));
        assertThat(onTrip(carrier)).isTrue();
        assertThat(status(carrier)).isEqualTo(6);
        assertThat(player.alarm(mission, carrier).body().get("alarmed")).isEmpty();
        assertThat(delete(player, "/api/v1/courses/" + courseAt(school)).status()).as("hat begonnen").isEqualTo(409);

        db.sql("UPDATE courses SET ends_at = now() WHERE building_id = :id").param("id", school).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'course.finish' AND ref_id = :id").param("id", courseAt(school)).update();
        eventually().until(() -> value("SELECT course_id IS NULL AND arrive_at IS NOT NULL FROM vehicles WHERE id = :id", carrier, Boolean.class));
        assertThat(status(carrier)).as("auch auf dem Heimweg").isEqualTo(6);
        assertThat(dismiss(player, station, people.subList(0, 1)).status()).isEqualTo(409);

        awaitStatus(carrier, 2);
        assertThat(onTrip(carrier)).isFalse();
        assertThat(crew(carrier)).isEqualTo(9);
        assertThat(trained(carrier, "gefahrgut")).isEqualTo(6);
        assertThat(player.alarm(mission, carrier).body().get("alarmed")).hasSize(1);
    }

    @Test
    void everybodyNeedsASeatInAVehicleOfTheirStation() {
        Client player = rich();
        Client other = rich();
        long station = station(player);
        long far = station(player, SCENE);
        long school = school(player);
        long small = bought(player, station, "tsf-w");
        long foreign = bought(other, station(other), "tsf-w");
        List<Long> people = staffOf(station);
        long before = credits(player);

        assertThat(start(player, school, "gefahrgut", people.subList(0, 1)).status()).as("ohne Fahrzeug").isEqualTo(400);
        assertThat(start(player, school, "gefahrgut", people.subList(0, 1), foreign).status()).isEqualTo(404);
        assertThat(start(player, school, "gefahrgut", people.subList(0, 10), small).body().toString()).contains("fehlen Plätze");
        assertThat(start(player, school, "gefahrgut", staffOf(far).subList(0, 1), small).status()).as("andere Wache").isEqualTo(409);
        long second = bought(player, far, "tsf-w");
        assertThat(start(player, school, "gefahrgut", people.subList(0, 1), small, second).body().toString()).contains("würde leer fahren");
        assertThat(credits(player)).isGreaterThan(0).isLessThanOrEqualTo(before);
        assertThat(onTrip(small)).isFalse();

        ok(start(player, school, "gefahrgut", List.of(people.get(0), staffOf(far).get(0)), small, second));
        assertThat(onTrip(small) && onTrip(second)).isTrue();
    }

    @Test
    void cancellingTurnsTheVehicleAroundAndTheAdminCanBringItBack() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long carrier = bought(player, station, "lf-20");
        travelMillis = 60_000;
        long before = credits(player);
        ok(start(player, school, "gefahrgut", crewOf(carrier).subList(0, 2), carrier));

        ok(delete(player, "/api/v1/courses/" + courseAt(school)));

        assertThat(credits(player)).isEqualTo(before);
        assertThat(onTrip(carrier)).isTrue();
        assertThat(start(player, school, "gefahrgut", crewOf(carrier).subList(0, 1), carrier).status()).isEqualTo(409);
        ok(admin(Role.ADMIN).post(ADMIN + "/vehicles/" + carrier + "/reset", null));
        assertThat(onTrip(carrier)).isFalse();
        assertThat(status(carrier)).isEqualTo(2);
        assertThat(crew(carrier)).isEqualTo(9);
    }

    /** Nach der Absage fährt das Fahrzeug mit allen heim, egal ob es noch unterwegs war oder schon an der Schule wartete. */
    @Test
    void afterCancellingEverybodyComesHome() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long carrier = bought(player, station, "lf-20");
        for (boolean waiting : new boolean[]{true, false}) {
            travelMillis = waiting ? 300 : 3_000;
            ok(player.post("/api/v1/buildings/" + school + "/courses", Map.of("training", "gefahrgut", "ids",
                    crewOf(carrier).subList(0, 2), "vehicleIds", List.of(carrier), "waitMinutes", 60)));
            if (waiting) {
                eventually().until(() -> value("SELECT arrive_at IS NULL FROM vehicles WHERE id = :id", carrier, Boolean.class));
            }
            ok(delete(player, "/api/v1/courses/" + courseAt(school)));
            awaitStatus(carrier, 2);
            assertThat(onTrip(carrier)).isFalse();
            assertThat(crew(carrier)).isEqualTo(9);
            assertThat(shown(player, carrier).hasNonNull("courseId")).isFalse();
        }
    }

    /** Der Lehrgang ist weg, aber niemand hat die Rückfahrt geplant. */
    @Test
    void strandedVehiclesAreBroughtHome() {
        Client player = rich();
        long station = station(player);
        long school = school(player);
        long carrier = bought(player, station, "lf-20");
        travelMillis = 300;
        ok(start(player, school, "gefahrgut", crewOf(carrier).subList(0, 2), carrier));
        eventually().until(() -> value("SELECT arrive_at IS NULL FROM vehicles WHERE id = :id", carrier, Boolean.class));
        courses.bringHome();
        assertThat(value("SELECT course_id IS NOT NULL FROM vehicles WHERE id = :id", carrier, Boolean.class)).as("Unterricht läuft").isTrue();

        db.sql("DELETE FROM courses WHERE building_id = :id").param("id", school).update();
        assertThat(onTrip(carrier)).isTrue();
        courses.bringHome();
        awaitStatus(carrier, 2);
        assertThat(onTrip(carrier)).isFalse();
        assertThat(crew(carrier)).isEqualTo(9);
    }

    @Test
    void aFireSchoolTeachesDisasterReliefWithItsExtension() {
        Client player = rich();
        long thw = building(player, "thw-ortsverband", "THW");
        long school = school(player);
        List<Long> person = staffOf(thw).subList(0, 1);
        assertThat(course(player, school, "raeumgeraet", person).status()).isEqualTo(400);

        db.sql("UPDATE buildings SET extensions_json = '[\"katastrophenschutz\"]' WHERE id = :id").param("id", school).update();

        ok(course(player, school, "raeumgeraet", person));
        ok(course(player, school, "gefahrgut", staffOf(station(player)).subList(0, 1)));
        assertThat(value("SELECT count(*) FROM courses WHERE building_id = :id", school, Long.class)).isEqualTo(2);
    }
}
