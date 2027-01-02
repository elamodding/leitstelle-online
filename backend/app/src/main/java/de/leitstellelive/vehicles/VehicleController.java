package de.leitstellelive.vehicles;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import de.leitstellelive.content.Catalog.Refit;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    record EquipmentRequest(@NotBlank(message = "Die Ausrüstung fehlt.") String type,
                            @Min(value = 1, message = "Mindestens 1.") @Max(value = 20, message = "Höchstens 20 auf einmal.") Integer count) {
    }

    /** @param equipment alles, was das Fahrzeug mitnimmt */
    record ArrangeRequest(@NotNull @Size(max = 50) List<@NotNull Long> equipment) {
    }

    /** @param vehicleId fehlt zum Abladen */
    record LoadRequest(Long vehicleId) {
    }

    private final VehicleService vehicles;
    private final EquipmentService equipment;
    private final TextFilter filter;
    private final RefitService refits;
    private final PrealertService prealerts;

    VehicleController(VehicleService vehicles, EquipmentService equipment, TextFilter filter, RefitService refits, PrealertService prealerts) {
        this.vehicles = vehicles;
        this.equipment = equipment;
        this.filter = filter;
        this.refits = refits;
        this.prealerts = prealerts;
    }

    @PostMapping("/api/v1/buildings/{id}/equipment")
    Building buyEquipment(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                          @Valid @RequestBody EquipmentRequest body) {
        return equipment.buy(user.id(), id, body.type, body.count == null ? 1 : body.count);
    }

    @PutMapping("/api/v1/equipment/{id}/vehicle")
    Building load(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody LoadRequest body) {
        return equipment.load(user.id(), id, body.vehicleId);
    }

    @PutMapping("/api/v1/vehicles/{id}/equipment")
    Building arrange(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody ArrangeRequest body) {
        return equipment.arrange(user.id(), id, body.equipment);
    }

    @GetMapping("/api/v1/equipment/{id}/resale")
    Resale.Offer equipmentResale(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return equipment.resale(user.id(), id);
    }

    @DeleteMapping("/api/v1/equipment/{id}")
    Building sellEquipment(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestParam(required = false) Long price) {
        return equipment.sell(user.id(), id, price);
    }

    @GetMapping("/api/v1/vehicles/{id}/resale")
    Resale.Offer resale(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return vehicles.resale(user.id(), id);
    }

    @DeleteMapping("/api/v1/vehicles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void sell(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestParam long price) {
        vehicles.sell(user.id(), id, price);
    }

    /** Stellt ein langsames Fahrzeug auf einen Tieflader, den künftig ein Lkw zieht. */
    @PostMapping("/api/v1/vehicles/{id}/trailer")
    Building loadOnTrailer(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return vehicles.loadOnTrailer(user.id(), id);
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

    /** Rüstet ein Presslufthorn nach. */
    @PostMapping("/api/v1/vehicles/{id}/air-horn")
    Vehicle fitAirHorn(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return vehicles.fitAirHorn(user.id(), id);
    }

    /**
     * @param targets so viel Prozent mehr als ab Werk soll es danach je Umrüstung sein
     * @param cost    Preis, den der Spieler gesehen hat
     */
    record RefitRequest(@NotNull(message = "Die Art der Umrüstung fehlt.") Map<Refit, Integer> targets, @NotNull(message = "Der Preis fehlt.") Long cost) {
    }

    /** Was sich im Feuerwehrtechnischen Zentrum verbessern lässt. */
    @GetMapping("/api/v1/vehicles/{id}/refit")
    RefitService.Overview refits(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return refits.of(user.id(), id);
    }

    @PostMapping("/api/v1/vehicles/{id}/refit")
    RefitService.Overview refit(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody RefitRequest body) {
        return refits.start(user.id(), id, body.targets, body.cost);
    }

    @DeleteMapping("/api/v1/vehicles/{id}/refit")
    RefitService.Overview cancelRefit(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return refits.cancel(user.id(), id);
    }

    /** @param on {@code false} hebt den Voralarm auf */
    record PrealertRequest(@NotNull(message = "Die Fahrzeuge fehlen.") @Size(min = 1, max = 200, message = "Zwischen 1 und 200 Fahrzeuge.")
                           List<@NotNull Long> vehicleIds, boolean on) {
    }

    /** Voralarm: Die Besatzungen machen sich schon fertig. Antwort: die geänderten Fahrzeuge. */
    @PutMapping("/api/v1/vehicles/prealert")
    List<Vehicle> prealert(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody PrealertRequest body) {
        return body.on ? prealerts.call(user.id(), body.vehicleIds) : prealerts.cancel(user.id(), body.vehicleIds);
    }

    record PartnerRequest(Long partnerId) {
    }

    /** Koppelt es fest an ein anderes, ohne {@code partnerId} endet die Kopplung. */
    @PutMapping("/api/v1/vehicles/{id}/partner")
    Vehicle pair(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody PartnerRequest body) {
        return vehicles.pair(user.id(), id, body.partnerId);
    }

    record RenumberRequest(boolean all) {
    }

    record Renumbered(int changed) {
    }

    /** Vergibt die Funkrufnamen aller eigenen Fahrzeuge neu, mit {@code all} auch die selbst geschriebenen. */
    @PostMapping("/api/v1/vehicles/callsigns")
    Renumbered renumber(@AuthenticationPrincipal SessionUser user, @RequestBody RenumberRequest body) {
        return new Renumbered(vehicles.renumber(user.id(), body.all));
    }

    @PatchMapping("/api/v1/vehicles/{id}")
    Vehicle rename(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                   @Valid @RequestBody RenameRequest body) {
        filter.requireClean(body.callsign);
        return vehicles.rename(user.id(), id, body.callsign);
    }
}
