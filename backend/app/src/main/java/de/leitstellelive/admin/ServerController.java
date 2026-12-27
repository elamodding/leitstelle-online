package de.leitstellelive.admin;

import org.springframework.transaction.support.TransactionTemplate;
import de.leitstellelive.system.ServerUsage;
import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.system.ReleaseCheck;
import de.leitstellelive.system.ServerInfo;
import de.leitstellelive.system.ServerTasks;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Der Server selbst: Dienste, Protokolle, Updates, Adresse und Arbeitsspeicher. Nur für den Owner. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/server")
@Requires
class ServerController {

    /**
     * @param server    Auskunft von {@code leitstelle-live info}, {@code null} wenn der Server keine gibt
     * @param plannedAt Termin des geplanten Updates
     */
    record State(String version, Instant startedAt, int online, ServerTasks.Overview tasks, JsonNode server, Instant plannedAt) {
    }

    /** @param at {@code null} sagt das geplante Update ab */
    record PlanRequest(Instant at) {
    }

    /**
     * @param domain leer für Betrieb über die IP-Adresse ohne TLS
     * @param port   80 oder der Port hinter einem vorhandenen Proxy
     */
    record SetupRequest(String domain, String email, int port) {
    }

    /** Arbeitsspeicher der beiden Dienste in GB. */
    record MemoryRequest(@Min(1) @Max(999) int app, @Min(1) @Max(999) int routing) {
    }

    private final ServerInfo info;
    private final ServerTasks tasks;
    private final ServerOrders orders;
    private final ReleaseCheck releases;
    private final PlannedUpdate planned;
    private final GameSettings settings;
    private final ServerUsage usage;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Presence presence;
    private final String version;

    ServerController(ServerInfo info, ServerTasks tasks, ServerOrders orders, ReleaseCheck releases, PlannedUpdate planned, GameSettings settings, ServerUsage usage,
                     AuditService audit, TransactionTemplate tx, Presence presence,
                     @Value("${app.version}") String version) {
        this.info = info;
        this.tasks = tasks;
        this.orders = orders;
        this.releases = releases;
        this.planned = planned;
        this.settings = settings;
        this.usage = usage;
        this.audit = audit;
        this.tx = tx;
        this.presence = presence;
        this.version = version;
    }

    @GetMapping
    State state() {
        JsonNode server;
        try {
            server = info.server();
        } catch (ApiException e) {
            server = null;
        }
        return new State(version, Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime()),
                presence.onlineCount(), tasks.overview(), server, settings.getInstant(PlannedUpdate.KEY));
    }

    /** Verlauf von Prozessor, Speicher, Festplatte und Datenbank. */
    @GetMapping("/usage")
    ServerUsage.Usage usage(@RequestParam(defaultValue = "1") @Min(1) @Max(90) int days) {
        return usage.usage(days);
    }

    /** Räumt den Speicher des Spiels auf, ohne es neu zu starten. */
    @PostMapping("/clean")
    ServerUsage.Sample clean(@AuthenticationPrincipal SessionUser admin) {
        tx.executeWithoutResult(s -> audit.log(admin, "Speicher des Spiels aufgeräumt", new AuditService.Target("system", "memory", null), null));
        return usage.clean();
    }

    @GetMapping("/logs/{source}")
    Map<String, String> log(@PathVariable ServerInfo.Log source) {
        return Map.of("text", info.log(source));
    }

    @PostMapping("/restart")
    void restart(@AuthenticationPrincipal SessionUser admin) {
        orders.place(admin, "Neustart angefordert", "restart", null, tasks::restart);
    }

    @GetMapping("/release")
    ReleaseCheck.Release release(@RequestParam(defaultValue = "false") boolean fresh) {
        return releases.latest(fresh);
    }

    @PostMapping("/update")
    void update(@AuthenticationPrincipal SessionUser admin) {
        ReleaseCheck.Release release = releases.latest(true);
        if (!release.newer()) {
            throw ApiException.conflict("Die neueste Version " + release.current() + " läuft schon.");
        }
        orders.place(admin, "Update angefordert", "update", release.current() + " → " + release.latest(), tasks::update);
    }

    /** Legt fest, wann der Server die dann neueste Version installiert. */
    @PutMapping("/update/plan")
    void plan(@AuthenticationPrincipal SessionUser admin, @RequestBody PlanRequest body) {
        planned.plan(admin, body.at);
    }

    /** Richtet Dienste, Webserver und Zertifikat neu ein, bei Bedarf mit anderer Adresse. */
    @PostMapping("/setup")
    void setup(@AuthenticationPrincipal SessionUser admin, @RequestBody SetupRequest body) {
        String domain = body.domain == null ? "" : body.domain.strip().toLowerCase(java.util.Locale.ROOT);
        String email = body.email == null ? "" : body.email.strip();
        orders.place(admin, "Neueinrichtung des Servers angefordert", "setup",
                (domain.isEmpty() ? "ohne Domain" : domain) + ", Port " + body.port,
                () -> tasks.setup(domain, email, body.port));
    }

    @PostMapping("/memory")
    void memory(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody MemoryRequest body) {
        orders.place(admin, "Arbeitsspeicher geändert", "memory", "Spiel " + body.app + " GB, Routing " + body.routing + " GB",
                () -> tasks.memory(body.app, body.routing));
    }
}
