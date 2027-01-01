package de.leitstellelive.missions;

import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Wartung eines Fahrzeugs vorziehen, siehe {@link Restocking}. */
@RestController
class MaintenanceController {

    private final Restocking restocking;

    MaintenanceController(Restocking restocking) {
        this.restocking = restocking;
    }

    @PostMapping("/api/v1/vehicles/{id}/service")
    Vehicle service(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return restocking.service(user.id(), id);
    }
}
