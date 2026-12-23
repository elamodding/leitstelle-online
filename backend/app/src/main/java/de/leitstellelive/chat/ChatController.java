package de.leitstellelive.chat;

import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/chat")
@ResponseStatus(HttpStatus.NO_CONTENT)
class ChatController {

    record MessageRequest(@NotBlank(message = "Bitte gib eine Nachricht ein.")
                          @Size(max = 500, message = "Eine Nachricht darf höchstens 500 Zeichen haben.")
                          @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.")
                          String text, Long recipientId) {
    }

    private final ChatService chat;
    private final RateLimiter limiter;

    ChatController(ChatService chat, RateLimiter limiter) {
        this.chat = chat;
        this.limiter = limiter;
    }

    @PostMapping
    void send(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody MessageRequest body) {
        limiter.check("chat:" + user.id(), 20, Duration.ofMinutes(1));
        chat.send(user.id(), body.recipientId, body.text);
    }

    @DeleteMapping("/{id}")
    void delete(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        chat.delete(user.id(), id);
    }

    @PostMapping("/{id}/report")
    void report(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        limiter.check("chatreport:" + user.id(), 20, Duration.ofMinutes(1));
        chat.report(user.id(), id);
    }
}
