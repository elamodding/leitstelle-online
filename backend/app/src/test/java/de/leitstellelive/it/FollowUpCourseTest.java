package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.GameEvents.CourseFinished;
import de.leitstellelive.staff.CourseService;
import de.leitstellelive.users.Role;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/** Nach einem Lehrgang gleich an der Schule weiterlernen, statt heimzufahren. */
@RecordApplicationEvents
class FollowUpCourseTest extends AdminFixtures {

    private static final String AGT = "agt";
    private static final String LEADER = "zugfuehrer";

    @Autowired
    CourseService courses;
    @Autowired
    ApplicationEvents seen;

    @AfterEach
    void clear() {
        db.sql("DELETE FROM courses WHERE global_course_id IS NOT NULL").update();
        db.sql("DELETE FROM global_schools").update();
        db.sql("DELETE FROM jobs WHERE type = 'course.open'").update();
    }

    private Response start(Client client, long school, List<Long> ids, long vehicle, String followUp) {
        Map<String, Object> body = new HashMap<>(Map.of("training", AGT, "ids", ids, "vehicleIds", List.of(vehicle)));
        body.put("followUp", followUp);
        return client.post("/api/v1/buildings/" + school + "/courses", body);
    }

    private Response followUp(Client client, long course, String training) {
        Map<String, Object> body = new HashMap<>();
        body.put("training", training);
        return client.send("PUT", "/api/v1/courses/" + course + "/follow-up", body, true);
    }

    private long courseOf(long person) {
        return db.sql("SELECT coalesce(course_id, 0) FROM personnel WHERE id = :id").param("id", person).query(Long.class).single();
    }

    private void finish(long course) {
        db.sql("UPDATE courses SET starts_at = now() - interval '1 hour', ends_at = now() - interval '1 second' WHERE id = :id").param("id", course).update();
        courses.run(course);
    }

    private void atSchool(long vehicle) {
        eventually().until(() -> value("SELECT arrive_at IS NULL FROM vehicles WHERE id = :id", vehicle, Boolean.class));
    }

    private JsonNode person(Client client, long id) {
        return StreamSupport.stream(client.get("/api/v1/personnel").body().spliterator(), false).filter(p -> p.get("id").asLong() == id).findFirst().orElseThrow();
    }

    private CourseFinished last(Client client) {
        return seen.stream(CourseFinished.class).filter(e -> e.userId() == client.id).reduce((a, b) -> b).orElseThrow();
    }

    /** Leute ohne jede Ausbildung auf einem Fahrzeug. */
    private List<Long> beginners(long vehicle, int count) {
        List<Long> people = crewOf(vehicle).subList(0, count);
        db.sql("UPDATE personnel SET trainings_json = '[]' WHERE id IN (:ids)").param("ids", people).update();
        return people;
    }

    @Test
    void theyStayAndLearnOnAndDriveHomeAfterwards() {
        Client player = rich();
        long carrier = bought(player, station(player), "lf-20");
        long school = building(player, "feuerwehrschule", "Schule");
        List<Long> people = beginners(carrier, 3);
        ok(start(player, school, people, carrier, LEADER));
        long first = courseOf(people.get(0));
        assertThat(person(player, people.get(0)).get("followUp").asText()).isEqualTo(LEADER);
        atSchool(carrier);
        long before = credits(player);
        Instant now = Instant.now();

        finish(first);

        long second = courseOf(people.get(0));
        assertThat(second).isNotIn(0L, first);
        assertThat(people).allMatch(p -> courseOf(p) == second);
        assertThat(credits(player)).as("bezahlt wird beim Beginn").isEqualTo(before - 3 * 3_000);
        assertThat(value("SELECT course_id FROM vehicles WHERE id = :id", carrier, Long.class)).isEqualTo(second);
        assertThat(value("SELECT starts_at FROM courses WHERE id = :id", second, java.time.OffsetDateTime.class).toInstant()).isBetween(now.minusSeconds(5), now.plusSeconds(20));
        assertThat(last(player)).satisfies(e -> {
            assertThat(e.followUp()).isEqualTo("Zugführer");
            assertThat(e.problem()).isNull();
        });
        courses.bringHome();
        assertThat(status(carrier)).isEqualTo(6);
        assertThat(value("SELECT arrive_at IS NULL AND course_id IS NOT NULL FROM vehicles WHERE id = :id", carrier, Boolean.class)).as("wartet weiter").isTrue();
        assertThat(person(player, people.get(0)).hasNonNull("followUp")).as("gilt nur einmal").isFalse();

        finish(second);
        awaitStatus(carrier, 2);
        assertThat(db.sql("SELECT count(*) FROM personnel WHERE id IN (:ids) AND trainings_json @> '[\"agt\", \"zugfuehrer\"]' AND trip_vehicle_id IS NULL")
                .param("ids", people).query(Long.class).single()).isEqualTo(3);
    }

