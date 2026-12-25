package de.leitstellelive.tutorial;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.routing.LatLon;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Vorgegebene Bauplätze der Übungsstadt. Im Admin-Bereich steht je Zeile ein Platz: „Name; Breite; Länge“. */
@Component
public class PracticeSites {

    public static final String KEY = "tutorial.sites";
    private static final String FEATURE = "feature.practice";
    private static final Pattern LINE = Pattern.compile("([^;]{1,60});\\s*(-?\\d{1,2}(?:\\.\\d+)?)\\s*;\\s*(-?\\d{1,3}(?:\\.\\d+)?)");

    public record Site(String name, double lat, double lon) {
        LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    private final GameSettings settings;
    private final PlayArea area;

    PracticeSites(GameSettings settings, PlayArea area) {
        this.settings = settings;
        this.area = area;
    }

    public static Optional<Site> parse(String line) {
        Matcher m = LINE.matcher(line.trim());
        return m.matches() ? Optional.of(new Site(m.group(1).trim(), Double.parseDouble(m.group(2)), Double.parseDouble(m.group(3))))
                : Optional.empty();
    }

    /** Alle Plätze auf der Spielkarte, auch wenn die Übungsstadt für neue Spieler abgeschaltet ist. */
    public List<Site> all() {
        return settings.getStrings(KEY).stream().map(PracticeSites::parse).flatMap(Optional::stream)
                .filter(s -> area.contains(s.position())).toList();
    }

    public boolean available() {
        return settings.getBoolean(FEATURE) && !all().isEmpty();
    }
}
