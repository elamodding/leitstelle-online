package de.leitstellelive.team;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Bewerbung für das Team aus Sicht des Spielers. */
@RestController
@RequestMapping("/api/v1/team-applications")
class TeamApplicationController {

    /**
     * @param answers   Schlüssel der Frage und Antwort
     * @param oldEnough das Mindestalter ist bestätigt
     */
    record Application(@NotNull(message = "Wähle einen Posten.") String post,
                       @NotNull(message = "Die Antworten fehlen.") @Size(max = 30, message = "Zu viele Antworten.") Map<String, String> answers,
                       boolean oldEnough) {
    }

    private final TeamApplications applications;

    TeamApplicationController(TeamApplications applications) {
        this.applications = applications;
    }

    @GetMapping
    TeamApplications.View view(@AuthenticationPrincipal SessionUser user) {
        personal(user);
        return applications.view(user.id(), user.role());
    }

    @PostMapping
    TeamApplications.View apply(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody Application body) {
        personal(user);
        return applications.apply(user.id(), user.role(), body.post, body.answers, body.oldEnough);
    }

    @DeleteMapping("/{id}")
    TeamApplications.View withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        personal(user);
        applications.withdraw(user.id(), id);
        return applications.view(user.id(), user.role());
    }

    /** In einer Sitzung mit den Wachen eines anderen Kontos geht dessen Bewerbung niemanden etwas an. */
    private static void personal(SessionUser user) {
        if (user.owner() != null) {
            throw ApiException.forbidden("Bewerben kannst du dich nur mit deinem eigenen Konto.");
        }
    }
}
