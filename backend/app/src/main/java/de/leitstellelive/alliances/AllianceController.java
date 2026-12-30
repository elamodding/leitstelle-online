package de.leitstellelive.alliances;

import de.leitstellelive.system.AllianceMap;
import de.leitstellelive.system.Snapshots;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.ConstructionService.Demolition;
import de.leitstellelive.buildings.ConstructionService.Relocation;
import de.leitstellelive.chat.ChatService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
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

/** Unter /alliances alle Verbünde, unter /alliance der eigene. */
@RestController
@RequestMapping("/api/v1")
class AllianceController {

    private static final String LINE = "\\P{Cntrl}*";
    private static final String LINES = "[\\P{Cntrl}\\n\\r\\t]*";
    private static final String CONTROL = "Steuerzeichen sind nicht erlaubt.";
    private static final String NAME = "Der Name muss 3 bis 40 Zeichen haben.";
    private static final String TAG = "Das Kürzel muss aus 2 bis 6 Buchstaben oder Ziffern bestehen.";

    record FoundRequest(@NotBlank(message = NAME) @Size(min = 3, max = 40, message = NAME)
                        @Pattern(regexp = LINE, message = CONTROL) String name,
                        @NotNull(message = TAG) @Pattern(regexp = "[\\p{L}\\p{N}]{2,6}", message = TAG) String tag,
                        @NotNull(message = "Die Beschreibung fehlt.")
                        @Size(max = 1000, message = "Die Beschreibung darf höchstens 1000 Zeichen haben.")
                        @Pattern(regexp = LINES, message = CONTROL) String description) {
        /** Die Längen gelten für den Namen, wie er gespeichert wird. */
        FoundRequest {
            name = name == null ? null : name.strip();
        }
    }

    record ProfileRequest(@NotBlank(message = NAME) @Size(min = 3, max = 40, message = NAME)
                          @Pattern(regexp = LINE, message = CONTROL) String name,
                          @NotNull(message = TAG) @Pattern(regexp = "[\\p{L}\\p{N}]{2,6}", message = TAG) String tag,
                          @NotNull(message = "Die Beschreibung fehlt.")
                          @Size(max = 1000, message = "Die Beschreibung darf höchstens 1000 Zeichen haben.")
                          @Pattern(regexp = LINES, message = CONTROL) String description,
                          @NotNull(message = "Die Regeln fehlen.")
                          @Size(max = 4000, message = "Die Regeln dürfen höchstens 4000 Zeichen haben.")
                          @Pattern(regexp = LINES, message = CONTROL) String rules, String color,
                          @Size(max = 80, message = "Das Motto darf höchstens 80 Zeichen haben.")
                          @Pattern(regexp = LINE, message = CONTROL) String motto,
                          @Size(max = 1000, message = "Die Begrüßung darf höchstens 1000 Zeichen haben.")
                          @Pattern(regexp = LINES, message = CONTROL) String welcome, Boolean applications) {
        /** Die Längen gelten für den Namen, wie er gespeichert wird. */
        ProfileRequest {
            name = name == null ? null : name.strip();
        }
    }

    record TextRequest(@NotNull(message = "Der Text fehlt.")
                       @Size(max = 500, message = "Der Text darf höchstens 500 Zeichen haben.")
                       @Pattern(regexp = LINES, message = CONTROL) String text) {
    }

    record InviteRequest(@NotBlank(message = "Bitte gib einen Spielernamen ein.") String name) {
    }

    record RankRequest(@NotNull(message = "Der Rang fehlt.") Long rankId) {
    }

    record TaxRequest(@NotNull(message = "Die Abgabe fehlt.")
                      @Min(value = 0, message = "Die Abgabe muss zwischen 0 und 50 % liegen.")
                      @Max(value = 50, message = "Die Abgabe muss zwischen 0 und 50 % liegen.") Integer percent) {
    }

    record DonationRequest(@Min(value = 1, message = "Bitte spende mindestens 1 Credit.")
                           @Max(value = 1_000_000_000, message = "Das ist zu viel auf einmal.") long amount) {
    }

    record BuildRequest(@NotBlank(message = "Gebäudetyp fehlt.") String type,
                        @NotBlank(message = "Bitte gib dem Gebäude einen Namen.")
                        @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                        @Pattern(regexp = LINE, message = CONTROL) String name,
                        @DecimalMin(value = "-90", message = "Ungültige Position.")
                        @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                        @DecimalMin(value = "-180", message = "Ungültige Position.")
                        @DecimalMax(value = "180", message = "Ungültige Position.") double lon) {
    }

    record NameRequest(@NotBlank(message = "Bitte gib dem Gebäude einen Namen.")
                       @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                       @Pattern(regexp = LINE, message = CONTROL) String name) {
    }

    record ExtendRequest(@NotBlank(message = "Erweiterung fehlt.") String key) {
    }

