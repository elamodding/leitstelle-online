package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.staff.CourseService;
import de.leitstellelive.staff.GlobalSchools;
import de.leitstellelive.users.Role;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Globale Schulen des Teams: Termine, Anmeldung, Preis und Verwaltung. */
class GlobalSchoolTest extends AdminFixtures {

    private static final String PATH = ADMIN + "/global-schools";

    @Autowired
    GlobalSchools schools;
    @Autowired
    CourseService courses;

    @AfterEach
    void clear() {
        db.sql("DELETE FROM courses WHERE global_course_id IS NOT NULL").update();
        db.sql("DELETE FROM global_schools").update();
        db.sql("DELETE FROM jobs WHERE type = 'course.open'").update();
    }

    /** Die Lehrgänge beginnen in etwa einer halben Stunde. So kommt jedes Fahrzeug rechtzeitig an, egal wann der Test läuft. */
    private static int inHalfAnHour() {
        return (Instant.now().atZone(ZoneOffset.UTC).getMinute() + 30) % 60;
    }

    private Map<String, Object> plan(Long id, String training, int seats, long price) {
        Map<String, Object> plan = new HashMap<>(Map.of("training", training, "seats", seats, "price", price, "firstMinute", inHalfAnHour(),
                "everyMinutes", 60, "durationMinutes", 30));
        plan.put("id", id);
        return plan;
    }

    private Map<String, Object> school(boolean active, List<?> plans) {
        return Map.of("type", "feuerwehrschule", "name", "Landesschule", "lat", SCENE.lat(), "lon", SCENE.lon(), "active", active, "plans", plans);
    }

    private static JsonNode good(Response response) {
        ok(response);
        return response.body();
    }

    private JsonNode build(Client admin, int seats) {
        return good(admin.post(PATH, school(true, List.of(plan(null, "gefahrgut", seats, 25_000)))));
    }

    private Response join(Client client, long course, List<Long> ids, long vehicle) {
        return client.post("/api/v1/courses/" + course + "/participants", Map.of("ids", ids, "vehicleIds", List.of(vehicle)));
    }

    private int people(long course) {
        return value("SELECT count(*) FROM personnel WHERE course_id = :id", course, Integer.class);
    }

    @Test
    void playersBuyASeatAndLearnWithoutASchoolOfTheirOwn() {
        Client admin = admin(Role.OWNER);
        JsonNode school = build(admin, 4);
        assertThat(school.get("courses")).hasSize(1);
        long course = school.at("/courses/0/id").asLong();
        Instant start = Instant.parse(school.at("/courses/0/startsAt").asText());
        assertThat(start).isAfter(Instant.now()).isBefore(Instant.now().plus(Duration.ofMinutes(61)));

        Client player = rich();
        assertThat(player.get("/api/v1/world").body().at("/globalSchools/0/courses/0/price").asLong()).isEqualTo(25_000);
        long carrier = bought(player, station(player), "lf-20");
        List<Long> crew = crewOf(carrier);
        long before = credits(player);
        assertThat(join(player, course, crew.subList(0, 5), carrier).status()).as("nur vier Plätze").isEqualTo(400);
        assertThat(join(player, course, crew.subList(0, 3), carrier).status()).isEqualTo(204);
        assertThat(credits(player)).isEqualTo(before - 75_000);
        assertThat(people(course)).isEqualTo(3);
        assertThat(schools.open().get(0).courses().get(0).participants()).isEqualTo(3);

        Client other = rich();
        long second = bought(other, station(other), "lf-20");
        assertThat(join(other, course, crewOf(second).subList(0, 2), second).status()).as("nur noch einer frei").isEqualTo(400);
        assertThat(delete(other, "/api/v1/courses/" + course).status()).isEqualTo(404);

        eventually().until(() -> value("SELECT arrive_at IS NULL FROM vehicles WHERE id = :id", carrier, Boolean.class));
        db.sql("UPDATE courses SET starts_at = now() - interval '1 hour', ends_at = now() - interval '1 second' WHERE id = :id").param("id", course).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'course.finish' AND ref_id = :id").param("id", course).update();
        eventually().until(() -> value("SELECT count(*) FROM courses WHERE id = :id", course, Long.class) == 0);
        assertThat(value("SELECT count(*) FROM personnel WHERE vehicle_id = :id AND trainings_json @> '[\"gefahrgut\"]'", carrier, Long.class)).isEqualTo(3);
    }

