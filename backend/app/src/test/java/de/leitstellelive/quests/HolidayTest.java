package de.leitstellelive.quests;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.quests.QuestPlan.Metric;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class HolidayTest {

    private final Map<Holiday, HolidayPlan> plans = new EnumMap<>(Holiday.class);

    HolidayTest() {
        Holiday.all().forEach(h -> plans.put(h, h.standard()));
    }

    private Holiday on(int year, int month, int day) {
        return HolidayCalendar.current(plans, LocalDate.of(year, month, day)).map(HolidayCalendar.Current::holiday).orElse(null);
    }

    @Test
    void newYearAndChristmasInterruptTheWinter() {
        assertThat(on(2026, 10, 31)).isEqualTo(Holiday.HALLOWEEN);
        assertThat(on(2026, 11, 1)).isEqualTo(Holiday.WINTER);
        assertThat(on(2026, 12, 22)).isEqualTo(Holiday.WINTER);
        assertThat(on(2026, 12, 23)).isEqualTo(Holiday.CHRISTMAS);
        assertThat(on(2026, 12, 26)).isEqualTo(Holiday.CHRISTMAS);
        assertThat(on(2026, 12, 27)).isEqualTo(Holiday.WINTER);
        assertThat(on(2026, 12, 30)).isEqualTo(Holiday.WINTER);
        assertThat(on(2026, 12, 31)).isEqualTo(Holiday.NEW_YEAR);
        assertThat(on(2027, 1, 2)).isEqualTo(Holiday.NEW_YEAR);
        assertThat(on(2027, 1, 3)).isEqualTo(Holiday.WINTER);
        assertThat(on(2027, 1, 6)).isEqualTo(Holiday.EPIPHANY);
        assertThat(on(2026, 11, 11)).isEqualTo(Holiday.MARTIN);
        assertThat(on(2027, 2, 1)).isEqualTo(Holiday.WINTER);
        assertThat(on(2027, 2, 2)).isNull();
        assertThat(on(2035, 12, 31)).isEqualTo(Holiday.NEW_YEAR);
    }

    @Test
    void movableOnesFollowEaster() {
        assertThat(Holiday.easter(2026)).isEqualTo("2026-04-05");
        assertThat(Holiday.easter(2027)).isEqualTo("2027-03-28");
        assertThat(Holiday.easter(2038)).isEqualTo("2038-04-25");
        assertThat(Holiday.easter(2285)).isEqualTo("2285-03-22");
        assertThat(on(2027, 3, 26)).as("Karfreitag").isEqualTo(Holiday.EASTER);
        assertThat(on(2027, 3, 29)).as("Ostermontag").isEqualTo(Holiday.EASTER);
        assertThat(on(2027, 3, 30)).isNull();
        assertThat(on(2027, 2, 4)).as("Weiberfastnacht").isEqualTo(Holiday.CARNIVAL);
        assertThat(on(2027, 2, 9)).as("Faschingsdienstag").isEqualTo(Holiday.CARNIVAL);
        assertThat(on(2027, 2, 10)).isNull();
        assertThat(on(2027, 5, 6)).as("Christi Himmelfahrt").isEqualTo(Holiday.FATHERS_DAY);
        assertThat(on(2027, 5, 7)).isNull();
        assertThat(on(2027, 5, 15)).as("Pfingstsamstag").isEqualTo(Holiday.PENTECOST);
        assertThat(on(2027, 5, 17)).as("Pfingstmontag").isEqualTo(Holiday.PENTECOST);
        assertThat(on(2027, 5, 18)).isNull();
    }

    @Test
    void phasesChangeAtMidnightInBerlin() {
        var phases = HolidayCalendar.phases(plans, LocalDate.of(2026, 12, 26));
        assertThat(phases).extracting(HolidayCalendar.Phase::key).containsExactly(Holiday.CHRISTMAS, Holiday.WINTER, Holiday.NEW_YEAR, Holiday.WINTER,
                Holiday.EPIPHANY, Holiday.WINTER);
        assertThat(phases.get(2).startsAt()).isEqualTo("2026-12-30T23:00:00Z");
        assertThat(phases.get(2).endsAt()).isEqualTo("2027-01-02T23:00:00Z").isEqualTo(phases.get(3).startsAt());
    }

    @Test
    void aRunIsFoundAgainAfterItWasMoved() {
        HolidayPlan moved = plan(Holiday.NEW_YEAR, 1230, 105);
        assertThat(Holiday.NEW_YEAR.near(LocalDate.of(2026, 12, 31), moved).end()).isEqualTo("2027-01-05");
        assertThat(Holiday.NEW_YEAR.at(LocalDate.of(2027, 1, 4), moved).start()).isEqualTo("2026-12-30");
        assertThat(Holiday.CHRISTMAS.at(LocalDate.of(2028, 2, 29), plan(Holiday.CHRISTMAS, 229, 229))).isNotNull();
        assertThat(Holiday.CHRISTMAS.at(LocalDate.of(2027, 2, 28), plan(Holiday.CHRISTMAS, 229, 229))).isNotNull();
    }

    private static HolidayPlan plan(Holiday holiday, int from, int to) {
        HolidayPlan s = holiday.standard();
        return new HolidayPlan(s.enabled(), from, to, s.decoration(), s.falling(), s.catchSeconds(), s.missionPercent(), s.quests());
    }

    @Test
    void onlyWhatFitsIsHandedOut() {
        HolidayPlan plan = Holiday.CHRISTMAS.standard();
        assertThat(QuestService.festive(plan, Set.of("fire"), 4)).hasSize(4).noneMatch(q -> "ems".equals(q.org()));
        assertThat(QuestService.festive(plan, Set.of("ems"), 4)).hasSize(5);
        HolidayPlan quiet = new HolidayPlan(true, 1223, 1226, true, true, 0, 25, plan.quests());
        assertThat(QuestService.festive(quiet, Set.of("ems"), 4)).hasSize(2).noneMatch(q -> q.metric() == Metric.CATCH);
        assertThat(QuestService.festive(Holiday.WINTER.standard(), Set.of("ems"), 4)).isEmpty();
    }
}
