package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.PlayerService.Account;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.medals.MedalPlan;
import de.leitstellelive.medals.MedalPlan.Medal;
import de.leitstellelive.medals.MedalPlan.Metal;
import de.leitstellelive.medals.MedalPlan.Metric;
import de.leitstellelive.medals.MedalPlan.Shape;
import de.leitstellelive.medals.MedalPlan.Symbol;
import de.leitstellelive.medals.MedalService;
import de.leitstellelive.medals.MedalService.Earned;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Auszeichnungen festlegen, von Hand verleihen und zurücknehmen. */
@RestController
@RequestMapping("/api/v1/admin/medals")
@Requires(Permission.BOOSTERS)
public class MedalAdminController {

    /** @param holders so viele Spieler haben sie, nach Schlüssel */
    record Overview(boolean enabled, List<Medal> medals, Map<String, Long> holders) {
    }

    record MedalRequest(@NotNull(message = "Der Schlüssel fehlt.") @Pattern(regexp = "[a-z0-9-]{2,40}", message = "Ungültiger Schlüssel.") String key,
                        @NotBlank(message = "Eine Auszeichnung hat noch keinen Namen.") @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.") String name,
                        @NotNull(message = "Der Text fehlt.") @Size(max = 200, message = "Der Text darf höchstens 200 Zeichen haben.") String text,
                        @NotNull(message = "Die Bedingung fehlt.") Metric metric,
                        @Pattern(regexp = Organization.PATTERN, message = "Diese Organisation gibt es nicht.") String org,
                        @Min(value = 1, message = "Die Anzahl muss mindestens 1 sein.")
                        @Max(value = 1_000_000_000_000L, message = "Die Anzahl ist zu groß.") long target,
                        @NotNull(message = "Die Form fehlt.") Shape shape, @NotNull(message = "Das Metall fehlt.") Metal metal,
                        @NotNull(message = "Die Farbe des Bands fehlt.") @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "Ungültige Farbe.") String ribbon,
                        @Min(value = 0, message = "Die Credits dürfen nicht negativ sein.")
                        @Max(value = 100_000_000, message = "Das sind zu viele Credits.") long credits,
                        Symbol symbol, @Pattern(regexp = "#[0-9a-fA-F]{6}", message = "Ungültige Farbe.") String stripe,
                        @Size(max = 500, message = "Die Wörter dürfen zusammen höchstens 500 Zeichen haben.") String words) {
        Medal medal() {
            return new Medal(key, name.strip(), text.strip(), metric, metric == Metric.MISSIONS || metric == Metric.DUTY_DAYS ? org : null, target, shape, metal,
                    ribbon.toLowerCase(Locale.ROOT), credits, symbol, stripe == null ? null : stripe.toLowerCase(Locale.ROOT),
                    metric != Metric.MISSIONS || words == null || words.isBlank() ? null : words.strip());
        }
    }

    record PlanRequest(@NotNull(message = "Die Auszeichnungen fehlen.") @Size(min = 1, max = 800, message = "Möglich sind 1 bis 800 Auszeichnungen.")
                       List<@NotNull(message = "Ungültige Auszeichnung.") @Valid MedalRequest> medals) {
    }

    private final MedalService medals;
    private final PlayerService players;
    private final AuditService audit;

    MedalAdminController(MedalService medals, PlayerService players, AuditService audit) {
        this.medals = medals;
        this.players = players;
        this.audit = audit;
    }

    @GetMapping
    Overview overview() {
        return new Overview(medals.enabled(), medals.plan().medals(), medals.holders());
    }

    /** Schon verliehene bleiben den Spielern, solange es die Auszeichnung gibt. */
    @PutMapping
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Overview save(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody PlanRequest body) {
        MedalPlan before = medals.plan();
        MedalPlan after = new MedalPlan(body.medals.stream().map(MedalRequest::medal).toList());
        medals.save(after);
        audit.log(admin, "Auszeichnungen geändert", new Target("medals", null, "Auszeichnungen"), null, before, after);
        return overview();
    }

    @DeleteMapping
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Overview restore(@AuthenticationPrincipal SessionUser admin) {
        MedalPlan before = medals.plan();
        medals.restore();
        audit.log(admin, "Auszeichnungen zurückgesetzt", new Target("medals", null, "Auszeichnungen"), null, before, medals.plan());
        return overview();
    }

    @GetMapping("/players/{id}")
    List<Earned> of(@PathVariable long id) {
        players.account(id);
        return medals.of(id);
    }

    @PostMapping("/players/{id}/{key}")
    @Requires(Permission.BOOSTERS_GIVE)
    @Transactional
    public List<Earned> give(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable String key) {
        Account player = players.account(id);
        Medal medal = medal(key);
        if (medals.give(id, List.of(medal)).isEmpty()) {
            throw ApiException.conflict("Diese Auszeichnung hat der Spieler schon.");
        }
        audit.log(admin, "Auszeichnung verliehen", new Target("player", id, player.name()), medal.name());
        return medals.of(id);
    }

    @DeleteMapping("/players/{id}/{key}")
    @Requires(Permission.BOOSTERS_GIVE)
    @Transactional
    public List<Earned> take(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable String key) {
        Account player = players.account(id);
        if (medals.take(id, key)) {
            audit.log(admin, "Auszeichnung genommen", new Target("player", id, player.name()), medal(key).name());
        }
        return medals.of(id);
    }

    private Medal medal(String key) {
        return medals.plan().medals().stream().filter(m -> m.key().equals(key)).findFirst().orElseThrow(() -> ApiException.notFound("Diese Auszeichnung gibt es nicht."));
    }
}
