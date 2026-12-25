package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.missions.CrewVoice.Facts;
import de.leitstellelive.missions.CrewVoice.Kind;
import de.leitstellelive.missions.CrewVoice.Rating;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Bewertung der Auskunft ohne KI. */
class CrewVoiceTest {

    private static Rating rate(Long minutes, String said) {
        return CrewVoice.rate(new Facts(Kind.ARRIVAL, "Florian 1", "Brand", "Markt 1", "1 RTW", minutes, Map.of(), List.of("1 RTW"), false), said);
    }

    @Test
    void timesAreComparedWithTheRealArrival() {
        assertThat(rate(8L, "Noch etwa 8 Minuten")).isEqualTo(Rating.RIGHT);
        assertThat(rate(8L, "in 10 min")).isEqualTo(Rating.RIGHT);
        assertThat(rate(8L, "5 bis 7 Minuten")).isEqualTo(Rating.RIGHT);
        assertThat(rate(8L, "in 20 Minuten")).isEqualTo(Rating.WRONG);
        assertThat(rate(8L, "Die sind in etwa neun Minuten da")).isEqualTo(Rating.RIGHT);
        assertThat(rate(8L, "Fünf bis sieben Minuten")).isEqualTo(Rating.RIGHT);
        assertThat(rate(8L, "In zwanzig Minuten")).isEqualTo(Rating.WRONG);
        assertThat(rate(8L, "1 bis 120 Minuten")).isEqualTo(Rating.VAGUE);
        assertThat(rate(8L, "5 bis 10 Minuten")).isEqualTo(Rating.RIGHT);
        assertThat(rate(8L, "Der ist unterwegs")).isEqualTo(Rating.VAGUE);
        assertThat(rate(8L, "Da kommt keiner")).isEqualTo(Rating.VAGUE);
        assertThat(rate(8L, "Wir haben niemanden mehr")).isEqualTo(Rating.WRONG);
        assertThat(rate(1L, "Der ist gleich da")).isEqualTo(Rating.RIGHT);
    }

    @Test
    void withNobodyOnTheWayHonestyAndPromisesCount() {
        assertThat(rate(null, "Es ist leider niemand frei")).isEqualTo(Rating.RIGHT);
        assertThat(rate(null, "Ich alarmiere sofort nach")).isEqualTo(Rating.RIGHT);
        assertThat(rate(null, "In 5 Minuten")).isEqualTo(Rating.WRONG);
        assertThat(rate(null, "Verstärkung ist unterwegs, die sind in etwa neun Minuten da")).isEqualTo(Rating.WRONG);
        assertThat(rate(null, "Die sind schon unterwegs")).isEqualTo(Rating.WRONG);
        assertThat(rate(null, "Noch nicht unterwegs, ich schicke jemanden")).isEqualTo(Rating.RIGHT);
        assertThat(rate(null, "Hallo?")).isEqualTo(Rating.VAGUE);
    }
}
