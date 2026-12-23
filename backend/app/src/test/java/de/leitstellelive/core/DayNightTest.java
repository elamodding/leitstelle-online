package de.leitstellelive.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DayNightTest {

    @Test
    void nightMayCrossMidnight() {
        assertThat(DayNight.isNight(23, 22, 6)).isTrue();
        assertThat(DayNight.isNight(5, 22, 6)).isTrue();
        assertThat(DayNight.isNight(6, 22, 6)).isFalse();
        assertThat(DayNight.isNight(21, 22, 6)).isFalse();
    }

    @Test
    void nightMayLieWithinOneDayOrBeOff() {
        assertThat(DayNight.isNight(3, 1, 5)).isTrue();
        assertThat(DayNight.isNight(5, 1, 5)).isFalse();
        assertThat(DayNight.isNight(4, 4, 4)).isFalse();
    }
}
