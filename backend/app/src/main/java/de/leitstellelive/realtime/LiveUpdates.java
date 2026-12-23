package de.leitstellelive.realtime;

import de.leitstellelive.aao.AaoService;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.GameEvents.AaoChanged;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.CourseFinished;
import de.leitstellelive.core.GameEvents.CreditsChanged;
import de.leitstellelive.core.GameEvents.MaintenanceChanged;
import de.leitstellelive.core.GameEvents.MissionCreated;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.ProfileChanged;
import de.leitstellelive.core.GameEvents.RadioMessageCreated;
import de.leitstellelive.core.GameEvents.SettingsChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Übersetzt Ereignisse des Event-Busses nach dem Commit in WebSocket-Nachrichten. Gesendet wird immer der
 * vollständige aktuelle Datensatz mit Versionsnummer, damit der Client veraltete Nachrichten erkennt.
 * Beschreibung aller Nachrichten: docs/websocket.md.
 */
@Component
@ConditionalOnWebApplication
class LiveUpdates {

    record Envelope(String type, Instant at, Object data) {
    }

    private final SimpMessagingTemplate messaging;
    private final MissionService missions;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final RadioService radio;
    private final UserService users;
    private final AaoService aao;

    LiveUpdates(SimpMessagingTemplate messaging, MissionService missions, VehicleRepository vehicles,
                BuildingService buildings, RadioService radio, UserService users, AaoService aao) {
        this.messaging = messaging;
        this.missions = missions;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.radio = radio;
        this.users = users;
        this.aao = aao;
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionCreated e) {
        missions.view(e.missionId()).ifPresent(m -> send(e.userId(), "mission.created", m));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionUpdated e) {
        missions.view(e.missionId()).ifPresent(m -> send(e.userId(), "mission.updated", m));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(MissionFinished e) {
        send(e.userId(), "mission.finished",
                Map.of("id", e.missionId(), "success", e.success(), "credits", e.credits()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(VehicleChanged e) {
        // Mit Route heißt das Ereignis vehicle.route, sonst vehicle.status. Der Inhalt ist gleich aufgebaut.
        vehicles.find(e.vehicleId()).ifPresent(v ->
                send(e.userId(), v.route() == null ? "vehicle.status" : "vehicle.route", v));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(BuildingChanged e) {
        buildings.find(e.buildingId()).ifPresent(b -> send(e.userId(), "building.updated", b));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CourseFinished e) {
        send(e.userId(), "course.finished", Map.of("id", e.courseId(), "training", e.training(),
                "participants", e.participants()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(AaoChanged e) {
        send(e.userId(), "aao.updated", aao.ofUser(e.userId()));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(RadioMessageCreated e) {
        radio.find(e.messageId()).ifPresent(m -> send(e.userId(), "radio.message", m));
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(CreditsChanged e) {
        send(e.userId(), "credits.changed", Map.of("transactionId", e.transactionId(), "credits", e.balance(),
                "amount", e.amount(), "reason", e.reason()));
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

    private void send(long userId, String type, Object data) {
        messaging.convertAndSendToUser(Long.toString(userId), "/queue/state", new Envelope(type, Sql.now(), data));
    }
}
