package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.missions.OwnMissions.Choices;
import de.leitstellelive.missions.OwnMissions.Entry;
import de.leitstellelive.missions.OwnMissions.Overview;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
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

/** Fenster „Eigene Einsätze“. Änderungen antworten mit dem neuen Gesamtstand. */
@RestController
@RequestMapping("/api/v1/own-missions")
class OwnMissionController {

    /** @param base {@code updatedAt} des Stands, auf dem die Änderung beruht, beim Anlegen ohne Bedeutung */
    record SaveRequest(@NotNull(message = "Der Inhalt fehlt.") ObjectNode data, Instant base) {
    }

    record ConsentRequest(@NotNull(message = "Die Antwort fehlt.") Boolean consent) {
    }

    /** @param call als Notruf, den man erst abfragt */
    record TrialRequest(long buildingId, boolean call) {
    }

    record ReportRequest(@NotBlank(message = "Bitte beschreibe kurz, was nicht in Ordnung ist.")
                         @Size(max = 300, message = "Die Beschreibung darf höchstens 300 Zeichen haben.") String reason) {
    }

    record Created(long id, Overview overview) {
    }

    private final OwnMissions missions;
    private final RateLimiter limiter;

    OwnMissionController(OwnMissions missions, RateLimiter limiter) {
        this.missions = missions;
        this.limiter = limiter;
    }

    @GetMapping
    Overview overview(@AuthenticationPrincipal SessionUser user) {
        return missions.overview(user.id());
    }

    @GetMapping("/choices")
    Choices choices() {
        return missions.choices();
    }

    private void limitSaves(SessionUser user) {
        limiter.check("ownmission:" + user.id(), 60, Duration.ofMinutes(10));
    }

    /** Für die Anzeige beim Bauen. Die Vergütung legt immer das Spiel fest. */
    @PostMapping("/pay")
    OwnMissionRules.Pay pay(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody SaveRequest body) {
        limiter.check("ownmissionpay:" + user.id(), 600, Duration.ofMinutes(10));
        return missions.pay(body.data);
    }

    @PostMapping
    Created create(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody SaveRequest body) {
        limitSaves(user);
        return new Created(missions.create(user.id(), body.data), missions.overview(user.id()));
    }

    @PutMapping("/{id}")
    Overview save(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody SaveRequest body) {
        limitSaves(user);
        missions.save(user.id(), id, body.data, body.base);
        return missions.overview(user.id());
    }

    @DeleteMapping("/{id}")
    Overview delete(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        missions.delete(user.id(), id);
        return missions.overview(user.id());
    }

    @PutMapping("/{id}/consent")
    Overview consent(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody ConsentRequest body) {
        missions.consent(user.id(), id, body.consent);
        return missions.overview(user.id());
    }

    @PostMapping("/{id}/submission")
    Overview submit(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody ConsentRequest body) {
        limiter.check("ownmissionsubmit:" + user.id(), 10, Duration.ofHours(1));
        missions.submit(user.id(), id, body.consent);
        return missions.overview(user.id());
    }

    @DeleteMapping("/{id}/submission")
    Overview withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        missions.withdraw(user.id(), id);
        return missions.overview(user.id());
    }

    @PostMapping("/{id}/trial")
    Created trial(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody TrialRequest body) {
        limitSaves(user);
        return new Created(missions.trial(user.id(), id, body.buildingId, body.call), missions.overview(user.id()));
    }

    @GetMapping("/gallery")
    List<Entry> gallery(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "") String org,
                        @RequestParam(defaultValue = "0") int page) {
        return missions.gallery(user.id(), q, org, Math.max(0, page));
    }

    @PostMapping("/gallery/{id}/adoption")
    Overview adopt(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        missions.adopt(user.id(), id);
        return missions.overview(user.id());
    }

    @DeleteMapping("/gallery/{id}/adoption")
    Overview drop(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        missions.drop(user.id(), id);
        return missions.overview(user.id());
    }

    @PostMapping("/gallery/{id}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody ReportRequest body) {
        limiter.check("ownmissionreport:" + user.id(), 10, Duration.ofHours(1));
        missions.report(user.id(), id, body.reason.trim());
    }
}
