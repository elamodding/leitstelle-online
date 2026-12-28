package de.leitstellelive.help;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.help.Piece.Source;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Kurze Antworten auf häufige Fragen aus {@code handbuch.md}. Zahlen darin kommen aus den Einstellungen. */
@Component
public class Handbook implements KnowledgeSource {

    /** @param words Suchwörter, nach denen auch die KI sucht */
    public record Guide(String group, String title, String words, String text) {
    }

    static final Pattern VALUE = Pattern.compile("\\{([A-Za-z][A-Za-z0-9.]*)(%?)}");
    private static final double WEIGHT = 1.6;

    private final GameSettings settings;
    private final List<Guide> sections;

    Handbook(GameSettings settings) {
        this.settings = settings;
        try {
            sections = parse(new ClassPathResource("handbuch.md").getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Je Abschnitt eine Überschrift aus Suchwörtern, Gruppe und Titel, danach der Text. Vor dem ersten stehen nur Hinweise für die Pflege. */
    private static List<Guide> parse(String text) {
        List<Guide> result = new ArrayList<>();
        String[] parts = text.split("(?m)^## ");
        for (int i = 1; i < parts.length; i++) {
            String[] section = parts[i].strip().split("\\R", 2);
            String[] head = section[0].strip().split(" \\| ");
            result.add(new Guide(head[1], head[2], head[0], section[1].strip()));
        }
        return result;
    }

    @Override
    public List<Piece> pieces() {
        return sections.stream().map(s -> new Piece(Source.HANDBOOK, s.words, fill(s.text), WEIGHT)).toList();
    }

    /** Dieselben Abschnitte als Anleitungen für das Wiki. */
    public List<Guide> guides() {
        return sections.stream().map(s -> new Guide(s.group, s.title, s.words, fill(s.text))).toList();
    }

    private String fill(String text) {
        NumberFormat format = NumberFormat.getInstance(Locale.GERMANY);
        return VALUE.matcher(text).replaceAll(m -> {
            double value = settings.getDouble(m.group(1));
            return format.format(m.group(2).isEmpty() ? value : Math.round(value * 100));
        });
    }
}
