package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionCreated;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.VehicleArrived;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.RequirementRule.Unit;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Ablauf eines Einsatzes: Entstehung, Alarmierung, Ankunft, Abarbeitung, Abschluss. */
@Service
public class MissionService {

    static final String FINISH_JOB = "mission.finish";
    static final String EXPIRE_JOB = "mission.expire";
    private static final int MAX_VEHICLES_PER_ALARM = 50;

    /** Ergebnis einer Alarmierung. Nicht mehr verfügbare Fahrzeuge werden gemeldet, der Rest rückt aus. */
    public record AlarmResult(List<Long> alarmed, List<Long> rejected) {
    }

    public record TravelTime(long vehicleId, long seconds, long meters) {
    }

    private record Trip(Vehicle vehicle, LatLon start, Route route) {
    }

    private final MissionRepository missions;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final RequirementRules rules;
    private final Catalog catalog;
    private final RoutingClient routing;
    private final EconomyService economy;
    private final RadioService radio;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public MissionService(MissionRepository missions, VehicleRepository vehicles, VehicleService vehicleService,
                          RequirementRules rules, Catalog catalog, RoutingClient routing, EconomyService economy,
                          RadioService radio, GameSettings settings, JobService jobs,
                          ApplicationEventPublisher events, TransactionTemplate tx) {
        this.missions = missions;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.rules = rules;
        this.catalog = catalog;
        this.routing = routing;
        this.economy = economy;
        this.radio = radio;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    @Transactional
    public long create(long userId, MissionTemplate template, LatLon position, String address) {
        Instant now = Sql.now();
        long credits = Math.round(template.credits() * settings.getDouble("economy.missionCreditsFactor"));
        long id = missions.insert(userId, template, credits, position, address, now);
        jobs.schedule(EXPIRE_JOB, id, now.plus(Duration.ofHours(settings.getLong("missions.expireHours"))));
        events.publishEvent(new MissionCreated(userId, id));
        return id;
    }

    /**
     * Alarmiert eigene Fahrzeuge. Die Routen entstehen vor der Transaktion. Beim Speichern entscheidet die
     * Versionsnummer jedes Fahrzeugs, ob es noch verfügbar ist.
     */
    public AlarmResult alarm(long userId, long missionId, Set<Long> vehicleIds) {
        if (vehicleIds.isEmpty() || vehicleIds.size() > MAX_VEHICLES_PER_ALARM) {
            throw ApiException.badRequest("Bitte wähle zwischen 1 und " + MAX_VEHICLES_PER_ALARM + " Fahrzeuge aus.");
        }
        Mission mission = requireOpen(missions.find(missionId), userId);
        List<Vehicle> selected = vehicles.findAll(vehicleIds);
        if (selected.size() != vehicleIds.size() || selected.stream().anyMatch(v -> v.userId() != userId)) {
            throw ApiException.notFound("Mindestens ein Fahrzeug wurde nicht gefunden.");
        }

        double emergencyFactor = settings.getDouble("routing.emergencyFactor");
        Instant now = Sql.now();
        List<Long> rejected = new ArrayList<>();
        List<Trip> trips = new ArrayList<>();
        Map<LatLon, Optional<Route>> routes = new HashMap<>();
        for (Vehicle vehicle : selected) {
            if (!vehicle.isAvailable()) {
                rejected.add(vehicle.id());
                continue;
            }
            // Auf der Rückfahrt startet die Route an der aktuellen Position, nicht an der Wache.
            LatLon start = vehicle.positionAt(now);
            Optional<Route> route = routes.computeIfAbsent(start, s -> routing.route(s, mission.position()));
            if (route.isEmpty()) {
                rejected.add(vehicle.id());
            } else {
                double factor = emergencyFactor * catalog.vehicleType(vehicle.typeId()).speedFactor();
                trips.add(new Trip(vehicle, start, route.get().faster(factor)));
            }
        }

        List<Long> alarmed = new ArrayList<>();
        tx.executeWithoutResult(status -> {
            requireOpen(missions.lock(missionId), userId);
            Instant depart = Sql.now();
            for (Trip trip : trips) {
                Instant arrive = depart.plusMillis(trip.route.timeMs());
                if (!vehicles.tryUpdate(trip.vehicle, 3, missionId, trip.start, trip.route, depart, arrive)) {
                    rejected.add(trip.vehicle.id());
                    continue;
                }
                missions.assign(missionId, trip.vehicle.id(), depart, arrive);
                jobs.schedule(VehicleService.ARRIVE_JOB, trip.vehicle.id(), arrive);
                radio.send(userId, trip.vehicle.id(), missionId, 3, "Einsatz übernommen");
                events.publishEvent(new VehicleChanged(userId, trip.vehicle.id()));
                alarmed.add(trip.vehicle.id());
            }
            if (!alarmed.isEmpty()) {
                missions.touch(missionId);
                events.publishEvent(new MissionUpdated(userId, missionId));
            }
        });
        return new AlarmResult(alarmed, rejected);
    }

    /** Ruft Fahrzeuge zurück, egal ob noch auf Anfahrt oder schon vor Ort. */
    @Transactional
    public void recall(long userId, long missionId, Set<Long> vehicleIds) {
        requireOpen(missions.lock(missionId), userId);
        Instant now = Sql.now();
        boolean changed = false;
        for (Vehicle vehicle : vehicles.ofMission(missionId)) {
            if (vehicle.userId() == userId && vehicleIds.contains(vehicle.id())) {
                missions.setVehicleState(missionId, vehicle.id(), "RELEASED");
                vehicleService.release(vehicle, now);
                radio.send(userId, vehicle.id(), missionId, 1, "Einsatz abgebrochen, rücke ein");
                changed = true;
            }
        }
        if (changed) {
            evaluate(missionId, now);
        }
    }

    /** Fahrzeug erreicht die Einsatzstelle. Aufgerufen vom Ankunfts-Job. */
    @Transactional
    public void arrive(long missionId, long vehicleId) {
        Mission mission = missions.lock(missionId).orElseThrow();
        Vehicle vehicle = vehicles.find(vehicleId).orElseThrow();
        Instant now = Sql.now();
        // Erst jetzt unter der Sperre prüfen: Das Fahrzeug kann inzwischen zurückgerufen worden sein.
        if (vehicle.status() != 3 || !Long.valueOf(missionId).equals(vehicle.missionId())
                || vehicle.arriveAt() == null || vehicle.arriveAt().isAfter(now)) {
            return;
        }
        LatLon position = vehicle.positionAt(vehicle.arriveAt());
        vehicles.update(vehicle, 4, missionId, position, null, null, null);
        missions.setVehicleState(missionId, vehicleId, "ON_SITE");
        radio.send(mission.userId(), vehicleId, missionId, 4, "Ankunft am Einsatzort");
        events.publishEvent(new VehicleChanged(mission.userId(), vehicleId));
        events.publishEvent(new VehicleArrived(mission.userId(), vehicleId, missionId));
        evaluate(missionId, now);
    }

    /**
     * Startet oder pausiert die Abarbeitung, je nachdem ob alle Anforderungen vor Ort erfüllt sind.
     * Der Einsatz muss gesperrt sein.
     */
    private void evaluate(long missionId, Instant now) {
        Mission mission = missions.find(missionId).orElseThrow();
        List<Vehicle> onSite = vehicles.ofMission(missionId).stream().filter(v -> v.status() == 4).toList();
        boolean fulfilled = !onSite.isEmpty() && rules.evaluate(mission.requirements(), units(onSite)).stream()
                .allMatch(s -> s.missing() == 0);
        if (fulfilled && mission.workEndsAt() == null) {
            Instant endsAt = now.plusMillis(mission.workRemainingMs());
            missions.startWork(missionId, now, endsAt);
            jobs.schedule(FINISH_JOB, missionId, endsAt);
        } else if (!fulfilled && mission.workEndsAt() != null) {
            missions.pauseWork(missionId, Math.max(0, Duration.between(now, mission.workEndsAt()).toMillis()));
        } else {
            missions.touch(missionId);
        }
        events.publishEvent(new MissionUpdated(mission.userId(), missionId));
    }

    @Transactional
    public void finish(long missionId) {
        Mission mission = missions.lock(missionId).orElse(null);
        Instant now = Sql.now();
        // Nach einer Pause gibt es einen neuen Endzeitpunkt mit eigenem Job, dieser hier ist dann veraltet.
        if (mission == null || mission.state() != State.OPEN || mission.workEndsAt() == null
                || mission.workEndsAt().isAfter(now)) {
            return;
        }
        for (Vehicle vehicle : vehicles.ofMission(missionId)) {
            missions.setVehicleState(missionId, vehicle.id(), "RELEASED");
            vehicleService.release(vehicle, now);
            radio.send(vehicle.userId(), vehicle.id(), null, 1, "Einsatz beendet, rücke ein");
        }
        missions.close(missionId, State.DONE, now);
        economy.book(mission.userId(), mission.credits(), "Einsatz: " + mission.keyword(), "mission", missionId);
        events.publishEvent(new MissionFinished(mission.userId(), missionId, true, mission.credits()));
    }

    /** @return neuer Prüfzeitpunkt, falls noch Fahrzeuge zugeordnet sind */
    @Transactional
    public Instant expire(long missionId) {
        Mission mission = missions.lock(missionId).orElse(null);
        if (mission == null || mission.state() != State.OPEN) {
            return null;
        }
        Instant now = Sql.now();
        if (!vehicles.ofMission(missionId).isEmpty()) {
            return now.plus(Duration.ofHours(1));
        }
        missions.close(missionId, State.EXPIRED, now);
        events.publishEvent(new MissionFinished(mission.userId(), missionId, false, 0));
        return null;
    }

    /** Fahrzeiten aller verfügbaren eigenen Fahrzeuge zum Einsatzort, schnellstes zuerst. */
    public List<TravelTime> travelTimes(long userId, long missionId) {
        Mission mission = requireOpen(missions.find(missionId), userId);
        Instant now = Sql.now();
        List<Vehicle> free = vehicles.ofUser(userId).stream().filter(Vehicle::isAvailable).toList();
        List<LatLon> starts = free.stream().map(v -> v.positionAt(now)).distinct().toList();
        List<RoutingClient.TravelTime> matrix = routing.matrix(starts, mission.position());
        double emergencyFactor = settings.getDouble("routing.emergencyFactor");
        List<TravelTime> result = new ArrayList<>();
        for (Vehicle vehicle : free) {
            RoutingClient.TravelTime time = matrix.get(starts.indexOf(vehicle.positionAt(now)));
            if (time != null) {
                double factor = emergencyFactor * catalog.vehicleType(vehicle.typeId()).speedFactor();
                result.add(new TravelTime(vehicle.id(), Math.round(time.timeMs() / factor / 1000),
                        Math.round(time.distance())));
            }
        }
        result.sort(java.util.Comparator.comparingLong(TravelTime::seconds));
        return result;
    }

    public Optional<MissionView> view(long missionId) {
        return missions.find(missionId).filter(m -> m.state() == State.OPEN).map(this::toView);
    }

    public List<MissionView> openOfUser(long userId) {
        return missions.openOfUser(userId).stream().map(this::toView).toList();
    }

    private MissionView toView(Mission m) {
        List<Vehicle> assigned = vehicles.ofMission(m.id());
        List<Vehicle> onSite = assigned.stream().filter(v -> v.status() == 4).toList();
        Map<String, Integer> personnel = new TreeMap<>();
        units(onSite).forEach(u -> personnel.merge(u.type().org(), u.crew(), Integer::sum));
        return new MissionView(m.id(), m.version(), m.org(), m.keyword(), m.previousKeyword(), m.description(),
                m.address(), m.position().lat(), m.position().lon(), m.credits(), m.durationSeconds(),
                m.workRemainingMs(), m.workEndsAt(), m.createdAt(), assigned.size() - onSite.size(), onSite.size(),
                personnel, rules.evaluate(m.requirements(), units(onSite)),
                rules.evaluate(m.requirements(), units(assigned)));
    }

    private List<Unit> units(List<Vehicle> list) {
        return list.stream().map(v -> new Unit(catalog.vehicleType(v.typeId()), v.crew())).toList();
    }

    private static Mission requireOpen(Optional<Mission> mission, long userId) {
        Mission m = mission.filter(x -> x.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (m.state() != State.OPEN) {
            throw ApiException.conflict("Dieser Einsatz ist bereits beendet.");
        }
        return m;
    }
}
