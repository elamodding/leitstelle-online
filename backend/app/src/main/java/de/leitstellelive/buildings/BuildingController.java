package de.leitstellelive.buildings;

import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.staff.SalaryService;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/buildings")
class BuildingController {

    /**
     * @param vehicle   erstes Fahrzeug, wird gleich bezahlt und kommt mit der fertigen Wache, fehlt für eine leere Wache
     * @param area      gewählter Fachbereich, nur mit Fahrzeug und bei Gebäuden mit dieser Auswahl
     * @param volunteer Freiwillige Feuerwehr statt Berufsfeuerwehr
     * @param kind      Art der Wache, z. B. Werkfeuerwehr, siehe {@code Catalog.Extension#atBuild}
     * @param control   ILS oder IRLS, nur bei einer Leitstelle
     */
    record BuildRequest(@NotBlank(message = "Gebäudetyp fehlt.") String type,
                        @NotBlank(message = "Bitte gib dem Gebäude einen Namen.")
                        @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                        @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.")
                        String name,
                        @DecimalMin(value = "-90", message = "Ungültige Position.")
                        @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                        @DecimalMin(value = "-180", message = "Ungültige Position.")
                        @DecimalMax(value = "180", message = "Ungültige Position.") double lon,
                        String vehicle, String area, boolean volunteer, String kind,
                        @Pattern(regexp = "ILS|IRLS", message = "Bitte wähle ILS oder IRLS.") String control) {
    }

    record NameRequest(@NotBlank(message = "Bitte gib dem Gebäude einen Namen.")
                       @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                       @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name) {
    }

    record ControlRequest(@NotNull(message = "Die Bezeichnung fehlt.") @Pattern(regexp = "ILS|IRLS", message = "Bitte wähle ILS oder IRLS.") String kind) {
    }

    record StaffingRequest(@NotNull(message = "Die Angabe fehlt.") Boolean volunteer) {
    }

    /** @param airHorn Presslufthorn gegen Aufpreis, nur bei Typen mit dieser Auswahl */
    record BuyRequest(@NotBlank(message = "Fahrzeugtyp fehlt.") String type, boolean airHorn) {
    }

    record SeveralRequest(@NotBlank(message = "Fahrzeugtyp fehlt.") String type, boolean airHorn,
                          @Min(value = 1, message = "Mindestens 1.") @Max(value = 20, message = "Höchstens 20 auf einmal.") int count) {
    }

    /** @param fee Kosten, die dem Spieler angezeigt wurden */
    record RelocateRequest(@DecimalMin(value = "-90", message = "Ungültige Position.")
                           @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                           @DecimalMin(value = "-180", message = "Ungültige Position.")
                           @DecimalMax(value = "180", message = "Ungültige Position.") double lon, long fee) {
    }

    record ExtendRequest(@NotBlank(message = "Erweiterung fehlt.") String key) {
    }

    /** @param key gebaute Spezialisierung, fehlt für alle Einsätze */
    record SpecializationRequest(String key) {
    }

    private final BuildingService buildings;
    private final ConstructionService constructions;
    private final VehicleService vehicles;
    private final SalaryService salaries;
    private final TextFilter filter;
    private final DismantleService dismantling;

    BuildingController(BuildingService buildings, ConstructionService constructions, VehicleService vehicles,
                       SalaryService salaries, TextFilter filter, DismantleService dismantling) {
        this.dismantling = dismantling;
        this.buildings = buildings;
        this.constructions = constructions;
        this.vehicles = vehicles;
        this.salaries = salaries;
        this.filter = filter;
    }

    @PostMapping
    BuildingService.Building build(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody BuildRequest body) {
        filter.requireClean(body.name);
        BuildingService.Building building = constructions.build(user.id(), body.type, body.name, new LatLon(body.lat, body.lon), body.volunteer, body.kind,
                body.vehicle == null ? null : type -> vehicles.requireStarter(user.id(), type, body.area,
                        body.vehicle));
        return body.control == null || building.control() == null ? building
                : buildings.setControlKind(user.id(), building.id(), body.control);
    }

    @PutMapping("/{id}/name")
    BuildingService.Building rename(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody NameRequest body) {
        filter.requireClean(body.name);
        return constructions.rename(user.id(), id, body.name);
    }

    @PutMapping("/{id}/staffing")
    BuildingService.Building staffing(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                      @Valid @RequestBody StaffingRequest body) {
        return salaries.setVolunteer(user.id(), id, body.volunteer);
    }

    @PutMapping("/{id}/control")
    BuildingService.Building control(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                     @Valid @RequestBody ControlRequest body) {
        return buildings.setControlKind(user.id(), id, body.kind);
    }

    @PostMapping("/{id}/extensions")
    BuildingService.Building extend(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                    @Valid @RequestBody ExtendRequest body) {
        return constructions.extend(user.id(), id, body.key);
    }

    /** Was es beim Rückbau oder beim Abbruch des Baus zurückgibt. */
    @GetMapping("/{id}/extensions/{key}/removal")
    DismantleService.Removal removal(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable String key) {
        return dismantling.removal(user.id(), id, key);
    }

    /** @param refund Erstattung, die dem Spieler angezeigt wurde */
    @DeleteMapping("/{id}/extensions/{key}")
    BuildingService.Building removeExtension(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable String key, @RequestParam long refund) {
        return dismantling.remove(user.id(), id, key, refund);
    }

    @PutMapping("/{id}/specialization")
    BuildingService.Building specialize(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                        @RequestBody SpecializationRequest body) {
        return buildings.specialize(user.id(), id, body.key);
    }

    @PostMapping("/{id}/level")
    BuildingService.Building raise(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return constructions.raise(user.id(), id);
    }

    @PostMapping("/{id}/constructions/{construction}/skip")
    BuildingService.Building skip(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                  @PathVariable long construction) {
        return constructions.skip(user.id(), id, construction);
    }

    @GetMapping("/{id}/duties")
    List<DutyPlan.Duty> duties(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return buildings.duties(user.id(), id);
    }

    @GetMapping("/{id}/demolition")
    ConstructionService.Demolition demolition(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return constructions.demolition(user.id(), id);
    }

    @GetMapping("/{id}/relocation")
    ConstructionService.Relocation relocation(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return constructions.relocation(user.id(), id);
    }

    /** Verschiebt ein falsch platziertes Gebäude. */
    @PutMapping("/{id}/position")
    BuildingService.Building relocate(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                      @Valid @RequestBody RelocateRequest body) {
        return constructions.relocate(user.id(), id, new LatLon(body.lat, body.lon), body.fee);
    }

    /** @param fee Kosten, die dem Spieler angezeigt wurden */
    @DeleteMapping("/{id}")
    void demolish(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestParam long fee) {
        constructions.demolish(user.id(), id, fee);
    }

    @PostMapping("/{id}/vehicles")
    Vehicle buyVehicle(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                       @Valid @RequestBody BuyRequest body) {
        return vehicles.buy(user.id(), id, body.type, body.airHorn);
    }

    @PostMapping("/{id}/vehicles/several")
    List<Vehicle> buyVehicles(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody SeveralRequest body) {
        return vehicles.buy(user.id(), id, body.type, body.airHorn, body.count);
    }
}
