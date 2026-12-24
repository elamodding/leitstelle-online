package de.leitstellelive.moderation;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Wortfilter. Die Liste pflegt das Team. Ein Eintrag trifft ganze Wörter ohne Rücksicht auf Groß- und
 * Kleinschreibung, ein Stern am Anfang oder Ende auch Teile von Wörtern.
 */
@Component
public class TextFilter {

    private record Compiled(List<String> words, Pattern pattern) {
    }

    private final GameSettings settings;
    private volatile Compiled compiled = new Compiled(List.of(), null);

    TextFilter(GameSettings settings) {
        this.settings = settings;
    }

    private Pattern pattern() {
        List<String> words = settings.getStrings("moderation.words");
        Compiled current = compiled;
        if (!Objects.equals(words, current.words)) {
            current = new Compiled(words, compile(words));
            compiled = current;
        }
        return current.pattern;
    }

    /** @return {@code null} ohne Wörter */
    public static Pattern compile(List<String> words) {
        String regex = words.stream().map(TextFilter::regex).collect(Collectors.joining("|"));
        return regex.isEmpty() ? null : Pattern.compile(regex, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    /** Enthält der Text ein gefiltertes Wort? */
    public boolean matches(String text) {
        Pattern pattern = pattern();
        return pattern != null && pattern.matcher(text).find();
    }

    private static String regex(String word) {
        boolean open = word.startsWith("*");
        boolean end = word.endsWith("*");
        String core = Pattern.quote(word.substring(open ? 1 : 0, word.length() - (end ? 1 : 0)));
        return (open ? "" : "(?<![\\p{L}\\p{N}])") + core + (end ? "" : "(?![\\p{L}\\p{N}])");
    }

    /** Ersetzt gefilterte Wörter durch Sterne. */
    public String mask(String text) {
        Pattern pattern = pattern();
        return pattern == null ? text : pattern.matcher(text).replaceAll(m -> "*".repeat(m.group().length()));
    }

    /** Für Namen und Beschreibungen, die andere Spieler sehen. */
    public void requireClean(String... texts) {
        Pattern pattern = pattern();
        for (String text : texts) {
            if (pattern != null && text != null && pattern.matcher(text).find()) {
                throw ApiException.badRequest("Der Text enthält ein Wort, das hier nicht erlaubt ist.");
            }
        }
    }
}
