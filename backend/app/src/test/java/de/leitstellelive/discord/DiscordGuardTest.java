package de.leitstellelive.discord;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.discord.DiscordGuard.Sent;
import de.leitstellelive.discord.DiscordGuard.Verdict;
import de.leitstellelive.discord.DiscordSettings.Guard;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DiscordGuardTest {

    private static final Instant START = Instant.parse("2026-12-24T12:00:00Z");
    private static final Guard RULES = new Guard(true, 5, 10, 3, 4, 80, true, true, List.of("youtube.com"), false, List.of(), 3, 10);

    private final DiscordGuard guard = new DiscordGuard();
    private long id;

    private Optional<Verdict> say(String text, int second) {
        return guard.check(RULES, new Sent(++id, 1, 7, text, 0, START.plusSeconds(second)), false, t -> t.contains("Mist"));
    }

    @Test
    void harmlessTextsPass() {
        assertThat(say("OK, RTW und NEF sind da", 0)).isEmpty();
        assertThat(say("https://www.youtube.com/watch?v=1", 20)).isEmpty();
        assertThat(say("Mein Discord ist aus", 40)).isEmpty();
    }

    @Test
    void contentIsRecognised() {
        assertThat(say("komm auf discord.gg/abc", 0).orElseThrow().reason()).contains("Einladung");
        assertThat(say("https://youtube.com.falsch.example/x", 1).orElseThrow().reason()).contains("Link");
        assertThat(say("https://youtube.com@falsch.example", 2).orElseThrow().reason()).contains("Link");
        assertThat(say("So ein Mist", 3).orElseThrow().reason()).contains("Wort");
        assertThat(say("WARUM IST HIER NIEMAND DA", 4).orElseThrow().reason()).contains("Großbuchstaben");
        assertThat(guard.check(RULES, new Sent(99, 1, 7, "alle", 4, START), false, t -> false).orElseThrow().reason()).contains("Erwähnungen");
    }

    @Test
    void paceAndRepetitionRemoveAllInvolvedMessages() {
        for (int i = 0; i < 4; i++) {
            assertThat(say("Nachricht " + i, i)).isEmpty();
        }
        assertThat(say("Nachricht 4", 4).orElseThrow().messages()).hasSize(5);
        // Danach beginnt die Zählung neu.
        assertThat(say("Suche Verband", 5)).isEmpty();
        assertThat(say("suche  verband", 30)).isEmpty();
        assertThat(say("Suche Verband", 60).orElseThrow().messages()).hasSize(3);
        assertThat(say("Suche Verband", 61)).isEmpty();
    }

    @Test
    void anEditCountsOnlyForItsContent() {
        for (int i = 0; i < 10; i++) {
            assertThat(guard.check(RULES, new Sent(1, 1, 7, "gleich", 0, START), true, t -> false)).isEmpty();
        }
    }
}
