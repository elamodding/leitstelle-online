package de.leitstellelive.realtime;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.aao.AaoService;
import de.leitstellelive.aao.AaoSharing;
import de.leitstellelive.alliances.AllianceService;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.buildings.BuildingService.MemberBuilding;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.chat.ChatService;
import de.leitstellelive.core.GameEvents.AaoChanged;
import de.leitstellelive.core.GameEvents.AaoShared;
import de.leitstellelive.core.GameEvents.SoundsChanged;
import de.leitstellelive.core.GameEvents.AllianceBuildingChanged;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.core.GameEvents.AllianceFundsChanged;
import de.leitstellelive.core.GameEvents.AllianceRequestsChanged;
import de.leitstellelive.core.GameEvents.BoardChanged;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.BuildingRemoved;
import de.leitstellelive.core.GameEvents.CampaignFinished;
import de.leitstellelive.core.GameEvents.CatalogChanged;
import de.leitstellelive.core.GameEvents.ChatMessageChanged;
import de.leitstellelive.core.GameEvents.ClinicChanged;
import de.leitstellelive.core.GameEvents.ConstructionFinished;
import de.leitstellelive.core.GameEvents.CourseFinished;
import de.leitstellelive.core.GameEvents.CreditsChanged;
import de.leitstellelive.core.GameEvents.CrewCallChanged;
import de.leitstellelive.core.GameEvents.DeckChanged;
import de.leitstellelive.core.GameEvents.DeckCommand;
import de.leitstellelive.core.GameEvents.DesignChanged;
import de.leitstellelive.core.GameEvents.EventProgressChanged;
import de.leitstellelive.core.GameEvents.InboxChanged;
import de.leitstellelive.core.GameEvents.MaintenanceChanged;
import de.leitstellelive.core.GameEvents.MembershipChanged;
import de.leitstellelive.core.GameEvents.MissionCreated;
import de.leitstellelive.core.GameEvents.MissionDeleted;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.MissionShared;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.MissionWithdrawn;
import de.leitstellelive.core.GameEvents.NoticeSent;
import de.leitstellelive.core.GameEvents.ProfileChanged;
import de.leitstellelive.core.GameEvents.RankReached;
import de.leitstellelive.core.GameEvents.FriendsChanged;
import de.leitstellelive.core.GameEvents.MedalsEarned;
import de.leitstellelive.core.GameEvents.QuestsChanged;
import de.leitstellelive.core.GameEvents.RadioMessageCreated;
import de.leitstellelive.core.GameEvents.RewardsChanged;
import de.leitstellelive.core.GameEvents.GlobalSchoolChanged;
import de.leitstellelive.core.GameEvents.SchoolsChanged;
import de.leitstellelive.core.GameEvents.SettingsChanged;
import de.leitstellelive.core.GameEvents.ContainersChanged;
import de.leitstellelive.core.GameEvents.NotesChanged;
import de.leitstellelive.core.GameEvents.MissionBoardChanged;
import de.leitstellelive.core.GameEvents.OwnListChanged;
import de.leitstellelive.core.GameEvents.PatrolsChanged;
import de.leitstellelive.core.GameEvents.TrafficChanged;
import de.leitstellelive.core.GameEvents.StagingAnnounced;
import de.leitstellelive.core.GameEvents.StagingChanged;
import de.leitstellelive.core.GameEvents.StateReset;
import de.leitstellelive.core.GameEvents.TicketChanged;
import de.leitstellelive.core.GameEvents.TreasuryChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.events.EventService;
import de.leitstellelive.missions.BoardDesk;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.missions.MissionView;
import de.leitstellelive.missions.CrewCalls;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.rewards.RewardService;
import de.leitstellelive.staff.GlobalSchools;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.system.AllianceMap;
import de.leitstellelive.admin.AdminAccess;
import de.leitstellelive.admin.Permission;
import de.leitstellelive.core.GameEvents.ApplicationChanged;
import de.leitstellelive.core.GameEvents.ApplicationReceived;
import de.leitstellelive.core.GameEvents.DeviceQuestionRequested;
import de.leitstellelive.core.GameEvents.DiscordLinkChanged;
import de.leitstellelive.core.GameEvents.ModerationWaiting;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.NoteService;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.DroppedContainers;
import de.leitstellelive.vehicles.PatrolRuns;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.Traffic;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.MimeTypeUtils;