    @Test
    void theChoiceCanChangeUntilTheEnd() {
        Client player = rich();
        Client other = rich();
        long carrier = bought(player, station(player), "lf-20");
        long school = building(player, "feuerwehrschule", "Schule");
        List<Long> people = beginners(carrier, 2);
        ok(start(player, school, people, carrier, null));
        long course = courseOf(people.get(0));
        atSchool(carrier);

        assertThat(followUp(other, course, LEADER).status()).isEqualTo(404);
        assertThat(followUp(player, course, "elw2-fuehrung").status()).as("Zugführer fehlt").isEqualTo(409);
        assertThat(followUp(player, course, AGT).status()).as("derselbe").isEqualTo(409);
        assertThat(followUp(player, course, "thw-zugfuehrung").status()).as("andere Schule").isEqualTo(400);
        assertThat(followUp(player, course, "gibt-es-nicht").status()).isEqualTo(400);
        assertThat(player.send("PUT", "/api/v1/courses/" + course + "/follow-up", Map.of("training", LEADER, "price", 1), true).status()).as("teurer als gesehen").isEqualTo(409);
        assertThat(followUp(player, course, LEADER).status()).isEqualTo(204);
        assertThat(followUp(player, course, null).status()).isEqualTo(204);

        finish(course);
        assertThat(courseOf(people.get(0))).isZero();
        awaitStatus(carrier, 2);
        assertThat(last(player).followUp()).isNull();
    }

    /** Bleibt nur ein Teil, wartet das Fahrzeug, und die anderen sitzen mit darin. */
    @Test
    void whoCannotStayWaitsForTheVehicle() {
        Client player = rich();
        long carrier = bought(player, station(player), "lf-20");
        long school = building(player, "feuerwehrschule", "Schule");
        List<Long> people = beginners(carrier, 2);
        train(people.subList(1, 2), LEADER);
        ok(start(player, school, people, carrier, LEADER));
        atSchool(carrier);
        finish(courseOf(people.get(0)));
        assertThat(courseOf(people.get(1))).isZero();
        assertThat(value("SELECT trip_vehicle_id FROM personnel WHERE id = :id", people.get(1), Long.class)).isEqualTo(carrier);
        assertThat(dismiss(player, value("SELECT building_id FROM personnel WHERE id = :id", people.get(1), Long.class), people.subList(1, 2)).status()).isEqualTo(409);
        finish(courseOf(people.get(0)));
        awaitStatus(carrier, 2);
        awaitBack(player);
        assertThat(value("SELECT trip_vehicle_id IS NULL FROM personnel WHERE id = :id", people.get(1), Boolean.class)).isTrue();
    }

