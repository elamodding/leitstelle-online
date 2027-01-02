package de.leitstellelive.missions;

import de.leitstellelive.rewards.BoosterService;
import java.util.stream.Stream;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.DoctorPickup;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Extra;
import de.leitstellelive.core.ApiException;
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
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.staff.VolunteerCrews;
import de.leitstellelive.vehicles.CrewReport;
import de.leitstellelive.vehicles.DroppedContainers.Dropped;
import de.leitstellelive.vehicles.DroppedContainers;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.Turnout;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Ablauf eines Einsatzes: Entstehung, Alarmierung, Ankunft, Abarbeitung, Abschluss. */
@Service
public class MissionService {

    private static final Logger log = LoggerFactory.getLogger(MissionService.class);
    /** Mit weniger Arbeit gibt es nach einem Update nichts. */
    private static final double MIN_DONE = 0.1;
    static final String FINISH_JOB = "mission.finish";
    static final String NOT_READY_JOB = "vehicle.notReady";
    static final String DOCTOR_JOB = "vehicle.doctor";
    static final String READY_AGAIN_JOB = "vehicle.readyAgain";
    static final String EXPIRE_JOB = "mission.expire";
    static final String PHASE_JOB = "mission.phase";
    static final String CHASE_JOB = "mission.chase";
    private static final Duration EXPIRE_CHECK = Duration.ofHours(1);
    static final int MAX_VEHICLES_PER_ALARM = 50;

    /**
     * Ergebnis einer Alarmierung. Nicht mehr verfügbare Fahrzeuge werden gemeldet, der Rest rückt aus.
     *
     * @param queued weiteralarmiert, sie kommen nach ihrem jetzigen Einsatz
     */
    public record AlarmResult(List<Long> alarmed, List<Long> queued, List<Long> rejected) {
    }

    /** Umgang mit Fahrzeugen, die in einem anderen eigenen Einsatz gebunden sind. */
    public enum Busy {
        /** Ablehnen. */
        REJECT,
        /** Sofort abziehen. Der bisherige Einsatz verliert sie. */
        REDIRECT,
        /** Weiteralarmieren: Sie bleiben bis zum Ende im bisherigen Einsatz und fahren dann direkt weiter. */
        FOLLOW_UP
    }

    public record TravelTime(long vehicleId, long seconds, long meters) {
    }

    /** @param doctor Millisekunden nach der Abfahrt, zu denen der Notarzt am Krankenhaus zusteigt, {@code null} ohne Umweg */
    private record Trip(Vehicle vehicle, LatLon start, Route route, Long doctor) {
    }

    private final MissionRepository missions;
    private final DroppedContainers containers;
    private final StagingAreas staging;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final RequirementRules rules;
    private final PersonCare care;
    private final EmergencyCalls calls;
    private final PersonRepository persons;
    private final PatientConditions conditions;
    private final Catalog catalog;
    private final Journeys journeys;
    private final Turnout turnout;
    private final CrewReport crewReport;
    private final DoctorPickup doctors;
    private final VolunteerCrews crews;
    private final PersonnelService personnel;
    private final BuildingService buildings;
    private final TreasuryService treasury;
    private final Memberships memberships;
    private final RadioService radio;
    private final GameSettings settings;
    private final JobService jobs;
    private final BoosterService boosters;
    private final UserService users;
    private final EventService gameEvents;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final Phases phases;
    private final MilitaryAid aid;
    private final Surprises surprises;
    private final Chases chases;
    private final LocationFinder locations;
    private final FireDepot depot;
    private final MissionBoards boards;
    private final Restocking restocking;
    private final FireWatch fireWatch;
    private final Breakdowns breakdowns;

    MissionService(MissionRepository missions, DroppedContainers containers, StagingAreas staging, VehicleRepository vehicles, VehicleService vehicleService,
                          RequirementRules rules, PersonCare care, EmergencyCalls calls, PersonRepository persons, PatientConditions conditions, Catalog catalog,
                   Journeys journeys, Turnout turnout, CrewReport crewReport, DoctorPickup doctors, VolunteerCrews crews,
                   PersonnelService personnel, BuildingService buildings, TreasuryService treasury, Memberships memberships,
                          RadioService radio, GameSettings settings, JobService jobs, BoosterService boosters, UserService users, EventService gameEvents,
                   ApplicationEventPublisher events, TransactionTemplate tx, Phases phases, MilitaryAid aid, Surprises surprises, Chases chases, LocationFinder locations, FireDepot depot, MissionBoards boards,
                   Restocking restocking, FireWatch fireWatch, Breakdowns breakdowns) {
        this.breakdowns = breakdowns;
        this.fireWatch = fireWatch;
        this.restocking = restocking;
        this.boards = boards;
        this.depot = depot;
        this.chases = chases;
        this.locations = locations;
        this.phases = phases;
        this.aid = aid;
        this.surprises = surprises;
        this.missions = missions;
        this.containers = containers;
        this.staging = staging;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.rules = rules;
        this.care = care;
        this.calls = calls;
        this.persons = persons;
        this.conditions = conditions;
        this.catalog = catalog;
        this.journeys = journeys;
        this.turnout = turnout;
        this.crewReport = crewReport;
        this.doctors = doctors;
        this.crews = crews;
        this.personnel = personnel;
        this.buildings = buildings;
        this.treasury = treasury;
        this.memberships = memberships;
        this.radio = radio;
        this.settings = settings;
        this.jobs = jobs;
        this.boosters = boosters;
        this.users = users;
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
        return create(userId, null, template, position, address, Sql.now().plus(EXPIRE_CHECK), callOptions);
    }

    /** Wie {@link #create}, der Einsatz zählt aber für die Wache, in deren Umkreis er liegt. */
    @Transactional
    public long createAt(long buildingId, long userId, MissionTemplate template, LatLon position, String address,
                         List<MissionTemplate> callOptions) {
        long id = create(userId, template, position, address, callOptions);
        missions.setStation(id, buildingId);
        surprises.roll(id, template);
        return id;
    }

    /** Großlage für den ganzen Verbund. Rechte und Wartezeit prüft {@link SharedMissions}. */
    @Transactional
    public long createMajor(long userId, long allianceId, MissionTemplate template, LatLon position, String address) {
        return create(userId, MajorScope.of(allianceId), template, position, address, Sql.now().plus(EXPIRE_CHECK), List.of());
    }

    /** Großlage für alle Spieler. Die Voraussetzungen prüft {@link GlobalMissions}. */
    @Transactional
    public long createGlobal(long userId, int scale, MissionTemplate template, LatLon position, String address) {
        Instant end = Sql.now().plus(Duration.ofHours(settings.getLong("global.expireHours")));
        return create(userId, MajorScope.global(scale, end), GlobalMissions.scaled(template, scale), position, address,
                end, List.of());
    }

    private long create(long userId, MajorScope major, MissionTemplate template, LatLon position, String address,
                        Instant firstCheck, List<MissionTemplate> callOptions) {
        if (major == null) {
            // Wer gerade austritt, wartet: Die Verbundsgebäude entscheiden mit, ob Patienten transportiert werden.
            memberships.hold(userId);
        }
        Instant now = Sql.now();
        Escalation escalation = MissionDevelopment.rollEscalation(template);
        long id = missions.insert(userId, template, reward(template.credits()), position, address, now, escalation,
                MissionDevelopment.rollReinforcement(template), major);
        prepare(id, template);
        care.create(userId, major, id, template);
        if (callOptions.isEmpty()) {
            MissionDevelopment.scheduleEscalation(jobs, id, escalation, now);
        } else {
            calls.open(id, template, callOptions, address, escalation, this::reward);
        }
        // Danach stündlich, damit eine kürzere Frist auch für ältere Einsätze gilt.
        jobs.schedule(EXPIRE_JOB, id, firstCheck);
        events.publishEvent(new MissionCreated(userId, id));
        return id;
    }

    /** Abschnitte vor der Arbeit und willkommene Zusatzhilfe. */
    void prepare(long missionId, MissionTemplate template) {
        List<Phase> plan = phases.plan(template.procedure(), template.durationSeconds());
        if (!plan.isEmpty()) {
            missions.plan(missionId, plan, phases.workAfter(plan, template.durationSeconds()));
        }
        if (!template.extras().isEmpty()) {
            missions.setExtras(missionId, template.extras());
        }
        if (template.procedure() == Catalog.Procedure.GUARD) {
            bind(missionId, template);
        }
    }

    /** Manche Absicherung bindet die Fahrzeuge über Stunden. Dafür gibt es Credits je Fahrzeug und Minute dazu. */
    private void bind(long missionId, MissionTemplate template) {
        long shortest = settings.getLong("guard.minMinutes");
        long longest = Math.max(shortest, settings.getLong("guard.maxMinutes"));
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Mission mission = missions.find(missionId).orElseThrow();
        int needed = neededVehicles(mission.requirements());
        // Wer erst wenige Fahrzeuge hat, soll sie nicht über Stunden verlieren.
        long fleet = settings.getLong("guard.fleet") * needed;
        if (longest == 0 || random.nextDouble() >= settings.getDouble("guard.longShare")
                || fleet > 0 && vehicles.ofUser(mission.userId()).size() < fleet) {
            missions.bind(missionId, template.durationSeconds(), reward(template.credits()));
            return;
        }
        long minutes = random.nextLong(shortest, longest + 1);
        missions.bind(missionId, (int) Math.max(60, 60 * minutes),
                reward(template.credits() + guardExtra(mission.requirements(), minutes)));
    }

    /** So viele Fahrzeuge verlangt die Lage, mindestens eins. */
    private static int neededVehicles(JsonNode requirements) {
        int needed = 0;
        for (JsonNode need : requirements) {
            needed += need.path("type").asText().equals("vehicle") ? need.path("count").asInt() : 0;
        }
        return Math.max(1, needed);
    }

    /** Was eine lange Absicherung für die Zeit zusätzlich bringt. */
    long guardExtra(JsonNode requirements, long minutes) {
        return minutes * neededVehicles(requirements) * settings.getLong("guard.creditsPerMinute");
    }

    public long reward(long credits) {
        return Math.round(credits * settings.getDouble("economy.missionCreditsFactor") * gameEvents.creditsFactor());
    }

    /** Meldung des Spiels für den Einsatzverlauf. */
    void report(long missionId, String text) {
        missions.addReport(missionId, null, text, Sql.now());
        missions.touch(missionId);
        events.publishEvent(new MissionUpdated(missions.find(missionId).orElseThrow().userId(), missionId));
    }

    /** Sperrt einen offenen Einsatz, auf den der Spieler Zugriff hat. */
    Mission lockOpen(long userId, long missionId) {
        return requireOpen(missions.lock(missionId), userId);
    }

    /** Rückmeldung des Spielers für den Einsatzverlauf. */
    @Transactional
    public void report(long userId, long missionId, String text) {
        if (requireOpen(missions.lock(missionId), userId).global() && users.isSocial(userId)) {
            throw ApiException.conflict("Social-Media-Accounts nehmen nicht an globalen Großschadenslagen teil.");
        }
        missions.addReport(missionId, userId, text.trim(), Sql.now());
        missions.touch(missionId);
        events.publishEvent(new MissionUpdated(userId, missionId));
    }

    /**
     * Alarmiert eigene Fahrzeuge zu einem eigenen Einsatz oder einem des Verbunds. Die Routen entstehen vor der Transaktion. Beim Speichern entscheidet
     * der Zustand jedes gesperrten Fahrzeugs, ob es noch verfügbar ist.
     *
     * @param busy was mit Fahrzeugen geschieht, die gerade in einem anderen eigenen Einsatz gebunden sind
     */
    public AlarmResult alarm(long userId, long missionId, Set<Long> vehicleIds, Busy busy) {
        return alarm(userId, missionId, vehicleIds, busy, true);
    }

    /** @param lights mit Blaulicht und Horn. Ohne fahren sie nicht schneller als der übrige Verkehr */
    public AlarmResult alarm(long userId, long missionId, Set<Long> vehicleIds, Busy busy, boolean lights) {
        return alarm(userId, missionId, vehicleIds, busy, lights, 0);
    }

