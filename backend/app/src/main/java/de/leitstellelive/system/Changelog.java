package de.leitstellelive.system;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;

/** Änderungsliste für Spieler, wie sie mit dem Spiel ausgeliefert wird. */
public final class Changelog {

    public record Section(String version, String text) {
    }

    private Changelog() {
    }

    public static List<Section> read() {
        try {
            return parse(new ClassPathResource("CHANGELOG.md", Changelog.class.getClassLoader()).getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Alles nach {@code from} bis einschließlich {@code to}, die neueste Version zuerst. */
    public static List<Section> between(List<Section> all, String from, String to) {
        return all.stream().filter(s -> ReleaseCheck.compare(s.version, from) > 0 && ReleaseCheck.compare(s.version, to) <= 0).toList();
    }

    /** Eine Version ohne Überschrift, bei mehreren steht über jeder ihre Nummer. */
    public static String join(List<Section> sections) {
        return sections.size() == 1 ? sections.get(0).text : sections.stream().map(s -> "## Version " + s.version + "\n\n" + s.text)
                .collect(Collectors.joining("\n\n"));
    }

    /** Teilt einen langen Text an Zeilenenden, möglichst vor einer Überschrift oder einem Absatz. */
    public static List<String> split(String text, int limit) {
        List<String> result = new ArrayList<>();
        String rest = text.strip();
        while (rest.length() > limit) {
            String head = rest.substring(0, limit + 1);
            int cut = List.of("\n## ", "\n- ", "\n", " ").stream().mapToInt(head::lastIndexOf).filter(i -> i > limit / 3).findFirst().orElse(limit);
            result.add(rest.substring(0, cut).strip());
            rest = rest.substring(cut).strip();
        }
        result.add(rest);
        return result;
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
