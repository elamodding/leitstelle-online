package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.DayNight;
import de.leitstellelive.core.GameEvents.MissionCreated;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.VehicleArrived;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.events.EventService;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.RequirementRule.Unit;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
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
    private final PersonCare care;
    private final EmergencyCalls calls;
    private final PersonRepository persons;
    private final Catalog catalog;
    private final RoutingClient routing;
    private final TreasuryService treasury;
    private final Memberships memberships;
    private final RadioService radio;
    private final GameSettings settings;
    private final DayNight dayNight;
    private final JobService jobs;
    private final EventService gameEvents;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    MissionService(MissionRepository missions, VehicleRepository vehicles, VehicleService vehicleService,
                          RequirementRules rules, PersonCare care, EmergencyCalls calls, PersonRepository persons, Catalog catalog,
                   RoutingClient routing, TreasuryService treasury, Memberships memberships,
                          RadioService radio, GameSettings settings, DayNight dayNight, JobService jobs, EventService gameEvents,
                          ApplicationEventPublisher events, TransactionTemplate tx) {
        this.missions = missions;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.rules = rules;
        this.care = care;
        this.calls = calls;
        this.persons = persons;
        this.catalog = catalog;
        this.routing = routing;
        this.treasury = treasury;
        this.memberships = memberships;
        this.radio = radio;
        this.settings = settings;
        this.dayNight = dayNight;
        this.jobs = jobs;
        this.gameEvents = gameEvents;
        this.events = events;
        this.tx = tx;
    }

    @Transactional
    public long create(long userId, MissionTemplate template, LatLon position, String address) {
        return create(userId, template, position, address, List.of());
    }

    /** @param callOptions Stichworte zur Auswahl, dann geht der Einsatz als Notruf ein, leer für einen gewöhnlichen */
    @Transactional
    public long create(long userId, MissionTemplate template, LatLon position, String address,
                       List<MissionTemplate> callOptions) {
        return create(userId, null, template, position, address, "missions.expireHours", callOptions);
    }

    /** Großlage für den ganzen Verbund. Rechte und Wartezeit prüft {@link SharedMissions}. */
    @Transactional
    public long createMajor(long userId, long allianceId, MissionTemplate template, LatLon position, String address) {
        return create(userId, allianceId, template, position, address, "alliance.majorExpireHours", List.of());
    }

    private long create(long userId, Long majorAlliance, MissionTemplate template, LatLon position, String address,
                        String expireHours, List<MissionTemplate> callOptions) {
        if (majorAlliance == null) {
            // Wer gerade austritt, wartet: Die Verbundsgebäude entscheiden mit, ob Patienten transportiert werden.
            memberships.hold(userId);
        }
        Instant now = Sql.now();
        Escalation escalation = MissionDevelopment.rollEscalation(template);
        long id = missions.insert(userId, template, reward(template.credits()), position, address, now, escalation,
                MissionDevelopment.rollReinforcement(template), majorAlliance);
        care.create(userId, majorAlliance, id, template);
        if (callOptions.isEmpty()) {
            MissionDevelopment.scheduleEscalation(jobs, id, escalation, now);
        } else {
            calls.open(id, template, callOptions, address, escalation, this::reward);
        }
        jobs.schedule(EXPIRE_JOB, id, now.plus(Duration.ofHours(settings.getLong(expireHours))));
        events.publishEvent(new MissionCreated(userId, id));
        return id;
    }

    long reward(long credits) {
        return Math.round(credits * settings.getDouble("economy.missionCreditsFactor") * gameEvents.creditsFactor());
    }

    /** Rückmeldung des Spielers für den Einsatzverlauf. */
    @Transactional
    public void report(long userId, long missionId, String text) {
        requireOpen(missions.lock(missionId), userId);
        missions.addReport(missionId, userId, text.trim(), Sql.now());
        missions.touch(missionId);
        events.publishEvent(new MissionUpdated(userId, missionId));
    }

    /**
     * Alarmiert eigene Fahrzeuge zu einem eigenen Einsatz oder einem des Verbunds. Die Routen entstehen vor der Transaktion. Beim Speichern entscheidet die
     * Versionsnummer jedes Fahrzeugs, ob es noch verfügbar ist.
     *
     * @param redirect auch Fahrzeuge umleiten, die gerade in einem anderen eigenen Einsatz gebunden sind
     */
    public AlarmResult alarm(long userId, long missionId, Set<Long> vehicleIds, boolean redirect) {
        if (vehicleIds.isEmpty() || vehicleIds.size() > MAX_VEHICLES_PER_ALARM) {
            throw ApiException.badRequest("Bitte wähle zwischen 1 und " + MAX_VEHICLES_PER_ALARM + " Fahrzeuge aus.");
        }
        Mission mission = requireOpen(missions.find(missionId), userId);
        List<Vehicle> selected = vehicles.findAll(vehicleIds);
        if (selected.size() != vehicleIds.size() || selected.stream().anyMatch(v -> v.userId() != userId)) {
            throw ApiException.notFound("Mindestens ein Fahrzeug wurde nicht gefunden.");
        }

        double emergencyFactor = emergencySpeed();
        Instant now = Sql.now();
        List<Long> rejected = new ArrayList<>();
        List<Trip> trips = new ArrayList<>();
        Map<LatLon, Optional<Route>> routes = new HashMap<>();
        for (Vehicle vehicle : selected) {
            if (!vehicle.isAvailable() && !(redirect && isElsewhere(vehicle, missionId))) {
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
            // Wer gerade aus dem Verbund ausscheidet, wartet auf diese Alarmierung und ruft die Fahrzeuge danach ab.
            if (mission.allianceId() != null) {
                memberships.hold(userId);
            }
            // Immer in aufsteigender Reihenfolge sperren, sonst blockieren sich gegenläufige Umleitungen.
            Set<Long> sources = new TreeSet<>();
            trips.stream().map(t -> t.vehicle.missionId()).filter(Objects::nonNull).forEach(sources::add);
            Set<Long> locks = new TreeSet<>(sources);
            locks.add(missionId);
            Map<Long, Optional<Mission>> locked = new HashMap<>();
            locks.forEach(id -> locked.put(id, missions.lock(id)));
            requireOpen(locked.get(missionId), userId);
            Set<Long> left = new TreeSet<>();
            Instant depart = Sql.now();
            for (Trip trip : trips) {
                Instant arrive = depart.plusMillis(trip.route.timeMs());
                if (!vehicles.tryUpdate(trip.vehicle, 3, missionId, trip.start, trip.route, depart, arrive)) {
                    rejected.add(trip.vehicle.id());
                    continue;
                }
                if (trip.vehicle.missionId() != null) {
                    missions.setVehicleState(trip.vehicle.missionId(), trip.vehicle.id(), "RELEASED");
                    left.add(trip.vehicle.missionId());
                }
                missions.assign(missionId, trip.vehicle.id(), depart, arrive);
                jobs.schedule(VehicleService.ARRIVE_JOB, trip.vehicle.id(), arrive);
                radio.send(userId, trip.vehicle.id(), missionId, 3, settings.text("texts.radio.accepted"));
                events.publishEvent(new VehicleChanged(userId, trip.vehicle.id()));
                alarmed.add(trip.vehicle.id());
            }
            left.forEach(id -> evaluate(id, depart));
            if (!alarmed.isEmpty()) {
                missions.touch(missionId);
                events.publishEvent(new MissionUpdated(userId, missionId));
            }
        });
        return new AlarmResult(alarmed, rejected);
    }

    /** Tempo mit Sonderrechten, bezogen auf die Fahrzeiten des Routing-Dienstes. */
    public double emergencySpeed() {
        return settings.getDouble("routing.emergencyFactor") * dayNight.speedFactor();
    }

    /** Bei einem anderen Einsatz auf Anfahrt oder vor Ort, aber nicht mit wartendem Patienten (Status 5). */
    private static boolean isElsewhere(Vehicle vehicle, long missionId) {
        return (vehicle.status() == 3 || vehicle.status() == 4) && vehicle.missionId() != null
                && vehicle.missionId() != missionId;
    }

    /**
     * Ruft Fahrzeuge zurück, egal ob noch auf Anfahrt oder schon vor Ort. Der Besitzer eines freigegebenen Einsatzes
     * darf auch fremde entlassen, sonst könnte ein abwesender Helfer den Einsatz blockieren.
     */
    @Transactional
    public void recall(long userId, long missionId, Set<Long> vehicleIds) {
        Mission mission = requireOpen(missions.lock(missionId), userId);
        boolean owner = mission.userId() == userId && !mission.major();
        Instant now = Sql.now();
        if (release(missionId, now, v -> (owner || v.userId() == userId) && vehicleIds.contains(v.id()))) {
            evaluate(missionId, now);
        }
    }

    /** Lässt Fahrzeuge vor Abschluss einrücken. Der Einsatz muss gesperrt sein. */
    boolean release(long missionId, Instant now, Predicate<Vehicle> filter) {
        List<Vehicle> list = vehicles.ofMission(missionId).stream().filter(filter).toList();
        for (Vehicle vehicle : list) {
            missions.setVehicleState(missionId, vehicle.id(), "RELEASED");
            vehicleService.release(vehicle, now);
            radio.send(vehicle.userId(), vehicle.id(), missionId, 1, settings.text("texts.radio.aborted"));
        }
        return !list.isEmpty();
    }

    /** Fahrzeug erreicht die Einsatzstelle. Aufgerufen vom Ankunfts-Job. */
    @Transactional
    public void arrive(long missionId, long vehicleId) {
        missions.lock(missionId).orElseThrow();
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
        radio.send(vehicle.userId(), vehicleId, missionId, 4, settings.text("texts.radio.arrived"));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        events.publishEvent(new VehicleArrived(vehicle.userId(), vehicleId, missionId));
        missions.markArrival(missionId, vehicle.arriveAt());
        calls.reveal(missions.find(missionId).orElseThrow(), now);
        evaluate(missionId, now);
    }

    /**
     * Verteilt Fahrzeuge auf Personen und startet oder pausiert die Abarbeitung, je nachdem ob alle Anforderungen
     * vor Ort erfüllt sind. Ist sie schon fertig, endet der Einsatz, sobald niemand mehr auf den Transport wartet.
     * Der Einsatz muss gesperrt sein.
     */
    void evaluate(long missionId, Instant now) {
        Mission mission = missions.find(missionId).orElseThrow();
        care.update(missionId, now);
        // Der Job mission.finish kann sich verspäten. Dann ist die Arbeit trotzdem getan und ruht nicht mit Rest 0.
        boolean due = mission.workEndsAt() != null && !mission.workEndsAt().isAfter(now);
        if (due || isWorkDone(mission)) {
            if (!care.anyAtScene(missionId)) {
                complete(mission, now);
                return;
            }
            if (due) {
                missions.finishWork(missionId);
            } else {
                missions.touch(missionId);
            }
            events.publishEvent(new MissionUpdated(mission.userId(), missionId));
            return;
        }
        List<Vehicle> counting = new ArrayList<>(vehicles.ofMission(missionId).stream().filter(Vehicle::atScene)
                .toList());
        counting.addAll(without(vehicles.transportedFrom(missionId), counting));
        boolean fulfilled = !counting.isEmpty() && rules.evaluate(mission.requirements(), units(counting)).stream()
                .allMatch(s -> s.missing() == 0);
        if (fulfilled && mission.workEndsAt() == null) {
            Instant endsAt = now.plusMillis(mission.workRemainingMs());
            missions.startWork(missionId, now, endsAt);
            jobs.schedule(FINISH_JOB, missionId, endsAt);
            if (mission.reinforcement() != null) {
                jobs.scheduleUnique(MissionDevelopment.REINFORCE_JOB, missionId, now.plusMillis(Math.round(
                        mission.workRemainingMs() * ThreadLocalRandom.current().nextDouble(0.2, 0.7))));
            }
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
        if (care.anyAtScene(missionId)) {
            missions.finishWork(missionId);
            events.publishEvent(new MissionUpdated(mission.userId(), missionId));
        } else {
            complete(mission, now);
        }
    }

    /** Die Abarbeitungszeit ist abgelaufen, höchstens Personen warten noch. */
    static boolean isWorkDone(Mission mission) {
        return mission.workRemainingMs() == 0 && mission.workEndsAt() == null;
    }

    /** Schließt einen gesperrten Einsatz mit Vergütung ab. */
    void complete(Mission mission, Instant now) {
        long missionId = mission.id();
        Map<Long, Long> shares = shares(mission);
        for (Vehicle vehicle : vehicles.ofMission(missionId)) {
            missions.setVehicleState(missionId, vehicle.id(), "RELEASED");
            vehicleService.release(vehicle, now);
            radio.send(vehicle.userId(), vehicle.id(), null, 1, settings.text("texts.radio.finished"));
        }
        missions.close(missionId, State.DONE, now);
        treasury.income(shares, (mission.major() ? "Großlage: " : "Einsatz: ") + mission.keyword(), "mission",
                missionId);
        events.publishEvent(new MissionFinished(mission.userId(), mission.allianceId(), missionId, true, shares));
    }

    /**
     * Teilt die Vergütung auf. Der Besitzer eines freigegebenen Einsatzes behält einen festen Anteil, der Rest geht
     * nach Zahl der Fahrzeuge an alle Beteiligten, ihn eingeschlossen. Bei Großlagen gibt es keinen festen Anteil.
     * In der Reihenfolge ihrer Ankunft zählen nur Fahrzeuge, die noch etwas zu den Anforderungen oder zur Versorgung
     * der Personen beitrugen. Sonst lohnte es sich, überzählige mitzuschicken.
     */
    private Map<Long, Long> shares(Mission mission) {
        if (mission.allianceId() == null) {
            return Map.of(mission.userId(), mission.credits());
        }
        List<Vehicle> present = new ArrayList<>(vehicles.ofMission(mission.id()).stream().filter(Vehicle::atScene)
                .toList());
        present.addAll(without(vehicles.transportedFrom(mission.id()), present));
        List<Long> order = missions.arrivalOrder(mission.id());
        present.sort(Comparator.comparingInt(v -> order.indexOf(v.id())));
        JsonNode requirements = PersonCare.withAllNeeds(mission.requirements(), persons.ofMission(mission.id()));
        Map<Long, Integer> counts = new TreeMap<>();
        List<Unit> used = new ArrayList<>();
        long before = 0;
        for (Vehicle vehicle : present) {
            used.addAll(units(List.of(vehicle)));
            long after = rules.evaluate(requirements, used).stream()
                    .mapToLong(s -> Math.min(s.present(), s.required())).sum();
            if (after > before) {
                counts.merge(vehicle.userId(), 1, Integer::sum);
                before = after;
            } else {
                used.remove(used.size() - 1);
            }
        }
        return split(mission.credits(), mission.major() ? 0 : settings.getDouble("alliance.ownerShare"),
                mission.userId(), counts);
    }

    /** Rundungsreste gehen an den Besitzer, bei Großlagen ({@code fixed} 0) an den ersten Beteiligten. */
    static Map<Long, Long> split(long credits, double fixed, long owner, Map<Long, Integer> counts) {
        Map<Long, Long> result = new TreeMap<>();
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        long pool = Math.round(credits * (1 - fixed));
        counts.forEach((userId, count) -> result.put(userId, pool * count / total));
        long rest = credits - result.values().stream().mapToLong(Long::longValue).sum();
        long receiver = fixed > 0 || counts.isEmpty() ? owner : counts.keySet().iterator().next();
        result.merge(receiver, rest, Long::sum);
        return result;
    }

    /** @return neuer Prüfzeitpunkt, falls noch Fahrzeuge zugeordnet sind */
    @Transactional
    public Instant expire(long missionId) {
        Mission mission = missions.lock(missionId).orElse(null);
        if (mission == null || mission.state() != State.OPEN) {
            return null;
        }
        Instant now = Sql.now();
        if (!vehicles.ofMission(missionId).isEmpty() || mission.workEndsAt() != null
                || isWorkDone(mission) && care.anyAtScene(missionId)) {
            return now.plus(Duration.ofHours(1));
        }
        missions.close(missionId, State.EXPIRED, now);
        events.publishEvent(new MissionFinished(mission.userId(), mission.allianceId(), missionId, false, Map.of()));
        return null;
    }

    /** Bricht einen gesperrten Einsatz ohne Vergütung ab. */
    void abort(Mission mission, Instant now) {
        care.dismissAll(mission.id());
        release(mission.id(), now, v -> true);
        missions.close(mission.id(), State.EXPIRED, now);
        events.publishEvent(new MissionFinished(mission.userId(), mission.allianceId(), mission.id(), false, Map.of()));
    }

    /** Fahrzeiten aller freien und in anderen Einsätzen gebundenen eigenen Fahrzeuge, schnellstes zuerst. */
    public List<TravelTime> travelTimes(long userId, long missionId) {
        Mission mission = requireOpen(missions.find(missionId), userId);
        Instant now = Sql.now();
        List<Vehicle> free = vehicles.ofUser(userId).stream()
                .filter(v -> v.isAvailable() || isElsewhere(v, missionId)).toList();
        List<LatLon> starts = free.stream().map(v -> v.positionAt(now)).distinct().toList();
        List<RoutingClient.TravelTime> matrix = routing.matrix(starts, mission.position());
        double emergencyFactor = emergencySpeed();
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

    /** Für das Team: die tatsächliche Lage, auch wenn der Spieler sie noch nicht kennt. */
    Optional<MissionView> fullView(long missionId) {
        return missions.find(missionId).filter(m -> m.state() == State.OPEN).map(this::toFullView);
    }

    /** Eigene Einsätze und die des Verbunds. */
    public List<MissionView> openVisibleTo(long userId) {
        return missions.openVisibleTo(userId).stream().map(this::toView).toList();
    }

    private MissionView toView(Mission m) {
        return m.isUnclear() ? toCallView(m) : toFullView(m);
    }

    /** Alles richtet sich nach der Einstufung. So bleibt eine falsche bis zur ersten Ankunft unbemerkt. */
    private MissionView toCallView(Mission m) {
        EmergencyCalls.Option chosen = m.call().chosen();
        List<Vehicle> assigned = vehicles.ofMission(m.id());
        LatLon position = EmergencyCalls.knownPosition(m);
        JsonNode requirements = chosen == null ? JsonNodeFactory.instance.arrayNode() : chosen.requirements();
        int duration = chosen == null ? 0 : chosen.durationSeconds();
        long credits = chosen == null || "TEST".equals(m.special()) ? 0 : chosen.credits();
        return new MissionView(m.id(), m.version(), chosen == null ? "call" : chosen.org(), m.knownKeyword(), null,
                m.call().opening(), EmergencyCalls.knowsLocation(m) ? m.address() : "", position.lat(), position.lon(),
                credits, duration, duration * 1000L, null, m.createdAt(), assigned.size(), 0, Map.of(),
                status(requirements, Map.of(), List.of(), List.of()),
                status(requirements, Map.of(), assigned, List.of()),
                rules.helpfulTypes(requirements, catalog.vehicleTypes()), List.of(), missions.reports(m.id()),
                m.userId(), m.ownerName(), m.allianceId(), m.major(), m.special(),
                assigned.stream().map(Vehicle::id).toList(), EmergencyCalls.view(m));
    }

    private MissionView toFullView(Mission m) {
        List<Vehicle> assigned = vehicles.ofMission(m.id());
        List<Vehicle> onSite = assigned.stream().filter(Vehicle::atScene).toList();
        List<PersonRepository.Person> people = persons.ofMission(m.id());
        // Ohne Personen kann auch niemand abtransportiert worden sein.
        List<Vehicle> transported = people.isEmpty() ? List.of() : vehicles.transportedFrom(m.id());
        Map<String, Integer> needs = PersonCare.needs(people.stream().filter(p -> switch (p.state()) {
            case WAITING, TREATING, READY -> true;
            default -> false;
        }).toList());
        JsonNode requirements = PersonCare.withNeeds(m.requirements(), needs);
        Map<String, Integer> personnel = new TreeMap<>();
        units(onSite).forEach(u -> personnel.merge(u.type().org(), u.crew(), Integer::sum));
        return new MissionView(m.id(), m.version(), m.org(), m.keyword(), m.previousKeyword(), m.description(),
                m.address(), m.position().lat(), m.position().lon(), m.credits(), m.durationSeconds(),
                m.workRemainingMs(), m.workEndsAt(), m.createdAt(), assigned.size() - onSite.size(), onSite.size(),
                personnel, status(requirements, needs, onSite, transported),
                status(requirements, needs, assigned, transported),
                rules.helpfulTypes(requirements, catalog.vehicleTypes()), people, missions.reports(m.id()), m.userId(),
                m.ownerName(), m.allianceId(), m.major(), m.special(), assigned.stream().map(Vehicle::id).toList(),
                m.isUnclear() ? EmergencyCalls.view(m) : null);
    }

    private List<RequirementRule.Status> status(JsonNode requirements, Map<String, Integer> needs,
                                                List<Vehicle> here, List<Vehicle> transported) {
        List<Unit> counting = new ArrayList<>(units(here));
        counting.addAll(units(without(transported, here)));
        return PersonCare.addNeeds(requirements, rules.evaluate(requirements, counting), needs, units(here), catalog);
    }

    /** Wer nach einem Transport zum selben Einsatz zurückkehrt, zählt nur einmal. */
    private static List<Vehicle> without(List<Vehicle> list, List<Vehicle> counted) {
        return list.stream().filter(v -> counted.stream().noneMatch(c -> c.id() == v.id())).toList();
    }

    List<Unit> units(List<Vehicle> list) {
        return list.stream().map(v -> new Unit(catalog.vehicleType(v.typeId()), v.crew(), v.trainings())).toList();
    }

    /** Zugriff haben der Besitzer und bei freigegebenen Einsätzen und Großlagen alle Mitglieder des Verbunds. */
    private Mission requireOpen(Optional<Mission> mission, long userId) {
        Mission m = mission.filter(x -> x.userId() == userId && !x.major() || x.allianceId() != null
                        && memberships.of(userId).filter(a -> a.allianceId() == x.allianceId()).isPresent())
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (m.state() != State.OPEN) {
            throw ApiException.conflict("Dieser Einsatz ist bereits beendet.");
        }
        EmergencyCalls.requireClassified(m);
        return m;
    }
}
