package de.leitstellelive.admin;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.SettingsService.Page;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.system.HardReset;
import de.leitstellelive.system.MaintenanceService;
import de.leitstellelive.system.ServerTasks;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Wartung, Spieleinstellungen, Straßendaten, Warteschlange und Backups. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/system")
@Requires(Permission.SYSTEM)
public class SystemController {

    record Maintenance(boolean enabled, Instant at) {
    }

    /** @param dataDate Stand der OpenStreetMap-Daten */
    record Routing(boolean available, String dataDate) {
    }

    record Overview(List<SettingsService.Setting> settings, Maintenance maintenance, Routing routing,
                    List<JobService.Summary> jobs, List<JobService.Stuck> stuck, ServerTasks.Overview tasks,
                    List<HardReset.Choice> resetParts) {
    }

    /** @param at geplanter Beginn, nur mit {@code enabled} */
    record MaintenanceRequest(boolean enabled, Instant at) {
    }

    /** @param confirm der Name noch einmal, als bewusste Bestätigung */
    record RestoreRequest(@NotBlank(message = "Das Backup fehlt.") String name, String confirm) {
    }

    /** @param confirm das Wort {@link #RESET_WORD}, als bewusste Bestätigung */
    record ResetRequest(@NotNull(message = "Die Auswahl fehlt.") List<String> parts, String confirm) {
    }

    /** @param url Ausschnitt von Geofabrik, leer für das bisherige Gebiet */
    record RoutingRequest(String url) {
    }

    private static final String RESET_WORD = "LÖSCHEN";
    private static final Duration MAX_PLAN = Duration.ofDays(30);

    private final SettingsService settings;
    private final GameSettings values;
    private final MaintenanceService maintenance;
    private final RoutingClient routing;
    private final JobService jobs;
    private final ServerTasks tasks;
    private final AuditService audit;
    private final ServerOrders orders;

    SystemController(SettingsService settings, GameSettings values, MaintenanceService maintenance,
                     RoutingClient routing, JobService jobs, ServerTasks tasks, AuditService audit,
                     ServerOrders orders) {
        this.settings = settings;
        this.values = values;
        this.maintenance = maintenance;
        this.routing = routing;
        this.jobs = jobs;
        this.tasks = tasks;
        this.audit = audit;
        this.orders = orders;
    }

    @GetMapping
    Overview overview() {
        var health = routing.health();
        return new Overview(settings.of(Page.SYSTEM), maintenance(), new Routing(health.isPresent(),
                health.map(h -> h.path("dataDate").asText(null)).orElse(null)), jobs.summary(), jobs.stuck(Sql.now().minusSeconds(60)),
                tasks.overview(), HardReset.choices());
    }

    private Maintenance maintenance() {
        return new Maintenance(values.getBoolean("system.maintenance"), values.getInstant("system.maintenanceAt"));
    }

    @PutMapping("/settings")
    @Requires(Permission.SYSTEM_SETTINGS)
    @Transactional
    public List<SettingsService.Setting> save(@AuthenticationPrincipal SessionUser admin,
                                              @RequestBody Map<String, JsonNode> body) {
        return EconomyController.save(settings, audit, admin, Page.SYSTEM, body);
    }

    /** Sofort an oder aus. Mit Zeitpunkt beginnt die Wartung erst dann, die Spieler sehen einen Countdown. */
    @PostMapping("/maintenance")
    @Requires(Permission.SYSTEM_MAINTENANCE)
    @Transactional
    public Maintenance maintenance(@AuthenticationPrincipal SessionUser admin,
                                   @RequestBody MaintenanceRequest body) {
        Maintenance before = maintenance();
        if (body.enabled && body.at != null) {
            Instant now = Instant.now();
            if (body.at.isBefore(now) || body.at.isAfter(now.plus(MAX_PLAN))) {
                throw ApiException.badRequest("Der Beginn muss in den nächsten 30 Tagen liegen.");
            }
            maintenance.plan(body.at);
        } else {
            maintenance.set(body.enabled);
        }
        Maintenance after = maintenance();
        audit.log(admin, "Wartungsmodus geändert", new Target("system", "maintenance", null), null, before, after);
        return after;
    }

    /** Startet überfällige und wiederholt gescheiterte Jobs sofort neu. */
    @PostMapping("/jobs/restart")
    @Requires(Permission.SYSTEM_JOBS)
    @Transactional
    public Map<String, Integer> restart(@AuthenticationPrincipal SessionUser admin) {
        int count = jobs.restart(Sql.now().minusSeconds(60));
        audit.log(admin, "Jobs neu gestartet", new Target("system", "jobs", null), Map.of("count", count));
        return Map.of("count", count);
    }

    @PostMapping("/backup")
    @Requires(Permission.SYSTEM_BACKUP)
    void backup(@AuthenticationPrincipal SessionUser admin) {
        orders.place(admin, "Backup angefordert", "backup", null, tasks::backup);
    }

    /** Ersetzt den Spielstand. Das darf nur der Owner. */
    @PostMapping("/restore")
    @Requires
    void restore(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody RestoreRequest body) {
        if (!body.name.equals(body.confirm)) {
            throw ApiException.badRequest("Gib zur Bestätigung den Namen des Backups ein.");
        }
        orders.place(admin, "Wiederherstellung angefordert", "restore", body.name, () -> tasks.restore(body.name));
    }

    /** Löscht ausgewählte Teile des Spielstands. Das darf nur der Owner. */
    @PostMapping("/reset")
    @Requires
    void reset(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody ResetRequest body) {
        if (!RESET_WORD.equals(body.confirm)) {
            throw ApiException.badRequest("Gib zur Bestätigung " + RESET_WORD + " ein.");
        }
        var parts = HardReset.parse(body.parts);
        String names = parts.stream().map(HardReset.Part::key).collect(Collectors.joining(", "));
        orders.place(admin, "Hard-Reset angefordert", "reset", names, () -> tasks.reset(parts));
    }

    /** Lädt die Straßendaten neu und berechnet das Straßennetz, auf Wunsch für ein anderes Gebiet. Das darf nur der Owner. */
    @PostMapping("/routing")
    @Requires
    void routing(@AuthenticationPrincipal SessionUser admin, @RequestBody(required = false) RoutingRequest body) {
        String url = body == null ? null : body.url;
        orders.place(admin, "Neuimport der Straßendaten angefordert", "routing", url, () -> tasks.routing(url));
    }
}
