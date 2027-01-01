package de.leitstellelive.missions;

import de.leitstellelive.users.SessionUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sprechwunsch bearbeiten. */
@RestController
@RequestMapping("/api/v1/vehicles/{id}/transport")
class TransportController {

    /** @param postId statt eines Gebäudes ein Behandlungsplatz an der Einsatzstelle, genannt nach seinem Fahrzeug */
    record DepartRequest(long buildingId, Long postId, boolean forced) {
    }

    private final TransportService transports;
    private final RadioDuty duty;

    TransportController(TransportService transports, RadioDuty duty) {
        this.duty = duty;
        this.transports = transports;
    }

    @GetMapping
    TransportService.Options options(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return transports.options(duty.ofVehicle(user.id(), id), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void depart(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody DepartRequest body) {
        long owner = duty.ofVehicle(user.id(), id);
        if (body.postId != null) {
            transports.deliver(owner, id, body.postId);
        } else {
            transports.depart(owner, id, body.buildingId, body.forced);
        }
        duty.note(user, owner, id);
    }
}
