package de.leitstellelive.admin;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.system.ReleaseCheck;
import de.leitstellelive.system.ServerTasks;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Installiert eine fertige neue Version nachts von selbst, auf demselben Weg wie der Knopf im Admin-Bereich. */
@Component
@ConditionalOnWebApplication
public class NightlyUpdate {

    private static final Logger log = LoggerFactory.getLogger(NightlyUpdate.class);
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final int MAX_NIGHTS = 3;
    /** An diesen Einträgen im Audit-Log erkennt das Spiel, wie oft es eine Version schon versucht hat. */
    static final String ACTION = "Update nachts von selbst gestartet";

    private final GameSettings settings;
    private final ReleaseCheck releases;
    private final ServerTasks tasks;
    private final AuditService audit;
    private final JdbcClient db;
    private final TransactionTemplate tx;

    public NightlyUpdate(GameSettings settings, ReleaseCheck releases, ServerTasks tasks, AuditService audit, JdbcClient db, TransactionTemplate tx) {
        this.settings = settings;
        this.releases = releases;
        this.tasks = tasks;
        this.audit = audit;
        this.db = db;
        this.tx = tx;
    }

    /** Mehrmals in der Stunde, falls GitHub gerade nicht antwortet oder noch ein Backup läuft. */
    @Scheduled(cron = "0 0/10 * * * *")
    void tick() {
        run(Instant.now());
    }

    public void run(Instant now) {
        if (!settings.getBoolean("updates.nightly") || now.atZone(ZONE).getHour() != settings.getLong("updates.hour")) {
            return;
        }
        // Wer einen Termin festgelegt hat, will das Update dann und nicht vorher.
        if (settings.getInstant(PlannedUpdate.KEY) != null) {
            return;
        }
        ServerTasks.Overview state = tasks.overview();
        if (!state.available() || state.busy()) {
            return;
        }
        try {
            ReleaseCheck.Release release = releases.latest(true);
            if (!release.newer() || givenUp(release.latest(), now)) {
                return;
            }
            tx.executeWithoutResult(s -> {
                audit.logSystem(ACTION, new AuditService.Target("system", "update-" + release.latest(), release.current() + " → " + release.latest()));
                tasks.update();
            });
            log.info("Nächtliches Update auf Version {} gestartet", release.latest());
        } catch (ApiException e) {
            log.warn("Nächtliches Update nicht möglich: {}", e.getMessage());
        }
    }

    /**
     * Ein Versuch je Nacht und Version, denn der Auftrag kann schon beim Laden scheitern. Startet eine Version nicht, kommt die alte
     * zurück, nach drei Nächten ist damit Schluss.
     */
    private boolean givenUp(String version, Instant now) {
        return db.sql("SELECT count(*) >= :max OR coalesce(max(created_at) > :recently, false) FROM admin_audit_log "
                        + "WHERE action = :action AND target_type = 'system' AND target_id = :id")
                .param("max", MAX_NIGHTS).param("recently", Sql.ts(now.minus(Duration.ofHours(12)))).param("action", ACTION)
                .param("id", "update-" + version).query(Boolean.class).single();
    }
}
