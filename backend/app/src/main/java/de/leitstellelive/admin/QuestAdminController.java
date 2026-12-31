package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.BoosterAdminController.GiftRequest;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.quests.QuestPlan;
import de.leitstellelive.quests.QuestPlan.Bonus;
import de.leitstellelive.quests.QuestPlan.Metric;
import de.leitstellelive.quests.QuestPlan.Quest;
import de.leitstellelive.quests.QuestPlan.Track;
import de.leitstellelive.quests.QuestService;
import de.leitstellelive.quests.QuestService.Stats;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tägliche, wöchentliche und monatliche Missionen: Ziele, Anzahl und Belohnungen. */
@RestController
@RequestMapping("/api/v1/admin/quests")
@Requires(Permission.BOOSTERS)
public class QuestAdminController {

    record Overview(boolean enabled, QuestPlan plan, List<Stats> stats) {
    }

    record QuestRequest(@Size(max = 80, message = "Der Text darf höchstens 80 Zeichen haben.") String title,
                        @NotNull(message = "Das Ziel fehlt.") Metric metric,
                        @Pattern(regexp = Organization.PATTERN, message = "Diese Organisation gibt es nicht.") String org,
                        @Min(value = 1, message = "Die Anzahl muss mindestens 1 sein.")
                        @Max(value = 1_000_000_000, message = "Die Anzahl ist zu groß.") long target,
                        @Min(value = 0, message = "Die Credits dürfen nicht negativ sein.")
                        @Max(value = 100_000_000, message = "Das sind zu viele Credits.") long credits,
                        @NotNull(message = "Die Booster fehlen.") @Size(max = 10, message = "Höchstens 10 Booster sind möglich.")
                        List<@NotNull(message = "Ungültiger Booster.") @Valid GiftRequest> boosters) {
        Quest quest() {
            if (credits == 0 && boosters.isEmpty()) {
                throw ApiException.badRequest("Eine Mission hat noch keine Belohnung.");
            }
            boolean byOrg = metric == Metric.MISSIONS || metric == Metric.ARRIVALS;
            return new Quest(title == null || title.isBlank() ? null : title.trim(), metric, byOrg ? org : null, target, credits,
                    boosters.stream().map(GiftRequest::gift).toList());
        }
    }

    /** Tägliche Missionen können nicht zählen, wie viele tägliche schon geschafft sind, sie selbst wäre ja dabei. */
    private static void require(TrackRequest track, int days, Metric... impossible) {
        for (QuestRequest quest : track.quests) {
            if (quest.metric == Metric.CATCH) {
                throw ApiException.badRequest("Figuren zum Anklicken gibt es nur an Feiertagen.");
            }
            if (List.of(impossible).contains(quest.metric)) {
                throw ApiException.badRequest("Dieses Ziel passt nicht zu diesem Zeitraum: Es zählt Missionen, die gleich lang oder länger laufen.");
            }
            if (quest.metric == Metric.DAYS && quest.target > days) {
                throw ApiException.badRequest("So viele Tage hat dieser Zeitraum nicht. Möglich sind höchstens " + days + ".");
            }
        }
    }

    record BonusRequest(@Min(value = 0, message = "Die Credits dürfen nicht negativ sein.")
                        @Max(value = 100_000_000, message = "Das sind zu viele Credits.") long credits, boolean random,
                        @NotNull(message = "Die Booster fehlen.") @Size(max = 10, message = "Höchstens 10 Booster sind möglich.")
                        List<@NotNull(message = "Ungültiger Booster.") @Valid GiftRequest> boosters) {
        Bonus bonus() {
            return new Bonus(credits, random, boosters.stream().map(GiftRequest::gift).toList());
        }
    }

    record TrackRequest(@Min(value = 1, message = "Jeder Spieler bekommt 1 bis 20 Missionen.")
                        @Max(value = 20, message = "Jeder Spieler bekommt 1 bis 20 Missionen.") int count,
                        @NotNull(message = "Der Bonus fehlt.") @Valid BonusRequest bonus,
                        @NotNull(message = "Die Missionen fehlen.") @Size(min = 1, max = 200, message = "Es braucht 1 bis 200 Missionen.")
                        List<@NotNull(message = "Ungültige Mission.") @Valid QuestRequest> quests) {
        Track track() {
            return new Track(count, bonus.bonus(),
                    quests.stream().map(QuestRequest::quest).toList());
        }
    }

    record PlanRequest(@NotNull(message = "Die täglichen Missionen fehlen.") @Valid TrackRequest daily,
                       @NotNull(message = "Die wöchentlichen Missionen fehlen.") @Valid TrackRequest weekly,
                       @NotNull(message = "Die monatlichen Missionen fehlen.") @Valid TrackRequest monthly) {
    }

    private final QuestService quests;
    private final AuditService audit;

    QuestAdminController(QuestService quests, AuditService audit) {
        this.quests = quests;
        this.audit = audit;
    }

    @GetMapping
    Overview overview() {
        return new Overview(quests.enabled(), quests.plan(), quests.stats());
    }

    /** Laufende Missionen der Spieler bleiben, die Änderung gilt ab dem nächsten Zeitraum. */
    @PutMapping
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Overview save(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody PlanRequest body) {
        require(body.daily, 1, Metric.DAILIES, Metric.WEEKLIES);
        require(body.weekly, 7, Metric.WEEKLIES);
        require(body.monthly, 28);
        QuestPlan before = quests.plan();
        QuestPlan after = new QuestPlan(body.daily.track(), body.weekly.track(), body.monthly.track());
        quests.save(after);
        audit.log(admin, "Missionen geändert", new Target("quests", null, "Missionen"), null, before, after);
        return overview();
    }

    @DeleteMapping
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Overview restore(@AuthenticationPrincipal SessionUser admin) {
        QuestPlan before = quests.plan();
        quests.restore();
        audit.log(admin, "Missionen zurückgesetzt", new Target("quests", null, "Missionen"), null, before, quests.plan());
        return overview();
    }
}
