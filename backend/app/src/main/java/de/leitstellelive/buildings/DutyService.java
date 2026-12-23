package de.leitstellelive.buildings;

import de.leitstellelive.core.GameEvents.BuildingBuilt;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Meldet Beginn und Ende der Dienste an den Spieler, damit seine Anzeige ohne Neuladen stimmt. */
@Service
public class DutyService implements JobHandler {

    static final String JOB = "station.duty";

    private final JdbcClient db;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    DutyService(JdbcClient db, JobService jobs, ApplicationEventPublisher events) {
        this.db = db;
        this.jobs = jobs;
        this.events = events;
    }

    @EventListener
    void onBuilt(BuildingBuilt event) {
        plan(event.buildingId());
    }

    /** Beginnt mit der Planung, sobald eine Wache zur Freiwilligen Feuerwehr wird. */
    public void plan(long buildingId) {
        db.sql("SELECT duty_seed FROM buildings WHERE id = :id AND volunteer").param("id", buildingId)
                .query(Long.class).optional()
                .ifPresent(seed -> jobs.scheduleUnique(JOB, buildingId, DutyPlan.nextChange(seed, Sql.now())));
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    @Transactional
    public Instant run(long buildingId) {
        return db.sql("SELECT user_id, duty_seed FROM buildings WHERE id = :id AND volunteer").param("id", buildingId)
                .query((rs, i) -> {
                    events.publishEvent(new BuildingChanged(rs.getLong(1), buildingId));
                    return DutyPlan.nextChange(rs.getLong(2), Sql.now());
                }).optional().orElse(null);
    }
}
