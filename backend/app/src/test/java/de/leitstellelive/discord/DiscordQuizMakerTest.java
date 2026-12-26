package de.leitstellelive.discord;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class DiscordQuizMakerTest {

    private static java.util.Optional<DiscordLife.Question> read(String json) throws Exception {
        return DiscordQuizMaker.read(new ObjectMapper().readTree(json));
    }

    @Test
    void onlyCompleteQuestionsAreTaken() throws Exception {
        DiscordLife.Question question = read("{\"question\": \"Was |löscht\\n Fett?\", \"correct\": \"Löschdecke\", \"wrong\": [\"Wasser\", \"Benzin\", \"Holz\", \"Öl\"]}")
                .orElseThrow();
        assertThat(question.text()).isEqualTo("Was löscht Fett?");
        assertThat(question.answers()).containsExactly("Löschdecke", "Wasser", "Benzin", "Holz");
        assertThat(read("{\"question\": \"Was?\", \"correct\": \"A\", \"wrong\": [\"a\", \"B\"]}")).isEmpty();
        assertThat(read("{\"question\": \"Was?\", \"correct\": \"A\"}")).isEmpty();
        assertThat(read("{\"question\": \"Was?\", \"correct\": \"\", \"wrong\": [\"C\", \"B\"]}")).isEmpty();
        assertThat(read("{\"question\": \"Was?\", \"correct\": \"" + "x".repeat(81) + "\", \"wrong\": [\"C\", \"B\"]}")).isEmpty();
    }

    @Test
    void otherWordingIsTheSameQuestion() {
        assertThat(DiscordQuizMaker.same("Welche Nummer hat der Notruf?", "welche nummer hat der Notruf")).isTrue();
        assertThat(DiscordQuizMaker.same("Welche Nummer hat der Notruf in Europa?", "Welche Nummer hat der Notruf?")).isTrue();
        assertThat(DiscordQuizMaker.same("Welche Farbe hat ein Hydrantenschild?", "Wofür steht die Abkürzung THW?")).isFalse();
    }
}
