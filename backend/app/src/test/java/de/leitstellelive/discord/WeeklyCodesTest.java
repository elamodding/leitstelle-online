package de.leitstellelive.discord;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.discord.DiscordLife.WeeklyCode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class WeeklyCodesTest {

    private static final WeeklyCode FRIDAY = new WeeklyCode(true, 5, 18, 10_000, "", false);

    private static String next(String last) {
        return WeeklyCodes.next(Instant.parse(last), FRIDAY).toString();
    }

    @Test
    void comesOnTheChosenDayAndLeavesAtLeastThreeDays() {
        // Freitag, 1. Januar 2027, 18 Uhr in Berlin ist 17 Uhr UTC.
        assertThat(next("2027-01-01T17:00:40Z")).isEqualTo("2027-01-08T17:00:00Z");
        assertThat(next("2027-01-05T17:00:00Z")).isEqualTo("2027-01-08T17:00:00Z");
        // Am Donnerstag von Hand: nicht schon einen Tag später.
        assertThat(next("2027-01-07T10:00:00Z")).isEqualTo("2027-01-15T17:00:00Z");
        assertThat(next("2027-01-05T17:00:01Z")).isEqualTo("2027-01-15T17:00:00Z");
        // Über die Zeitumstellung am 28. März bleibt es 18 Uhr.
        assertThat(next("2027-03-26T17:00:05Z")).isEqualTo("2027-04-02T16:00:00Z");
    }

    @Test
    void readsTypedCodesGenerously() {
        assertThat(WeeklyCodes.plain(" blaulicht - 7k3pq ")).isEqualTo("BLAULICHT7K3PQ");
        assertThat(WeeklyCodes.plain(null)).isEmpty();
    }
}
