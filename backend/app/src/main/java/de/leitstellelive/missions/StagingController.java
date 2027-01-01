package de.leitstellelive.missions;

import de.leitstellelive.missions.StagingService.SendResult;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.StagingAreas.Area;
import de.leitstellelive.vehicles.StagingAreas.Guest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/staging")
class StagingController {

    record NameRequest(@NotBlank(message = "Bitte gib einen Namen ein.")
                       @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                       @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name) {
    }

    record CreateRequest(@NotBlank(message = "Bitte gib einen Namen ein.")
                         @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                         @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name,
                         @NotNull(message = "Der Ort fehlt.") LatLon position) {
    }

    /** @param emergency mit Blaulicht und Horn dorthin */
    record SendRequest(@NotNull(message = "Die Fahrzeuge fehlen.") Set<@NotNull Long> vehicleIds, boolean emergency) {
    }

    record VehiclesRequest(@NotNull(message = "Die Fahrzeuge fehlen.") Set<@NotNull Long> vehicleIds) {
    }

    record CoverRequest(@NotNull(message = "Die Wache fehlt.") Long buildingId, @NotNull(message = "Das Fahrzeug fehlt.") Long vehicleId) {
    }

    private final StagingService staging;
    private final StationCover cover;
    private final TextFilter filter;
    private final RateLimiter limiter;

    StagingController(StagingService staging, StationCover cover, TextFilter filter, RateLimiter limiter) {
        this.limiter = limiter;
        this.staging = staging;
        this.cover = cover;
        this.filter = filter;
    }

    @PostMapping
    Area create(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CreateRequest body) {
        filter.requireClean(body.name);
        return staging.create(user.id(), body.name, body.position);
    }

    @PatchMapping("/{id}")
    Area rename(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody NameRequest body) {
        filter.requireClean(body.name);
        return staging.rename(user.id(), id, body.name);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dissolve(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        staging.dissolve(user.id(), id);
    }

    /** Alle Fahrzeuge dort, im globalen Raum auch die der anderen Spieler. */
    @GetMapping("/{id}/vehicles")
    List<Guest> vehicles(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return staging.guests(user.id(), id);
    }

    /** Leere eigene Wachen und das Fahrzeug, das sich am besten dorthin verlegen lässt. */
    @GetMapping("/gaps")
    List<StationCover.Gap> gaps(@AuthenticationPrincipal SessionUser user) {
        limiter.check("gaps:" + user.id(), 30, Duration.ofMinutes(1));
        return cover.gaps(user.id());
    }

    @PostMapping("/covers")
    Area cover(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CoverRequest body) {
        limiter.check("staging:" + user.id(), 60, Duration.ofMinutes(1));
        return cover.send(user.id(), body.buildingId, body.vehicleId);
    }

    @PostMapping("/{id}/send")
    SendResult send(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody SendRequest body) {
        limiter.check("staging:" + user.id(), 60, Duration.ofMinutes(1));
        return staging.send(user.id(), id, body.vehicleIds, body.emergency);
    }

    @PostMapping("/{id}/recall")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recall(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody VehiclesRequest body) {
        staging.recall(user.id(), id, body.vehicleIds);
    }
}
