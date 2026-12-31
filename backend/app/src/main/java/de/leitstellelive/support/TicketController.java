package de.leitstellelive.support;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.support.TicketService.Category;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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

/** Tickets aus dem Hilfe-Menü. */
@RestController
@RequestMapping("/api/v1/tickets")
class TicketController {

    private static final String TOO_LONG = "Der Text darf höchstens 4000 Zeichen haben.";

    /**
     * @param images hochgeladene Bilder
     * @param tech   Angaben zu Browser und Bildschirm, fehlen ohne Zustimmung des Spielers
     */
    record CreateRequest(@NotNull(message = "Wähle ein Thema.") Category category,
                         @NotBlank(message = "Der Betreff fehlt.")
                         @Size(max = 100, message = "Der Betreff darf höchstens 100 Zeichen haben.") String subject,
                         @NotBlank(message = "Beschreibe dein Anliegen.") @Size(max = 4000, message = TOO_LONG) String text,
                         List<@NotNull(message = "Ungültiges Bild.") UUID> images,
                         @Size(max = 30, message = "Zu viele Angaben zum Gerät.") Map<@Size(max = 40, message = "Ungültige Angabe zum Gerät.") String,
                                 @NotNull(message = "Ungültige Angabe zum Gerät.") @Size(max = 200, message = "Ungültige Angabe zum Gerät.") String> tech) {
    }

    /**
     * @param text darf fehlen, wenn ein Bild dabei ist
     * @param tech wie beim Anlegen, zum Beispiel eine neue Messung
     */
    record ReplyRequest(@Size(max = 4000, message = TOO_LONG) String text, List<@NotNull(message = "Ungültiges Bild.") UUID> images,
                        @Size(max = 30, message = "Zu viele Angaben zum Gerät.") Map<@Size(max = 40, message = "Ungültige Angabe zum Gerät.") String,
                                @NotNull(message = "Ungültige Angabe zum Gerät.") @Size(max = 200, message = "Ungültige Angabe zum Gerät.") String> tech) {
    }

    record PlayerRequest(@NotBlank(message = "Der Name fehlt.") @Size(max = 50, message = "Diesen Spieler gibt es nicht.") String name) {
    }

    record RatingRequest(@Min(value = 1, message = "Wähle 1 bis 5 Sterne.") @Max(value = 5, message = "Wähle 1 bis 5 Sterne.") int stars,
                         @Size(max = 500, message = "Der Text darf höchstens 500 Zeichen haben.") String text) {
    }

    private final TicketService tickets;
    private final TicketImages images;
    private final RateLimiter limiter;

    TicketController(TicketService tickets, TicketImages images, RateLimiter limiter) {
        this.tickets = tickets;
        this.images = images;
        this.limiter = limiter;
    }

    @GetMapping
    List<TicketService.Ticket> list(@AuthenticationPrincipal SessionUser user) {
        return tickets.ofUser(user.id());
    }

    @GetMapping("/{id}")
    TicketService.Thread open(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return tickets.open(user.id(), id);
    }

    @PostMapping
    TicketService.Thread create(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody CreateRequest body) {
        limit(user);
        return tickets.open(user.id(), tickets.create(user.id(), body.category, body.subject, body.text, body.images == null ? List.of() : body.images, body.tech));
    }

    @PostMapping("/{id}/messages")
    TicketService.Thread reply(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                               @Valid @RequestBody ReplyRequest body) {
        limit(user);
        tickets.reply(user.id(), id, body.text == null ? "" : body.text, body.images == null ? List.of() : body.images, body.tech);
        return tickets.open(user.id(), id);
    }

    /** Lädt ein Bild hoch. Es hängt erst an einer Nachricht, wenn seine Kennung mitgeschickt wird. */
    @PostMapping(value = "/images", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    TicketImages.Image upload(@AuthenticationPrincipal SessionUser user, @RequestBody byte[] image) {
        if (!tickets.active()) {
            throw ApiException.forbidden("Tickets sind zurzeit abgeschaltet.");
        }
        limiter.check("ticketimage:" + user.id(), 40, Duration.ofMinutes(10));
        return images.upload(user.id(), image);
    }

    @GetMapping("/images/{id}")
    ResponseEntity<byte[]> image(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id) {
        return images.file(user.id(), id).map(TicketController::answer).orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht mehr."));
    }

    /** Der Inhalt ändert sich nie. */
    static ResponseEntity<byte[]> answer(TicketImages.File file) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mediaType())).cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
                .body(file.data());
    }

    @PostMapping("/{id}/close")
    TicketService.Thread close(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        limit(user);
        tickets.finish(user.id(), id, true);
        return tickets.open(user.id(), id);
    }

    @PostMapping("/{id}/reopen")
    TicketService.Thread reopen(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        limit(user);
        tickets.finish(user.id(), id, false);
        return tickets.open(user.id(), id);
    }

    @PostMapping("/{id}/rating")
    TicketService.Thread rate(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody RatingRequest body) {
        limit(user);
        tickets.rate(user.id(), id, body.stars, body.text);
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
