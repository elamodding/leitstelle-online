package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.PersonGroup;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Sichtung, Patientenakte und Entscheidungen des Spielers. */
class PatientTest extends PersonFixtures {

    /** Schmerz an der Bauchdecke: Infusion und Schmerzmittel sind richtig, zügig in die Klinik auch. */
    private static final String CONDITION = "appendix";
    private static final List<String> RIGHT = List.of("infusion", "pain");
    private static final List<String> WRONG = List.of("cool", "legs");

    private void set(long mission, String condition, int severity) {
        db.sql("UPDATE mission_persons SET condition_key = :c, severity = :s WHERE mission_id = :id")
                .param("c", condition).param("s", severity).param("id", mission).update();
    }

    private long person(long mission) {
        return Long.parseLong(persons(mission, "id").get(0));
    }

    private Response file(Client client, long person) {
        return client.get("/api/v1/persons/" + person);
    }

    private Response measures(Client client, long person, List<String> keys) {
        return client.post("/api/v1/persons/" + person + "/measures", Map.of("measures", keys));
    }

    private Response course(Client client, long person, String course) {
        return client.post("/api/v1/persons/" + person + "/course", Map.of("course", course));
    }

    private static Response put(Client client, String path, Object body) {
        return client.send("PUT", path, body, true);
    }

    private void due(String job, long ref) {
        db.sql("UPDATE jobs SET run_at = now() WHERE type = :type AND ref_id = :ref").param("type", job).param("ref", ref).update();
    }

    /** Lässt die laufende Versorgung sofort enden. */
    private void finishTreatment(long person) {
        db.sql("UPDATE mission_persons SET treated_until = now() - interval '1 second' WHERE id = :id").param("id", person).update();
        due("person.treated", person);
    }