    /** @param before so viele Fahrzeuge anderer Spieler fahren schon vorher los, eins nach dem anderen */
    AlarmResult alarm(long userId, long missionId, Set<Long> vehicleIds, Busy busy, boolean lights, int before) {
        if (vehicleIds.isEmpty() || vehicleIds.size() > MAX_VEHICLES_PER_ALARM) {
            throw ApiException.badRequest("Bitte wähle zwischen 1 und " + MAX_VEHICLES_PER_ALARM + " Fahrzeuge aus.");
        }
        Mission mission = requireOpen(missions.find(missionId), userId);
        if (mission.global() && users.isSocial(userId)) {
            throw ApiException.conflict("Social-Media-Accounts nehmen nicht an globalen Großschadenslagen teil.");
        }
        if (mission.global() && users.isPracticing(userId)) {
            throw ApiException.conflict("Aus der Übungsstadt geht es nicht zu globalen Großschadenslagen. Beende zuerst die Übung.");
        }
        List<Vehicle> selected = vehicles.findAll(vehicleIds);
        if (selected.size() != vehicleIds.size() || selected.stream().anyMatch(v -> v.userId() != userId)) {
            throw ApiException.notFound("Mindestens ein Fahrzeug wurde nicht gefunden.");
        }

        Instant now = Sql.now();
        List<Long> rejected = new ArrayList<>();
        List<Trip> trips = new ArrayList<>();
        List<Vehicle> followers = new ArrayList<>();
        Map<Journeys.Start, Optional<Route>> routes = new HashMap<>();
        Map<Journeys.Start, Optional<DoctorPickup.Detour>> detours = new HashMap<>();
        for (Vehicle vehicle : selected) {
            boolean elsewhere = isElsewhere(vehicle, missionId);
            if (!vehicle.isAvailableFor(missionId)
                    && !(elsewhere && busy != Busy.REJECT && vehicle.onDutyFor(missionId))) {
                rejected.add(vehicle.id());
                continue;
            }
            boolean follows = elsewhere && busy == Busy.FOLLOW_UP;
            // Auf der Rückfahrt startet die Route an der aktuellen Position, nicht an der Wache.
            LatLon start = follows ? missions.find(lastStop(vehicle)).orElseThrow().position()
                    : vehicle.positionAt(now);
            if (!inReach(vehicle, start, mission)) {
                rejected.add(vehicle.id());
                continue;
            }
            if (!follows && fetchesDoctor(vehicle)) {
                detour(detours, vehicle, start, mission, lights).ifPresentOrElse(
                        d -> trips.add(new Trip(vehicle, start, d.route(), d.doctor())), () -> rejected.add(vehicle.id()));
                continue;
            }
            Optional<Route> route = routes.computeIfAbsent(
                    new Journeys.Start(catalog.typeOf(vehicle), start),
                    s -> journeys.route(userId, s.type(), s.position(), mission.position(), lights));
            if (route.isEmpty()) {
                rejected.add(vehicle.id());
            } else if (follows) {
                followers.add(vehicle);
            } else {
                trips.add(new Trip(vehicle, start, route.get(), null));
            }
        }
        List<Trip> pickups = trips.stream().filter(t -> t.doctor != null).toList();
        if (!pickups.isEmpty() && !doctors.seemsAffordable(userId, pickups.stream().map(t -> t.vehicle.id()).toList())) {
            if (pickups.size() == trips.size() && followers.isEmpty()) {
                throw tooExpensive();
            }
            trips.removeAll(pickups);
            pickups.forEach(t -> rejected.add(t.vehicle.id()));
        }

        turnout.prepare(trips.stream().map(Trip::vehicle).filter(Vehicle::atStation).toList());
        List<Long> alarmed = new ArrayList<>();
        List<Long> queued = new ArrayList<>();
        tx.executeWithoutResult(status -> {
            // Wer gerade aus dem Verbund ausscheidet, wartet auf diese Alarmierung und ruft die Fahrzeuge danach ab.
            if (mission.allianceId() != null) {
                memberships.hold(userId);
            }
            // Immer in aufsteigender Reihenfolge sperren, sonst blockieren sich gegenläufige Umleitungen.
            Set<Long> sources = new TreeSet<>();
            trips.stream().map(t -> t.vehicle.missionId()).filter(Objects::nonNull).forEach(sources::add);
            followers.forEach(v -> sources.add(v.missionId()));
            Set<Long> locks = new TreeSet<>(sources);
            locks.add(missionId);
            Map<Long, Optional<Mission>> locked = new HashMap<>();
            locks.forEach(id -> locked.put(id, missions.lock(id)));
            requireOpen(locked.get(missionId), userId);
            Set<Long> left = new TreeSet<>();
            Instant alarmedAt = Sql.now();
            // Unter der Sperre der Wache, sonst stiege jemand in zwei Fahrzeuge zugleich.
            Set<Long> stations = trips.stream().map(t -> t.vehicle.buildingId()).collect(Collectors.toCollection(TreeSet::new));
            stations.forEach(buildings::lock);
            Set<Long> volunteers = new TreeSet<>(crews.volunteers(stations));
            Map<Long, List<Long>> draws = new TreeMap<>();
            Set<Long> manned = new HashSet<>();
            Map<Long, Turnout.Delay> delays = turnout.roll(trips.stream().map(Trip::vehicle).toList(), alarmedAt);
            Instant approved = requestAid(locked.get(missionId).orElseThrow(), userId, trips, alarmedAt);
            Map<Long, MilitaryAid.Ride> rides = new HashMap<>();
            for (Trip trip : trips) {
                Turnout.Delay delay = delays.get(trip.vehicle.id());
                Instant ready = delay == null ? alarmedAt : alarmedAt.plus(delay.untilDeparture());
                rides.put(trip.vehicle.id(), new MilitaryAid.Ride(trip.vehicle, trip.route,
                        approved != null && approved.isAfter(ready) && aid.needsAid(mission, trip.vehicle) ? approved : ready));
            }
            Map<Long, MilitaryAid.Ride> convoys = aid.convoys(List.copyOf(rides.values()));
            // Alle anderen fahren nacheinander los, das nächste zuerst.
            long gap = settings.getLong("speed.departGap");
            Map<Long, Long> waits = new HashMap<>();
            trips.stream().filter(t -> t.vehicle.arriveAt() == null && !convoys.containsKey(t.vehicle.id()))
                    .sorted(Comparator.comparingLong((Trip t) -> t.route.timeMs()).thenComparing(t -> t.vehicle.id()))
                    .forEach(t -> waits.put(t.vehicle.id(), gap * (before + waits.size())));
            rides.putAll(convoys);
            for (Trip trip : trips) {
                // Während der Routenberechnung kann sich die Lage geändert haben. Eine bloße neue Version, etwa weil direkt nach
                // dem Abruf die Rückfahrt begann, ist kein Hindernis.
                Vehicle current = vehicles.lock(trip.vehicle.id()).orElse(null);
                if (current == null || !sameSituation(trip.vehicle, current, missionId)
                        || fetchesDoctor(current) != (trip.doctor != null)) {
                    rejected.add(trip.vehicle.id());
                    continue;
                }
                if (current.crew() == 0 && (!current.atStation() || !volunteers.contains(current.buildingId()))) {
                    // Wird gerade ohne Leute zu einer anderen Wache überführt.
                    rejected.add(trip.vehicle.id());
                    continue;
                }
                Turnout.Delay delay = delays.get(trip.vehicle.id());
                MilitaryAid.Ride ride = rides.get(trip.vehicle.id());
                // Wer inzwischen losgefahren ist, hält nicht noch einmal an.
                Instant depart = ride.depart().plusSeconds(current.arriveAt() == null ? waits.getOrDefault(current.id(), 0L) : 0);
                Instant arrive = depart.plusMillis(ride.route().timeMs());
                if (!vehicles.tryUpdate(current, 3, missionId, trip.start, ride.route(), depart, arrive)) {
                    rejected.add(trip.vehicle.id());
                    continue;
                }
                if (trip.doctor != null) {
                    vehicles.setDoctorDue(current.id(), depart.plusMillis(trip.doctor));
                    jobs.schedule(DOCTOR_JOB, current.id(), depart.plusMillis(trip.doctor));
                }
                if (trip.vehicle.missionId() != null) {
                    missions.find(trip.vehicle.missionId()).ifPresent(m -> restocking.used(m, current));
                    missions.setVehicleState(trip.vehicle.missionId(), trip.vehicle.id(), "RELEASED");
                    left.add(trip.vehicle.missionId());
                }
                missions.assign(missionId, trip.vehicle.id(), alarmedAt, arrive);
                if (volunteers.contains(current.buildingId())) {
                    // Umgeleitet oder zurückgerufen behält es seine Leute.
                    if (current.atStation()) {
                        draws.computeIfAbsent(current.buildingId(), k -> new ArrayList<>()).add(current.id());
                        manned.add(current.id());
                    }
                    if (delay != null) {
                        manned.add(current.id());
                    }
                }
                radio.send(userId, trip.vehicle.id(), missionId, 3,
                        radio.line(delay == null || delay.kind() == Turnout.Kind.CREW || delay.kind() == Turnout.Kind.WATCH ? "texts.radio.accepted"
                                : delay.kind() == Turnout.Kind.DUTY ? "texts.radio.duty" : "texts.radio.turnout"));
                events.publishEvent(new VehicleChanged(userId, trip.vehicle.id()));
                alarmed.add(trip.vehicle.id());
            }
            draws.forEach((station, ids) -> {
                Turnout.Delay delay = Turnout.shared(delays, ids);
                turnout.attend(station, alarmedAt, delay, crews.draw(station, vehicles.findAll(ids),
                        delay != null && delay.kind() == Turnout.Kind.DUTY));
            });
            for (Vehicle vehicle : vehicles.findAll(alarmed)) {
                if (manned.contains(vehicle.id()) && !canLeave(vehicle)) {
                    // Erst zur Abfahrt steht fest, dass niemand mehr kommt.
                    jobs.schedule(NOT_READY_JOB, vehicle.id(), vehicle.departAt());
                    continue;
                }
                jobs.schedule(VehicleService.ARRIVE_JOB, vehicle.id(), vehicle.arriveAt());
                breakdowns.plan(mission, vehicle);
                if (manned.contains(vehicle.id())) {
                    crewReport.plan(vehicle, vehicle.departAt(), vehicle.arriveAt());
                }
            }
            for (Vehicle known : followers) {
                // Unter der Sperre beider Einsätze: Ist es dort noch gebunden?
                Vehicle vehicle = vehicles.lock(known.id()).orElseThrow();
                boolean full = !vehicle.nextMissionIds().contains(missionId)
                        && vehicle.nextMissionIds().size() >= settings.getLong("missions.followUps");
                if (!isElsewhere(vehicle, missionId) || !vehicle.onDutyFor(missionId) || !known.missionId().equals(vehicle.missionId()) || full) {
                    rejected.add(known.id());
                    continue;
                }
                vehicles.enqueue(vehicle.id(), missionId, lights);
                events.publishEvent(new VehicleChanged(userId, vehicle.id()));
                queued.add(vehicle.id());
            }
            left.forEach(id -> evaluate(id, alarmedAt));
            // Das Konto zuletzt sperren. Gleichzeitige Alarme sehen sonst alle dasselbe Guthaben.
            List<Long> paid = pickups.stream().map(t -> t.vehicle.id()).filter(alarmed::contains).toList();
            if (!paid.isEmpty() && !doctors.affordable(userId, paid)) {
                throw tooExpensive();
            }
            if (!alarmed.isEmpty() || !queued.isEmpty()) {
                missions.touch(missionId);
                events.publishEvent(new MissionUpdated(userId, missionId));
            }
        });
        return new AlarmResult(alarmed, queued, rejected);
    }

    /**
     * Zu zivilen Einsätzen rückt die Bundeswehr erst aus, wenn die Amtshilfe genehmigt ist. Den Antrag stellt die erste
     * Alarmierung, er gilt danach für alle.
     *
     * @return Zeitpunkt der Genehmigung, {@code null}, wenn keines dieser Fahrzeuge darauf wartet
     */
    private Instant requestAid(Mission mission, long userId, List<Trip> trips, Instant now) {
        if (trips.stream().noneMatch(t -> aid.needsAid(mission, t.vehicle))) {
            return null;
        }
        if (mission.aidUntil() != null) {
            return mission.aidUntil();
        }
        Instant approved = now.plus(aid.approval(userId, mission));
        missions.setAid(mission.id(), approved);
        missions.addReport(mission.id(), null, approved.isAfter(now)
                ? "Amtshilfe der Bundeswehr beantragt. Bis zur Genehmigung bleiben ihre Fahrzeuge stehen."
                : "Amtshilfe der Bundeswehr genehmigt.", now);
        return approved;
    }

