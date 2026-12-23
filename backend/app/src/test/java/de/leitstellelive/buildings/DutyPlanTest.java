package de.leitstellelive.buildings;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DutyPlanTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);

    @Test
    void oneOrTwoDutiesPerWeekOnDifferentDays() {
        Set<Integer> counts = new HashSet<>();
        Set<Object> days = new HashSet<>();
        for (long seed = 0; seed < 500; seed++) {
            var duties = DutyPlan.week(seed, MONDAY);
            counts.add(duties.size());
            Set<LocalDate> dates = new HashSet<>();
            for (var duty : duties) {
                LocalDate date = duty.from().atZone(ZoneId.of("Europe/Berlin")).toLocalDate();
                assertThat(date).isBetween(MONDAY, MONDAY.plusDays(5));
                assertThat(dates.add(date)).isTrue();
                days.add(date.getDayOfWeek());
                assertThat(Duration.between(duty.from(), duty.to())).isBetween(Duration.ofHours(2), Duration.ofHours(3));
            }
        }
        assertThat(counts).containsExactlyInAnyOrder(1, 2);
        assertThat(days).hasSize(6);
    }

    @Test
    void changesAlternateBetweenBeginAndEnd() {
        Instant now = Instant.parse("2026-12-21T00:00:00Z");
        boolean duty = DutyPlan.onDuty(7, now);
        for (int i = 0; i < 40; i++) {
            Instant next = DutyPlan.nextChange(7, now);
            assertThat(DutyPlan.onDuty(7, next.minusSeconds(1))).isEqualTo(duty);
            assertThat(DutyPlan.onDuty(7, next)).isEqualTo(!duty);
            duty = !duty;
            now = next;
        }
    }
}
