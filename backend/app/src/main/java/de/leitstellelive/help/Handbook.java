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
class Handbook implements KnowledgeSource {

    static final Pattern VALUE = Pattern.compile("\\{([A-Za-z][A-Za-z0-9.]*)(%?)}");
    private static final double WEIGHT = 1.6;

    private final GameSettings settings;
    private final List<String[]> sections;

    Handbook(GameSettings settings) {
        this.settings = settings;
        try {
            sections = parse(new ClassPathResource("handbuch.md").getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Überschrift und Text je Abschnitt. Vor dem ersten stehen nur Hinweise für die Pflege. */
    private static List<String[]> parse(String text) {
        List<String[]> result = new ArrayList<>();
        String[] parts = text.split("(?m)^## ");
        for (int i = 1; i < parts.length; i++) {
            String[] section = parts[i].strip().split("\\R", 2);
            result.add(new String[] {section[0].strip(), section[1].strip()});
        }
        return result;
    }

    @Override
    public List<Piece> pieces() {
        return sections.stream().map(s -> new Piece(Source.HANDBOOK, s[0], fill(s[1]), WEIGHT)).toList();
    }

    private String fill(String text) {
        NumberFormat format = NumberFormat.getInstance(Locale.GERMANY);
        return VALUE.matcher(text).replaceAll(m -> {
            double value = settings.getDouble(m.group(1));
            return format.format(m.group(2).isEmpty() ? value : Math.round(value * 100));
        });
    }
}
