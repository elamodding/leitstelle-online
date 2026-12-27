package de.leitstellelive.missions;

import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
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

/** Lagetafel langer Einsätze und ihre Aufgaben. */
@RestController
@RequestMapping("/api/v1/boards")
class MissionBoardController {

    record PlaceRequest(@NotNull(message = "Die Fahrzeuge fehlen.") @Size(max = 200, message = "Zu viele Fahrzeuge auf einmal.")
                        Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> vehicles, Integer section) {
    }

    record AnswerRequest(@NotNull(message = "Die Antwort fehlt.") @Size(max = 64, message = "Die Antwort ist zu lang.")
                         List<@NotNull(message = "Ungültige Antwort.") Integer> answer) {
    }

    private final BoardDesk desk;

    MissionBoardController(BoardDesk desk) {
        this.desk = desk;
    }

    @GetMapping
    List<BoardDesk.Summary> all(@AuthenticationPrincipal SessionUser user) {
        return desk.of(user.id());
    }

    @GetMapping("/{missionId}")
    BoardDesk.View one(@AuthenticationPrincipal SessionUser user, @PathVariable long missionId) {
        return desk.view(user.id(), missionId);
    }

    @PutMapping("/{missionId}/units")
    BoardDesk.View place(@AuthenticationPrincipal SessionUser user, @PathVariable long missionId, @Valid @RequestBody PlaceRequest body) {
        return desk.place(user.id(), missionId, body.vehicles, body.section);
    }

    @PostMapping("/tasks/{id}")
    BoardDesk.Puzzling take(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return desk.take(user.id(), id);
    }

    @PutMapping("/tasks/{id}")
    BoardDesk.Outcome answer(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody AnswerRequest body) {
        return desk.answer(user.id(), id, body.answer);
    }

    @DeleteMapping("/tasks/{id}")
    void drop(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        desk.drop(user.id(), id);
    }
}
