package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ContainersChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.staff.VolunteerCrews;
import de.leitstellelive.vehicles.DroppedContainers;
import de.leitstellelive.vehicles.DroppedContainers.Dropped;
import de.leitstellelive.vehicles.EquipmentService;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.Turnout;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Abrollbehälter an der Einsatzstelle absetzen und wieder abholen. Abgesetzt zählen sie dort weiter mit, das Fahrzeug ist frei.
 * Auch nach dem Einsatz bleiben sie stehen, bis der Spieler ein Fahrzeug schickt.
 */
@Service
public class ContainerService {

    private static final Logger log = LoggerFactory.getLogger(ContainerService.class);

    private final DroppedContainers containers;
    private final EquipmentService equipment;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final BuildingService buildings;
    private final MissionRepository missions;
    private final MissionService service;
    private final Catalog catalog;
    private final Journeys journeys;
    private final Turnout turnout;
    private final VolunteerCrews crews;
    private final RadioService radio;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    ContainerService(DroppedContainers containers, EquipmentService equipment, VehicleRepository vehicles, VehicleService vehicleService,
                     BuildingService buildings, MissionRepository missions, MissionService service, Catalog catalog, Journeys journeys,
                     Turnout turnout, VolunteerCrews crews, RadioService radio, GameSettings settings, JobService jobs,
                     ApplicationEventPublisher events, TransactionTemplate tx) {
        this.containers = containers;
        this.equipment = equipment;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.buildings = buildings;
        this.missions = missions;
        this.service = service;
        this.catalog = catalog;
        this.journeys = journeys;
        this.turnout = turnout;
        this.crews = crews;
        this.radio = radio;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /**
     * Setzt den Abrollbehälter am Einsatzort ab, das Fahrzeug fährt heim und ist frei.
     *
     * @param next Abrollbehälter auf der Wache, mit dem es gleich zurückkommt, sonst {@code null}
     */
    @Transactional
    public void drop(long userId, long vehicleId, Long next) {
        Vehicle known = own(userId, vehicleId);
        if (!known.atScene()) {
            throw ApiException.conflict("Absetzen geht nur an der Einsatzstelle.");
        }
        Mission mission = missions.lock(known.missionId()).filter(m -> m.state() == State.OPEN)
                .orElseThrow(() -> ApiException.conflict("Dieser Einsatz ist bereits beendet."));
        buildings.lock(known.buildingId());
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (!vehicle.atScene() || vehicle.missionId() != mission.id()) {
            throw ApiException.conflict("Absetzen geht nur an der Einsatzstelle.");
        }
        if (vehicle.route() != null) {
            throw ApiException.conflict("Während der Verfolgung lässt sich nichts absetzen.");
        }
        equipment.drop(vehicle, mission.id(), mission.address());
        if (next != null) {
            equipment.requireStored(vehicle, next);
            // Der nächste Behälter steht auf der Wache, nicht im Bereitstellungsraum.
            vehicles.setStaging(vehicleId, null);
        }
        Instant now = Sql.now();
        missions.setVehicleState(mission.id(), vehicleId, "RELEASED");
        vehicleService.release(vehicles.find(vehicleId).orElseThrow(), now);
        if (next != null) {
            service.dropNext(vehicle);
            containers.setErrand(vehicleId, next, mission.id());
        }
        radio.send(userId, vehicleId, mission.id(), 1, radio.line("texts.radio.finished"));
        events.publishEvent(new ContainersChanged(userId));
        service.evaluate(mission.id(), now);
    }

    private Vehicle own(long userId, long vehicleId) {
        return vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
    }

    /** Das Fahrzeug ist wieder auf der Wache. Sollte es den nächsten Behälter bringen, verlädt es ihn und rückt damit aus. */
    void continueErrand(long vehicleId) {
        DroppedContainers.Errand errand = containers.takeErrand(vehicleId).orElse(null);
        Vehicle vehicle = vehicles.find(vehicleId).orElse(null);
        if (errand == null || vehicle == null) {
            return;
        }
        try {
            equipment.load(vehicle.userId(), errand.equipmentId(), vehicleId);
            service.alarm(vehicle.userId(), errand.missionId(), Set.of(vehicleId), MissionService.Busy.REJECT);
        } catch (ApiException e) {
            // Einsatz inzwischen beendet oder der Behälter anders vergeben: Das Fahrzeug bleibt auf der Wache.
            log.debug("Behälter {} kommt nicht zu Einsatz {}: {}", errand.equipmentId(), errand.missionId(), e.getMessage());
        }
    }

    /**
     * Schickt ein freies Fahrzeug, um einen abgesetzten Behälter abzuholen und auf seine Wache zu bringen.
     *
     * @return false, wenn für die Fahrt zu wenige Freiwillige kamen
     */
    public boolean fetch(long userId, long containerId, long vehicleId) {
        Dropped container = own(containers.find(containerId), userId);
        Vehicle vehicle = own(userId, vehicleId);
        requireSuitable(container, vehicle);
        LatLon start = vehicle.positionAt(Sql.now());
        Route route = journeys.route(userId, catalog.vehicleType(vehicle.typeId()), start, container.position(), false)
                .orElseThrow(() -> ApiException.conflict("Dorthin führt keine Straße."));
        if (vehicle.atStation()) {
            turnout.prepare(List.of(vehicle));
        }
        return Boolean.TRUE.equals(tx.execute(status -> {
            buildings.lock(vehicle.buildingId());
            boolean volunteers = !crews.volunteers(List.of(vehicle.buildingId())).isEmpty();
            Vehicle current = vehicles.lock(vehicleId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
            requireSuitable(own(containers.find(containerId), userId), current);
            boolean drawn = volunteers && current.atStation();
            if (current.status() != vehicle.status() || current.status() == 2 && !current.position().equals(vehicle.position())
                    || current.crew() == 0 && !drawn) {
                throw ApiException.conflict("Dieses Fahrzeug ist gerade nicht frei.");
            }
            Instant now = Sql.now();
            Turnout.Delay delay = turnout.roll(List.of(current), now).get(vehicleId);
            Instant depart = delay == null ? now : now.plus(delay.untilDeparture());
            vehicles.update(current, 1, null, start, route, depart, depart.plusMillis(route.timeMs()));
            if (drawn) {
                turnout.attend(current.buildingId(), now, delay, crews.draw(current.buildingId(), vehicles.findAll(List.of(vehicleId)),
                        delay != null && delay.kind() == Turnout.Kind.DUTY));
                Vehicle manned = vehicles.find(vehicleId).orElseThrow();
                if (!service.canLeave(manned)) {
                    service.standDown(manned, now);
                    return false;
                }
            }
            containers.setFetcher(containerId, vehicleId);
            jobs.schedule(VehicleService.ARRIVE_JOB, vehicleId, depart.plusMillis(route.timeMs()));
            events.publishEvent(new VehicleChanged(userId, vehicleId));
            events.publishEvent(new ContainersChanged(userId));
            return true;
        }));
    }

    private static Dropped own(Optional<Dropped> container, long userId) {
        return container.filter(c -> c.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Dieser Abrollbehälter steht nicht mehr an einer Einsatzstelle."));
    }

    private void requireSuitable(Dropped container, Vehicle vehicle) {
        if (container.fetchedBy() != null) {
            throw ApiException.conflict("Diesen Abrollbehälter holt schon ein Fahrzeug ab.");
        }
        if (vehicle.buildingId() != container.buildingId()) {
            throw ApiException.conflict("Abholen kann ihn nur ein Fahrzeug der Wache, zu der er gehört.");
        }
        if (!vehicle.isAvailable() || !vehicle.nextMissionIds().isEmpty() || containers.fetchedBy(vehicle.id()).isPresent()) {
            throw ApiException.conflict("Dieses Fahrzeug ist gerade nicht frei.");
        }
        equipment.requireCarrier(container.typeId(), vehicle);
    }

    /** Das Fahrzeug steht beim Behälter: aufziehen und heimfahren. @return false, wenn es zu keinem unterwegs war */
    boolean arrive(Vehicle known) {
        if (containers.fetchedBy(known.id()).isEmpty()) {
            return false;
        }
        return Boolean.TRUE.equals(tx.execute(status -> {
            // Die Reihenfolge der Sperren ist dieselbe wie beim Alarmieren.
            Long missionId = containers.fetchedBy(known.id()).map(Dropped::missionId).orElse(null);
            Optional<Mission> mission = missionId == null ? Optional.empty() : missions.lock(missionId);
            buildings.lock(known.buildingId());
            Vehicle vehicle = vehicles.lock(known.id()).orElseThrow();
            Dropped container = containers.fetchedBy(known.id()).orElse(null);
            Instant now = Sql.now();
            if (container == null || vehicle.status() != 1 || vehicle.arriveAt() == null || vehicle.arriveAt().isAfter(now)) {
                // Inzwischen alarmiert oder umgekehrt, der Behälter bleibt stehen.
                return true;
            }
            equipment.pickUp(container.id(), vehicle);
            vehicles.update(vehicle, 1, null, vehicle.positionAt(vehicle.arriveAt()), null, null, null);
            jobs.schedule(VehicleService.RETURN_JOB, vehicle.id(), now.plusSeconds(settings.getLong("turnout.containerSeconds")));
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
            events.publishEvent(new ContainersChanged(vehicle.userId()));
            mission.filter(m -> m.state() == State.OPEN).ifPresent(m -> service.evaluate(m.id(), now));
            return true;
        }));
    }

    /** Fahrzeuge, die den Behälter holen können, mit Fahrzeit in Sekunden. */
    public Map<Long, Long> fetchers(long userId, long containerId) {
        Dropped container = own(containers.find(containerId), userId);
        Instant now = Sql.now();
        List<Vehicle> free = vehicles.ofBuilding(container.buildingId()).stream().filter(v -> isSuitable(container, v)).toList();
        List<Journeys.TravelTime> times = journeys.times(userId, free.stream().map(v -> new Journeys.Start(catalog.vehicleType(v.typeId()),
                v.positionAt(now))).toList(), container.position(), false);
        Map<Long, Long> result = new java.util.LinkedHashMap<>();
        for (int i = 0; i < free.size(); i++) {
            if (times.get(i) != null) {
                result.put(free.get(i).id(), times.get(i).seconds());
            }
        }
        return result;
    }

    private boolean isSuitable(Dropped container, Vehicle vehicle) {
        try {
            requireSuitable(container, vehicle);
            return true;
        } catch (ApiException e) {
            return false;
        }
    }
}
