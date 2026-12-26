package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Voraussetzungen, Anmeldephase, Höchstdauer und Lehrsäle, die sich ein Verbund teilt. */
class CourseSharingTest extends AllianceFixtures {

    private static final long COST = 3_500;

    @AfterEach
    void normalCourses() {
        settings.set("trainings.durationFactor", 1.0);
        settings.set("trainings.sharing", true);
        settings.set("trainings.maxFee", 2_000);
    }

    private long school(Client client) {
        return building(client, "feuerwehrschule", "Schule");
    }

    private Response plan(Client client, long school, List<Long> ids, int wait, boolean shared) {
        return client.post("/api/v1/buildings/" + school + "/courses",
                Map.of("training", "gefahrgut", "ids", ids, "vehicleIds", carriers(ids), "waitMinutes", wait, "shared", shared));
    }

    private Response share(Client client, long school, int rooms, long fee) {
        return put(client, "/api/v1/buildings/" + school + "/sharing", Map.of("rooms", rooms, "fee", fee));
    }

    private Response joinCourse(Client client, long course, List<Long> ids) {
        return client.post("/api/v1/courses/" + course + "/participants", Map.of("ids", ids, "vehicleIds", carriers(ids)));
    }

    private long courseAt(long school) {
        return value("SELECT max(id) FROM courses WHERE building_id = :id", school, Long.class);
    }

    private List<Long> people(Client client, int from, int to) {
        return staffOf(home(client)).subList(from, to);
    }

    /** Beendet den Lehrgang, ohne die Zeit abzuwarten. */
    private void finish(long course) {
        db.sql("UPDATE courses SET starts_at = now() - interval '2 hours', ends_at = now() - interval '1 second' WHERE id = :id")
                .param("id", course).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'course.finish' AND ref_id = :id").param("id", course).update();
        eventually().until(() -> value("SELECT count(*) FROM courses WHERE id = :id", course, Long.class) == 0);
    }

    @Test
    void aCourseNeedsItsPrerequisite() {
        Client player = rich();
        long ems = building(player, "rettungswache", "Rettung");
        long school = building(player, "rettungsschule", "RD-Schule");
        List<Long> person = staffOf(ems).subList(0, 1);
        db.sql("UPDATE personnel SET trainings_json = '[]' WHERE building_id = :id").param("id", ems).update();
        long before = credits(player);

        assertThat(course(player, school, "lna", person).body().toString()).contains("braucht vorher: Notarzt");
        assertThat(course(player, school, "notarzt", person).body().toString()).contains("braucht vorher: Notfallsanitäter");
        assertThat(credits(player)).isEqualTo(before);
        assertThat(value("SELECT count(*) FROM courses WHERE building_id = :id", school, Long.class)).isZero();

        train(person, "notfallsanitaeter");
        ok(course(player, school, "notarzt", person));
    }

    @Test
    void noCourseIsLongerThanTwelveHours() {
        Client player = settled();
        long school = school(player);
        settings.set("trainings.durationFactor", 10);

        JsonNode course = course(player, school, "gefahrgut", people(player, 0, 1)).body().get("courses").get(0);

        assertThat(Duration.between(Instant.parse(course.get("startsAt").asText()), Instant.parse(course.get("endsAt").asText())))
                .isEqualTo(Duration.ofHours(12));
    }

    @Test
    void untilTheLessonStartsPeopleCanJoinAndTheOrganiserCanCancel() {
        Client player = settled();
        long school = school(player);
        long before = credits(player);
        ok(plan(player, school, people(player, 0, 2), 30, false));
        long course = courseAt(school);

        assertThat(joinCourse(player, course, people(player, 2, 11)).status()).as("nur 10 Plätze").isEqualTo(400);
        ok(joinCourse(player, course, people(player, 2, 4)));
        assertThat(credits(player)).isEqualTo(before - 4 * COST);

        assertThat(delete(player, "/api/v1/courses/" + course).body().get("courses")).isEmpty();
        assertThat(credits(player)).isEqualTo(before);
        assertThat(freeOf(home(player))).hasSize(12);
        assertThat(plan(player, school, people(player, 0, 1), 24 * 60 + 1, false).status()).isEqualTo(400);

        awaitBack(player);
        travelMillis = 0;
        ok(course(player, school, "gefahrgut", people(player, 0, 1)));
        assertThat(delete(player, "/api/v1/courses/" + courseAt(school)).status()).isEqualTo(409);
        assertThat(joinCourse(player, courseAt(school), people(player, 1, 2)).status()).isEqualTo(409);
    }

