package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.sounds.SoundGallery;
import de.leitstellelive.sounds.SoundGallery.Entry;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Soundpacks freigeben, Meldungen bearbeiten und Töne löschen. Vom Gestalten ausgeschlossen wird bei den Grafiken. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/moderation/sounds")
@Requires(Permission.MODERATION)
public class SoundAdminController {

    record ReasonRequest(@NotBlank(message = "Bitte gib eine Begründung an, der Spieler bekommt sie zu sehen.")
                         @Size(max = 300, message = "Die Begründung darf höchstens 300 Zeichen haben.") String reason) {
    }

    /** @param pending noch nicht entschiedene Einreichungen, die ältesten zuerst */
    record Work(List<Entry> pending, List<SoundGallery.ReportCase> reports, SoundGallery.Usage usage) {
    }

    private final SoundGallery gallery;
    private final PlayerService players;
    private final AuditService audit;

    SoundAdminController(SoundGallery gallery, PlayerService players, AuditService audit) {
        this.gallery = gallery;
        this.players = players;
        this.audit = audit;
    }

    @GetMapping
    Work work(@AuthenticationPrincipal SessionUser admin) {
        return new Work(gallery.pending(admin.id()), gallery.reports(ModerationService.below(admin.role())), gallery.usage());
    }

    @GetMapping("/packs")
    List<Entry> published(@AuthenticationPrincipal SessionUser admin, @RequestParam(defaultValue = "") String q,
                          @RequestParam(defaultValue = "0") int page) {
        return gallery.published(admin.id(), q, Math.max(0, page));
    }

    @PostMapping("/packs/{id}/approve")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void approve(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        requireOther(admin, gallery.find(id).authorId());
        Entry pack = gallery.approve(id);
        audit.log(admin, "Soundpack freigegeben", target(pack), pack.content());
    }

    @PostMapping("/packs/{id}/reject")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void reject(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody ReasonRequest body) {
        requireMayJudge(admin, gallery.find(id).authorId());
        audit.log(admin, "Soundpack abgelehnt", target(gallery.reject(id, body.reason.trim())), body.reason.trim(), null, null);
    }

    @PostMapping("/packs/{id}/remove")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void remove(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody ReasonRequest body) {
        requireMayJudge(admin, gallery.find(id).authorId());
        Entry pack = gallery.remove(id, body.reason.trim());
        audit.log(admin, "Soundpack aus der Galerie genommen", target(pack), body.reason.trim(), pack.content(), null);
    }

    @GetMapping("/files")
    List<SoundGallery.Uploaded> files(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
        return gallery.files(q, Math.max(0, page));
    }

    @PostMapping("/files/{id}/delete")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void deleteFile(@AuthenticationPrincipal SessionUser admin, @PathVariable UUID id, @Valid @RequestBody ReasonRequest body) {
        SoundGallery.Uploaded known = gallery.file(id);
        requireMayJudge(admin, known.userId());
        if (known.uploaderId() != null) {
            requireMayJudge(admin, known.uploaderId());
        }
        SoundGallery.Uploaded file = gallery.deleteFile(id, body.reason.trim());
        audit.log(admin, "Ton eines Spielers gelöscht", new Target("player", file.userId(), file.user()), body.reason.trim(), file, null);
    }

    /** Erledigt, ohne dass etwas zu tun war oder nachdem Töne gelöscht sind. */
    @DeleteMapping("/reports/{pack}")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void close(@AuthenticationPrincipal SessionUser admin, @PathVariable long pack) {
        Entry entry = gallery.find(pack);
        requireMayJudge(admin, entry.authorId());
        gallery.closeReports(pack);
        audit.log(admin, "Meldung zu einem Soundpack erledigt", target(entry), null);
    }

    private static Target target(Entry pack) {
        return new Target("sound_pack", pack.id(), pack.name());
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
