package de.leitstellelive.economy;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.CreditsChanged;
import de.leitstellelive.core.GameEvents.RankReached;
import de.leitstellelive.core.Sql;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.ranks.RankService.Rank;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Einziger Weg, Credits zu verändern. Jede Änderung erzeugt eine Buchung im Kontoauszug. Ein Social-Media-Konto kann alles bezahlen,
 * sein Kontostand bleibt dabei stehen.
 */
@Service
public class EconomyService {

    public record Entry(long id, long amount, long balanceAfter, String reason, Instant createdAt) {
    }

    private record Balance(long credits, long rankPoints) {
    }

    private final JdbcClient db;
    private final RankService ranks;
    private final ApplicationEventPublisher events;

    public EconomyService(JdbcClient db, RankService ranks, ApplicationEventPublisher events) {
        this.db = db;
        this.ranks = ranks;
        this.events = events;
    }

    /** Eine Ausgabe braucht genug Credits. Einnahmen gehen immer, auch auf ein Konto im Minus. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void book(long userId, long amount, String reason, String refType, Long refId) {
        book(userId, amount, reason, refType, refId, false);
    }

    /** Zieht einen Teil einer Gutschrift wieder ab. Das Konto darf dabei im Minus sein oder hineinrutschen. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void takeBack(long userId, long amount, String reason, String refType, Long refId) {
        book(userId, -amount, reason, refType, refId, true);
    }

    /**
     * Belohnung aus Credits und Rangpunkten. Die Punkte bleiben auch, wenn der Spieler gerade in der Übungsstadt ist.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void award(long userId, long credits, long points, String reason, String refType, Long refId) {
        if (points > 0) {
            db.sql("UPDATE users SET practice_json = jsonb_set(practice_json, '{rankPoints}', "
                            + "to_jsonb((practice_json ->> 'rankPoints')::bigint + :points)) WHERE id = :id AND practice_json IS NOT NULL")
                    .param("points", points).param("id", userId).update();
        }
        if (credits > 0 || points > 0) {
            book(userId, credits, points, reason, refType, refId, true);
        }
    }

    private void book(long userId, long amount, String reason, String refType, Long refId, boolean overdraw) {
        book(userId, amount, RankService.points(amount, refType), reason, refType, refId, overdraw);
    }

    private void book(long userId, long amount, long points, String reason, String refType, Long refId, boolean overdraw) {
        Balance balance = db.sql("UPDATE users SET credits = CASE WHEN social THEN credits ELSE credits + :amount END, rank_points = rank_points + :points "
                        + "WHERE id = :id AND (credits + :amount >= 0 OR :free OR social) RETURNING credits, rank_points")
                .param("amount", amount).param("points", points).param("free", overdraw || amount >= 0).param("id", userId).query(Balance.class).optional()
                .orElseThrow(() -> ApiException.conflict("Dafür reichen deine Credits nicht aus."));
        long transactionId = db.sql("INSERT INTO transactions (user_id, amount, balance_after, reason, ref_type, ref_id) "
                        + "VALUES (:user, :amount, :balance, :reason, :refType, :refId) RETURNING id")
                .param("user", userId).param("amount", amount).param("balance", balance.credits).param("reason", reason)
                .param("refType", refType).param("refId", refId).query(Long.class).single();
        events.publishEvent(new CreditsChanged(userId, transactionId, balance.credits, balance.rankPoints, amount, reason));
        if (points > 0) {
            promote(userId);
        }
    }

    /** Wer mit dieser Buchung aufsteigt, bekommt die Prämie jedes neuen Rangs, für dieselben Punkte nie zweimal. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void promote(long userId) {
        List<Rank> fresh = ranks.claim(userId);
        for (Rank rank : fresh) {
            if (rank.reward() > 0) {
                book(userId, rank.reward(), "Beförderung: " + rank.name(), "rank", rank.id());
            }
        }
        if (!fresh.isEmpty()) {
            events.publishEvent(new RankReached(userId, fresh.get(fresh.size() - 1).id(), fresh.stream().mapToLong(Rank::reward).sum()));
        }
    }

    /** So viel kann ein Konto ausgeben, ein Social-Media-Konto unbegrenzt. */
    public static final String FUNDS = "CASE WHEN social THEN 1000000000000 ELSE credits END";

    /** Kontoauszug, neueste Buchung zuerst, seitenweise über die letzte gelesene ID. */
    public List<Entry> statement(long userId, long beforeId) {
        return statement(userId, beforeId, "", 0);
    }

    /**
     * Kontoauszug mit Auswahl.
     *
     * @param query Teil des Grunds
     * @param sign  1 nur Einnahmen, -1 nur Ausgaben, 0 beides
     */
    public List<Entry> statement(long userId, long beforeId, String query, int sign) {
        return db.sql("SELECT id, amount, balance_after, reason, created_at FROM transactions "
                        + "WHERE user_id = :user AND id < :before AND (:sign = 0 OR sign(amount) = :sign) "
                        + "AND strpos(lower(reason), :query) > 0 ORDER BY id DESC LIMIT 50")
                .param("user", userId).param("before", beforeId).param("sign", sign).param("query", query.trim().toLowerCase())
                .query((rs, i) -> new Entry(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4),
                        Sql.instant(rs, "created_at"))).list();
    }
}
