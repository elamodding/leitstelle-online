package de.leitstellelive.clinics;

import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Klinikbetrieb, er läuft von selbst. Der Spieler kann ein Haus nur für eine Weile abmelden. */
@RestController
@RequestMapping("/api/v1/clinics")
class ClinicController {

    /** @param minutes so lange */
    record Closing(@NotNull Integer minutes) {
    }

    private final ClinicBook book;
    private final ClinicDesk desk;

    ClinicController(ClinicBook book, ClinicDesk desk) {
        this.book = book;
        this.desk = desk;
    }

    @GetMapping
    List<ClinicBook.Overview> all(@AuthenticationPrincipal SessionUser user) {
        return book.of(user.id());
    }

    @GetMapping("/{buildingId}")
    ClinicBook.Detail one(@AuthenticationPrincipal SessionUser user, @PathVariable long buildingId) {
        return book.detail(user.id(), buildingId);
    }

    /** Meldet die Klinik für neue Notfälle ab. */
    @PutMapping("/{buildingId}/closure")
    ClinicBook.Detail close(@AuthenticationPrincipal SessionUser user, @PathVariable long buildingId, @Valid @RequestBody Closing body) {
        desk.close(user.id(), buildingId, body.minutes);
        return book.detail(user.id(), buildingId);
    }

    @DeleteMapping("/{buildingId}/closure")
    ClinicBook.Detail open(@AuthenticationPrincipal SessionUser user, @PathVariable long buildingId) {
        desk.close(user.id(), buildingId, null);
        return book.detail(user.id(), buildingId);
    }
}
