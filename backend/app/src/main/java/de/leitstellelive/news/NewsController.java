package de.leitstellelive.news;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/news")
class NewsController {

    private final NewsService news;

    NewsController(NewsService news) {
        this.news = news;
    }

    @GetMapping
    List<NewsService.Article> latest() {
        return news.published();
    }
}