    @Test
    void withoutMoneyRoomOrForAHigherPriceTheyDriveHome() {
        Client player = rich();
        long station = station(player);
        long school = building(player, "feuerwehrschule", "Schule");
        long carrier = bought(player, station, "lf-20");
        for (String reason : List.of("Credits", "Lehrsaal", "teurer")) {
            List<Long> people = beginners(carrier, 1);
            ok(start(player, school, people, carrier, LEADER));
            long course = courseOf(people.get(0));
            atSchool(carrier);
            long credits = credits(player);
            switch (reason) {
                case "Credits" -> db.sql("UPDATE users SET credits = 100 WHERE id = :id").param("id", player.id).update();
                case "Lehrsaal" -> db.sql("INSERT INTO courses (user_id, building_id, training_id, starts_at, ends_at, shared, cost, fee) "
                        + "SELECT user_id, building_id, training_id, starts_at, now() + interval '1 hour', false, 0, 0 FROM courses, generate_series(1, 9) WHERE id = :id").param("id", course).update();
                default -> db.sql("UPDATE personnel SET follow_up_price = 10 WHERE id = :id").param("id", people.get(0)).update();
            }
            finish(course);
            assertThat(last(player).problem()).contains(reason);
            assertThat(last(player).followUp()).isNull();
            assertThat(courseOf(people.get(0))).isZero();
            awaitBack(player);
            db.sql("DELETE FROM courses WHERE building_id = :id").param("id", school).update();
            db.sql("UPDATE users SET credits = :credits WHERE id = :id").param("credits", credits).param("id", player.id).update();
        }
    }

    @Test
    void theTeamCanFinishACourseBeforeEverybodyArrived() {
        Client player = rich();
        long carrier = bought(player, station(player), "lf-20");
        long school = building(player, "feuerwehrschule", "Schule");
        List<Long> people = beginners(carrier, 2);
        travelMillis = 4_000;
        ok(start(player, school, people, carrier, LEADER));
        assertThat(courses.finishAll(player.id)).isEqualTo(1);
        long second = courseOf(people.get(0));
        assertThat(second).isPositive();
        assertThat(value("SELECT v.arrive_at = c.starts_at FROM vehicles v JOIN courses c ON c.id = v.course_id WHERE v.id = :id", carrier, Boolean.class)).isTrue();
        atSchool(carrier);
        finish(second);
        awaitStatus(carrier, 2);
    }

    @Test
    void globalSchoolsOfferTheNextDate() {
        Client admin = admin(Role.OWNER);
        int minute = (Instant.now().atZone(ZoneOffset.UTC).getMinute() + 30) % 60;
        List<Map<String, Object>> plans = List.of(AGT, LEADER).stream().map(t -> Map.<String, Object>of("training", t, "seats", t.equals(LEADER) ? 2 : 3, "price", 20_000,
                "firstMinute", minute, "everyMinutes", 60, "durationMinutes", 30)).toList();
        JsonNode school = admin.post(ADMIN + "/global-schools", Map.of("type", "feuerwehrschule", "name", "Landesschule", "lat", SCENE.lat(), "lon", SCENE.lon(),
                "active", true, "plans", plans)).body();
        long course = StreamSupport.stream(school.get("courses").spliterator(), false).filter(c -> c.get("training").asText().equals(AGT)).findFirst().orElseThrow().get("id").asLong();
        Client player = rich();
        long carrier = bought(player, station(player), "lf-20");
        List<Long> people = beginners(carrier, 3);
        assertThat(player.post("/api/v1/courses/" + course + "/participants", Map.of("ids", people, "vehicleIds", List.of(carrier), "followUp", LEADER)).status())
                .as("mehr Leute als Plätze").isEqualTo(409);
        people = people.subList(0, 2);
        Response joined = player.post("/api/v1/courses/" + course + "/participants", Map.of("ids", people, "vehicleIds", List.of(carrier), "followUp", LEADER));
        assertThat(joined.status()).as("%s", joined.body()).isEqualTo(204);
        assertThat(followUp(player, course, "gefahrgut").status()).as("nicht im Plan").isEqualTo(400);
        atSchool(carrier);
        long before = credits(player);
        finish(course);
        long next = courseOf(people.get(0));
        assertThat(value("SELECT starts_at > now() AND global_course_id IS NOT NULL FROM courses WHERE id = :id", next, Boolean.class)).isTrue();
        assertThat(credits(player)).isEqualTo(before - 40_000);
        assertThat(delete(player, "/api/v1/courses/" + next).status()).as("vor dem Beginn kostenlos").isEqualTo(204);
        assertThat(credits(player)).isEqualTo(before);
        awaitStatus(carrier, 2);
    }
}
