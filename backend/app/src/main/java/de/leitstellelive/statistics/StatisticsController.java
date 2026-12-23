package de.leitstellelive.statistics;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.routing.RoutingClient.Coverage;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import java.time.Duration;
import java.util.Set;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
class StatisticsController {

    private static final Set<Integer> PERIODS = Set.of(1, 7, 30);
    private static final int MAX_MINUTES = 20;

    private final StatisticsService statistics;
    private final CoverageService coverage;
    private final RateLimiter limiter;

    StatisticsController(StatisticsService statistics, CoverageService coverage, RateLimiter limiter) {
        this.statistics = statistics;
        this.coverage = coverage;
        this.limiter = limiter;
    }

    @GetMapping("/statistics")
    StatisticsService.Statistics statistics(@AuthenticationPrincipal SessionUser user,
                                            @RequestParam(defaultValue = "7") int days) {
        if (!PERIODS.contains(days)) {
            throw ApiException.badRequest("Wähle 1, 7 oder 30 Tage.");
        }
        limiter.check("statistics:" + user.id(), 60, Duration.ofMinutes(1));
        return statistics.of(user.id(), days);
    }

    @GetMapping("/coverage")
    Coverage coverage(@AuthenticationPrincipal SessionUser user, @RequestParam int minutes,
                      @RequestParam(required = false) String org) {
        if (minutes < 1 || minutes > MAX_MINUTES) {
            throw ApiException.badRequest("Wähle 1 bis " + MAX_MINUTES + " Minuten.");
        }
        limiter.check("coverage:" + user.id(), 40, Duration.ofMinutes(1));
        return coverage.of(user.id(), org, minutes);
    }
}
