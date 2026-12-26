package de.leitstellelive.system;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.realtime.Presence;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Schnittstelle für den Befehl {@code leitstelle-live}. Nginx leitet /internal nicht weiter, zusätzlich
 * schützt ein Token aus /etc/leitstelle-live/.env.
 */
@RestController
@RequestMapping("/internal")
@ConditionalOnWebApplication
class InternalController {

    private final Presence presence;
    private final JobService jobs;
    private final GameSettings settings;
    private final MaintenanceService maintenance;
    private final UpdateNotice update;
    private final String token;
    private final String version;

    InternalController(Presence presence, JobService jobs, GameSettings settings, MaintenanceService maintenance, UpdateNotice update,
                       @Value("${app.internal-token}") String token, @Value("${app.version}") String version) {
        this.presence = presence;
        this.jobs = jobs;
        this.settings = settings;
        this.maintenance = maintenance;
        this.update = update;
        this.token = token;
        this.version = version;
    }

    @GetMapping("/status")
    Map<String, Object> status(@RequestHeader(name = "X-Internal-Token", defaultValue = "") String given) {
        authorize(given);
        return Map.of("version", version, "online", presence.onlineCount(),
                "maintenance", settings.getBoolean("system.maintenance"),
                "overdueJobs", jobs.overdue(Sql.now().minusSeconds(60)));
    }

    @PostMapping("/maintenance")
    Map<String, Object> maintenance(@RequestHeader(name = "X-Internal-Token", defaultValue = "") String given,
                                    @RequestParam boolean enabled) {
        authorize(given);
        maintenance.set(enabled);
        return Map.of("maintenance", enabled);
    }

    @PostMapping("/update")
    Map<String, Object> update(@RequestHeader(name = "X-Internal-Token", defaultValue = "") String given, @RequestParam boolean soon) {
        authorize(given);
        update.set(soon);
        return Map.of("soon", soon);
    }

    private void authorize(String given) {
        if (token.isEmpty() || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8),
                given.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Zugriff verweigert.");
        }
    }
}
