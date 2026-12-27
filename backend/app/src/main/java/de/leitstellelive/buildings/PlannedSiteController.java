package de.leitstellelive.buildings;

import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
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
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/planned-sites")
class PlannedSiteController {

    /** @param type Schlüssel des Gebäudetyps, nur beim Anlegen */
    record SiteRequest(String type, @NotBlank(message = "Bitte gib dem Bauplatz einen Namen.")
                       @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                       @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name,
                       @DecimalMin(value = "-90", message = "Ungültige Position.") @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                       @DecimalMin(value = "-180", message = "Ungültige Position.") @DecimalMax(value = "180", message = "Ungültige Position.") double lon) {
        LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    private final PlannedSites sites;
    private final TextFilter filter;

    PlannedSiteController(PlannedSites sites, TextFilter filter) {
        this.sites = sites;
        this.filter = filter;
    }

    @GetMapping
    List<PlannedSites.Site> all(@AuthenticationPrincipal SessionUser user) {
        return sites.of(user.id());
    }

    @PostMapping
    List<PlannedSites.Site> add(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody SiteRequest body) {
        filter.requireClean(body.name);
        sites.add(user.id(), body.type, body.name, body.position(), null, null);
        return sites.of(user.id());
    }

    @PutMapping("/{id}")
    List<PlannedSites.Site> change(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody SiteRequest body) {
        filter.requireClean(body.name);
        sites.change(user.id(), id, body.name, body.position());
        return sites.of(user.id());
    }

    @DeleteMapping("/{id}")
    List<PlannedSites.Site> remove(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        sites.remove(user.id(), id);
        return sites.of(user.id());
    }
}
