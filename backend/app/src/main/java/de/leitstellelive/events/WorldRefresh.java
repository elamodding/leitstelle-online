package de.leitstellelive.events;

import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.jobs.JobHandler;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Sagt allen Clients Bescheid, wenn ein Event oder eine Ankündigung beginnt oder endet. */
@Component
public class WorldRefresh implements JobHandler {

    public static final String JOB = "world.refresh";

    private final ApplicationEventPublisher events;

    WorldRefresh(ApplicationEventPublisher events) {
        this.events = events;
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long refId) {
        events.publishEvent(new WorldChanged());
        return null;
    }
}
