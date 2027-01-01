package de.leitstellelive.admin;

import de.leitstellelive.missions.LocationFinder;
import de.leitstellelive.missions.GlobalMissions;
import static de.leitstellelive.admin.Permission.ALLIANCES;
import static de.leitstellelive.admin.Permission.BOOSTERS;
import static de.leitstellelive.admin.Permission.BULK;
import static de.leitstellelive.admin.Permission.CONTENT;
import static de.leitstellelive.admin.Permission.CREATORS;
import static de.leitstellelive.admin.Permission.LIVE_CONTROL;
import static de.leitstellelive.admin.Permission.LIVE_CREATE;
import static de.leitstellelive.admin.Permission.LIVE_FINISH;
import static de.leitstellelive.admin.Permission.LIVE_STAGING;
import static de.leitstellelive.admin.Permission.LIVE_VIEW;
import static de.leitstellelive.admin.Permission.PLAYERS_EDIT;
import static de.leitstellelive.admin.Permission.PLAYERS_VIEW;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.ContentService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.missions.Deployments.Audience;
import de.leitstellelive.missions.Deployments.Place;
import de.leitstellelive.missions.Deployments;
import de.leitstellelive.missions.MissionControl.NewPersons;
import de.leitstellelive.missions.MissionControl;
import de.leitstellelive.missions.MissionDevelopment;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.realtime.AdminLive;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.system.AllianceMap;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleRepository.Way;
import de.leitstellelive.vehicles.VehicleRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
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

