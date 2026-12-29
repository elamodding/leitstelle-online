package de.leitstellelive.recruiting;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.moderation.TextFilter;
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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/buildings/{id}")
class CampaignController {

    private static final int RATINGS_PER_HOUR = 10;

    record AdvertisingRequest(@Min(value = 1, message = "Die Stärke geht von 1 bis 5.")
                              @Max(value = Rating.MAX_STRENGTH, message = "Die Stärke geht von 1 bis 5.") int strength,
                              @Min(value = 1, message = "Wähle eine der drei Laufzeiten.")
                              @Max(value = 3, message = "Wähle eine der drei Laufzeiten.") int days) {
    }

    record PublicRequest(@NotBlank(message = "Bitte beschreibe die Aktion.")
                         @Size(min = 20, max = 800, message = "Bitte beschreibe die Aktion mit 20 bis 800 Zeichen.")
                         String description,
                         @Min(value = 1, message = "Wähle eine der drei Laufzeiten.")
                         @Max(value = 3, message = "Wähle eine der drei Laufzeiten.") int days) {
    }

    /** @param answers in der Reihenfolge der Rückfragen, leer für „ohne Antwort“ */
    record AnswerRequest(@NotNull(message = "Es fehlen Angaben.") @Size(max = Rating.MAX_QUESTIONS, message = "Das sind zu viele Antworten.")
                         List<@NotNull(message = "Es fehlen Angaben.")
                         @Size(max = 400, message = "Eine Antwort darf höchstens 400 Zeichen haben.") String> answers) {
    }

    private final CampaignService campaigns;
    private final TextFilter filter;
    private final RateLimiter limiter;

    CampaignController(CampaignService campaigns, TextFilter filter, RateLimiter limiter) {
        this.campaigns = campaigns;
        this.filter = filter;
        this.limiter = limiter;
    }

    @PostMapping("/advertising")
    Building advertise(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                       @Valid @RequestBody AdvertisingRequest body) {
        return campaigns.advertise(user.id(), id, body.strength, body.days);
    }

    @PostMapping("/public-relations/planned")
    Building plan(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody AdvertisingRequest body) {
        return campaigns.plan(user.id(), id, body.strength, body.days);
    }

    @PostMapping("/public-relations")
    CampaignService.Outcome publicRelations(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                            @Valid @RequestBody PublicRequest body) {
        filter.requireClean(body.description);
        limiter.check("campaign:" + user.id(), RATINGS_PER_HOUR, Duration.ofHours(1));
        return campaigns.publicRelations(user.id(), id, body.description.strip(), body.days);
    }

    @PostMapping("/public-relations/answers")
    CampaignService.Outcome answer(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                   @Valid @RequestBody AnswerRequest body) {
        filter.requireClean(body.answers.toArray(String[]::new));
        limiter.check("campaign-answer:" + user.id(), RATINGS_PER_HOUR, Duration.ofHours(1));
        return campaigns.answer(user.id(), id, body.answers);
    }
}
