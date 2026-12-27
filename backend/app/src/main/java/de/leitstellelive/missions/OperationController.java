package de.leitstellelive.missions;

import de.leitstellelive.missions.Operations.Guard;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Kontrollstellen, Übungen und Streifenfahrten. */
@RestController
@RequestMapping("/api/v1")
class OperationController {

    record CheckpointRequest(long buildingId, @NotNull(message = "Es fehlt, wer kontrolliert.") Guard guard,
                             @Min(value = 2, message = "Mindestens 2 Fahrzeuge.") @Max(value = 6, message = "Höchstens 6 Fahrzeuge.") int vehicles,
                             int minutes) {
    }

    record ExerciseRequest(long buildingId, @NotBlank(message = "Bitte wähle einen Einsatz.") String template) {
    }

    record PatrolRequest(@NotBlank(message = "Bitte gib der Strecke einen Namen.") @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.") String name,
                         @NotNull(message = "Die Punkte fehlen.") @Size(max = 50, message = "Zu viele Punkte.") List<@NotNull(message = "Ungültiger Punkt.") LatLon> points) {
    }

    record PointsRequest(@NotNull(message = "Die Punkte fehlen.") @Size(max = 50, message = "Zu viele Punkte.") List<@NotNull(message = "Ungültiger Punkt.") LatLon> points) {
    }

    record StartRequest(@NotEmpty(message = "Bitte wähle Fahrzeuge aus.") @Size(max = 20, message = "Höchstens 20 Fahrzeuge auf einmal.") Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> vehicleIds,
                        @Min(value = 1, message = "Mindestens eine Runde.") @Max(value = 10, message = "Höchstens 10 Runden.") int rounds) {
    }

    record StopRequest(@NotEmpty(message = "Bitte wähle Fahrzeuge aus.") @Size(max = 200, message = "Zu viele Fahrzeuge.") Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> vehicleIds) {
    }

    record Created(long id) {
    }

    private final Operations operations;
    private final PatrolService patrols;
    private final VehicleService vehicles;
    private final RateLimiter limiter;

    OperationController(Operations operations, PatrolService patrols, VehicleService vehicles, RateLimiter limiter) {
        this.operations = operations;
        this.patrols = patrols;
        this.vehicles = vehicles;
        this.limiter = limiter;
    }

    @PostMapping("/operations/checkpoint")
    Created checkpoint(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CheckpointRequest body) {
        return new Created(operations.checkpoint(user.id(), body.buildingId, body.guard, body.vehicles, body.minutes));
    }

    @PostMapping("/operations/exercise")
    Created exercise(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody ExerciseRequest body) {
        return new Created(operations.exercise(user.id(), body.buildingId, body.template));
    }

    @DeleteMapping("/operations/{missionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void end(@AuthenticationPrincipal SessionUser user, @PathVariable long missionId) {
        operations.end(user.id(), missionId);
    }

    @PostMapping("/patrols/preview")
    PatrolService.Preview preview(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody PointsRequest body) {
        limiter.check("patrol:" + user.id(), 60, Duration.ofMinutes(1));
        return patrols.preview(body.points);
    }

    /** @param id 0 für eine neue Strecke */
    @PostMapping("/patrols/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void save(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody PatrolRequest body) {
        limiter.check("patrol:" + user.id(), 60, Duration.ofMinutes(1));
        patrols.save(user.id(), id, body.name, body.points);
    }

    @DeleteMapping("/patrols/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        patrols.delete(user.id(), id);
    }

    @PostMapping("/patrols/{id}/start")
    PatrolService.Started start(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody StartRequest body) {
        limiter.check("patrol:" + user.id(), 60, Duration.ofMinutes(1));
        return patrols.start(user.id(), id, body.vehicleIds, body.rounds);
    }

    @PostMapping("/patrols/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void stop(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody StopRequest body) {
        patrols.stop(user.id(), body.vehicleIds, vehicles);
    }
}