    private ApiException tooExpensive() {
        return ApiException.conflict("Der Notarzt vom Krankenhaus kostet " + doctors.cost()
                + " Credits je Fahrzeug, dafür reicht dein Guthaben nicht.");
    }

    /** Auch wenn der Notarzt einer ehrenamtlichen Wache gerade mit einem anderen Fahrzeug unterwegs ist. */
    private boolean fetchesDoctor(Vehicle vehicle) {
        return doctors.needed(crews.withoutAbsentDoctor(vehicle));
    }

    /** Fahrzeuge derselben Wache fahren denselben Umweg. */
    private Optional<DoctorPickup.Detour> detour(Map<Journeys.Start, Optional<DoctorPickup.Detour>> known, Vehicle vehicle, LatLon start,
                                                 Mission mission, boolean lights) {
        return known.computeIfAbsent(new Journeys.Start(catalog.typeOf(vehicle), start),
                s -> doctors.route(vehicle, start, mission.position(), lights));
    }

    boolean canLeave(Vehicle vehicle) {
        return crews.canLeave(catalog.vehicleType(vehicle.typeId(), vehicle.drone()), vehicle.crew(), vehicle.trainings())
                || doctors.needed(vehicle);
    }

    /**
     * Eine Wache mit Ehrenamtlichen bekommt ihr Fahrzeug nicht besetzt: Es meldet sich über Funk ab, bleibt auf der Wache
     * und ist eine Weile nicht einsatzbereit. Aufgerufen, wenn es hätte abfahren sollen.
     */
    void notReady(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        if (known == null || known.status() != 3 || known.missionId() == null) {
            return;
        }
        tx.executeWithoutResult(status -> {
            missions.lock(known.missionId()).orElseThrow();
            buildings.lock(known.buildingId());
            Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
            Instant now = Sql.now();
            // Inzwischen abbestellt oder neu alarmiert?
            if (vehicle.status() != 3 || !known.missionId().equals(vehicle.missionId())
                    || vehicle.departAt() == null || vehicle.departAt().isAfter(now) || canLeave(vehicle)) {
                return;
            }
            missions.setVehicleState(vehicle.missionId(), vehicleId, "RELEASED");
            dropNext(vehicle);
            standDown(vehicle, now);
            evaluate(vehicle.missionId(), now);
        });
    }

    /**
     * Ein Fahrzeug bleibt auf dem Weg zum Einsatz liegen. Es gehört nicht mehr zum Einsatz, wartet auf die Pannenhilfe und fährt dann
     * zur Reparatur heim. Eine eigene Reserve desselben Typs fährt an seiner Stelle.
     */
    void breakDown(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        if (known == null || known.status() != 3 || known.missionId() == null) {
            return;
        }
        boolean[] lights = {true};
        Long reserve = tx.execute(status -> {
            Mission mission = missions.lock(known.missionId()).orElseThrow();
            buildings.lock(known.buildingId());
            Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
            Instant now = Sql.now();
            // Inzwischen angekommen, abbestellt oder woandershin unterwegs?
            if (mission.state() != State.OPEN || vehicle.status() != 3 || !known.missionId().equals(vehicle.missionId())
                    || !breakdowns.possible(mission, vehicle) || vehicle.departAt().isAfter(now) || !vehicle.arriveAt().isAfter(now)) {
                return null;
            }
            lights[0] = vehicle.route() == null || vehicle.route().emergency();
            missions.setVehicleState(mission.id(), vehicleId, "RELEASED");
            dropNext(vehicle);
            vehicles.setStaging(vehicleId, null);
            vehicles.update(vehicles.find(vehicleId).orElseThrow(), 6, null, vehicle.positionAt(now), null, null, null);
            vehicles.setSchoolTrip(vehicleId, true, null);
            Long replacement = restocking.strand(vehicles.find(vehicleId).orElseThrow(), now.plus(breakdowns.stranded()));
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
            radio.send(vehicle.userId(), vehicleId, mission.id(), 5, radio.line("texts.radio.breakdown"));
            missions.addReport(mission.id(), null, vehicle.callsign() + " ist auf der Anfahrt mit einer Panne liegen geblieben.", now);
            missions.touch(mission.id());
            evaluate(mission.id(), now);
            events.publishEvent(new MissionUpdated(mission.userId(), mission.id()));
            return replacement;
        });
        if (reserve != null) {
            try {
                if (!alarm(known.userId(), known.missionId(), Set.of(reserve), Busy.REJECT, lights[0]).alarmed().isEmpty()) {
                    missions.addReport(known.missionId(), null, "Das Reservefahrzeug " + vehicles.find(reserve).orElseThrow().callsign() + " springt ein.", Sql.now());
                    missions.touch(known.missionId());
                    events.publishEvent(new MissionUpdated(known.userId(), known.missionId()));
                }
            } catch (ApiException e) {
                // Der Einsatz ist eben zu Ende, oder der Routing-Dienst ist gestört. Der Spieler kann selbst nachalarmieren.
                log.debug("Reserve {} rückt nicht aus: {}", reserve, e.getMessage());
            }
        }
    }

    /** Es bleibt mangels Leuten auf seiner Wache. Wache und Fahrzeug müssen gesperrt sein. */
    @Transactional(propagation = Propagation.MANDATORY)
    void standDown(Vehicle vehicle, Instant now) {
        // Sollte es zu einem Bereitstellungsraum, gehört es jetzt wieder zur Wache.
        vehicles.setStaging(vehicle.id(), null);
        vehicles.update(vehicles.find(vehicle.id()).orElseThrow(), 2, null, buildings.find(vehicle.buildingId()).orElseThrow().position(),
                null, null, null);
        // Vor der Funkmeldung, damit sie nicht wie ein Sprechwunsch wirkt.
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        pause(vehicle, now);
        personnel.refresh(vehicle.id());
    }

    /** Meldet das Fahrzeug über Funk ab. Bis die Pause um ist, bleibt es auf der Wache im Status 6. */
    private void pause(Vehicle vehicle, Instant now) {
        Instant until = now.plus(Duration.ofMinutes(settings.getLong("volunteer.pauseMinutes")));
        vehicles.setUnavailable(vehicle.id(), until);
        radio.send(vehicle.userId(), vehicle.id(), vehicle.missionId(), 5,
                crewReport.text("texts.radio.notReady", vehicle));
        jobs.schedule(READY_AGAIN_JOB, vehicle.id(), until);
    }

    /** Die Pause nach {@link #notReady} ist um, der nächste Alarm kann es wieder versuchen. */
    @Transactional
    public void readyAgain(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        if (known == null) {
            return;
        }
        buildings.lock(known.buildingId());
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (vehicle.unavailableUntil() == null || vehicle.unavailableUntil().isAfter(Sql.now())) {
            return;
        }
        vehicles.setUnavailable(vehicleId, null);
        radio.markHandled(vehicleId);
        personnel.refresh(vehicleId);
        if (vehicles.find(vehicleId).orElseThrow().status() == 2) {
            radio.send(vehicle.userId(), vehicleId, null, 2, radio.line("texts.radio.readyAgain"));
        }
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
    }

    /** Gilt noch, wovon die Berechnung der Route ausging? Ein abbestellter Folgeeinsatz alarmiert nicht mehr. */
    private static boolean sameSituation(Vehicle before, Vehicle now, long missionId) {
        return now.onDutyFor(missionId) && before.status() == now.status() && (now.status() != 2 || before.position().equals(now.position())) && Objects.equals(before.missionId(), now.missionId())
                && (!before.nextMissionIds().contains(missionId) || now.nextMissionIds().contains(missionId));
    }

    /** Von hier aus fährt ein Fahrzeug zu einem weiteren Folgeeinsatz. */
    private static long lastStop(Vehicle vehicle) {
        List<Long> next = vehicle.nextMissionIds();
        return next.isEmpty() ? vehicle.missionId() : next.get(next.size() - 1);
    }

    private static boolean isIdle(Vehicle vehicle) {
        return vehicle.status() == 1 && vehicle.missionId() == null && vehicle.arriveAt() == null;
    }

