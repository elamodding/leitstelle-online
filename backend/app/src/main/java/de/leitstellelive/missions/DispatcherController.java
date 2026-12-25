package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.users.SessionUser;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class DispatcherController {

    private final Dispatchers dispatchers;

    DispatcherController(Dispatchers dispatchers) {
        this.dispatchers = dispatchers;
    }

    @PostMapping("/buildings/{id}/dispatchers")
    Building hire(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return dispatchers.hire(user.id(), id);
    }

    @DeleteMapping("/buildings/{id}/dispatchers/{dispatcher}")
    Building dismiss(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long dispatcher) {
        return dispatchers.dismiss(user.id(), id, dispatcher);
    }

    /** Zuletzt automatisch disponierte Einsätze. */
    @GetMapping("/dispatched")
    List<Dispatchers.Entry> log(@AuthenticationPrincipal SessionUser user) {
        return dispatchers.log(user.id());
    }
}
