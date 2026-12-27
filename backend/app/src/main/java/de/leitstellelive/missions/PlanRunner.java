package de.leitstellelive.missions;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Legt Spielern regelmäßig neue Aufträge vor. */
@Component
@ConditionalOnWebApplication
class PlanRunner {

    private final MissionPlans plans;

    PlanRunner(MissionPlans plans) {
        this.plans = plans;
    }

    @Scheduled(initialDelayString = "${app.plans-pause:60000}", fixedDelayString = "${app.plans-pause:60000}")
    void run() {
        plans.offer();
    }
}
