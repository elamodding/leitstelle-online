package de.leitstellelive.admin;

import de.leitstellelive.admin.BulkService.Action;
import de.leitstellelive.admin.BulkService.Request;
import de.leitstellelive.core.GameSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Beendet beim ersten Start einer neuen Version einmal die offenen Einsätze, außer Großlagen und globalen Lagen. Vergütet wird nur, was schon abgearbeitet war. */
@Component
@ConditionalOnWebApplication
public class UpdateFinish {

    /** Zuletzt gestartete Version. Beim Aus- und Einschalten der Funktion zählt so kein altes Update nach. */
    static final String VERSION = "updates.seenVersion";
    static final String ON = "updates.finishMissions";
    private static final Logger log = LoggerFactory.getLogger(UpdateFinish.class);

    private final GameSettings settings;
    private final BulkService bulk;
    private final TransactionTemplate tx;
    private final String version;

    UpdateFinish(GameSettings settings, BulkService bulk, TransactionTemplate tx, @Value("${app.version}") String version) {
        this.settings = settings;
        this.bulk = bulk;
        this.tx = tx;
        this.version = version;
    }

    @EventListener(ApplicationReadyEvent.class)
    void started() {
        try {
            run(version);
        } catch (RuntimeException e) {
            // Das Spiel startet trotzdem, der nächste Start holt es nach.
            log.warn("Einsätze nach dem Update nicht beendet", e);
        }
    }

    /** Version und Aktion stehen in einer Transaktion: Bricht der Start ab, holt der nächste es nach, aber nie doppelt. */
    public void run(String current) {
        tx.executeWithoutResult(status -> {
            if (current.equals(settings.get(VERSION).asText())) {
                return;
            }
            settings.set(VERSION, current);
            Request all = new Request(Action.MISSIONS, null, 0, null, null, "Update auf " + current, null, null, null, true, true, true);
            if (settings.getBoolean(ON) && bulk.count(all) > 0) {
                bulk.create(null, all);
                log.info("Update auf {}: offene Einsätze werden beendet, Großlagen und globale Lagen laufen weiter", current);
            }
        });
    }
}
