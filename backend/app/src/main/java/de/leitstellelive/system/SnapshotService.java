package de.leitstellelive.system;

import de.leitstellelive.aao.AaoService;
import de.leitstellelive.alliances.AllianceService;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.chat.ChatService.ChatMessage;
import de.leitstellelive.chat.ChatService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.CrewCalls;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.missions.MissionView;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.NoteService;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.DroppedContainers;
import de.leitstellelive.vehicles.FittedRoutes;
import de.leitstellelive.vehicles.PatrolRuns;
import de.leitstellelive.vehicles.Traffic;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Vollständiger Zustand eines Spielers für Start und Wiederverbindung, danach folgen Änderungen per WebSocket. */
@Service
public class SnapshotService {

    /**
     * @param inboxUnread      ungelesene Nachrichten im Postfach
     * @param buildings        eigene und die des Verbunds
     * @param missions         eigene und die des Verbunds
     * @param alliance         fehlt ohne Verbund
     * @param allianceVehicles Fahrzeuge anderer Mitglieder, die unterwegs oder in Einsätzen des Verbunds sind
     * @param allianceBuildings fertige Gebäude anderer Mitglieder
     * @param stagingAreas     eigene Bereitstellungsräume und globale, die offen sind oder für die eine Lage geplant ist
     * @param containers       eigene Abrollbehälter, die an einer Einsatzstelle stehen
     * @param notes            eigene Notizen, für die Leseansicht des Teams leer
     * @param traffic          Staus und Sperrungen
     * @param patrols          Strecken für Streifenfahrten und wer gerade eine fährt
     * @param ignored          Spieler, deren Chat ausgeblendet ist
     * @param allianceRadio    leer, wenn der Verbundsfunk aus ist
     */
    public record Snapshot(Instant serverTime, UserService.Profile me, List<Catalog.BuildingType> buildingTypes,
                    List<Catalog.VehicleType> vehicleTypes, List<Catalog.EquipmentType> equipmentTypes,
                    List<Catalog.VehicleRole> vehicleRoles,
                    List<Catalog.Training> trainings, List<AaoService.Preset> aao, List<BuildingService.Building> buildings,
                    List<VehicleRepository.Vehicle> vehicles, List<MissionView> missions,
                    List<RadioService.RadioMessage> radio, WorldService.World world, AllianceService.View alliance,
                    List<AllianceService.OwnRequest> allianceRequests,
                    List<VehicleRepository.Vehicle> allianceVehicles,
                    List<BuildingService.MemberBuilding> allianceBuildings,
                    List<RadioService.RadioMessage> allianceRadio, List<ChatService.ChatMessage> chat,
                    long inboxUnread, CrewCalls.View crewCall, List<StagingAreas.Area> stagingAreas,
                    List<DroppedContainers.Dropped> containers, List<NoteService.Note> notes,
                    List<NoteService.Ignored> ignored, PatrolRuns.Patrols patrols,
                    List<Traffic.Obstacle> traffic) {
    }

    private final UserService users;
    private final Catalog catalog;
    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final MissionService missions;
    private final RadioService radio;
    private final AaoService aao;
    private final AllianceService alliances;
    private final ChatService chat;
    private final WorldService world;
    private final InboxService inbox;
    private final AllianceMap allianceMap;
    private final FittedRoutes fitted;
    private final CrewCalls crewCalls;
    private final StagingAreas staging;
    private final DroppedContainers containers;
    private final NoteService notes;
    private final PatrolRuns patrols;
    private final Traffic traffic;

    SnapshotService(UserService users, Catalog catalog, BuildingService buildings, VehicleRepository vehicles,
                    MissionService missions, RadioService radio, AaoService aao,
                    AllianceService alliances, ChatService chat, WorldService world,
                    InboxService inbox, AllianceMap allianceMap, FittedRoutes fitted, CrewCalls crewCalls, StagingAreas staging,
                    DroppedContainers containers, NoteService notes, PatrolRuns patrols, Traffic traffic) {
        this.traffic = traffic;
        this.patrols = patrols;
        this.notes = notes;
        this.users = users;
        this.catalog = catalog;
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.missions = missions;
        this.radio = radio;
        this.aao = aao;
        this.alliances = alliances;
        this.chat = chat;
        this.world = world;
        this.inbox = inbox;
        this.allianceMap = allianceMap;
        this.fitted = fitted;
        this.crewCalls = crewCalls;
        this.staging = staging;
        this.containers = containers;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot of(long userId) {
        return build(userId, chat.latest(userId), notes.notes(userId));
    }

    /** Für die Leseansicht des Teams: Geflüstertes geht nur die beiden Beteiligten etwas an, Notizen nur den Spieler. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Snapshot withoutWhispers(long userId) {
        return build(userId, chat.latest(userId).stream().filter(m -> m.recipientId() == null).toList(), List.of());
    }

    private Snapshot build(long userId, List<ChatMessage> messages, List<NoteService.Note> own) {
        var profile = users.profile(userId);
        AllianceMap.View others = allianceMap.of(userId);
        return new Snapshot(Sql.now(), profile, catalog.buildingTypes(), catalog.vehicleTypes(),
                catalog.equipmentTypes(), catalog.roles(), catalog.trainings(), aao.ofUser(userId),
                buildings.visibleTo(userId),
                vehicles.ofUser(userId, fitted), missions.openVisibleTo(userId), radio.latest(userId), world.of(userId),
                alliances.view(userId).orElse(null), alliances.requestsOf(userId),
                others.vehicles(), others.buildings(),
                profile.settings().allianceRadio() ? radio.latestOfComrades(userId) : List.of(),
                messages, inbox.unread(userId), crewCalls.open(userId), staging.visibleTo(userId), containers.ofUser(userId),
                own, notes.ignored(userId), patrols.ofUser(userId), traffic.current());
    }
}
