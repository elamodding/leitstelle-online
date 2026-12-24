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
        return DutyHours.checked(LocalTime.parse(from), LocalTime.parse(to), days);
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

    @Test
    void followsSummerTime() {
        DutyHours duty = duty("06:00", "16:45", DAILY);
        assertThat(duty.nextChange(at("2027-03-27T20:00"))).isEqualTo(Instant.parse("2027-03-28T04:00:00Z"));
        assertThat(duty.nextChange(at("2027-10-30T20:00"))).isEqualTo(Instant.parse("2027-10-31T05:00:00Z"));
    }

    @Test
    void refusesNonsense() {
        assertThatThrownBy(() -> duty("06:00", "06:00", DAILY)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> duty("06:00", "07:00", List.of())).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> duty("06:00", "07:00", List.of(8))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> DutyHours.checked(LocalTime.NOON, null, DAILY)).isInstanceOf(ApiException.class);
    }
}
