package de.leitstellelive.clinics;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.clinics.ClinicPlan.Patient;
import de.leitstellelive.clinics.ClinicPlan.Step;
import de.leitstellelive.content.Catalog.Station;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ClinicPlanTest {

    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");
    private static final Duration LONG = Duration.ofHours(5);

    @Test
    void severeCasesComeFirst() {
        Map<Long, List<Step>> plan = plan(List.of(patient(1, 3, 0, theatre(600)), patient(2, 1, 5, theatre(300))), Map.of(Station.THEATRE, 1), LONG, NOW);
        assertThat(plan.get(2L).get(0).start()).isEqualTo(NOW.plusSeconds(5));
        // Vor dem Notfall passt der leichte Fall nicht mehr, er wartet bis danach.
        assertThat(plan.get(1L).get(0).start()).isEqualTo(NOW.plusSeconds(305));
    }

    @Test
    void whatHasBegunStays() {
        Map<Station, Integer> one = Map.of(Station.THEATRE, 1);
        List<Step> first = plan(List.of(patient(1, 3, 0, theatre(600))), one, LONG, NOW).get(1L);
        Instant later = NOW.plusSeconds(60);
        Map<Long, List<Step>> plan = plan(List.of(new Patient(1, 3, NOW, first), patient(2, 1, 60, theatre(300))), one, LONG, later);
        assertThat(plan.get(1L)).isEqualTo(first);
        assertThat(plan.get(2L).get(0).start()).isEqualTo(NOW.plusSeconds(600));
    }

    @Test
    void waitingIsNotUndoneByPlanningAgain() {
        Map<Station, Integer> one = Map.of(Station.THEATRE, 1);
        List<Patient> before = List.of(patient(1, 1, 0, theatre(300)), patient(2, 2, 0, theatre(300)), patient(3, 3, 0, theatre(180)));
        Map<Long, List<Step>> first = plan(before, one, LONG, NOW);
        Instant later = NOW.plusSeconds(360);
        List<Patient> after = before.stream().map(p -> new Patient(p.id(), p.severity(), p.arrived(), first.get(p.id()))).toList();
        assertThat(plan(after, one, LONG, later)).isEqualTo(first);
        assertThat(plan(after, Map.of(Station.THEATRE, 2), LONG, later).get(3L).get(0).start()).as("ein neuer Saal hilft erst ab jetzt").isEqualTo(later);
    }

    @Test
    void shortCasesFillGapsWithoutDelayingOthers() {
        Map<Long, List<Step>> plan = plan(List.of(patient(1, 1, 0, Step.of(Station.EMERGENCY, "a", 600), theatre(600)), patient(2, 2, 0, theatre(300)), patient(3, 3, 0, theatre(400))),
                Map.of(Station.THEATRE, 1, Station.EMERGENCY, 1), LONG, NOW);
        assertThat(plan.get(1L).get(1).start()).isEqualTo(NOW.plusSeconds(600));
        assertThat(plan.get(2L).get(0).start()).isEqualTo(NOW);
        assertThat(plan.get(3L).get(0).start()).as("die Lücke bis 600 reicht nicht mehr").isEqualTo(NOW.plusSeconds(1200));
    }

    @Test
    void nobodyWaitsLongerThanAllowed() {
        Map<Long, List<Step>> plan = plan(List.of(patient(1, 1, 0, theatre(6000)), patient(2, 2, 0, theatre(300))), Map.of(Station.THEATRE, 1), Duration.ofMinutes(10), NOW);
        assertThat(plan.get(2L).get(0).start()).isEqualTo(NOW.plusSeconds(600));
        assertThat(ClinicPlan.waited(NOW, plan.get(2L))).isEqualTo(600);
    }

    @Test
    void otherRoomsStandInAndTakeLonger() {
        Step step = plan(List.of(patient(1, 1, 0, Step.of(Station.CATH, "Katheter", 400))), Map.of(Station.THEATRE, 1), LONG, NOW).get(1L).get(0);
        assertThat(step.room()).isEqualTo(Station.THEATRE);
        assertThat(step.end()).isEqualTo(NOW.plusSeconds(500));
        assertThat(step.seconds()).as("die eigentliche Dauer bleibt für später").isEqualTo(400);
        assertThat(ClinicPlan.room(Station.DELIVERY, Map.of())).isEqualTo(Station.WARD);
    }

    @Test
    void noRoomIsEverOverbookedWithoutTimeLimit() {
        List<Patient> patients = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            patients.add(patient(i, 1 + i % 3, i * 7 % 90, Step.of(Station.EMERGENCY, "a", 100 + i * 13 % 70), theatre(200 + i * 29 % 110), Step.of(Station.WARD, "c", 500)));
        }
        Map<Long, List<Step>> plan = plan(patients, Map.of(Station.THEATRE, 2, Station.EMERGENCY, 3), Duration.ofDays(9), NOW);
        List<Step> all = plan.values().stream().flatMap(List::stream).toList();
        for (Step s : all) {
            long together = all.stream().filter(o -> o.room() == s.room() && !o.start().isAfter(s.start()) && o.end().isAfter(s.start())).count();
            assertThat(together).isLessThanOrEqualTo(s.room() == Station.THEATRE ? 2 : s.room() == Station.EMERGENCY ? 3 : 60);
        }
        plan.values().forEach(steps -> assertThat(steps.get(1).start()).isAfterOrEqualTo(steps.get(0).end()));
    }

    private static Map<Long, List<Step>> plan(List<Patient> patients, Map<Station, Integer> places, Duration wait, Instant now) {
        return ClinicPlan.plan(patients, places, wait, now);
    }

    private static Patient patient(long id, int severity, long after, Step... steps) {
        return new Patient(id, severity, NOW.plusSeconds(after), List.of(steps));
    }

    private static Step theatre(long seconds) {
        return Step.of(Station.THEATRE, "Operation", seconds);
    }
}