    /** @param fee Kosten, die dem Spieler angezeigt wurden */
    record RelocateRequest(@DecimalMin(value = "-90", message = "Ungültige Position.")
                           @DecimalMax(value = "90", message = "Ungültige Position.") double lat,
                           @DecimalMin(value = "-180", message = "Ungültige Position.")
                           @DecimalMax(value = "180", message = "Ungültige Position.") double lon, long fee) {
    }

    private final AllianceService alliances;
    private final ChatService chat;
    private final AllianceRanks ranks;
    private final AllianceImages images;
    private final TreasuryService treasury;
    private final AllianceBuildingService buildings;
    private final AllianceMap map;
    private final Snapshots gate;
    private final RateLimiter limiter;
    private final TextFilter filter;

    AllianceController(AllianceService alliances, AllianceRanks ranks, AllianceImages images, TreasuryService treasury, AllianceBuildingService buildings,
                       AllianceMap map, Snapshots gate, RateLimiter limiter, TextFilter filter, ChatService chat) {
        this.chat = chat;
        this.alliances = alliances;
        this.ranks = ranks;
        this.images = images;
        this.treasury = treasury;
        this.buildings = buildings;
        this.map = map;
        this.gate = gate;
        this.limiter = limiter;
        this.filter = filter;
    }

    @GetMapping("/alliances")
    List<AllianceService.Summary> search(@RequestParam(defaultValue = "") String q) {
        return alliances.search(q);
    }

    /** Ein einzelner Verbund, zum Beispiel für den Link aus seiner Werbung. */
    @GetMapping("/alliances/{id}")
    AllianceService.Summary summary(@PathVariable long id) {
        return alliances.summary(id);
    }

    @PostMapping("/alliances")
    AllianceService.View found(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody FoundRequest body) {
        chat.requireNotMuted(user.id());
        filter.requireClean(body.name, body.tag, body.description);
        alliances.found(user.id(), body.name, body.tag, body.description);
        return own(user);
    }

    @PostMapping("/alliances/{id}/application")
    List<AllianceService.OwnRequest> apply(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                           @Valid @RequestBody TextRequest body) {
        limitRequests(user);
        filter.requireClean(body.text);
        if (!body.text.isBlank()) {
            chat.requireNotMuted(user.id());
        }
        alliances.apply(user.id(), id, body.text);
        return alliances.requestsOf(user.id());
    }

