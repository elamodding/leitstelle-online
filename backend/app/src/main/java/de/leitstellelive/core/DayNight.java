package de.leitstellelive.core;

import java.time.LocalTime;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

/** Unterschiede zwischen Tag und Nacht nach deutscher Zeit: leere Straßen, dafür seltener Einsätze. */
@Component
public class DayNight {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private final GameSettings settings;

    public DayNight(GameSettings settings) {
        this.settings = settings;
    }

    /** Faktor auf das Tempo aller Fahrten, die jetzt beginnen. */
    public double speedFactor() {
        return isNight() ? settings.getDouble("night.speedFactor") : 1;
    }

    /** Faktor auf die Häufigkeit neuer Einsätze. */
    public double missionsFactor() {
        return isNight() ? settings.getDouble("night.missionsFactor") : 1;
    }

    private boolean isNight() {
        return isNight(LocalTime.now(ZONE).getHour(), (int) settings.getLong("night.from"),
                (int) settings.getLong("night.to"));
    }

    /** Gleicher Beginn und gleiches Ende heißt: keine Nacht. */
    static boolean isNight(int hour, int from, int to) {
        return from <= to ? hour >= from && hour < to : hour >= from || hour < to;
    }
}
