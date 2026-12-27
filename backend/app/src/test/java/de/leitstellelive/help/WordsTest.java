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
        assertThat(Words.asked("Wie verdiene ich Geld?")).containsAll(Words.of("Credits"));
        assertThat(Words.asked("Wie trete ich einem Verband bei?")).contains("verbund");
        assertThat(Words.asked("Gibt es das als App?")).containsAll(Words.of("Browser"));
        assertThat(Words.asked("Kann ich meinen Account löschen?")).containsAll(Words.of("Konto"));
        assertThat(Words.asked("Hallo, danke!")).isEmpty();
        assertThat(Words.of("Was kostet eine Leitstelle in Leitstelle-Live?")).containsExactlyElementsOf(Words.of("kostet Leitstelle"));
    }

    @Test
    void thanksAreNoQuestion() {
        assertThat(Words.smallTalk("Vielen Dank, alles klar!")).isTrue();
        assertThat(Words.smallTalk("Super, danke dir!")).isTrue();
        assertThat(Words.smallTalk("Passt so, Fahrzeug fehlt")).isFalse();
    }
}
