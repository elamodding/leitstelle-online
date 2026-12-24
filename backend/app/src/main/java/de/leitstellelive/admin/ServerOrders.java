package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.users.SessionUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Erteilt Aufträge an den Server und hält sie im Audit-Log fest. */
@Component
class ServerOrders {

    private final AuditService audit;
    private final TransactionTemplate tx;

    ServerOrders(AuditService audit, TransactionTemplate tx) {
        this.audit = audit;
        this.tx = tx;
    }

    /** Ohne Eintrag im Audit-Log kein Auftrag, und ohne Auftrag kein Eintrag. */
    void place(SessionUser admin, String action, String id, String detail, Runnable task) {
        tx.executeWithoutResult(status -> {
            audit.log(admin, action, new Target("system", id, detail), null);
            task.run();
        });
    }
}
