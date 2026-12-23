package de.leitstellelive.system;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.users.SessionUser;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class StateController {

    private final SnapshotService snapshots;
    private final GameSettings settings;
    private final String version;

    StateController(SnapshotService snapshots, GameSettings settings, @Value("${app.version}") String version) {
        this.snapshots = snapshots;
        this.settings = settings;
        this.version = version;
    }

    /** Öffentliche Angaben für die Anmeldeseite. */
    @GetMapping("/api/v1/config")
    Map<String, Object> config() {
        return Map.of("version", version,
                "registrationOpen", settings.getBoolean("system.registrationOpen"),
                "maintenance", settings.getBoolean("system.maintenance"));
    }

    @GetMapping("/api/v1/state")
    SnapshotService.Snapshot state(@AuthenticationPrincipal SessionUser user) {
        return snapshots.of(user.id());
    }
}
