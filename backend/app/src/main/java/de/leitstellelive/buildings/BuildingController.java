package de.leitstellelive.buildings;

import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/buildings")
class BuildingController {

    record BuildRequest(@NotBlank(message = "Gebäudetyp fehlt.") String type,
                        @NotBlank(message = "Bitte gib dem Gebäude einen Namen.")
                        @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                        @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.")
                        String name,
                        @DecimalMin(value = "-90", message = "Ungültige Position.")
                        @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                        @DecimalMin(value = "-180", message = "Ungültige Position.")
                        @DecimalMax(value = "180", message = "Ungültige Position.") double lon) {
    }

    record BuyRequest(@NotBlank(message = "Fahrzeugtyp fehlt.") String type) {
    }

    record ExtendRequest(@NotBlank(message = "Erweiterung fehlt.") String key) {
    }

    private final BuildingService buildings;
    private final VehicleService vehicles;
    private final TextFilter filter;

    BuildingController(BuildingService buildings, VehicleService vehicles, TextFilter filter) {
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.filter = filter;
    }

    @PostMapping
    BuildingService.Building build(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody BuildRequest body) {
        filter.requireClean(body.name);
        return buildings.build(user.id(), body.type, body.name, new LatLon(body.lat, body.lon));
    }

    @PostMapping("/{id}/extensions")
    BuildingService.Building extend(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                    @Valid @RequestBody ExtendRequest body) {
        return buildings.extend(user.id(), id, body.key);
    }

    @PostMapping("/{id}/vehicles")
    Vehicle buyVehicle(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                       @Valid @RequestBody BuyRequest body) {
        return vehicles.buy(user.id(), id, body.type);
    }
}
