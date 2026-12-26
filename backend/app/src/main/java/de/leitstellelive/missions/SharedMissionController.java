package de.leitstellelive.missions;

import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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

    private final SharedMissions missions;

    SharedMissionController(SharedMissions missions) {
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
}
