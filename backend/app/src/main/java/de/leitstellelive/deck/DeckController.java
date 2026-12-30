package de.leitstellelive.deck;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** {@code /api/v1/me/deck} gehört dem Spiel im Browser, {@code /api/v1/deck} dem Plugin mit seinem Schlüssel. */
@RestController
@Validated
class DeckController {

    private static final String INVALID = "Die Angaben sind ungültig.";
    private static final String TAB = "[0-9a-f-]{8,40}";

    record Overview(boolean available, List<DeckDevices.Device> devices) {
    }

    record ShowRequest(@Min(value = 0, message = INVALID) @Max(value = 31_536_000_000L, message = INVALID) long idle, @Min(value = 1, message = INVALID) Long mission, @Size(max = 200, message = INVALID) String keyword,
                       @Min(value = 0, message = INVALID) int selected, @Min(value = 0, message = INVALID) int missing, @Min(value = 0, message = INVALID) int open,
                       @Min(value = 0, message = INVALID) int lacking, boolean muted, @Min(value = 0, message = INVALID) @Max(value = 200, message = INVALID) int volume) {
    }

    record PairRequest(@NotNull(message = "Es fehlt der Code.") @Size(max = 40, message = INVALID) String code,
                       @NotNull(message = INVALID) @Pattern(regexp = "[\\p{L}\\p{N} ._+()'-]{1,60}", message = INVALID) String name) {
    }

    /** Was eine Taste bedeutet, entscheidet das Spiel im Browser. Unbekanntes ignoriert es. */
    record PressRequest(@NotNull(message = INVALID) @Pattern(regexp = "[a-zA-Z.]{1,40}", message = INVALID) String action,
                        @Pattern(regexp = "[a-zA-Z0-9.:-]{0,40}", message = INVALID) String value) {
    }

    private final DeckDevices devices;
    private final DeckDesk desk;
    private final RateLimiter limiter;
    private final GameSettings settings;

    DeckController(DeckDevices devices, DeckDesk desk, RateLimiter limiter, GameSettings settings) {
        this.devices = devices;
        this.desk = desk;
        this.limiter = limiter;
        this.settings = settings;
    }

    @GetMapping("/api/v1/me/deck")
    Overview overview(@AuthenticationPrincipal SessionUser user) {
        return new Overview(settings.getBoolean("feature.streamDeck"), devices.of(user.id()));
    }

    @PostMapping("/api/v1/me/deck/code")
    DeckDevices.Code code(@AuthenticationPrincipal SessionUser user) {
        limiter.check("deck-code:" + user.id(), 20, Duration.ofMinutes(10));
        return devices.code(user.id());
    }

    @DeleteMapping("/api/v1/me/deck/{id}")
    Overview remove(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        devices.remove(user.id(), id);
        return overview(user);
    }

    @PutMapping("/api/v1/me/deck/view/{tab}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void show(@AuthenticationPrincipal SessionUser user, @PathVariable @Pattern(regexp = TAB, message = INVALID) String tab, @Valid @RequestBody ShowRequest body) {
        desk.show(user.id(), tab, Duration.ofMillis(body.idle), new DeckDesk.View(body.mission, body.keyword, body.selected, body.missing, body.open, body.lacking, body.muted, body.volume));
    }

    @DeleteMapping("/api/v1/me/deck/view/{tab}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@AuthenticationPrincipal SessionUser user, @PathVariable String tab) {
        desk.close(user.id(), tab);
    }

    /** Einziger Aufruf des Plugins ohne Schlüssel. */
    @PostMapping("/api/v1/deck/pair")
    DeckDevices.Paired pair(@Valid @RequestBody PairRequest body, HttpServletRequest request) {
        limiter.check("deck-pair:" + RateLimiter.network(request.getRemoteAddr()), 10, Duration.ofMinutes(10));
        return devices.pair(body.code, body.name);
    }

    @DeleteMapping("/api/v1/deck/device")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void leave(@AuthenticationPrincipal SessionUser user, @RequestHeader("Authorization") String key) {
        devices.leave(user.id(), key.substring(DeckFilter.BEARER.length()));
    }

    /** @param vehicles Fahrzeuge, die gerade auf einer Taste liegen */
    @GetMapping("/api/v1/deck/state")
    DeckDesk.State state(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "") @Size(max = 64, message = INVALID) List<Long> vehicles) {
        devices.requireOpen();
        return desk.state(user.id(), vehicles);
    }

    @GetMapping("/api/v1/deck/options")
    DeckDesk.Options options(@AuthenticationPrincipal SessionUser user) {
        devices.requireOpen();
        return desk.options(user.id());
    }

    @PostMapping("/api/v1/deck/press")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void press(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody PressRequest body) {
        devices.requireOpen();
        desk.press(user.id(), body.action, body.value);
    }
}
