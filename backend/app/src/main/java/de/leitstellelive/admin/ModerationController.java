package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.ModerationService.Measure;
import de.leitstellelive.admin.PlayerService.Account;
import de.leitstellelive.clinics.ClinicGroups;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.forum.ForumWriter;
import de.leitstellelive.graphics.GalleryService;
import de.leitstellelive.missions.OwnMissions;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.sounds.SoundGallery;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

/** Meldungen bearbeiten, Maßnahmen gegen Spieler und Wortfilter. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/moderation")
@Requires(Permission.MODERATION)
public class ModerationController {

    /**
     * @param delete gemeldete Nachricht löschen, sonst ohne Bedeutung
     * @param until  Ende von Stummschaltung oder Sperre
     */
    record MeasureRequest(boolean delete, @NotNull(message = "Die Maßnahme fehlt.") Measure measure, Instant until,
                          @Size(max = 300, message = "Die Begründung darf höchstens 300 Zeichen haben.")
                          String reason) {
        String text() {
            return reason == null ? "" : reason.trim();
        }
    }

    record WordsRequest(@NotNull(message = "Die Liste fehlt.")
                        @Size(max = 1000, message = "Höchstens 1000 Wörter sind möglich.")
                        List<@NotNull(message = "Ungültiger Eintrag.")
                        @Size(max = 40, message = "Ein Eintrag darf höchstens 40 Zeichen haben.") String> words) {
    }

    record GroupName(@NotNull(message = "Der Name fehlt.") @Size(min = 3, max = 50, message = "Der Name braucht 3 bis 50 Zeichen.") String name) {
    }

    private final ModerationService moderation;
    private final PlayerService players;
    private final GameSettings settings;
    private final AuditService audit;
    private final GalleryService gallery;
    private final OwnMissions ownMissions;
    private final SoundGallery sounds;
    private final ModerationNews news;
    private final ForumWriter forum;
    private final AdminAccess access;
    private final ClinicGroups clinics;

    ModerationController(ModerationService moderation, PlayerService players, GameSettings settings,
                         AuditService audit, GalleryService gallery, ModerationNews news, OwnMissions ownMissions,
                         SoundGallery sounds, ForumWriter forum, AdminAccess access, ClinicGroups clinics) {
        this.clinics = clinics;
        this.access = access;
        this.forum = forum;
        this.sounds = sounds;
        this.ownMissions = ownMissions;
        this.gallery = gallery;
        this.news = news;
        this.moderation = moderation;
        this.players = players;
        this.settings = settings;
        this.audit = audit;
    }

    /** @param text wie {@link ModerationNews.Item#text()} */
    record Fresh(long id, ModerationNews.Kind kind, String text) {
    }

    /**
     * @param open   offene Einreichungen und Meldungen
     * @param latest neuester Eintrag, der nächste Aufruf nennt ihn als {@code after}
     */
    record Waiting(long open, long latest, List<Fresh> fresh) {
    }

    /** Fragt der Admin-Bereich immer wieder ab. Ohne {@code after} nur der Stand. */
    @GetMapping("/waiting")
    Waiting waiting(@AuthenticationPrincipal SessionUser admin, @RequestParam(required = false) Long after) {
        List<ModerationNews.Item> items = news.after(after == null ? 0 : after);
        return new Waiting(moderation.countOpen(admin.role()) + gallery.countOpen(ModerationService.below(admin.role()))
                + ownMissions.countOpen(ModerationService.below(admin.role())) + sounds.countOpen(ModerationService.below(admin.role())),
                items.isEmpty() ? after == null ? 0 : after : items.get(0).id(),
                after == null ? List.of() : items.stream().filter(i -> access.handles(admin.role(), i.kind()) && ModerationNews.concerns(i, admin.id(), admin.role()))
                        .map(i -> new Fresh(i.id(), i.kind(), i.text())).toList());
    }

    @GetMapping("/reports")
    ModerationService.Cases reports(@AuthenticationPrincipal SessionUser admin) {
        return moderation.open(admin.role());
    }

    @PostMapping("/messages/{id}/resolve")
    @Requires(Permission.MODERATION_REPORTS)
    @Transactional
    public void resolveMessage(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                               @Valid @RequestBody MeasureRequest body) {
        long author = moderation.resolveMessage(admin.id(), id, body.delete, body.measure.name());
        apply(admin, author, body, "Gemeldete Nachricht bearbeitet", id);
    }

    /** Beitrag im Forum. Ohne Spielkonto des Verfassers bleibt nur, ihn zu löschen oder stehen zu lassen. */
    @PostMapping("/posts/{id}/resolve")
    @Requires(Permission.MODERATION_REPORTS)
    @Transactional
    public void resolvePost(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody MeasureRequest body) {
        Optional<Long> author = moderation.resolvePost(id, body.measure.name());
        if (author.isPresent()) {
            apply(admin, author.get(), new MeasureRequest(false, body.measure, body.until, body.reason), "Gemeldeten Beitrag im Forum bearbeitet", null);
        } else if (body.measure != Measure.NONE) {
            throw ApiException.badRequest("Der Verfasser hat kein Spielkonto. Eine Maßnahme ist nur auf Discord möglich.");
        }
        String reason = body.text().isEmpty() ? null : body.text();
        Optional<ForumWriter.Deleted> deleted = body.delete ? forum.deleteByTeam(id) : Optional.empty();
        if (deleted.isPresent()) {
            ForumWriter.Deleted gone = deleted.get();
            audit.log(admin, gone.opening() ? "Gemeldetes Thema im Forum gelöscht" : "Gemeldeten Beitrag im Forum gelöscht",
                    new Target("forum", gone.topic(), gone.title()), reason, Map.of("post", id, "text", gone.text()), null);
        } else if (author.isEmpty()) {
            audit.log(admin, "Gemeldeten Beitrag im Forum bearbeitet", new Target("forum", moderation.topicOf(id), null), reason, null, Map.of("post", id, "deleted", false));
        }
    }

    @PostMapping("/profiles/{userId}/resolve")
    @Requires(Permission.MODERATION_REPORTS)
    @Transactional
    public void resolveProfile(@AuthenticationPrincipal SessionUser admin, @PathVariable long userId,
                               @Valid @RequestBody MeasureRequest body) {
        moderation.resolveProfile(userId, body.measure.name());
        apply(admin, userId, body, "Gemeldetes Profil bearbeitet", null);
    }

    /** Maßnahme ohne Meldung, zum Beispiel aus dem Spielerprofil. */
    @PostMapping("/players/{userId}")
    @Requires(Permission.MODERATION_REPORTS)
    @Transactional
    public void measure(@AuthenticationPrincipal SessionUser admin, @PathVariable long userId,
                        @Valid @RequestBody MeasureRequest body) {
        if (body.measure == Measure.NONE) {
            throw ApiException.badRequest("Wähle eine Maßnahme.");
        }
        apply(admin, userId, body, "Maßnahme verhängt", null);
    }

    private void apply(SessionUser admin, long userId, MeasureRequest body, String action, Long messageId) {
        players.lock(userId);
        Account account = players.account(userId);
        requireOther(admin, userId);
        AdminAccess.requireRankOver(admin, userId, account.role());
        if (body.measure != Measure.NONE) {
            if (userId == admin.id()) {
                throw ApiException.conflict("Gegen dich selbst geht das nicht.");
            }
            if (body.text().isEmpty()) {
                throw ApiException.badRequest("Bitte gib eine Begründung an, der Spieler bekommt sie zu sehen.");
            }
        }
        if (body.measure == Measure.MUTE || body.measure == Measure.BAN) {
            Instant now = Instant.now();
            if (body.until == null || !body.until.isAfter(now)
                    || body.until.isAfter(now.plus(ModerationService.MAX_BAN).plusSeconds(60))) {
                throw ApiException.badRequest("Wähle ein Ende innerhalb der nächsten 30 Tage.");
            }
        }
        moderation.apply(admin, userId, body.measure, body.until, body.text());
        Map<String, Object> after = new HashMap<>();
        after.put("measure", body.measure);
        after.put("until", body.measure == Measure.MUTE || body.measure == Measure.BAN ? body.until : null);
        after.put("messageId", messageId);
        after.put("deleted", body.delete && messageId != null);
        audit.log(admin, action, PlayerController.target(account), body.text().isEmpty() ? null : body.text(), null,
                after);
    }

    /** Niemand entscheidet über sich selbst. Nur beim Owner steht niemand darüber. */
    private static void requireOther(SessionUser admin, long userId) {
        if (userId == admin.id() && admin.role() != Role.OWNER) {
            throw ApiException.conflict("Über dich selbst entscheidet jemand anderes.");
        }
    }

    @DeleteMapping("/players/{userId}/warnings/{id}")
    @Requires(Permission.MODERATION_REPORTS)
    @Transactional
    public void deleteWarning(@AuthenticationPrincipal SessionUser admin, @PathVariable long userId,
                              @PathVariable long id) {
        Account account = players.account(userId);
        AdminAccess.requireRankOver(admin, userId, account.role());
        requireOther(admin, userId);
        String reason = moderation.deleteWarning(userId, id);
        audit.log(admin, "Verwarnung zurückgenommen", PlayerController.target(account), null, reason, null);
    }

    @GetMapping("/clinic-groups")
    public List<ClinicGroups.Listed> clinicGroups() {
        return clinics.all();
    }

    @PutMapping("/clinic-groups/{id}")
    @Requires(Permission.MODERATION_REPORTS)
    @Transactional
    public List<ClinicGroups.Listed> renameClinicGroup(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody GroupName body) {
        String before = clinics.rename(id, body.name);
        audit.log(admin, "Klinikgruppe umbenannt", new Target("clinic_group", String.valueOf(id), body.name), null, before, body.name);
        return clinics.all();
    }

    @DeleteMapping("/clinic-groups/{id}")
    @Requires(Permission.MODERATION_REPORTS)
    @Transactional
    public List<ClinicGroups.Listed> dissolveClinicGroup(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        String name = clinics.dissolve(id);
        audit.log(admin, "Klinikgruppe aufgelöst", new Target("clinic_group", String.valueOf(id), name), null, name, null);
        return clinics.all();
    }

    @GetMapping("/words")
    List<String> words() {
        return settings.getStrings("moderation.words");
    }

    @PutMapping("/words")
    @Requires(Permission.MODERATION_WORDS)
    @Transactional
    public List<String> saveWords(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody WordsRequest body) {
        List<String> words = body.words.stream().map(String::trim).filter(w -> !w.isEmpty()).distinct().sorted()
                .toList();
        if (words.stream().anyMatch(w -> w.replace("*", "").length() < 2)) {
            throw ApiException.badRequest("Ein Eintrag braucht mindestens zwei Zeichen, Sterne nicht mitgezählt.");
        }
        List<String> before = words();
        settings.set("moderation.words", words);
        audit.log(admin, "Wortfilter geändert", new Target("settings", "moderation.words", null), null, before, words);
        return words;
    }
}
