package de.leitstellelive.quests;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.quests.QuestPlan.Metric;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class QuestDrawTest {

    @RepeatedTest(20)
    void drawsOnlyWhatFitsAndMixesTheGoals() {
        var month = QuestPlan.DEFAULT.monthly();
        var drawn = QuestService.draw(month, Set.of("fire", "ems", "police", "thw", "ALLIANCE"), Map.of(Metric.DAYS, 5L, Metric.DAILIES, 15L));

        assertThat(drawn).hasSize(10).doesNotHaveDuplicates();
        assertThat(drawn).extracting(q -> q.metric()).doesNotContain(Metric.DAYS, Metric.DAILIES, Metric.CALLS, Metric.TRAINED, Metric.BIG);
        assertThat(drawn).extracting(q -> q.org()).doesNotContain("sea", "water");
        assertThat(drawn).filteredOn(q -> q.org() != null).hasSizeLessThanOrEqualTo(3);
        assertThat(drawn).extracting(q -> q.metric() + ":" + q.org()).doesNotHaveDuplicates();
    }

    @RepeatedTest(5)
    void aSmallPoolGivesSimilarGoalsInsteadOfTooFew() {
        assertThat(QuestService.draw(QuestPlan.DEFAULT.daily(), Set.of(), Map.of())).hasSize(3);
        var few = new QuestPlan.Track(3, QuestPlan.DEFAULT.daily().bonus(), QuestPlan.DEFAULT.daily().quests().subList(0, 2));
        assertThat(QuestService.draw(few, Set.of(), Map.of())).containsExactlyInAnyOrderElementsOf(few.quests());
    }

    @Test
    void lateInThePeriodTheGoalsAreSmaller() {
        var month = QuestPlan.DEFAULT.monthly();
        assertThat(QuestService.scale(month, 0.8)).isSameAs(month);
        var few = QuestService.scale(month, 5 / 31.0);
        assertThat(few.bonus().credits()).isLessThan(month.bonus().credits() / 5);
        assertThat(few.bonus().random()).isFalse();
        assertThat(few.bonus().boosters()).isEmpty();
        var late = few.quests();
        assertThat(late).filteredOn(q -> q.metric() == Metric.MISSIONS && q.org() == null).extracting(q -> q.target() + "/" + q.credits())
                .containsExactly("19/6500", "30/9500");
        assertThat(late).filteredOn(q -> q.metric() == Metric.EARNED).extracting(q -> q.target()).containsExactly(48_500L, 97_000L);
    }
}
