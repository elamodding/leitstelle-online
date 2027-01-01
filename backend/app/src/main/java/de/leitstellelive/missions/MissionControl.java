package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionDeleted;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Eingriffe des Teams in laufende Einsätze und Fahrzeuge. Rechte und Audit-Log übernimmt der Aufrufer im Paket
 * {@code admin}. Es gelten dieselben Sperren wie im normalen Ablauf.
 */
@Service
public class MissionControl {

    /**
     * Was das Team zusätzlich zur Ansicht des Spielers braucht.
     *
     * @param disguised vom Team erzeugt, ohne dass Spieler es sehen
     */
    public record Detail(MissionView mission, boolean disguised, JsonNode requirements, String escalatesTo, List<Vehicle> vehicles) {
    }

    /** @param department nur bei Patienten, ebenso {@code child} */
    public record NewPersons(Kind kind, int count, String department, boolean child, boolean needsDoctor, boolean needsTransport) {
    }

    private static final int TREATMENT_MS = 60_000;

    private final MissionService service;
    private final MissionRepository missions;
    private final PersonRepository persons;
    private final PersonCare care;
    private final EmergencyCalls calls;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final BuildingService buildings;
    private final PersonnelService personnel;
    private final Memberships memberships;
    private final RadioService radio;
    private final GameSettings settings;
    private final Catalog catalog;
    private final Json json;
    private final ApplicationEventPublisher events;

    private final Restocking restocking;

