package de.leitstellelive.site;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class MarkupTest {

    @Test
    void turnsSimpleFormattingIntoHtml() {
        assertThat(Markup.html("## Titel\nErste Zeile\nzweite.\n\n- **Fett** eins\n  weiter\n- zwei\nEnde", 2)).isEqualTo("""
                <h2>Titel</h2>
                <p>Erste Zeile zweite.</p>
                <ul>
                <li><strong>Fett</strong> eins weiter</li>
                <li>zwei Ende</li>
                </ul>
                """);
    }

    @Test
    void otherFormattingLeavesOnlyTheText() {
        assertThat(Markup.html("> Ein *schräger* [Link](https://example.org) mit __Strich__\n1. eins", 2)).isEqualTo(
                "<p>Ein schräger Link mit Strich</p>\n<ul>\n<li>eins</li>\n</ul>\n");
    }

    @Test
    void neverLetsHtmlThrough() {
        assertThat(Markup.html("<script>alert(\"1\")</script> & **<b>**", 2)).isEqualTo(
                "<p>&lt;script&gt;alert(&quot;1&quot;)&lt;/script&gt; &amp; <strong>&lt;b&gt;</strong></p>\n");
    }

    /** Ein Forenbeitrag darf 4000 Zeichen haben und ist ohne Anmeldung zu sehen. */
    @Test
    void openBracketsDoNotCostTime() {
        String brackets = "[".repeat(200_000);
        assertThat(assertTimeoutPreemptively(Duration.ofSeconds(5), () -> Markup.html(brackets, 2))).contains(brackets);
        assertThat(Markup.html("[a [b](https://example.org) c]", 2)).isEqualTo("<p>[a b c]</p>\n");
    }
}
