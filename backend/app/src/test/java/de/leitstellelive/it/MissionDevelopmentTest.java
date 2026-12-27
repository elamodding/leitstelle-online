package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.Reinforcement;
import de.leitstellelive.missions.MissionDevelopment;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Lageentwicklung: Eskalation und Nachforderungen. */
class MissionDevelopmentTest extends IntegrationTest {

    private static final String TWO_LF = "[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":2}]";
    /** Braucht 1 LF, 9 Einsatzkräfte und 2000 l Wasser: Ein LF 20 reicht, ein TSF-W nicht. */
    private static final String SHED = "b1-schuppen";

    @Autowired
    MissionDevelopment development;

    @Test
    void escalationTurnsMissionIntoTargetAndKeepsShareOfWorkDone() {
        Client player = player();
        vehicle(player, station(player));
        long mission = escalating(player, ONE_LF, 100, 111, SHED);
        // 60 Prozent sind schon geleistet.
        db.sql("UPDATE missions SET work_remaining_ms = 40000 WHERE id = :id").param("id", mission).update();
        long version = number("version", mission);
        MissionTemplate target = template(SHED);

        development.escalate(mission);

        JsonNode view = missionView(player, mission);
        assertThat(view.get("keyword").asText()).isEqualTo(target.keyword());
        assertThat(view.get("previousKeyword").asText()).isEqualTo("Testeinsatz");
        assertThat(view.get("description").asText()).isEqualTo(target.description());
        assertThat(view.get("requirements")).extracting(r -> r.get("required").asLong())
                .containsExactly(1L, 9L, 2000L, 4L);
        assertThat(view.get("credits").asLong()).isEqualTo(reward(target.credits()));
        assertThat(view.get("durationSeconds").asInt()).isEqualTo(target.durationSeconds());
        assertThat(view.get("workRemainingMs").asLong()).isEqualTo(target.durationSeconds() * 400L);
        assertThat(view.get("version").asLong()).isGreaterThan(version);
        assertThat(view.get("reports")).hasSize(1);
        JsonNode report = view.get("reports").get(0);
        assertThat(report.has("author")).isFalse();
        assertThat(report.get("text").asText())
                .isEqualTo("Lage verschärft: aus „Testeinsatz“ wird „" + target.keyword() + "“.");
        // Auch das Ziel kann sich noch einmal ausweiten.
        assertThat(escalatesTo(mission)).isNotEqualTo(SHED);
        db.sql("UPDATE missions SET escalates_to = NULL WHERE id = :id").param("id", mission).update();

        // Ein zweiter Aufruf (veralteter Job) ändert nichts mehr.
        long after = number("version", mission);
        development.escalate(mission);
        assertThat(number("version", mission)).isEqualTo(after);
    }

    @Test
    void scheduledJobEscalatesAndVehicleOnSiteStartsWorkingIfItNowSuffices() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, TWO_LF, 100, 100, List.of(new Escalation(SHED, 1.0, 3)), List.of());
        player.alarm(mission, vehicle);
        eventually().until(vehicleStatus(vehicle), s -> s == 4);

        eventually().until(() -> keyword(mission).equals(template(SHED).keyword()));

        // Das eine LF erfüllt die neuen Anforderungen, die Abarbeitung beginnt also sofort.
        assertThat(workEndsAt(mission)).isNotNull();
        assertThat(radio(vehicle)).contains("Lage verschärft: " + template(SHED).keyword());
    }

    @Test
    void noEscalationWhileWorkIsInProgress() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = escalating(player, ONE_LF, 30, 100, SHED);
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        Instant endsAt = workEndsAt(mission);

        development.escalate(mission);

        assertThat(keyword(mission)).isEqualTo("Testeinsatz");
        assertThat(workEndsAt(mission)).isEqualTo(endsAt);
        assertThat(missionView(player, mission).get("reports")).isEmpty();
        // Die Lage war unter Kontrolle, die Eskalation ist damit erledigt.
        assertThat(escalatesTo(mission)).isNull();
    }

    @Test
    void noEscalationWhenFleetCannotFulfilTarget() {
        Client player = player();
        vehicle(player, station(player), "tsf-w");
        long mission = escalating(player, ONE_LF, 30, 100, SHED);

        development.escalate(mission);

        assertUnchanged(player, mission);
    }

    @Test
    void noEscalationToLockedTargetUntilItIsUnlocked() {
        // h2-vu-eingeklemmt braucht 2 LF, 1 RW und 12 Kräfte: Zwei HLF reichen, freigeschaltet ist es erst ab 3.
        String target = "h2-vu-eingeklemmt";
        Client player = player();
        long station = station(player);
        vehicle(player, station, "hlf-20");
        vehicle(player, station, "hlf-20");
        long locked = escalating(player, ONE_LF, 30, 100, target);

        development.escalate(locked);

        assertUnchanged(player, locked);

        vehicle(player, station, "tsf-w");
        long unlocked = escalating(player, ONE_LF, 30, 100, target);
        development.escalate(unlocked);
        assertThat(keyword(unlocked)).isEqualTo(template(target).keyword());
    }

    @Test
    void noEscalationWhenTargetTemplateIsGone() {
        Client player = player();
        vehicle(player, station(player));
        long mission = escalating(player, ONE_LF, 30, 100, "gibt-es-nicht");

        development.escalate(mission);

        assertUnchanged(player, mission);
    }

    @Test
    void reinforcementPausesWorkAndContinuesWhenSecondVehicleArrives() {
        Client player = player();
        long station = station(player);
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long mission = reinforced(player, 30, 100, lfReinforcement(300));
        long before = credits(player);
        player.alarm(mission, first);
        eventually().until(() -> workEndsAt(mission) != null);

        assertThat(development.reinforce(mission)).isNull();

        JsonNode view = missionView(player, mission);
        assertThat(view.get("requirements")).hasSize(1);
        assertThat(view.at("/requirements/0/required").asInt()).isEqualTo(2);
        assertThat(view.at("/requirements/0/present").asInt()).isEqualTo(1);
        assertThat(view.get("credits").asLong()).isEqualTo(reward(100) + reward(300));
        assertThat(view.has("workEndsAt")).isFalse();
        assertThat(view.get("workRemainingMs").asLong()).isBetween(20_000L, 30_000L);
        assertThat(view.at("/reports/0/text").asText())
                .isEqualTo("Lage unübersichtlich. Nachgefordert: 1 Löschfahrzeug.");
        assertThat(view.at("/reports/0").has("author")).isFalse();
        assertThat(radio(first)).contains("Nachforderung: 1 Löschfahrzeug");
        // Nur einmal: Die Nachforderung ist verbraucht.
        assertThat(development.reinforce(mission)).isNull();
        assertThat(missionView(player, mission).at("/requirements/0/required").asInt()).isEqualTo(2);

        long remaining = number("work_remaining_ms", mission);
        Instant realarmed = Instant.now();
        assertThat(player.alarm(mission, second).body().get("alarmed")).hasSize(1);
        eventually().until(() -> workEndsAt(mission) != null);
        assertThat(Duration.between(realarmed, workEndsAt(mission)).toMillis())
                .isBetween(remaining, remaining + 3_000);
        assertThat(credits(player)).isEqualTo(before);
    }

    @Test
    void scheduledReinforcementFiresDuringWorkAndMissionPaysTheBonus() {
        Client player = player();
        long station = station(player);
        long first = vehicle(player, station);
        long second = vehicle(player, station);
        long mission = reinforced(player, 4, 100, lfReinforcement(300));
        long before = credits(player);
        player.alarm(mission, first);

        eventually().until(() -> !missionView(player, mission).get("reports").isEmpty());
        assertThat(workEndsAt(mission)).isNull();
        assertThat(missionState(mission)).isEqualTo("OPEN");

        player.alarm(mission, second);
        eventually().until(() -> missionState(mission).equals("DONE"));
        assertThat(credits(player)).isEqualTo(before + reward(100) + reward(300));
    }

    @Test
    void reinforcementThatTheFleetCannotFulfilIsDropped() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = reinforced(player, 30, 100, lfReinforcement(300));
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        Instant endsAt = workEndsAt(mission);

        assertThat(development.reinforce(mission)).isNull();

        JsonNode view = missionView(player, mission);
        assertThat(view.at("/requirements/0/required").asInt()).isEqualTo(1);
        assertThat(view.get("credits").asLong()).isEqualTo(reward(100));
        assertThat(view.get("reports")).isEmpty();
        assertThat(workEndsAt(mission)).isEqualTo(endsAt);
        assertThat(value("SELECT reinforcement_json IS NULL FROM missions WHERE id = :id", mission, Boolean.class))
                .isTrue();
    }

    @Test
    void reinforcementIsPostponedWhileNobodyWorks() {
        Client player = player();
        long station = station(player);
        vehicle(player, station);
        vehicle(player, station);
        long mission = reinforced(player, 30, 100, lfReinforcement(300));
        Instant before = Instant.now();

        Instant next = development.reinforce(mission);

        assertThat(next).isBetween(before.plusSeconds(29), Instant.now().plusSeconds(31));
        JsonNode view = missionView(player, mission);
        assertThat(view.at("/requirements/0/required").asInt()).isEqualTo(1);
        assertThat(view.get("reports")).isEmpty();
        assertThat(value("SELECT reinforcement_json IS NULL FROM missions WHERE id = :id", mission, Boolean.class))
                .isFalse();
    }

    @Test
    void neitherEscalationTargetNorReinforcementIsShownToTheClient() {
        Client player = player();
        vehicle(player, station(player));
        long mission = mission(player, ONE_LF, 30, 100, List.of(new Escalation(SHED, 1.0, 3600)),
                List.of(lfReinforcement(300)));
        assertThat(missionView(player, mission).toString()).doesNotContain(SHED, "unübersichtlich");
    }

    @Test
    void whatTurnsOutWorseEscalatesEvenIfTheFirstVehicleSuffices() {
        Client player = player();
        long car = vehicle(player, station(player));
        long mission = escalating(player, ONE_LF, 300, 111, SHED);
        db.sql("UPDATE missions SET surprise = 'WORSE' WHERE id = :id").param("id", mission).update();
        player.alarm(mission, car);
        eventually().untilAsserted(() -> assertThat(missionView(player, mission).get("keyword").asText()).isEqualTo(template(SHED).keyword()));
        assertThat(missionView(player, mission).get("reports")).extracting(r -> r.get("text").asText()).contains("Die Lage ist schlimmer als gemeldet.");
    }

    @Test
    void escalationKeepsAMinimumShareOfWorkOpen() {
        Client player = player();
        vehicle(player, station(player));
        long mission = escalating(player, ONE_LF, 100, 111, SHED);
        db.sql("UPDATE missions SET work_remaining_ms = 1000 WHERE id = :id").param("id", mission).update();

        development.escalate(mission);

        assertThat(number("work_remaining_ms", mission)).isEqualTo(template(SHED).durationSeconds() * 300L);
    }

    @Test
    void escalationDropsTheReinforcementScheduledForTheOldSituation() {
        Client player = player();
        long vehicle = vehicle(player, station(player));
        long mission = mission(player, ONE_LF, 100, 100, List.of(new Escalation(SHED, 1.0, 3600)),
                List.of(lfReinforcement(300)));
        player.alarm(mission, vehicle);
        eventually().until(() -> workEndsAt(mission) != null);
        assertThat(reinforceJobs(mission)).isEqualTo(1);
        // Eskaliert wird nur, während nicht gearbeitet wird.
        player.recall(mission, vehicle);

        development.escalate(mission);

        assertThat(keyword(mission)).isEqualTo(template(SHED).keyword());
        assertThat(reinforceJobs(mission)).isZero();
    }

    private long reinforceJobs(long mission) {
        return value("SELECT count(*) FROM jobs WHERE type = 'mission.reinforce' AND ref_id = :id", mission,
                Long.class);
    }

    private long escalating(Client client, String requirements, int duration, long credits, String target) {
        // Der Job liegt weit in der Zukunft, der Test ruft escalate() selbst auf.
        return mission(client, requirements, duration, credits, List.of(new Escalation(target, 1.0, 3600)), List.of());
    }

    private long reinforced(Client client, int duration, long credits, Reinforcement reinforcement) {
        return mission(client, ONE_LF, duration, credits, List.of(), List.of(reinforcement));
    }

    private Reinforcement lfReinforcement(long credits) {
        try {
            return new Reinforcement(1.0, "Lage unübersichtlich.", mapper.readTree(ONE_LF), credits);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void assertUnchanged(Client player, long mission) {
        JsonNode view = missionView(player, mission);
        assertThat(view.get("keyword").asText()).isEqualTo("Testeinsatz");
        assertThat(view.has("previousKeyword")).isFalse();
        assertThat(view.get("requirements")).hasSize(1);
        assertThat(view.get("reports")).isEmpty();
        assertThat(escalatesTo(mission)).isNull();
    }

    private MissionTemplate template(String key) {
        return catalog.missionTemplate(key).orElseThrow();
    }

    private long reward(long credits) {
        return Math.round(credits * settings.getDouble("economy.missionCreditsFactor"));
    }

    private long number(String column, long mission) {
        return value("SELECT " + column + " FROM missions WHERE id = :id", mission, Long.class);
    }

    private String keyword(long mission) {
        return value("SELECT keyword FROM missions WHERE id = :id", mission, String.class);
    }

    private String escalatesTo(long mission) {
        return db.sql("SELECT coalesce(escalates_to, '-') FROM missions WHERE id = :id").param("id", mission)
                .query(String.class).optional().filter(s -> !s.equals("-")).orElse(null);
    }

    private List<String> radio(long vehicle) {
        return db.sql("SELECT text FROM radio_messages WHERE vehicle_id = :id ORDER BY id").param("id", vehicle)
                .query(String.class).list();
    }
}
