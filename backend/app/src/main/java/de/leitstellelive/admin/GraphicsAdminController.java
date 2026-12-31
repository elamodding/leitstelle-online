package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.PlayerService.Account;
import de.leitstellelive.alliances.AllianceImages;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.graphics.GalleryService.Entry;
import de.leitstellelive.graphics.SharedImages;
import de.leitstellelive.graphics.GalleryService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Grafikpacks freigeben, Meldungen bearbeiten, Bilder löschen und Konten vom Gestalten ausschließen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/moderation/graphics")
@Requires(Permission.MODERATION)
public class GraphicsAdminController {

    record ReasonRequest(@NotBlank(message = "Bitte gib eine Begründung an, der Spieler bekommt sie zu sehen.")
                         @Size(max = 300, message = "Die Begründung darf höchstens 300 Zeichen haben.") String reason) {
    }

    record BlockRequest(boolean blocked, @NotBlank(message = "Bitte gib eine Begründung an.")
                        @Size(max = 300, message = "Die Begründung darf höchstens 300 Zeichen haben.") String reason) {
    }

    /** @param pending noch nicht entschiedene Einreichungen, die ältesten zuerst. @param images Bilder für die Bildersuche */
    record Work(List<Entry> pending, List<SharedImages.Request> images, List<GalleryService.ReportCase> reports, GalleryService.Usage usage) {
    }

    private final GalleryService gallery;
    private final AllianceImages allianceImages;
    private final PlayerService players;
    private final AuditService audit;
    private final SharedImages shared;

    GraphicsAdminController(GalleryService gallery, AllianceImages allianceImages, PlayerService players, AuditService audit, SharedImages shared) {
        this.shared = shared;
        this.gallery = gallery;
        this.allianceImages = allianceImages;
        this.players = players;
        this.audit = audit;
    }

    @GetMapping
    Work work(@AuthenticationPrincipal SessionUser admin) {
        return new Work(gallery.pending(admin.id()), shared.waiting(), gallery.reports(ModerationService.below(admin.role())), gallery.usage());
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
        audit.log(admin, "Grafikpack freigegeben", target(pack), pack.content());
    }

    @PostMapping("/packs/{id}/reject")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void reject(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody ReasonRequest body) {
        requireMayJudge(admin, gallery.find(id).authorId());
        audit.log(admin, "Grafikpack abgelehnt", target(gallery.reject(id, body.reason.trim())), body.reason.trim(), null, null);
    }

    @PostMapping("/packs/{id}/remove")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void remove(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody ReasonRequest body) {
        requireMayJudge(admin, gallery.find(id).authorId());
        Entry pack = gallery.remove(id, body.reason.trim());
        audit.log(admin, "Grafikpack aus der Galerie genommen", target(pack), body.reason.trim(), pack.content(), null);
    }

    @GetMapping("/images")
    List<GalleryService.UploadedImage> images(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") long user,
                                              @RequestParam(defaultValue = "0") int page) {
        return gallery.images(q, user, Math.max(0, page));
    }

    @PostMapping("/images/{id}/approve")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void approveImage(@AuthenticationPrincipal SessionUser admin, @PathVariable UUID id) {
        SharedImages.Request image = shared.find(id);
        requireOther(admin, image.userId());
        shared.decide(image, null);
        audit.log(admin, "Bild für die Bildersuche freigegeben", new Target("player", image.userId(), image.user()), image);
    }

    /** Lehnt die Freigabe ab oder nimmt das Bild wieder aus der Bildersuche. Der Spieler behält es. */
    @PostMapping("/images/{id}/reject")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void rejectImage(@AuthenticationPrincipal SessionUser admin, @PathVariable UUID id, @Valid @RequestBody ReasonRequest body) {
        SharedImages.Request image = shared.find(id);
        requireMayJudge(admin, image.userId());
        shared.decide(image, body.reason.trim());
        audit.log(admin, "Bild nicht für die Bildersuche freigegeben", new Target("player", image.userId(), image.user()), body.reason.trim(), image, null);
    }

    @PostMapping("/images/{id}/delete")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void deleteImage(@AuthenticationPrincipal SessionUser admin, @PathVariable UUID id, @Valid @RequestBody ReasonRequest body) {
        gallery.peopleOf(id).forEach(person -> requireMayJudge(admin, person));
        GalleryService.UploadedImage image = gallery.deleteImage(id, body.reason.trim());
        audit.log(admin, "Bild eines Spielers gelöscht", new Target("player", image.userId(), image.user()), body.reason.trim(), image, null);
    }

    /** Logos und Banner der Verbünde. */
    @GetMapping("/alliance-images")
    List<AllianceImages.Entry> allianceImages(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
        return allianceImages.newest(q, Math.max(0, page));
    }

    @PostMapping("/alliance-images/{id}/delete")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void deleteAllianceImage(@AuthenticationPrincipal SessionUser admin, @PathVariable UUID id, @Valid @RequestBody ReasonRequest body) {
        allianceImages.uploader(id).ifPresent(uploader -> requireMayJudge(admin, uploader));
        AllianceImages.Entry image = allianceImages.judge(id, body.reason.trim());
        audit.log(admin, "Verbundsbild entfernt", new Target("alliance", image.allianceId(), image.alliance()), body.reason.trim(), image, null);
    }

    @PutMapping("/players/{id}/block")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void block(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody BlockRequest body) {
        Account account = players.account(id);
        requireMayJudge(admin, id);
        gallery.setBlocked(id, body.blocked, body.reason.trim());
        audit.log(admin, body.blocked ? "Gestalten gesperrt" : "Gestalten wieder erlaubt", PlayerController.target(account),
                body.reason.trim(), null, null);
    }

    /** Erledigt, ohne dass etwas zu tun war oder nachdem Bilder oder das Pack gelöscht sind. */
    @DeleteMapping("/reports")
    @Requires(Permission.MODERATION_REVIEW)
    @Transactional
    public void close(@AuthenticationPrincipal SessionUser admin, @RequestParam(required = false) Long user,
                      @RequestParam(required = false) Long pack) {
        if ((user == null) == (pack == null)) {
            throw ApiException.badRequest("Die Meldung fehlt.");
        }
        requireMayJudge(admin, user != null ? user : gallery.find(pack).authorId());
        gallery.closeReports(user, pack);
        audit.log(admin, "Meldung zur Gestaltung erledigt", user != null ? PlayerController.target(players.account(user))
                : target(gallery.find(pack)), null);
    }

    private static Target target(Entry pack) {
        return new Target("graphic_pack", pack.id(), pack.name());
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
