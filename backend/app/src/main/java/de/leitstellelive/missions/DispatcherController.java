package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Mode;
import de.leitstellelive.buildings.BuildingService.Rules;
import de.leitstellelive.buildings.BuildingService.Shift;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Organization;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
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
@RequestMapping("/api/v1")
class DispatcherController {

    private final Dispatchers dispatchers;
    private final BuildingService buildings;

    DispatcherController(Dispatchers dispatchers, BuildingService buildings) {
        this.dispatchers = dispatchers;
        this.buildings = buildings;
    }

    @PostMapping("/buildings/{id}/dispatchers")
    Building hire(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return dispatchers.hire(user.id(), id);
    }

    @DeleteMapping("/buildings/{id}/dispatchers/{dispatcher}")
    Building dismiss(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long dispatcher) {
        return dispatchers.dismiss(user.id(), id, dispatcher);
    }

    record CourseRequest(@NotNull @Pattern(regexp = Organization.PATTERN) String org) {
    }

    @PostMapping("/buildings/{id}/dispatchers/{dispatcher}/course")
    Building specialize(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long dispatcher, @Valid @RequestBody CourseRequest body) {
        return dispatchers.specialize(user.id(), id, dispatcher, body.org);
    }

    record RosterRequest(@NotNull Shift shift, boolean lead) {
    }

    @PutMapping("/buildings/{id}/dispatchers/{dispatcher}")
    Building roster(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long dispatcher, @Valid @RequestBody RosterRequest body) {
        return dispatchers.roster(user.id(), id, dispatcher, body.shift, body.lead);
    }

    record RulesRequest(@NotNull Mode mode, @Min(1) @Max(60) int waitMinutes, @NotNull @Size(max = 20) Set<@NotNull @Pattern(regexp = Organization.PATTERN) String> orgs,
                        @Min(0) @Max(20) int reserve, @Min(0) @Max(500) int maxKm, @Min(0) @Max(1_000_000) long minCredits, boolean newMissions, boolean cover) {
    }

    @PutMapping("/buildings/{id}/control/rules")
    Building rules(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody RulesRequest body) {
        return dispatchers.setRules(user.id(), id, new Rules(body.mode, body.waitMinutes, body.orgs, body.reserve, body.maxKm, body.minCredits, body.newMissions, body.cover));
    }

    /** Statistik der eigenen Leitstellen. */
    @GetMapping("/centers")
    List<Dispatchers.Report> reports(@AuthenticationPrincipal SessionUser user) {
        return dispatchers.reports(user.id());
    }

    /** @param centerId zuständige Leitstelle, {@code null}: wieder die nächste */
    record CenterRequest(@NotEmpty @Size(max = 2000) Set<@NotNull Long> stations, Long centerId) {
    }

    @PutMapping("/stations/center")
    List<Building> assign(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CenterRequest body) {
        return buildings.assignCenter(user.id(), body.stations, body.centerId);
    }

    /** Zuletzt automatisch disponierte Einsätze. */
    @GetMapping("/dispatched")
    List<Dispatchers.Entry> log(@AuthenticationPrincipal SessionUser user, @RequestParam(required = false) Long center) {
        return dispatchers.log(user.id(), center);
    }
}
