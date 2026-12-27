package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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

@RestController
@RequestMapping("/api/v1")
class DispatcherController {

    private final Dispatchers dispatchers;
    private final BuildingService buildings;

    DispatcherController(Dispatchers dispatchers, BuildingService buildings) {
        this.dispatchers = dispatchers;
        this.buildings = buildings;
    }

    @PostMapping("/buildings/{id}/dispatchers")
    Building hire(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return dispatchers.hire(user.id(), id);
    }

    @DeleteMapping("/buildings/{id}/dispatchers/{dispatcher}")
    Building dismiss(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long dispatcher) {
        return dispatchers.dismiss(user.id(), id, dispatcher);
    }

    /** @param centerId zuständige Leitstelle, {@code null}: wieder die nächste */
    record CenterRequest(@NotEmpty @Size(max = 2000) Set<@NotNull Long> stations, Long centerId) {
    }

    @PutMapping("/stations/center")
    List<Building> assign(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CenterRequest body) {
        return buildings.assignCenter(user.id(), body.stations, body.centerId);
    }

    /** Zuletzt automatisch disponierte Einsätze. */
    @GetMapping("/dispatched")
    List<Dispatchers.Entry> log(@AuthenticationPrincipal SessionUser user) {
        return dispatchers.log(user.id());
    }
}
