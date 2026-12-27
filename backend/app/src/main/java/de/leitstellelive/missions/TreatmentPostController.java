package de.leitstellelive.missions;

import de.leitstellelive.users.SessionUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Behandlungsplatz an der Einsatzstelle auf- und abbauen. */
@RestController
@RequestMapping("/api/v1/vehicles/{id}/treatment-post")
class TreatmentPostController {

    private final TreatmentPosts posts;

    TreatmentPostController(TreatmentPosts posts) {
        this.posts = posts;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void build(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        posts.build(user.id(), id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dismantle(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        posts.dismantle(user.id(), id);
    }
}
