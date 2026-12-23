package de.leitstellelive.system;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MaintenanceChanged;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Wartungsmodus, sofort oder mit angekündigtem Beginn. Den Countdown zeigt der Client. */
@Service
public class MaintenanceService implements JobHandler {

    private static final String JOB = "system.maintenance";

    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    MaintenanceService(GameSettings settings, JobService jobs, ApplicationEventPublisher events) {
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
    }

    /** Schaltet sofort um, ein geplanter Beginn ist damit hinfällig. */
    @Transactional
    public void set(boolean enabled) {
        jobs.cancelUnique(JOB, 0);
        settings.set("system.maintenanceAt", null);
        settings.set("system.maintenance", enabled);
        events.publishEvent(new MaintenanceChanged(enabled));
        events.publishEvent(new WorldChanged());
    }

    /** @param at Beginn, {@code null} sagt eine geplante Wartung ab */
    @Transactional
    public void plan(Instant at) {
        if (at != null && settings.getBoolean("system.maintenance")) {
            throw ApiException.conflict("Der Wartungsmodus ist schon an.");
        }
        jobs.cancelUnique(JOB, 0);
        settings.set("system.maintenanceAt", at);
        if (at != null) {
            jobs.scheduleUnique(JOB, 0, at);
        }
        events.publishEvent(new WorldChanged());
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    @Transactional
    public Instant run(long refId) {
        settings.forget();
        Instant at = settings.getInstant("system.maintenanceAt");
        // Zwischenzeitlich abgesagt oder verschoben.
        if (at == null) {
            return null;
        }
        if (at.isAfter(Sql.now())) {
            return at;
        }
        settings.set("system.maintenanceAt", null);
        settings.set("system.maintenance", true);
        events.publishEvent(new MaintenanceChanged(true));
        events.publishEvent(new WorldChanged());
        return null;
    }
}
