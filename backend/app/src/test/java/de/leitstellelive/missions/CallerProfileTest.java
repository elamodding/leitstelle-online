package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.speech.Speaker;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/** Stimme und Name eines Anrufers passen zu dem, was er über sich sagt. */
class CallerProfileTest {

    private static Speaker of(String caller) {
        return CallerProfile.of(caller, "Bitte kommen Sie schnell.");
    }

    @Test
    void wordsTellWhoIsSpeaking() {
        for (String text : new String[] {"Ich bin die Oma.", "Rettungsschwimmerin vom Turm.", "Mutter, wir sind am Strand.", "Ich bin Ortsvorsteherin.",
                "Hier spricht die Steuerfrau der Yacht.", "Ich bin die Mama, er liegt auf meinem Arm.", "Mein Mann liegt am Boden."}) {
            assertThat(of(text)).as(text).isEqualTo(Speaker.FEMALE);
        }
        for (String text : new String[] {"Ich bin der Papa, meine Frau hält sie.", "Marktleiter.", "Ich bin Jäger und sehe das vom Hochsitz.",
                "Ich bin der Hafenmeister.", "Ich bin sein großer Bruder.", "Meine Frau ist gestürzt."}) {
            assertThat(of(text)).as(text).isEqualTo(Speaker.MALE);
        }
        for (String text : new String[] {"Ich bin acht, meine Oma steht neben mir.", "Ich bin der Sohn, Papa hat gesagt ich soll anrufen."}) {
            assertThat(of(text)).as(text).isEqualTo(Speaker.CHILD);
        }
        for (String text : new String[] {"Straßenbauamt.", "Hier ist es jeden Morgen dasselbe.", "Unser Haus steht daneben.", "Wanderverein.", "Ich stehe am Ufer."}) {
            assertThat(of(text)).as(text).isNull();
        }
        assertThat(CallerProfile.byName("Ich heiße Petra Klein. Sie erreichen mich unter 0176.")).isEqualTo(Speaker.FEMALE);
        assertThat(CallerProfile.byName("Mehmet Arslan, meine Nummer ist 0176.")).isEqualTo(Speaker.MALE);
        assertThat(CallerProfile.fits(Speaker.MALE, "Petra Klein")).isFalse();
        assertThat(CallerProfile.fits(Speaker.MALE, "Xaveria Klein")).as("unbekannt").isTrue();
    }

    @Test
    void theDeliveredTextsHaveBothWomenAndMen() throws IOException {
        Map<Speaker, Integer> found = new EnumMap<>(Speaker.class);
        new ObjectMapper().readTree(new ClassPathResource("seed/mission-templates.json").getInputStream()).forEach(t -> {
            if (t.hasNonNull("call")) {
                Speaker speaker = CallerProfile.of(t.at("/call/caller").asText(), t.at("/call/opening").asText());
                if (speaker != null) {
                    found.merge(speaker, 1, Integer::sum);
                }
            }
        });
        assertThat(found.get(Speaker.FEMALE)).isGreaterThan(300);
        assertThat(found.get(Speaker.MALE)).isGreaterThan(300);
        assertThat(found.get(Speaker.CHILD)).isBetween(4, 40);
    }

    @Test
    void everyDeliveredFirstNameIsKnown() throws IOException {
        new ObjectMapper().readTree(new ClassPathResource("seed/settings.json").getInputStream()).get("texts.firstNames")
                .forEach(n -> assertThat(CallerProfile.byName(n.asText())).as(n.asText()).isNotNull());
    }
}
