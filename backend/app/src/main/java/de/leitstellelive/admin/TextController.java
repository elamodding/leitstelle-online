package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.content.IconService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.tutorial.PracticeSites;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.CallsignService;
import de.leitstellelive.vehicles.VehicleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Textbausteine, Funkrufnamen und hochgeladene Symbole. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin")
@Requires(Permission.CONTENT)
public class TextController {

    /**
     * @param placeholder steht im Text für einen Wert des Spiels, sonst {@code null}
     * @param optional    die Liste darf leer sein
     */
    record Definition(String key, String label, String placeholder, int maxLength, boolean optional) {
    }

    record TextList(String key, String label, String placeholder, int maxLength, boolean optional,
                    List<String> values) {
    }

    record ValuesRequest(@NotNull(message = "Die Texte fehlen.")
                         @Size(max = 2000, message = "Höchstens 2000 Einträge sind möglich.")
                         List<@NotNull(message = "Ungültiger Eintrag.") String> values) {
    }

    record PatternsRequest(@NotNull(message = "Die Muster fehlen.") Map<String, String> patterns,
                           @NotNull(message = "Die Funkkennungen fehlen.") Map<String, String> codes,
                           Map<String, List<CallsignService.Word>> words) {
    }

    private static final List<Definition> DEFINITIONS = List.of(
            new Definition("texts.reports", "Rückmeldungen im Einsatz", null, 300, true),
            new Definition("texts.ticketLabels", "Etiketten für Tickets zum Auswählen", null, 30, true),
            new Definition("texts.radio.accepted", "Funk: Einsatz übernommen", null, 150, false),
            new Definition("texts.radio.turnout", "Funk: Ehrenamtliche alarmiert", null, 150, false),
            new Definition("texts.radio.duty", "Funk: Alarm während eines Dienstes", null, 150, false),
            new Definition("texts.radio.guard", "Funk: Streife begleitet einen verletzten Festgenommenen", "{ziel}", 150, false),
            new Definition("texts.radio.escort", "Funk: Notarzt begleitet einen Transport", "{ziel}", 150, false),
            new Definition("texts.radio.doctor", "Funk: Notarzt am Krankenhaus abgeholt", null, 150, false),
            new Definition("texts.radio.crew", "Funk: Freiwillige Feuerwehr meldet ihre AGT, auch mit {rufname} und {kräfte}", "{agt}", 150, false),
            new Definition("texts.radio.crewOther", "Funk: Andere Ehrenamtliche melden ihre Kräfte, auch mit {rufname}", "{kräfte}", 150, false),
            new Definition("texts.radio.breakdown", "Funk: Fahrzeug bleibt mit einer Panne liegen", null, 150, false),
            new Definition("texts.radio.notReady", "Funk: Freiwillige Feuerwehr findet keine Besatzung, auch mit {rufname} und {kräfte}", "{agt}", 150, false),
            new Definition("texts.radio.notReadyOther", "Funk: Andere Ehrenamtliche finden keine Besatzung, auch mit {rufname}", "{kräfte}", 150, false),
            new Definition("texts.radio.readyAgain", "Funk: Ehrenamtliche wieder einsatzbereit", null, 150, false),
            new Definition("texts.radio.request", "Funk: Sprechwunsch für eine Lagemeldung", null, 150, false),
            new Definition("texts.radio.arrived", "Funk: Ankunft", null, 150, false),
            new Definition("texts.radio.aborted", "Funk: Einsatz abgebrochen", null, 150, false),
            new Definition("texts.radio.finished", "Funk: Einsatz beendet", null, 150, false),
            new Definition("texts.radio.escalated", "Funk: Lage verschärft", "{lage}", 150, false),
            new Definition("texts.radio.reinforcement", "Funk: Nachforderung", "{kräfte}", 150, false),
            new Definition("texts.radio.callWrong", "Funk: Lage anders als eingestuft", "{lage}", 150, false),
            new Definition("texts.talk.call", "Funk mit der Leitstelle 1: Fahrzeug ruft", "{rufname}", 150, false),
            new Definition("texts.talk.answer", "Funk mit der Leitstelle 2: Leitstelle meldet sich", null, 150, false),
            new Definition("texts.talk.report", "Funk mit der Leitstelle 3: Lagemeldung", "{lage}", 150, false),
            new Definition("texts.talk.repeat", "Funk mit der Leitstelle 4: Leitstelle wiederholt", "{lage}", 150, false),
            new Definition("texts.talk.confirm", "Funk mit der Leitstelle 5: Fahrzeug bestätigt", "{rufname}", 150, false),
            new Definition("texts.crew.arrival", "Einzelruf: Wann kommen die Kräfte? Auch mit {rufname} und {ort}", "{kräfte}", 250, false),
            new Definition("texts.crew.missing", "Einzelruf: Kommt noch jemand? Auch mit {rufname} und {ort}", "{kräfte}", 250, false),
            new Definition("texts.crew.right", "Einzelruf: Antwort auf eine richtige Auskunft", null, 200, false),
            new Definition("texts.crew.vague", "Einzelruf: Antwort auf eine ungenaue Auskunft", null, 200, false),
            new Definition("texts.crew.wrong", "Einzelruf: Antwort auf eine falsche Auskunft", null, 200, false),
            new Definition("texts.call.location", "Notruf: Antwort auf „Wo?“", "{ort}", 200, false),
            new Definition("texts.call.injured", "Notruf: Zahl der Verletzten", "{anzahl}", 200, false),
            new Definition("texts.call.nobody", "Notruf: keine Verletzten", null, 200, false),
            new Definition("texts.call.callback", "Notruf: Name und Rückrufnummer", "{nummer}", 200, false),
            new Definition("texts.call.misheard", "Notruf: Anrufer versteht die Frage nicht", null, 200, false),
            new Definition("texts.call.unknown", "Notruf: Verletzungen unbekannt", null, 200, false),
            new Definition("texts.radio.handedOver", "Funk: Übergabe beendet", null, 150, false),
            new Definition("texts.ranks.fire", "Dienstgrade Berufsfeuerwehr, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.volunteer", "Dienstgrade Freiwillige Feuerwehr, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.police", "Dienstgrade Landespolizei, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.ems", "Dienstgrade Rettungsdienst, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.thw", "Dienstgrade THW, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.water", "Dienstgrade Wasserrettung, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.mountain", "Dienstgrade Bergrettung, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.sea", "Dienstgrade Seenotrettung, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.bundeswehr", "Dienstgrade Bundeswehr, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.federal-police", "Dienstgrade Bundespolizei, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.customs", "Dienstgrade Zoll, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.eod", "Dienstgrade Kampfmittelräumdienst, der niedrigste zuerst", null, 60, false),
            new Definition("texts.ranks.towing", "Dienstgrade Abschleppdienst, der niedrigste zuerst", null, 60, false),
            new Definition("texts.firstNames", "Vornamen für Personal und Patienten", null, 30, false),
            new Definition("texts.childFirstNames", "Vornamen für Kinder als Patienten", null, 30, false),
            new Definition(PracticeSites.KEY, "Übungsstadt: Bauplätze, je Zeile „Name; Breite; Länge“", null, 100, false),
            new Definition("texts.lastNames", "Nachnamen für Personal und Patienten", null, 30, false));

