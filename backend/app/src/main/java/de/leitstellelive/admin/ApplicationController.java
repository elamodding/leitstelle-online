package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.team.ApplicationForm;
import de.leitstellelive.team.TeamApplications;
import de.leitstellelive.team.TeamApplications.Entry;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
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

/**
 * Bewerbungen für das Team lesen und entscheiden. Was darin steht, kommt nicht ins Audit-Log, sonst bliebe es dort nach dem Löschen.
 * Über sich selbst und über Leute mit gleichem oder höherem Rang liest und entscheidet niemand außer dem Owner.
 */
@RestController
@RequestMapping("/api/v1/admin/applications")
@Requires(Permission.APPLICATIONS)
class ApplicationController {

    /** @param keepDays so viele Tage nach der Entscheidung löscht das Spiel eine Bewerbung */
    record Overview(ApplicationForm form, List<Entry> applications, int keepDays) {
    }

    /**
     * @param review   fehlt, wenn der Stand bleibt
     * @param note     fehlt, wenn die Notiz bleibt
     * @param noteSeen die Notiz vor der eigenen Änderung
     */
    record EditRequest(Boolean review, @Size(max = 4000, message = "Die Notiz darf höchstens 4000 Zeichen haben.") String note, String noteSeen) {
    }

    record DecisionRequest(boolean accept, @NotNull(message = "Die Nachricht fehlt.") @Size(max = 2000, message = "Die Nachricht darf höchstens 2000 Zeichen haben.") String reply) {
    }

    private final TeamApplications applications;
    private final AuditService audit;
    private final AdminAccess access;

    ApplicationController(TeamApplications applications, AuditService audit, AdminAccess access) {
        this.applications = applications;
        this.audit = audit;
        this.access = access;
    }

    @GetMapping
    Overview all(@AuthenticationPrincipal SessionUser admin) {
        return new Overview(applications.form(), applications.all().stream().filter(e -> concerns(admin, e)).map(e -> shown(admin, e)).toList(), TeamApplications.KEEP_DAYS);
    }

    @PutMapping("/form")
    @Requires(Permission.APPLICATIONS_FORM)
    @Transactional
    public ApplicationForm save(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody ApplicationForm body) {
        ApplicationForm before = applications.form();
        ApplicationForm after = applications.save(body);
        audit.log(admin, "Bewerbungsformular geändert", new Target("setting", "team.applications", "Bewerbungen"), null, before, after);
        return after;
    }

    @PutMapping("/{id}")
    @Requires(Permission.APPLICATIONS_DECIDE)
    @Transactional
    public Entry edit(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody EditRequest body) {
        requireConcerns(admin, id);
        TeamApplications.Edit edit = applications.edit(id, body.review, body.note, body.noteSeen);
        if (edit.before().state() != edit.after().state()) {
            audit.log(admin, "Bewerbung bearbeitet", target(edit.after()), null, edit.before().state(), edit.after().state());
        }
        if (!edit.before().note().equals(edit.after().note())) {
            audit.log(admin, "Notiz zur Bewerbung geändert", target(edit.after()), null);
        }
        return shown(admin, edit.after());
    }

    @PostMapping("/{id}/decision")
    @Requires(Permission.APPLICATIONS_DECIDE)
    @Transactional
    public Entry decide(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody DecisionRequest body) {
        requireConcerns(admin, id);
        Entry after = applications.decide(id, body.accept, body.reply, admin.id());
        audit.log(admin, body.accept ? "Bewerbung angenommen" : "Bewerbung abgelehnt", target(after), null);
        return shown(admin, after);
    }

    @DeleteMapping("/{id}")
    @Requires(Permission.APPLICATIONS_DECIDE)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        requireConcerns(admin, id);
        audit.log(admin, "Bewerbung gelöscht", target(applications.delete(id)), null);
    }

    private static boolean concerns(SessionUser admin, Entry entry) {
        return admin.role() == Role.OWNER || admin.id() != entry.userId() && entry.role().ordinal() < admin.role().ordinal();
    }

    private void requireConcerns(SessionUser admin, long id) {
        if (!concerns(admin, applications.find(id))) {
            throw ApiException.forbidden("Über diese Bewerbung entscheidet nur der Owner.");
        }
    }

    /** Verwarnungen, Discord und die letzte Anmeldung sieht auch hier nur, wer Spieler ansehen darf. */
    private Entry shown(SessionUser admin, Entry entry) {
        return access.may(admin.role(), Permission.PLAYERS_VIEW) ? entry : entry.withoutAccount();
    }

    private static Target target(Entry entry) {
        return new Target("player", entry.userId(), entry.name());
    }
}
