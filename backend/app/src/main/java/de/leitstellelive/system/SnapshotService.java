package de.leitstellelive.system;

import de.leitstellelive.aao.AaoService;
import de.leitstellelive.alliances.AllianceService;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.chat.ChatService.ChatMessage;
import de.leitstellelive.chat.ChatService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.missions.SharedMissions;
import de.leitstellelive.missions.MissionView;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;

/** Vollständiger Zustand eines Spielers für Start und Wiederverbindung, danach folgen Änderungen per WebSocket. */
@Service
public class SnapshotService {

    /**
     * @param inboxUnread      ungelesene Nachrichten im Postfach
     * @param buildings        eigene und die des Verbunds
     * @param missions         eigene und die des Verbunds
     * @param alliance         fehlt ohne Verbund
     * @param allianceVehicles Fahrzeuge anderer Mitglieder in Einsätzen des Verbunds
     * @param allianceRadio    leer, wenn der Verbundsfunk aus ist
     */
    public record Snapshot(Instant serverTime, UserService.Profile me, List<Catalog.BuildingType> buildingTypes,
                    List<Catalog.VehicleType> vehicleTypes, List<Catalog.VehicleRole> vehicleRoles,
                    List<Catalog.Training> trainings, List<AaoService.Preset> aao, List<BuildingService.Building> buildings,
                    List<VehicleRepository.Vehicle> vehicles, List<MissionView> missions,
                    List<RadioService.RadioMessage> radio, Map<String, Number> limits, AllianceService.View alliance,
                    List<AllianceService.OwnRequest> allianceRequests,
                    List<VehicleRepository.Vehicle> allianceVehicles,
                    List<RadioService.RadioMessage> allianceRadio, List<ChatService.ChatMessage> chat,
                    List<SharedMissions.MajorTemplate> majorTemplates, long inboxUnread) {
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
    private final InboxService inbox;

    SnapshotService(UserService users, Catalog catalog, BuildingService buildings, VehicleRepository vehicles,
                    MissionService missions, RadioService radio, GameSettings settings, AaoService aao,
                    AllianceService alliances, ChatService chat, SharedMissions shared,
                    InboxService inbox) {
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
        this.inbox = inbox;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot of(long userId) {
        return build(userId, chat.latest(userId));
    }

    /** Für die Leseansicht des Teams: Geflüstertes geht nur die beiden Beteiligten etwas an. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot withoutWhispers(long userId) {
        return build(userId, chat.latest(userId).stream().filter(m -> m.recipientId() == null).toList());
    }

    private Snapshot build(long userId, List<ChatMessage> messages) {
        var profile = users.profile(userId);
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
                catalog.roles(), catalog.trainings(), aao.ofUser(userId),
                buildings.usableBy(userId),
                vehicles.ofUser(userId), missions.openVisibleTo(userId), radio.latest(userId), limits,
                alliances.view(userId).orElse(null), alliances.requestsOf(userId),
                vehicles.ofComrades(userId),
                profile.settings().allianceRadio() ? radio.latestOfComrades(userId) : List.of(),
                messages, shared.majorTemplates(), inbox.unread(userId));
    }
}
