package de.leitstellelive.missions;

import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Freigabe für den Verbund und Großlagen. */
@RestController
@RequestMapping("/api/v1")
class SharedMissionController {

    record MajorRequest(@NotBlank(message = "Die Großlage fehlt.") String template,
                        @DecimalMin(value = "-90", message = "Ungültige Position.")
                        @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                        @DecimalMin(value = "-180", message = "Ungültige Position.")
                        @DecimalMax(value = "180", message = "Ungültige Position.") double lon) {
    }

    /** @param radius in Metern, @param price der angezeigte Preis */
    record EventRequest(@NotBlank(message = "Gib dem Event einen Namen.") @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                        @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name,
                        @DecimalMin(value = "-90", message = "Ungültige Position.")
                        @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                        @DecimalMin(value = "-180", message = "Ungültige Position.")
                        @DecimalMax(value = "180", message = "Ungültige Position.") double lon, int radius, int minutes, long price) {
    }

    private final SharedMissions missions;
    private final AllianceEvents events;

    SharedMissionController(SharedMissions missions, AllianceEvents events) {
        this.events = events;
        this.missions = missions;
    }

    @PostMapping("/missions/{id}/share")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void share(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        missions.share(user.id(), id);
    }

    @DeleteMapping("/missions/{id}/share")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unshare(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        missions.unshare(user.id(), id);
    }

    @PostMapping("/alliance/major-missions")
    Map<String, Long> start(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody MajorRequest body) {
        return Map.of("id", missions.startMajor(user.id(), body.template, new LatLon(body.lat, body.lon)));
    }

    @DeleteMapping("/alliance/major-missions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void abort(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        missions.abortMajor(user.id(), id);
    }

    @GetMapping("/alliance/events")
    AllianceEvents.Overview events(@AuthenticationPrincipal SessionUser user) {
        return events.of(user.id());
    }

    @PostMapping("/alliance/events")
    AllianceEvents.Overview startEvent(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody EventRequest body) {
        events.start(user.id(), new AllianceEvents.Plan(body.name, new LatLon(body.lat, body.lon), body.radius, body.minutes), body.price);
        return events.of(user.id());
    }

    @DeleteMapping("/alliance/events/running")
    AllianceEvents.Overview stopEvent(@AuthenticationPrincipal SessionUser user) {
        events.stop(user.id());
        return events.of(user.id());
    }
}