    @Test
    void comradesUseOnlyTheSharedClassroomsAndPayTheFee() {
        List<Client> members = alliance(2);
        Client owner = members.get(0);
        Client guest = members.get(1);
        long school = school(owner);
        assertThat(guest.get("/api/v1/alliance/schools").body()).isEmpty();
        assertThat(course(guest, school, "gefahrgut", people(guest, 0, 1)).status()).isEqualTo(404);
        assertThat(share(guest, school, 1, 0).status()).isEqualTo(404);
        assertThat(share(owner, school, 3, 0).status()).isEqualTo(400);
        assertThat(share(owner, school, 1, 2_001).status()).isEqualTo(400);

        ok(share(owner, school, 1, 200));
        JsonNode shown = guest.get("/api/v1/alliance/schools").body();
        assertThat(shown).hasSize(1);
        assertThat(shown.get(0).get("owner").asText()).isEqualTo(owner.name);
        assertThat(shown.get(0).get("sharedRooms").asInt()).isEqualTo(1);
        long guestBefore = credits(guest);
        long ownerBefore = credits(owner);

        List<Long> cheap = people(guest, 0, 2);
        Response dearer = guest.post("/api/v1/buildings/" + school + "/courses",
                Map.of("training", "gefahrgut", "ids", cheap, "vehicleIds", carriers(cheap), "fee", 100));
        assertThat(dearer.status()).as("%s", dearer.body()).isEqualTo(409);
        assertThat(credits(guest)).isEqualTo(guestBefore);
        assertThat(course(guest, school, "gefahrgut", people(guest, 0, 2)).status()).as("ohne fremdes Gebäude").isEqualTo(204);
        assertThat(credits(guest)).isEqualTo(guestBefore - 2 * (COST + 200));
        assertThat(course(guest, school, "gefahrgut", people(guest, 2, 3)).status()).isEqualTo(409);

        finish(courseAt(school));
        eventually().until(() -> credits(owner) == ownerBefore + 400);
        assertThat(db.sql("SELECT count(*) FROM personnel WHERE user_id = :id AND jsonb_exists(trainings_json, 'gefahrgut')")
                .param("id", guest.id).query(Long.class).single()).isEqualTo(2);

        settings.set("trainings.sharing", false);
        assertThat(course(guest, school, "gefahrgut", people(guest, 2, 3)).status()).isEqualTo(404);
    }

    @Test
    void comradesJoinAnOpenCourse() {
        List<Client> members = alliance(2);
        Client owner = members.get(0);
        Client guest = members.get(1);
        Client stranger = settled();
        long school = school(owner);
        ok(plan(owner, school, people(owner, 0, 1), 30, false));
        assertThat(joinCourse(guest, courseAt(school), people(guest, 0, 1)).status()).as("nicht offen").isEqualTo(404);
        long first = courseAt(school);
        assertThat(guest.get("/api/v1/alliance/courses").body()).isEmpty();
        assertThat(guest.post("/api/v1/courses/" + first + "/share", null).status()).isEqualTo(404);
        ok(owner.post("/api/v1/courses/" + first + "/share", null));
        assertThat(guest.get("/api/v1/alliance/courses").body()).hasSize(1);
        ok(delete(owner, "/api/v1/courses/" + first));
        awaitBack(owner);
        ok(share(owner, school, 0, 100));
        ok(plan(owner, school, people(owner, 1, 2), 30, true));
        long course = courseAt(school);
        JsonNode open = guest.get("/api/v1/alliance/courses").body();
        assertThat(open).hasSize(1);
        assertThat(open.get(0).get("id").asLong()).isEqualTo(course);
        assertThat(open.get(0).get("organiser").asText()).isEqualTo(owner.name);
        assertThat(open.get(0).get("participants").asInt()).isEqualTo(1);
        assertThat(open.get(0).get("price").asLong()).as("mit Gebühr").isEqualTo(COST + 100);
        assertThat(owner.get("/api/v1/alliance/courses").body().get(0).get("price").asLong()).isEqualTo(COST);
        assertThat(stranger.get("/api/v1/alliance/courses").body()).isEmpty();
        long before = credits(guest);

        assertThat(joinCourse(stranger, course, people(stranger, 0, 1)).status()).isEqualTo(404);
        assertThat(guest.get("/api/v1/alliance/schools").body().get(0).get("courses")).hasSize(1);
        ok(joinCourse(guest, course, people(guest, 0, 2)));
        assertThat(value("SELECT count(*) FROM personnel WHERE course_id = :id", course, Long.class)).isEqualTo(3);

        ok(delete(guest, "/api/v1/courses/" + course));
        assertThat(credits(guest)).isEqualTo(before);
        assertThat(value("SELECT count(*) FROM personnel WHERE course_id = :id", course, Long.class)).isEqualTo(1);

        awaitBack(guest);
        ok(joinCourse(guest, course, people(guest, 0, 1)));
        ok(delete(owner, "/api/v1/courses/" + course));
        assertThat(credits(guest)).isEqualTo(before);
        assertThat(freeOf(home(guest))).hasSize(12);
    }

    @Test
    void foreignSchoolsStayBehindWhenSomeoneChangesTheAlliance() {
        List<Client> members = alliance(2);
        Client owner = members.get(0);
        Client host = members.get(1);
        long school = school(owner);
        ok(share(owner, school, 1, 0));
        ok(plan(host, school, people(host, 0, 1), 30, true));
        long course = courseAt(school);
        assertThat(owner.get("/api/v1/alliance/courses").body()).hasSize(1);
        Client other = alliance(1).get(0);
        db.sql("UPDATE alliance_members SET alliance_id = (SELECT alliance_id FROM alliance_members WHERE user_id = :other), "
                + "rank_id = (SELECT rank_id FROM alliance_members WHERE user_id = :other) WHERE user_id = :host")
                .param("other", other.id).param("host", host.id).update();
        assertThat(other.get("/api/v1/alliance/courses").body()).isEmpty();
        assertThat(joinCourse(other, course, people(other, 0, 1)).status()).isEqualTo(404);
        assertThat(host.post("/api/v1/courses/" + course + "/share", null).status()).isEqualTo(409);
    }
}
