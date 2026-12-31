package de.leitstellelive.admin;

import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.PlayerService.Account;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.missions.OwnMissions.Entry;
import de.leitstellelive.missions.OwnMissions;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Einsätze der Spieler freigeben, ablehnen, überarbeiten und ins Spiel für alle übernehmen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/moderation/own-missions")
@Requires(Permission.MODERATION)
public class OwnMissionAdminController {

    record ReasonRequest(@NotBlank(message = "Bitte gib eine Begründung an, der Spieler bekommt sie zu sehen.")
                         @Size(max = 300, message = "Die Begründung darf höchstens 300 Zeichen haben.") String reason) {
    }

    record BlockRequest(boolean blocked, @NotBlank(message = "Bitte gib eine Begründung an.")
                        @Size(max = 300, message = "Die Begründung darf höchstens 300 Zeichen haben.") String reason) {
    }

    /**
     * @param base {@code updatedAt} der geprüften Fassung
     * @param data überarbeitete Fassung, {@code null} = so wie eingereicht
     */
    record ApproveRequest(@NotNull(message = "Der Stand fehlt.") Instant base, ObjectNode data) {
    }

    record EditRequest(@NotNull(message = "Der Stand fehlt.") Instant base, @NotNull(message = "Der Inhalt fehlt.") ObjectNode data) {
    }

    record TakeOverRequest(@NotNull(message = "Der Stand fehlt.") Instant base) {
    }

    /** @param pending noch nicht entschieden, die ältesten zuerst @param blocked Verfasser darunter, die nichts mehr bauen dürfen */
    record Work(List<Entry> pending, List<OwnMissions.ReportCase> reports, Set<Long> blocked) {
    }

    record Published(List<Entry> missions, Set<Long> blocked) {
    }

    private final OwnMissions missions;
    private final PlayerService players;
    private final AuditService audit;

    OwnMissionAdminController(OwnMissions missions, PlayerService players, AuditService audit) {
        this.missions = missions;
        this.players = players;
        this.audit = audit;
    }

    @GetMapping
    Work work(@AuthenticationPrincipal SessionUser admin) {
        List<Entry> pending = missions.pending(admin.id());
        List<OwnMissions.ReportCase> reports = missions.reports(admin.id(), ModerationService.below(admin.role()));
        return new Work(pending, reports, blocked(Stream.concat(pending.stream(), reports.stream().map(OwnMissions.ReportCase::mission))));
    }

    @GetMapping("/published")
    Published published(@AuthenticationPrincipal SessionUser admin, @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "") String org,
                        @RequestParam(defaultValue = "0") int page) {
        List<Entry> found = missions.published(admin.id(), q, org, Math.max(0, page));
        return new Published(found, blocked(found.stream()));
    }

    private Set<Long> blocked(Stream<Entry> entries) {
        return missions.blockedAmong(entries.map(Entry::authorId).collect(Collectors.toSet()));
    }

    @PostMapping("/{id}/approve")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void approve(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody ApproveRequest body) {
        requireOther(admin, missions.find(id).authorId());
        Entry entry = missions.approve(id, body.base, body.data);
        audit.log(admin, "Einsatz eines Spielers freigegeben", target(entry), null, entry.data(), body.data);
    }

    @PutMapping("/{id}")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void edit(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody EditRequest body) {
        requireMayJudge(admin, missions.find(id).authorId());
        Entry entry = missions.edit(id, body.base, body.data);
        audit.log(admin, "Einsatz eines Spielers geändert", target(entry), null, entry.data(), body.data);
    }

    @PostMapping("/{id}/reject")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void reject(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody ReasonRequest body) {
        requireMayJudge(admin, missions.find(id).authorId());
        Entry entry = missions.reject(id, body.reason.trim());
        audit.log(admin, "Einsatz eines Spielers abgelehnt", target(entry), body.reason.trim(), entry.data(), null);
    }

    @PostMapping("/{id}/remove")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void remove(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody ReasonRequest body) {
        requireMayJudge(admin, missions.find(id).authorId());
        Entry entry = missions.remove(id, body.reason.trim());
        audit.log(admin, "Einsatz eines Spielers aus der Galerie genommen", target(entry), body.reason.trim(), entry.data(), null);
    }

    @PostMapping("/{id}/consent")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void askConsent(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        audit.log(admin, "Um Einverständnis für einen Einsatz gebeten", target(missions.askConsent(id)), null);
    }

    /** Ohne eigene Transaktion: Nach dem Speichern lädt der Katalog neu, da muss sie abgeschlossen sein. */
    @PostMapping("/{id}/game")
    @Requires(Permission.CONTENT_EDIT)
    public void takeOver(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody TakeOverRequest body) {
        requireOther(admin, missions.find(id).authorId());
        missions.takeOver(id, body.base, players.account(admin.id()).name(), entry -> audit.log(admin, "Einsatz eines Spielers ins Spiel übernommen", target(entry), entry.data()));
    }

    @DeleteMapping("/{id}/reports")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void close(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Entry entry = missions.find(id);
        requireMayJudge(admin, entry.authorId());
        missions.closeReports(id);
        audit.log(admin, "Meldung zu einem Einsatz erledigt", target(entry), null);
    }

    @PutMapping("/players/{id}/block")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void block(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody BlockRequest body) {
        Account account = players.account(id);
        requireMayJudge(admin, id);
        missions.setBlocked(id, body.blocked, body.reason.trim());
        audit.log(admin, body.blocked ? "Einsätze bauen gesperrt" : "Einsätze bauen wieder erlaubt", PlayerController.target(account), body.reason.trim(), null, null);
    }

    private static Target target(Entry entry) {
        return new Target("own_mission", entry.id(), entry.keyword());
    }

    /** Über Teammitglieder entscheiden nur höhere Ränge. */
    private void requireMayJudge(SessionUser admin, long userId) {
        requireOther(admin, userId);
        AdminAccess.requireRankOver(admin, userId, players.account(userId).role());
    }

    /** Niemand entscheidet über sich selbst. Nur beim Owner steht niemand darüber. */
    private static void requireOther(SessionUser admin, long userId) {
        if (userId == admin.id() && admin.role() != Role.OWNER) {
            throw ApiException.conflict("Über dich selbst entscheidet jemand anderes.");
        }
    }
}
