package de.leitstellelive.support;

import de.leitstellelive.support.TicketService.Category;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Tickets aus dem Hilfe-Menü. */
@RestController
@RequestMapping("/api/v1/tickets")
class TicketController {

    record CreateRequest(@NotNull(message = "Wähle ein Thema.") Category category,
                         @NotBlank(message = "Der Betreff fehlt.")
                         @Size(max = 100, message = "Der Betreff darf höchstens 100 Zeichen haben.") String subject,
                         @NotBlank(message = "Beschreibe dein Anliegen.")
                         @Size(max = 4000, message = "Der Text darf höchstens 4000 Zeichen haben.") String text) {
    }

    record ReplyRequest(@NotBlank(message = "Der Text fehlt.")
                        @Size(max = 4000, message = "Der Text darf höchstens 4000 Zeichen haben.") String text) {
    }

    record PlayerRequest(@NotBlank(message = "Der Name fehlt.") @Size(max = 50, message = "Diesen Spieler gibt es nicht.") String name) {
    }

    private final TicketService tickets;
    private final RateLimiter limiter;

    TicketController(TicketService tickets, RateLimiter limiter) {
        this.tickets = tickets;
        this.limiter = limiter;
    }

    @GetMapping
    List<TicketService.Ticket> list(@AuthenticationPrincipal SessionUser user) {
        // Wer das Ticket bearbeitet, bleibt intern.
        return tickets.ofUser(user.id()).stream().map(t -> new TicketService.Ticket(t.id(), t.userId(), t.player(),
                t.subject(), t.category(), t.state(), null, null, t.unread(), t.createdAt(), t.updatedAt())).toList();
    }

    @GetMapping("/{id}")
    TicketService.Thread open(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return tickets.open(user.id(), id);
    }

    @PostMapping
    TicketService.Thread create(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CreateRequest body) {
        limit(user);
        return tickets.open(user.id(), tickets.create(user.id(), body.category, body.subject, body.text));
    }

    @PostMapping("/{id}/messages")
    TicketService.Thread reply(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                               @Valid @RequestBody ReplyRequest body) {
        limit(user);
        tickets.reply(user.id(), id, body.text);
        return tickets.open(user.id(), id);
    }

    @PostMapping("/{id}/players")
    TicketService.Thread invite(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody PlayerRequest body) {
        limiter.check("ticketplayer:" + user.id(), 20, Duration.ofMinutes(10));
        tickets.invite(user.id(), id, body.name);
        return tickets.open(user.id(), id);
    }

    /** Wer sich selbst herausnimmt, sieht das Ticket danach nicht mehr. */
    @DeleteMapping("/{id}/players/{playerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long playerId) {
        tickets.remove(user.id(), id, playerId);
    }

    private void limit(SessionUser user) {
        limiter.check("ticket:" + user.id(), 10, Duration.ofMinutes(10));
    }
}
