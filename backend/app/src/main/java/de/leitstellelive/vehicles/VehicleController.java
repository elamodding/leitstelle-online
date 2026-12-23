package de.leitstellelive.vehicles;

import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class VehicleController {

    record RenameRequest(@NotBlank(message = "Bitte gib einen Funkrufnamen ein.")
                         @Size(max = 60, message = "Der Funkrufname darf höchstens 60 Zeichen haben.")
                         @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.")
                         String callsign) {
    }

    record StationRequest(@NotNull(message = "Die Wache fehlt.") Long buildingId) {
    }

    private final VehicleService vehicles;
    private final TextFilter filter;

    VehicleController(VehicleService vehicles, TextFilter filter) {
        this.vehicles = vehicles;
        this.filter = filter;
    }

    @GetMapping("/api/v1/vehicles/{id}/missions")
    List<VehicleService.MissionEntry> history(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return vehicles.history(user.id(), id);
    }

    @PutMapping("/api/v1/vehicles/{id}/station")
    Vehicle relocate(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                     @Valid @RequestBody StationRequest body) {
        return vehicles.relocate(user.id(), id, body.buildingId);
    }

    @PatchMapping("/api/v1/vehicles/{id}")
    Vehicle rename(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                   @Valid @RequestBody RenameRequest body) {
        filter.requireClean(body.callsign);
        return vehicles.rename(user.id(), id, body.callsign);
    }
}
