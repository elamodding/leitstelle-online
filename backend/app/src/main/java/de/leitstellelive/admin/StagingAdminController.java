package de.leitstellelive.admin;

import static de.leitstellelive.admin.Permission.LIVE_STAGING;
import static de.leitstellelive.admin.Permission.LIVE_VIEW;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.missions.StagingService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.StagingAreas.Area;
import de.leitstellelive.vehicles.StagingAreas.Guest;
import de.leitstellelive.vehicles.StagingAreas.Planned;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Globale Bereitstellungsräume: einrichten, laufenden Lagen zuordnen, umbenennen und auflösen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin")
class StagingAdminController {

    private static final String NAME_MISSING = "Bitte gib einen Namen ein.";
    private static final String NAME_LONG = "Der Name darf höchstens 60 Zeichen haben.";
    private static final String NO_CONTROLS = "Steuerzeichen sind nicht erlaubt.";

    /** @param missionId gehört zu dieser laufenden globalen Lage, ohne sie bleibt er, bis das Team ihn auflöst */
    record CreateRequest(@NotBlank(message = NAME_MISSING) @Size(max = 60, message = NAME_LONG)
                         @Pattern(regexp = "\\P{Cntrl}*", message = NO_CONTROLS) String name,
                         @NotNull(message = "Der Ort fehlt.") LatLon position, Long missionId) {
    }

    record EditRequest(@NotBlank(message = NAME_MISSING) @Size(max = 60, message = NAME_LONG)
                       @Pattern(regexp = "\\P{Cntrl}*", message = NO_CONTROLS) String name, boolean keep) {
    }

    /** @param stagingId {@code null} für keinen */
    record AssignRequest(Long stagingId) {
    }

    record Overview(Area area, List<Planned> planned, List<Guest> vehicles) {
    }

    private final StagingService staging;
    private final StagingAreas areas;
    private final AuditService audit;

    StagingAdminController(StagingService staging, StagingAreas areas, AuditService audit) {
        this.staging = staging;
        this.areas = areas;
        this.audit = audit;
    }

    @GetMapping("/staging")
    @Requires(LIVE_VIEW)
    List<Overview> list() {
        return areas.globals().stream().map(a -> new Overview(a, areas.planned(a.id()), areas.guests(a.id()))).toList();
    }

    @PostMapping("/staging")
    @Requires(LIVE_STAGING)
    Area create(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody CreateRequest body) {
        Area area = staging.createGlobal(body.name, body.position, body.missionId);
        audit.log(admin, "Globalen Bereitstellungsraum eingerichtet", target(area), body);
        return area;
    }

    @PutMapping("/staging/{id}")
    @Requires(LIVE_STAGING)
    void edit(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody EditRequest body) {
        Area before = find(id);
        staging.editGlobal(id, body.name, body.keep);
        audit.log(admin, "Globalen Bereitstellungsraum geändert", target(before), body);
    }

    @DeleteMapping("/staging/{id}")
    @Requires(LIVE_STAGING)
    void dissolve(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Area before = find(id);
        staging.dissolveGlobal(id);
        audit.log(admin, "Globalen Bereitstellungsraum aufgelöst", target(before), null);
    }

    @PutMapping("/missions/{id}/staging")
    @Requires(LIVE_STAGING)
    void assign(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody AssignRequest body) {
        String name = body.stagingId == null ? null : find(body.stagingId).name();
        staging.assign(id, body.stagingId);
        audit.log(admin, body.stagingId == null ? "Bereitstellungsraum von Lage gelöst" : "Bereitstellungsraum für Lage gewählt",
                new Target("mission", id, name), body);
    }

    private Area find(long id) {
        return areas.find(id).filter(Area::global).orElseThrow(() -> ApiException.notFound("Diesen Bereitstellungsraum gibt es nicht mehr."));
    }

    private static Target target(Area area) {
        return new Target("staging", area.id(), area.name());
    }
}
