package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.speech.Speaker;
import de.leitstellelive.speech.SpeechService;
import de.leitstellelive.speech.SpeechSettings;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Echte Stimmen am Telefon über ElevenLabs. Nur für den Owner, der Schlüssel wird nie zurückgegeben. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/speech")
@Requires
class SpeechAdminController {

    /** @param last letzter Versuch seit dem Start */
    record State(boolean active, String model, Map<Speaker, List<String>> voices, SpeechService.Usage usage, long perMonth, SpeechService.Attempt last) {
    }

    /** @param key leer, um den gespeicherten Schlüssel zu verwenden */
    record KeyRequest(String key) {
        @Override
        public String toString() {
            return "KeyRequest";
        }
    }

    record Choices(List<SpeechSettings.Model> models, List<SpeechSettings.Voice> voices) {
    }

    record SaveRequest(String key, String model, Map<Speaker, List<String>> voices) {
        @Override
        public String toString() {
            return "SaveRequest[" + model + ", " + voices + "]";
        }
    }

    record SampleRequest(String key, @NotBlank(message = "Bitte wähle ein Modell.") @Pattern(regexp = "[A-Za-z0-9_-]{1,100}", message = "Das Modell ist ungültig.") String model,
                         @NotBlank(message = "Bitte wähle eine Stimme.") @Pattern(regexp = "[A-Za-z0-9_-]{1,100}", message = "Die Stimme ist ungültig.") String voice,
                         @NotBlank(message = "Der Text fehlt.") @Size(max = 200, message = "Höchstens 200 Zeichen.") String text) {
        @Override
        public String toString() {
            return "SampleRequest[" + model + ", " + voice + "]";
        }
    }

    private final SpeechSettings settings;
    private final SpeechService speech;
    private final GameSettings values;
    private final AuditService audit;
    private final ApplicationEventPublisher events;

    SpeechAdminController(SpeechSettings settings, SpeechService speech, GameSettings values, AuditService audit,
                          ApplicationEventPublisher events) {
        this.settings = settings;
        this.speech = speech;
        this.values = values;
        this.audit = audit;
        this.events = events;
    }

    @GetMapping
    State state() {
        SpeechSettings.Config now = settings.current();
        return new State(now.active(), now.model(), now.voices(), speech.usage(), values.getLong("speech.monthlyCharacters"), speech.last());
    }

    /** Prüft den Schlüssel und nennt Modelle und Stimmen des Kontos. */
    @PostMapping("/choices")
    Choices choices(@RequestBody KeyRequest body) {
        String key = key(body.key);
        return new Choices(settings.models(key), settings.voices(key));
    }

    @PostMapping("/sample")
    ResponseEntity<byte[]> sample(@Valid @RequestBody SampleRequest body) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("audio/mpeg"))
                .body(speech.sample(body.voice, body.model, key(body.key), body.text));
    }

    @PutMapping
    @Transactional
    public State save(@AuthenticationPrincipal SessionUser admin, @RequestBody SaveRequest body) {
        SpeechSettings.Config before = settings.current();
        settings.save(key(body.key), body.model, body.voices);
        audit.log(admin, "Stimmen am Telefon eingerichtet", new Target("system", "speech", body.model), null, before.toString(), settings.current().toString());
        events.publishEvent(new WorldChanged());
        return state();
    }

    @DeleteMapping
    @Transactional
    public State off(@AuthenticationPrincipal SessionUser admin) {
        settings.off();
        events.publishEvent(new WorldChanged());
        audit.log(admin, "Echte Stimmen am Telefon abgeschaltet", new Target("system", "speech", null), null, null, null);
        return state();
    }

    /** Löscht die gespeicherten Aufnahmen. */
    @DeleteMapping("/clips")
    @Transactional
    public State clear(@AuthenticationPrincipal SessionUser admin) {
        speech.clear();
        audit.log(admin, "Aufnahmen der Telefonstimmen gelöscht", new Target("system", "speech", null), null, null, null);
        return state();
    }

    private String key(String typed) {
        String key = typed != null && !typed.isBlank() ? typed.strip() : settings.current().key();
        if (key.isBlank()) {
            throw ApiException.badRequest("Bitte gib den API-Schlüssel ein.");
        }
        return key;
    }
}
