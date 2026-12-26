package de.leitstellelive.statistics;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.RoutingClient.Coverage;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1")
class StatisticsController {

    private static final Set<Integer> PERIODS = Set.of(1, 7, 30);
    private static final int MAX_MINUTES = 20;

    private final StatisticsService statistics;
    private final StationStatistics stations;
    private final CoverageService coverage;
    private final ActivityStatistics activity;
    private final OnlinePlayers online;
    private final AllianceDashboard alliance;
    private final GameSettings settings;
    private final RateLimiter limiter;

    StatisticsController(StatisticsService statistics, StationStatistics stations, CoverageService coverage, ActivityStatistics activity,
                         OnlinePlayers online, AllianceDashboard alliance, GameSettings settings, RateLimiter limiter) {
        this.statistics = statistics;
        this.stations = stations;
        this.coverage = coverage;
        this.activity = activity;
        this.online = online;
        this.alliance = alliance;
        this.settings = settings;
        this.limiter = limiter;
    }

    @GetMapping("/statistics")
    StatisticsService.Statistics statistics(@AuthenticationPrincipal SessionUser user,
                                            @RequestParam(defaultValue = "7") int days) {
        check(user, days);
        return statistics.of(user.id(), days);
    }

    /** Einsätze, Verdienst und Fahrzeuge im Verlauf, dazu die Zahlen seit der Registrierung. */
    @GetMapping("/statistics/activity")
    ActivityStatistics.Activity activity(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "7") int days) {
        check(user, days);
        return activity.of(user.id(), days);
    }

    /** Wer gerade spielt. */
    @GetMapping("/online")
    OnlinePlayers.Online online(@AuthenticationPrincipal SessionUser user) {
        if (!settings.getBoolean("feature.onlineList")) {
            throw ApiException.notFound("Diese Übersicht ist abgeschaltet.");
        }
        limiter.check("online:" + user.id(), 30, Duration.ofMinutes(1));
        return online.seenBy(user.id());
    }

    /** Startseite des eigenen Verbunds. */
    @GetMapping("/alliance/overview")
    AllianceDashboard.Overview alliance(@AuthenticationPrincipal SessionUser user) {
        limiter.check("alliance-overview:" + user.id(), 30, Duration.ofMinutes(1));
        return alliance.of(user.id());
    }

    /** Alle eigenen Wachen im Überblick. */
    @GetMapping("/statistics/stations")
    List<StationStatistics.Summary> stations(@AuthenticationPrincipal SessionUser user,
                                             @RequestParam(defaultValue = "7") int days) {
        check(user, days);
        return stations.of(user.id(), days);
    }

    @GetMapping("/statistics/stations/{id}")
    StationStatistics.Detail station(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                     @RequestParam(defaultValue = "7") int days) {
        check(user, days);
        return stations.of(user.id(), id, days);
    }

    private void check(SessionUser user, int days) {
        if (!PERIODS.contains(days)) {
            throw ApiException.badRequest("Wähle 1, 7 oder 30 Tage.");
        }
        limiter.check("statistics:" + user.id(), 60, Duration.ofMinutes(1));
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
