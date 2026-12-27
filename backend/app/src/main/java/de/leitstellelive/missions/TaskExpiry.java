package de.leitstellelive.missions;

import de.leitstellelive.jobs.JobHandler;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** Gibt übernommene Aufgaben der Lagetafel frei, wenn die Zeit um ist. */
@Component
class TaskExpiry implements JobHandler {

    static final String JOB = "mission.task";

    private final BoardDesk desk;

    TaskExpiry(BoardDesk desk) {
        this.desk = desk;
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long taskId) {
        desk.expire(taskId);
        return null;
    }
}
