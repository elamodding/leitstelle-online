package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.ranks.RankService.Rank;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Ränge der Spieler: Namen, Symbole, Farben, Schwellen und Prämien. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/ranks")
@Requires(Permission.ECONOMY)
class RankController {

    /** @param players Zahl der Spieler je Rang */
    record Overview(List<Rank> ranks, Map<Long, Long> players) {
    }

    /** @param loaded Liste, wie sie vor dem Ändern war, {@code null} = ungeprüft */
    record RanksRequest(@NotNull(message = "Die Ränge fehlen.") List<@NotNull(message = "Ein Rang ist leer.") Rank> ranks, List<Rank> loaded) {
    }

    private static final Target TARGET = new Target("ranks", null, "Ränge der Spieler");

    private final RankService ranks;
    private final AuditService audit;

    RankController(RankService ranks, AuditService audit) {
        this.ranks = ranks;
        this.audit = audit;
    }

    @GetMapping
    Overview overview() {
        return new Overview(ranks.all(), ranks.players());
    }

    @PutMapping
    @Requires(Permission.RANKS_EDIT)
    @Transactional
    public Overview save(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody RanksRequest body) {
        List<Rank> before = ranks.all();
        ranks.save(body.ranks, body.loaded);
        audit.log(admin, "Ränge geändert", TARGET, null, before, ranks.all());
        return overview();
    }

    @PostMapping("/restore")
    @Requires(Permission.RANKS_EDIT)
    @Transactional
    public Overview restore(@AuthenticationPrincipal SessionUser admin) {
        List<Rank> before = ranks.all();
        ranks.restore();
        audit.log(admin, "Ränge auf Vorgaben zurückgesetzt", TARGET, null, before, ranks.all());
        return overview();
    }
}
