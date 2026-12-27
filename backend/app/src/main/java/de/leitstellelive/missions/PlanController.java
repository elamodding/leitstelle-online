package de.leitstellelive.missions;

import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Set;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Aufträge mit festem Beginn und Ablösungen. Jede Änderung antwortet mit dem neuen Stand. */
@RestController
@RequestMapping("/api/v1/plans")
class PlanController {

    record AcceptRequest(@NotNull(message = "Die Fahrzeuge fehlen.") Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> first,
                         @NotNull(message = "Die Fahrzeuge fehlen.") Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> second) {
    }

    record ReliefRequest(long missionId, @NotNull(message = "Die Fahrzeuge fehlen.") Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> leaving,
                         @NotNull(message = "Die Fahrzeuge fehlen.") Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> arriving, int minutes) {
    }

    record Overview(List<MissionPlans.View> plans, List<MissionReliefs.View> reliefs) {
    }

    private final MissionPlans plans;
    private final MissionReliefs reliefs;

    PlanController(MissionPlans plans, MissionReliefs reliefs) {
        this.plans = plans;
        this.reliefs = reliefs;
    }

    @GetMapping
    Overview all(@AuthenticationPrincipal SessionUser user) {
        return new Overview(plans.of(user.id()), reliefs.of(user.id()));
    }

    @PutMapping("/{id}")
    Overview accept(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody AcceptRequest body) {
        plans.accept(user.id(), id, body.first, body.second);
        return all(user);
    }

    @DeleteMapping("/{id}")
    Overview drop(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        plans.drop(user.id(), id);
        return all(user);
    }

    @PostMapping("/reliefs")
    Overview relieve(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody ReliefRequest body) {
        reliefs.plan(user.id(), body.missionId, body.leaving, body.arriving, body.minutes);
        return all(user);
    }

    @DeleteMapping("/reliefs/{id}")
    Overview cancel(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        reliefs.cancel(user.id(), id);
        return all(user);
    }
}
