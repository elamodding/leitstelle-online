package de.leitstellelive.admin;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.system.ReleaseCheck;
import de.leitstellelive.system.ServerTasks;
import de.leitstellelive.users.SessionUser;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Installiert zu einem festgelegten Zeitpunkt die Version, die dann die neueste ist. */
@Component
@ConditionalOnWebApplication
public class PlannedUpdate {

    static final String KEY = "updates.plannedAt";
    private static final Logger log = LoggerFactory.getLogger(PlannedUpdate.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Berlin"));
    private static final Duration FARTHEST = Duration.ofDays(60);
    /** So lange wird es noch versucht, wenn GitHub nicht antwortet oder ein Backup läuft. */
    private static final Duration PATIENCE = Duration.ofHours(2);
    private static final int RETRY_MINUTES = 5;

    private final GameSettings settings;
    private final ReleaseCheck releases;
    private final ServerTasks tasks;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public PlannedUpdate(GameSettings settings, ReleaseCheck releases, ServerTasks tasks, AuditService audit, ApplicationEventPublisher events,
                         TransactionTemplate tx) {
        this.settings = settings;
        this.releases = releases;
        this.tasks = tasks;
        this.audit = audit;
        this.events = events;
        this.tx = tx;
    }

    /** @param at Beginn, {@code null} sagt das geplante Update ab */
    @Transactional
    public void plan(SessionUser admin, Instant at) {
        Instant now = Instant.now();
        if (at != null && (at.isBefore(now) || at.isAfter(now.plus(FARTHEST)))) {
            throw ApiException.badRequest("Der Termin muss in den nächsten " + FARTHEST.toDays() + " Tagen liegen.");
        }
        if (at != null && !tasks.overview().available()) {
            throw ApiException.conflict("Auf diesem Server ist das nicht eingerichtet. Nutze den Befehl leitstelle-live.");
        }
        Instant minute = at == null ? null : at.truncatedTo(ChronoUnit.MINUTES);
        settings.set(KEY, minute);
        audit.log(admin, at == null ? "Geplantes Update abgesagt" : "Update geplant",
                new AuditService.Target("system", "update", at == null ? null : STAMP.format(minute) + " Uhr"), null);
        events.publishEvent(new WorldChanged());
    }

    @Scheduled(cron = "0 * * * * *")
    void tick() {
        run(Instant.now());
    }

    public void run(Instant now) {
        Instant at = settings.getInstant(KEY);
        if (at == null || at.isAfter(now)) {
            return;
        }
        Duration late = Duration.between(at, now);
        if (late.compareTo(PATIENCE) > 0) {
            finish("Geplantes Update ausgefallen", STAMP.format(at) + " Uhr, der Server konnte es nicht rechtzeitig starten", () -> { });
            return;
        }
        ServerTasks.Overview state = tasks.overview();
        if (late.toMinutes() % RETRY_MINUTES != 0 || !state.available() || state.busy()) {
            return;
        }
        try {
            ReleaseCheck.Release release = releases.latest(true);
            if (release.newer()) {
                finish("Geplantes Update gestartet", release.current() + " → " + release.latest(), tasks::update);
                log.info("Geplantes Update auf Version {} gestartet", release.latest());
            } else {
                finish("Geplantes Update entfallen", "Version " + release.current() + " ist die neueste", () -> { });
            }
        } catch (ApiException e) {
            log.warn("Geplantes Update noch nicht möglich: {}", e.getMessage());
        }
    }

    /** Der Termin verschwindet nur zusammen mit dem Auftrag. */
    private void finish(String action, String detail, Runnable task) {
        try {
            tx.executeWithoutResult(s -> {
                settings.set(KEY, null);
                audit.logSystem(action, new AuditService.Target("system", "update", detail));
                task.run();
                events.publishEvent(new WorldChanged());
            });
        } finally {
            // Bei einem Rollback stünde sonst der leere Termin im Zwischenspeicher.
            settings.forget();
        }
    }
}
