package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.missions.MissionControl.NewPersons;
import de.leitstellelive.missions.MissionControl;
import de.leitstellelive.missions.MissionDevelopment;
import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Notrufabfrage: fragen, einstufen, und was der Spieler wann erfährt. */
class EmergencyCallTest extends AllianceFixtures {

    private static final String TRUTH = "b1-muellbehaelter";
    private static final String WRONG = "b2-pkw";

    @Autowired
    MissionDevelopment development;
    @Autowired
    MissionControl control;
    @Autowired
    MissionGenerator generator;

    private MissionTemplate template(String key) {
        return catalog.missionTemplates().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
    }

    /** Angenommener Notruf. */
    private long call(Client client, String truth) {
        long mission = ringing(client, truth);
        ok(client.post("/api/v1/missions/" + mission + "/call/answer", null));
        return mission;
    }

    private long ringing(Client client, String truth) {
        return missions.create(client.id, template(truth), SCENE, "Teststraße 1",
                List.of(template(WRONG), template(truth), template("h1-baum")));
    }

    private Response ask(Client client, long mission, String question) {
        return client.post("/api/v1/missions/" + mission + "/call/questions", Map.of("question", question));
    }

    private Response classify(Client client, long mission, String key) {
        return client.post("/api/v1/missions/" + mission + "/call/classification", Map.of("template", key));
    }

    private void classified(Client client, long mission, String key) {
        ok(ask(client, mission, "LOCATION"));
        ok(classify(client, mission, key));
    }

    @Test
    void ringingCallRevealsNothingButTheOpening() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = call(player, TRUTH);

        JsonNode view = missionView(player, mission);
        assertThat(view.get("keyword").asText()).isEqualTo("Notruf");
        assertThat(view.get("org").asText()).isEqualTo("call");
        assertThat(view.get("address").asText()).isEmpty();
        assertThat(view.get("lat").asDouble()).isEqualTo(52.53);
        assertThat(view.get("requirements")).isEmpty();
        assertThat(view.get("credits").asLong()).isZero();
        assertThat(view.get("description").asText()).isEqualTo(template(TRUTH).call().opening());
        assertThat(view.at("/call/state").asText()).isEqualTo("RINGING");
        assertThat(view.at("/call/answers")).isEmpty();
        assertThat(view.at("/call/options")).hasSize(3);
        assertThat(view.get("call").properties()).extracting(Map.Entry::getKey)
                .containsExactlyInAnyOrder("state", "answered", "opening", "answers", "options", "speaker");
        assertThat(view.toString()).doesNotContain(template(TRUTH).description(), "Teststraße",
                template(TRUTH).call().what());

