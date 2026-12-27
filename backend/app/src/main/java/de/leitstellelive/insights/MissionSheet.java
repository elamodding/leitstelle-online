package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.COUNTED;
import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.organization;
import static de.leitstellelive.insights.Sheet.slot;
import static de.leitstellelive.insights.Sheet.text;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.insights.Report.Kind;
import de.leitstellelive.insights.Report.Trend;
import de.leitstellelive.insights.Report.Unit;

/** Was im Einsatzgeschehen passiert: Menge, Erfolg, Zeiten, Patienten. */
final class MissionSheet {

    private static final String CREATED = "FROM missions m WHERE " + COUNTED + " AND " + within("m.created_at");
    private static final String FINISHED = "FROM missions m WHERE " + COUNTED + " AND m.state <> 'OPEN' AND " + within("m.finished_at");
    private static final String DONE = "FROM missions m WHERE " + COUNTED + " AND m.state = 'DONE' AND " + within("m.finished_at");

    private MissionSheet() {
    }

    static void fill(Sheet s) {
        s.now("Gerade offen", "SELECT count(*) FROM missions m WHERE m.state = 'OPEN' AND " + COUNTED)
                .figure("Neue Einsätze", "SELECT count(*) " + CREATED)
                .figure("Abgeschlossen", "SELECT count(*) " + DONE)
                .figure("Davon geschafft", Unit.PERCENT, Trend.GOOD, "SELECT 100.0 * count(*) FILTER (WHERE m.state = 'DONE') / nullif(count(*), 0) " + FINISHED)
                .figure("Bis zum ersten Fahrzeug", Unit.SECONDS, Trend.BAD, "SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM m.first_arrival_at - m.created_at)) "
                        + DONE + " AND m.first_arrival_at IS NOT NULL")
                .figure("Bis zum Abschluss", Unit.SECONDS, Trend.NEUTRAL, "SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM m.finished_at - m.created_at)) " + DONE)
                .figure("Alarmierte Fahrzeuge", "SELECT count(*) FROM mission_vehicles v JOIN missions m ON m.id = v.mission_id WHERE " + COUNTED + " AND " + within("v.alarmed_at"))
                .figure("Großlagen", "SELECT count(*) " + CREATED + " AND m.major")
                .figure("Im Verbund geteilt", Unit.PERCENT, Trend.GOOD, "SELECT 100.0 * count(*) FILTER (WHERE m.alliance_id IS NOT NULL) / nullif(count(*), 0) " + CREATED)
                .figure("Von Disponenten bearbeitet", Unit.PERCENT, Trend.NEUTRAL, "SELECT 100.0 * count(*) FILTER (WHERE m.dispatched_at IS NOT NULL) / nullif(count(*), 0) " + DONE)
                .figure("Notrufe richtig eingeordnet", Unit.PERCENT, Trend.GOOD, "SELECT 100.0 * count(*) FILTER (WHERE m.call_correct) / nullif(count(*) FILTER (WHERE m.call_correct IS NOT NULL), 0) " + CREATED)
                .figure("Vergütung je Einsatz", Unit.CREDITS, Trend.NEUTRAL, "SELECT avg(m.credits) " + DONE);
        s.over("Einsätze", "Nach dem Zeitpunkt, zu dem sie entstanden oder endeten", Kind.LINE, Unit.NUMBER, 0.0, "SELECT at, sum(a), sum(b), sum(c) FROM (SELECT "
                        + slot("m.created_at") + " AS at, 1 AS a, 0 AS b, 0 AS c " + CREATED + " UNION ALL SELECT " + slot("m.finished_at")
                        + ", 0, CASE WHEN m.state = 'DONE' THEN 1 ELSE 0 END, CASE WHEN m.state = 'EXPIRED' THEN 1 ELSE 0 END " + FINISHED + ") x GROUP BY at",
                "entstanden", "abgeschlossen", "verfallen");
        s.parts("Abgeschlossen nach Organisation", null, Unit.NUMBER, 5, "SELECT " + slot("m.finished_at") + ", m.org, count(*) " + DONE + " GROUP BY 1, 2", Names::organization);
        s.over("Zeit bis zum ersten Fahrzeug", "Mitte aller Einsätze, die Hälfte war schneller", Kind.LINE, Unit.SECONDS, null, "SELECT " + slot("m.finished_at")
                + ", percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM m.first_arrival_at - m.created_at)) " + DONE + " AND m.first_arrival_at IS NOT NULL GROUP BY 1", "Zeit");
        s.over("Offene Einsätze", "Durchschnitt, gemessen alle fünf Minuten", Kind.LINE, Unit.DECIMAL, null,
                "SELECT " + slot("at") + ", avg(open_missions) FROM stats_samples WHERE " + within("at") + " GROUP BY 1", "offen");
        s.grid("Wann Einsätze entstehen", "Neue Einsätze nach Wochentag und Uhrzeit", Unit.NUMBER, "SELECT extract(isodow FROM m.created_at AT TIME ZONE 'Europe/Berlin'), "
                + "extract(hour FROM m.created_at AT TIME ZONE 'Europe/Berlin'), count(*) " + CREATED + " GROUP BY 1, 2");
        s.rank("Woher die Einsätze kommen", null, "SELECT CASE WHEN m.global THEN 'globale Großschadenslage' WHEN m.special = 'ADMIN' THEN 'vom Team erstellt' WHEN m.special = 'EVENT' THEN 'Event' "
                + "WHEN m.special = 'ALLIANCE_EVENT' THEN 'Verbandsevent' WHEN m.special = 'CHECKPOINT' THEN 'Kontrollstelle' WHEN m.major THEN 'Großlage' WHEN m.guard THEN 'Absicherung' "
                + "WHEN m.call_state IS NOT NULL THEN 'Notruf' ELSE 'gewöhnlich' END, count(*) " + CREATED + " GROUP BY 1 ORDER BY 2 DESC");
        s.rank("Patienten und Gefangene", "Aus Einsätzen, die im Zeitraum entstanden sind", "SELECT CASE WHEN p.kind = 'PRISONER' THEN 'Gefangene' WHEN p.needs_transport THEN 'Patienten mit Transport' "
                + "ELSE 'Patienten, vor Ort versorgt' END, count(*) FROM mission_persons p JOIN missions m ON m.id = p.mission_id WHERE " + COUNTED + " AND " + within("m.created_at") + " GROUP BY 1 ORDER BY 2 DESC");
        s.table("Einsätze nach Organisation", null, "SELECT m.org, count(*), 100.0 * count(*) FILTER (WHERE m.state = 'DONE') / count(*), "
                        + "percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM m.first_arrival_at - m.created_at)) FILTER (WHERE m.first_arrival_at IS NOT NULL), "
                        + "avg(m.credits) FILTER (WHERE m.state = 'DONE') " + FINISHED + " GROUP BY m.org ORDER BY 2 DESC",
                organization("Organisation"), column("Beendet", Unit.NUMBER), column("Geschafft", Unit.PERCENT), column("Erstes Fahrzeug nach", Unit.SECONDS), column("Vergütung", Unit.CREDITS));
        s.table("Häufigste Einsätze", null, "SELECT m.keyword, m.org, count(*), 100.0 * count(*) FILTER (WHERE m.state = 'DONE') / count(*), avg(m.credits) "
                        + FINISHED + " GROUP BY m.keyword, m.org ORDER BY 3 DESC, 1 LIMIT 50",
                text("Einsatz"), organization("Organisation"), column("Beendet", Unit.NUMBER), column("Geschafft", Unit.PERCENT), column("Vergütung", Unit.CREDITS));
        s.table("Bleiben am häufigsten liegen", "Einsätze, die im Zeitraum mindestens fünfmal endeten, nach Anteil der verfallenen", "SELECT m.keyword, m.org, count(*), "
                        + "100.0 * count(*) FILTER (WHERE m.state = 'EXPIRED') / count(*) " + FINISHED + " GROUP BY m.keyword, m.org HAVING count(*) >= 5 "
                        + "AND count(*) FILTER (WHERE m.state = 'EXPIRED') > 0 ORDER BY 4 DESC, 3 DESC LIMIT 25",
                text("Einsatz"), organization("Organisation"), column("Beendet", Unit.NUMBER), column("Verfallen", Unit.PERCENT));
    }
}