/**
 * Übersetzt Ereignisse des Event-Busses nach dem Commit in WebSocket-Nachrichten. Gesendet wird immer der
 * vollständige aktuelle Datensatz mit Versionsnummer, damit der Client veraltete Nachrichten erkennt.
 * Beschreibung aller Nachrichten: docs/websocket.md.
 */
@Component
@ConditionalOnWebApplication
class LiveUpdates {

    private static final Logger LOG = LoggerFactory.getLogger(LiveUpdates.class);

    record Envelope(String type, Instant at, Object data) {
    }

    private final SimpMessagingTemplate messaging;
    private final SimpUserRegistry registry;
    private final ObjectMapper mapper;
    private final MissionService missions;
    private final BoardDesk desk;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final RadioService radio;
    private final CrewCalls crewCalls;
    private final UserService users;
    private final AaoService aao;
    private final AaoSharing aaoSharing;
    private final Memberships memberships;
    private final AllianceService alliances;
    private final TreasuryService treasury;
    private final ChatService chat;
    private final InboxService inbox;
    private final EventService gameEvents;
    private final TicketService tickets;
    private final AllianceMap allianceMap;
    private final RewardService rewards;
    private final GlobalSchools schools;
    private final StagingAreas staging;
    private final DroppedContainers containers;
    private final NoteService notes;
    private final PatrolRuns patrols;
    private final Traffic traffic;
    private final Set<Long> changedSchools = ConcurrentHashMap.newKeySet();
    /** Räume mit Bewegung seit der letzten Meldung und der letzte bekannte Raum jedes Fahrzeugs. */
    private final Set<Long> changedAreas = ConcurrentHashMap.newKeySet();
    private final Map<Long, Long> stagedVehicles = new ConcurrentHashMap<>();
    private final ModerationNews news;
    private final AdminAccess access;
    private final JdbcClient db;

    /** Lagetafeln mit Änderungen, die noch niemand erfahren hat. */
    private final Set<Long> boardChanges = ConcurrentHashMap.newKeySet();
    /** Globale Lagen mit Änderungen, die noch niemand erfahren hat. */
    private final Set<Long> globalChanges = ConcurrentHashMap.newKeySet();