    @Test
    void leavingGivesTheMoneyBack() {
        Client admin = admin(Role.OWNER);
        long course = build(admin, 20).at("/courses/0/id").asLong();
        Client player = rich();
        long carrier = bought(player, station(player), "lf-20");
        long before = credits(player);
        assertThat(join(player, course, crewOf(carrier).subList(0, 2), carrier).status()).isEqualTo(204);
        assertThat(delete(player, "/api/v1/courses/" + course).status()).isEqualTo(204);
        assertThat(credits(player)).isEqualTo(before);
        assertThat(people(course)).isZero();
    }

    /** Wer weit weg wohnt, erreicht den nächsten Termin nie. Dafür gibt es die späteren. */
    @Test
    void aLongWayLeadsIntoALaterCourse() {
        Client admin = admin(Role.OWNER);
        JsonNode school = build(admin, 20);
        long course = school.at("/courses/0/id").asLong();
        Client player = rich();
        long carrier = bought(player, station(player), "lf-20");
        travelMillis = 3 * 3_600_000;
        assertThat(join(player, course, crewOf(carrier).subList(0, 2), carrier).status()).isEqualTo(204);
        assertThat(people(course)).isZero();
        assertThat(schools.open().get(0).courses()).hasSize(2).last().satisfies(c -> {
            assertThat(c.participants()).isEqualTo(2);
            assertThat(c.startsAt()).isAfter(Instant.now().plus(Duration.ofHours(3))).isBefore(Instant.now().plus(Duration.ofMinutes(241)));
        });
    }

    /** Ein späterer Termin mit Teilnehmern behält seinen alten Preis. Wer jetzt bucht, landet dort nicht. */
    @Test
    void aLaterCourseFromAnOlderPlanIsSkipped() {
        Client admin = admin(Role.OWNER);
        JsonNode school = build(admin, 20);
        long plan = school.at("/plans/0/id").asLong();
        Client first = rich();
        long carrier = bought(first, station(first), "lf-20");
        travelMillis = 3 * 3_600_000;
        assertThat(join(first, school.at("/courses/0/id").asLong(), crewOf(carrier).subList(0, 2), carrier).status()).isEqualTo(204);
        JsonNode cheaper = good(put(admin, PATH + "/" + school.get("id").asLong(), school(true, List.of(plan(plan, "gefahrgut", 20, 10_000)))));

        Client second = rich();
        long other = bought(second, station(second), "lf-20");
        long before = credits(second);
        assertThat(join(second, cheaper.at("/courses/0/id").asLong(), crewOf(other).subList(0, 2), other).status()).isEqualTo(204);
        assertThat(credits(second)).isEqualTo(before - 20_000);
        assertThat(schools.open().get(0).courses()).last().satisfies(c -> assertThat(c.price()).isEqualTo(10_000));
    }

    @Test
    void theTeamFinishesTheCoursesOfOnePlayerOnly() {
        Client admin = admin(Role.OWNER);
        long course = build(admin, 20).at("/courses/0/id").asLong();
        Client player = rich();
        long carrier = bought(player, station(player), "lf-20");
        Client other = rich();
        long second = bought(other, station(other), "lf-20");
        assertThat(join(player, course, crewOf(carrier).subList(0, 2), carrier).status()).isEqualTo(204);
        assertThat(join(other, course, crewOf(second).subList(0, 3), second).status()).isEqualTo(204);
        assertThat(courses.finishAll(value("SELECT user_id FROM vehicles WHERE id = :id", carrier, Long.class))).isEqualTo(1);
        assertThat(people(course)).isEqualTo(3);
        assertThat(value("SELECT count(*) FROM personnel WHERE vehicle_id = :id AND trainings_json @> '[\"gefahrgut\"]'", carrier, Long.class)).isEqualTo(2);
    }

