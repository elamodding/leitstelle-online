package de.leitstellelive.missions;

import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ContainerController {

    /** @param next Abrollbehälter auf der Wache, den das Fahrzeug danach bringt, fehlt sonst */
    record DropRequest(Long next) {
    }

    record FetchRequest(@NotNull(message = "Das Fahrzeug fehlt.") Long vehicleId) {
    }

    /** @param sent false, wenn zu wenige Freiwillige für die Fahrt kamen */
    record FetchResult(boolean sent) {
    }

    private final ContainerService containers;
    private final RateLimiter limiter;

    ContainerController(ContainerService containers, RateLimiter limiter) {
        this.limiter = limiter;
        this.containers = containers;
    }

    @PostMapping("/api/v1/vehicles/{id}/container/drop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void drop(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody DropRequest body) {
        containers.drop(user.id(), id, body.next);
    }

    /** Geeignete freie Fahrzeuge mit ihrer Fahrzeit in Sekunden. */
    @GetMapping("/api/v1/containers/{id}/fetchers")
    Map<Long, Long> fetchers(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        limiter.check("fetchers:" + user.id(), 120, Duration.ofMinutes(1));
        return containers.fetchers(user.id(), id);
    }

    @PostMapping("/api/v1/containers/{id}/fetch")
    FetchResult fetch(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody FetchRequest body) {
        return new FetchResult(containers.fetch(user.id(), id, body.vehicleId));
    }
}
