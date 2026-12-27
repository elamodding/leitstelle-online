package de.leitstellelive.clinics;

import de.leitstellelive.users.SessionUser;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Klinikbetrieb, nur zum Ansehen: Er läuft von selbst. */
@RestController
@RequestMapping("/api/v1/clinics")
class ClinicController {

    private final ClinicBook book;

    ClinicController(ClinicBook book) {
        this.book = book;
    }

    @GetMapping
    List<ClinicBook.Overview> all(@AuthenticationPrincipal SessionUser user) {
        return book.of(user.id());
    }

    @GetMapping("/{buildingId}")
    ClinicBook.Detail one(@AuthenticationPrincipal SessionUser user, @PathVariable long buildingId) {
        return book.detail(user.id(), buildingId);
    }
}
