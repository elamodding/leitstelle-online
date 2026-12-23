package de.leitstellelive.events;

import de.leitstellelive.users.SessionUser;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
class EventController {

    private final EventService events;

    EventController(EventService events) {
        this.events = events;
    }

    /** Holt die Belohnung ab und antwortet mit den Events des Spielers. */
    @PostMapping("/{id}/claim")
    List<EventService.PlayerEvent> claim(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        events.claim(user.id(), id);
        return events.of(user.id());
    }
}