    /** Bewerbung zurückziehen oder Einladung ablehnen. */
    @DeleteMapping("/alliances/{id}/request")
    List<AllianceService.OwnRequest> withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        alliances.withdraw(user.id(), id);
        return alliances.requestsOf(user.id());
    }

    /** Einladung annehmen. */
    @PostMapping("/alliances/{id}/join")
    AllianceService.View join(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        alliances.join(user.id(), id);
        return own(user);
    }

    @GetMapping("/alliance")
    AllianceService.View own(@AuthenticationPrincipal SessionUser user) {
        return alliances.view(user.id()).orElseThrow(() -> ApiException.notFound("Du gehörst keinem Verbund an."));
    }

    /** Gebäude und Fahrzeuge der anderen Mitglieder für die Karte. */
    @GetMapping("/alliance/map")
    ResponseEntity<byte[]> map(@AuthenticationPrincipal SessionUser user) {
        return gate.answer(() -> map.of(user.id()));
    }

    @DeleteMapping("/alliance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void dissolve(@AuthenticationPrincipal SessionUser user) {
        alliances.dissolve(user.id());
    }

    @PutMapping("/alliance/profile")
    AllianceService.View profile(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody ProfileRequest body) {
        chat.requireNotMuted(user.id());
        filter.requireClean(body.name, body.tag, body.description, body.rules);
        Stream.of(body.motto, body.welcome).filter(Objects::nonNull).forEach(filter::requireClean);
        alliances.updateProfile(user.id(), new AllianceService.Profile(body.name, body.tag, body.description, body.rules, body.color, body.motto,
                body.welcome, body.applications));
        return own(user);
    }

    @PutMapping("/alliance/notice")
    AllianceService.View notice(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody TextRequest body) {
        chat.requireNotMuted(user.id());
        filter.requireClean(body.text);
        alliances.setNotice(user.id(), body.text);
        return own(user);
    }

    @PostMapping("/alliance/invitations")
    AllianceService.View invite(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody InviteRequest body) {
        limitRequests(user);
        alliances.invite(user.id(), body.name);
        return own(user);
    }

    @PostMapping("/alliance/requests/{userId}/accept")
    AllianceService.View accept(@AuthenticationPrincipal SessionUser user, @PathVariable long userId) {
        alliances.accept(user.id(), userId);
        return own(user);
    }

    /** Bewerbung ablehnen oder Einladung zurückziehen. */
    @DeleteMapping("/alliance/requests/{userId}")
    AllianceService.View reject(@AuthenticationPrincipal SessionUser user, @PathVariable long userId) {
        alliances.reject(user.id(), userId);
        return own(user);
    }

    @PutMapping("/alliance/members/{userId}/rank")
    AllianceService.View rank(@AuthenticationPrincipal SessionUser user, @PathVariable long userId,
                              @Valid @RequestBody RankRequest body) {
        alliances.setRank(user.id(), userId, body.rankId);
        return own(user);
    }

    /** Alle Ränge auf einmal, von oben nach unten. Nur für die Leitung. */
    @PutMapping("/alliance/ranks")
    AllianceService.View ranks(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody AllianceRanks.Request body) {
        limiter.check("alliance-ranks:" + user.id(), 30, Duration.ofMinutes(10));
        chat.requireNotMuted(user.id());
        body.ranks().forEach(r -> filter.requireClean(r.name()));
        ranks.save(user.id(), body);
        return own(user);
    }

    @PostMapping(value = "/alliance/images/{kind}", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    AllianceService.View upload(@AuthenticationPrincipal SessionUser user, @PathVariable AllianceImages.Kind kind, @RequestBody byte[] body) {
        limiter.check("alliance-image:" + user.id(), 10, Duration.ofHours(1));
        images.upload(user.id(), kind, body);
        return own(user);
    }

    @DeleteMapping("/alliance/images/{kind}")
    AllianceService.View removeImage(@AuthenticationPrincipal SessionUser user, @PathVariable AllianceImages.Kind kind) {
        images.remove(user.id(), kind);
        return own(user);
    }

    /** Auch ohne Anmeldung, damit Discord die Bilder zeigen kann. Gemeinsame Zwischenspeicher behielten gelöschte Bilder weiter. */
    @GetMapping("/alliance-images/{id}")
    ResponseEntity<byte[]> image(@PathVariable UUID id) {
        AllianceImages.File file = images.file(id).orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht."));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mediaType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePrivate().immutable()).body(file.data());
    }

    /** Mitglied entfernen oder mit der eigenen Nummer selbst austreten. */
    @DeleteMapping("/alliance/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal SessionUser user, @PathVariable long userId) {
        alliances.remove(user.id(), userId);
    }

    @PutMapping("/alliance/tax")
    AllianceService.View tax(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody TaxRequest body) {
        treasury.setTax(user.id(), body.percent);
        return own(user);
    }

    @PostMapping("/alliance/donations")
    AllianceService.View donate(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody DonationRequest body) {
        treasury.donate(user.id(), body.amount);
        return own(user);
    }

    @GetMapping("/alliance/transactions")
    List<TreasuryService.Entry> transactions(@AuthenticationPrincipal SessionUser user,
                                             @RequestParam(defaultValue = "9223372036854775807") long before) {
        return treasury.statement(user.id(), before);
    }

    @PostMapping("/alliance/buildings")
    Building build(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody BuildRequest body) {
        filter.requireClean(body.name);
        return buildings.build(user.id(), body.type, body.name, new LatLon(body.lat, body.lon));
    }

    @PutMapping("/alliance/buildings/{id}/name")
    Building rename(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody NameRequest body) {
        filter.requireClean(body.name);
        return buildings.rename(user.id(), id, body.name);
    }

    @PostMapping("/alliance/buildings/{id}/extensions")
    Building extend(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                    @Valid @RequestBody ExtendRequest body) {
        return buildings.extend(user.id(), id, body.key);
    }

    @PostMapping("/alliance/buildings/{id}/level")
    Building raise(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return buildings.raise(user.id(), id);
    }

    @PostMapping("/alliance/buildings/{id}/constructions/{construction}/skip")
    Building skip(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long construction) {
        return buildings.skip(user.id(), id, construction);
    }

    @GetMapping("/alliance/buildings/{id}/demolition")
    Demolition demolition(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return buildings.demolition(user.id(), id);
    }

    @GetMapping("/alliance/buildings/{id}/relocation")
    Relocation relocation(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        return buildings.relocation(user.id(), id);
    }

    /** Verschiebt ein falsch platziertes Gebäude. */
    @PutMapping("/alliance/buildings/{id}/position")
    Building relocate(@AuthenticationPrincipal SessionUser user, @PathVariable long id,
                                      @Valid @RequestBody RelocateRequest body) {
        return buildings.relocate(user.id(), id, new LatLon(body.lat, body.lon), body.fee);
    }

    @DeleteMapping("/alliance/buildings/{id}")
    void demolish(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestParam long fee) {
        buildings.demolish(user.id(), id, fee);
    }

    private void limitRequests(SessionUser user) {
        limiter.check("alliance:" + user.id(), 20, Duration.ofMinutes(1));
    }
}
