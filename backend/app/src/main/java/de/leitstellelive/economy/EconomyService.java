package de.leitstellelive.economy;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.CreditsChanged;
import de.leitstellelive.core.GameEvents.ProfileChanged;
import de.leitstellelive.core.Sql;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Einziger Weg, Credits zu verändern. Jede Änderung erzeugt eine Buchung im Kontoauszug. */
@Service
public class EconomyService {

    public record Entry(long id, long amount, long balanceAfter, String reason, Instant createdAt) {
    }

    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    public EconomyService(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void book(long userId, long amount, String reason, String refType, Long refId) {
        long balance = db.sql("UPDATE users SET credits = credits + :amount "
                        + "WHERE id = :id AND credits + :amount >= 0 RETURNING credits")
                .param("amount", amount).param("id", userId).query(Long.class).optional()
                .orElseThrow(() -> ApiException.conflict("Dafür reichen deine Credits nicht aus."));
        long transactionId = db.sql("INSERT INTO transactions (user_id, amount, balance_after, reason, ref_type, ref_id) "
                        + "VALUES (:user, :amount, :balance, :reason, :refType, :refId) RETURNING id")
                .param("user", userId).param("amount", amount).param("balance", balance).param("reason", reason)
                .param("refType", refType).param("refId", refId).query(Long.class).single();
        events.publishEvent(new CreditsChanged(userId, transactionId, balance, amount, reason));
    }

    /** Ändert die Premiumwährung. Sie hat keinen eigenen Kontoauszug. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bookPremium(long userId, long amount) {
        if (db.sql("UPDATE users SET premium_currency = premium_currency + :amount "
                        + "WHERE id = :id AND premium_currency + :amount >= 0")
                .param("amount", amount).param("id", userId).update() == 0) {
            throw ApiException.conflict("So viel Premiumwährung ist nicht auf dem Konto.");
        }
        events.publishEvent(new ProfileChanged(userId));
    }

    /** Kontoauszug, neueste Buchung zuerst, seitenweise über die letzte gelesene ID. */
    public List<Entry> statement(long userId, long beforeId) {
        return db.sql("SELECT id, amount, balance_after, reason, created_at FROM transactions "
                        + "WHERE user_id = :user AND id < :before ORDER BY id DESC LIMIT 50")
                .param("user", userId).param("before", beforeId)
                .query((rs, i) -> new Entry(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4),
                        Sql.instant(rs, "created_at"))).list();
    }
}
