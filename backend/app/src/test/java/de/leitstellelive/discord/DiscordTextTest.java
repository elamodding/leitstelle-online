package de.leitstellelive.discord;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DiscordTextTest {

    /** Nur nach einer ungeraden Zahl Backslashes ist die Klammer für Discord bloßer Text. */
    @ParameterizedTest
    @ValueSource(strings = {"[Hier](https://example.org)", "\\[Hier](https://example.org)", "\\\\[Hier](https://example.org)", "*a* \\[**b**](https://example.org)"})
    void noTextBecomesALink(String text) {
        String shown = DiscordAlliances.plain(text);
        int bracket = shown.indexOf('[');
        int slashes = 0;
        while (slashes < bracket && shown.charAt(bracket - 1 - slashes) == '\\') {
            slashes++;
        }
        assertThat(slashes % 2).as(shown).isEqualTo(1);
    }
}
