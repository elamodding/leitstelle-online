package de.leitstellelive.moderation;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Ein Profil beim Team melden. */
@RestController
public class ProfileReportController {

    record ReportRequest(@NotBlank(message = "Beschreibe kurz, worum es geht.")
                         @Size(max = 500, message = "Der Text darf höchstens 500 Zeichen haben.") String reason) {
    }

    private final JdbcClient db;
    private final RateLimiter limiter;
    private final ModerationNews news;

    ProfileReportController(JdbcClient db, RateLimiter limiter, ModerationNews news) {
        this.news = news;
        this.db = db;
        this.limiter = limiter;
    }

    @PostMapping("/api/v1/players/{id}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void report(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                @Valid @RequestBody ReportRequest body) {
        limiter.check("profilereport:" + user.id(), 10, Duration.ofHours(1));
        if (id == user.id()) {
            throw ApiException.badRequest("Dich selbst kannst du nicht melden.");
        }
        if (db.sql("SELECT count(*) FROM users WHERE id = :id").param("id", id).query(Long.class).single() == 0) {
            throw ApiException.notFound("Diesen Spieler gibt es nicht mehr.");
        }
        boolean known = db.sql("SELECT EXISTS (SELECT 1 FROM profile_reports WHERE user_id = :id AND resolved_at IS NULL)").param("id", id)
                .query(Boolean.class).single();
        db.sql("INSERT INTO profile_reports (user_id, reporter_id, reason) VALUES (:id, :user, :reason) "
                        + "ON CONFLICT (user_id, reporter_id) WHERE resolved_at IS NULL DO NOTHING")
                .param("id", id).param("user", user.id()).param("reason", body.reason.trim()).update();
        if (!known) {
            news.add(ModerationNews.Kind.PROFILE_REPORT, id, null);
        }
    }
}
