package de.leitstellelive.staff;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class GlobalSchoolTimesTest {

    /** 8 Uhr, danach alle zwei Stunden: Nach 22 Uhr geht es erst am nächsten Morgen weiter. */
    @Test
    void everyDayStartsWithTheFirstCourse() {
        assertThat(next("2026-07-01T02:00:00Z", 480, 120)).isEqualTo("2026-07-01T06:00:00Z");
        assertThat(next("2026-07-01T06:00:00Z", 480, 120)).isEqualTo("2026-07-01T08:00:00Z");
        assertThat(next("2026-07-01T20:30:00Z", 480, 120)).isEqualTo("2026-07-02T06:00:00Z");
        assertThat(next("2026-07-01T12:00:00Z", 720, 1440)).isEqualTo("2026-07-02T10:00:00Z");
    }

    private static Instant next(String now, int firstMinute, int everyMinutes) {
        return GlobalSchools.next(Instant.parse(now), firstMinute, everyMinutes);
    }
}
