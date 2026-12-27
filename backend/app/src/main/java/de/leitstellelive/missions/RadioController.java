package de.leitstellelive.missions;

import de.leitstellelive.users.SessionUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Angekündigte Lagemeldung entgegennehmen. */
@RestController
@RequestMapping("/api/v1/radio")
class RadioController {

    private final SituationReports reports;
    private final RadioDuty duty;

    RadioController(SituationReports reports, RadioDuty duty) {
        this.duty = duty;
        this.reports = reports;
    }

    @PostMapping("/{id}/answer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void answer(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        reports.answer(duty.ofMessage(user.id(), id), id);
    }
}
