package de.leitstellelive.system;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;

/** Änderungsliste für Spieler, wie sie mit dem Spiel ausgeliefert wird. */
public final class Changelog {

    /** @param date Tag des Updates, {@code null} bei sehr alten Versionen */
    public record Section(String version, String text, LocalDate date) {

        public Section(String version, String text) {
            this(version, text, null);
        }
    }

    private static final Pattern DATE = Pattern.compile("(?m)\\bStand (\\d{4}-\\d{2}-\\d{2})\\.");

    private Changelog() {
    }

    private static List<Section> known;

    /** Die Datei steckt im Programm und ändert sich nicht, sie wird nur einmal gelesen. */
    public static synchronized List<Section> read() {
        try {
            return known != null ? known : (known = List.copyOf(parse(new ClassPathResource("CHANGELOG.md", Changelog.class.getClassLoader()).getContentAsString(StandardCharsets.UTF_8))));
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

    /** Lässt Abschnitte weg, die sich an Betreiber oder das Team richten. */
    public static String forPlayers(String notes) {
        String result = notes.replaceAll("(?ms)^### Für (?:Betreiber|das Team)\\b.*?(?=^#{1,3} |\\z)", "").strip();
        return result.isEmpty() ? "Der Server wurde aktualisiert." : result;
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
            Matcher date = DATE.matcher(part);
            result.add(new Section(lines[0].strip(), text.toString().strip(), date.find() ? LocalDate.parse(date.group(1)) : null));
        }
        return result;
    }
}
