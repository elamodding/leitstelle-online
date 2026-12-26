package de.leitstellelive.system;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.system.Changelog.Section;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChangelogTest {

    private static final String LIST = """
            # Änderungen

            ## 0.3.0

            Kurz gesagt.

            Stand 2026-12-26.

            ### Für Spieler

            - Erster **Punkt**
              geht weiter

            ## 0.2.0

            ### Für Spieler

            - Zweiter

            ## 0.1.0

            - Dritter
            """;

    @Test
    void leavesOutWhatOnlyFillsThePage() {
        List<Section> all = Changelog.parse(LIST);
        assertThat(all).extracting(Section::version).containsExactly("0.3.0", "0.2.0", "0.1.0");
        assertThat(all.get(0).text()).startsWith("Kurz gesagt.").contains("- Erster **Punkt**\n  geht weiter").doesNotContain("Stand", "Für Spieler");
    }

    @Test
    void findsEverythingSinceTheLastNewsletter() {
        List<Section> all = Changelog.parse(LIST);
        assertThat(Changelog.between(all, "0.1.0", "0.3.0")).extracting(Section::version).containsExactly("0.3.0", "0.2.0");
        assertThat(Changelog.between(all, "0.2.0", "0.2.0")).isEmpty();
        assertThat(Changelog.between(all, "0.1.0", "0.2.0")).extracting(Section::version).containsExactly("0.2.0");
    }

    @Test
    void shippedListIsReadable() {
        assertThat(Changelog.read()).hasSizeGreaterThan(20).allSatisfy(s -> assertThat(s.text()).isNotBlank());
    }

    @Test
    void severalVersionsStandBelowTheirNumbers() {
        List<Section> all = Changelog.parse(LIST);
        assertThat(Changelog.join(all.subList(1, 2))).isEqualTo("- Zweiter");
        assertThat(Changelog.join(all.subList(1, 3))).isEqualTo("## Version 0.2.0\n\n- Zweiter\n\n## Version 0.1.0\n\n- Dritter");
    }

    @Test
    void longTextsBreakBeforeAHeadingAndLoseNothing() {
        assertThat(Changelog.split("kurz", 10)).containsExactly("kurz");
        assertThat(Changelog.split("## A\n- eins\n## B\n- zwei", 16)).containsExactly("## A\n- eins", "## B\n- zwei");
        assertThat(Changelog.split("x".repeat(25), 10)).extracting(String::length).containsExactly(10, 10, 5);
        String all = Changelog.join(Changelog.read());
        assertThat(Changelog.split(all, 4000)).allSatisfy(p -> assertThat(p.length()).isBetween(1, 4000))
                .satisfies(p -> assertThat(String.join("", p).replaceAll("\\s", "")).isEqualTo(all.replaceAll("\\s", "")));
    }
}
