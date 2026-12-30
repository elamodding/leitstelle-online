package de.leitstellelive.admin;

import de.leitstellelive.forum.ForumLog;
import de.leitstellelive.users.SessionUser;
import org.springframework.stereotype.Component;

/** Eingriffe des Teams im Forum stehen im Audit-Log wie alles andere auch. */
@Component
class ForumAudit implements ForumLog {

    private final AuditService audit;

    ForumAudit(AuditService audit) {
        this.audit = audit;
    }

    @Override
    public void add(SessionUser admin, String action, long topic, String title, Object before, Object after) {
        audit.log(admin, action, new AuditService.Target("forum", topic, title), null, before, after);
    }

    @Override
    public void addDiscord(Long admin, String name, String action, long topic, String title) {
        audit.logDiscord(admin, name, action, new AuditService.Target("forum", topic, title), null, null);
    }
}
