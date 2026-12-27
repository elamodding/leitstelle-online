package de.leitstellelive.blueprints;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Baut an allen Bauplänen weiter, auch wenn der Spieler nicht da ist. */
@Component
@ConditionalOnWebApplication
class BlueprintRunner {

    private final BlueprintService blueprints;

    BlueprintRunner(BlueprintService blueprints) {
        this.blueprints = blueprints;
    }

    @Scheduled(fixedDelayString = "${app.blueprints-pause:5000}")
    void run() {
        blueprints.advance();
    }
}
