package de.leitstellelive.newsletter;

import de.leitstellelive.system.ReleaseCheck;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.springframework.core.io.ClassPathResource;

/** Änderungsliste für Spieler, wie sie mit dem Spiel ausgeliefert wird. */
final class Changelog {

    record Section(String version, String text) {
    }

    private Changelog() {
    }

    static List<Section> read() {
        try {
            return parse(new ClassPathResource("CHANGELOG.md", Changelog.class.getClassLoader()).getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Alles nach {@code from} bis einschließlich {@code to}, die neueste Version zuerst. */
    static List<Section> between(List<Section> all, String from, String to) {
        return all.stream().filter(s -> ReleaseCheck.compare(s.version, from) > 0 && ReleaseCheck.compare(s.version, to) <= 0).toList();
    }

    /** Ohne Datum und ohne die Überschrift „Für Spieler“, denn anderes steht dort nicht. */
    static List<Section> parse(String markdown) {
        List<Section> result = new ArrayList<>();
        for (String part : ("\n" + markdown).split("\n## ")) {
            String[] lines = part.split("\\R");
            if (!lines[0].strip().matches("\\d+\\.\\d+\\.\\d+")) {
                continue;
            }
            StringBuilder text = new StringBuilder();
            for (int i = 1; i < lines.length; i++) {
                if (!lines[i].startsWith("Stand ") && !lines[i].strip().equals("### Für Spieler")) {
                    text.append(lines[i]).append('\n');
                }
            }
            result.add(new Section(lines[0].strip(), text.toString().strip()));
        }
        return result;
    }
}