    MissionControl(MissionService service, MissionRepository missions, PersonRepository persons, PersonCare care, EmergencyCalls calls,
                   VehicleRepository vehicles, VehicleService vehicleService, BuildingService buildings,
                   PersonnelService personnel, Memberships memberships, RadioService radio, GameSettings settings,
                   Catalog catalog, Json json, ApplicationEventPublisher events, Restocking restocking) {
        this.restocking = restocking;
        this.service = service;
        this.missions = missions;
        this.persons = persons;
        this.care = care;
        this.calls = calls;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.buildings = buildings;
        this.personnel = personnel;
        this.memberships = memberships;
        this.radio = radio;
        this.settings = settings;
        this.catalog = catalog;
        this.json = json;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public Detail detail(long missionId) {
        Mission mission = missions.find(missionId).orElseThrow(MissionControl::missing);
        return new Detail(service.fullView(missionId).orElseThrow(MissionControl::missing), missions.isDisguised(missionId), mission.requirements(),
                mission.escalatesTo(), vehicles.ofMission(missionId));
    }

    @Transactional
    public void setRequirements(long missionId, JsonNode requirements) {
        Mission mission = lock(missionId);
        for (JsonNode r : requirements) {
            if ("vehicle".equals(r.path("type").asText())
                    && catalog.roles().stream().noneMatch(x -> x.key().equals(r.path("role").asText()))) {
                throw ApiException.badRequest("Unbekannte Fahrzeugfunktion: " + r.path("role").asText());
            }
        }
        calls.reveal(mission, Sql.now());
        missions.setRequirements(missionId, json.write(requirements));
        changed(missionId, "Die Leitstelle meldet geänderte Anforderungen.");
    }

    @Transactional
    public void addPersons(long missionId, NewPersons add) {
        missions.find(missionId).filter(m -> !m.major()).ifPresent(m -> memberships.hold(m.userId()));
        Mission mission = lock(missionId);
        boolean patients = add.kind() == Kind.PATIENT;
        boolean transport = !patients || add.needsTransport();
        if (mission.global() && transport) {
            throw ApiException.badRequest(patients ? "In einer globalen Großschadenslage werden Patienten vor Ort versorgt. Wähle sie ohne Transport."
                    : "In einer globalen Großschadenslage gibt es keine Gefangenen.");
        }
        var places = mission.global() ? List.<BuildingService.Building>of() : mission.major() ? buildings.ofAlliance(mission.allianceId())
                : buildings.usableBy(mission.userId());
        if (transport && places.stream().noneMatch(b -> (patients ? b.beds() : b.cells()) > 0)) {
            throw ApiException.conflict(patients ? "Der Empfänger hat kein Krankenhaus für den Transport."
                    : "Der Empfänger hat keine Zellen.");
        }
        calls.reveal(mission, Sql.now());
        for (int i = 0; i < add.count(); i++) {
            if (patients) {
                care.addPatient(mission.userId(), missionId, "", mission.keyword() + ' ' + mission.description(),
                        add.department() == null ? List.of() : List.of(add.department()), add.child(), null, false, add.needsDoctor(), transport, "RTW",
                        TREATMENT_MS, true);
            } else {
                persons.insert(mission.userId(), missionId, Kind.PRISONER, settings.randomName(), null, false, true, "FUSTW",
                        TREATMENT_MS, null, 3, null);
            }
        }
        changed(missionId, patients ? "Weitere Verletzte gemeldet: " + add.count() + "."
                : "Weitere Festgenommene gemeldet: " + add.count() + ".");
    }

    private void changed(long missionId, String report) {
        Instant now = Sql.now();
        missions.addReport(missionId, null, report, now);
        service.evaluate(missionId, now);
    }

    /** @param reward mit voller Vergütung wie nach regulärer Abarbeitung */
    @Transactional
    public void finish(long missionId, boolean reward) {
        Mission mission = lock(missionId);
        if (reward) {
            care.dismissAll(missionId);
            service.complete(mission, Sql.now());
        } else {
            service.abort(mission, Sql.now());
        }
    }

    /** Wie {@link #finish}, ein inzwischen beendeter Einsatz bleibt, wie er ist. */
    @Transactional
    public void finishIfOpen(long missionId, boolean reward) {
        if (missions.lock(missionId).filter(m -> m.state() == State.OPEN).isPresent()) {
            finish(missionId, reward);
        }
    }

    /** Entfernt den Einsatz spurlos. Mit laufenden Transporten geht das nicht, sie gehören noch dazu. */
    @Transactional
    public void delete(long missionId) {
        Mission mission = missions.lock(missionId).orElseThrow(MissionControl::missing);
        if (persons.ofMission(missionId).stream().anyMatch(p -> p.state() == PersonRepository.State.TRANSPORT
                || p.state() == PersonRepository.State.HANDOVER)) {
            throw ApiException.conflict("Es laufen noch Transporte. Beende den Einsatz stattdessen.");
        }
        Set<Long> viewers = new HashSet<>(Set.of(mission.userId()));
        if (mission.allianceId() != null) {
            viewers.addAll(memberships.memberIds(mission.allianceId()));
        }
        if (mission.state() == State.OPEN) {
            care.dismissAll(missionId);
            service.release(missionId, Sql.now(), v -> true);
        }
        missions.delete(missionId);
        events.publishEvent(new MissionDeleted(mission.global() ? null : viewers, missionId));
    }

    /** Lässt ein Fahrzeug über die Straße einrücken. Eine Person an Bord wird dabei übergeben. */
    @Transactional
    public void recall(long vehicleId) {
        Detached detached = detach(vehicleId);
        Vehicle vehicle = detached.vehicle;
        if (vehicle.missionId() == null && !isTransporting(vehicle) && vehicle.stagingId() == null) {
            throw ApiException.conflict("Das Fahrzeug ist auf der Wache oder schon auf dem Rückweg.");
        }
        service.dropNext(vehicle);
        // Das Team holt es zur Wache, nicht nur in den Bereitstellungsraum.
        if (vehicle.stagingId() != null) {
            vehicles.setStaging(vehicleId, null);
        }
        vehicleService.release(vehicles.find(vehicleId).orElseThrow(), Sql.now());
        reevaluate(detached);
    }

    /** Stellt ein hängendes Fahrzeug sofort einsatzbereit auf seine Wache. */
    @Transactional
    public void reset(long vehicleId) {
        // Auf der Schulfahrt gilt wie beim Ende des Lehrgangs: erst die Wache, dann das Fahrzeug.
        vehicles.find(vehicleId).filter(Vehicle::schoolTrip).ifPresent(v ->
                Stream.of(v.buildingId(), v.movingTo()).filter(Objects::nonNull).sorted().forEach(buildings::lock));
        Detached detached = detach(vehicleId);
        Vehicle vehicle = detached.vehicle;
        service.dropNext(vehicle);
        if (vehicle.schoolTrip()) {
            personnel.backFromSchool(vehicleId);
        } else if (!vehicle.atStation()) {
            LatLon home = buildings.find(vehicle.buildingId()).orElseThrow().position();
            vehicles.setStaging(vehicleId, null);
            vehicles.update(vehicles.find(vehicleId).orElseThrow(), 2, null, home, null, null, null);
        }
        vehicles.setUnavailable(vehicleId, null);
        restocking.clear(vehicleId);
        personnel.refresh(vehicleId);
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        reevaluate(detached);
    }

    private void reevaluate(Detached before) {
        if (before.vehicle.missionId() != null) {
            service.evaluate(before.vehicle.missionId(), Sql.now());
        } else if (before.passenger != null) {
            missions.touch(before.passenger.missionId());
            events.publishEvent(new MissionUpdated(before.passenger.userId(), before.passenger.missionId()));
        }
    }

    private static boolean isTransporting(Vehicle vehicle) {
        return vehicle.status() == 7 || vehicle.status() == 8;
    }

    /** @param passenger eine der Personen, die das Fahrzeug gerade transportiert hat, sonst {@code null} */
    private record Detached(Vehicle vehicle, Person passenger) {
    }

    /** Sperrt Einsatz und Fahrzeug und löst es von Einsatz und Person. Den neuen Zustand setzt der Aufrufer. */
    private Detached detach(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        Optional<Person> passenger = passenger(vehicleId);
        Long missionId = known.missionId() != null ? known.missionId()
                : passenger.map(Person::missionId).orElse(null);
        if (missionId != null) {
            missions.lock(missionId);
        }
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (!Objects.equals(vehicle.missionId(), known.missionId())
                || !Objects.equals(passenger(vehicleId).map(Person::id), passenger.map(Person::id))) {
            throw ApiException.conflict("Das Fahrzeug hat gerade seinen Zustand geändert. Bitte noch einmal.");
        }
        radio.markHandled(vehicleId);
        if (vehicle.missionId() != null) {
            missions.setVehicleState(vehicle.missionId(), vehicleId, "RELEASED");
        }
        Stream.of(PersonRepository.State.TRANSPORT, PersonRepository.State.HANDOVER)
                .flatMap(state -> persons.allOfVehicle(vehicleId, state).stream()).forEach(p -> {
            persons.leaveVehicle(p.id(), PersonRepository.State.DONE);
            buildings.find(p.buildingId()).ifPresent(buildings::changed);
        });
        return new Detached(vehicle, passenger.orElse(null));
    }

    private Optional<Person> passenger(long vehicleId) {
        return persons.ofVehicle(vehicleId, PersonRepository.State.TRANSPORT)
                .or(() -> persons.ofVehicle(vehicleId, PersonRepository.State.HANDOVER));
    }

    private Mission lock(long missionId) {
        return missions.lock(missionId).filter(m -> m.state() == State.OPEN).orElseThrow(MissionControl::missing);
    }

    private static ApiException missing() {
        return ApiException.notFound("Diesen Einsatz gibt es nicht mehr.");
    }
}
