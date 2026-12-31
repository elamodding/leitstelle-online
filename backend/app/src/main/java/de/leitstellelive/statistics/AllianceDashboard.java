package de.leitstellelive.statistics;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.core.Sql;
import de.leitstellelive.realtime.Presence;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Zahlen und Neuigkeiten für die Startseite des eigenen Verbunds. */
@Service
@ConditionalOnWebApplication
public class AllianceDashboard {

    /**
     * Ein Kalendertag deutscher Zeit.
     *
     * @param missions beendete gemeinsame Einsätze, auch Großlagen
     * @param income   Abgaben und Spenden
     */
    public record Day(LocalDate day, int missions, long income) {
    }

    /**
     * Was ein Mitglied in den letzten 30 Tagen beigetragen hat.
     *
     * @param paid     Abgaben und Spenden
     * @param missions freigegebene eigene Einsätze, die beendet sind
     */
    public record Contributor(long userId, String name, long paid, int missions) {
    }

    /** {@code JOINED} Beitritt, {@code MAJOR} beendete Großlage, {@code BOOKING} Buchung der Kasse ohne Abgaben. */
    public enum Kind { JOINED, MAJOR, BOOKING }

    /**
     * @param name   Mitglied, {@code null} wenn es das Konto nicht mehr gibt
     * @param text   Stichwort der Lage oder Grund der Buchung, sonst {@code null}
     * @param amount Betrag der Buchung, sonst {@code null}
     */
    public record News(Kind kind, Instant at, String name, String text, Long amount) {
    }

    /**
     * @param place     Platz unter allen Verbünden nach den Rangpunkten ihrer Mitglieder
     * @param points    Rangpunkte aller Mitglieder
     * @param missions  alle beendeten gemeinsamen Einsätze ohne Großlagen, {@code majors} die Großlagen
     * @param online    wer gerade spielt, ohne Mitglieder, die das nicht zeigen möchten
     * @param days      die letzten 14 Tage, zuletzt heute
     */
    public record Overview(int place, int alliances, long points, long missions, long majors, long stations, long vehicles, List<Long> online,
                           List<Day> days, List<Contributor> contributors, List<News> news) {
    }

    /** Offene Fenster fragen ständig nach, deshalb gelten die teuren Summen eine halbe Minute. */
    private record Totals(Instant at, int place, int alliances, long points, long missions, long majors, long stations, long vehicles) {
    }

    private static final Duration AGE = Duration.ofSeconds(30);

    private final Map<Long, Totals> totals = new ConcurrentHashMap<>();
    private final JdbcClient db;
    private final Memberships memberships;
    private final Presence presence;

    AllianceDashboard(JdbcClient db, Memberships memberships, Presence presence) {
        this.db = db;
        this.memberships = memberships;
        this.presence = presence;
    }

    public Overview of(long userId) {
        long id = memberships.require(userId).allianceId();
        Totals t = totals(id);
        return new Overview(t.place, t.alliances, t.points, t.missions, t.majors, t.stations, t.vehicles, online(id, userId), days(id),
                contributors(id), news(id));
    }

    private Totals totals(long id) {
        Instant now = Sql.now();
        totals.values().removeIf(t -> t.at.isBefore(now.minus(AGE)));
        Totals known = totals.get(id);
        if (known != null) {
            return known;
        }
        Totals fresh = db.sql("""
                        WITH sums AS (SELECT m.alliance_id, sum(u.rank_points) AS points FROM alliance_members m JOIN users u ON u.id = m.user_id
                                      GROUP BY m.alliance_id),
                             own AS (SELECT coalesce((SELECT points FROM sums WHERE alliance_id = :id), 0) AS points)
                        SELECT (SELECT count(*) + 1 FROM sums WHERE points > own.points) AS place, (SELECT count(*) FROM sums) AS alliances, own.points,
                               m.missions + coalesce(old.missions, 0) AS missions, m.majors + coalesce(old.majors, 0) AS majors,
                               (SELECT count(*) FROM buildings b JOIN building_types t ON t.id = b.type_id JOIN alliance_members a ON a.user_id = b.user_id
                                WHERE a.alliance_id = :id AND t.base_slots > 0) AS stations,
                               (SELECT count(*) FROM vehicles v JOIN alliance_members a ON a.user_id = v.user_id WHERE a.alliance_id = :id) AS vehicles
                        FROM own, (SELECT count(*) FILTER (WHERE NOT major OR alliance_event_id IS NOT NULL) AS missions, count(*) FILTER (WHERE major AND alliance_event_id IS NULL) AS majors
                                   FROM missions WHERE alliance_id = :id AND state = 'DONE') m LEFT JOIN archived_alliances old ON old.alliance_id = :id""")
                .param("id", id).query((rs, i) -> new Totals(now, rs.getInt("place"), rs.getInt("alliances"), rs.getLong("points"), rs.getLong("missions"),
                        rs.getLong("majors"), rs.getLong("stations"), rs.getLong("vehicles"))).single();
        totals.put(id, fresh);
        return fresh;
    }

