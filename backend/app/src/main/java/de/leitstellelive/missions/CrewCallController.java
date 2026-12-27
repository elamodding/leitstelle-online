package de.leitstellelive.missions;

import de.leitstellelive.speech.Speaker;
import de.leitstellelive.speech.SpeechService;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Einzelruf einer Besatzung: abheben, Auskunft geben, auflegen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/crew-calls/{id}")
class CrewCallController {

    record SayRequest(@NotBlank(message = "Bitte sage etwas.") @Size(max = 300, message = "Bitte fasse dich kürzer, höchstens 300 Zeichen.") String text) {
    }

    private final CrewCalls calls;
    private final RateLimiter limiter;
    private final SpeechService speech;

    CrewCallController(CrewCalls calls, RateLimiter limiter, SpeechService speech) {
        this.speech = speech;
        this.calls = calls;
        this.limiter = limiter;
    }

    @PostMapping("/answer")
    CrewCalls.View answer(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return calls.answer(user.id(), id);
    }

    /** Ein Satz der Besatzung als Aufnahme. 204, wenn es keine gibt, dann spricht der Browser. */
    @GetMapping("/voice/{line}")
    ResponseEntity<byte[]> voice(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable int line) {
        CrewCalls.Spoken spoken = calls.spoken(user.id(), id, line);
        return speech.say(user.id(), Speaker.CREW, spoken.vehicleId(), spoken.text())
                .map(audio -> ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/mpeg"))
                        .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate()).body(audio))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/say")
    CrewCalls.View say(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody SayRequest body) {
        limiter.check("crewcall:" + user.id(), 20, Duration.ofMinutes(1));
        return calls.say(user.id(), id, body.text);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void hangUp(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        calls.hangUp(user.id(), id);
    }
}
