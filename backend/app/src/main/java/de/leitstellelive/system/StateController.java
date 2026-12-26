package de.leitstellelive.system;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.creators.CreatorService;
import de.leitstellelive.mail.Season;
import de.leitstellelive.users.IdentityProvider;
import de.leitstellelive.users.PasswordReset;
import de.leitstellelive.users.SessionUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class StateController {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    private final SnapshotService snapshots;
    private final WorldService worlds;
    private final GameSettings settings;
    private final PasswordReset resets;
    private final CreatorService creators;
    private final List<IdentityProvider> providers;
    private final String version;

    StateController(SnapshotService snapshots, WorldService worlds, GameSettings settings, PasswordReset resets,
                    CreatorService creators, List<IdentityProvider> providers,
                    @Value("${app.version}") String version) {
        this.snapshots = snapshots;
        this.worlds = worlds;
        this.settings = settings;
        this.resets = resets;
        this.creators = creators;
        this.providers = providers;
        this.version = version;
    }

    /** Öffentliche Angaben für die Anmeldeseite. */
    @GetMapping("/api/v1/config")
    Map<String, Object> config() {
        boolean christmas = Season.christmas(LocalDate.now(ZONE), settings.getLong("web.christmasExtraDays"));
        return Map.of("version", version,
                "registrationOpen", settings.getBoolean("system.registrationOpen"),
                "passwordReset", resets.channels(),
                "logins", providers.stream().filter(IdentityProvider::ready).map(IdentityProvider::key).sorted().toList(),
                "creatorCodes", creators.open(),
                "christmas", christmas && settings.getBoolean("web.christmas"),
                "snow", christmas && settings.getBoolean("web.snow"),
                "maintenance", settings.getBoolean("system.maintenance"));
    }

    /** Nach {@code world.changed}: Einstellungen, Events und Ankündigungen ohne den Spielstand. */
    @GetMapping("/api/v1/world")
    WorldService.World world(@AuthenticationPrincipal SessionUser user) {
        return worlds.of(user.id());
    }

    @GetMapping("/api/v1/state")
    SnapshotService.Snapshot state(@AuthenticationPrincipal SessionUser user) {
        return snapshots.of(user.id());
    }
}
