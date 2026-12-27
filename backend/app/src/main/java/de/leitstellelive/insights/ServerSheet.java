package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.slot;
import static de.leitstellelive.insights.Sheet.text;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.insights.Report.Kind;
import de.leitstellelive.insights.Report.Trend;
import de.leitstellelive.insights.Report.Unit;

/** Auslastung des Servers und Datenbestand über die Zeit. */
final class ServerSheet {

    private static final double GIB = 1024.0 * 1024 * 1024;

    private ServerSheet() {
    }

    static void fill(Sheet s) {
        s.figure("Anfragen", Unit.NUMBER, Trend.NEUTRAL, "SELECT sum(requests) FROM stats_samples WHERE " + within("at"))
                .figure("Fehlerquote", Unit.PERCENT, Trend.BAD, "SELECT 100.0 * sum(errors) / nullif(sum(requests), 0) FROM stats_samples WHERE " + within("at"))
                .figure("Antwortzeit im Schnitt", Unit.MILLIS, Trend.BAD, "SELECT 1.0 * sum(millis) / nullif(sum(requests), 0) FROM stats_samples WHERE " + within("at"))
                .figure("Prozessor im Schnitt", Unit.PERCENT, Trend.BAD, "SELECT avg(cpu_percent) FROM server_samples WHERE " + within("at"))
                .now("Datenbank", Unit.GIGABYTES, "SELECT pg_database_size(current_database()) / " + GIB, null)
                .now("Festplatte belegt", Unit.PERCENT, "SELECT 100.0 * disk_used / nullif(disk_total, 0) FROM server_samples ORDER BY at DESC LIMIT 1", null)
                .now("Wartende Aufgaben", "SELECT count(*) FROM jobs")
                .now("Aufgaben mit Fehler", "SELECT count(*) FROM jobs WHERE last_error IS NOT NULL")
                .now("Ältester Eintrag im Einsatzarchiv", Unit.SECONDS, "SELECT extract(epoch FROM now() - min(created_at)) FROM missions", null);
        s.over("Anfragen", "Anfragen an den Spielserver", Kind.BARS, Unit.NUMBER, null, "SELECT " + slot("at") + ", sum(requests) FROM stats_samples WHERE requests IS NOT NULL AND " + within("at") + " GROUP BY 1", "Anfragen");
        s.over("Antwortzeit", "Im Schnitt über alle Anfragen", Kind.LINE, Unit.MILLIS, null, "SELECT " + slot("at") + ", 1.0 * sum(millis) / nullif(sum(requests), 0) FROM stats_samples WHERE " + within("at") + " GROUP BY 1", "Antwortzeit");
        s.over("Fehlerquote", "Anteil der Anfragen, an denen der Server scheiterte", Kind.LINE, Unit.PERCENT, null, "SELECT " + slot("at") + ", 100.0 * sum(errors) / nullif(sum(requests), 0) FROM stats_samples WHERE " + within("at") + " GROUP BY 1", "Fehler");
        s.over("Prozessor", null, Kind.LINE, Unit.PERCENT, null, "SELECT " + slot("at") + ", avg(cpu_percent), max(cpu_percent) FROM server_samples WHERE " + within("at") + " GROUP BY 1", "Durchschnitt", "Höchstwert");
        s.over("Arbeitsspeicher", null, Kind.LINE, Unit.GIGABYTES, null, "SELECT " + slot("at") + ", avg(memory_used) / " + GIB + ", avg(heap_used) / " + GIB + " FROM server_samples WHERE " + within("at") + " GROUP BY 1",
                "ganzer Server", "Spiel");
        s.over("Datenbank", "Größe auf der Festplatte", Kind.LINE, Unit.GIGABYTES, null, "SELECT " + slot("at") + ", max(database) / " + GIB + " FROM server_samples WHERE " + within("at") + " GROUP BY 1", "Größe");
        s.rank("Wartende Aufgaben", null, Unit.NUMBER, "SELECT type, count(*) FROM jobs GROUP BY 1 ORDER BY 2 DESC LIMIT 25", java.util.function.UnaryOperator.identity());
        s.table("Größte Tabellen", "Einschließlich ihrer Verzeichnisse", "SELECT relname, n_live_tup, pg_total_relation_size(relid) / " + GIB + " FROM pg_stat_user_tables ORDER BY 3 DESC LIMIT 30",
                text("Tabelle"), column("Zeilen", Unit.NUMBER), column("Größe", Unit.GIGABYTES));
    }
}
