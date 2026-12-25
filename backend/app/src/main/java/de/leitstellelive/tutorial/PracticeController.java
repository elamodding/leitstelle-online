package de.leitstellelive.tutorial;

import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Übungsstadt für die Einführung. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/me/practice")
class PracticeController {

    private final PracticeService practice;
    private final UserService users;

    PracticeController(PracticeService practice, UserService users) {
        this.practice = practice;
        this.users = users;
    }

    @PostMapping
    UserService.Profile begin(@AuthenticationPrincipal SessionUser user) {
        practice.begin(user.id());
        return users.profile(user.id());
    }

    /** Beendet die Übung. Alles, was dabei entstanden ist, verschwindet. */
    @DeleteMapping
    UserService.Profile end(@AuthenticationPrincipal SessionUser user) {
        practice.end(user.id());
        return users.profile(user.id());
    }
}
