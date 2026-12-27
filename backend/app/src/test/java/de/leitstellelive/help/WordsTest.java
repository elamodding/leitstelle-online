package de.leitstellelive.help;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WordsTest {

    @Test
    void differentFormsShareAStem() {
        assertThat(Words.of("Einsätze")).isEqualTo(Words.of("Einsatz"));
        assertThat(Words.of("Fahrzeugen")).isEqualTo(Words.of("Fahrzeug"));
        assertThat(Words.of("löschen")).isEqualTo(Words.of("loeschen"));
        assertThat(Words.of("ELW 2")).containsExactly("elw", "2");
    }

    @Test
    void askingUsesTheWordsOfTheGame() {
        assertThat(Words.asked("Wie verdiene ich Geld?")).contains("credit");
        assertThat(Words.asked("Wie trete ich einem Verband bei?")).contains("verbund");
        assertThat(Words.asked("Hallo, danke!")).isEmpty();
    }
}