    private final GameSettings settings;
    private final CallsignService callsigns;
    private final VehicleService vehicles;
    private final IconService icons;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    TextController(GameSettings settings, CallsignService callsigns, VehicleService vehicles, IconService icons, AuditService audit,
                   ApplicationEventPublisher events, TransactionTemplate tx) {
        this.settings = settings;
        this.callsigns = callsigns;
        this.vehicles = vehicles;
        this.icons = icons;
        this.audit = audit;
        this.events = events;
        this.tx = tx;
    }

    @GetMapping("/texts")
    List<TextList> texts() {
        return DEFINITIONS.stream().map(d -> new TextList(d.key, d.label, d.placeholder, d.maxLength, d.optional,
                settings.getStrings(d.key))).toList();
    }

    @PutMapping("/texts/{key}")
    @Requires(Permission.CONTENT_TEXTS)
    @Transactional
    public List<TextList> saveTexts(@AuthenticationPrincipal SessionUser admin, @PathVariable String key,
                                    @Valid @RequestBody ValuesRequest body) {
        Definition d = DEFINITIONS.stream().filter(x -> x.key.equals(key)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diese Texte gibt es nicht."));
        List<String> values = body.values.stream().map(String::trim).filter(v -> !v.isEmpty()).distinct().toList();
        if (values.isEmpty() && !d.optional) {
            throw ApiException.badRequest("Mindestens ein Eintrag muss bleiben.");
        }
        if (values.stream().anyMatch(v -> v.length() > d.maxLength)) {
            throw ApiException.badRequest("Ein Eintrag darf höchstens " + d.maxLength + " Zeichen haben.");
        }
        if (d.placeholder != null && values.stream().anyMatch(v -> !v.contains(d.placeholder))) {
            throw ApiException.badRequest("Jeder Eintrag braucht den Platzhalter " + d.placeholder + ".");
        }
        if (key.equals(PracticeSites.KEY) && values.stream().anyMatch(v -> PracticeSites.parse(v).isEmpty())) {
            throw ApiException.badRequest("Schreibe jeden Bauplatz als „Name; Breite; Länge“, zum Beispiel „Alexanderplatz; 52.5219; 13.4132“.");
        }
        List<String> before = settings.getStrings(key);
        settings.set(key, values);
        audit.log(admin, "Texte geändert", new Target("texts", key, d.label), null, before, values);
        events.publishEvent(new WorldChanged());
        return texts();
    }

    /** @param standards so, wie sie ausgeliefert werden */
    record Callsigns(List<CallsignService.Scheme> schemes, List<CallsignService.Scheme> standards) {
    }

    @GetMapping("/callsigns")
    Callsigns callsigns() {
        return new Callsigns(callsigns.schemes(), callsigns.standards());
    }

    @PutMapping("/callsigns/{key}")
    @Requires(Permission.CONTENT_TEXTS)
    @Transactional
    public Callsigns saveCallsigns(@AuthenticationPrincipal SessionUser admin, @PathVariable String key,
                                   @Valid @RequestBody PatternsRequest body) {
        var before = callsigns.schemes().stream().filter(s -> s.key().equals(key)).findFirst().orElse(null);
        callsigns.save(key, body.patterns, body.codes, body.words);
        audit.log(admin, "Funkrufnamen geändert", new Target("callsigns", key, before == null ? null : before.name()),
                null, before == null ? null : Map.of("patterns", before.patterns(), "codes", before.codes(), "words", before.words()), body);
        return callsigns();
    }

    record Renumbered(int changed) {
    }

    /** Vergibt die von selbst vergebenen Funkrufnamen aller Spieler nach den heutigen Regeln neu. Eigene Namen bleiben. */
    @PostMapping("/callsigns/renumber")
    @Requires(Permission.CONTENT_TEXTS)
    Renumbered renumber(@AuthenticationPrincipal SessionUser admin) {
        int changed = vehicles.renumberAll();
        tx.executeWithoutResult(status -> audit.log(admin, "Funkrufnamen neu vergeben", new Target("callsigns", "all", "alle Spieler"), null, null,
                Map.of("changed", changed)));
        return new Renumbered(changed);
    }

    @GetMapping("/icons")
    List<IconService.Icon> icons() {
        return icons.all();
    }

    @PostMapping(value = "/icons", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    @Requires(Permission.CONTENT_TEXTS)
    @Transactional
    public List<IconService.Icon> upload(@AuthenticationPrincipal SessionUser admin, @RequestParam String name,
                                         @RequestBody byte[] image) {
        String title = name.trim();
        if (title.isEmpty() || title.length() > 60) {
            throw ApiException.badRequest("Der Name braucht 1 bis 60 Zeichen.");
        }
        long id = icons.add(title, image);
        audit.log(admin, "Symbol hochgeladen", new Target("icon", id, title), null);
        return icons.all();
    }

    @DeleteMapping("/icons/{id}")
    @Requires(Permission.CONTENT_TEXTS)
    @Transactional
    public List<IconService.Icon> deleteIcon(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        audit.log(admin, "Symbol gelöscht", new Target("icon", id, icons.delete(id)), null);
        return icons.all();
    }
}
