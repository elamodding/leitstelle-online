package de.leitstellelive.missions;

import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.missions.EmergencyCalls.Question;
import org.junit.jupiter.api.Test;

class CallerVoiceTest {

    private static void means(String said, Question... topics) {
        assertThat(CallerVoice.topics(said)).as(said).containsExactly(topics);
    }

    @Test
    void onlyQuestionsAboutThePlaceRevealTheAddress() {
        for (String said : List.of("Wo tut es ihm weh?", "Wo blutet er?", "Sind Sie selbst vor Ort?", "Der Rettungswagen ist gleich vor Ort.")) {
            assertThat(CallerVoice.topics(said)).as(said).doesNotContain(Question.LOCATION);
        }
        for (String said : List.of("Wo sind Sie?", "Wo genau?", "Wo ist das?", "Wo befinden Sie sich gerade?", "Wo brennt es denn?",
                "Wo wird Hilfe gebraucht?", "Von wo rufen Sie an?", "Wo ist der Notfallort?", "An welchem Ort sind Sie?", "Wo?")) {
            assertThat(CallerVoice.topics(said)).as(said).contains(Question.LOCATION);
        }
    }

    @Test
    void ownWordsAreUnderstoodWithoutAi() {
        means("Wo genau sind Sie?", Question.LOCATION);
        means("Nennen Sie mir bitte Straße und Hausnummer", Question.LOCATION);
        means("Was ist denn passiert?", Question.WHAT);
        means("Wie viele Personen sind verletzt?", Question.COUNT, Question.INJURIES);
        means("Atmet er noch normal und ist er ansprechbar?", Question.CONSCIOUSNESS, Question.BREATHING);
        means("Wie alt ist die Frau?", Question.AGE);
        means("Hat sie Vorerkrankungen oder nimmt sie Medikamente?", Question.HISTORY, Question.MEDICATION);
        means("Wie heißen Sie?", Question.CALLBACK);
        means("Sind Sie selbst betroffen?", Question.CALLER);
    }

    @Test
    void reassuringWordsAreNoQuestion() {
        means("Bleiben Sie ruhig, die Feuerwehr ist unterwegs.");
        means("Der Krankenwagen kommt gleich, legen Sie nicht auf.");
    }
}
