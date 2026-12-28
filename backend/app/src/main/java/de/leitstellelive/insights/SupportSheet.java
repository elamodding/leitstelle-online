package de.leitstellelive.insights;

import static de.leitstellelive.insights.Sheet.column;
import static de.leitstellelive.insights.Sheet.player;
import static de.leitstellelive.insights.Sheet.slot;
import static de.leitstellelive.insights.Sheet.stamp;
import static de.leitstellelive.insights.Sheet.text;
import static de.leitstellelive.insights.Sheet.within;

import de.leitstellelive.insights.Report.Trend;
import de.leitstellelive.insights.Report.Unit;
import de.leitstellelive.users.LoginLog;

/** Tickets, Meldungen, Strafen und die Arbeit des Teams. */
final class SupportSheet {

    private static final String TICKETS = "FROM tickets t WHERE " + within("t.created_at");
    /** Dauer von der Eröffnung bis zur ersten Antwort eines Menschen aus dem Team. */
    private static final String FIRST = "(SELECT extract(epoch FROM min(m.created_at) - t.created_at) FROM ticket_messages m WHERE m.ticket_id = t.id AND m.kind = 'STAFF')";

    private SupportSheet() {
    }

    static void fill(Sheet s) {
        s.now("Offene Tickets", "SELECT count(*) FROM tickets WHERE state <> 'DONE'")
                .now("Davon ohne Bearbeiter", "SELECT count(*) FROM tickets WHERE state <> 'DONE' AND assignee_id IS NULL")
                .now("Davon warten auf den Spieler", "SELECT count(*) FROM tickets WHERE state = 'WAITING'")
                .now("Ältestes offenes Ticket", Unit.SECONDS, "SELECT extract(epoch FROM now() - min(created_at)) FROM tickets WHERE state <> 'DONE'", null)
                .figure("Neue Tickets", Unit.NUMBER, Trend.NEUTRAL, "SELECT count(*) " + TICKETS)
                .figure("Erste Antwort des Teams", Unit.SECONDS, Trend.BAD, "SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY " + FIRST + ") " + TICKETS)
                .figure("Bis zur Erledigung", Unit.SECONDS, Trend.BAD, "SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM t.closed_at - t.created_at)) " + TICKETS + " AND t.state = 'DONE'")
                .figure("Bewertung der Spieler (1 bis 5)", Unit.DECIMAL, Trend.GOOD, "SELECT avg(t.rating) FROM tickets t WHERE " + within("t.rated_at"))
                .figure("Nur von der KI beantwortet", Unit.PERCENT, Trend.GOOD, "SELECT 100.0 * count(*) FILTER (WHERE " + FIRST + " IS NULL AND EXISTS (SELECT 1 FROM ticket_messages m WHERE m.ticket_id = t.id "
                        + "AND m.kind = 'AI')) / nullif(count(*), 0) " + TICKETS + " AND t.state = 'DONE'")
                .figure("Gemeldete Nachrichten", Unit.NUMBER, Trend.BAD, "SELECT count(*) FROM chat_reports r WHERE " + within("r.created_at"))
                .figure("Verwarnungen", Unit.NUMBER, Trend.BAD, "SELECT count(*) FROM warnings w WHERE " + within("w.created_at"))
                .now("Gesperrt", "SELECT count(*) FROM users WHERE banned_until > now()")
                .now("Stumm", "SELECT count(*) FROM users WHERE muted_until > now()")
                .kept(LoginLog.KEEP_DAYS, "Fehlgeschlagene Anmeldungen", Trend.BAD, "SELECT count(*) FROM login_log l WHERE l.kind = 'FAILED' AND " + within("l.created_at"))
                .figure("Änderungen im Admin-Bereich", Unit.NUMBER, Trend.NEUTRAL, "SELECT count(*) FROM admin_audit_log a WHERE " + within("a.created_at"));
        s.amounts("Neue Tickets", null, "SELECT " + slot("t.created_at") + ", count(*) " + TICKETS + " GROUP BY 1", "Tickets");
        s.amounts("Meldungen und Verwarnungen", null, "SELECT at, sum(a), sum(b) FROM (SELECT " + slot("r.created_at") + " AS at, 1 AS a, 0 AS b FROM chat_reports r WHERE " + within("r.created_at")
                + " UNION ALL SELECT " + slot("w.created_at") + ", 0, 1 FROM warnings w WHERE " + within("w.created_at") + ") x GROUP BY at", "gemeldete Nachrichten", "Verwarnungen");
        s.amounts("Anmeldungen", null, "SELECT " + slot("l.created_at") + ", count(*) FILTER (WHERE l.kind IN ('LOGIN', 'REGISTER')), count(*) FILTER (WHERE l.kind = 'FAILED') FROM login_log l WHERE "
                + within("l.created_at") + " GROUP BY 1", "erfolgreich", "fehlgeschlagen");
        s.rank("Tickets nach Thema", null, Unit.NUMBER, "SELECT t.category, count(*) " + TICKETS + " GROUP BY 1 ORDER BY 2 DESC", Names::ticket);
        s.rank("Tickets nach Dringlichkeit", null, Unit.NUMBER, "SELECT t.priority, count(*) " + TICKETS + " GROUP BY 1 ORDER BY 2 DESC", Names::priority);
        s.rank("Häufigste Etiketten", null, Unit.NUMBER, "SELECT l, count(*) FROM tickets t, unnest(t.labels) l WHERE " + within("t.created_at") + " GROUP BY 1 ORDER BY 2 DESC LIMIT 15", l -> l);
        s.table("Wer im Team was macht", null, "SELECT u.id, u.name, (SELECT count(*) FROM admin_audit_log a WHERE a.admin_id = u.id AND " + within("a.created_at") + "), "
                        + "(SELECT count(*) FROM ticket_messages m WHERE m.author_id = u.id AND m.kind = 'STAFF' AND " + within("m.created_at") + "), "
                        + "(SELECT count(*) FROM tickets t WHERE t.assignee_id = u.id AND t.state <> 'DONE'), (SELECT count(*) FROM warnings w WHERE w.admin_id = u.id AND " + within("w.created_at") + "), u.last_seen "
                        + "FROM users u WHERE u.role <> 'PLAYER' ORDER BY 3 DESC",
                player("Teammitglied"), column("Änderungen", Unit.NUMBER), column("Antworten in Tickets", Unit.NUMBER), column("Offene eigene Tickets", Unit.NUMBER), column("Verwarnungen", Unit.NUMBER), stamp("Zuletzt gesehen"));
        s.table("Häufigste Änderungen", null, "SELECT a.action, count(*), max(a.created_at) FROM admin_audit_log a WHERE " + within("a.created_at") + " GROUP BY 1 ORDER BY 2 DESC LIMIT 30",
                text("Änderung"), column("Anzahl", Unit.NUMBER), stamp("Zuletzt"));
    }
}
