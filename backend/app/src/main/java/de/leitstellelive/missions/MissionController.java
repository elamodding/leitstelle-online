package de.leitstellelive.missions;

import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/missions/{id}")
class MissionController {

    record VehicleSelection(@NotNull(message = "Bitte wähle Fahrzeuge aus.")
                            Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> vehicleIds) {
    }

    private final MissionService missions;

    MissionController(MissionService missions) {
        this.missions = missions;
    }

    @PostMapping("/alarm")
    MissionService.AlarmResult alarm(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                     @Valid @RequestBody VehicleSelection body) {
        return missions.alarm(user.id(), id, body.vehicleIds);
    }

    @PostMapping("/recall")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recall(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                @Valid @RequestBody VehicleSelection body) {
        missions.recall(user.id(), id, body.vehicleIds);
    }

    @GetMapping("/travel-times")
    List<MissionService.TravelTime> travelTimes(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return missions.travelTimes(user.id(), id);
    }
}
