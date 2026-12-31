package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.staff.GlobalSchools;
import de.leitstellelive.staff.GlobalSchools.Plan;
import de.leitstellelive.staff.GlobalSchools.School;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Globale Schulen des Teams: Standort, Lehrgänge, Zeiten und Preise. */
@RestController
@RequestMapping("/api/v1/admin/global-schools")
@Requires(Permission.CONTENT)
public class GlobalSchoolController {

    private static final int DAY = 1440;

    record PlanRequest(Long id, @NotBlank(message = "Der Lehrgang fehlt.") String training,
                       @Min(value = 1, message = "Ein Lehrgang hat 1 bis 1000 Plätze.") @Max(value = 1000, message = "Ein Lehrgang hat 1 bis 1000 Plätze.") int seats,
                       @Min(value = 0, message = "Der Preis darf nicht negativ sein.") @Max(value = 10_000_000, message = "Der Preis geht bis 10.000.000 Credits.") long price,
                       @Min(value = 0, message = "Die Uhrzeit ist ungültig.") @Max(value = DAY - 1, message = "Die Uhrzeit ist ungültig.") int firstMinute,
                       @Min(value = 15, message = "Lehrgänge beginnen alle 15 Minuten bis einmal am Tag.") @Max(value = DAY, message = "Lehrgänge beginnen alle 15 Minuten bis einmal am Tag.") int everyMinutes,
                       @Min(value = 1, message = "Der Unterricht dauert 1 Minute bis 12 Stunden.") @Max(value = 720, message = "Der Unterricht dauert 1 Minute bis 12 Stunden.") int durationMinutes) {
        Plan plan() {
            if (DAY % everyMinutes != 0) {
                throw ApiException.badRequest("Der Abstand muss einen Tag ohne Rest teilen, zum Beispiel 60, 120 oder 360 Minuten.");
            }
            return new Plan(id, training, seats, price, firstMinute, everyMinutes, durationMinutes);
        }
    }

    record SchoolRequest(@NotBlank(message = "Der Gebäudetyp fehlt.") String type,
                         @NotBlank(message = "Der Name fehlt.") @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                         @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name,
                         @Min(value = -90, message = "Ungültige Position.") @Max(value = 90, message = "Ungültige Position.") double lat,
                         @Min(value = -180, message = "Ungültige Position.") @Max(value = 180, message = "Ungültige Position.") double lon,
                         boolean active, @NotNull(message = "Die Lehrgänge fehlen.") @Size(max = 100, message = "Höchstens 100 Lehrgänge sind möglich.")
                         List<@NotNull(message = "Ungültiger Lehrgang.") @Valid PlanRequest> plans) {
    }

    private final GlobalSchools schools;
    private final BuildingService buildings;
    private final AuditService audit;
    private final TransactionTemplate tx;

    GlobalSchoolController(GlobalSchools schools, BuildingService buildings, AuditService audit, TransactionTemplate tx) {
        this.schools = schools;
        this.buildings = buildings;
        this.audit = audit;
        this.tx = tx;
    }

    @GetMapping
    List<School> all() {
        return schools.all();
    }

    @PostMapping
    @Requires(Permission.CONTENT_SCHOOLS)
    School build(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody SchoolRequest body) {
        return save(admin, null, body);
    }

    @PutMapping("/{id}")
    @Requires(Permission.CONTENT_SCHOOLS)
    School change(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody SchoolRequest body) {
        return save(admin, id, body);
    }

    private School save(SessionUser admin, Long id, SchoolRequest body) {
        List<Plan> plans = body.plans.stream().map(PlanRequest::plan).toList();
        // Der Bauplatz wird vor der Transaktion geprüft, denn das fragt den Routing-Dienst.
        // Bleibt die Schule stehen, muss sie sich auch ohne ihn schließen lassen.
        LatLon position = new LatLon(body.lat, body.lon);
        var site = Optional.ofNullable(id).flatMap(schools::find).filter(s -> s.position().equals(position)).flatMap(s -> buildings.keepSchool(body.type, s.typeId(),
                position, s.place())).orElseGet(() -> buildings.planSchool(body.type, position));
        return tx.execute(status -> {
            School before = id == null ? null : schools.find(id).orElse(null);
            School after = schools.save(id, site, body.name.trim(), body.active, plans);
            log(admin, id == null ? "Globale Schule gebaut" : "Globale Schule geändert", after, before, after);
            return after;
        });
    }

    @DeleteMapping("/{id}")
    @Requires(Permission.CONTENT_SCHOOLS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        School before = schools.delete(id);
        log(admin, "Globale Schule abgerissen", before, before, null);
    }

    private void log(SessionUser admin, String action, School school, School before, School after) {
        audit.log(admin, action, new Target("global-school", school.id(), school.name()), null, before, after);
    }
}
