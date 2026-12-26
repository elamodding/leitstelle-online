package de.leitstellelive.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class LetterDesignTest {

    @Test
    void christmasStartsInDecemberAndEndsByItself() {
        assertThat(Season.christmas(LocalDate.of(2026, 11, 30), 1)).isFalse();
        assertThat(Season.christmas(LocalDate.of(2026, 12, 1), 1)).isTrue();
        assertThat(Season.christmas(LocalDate.of(2026, 12, 26), 0)).isTrue();
        assertThat(Season.christmas(LocalDate.of(2026, 12, 27), 0)).isFalse();
        assertThat(Season.christmas(LocalDate.of(2026, 12, 27), 1)).isTrue();
        assertThat(Season.christmas(LocalDate.of(2026, 12, 28), 1)).isFalse();
        assertThat(Season.christmas(LocalDate.of(2027, 1, 6), 11)).isTrue();
        assertThat(Season.christmas(LocalDate.of(2027, 1, 7), 11)).isFalse();
        assertThat(Season.christmas(LocalDate.of(2027, 7, 1), 11)).isFalse();
    }

    @Test
    void bothVersionsCarryTheSameContentAndNamesCannotAddMarkup() {
        Letter letter = Letter.welcome("<b>Ole</b>", "ABCD2345", 30, 10_000);
        String text = LetterDesign.text(letter, "https://spiel.example.org", false);
        String html = LetterDesign.html(letter, "https://spiel.example.org", false);
        assertThat(text).contains("Hallo <b>Ole</b>,", "\n\nABCD2345\n\n", "10.000 Credits", "30 Minuten", "https://spiel.example.org")
                .doesNotContain("Weihnacht");
        assertThat(html).contains("&lt;b&gt;Ole&lt;/b&gt;", ">ABCD2345<", "10.000 Credits", "href=\"https://spiel.example.org\"")
                .doesNotContain("<b>Ole", "Weihnacht", "<img", "%s");
        assertThat(LetterDesign.html(letter, null, true)).contains("Frohe Weihnachten").doesNotContain("href=");
        assertThat(LetterDesign.text(letter, null, true)).contains("Weihnachtszeit").doesNotContain("Zum Spiel");
    }

    @Test
    void rewardIsOnlyMentionedWhenThereIsOne() {
        assertThat(LetterDesign.text(Letter.confirm("Ole", "ABCD2345", 30, 0), null, false)).doesNotContain("Credits");
    }

    @Test
    void warningsStaySober() {
        assertThat(Letter.newPassword("Ole", "ABCD2345", 15).seasonal()).isFalse();
        assertThat(Letter.addressChanged("Ole").seasonal()).isFalse();
    }
}
