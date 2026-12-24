package de.leitstellelive.vehicles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.leitstellelive.core.ApiException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

class DutyHoursTest {

    private static final List<Integer> DAILY = List.of(1, 2, 3, 4, 5, 6, 7);

    private static Instant at(String local) {
        return LocalDateTime.parse(local).atZone(ZoneId.of("Europe/Berlin")).toInstant();
    }

    private static DutyHours duty(String from, String to, List<Integer> days) {
        return DutyHours.checked(days.stream().map(d -> day(d, from, to)).toList());
    }

    private static DutyHours.Day day(int day, String from, String to) {
        return new DutyHours.Day(day, LocalTime.parse(from), LocalTime.parse(to));
    }

    @Test
    void dayShift() {
        DutyHours duty = duty("06:00", "16:45", DAILY);
        assertThat(duty.contains(at("2026-12-24T05:59:59"))).isFalse();
        assertThat(duty.contains(at("2026-12-24T06:00"))).isTrue();
        assertThat(duty.contains(at("2026-12-24T16:44:59"))).isTrue();
        assertThat(duty.contains(at("2026-12-24T16:45"))).isFalse();
        assertThat(duty.nextChange(at("2026-12-24T06:00"))).isEqualTo(at("2026-12-24T16:45"));
        assertThat(duty.nextChange(at("2026-12-24T16:45"))).isEqualTo(at("2026-12-25T06:00"));
    }

    /** Freitagabend begonnen zählt auch noch am Samstagmorgen. */
    @Test
    void nightShiftBelongsToTheDayItBegins() {
        DutyHours duty = duty("18:00", "06:00", List.of(5));
        assertThat(duty.contains(at("2026-12-25T18:00"))).isTrue();
        assertThat(duty.contains(at("2026-12-26T05:59"))).isTrue();
        assertThat(duty.contains(at("2026-12-26T06:00"))).isFalse();
        assertThat(duty.contains(at("2026-12-25T05:00"))).isFalse();
        assertThat(duty.nextChange(at("2026-12-26T06:00"))).isEqualTo(at("2027-01-01T18:00"));
    }

    /** Montag, Samstag und Sonntag verschieden, an den übrigen Tagen frei. */
    @Test
    void everyWeekdayHasItsOwnHours() {
        DutyHours duty = DutyHours.checked(List.of(day(7, "10:00", "14:00"), day(6, "08:00", "13:00"), day(1, "06:00", "16:45")));
        assertThat(duty.days()).extracting(DutyHours.Day::day).containsExactly(1, 6, 7);
        assertThat(duty.contains(at("2026-12-21T06:00"))).isTrue();
        assertThat(duty.contains(at("2026-12-22T09:00"))).isFalse();
        assertThat(duty.contains(at("2026-12-26T07:00"))).isFalse();
        assertThat(duty.contains(at("2026-12-26T12:59"))).isTrue();
        assertThat(duty.contains(at("2026-12-27T09:00"))).isFalse();
        assertThat(duty.contains(at("2026-12-27T13:30"))).isTrue();
        assertThat(duty.nextChange(at("2026-12-21T16:45"))).isEqualTo(at("2026-12-26T08:00"));
        assertThat(duty.nextChange(at("2026-12-26T13:00"))).isEqualTo(at("2026-12-27T10:00"));
        assertThatThrownBy(() -> DutyHours.checked(List.of(day(1, "06:00", "08:00"), day(1, "10:00", "12:00"))))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void equalTimesAreAFullDay() {
        DutyHours duty = duty("07:00", "07:00", List.of(6));
        assertThat(duty.contains(at("2026-12-26T06:59"))).isFalse();
        assertThat(duty.contains(at("2026-12-26T07:00"))).isTrue();
        assertThat(duty.contains(at("2026-12-27T06:59"))).isTrue();
        assertThat(duty.contains(at("2026-12-27T07:00"))).isFalse();
    }

    @Test
    void followsSummerTime() {
        DutyHours duty = duty("06:00", "16:45", DAILY);
        assertThat(duty.nextChange(at("2027-03-27T20:00"))).isEqualTo(Instant.parse("2027-03-28T04:00:00Z"));
        assertThat(duty.nextChange(at("2027-10-30T20:00"))).isEqualTo(Instant.parse("2027-10-31T05:00:00Z"));
    }

    @Test
    void refusesNonsense() {
        assertThat(DutyHours.checked(null)).isNull();
        assertThatThrownBy(() -> duty("06:00", "07:00", List.of())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> duty("06:00", "07:00", List.of(8))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> DutyHours.checked(List.of(new DutyHours.Day(1, LocalTime.NOON, null)))).isInstanceOf(ApiException.class);
    }
}
