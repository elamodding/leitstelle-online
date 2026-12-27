package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.player;
import static de.leitstellelive.insights.Sheet.slot;
import static de.leitstellelive.insights.Sheet.stamp;
import static de.leitstellelive.insights.Sheet.text;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.insights.Report.Kind;
import de.leitstellelive.insights.Report.Trend;
import de.leitstellelive.insights.Report.Unit;

/** Woher die Credits kommen, wohin sie gehen und wer sie hat. */
final class EconomySheet {

    private static final String BOOKED = "FROM transactions t JOIN users u ON u.id = t.user_id WHERE NOT u.social AND " + within("t.created_at");

    /** Art der Buchung. Fahrzeuge mit und ohne Lieferzeit zählen zusammen, das Startkapital trägt keine Art. */
    private static final String KIND = "CASE WHEN t.reason = 'Startkapital' THEN 'start' WHEN t.ref_type = 'vehicle-order' THEN 'vehicle' ELSE t.ref_type END";

    private EconomySheet() {
    }

    static void fill(Sheet s) {
        s.now("Credits im Umlauf", Unit.CREDITS, "SELECT sum(credits) FROM users WHERE NOT social", null)
                .now("Kontostand in der Mitte", Unit.CREDITS, "SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY credits) FROM users WHERE NOT social AND last_seen > now() - interval '30 days'", "aktive Spieler, 30 Tage")
                .now("In Verbundskassen", Unit.CREDITS, "SELECT sum(treasury) FROM alliances", null)
                .now("Offene Bankkredite", Unit.CREDITS, "SELECT coalesce(sum(remaining), 0) FROM bank_credits WHERE paid_at IS NULL", null)
                .figure("Einnahmen", Unit.CREDITS, Trend.NEUTRAL, "SELECT coalesce(sum(t.amount), 0) " + BOOKED + " AND t.amount > 0")
                .figure("Ausgaben", Unit.CREDITS, Trend.NEUTRAL, "SELECT -coalesce(sum(t.amount), 0) " + BOOKED + " AND t.amount < 0")
                .figure("Mehr Credits im Spiel", Unit.CREDITS, Trend.NEUTRAL, "SELECT coalesce(sum(t.amount), 0) " + BOOKED)
                .figure("Buchungen", Unit.NUMBER, Trend.NEUTRAL, "SELECT count(*) " + BOOKED)
                .figure("Einnahmen je verdienendem Spieler", Unit.CREDITS, Trend.NEUTRAL, "SELECT sum(t.amount) / nullif(count(DISTINCT t.user_id), 0) " + BOOKED + " AND t.amount > 0 AND t.ref_type IN ('mission', 'person')");
        s.over("Einnahmen und Ausgaben", null, Kind.LINE, Unit.CREDITS, 0.0, "SELECT " + slot("t.created_at") + ", coalesce(sum(t.amount) FILTER (WHERE t.amount > 0), 0), "
                + "-coalesce(sum(t.amount) FILTER (WHERE t.amount < 0), 0) " + BOOKED + " GROUP BY 1", "Einnahmen", "Ausgaben");
        s.over("Credits im Umlauf", "Alle Konten zusammen", Kind.LINE, Unit.CREDITS, null, "SELECT " + slot("at") + ", avg(credits_total) FROM stats_samples WHERE " + within("at") + " GROUP BY 1", "Credits");
        s.parts("Woher Einnahmen kommen", null, Unit.CREDITS, 5, "SELECT " + slot("t.created_at") + ", " + KIND + ", sum(t.amount) " + BOOKED + " AND t.amount > 0 GROUP BY 1, 2", Names::money);
        s.parts("Wohin Ausgaben gehen", null, Unit.CREDITS, 5, "SELECT " + slot("t.created_at") + ", " + KIND + ", -sum(t.amount) " + BOOKED + " AND t.amount < 0 GROUP BY 1, 2", Names::money);
        s.spread("Kontostände", "Spieler nach ihrem Kontostand", """
                SELECT c.name, count(u.id) FROM (VALUES (1, 'unter 0', -9e18, 0), (2, 'bis 10.000', 0, 10000), (3, 'bis 50.000', 10000, 50000), (4, 'bis 250.000', 50000, 250000),
                    (5, 'bis 1 Mio.', 250000, 1000000), (6, 'bis 5 Mio.', 1000000, 5000000), (7, 'bis 25 Mio.', 5000000, 25000000), (8, 'darüber', 25000000, 9e18)) c(i, name, low, high)
                LEFT JOIN users u ON NOT u.social AND u.credits >= low AND u.credits < high GROUP BY i, c.name ORDER BY i""");
        s.table("Alle Quellen und Ausgaben", null, "SELECT kind, sum(income), sum(expense), sum(n) FROM (SELECT " + KIND + " AS kind, coalesce(sum(t.amount) FILTER (WHERE t.amount > 0), 0) AS income, "
                        + "-coalesce(sum(t.amount) FILTER (WHERE t.amount < 0), 0) AS expense, count(*) AS n " + BOOKED + " GROUP BY 1) x GROUP BY kind ORDER BY greatest(sum(income), sum(expense)) DESC",
                new Report.Column("Art", "MONEY"), column("Einnahmen", Unit.CREDITS), column("Ausgaben", Unit.CREDITS), column("Buchungen", Unit.NUMBER));
        s.table("Höchste Kontostände", null, "SELECT u.id, u.name, u.credits, u.rank_points, u.last_seen FROM users u WHERE NOT u.social ORDER BY u.credits DESC LIMIT 25",
                player("Spieler"), column("Credits", Unit.CREDITS), column("Rangpunkte", Unit.NUMBER), stamp("Zuletzt gesehen"));
        s.table("Meiste Einnahmen", "Aus Einsätzen, Transporten und Versorgung im Zeitraum", "SELECT u.id, u.name, sum(t.amount), count(*), count(DISTINCT date_trunc('hour', t.created_at)), "
                        + "sum(t.amount) / count(DISTINCT date_trunc('hour', t.created_at)) " + BOOKED + " AND t.amount > 0 AND t.ref_type IN ('mission', 'person') GROUP BY u.id ORDER BY 3 DESC LIMIT 25",
                player("Spieler"), column("Einnahmen", Unit.CREDITS), column("Buchungen", Unit.NUMBER), column("Stunden mit Einnahmen", Unit.NUMBER), column("Credits je Stunde", Unit.CREDITS));
        s.table("Größte Buchungen", "Ohne das Startkapital", "SELECT u.id, u.name, t.reason, t.amount, t.created_at " + BOOKED + " AND t.reason <> 'Startkapital' ORDER BY abs(t.amount) DESC LIMIT 25",
                player("Spieler"), text("Grund"), column("Betrag", Unit.CREDITS), stamp("Zeitpunkt"));
        s.table("Offene Bankkredite", null, "SELECT u.id, u.name, c.amount, c.remaining, c.arrears, c.taken_at, c.next_at FROM bank_credits c JOIN users u ON u.id = c.user_id WHERE c.paid_at IS NULL "
                        + "ORDER BY c.remaining DESC LIMIT 50", player("Spieler"), column("Kredit", Unit.CREDITS), column("Noch offen", Unit.CREDITS), column("Rückstand", Unit.CREDITS), stamp("Aufgenommen"), stamp("Nächste Rate"));
    }
}
