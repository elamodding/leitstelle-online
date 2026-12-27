package de.leitstellelive.alliances;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.alliances.WeeklyGoals.Standing;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Preise der Projekte und Aufteilung der Prämien. */
class FundsMathTest {

    private static Standing did(long user, int count) {
        return new Standing(user, "Spieler " + user, count, 0, 0);
    }

    @Test
    void higherStagesCostMore() {
        assertThat(List.of(1, 2, 3, 4, 5)).extracting(stage -> AllianceProjects.price(200_000, stage))
                .containsExactly(200_000L, 600_000L, 1_200_000L, 2_000_000L, 3_000_000L);
    }

    @Test
    void theFirstPlacesShareThePool() {
        List<Standing> result = WeeklyGoals.ranked(List.of(did(1, 12), did(2, 40), did(3, 30), did(4, 25), did(5, 5)), 10, 60_000, 3);
        assertThat(result).extracting(Standing::userId).containsExactly(2L, 3L, 4L, 1L, 5L);
        assertThat(result).extracting(Standing::place).containsExactly(1, 2, 3, 4, 0);
        assertThat(result).extracting(Standing::amount).containsExactly(30_000L, 20_000L, 10_000L, 0L, 0L);
    }

    @Test
    void equalResultsShareTheirPlaces() {
        List<Standing> result = WeeklyGoals.ranked(List.of(did(1, 20), did(2, 20), did(3, 15)), 10, 60_000, 3);
        assertThat(result).extracting(Standing::place).containsExactly(1, 1, 3);
        assertThat(result).extracting(Standing::amount).containsExactly(25_000L, 25_000L, 10_000L);
        // Vier teilen sich den einzigen Platz, es wird nie mehr als die Prämie verteilt.
        assertThat(WeeklyGoals.ranked(List.of(did(1, 20), did(2, 20), did(3, 20), did(4, 20)), 10, 101, 1)).extracting(Standing::amount)
                .containsExactly(25L, 25L, 25L, 25L);
    }
}
