package de.leitstellelive.content;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AgeTest {

    private static final String YOUTH = "Kinder- und Jugendpsychiatrie";

    @Test
    void wardDecidesBetweenChildrenAndAdults() {
        between(18, 90, "Chirurgie", false, null, null);
        between(1, 15, "Pädiatrie", false, null, null);
        between(7, 17, YOUTH, false, null, null);
        between(1, 15, "Chirurgie", true, null, null);
        between(18, 90, null, false, null, null);
        between(7, 17, YOUTH, true, null, null);
    }

    @Test
    void conditionNarrowsTheAge() {
        between(0, 0, "Pädiatrie", false, 0, 0);
        between(1, 5, "Pädiatrie", false, 1, 5);
        between(12, 17, YOUTH, false, 12, 17);
        between(48, 90, "Neurologie", false, 48, null);
        between(18, 43, "Gynäkologie", false, 18, 43);
        // Verschluckt haben sich nicht nur Kinder.
        between(18, 90, "Innere Medizin", false, 1, null);
        // Vom Team ausdrücklich als Kind angelegt, obwohl das Krankheitsbild erst später vorkommt
        between(15, 15, "Urologie", true, 45, null);
        between(12, 17, "Psychiatrie", true, 12, 17);
    }

    private static void between(int least, int most, String department, boolean child, Integer from, Integer to) {
        var drawn = IntStream.range(0, 3000).map(i -> Age.draw(department, child, from, to)).summaryStatistics();
        assertThat(drawn.getMin()).isEqualTo(least);
        assertThat(drawn.getMax()).isEqualTo(most);
    }
}
