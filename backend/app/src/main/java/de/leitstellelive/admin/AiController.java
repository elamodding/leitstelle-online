package de.leitstellelive.admin;

import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PathVariable;
import de.leitstellelive.radio.RadioLines;
import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.recruiting.AiRater;
import de.leitstellelive.recruiting.AiSettings;
import de.leitstellelive.recruiting.CampaignService;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Einrichtung der KI für die Öffentlichkeitsarbeit und neue Funksprüche. Nur für den Owner, der Schlüssel wird nie zurückgegeben. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/ai")
@Requires
class AiController {

    /**
     * @param hasKey ein Schlüssel ist gespeichert
     * @param today  Bewertungen in den letzten 24 Stunden
     * @param last   letzter Versuch seit dem Start
     */
    record State(boolean active, boolean hasKey, String model, String url, long today, long perDay,
                 AiRater.Attempt last) {
    }

    /** @param key leer, um den gespeicherten Schlüssel zu verwenden */
    record ModelsRequest(String key, String url) {
        @Override
        public String toString() {
            return "ModelsRequest[" + url + "]";
        }
    }

    record SaveRequest(String key, String url, String model) {
        @Override
        public String toString() {
            return "SaveRequest[" + url + ", " + model + "]";
        }
    }

    record TestRequest(@NotBlank(message = "Der Text fehlt.") @Size(max = 1000, message = "Der Text ist zu lang.") String text) {
    }

    private final AiSettings settings;
    private final AiRater rater;
    private final CampaignService campaigns;
    private final GameSettings values;
    private final AuditService audit;
    private final RadioLines lines;
    private final TransactionTemplate tx;

    AiController(AiSettings settings, AiRater rater, CampaignService campaigns, GameSettings values, AuditService audit,
                 RadioLines lines, TransactionTemplate tx) {
        this.settings = settings;
        this.rater = rater;
        this.campaigns = campaigns;
        this.values = values;
        this.audit = audit;
        this.lines = lines;
        this.tx = tx;
    }

    @GetMapping
    State state() {
        AiSettings.Config now = settings.current();
        return new State(now.active(), !now.key().isBlank(), now.model(), now.url(), campaigns.ratedByAi(),
                values.getLong("campaigns.aiPerDay"), rater.last());
    }

    /** Prüft den Schlüssel und nennt die Modelle, die er nutzen darf. */
    @PostMapping("/models")
    List<String> models(@RequestBody ModelsRequest body) {
        return settings.models(key(body.key, body.url), body.url);
    }

    @PutMapping
    @Transactional
    public State save(@AuthenticationPrincipal SessionUser admin, @RequestBody SaveRequest body) {
        AiSettings.Config before = settings.current();
        settings.save(key(body.key, body.url), body.model, body.url);
        audit.log(admin, "KI eingerichtet", new Target("system", "ai", body.model), null, visible(before),
                visible(settings.current()));
        return state();
    }

    @DeleteMapping
    @Transactional
    public State off(@AuthenticationPrincipal SessionUser admin) {
        AiSettings.Config before = settings.current();
        settings.off();
        audit.log(admin, "KI abgeschaltet", new Target("system", "ai", null), null, visible(before), visible(settings.current()));
        return state();
    }

    /** Bewertet einen Text zur Probe, ohne ihn zu speichern. */
    @PostMapping("/test")
    AiRater.Attempt test(@Valid @RequestBody TestRequest body) {
        if (!rater.active()) {
            throw ApiException.conflict("Richte die KI zuerst ein.");
        }
        return rater.attempt(body.text);
    }

    /** Der gespeicherte Schlüssel geht nur an die Adresse, für die er eingegeben wurde. */
    private String key(String typed, String url) {
        if (typed != null && !typed.isBlank()) {
            return typed.strip();
        }
        AiSettings.Config now = settings.current();
        if (now.key().isBlank()) {
            throw ApiException.badRequest("Bitte gib den API-Schlüssel ein.");
        }
        if (url == null || !url.strip().equals(now.url())) {
            throw ApiException.badRequest("Für eine andere Adresse gib den API-Schlüssel neu ein.");
        }
        return now.key();
    }

    /** @param last letzter Versuch seit dem Start */
    record Lines(List<RadioLines.Line> lines, RadioLines.Run last) {
    }

    /** Funksprüche, die die KI geschrieben hat. */
    @GetMapping("/radio")
    Lines radio() {
        return new Lines(lines.all(), lines.last());
    }

    /** Schreibt sofort neue Funksprüche. Während der Abfrage bleibt keine Transaktion offen. */
    @PostMapping("/radio")
    Lines writeRadio(@AuthenticationPrincipal SessionUser admin) {
        if (!rater.active()) {
            throw ApiException.conflict("Richte die KI zuerst ein.");
        }
        RadioLines.Run run = lines.write();
        tx.executeWithoutResult(status -> audit.log(admin, "Funksprüche schreiben lassen", new Target("system", "ai", null), run.added()));
        return radio();
    }

    @DeleteMapping("/radio/{id}")
    @Transactional
    public Lines deleteRadio(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        String text = lines.delete(id);
        if (text != null) {
            audit.log(admin, "Funkspruch der KI gelöscht", new Target("system", "ai", null), null, text, null);
        }
        return radio();
    }

    private static Map<String, String> visible(AiSettings.Config config) {
        return Map.of("model", config.active() ? config.model() : "aus", "url", config.url());
    }
}