    /**
     * Schickt ein frei gewordenes Fahrzeug zum nächsten Folgeeinsatz, der noch erreichbar ist, sonst zur Wache.
     * Die übrigen Folgeeinsätze bleiben vorgemerkt.
     */
    void followUp(long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).orElse(null);
        if (vehicle == null || !isIdle(vehicle)) {
            return;
        }
        for (long next : vehicle.nextMissionIds()) {
            try {
                if (!alarm(vehicle.userId(), next, Set.of(vehicleId), Busy.REJECT, vehicles.queuedWithLights(vehicleId, next)).alarmed().isEmpty()) {
                    return;
                }
            } catch (ApiException e) {
                if (e.status().is5xxServerError()) {
                    // Routing-Dienst gestört: Der Job versucht es später noch einmal.
                    throw e;
                }
                // Beendet oder nicht mehr freigegeben.
                log.debug("Folgeeinsatz {} entfällt: {}", next, e.getMessage());
            }
            if (!Boolean.TRUE.equals(tx.execute(status -> skip(vehicleId, next)))) {
                return;
            }
        }
        tx.executeWithoutResult(status -> {
            Vehicle current = vehicles.lock(vehicleId).orElseThrow();
            if (!isIdle(current)) {
                return;
            }
            // Inzwischen kann nichts dazugekommen sein: Weiteralarmieren geht nur aus einem Einsatz heraus.
            jobs.replaceUnique(VehicleService.RETURN_JOB, vehicleId, Sql.now());
            events.publishEvent(new VehicleChanged(current.userId(), vehicleId));
        });
    }

    /** Streicht einen nicht mehr erreichbaren Folgeeinsatz. @return false, wenn das Fahrzeug schon anders unterwegs ist */
    private boolean skip(long vehicleId, long missionId) {
        Vehicle current = vehicles.lock(vehicleId).orElseThrow();
        if (!isIdle(current)) {
            return false;
        }
        if (vehicles.dequeue(vehicleId, missionId)) {
            events.publishEvent(new MissionUpdated(current.userId(), missionId));
        }
        return true;
    }

    /** Streicht alle Folgeeinsätze eines gesperrten Fahrzeugs. */
    void dropNext(Vehicle vehicle) {
        vehicles.clearQueue(vehicle.id());
        vehicle.nextMissionIds().forEach(id -> events.publishEvent(new MissionUpdated(vehicle.userId(), id)));
    }

    private boolean dropFollowers(long missionId, Predicate<Vehicle> filter) {
        List<Vehicle> followers = vehicles.followersOf(missionId).stream().filter(filter).toList();
        boolean dropped = false;
        for (Vehicle vehicle : followers) {
            if (vehicles.dequeue(vehicle.id(), missionId)) {
                events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
                dropped = true;
            }
        }
        return dropped;
    }

    /** Bei einem anderen Einsatz auf Anfahrt oder vor Ort, aber nicht mit wartendem Patienten (Status 5). */
    private static boolean isElsewhere(Vehicle vehicle, long missionId) {
        return (vehicle.status() == 3 || vehicle.status() == 4) && vehicle.missionId() != null
                && vehicle.missionId() != missionId;
    }

    /**
     * Ruft Fahrzeuge zurück, egal ob noch auf Anfahrt oder schon vor Ort, und bestellt weiteralarmierte ab. Der
     * Besitzer eines freigegebenen Einsatzes darf auch fremde entlassen, sonst könnte ein abwesender Helfer den Einsatz blockieren.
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

    /**
     * Schickt alle eigenen Fahrzeuge heim, ohne die nichts fehlt. Wer jemanden versorgt, die Arbeit beschleunigt oder
     * zusätzliche Credits bringt, bleibt.
     *
     * @return Zahl der entlassenen Fahrzeuge
     */
    @Transactional
    public int recallSurplus(long userId, long missionId) {
        Mission mission = requireOpen(missions.lock(missionId), userId);
        if (mission.isUnclear()) {
            throw ApiException.conflict("Was hier gebraucht wird, zeigt sich erst, wenn das erste Fahrzeug eintrifft.");
        }
        Set<Long> surplus = surplus(mission, userId);
        Instant now = Sql.now();
        if (!surplus.isEmpty() && release(missionId, now, v -> surplus.contains(v.id()))) {
            evaluate(missionId, now);
        }
        return surplus.size();
    }

    private Set<Long> surplus(Mission mission, long userId) {
        List<PersonRepository.Person> people = persons.ofMission(mission.id());
        Set<Long> caring = people.stream().map(PersonRepository.Person::vehicleId).filter(Objects::nonNull).collect(Collectors.toSet());
        List<PersonRepository.Person> atScene = people.stream().filter(p -> switch (p.state()) {
            case WAITING, TREATING, READY -> true;
            default -> false;
        }).toList();
        Predicate<Vehicle> grounded = grounded(mission, new HashMap<>());
        Map<String, Integer> needs = PersonCare.needs(atScene);
        JsonNode requirements = PersonCare.withNeeds(mission.requirements(), needs);
        List<Vehicle> transported = people.isEmpty() ? List.of() : vehicles.transportedFrom(mission.id());
        List<Vehicle> staying = new ArrayList<>(vehicles.briefOfMission(mission.id()).stream().filter(v -> v.status() == 3 || v.atScene()).toList());
        // Der Notarzt, dem ein Rettungswagen entgegenfährt, steht nicht mehr im Bedarf und wird doch gebraucht.
        Set<Long> mine = vehicles.briefOfMission(mission.id()).stream().filter(v -> v.userId() == userId).map(Vehicle::id).collect(Collectors.toSet());
        long promised = atScene.stream().filter(p -> p.rendezvous() && mine.contains(p.vehicleId())).count();
        Set<Long> meeting = promised == 0 ? Set.of() : vehicles.briefOfMission(mission.id()).stream()
                .filter(v -> mine.contains(v.id()) && v.status() == 3 && v.arriveAt() != null && !catalog.vehicleType(v.typeId()).isAirborne()
                        && catalog.vehicleType(v.typeId()).hasRole(PersonCare.DOCTOR))
                .sorted(Comparator.comparing(Vehicle::arriveAt)).limit(promised).map(Vehicle::id).collect(Collectors.toSet());
        // Wer noch am längsten fährt, dreht zuerst um. Vor Ort gehen die zuletzt gekauften zuerst.
        List<Vehicle> candidates = staying.stream().filter(v -> v.userId() == userId && v.status() != 5 && v.postAt() == null && !caring.contains(v.id()) && !meeting.contains(v.id()))
                .sorted(Comparator.comparing((Vehicle v) -> v.status() != 3)
                        .thenComparing(v -> v.arriveAt() == null ? Instant.EPOCH : v.arriveAt(), Comparator.reverseOrder())
                        .thenComparing(Vehicle::id, Comparator.reverseOrder())).toList();
        Set<Long> result = new HashSet<>();
        double maxPump = settings.getDouble("missions.pumpMaxFactor");
        for (Vehicle vehicle : candidates) {
            List<Vehicle> rest = staying.stream().filter(v -> v.id() != vehicle.id()).toList();
            Catalog.VehicleType type = equipped(vehicle);
            boolean helps = mission.inPhases() && (type.capabilities().path("search").asInt() > 0 || type.capabilities().path("evac").asInt() > 0)
                    || missing(mission, rest).size() > missing(mission, staying).size()
                    || units(List.of(vehicle)).stream().anyMatch(MissionService::isCommand)
                    || rules.pumpSpeed(mission.requirements(), units(rest), maxPump) < rules.pumpSpeed(mission.requirements(), units(staying), maxPump);
            if (!rest.isEmpty() && !helps && lacking(mission, requirements, needs, atScene, rest, transported, grounded)
                    <= lacking(mission, requirements, needs, atScene, staying, transported, grounded)) {
                staying.remove(vehicle);
                result.add(vehicle.id());
            }
        }
        return result;
    }

    /** Wer von diesen gehen kann, ohne dass vor Ort danach mehr fehlt als jetzt. */
    Set<Long> dispensable(Mission mission, List<Vehicle> leaving) {
        List<PersonRepository.Person> people = persons.ofMission(mission.id());
        List<PersonRepository.Person> atScene = people.stream().filter(p -> switch (p.state()) {
            case WAITING, TREATING, READY -> true;
            default -> false;
        }).toList();
        Predicate<Vehicle> grounded = grounded(mission, new HashMap<>());
        Map<String, Integer> needs = PersonCare.needs(atScene);
        JsonNode requirements = PersonCare.withNeeds(mission.requirements(), needs);
        List<Vehicle> transported = people.isEmpty() ? List.of() : vehicles.transportedFrom(mission.id());
        List<Vehicle> staying = vehicles.atScene(mission.id());
        Set<Long> result = new HashSet<>();
        for (Vehicle vehicle : leaving) {
            List<Vehicle> rest = staying.stream().filter(v -> v.id() != vehicle.id()).toList();
            if (!vehicle.atScene() || lacking(mission, requirements, needs, atScene, rest, transported, grounded) <= lacking(mission, requirements, needs, atScene, staying, transported, grounded)) {
                staying = rest;
                result.add(vehicle.id());
            }
        }
        return result;
    }

    private long lacking(Mission mission, JsonNode requirements, Map<String, Integer> needs, List<PersonRepository.Person> atScene,
                         List<Vehicle> here, List<Vehicle> transported, Predicate<Vehicle> grounded) {
        // Erst muss jemand den Patienten behandeln, die Ablösung für den Hubschrauber entscheidet nur bei Gleichstand.
        return 1000 * status(mission.requirements().size(), requirements, needs, atScene, here, transported, standing(mission.id(), join(here, transported)))
                .stream().mapToLong(RequirementRule.Status::missing).sum() + stranded(grounded, atScene, here, true);
    }

    /** Gute Arbeit auf der Lagetafel verkürzt den Rest um diesen Anteil. Der Einsatz muss gesperrt sein. */
    void quicken(Mission mission, double part, Instant now) {
        long remaining = Math.round(mission.remainingAt(now) * (1 - part));
        if (mission.guard() || mission.inPhases() || remaining <= 0 || part <= 0) {
            return;
        }
        if (mission.workEndsAt() == null) {
            missions.pauseWork(mission.id(), remaining);
        } else {
            Instant endsAt = now.plusMillis(Math.round(remaining / mission.workSpeed()));
            missions.startWork(mission.id(), now, remaining, mission.workSpeed(), endsAt);
            // Der Job des früheren Endzeitpunkts läuft ins Leere.
            jobs.schedule(FINISH_JOB, mission.id(), endsAt);
        }
        events.publishEvent(new MissionUpdated(mission.userId(), mission.id()));
    }

    /** Lässt Fahrzeuge vor Abschluss einrücken und bestellt weiteralarmierte ab. Der Einsatz muss gesperrt sein. */
    boolean release(long missionId, Instant now, Predicate<Vehicle> filter) {
        List<Vehicle> list = vehicles.ofMission(missionId).stream().filter(filter).toList();
        Set<Long> volunteers = crews.volunteers(list.stream().map(Vehicle::buildingId).toList());
        int before = 0;
        Mission mission = list.isEmpty() ? null : missions.find(missionId).orElseThrow();
        for (Vehicle vehicle : list) {
            restocking.used(mission, vehicle);
            missions.setVehicleState(missionId, vehicle.id(), "RELEASED");
            if (vehicleService.release(vehicle, now, before)) {
                before++;
            }
            if (vehicle.departAt() != null && vehicle.departAt().isAfter(now)
                    && volunteers.contains(vehicle.buildingId()) && !canLeave(vehicle)) {
                // Sonst ließe sich mit Abbrechen und neuem Alarm so lange würfeln, bis genug Leute kommen.
                pause(vehicle, now);
            } else {
                radio.send(vehicle.userId(), vehicle.id(), missionId, 1, radio.line("texts.radio.aborted"));
            }
        }
        return dropFollowers(missionId, filter) || !list.isEmpty();
    }

    /** Halt am Krankenhaus beendet: Der Notarzt steigt zu und kostet Credits. Nach einem Abbruch vorher geschieht nichts. */
    @Transactional
    public void pickUpDoctor(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        if (known == null || known.doctorDue() == null || known.missionId() == null || known.doctorDue().isAfter(Sql.now())) {
            return;
        }
        missions.lock(known.missionId()).orElseThrow();
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (known.doctorDue().equals(vehicle.doctorDue()) && doctors.needed(vehicle)) {
            board(vehicle);
            missions.touch(vehicle.missionId());
            missions.find(vehicle.missionId()).ifPresent(m -> events.publishEvent(new MissionUpdated(m.userId(), m.id())));
        }
    }

    private Vehicle board(Vehicle vehicle) {
        vehicles.boardDoctor(vehicle.id());
        doctors.pay(vehicle);
        radio.send(vehicle.userId(), vehicle.id(), vehicle.missionId(), 3, radio.line("texts.radio.doctor"));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        return vehicles.find(vehicle.id()).orElseThrow();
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
        if (vehicle.doctorDue() != null && doctors.needed(vehicle)) {
            // Nach einem Stillstand des Servers kann dieser Job vor dem am Krankenhaus laufen.
            vehicle = board(vehicle);
        }
        LatLon position = vehicle.positionAt(vehicle.arriveAt());
        Chases.Pursuit pursuit = mission.flight() == null ? null
                : chases.pursue(mission.flight(), position, pursuing(missionId).size(), lights(vehicle), now).orElse(null);
        if (pursuit != null && mission.flight().over()) {
            // Der Wagen ist inzwischen weitergefahren und steht jetzt woanders.
            catchUp(vehicle, missionId, position, pursuit);
            return;
        }
        if (pursuit == null) {
            vehicles.update(vehicle, 4, missionId, position, null, null, null);
        } else {
            vehicles.update(vehicle, 4, missionId, position, pursuit.route(), pursuit.departAt(), pursuit.arriveAt());
        }
        missions.arrived(missionId, vehicleId, vehicle.departAt(), vehicle.arriveAt());
        radio.send(vehicle.userId(), vehicleId, missionId, 4, radio.line("texts.radio.arrived"));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        events.publishEvent(new VehicleArrived(vehicle.userId(), vehicleId, missionId));
        missions.markArrival(missionId, vehicle.arriveAt());
        surprises.reveal(calls.reveal(missions.find(missionId).orElseThrow(), now), now);
        evaluate(missionId, now);
    }

    private boolean lights(Vehicle vehicle) {
        return catalog.vehicleType(vehicle.typeId()).hasLights();
    }

    private List<Vehicle> pursuing(long missionId) {
        return vehicles.atScene(missionId).stream().filter(v -> v.route() != null).toList();
    }

    private void catchUp(Vehicle vehicle, long missionId, LatLon position, Chases.Pursuit pursuit) {
        missions.departed(missionId, vehicle.id(), vehicle.departAt());
        vehicles.update(vehicle, 3, missionId, position, pursuit.route(), pursuit.departAt(), pursuit.arriveAt());
        jobs.schedule(VehicleService.ARRIVE_JOB, vehicle.id(), pursuit.arriveAt());
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
    }

    /** Verfolgungsfahrt: Der Wagen fährt los, gibt am Ende seines Wegs auf, oder die Adresse des Halts fehlt noch. */
    public void chase(long missionId) {
        Mission mission = missions.find(missionId).filter(m -> m.state() == State.OPEN).orElse(null);
        if (mission == null) {
            return;
        }
        if (mission.flight() != null && mission.flight().over()) {
            locations.at(mission.position()).ifPresent(place -> tx.executeWithoutResult(status -> missions.lock(missionId)
                    .filter(m -> m.state() == State.OPEN).ifPresent(m -> {
                        missions.setAddress(missionId, place.address());
                        events.publishEvent(new MissionUpdated(m.userId(), missionId));
                    })));
            return;
        }
        if (!Chases.isPending(mission)) {
            return;
        }
        // Der Weg entsteht vor der Transaktion.
        Route way = mission.flight() == null ? chases.flee(mission.position()).orElse(null) : null;
        tx.executeWithoutResult(status -> {
            Instant now = Sql.now();
            Mission current = missions.lock(missionId).filter(m -> m.state() == State.OPEN && Chases.isPending(m)).orElse(null);
            if (current == null) {
                return;
            }
            if (current.flight() == null && way != null) {
                Flight flight = new Flight(way, now, now.plusMillis(way.timeMs()), false);
                missions.setFlight(missionId, flight);
                missions.addReport(missionId, null, "Der Fahrer gibt Gas und flüchtet. Die Streifen nehmen die Verfolgung auf.", now);
                jobs.schedule(CHASE_JOB, missionId, flight.arriveAt());
                int place = 0;
                for (Vehicle vehicle : vehicles.atScene(missionId)) {
                    Chases.Pursuit pursuit = chases.pursue(flight, vehicle.positionAt(now), place++, lights(vehicle), now).orElseThrow();
                    vehicles.update(vehicle, vehicle.status(), missionId, vehicle.positionAt(now), pursuit.route(), pursuit.departAt(), pursuit.arriveAt());
                    events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
                }
                events.publishEvent(new MissionUpdated(current.userId(), missionId));
            } else if (current.flight() == null || !current.flight().arriveAt().isAfter(now)) {
                missions.setPhases(missionId, current.phases().stream().map(p -> p.kind() == Phase.Kind.CHASE ? p.done() : p).toList());
                missions.addReport(missionId, null, "Der Fahrer gibt auf und hält von selbst an.", now);
                halt(current, now);
                evaluate(missionId, now);
            }
        });
    }

    /** Der flüchtende Wagen steht. Wer nicht direkt hinter ihm war, fährt noch bis zu ihm. */
    private void halt(Mission mission, Instant now) {
        if (mission.flight() == null) {
            return;
        }
        long id = mission.id();
        Flight flight = mission.flight().stopped(now);
        missions.setFlight(id, flight);
        LatLon end = flight.positionAt(flight.arriveAt());
        for (Vehicle vehicle : vehicles.atScene(id)) {
            LatLon position = vehicle.positionAt(now);
            Chases.Pursuit rest = vehicle.status() == 5 ? null : chases.pursue(flight, position, 0, lights(vehicle), now).orElse(null);
            if (rest != null) {
                catchUp(vehicle, id, position, rest);
            } else {
                vehicles.update(vehicle, vehicle.status(), id, end, null, null, null);
                events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
            }
        }
        jobs.schedule(CHASE_JOB, id, now);
    }

    /**
     * Verteilt Fahrzeuge auf Personen und startet oder pausiert die Abarbeitung, je nachdem ob alle Anforderungen
     * vor Ort erfüllt sind. Ist sie schon fertig, endet der Einsatz, sobald niemand mehr auf den Transport wartet.
     * Der Einsatz muss gesperrt sein.
     */
    void evaluate(long missionId, Instant now) {
        Mission mission = missions.find(missionId).orElseThrow();
        boards.refresh(mission, now);
        if (!Chases.isPending(mission)) {
            care.update(missionId, now);
        }
        // Der Job mission.finish kann sich verspäten. Dann ist die Arbeit trotzdem getan und ruht nicht mit Rest 0.
        boolean due = mission.workEndsAt() != null && !mission.workEndsAt().isAfter(now);
        if (due || isWorkDone(mission)) {
            if (mission.flares()) {
                fireWatch.flareUp(missionId, now);
            } else if (!care.anyAtScene(missionId) && !extraEnroute(mission)) {
                conclude(mission, now);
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
        List<Vehicle> counting = new ArrayList<>(vehicles.atScene(missionId));
        counting.addAll(without(vehicles.transportedFrom(missionId), counting));
        List<Unit> units = units(missionId, counting);
        boolean fulfilled = !counting.isEmpty() && isFulfilled(mission, units);
        // Eine Absicherung dauert, so lange sie angesetzt ist.
        double speed = mission.guard() ? 1 : rules.pumpSpeed(mission.requirements(), units, settings.getDouble("missions.pumpMaxFactor"))
                * users.workTempo() * depot.workFactor(mission) * airFactor(mission, units) * (mission.global() ? 1 : boosters.factor(mission.userId(), BoosterService.Kind.WORK));
        if (mission.flight() == null && !counting.isEmpty() && Chases.isPending(mission)) {
            jobs.scheduleUnique(CHASE_JOB, missionId, now);
        }
        if (mission.inPhases()) {
            boolean chased = Chases.isPending(mission);
            mission = advance(mission, units, fulfilled, speed, now);
            if (chased && !Chases.isPending(mission)) {
                halt(mission, now);
                evaluate(missionId, now);
                return;
            }
            if (mission.inPhases()) {
                events.publishEvent(new MissionUpdated(mission.userId(), missionId));
                return;
            }
        }
        if (fulfilled && (mission.workEndsAt() == null || speed != mission.workSpeed())) {
            long remaining = mission.remainingAt(now);
            long millis = Math.round(remaining / speed);
            Instant endsAt = now.plusMillis(millis);
            missions.startWork(missionId, now, remaining, speed, endsAt);
            // Der Job eines früheren Endzeitpunkts läuft ins Leere.
            jobs.schedule(FINISH_JOB, missionId, endsAt);
            if (mission.reinforcement() != null) {
                jobs.scheduleUnique(MissionDevelopment.REINFORCE_JOB, missionId, now.plusMillis(Math.round(
                        millis * ThreadLocalRandom.current().nextDouble(0.2, 0.7))));
            }
        } else if (!fulfilled && mission.workEndsAt() != null) {
            missions.pauseWork(missionId, mission.remainingAt(now));
        } else {
            missions.touch(missionId);
        }
        events.publishEvent(new MissionUpdated(mission.userId(), missionId));
    }

    boolean hasBreathingSupply(Mission mission) {
        return mission.extras().contains(Extra.BREATHING) && !missing(mission, present(mission.id())).contains(Extra.BREATHING);
    }

    /** Mit Atemschutz-Nachschub vor Ort wartet kein Trupp auf volle Flaschen. */
    private double airFactor(Mission mission, List<Unit> units) {
        return mission.extras().contains(Extra.BREATHING) && units.stream().anyMatch(u -> Extra.BREATHING.helps(u.type()))
                ? 1 + settings.getDouble("missions.breathingSpeed") : 1;
    }

    /** Treibt die Abschnitte vor der Arbeit voran. @return neuer Stand des Einsatzes */
    private Mission advance(Mission mission, List<Unit> units, boolean fulfilled, double speed, Instant now) {
        long id = mission.id();
        Phases.Progress progress = phases.advance(mission.phases(), units, fulfilled, speed, now);
        if (progress.phases().equals(mission.phases())) {
            missions.touch(id);
        } else {
            missions.setPhases(id, progress.phases());
        }
        progress.finished().forEach(kind -> missions.addReport(id, null, kind.report(), now));
        if (progress.next() != null) {
            // Der Job eines früheren Endzeitpunkts läuft ins Leere.
            jobs.schedule(PHASE_JOB, id, progress.next());
        }
        return missions.find(id).orElseThrow();
    }

    /** Ein Abschnitt vor der Arbeit ist womöglich zu Ende. */
    @Transactional
    public void phase(long missionId) {
        Instant now = Sql.now();
        missions.lock(missionId).filter(m -> m.state() == State.OPEN && m.phases().stream()
                .anyMatch(p -> p.endsAt() != null && !p.endsAt().isAfter(now))).ifPresent(m -> evaluate(missionId, now));
    }

    /** Ist Hilfe unterwegs, die noch zusätzliche Credits bringt? Dann wartet der Abschluss auf sie. */
    private boolean extraEnroute(Mission mission) {
        if (mission.global() || mission.extras().isEmpty()) {
            return false;
        }
        List<Vehicle> assigned = vehicles.briefOfMission(mission.id());
        return missing(mission, assigned.stream().filter(Vehicle::atScene).toList()).stream()
                .anyMatch(e -> assigned.stream().anyMatch(v -> v.status() == 3 && e.helps(equipped(v))));
    }

    /** Willkommene Hilfe, die weder diese Fahrzeuge noch abgesetzte Abrollbehälter bringen. */
    private List<Extra> missing(Mission mission, List<Vehicle> present) {
        List<Unit> standing = mission.extras().isEmpty() ? List.of() : standing(mission.id(), present);
        return mission.extras().stream().filter(e -> present.stream().noneMatch(v -> e.helps(equipped(v))) && standing.stream().noneMatch(u -> e.helps(u.type()))).toList();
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
        if (mission.flares()) {
            fireWatch.flareUp(missionId, now);
        }
        if (mission.flares() || care.anyAtScene(missionId) || extraEnroute(mission)) {
            missions.finishWork(missionId);
            events.publishEvent(new MissionUpdated(mission.userId(), missionId));
        } else {
            conclude(mission, now);
        }
    }

    /** Ein Booster für die Einsatzgeschwindigkeit beginnt oder endet, laufende Abarbeitungen rechnen mit dem neuen Tempo weiter. */
    void applyBooster(long boosterId) {
        applyPace(boosters.find(boosterId).map(boosters::reached).orElse(List.of()));
    }

    void applyPace(List<Long> users) {
        for (long missionId : missions.inWork(users)) {
            tx.executeWithoutResult(status -> missions.lock(missionId)
                    .filter(m -> m.state() == State.OPEN && (m.workEndsAt() != null || m.inPhases()))
                    .ifPresent(m -> evaluate(missionId, Sql.now())));
        }
    }

    /** Die Abarbeitungszeit ist abgelaufen, höchstens Personen warten noch. */
    static boolean isWorkDone(Mission mission) {
        return mission.workRemainingMs() == 0 && mission.workEndsAt() == null;
    }

    /** Fahrzeuge am Einsatzort und solche, die von dort gerade jemanden wegbringen. */
    private List<Vehicle> present(long missionId) {
        List<Vehicle> result = new ArrayList<>(vehicles.atScene(missionId));
        result.addAll(without(vehicles.transportedFrom(missionId), result));
        return result;
    }

    /** Haben fremde Fahrzeuge die Arbeit miterledigt oder schon jemanden weggebracht? Dann steht ihnen ein Anteil zu. */
    boolean isOwedToOthers(Mission mission) {
        return (isWorkDone(mission) ? present(mission.id()) : vehicles.transportedFrom(mission.id())).stream()
                .anyMatch(v -> v.userId() != mission.userId())
                || isWorkDone(mission) && containers.ofMission(mission.id()).stream().anyMatch(c -> c.userId() != mission.userId());
    }

    /**
     * Mehr Credits, wenn ein Zugführer größere Einsätze von einem Einsatzleitwagen aus führt. Globale Großschadenslagen haben feste
     * Beträge.
     */
    private long leadership(Mission mission) {
        double bonus = settings.getDouble("missions.leaderBonus");
        if (mission.global() || bonus == 0) {
            return 0;
        }
        List<Unit> units = units(present(mission.id()));
        boolean led = units.size() >= settings.getLong("missions.leaderVehicles") && units.stream().anyMatch(MissionService::isCommand);
        return led ? Math.round(mission.credits() * bonus) : 0;
    }

    static boolean isCommand(Unit unit) {
        return (unit.type().hasRole("ELW1") || unit.type().hasRole("ELW2")) && unit.trainings().getOrDefault(Catalog.PLATOON_LEADER, 0) > 0;
    }

    /** Zuschlag für Hilfe, ohne die es auch gegangen wäre. */
    private long extraCredits(Mission mission) {
        if (mission.extras().isEmpty() || mission.global()) {
            return 0;
        }
        int helped = mission.extras().size() - missing(mission, present(mission.id())).size();
        return Math.round(mission.credits() * settings.getDouble("missions.extraBonus") * helped);
    }

    /** Der Zoll wird ab und zu fündig, dann gibt es eine Prämie. */
    private long seizure(Mission mission, Instant now) {
        if (!mission.org().equals("customs") || mission.global() || mission.credits() == 0
                || ThreadLocalRandom.current().nextDouble() >= settings.getDouble("customs.findShare")) {
            return 0;
        }
        long bonus = Math.round(mission.credits() * settings.getDouble("customs.findBonus") * ThreadLocalRandom.current().nextDouble(0.5, 1.5));
        if (bonus > 0) {
            missions.addReport(mission.id(), null, "Sicherstellung: Der Zoll hat etwas gefunden. Prämie: "
                    + String.format(java.util.Locale.GERMAN, "%,d", bonus) + " Credits.", now);
        }
        return bonus;
    }

    /** Schließt einen gesperrten Einsatz mit Vergütung ab. */
    void complete(Mission mission, Instant now) {
        complete(mission, now, false, 1, false);
    }

    /** Die Arbeit ist getan. Nur dann folgen auf einen Brand Brandwache oder Nachschau, nicht beim Aufräumen durch Team oder Update. */
    private void conclude(Mission mission, Instant now) {
        complete(mission, now, false, 1, true);
    }

    /**
     * @param early vor der Ankunft: Auch Fahrzeuge auf dem Weg dorthin zählen für die Aufteilung
     * @param part  verdienter Teil der Vergütung, 1 nach getaner Arbeit
     * @param watch ob danach Brandwache oder Nachschau folgen können
     */
    private void complete(Mission mission, Instant now, boolean early, double part, boolean watch) {
        long missionId = mission.id();
        care.clearPosts(missionId, now);
        long led = leadership(mission);
        long bonus = led + extraCredits(mission) + depot.credits(mission) + (part < 1 ? 0 : seizure(mission, now)) + boards.bonus(mission, now);
        Map<Long, Long> shares = boosters.boosted(shares(mission, Math.round((mission.credits() + bonus) * part), led > 0, early));
        int before = 0;
        List<Vehicle> there = vehicles.ofMission(missionId);
        Vehicle guard = watch ? fireWatch.guard(mission, there).orElse(null) : null;
        for (Vehicle vehicle : there) {
            restocking.used(mission, vehicle);
            missions.setVehicleState(missionId, vehicle.id(), "RELEASED");
            if (guard != null && vehicle.id() == guard.id()) {
                continue;
            }
            if (vehicleService.release(vehicle, now, before)) {
                before++;
            }
            radio.send(vehicle.userId(), vehicle.id(), null, 1, radio.line("texts.radio.finished"));
        }
        dropFollowers(missionId, v -> true);
        missions.close(missionId, State.DONE, now);
        if (guard != null) {
            keepWatch(mission, guard, now);
        } else if (watch) {
            fireWatch.later(mission, now);
        }
        treasury.income(shares, (mission.global() ? "Globale Großschadenslage: " : mission.isAllianceEvent() ? "Verbandsevent: " : mission.major() ? "Großlage: " : "Einsatz: ") + mission.keyword()
                        + (part < 1 ? " (Update, " + Math.round(100 * part) + " %)" : ""), "mission",
                missionId);
        events.publishEvent(new MissionFinished(mission.userId(), mission.allianceId(), mission.global(), missionId, true, shares));
    }

    /** Ein Löschfahrzeug bleibt nach dem Brand stehen und hat damit gleich den nächsten Auftrag. */
    private void keepWatch(Mission fire, Vehicle vehicle, Instant now) {
        MissionTemplate template = fireWatch.watch();
        long credits = reward(template.credits());
        // Patienten gibt es hier nicht, darum muss anders als bei create kein Austritt aus dem Verbund warten.
        long id = missions.insert(fire.userId(), template, credits, fire.position(), fire.address(), now, null, null, null);
        missions.bind(id, template.durationSeconds(), credits);
        missions.followStation(id, fire.id());
        missions.assign(id, vehicle.id(), now, now);
        missions.arrived(id, vehicle.id(), now, now);
        vehicles.update(vehicle, 4, id, vehicle.positionAt(now), null, null, null);
        missions.addReport(id, null, "Brandwache nach dem Einsatz „" + fire.keyword() + "“.", now);
        jobs.schedule(EXPIRE_JOB, id, now.plus(EXPIRE_CHECK));
        // Ruft der Spieler die Brandwache zurück, bleibt sie nicht lange leer stehen.
        jobs.replaceUnique(FireWatch.FLARE_JOB, id, now.plusSeconds(60 * settings.getLong("watch.patienceMinutes")));
        events.publishEvent(new MissionCreated(fire.userId(), id));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        evaluate(id, now);
    }

    /** Legt fest, ob nach diesem Brand ein Löschfahrzeug als Brandwache bleibt. */
    @Transactional
    public void setFireWatch(long userId, long missionId, boolean on) {
        Mission mission = missions.lock(missionId).filter(m -> m.state() == State.OPEN && m.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (!fireWatch.applies(mission)) {
            throw ApiException.conflict("Nach diesem Einsatz gibt es keine Brandwache.");
        }
        missions.setFireWatch(missionId, on);
        events.publishEvent(new MissionUpdated(userId, missionId));
    }

    /**
     * Teilt die Vergütung auf. Der Besitzer eines freigegebenen Einsatzes behält einen festen Anteil, der Rest geht
     * nach Zahl der Fahrzeuge an alle Beteiligten, ihn eingeschlossen. Bei Großlagen gibt es keinen festen Anteil.
     * In der Reihenfolge ihrer Ankunft zählen nur Fahrzeuge, die noch etwas zu den Anforderungen oder zur Versorgung
     * der Personen beitrugen. Sonst lohnte es sich, überzählige mitzuschicken. Bringt ein Zugführer mehr Credits ({@code led}),
     * zählt auch das erste Fahrzeug, von dem aus einer führt.
     */
    private Map<Long, Long> shares(Mission mission, long credits, boolean led, boolean early) {
        if (mission.allianceId() == null && !mission.global()) {
            return Map.of(mission.userId(), credits);
        }
        List<Vehicle> present = present(mission.id());
        List<Long> order = missions.arrivalOrder(mission.id());
        present.sort(Comparator.comparingInt(v -> order.indexOf(v.id())));
        if (early) {
            present.addAll(without(vehicles.briefOfMission(mission.id()), present));
            present.addAll(without(vehicles.followersOf(mission.id()), present));
        }
        Map<String, Integer> needs = PersonCare.allNeeds(persons.ofMission(mission.id()));
        Map<Long, Integer> counts = new TreeMap<>();
        // Social-Media-Konten helfen mit, nehmen den anderen aber nichts weg.
        List<Dropped> dropped = containers.ofMission(mission.id());
        Set<Long> social = users.social(Stream.concat(present.stream().map(Vehicle::userId), dropped.stream().map(Dropped::userId))
                .collect(Collectors.toSet()));
        List<Extra> open = new ArrayList<>(mission.extras());
        List<Unit> used = new ArrayList<>();
        long before = 0;
        boolean leaderOpen = led;
        // Behandlungsplätze zählen, bis sie zusammen für alle Patienten reichen.
        long bedless = persons.ofMission(mission.id()).stream().filter(p -> p.kind() == PersonRepository.Kind.PATIENT).count();
        List<Helper> helpers = new ArrayList<>(present.stream().map(v -> new Helper(v.userId(), plain(v), postPlaces(v))).toList());
        // Ein abgesetzter Behälter zählt wie ein Fahrzeug. Zuletzt, damit niemand mit ihm andere verdrängt.
        dropped.forEach(c -> helpers.add(new Helper(c.userId(), standing(c), 0)));
        for (Helper helper : helpers) {
            used.add(helper.unit);
            long after = rules.evaluate(mission.requirements(), used).stream()
                    .mapToLong(s -> Math.min(s.present(), s.required())).sum()
                    + PersonCare.covered(needs, used.stream().map(Unit::type).toList());
            boolean extra = open.removeIf(e -> e.helps(helper.unit.type()));
            boolean leads = leaderOpen && isCommand(used.get(used.size() - 1));
            leaderOpen &= !leads;
            boolean post = helper.postPlaces > 0 && bedless > 0;
            bedless -= helper.postPlaces;
            if (after > before || leads || extra || post) {
                if (!social.contains(helper.userId)) {
                    counts.merge(helper.userId, 1, Integer::sum);
                }
                before = after;
            } else {
                used.remove(used.size() - 1);
            }
        }
        if (mission.global() && counts.isEmpty()) {
            // Wer sie gestartet hat, bekommt nichts, wenn niemand geholfen hat.
            return Map.of();
        }
        return split(credits, mission.major() ? 0 : settings.getDouble("alliance.ownerShare"),
                mission.userId(), counts);
    }

    /** @param postPlaces Plätze seines Behandlungsplatzes, ohne einen 0 */
    private record Helper(long userId, Unit unit, int postPlaces) {
    }

    /** Für die Aufteilung zählt ein Behandlungsplatz für sich und nicht als viele Rettungswagen. */
    private Unit plain(Vehicle v) {
        return units(List.of(v.postAt() == null ? v : v.withoutPost())).get(0);
    }

    private int postPlaces(Vehicle v) {
        return v.post() ? catalog.vehicleType(v.typeId()).treatmentPlaces() : 0;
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
        if (mission.global()) {
            // Niemand ist allein zuständig. Stehen gebliebene Fahrzeuge dürfen die nächste Lage nicht aufhalten.
            if (mission.workEndsAt() != null) {
                return mission.workEndsAt().plusSeconds(60);
            }
            if (isWorkDone(mission)) {
                // Die Anforderungen waren erfüllt. Wer noch auf Versorgung wartet, kostet die Helfer nicht ihre Vergütung.
                care.keepOnPosts(missionId, now);
                care.dismissAll(missionId);
                complete(mission, now);
            } else {
                abort(mission, now);
            }
            return null;
        }
        if (isWorkedOn(mission)) {
            return now.plus(EXPIRE_CHECK);
        }
        Instant due = missions.lastActivity(missionId).plus(Duration.ofHours(settings.getLong(mission.major()
                ? "alliance.majorExpireHours" : mission.allianceId() != null ? "missions.sharedExpireHours" : "missions.expireHours")));
        if (due.isAfter(now)) {
            // Freigeben, Zurückziehen und die Einstellungen verschieben die Frist, darum spätestens stündlich nachsehen.
            Instant next = now.plus(EXPIRE_CHECK);
            return due.isBefore(next) ? due : next;
        }
        missions.close(missionId, State.EXPIRED, now);
        events.publishEvent(new MissionFinished(mission.userId(), mission.allianceId(), mission.global(), missionId, false, Map.of()));
        return null;
    }

    private boolean isWorkedOn(Mission mission) {
        return vehicles.anyOfMission(mission.id()) || !vehicles.followersOf(mission.id()).isEmpty()
                || mission.workEndsAt() != null || isWorkDone(mission) && care.anyAtScene(mission.id());
    }

    /**
     * Beendet einen Einsatz, um den sich niemand kümmert.
     *
     * @return ob er offen bleibt, weil noch jemand daran arbeitet
     */
    @Transactional
    public boolean dropIdle(long missionId) {
        Mission mission = missions.lock(missionId).filter(m -> m.state() == State.OPEN).orElse(null);
        if (mission == null) {
            return false;
        }
        if (isWorkedOn(mission)) {
            return true;
        }
        abort(mission, Sql.now());
        return false;
    }

    /**
     * Beendet einen gesperrten Einsatz nach einem Update. Bezahlt wird die geleistete Arbeit, sonst lohnte es sich, kurz vorher viele
     * Einsätze zu sammeln und nur je ein Fahrzeug loszuschicken.
     */
    void wrapUp(Mission mission, Instant now) {
        double done = earned(mission, now);
        boolean assigned = vehicles.anyOfMission(mission.id()) || !vehicles.followersOf(mission.id()).isEmpty();
        double enroute = assigned ? settings.getLong("updates.enrouteShare") / 100.0 : 0;
        double share = Math.max(done, enroute);
        if (share <= 0) {
            abort(mission, now);
            return;
        }
        care.dismissAll(mission.id());
        complete(mission, now, enroute > done, share, false);
    }

    /**
     * Welcher Teil der Vergütung ist verdient? Abschnitte wie eine Gleissperrung schafft schon das erste Fahrzeug, sie zählen darum
     * nur, wenn alle nötigen Kräfte da sind oder waren. Nach einer Verschärfung gilt das für die neue Lage.
     */
    private double earned(Mission mission, Instant now) {
        if (isWorkDone(mission)) {
            return 1;
        }
        List<Vehicle> present = present(mission.id());
        long work = phases.workAfter(mission.phases(), mission.durationSeconds());
        if (present.isEmpty() || !mission.begun() && !isFulfilled(mission, units(mission.id(), present))) {
            return 0;
        }
        double done = mission.doneAt(now, work);
        return done < MIN_DONE ? 0 : done;
    }

    /** Fahrzeuge vor Ort samt abgesetzten Behältern. */
    private List<Unit> units(long missionId, List<Vehicle> present) {
        List<Unit> units = new ArrayList<>(units(present));
        units.addAll(standing(missionId, present));
        return units;
    }

    private boolean isFulfilled(Mission mission, List<Unit> units) {
        return rules.evaluate(mission.requirements(), units).stream().allMatch(s -> s.missing() == 0);
    }

    /** Bricht einen gesperrten Einsatz ohne Vergütung ab. */
    void abort(Mission mission, Instant now) {
        care.keepOnPosts(mission.id(), now);
        care.clearPosts(mission.id(), now);
        care.dismissAll(mission.id());
        release(mission.id(), now, v -> true);
        missions.close(mission.id(), State.EXPIRED, now);
        events.publishEvent(new MissionFinished(mission.userId(), mission.allianceId(), mission.global(), mission.id(), false, Map.of()));
    }

    /** Zeit bis zur Ankunft aller freien und anderswo gebundenen eigenen Fahrzeuge samt Ausrückzeit, schnellstes zuerst. */
    public List<TravelTime> travelTimes(long userId, long missionId, boolean lights) {
        Mission mission = requireOpen(missions.find(missionId), userId);
        Instant now = Sql.now();
        List<Vehicle> free = vehicles.ofUser(userId).stream()
                .filter(v -> v.isAvailableFor(missionId) || isElsewhere(v, missionId) && v.onDutyFor(missionId))
                .filter(v -> inReach(v, v.positionAt(now), mission)).toList();
        List<Journeys.TravelTime> times = journeys.times(userId, free.stream().map(v -> new Journeys.Start(
                catalog.typeOf(v), v.positionAt(now))).toList(), mission.position(), lights);
        Map<Long, Duration> delays = turnout.expected(free, now);
        // Ohne Antrag gilt die volle Wartezeit.
        long approval = mission.aidUntil() == null ? aid.approval(userId, mission).toSeconds()
                : Math.max(0, Duration.between(now, mission.aidUntil()).toSeconds());
        Map<Journeys.Start, Optional<DoctorPickup.Detour>> detours = new HashMap<>();
        List<TravelTime> result = new ArrayList<>();
        for (int i = 0; i < free.size(); i++) {
            Vehicle vehicle = free.get(i);
            Journeys.TravelTime time = times.get(i);
            if (time != null && fetchesDoctor(vehicle)) {
                time = detour(detours, vehicle, vehicle.positionAt(now), mission, lights)
                        .map(d -> new Journeys.TravelTime(d.route().timeMs() / 1000, Math.round(d.route().distance()))).orElse(null);
            }
            if (time != null) {
                long delay = delays.getOrDefault(free.get(i).id(), Duration.ZERO).toSeconds();
                if (aid.needsAid(mission, vehicle)) {
                    delay = Math.max(delay, approval);
                }
                result.add(new TravelTime(free.get(i).id(), time.seconds() + delay, time.meters()));
            }
        }
        result.sort(java.util.Comparator.comparingLong(TravelTime::seconds));
        return result;
    }

    /** Bodenfahrzeuge nur bis zu einer festen Luftlinie, bei globalen Lagen auf Wunsch unbegrenzt. Luftfahrzeuge und THW über die ganze Karte. */
    private boolean inReach(Vehicle vehicle, LatLon from, Mission mission) {
        long km = settings.getLong(mission.global() ? "global.maxRoadKm" : "missions.maxRoadKm");
        return catalog.vehicleType(vehicle.typeId()).isNationwide() || mission.global() && km == 0
                || LocationFinder.distance(from, mission.position()) <= km * 1000;
    }

    public Optional<MissionView> view(long missionId) {
        return missions.find(missionId).filter(m -> m.state() == State.OPEN).map(this::toView);
    }

    /** Für das Team: die tatsächliche Lage, auch wenn der Spieler sie noch nicht kennt. */
    Optional<MissionView> fullView(long missionId) {
        return missions.find(missionId).filter(m -> m.state() == State.OPEN).map(this::toFullView);
    }

    /** Eigene Einsätze, die des Verbunds und globale Großlagen. */
    public List<MissionView> openVisibleTo(long userId) {
        return missions.openVisibleTo(userId).stream().map(this::toView).toList();
    }

    private MissionView toView(Mission m) {
        return m.isUnclear() ? toCallView(m) : m.global() ? toFullView(m).anonymous() : toFullView(m);
    }

    /** Alles richtet sich nach der Einstufung. So bleibt eine falsche bis zur ersten Ankunft unbemerkt. */
    private MissionView toCallView(Mission m) {
        EmergencyCalls.Option chosen = m.call().chosen();
        List<Vehicle> assigned = vehicles.briefOfMission(m.id());
        List<Vehicle> followers = vehicles.followersOf(m.id());
        LatLon position = EmergencyCalls.knownPosition(m);
        JsonNode requirements = chosen == null ? JsonNodeFactory.instance.arrayNode() : chosen.requirements();
        int duration = chosen == null ? 0 : chosen.durationSeconds();
        long credits = chosen == null || m.unpaid() ? 0 : Math.round(chosen.credits() * m.creditsFactor());
        return new MissionView(m.id(), m.version(), chosen == null ? "call" : chosen.org(), m.knownKeyword(), null,
                EmergencyCalls.opening(m.call()), EmergencyCalls.knowsLocation(m) ? m.address() : "", position.lat(), position.lon(),
                credits, duration, duration * 1000L, null, 1, m.createdAt(), assigned.size(), 0, Map.of(),
                status(requirements.size(), requirements, Map.of(), List.of(), List.of(), List.of(), List.of()),
                status(requirements.size(), requirements, Map.of(), List.of(), join(assigned, followers), List.of(), List.of()),
                rules.helpfulTypes(requirements, catalog.vehicleTypes()),
                rules.helpfulEquipment(requirements, catalog.equipmentTypes()), List.of(), missions.reports(m.id()),
                m.userId(), m.ownerName(), m.allianceId(), m.major(), false, null, Map.of(), m.special(),
                assigned.stream().map(Vehicle::id).toList(), queued(followers), EmergencyCalls.view(m),
                m.call().protocol(), m.dispatcher(), List.of(), m.aidUntil(), List.of(), List.of(), false, null, null);
    }

    private MissionView toFullView(Mission m) {
        List<Vehicle> assigned = vehicles.briefOfMission(m.id());
        List<Vehicle> followers = vehicles.followersOf(m.id());
        List<Dropped> dropped = containers.ofMission(m.id());
        List<Vehicle> onSite = assigned.stream().filter(Vehicle::atScene).toList();
        List<PersonRepository.Person> people = persons.ofMission(m.id());
        // Ohne Personen kann auch niemand abtransportiert worden sein.
        List<Vehicle> transported = people.isEmpty() ? List.of() : vehicles.transportedFrom(m.id());
        List<PersonRepository.Person> atScene = people.stream().filter(p -> switch (p.state()) {
            case WAITING, TREATING, READY -> true;
            default -> false;
        }).toList();
        Map<String, Integer> needs = PersonCare.needs(atScene);
        JsonNode requirements = PersonCare.withNeeds(m.requirements(), needs);
        Map<String, Integer> personnel = new TreeMap<>();
        units(onSite).forEach(u -> personnel.merge(u.type().org(), u.crew(), Integer::sum));
        return new MissionView(m.id(), m.version(), m.org(), m.keyword(), m.previousKeyword(), m.description(),
                m.address(), m.position().lat(), m.position().lon(), m.credits(), m.durationSeconds(),
                m.workRemainingMs(), m.workEndsAt(), m.workSpeed(), m.createdAt(), assigned.size() - onSite.size(), onSite.size(),
                personnel, status(m.requirements().size(), requirements, needs, atScene, onSite, transported,
                        standing(m.id(), join(onSite, transported))),
                status(m.requirements().size(), requirements, needs, atScene,
                        join(assigned, followers), transported, standing(m.id(), join(join(assigned, followers), transported))),
                rules.helpfulTypes(requirements, catalog.vehicleTypes()),
                rules.helpfulEquipment(requirements, catalog.equipmentTypes()),
                people.stream().map(p -> p.visible(conditions)).toList(), missions.reports(m.id()), m.userId(),
                m.ownerName(), m.allianceId(), m.major(), m.global(), m.expiresAt(), m.global() ? missions.helpers(
                Stream.concat(Stream.concat(assigned.stream(), followers.stream()).map(Vehicle::userId), dropped.stream().map(Dropped::userId))
                        .collect(Collectors.toSet()))
                : Map.of(), m.special(), assigned.stream().map(Vehicle::id).toList(),
                queued(followers), m.isUnclear() ? EmergencyCalls.view(m) : null,
                m.call() == null ? Map.of() : m.call().protocol(), m.dispatcher(),
                dropped.stream().map(c -> new MissionView.Container(c.id(), c.userId(), c.typeId())).toList(),
                m.aidUntil(), m.phases(), extras(m, assigned, transported), m.guard(),
                m.flight() == null || m.flight().over() ? null : m.flight(), fireWatch.choice(m));
    }

    private List<MissionView.Help> extras(Mission mission, List<Vehicle> assigned, List<Vehicle> transported) {
        List<Extra> missing = mission.extras().isEmpty() ? List.of() : missing(mission, join(assigned.stream().filter(Vehicle::atScene).toList(), transported));
        return mission.extras().stream().map(e -> new MissionView.Help(e, e.label(), !missing.contains(e),
                assigned.stream().anyMatch(v -> v.status() == 3 && e.helps(equipped(v))),
                catalog.vehicleTypes().stream().filter(e::helps).map(Catalog.VehicleType::id).toList())).toList();
    }

    /** Abgesetzte Abrollbehälter helfen mit, solange irgendjemand vor Ort ist, der sie bedient. */
    private List<Unit> standing(long missionId, List<Vehicle> here) {
        return here.stream().noneMatch(v -> v.crew() > 0) ? List.of() : standing(containers.ofMission(missionId), here);
    }

    private List<Unit> standing(List<Dropped> dropped, List<Vehicle> here) {
        return here.stream().noneMatch(v -> v.crew() > 0) ? List.of() : dropped.stream().map(this::standing).toList();
    }

    private Unit standing(Dropped container) {
        return new Unit(catalog.standalone(container.usable()), 0, Map.of());
    }

    /** @param template so viele der Anforderungen stehen in der Vorlage */
    private List<RequirementRule.Status> status(int template, JsonNode requirements, Map<String, Integer> needs,
                                                List<PersonRepository.Person> atScene, List<Vehicle> here, List<Vehicle> transported,
                                                List<Unit> standing) {
        List<Unit> counting = new ArrayList<>(units(here));
        counting.addAll(standing);
        counting.addAll(units(without(transported, here)));
        Map<Long, Integer> lying = here.stream().filter(Vehicle::post).findFirst().map(v -> persons.atPosts(v.missionId())).orElse(Map.of());
        return PersonCare.addNeeds(template, requirements, rules.evaluate(requirements, counting), needs,
                here.stream().map(v -> PersonCare.carrier(v, equipped(v), atScene, lying.getOrDefault(v.id(), 0))).toList(), catalog);
    }

    /** Weiteralarmierte Fahrzeuge zählen als unterwegs, sonst sähe der Einsatz weiter unversorgt aus. Ihren Behandlungsplatz lassen sie zurück. */
    private static List<Vehicle> join(List<Vehicle> assigned, List<Vehicle> followers) {
        List<Vehicle> all = new ArrayList<>(assigned);
        followers.stream().map(Vehicle::withoutPost).forEach(all::add);
        return all;
    }

    private static List<MissionView.Queued> queued(List<Vehicle> followers) {
        return followers.stream().map(v -> new MissionView.Queued(v.id(), v.userId(), v.typeId(), v.callsign()))
                .toList();
    }

    /** Wer nach einem Transport zum selben Einsatz zurückkehrt, zählt nur einmal. */
    private static List<Vehicle> without(List<Vehicle> list, List<Vehicle> counted) {
        return list.stream().filter(v -> counted.stream().noneMatch(c -> c.id() == v.id())).toList();
    }

    /**
     * Womit ein Spieler sicher rechnen kann: alle einsatzbereiten Fahrzeuge, auch gerade gebundene. Bei Freiwilligen
     * zählen nur die Leute, die bei jedem Alarm kommen.
     */
    List<Unit> dependable(List<Vehicle> fleet) {
        List<Vehicle> ready = fleet.stream().filter(v -> v.status() != 6).toList();
        return units(crews.dependable(ready));
    }

    /** So viele Anhänger dieses Typs stehen auf der Wache ohne Zugfahrzeug. */
    record Parked(long buildingId, long typeId, int count) {
    }

    /** Was das Fahrzeug an dieser Stelle der Liste wäre, hinge dieser Anhänger seiner Wache daran. */
    record Swap(int index, Unit unit, Parked trailer) {
    }

    record Ready(List<Unit> units, List<Swap> swaps) {
    }

    /**
     * Wie {@link #dependable}, dazu alle Anhänger, die auf den Wachen stehen und die eines der Fahrzeuge dort ziehen könnte.
     *
     * @param parked je Wache die abgestellten Anhänger
     */
    Ready ready(List<Vehicle> fleet, Map<Long, List<Parked>> parked) {
        List<Vehicle> ready = crews.dependable(fleet.stream().filter(v -> v.status() != 6).toList());
        List<Swap> swaps = new ArrayList<>();
        for (int i = 0; i < ready.size() && !parked.isEmpty(); i++) {
            Vehicle vehicle = ready.get(i);
            for (Parked trailer : parked.getOrDefault(vehicle.buildingId(), List.of())) {
                if (catalog.equipmentType(trailer.typeId()).carriers().contains(catalog.vehicleType(vehicle.typeId()).key())) {
                    List<Long> load = new ArrayList<>(vehicle.equipment().stream().filter(e -> catalog.equipmentType(e).kind() != Catalog.EquipmentKind.TRAILER).toList());
                    load.add(trailer.typeId());
                    swaps.add(new Swap(i, new Unit(catalog.equipped(vehicle, load, vehicle.crew(), vehicle.trainings()), vehicle.crew(), vehicle.trainings()), trailer));
                }
            }
        }
        return new Ready(units(ready), swaps);
    }

    List<Unit> units(List<Vehicle> list) {
        return list.stream().map(v -> new Unit(equipped(v), v.crew(), v.trainings())).toList();
    }

    /**
     * Diese Einsätze, soweit ihnen etwas fehlt und alle freien eigenen Fahrzeuge zusammen dafür reichen. Fragt den Routing-Dienst
     * nicht. Freiwillige zählen so, als kämen alle, genau rechnet erst {@link #reinforcements}. Jeder Einsatz wird erst geprüft,
     * wenn der Aufrufer ihn abruft, denn meist nimmt er schon den ersten.
     *
     * @param area   nur Fahrzeuge dieser Wachen, ohne Wachen, auf denen nicht mehr als die Reserve steht
     * @param wanted nur Einsätze, die er überhaupt übernehmen soll
     */
    Stream<Long> coverable(long userId, List<Long> missionIds, Area area, Predicate<Mission> wanted) {
        List<Vehicle> fleet = vehicles.ofUser(userId).stream().filter(v -> area.stations.containsKey(v.buildingId())).toList();
        // Die Reserve steht zwar bereit, zählt aber weder als Hilfe noch als freies Fahrzeug einer Wache. Wer eine andere besetzt, fehlt zu Hause schon.
        Map<Long, Long> spare = fleet.stream().filter(v -> v.isAvailable() && v.stagingId() == null && !v.reserve()).collect(Collectors.groupingBy(Vehicle::buildingId, Collectors.counting()));
        Map<List<Long>, Boolean> nowhereToLand = new HashMap<>();
        return missionIds.stream().filter(id -> missions.find(id).filter(m -> m.state() == State.OPEN && wanted.test(m)).map(m -> {
            List<Vehicle> there = join(vehicles.briefOfMission(id), vehicles.followersOf(id));
            Scene scene = scene(m, there, nowhereToLand);
            return lacking(m, scene, List.of()) > 0 && lacking(m, scene, inReach(fleet, m).stream().filter(v -> area.covers(v, m) && (v.stagingId() != null || spare.getOrDefault(v.buildingId(), 0L) > area.reserve)).toList()) == 0;
        }).orElse(false));
    }

    /**
     * Was in einem Bereitstellungsraum steht oder einen Abrollbehälter holt, hat der Spieler wie die Reserve für etwas anderes vorgesehen,
     * Disponenten lassen es in Ruhe. Nur wer eine leere Wache besetzt, ist genau dafür dort.
     */
    private List<Vehicle> inReach(List<Vehicle> fleet, Mission mission) {
        Instant now = Sql.now();
        Set<Long> fetching = fleet.isEmpty() ? Set.of() : containers.busyVehicles(fleet.get(0).userId());
        Set<Long> covers = fleet.isEmpty() ? Set.of() : staging.covers(fleet.get(0).userId());
        return fleet.stream().filter(v -> v.isAvailable() && (v.stagingId() == null || covers.contains(v.stagingId())) && !v.reserve() && !fetching.contains(v.id()) && inReach(v, v.positionAt(now), mission)).toList();
    }

    /**
     * Womit eine Leitstelle arbeiten darf.
     *
     * @param stations ihre Wachen mit Standort
     * @param reserve  so viele freie Fahrzeuge bleiben auf jeder Wache zurück
     * @param maxKm    so weit darf der Einsatz von der Wache entfernt sein, 0 = beliebig
     */
    record Area(Map<Long, LatLon> stations, int reserve, int maxKm) {
        /** Zugesagte Verstärkung kommt immer, Reserve und Entfernung gelten nur für neue Einsätze. */
        Area unlimited() {
            return new Area(stations, 0, 0);
        }

        private boolean covers(Vehicle vehicle, Mission mission) {
            LatLon station = !stations.containsKey(vehicle.buildingId()) || vehicle.stagingId() == null ? stations.get(vehicle.buildingId()) : vehicle.position();
            return station != null && (maxKm == 0 || LocationFinder.distance(station, mission.position()) <= maxKm * 1000.0);
        }
    }

    private List<Vehicle> deployable(long userId, Mission mission, Area area) {
        List<Vehicle> fleet = vehicles.ofUser(userId).stream().filter(v -> area.covers(v, mission)).toList();
        return crews.dependable(inReach(fleet, mission)).stream().filter(v -> v.crew() > 0).toList();
    }

    /**
     * Die nächsten freien Fahrzeuge, die ein Einsatz noch braucht, keines davon zu viel.
     *
     * @param area     nur Fahrzeuge dieser Wachen
     * @param complete nur wenn sich damit alles abdecken lässt, sonst leer
     */
    Set<Long> reinforcements(long userId, long missionId, Area area, boolean complete) {
        Mission mission = missions.find(missionId).filter(m -> m.state() == State.OPEN).orElse(null);
        if (mission == null || isWorkDone(mission) && !care.anyAtScene(missionId)) {
            return Set.of();
        }
        List<Vehicle> there = join(vehicles.briefOfMission(missionId), vehicles.followersOf(missionId));
        if (there.stream().anyMatch(v -> v.crew() == 0)) {
            // Freiwillige sammeln sich noch, erst danach steht fest, wer mitkommt.
            return Set.of();
        }
        Scene scene = scene(mission, there, new HashMap<>());
        double open = lacking(mission, scene, List.of());
        Map<Long, Vehicle> free = open == 0 ? Map.of() : deployable(userId, mission, area).stream()
                .collect(Collectors.toMap(Vehicle::id, v -> v));
        if (free.isEmpty()) {
            return Set.of();
        }
        // Zugesagte Verstärkung kommt immer, die Reserve gilt nur für neue Einsätze.
        Map<Long, Integer> spare = new HashMap<>();
        if (complete && area.reserve > 0) {
            free.values().stream().filter(v -> v.stagingId() == null).forEach(v -> spare.merge(v.buildingId(), 1, Integer::sum));
        }
        List<Vehicle> chosen = new ArrayList<>();
        for (TravelTime time : travelTimes(userId, missionId, true)) {
            Vehicle vehicle = free.get(time.vehicleId());
            if (vehicle == null || open == 0 || chosen.size() == MAX_VEHICLES_PER_ALARM
                    || vehicle.stagingId() == null && spare.getOrDefault(vehicle.buildingId(), Integer.MAX_VALUE) <= area.reserve) {
                continue;
            }
            chosen.add(vehicle);
            double now = lacking(mission, scene, chosen);
            if (now < open) {
                open = now;
                if (vehicle.stagingId() == null) {
                    spare.computeIfPresent(vehicle.buildingId(), (k, n) -> n - 1);
                }
            } else {
                chosen.remove(vehicle);
            }
        }
        if (complete && open > 0) {
            return Set.of();
        }
        // Ein später gewähltes Fahrzeug kann ein früheres überflüssig machen.
        for (Vehicle vehicle : List.copyOf(chosen)) {
            List<Vehicle> without = without(chosen, List.of(vehicle));
            if (lacking(mission, scene, without) <= open) {
                chosen = new ArrayList<>(without);
            }
        }
        return chosen.stream().map(Vehicle::id).collect(Collectors.toSet());
    }

    /** Was sich beim Ausprobieren verschiedener Fahrzeuge nicht ändert und deshalb nur einmal gelesen wird. */
    private record Scene(List<Vehicle> there, List<PersonRepository.Person> atScene, List<Vehicle> transported, List<Dropped> dropped,
                         Predicate<Vehicle> grounded) {
    }

    private Scene scene(Mission m, List<Vehicle> there, Map<List<Long>, Boolean> nowhereToLand) {
        List<PersonRepository.Person> atScene = persons.atScene(m.id());
        return new Scene(there, atScene, atScene.isEmpty() && there.isEmpty() ? List.of() : vehicles.transportedFrom(m.id()), containers.ofMission(m.id()),
                grounded(m, nowhereToLand));
    }

    /** Summe der Anteile, die an den Anforderungen und zur Versorgung der Personen noch fehlen, 0 = alles gedeckt. */
    private double lacking(Mission m, Scene scene, List<Vehicle> more) {
        Map<String, Integer> needs = PersonCare.needs(scene.atScene);
        List<Vehicle> here = join(scene.there, more);
        // Die Ablösung für einen Hubschrauber zählt nachrangig. Ein Fahrzeug auf der Straße reicht zum Anfangen, das nächste fordert die Leitstelle nach, sobald dieses abfährt.
        return status(m.requirements().size(), PersonCare.withNeeds(m.requirements(), needs), needs, scene.atScene, here, scene.transported,
                standing(scene.dropped, here)).stream()
                .filter(s -> s.missing() > 0).mapToDouble(s -> (double) s.missing() / Math.max(1, s.required())).sum()
                + stranded(scene.grounded, scene.atScene, here, false) / 1000.0;
    }

    /**
     * Hubschrauber, die mit einem Patienten von hier kein Krankenhaus anfliegen können, weil überall der Landeplatz fehlt.
     *
     * @param nowhereToLand merkt sich die Antwort je Halter und Besitzer des Einsatzes, denn dafür werden alle Gebäude gelesen
     */
    private Predicate<Vehicle> grounded(Mission mission, Map<List<Long>, Boolean> nowhereToLand) {
        return v -> catalog.typeOf(v).isAirborne() && nowhereToLand.computeIfAbsent(List.of(v.userId(), mission.userId()), k -> {
            List<Building> hospitals = care.places(v.userId(), mission).stream().filter(b -> b.beds() > 0).toList();
            return !hospitals.isEmpty() && hospitals.stream().noneMatch(buildings::canLand);
        });
    }

    /**
     * So viele Patienten versorgt hier nur ein Hubschrauber, der mit ihnen nirgends landen kann. Er braucht dann ein Fahrzeug, das ihn
     * auf der Straße ablöst. Ohne Hubschrauber steckt dieser Bedarf schon in den Anforderungen.
     *
     * @param everyone false, wenn ein Fahrzeug je Funktion zum Anfangen genügt
     */
    private long stranded(Predicate<Vehicle> grounded, List<PersonRepository.Person> atScene, List<Vehicle> here, boolean everyone) {
        Map<String, Long> leaving = atScene.stream().filter(p -> p.kind() == PersonRepository.Kind.PATIENT && p.needsTransport())
                .collect(Collectors.groupingBy(PersonRepository.Person::role, Collectors.counting()));
        if (leaving.isEmpty() || here.stream().noneMatch(grounded)) {
            return 0;
        }
        return leaving.entrySet().stream().filter(e -> here.stream().anyMatch(v -> grounded.test(v) && equipped(v).hasRole(e.getKey())))
                .mapToLong(e -> Math.max(0, (everyone ? e.getValue() : 1) - here.stream().filter(v -> !grounded.test(v) && equipped(v).hasRole(e.getKey()))
                        .mapToLong(v -> PersonCare.carrier(v, equipped(v), atScene, 0).persons()).sum())).sum();
    }

    void changed(Mission mission) {
        events.publishEvent(new MissionUpdated(mission.userId(), mission.id()));
    }

    private Catalog.VehicleType equipped(Vehicle v) {
        return catalog.equipped(v, v.equipment(), v.crew(), v.trainings());
    }

    /** Zugriff haben der Besitzer, bei freigegebenen Einsätzen und Großlagen alle Mitglieder des Verbunds, bei globalen alle. */
    Mission requireOpen(Optional<Mission> mission, long userId) {
        Mission m = mission.filter(x -> x.userId() == userId && !x.major() || x.global() || x.allianceId() != null
                        && memberships.of(userId).filter(a -> a.allianceId() == x.allianceId()).isPresent())
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (m.state() != State.OPEN) {
            throw ApiException.conflict("Dieser Einsatz ist bereits beendet.");
        }
        EmergencyCalls.requireClassified(m);
        return m;
    }
}
