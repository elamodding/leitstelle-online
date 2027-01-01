package de.leitstellelive.system;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.creators.CreatorService;
import de.leitstellelive.quests.HolidayCalendar;
import de.leitstellelive.users.IdentityProvider;
import de.leitstellelive.users.PasswordReset;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.VehicleRepository.Way;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class StateController {

    private final SnapshotService snapshots;
    private final Snapshots gate;
    private final AllianceMap map;
    private final WorldService worlds;
    private final GameSettings settings;
    private final PasswordReset resets;
    private final CreatorService creators;
    private final List<IdentityProvider> providers;
    private final HolidayCalendar holidays;
    private final String version;

    StateController(SnapshotService snapshots, Snapshots gate, AllianceMap map, WorldService worlds, GameSettings settings, PasswordReset resets,
                    CreatorService creators, List<IdentityProvider> providers, HolidayCalendar holidays,
                    @Value("${app.version}") String version) {
        this.snapshots = snapshots;
        this.gate = gate;
        this.map = map;
        this.worlds = worlds;
        this.settings = settings;
        this.resets = resets;
        this.creators = creators;
        this.providers = providers;
        this.holidays = holidays;
        this.version = version;
    }

    /** Öffentliche Angaben für die Anmeldeseite. */
    @GetMapping("/api/v1/config")
    Map<String, Object> config() {
        return Map.of("version", version,
                "registrationOpen", settings.getBoolean("system.registrationOpen"),
                "passwordReset", resets.channels(),
                "logins", providers.stream().filter(IdentityProvider::ready).map(IdentityProvider::key).sorted().toList(),
                "discordRestore", settings.getBoolean("discord.restore"),
                "creatorCodes", creators.open(),
                "holidays", holidays.phases(),
                "maintenance", settings.getBoolean("system.maintenance"));
    }

    /** Nach {@code world.changed}: Einstellungen, Events und Ankündigungen ohne den Spielstand. */
    @GetMapping("/api/v1/world")
    WorldService.World world(@AuthenticationPrincipal SessionUser user) {
        return worlds.of(user.id());
    }

    @GetMapping("/api/v1/state")
    ResponseEntity<byte[]> state(@AuthenticationPrincipal SessionUser user) {
        return gate.answer(() -> snapshots.of(user.id()));
    }

    /** Genaue Strecken für Fahrzeuge im Bild, siehe {@link AllianceMap#ways}. Wer nicht zu sehen ist oder steht, fehlt. */
    @GetMapping("/api/v1/routes")
    List<Way> routes(@AuthenticationPrincipal SessionUser user, @RequestParam List<Long> ids) {
        return map.ways(user.id(), ids);
    }
}
