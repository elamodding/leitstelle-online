package de.leitstellelive.content;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.LatLon;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Wetter je Gegend und Tagesabschnitt. Es wird aus Ort und Zeit berechnet, nicht gespeichert: Alle Spieler einer Gegend
 * sehen dasselbe, und nach einem Neustart bleibt es, wie es war.
 */
@Component
public class WeatherService {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** Größe einer Gegend in Grad, grob ein Bundesland. */
    private static final double CELL_LAT = 1.5;
    private static final double CELL_LON = 2.2;
    private static final int SLOT_HOURS = 3;

    private final GameSettings settings;

    public WeatherService(GameSettings settings) {
        this.settings = settings;
    }

    public boolean enabled() {
        return settings.getBoolean("feature.weather");
    }

    /** Ohne Wetter im Spiel ist es immer klar. */
    public Weather at(LatLon position, Instant now) {
        if (!enabled()) {
            return Weather.CLEAR;
        }
        int fixed = (int) settings.getLong("weather.fixed");
        return fixed > 0 && fixed <= Weather.values().length ? Weather.values()[fixed - 1] : natural(position, now);
    }

    /** Kann diese Vorlage bei dem Wetter dort gerade vorkommen? Glatteis gibt es auch dann nur im Winter, wenn das Wetter abgeschaltet ist. */
    public boolean suits(Catalog.MissionTemplate template, LatLon position, Instant now) {
        return template.weather().isEmpty() || template.weather().contains(enabled() ? at(position, now) : natural(position, now));
    }

    /** So viel häufiger kommen Einsätze, die zum Wetter gehören. */
    public double missionFactor(Catalog.MissionTemplate template) {
        return template.weather().isEmpty() || !enabled() ? 1 : settings.getDouble("weather.missionFactor");
    }

    /** Bis dahin bleibt das Wetter, wie es ist. */
    public Instant until(Instant now) {
        long slot = SLOT_HOURS * 3600L;
        return Instant.ofEpochSecond((now.getEpochSecond() / slot + 1) * slot);
    }

    /** Faktor auf das Tempo am Boden oder in der Luft. */
    public double speedFactor(LatLon position, Instant now, boolean airborne) {
        double slower = switch (at(position, now)) {
            case RAIN -> airborne ? 0 : 0.3;
            case STORM, THUNDER -> airborne ? 1 : 0.5;
            case FOG -> airborne ? 1 : 0.7;
            case SNOW -> airborne ? 0.6 : 0.9;
            case ICE -> airborne ? 0 : 1;
            default -> 0;
        };
        return 1 - slower * settings.getDouble("weather.slowdown");
    }

    static Weather natural(LatLon position, Instant now) {
        long slot = now.getEpochSecond() / (SLOT_HOURS * 3600L);
        // Beginn des Abschnitts, sonst änderte sich das Wetter mittendrin.
        ZonedDateTime time = Instant.ofEpochSecond(slot * SLOT_HOURS * 3600L).atZone(ZONE);
        double ticket = random((long) Math.floor(position.lat() / CELL_LAT), (long) Math.floor(position.lon() / CELL_LON), slot);
        for (Map.Entry<Weather, Double> entry : chances(time.getMonthValue(), time.getHour()).entrySet()) {
            ticket -= entry.getValue();
            if (ticket < 0) {
                return entry.getKey();
            }
        }
        return Weather.CLEAR;
    }

    /** Wahrscheinlichkeiten nach Monat und Stunde, der Rest ist klares Wetter. */
    static Map<Weather, Double> chances(int month, int hour) {
        Map<Weather, Double> result = new LinkedHashMap<>();
        boolean damp = hour < 10 || hour >= 20;
        if (month == 12 || month <= 2) {
            result.put(Weather.SNOW, 0.17);
            result.put(Weather.ICE, damp ? 0.13 : 0.05);
            result.put(Weather.FOG, damp ? 0.12 : 0.05);
            result.put(Weather.RAIN, 0.13);
            result.put(Weather.STORM, 0.07);
            result.put(Weather.CLOUDY, 0.25);
        } else if (month >= 6 && month <= 8) {
            result.put(Weather.HEAT, hour >= 10 && hour < 21 ? 0.24 : 0.04);
            result.put(Weather.THUNDER, hour >= 13 && hour < 23 ? 0.12 : 0.04);
            result.put(Weather.RAIN, 0.13);
            result.put(Weather.STORM, 0.03);
            result.put(Weather.CLOUDY, 0.15);
        } else {
            boolean cold = month == 3 || month == 11;
            result.put(Weather.RAIN, 0.22);
            result.put(Weather.STORM, 0.08);
            result.put(Weather.FOG, damp ? 0.14 : 0.04);
            result.put(cold ? Weather.ICE : Weather.THUNDER, cold == damp ? 0.05 : 0.02);
            result.put(Weather.CLOUDY, 0.24);
        }
        return result;
    }

    /** Gleichverteilt zwischen 0 und 1, für dieselben Werte immer gleich. */
    private static double random(long a, long b, long c) {
        long x = a * 0x9E3779B97F4A7C15L ^ b * 0xC2B2AE3D27D4EB4FL ^ c * 0x165667B19E3779F9L;
        x = (x ^ x >>> 30) * 0xBF58476D1CE4E5B9L;
        x = (x ^ x >>> 27) * 0x94D049BB133111EBL;
        return ((x ^ x >>> 31) >>> 11) / (double) (1L << 53);
    }
}
