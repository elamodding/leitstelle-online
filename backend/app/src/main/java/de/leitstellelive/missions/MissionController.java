package de.leitstellelive.missions;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.missions.MissionService.Busy;
import de.leitstellelive.speech.SpeechService;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/missions/{id}")
class MissionController {

    record VehicleSelection(@NotNull(message = "Bitte wähle Fahrzeuge aus.")
                            Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> vehicleIds) {
    }

    /**
     * Für Fahrzeuge, die in einem anderen eigenen Einsatz gebunden sind.
     *
     * @param redirect sofort abziehen
     * @param followUp erst nach dem jetzigen Einsatz hinfahren
     */
    record AlarmRequest(@NotNull(message = "Bitte wähle Fahrzeuge aus.")
                        Set<@NotNull(message = "Ungültiges Fahrzeug.") Long> vehicleIds, boolean redirect, boolean followUp, Boolean lights) {
    }

    /** @param toChat auch im Verbundschat posten */
    record ReportRequest(@NotBlank(message = "Bitte gib eine Rückmeldung ein.")
                         @Size(max = 500, message = "Die Rückmeldung darf höchstens 500 Zeichen haben.")
                         @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.")
                         String text, boolean toChat) {
    }

    record ProtocolRequest(@NotNull(message = "Das Protokoll fehlt.")
                           Map<EmergencyCalls.Field, @Size(max = 300, message = "Höchstens 300 Zeichen je Feld.") String>
                                   fields) {
    }

    record TalkRequest(@NotBlank(message = "Bitte sag dem Anrufer etwas.")
                       @Size(max = 200, message = "Höchstens 200 Zeichen auf einmal.") String text) {
    }

    record QuestionRequest(@NotNull(message = "Bitte wähle eine Frage.") EmergencyCalls.Question question) {
    }

    /** @param template Schlüssel aus der angebotenen Auswahl */
    record ClassificationRequest(@NotBlank(message = "Bitte wähle ein Stichwort.") String template) {
    }

    private final MissionService missions;
    private final EmergencyCalls calls;
    private final SharedMissions shared;
    private final RateLimiter limiter;
    private final SpeechService speech;

    MissionController(MissionService missions, EmergencyCalls calls, SharedMissions shared, RateLimiter limiter, SpeechService speech) {
        this.speech = speech;
        this.missions = missions;
        this.calls = calls;
        this.shared = shared;
        this.limiter = limiter;
    }

    @PostMapping("/alarm")
    MissionService.AlarmResult alarm(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                     @Valid @RequestBody AlarmRequest body) {
        if (body.redirect && body.followUp) {
            throw ApiException.badRequest("Entweder sofort abziehen oder nach dem jetzigen Einsatz.");
        }
        // Weit über dem, was jemand von Hand schafft. Jeder Alarm rechnet Routen.
        limiter.check("alarm:" + user.id(), 300, Duration.ofMinutes(1));
        return missions.alarm(user.id(), id, body.vehicleIds,
                body.redirect ? Busy.REDIRECT : body.followUp ? Busy.FOLLOW_UP : Busy.REJECT, !Boolean.FALSE.equals(body.lights));
    }

    @PostMapping("/call/questions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void ask(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
             @Valid @RequestBody QuestionRequest body) {
        calls.ask(user.id(), id, body.question);
    }

    /** Eigene Worte an den Anrufer. */
    @PostMapping("/call/talk")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void talk(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody TalkRequest body) {
        limiter.check("calltalk:" + user.id(), 20, Duration.ofMinutes(1));
        calls.say(user.id(), id, body.text.replaceAll("\\p{Cntrl}+", " ").strip());
    }

    /** Ein Satz des Anrufers als Aufnahme. 204, wenn es keine gibt, dann spricht der Browser. */
    @GetMapping("/call/voice/{line}")
    ResponseEntity<byte[]> callVoice(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable int line) {
        EmergencyCalls.Spoken spoken = calls.spoken(user.id(), id, line);
        return speech.say(user.id(), spoken.speaker(), id, spoken.text())
                .map(audio -> ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/mpeg"))
                        .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate()).body(audio))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/call/answer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void answerCall(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        calls.answer(user.id(), id);
    }

    @PutMapping("/call/protocol")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void document(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                  @Valid @RequestBody ProtocolRequest body) {
        limiter.check("protocol:" + user.id(), 60, Duration.ofMinutes(1));
        calls.document(user.id(), id, body.fields);
    }

    @PostMapping("/call/classification")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void classify(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                  @Valid @RequestBody ClassificationRequest body) {
        calls.classify(user.id(), id, body.template);
    }

    @PostMapping("/recall")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recall(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                @Valid @RequestBody VehicleSelection body) {
        missions.recall(user.id(), id, body.vehicleIds);
    }

    record Recalled(int vehicles) {
    }

    /** Schickt eigene Fahrzeuge heim, die hier niemand mehr braucht. */
    @PostMapping("/recall-surplus")
    Recalled recallSurplus(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        limiter.check("surplus:" + user.id(), 60, Duration.ofMinutes(1));
        return new Recalled(missions.recallSurplus(user.id(), id));
    }

    record FireWatchRequest(boolean on) {
    }

    /** Ob nach diesem Brand ein Löschfahrzeug als Brandwache bleibt. */
    @PutMapping("/fire-watch")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void fireWatch(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody FireWatchRequest body) {
        limiter.check("fire-watch:" + user.id(), 60, Duration.ofMinutes(1));
        missions.setFireWatch(user.id(), id, body.on);
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                @Valid @RequestBody ReportRequest body) {
        limiter.check("report:" + user.id(), 20, Duration.ofMinutes(1));
        shared.report(user.id(), id, body.text, body.toChat);
    }

    @GetMapping("/travel-times")
    List<MissionService.TravelTime> travelTimes(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                                @RequestParam(defaultValue = "true") boolean lights) {
        limiter.check("times:" + user.id(), 300, Duration.ofMinutes(1));
        return missions.travelTimes(user.id(), id, lights);
    }
}
