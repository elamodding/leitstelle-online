package de.leitstellelive.system;

import de.leitstellelive.aao.AaoService;
import de.leitstellelive.alliances.AllianceService;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.chat.ChatService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.missions.SharedMissions;
import de.leitstellelive.missions.MissionView;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Vollständiger Zustand für Start und Wiederverbindung, danach folgen Änderungen per WebSocket. */
@RestController
class StateController {

    /**
     * @param buildings        eigene und die des Verbunds
     * @param missions         eigene und die des Verbunds
     * @param alliance         fehlt ohne Verbund
     * @param allianceVehicles Fahrzeuge anderer Mitglieder in Einsätzen des Verbunds
     * @param allianceRadio    leer, wenn der Verbundsfunk aus ist
     */
    record Snapshot(Instant serverTime, UserService.Profile me, List<Catalog.BuildingType> buildingTypes,
                    List<Catalog.VehicleType> vehicleTypes, List<Catalog.VehicleRole> vehicleRoles,
                    List<Catalog.Training> trainings, List<AaoService.Preset> aao, List<BuildingService.Building> buildings,
                    List<VehicleRepository.Vehicle> vehicles, List<MissionView> missions,
                    List<RadioService.RadioMessage> radio, Map<String, Number> limits, AllianceService.View alliance,
                    List<AllianceService.OwnRequest> allianceRequests,
                    List<VehicleRepository.Vehicle> allianceVehicles,
                    List<RadioService.RadioMessage> allianceRadio, List<ChatService.ChatMessage> chat,
                    List<SharedMissions.MajorTemplate> majorTemplates) {
    }

    private final UserService users;
    private final Catalog catalog;
    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final MissionService missions;
    private final RadioService radio;
    private final GameSettings settings;
    private final AaoService aao;
    private final AllianceService alliances;
    private final ChatService chat;
    private final SharedMissions shared;
    private final String version;

    StateController(UserService users, Catalog catalog, BuildingService buildings, VehicleRepository vehicles,
                    MissionService missions, RadioService radio, GameSettings settings, AaoService aao,
                    AllianceService alliances, ChatService chat, SharedMissions shared,
                    @Value("${app.version}") String version) {
        this.users = users;
        this.catalog = catalog;
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.missions = missions;
        this.radio = radio;
        this.settings = settings;
        this.aao = aao;
        this.alliances = alliances;
        this.chat = chat;
        this.shared = shared;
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
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot state(@AuthenticationPrincipal SessionUser user) {
        var profile = users.profile(user.id());
        // Grenzwerte zeigt der Client nur an, geprüft wird immer auf dem Server.
        Map<String, Number> limits = Map.of("foundingCost", settings.getLong("alliance.foundingCost"),
                "maxMembers", settings.getLong("alliance.maxMembers"),
                "majorMinMembers", settings.getLong("alliance.majorMinMembers"),
                "maxMajors", settings.getLong("alliance.maxMajors"),
                "ownerShare", settings.getDouble("alliance.ownerShare"),
                "maxBase", settings.getLong("missions.maxBase"),
                "maxPerBuilding", settings.getLong("missions.maxPerBuilding"),
                "hireCost", settings.getLong("economy.hireCost"),
                "courseFactor", settings.getDouble("trainings.durationFactor"));
        return new Snapshot(Sql.now(), profile, catalog.buildingTypes(), catalog.vehicleTypes(),
                catalog.roles(), catalog.trainings(), aao.ofUser(user.id()),
                buildings.usableBy(user.id()),
                vehicles.ofUser(user.id()), missions.openVisibleTo(user.id()), radio.latest(user.id()), limits,
                alliances.view(user.id()).orElse(null), alliances.requestsOf(user.id()),
                vehicles.ofComrades(user.id()),
                profile.settings().allianceRadio() ? radio.latestOfComrades(user.id()) : List.of(),
                chat.latest(user.id()), shared.majorTemplates());
    }
}
