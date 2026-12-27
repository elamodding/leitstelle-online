package de.leitstellelive.admin;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.insights.Insights;
import de.leitstellelive.insights.Insights.Topic;
import de.leitstellelive.insights.Report;
import de.leitstellelive.users.SessionUser;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Statistiken über das ganze Spiel. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/insights")
@Requires(Permission.STATISTICS)
class InsightController {

    record TopicChoice(String key, String label) {
    }

    record Choices(List<TopicChoice> topics, List<Integer> days) {
    }

    /** Themen, die über „Statistiken“ hinaus ein weiteres Recht brauchen. */
    private static final Map<Topic, Permission> EXTRA = Map.of(Topic.SUPPORT, Permission.AUDIT, Topic.SERVER, Permission.SYSTEM);

    private final Insights insights;
    private final AdminAccess access;

    InsightController(Insights insights, AdminAccess access) {
        this.insights = insights;
        this.access = access;
    }

    private static boolean may(Topic topic, Set<Permission> rights) {
        return !EXTRA.containsKey(topic) || rights.contains(EXTRA.get(topic));
    }

    @GetMapping
    Choices choices(@AuthenticationPrincipal SessionUser admin) {
        Set<Permission> rights = access.permissions(admin.role());
        return new Choices(Arrays.stream(Topic.values()).filter(t -> may(t, rights)).map(t -> new TopicChoice(t.key(), t.label())).toList(), Insights.DAYS);
    }

    /** Antwortet mit 202 und ohne Inhalt, solange noch gerechnet wird. */
    @GetMapping("/{topic}")
    ResponseEntity<Report> report(@AuthenticationPrincipal SessionUser admin, @PathVariable String topic, @RequestParam(defaultValue = "30") int days, @RequestParam(defaultValue = "false") boolean fresh) {
        Topic wanted = Arrays.stream(Topic.values()).filter(t -> t.key().equals(topic)).findFirst().orElseThrow(() -> ApiException.notFound("Dieses Thema gibt es nicht."));
        if (!Insights.DAYS.contains(days)) {
            throw ApiException.badRequest("Diesen Zeitraum gibt es nicht.");
        }
        Set<Permission> rights = access.permissions(admin.role());
        if (!may(wanted, rights)) {
            throw ApiException.forbidden("Dafür fehlt dir das Recht.");
        }
        return insights.report(wanted, days, fresh).map(r -> rights.contains(Permission.PLAYERS_VIEW) ? r : r.withoutPlayers())
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.accepted().build());
    }
}
