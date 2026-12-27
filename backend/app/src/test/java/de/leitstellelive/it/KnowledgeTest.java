package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.core.GameEvents;
import de.leitstellelive.help.Knowledge;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;

/** Findet das Spiel zu üblichen Fragen das passende Wissen? */
class KnowledgeTest extends IntegrationTest {

    @Autowired
    Knowledge knowledge;

    @Autowired
    ApplicationEventPublisher events;

    @AfterEach
    void restore() {
        settings.set("feature.bank", true);
        events.publishEvent(new GameEvents.WorldChanged());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Löschen sich einsätze alleine wieder? | Handbuch: Löschen sich Einsätze
            Verschwinden Einsätze irgendwann?     | Handbuch: Löschen sich Einsätze
            wie verdiene ich geld                 | Handbuch: Wie verdiene ich Credits
            Was kostet ein ELW 2?                 | Inhalte: Fahrzeug ELW 2
            wo kann ich ein hlf 20 kaufen         | Inhalte: Fahrzeug HLF 20
            was bedeutet orange bei einem Einsatz | Handbuch: Was bedeuten die Farben
            Wie viele Tickets sind erlaubt        | ticket
            Wie lange dauert der Lehrgang Notarzt | Inhalte: Lehrgang Notarzt
            Wie trete ich einem Verband bei       | Handbuch: Verbund gründen oder beitreten
            Mein Fahrzeug fährt nicht los, warum? | Handbuch:
            """)
    void commonQuestionsFindTheirKnowledge(String question, String expected) {
        Knowledge.Selection found = knowledge.about(question, "", List.of());
        assertThat(found.text().length()).isLessThanOrEqualTo(9200);
        assertThat(found.titles()).anySatisfy(t -> assertThat(t).containsIgnoringCase(expected));
    }

    @Test
    void theHandbookIsCompleteAndSwitchedOffFeaturesAreAlwaysNamed() {
        assertThat(knowledge.about("Einsätze löschen", "", List.of()).text()).doesNotContain("{").doesNotContain("Bank mit Krediten");
        settings.set("feature.bank", false);
        events.publishEvent(new GameEvents.WorldChanged());
        assertThat(knowledge.about("Einsätze löschen", "", List.of()).text()).contains("abgeschaltet: ").contains("Bank mit Krediten");
    }

    @Test
    void notesOfTheTeamComeFirstAndFollowUpsKnowTheQuestionBefore() {
        Knowledge.Selection found = knowledge.about("Was kostet das?", "Wo finde ich den ELW 2?", List.of("Der ELW 2 kommt bald auch zum THW."));
        assertThat(found.text().indexOf("kommt bald auch zum THW")).isBetween(0, 200 + found.text().indexOf("# Hinweise des Teams"));
        assertThat(found.titles()).anyMatch(t -> t.startsWith("Inhalte: Fahrzeug ELW 2"));
    }
}