    @Test
    void theFileStaysClosedUntilACrewHasLookedAndGoodDecisionsPayMore() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 600), PersonGroup.NONE);
        set(mission, CONDITION, 2);
        long person = person(mission);

        JsonNode closed = file(player, person).body();
        assertThat(closed.has("findings")).isFalse();
        assertThat(closed.get("choices")).isEmpty();
        assertThat(closed.get("person").has("severity")).isFalse();
        assertThat(closed.get("person").has("condition")).isFalse();
        assertThat(measures(player, person, RIGHT).status()).isEqualTo(409);

        player.alarm(mission, rtw);
        eventually().until(() -> state(mission).equals("TREATING"));
        JsonNode open = file(player, person).body();
        assertThat(open.get("person").get("severity").asInt()).isEqualTo(2);
        assertThat(open.get("person").get("condition").asText()).contains("Blinddarm");
        assertThat(open.get("choices")).hasSize(5);
        assertThat(open.get("right")).as("die Lösung steht erst nach der Entscheidung darin").isEmpty();
        assertThat(open.get("decidable").asBoolean()).isTrue();
        long normal = open.get("destinations").get(0).get("credits").asLong();
        assertThat(normal).isEqualTo(345);

        assertThat(measures(player, person, List.of("pain")).status()).isEqualTo(400);
        assertThat(measures(player, person, List.of("pain", "cpr")).status()).isEqualTo(400);
        assertThat(measures(player, person, RIGHT).status()).isEqualTo(204);
        assertThat(measures(player, person, RIGHT).status()).as("nur einmal").isEqualTo(409);
        assertThat(course(player, person, "GO").status()).isEqualTo(204);
        assertThat(persons(mission, "score")).containsExactly("20");
        assertThat(persons(mission, "extract(epoch from treated_until - now()) < 390")).as("halbiert und zweimal 10 % kürzer")
                .containsExactly("true");
        JsonNode decided = file(player, person).body();
        assertThat(decided.get("right")).extracting(JsonNode::asText).containsExactlyInAnyOrderElementsOf(RIGHT);
        assertThat(decided.get("destinations").get(0).get("credits").asLong()).isEqualTo(Math.round(300 * 1.15 * 1.2));

        // Vorab angemeldet fährt der RTW ohne Sprechwunsch los.
        assertThat(put(player, "/api/v1/persons/" + person + "/destination", Map.of("buildingId", hospital)).status()).isEqualTo(204);
        finishTreatment(person);
        eventually().until(vehicleStatus(rtw), s -> s >= 7);
        assertThat(db.sql("SELECT count(*) FROM radio_messages WHERE vehicle_id = :v AND text LIKE 'Sprechwunsch%'")
                .param("v", rtw).query(Long.class).single()).isZero();
        eventually().until(() -> state(mission).equals("ADMITTED"));
        assertThat(db.sql("SELECT amount FROM transactions WHERE ref_type = 'person' AND ref_id = :id").param("id", person)
                .query(Long.class).single()).isEqualTo(414);

        JsonNode inmates = player.get("/api/v1/buildings/" + hospital + "/persons").body();
        assertThat(inmates).hasSize(1);
        assertThat(inmates.get(0).get("arrived").asBoolean()).isTrue();
        assertThat(inmates.get(0).has("leavesAt")).isTrue();
        assertThat(player().get("/api/v1/buildings/" + hospital + "/persons").status()).isEqualTo(404);
    }

    @Test
    void wrongDecisionsCostTimeAndCreditsButNobodyElseMayDecide() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 0, 1, 600), PersonGroup.NONE);
        set(mission, CONDITION, 2);
        long person = person(mission);
        player.alarm(mission, rtw);
        eventually().until(() -> state(mission).equals("TREATING"));

        Client stranger = player();
        assertThat(file(stranger, person).status()).isEqualTo(404);
        assertThat(measures(stranger, person, RIGHT).status()).isEqualTo(404);

        assertThat(measures(player, person, WRONG).status()).isEqualTo(204);
        assertThat(course(player, person, "STAY").status()).isEqualTo(204);
        assertThat(persons(mission, "score")).containsExactly("-20");
        assertThat(file(player, person).body().get("destinations").get(0).get("credits").asLong()).isEqualTo(276);
        assertThat(file(player, person).body().get("bestCourse").asText()).isEqualTo("GO");
    }

    @Test
    void severePatientsComeFirstUnlessThePlayerDecidesOtherwise() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patients(3, 0, 600), PersonGroup.NONE);
        List<Long> ids = new ArrayList<>(persons(mission, "id").stream().map(Long::valueOf).toList());
        db.sql("UPDATE mission_persons SET severity = 1 WHERE id = :id").param("id", ids.get(1)).update();
        player.alarm(mission, rtw);
        eventually().until(() -> state(mission).equals("WAITING,TREATING,WAITING"));
        assertThat(db.sql("SELECT text FROM radio_messages WHERE vehicle_id = :v").param("v", rtw).query(String.class).list())
                .contains("Sichtung abgeschlossen: 1 rot, 2 grün");

        assertThat(player.post("/api/v1/persons/" + ids.get(2) + "/urgent", Map.of()).status()).isEqualTo(204);
        finishTreatment(ids.get(1));
        eventually().until(() -> state(mission).equals("WAITING,DONE,TREATING"));
        assertThat(player.post("/api/v1/persons/" + ids.get(1) + "/urgent", Map.of()).status()).isEqualTo(409);
    }

    @Test
    void waitingTooLongMakesItWorse() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patients(2, 0, 600), PersonGroup.NONE);
        player.alarm(mission, rtw);
        eventually().until(() -> state(mission).equals("TREATING,WAITING"));
        long waiting = Long.parseLong(persons(mission, "id").get(1));

        db.sql("UPDATE mission_persons SET worsens_at = now() - interval '1 second' WHERE id = :id").param("id", waiting).update();
        due("person.worsen", waiting);
        eventually().until(() -> persons(mission, "severity").equals(List.of("3", "2")));
        assertThat(persons(mission, "score")).containsExactly("0", "-10");
        assertThat(persons(mission, "worsens_at IS NOT NULL")).as("der nächste Schritt ist geplant").containsExactly("false", "true");
        assertThat(db.sql("SELECT text FROM mission_reports WHERE mission_id = :id").param("id", mission).query(String.class).list())
                .anyMatch(t -> t.contains("verschlechtert sich, jetzt gelb"));
    }

    @Test
    void teleDoctorReplacesTheDoctorExceptForRedPatients() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        vehicle(player, station, "nef");
        building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patient("Chirurgie", 1, 1, 600), PersonGroup.NONE);
        set(mission, CONDITION, 1);
        long person = person(mission);
        String path = "/api/v1/persons/" + person + "/tele-doctor";
        assertThat(player.post(path, Map.of()).status()).as("noch niemand vor Ort").isEqualTo(409);
        player.alarm(mission, rtw);
        eventually().until(() -> persons(mission, "assessed").equals(List.of("true")));
        assertThat(state(mission)).isEqualTo("WAITING");
        assertThat(player.post(path, Map.of()).status()).as("rot").isEqualTo(409);

        set(mission, CONDITION, 2);
        assertThat(file(player, person).body().get("teleDoctor").asLong()).isEqualTo(400);
        long before = credits(player);
        assertThat(player.post(path, Map.of()).status()).isEqualTo(204);
        assertThat(credits(player)).isEqualTo(before - 400);
        assertThat(state(mission)).isEqualTo("TREATING");
    }

    @Test
    void theirDoctorOnSceneNeedsNoTeleDoctorAndPoliceDoesNotExamineAnyone() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long nef = vehicle(player, station, "nef");
        long police = vehicle(player, building(player, "polizeirevier", "Revier"), "fustw");
        building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, new PersonGroup(2, 2, 1, null, List.of("Chirurgie"), 1, 1, 600),
                new PersonGroup(1, 1, 1, null, null, 0, 0, 600));
        db.sql("UPDATE mission_persons SET severity = 2 WHERE mission_id = :id AND kind = 'PATIENT'").param("id", mission).update();
        player.alarm(mission, police);
        eventually().until(() -> persons(mission, "assessed").equals(List.of("false", "false", "true")));
        assertThat(file(player, person(mission)).body().get("person").has("department")).isFalse();

        player.alarm(mission, rtw, nef);
        eventually().until(() -> state(mission).startsWith("TREATING,WAITING"));
        long waiting = Long.parseLong(persons(mission, "id").get(1));
        assertThat(file(player, waiting).body().has("teleDoctor")).isFalse();
        assertThat(player.post("/api/v1/persons/" + waiting + "/tele-doctor", Map.of()).status()).isEqualTo(409);
    }

    @Test
    void aFullHospitalCancelsTheAnnouncement() {
        Client player = rich();
        long rtw = vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 600, 1000, patient("Chirurgie", 0, 1, 600), PersonGroup.NONE);
        player.alarm(mission, rtw);
        eventually().until(() -> state(mission).equals("TREATING"));
        long person = person(mission);
        assertThat(put(player, "/api/v1/persons/" + person + "/destination", Map.of("buildingId", hospital)).status()).isEqualTo(204);
        long other = mission(player, NONE_REQUIRED, 600, 1000, PersonGroup.NONE, PersonGroup.NONE);
        fill(player, other, hospital, 10);
        finishTreatment(person);
        eventually().until(() -> db.sql("SELECT count(*) FROM radio_messages WHERE vehicle_id = :v AND text LIKE 'Sprechwunsch%'")
                .param("v", rtw).query(Long.class).single() == 1);
        assertThat(persons(mission, "target_building_id")).containsExactly("-");
        assertThat(state(mission)).isEqualTo("READY");
    }

    @Test
    void lightlyInjuredLeaveAloneAndAFullHospitalLeadsToARequest() {
        Client player = rich();
        long station = building(player, "rettungswache", "Wache");
        long rtw = vehicle(player, station, "rtw");
        long second = vehicle(player, station, "rtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        assertThat(put(player, "/api/v1/me/settings", Map.of("autoTransport", true)).status()).isEqualTo(200);
        long mission = mission(player, NONE_REQUIRED, 600, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        player.alarm(mission, rtw);
        eventually().until(() -> state(mission).equals("ADMITTED"));

        fill(player, mission, hospital, 10);
        long next = mission(player, NONE_REQUIRED, 600, 1000, patient("Chirurgie", 0, 1, 1), PersonGroup.NONE);
        player.alarm(next, second);
        eventually().until(() -> db.sql("SELECT count(*) FROM radio_messages WHERE vehicle_id = :v AND text LIKE 'Sprechwunsch%'")
                .param("v", second).query(Long.class).single() == 1);
        assertThat(status(second)).isEqualTo(5);
        assertThat(state(next)).isEqualTo("READY");
    }
}