    LiveUpdates(SimpMessagingTemplate messaging, MissionService missions, VehicleRepository vehicles,
                BuildingService buildings, RadioService radio, CrewCalls crewCalls, UserService users, AaoService aao, AaoSharing aaoSharing,
                Memberships memberships, AllianceService alliances, TreasuryService treasury, ChatService chat,
                InboxService inbox, SimpUserRegistry registry, ObjectMapper mapper, EventService gameEvents, TicketService tickets,
                AllianceMap allianceMap, RewardService rewards, GlobalSchools schools, StagingAreas staging, DroppedContainers containers, NoteService notes, PatrolRuns patrols, Traffic traffic, ModerationNews news, AdminAccess access, JdbcClient db, BoardDesk desk) {
        this.desk = desk;
        this.registry = registry;
        this.mapper = mapper;
        this.news = news;
        this.access = access;
        this.db = db;
        this.schools = schools;
        this.staging = staging;
        this.containers = containers;
        this.notes = notes;
        this.patrols = patrols;
        this.traffic = traffic;
        this.messaging = messaging;
        this.missions = missions;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.radio = radio;
        this.crewCalls = crewCalls;
        this.users = users;
        this.aao = aao;
        this.aaoSharing = aaoSharing;
        this.memberships = memberships;
        this.alliances = alliances;
        this.treasury = treasury;
        this.chat = chat;
        this.inbox = inbox;
        this.gameEvents = gameEvents;
        this.tickets = tickets;
        this.allianceMap = allianceMap;
        this.rewards = rewards;
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionCreated e) {
        sendMission(e.missionId(), "mission.created");
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(DeckChanged e) {
        send(e.userId(), "deck.changed", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(DeckCommand e) {
        send(e.userId(), "deck.command", Map.of("tab", e.tab(), "action", e.action(), "value", e.value() == null ? "" : e.value()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionShared e) {
        sendMission(e.missionId(), "mission.shared");
        // Von diesen Fahrzeugen wissen die anderen Mitglieder noch nichts.
        vehicles.ofMission(e.missionId()).forEach(v ->
                sendAll(vehicles.comradesAt(e.missionId(), v.userId()), "alliance.vehicle", allianceMap.slim(v)));
        boardChanges.add(e.missionId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionWithdrawn e) {
        sendAll(memberships.memberIds(e.allianceId()), "mission.withdrawn", Map.of("id", e.missionId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionUpdated e) {
        if (vehicles.isGlobal(e.missionId())) {
            // Eine globale Lage geht an alle, und dort bewegen sich viele zugleich.
            globalChanges.add(e.missionId());
        } else {
            sendMission(e.missionId(), "mission.updated");
        }
    }

    @Scheduled(fixedDelay = 1000, scheduler = WebSocketConfig.PULSE)
    void sendGlobals() {
        drain(globalChanges, id -> sendMission(id, "mission.updated"));
    }

    /** Eine gescheiterte Meldung hält die übrigen nicht auf. Lag es an der Datenbank, kommt sie beim nächsten Mal wieder dran. */
    private void drain(Set<Long> changes, LongConsumer send) {
        for (long id : List.copyOf(changes)) {
            changes.remove(id);
            try {
                send.accept(id);
            } catch (DataAccessException e) {
                changes.add(id);
                LOG.warn("Meldung zu {} verschiebt sich: {}", id, e.toString());
            } catch (RuntimeException e) {
                LOG.error("Meldung zu {} ist gescheitert", id, e);
            }
        }
    }

    /** Nur eine Kurzfassung. Wer die Tafel offen hat, lädt sie danach selbst, denn sie zeigt jedem seine eigenen Aufgaben. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionBoardChanged e) {
        boardChanges.add(e.missionId());
    }

    /** An einer großen Lage ändern viele zugleich etwas. Je Einsatz geht höchstens einmal je Sekunde eine Meldung hinaus. */
    @Scheduled(fixedDelay = 1000, scheduler = WebSocketConfig.PULSE)
    void sendBoards() {
        drain(boardChanges, id -> desk.summary(id).ifPresent(board -> desk.audience(id).ifPresent(to -> {
            if (to.global()) {
                sendGlobal("mission.board", board);
            } else {
                sendAll(to.allianceId() == null ? List.of(to.ownerId()) : memberships.memberIds(to.allianceId()), "mission.board", board);
            }
        })));
    }

    private void sendMission(long missionId, String type) {
        missions.view(missionId).ifPresent(m -> sendTo(m, type, m));
    }

    /** Freigegebene Einsätze und Großlagen gehen an den ganzen Verbund, globale an alle, sonst nur an den Besitzer. */
    private void sendTo(MissionView mission, String type, Object data) {
        if (mission.global()) {
            sendGlobal(type, data);
        } else {
            sendAll(mission.allianceId() == null ? List.of(mission.ownerId()) : memberships.memberIds(mission.allianceId()), type, data);
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionFinished e) {
        Set<Long> receivers = new HashSet<>(e.credits().keySet());
        if (e.global()) {
            // Wer etwas bekommt, erfährt es einzeln und überspringt die Meldung an alle.
            sendGlobal("mission.finished", Map.of("id", e.missionId(), "success", e.success(), "credits", 0,
                    "rewarded", e.credits().keySet()));
        } else {
            receivers.add(e.userId());
        }
        if (e.allianceId() != null) {
            receivers.addAll(memberships.memberIds(e.allianceId()));
        }
        receivers.forEach(id -> send(id, "mission.finished", Map.of("id", e.missionId(), "success", e.success(),
                "credits", e.credits().getOrDefault(id, 0L))));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(VehicleChanged e) {
        // Mit Route heißt das Ereignis vehicle.route, sonst vehicle.status. Der Inhalt ist gleich aufgebaut.
        vehicles.find(e.vehicleId()).ifPresent(v -> {
            send(e.userId(), v.route() == null ? "vehicle.status" : "vehicle.route", v);
            noteStaging(v);
            if (v.missionId() != null && vehicles.isGlobal(v.missionId())) {
                sendGlobal("alliance.vehicle", allianceMap.forEveryone(allianceMap.slim(v)));
                return;
            }
            List<Long> partners = v.missionId() == null ? List.of() : vehicles.comradesAt(v.missionId(), e.userId());
            if (!partners.isEmpty()) {
                sendAll(partners, "alliance.vehicle", allianceMap.slim(v));
            }
            Set<Long> others = new HashSet<>(allianceMap.watchers(e.userId()));
            partners.forEach(others::remove);
            if (!others.isEmpty()) {
                sendAll(others, "alliance.vehicle", allianceMap.onMap(allianceMap.slim(v)));
            }
        });
    }

    /** Nach einem Neustart steht noch jedes Fahrzeug in seinem Raum. */
    @EventListener(ApplicationReadyEvent.class)
    void rememberStaging() {
        vehicles.staged().forEach(stagedVehicles::putIfAbsent);
    }

    /** Merkt sich, in welchem Raum sich etwas getan hat, auch wenn das Fahrzeug ihn gerade verlässt. */
    private void noteStaging(Vehicle vehicle) {
        Long area = vehicle.stagingId();
        Long before = area == null ? stagedVehicles.remove(vehicle.id()) : stagedVehicles.put(vehicle.id(), area);
        if (area != null) {
            changedAreas.add(area);
        }
        if (before != null) {
            changedAreas.add(before);
        }
    }

    /** Beim Aufbruch bewegen sich viele zugleich. Es geht nur hinaus, dass sich etwas geändert hat, wer den Raum offen hat, lädt nach. */
    @Scheduled(fixedDelay = 1000, scheduler = WebSocketConfig.PULSE)
    void sendStaging() {
        drain(changedAreas, id -> staging.find(id).filter(a -> a.global() && a.open()).ifPresent(a -> sendGlobal("staging.vehicles", Map.of("id", id))));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(BuildingChanged e) {
        buildings.find(e.buildingId()).ifPresent(b -> {
            send(e.userId(), "building.updated", b);
            if (!b.unfinished()) {
                sendAll(allianceMap.watchers(e.userId()), "alliance.building", MemberBuilding.of(b));
            }
        });
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(BuildingRemoved e) {
        sendAll(allianceMap.watchers(e.userId()), "alliance.buildingRemoved", Map.of("id", e.buildingId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(AllianceBuildingChanged e) {
        buildings.find(e.buildingId()).ifPresent(b ->
                sendAll(memberships.memberIds(e.allianceId()), "building.updated", b));
    }

    /** Jedes Mitglied bekommt seine eigene Sicht, denn Bewerbungen sieht nur, wer sie bearbeiten darf. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(AllianceChanged e) {
        memberships.memberIds(e.allianceId()).forEach(id ->
                alliances.view(id).ifPresent(view -> send(id, "alliance.updated", view)));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(AllianceFundsChanged e) {
        sendAll(memberships.memberIds(e.allianceId()), "list.changed", Map.of("list", "funds"));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(TreasuryChanged e) {
        List<Long> members = memberships.memberIds(e.allianceId());
        treasury.balance(e.allianceId()).ifPresent(b -> sendAll(members, "alliance.treasury", b));
    }

    /** Nach Beitritt oder Austritt lädt der Client den ganzen Zustand neu. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(MembershipChanged e) {
        send(e.userId(), "alliance.membership", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(AllianceRequestsChanged e) {
        send(e.userId(), "alliance.requests", alliances.requestsOf(e.userId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ChatMessageChanged e) {
        chat.find(e.messageId()).filter(m -> m.allianceId() != null).ifPresent(m -> sendAll(m.recipientId() == null
                ? memberships.memberIds(m.allianceId()) : List.of(m.userId(), m.recipientId()), "chat.message", m));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(SchoolsChanged e) {
        sendAll(memberships.memberIds(e.allianceId()), "alliance.schools", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(StagingChanged e) {
        StagingAreas.Area area = staging.find(e.areaId()).orElse(null);
        // Ein noch geschlossener globaler Raum ohne Lage, etwa nach einer Absage, ist für die Spieler wieder weg.
        boolean gone = area == null || area.global() && !area.shown();
        String type = gone ? "staging.removed" : "staging.updated";
        Object data = gone ? Map.of("id", e.areaId()) : area;
        if (e.userId() != null) {
            send(e.userId(), type, data);
        } else {
            sendGlobal(type, data);
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(StagingAnnounced e) {
        staging.find(e.areaId()).ifPresent(area -> sendGlobal("staging.announced", area));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(TrafficChanged e) {
        sendGlobal("traffic.updated", traffic.current());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(PatrolsChanged e) {
        send(e.userId(), "patrols.updated", patrols.ofUser(e.userId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ClinicChanged e) {
        sendAll(e.allianceId() == null ? List.of(e.userId()) : memberships.memberIds(e.allianceId()), "clinic.changed",
                Map.of("id", e.buildingId(), "trips", e.trips()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(OwnListChanged e) {
        send(e.userId(), "list.changed", Map.of("list", e.list()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(NotesChanged e) {
        send(e.userId(), "notes.updated", Map.of("notes", notes.notes(e.userId()), "ignored", notes.ignored(e.userId())));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ContainersChanged e) {
        send(e.userId(), "containers.updated", containers.ofUser(e.userId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(GlobalSchoolChanged e) {
        changedSchools.add(e.schoolId());
    }

    /** Alle Lehrgänge einer Schule beginnen oft zur selben Zeit. Statt einer Nachricht je Lehrgang geht jede Schule einmal raus. */
    @Scheduled(fixedDelay = 500, scheduler = WebSocketConfig.PULSE)
    void sendSchools() {
        for (long id : List.copyOf(changedSchools)) {
            changedSchools.remove(id);
            try {
                schools.find(id).filter(GlobalSchools::visible).ifPresentOrElse(s -> sendGlobal("globalSchool.updated", s),
                        () -> sendGlobal("globalSchool.removed", Map.of("id", id)));
            } catch (DataAccessException e) {
                changedSchools.add(id);
                throw e;
            }
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CourseFinished e) {
        Map<String, Object> data = new HashMap<>(Map.of("id", e.courseId(), "training", e.training(), "participants", e.participants()));
        if (e.followUp() != null) {
            data.put("followUp", e.followUp());
        }
        if (e.problem() != null) {
            data.put("problem", e.problem());
        }
        send(e.userId(), "course.finished", data);
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ConstructionFinished e) {
        Map<String, Object> data = new HashMap<>(Map.of("buildingId", e.buildingId(), "building", e.building()));
        if (e.work() != null) {
            data.put("work", e.work());
        }
        send(e.userId(), "construction.finished", data);
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CampaignFinished e) {
        send(e.userId(), "campaign.finished", Map.of("buildingId", e.buildingId(), "building", e.building(),
                "joined", e.joined(), "noSpace", e.noSpace()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(AaoChanged e) {
        if (registry.getUser(Long.toString(e.userId())) != null) {
            send(e.userId(), "aao.updated", aao.ofUser(e.userId()));
        }
    }

    /** Ob er folgt, steht bei jedem anders in der Liste. Wer sie offen hat, lädt sie selbst neu. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(AaoShared e) {
        sendAll(aaoSharing.audience(e.userId()), "aao.shared", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CrewCallChanged e) {
        crewCalls.find(e.callId()).ifPresent(c -> send(e.userId(), "crew.call", c));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(RadioMessageCreated e) {
        radio.find(e.messageId()).ifPresent(m -> {
            send(e.userId(), "radio.message", m);
            sendAll(radio.comradeListeners(e.userId()), "alliance.radio", m);
        });
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CreditsChanged e) {
        send(e.userId(), "credits.changed", Map.of("transactionId", e.transactionId(), "credits", e.balance(),
                "rankPoints", e.rankPoints(), "amount", e.amount(), "reason", e.reason()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(RankReached e) {
        send(e.userId(), "rank.reached", Map.of("rankId", e.rankId(), "reward", e.reward()));
        // Der Verbund sieht den neuen Rang in seiner Mitgliederliste.
        memberships.of(e.userId()).ifPresent(m -> on(new AllianceChanged(m.allianceId())));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(SettingsChanged e) {
        send(e.userId(), "me.updated", users.profile(e.userId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ProfileChanged e) {
        send(e.userId(), "me.updated", users.profile(e.userId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MaintenanceChanged e) {
        messaging.convertAndSend("/topic/global",
                new Envelope("maintenance", Sql.now(), Map.of("enabled", e.enabled())));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CatalogChanged e) {
        messaging.convertAndSend("/topic/global", new Envelope("catalog.changed", Sql.now(), Map.of()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(StateReset e) {
        send(e.userId(), "state.reset", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionDeleted e) {
        if (e.userIds() == null) {
            sendGlobal("mission.deleted", Map.of("id", e.missionId()));
        } else {
            sendAll(e.userIds(), "mission.deleted", Map.of("id", e.missionId()));
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(NoticeSent e) {
        send(e.userId(), "admin.notice", Map.of("text", e.text()));
    }

    /** Auch wer aus dem Team gerade spielt, soll es mitbekommen. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(ModerationWaiting e) {
        news.find(e.newsId()).forEach(item -> db.sql("SELECT id, role FROM users WHERE role <> 'PLAYER'")
                .query((rs, i) -> Map.entry(rs.getLong("id"), Role.valueOf(rs.getString("role")))).list().stream()
                .filter(u -> access.handles(u.getValue(), item.kind()) && ModerationNews.concerns(item, u.getKey(), u.getValue()))
                .forEach(u -> send(u.getKey(), "moderation.waiting", Map.of("text", item.text()))));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ApplicationReceived e) {
        db.sql("SELECT u.name || ' als ' || a.post FROM team_applications a JOIN users u ON u.id = a.user_id WHERE a.id = :id").param("id", e.applicationId())
                .query(String.class).optional().ifPresent(text -> db.sql("SELECT id, role FROM users WHERE role <> 'PLAYER'")
                        .query((rs, i) -> Map.entry(rs.getLong("id"), Role.valueOf(rs.getString("role")))).list().stream()
                        .filter(u -> access.may(u.getValue(), Permission.APPLICATIONS_DECIDE))
                        .forEach(u -> send(u.getKey(), "moderation.waiting", Map.of("text", "Neue Bewerbung von " + text))));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(ApplicationChanged e) {
        send(e.userId(), "application.changed", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(InboxChanged e) {
        send(e.userId(), "inbox.updated", Map.of("unread", inbox.unread(e.userId())));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(SoundsChanged e) {
        sendAll(e.userIds(), "sounds.changed", Map.of());
    }

    /** Die Clients laden die Gestaltung selbst neu, sie kann groß sein. Nach einer Meldung an alle warten sie verschieden lange. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(DesignChanged e) {
        if (e.userId() == null) {
            sendGlobal("graphics.changed", Map.of("everyone", true));
            return;
        }
        Set<Long> viewers = new HashSet<>(memberships.of(e.userId()).map(m -> memberships.memberIds(m.allianceId())).orElse(List.of()));
        viewers.add(e.userId());
        sendAll(viewers, "graphics.changed", Map.of("everyone", false));
    }

    /** Der Inhalt hängt vom Spieler ab, jeder Client lädt ihn deshalb selbst. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(WorldChanged e) {
        messaging.convertAndSend("/topic/global", new Envelope("world.changed", Sql.now(), Map.of()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(DeviceQuestionRequested e) {
        send(e.userId(), "device.question", Map.of());
    }

    /** Das Verknüpfen kann auf Discord geschehen, während das Spiel offen ist. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(DiscordLinkChanged e) {
        send(e.userId(), "world.changed", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(EventProgressChanged e) {
        send(e.userId(), "events.updated", gameEvents.of(e.userId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(RewardsChanged e) {
        send(e.userId(), "rewards.updated", rewards.of(e.userId()));
    }

    /** Jeder Client lädt seine Missionen selbst, sie entstehen erst beim Ansehen. */
    /** Den Inhalt holt sich jeder selbst, denn die eigenen Antworten stehen darin. */
    @TransactionalEventListener(fallbackExecution = true)
    void on(BoardChanged e) {
        sendAll(memberships.memberIds(e.allianceId()), "board.changed", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(FriendsChanged e) {
        send(e.userId(), "friends.changed", e.request() == null ? Map.of() : Map.of("request", e.request()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MedalsEarned e) {
        send(e.userId(), "medals.earned", Map.of("names", e.names(), "credits", e.credits()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(QuestsChanged e) {
        send(e.userId(), "quests.changed", Map.of());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(TicketChanged e) {
        send(e.userId(), "ticket.updated", Map.of("id", e.ticketId(), "unread", tickets.unread(e.userId())));
    }

    /** An alle, die gerade im Spiel sind. */
    private void sendGlobal(String type, Object data) {
        messaging.convertAndSend("/topic/global", new Envelope(type, Sql.now(), data));
    }

    /** Alle bekommen dieselben Bytes. Je Empfänger neu geschrieben, füllten viele Fahrten zugleich den ganzen Speicher. */
    private void sendAll(Collection<Long> userIds, String type, Object data) {
        List<String> online = userIds.stream().map(id -> Long.toString(id)).filter(id -> registry.getUser(id) != null).toList();
        if (online.isEmpty()) {
            return;
        }
        byte[] text;
        try {
            text = mapper.writeValueAsBytes(new Envelope(type, Sql.now(), data));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        for (String id : online) {
            SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
            headers.setContentType(MimeTypeUtils.APPLICATION_JSON);
            headers.setLeaveMutable(true);
            messaging.send("/user/" + id + "/queue/state", MessageBuilder.createMessage(text, headers.getMessageHeaders()));
        }
    }

    private void send(long userId, String type, Object data) {
        sendAll(List.of(userId), type, data);
    }
}
