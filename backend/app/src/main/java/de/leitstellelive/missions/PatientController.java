package de.leitstellelive.missions;

import de.leitstellelive.missions.PatientConditions.Course;
import de.leitstellelive.missions.PersonRepository.Inmate;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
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

/** Patientenakte und Entscheidungen zur Versorgung. */
@RestController
@RequestMapping("/api/v1")
class PatientController {

    record MeasuresRequest(@NotNull(message = "Bitte wähle Maßnahmen.") @Size(max = 5, message = "Zu viele Maßnahmen.")
                           Set<@NotNull(message = "Ungültige Maßnahme.") String> measures) {
    }

    record CourseRequest(@NotNull(message = "Bitte wähle das Vorgehen.") Course course) {
    }

    /** @param buildingId fehlt, um die Anmeldung zurückzunehmen */
    record DestinationRequest(Long buildingId) {
    }

    private final PatientService patients;

    private final RendezvousService rendezvous;

    PatientController(PatientService patients, RendezvousService rendezvous) {
        this.patients = patients;
        this.rendezvous = rendezvous;
    }

    @GetMapping("/persons/{id}")
    PatientService.PatientFile file(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return patients.file(user.id(), id);
    }

    @PostMapping("/persons/{id}/measures")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void measures(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody MeasuresRequest body) {
        patients.measures(user.id(), id, body.measures);
    }

    @PostMapping("/persons/{id}/course")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void course(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody CourseRequest body) {
        patients.course(user.id(), id, body.course);
    }

    @PutMapping("/persons/{id}/destination")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void destination(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody DestinationRequest body) {
        patients.announce(user.id(), id, body.buildingId);
    }

    @PostMapping("/persons/{id}/urgent")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void urgent(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        patients.hurry(user.id(), id);
    }

    @PostMapping("/persons/{id}/tele-doctor")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void teleDoctor(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        patients.teleDoctor(user.id(), id);
    }

    record RendezvousRequest(long buildingId) {
    }

    /** Die Besatzung versorgt ohne Notarzt und fährt ihm auf dem Weg in diese Klinik entgegen. */
    @PostMapping("/persons/{id}/rendezvous")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rendezvous(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody RendezvousRequest body) {
        rendezvous.agree(user.id(), id, body.buildingId);
    }

    @GetMapping("/buildings/{id}/persons")
    List<Inmate> inmates(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return patients.inmates(user.id(), id);
    }
}
