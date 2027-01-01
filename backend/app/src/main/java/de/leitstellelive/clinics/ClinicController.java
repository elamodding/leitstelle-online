package de.leitstellelive.clinics;

import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.RestController;

/** Klinikbetrieb, er läuft von selbst. Der Spieler kann ein Haus für eine Weile abmelden und Häuser zu einer Klinikgruppe verbinden. */
@RestController
@RequestMapping("/api/v1/clinics")
class ClinicController {

    /** @param minutes so lange */
    record Closing(@NotNull Integer minutes) {
    }

    /** @param clinics die Häuser der Gruppe */
    record GroupRequest(@NotBlank @Size(min = 3, max = 50) String name, @NotEmpty @Size(max = 200) Set<@NotNull Long> clinics) {
    }

    private final ClinicBook book;
    private final ClinicDesk desk;
    private final ClinicGroups groups;
    private final TextFilter filter;

    ClinicController(ClinicBook book, ClinicDesk desk, ClinicGroups groups, TextFilter filter) {
        this.groups = groups;
        this.filter = filter;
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

    @GetMapping("/groups")
    List<ClinicGroups.Group> groups(@AuthenticationPrincipal SessionUser user) {
        return groups.of(user.id());
    }

    @PostMapping("/groups")
    List<ClinicGroups.Group> found(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody GroupRequest body) {
        filter.requireClean(body.name);
        groups.save(user.id(), null, body.name, body.clinics);
        return groups.of(user.id());
    }

    @PutMapping("/groups/{id}")
    List<ClinicGroups.Group> change(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody GroupRequest body) {
        filter.requireClean(body.name);
        groups.save(user.id(), id, body.name, body.clinics);
        return groups.of(user.id());
    }

    @DeleteMapping("/groups/{id}")
    List<ClinicGroups.Group> dissolve(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        groups.dissolve(user.id(), id);
        return groups.of(user.id());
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