    @Test
    void theNextCourseOpensByItself() {
        Client admin = admin(Role.OWNER);
        long course = build(admin, 20).at("/courses/0/id").asLong();
        long plan = value("SELECT global_course_id FROM courses WHERE id = :id", course, Long.class);
        db.sql("UPDATE courses SET starts_at = now() - interval '1 second' WHERE id = :id").param("id", course).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'course.open' AND ref_id = :id").param("id", plan).update();
        eventually().until(() -> value("SELECT count(*) FROM courses WHERE id = :id", course, Long.class) == 0);
        assertThat(schools.open().get(0).courses()).singleElement().satisfies(c -> assertThat(c.startsAt()).isAfter(Instant.now()));
    }

    @Test
    void theAdministrationChangesClosesAndRemoves() {
        Client admin = admin(Role.OWNER);
        JsonNode school = build(admin, 20);
        long id = school.get("id").asLong();
        long plan = school.at("/plans/0/id").asLong();
        long course = school.at("/courses/0/id").asLong();
        Client player = rich();
        long carrier = bought(player, station(player), "lf-20");
        assertThat(join(player, course, crewOf(carrier).subList(0, 2), carrier).status()).isEqualTo(204);

        List<Object> two = new ArrayList<>(List.of(plan(plan, "gefahrgut", 5, 10_000), plan(null, "taucher", 3, 5_000)));
        JsonNode changed = good(put(admin, PATH + "/" + id, school(true, two)));
        assertThat(changed.get("plans")).hasSize(2);
        assertThat(value("SELECT cost FROM courses WHERE id = :id", course, Long.class)).as("schon angemeldet").isEqualTo(25_000);
        assertThat(changed.get("courses")).hasSize(2);

        assertThat(put(admin, PATH + "/" + id, school(true, List.of())).status()).as("noch Teilnehmer").isEqualTo(409);
        assertThat(delete(admin, PATH + "/" + id).status()).isEqualTo(409);
        JsonNode closed = good(put(admin, PATH + "/" + id, school(false, List.of(plan(plan, "gefahrgut", 5, 10_000)))));
        assertThat(closed.get("courses")).hasSize(1);
        assertThat(schools.open()).as("bis zum Ende sichtbar").hasSize(1);

        assertThat(delete(player, "/api/v1/courses/" + course).status()).isEqualTo(204);
        assertThat(delete(admin, PATH + "/" + id).status()).isEqualTo(204);
        assertThat(schools.all()).isEmpty();
        assertThat(db.sql("SELECT count(*) FROM jobs WHERE type = 'course.open'").query(Long.class).single()).isZero();
    }

    @Test
    void onlyTheTeamBuildsAndValuesAreChecked() {
        assertThat(player().post(PATH, school(true, List.of())).status()).isEqualTo(404);
        Client admin = admin(Role.OWNER);
        Map<String, Object> odd = plan(null, "gefahrgut", 5, 0);
        odd.put("everyMinutes", 7 * 60);
        assertThat(admin.post(PATH, school(true, List.of(odd))).status()).isEqualTo(400);
        assertThat(admin.post(PATH, school(true, List.of(plan(null, "gibt-es-nicht", 5, 0)))).status()).isEqualTo(400);
        assertThat(admin.post(PATH, school(true, List.of(plan(null, "gefahrgut", 0, 0)))).status()).isEqualTo(400);
        Map<String, Object> station = new HashMap<>(school(true, List.of()));
        station.put("type", "feuerwache");
        assertThat(admin.post(PATH, station).status()).isEqualTo(400);
    }
}
