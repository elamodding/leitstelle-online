package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.text;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.devices.DeviceData;
import de.leitstellelive.insights.Report.Unit;
import java.util.Map;

/** Womit gespielt wird: Geräte der Spieler, die es erlaubt haben und im Zeitraum da waren. Namen stehen hier keine. */
final class DeviceSheet {

    private static final String FROM = " FROM device_reports WHERE " + within("seen_at");
    /** Weniger Bilder je Sekunde ruckeln sichtbar. Feste 30, etwa im Energiesparmodus eines Handys, zählen nicht dazu. */
    private static final int SMOOTH = 25;
    private static final String JERKY = "100.0 * count(*) FILTER (WHERE fps < " + SMOOTH + ") / nullif(count(fps), 0)";
    private static final Map<String, String> KINDS = Map.of("COMPUTER", "Computer", "TABLET", "Tablet", "PHONE", "Handy");
    private static final Map<String, String> QUALITIES = Map.of("high", "Hoch", "medium", "Mittel", "low", "Sparsam", "minimal", "Minimal");

    private DeviceSheet() {
    }

    static void fill(Sheet s) {
        s.recent(DeviceData.KEEP_DAYS, "Geräte", "SELECT count(*)" + FROM)
                .now("Spieler mit diesen Geräten", "SELECT count(DISTINCT user_id)" + FROM)
                .now("Zugestimmt", Unit.NUMBER, "SELECT count(*) FROM device_consents WHERE allowed", "alle Spieler")
                .now("Abgelehnt", Unit.NUMBER, "SELECT count(*) FROM device_consents WHERE NOT allowed", "alle Spieler")
                .now("Bilder je Sekunde", Unit.DECIMAL, "SELECT avg(fps)" + FROM, "im Schnitt je Gerät")
                .now("Ruckelt", Unit.PERCENT, "SELECT " + JERKY + FROM, "unter " + SMOOTH + " Bilder je Sekunde")
                .now("Ohne Grafikkarte", Unit.PERCENT, "SELECT 100.0 * count(*) FILTER (WHERE gpu LIKE 'Ohne Grafikkarte%') / nullif(count(gpu), 0)" + FROM, "der Browser zeichnet nur mit dem Prozessor");
        s.rank("Art des Geräts", null, Unit.NUMBER, "SELECT kind, count(*)" + FROM + " GROUP BY 1 ORDER BY 2 DESC", k -> KINDS.getOrDefault(k, k));
        s.rank("Betriebssystem", null, "SELECT system, count(*)" + FROM + " GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 15");
        s.rank("Browser", null, "SELECT browser, count(*)" + FROM + " GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 15");
        s.rank("Eingestellte Grafik", null, Unit.NUMBER, "SELECT quality, count(*)" + FROM + " GROUP BY 1 ORDER BY 2 DESC", k -> QUALITIES.getOrDefault(k, k));
        s.spread("Bilder je Sekunde", "Gemessen etwa eine halbe Minute nach dem Start des Spiels",
                "SELECT CASE WHEN fps < 15 THEN 'unter 15' WHEN fps < 25 THEN '15 bis 24' WHEN fps < 40 THEN '25 bis 39' WHEN fps < 55 THEN '40 bis 54' WHEN fps < 75 THEN '55 bis 74' ELSE 'ab 75' END, count(*)"
                        + FROM + " AND fps IS NOT NULL GROUP BY 1 ORDER BY min(fps)");
        s.spread("Prozessorkerne", "So viele Kerne meldet der Browser", "SELECT cores::text, count(*)" + FROM + " AND cores IS NOT NULL GROUP BY cores ORDER BY cores");
        s.spread("Arbeitsspeicher in GB", "Gerundet und nach oben begrenzt. Firefox und Safari nennen ihn nicht",
                "SELECT replace(memory_gb::text, '.', ','), count(*)" + FROM + " AND memory_gb IS NOT NULL GROUP BY memory_gb ORDER BY memory_gb");
        s.rank("Bildschirm", "Ohne die Vergrößerung des Systems", "SELECT width || ' × ' || height, count(*)" + FROM + " GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 15");
        s.table("Grafikkarten", "Die 100 häufigsten. Ruckelt heißt unter " + SMOOTH + " Bilder je Sekunde",
                "SELECT coalesce(gpu, 'nicht bekannt'), count(*), avg(fps), " + JERKY + FROM + " GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 100",
                text("Grafikkarte"), column("Geräte", Unit.NUMBER), column("Bilder je Sekunde", Unit.DECIMAL), column("Ruckelt", Unit.PERCENT));
        s.table("Leistung nach Geräteart", null,
                "SELECT CASE kind WHEN 'PHONE' THEN 'Handy' WHEN 'TABLET' THEN 'Tablet' ELSE 'Computer' END, system, count(*), avg(cores), avg(fps), " + JERKY + FROM + " GROUP BY kind, system ORDER BY 3 DESC, 1, 2 LIMIT 50",
                text("Gerät"), text("System"), column("Geräte", Unit.NUMBER), column("Kerne", Unit.DECIMAL), column("Bilder je Sekunde", Unit.DECIMAL), column("Ruckelt", Unit.PERCENT));
    }
}
