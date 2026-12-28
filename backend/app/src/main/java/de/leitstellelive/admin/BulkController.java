package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Massenaktionen für alle Spieler, einzelne oder die Mitglieder eines Verbunds, für ihre Fahrzeuge und offenen Einsätze. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/bulk")
@Requires(Permission.BULK)
public class BulkController {

    private static final long MAX_CREDITS = 100_000_000;

    /**
     * @param text   Begründung oder Nachricht
     * @param userIds nur diese Spieler, dann ohne Verbund
     * @param reward nur bei Einsätzen und dort Pflicht: mit voller Vergütung beenden
     */
    record BulkRequest(@NotNull(message = "Die Aktion fehlt.") BulkService.Action action, Long allianceId, long amount,
                       String training, @Size(max = 100, message = "Der Betreff ist zu lang.") String title,
                       @NotBlank(message = "Bitte gib eine Begründung oder einen Text an.")
                       @Size(max = 4000, message = "Der Text ist zu lang.") String text, Boolean reward,
                       @Size(min = 1, max = 500, message = "Wähle zwischen 1 und 500 Spieler.") List<@NotNull Long> userIds) {
    }

    private final BulkService bulk;
    private final Catalog catalog;
    private final AuditService audit;

    BulkController(BulkService bulk, Catalog catalog, AuditService audit) {
        this.bulk = bulk;
        this.catalog = catalog;
        this.audit = audit;
    }

    @GetMapping
    List<BulkService.Overview> latest() {
        return bulk.latest();
    }

    /** So viele Spieler oder Einsätze wären betroffen. */
    @GetMapping("/count")
    Map<String, Integer> count(@RequestParam(required = false) Long allianceId,
                               @RequestParam(required = false) BulkService.Action action, @RequestParam(required = false) List<Long> userIds) {
        return Map.of("count", bulk.count(new BulkService.Request(action, allianceId, 0, null, null, null, null, null, userIds == null || userIds.isEmpty() ? null : userIds, null)));
    }

    @PostMapping
    @Transactional
    public Map<String, Long> create(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody BulkRequest body) {
        if (body.userIds != null && body.allianceId != null) {
            throw ApiException.badRequest("Wähle entweder einen Verbund oder einzelne Spieler.");
        }
        switch (body.action) {
            case CREDITS -> {
                if (body.amount < 1 || body.amount > MAX_CREDITS) {
                    throw ApiException.badRequest("Wähle einen Betrag zwischen 1 und 100 Millionen Credits.");
                }
                if (body.text.length() > 200) {
                    throw ApiException.badRequest("Die Begründung darf höchstens 200 Zeichen haben.");
                }
            }
            case TRAINING -> {
                if (catalog.trainings().stream().noneMatch(t -> t.key().equals(body.training))) {
                    throw ApiException.badRequest("Wähle eine Ausbildung.");
                }
            }
            case MESSAGE -> {
                if (body.title == null || body.title.isBlank()) {
                    throw ApiException.badRequest("Der Betreff fehlt.");
                }
            }
            case VEHICLES -> {
            }
            case MISSIONS -> {
                if (body.reward == null) {
                    throw ApiException.badRequest("Wähle, ob die Einsätze vergütet werden.");
                }
            }
        }
        long id = bulk.create(admin.id(), new BulkService.Request(body.action, body.allianceId, body.amount,
                body.training, body.title, body.text.trim(), null, null, body.userIds == null ? null : body.userIds.stream().distinct().sorted().toList(),
                body.action == BulkService.Action.MISSIONS ? body.reward : null));
        audit.log(admin, "Massenaktion gestartet", new Target("bulk", id, body.action.name()), body.text, null, body);
        return Map.of("id", id);
    }
}
