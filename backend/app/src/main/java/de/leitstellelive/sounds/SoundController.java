package de.leitstellelive.sounds;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.sounds.SoundPacks.Overview;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Fenster „Soundpacks“ mit Galerie. Änderungen antworten mit dem neuen Gesamtstand. */
@RestController
@RequestMapping("/api/v1/sounds")
class SoundController {

    private static final String LINE = "\\P{Cntrl}*";
    private static final MediaType WAV = MediaType.parseMediaType("audio/wav");

    record NameRequest(@NotBlank(message = "Bitte gib dem Pack einen Namen.")
                       @Size(max = 40, message = "Der Name darf höchstens 40 Zeichen haben.")
                       @Pattern(regexp = LINE, message = "Steuerzeichen sind nicht erlaubt.") String name) {
    }

    /** @param base {@code updatedAt} des Stands, auf dem die Änderung beruht */
    record PackRequest(@NotBlank(message = "Bitte gib dem Pack einen Namen.")
                       @Size(max = 40, message = "Der Name darf höchstens 40 Zeichen haben.")
                       @Pattern(regexp = LINE, message = "Steuerzeichen sind nicht erlaubt.") String name,
                       @NotNull(message = "Die Beschreibung fehlt.")
                       @Size(max = 300, message = "Die Beschreibung darf höchstens 300 Zeichen haben.") String description,
                       @NotNull(message = "Der Inhalt fehlt.") SoundContent content, Instant base) {
    }

    record MemberRequest(@NotBlank(message = "Der Name fehlt.") @Size(max = 50, message = "Diesen Spieler gibt es nicht.") String name) {
    }

    record SubmitRequest(@AssertTrue(message = "Bestätige, dass du die Rechte an allen Tönen hast.") boolean rights) {
    }

    /** @param packId fehlt für die Töne des Spiels */
    record ChoiceRequest(Long packId) {
    }

    record ReportRequest(@NotNull(message = "Das Pack fehlt.") Long packId, @NotBlank(message = "Bitte beschreibe kurz, was nicht in Ordnung ist.")
                         @Size(max = 300, message = "Die Beschreibung darf höchstens 300 Zeichen haben.") String reason) {
    }

    /** @param overview neuer Stand, {@code id} das gerade Angelegte */
    record Created(Object id, Overview overview) {
    }

    private final SoundPacks packs;
    private final SoundGallery gallery;
    private final SoundFiles files;
    private final GameSettings settings;
    private final RateLimiter limiter;

    SoundController(SoundPacks packs, SoundGallery gallery, SoundFiles files, GameSettings settings, RateLimiter limiter) {
        this.packs = packs;
        this.gallery = gallery;
        this.files = files;
        this.settings = settings;
        this.limiter = limiter;
    }

    @GetMapping
    Overview overview(@AuthenticationPrincipal SessionUser user) {
        return packs.of(user.id());
    }

    /** Nur was gerade zu hören ist, das braucht jeder Client gleich am Anfang. */
    @GetMapping("/active")
    SoundPacks.Active active(@AuthenticationPrincipal SessionUser user) {
        return packs.active(user.id());
    }

    /** Die Nummer ist zufällig, sie kennt nur, wer den Ton hören darf. Inhalte ändern sich nie. Safari spielt nur, was es auch in Teilen abrufen kann. */
    @GetMapping("/files/{id}")
    ResponseEntity<Resource> file(@PathVariable UUID id) {
        return ResponseEntity.ok().contentType(WAV).cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate().immutable())
                .body(new ByteArrayResource(files.data(id).orElseThrow(SoundFiles::gone)));
    }

    @PostMapping(value = "/files", consumes = "audio/wav")
    Created upload(@AuthenticationPrincipal SessionUser user, @RequestParam String name, @RequestParam(required = false) Long pack, @RequestBody byte[] body) {
        limiter.check("sounds:" + user.id(), 120, Duration.ofHours(1));
        String title = name.replaceAll("\\p{Cntrl}", " ").trim();
        if (title.isEmpty() || title.length() > 60) {
            throw ApiException.badRequest("Der Name des Tons braucht 1 bis 60 Zeichen.");
        }
        packs.requireActive();
        UUID id = packs.upload(user.id(), pack, title, Wave.parse(body, settings.getLong("sounds.maxSeconds")));
        return new Created(id, packs.of(user.id()));
    }

    @DeleteMapping("/files/{id}")
    Overview deleteFile(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id) {
        packs.deleteFile(user.id(), id);
        return packs.of(user.id());
    }

    @PostMapping("/packs")
    Created create(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody NameRequest body) {
        long id = packs.create(user.id(), body.name.trim());
        return new Created(id, packs.of(user.id()));
    }

    @PutMapping("/packs/{id}")
    Overview save(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody PackRequest body) {
        packs.save(user.id(), id, body.name.trim(), body.description.trim(), body.content, body.base);
        return packs.of(user.id());
    }

    @DeleteMapping("/packs/{id}")
    Overview delete(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        packs.delete(user.id(), id);
        return packs.of(user.id());
    }

    @PostMapping("/packs/{id}/members")
    Overview invite(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody MemberRequest body) {
        limiter.check("soundmember:" + user.id(), 20, Duration.ofMinutes(10));
        packs.invite(user.id(), id, body.name.trim());
        return packs.of(user.id());
    }

    /** Der Besitzer entfernt andere, jeder andere nur sich selbst. */
    @DeleteMapping("/packs/{id}/members/{member}")
    Overview removeMember(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long member) {
        packs.removeMember(user.id(), id, member);
        return packs.of(user.id());
    }

    @PostMapping("/packs/{id}/submission")
    Overview submit(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody SubmitRequest body) {
        limiter.check("soundsubmit:" + user.id(), 10, Duration.ofHours(1));
        gallery.submit(user.id(), id);
        return packs.of(user.id());
    }

    @DeleteMapping("/packs/{id}/submission")
    Overview withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        gallery.withdraw(user.id(), id);
        return packs.of(user.id());
    }

    @PutMapping("/choice")
    Overview choose(@AuthenticationPrincipal SessionUser user, @RequestBody ChoiceRequest body) {
        packs.choose(user.id(), body.packId);
        return packs.of(user.id());
    }

    @GetMapping("/gallery")
    List<SoundGallery.Entry> gallery(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "") String q,
                                       @RequestParam(defaultValue = "0") int page) {
        return gallery.gallery(user.id(), q, Math.max(0, page));
    }

    @PostMapping("/gallery/{id}/adoption")
    Overview adopt(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        gallery.adopt(user.id(), id);
        return packs.of(user.id());
    }

    @DeleteMapping("/gallery/{id}/adoption")
    Overview drop(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        gallery.drop(user.id(), id);
        return packs.of(user.id());
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody ReportRequest body) {
        limiter.check("soundreport:" + user.id(), 10, Duration.ofHours(1));
        gallery.report(user.id(), body.packId, body.reason.trim());
    }
}
