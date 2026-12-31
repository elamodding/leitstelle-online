package de.leitstellelive.devices;

import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Zustimmung zu technischen Daten und die Daten selbst. */
@RestController
@RequestMapping("/api/v1/me/device-data")
class DeviceController {

    private static final String INVALID = "Die Angaben zum Gerät sind ungültig.";
    /** Kurzer Text ohne Steuerzeichen. */
    private static final String NAME = "\\P{Cntrl}{1,80}";

    record Answer(@NotNull(message = "Es fehlt die Antwort.") Boolean allowed, boolean personal) {
    }

    record Report(@NotNull(message = INVALID) DeviceData.Kind kind, @NotNull(message = INVALID) @Pattern(regexp = NAME, message = INVALID) String system,
                  @NotNull(message = INVALID) @Pattern(regexp = NAME, message = INVALID) String browser, @Pattern(regexp = NAME, message = INVALID) String gpu,
                  @Min(value = 1, message = INVALID) @Max(value = 1024, message = INVALID) Integer cores,
                  @DecimalMin(value = "0.1", message = INVALID) @DecimalMax(value = "4096", message = INVALID) Double memoryGb,
                  @Min(value = 1, message = INVALID) @Max(value = 32_000, message = INVALID) int width, @Min(value = 1, message = INVALID) @Max(value = 32_000, message = INVALID) int height,
                  @DecimalMin(value = "0.1", message = INVALID) @DecimalMax(value = "20", message = INVALID) double ratio,
                  @NotNull(message = INVALID) @Pattern(regexp = "high|medium|low|minimal", message = INVALID) String quality,
                  @Min(value = 0, message = INVALID) @Max(value = 1000, message = INVALID) Integer fps) {
    }

    private final DeviceData devices;
    private final RateLimiter limiter;

    DeviceController(DeviceData devices, RateLimiter limiter) {
        this.devices = devices;
        this.limiter = limiter;
    }

    @GetMapping
    DeviceData.State state(@AuthenticationPrincipal SessionUser user) {
        return devices.of(user.id());
    }

    /** Ob das Spiel jetzt fragt. Merkt sich den Zeitpunkt. {@code team}: nur nach einer Frage des Teams sehen. */
    @PostMapping("/question")
    DeviceData.Question ask(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "false") boolean team) {
        return devices.ask(user.id(), team);
    }

    /** Das Fenster mit der Frage des Teams ist offen. */
    @PostMapping("/question/shown")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void shown(@AuthenticationPrincipal SessionUser user) {
        devices.shown(user.id());
    }

    /** {@code personal}: Der gezeigte Text sagt, dass das Team die Geräte beim Konto sieht. Erlauben, ablehnen oder die Erlaubnis zurücknehmen. Dann sind auch alle gespeicherten Geräte weg. */
    @PutMapping
    DeviceData.State answer(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody Answer body) {
        limiter.check("device-data:" + user.id(), 30, Duration.ofMinutes(10));
        devices.answer(user.id(), body.allowed, body.personal);
        return devices.of(user.id());
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@AuthenticationPrincipal SessionUser user, @PathVariable UUID id, @Valid @RequestBody Report body) {
        limiter.check("device-data:" + user.id(), 30, Duration.ofMinutes(10));
        devices.report(user.id(), id, new DeviceData.Device(body.kind, body.system, body.browser, body.gpu, body.cores, body.memoryGb, body.width, body.height, body.ratio, body.quality, body.fps));
    }
}
