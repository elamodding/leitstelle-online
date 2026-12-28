package de.leitstellelive.news;

import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/news")
class NewsController {

    private final NewsService news;
    private final PopupService popups;

    NewsController(NewsService news, PopupService popups) {
        this.news = news;
        this.popups = popups;
    }

    @GetMapping
    List<NewsService.Article> latest() {
        return news.published();
    }

    /** Ein Pop-up des Teams geschlossen, es kommt nicht wieder. */
    @PostMapping("/popups/{id}/read")
    void read(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        popups.read(user.id(), id);
    }

    /**
     * @param rating Sterne und Gesichter 1 bis 5, Skala 0 bis 10, Ja 1, Nein 0
     * @param picks  gewählte Antworten, ab 0 gezählt
     */
    record AnswerRequest(Integer rating, @Size(max = 10, message = "Zu viele Antworten.") List<@NotNull(message = "Ungültige Antwort.") Integer> picks,
                         @Size(max = 1000, message = "Höchstens 1000 Zeichen.") String text) {
    }

    /** Die Frage eines Pop-ups beantwortet, es ist damit auch geschlossen. */
    @PostMapping("/popups/{id}/answer")
    void answer(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody AnswerRequest body) {
        popups.answer(user.id(), id, body.rating, body.picks, body.text);
    }
}
