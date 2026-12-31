package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.BoosterAdminController.GiftRequest;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.creators.CreatorService;
import de.leitstellelive.creators.CreatorService.Code;
import de.leitstellelive.creators.CreatorService.Plan;
import de.leitstellelive.creators.CreatorService.Player;
import de.leitstellelive.creators.CreatorService.Reward;
import de.leitstellelive.creators.CreatorService.Stage;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.SiteAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Creator-Codes anlegen, mit Spielern verknüpfen und ihre Belohnungen festlegen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/creators")
@Requires(Permission.CREATORS)
public class CreatorAdminController {

    /**
     * @param plan    Vorlage für neue Codes
     * @param address Adresse des Spiels für die Links, {@code null}, solange der Server sie nicht kennt
     */
    record Overview(boolean enabled, Plan plan, List<Code> codes, String address) {
    }

    record RewardRequest(@Min(value = 0, message = "Die Credits dürfen nicht negativ sein.")
                         @Max(value = 100_000_000, message = "Das sind zu viele Credits.") long credits,
                         @Min(value = 0, message = "Die Rangpunkte dürfen nicht negativ sein.")
                         @Max(value = 100_000_000, message = "Das sind zu viele Rangpunkte.") long points,
                         @NotNull(message = "Die Booster fehlen.") @Size(max = 10, message = "Höchstens 10 Booster sind möglich.")
                         List<@NotNull(message = "Ungültiger Booster.") @Valid GiftRequest> boosters) {
        Reward reward() {
            return new Reward(credits, points, boosters.stream().map(GiftRequest::gift).toList());
        }
    }

    record StageRequest(@Min(value = 1, message = "Eine Stufe braucht mindestens 1 Registrierung.")
                        @Max(value = 1_000_000, message = "Eine Stufe geht bis 1.000.000 Registrierungen.") int count,
                        @NotNull(message = "Die Belohnung einer Stufe fehlt.") @Valid RewardRequest reward) {
    }

    record PlanRequest(@NotNull(message = "Die Belohnung für das Eingeben fehlt.") @Valid RewardRequest welcome,
                       @NotNull(message = "Die Stufen fehlen.") @Size(min = 1, max = 30, message = "Lege 1 bis 30 Stufen an.")
                       List<@NotNull(message = "Ungültige Stufe.") @Valid StageRequest> stages) {
        Plan plan() {
            Plan plan = new Plan(welcome.reward(), stages.stream().map(s -> new Stage(s.count, s.reward.reward()))
                    .sorted(Comparator.comparingInt(Stage::count)).toList());
            if (plan.welcome().empty()) {
                throw ApiException.badRequest("Für das Eingeben des Codes gibt es immer eine Belohnung. Gib Credits, Rangpunkte oder einen Booster an.");
            }
            if (plan.stages().stream().mapToInt(Stage::count).distinct().count() < plan.stages().size()) {
                throw ApiException.badRequest("Zwei Stufen haben dieselbe Anzahl.");
            }
            plan.stages().stream().filter(s -> s.reward().empty()).findFirst().ifPresent(s -> {
                throw ApiException.badRequest("Die Stufe mit " + s.count() + " Registrierungen hat keine Belohnung.");
            });
            return plan;
        }
    }

    record CodeRequest(@NotNull(message = "Der Code fehlt.")
                       @Pattern(regexp = "[A-Za-z0-9_-]{3,20}", message = "Der Code braucht 3 bis 20 Zeichen: Buchstaben ohne Umlaute, Ziffern, Binde- oder Unterstrich.")
                       String code,
                       @NotNull(message = "Wähle den Spieler, dem der Code gehört.") Long userId,
                       boolean active,
                       @NotNull(message = "Die Bemerkung fehlt.") @Size(max = 500, message = "Die Bemerkung ist zu lang.") String note,
                       @NotNull(message = "Die Belohnungen fehlen.") @Valid PlanRequest plan) {
    }

    private final CreatorService creators;
    private final SiteAddress site;
    private final JdbcClient db;
    private final AuditService audit;

    CreatorAdminController(CreatorService creators, SiteAddress site, JdbcClient db, AuditService audit) {
        this.creators = creators;
        this.site = site;
        this.db = db;
        this.audit = audit;
    }

    @GetMapping
    Overview overview() {
        return new Overview(creators.enabled(), creators.plan(), creators.all(), site.known().orElse(null));
    }

    /** Vorlage für neue Codes. Vorhandene behalten ihre Belohnungen. */
    @PutMapping("/plan")
    @Requires(Permission.CREATORS_EDIT)
    @Transactional
    public Plan savePlan(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody PlanRequest body) {
        Plan before = creators.plan();
        creators.savePlan(body.plan());
        audit.log(admin, "Vorlage der Creator-Codes geändert", new Target("creator", null, "Vorlage"), null, before, body.plan());
        return creators.plan();
    }

    /** Mit Nummer 0 entsteht ein neuer Code. */
    @PutMapping("/{id}")
    @Requires(Permission.CREATORS_EDIT)
    @Transactional
    public Code save(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody CodeRequest body) {
        Code before = id == 0 ? null : code(id);
        if (body.userId == admin.id() && admin.role() != Role.OWNER) {
            throw ApiException.forbidden("Deinen eigenen Creator-Code legt jemand anderes aus dem Team an.");
        }
        if (!db.sql("SELECT EXISTS (SELECT 1 FROM users WHERE id = :id)").param("id", body.userId).query(Boolean.class).single()) {
            throw ApiException.notFound("Spieler nicht gefunden.");
        }
        Code after = code(creators.save(id, body.code, body.userId, body.active, body.note.trim(), body.plan.plan()));
        audit.log(admin, before == null ? "Creator-Code angelegt" : "Creator-Code geändert", new Target("creator", after.id(), after.code()),
                null, before, after);
        return after;
    }

    record ActiveRequest(boolean active) {
    }

    /** Nur der Schalter, damit niemand nebenbei Änderungen eines anderen zurücknimmt. */
    @PutMapping("/{id}/active")
    @Requires(Permission.CREATORS_EDIT)
    @Transactional
    public Code activate(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody ActiveRequest body) {
        Code before = code(id);
        creators.activate(id, body.active);
        audit.log(admin, body.active ? "Creator-Code eingeschaltet" : "Creator-Code abgeschaltet", new Target("creator", id, before.code()),
                null, Map.of("active", before.active()), Map.of("active", body.active));
        return code(id);
    }

    @DeleteMapping("/{id}")
    @Requires(Permission.CREATORS_EDIT)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Code code = code(id);
        creators.delete(id);
        audit.log(admin, "Creator-Code gelöscht", new Target("creator", id, code.code()), null, code, null);
    }

    /** Wer sich mit dem Code registriert hat, die neuesten zuerst. */
    @GetMapping("/{id}/players")
    List<Player> players(@PathVariable long id) {
        return creators.players(code(id).id());
    }

    /** Eine Registrierung nicht mehr mitzählen, zum Beispiel ein Zweitkonto. */
    @DeleteMapping("/{id}/players/{userId}")
    @Requires(Permission.CREATORS_EDIT)
    @Transactional
    public void discount(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable long userId) {
        Code code = code(id);
        creators.discount(id, userId);
        audit.log(admin, "Registrierung nicht mehr gezählt", new Target("creator", id, code.code()), Map.of("userId", userId));
    }

    private Code code(long id) {
        return creators.find(id).orElseThrow(() -> ApiException.notFound("Diesen Code gibt es nicht mehr."));
    }
}