    private List<Long> online(long id, long userId) {
        Set<Long> ids = presence.online();
        return ids.isEmpty() ? List.of() : db.sql("SELECT u.id FROM users u JOIN alliance_members m ON m.user_id = u.id WHERE m.alliance_id = :id AND u.id IN (:ids) "
                        + "AND (u.id = :user OR coalesce((u.settings_json ->> 'showOnline')::boolean, true)) ORDER BY lower(u.name)")
                .param("id", id).param("ids", ids).param("user", userId).query(Long.class).list();
    }

    private List<Day> days(long id) {
        return db.sql("""
                        WITH today AS (SELECT (now() AT TIME ZONE 'Europe/Berlin')::date AS day),
                             finished AS (SELECT (finished_at AT TIME ZONE 'Europe/Berlin')::date AS day, count(*) AS n FROM missions
                                          WHERE alliance_id = :id AND state = 'DONE' AND finished_at >= now() - interval '15 days' GROUP BY 1),
                             paid AS (SELECT (created_at AT TIME ZONE 'Europe/Berlin')::date AS day, sum(amount) AS n FROM alliance_transactions
                                      WHERE alliance_id = :id AND created_at >= now() - interval '15 days' AND (tax_day IS NOT NULL OR reason = 'Spende')
                                      GROUP BY 1)
                        SELECT d::date AS day, coalesce(f.n, 0) AS missions, coalesce(p.n, 0) AS income
                        FROM today, generate_series(today.day - 13, today.day, interval '1 day') d
                            LEFT JOIN finished f ON f.day = d::date LEFT JOIN paid p ON p.day = d::date
                        ORDER BY d""")
                .param("id", id).query((rs, i) -> new Day(rs.getObject("day", LocalDate.class), rs.getInt("missions"), rs.getLong("income"))).list();
    }

    private List<Contributor> contributors(long id) {
        return db.sql("""
                        SELECT u.id, u.name, coalesce(p.paid, 0) AS paid, coalesce(s.n, 0) AS missions
                        FROM alliance_members m JOIN users u ON u.id = m.user_id
                            LEFT JOIN (SELECT user_id, sum(amount) AS paid FROM alliance_transactions
                                       WHERE alliance_id = :id AND created_at >= now() - interval '30 days' AND (tax_day IS NOT NULL OR reason = 'Spende')
                                       GROUP BY user_id) p ON p.user_id = u.id
                            LEFT JOIN (SELECT user_id, count(*) AS n FROM missions WHERE alliance_id = :id AND state = 'DONE' AND NOT major
                                       AND finished_at >= now() - interval '30 days' GROUP BY user_id) s ON s.user_id = u.id
                        WHERE m.alliance_id = :id AND (p.paid > 0 OR s.n > 0) ORDER BY paid DESC, missions DESC, lower(u.name) LIMIT 5""")
                .param("id", id).query((rs, i) -> new Contributor(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getInt(4))).list();
    }

    private List<News> news(long id) {
        return db.sql("""
                        (SELECT 'JOINED' AS kind, m.joined_at AS at, u.name, NULL AS text, NULL::bigint AS amount
                         FROM alliance_members m JOIN users u ON u.id = m.user_id WHERE m.alliance_id = :id ORDER BY m.joined_at DESC LIMIT 10)
                        UNION ALL
                        (SELECT 'MAJOR', m.finished_at, u.name, m.keyword, NULL FROM missions m JOIN users u ON u.id = m.user_id
                         WHERE m.alliance_id = :id AND m.major AND m.alliance_event_id IS NULL AND m.state = 'DONE' ORDER BY m.finished_at DESC LIMIT 10)
                        UNION ALL
                        (SELECT 'BOOKING', t.created_at, u.name, t.reason, t.amount FROM alliance_transactions t LEFT JOIN users u ON u.id = t.user_id
                         WHERE t.alliance_id = :id AND t.tax_day IS NULL ORDER BY t.id DESC LIMIT 10)
                        ORDER BY at DESC LIMIT 10""")
                .param("id", id).query((rs, i) -> new News(Kind.valueOf(rs.getString("kind")), Sql.instant(rs, "at"), rs.getString("name"),
                        rs.getString("text"), rs.getObject("amount", Long.class))).list();
    }
}
