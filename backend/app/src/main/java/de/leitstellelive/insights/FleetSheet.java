package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.organization;
import static de.leitstellelive.insights.Sheet.player;
import static de.leitstellelive.insights.Sheet.slot;
import static de.leitstellelive.insights.Sheet.stamp;
import static de.leitstellelive.insights.Sheet.text;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.insights.Report.Unit;

/** Gebäude, Fahrzeuge und Ausrüstung aller Spieler. */
final class FleetSheet {

    private static final String BUILDINGS = "FROM buildings b JOIN building_types t ON t.id = b.type_id WHERE NOT EXISTS (SELECT 1 FROM users s WHERE s.id = b.user_id AND s.social)";
    private static final String VEHICLES = "FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN users u ON u.id = v.user_id WHERE NOT u.social";

    private FleetSheet() {
    }

    static void fill(Sheet s) {
        s.now("Gebäude", "SELECT count(*) " + BUILDINGS)
                .now("Fahrzeuge", "SELECT count(*) " + VEHICLES)
                .now("Anhänger und Behälter", "SELECT count(*) FROM equipment e JOIN users u ON u.id = e.user_id WHERE NOT u.social")
                .now("Fahrzeuge je Spieler", Unit.DECIMAL, "SELECT 1.0 * count(*) / nullif(count(DISTINCT v.user_id), 0) " + VEHICLES, "von Spielern mit Fahrzeug")
                .figure("Neue Gebäude", "SELECT count(*) " + BUILDINGS + " AND " + within("b.created_at"))
                .figure("Neue Fahrzeuge", "SELECT count(*) " + VEHICLES + " AND " + within("v.bought_at"))
                .now("Laufende Bauarbeiten", "SELECT count(*) FROM constructions")
                .now("Laufende Umrüstungen", "SELECT count(*) FROM refits")
                .now("Gerade unterwegs oder im Einsatz", Unit.PERCENT, "SELECT 100.0 * count(*) FILTER (WHERE v.status IN (3, 4, 7, 8)) / nullif(count(*), 0) " + VEHICLES, null)
                .now("Außer Dienst", Unit.PERCENT, "SELECT 100.0 * count(*) FILTER (WHERE v.out_of_service OR v.status = 6) / nullif(count(*), 0) " + VEHICLES, null);
        s.amounts("Neue Fahrzeuge", "Nur Fahrzeuge, die es noch gibt", "SELECT " + slot("v.bought_at") + ", count(*) " + VEHICLES + " AND " + within("v.bought_at") + " GROUP BY 1", "Fahrzeuge");
        s.amounts("Neue Gebäude", "Nur Gebäude, die es noch gibt", "SELECT " + slot("b.created_at") + ", count(*) " + BUILDINGS + " AND " + within("b.created_at") + " GROUP BY 1", "Gebäude");
        s.rank("Fahrzeuge nach Organisation", null, Unit.NUMBER, "SELECT t.org, count(*) " + VEHICLES + " GROUP BY 1 ORDER BY 2 DESC", Names::organization);
        s.rank("Gebäude nach Organisation", null, Unit.NUMBER, "SELECT t.org, count(*) " + BUILDINGS + " GROUP BY 1 ORDER BY 2 DESC", Names::organization);
        s.rank("Fahrzeuge nach Status", "Funkmeldestatus gerade jetzt", """
                SELECT CASE v.status WHEN 1 THEN '1: frei über Funk' WHEN 2 THEN '2: auf der Wache' WHEN 3 THEN '3: Einsatz übernommen' WHEN 4 THEN '4: am Einsatzort'
                    WHEN 5 THEN '5: Sprechwunsch' WHEN 6 THEN '6: nicht einsatzbereit' WHEN 7 THEN '7: Patient aufgenommen' WHEN 8 THEN '8: am Transportziel'
                    ELSE v.status::text END, count(*)\s""" + VEHICLES + " GROUP BY v.status ORDER BY v.status");
        s.spread("Wie groß Spieler sind", "Spieler nach Zahl ihrer Gebäude", """
                SELECT name, count(x.n) FROM (VALUES (1, 'keins', 0, 0), (2, '1', 1, 1), (3, '2–4', 2, 4), (4, '5–9', 5, 9), (5, '10–24', 10, 24), (6, '25–49', 25, 49),
                    (7, '50–99', 50, 99), (8, 'ab 100', 100, 1000000)) c(i, name, low, high)
                LEFT JOIN (SELECT (SELECT count(*) FROM buildings b WHERE b.user_id = u.id) AS n FROM users u WHERE NOT u.social) x ON x.n BETWEEN low AND high
                GROUP BY i, name ORDER BY i""");
        s.table("Gebäudearten", null, "SELECT t.name, t.org, count(*), count(DISTINCT b.user_id), avg(b.level), count(*) FILTER (WHERE " + within("b.created_at") + "), "
                        + "avg(jsonb_array_length(CASE jsonb_typeof(b.extensions_json) WHEN 'array' THEN b.extensions_json ELSE '[]' END)) "
                        + BUILDINGS + " GROUP BY t.id ORDER BY 3 DESC LIMIT 60",
                text("Gebäude"), organization("Organisation"), column("Anzahl", Unit.NUMBER), column("Spieler", Unit.NUMBER), column("Ausbaustufe im Schnitt", Unit.DECIMAL),
                column("Neu im Zeitraum", Unit.NUMBER), column("Erweiterungen im Schnitt", Unit.DECIMAL));
        s.table("Fahrzeugarten", "Alarmierungen zählen im gewählten Zeitraum", "SELECT t.short_name, t.org, count(*), count(DISTINCT v.user_id), count(*) FILTER (WHERE " + within("v.bought_at") + "), "
                        + "coalesce(max(a.n), 0), 1.0 * coalesce(max(a.n), 0) / count(*) FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id JOIN users u ON u.id = v.user_id "
                        + "LEFT JOIN (SELECT f.type_id, count(*) AS n FROM mission_vehicles mv JOIN vehicles f ON f.id = mv.vehicle_id JOIN users w ON w.id = f.user_id WHERE NOT w.social AND " + within("mv.alarmed_at")
                        + " GROUP BY 1) a ON a.type_id = t.id WHERE NOT u.social GROUP BY t.id ORDER BY 3 DESC LIMIT 100",
                text("Fahrzeug"), organization("Organisation"), column("Anzahl", Unit.NUMBER), column("Spieler", Unit.NUMBER), column("Neu im Zeitraum", Unit.NUMBER),
                column("Alarmierungen", Unit.NUMBER), column("Alarmierungen je Fahrzeug", Unit.DECIMAL));
        s.table("Kauft niemand", "Aktive Fahrzeugarten, die kein Spieler besitzt", "SELECT t.name, t.org, t.cost FROM vehicle_types t WHERE t.active AND NOT EXISTS (SELECT 1 FROM vehicles v "
                + "WHERE v.type_id = t.id) ORDER BY t.org, t.name", text("Fahrzeug"), organization("Organisation"), column("Preis", Unit.CREDITS));
        s.table("Beliebte Erweiterungen", null, "SELECT (SELECT e ->> 'name' FROM jsonb_array_elements(t.extensions_json) e WHERE e ->> 'key' = x.key LIMIT 1), t.name, count(*) "
                        + "FROM buildings b JOIN building_types t ON t.id = b.type_id, LATERAL jsonb_array_elements_text(CASE jsonb_typeof(b.extensions_json) WHEN 'array' THEN b.extensions_json ELSE '[]' END) x(key) "
                        + "GROUP BY t.id, t.name, x.key ORDER BY 3 DESC LIMIT 50",
                text("Erweiterung"), text("Gebäude"), column("Anzahl", Unit.NUMBER));
        s.table("Größte Fuhrparks", null, "SELECT u.id, u.name, count(*), (SELECT count(*) FROM buildings b WHERE b.user_id = u.id), u.last_seen " + VEHICLES
                + " GROUP BY u.id ORDER BY 3 DESC LIMIT 25", player("Spieler"), column("Fahrzeuge", Unit.NUMBER), column("Gebäude", Unit.NUMBER), stamp("Zuletzt gesehen"));
    }
}
