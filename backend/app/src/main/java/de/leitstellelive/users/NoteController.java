package de.leitstellelive.users;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class NoteController {

    record NoteRequest(@NotNull(message = "Es fehlt, wozu die Notiz gehört.") NoteService.Kind kind, long refId,
                       @Size(max = 500, message = "Eine Notiz darf höchstens 500 Zeichen haben.")
                       @Pattern(regexp = "[\\P{Cntrl}\\n\\r\\t]*", message = "Steuerzeichen sind nicht erlaubt.") String text) {
    }

    record IgnoreRequest(boolean ignored) {
    }

    private final NoteService notes;

    NoteController(NoteService notes) {
        this.notes = notes;
    }

    @PutMapping("/notes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void write(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody NoteRequest body) {
        notes.write(user.id(), body.kind, body.refId, body.text);
    }

    @PutMapping("/players/{id}/ignored")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void ignore(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody IgnoreRequest body) {
        notes.ignore(user.id(), id, body.ignored);
    }
}
