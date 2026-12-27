package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.organization;
import static de.leitstellelive.insights.Sheet.player;
import static de.leitstellelive.insights.Sheet.slot;
import static de.leitstellelive.insights.Sheet.text;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.insights.Report.Trend;
import de.leitstellelive.insights.Report.Unit;

/** Einsatzkräfte, Lehrgänge und Werbeaktionen. */
final class StaffSheet {

    private static final String PEOPLE = "FROM personnel p JOIN users u ON u.id = p.user_id WHERE NOT u.social";

    private StaffSheet() {
    }

    static void fill(Sheet s) {
        s.now("Einsatzkräfte", "SELECT count(*) " + PEOPLE)
                .now("Mit Lehrgang", Unit.PERCENT, "SELECT 100.0 * count(*) FILTER (WHERE jsonb_array_length(p.trainings_json) > 0) / nullif(count(*), 0) " + PEOPLE, null)
                .now("Gerade im Lehrgang", "SELECT count(*) " + PEOPLE + " AND p.course_id IS NOT NULL")
                .now("Laufende und geplante Lehrgänge", "SELECT count(*) FROM courses")
                .now("Laufende Werbeaktionen", "SELECT count(*) FROM campaigns WHERE state = 'RUNNING'")
                .now("Disponenten", "SELECT count(*) FROM dispatchers")
                .figure("Neu eingestellt", "SELECT count(*) " + PEOPLE + " AND " + within("p.hired_at"))
                .figure("Ausgaben für Lehrgänge", Unit.CREDITS, Trend.NEUTRAL, "SELECT -coalesce(sum(t.amount), 0) FROM transactions t JOIN users u ON u.id = t.user_id WHERE NOT u.social AND t.ref_type = 'course' AND t.amount < 0 AND " + within("t.created_at"))
                .figure("Gehälter", Unit.CREDITS, Trend.NEUTRAL, "SELECT -coalesce(sum(t.amount), 0) FROM transactions t JOIN users u ON u.id = t.user_id WHERE NOT u.social AND t.ref_type = 'salary' AND " + within("t.created_at"));
        s.amounts("Neu eingestellt", "Nur Einsatzkräfte, die noch dabei sind", "SELECT " + slot("p.hired_at") + ", count(*) " + PEOPLE + " AND " + within("p.hired_at") + " GROUP BY 1", "Einsatzkräfte");
        s.rank("Einsatzkräfte nach Organisation", null, Unit.NUMBER, "SELECT t.org, count(*) FROM personnel p JOIN buildings b ON b.id = p.building_id JOIN building_types t ON t.id = b.type_id JOIN users u ON u.id = p.user_id "
                + "WHERE NOT u.social GROUP BY 1 ORDER BY 2 DESC", Names::organization);
        s.spread("Erfahrung", "Einsatzkräfte nach Zahl ihrer Einsätze", """
                SELECT c.name, count(p.id) FROM (VALUES (1, 'keiner', 0, 0), (2, '1–9', 1, 9), (3, '10–49', 10, 49), (4, '50–199', 50, 199), (5, 'ab 200', 200, 100000000)) c(i, name, low, high)
                LEFT JOIN (SELECT p.id, p.missions FROM personnel p JOIN users u ON u.id = p.user_id WHERE NOT u.social) p ON p.missions BETWEEN low AND high GROUP BY i, c.name ORDER BY i""");
        s.table("Lehrgänge", "Wie viele Einsatzkräfte einen Lehrgang haben und wie viele Kurse gerade offen sind", "SELECT t.name, t.org, (SELECT count(*) FROM personnel p WHERE p.trainings_json @> to_jsonb(t.key)), "
                        + "(SELECT count(*) FROM courses c WHERE c.training_id = t.id), t.cost, t.duration_minutes FROM trainings t WHERE t.active ORDER BY 3 DESC, 1",
                text("Lehrgang"), organization("Organisation"), column("Ausgebildete", Unit.NUMBER), column("Offene Kurse", Unit.NUMBER), column("Preis", Unit.CREDITS), column("Dauer", Unit.MINUTES));
        s.table("Meiste Einsatzkräfte", null, "SELECT u.id, u.name, count(*), count(*) FILTER (WHERE jsonb_array_length(p.trainings_json) > 0) " + PEOPLE + " GROUP BY u.id ORDER BY 3 DESC LIMIT 25",
                player("Spieler"), column("Einsatzkräfte", Unit.NUMBER), column("Mit Lehrgang", Unit.NUMBER));
    }
}
