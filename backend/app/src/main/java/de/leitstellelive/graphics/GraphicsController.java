package de.leitstellelive.graphics;

import de.leitstellelive.content.Images;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.graphics.GraphicsService.Overview;
import de.leitstellelive.graphics.ImageStore.Kind;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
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

/** Fenster „Grafikpacks“, Gestaltung der Wachen und Galerie. Änderungen antworten mit dem neuen Gesamtstand. */
@RestController
@RequestMapping("/api/v1/graphics")
class GraphicsController {

    private static final String LINE = "\\P{Cntrl}*";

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
                       @NotNull(message = "Der Inhalt fehlt.") PackContent content, Instant base) {
    }

    record MemberRequest(@NotBlank(message = "Der Name fehlt.") @Size(max = 50, message = "Diesen Spieler gibt es nicht.") String name) {
    }

    /** @param name wonach andere suchen, ohne Angabe bleibt der bisherige Name */
    record ShareRequest(@AssertTrue(message = "Bestätige, dass du die Rechte an dem Bild hast.") boolean rights,
                        @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.") String name) {
    }

    record SubmitRequest(@AssertTrue(message = "Bestätige, dass du die Rechte an allen Bildern hast.") boolean rights) {
    }

    /** @param packId fehlt für die mitgelieferten Grafiken */
    record ChoiceRequest(Long packId) {
    }

    /** Leere Felder heißen „wie im Konto“. */
    record StationRequest(Long packId, UUID icon, UUID banner) {
    }

    /** Genau eines von beiden, {@code userId} oder {@code packId}. */
    record ReportRequest(Long userId, Long packId, @NotBlank(message = "Bitte beschreibe kurz, was nicht in Ordnung ist.")
                         @Size(max = 300, message = "Die Beschreibung darf höchstens 300 Zeichen haben.") String reason) {
    }

    /** @param overview neuer Stand, {@code id} das gerade Angelegte */
    record Created(Object id, Overview overview) {
    }

    private final GraphicsService graphics;
    private final GalleryService gallery;
    private final ImageStore images;
    private final RateLimiter limiter;
    private final TestDrives drives;
    private final SharedImages shared;

    GraphicsController(GraphicsService graphics, GalleryService gallery, ImageStore images, RateLimiter limiter, TestDrives drives, SharedImages shared) {
        this.shared = shared;
        this.drives = drives;
        this.graphics = graphics;
        this.gallery = gallery;
        this.images = images;
        this.limiter = limiter;
    }

    @GetMapping
    Overview overview(@AuthenticationPrincipal SessionUser user) {
        return graphics.of(user.id());
    }

    @GetMapping("/designs")
    GraphicsService.Designs designs(@AuthenticationPrincipal SessionUser user) {
        return graphics.designs(user.id());
    }

    /** Strecke für die Simulation auf der Karte: von hier los und wieder zurück, wie es dieses Fahrzeug mit Blaulicht fährt. */
    @GetMapping("/drive")
    Route drive(@AuthenticationPrincipal SessionUser user, @RequestParam double lat, @RequestParam double lon, @RequestParam String vehicle) {
        limiter.check("graphicdrive:" + user.id(), 30, Duration.ofMinutes(10));
        return drives.around(user.id(), new LatLon(lat, lon), vehicle);
    }

    /** Die Nummer ist zufällig, sie kennt nur, wer das Bild sehen darf. Inhalte ändern sich nie. */
    @GetMapping("/images/{id}")
    ResponseEntity<byte[]> image(@PathVariable UUID id) {
        ImageStore.File file = images.file(id).orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht."));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mediaType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate().immutable()).body(file.data());
    }

    @PostMapping(value = "/images", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    Created upload(@AuthenticationPrincipal SessionUser user, @RequestParam Kind kind, @RequestParam String name,
                   @RequestParam(required = false) Long pack,
                   @RequestBody byte[] body) {
        limiter.check("graphics:" + user.id(), 120, Duration.ofHours(1));
        String title = name.replaceAll("\\p{Cntrl}", " ").trim();
        if (title.isEmpty() || title.length() > 60) {
            throw ApiException.badRequest("Der Name des Bildes braucht 1 bis 60 Zeichen.");
        }
        graphics.requireActive();
        Images.Encoded encoded = ImageStore.encode(kind, body);
        UUID id = graphics.upload(user.id(), pack, kind, title, encoded);
        return new Created(id, graphics.of(user.id()));
    }

    /** Bilder, die andere Spieler freigegeben haben. */
    @GetMapping("/search")
    List<SharedImages.Found> search(@AuthenticationPrincipal SessionUser user, @RequestParam Kind kind, @RequestParam(defaultValue = "") String q,
                                    @RequestParam(defaultValue = "0") int page) {
        limiter.check("graphicsearch:" + user.id(), 120, Duration.ofMinutes(10));
        graphics.requireActive();
        return shared.search(kind, q.length() > 60 ? q.substring(0, 60) : q, Math.min(1000, Math.max(0, page)));
    }

    /** Übernimmt ein Bild aus der Bildersuche. */
    @PostMapping("/search/{id}/copy")
    Created take(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id, @RequestParam(required = false) Long pack) {
        limiter.check("graphics:" + user.id(), 120, Duration.ofHours(1));
        return new Created(graphics.take(user.id(), pack, id), graphics.of(user.id()));
    }

    /** Gibt ein eigenes Bild für alle frei, das Team sieht es sich vorher an. */
    @PostMapping("/images/{id}/share")
    Overview share(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id, @Valid @RequestBody ShareRequest request) {
        // Jede Freigabe meldet sich beim Team.
        limiter.check("graphicshare:" + user.id(), 40, Duration.ofHours(1));
        graphics.share(user.id(), id, request.name);
        return graphics.of(user.id());
    }

    @DeleteMapping("/images/{id}/share")
    Overview unshare(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id) {
        graphics.unshare(user.id(), id);
        return graphics.of(user.id());
    }

    @DeleteMapping("/images/{id}")
    Overview deleteImage(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id) {
        graphics.deleteImage(user.id(), id);
        return graphics.of(user.id());
    }

    @PostMapping("/packs")
    Created create(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody NameRequest body) {
        long id = graphics.create(user.id(), body.name.trim());
        return new Created(id, graphics.of(user.id()));
    }

    @PutMapping("/packs/{id}")
    Overview save(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody PackRequest body) {
        graphics.save(user.id(), id, body.name.trim(), body.description.trim(), body.content, body.base);
        return graphics.of(user.id());
    }

    @DeleteMapping("/packs/{id}")
    Overview delete(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        graphics.delete(user.id(), id);
        return graphics.of(user.id());
    }

    @PostMapping("/packs/{id}/members")
    Overview invite(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody MemberRequest body) {
        limiter.check("graphicmember:" + user.id(), 20, Duration.ofMinutes(10));
        graphics.invite(user.id(), id, body.name.trim());
        return graphics.of(user.id());
    }

    /** Der Besitzer entfernt andere, jeder andere nur sich selbst. */
    @DeleteMapping("/packs/{id}/members/{member}")
    Overview removeMember(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long member) {
        graphics.removeMember(user.id(), id, member);
        return graphics.of(user.id());
    }

    @PostMapping("/packs/{id}/submission")
    Overview submit(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody SubmitRequest body) {
        limiter.check("graphicsubmit:" + user.id(), 10, Duration.ofHours(1));
        gallery.submit(user.id(), id);
        return graphics.of(user.id());
    }

    @DeleteMapping("/packs/{id}/submission")
    Overview withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        gallery.withdraw(user.id(), id);
        return graphics.of(user.id());
    }

    @PutMapping("/choice")
    Overview choose(@AuthenticationPrincipal SessionUser user, @RequestBody ChoiceRequest body) {
        graphics.choose(user.id(), body.packId);
        return graphics.of(user.id());
    }

    @PutMapping("/stations/{id}")
    Overview design(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody StationRequest body) {
        graphics.design(user.id(), new GraphicsService.Station(id, body.packId, body.icon, body.banner));
        return graphics.of(user.id());
    }

    /** Alle Wachen verwenden wieder das Pack des Kontos. */
    @DeleteMapping("/stations/packs")
    Overview align(@AuthenticationPrincipal SessionUser user) {
        graphics.align(user.id());
        return graphics.of(user.id());
    }

    @GetMapping("/gallery")
    List<GalleryService.Entry> gallery(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "") String q,
                                       @RequestParam(defaultValue = "0") int page) {
        return gallery.gallery(user.id(), q, Math.max(0, page));
    }

    @PostMapping("/gallery/{id}/adoption")
    Overview adopt(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        gallery.adopt(user.id(), id);
        return graphics.of(user.id());
    }

    @DeleteMapping("/gallery/{id}/adoption")
    Overview drop(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        gallery.drop(user.id(), id);
        return graphics.of(user.id());
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody ReportRequest body) {
        limiter.check("graphicreport:" + user.id(), 10, Duration.ofHours(1));
        gallery.report(user.id(), body.userId, body.packId, body.reason.trim());
    }
}
