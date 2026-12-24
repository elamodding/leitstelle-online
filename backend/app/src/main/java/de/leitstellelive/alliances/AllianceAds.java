package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.moderation.TextFilter;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Werbung eines Verbunds auf dem Discord-Server. Die Kasse zahlt im Voraus, danach erscheint der Text über die gebuchten
 * Tage verteilt mehrmals täglich. Das Senden übernimmt der Bot.
 */
@Service
public class AllianceAds {

    public enum State { RUNNING, DONE, STOPPED }

    /**
     * @param author  wer sie gebucht hat, {@code null} nach dem Löschen des Kontos
     * @param total   gebuchte Nachrichten
     * @param nextAt  frühestens dann kommt die nächste Nachricht
     * @param members heutige Zahl der Mitglieder
     */
    public record Ad(long id, long allianceId, String alliance, String tag, int members, String author, String text,
                     int days, long price, int total, int sent, Instant nextAt, State state, Instant createdAt) {
    }

    public static final int MAX_TEXT = 1000;
    /** Links führten Spieler an der Moderation vorbei auf fremde Seiten. */
    private static final Pattern LINK = Pattern.compile("https?:|www\\.|]\\(|<[@#:]|<[a-z]+:|@everyone|@here|discord\\S*\\.\\w|\\.[a-z]{2,}/\\S|"
            + "[\\p{L}\\d-]+\\.(?:de|com|net|org|gg|io|eu|at|ch|info|xyz|me|tv|app|online|shop|live|site|link|ru|be|ly|uk|fr|nl|pl)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final String SELECT = """
            SELECT d.*, a.name AS alliance, a.tag, u.name AS author,
                   (SELECT count(*) FROM alliance_members m WHERE m.alliance_id = a.id) AS members
            FROM alliance_ads d JOIN alliances a ON a.id = d.alliance_id LEFT JOIN users u ON u.id = d.user_id
            """;

    private final JdbcClient db;
    private final Memberships memberships;
    private final TreasuryService treasury;
    private final GameSettings settings;
    private final TextFilter filter;

    AllianceAds(JdbcClient db, Memberships memberships, TreasuryService treasury, GameSettings settings, TextFilter filter) {
        this.db = db;
        this.memberships = memberships;
        this.treasury = treasury;
        this.settings = settings;
        this.filter = filter;
    }

    public boolean enabled() {
        return settings.getBoolean("feature.allianceAds");
    }

    /** Die letzten Buchungen des eigenen Verbunds, neueste zuerst. */
    public List<Ad> ofMember(long userId) {
        return db.sql(SELECT + "WHERE d.alliance_id = :alliance ORDER BY d.id DESC LIMIT 10")
                .param("alliance", memberships.require(userId).allianceId()).query(this::map).list();
    }

    /** Laufende zuerst, danach die letzten beendeten. */
    public List<Ad> all() {
        return db.sql(SELECT + "ORDER BY d.state <> 'RUNNING', d.id DESC LIMIT 100").query(this::map).list();
    }

    /** @param price Betrag, den der Spieler gesehen hat. Hat er sich geändert, muss er noch einmal zustimmen */
    @Transactional
    public void book(long userId, String text, int days, long price) {
        String clean = text.strip();
        filter.requireClean(clean);
        if (LINK.matcher(clean).find()) {
            throw ApiException.badRequest("Links und Erwähnungen sind in der Werbung nicht erlaubt.");
        }
        long maxDays = settings.getLong("alliance.adMaxDays");
        if (days < 1 || days > maxDays) {
            throw ApiException.badRequest("Werbung läuft 1 bis " + maxDays + " Tage.");
        }
        if (price != days * settings.getLong("alliance.adPricePerDay")) {
            throw ApiException.conflict("Der Preis hat sich gerade geändert. Bitte prüfe ihn noch einmal.");
        }
        long allianceId = memberships.require(userId, Right.FINANCE).allianceId();
        memberships.lockAlliance(allianceId);
        if (memberships.holdWith(userId, Right.FINANCE).allianceId() != allianceId) {
            throw ApiException.conflict("Du hast den Verbund gewechselt.");
        }
        if (db.sql("SELECT EXISTS (SELECT 1 FROM alliance_ads WHERE alliance_id = :id AND state = 'RUNNING')")
                .param("id", allianceId).query(Boolean.class).single()) {
            throw ApiException.conflict("Für euren Verbund läuft schon eine Werbung.");
        }
        treasury.book(allianceId, userId, -price, "Werbung auf Discord, " + days + (days == 1 ? " Tag" : " Tage"));
        db.sql("INSERT INTO alliance_ads (alliance_id, user_id, text, days, price, total, next_at) "
                        + "VALUES (:alliance, :user, :text, :days, :price, :total, greatest(now(), "
                        + "(SELECT max(last_sent_at) FROM alliance_ads WHERE alliance_id = :alliance) + make_interval(secs => :pause)))")
                // Beenden und neu buchen bringt keine zusätzlichen Nachrichten am selben Tag.
                .param("pause", (double) Duration.ofDays(1).toSeconds() / settings.getLong("alliance.adPerDay"))
                .param("alliance", allianceId).param("user", userId).param("text", clean).param("days", days)
                .param("price", price).param("total", days * settings.getLong("alliance.adPerDay")).update();
    }

    /** Beendet die eigene Werbung. Das Geld ist ausgegeben. */
    @Transactional
    public void stop(long userId, long id) {
        long allianceId = memberships.holdWith(userId, Right.FINANCE).allianceId();
        if (db.sql("UPDATE alliance_ads SET state = 'STOPPED' WHERE id = :id AND alliance_id = :alliance AND state = 'RUNNING'")
                .param("id", id).param("alliance", allianceId).update() == 0) {
            throw ApiException.notFound("Diese Werbung läuft nicht mehr.");
        }
    }

    /**
     * Beendet eine Werbung durch das Team.
     *
     * @param refund die Kasse bekommt den Anteil für noch nicht gesendete Nachrichten zurück
     * @return Stand vor dem Beenden
     */
    @Transactional
    public Ad stopByTeam(long id, boolean refund) {
        // Wie beim Buchen: erst der Verbund, dann die Werbung.
        db.sql("SELECT alliance_id FROM alliance_ads WHERE id = :id").param("id", id).query(Long.class).optional()
                .ifPresent(memberships::lockAlliance);
        if (db.sql("UPDATE alliance_ads SET state = 'STOPPED' WHERE id = :id AND state = 'RUNNING'").param("id", id).update() == 0) {
            throw ApiException.notFound("Diese Werbung läuft nicht mehr.");
        }
        Ad ad = find(id).orElseThrow();
        long amount = ad.price * (ad.total - ad.sent) / ad.total;
        if (refund && amount > 0) {
            treasury.bookByTeam(ad.allianceId, amount, "Werbung beendet, Rest erstattet");
        }
        return ad;
    }

    /** Der Verbund geht in einem anderen auf. Aufruf unter seiner Sperre. @return Wert der noch nicht gesendeten Nachrichten */
    long close(long allianceId) {
        return db.sql("UPDATE alliance_ads SET state = 'STOPPED' WHERE alliance_id = :id AND state = 'RUNNING' "
                + "RETURNING price * (total - sent) / total").param("id", allianceId).query(Long.class).optional().orElse(0L);
    }

    private Optional<Ad> find(long id) {
        return db.sql(SELECT + "WHERE d.id = :id").param("id", id).query(this::map).optional();
    }

    /** Was jetzt gesendet werden soll. */
    public List<Ad> due() {
        return !enabled() ? List.of() : db.sql(SELECT + "WHERE d.state = 'RUNNING' AND d.next_at <= now() "
                + "ORDER BY d.next_at LIMIT 5").query(this::map).list();
    }

    /**
     * Bucht die nächste Nachricht ab, bevor sie hinausgeht. Nach einem Ausfall des Bots verschieben sich die übrigen.
     *
     * @return {@code false}, wenn sie inzwischen beendet oder schon gesendet ist
     */
    @Transactional
    public boolean claim(Ad ad) {
        Instant now = Sql.now();
        Duration gap = Duration.ofDays(ad.days).dividedBy(ad.total);
        // Der Bot sieht nur jede Minute nach. Ohne Nachsicht wanderten die Uhrzeiten nach hinten.
        Instant due = ad.nextAt.isBefore(now.minus(Duration.ofMinutes(10))) ? now : ad.nextAt;
        return db.sql("UPDATE alliance_ads SET sent = sent + 1, next_at = :next, last_sent_at = :now, "
                        + "state = CASE WHEN sent + 1 >= total THEN 'DONE' ELSE state END "
                        + "WHERE id = :id AND state = 'RUNNING' AND sent = :sent")
                .param("next", Sql.ts(due.plus(gap))).param("now", Sql.ts(now)).param("id", ad.id).param("sent", ad.sent)
                .update() == 1;
    }

    /** Discord hat die Nachricht nicht angenommen. Sie folgt später, bis dahin sind andere an der Reihe. */
    @Transactional
    public void failed(Ad ad) {
        db.sql("UPDATE alliance_ads a SET sent = :sent, next_at = :next, state = 'RUNNING' WHERE id = :id AND sent = :sent + 1 "
                        + "AND state <> 'STOPPED' AND NOT EXISTS (SELECT 1 FROM alliance_ads o WHERE o.alliance_id = a.alliance_id "
                        + "AND o.state = 'RUNNING' AND o.id <> a.id)")
                .param("sent", ad.sent).param("next", Sql.ts(Sql.now().plus(Duration.ofMinutes(10)))).param("id", ad.id).update();
    }

    private Ad map(ResultSet rs, int row) throws SQLException {
        return new Ad(rs.getLong("id"), rs.getLong("alliance_id"), rs.getString("alliance"), rs.getString("tag"),
                rs.getInt("members"), rs.getString("author"), rs.getString("text"), rs.getInt("days"), rs.getLong("price"),
                rs.getInt("total"), rs.getInt("sent"), Sql.instant(rs, "next_at"), State.valueOf(rs.getString("state")),
                Sql.instant(rs, "created_at"));
    }
}
