package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.missions.EmergencyCalls.Question;
import org.junit.jupiter.api.Test;

class CallerVoiceTest {

    private static void means(String said, Question... topics) {
        assertThat(CallerVoice.topics(said)).as(said).containsExactly(topics);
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
