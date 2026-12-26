package de.leitstellelive.system;

import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.Sql;
import java.time.Duration;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Sagt den Spielern, dass gleich ein Update kommt. Der Installer meldet es, der Neustart mit der neuen Version vergisst es wieder. */
@Component
class UpdateNotice {

    /** So lange dauert auch ein langsames Update höchstens. Wie {@code UPDATE_MS} im Client. */
    private static final Duration VALID = Duration.ofMinutes(30);

    private final ApplicationEventPublisher events;
    private volatile Instant since;

    UpdateNotice(ApplicationEventPublisher events) {
        this.events = events;
    }

    void set(boolean soon) {
        since = soon ? Sql.now() : null;
        events.publishEvent(new WorldChanged());
    }

    /** {@code null}, wenn kein Update ansteht. */
    Instant since() {
        Instant at = since;
        return at == null || at.isBefore(Sql.now().minus(VALID)) ? null : at;
    }
}