        assertThat(player.alarm(mission, vehicle).status()).isEqualTo(409);
        assertThat(player.get("/api/v1/missions/" + mission + "/travel-times").status()).isEqualTo(409);
        assertThat(player.report(mission, "Hallo").status()).isEqualTo(409);
    }

    @Test
    void onlyAskedQuestionsAreAnswered() {
        Client player = player();
        long mission = call(player, TRUTH);
        ok(ask(player, mission, "WHAT"));
        ok(ask(player, mission, "WHAT"));
        ok(ask(player, mission, "INJURIES"));
        JsonNode answers = missionView(player, mission).at("/call/answers");
        assertThat(answers).extracting(a -> a.at("/topics/0").asText()).containsExactly("WHAT", "INJURIES");
        assertThat(answers.get(0).get("text").asText()).isEqualTo(template(TRUTH).call().what());
        assertThat(settings.getStrings("texts.call.nobody")).contains(answers.get(1).get("text").asText());
        ok(ask(player, mission, "LOCATION"));
        assertThat(missionView(player, mission).get("address").asText()).isEqualTo("Teststraße 1");
        assertThat(ask(player, mission, "QUATSCH").status()).isEqualTo(400);
        assertThat(ask(player(), mission, "WHAT").status()).as("fremder Notruf").isEqualTo(404);
    }

    @Test
    void theNumberOfInjuredComesFromTheActualPatients() {
        Client player = rich();
        vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = call(player, "rd-fahrradsturz");
        ok(ask(player, mission, "COUNT"));
        ok(ask(player, mission, "INJURIES"));
        JsonNode answers = missionView(player, mission).at("/call/answers");
        assertThat(answers.get(0).get("text").asText()).contains("eine Person");
        assertThat(answers.get(1).get("text").asText()).isEqualTo(template("rd-fahrradsturz").call().injuries());
        assertThat(missionView(player, mission).get("persons")).isEmpty();
    }

    @Test
    void classificationNeedsTheLocationAndAnOfferedKeyword() {
        Client player = player();
        long mission = call(player, TRUTH);
        assertThat(classify(player, mission, TRUTH).status()).isEqualTo(409);
        ok(ask(player, mission, "LOCATION"));
        assertThat(classify(player, mission, "b4-lagerhalle").status()).isEqualTo(400);
        ok(classify(player, mission, TRUTH));
        assertThat(classify(player, mission, WRONG).status()).as("nur einmal").isEqualTo(409);
        assertThat(ask(player, mission, "WHAT").status()).isEqualTo(409);
    }

    @Test
    void wrongClassificationStaysUnnoticedUntilArrival() {
        Client player = player();
        long station = station(player);
        long vehicle = vehicle(player, station);
        long mission = call(player, TRUTH);
        classified(player, mission, WRONG);

        JsonNode view = missionView(player, mission);
        assertThat(view.get("keyword").asText()).isEqualTo(template(WRONG).keyword());
        assertThat(view.get("credits").asLong()).isEqualTo(template(WRONG).credits());
        assertThat(view.get("durationSeconds").asInt()).isEqualTo(template(WRONG).durationSeconds());
        assertThat(view.get("requirements")).hasSize(3);
        assertThat(view.at("/call/state").asText()).isEqualTo("CLASSIFIED");
        assertThat(view.toString()).doesNotContain(template(TRUTH).keyword(), TRUTH);

        travelMillis = 3000;
        ok(player.alarm(mission, vehicle));
        JsonNode history = player.get("/api/v1/vehicles/" + vehicle + "/missions").body();
        assertThat(history.toString()).contains(template(WRONG).keyword()).doesNotContain(template(TRUTH).keyword());
        eventually().until(vehicleStatus(vehicle), s -> s == 4);

        view = missionView(player, mission);
        assertThat(view.get("keyword").asText()).isEqualTo(template(TRUTH).keyword());
        assertThat(view.get("previousKeyword").asText()).isEqualTo(template(WRONG).keyword());
        assertThat(view.has("call")).isFalse();
        assertThat(view.get("credits").asLong()).as("kein Zuschlag").isEqualTo(template(TRUTH).credits());
        assertThat(view.get("reports").toString()).contains("anders als eingestuft");
        assertThat(value("SELECT call_correct FROM missions WHERE id = :id", mission, Boolean.class)).isFalse();
        assertThat(player.get("/api/v1/state").body().get("radio").toString()).contains("Lage anders als gemeldet");
        assertThat(workEndsAt(mission)).as("die Arbeit beginnt nach den echten Anforderungen").isNotNull();
    }

    @Test
    void correctClassificationLooksTheSameAndPaysABonus() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = call(player, TRUTH);
        classified(player, mission, TRUTH);
        JsonNode view = missionView(player, mission);
        assertThat(view.at("/call/state").asText()).isEqualTo("CLASSIFIED");
        assertThat(view.get("credits").asLong()).isEqualTo(template(TRUTH).credits());

        ok(player.alarm(mission, vehicle));
        eventually().until(vehicleStatus(vehicle), s -> s == 4);
        view = missionView(player, mission);
        assertThat(view.has("previousKeyword")).isFalse();
        assertThat(view.get("credits").asLong()).isEqualTo(Math.round(template(TRUTH).credits() * 1.1));
        assertThat(view.get("reports").toString()).contains("richtig eingestuft");
        assertThat(value("SELECT call_correct FROM missions WHERE id = :id", mission, Boolean.class)).isTrue();
    }

    @Test
    void escalationWaitsForTheClassificationAndThenRevealsTheSituation() {
        Client player = player();
        vehicle(player, station(player));
        // Mit Sicherheit eine Eskalation, die Wahrscheinlichkeiten der Vorlage würfelt der Server beim Anlegen.
        MissionTemplate base = template(TRUTH);
        var certain = new MissionTemplate(base.id(), base.key(), base.keyword(), base.description(), base.org(),
                base.requirementsJson(), base.durationSeconds(), base.credits(), base.unlock(), base.locationTypes(),
                base.weight(), List.of(new de.leitstellelive.content.Catalog.Escalation("b1-schuppen", 1, 3600)),
                List.of(), base.patients(), base.prisoners(), base.call());
        long mission = missions.create(player.id, certain, SCENE, "Teststraße 1",
                List.of(certain, template(WRONG), template("h1-baum")));
        String jobs = "SELECT count(*) FROM jobs WHERE type = 'mission.escalate' AND ref_id = :id";
        assertThat(value(jobs, mission, Long.class)).isZero();
        ok(player.post("/api/v1/missions/" + mission + "/call/answer", null));
        classified(player, mission, WRONG);
        assertThat(value(jobs, mission, Long.class)).isEqualTo(1);

        development.force(mission, "b1-schuppen");
        JsonNode view = missionView(player, mission);
        assertThat(view.has("call")).isFalse();
        assertThat(view.get("keyword").asText()).isEqualTo(template("b1-schuppen").keyword());
        assertThat(view.get("previousKeyword").asText()).isEqualTo(template(TRUTH).keyword());
        assertThat(value("SELECT call_correct FROM missions WHERE id = :id", mission, Boolean.class)).isFalse();
    }

    @Test
    void interventionOfTheTeamRevealsARingingCall() {
        Client player = rich();
        long mission = call(player, TRUTH);
        assertThat(control.detail(mission).mission().keyword()).isEqualTo(template(TRUTH).keyword());
        assertThat(control.detail(mission).mission().call().state().name()).isEqualTo("RINGING");
        control.addPersons(mission, new NewPersons(Kind.PATIENT, 1, "Chirurgie", false, false, false));
        JsonNode view = missionView(player, mission);
        assertThat(view.has("call")).isFalse();
        assertThat(view.get("persons")).hasSize(1);
        assertThat(value("SELECT call_correct IS NULL FROM missions WHERE id = :id", mission, Boolean.class)).isTrue();
    }

    @Test
    void sharingNeedsAClassificationAndMembersSeeOnlyThat() {
        Client owner = settled();
        Client member = settled();
        found(owner);
        join(owner, member);
        long mission = call(owner, TRUTH);
        assertThat(owner.post("/api/v1/missions/" + mission + "/share", null).status()).isEqualTo(409);
        classified(owner, mission, WRONG);
        ok(owner.post("/api/v1/missions/" + mission + "/share", null));
        assertThat(missionView(member, mission).get("keyword").asText()).isEqualTo(template(WRONG).keyword());
        ok(owner.post("/api/v1/missions/" + mission + "/reports", Map.of("text", "Wer hilft?", "toChat", true)));
        assertThat(member.get("/api/v1/state").body().get("chat").toString()).contains(template(WRONG).keyword())
                .doesNotContain(template(TRUTH).keyword());
    }

    @Test
    void generatorCreatesCallsUnlessThePlayerOrTheTeamSaysNo() {
        routing.snaps = p -> Optional.of(new RoutingClient.SnappedPoint(SCENE.lat(), SCENE.lon(), "Teststraße", 5));
        settings.set("calls.share", 0);
        Client player = rich();
        vehicle(player, station(player));
        // Während der Einführung kommen keine Notrufe.
        ok(put(player, "/api/v1/me/settings", Map.of("tutorial", false, "calls", "ALL")));
        String calls = "SELECT count(call_state) FROM missions WHERE user_id = :id";
        eventually().until(() -> {
            generator.run(player.id);
            return value(calls, player.id, Long.class) > 0;
        });
        // Krankentransporte kommen ohne Notruf und können schon in der Liste stehen.
        long mission = value("SELECT min(id) FROM missions WHERE user_id = :id AND call_state IS NOT NULL", player.id, Long.class);
        ok(player.post("/api/v1/missions/" + mission + "/call/answer", null));
        JsonNode view = missionView(player, mission);
        // Zur Auswahl steht nur, was dieser Spieler auch bekommen könnte.
        assertThat(view.at("/call/options")).hasSizeBetween(3, 6)
                .allMatch(o -> o.get("org").asText().equals("fire"));

        db.sql("DELETE FROM missions WHERE user_id = :id").param("id", player.id).update();
        ok(put(player, "/api/v1/me/settings", Map.of("calls", "NONE")));
        eventually().until(() -> {
            generator.run(player.id);
            return value("SELECT count(*) FROM missions WHERE user_id = :id", player.id, Long.class) >= 3;
        });
        assertThat(value(calls, player.id, Long.class)).isZero();
    }

    @Test
    void beforePickingUpItOnlyRings() {
        Client player = player();
        long mission = ringing(player, TRUTH);
        JsonNode view = missionView(player, mission);
        assertThat(view.at("/call/answered").asBoolean()).isFalse();
        assertThat(view.at("/call/opening").asText()).isEmpty();
        assertThat(view.at("/call/options")).isEmpty();
        assertThat(view.toString()).doesNotContain(template(TRUTH).call().opening());
        assertThat(ask(player, mission, "LOCATION").status()).isEqualTo(409);
        assertThat(classify(player, mission, TRUTH).status()).isEqualTo(409);
        assertThat(document(player, mission, Map.of("NOTES", "x")).status()).isEqualTo(409);

        assertThat(player().post("/api/v1/missions/" + mission + "/call/answer", null).status()).isEqualTo(404);
        ok(player.post("/api/v1/missions/" + mission + "/call/answer", null));
        ok(player.post("/api/v1/missions/" + mission + "/call/answer", null));
        view = missionView(player, mission);
        assertThat(view.at("/call/answered").asBoolean()).isTrue();
        assertThat(view.at("/call/opening").asText()).isEqualTo(template(TRUTH).call().opening());
    }

    private Response document(Client client, long mission, Map<String, String> fields) {
        return put(client, "/api/v1/missions/" + mission + "/call/protocol", Map.of("fields", fields));
    }

    @Test
    void theProtocolAccompaniesTheMission() {
        Client player = player();
        long mission = call(player, TRUTH);
        ok(document(player, mission, Map.of("ADDRESS", " Teststraße 1 ", "NOTES", " ")));
        ok(ask(player, mission, "LOCATION"));
        assertThat(missionView(player, mission).get("protocol").toString()).isEqualTo("{\"ADDRESS\":\"Teststraße 1\"}");
        ok(classify(player, mission, TRUTH));
        ok(document(player, mission, Map.of("ADDRESS", "Teststraße 1", "NOTES", "Hinterhof")));
        assertThat(missionView(player, mission).at("/protocol/NOTES").asText()).isEqualTo("Hinterhof");

        assertThat(document(player, mission, Map.of("NOTES", "x".repeat(301))).status()).isEqualTo(400);
        assertThat(document(player, mission, Map.of("QUATSCH", "x")).status()).isEqualTo(400);
        assertThat(document(player(), mission, Map.of("NOTES", "x")).status()).isEqualTo(404);
        assertThat(document(player, mission(player, 30, 100), Map.of("NOTES", "x")).status()).isEqualTo(404);
    }

    @Test
    void theCallerDescribesThePatient() {
        Client player = rich();
        vehicle(player, building(player, "rettungswache", "Wache"), "rtw");
        long mission = call(player, "rd-unterzuckerung");
        for (String question : List.of("AGE", "CONSCIOUSNESS", "BREATHING", "HISTORY", "MEDICATION", "CALLBACK")) {
            ok(ask(player, mission, question));
        }
        JsonNode answers = missionView(player, mission).at("/call/answers");
        assertThat(answers.get(0).get("text").asText()).matches(".*\\d+.*");
        assertThat(answers.get(3).get("text").asText()).contains("Diabetes");
        assertThat(answers.get(4).get("text").asText()).contains("Insulin");
        assertThat(answers.get(5).get("text").asText()).matches(".*0176 0406 90\\d\\d.*").doesNotContain("{");

        long fire = call(player, TRUTH);
        ok(ask(player, fire, "HISTORY"));
        assertThat(settings.getStrings("texts.call.nobody"))
                .contains(missionView(player, fire).at("/call/answers/0/text").asText());
    }
}
