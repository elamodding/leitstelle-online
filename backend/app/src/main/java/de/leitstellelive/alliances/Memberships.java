package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.ApiException;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Wer gehört zu welchem Verbund und darf dort was?
 *
 * <p>Reihenfolge der Sperren: Verbund ({@link #lockAlliance}) → Mitgliedschaft → Einsatz → Gebäude → Fahrzeug →
 * Konto → Verbundskasse.
 */
@Component
public class Memberships {

    public record Membership(long allianceId, long userId, Rank rank) {
    }

    /** Erster Schlüssel der Datenbanksperre, der zweite ist die Nummer des Verbunds. */
    private static final int LOCK_SPACE = 5;

    private final JdbcClient db;

    Memberships(JdbcClient db) {
        this.db = db;
    }

    public Optional<Membership> of(long userId) {
        return find(userId, "");
    }

    /**
     * Hält die Mitgliedschaft bis zum Ende der Transaktion fest. Wer inzwischen austritt oder entfernt wird, wartet
     * so lange und räumt danach auf (siehe SharedMissions).
     */
    public Optional<Membership> hold(long userId) {
        return find(userId, " FOR SHARE");
    }

    public Membership require(long userId) {
        return of(userId).orElseThrow(Memberships::noAlliance);
    }

    public Membership require(long userId, Right right) {
        return check(require(userId), right);
    }

    /** Wie {@link #require(long, Right)}, hält die Mitgliedschaft aber fest. */
    public Membership holdWith(long userId, Right right) {
        return check(hold(userId).orElseThrow(Memberships::noAlliance), right);
    }

    static Membership check(Membership member, Right right) {
        if (!member.rank().has(right)) {
            throw ApiException.forbidden("Dafür fehlt dir im Verbund das Recht.");
        }
        return member;
    }

    public static ApiException noAlliance() {
        return ApiException.conflict("Du gehörst keinem Verbund an.");
    }

    public List<Long> memberIds(long allianceId) {
        return db.sql("SELECT user_id FROM alliance_members WHERE alliance_id = :id ORDER BY user_id")
                .param("id", allianceId).query(Long.class).list();
    }

    /**
     * Ordnet alle Änderungen an den Mitgliedern eines Verbunds nacheinander. Eine eigene Sperre statt der
     * Verbundszeile, weil die Kasse diese Zeile erst ganz am Ende eines Einsatzes braucht.
     */
    public void lockAlliance(long allianceId) {
        db.sql("SELECT pg_advisory_xact_lock(:space, CAST(:id AS int))").param("space", LOCK_SPACE)
                .param("id", allianceId).query((rs, i) -> i).list();
    }

    private Optional<Membership> find(long userId, String lock) {
        return db.sql("SELECT alliance_id, rank FROM alliance_members WHERE user_id = :user" + lock)
                .param("user", userId).query((rs, i) -> new Membership(rs.getLong(1), userId,
                        Rank.valueOf(rs.getString(2)))).optional();
    }
}
