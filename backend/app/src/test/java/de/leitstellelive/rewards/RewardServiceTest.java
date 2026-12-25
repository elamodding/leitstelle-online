package de.leitstellelive.rewards;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RewardServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 1);

    @Test
    void theStreakLastsUntilAWholeDayIsMissing() {
        assertThat(RewardService.kept(TODAY, 3, TODAY)).isEqualTo(3);
        assertThat(RewardService.kept(TODAY.minusDays(1), 3, TODAY)).isEqualTo(3);
        assertThat(RewardService.kept(TODAY.minusDays(2), 3, TODAY)).isZero();
    }

    @Test
    void afterTheSeventhDayItStartsOver() {
        assertThat(RewardService.dayOf(1)).isEqualTo(1);
        assertThat(RewardService.dayOf(7)).isEqualTo(7);
        assertThat(RewardService.dayOf(8)).isEqualTo(1);
        assertThat(RewardService.dayOf(14)).isEqualTo(7);
    }
}
