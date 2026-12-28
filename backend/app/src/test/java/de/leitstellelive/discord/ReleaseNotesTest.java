package de.leitstellelive.discord;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReleaseNotesTest {
    @Test
    void discordOnlyShowsWhatMattersToPlayers() {
        String notes = "Neue Einsätze.\n\n### Für das Team\n\n- B\n\n### Für Spieler\n\n- A\n\n### Für Betreiber\n\n- C\n";

        assertThat(de.leitstellelive.system.Changelog.forPlayers(notes)).contains("Neue Einsätze.", "### Für Spieler", "- A")
                .doesNotContain("- B", "- C", "Betreiber");
        assertThat(de.leitstellelive.system.Changelog.forPlayers("### Für Betreiber\n\n- C")).isEqualTo("Der Server wurde aktualisiert.");
    }
}