/** Live-Leitstand: Lage ansehen, Einsätze erzeugen und laufende steuern. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin")
public class LiveController {

    /**
     * @param custom frei definierter Einsatz, statt {@code template}, Felder wie in den Vorlagen
     * @param random statt beidem zufällige, möglichst verschiedene Einsätze, die beim jeweiligen Spieler entstehen können
     */
    record DeployRequest(@NotNull(message = "Die Empfänger fehlen.") Audience audience, Long audienceId,
                         @Size(max = 200, message = "Das Gebiet hat zu viele Punkte.") List<@NotNull LatLon> region,
                         @NotNull(message = "Der Ort fehlt.") Place place, LatLon point,
                         @Size(max = 200, message = "Das Gebiet hat zu viele Punkte.") List<@NotNull LatLon> area,
                         String template, JsonNode custom,
                         @Min(value = 1, message = "Wähle 1 bis 200 Einsätze.")
                         @Max(value = 200, message = "Wähle 1 bis 200 Einsätze.") int count,
                         @Min(value = 0, message = "Die Sonderbelohnung darf nicht negativ sein.")
                         @Max(value = 10_000_000, message = "Die Sonderbelohnung ist zu hoch.") long bonus,
                         @NotNull(message = "Die Kennzeichnung fehlt.")
                         @Pattern(regexp = "ADMIN|EVENT|HIDDEN", message = "Unbekannte Kennzeichnung.") String special,
                         @Size(max = 200, message = "Der Hinweis darf höchstens 200 Zeichen haben.")
                         @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String notice,
                         boolean asCall, boolean activeOnly,
                         @Min(value = 0, message = "Der Umfang liegt zwischen 1 und 50.")
                         @Max(value = GlobalMissions.MAX_SCALE, message = "Der Umfang liegt zwischen 1 und 50.") int scale,
                         Instant at, LatLon staging, Long stagingId,
                         @Size(max = 200, message = "Wähle höchstens 200 Spieler.") List<@NotNull Long> audienceIds, boolean random) {
    }

    record RequirementsRequest(@NotNull(message = "Die Anforderungen fehlen.") ArrayNode requirements) {
    }

    record EscalateRequest(@NotBlank(message = "Die Vorlage fehlt.") String template) {
    }

    record PersonsRequest(@NotNull(message = "Bitte wähle Patienten oder Gefangene.") Kind kind,
                          @Min(value = 1, message = "Bitte wähle 1 bis 20 Personen.")
                          @Max(value = 20, message = "Bitte wähle 1 bis 20 Personen.") int count,
                          String department, boolean child, boolean needsDoctor, boolean needsTransport) {
    }

    record FinishRequest(boolean reward) {
    }

    record Named(long id, String name) {
    }

    record Targets(List<Named> players, List<Named> alliances) {
    }

    record TemplateRef(String key, String keyword, String org, boolean major, long credits, boolean call) {
    }

    /**
     * Alles, was die Formulare zur Auswahl anbieten.
     *
     * @param globalScale Umfang einer globalen Großschadenslage, der zu den gerade aktiven Spielern passt
     * @param globalStagingHours so lange vorher öffnet ihr Bereitstellungsraum, 0 = erst mit dem Beginn
     */
    record Choices(List<Catalog.BuildingType> buildingTypes, List<Catalog.VehicleType> vehicleTypes,
                   List<Catalog.EquipmentType> equipmentTypes, List<Catalog.VehicleRole> roles, List<Catalog.Training> trainings, List<TemplateRef> templates, int globalScale, long globalStagingHours) {
    }

    private final AdminLive live;
    private final VehicleRepository vehicles;
    private final MissionControl control;
    private final MissionDevelopment development;
    private final Deployments deployments;
    private final GlobalMissions globals;
    private final GameSettings settings;
    private final ContentService content;
    private final Catalog catalog;
    private final AuditService audit;
    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final AdminAccess access;

    LiveController(AdminLive live, VehicleRepository vehicles, MissionControl control, MissionDevelopment development, Deployments deployments, GlobalMissions globals, GameSettings settings,
                   ContentService content, Catalog catalog, AuditService audit, JdbcClient db,
                   TransactionTemplate tx, AdminAccess access) {
        this.live = live;
        this.vehicles = vehicles;
        this.control = control;
        this.development = development;
        this.deployments = deployments;
        this.globals = globals;
        this.settings = settings;
        this.content = content;
        this.catalog = catalog;
        this.audit = audit;
        this.db = db;
        this.tx = tx;
        this.access = access;
    }

    /** Anfangszustand, danach folgen Änderungen über {@code /topic/admin}. */
    @GetMapping("/live")
    @Requires(LIVE_VIEW)
    AdminLive.Situation live() {
        return live.situation();
    }

    /** Genaue Strecken für Fahrzeuge im Bild. */
    @GetMapping("/live/routes")
    @Requires(LIVE_VIEW)
    List<Way> routes(@RequestParam List<Long> ids) {
        return vehicles.ways(AllianceMap.atMost(ids));
    }

    @GetMapping("/choices")
    @Requires({LIVE_VIEW, PLAYERS_VIEW, ALLIANCES, CONTENT, BULK})
    Choices choices() {
        return new Choices(catalog.buildingTypes(), catalog.vehicleTypes(), catalog.equipmentTypes(), catalog.roles(), catalog.trainings(),
                Stream.concat(catalog.missionTemplates().stream().map(t -> reference(t, false)),
                        catalog.majorTemplates().stream().map(t -> reference(t, true))).toList(), globals.suggestedScale(),
                settings.getLong("global.stagingHours"));
    }

    private static TemplateRef reference(Catalog.MissionTemplate t, boolean major) {
        return new TemplateRef(t.key(), t.keyword(), t.org(), major, t.credits(), t.call() != null);
    }

    /** Spieler und Verbünde für Auswahlfelder. */
    @GetMapping("/targets")
    @Requires({LIVE_VIEW, PLAYERS_EDIT, ALLIANCES, BULK, BOOSTERS, CREATORS})
    Targets targets(@RequestParam String q) {
        String query = q.trim().toLowerCase();
        return new Targets(named("SELECT id, name FROM users WHERE session_owner_id IS NULL AND strpos(lower(name), :q) > 0 "
                + "ORDER BY length(name), name LIMIT 15", query),
                named("SELECT id, name || ' [' || tag || ']' FROM alliances "
                        + "WHERE strpos(lower(name || ' ' || tag), :q) > 0 ORDER BY length(name), name LIMIT 15", query));
    }

    private List<Named> named(String sql, String query) {
        return db.sql(sql).param("q", query).query((rs, i) -> new Named(rs.getLong(1), rs.getString(2))).list();
    }

    @GetMapping("/deployments")
    @Requires(LIVE_VIEW)
    List<Deployments.Overview> deployments() {
        return deployments.latest();
    }

    @PostMapping("/deployments")
    @Requires(LIVE_CREATE)
    Map<String, Long> deploy(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody DeployRequest body) {
        if ((body.staging != null || body.stagingId != null) && !access.may(admin.role(), LIVE_STAGING)) {
            throw ApiException.forbidden("Für Bereitstellungsräume fehlt dir das Recht. Wähle „Ohne Bereitstellungsraum“.");
        }
        if (body.at != null && body.at.isAfter(Instant.now().plus(Duration.ofDays(90)))) {
            throw ApiException.badRequest("Plane höchstens 90 Tage im Voraus.");
        }
        JsonNode custom = !body.random && body.template == null && body.custom instanceof ObjectNode n ? complete(n) : null;
        if (custom != null) {
            content.checkMission(custom);
        }
        var request = new Deployments.Request(body.audience, body.audienceId, body.region, body.place, body.point,
                body.area, body.random ? null : body.template, custom, body.count, body.bonus, body.special, body.notice, body.asCall, body.activeOnly,
                body.scale, body.at, body.staging, body.stagingId, body.audienceIds, body.random);
        deployments.check(request);
        LocationFinder.Location area = deployments.area(request);
        return tx.execute(status -> {
            long id = deployments.create(admin.id(), request, area);
            audit.log(admin, body.at == null ? "Live-Einsatz erzeugt" : "Live-Einsatz geplant",
                    new Target("deployment", id, body.random ? "Zufällige Einsätze" : body.template == null ? custom.path("keyword").asText()
                            : body.template), body);
            return Map.of("id", id, "recipients", (long) deployments.countRecipients(request));
        });
    }

    /** Ergänzt, was nur für Vorlagen im Generator eine Rolle spielt. */
    static ObjectNode complete(ObjectNode custom) {
        ObjectNode result = custom.deepCopy();
        result.put("key", "frei").put("weight", 1);
        result.set("unlock", JsonNodeFactory.instance.objectNode());
        result.set("locationTypes", JsonNodeFactory.instance.arrayNode().add("ROAD"));
        result.remove("season");
        return result;
    }

    @DeleteMapping("/deployments/{id}")
    @Requires(LIVE_CREATE)
    @Transactional
    public void cancel(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        deployments.cancel(id);
        audit.log(admin, "Geplanten Einsatz abgesagt", new Target("deployment", id, null), null);
    }

    @GetMapping("/missions/{id}")
    @Requires(LIVE_VIEW)
    MissionControl.Detail mission(@PathVariable long id) {
        return control.detail(id);
    }

    @PutMapping("/missions/{id}/requirements")
    @Requires(LIVE_CONTROL)
    @Transactional
    public void requirements(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                             @Valid @RequestBody RequirementsRequest body) {
        MissionControl.Detail before = control.detail(id);
        ObjectNode probe = JsonNodeFactory.instance.objectNode().put("keyword", "Prüfung").put("org", "fire")
                .put("description", "Prüfung").put("durationSeconds", 60).put("credits", 0);
        probe.set("requirements", body.requirements);
        content.checkMission(complete(probe));
        control.setRequirements(id, body.requirements);
        audit.log(admin, "Anforderungen geändert", target(before), null, before.requirements(), body.requirements);
    }

    @PostMapping("/missions/{id}/escalate")
    @Requires(LIVE_CONTROL)
    @Transactional
    public void escalate(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                         @Valid @RequestBody EscalateRequest body) {
        MissionControl.Detail before = control.detail(id);
        development.force(id, body.template);
        audit.log(admin, "Einsatz eskaliert", target(before), body);
    }

    @PostMapping("/missions/{id}/persons")
    @Requires(LIVE_CONTROL)
    @Transactional
    public void persons(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                        @Valid @RequestBody PersonsRequest body) {
        MissionControl.Detail before = control.detail(id);
        boolean known = Stream.concat(catalog.buildingTypes().stream().flatMap(b -> b.capacity().departments().stream()),
                catalog.buildingTypes().stream().flatMap(b -> b.extensions().stream())
                        .flatMap(e -> e.departments().stream())).anyMatch(d -> d.equals(body.department));
        if (body.kind == Kind.PATIENT && !known) {
            throw ApiException.badRequest("Wähle eine Fachrichtung.");
        }
        control.addPersons(id, new NewPersons(body.kind, body.count, body.department, body.child, body.needsDoctor,
                body.needsTransport));
        audit.log(admin, body.kind == Kind.PATIENT ? "Patienten hinzugefügt" : "Gefangene hinzugefügt",
                target(before), body);
    }

    @PostMapping("/missions/{id}/finish")
    @Requires(LIVE_FINISH)
    @Transactional
    public void finish(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                       @RequestBody FinishRequest body) {
        MissionControl.Detail before = control.detail(id);
        control.finish(id, body.reward);
        audit.log(admin, body.reward ? "Einsatz mit Belohnung beendet" : "Einsatz ohne Belohnung beendet",
                target(before), null);
    }

    @DeleteMapping("/missions/{id}")
    @Requires(LIVE_FINISH)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        MissionControl.Detail before = control.detail(id);
        control.delete(id);
        audit.log(admin, "Einsatz gelöscht", target(before), null, Map.of("credits", before.mission().credits(),
                "ownerId", before.mission().ownerId()), null);
    }

    private static Target target(MissionControl.Detail detail) {
        return new Target("mission", detail.mission().id(), detail.mission().keyword() + ", "
                + detail.mission().address());
    }
}
