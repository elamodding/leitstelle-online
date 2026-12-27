package de.leitstellelive.alliances;

import de.leitstellelive.alliances.AllianceBoard.Answer;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Termine, Umfragen und Forum des eigenen Verbunds. */
@RestController
@RequestMapping("/api/v1/alliance/board")
class BoardController {

    private static final String LINE = "\\P{Cntrl}*";
    private static final String LINES = "[\\P{Cntrl}\\n\\r\\t]*";
    private static final String CONTROL = "Steuerzeichen sind nicht erlaubt.";

    record DateRequest(@NotBlank(message = "Der Titel fehlt.") @Size(max = 100, message = "Der Titel darf höchstens 100 Zeichen haben.")
                       @Pattern(regexp = LINE, message = CONTROL) String title,
                       @NotNull(message = "Die Beschreibung fehlt.") @Size(max = 1000, message = "Die Beschreibung darf höchstens 1000 Zeichen haben.")
                       @Pattern(regexp = LINES, message = CONTROL) String text, @NotNull(message = "Der Beginn fehlt.") Instant startsAt,
                       @Min(value = 5, message = "Ein Termin dauert mindestens 5 Minuten.")
                       @Max(value = 10_080, message = "Ein Termin dauert höchstens eine Woche.") int minutes) {
    }

    record AnswerRequest(@NotNull(message = "Die Antwort fehlt.") Answer answer) {
    }

    record PollRequest(@NotBlank(message = "Die Frage fehlt.") @Size(max = 200, message = "Die Frage darf höchstens 200 Zeichen haben.")
                       @Pattern(regexp = LINE, message = CONTROL) String question,
                       @NotNull(message = "Die Antworten fehlen.") @Size(max = 20, message = "Das sind zu viele Antworten.")
                       List<@NotNull(message = "Eine Antwort fehlt.") @Size(max = 75, message = "Eine Antwort darf höchstens 75 Zeichen haben.")
                       @Pattern(regexp = LINE, message = CONTROL) String> options, boolean multiple,
                       @Min(value = 1, message = "Eine Umfrage läuft mindestens eine Stunde.")
                       @Max(value = 720, message = "Eine Umfrage läuft höchstens 30 Tage.") int hours) {
    }

    record VoteRequest(@NotNull(message = "Die Auswahl fehlt.") @Size(max = 20, message = "Das sind zu viele Antworten.") List<@NotNull Integer> choices) {
    }

    record TopicRequest(@NotBlank(message = "Der Titel fehlt.") @Size(max = 100, message = "Der Titel darf höchstens 100 Zeichen haben.")
                        @Pattern(regexp = LINE, message = CONTROL) String title,
                        @NotBlank(message = "Der Text fehlt.") @Size(max = 4000, message = "Ein Beitrag darf höchstens 4000 Zeichen haben.")
                        @Pattern(regexp = LINES, message = CONTROL) String text) {
    }

    record PostRequest(@NotBlank(message = "Der Text fehlt.") @Size(max = 4000, message = "Ein Beitrag darf höchstens 4000 Zeichen haben.")
                       @Pattern(regexp = LINES, message = CONTROL) String text) {
    }

    record MarkRequest(boolean pinned, boolean closed) {
    }

    /** Das Thema, fehlt nach dem Löschen des letzten Beitrags. */
    record PostRemoved(AllianceBoard.Thread thread) {
    }

    private final AllianceBoard board;
    private final RateLimiter limiter;
    private final TextFilter filter;

    BoardController(AllianceBoard board, RateLimiter limiter, TextFilter filter) {
        this.board = board;
        this.limiter = limiter;
        this.filter = filter;
    }

    @GetMapping
    AllianceBoard.View view(@AuthenticationPrincipal SessionUser user) {
        return board.of(user.id());
    }

    @PostMapping("/dates")
    AllianceBoard.View addDate(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody DateRequest body) {
        limit(user);
        filter.requireClean(body.title, body.text);
        board.addDate(user.id(), body.title, body.text, body.startsAt, body.minutes);
        return board.of(user.id());
    }

    @PutMapping("/dates/{id}/answer")
    AllianceBoard.View answer(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody AnswerRequest body) {
        board.answer(user.id(), id, body.answer);
        return board.of(user.id());
    }

    @DeleteMapping("/dates/{id}")
    AllianceBoard.View removeDate(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        board.removeDate(user.id(), id);
        return board.of(user.id());
    }

    @PostMapping("/polls")
    AllianceBoard.View addPoll(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody PollRequest body) {
        limit(user);
        filter.requireClean(body.question);
        body.options.forEach(filter::requireClean);
        board.addPoll(user.id(), body.question, body.options, body.multiple, body.hours);
        return board.of(user.id());
    }

    @PutMapping("/polls/{id}/vote")
    AllianceBoard.View vote(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody VoteRequest body) {
        board.vote(user.id(), id, body.choices);
        return board.of(user.id());
    }

    @PostMapping("/polls/{id}/end")
    AllianceBoard.View endPoll(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        board.endPoll(user.id(), id);
        return board.of(user.id());
    }

    @DeleteMapping("/polls/{id}")
    AllianceBoard.View removePoll(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        board.removePoll(user.id(), id);
        return board.of(user.id());
    }

    @PostMapping("/topics")
    AllianceBoard.Thread addTopic(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody TopicRequest body) {
        limit(user);
        filter.requireClean(body.title, body.text);
        return board.addTopic(user.id(), body.title, body.text);
    }

    @GetMapping("/topics/{id}")
    AllianceBoard.Thread topic(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return board.open(user.id(), id);
    }

    @PutMapping("/topics/{id}")
    AllianceBoard.Thread mark(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody MarkRequest body) {
        return board.mark(user.id(), id, body.pinned, body.closed);
    }

    @DeleteMapping("/topics/{id}")
    AllianceBoard.View removeTopic(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        board.removeTopic(user.id(), id);
        return board.of(user.id());
    }

    @PostMapping("/topics/{id}/posts")
    AllianceBoard.Thread reply(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody PostRequest body) {
        limit(user);
        filter.requireClean(body.text);
        return board.reply(user.id(), id, body.text);
    }

    @PutMapping("/posts/{id}")
    AllianceBoard.Thread edit(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody PostRequest body) {
        limit(user);
        filter.requireClean(body.text);
        return board.edit(user.id(), id, body.text);
    }

    @DeleteMapping("/posts/{id}")
    PostRemoved removePost(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return new PostRemoved(board.removePost(user.id(), id).orElse(null));
    }

    private void limit(SessionUser user) {
        limiter.check("board:" + user.id(), 20, Duration.ofMinutes(10));
    }
}
