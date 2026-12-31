package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.BoosterAdminController.GiftRequest;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.milestones.MilestoneService;
import de.leitstellelive.milestones.MilestoneService.Plan;
import de.leitstellelive.milestones.MilestoneService.Reached;
import de.leitstellelive.milestones.MilestoneService.Stage;
import de.leitstellelive.milestones.MilestoneService.Track;
import de.leitstellelive.milestones.MilestoneService.Type;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Comparator;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Meilensteine der Gemeinschaft: Stufen, Texte und was dafür schon erreicht ist. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/milestones")
@Requires(Permission.BOOSTERS)
public class MilestoneAdminController {

    /** @param online gerade gleichzeitig im Spiel, {@code players} registriert */
    record Overview(boolean enabled, long online, long players, Plan plan, List<Reached> reached) {
    }

    record StageRequest(@Min(value = 2, message = "Ein Meilenstein beginnt bei 2 Spielern.")
                        @Max(value = 1_000_000, message = "Ein Meilenstein geht bis 1.000.000 Spieler.") int count,
                        @Min(value = 0, message = "Die Credits dürfen nicht negativ sein.")
                        @Max(value = 100_000_000, message = "Das sind zu viele Credits.") long credits,
                        @NotNull(message = "Die Booster fehlen.") @Size(max = 10, message = "Höchstens 10 Booster sind möglich.")
                        List<@NotNull(message = "Ungültiger Booster.") @Valid GiftRequest> boosters) {
    }

    record TrackRequest(@NotBlank(message = "Die Überschrift fehlt.")
                        @Size(max = 50, message = "Die Überschrift darf höchstens 50 Zeichen haben.") String title,
                        @NotBlank(message = "Der Text fehlt.") @Size(max = 450, message = "Der Text darf höchstens 450 Zeichen haben.") String text,
                        @NotNull(message = "Die Stufen fehlen.") @Size(max = 40, message = "Höchstens 40 Stufen sind möglich.")
                        List<@NotNull(message = "Ungültige Stufe.") @Valid StageRequest> stages) {
        Track track() {
            if (stages.stream().mapToInt(StageRequest::count).distinct().count() < stages.size()) {
                throw ApiException.badRequest("Zwei Stufen haben dieselbe Anzahl.");
            }
            stages.stream().filter(s -> s.credits == 0 && s.boosters.isEmpty()).findFirst().ifPresent(s -> {
                throw ApiException.badRequest("Die Stufe " + s.count + " hat keine Belohnung.");
            });
            if (MilestoneService.fill(title, 1_000_000).length() > 60 || MilestoneService.fill(text, 1_000_000).length() > 500) {
                throw ApiException.badRequest("Mit eingesetzter Zahl wird die Überschrift oder der Text zu lang.");
            }
            return new Track(title.trim(), text.trim(), stages.stream().map(s -> new Stage(s.count, s.credits,
                    s.boosters.stream().map(GiftRequest::gift).toList())).sorted(Comparator.comparingInt(Stage::count)).toList());
        }
    }

    record PlanRequest(@Min(value = 1, message = "Die Belohnung ist 1 bis 60 Tage abholbar.")
                       @Max(value = 60, message = "Die Belohnung ist 1 bis 60 Tage abholbar.") int days, boolean discord,
                       @NotNull(message = "Die Stufen für gleichzeitige Spieler fehlen.") @Valid TrackRequest online,
                       @NotNull(message = "Die Stufen für Registrierungen fehlen.") @Valid TrackRequest players) {
    }

    private final MilestoneService milestones;
    private final AuditService audit;

    MilestoneAdminController(MilestoneService milestones, AuditService audit) {
        this.milestones = milestones;
        this.audit = audit;
    }

    @GetMapping
    Overview overview() {
        return new Overview(milestones.enabled(), milestones.current(Type.ONLINE), milestones.current(Type.PLAYERS), milestones.plan(),
                milestones.reached());
    }

    @PutMapping
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Overview save(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody PlanRequest body) {
        Plan before = milestones.plan();
        Plan after = new Plan(body.days, body.discord, body.online.track(), body.players.track());
        milestones.save(after);
        audit.log(admin, "Meilensteine geändert", new Target("milestones", null, "Meilensteine"), null, before, after);
        return overview();
    }

    /** Zurück zu den Stufen und Texten des Spiels. */
    @DeleteMapping
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Overview restore(@AuthenticationPrincipal SessionUser admin) {
        Plan before = milestones.plan();
        milestones.restore();
        audit.log(admin, "Meilensteine zurückgesetzt", new Target("milestones", null, "Meilensteine"), null, before, milestones.plan());
        return overview();
    }
}
