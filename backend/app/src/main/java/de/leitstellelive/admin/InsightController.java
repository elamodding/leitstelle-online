package de.leitstellelive.admin;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.insights.Insights;
import de.leitstellelive.insights.Insights.Topic;
import de.leitstellelive.insights.Report;
import java.util.Arrays;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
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

    private final Insights insights;

    InsightController(Insights insights) {
        this.insights = insights;
    }

    @GetMapping
    Choices choices() {
        return new Choices(Arrays.stream(Topic.values()).map(t -> new TopicChoice(t.key(), t.label())).toList(), Insights.DAYS);
    }

    @GetMapping("/{topic}")
    Report report(@PathVariable String topic, @RequestParam(defaultValue = "30") int days, @RequestParam(defaultValue = "false") boolean fresh) {
        Topic wanted = Arrays.stream(Topic.values()).filter(t -> t.key().equals(topic)).findFirst().orElseThrow(() -> ApiException.notFound("Dieses Thema gibt es nicht."));
        if (!Insights.DAYS.contains(days)) {
            throw ApiException.badRequest("Diesen Zeitraum gibt es nicht.");
        }
        return insights.report(wanted, days, fresh);
    }
}
