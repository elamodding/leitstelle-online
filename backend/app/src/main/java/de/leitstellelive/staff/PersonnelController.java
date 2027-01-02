package de.leitstellelive.staff;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.staff.PersonnelRepository.Member;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.DutyHours;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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

    record DismissRequest(@NotEmpty(message = "Bitte wähle mindestens eine Person aus.")
                          @Size(max = 200, message = "Das sind zu viele Personen auf einmal.")
                          Set<@NotNull(message = "Ungültige Person.") Long> ids) {
    }

    /** @param fee Gebühr, die der Spieler gesehen und bestätigt hat */
    record MoveRequest(@NotEmpty(message = "Bitte wähle mindestens eine Person aus.")
                       @Size(max = 200, message = "Das sind zu viele Personen auf einmal.")
                       Set<@NotNull(message = "Ungültige Person.") Long> ids,
                       @NotNull(message = "Das Fahrzeug fehlt.") Long vehicleId,
                       @NotNull(message = "Die Wache fehlt.") Long targetId, @Min(0) long fee) {
    }

    record GrantRequest(@Min(value = 1, message = "Bitte gib mindestens eine Person an.")
                        @Max(value = 200, message = "Das sind zu viele Personen auf einmal.") int count,
                        @NotNull(message = "Die Ausbildungen fehlen.") @Size(max = 100, message = "Das sind zu viele Ausbildungen.")
                        Set<@NotBlank(message = "Ungültige Ausbildung.") String> trainings) {
    }

    record TeachRequest(@NotBlank(message = "Die Ausbildung fehlt.") String training,
                        @NotEmpty(message = "Bitte wähle mindestens eine Person aus.")
                        @Size(max = 200, message = "Das sind zu viele Personen auf einmal.")
                        Set<@NotNull(message = "Ungültige Person.") Long> ids) {
    }

    record CrewRequest(@NotNull(message = "Die Besatzung fehlt.")
                       @Size(max = 50, message = "Das sind zu viele Personen auf einmal.")
                       Set<@NotNull(message = "Ungültige Person.") Long> ids) {
    }

    record ServiceRequest(@NotNull(message = "Die Angabe fehlt.") Boolean outOfService) {
    }

    /** Ohne {@code days} rund um die Uhr. */
    record DutyRequest(List<DutyHours.Day> days, ShiftService.Scope scope) {
    }

    record CourseRequest(@NotBlank(message = "Der Lehrgang fehlt.") String training,
                         @NotEmpty(message = "Bitte wähle mindestens eine Person aus.")
                         @Size(max = 200, message = "Das sind zu viele Personen auf einmal.")
                         Set<@NotNull(message = "Ungültige Person.") Long> ids,
                         @NotEmpty(message = "Bitte wähle ein Fahrzeug aus, das die Teilnehmer zur Schule bringt.")
                         @Size(max = 20, message = "Das sind zu viele Fahrzeuge auf einmal.")
                         Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> vehicleIds,
                         @Min(value = 0, message = "Die Anmeldung kann nicht in der Vergangenheit enden.")
                         @Max(value = 1440, message = "Die Anmeldung bleibt höchstens 1 Tag offen.") int waitMinutes,
                         boolean shared, @Min(0) Long fee, String followUp, @Min(0) Long followUpPrice) {
    }

    record JoinRequest(@NotEmpty(message = "Bitte wähle mindestens eine Person aus.")
                       @Size(max = 200, message = "Das sind zu viele Personen auf einmal.")
                       Set<@NotNull(message = "Ungültige Person.") Long> ids,
                       @NotEmpty(message = "Bitte wähle ein Fahrzeug aus, das die Teilnehmer zur Schule bringt.")
                       @Size(max = 20, message = "Das sind zu viele Fahrzeuge auf einmal.")
                       Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> vehicleIds, String followUp, @Min(0) Long followUpPrice) {
    }

    /** Ohne {@code training} fahren die eigenen Leute nach dem Lehrgang heim. */
    record FollowUpRequest(String training, @Min(0) Long price) {
    }

    record SharingRequest(@Min(value = 0, message = "Ungültige Anzahl an Lehrsälen.") int rooms,
                          @Min(value = 0, message = "Die Gebühr kann nicht negativ sein.") long fee) {
    }

    private final PersonnelService personnel;
    private final CourseService courses;
    private final ShiftService shifts;
    private final StaffMoves moves;
    private final StandbyLeaders standby;
    private final VehicleService vehicles;

    PersonnelController(PersonnelService personnel, CourseService courses, ShiftService shifts, VehicleService vehicles, StandbyLeaders standby, StaffMoves moves) {
        this.standby = standby;
        this.vehicles = vehicles;
        this.personnel = personnel;
        this.courses = courses;
        this.shifts = shifts;
        this.moves = moves;
    }

    @GetMapping("/personnel")
    List<Member> all(@AuthenticationPrincipal SessionUser user) {
        return personnel.ofUser(user.id());
    }

    @PostMapping("/buildings/{id}/personnel/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dismiss(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                 @Valid @RequestBody DismissRequest body) {
        personnel.dismiss(user.id(), id, body.ids);
    }

    @PostMapping("/buildings/{id}/personnel/move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void move(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody MoveRequest body) {
        moves.start(user.id(), id, body.targetId, body.vehicleId, body.ids, body.fee);
    }

    /** Nur für Social-Media-Accounts. */
    @PostMapping("/buildings/{id}/personnel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void grant(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody GrantRequest body) {
        personnel.grantSelf(user.id(), id, body.count, List.copyOf(body.trainings));
    }

    /** Nur für Social-Media-Accounts. */
    @PostMapping("/personnel/trainings")
    Map<String, Integer> teach(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody TeachRequest body) {
        return Map.of("count", personnel.teachSelf(user.id(), body.training, body.ids));
    }

    /** Antwort: die Schule, bei einer freigegebenen Schule eines anderen Spielers nichts. */
    @PostMapping("/buildings/{id}/courses")
    ResponseEntity<Building> startCourse(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                         @Valid @RequestBody CourseRequest body) {
        return own(user, courses.start(user.id(), id, body.training, body.ids, body.vehicleIds, body.waitMinutes, body.shared, body.fee, CourseService.Wish.of(body.followUp, body.followUpPrice)));
    }

    /** Schulen anderer Mitglieder mit freigegebenen Lehrsälen oder offenen Lehrgängen. */
    @GetMapping("/alliance/schools")
    List<CourseService.School> schools(@AuthenticationPrincipal SessionUser user) {
        return courses.sharedWith(user.id());
    }

    /** Offene Lehrgänge des Verbunds, auch die eigenen. */
    @GetMapping("/alliance/courses")
    List<CourseService.OpenCourse> openCourses(@AuthenticationPrincipal SessionUser user) {
        return courses.openFor(user.id());
    }

    @PostMapping("/courses/{id}/share")
    ResponseEntity<Building> openCourse(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return own(user, courses.open(user.id(), id));
    }

    @PostMapping("/courses/{id}/participants")
    ResponseEntity<Building> joinCourse(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                        @Valid @RequestBody JoinRequest body) {
        return own(user, courses.join(user.id(), id, body.ids, body.vehicleIds, CourseService.Wish.of(body.followUp, body.followUpPrice)));
    }

    /** Folgelehrgang oder Heimfahrt für die eigenen Leute, jederzeit bis zum Ende des Lehrgangs änderbar. */
    @PutMapping("/courses/{id}/follow-up")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void followUp(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody FollowUpRequest body) {
        courses.followUp(user.id(), id, CourseService.Wish.of(body.training, body.price));
    }

    /** Der Veranstalter wartet nicht länger auf weitere Teilnehmer. */
    @PostMapping("/courses/{id}/start")
    ResponseEntity<Building> beginCourse(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return own(user, courses.begin(user.id(), id));
    }

    /** Vor Beginn: Der Veranstalter sagt ab, alle anderen melden nur ihre eigenen Leute ab. */
    @DeleteMapping("/courses/{id}")
    ResponseEntity<Building> withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return own(user, courses.withdraw(user.id(), id));
    }

    @PutMapping("/buildings/{id}/sharing")
    Building share(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody SharingRequest body) {
        return courses.share(user.id(), id, body.rooms, body.fee);
    }

    private static ResponseEntity<Building> own(SessionUser user, Building school) {
        return school != null && (school.allianceId() != null || school.userId() == user.id()) ? ResponseEntity.ok(school)
                : ResponseEntity.noContent().build();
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

    @PostMapping("/buildings/{id}/crew/auto")
    PersonnelService.Crewing crewAll(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return personnel.crewAll(user.id(), id);
    }

    record DoctorRequest(boolean pickup) {
    }

    @PutMapping("/vehicles/{id}/doctor")
    Vehicle doctor(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody DoctorRequest body) {
        return personnel.setDoctorPickup(user.id(), id, body.pickup);
    }

    record ReserveRequest(boolean reserve) {
    }

    /** Als Reserve fährt es nur noch, wenn der Spieler es selbst auswählt. */
    @PutMapping("/vehicles/{id}/reserve")
    Vehicle reserve(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody ReserveRequest body) {
        return vehicles.setReserve(user.id(), id, body.reserve);
    }

    record StandbyRequest(boolean standby) {
    }

    /** Sofortbereitschaft bei der Bundeswehr. */
    @PutMapping("/vehicles/{id}/standby")
    Vehicle standby(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody StandbyRequest body) {
        return vehicles.setStandby(user.id(), id, body.standby);
    }

    record DroneRequest(boolean drone) {
    }

    /** Beim Alarmieren und in den Fahrzeugdetails: mit oder ohne Drohne ausrücken. */
    @PutMapping("/vehicles/{id}/drone")
    Vehicle drone(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody DroneRequest body) {
        return personnel.setDrone(user.id(), id, body.drone);
    }

    @PutMapping("/vehicles/{id}/service")
    Vehicle service(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                    @Valid @RequestBody ServiceRequest body) {
        return personnel.setOutOfService(user.id(), id, body.outOfService);
    }

    /** Wer auf dieser Wache mit Ehrenamtlichen gerade Führungsdienst hat. */
    @GetMapping("/buildings/{id}/watch")
    List<StandbyLeaders.Watch> watch(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return standby.overview(user.id(), id);
    }

    /** Antwort: alle geänderten Fahrzeuge. */
    @PutMapping("/vehicles/{id}/duty")
    List<Vehicle> duty(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody DutyRequest body) {
        DutyHours duty = DutyHours.checked(body.days);
        return shifts.set(user.id(), id, duty, body.scope == null ? ShiftService.Scope.VEHICLE : body.scope);
    }
}
