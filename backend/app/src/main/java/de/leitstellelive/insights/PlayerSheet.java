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

/** Wie viele spielen, wie oft und wie lange, und wer dabei bleibt. */
final class PlayerSheet {

    private static final String NEW = "FROM users u WHERE NOT u.social AND ";
    /** Tage, an denen jemand gespielt hat, ohne Social-Media-Konten. */
    private static final String DAYS = "FROM player_days d JOIN users u ON u.id = d.user_id WHERE NOT u.social AND "
            + "d.day > (:since AT TIME ZONE 'Europe/Berlin')::date AND d.day <= (:until AT TIME ZONE 'Europe/Berlin')::date";

    private PlayerSheet() {
    }

    static void fill(Sheet s) {
        s.now("Spieler gesamt", "SELECT count(*) FROM users WHERE NOT social")
                .figure("Neue Spieler", "SELECT count(*) " + NEW + within("u.created_at"))
                .figure("Aktive Spieler", "SELECT count(DISTINCT d.user_id) " + DAYS)
                .figure("Aktive je Tag", Unit.DECIMAL, Trend.GOOD, "SELECT avg(n) FROM (SELECT count(*) AS n " + DAYS + " GROUP BY d.day) x")
                .figure("Spielzeit je aktivem Tag", Unit.MINUTES, Trend.GOOD, "SELECT avg(d.minutes) " + DAYS + " AND d.minutes > 0")
                .figure("Spielzeit zusammen", Unit.MINUTES, Trend.GOOD, "SELECT sum(d.minutes) " + DAYS)
                .figure("Höchststand online", Unit.NUMBER, Trend.GOOD, "SELECT max(online) FROM stats_samples WHERE " + within("at"))
                .figure("Am nächsten Tag wieder da", Unit.PERCENT, Trend.GOOD, back(1))
                .figure("Nach einer Woche noch da", Unit.PERCENT, Trend.GOOD, back(7));
        s.over("Spieler online", "Durchschnitt und Höchststand, gemessen alle fünf Minuten", Kind.LINE, Unit.DECIMAL, null,
                "SELECT " + slot("at") + ", avg(online), max(online) FROM stats_samples WHERE " + within("at") + " GROUP BY 1", "Durchschnitt", "Höchststand");
        s.amounts("Neue Spieler", null, "SELECT " + slot("u.created_at") + ", count(*) " + NEW + within("u.created_at") + " GROUP BY 1", "Neue Spieler");
        s.over("Spieler gesamt", "Konten, die es heute noch gibt", Kind.LINE, Unit.NUMBER, null, """
                WITH a AS (SELECT generate_series(date_trunc(:unit, :since AT TIME ZONE 'Europe/Berlin'), :until AT TIME ZONE 'Europe/Berlin', ('1 ' || :unit)::interval) AS at)
                SELECT a.at, (SELECT count(*) FROM users u WHERE NOT u.social AND u.created_at < least(:until, (a.at + ('1 ' || :unit)::interval) AT TIME ZONE 'Europe/Berlin')) FROM a""",
                "Spieler");
        if (s.period().bucket() != Period.Bucket.HOUR) {
            s.over("Aktive Spieler", "Verschiedene Spieler, die sich im Abschnitt mindestens einmal verbunden haben", Kind.BARS, Unit.NUMBER, 0.0,
                    "SELECT date_trunc(:unit, d.day::timestamp), count(DISTINCT d.user_id) " + DAYS + " GROUP BY 1", "Aktive Spieler");
            s.over("Spielzeit je aktivem Tag", "Minuten, die ein aktiver Spieler im Schnitt am Tag verbunden war", Kind.LINE, Unit.MINUTES, null,
                    "SELECT date_trunc(:unit, d.day::timestamp), avg(d.minutes) " + DAYS + " AND d.minutes > 0 GROUP BY 1", "Minuten");
        }
        s.grid("Wann gespielt wird", "Spieler online im Schnitt nach Wochentag und Uhrzeit", Unit.DECIMAL,
                "SELECT extract(isodow FROM at AT TIME ZONE 'Europe/Berlin'), extract(hour FROM at AT TIME ZONE 'Europe/Berlin'), avg(online) "
                        + "FROM stats_samples WHERE " + within("at") + " GROUP BY 1, 2");
        s.spread("Zuletzt aktiv", "Alle Konten danach, wann sie zuletzt verbunden waren", """
                SELECT CASE k WHEN 1 THEN 'heute' WHEN 2 THEN '7 Tage' WHEN 3 THEN '30 Tage' WHEN 4 THEN '90 Tage' WHEN 5 THEN 'länger' ELSE 'nie' END, count(x.k0)
                FROM generate_series(1, 6) k LEFT JOIN (SELECT CASE WHEN last_seen IS NULL THEN 6 WHEN last_seen > now() - interval '1 day' THEN 1
                    WHEN last_seen > now() - interval '7 days' THEN 2 WHEN last_seen > now() - interval '30 days' THEN 3
                    WHEN last_seen > now() - interval '90 days' THEN 4 ELSE 5 END AS k0 FROM users WHERE NOT social) x ON x.k0 = k GROUP BY k ORDER BY k""");
        s.rank("Spieler je Rang", null, """
                SELECT coalesce(r.name, 'ohne Rang'), count(*) FROM users u LEFT JOIN LATERAL (SELECT pr.name, pr.points FROM player_ranks pr
                    WHERE pr.points <= u.rank_points ORDER BY pr.points DESC LIMIT 1) r ON true
                WHERE NOT u.social GROUP BY r.name, r.points ORDER BY r.points NULLS FIRST LIMIT 60""");
        s.rank("Womit neue Spieler beginnen", "Organisation des ersten Gebäudes, neue Spieler im Zeitraum", Unit.NUMBER, """
                SELECT f.org, count(*) FROM users u JOIN LATERAL (SELECT t.org FROM buildings b JOIN building_types t ON t.id = b.type_id
                    WHERE b.user_id = u.id ORDER BY b.id LIMIT 1) f ON true
                WHERE NOT u.social AND u.created_at >= :since AND u.created_at < :until GROUP BY 1 ORDER BY 2 DESC""", Names::organization);
        s.rank("Wie neue Spieler anfangen", "Wie weit die neuen Spieler des Zeitraums gekommen sind", """
                SELECT name, n FROM (SELECT count(*) AS a, count(*) FILTER (WHERE EXISTS (SELECT 1 FROM buildings b WHERE b.user_id = u.id)) AS b,
                    count(*) FILTER (WHERE EXISTS (SELECT 1 FROM missions m WHERE m.user_id = u.id AND m.state = 'DONE')
                        OR EXISTS (SELECT 1 FROM archived_players a WHERE a.user_id = u.id AND a.finished > 0)) AS c,
                    count(*) FILTER (WHERE (SELECT count(*) FROM (SELECT 1 FROM missions m WHERE m.user_id = u.id AND m.state = 'DONE' LIMIT 10) z)
                        + coalesce((SELECT a.finished FROM archived_players a WHERE a.user_id = u.id), 0) >= 10) AS d,
                    count(*) FILTER (WHERE (SELECT count(*) FROM buildings b WHERE b.user_id = u.id) > 1) AS e,
                    count(*) FILTER (WHERE EXISTS (SELECT 1 FROM alliance_members b WHERE b.user_id = u.id)) AS f,
                    count(*) FILTER (WHERE EXISTS (SELECT 1 FROM discord_links b WHERE b.user_id = u.id)) AS g
                  FROM users u WHERE NOT u.social AND u.created_at >= :since AND u.created_at < :until) x,
                LATERAL (VALUES (1, 'registriert', a), (2, 'erste Wache gebaut', b), (3, 'ersten Einsatz abgeschlossen', c), (4, 'zehn Einsätze abgeschlossen', d),
                    (5, 'zweites Gebäude gebaut', e), (6, 'einem Verbund beigetreten', f), (7, 'Discord verknüpft', g)) v(i, name, n) ORDER BY i""");
        s.rank("Womit gespielt wird", "Anmeldungen im Zeitraum nach Gerät", """
                SELECT CASE WHEN user_agent ILIKE '%ipad%' THEN 'iPad' WHEN user_agent ILIKE '%iphone%' THEN 'iPhone' WHEN user_agent ILIKE '%android%' THEN 'Android'
                    WHEN user_agent ILIKE '%windows%' THEN 'Windows' WHEN user_agent ILIKE '%mac os%' THEN 'Mac oder iPad' WHEN user_agent ILIKE '%linux%' THEN 'Linux'
                    ELSE 'unbekannt' END, count(DISTINCT user_id) FROM login_log WHERE kind IN ('LOGIN', 'REGISTER') AND user_id IS NOT NULL
                    AND created_at >= :since AND created_at < :until GROUP BY 1 ORDER BY 2 DESC""");
        if (s.period().days() >= 14) {
            s.table("Wer dabei bleibt", "Neue Spieler je Woche und welcher Anteil danach an mindestens einem Tag wieder gespielt hat", """
                    SELECT to_char(date_trunc('week', u.created_at AT TIME ZONE 'Europe/Berlin'), 'DD.MM.YYYY'), count(*),
                """ + kept(1, 1) + ", " + kept(2, 7) + ", " + kept(8, 14) + ", " + kept(15, 30) + ", " + kept(31, 60) + """
                     FROM users u WHERE NOT u.social AND u.created_at >= :since AND u.created_at < :until
                    GROUP BY date_trunc('week', u.created_at AT TIME ZONE 'Europe/Berlin') ORDER BY date_trunc('week', u.created_at AT TIME ZONE 'Europe/Berlin') DESC""",
                    text("Woche ab"), column("Neue Spieler", Unit.NUMBER), column("Tag 1", Unit.PERCENT), column("Tag 2–7", Unit.PERCENT),
                    column("Tag 8–14", Unit.PERCENT), column("Tag 15–30", Unit.PERCENT), column("Tag 31–60", Unit.PERCENT));
        }
        s.table("Aktivste Spieler", "Nach Spielzeit im Zeitraum", "SELECT u.id, u.name, sum(d.minutes), count(*), max(u.last_seen), "
                        + "(SELECT count(*) FROM missions m WHERE m.user_id = u.id AND m.state = 'DONE' AND m.finished_at >= :since AND m.finished_at < :until), u.rank_points "
                        + DAYS + " GROUP BY u.id ORDER BY 3 DESC, 4 DESC LIMIT 25",
                player("Spieler"), column("Spielzeit", Unit.MINUTES), column("Aktive Tage", Unit.NUMBER), stamp("Zuletzt gesehen"),
                column("Einsätze", Unit.NUMBER), column("Rangpunkte", Unit.NUMBER));
        s.table("Neueste Spieler", null, "SELECT u.id, u.name, u.created_at, u.last_seen, (SELECT count(*) FROM buildings b WHERE b.user_id = u.id), "
                        + "(SELECT count(*) FROM missions m WHERE m.user_id = u.id AND m.state = 'DONE') + coalesce((SELECT a.finished FROM archived_players a WHERE a.user_id = u.id), 0) " + NEW + within("u.created_at") + " ORDER BY u.created_at DESC LIMIT 25",
                player("Spieler"), stamp("Registriert"), stamp("Zuletzt gesehen"), column("Gebäude", Unit.NUMBER), column("Einsätze", Unit.NUMBER));
    }

    /** Anteil der neuen Spieler, die nach {@code days} Tagen oder später noch gespielt haben. Zu frische Konten zählen nicht. */
    private static String back(int days) {
        return "SELECT 100.0 * count(*) FILTER (WHERE EXISTS (SELECT 1 FROM player_days d WHERE d.user_id = u.id AND "
                + (days == 1 ? "d.day = (u.created_at AT TIME ZONE 'Europe/Berlin')::date + 1" : "d.day >= (u.created_at AT TIME ZONE 'Europe/Berlin')::date + " + days)
                + ")) / nullif(count(*), 0) " + NEW + within("u.created_at") + " AND u.created_at < now() - interval '" + (days + 1) + " days'";
    }

    private static String kept(int from, int to) {
        String born = "(u.created_at AT TIME ZONE 'Europe/Berlin')::date";
        String due = "u.created_at < now() - interval '" + (to + 1) + " days'";
        return "100.0 * count(*) FILTER (WHERE " + due + " AND EXISTS (SELECT 1 FROM player_days d WHERE d.user_id = u.id AND d.day BETWEEN "
                + born + " + " + from + " AND " + born + " + " + to + ")) / nullif(count(*) FILTER (WHERE " + due + "), 0)";
    }
}
