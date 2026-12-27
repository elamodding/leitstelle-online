package de.leitstellelive.news;

import de.leitstellelive.users.SessionUser;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
}
