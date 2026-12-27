package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.COUNTED;
import static de.leitstellelive.insights.Sheet.alliance;
import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.slot;
import static de.leitstellelive.insights.Sheet.stamp;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.chat.ChatService;
import de.leitstellelive.insights.Report.Kind;
import de.leitstellelive.insights.Report.Trend;
import de.leitstellelive.insights.Report.Unit;

/** Verbünde, ihre Mitglieder und was sie zusammen machen. */
final class AllianceSheet {

    private static final String SHARED = "FROM missions m WHERE m.alliance_id IS NOT NULL AND " + COUNTED;

    private AllianceSheet() {
    }

    static void fill(Sheet s) {
        s.now("Verbünde", "SELECT count(*) FROM alliances")
                .now("Spieler in Verbünden", Unit.PERCENT, "SELECT 100.0 * count(m.user_id) / nullif(count(*), 0) FROM users u LEFT JOIN alliance_members m ON m.user_id = u.id WHERE NOT u.social", null)
                .now("Mitglieder im Schnitt", Unit.DECIMAL, "SELECT 1.0 * (SELECT count(*) FROM alliance_members) / nullif((SELECT count(*) FROM alliances), 0)", null)
                .now("Auf Discord gespiegelt", "SELECT count(*) FROM discord_alliances")
                .figure("Neue Verbünde", "SELECT count(*) FROM alliances a WHERE " + within("a.created_at"))
                .figure("Beitritte", "SELECT count(*) FROM alliance_members a WHERE " + within("a.joined_at"))
                .figure("Geteilte Einsätze", "SELECT count(*) " + SHARED + " AND " + within("m.created_at"))
                .figure("Verbandsevents", "SELECT count(*) FROM alliance_events e WHERE " + within("e.started_at"))
                .kept(ChatService.KEEP_DAYS, "Nachrichten im Verbundchat", Trend.GOOD, "SELECT count(*) FROM chat_messages c WHERE c.alliance_id IS NOT NULL AND " + within("c.created_at"));
        s.amounts("Geteilte Einsätze", null, "SELECT " + slot("m.created_at") + ", count(*) " + SHARED + " AND " + within("m.created_at") + " GROUP BY 1", "Einsätze");
        s.amounts("Beitritte", "Nur Mitglieder, die noch dabei sind", "SELECT " + slot("a.joined_at") + ", count(*) FROM alliance_members a WHERE " + within("a.joined_at") + " GROUP BY 1", "Beitritte");
        s.over("Verbundskassen", "Was in die Kassen floss und was sie ausgaben", Kind.LINE, Unit.CREDITS, 0.0, "SELECT " + slot("t.created_at") + ", coalesce(sum(t.amount) FILTER (WHERE t.amount > 0), 0), "
                + "-coalesce(sum(t.amount) FILTER (WHERE t.amount < 0), 0) FROM alliance_transactions t WHERE " + within("t.created_at") + " GROUP BY 1", "Einzahlungen", "Ausgaben");
        s.spread("Größe der Verbünde", "Verbünde nach Zahl der Mitglieder", """
                SELECT name, count(x.n) FROM (VALUES (1, '1', 1, 1), (2, '2–4', 2, 4), (3, '5–9', 5, 9), (4, '10–24', 10, 24), (5, '25–49', 25, 49), (6, 'ab 50', 50, 1000000)) c(i, name, low, high)
                LEFT JOIN (SELECT count(*) AS n FROM alliance_members GROUP BY alliance_id) x ON x.n BETWEEN low AND high GROUP BY i, name ORDER BY i""");
        s.table("Alle Verbünde", "Einsätze, Beitritte und Nachrichten im gewählten Zeitraum", "SELECT a.id, a.name, (SELECT count(*) FROM alliance_members m WHERE m.alliance_id = a.id), "
                        + "(SELECT count(*) FROM alliance_members m JOIN users u ON u.id = m.user_id WHERE m.alliance_id = a.id AND u.last_seen > now() - interval '7 days'), "
                        + "(SELECT count(*) " + SHARED + " AND m.alliance_id = a.id AND m.state = 'DONE' AND " + within("m.finished_at") + "), "
                        + "(SELECT count(*) FROM chat_messages c WHERE c.alliance_id = a.id AND " + within("c.created_at") + "), a.treasury, a.tax_percent, a.created_at "
                        + "FROM alliances a ORDER BY 5 DESC, 3 DESC LIMIT 200",
                alliance("Verbund"), column("Mitglieder", Unit.NUMBER), column("Davon aktiv, 7 Tage", Unit.NUMBER), column("Geteilte Einsätze", Unit.NUMBER), column("Nachrichten", Unit.NUMBER),
                column("Kasse", Unit.CREDITS), column("Abgabe", Unit.PERCENT), stamp("Gegründet"));
        s.table("Schlafende Verbünde", "Seit 14 Tagen war kein Mitglied mehr da", "SELECT a.id, a.name, count(m.user_id), a.treasury, max(u.last_seen) FROM alliances a LEFT JOIN alliance_members m ON m.alliance_id = a.id "
                        + "LEFT JOIN users u ON u.id = m.user_id GROUP BY a.id HAVING coalesce(max(u.last_seen), 'epoch') < now() - interval '14 days' ORDER BY 5 NULLS FIRST LIMIT 50",
                alliance("Verbund"), column("Mitglieder", Unit.NUMBER), column("Kasse", Unit.CREDITS), stamp("Zuletzt jemand da"));
    }
}
