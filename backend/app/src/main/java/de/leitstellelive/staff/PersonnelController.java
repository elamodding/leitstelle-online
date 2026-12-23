package de.leitstellelive.staff;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.staff.PersonnelRepository.Member;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class PersonnelController {

    record HireRequest(@Min(value = 1, message = "Bitte stelle mindestens eine Person ein.")
                       @Max(value = 50, message = "Mehr als 50 Personen auf einmal gehen nicht.") int count) {
    }

    record DismissRequest(@NotEmpty(message = "Bitte wähle mindestens eine Person aus.")
                          @Size(max = 200, message = "Das sind zu viele Personen auf einmal.")
                          Set<@NotNull(message = "Ungültige Person.") Long> ids) {
    }

    record CrewRequest(@NotNull(message = "Die Besatzung fehlt.")
                       @Size(max = 50, message = "Das sind zu viele Personen auf einmal.")
                       Set<@NotNull(message = "Ungültige Person.") Long> ids) {
    }

    record ServiceRequest(@NotNull(message = "Die Angabe fehlt.") Boolean outOfService) {
    }

    record CourseRequest(@NotBlank(message = "Der Lehrgang fehlt.") String training,
                         @NotEmpty(message = "Bitte wähle mindestens eine Person aus.")
                         @Size(max = 200, message = "Das sind zu viele Personen auf einmal.")
                         Set<@NotNull(message = "Ungültige Person.") Long> ids) {
    }

    private final PersonnelService personnel;
    private final CourseService courses;

    PersonnelController(PersonnelService personnel, CourseService courses) {
        this.personnel = personnel;
        this.courses = courses;
    }

    @GetMapping("/personnel")
    List<Member> all(@AuthenticationPrincipal SessionUser user) {
        return personnel.ofUser(user.id());
    }

    @PostMapping("/buildings/{id}/personnel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void hire(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody HireRequest body) {
        personnel.hire(user.id(), id, body.count);
    }

    @PostMapping("/buildings/{id}/personnel/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dismiss(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                 @Valid @RequestBody DismissRequest body) {
        personnel.dismiss(user.id(), id, body.ids);
    }

    @PostMapping("/buildings/{id}/courses")
    Building startCourse(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                         @Valid @RequestBody CourseRequest body) {
        return courses.start(user.id(), id, body.training, body.ids);
    }

    @PutMapping("/vehicles/{id}/crew")
    Vehicle crew(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                 @Valid @RequestBody CrewRequest body) {
        return personnel.assign(user.id(), id, body.ids);
    }

    @PostMapping("/vehicles/{id}/crew/auto")
    Vehicle autoCrew(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return personnel.autoAssign(user.id(), id);
    }

    @PutMapping("/vehicles/{id}/service")
    Vehicle service(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                    @Valid @RequestBody ServiceRequest body) {
        return personnel.setOutOfService(user.id(), id, body.outOfService);
    }
}
