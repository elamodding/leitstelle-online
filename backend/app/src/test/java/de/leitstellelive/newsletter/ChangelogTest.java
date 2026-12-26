package de.leitstellelive.newsletter;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.newsletter.Changelog.Section;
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
}
