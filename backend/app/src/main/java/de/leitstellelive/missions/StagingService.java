package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionDeleted;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.StagingAnnounced;
import de.leitstellelive.core.GameEvents.StagingChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.LocationFinder.Location;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.staff.VolunteerCrews;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.DoctorPickup;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.StagingAreas.Area;
import de.leitstellelive.vehicles.StagingAreas.Guest;
import de.leitstellelive.vehicles.Turnout;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bereitstellungsräume. Fahrzeuge fahren ohne Entfernungsgrenze dorthin, stehen dann auf Status 2, rücken von da zu Einsätzen aus und
 * kommen danach dorthin zurück, bis der Spieler sie heimschickt oder den Raum auflöst.
 */
@Service
public class StagingService {

    /**
     * @param sent     unterwegs zum Raum
     * @param unmanned freiwillige Wachen, bei denen zu wenige Leute kamen
     * @param rejected gerade nicht frei oder ohne Straßenverbindung dorthin
     */
    public record SendResult(List<Long> sent, List<Long> unmanned, List<Long> rejected) {
    }

    private record Trip(Vehicle vehicle, LatLon start, Route route) {
    }

    private static final String OPEN_JOB = "staging.open";
    private static final String ANNOUNCE_JOB = "staging.announce";
    private static final String CLOSE_JOB = "staging.close";
    private static final String ENGAGE_JOB = "staging.engage";
    static final String FOLLOW_JOB = "staging.follow";
    /** Erst nach der Ankunft im Raum, sonst wäre das Fahrzeug noch unterwegs. */
    static final int FOLLOW_SECONDS = 2;
    private static final int MAX_VEHICLES = 100;
    private static final Logger log = LoggerFactory.getLogger(StagingService.class);

    private final JdbcClient db;
    private final StagingAreas areas;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final MissionService missions;
    private final MissionRepository missionRows;
    private final BuildingService buildings;
    private final VolunteerCrews crews;
    private final Turnout turnout;
    private final Journeys journeys;
    private final Catalog catalog;
    private final LocationFinder locations;
    private final UserService users;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    StagingService(JdbcClient db, StagingAreas areas, VehicleRepository vehicles, VehicleService vehicleService, MissionService missions,
                   MissionRepository missionRows, BuildingService buildings, VolunteerCrews crews, Turnout turnout, Journeys journeys, Catalog catalog, LocationFinder locations,
                   UserService users, GameSettings settings, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.areas = areas;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.missions = missions;
        this.missionRows = missionRows;
        this.buildings = buildings;
        this.crews = crews;
        this.turnout = turnout;
        this.journeys = journeys;
        this.catalog = catalog;
        this.locations = locations;
        this.users = users;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Fragt den Routing-Dienst und läuft deshalb außerhalb der Transaktion. */
    public Area create(long userId, String name, LatLon point) {
        if (!settings.getBoolean("feature.staging")) {
            throw ApiException.conflict("Bereitstellungsräume sind zurzeit abgeschaltet.");
        }
        Location place = place(point);
        return tx.execute(status -> {
            // Zwei gleichzeitige Anfragen sähen sonst beide noch einen freien Platz.
            db.sql("SELECT id FROM users WHERE id = :id FOR NO KEY UPDATE").param("id", userId).query(Long.class).single();
            long max = settings.getLong("staging.max");
            if (areas.countOf(userId) >= max) {
                throw ApiException.conflict(max == 1 ? "Du hast schon einen Bereitstellungsraum. Löse ihn zuerst auf."
                        : "Du hast schon " + max + " Bereitstellungsräume. Löse zuerst einen auf.");
            }
            long id = areas.insert(userId, name.trim(), place.address(), place.position(), Sql.now(), false);
            events.publishEvent(new StagingChanged(userId, id));
            return areas.find(id).orElseThrow();
        });
    }

    /** Nächste Straße zu einem Punkt auf der Karte. */
    Location place(LatLon point) {
        return locations.at(point).orElseThrow(() -> ApiException.badRequest("Hier gibt es keine befahrbare Straße in der Nähe. "
                + "Ein Bereitstellungsraum geht nur innerhalb Deutschlands."));
    }

    @Transactional
    public Area rename(long userId, long id, String name) {
        own(areas.lock(id), userId);
        areas.rename(id, name.trim());
        events.publishEvent(new StagingChanged(userId, id));
        return areas.find(id).orElseThrow();
    }

    /** Alle Fahrzeuge kehren zu ihren Wachen zurück. Wer noch im Einsatz ist, fährt danach heim. */
    @Transactional
    public void dissolve(long userId, long id) {
        own(areas.lock(id), userId);
        close(id);
    }

    private static void own(Optional<Area> area, long userId) {
        if (area.filter(a -> !a.global() && a.userId() == userId).isEmpty()) {
            throw missing();
        }
    }

    private Area usable(Optional<Area> found, long userId) {
        Area area = found.filter(a -> a.global() ? a.open() : a.userId() == userId).orElseThrow(StagingService::missing);
        if (area.global() && users.isSocial(userId)) {
            throw ApiException.conflict("Social-Media-Accounts nehmen nicht an globalen Einsätzen teil, auch nicht am gemeinsamen Bereitstellungsraum.");
        }
        if (area.global() && users.isPracticing(userId)) {
            throw ApiException.conflict("Aus der Übungsstadt geht es nicht zum globalen Bereitstellungsraum. Beende zuerst die Übung.");
        }
        return area;
    }

    /**
     * Schickt eigene freie Fahrzeuge in den Raum, egal wie weit es ist.
     *
     * @param emergency mit Blaulicht und Horn, sonst ohne Sonderrechte
     */
    public SendResult send(long userId, long id, Set<Long> vehicleIds, boolean emergency) {
        if (vehicleIds.isEmpty() || vehicleIds.size() > MAX_VEHICLES) {
            throw ApiException.badRequest("Bitte wähle zwischen 1 und " + MAX_VEHICLES + " Fahrzeuge aus.");
        }
        Area area = usable(areas.find(id), userId);
        List<Vehicle> selected = vehicles.findAll(vehicleIds);
        if (selected.size() != vehicleIds.size() || selected.stream().anyMatch(v -> v.userId() != userId)) {
            throw ApiException.notFound("Mindestens ein Fahrzeug wurde nicht gefunden.");
        }
        Instant asked = Sql.now();
        List<Long> rejected = new ArrayList<>();
        List<Trip> trips = new ArrayList<>();
        Map<Journeys.Start, Optional<Route>> routes = new HashMap<>();
        for (Vehicle vehicle : selected) {
            if (!isFree(vehicle, id)) {
                rejected.add(vehicle.id());
                continue;
            }
            LatLon start = vehicle.positionAt(asked);
            routes.computeIfAbsent(new Journeys.Start(catalog.typeOf(vehicle), start),
                            s -> journeys.route(userId, s.type(), s.position(), area.position(), emergency))
                    .ifPresentOrElse(r -> trips.add(new Trip(vehicle, start, r)), () -> rejected.add(vehicle.id()));
        }
        turnout.prepare(trips.stream().map(Trip::vehicle).filter(Vehicle::atStation).toList());
        List<Long> sent = new ArrayList<>();
        List<Long> unmanned = new ArrayList<>();
        tx.executeWithoutResult(status -> {
            usable(areas.hold(id), userId);
            Set<Long> stations = trips.stream().map(t -> t.vehicle.buildingId()).collect(Collectors.toCollection(TreeSet::new));
            stations.forEach(buildings::lock);
            Set<Long> volunteers = crews.volunteers(stations);
            Instant now = Sql.now();
            Map<Long, Turnout.Delay> delays = turnout.roll(trips.stream().map(Trip::vehicle).toList(), now);
            Map<Long, List<Long>> draws = new TreeMap<>();
            // Ist der Notarzt der Wache schon unterwegs, bleibt sein Platz frei, sonst wäre das Fahrzeug voll und könnte trotzdem nicht ausrücken.
            Set<Long> withoutDoctor = new HashSet<>();
            long gap = settings.getLong("speed.departGap");
            int before = 0;
            for (Trip trip : trips) {
                Vehicle current = vehicles.lock(trip.vehicle.id()).orElse(null);
                boolean drawn = current != null && current.atStation() && volunteers.contains(current.buildingId());
                if (current == null || !isFree(current, id) || current.status() != trip.vehicle.status()
                        || current.status() == 2 && !current.position().equals(trip.vehicle.position()) || current.crew() == 0 && !drawn) {
                    rejected.add(trip.vehicle.id());
                    continue;
                }
                if (drawn && !crews.withoutAbsentDoctor(current).equals(current)) {
                    withoutDoctor.add(current.id());
                }
                Turnout.Delay delay = delays.get(current.id());
                // Wer schon rollt, hält nicht an. Die übrigen fahren nacheinander los.
                Instant depart = (delay == null ? now : now.plus(delay.untilDeparture())).plusSeconds(current.arriveAt() == null ? gap * before++ : 0);
                vehicles.setStaging(current.id(), id);
                vehicles.update(vehicles.find(current.id()).orElseThrow(), 1, null, trip.start, trip.route, depart,
                        depart.plusMillis(trip.route.timeMs()));
                if (drawn) {
                    draws.computeIfAbsent(current.buildingId(), k -> new ArrayList<>()).add(current.id());
                }
                sent.add(current.id());
                events.publishEvent(new VehicleChanged(userId, current.id()));
            }
            draws.forEach((station, ids) -> {
                Turnout.Delay delay = Turnout.shared(delays, ids);
                turnout.attend(station, now, delay, crews.draw(station, vehicles.findAll(ids).stream()
                        .map(v -> withoutDoctor.contains(v.id()) ? v.withCrew(v.crew(), withoutDoctor(v)) : v).toList(), delay != null && delay.kind() == Turnout.Kind.DUTY));
                for (Vehicle vehicle : vehicles.findAll(ids)) {
                    if (!missions.canLeave(vehicle)) {
                        missions.standDown(vehicle, now);
                        sent.remove(vehicle.id());
                        unmanned.add(vehicle.id());
                    }
                }
            });
            vehicles.findAll(sent).forEach(v -> jobs.schedule(VehicleService.ARRIVE_JOB, v.id(), v.arriveAt()));
        });
        return new SendResult(sent, unmanned, rejected);
    }

    private static Map<String, Integer> withoutDoctor(Vehicle vehicle) {
        Map<String, Integer> trainings = new HashMap<>(vehicle.trainings());
        trainings.remove(DoctorPickup.DOCTOR);
        return trainings;
    }

    private static boolean isFree(Vehicle vehicle, long areaId) {
        return vehicle.isAvailable() && vehicle.nextMissionIds().isEmpty() && !Long.valueOf(areaId).equals(vehicle.stagingId());
    }

    /** Schickt eigene Fahrzeuge aus dem Raum zurück zu ihren Wachen. */
    @Transactional
    public void recall(long userId, long id, Set<Long> vehicleIds) {
        areas.hold(id);
        List<Long> mine = vehicles.ofStaging(id).stream().filter(v -> v.userId() == userId && vehicleIds.contains(v.id())).map(Vehicle::id).toList();
        if (mine.isEmpty()) {
            throw ApiException.conflict("Diese Fahrzeuge gehören nicht mehr zu diesem Bereitstellungsraum.");
        }
        int before = 0;
        for (long vehicle : mine) {
            before += sendHome(vehicle, id, before) ? 1 : 0;
        }
    }

    private boolean sendHome(long vehicleId, long areaId, int before) {
        Vehicle vehicle = vehicles.lock(vehicleId).orElse(null);
        if (vehicle == null || !Long.valueOf(areaId).equals(vehicle.stagingId())) {
            return false;
        }
        vehicles.setStaging(vehicleId, null);
        // Im Einsatz oder beim Transport ändert sich nur, wohin es danach fährt.
        if (vehicle.missionId() == null && (vehicle.status() == 1 || vehicle.status() == 2)) {
            return vehicleService.release(vehicles.find(vehicleId).orElseThrow(), Sql.now(), before);
        }
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        return false;
    }

    private void close(long id) {
        Area area = areas.lock(id).orElse(null);
        if (area == null) {
            return;
        }
        int before = 0;
        for (Vehicle vehicle : vehicles.ofStaging(id)) {
            before += sendHome(vehicle.id(), id, before) ? 1 : 0;
        }
        areas.delete(id);
        events.publishEvent(new StagingChanged(area.userId(), id));
    }

    /** Fahrzeuge aller Spieler in einem Raum. Bei einem eigenen sind es nur eigene. */
    public List<Guest> guests(long userId, long id) {
        Area area = areas.find(id).filter(a -> a.global() ? a.open() : a.userId() == userId).orElseThrow(StagingService::missing);
        return areas.guests(area.id());
    }

    /** Schließt einen globalen Raum, für den es keine Lage mehr gibt. Nicht privat, sonst ginge der Aufruf aus dem Job am Proxy vorbei. */
    @Transactional
    void closeIfUnused(long id) {
        Area area = areas.lock(id).orElse(null);
        if (area == null) {
            return;
        }
        // Erst unter der Sperre steht fest, ob inzwischen eine andere Lage dazugekommen ist.
        if (area.keep() || areas.isLinked(id)) {
            events.publishEvent(new StagingChanged(null, id));
        } else {
            close(id);
        }
    }

    /** So viele Stunden vor einer geplanten globalen Lage steht ihr Bereitstellungsraum offen, 0 = erst mit ihrem Beginn. */
    private Instant opening(Instant start) {
        Instant now = Sql.now();
        Instant opens = start.minus(Duration.ofHours(settings.getLong("global.stagingHours")));
        return opens.isBefore(now) ? now : opens;
    }

    /** Vorhandener globaler Raum, den eine Lage mitnutzen soll. Solange die Transaktion läuft, kann ihn niemand auflösen. */
    private Area existing(long id) {
        return areas.hold(id).filter(Area::global).orElseThrow(StagingService::missing);
    }

    /** Richtet einen neuen globalen Raum ein. */
    private long open(String name, Location place, Instant opens, boolean keep) {
        long id = areas.insert(null, name, place.address(), place.position(), opens, keep);
        announce(id, opens);
        return id;
    }

    private void announce(long id, Instant opens) {
        if (opens.isAfter(Sql.now())) {
            jobs.schedule(OPEN_JOB, id, opens);
        }
        // Von der Lage erfahren alle sofort, auch wenn der Raum noch keine Fahrzeuge aufnimmt.
        events.publishEvent(new StagingChanged(null, id));
    }

    /** Neuer Raum für eine geplante oder sofort beginnende globale Lage. */
    @Transactional(propagation = Propagation.MANDATORY)
    void prepare(long deploymentId, String name, Location place, Instant start) {
        areas.link(open(name, place, opening(start), false), deploymentId, null);
        gather(deploymentId, start);
    }

    /** Die geplante Lage nutzt einen Raum, den es schon gibt. */
    @Transactional(propagation = Propagation.MANDATORY)
    void reuse(long deploymentId, long id, Instant start) {
        existing(id);
        areas.link(id, deploymentId, null);
        Instant opens = opening(start);
        areas.openBy(id, opens);
        announce(id, opens);
        gather(deploymentId, start);
    }

    /**
     * Ruft alle zum Sammeln auf, wenn die Vorlaufzeit der Lage beginnt. Das hängt an der Lage und nicht am Raum: Einer, der
     * schon offen steht, öffnet nicht noch einmal. Ohne Vorlaufzeit meldet sich die Lage selbst.
     */
    private void gather(long deploymentId, Instant start) {
        Instant at = opening(start);
        if (at.isBefore(start)) {
            jobs.schedule(ANNOUNCE_JOB, deploymentId, at);
        }
    }

    void requireGlobal(long id) {
        areas.find(id).filter(Area::global).orElseThrow(StagingService::missing);
    }

    /** Die geplante Lage hat begonnen. */
    @Transactional(propagation = Propagation.MANDATORY)
    void started(long deploymentId, long missionId) {
        areas.attach(deploymentId, missionId).ifPresent(id -> {
            areas.openBy(id, Sql.now());
            events.publishEvent(new StagingChanged(null, id));
            // Die Routen entstehen außerhalb dieser Transaktion.
            jobs.schedule(ENGAGE_JOB, missionId, Sql.now());
        });
    }

    /** Zum Beginn der Lage rückt aus, wer im Raum steht oder dorthin unterwegs ist. */
    void engage(long missionId) {
        Long area = areas.ofMission(missionId).orElse(null);
        if (area == null || !settings.getBoolean("staging.autoEngage")) {
            return;
        }
        Map<Long, List<Vehicle>> players = vehicles.ofStaging(area).stream().filter(StagingService::waits)
                .collect(Collectors.groupingBy(Vehicle::userId, TreeMap::new, Collectors.toList()));
        ApiException outage = null;
        int before = 0;
        for (Map.Entry<Long, List<Vehicle>> player : players.entrySet()) {
            List<Vehicle> own = player.getValue();
            for (int i = 0; i < own.size(); i += MissionService.MAX_VEHICLES_PER_ALARM) {
                List<Vehicle> part = own.subList(i, Math.min(own.size(), i + MissionService.MAX_VEHICLES_PER_ALARM));
                try {
                    alarm(player.getKey(), missionId, part, before);
                } catch (ApiException e) {
                    outage = e;
                }
                before += part.size();
            }
        }
        if (outage != null) {
            // Der Job läuft dann noch einmal, wer schon fährt, ist nicht mehr dabei.
            throw outage;
        }
    }

    /** Die Reserve schickt auch hier nur der Spieler los. */
    private static boolean waits(Vehicle vehicle) {
        return vehicle.isAvailable() && !vehicle.reserve() && vehicle.nextMissionIds().isEmpty();
    }

    private void alarm(long userId, long missionId, List<Vehicle> own, int before) {
        Set<Long> rejected;
        try {
            rejected = Set.copyOf(missions.alarm(userId, missionId, own.stream().map(Vehicle::id).collect(Collectors.toSet()), MissionService.Busy.REJECT, true, before).rejected());
        } catch (RuntimeException e) {
            if (e instanceof ApiException api && api.status().is5xxServerError()) {
                throw api;
            }
            // Ein Spieler, der nicht teilnehmen darf, hält die übrigen nicht auf.
            log.info("Fahrzeuge von Spieler {} fahren nicht von selbst zu Lage {}: {}", userId, missionId, e.toString());
            return;
        }
        // Von unterwegs ist es manchmal noch zu weit, aus dem Raum geht es dann.
        own.stream().filter(v -> v.status() == 1 && v.arriveAt() != null && rejected.contains(v.id()))
                .forEach(v -> jobs.scheduleUnique(FOLLOW_JOB, v.id(), v.arriveAt().plusSeconds(FOLLOW_SECONDS)));
    }

    /** Dieses Fahrzeug war zum Beginn der Lage noch unterwegs zum Raum und steht jetzt dort. */
    Instant follow(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        if (known != null && known.stagingId() != null && known.status() == 1 && known.arriveAt() != null) {
            // Noch nicht angekommen, vielleicht hängt nur der Job der Ankunft hinterher.
            Instant next = Sql.now().plusSeconds(FOLLOW_SECONDS);
            return known.arriveAt().isAfter(next) ? known.arriveAt().plusSeconds(FOLLOW_SECONDS) : next;
        }
        Vehicle vehicle = known != null && known.isStaged() && waits(known) ? known : null;
        Area area = vehicle == null ? null : areas.find(vehicle.stagingId()).filter(a -> a.global() && !a.missionIds().isEmpty()).orElse(null);
        if (area != null && settings.getBoolean("staging.autoEngage")) {
            alarm(vehicle.userId(), area.missionIds().get(area.missionIds().size() - 1), List.of(vehicle), 0);
        }
        return null;
    }

    /** Neuer globaler Raum. Mit {@code missionId} gehört er zu dieser laufenden Lage, sonst bleibt er, bis das Team ihn auflöst. */
    public Area createGlobal(String name, LatLon point, Long missionId) {
        Location place = place(point);
        return tx.execute(status -> {
            if (missionId != null) {
                requireRunning(missionId);
            }
            long id = open(name.trim(), place, Sql.now(), missionId == null);
            if (missionId != null) {
                replace(missionId, id);
            }
            return areas.find(id).orElseThrow();
        });
    }

    /** Ordnet einer laufenden globalen Lage einen vorhandenen Raum zu, {@code null} für keinen. */
    @Transactional
    public void assign(long missionId, Long id) {
        requireRunning(missionId);
        if (id != null) {
            Area area = existing(id);
            if (area.missionIds().contains(missionId)) {
                return;
            }
            areas.openBy(id, Sql.now());
        }
        replace(missionId, id);
    }

    /** Sperrt den Einsatz, damit er nicht gleichzeitig endet und der Raum übrig bleibt. */
    private void requireRunning(long missionId) {
        if (missionRows.lock(missionId).filter(m -> m.global() && m.state() == State.OPEN).isEmpty()) {
            throw ApiException.conflict("Diese globale Großschadenslage läuft nicht mehr.");
        }
    }

    private void replace(long missionId, Long id) {
        closeLater(areas.unlinkMission(missionId));
        if (id != null) {
            areas.link(id, null, missionId);
            events.publishEvent(new StagingChanged(null, id));
        }
    }

    /** @param keep bleibt auch ohne Lage stehen */
    @Transactional
    public void editGlobal(long id, String name, boolean keep) {
        existing(id);
        areas.rename(id, name.trim());
        areas.setKeep(id, keep);
        // Ohne Lage schließt er jetzt, sonst erfahren alle den neuen Namen.
        closeLater(Optional.of(id));
    }

    /** Das Team löst ihn auf, auch wenn noch Lagen dazugehören. */
    @Transactional
    public void dissolveGlobal(long id) {
        existing(id);
        areas.unlinkAll(id);
        areas.setKeep(id, false);
        closeLater(Optional.of(id));
    }

    /** Die geplante Lage ist abgesagt oder gescheitert. */
    void cancelled(long deploymentId) {
        closeLater(areas.unlinkDeployment(deploymentId));
    }

    /** Wie viele Fahrzeuge dort stehen, soll niemanden aufhalten, deshalb per Job. Er sieht auch nach, ob der Raum noch gebraucht wird. */
    private void closeLater(Optional<Long> area) {
        area.ifPresent(id -> jobs.schedule(CLOSE_JOB, id, Sql.now()));
    }

    @EventListener
    void on(MissionFinished event) {
        if (event.global()) {
            closeLater(areas.unlinkMission(event.missionId()));
        }
    }

    @EventListener
    void on(MissionDeleted event) {
        closeLater(areas.unlinkMission(event.missionId()));
    }

    static ApiException missing() {
        return ApiException.notFound("Diesen Bereitstellungsraum gibt es nicht mehr.");
    }

    @Component
    static class OpenHandler implements JobHandler {

        private final ApplicationEventPublisher events;

        OpenHandler(ApplicationEventPublisher events) {
            this.events = events;
        }

        @Override
        public String type() {
            return OPEN_JOB;
        }

        @Override
        public Instant run(long id) {
            events.publishEvent(new StagingChanged(null, id));
            return null;
        }
    }

    @Component
    static class AnnounceHandler implements JobHandler {

        private final StagingAreas areas;
        private final ApplicationEventPublisher events;

        AnnounceHandler(StagingAreas areas, ApplicationEventPublisher events) {
            this.areas = areas;
            this.events = events;
        }

        @Override
        public String type() {
            return ANNOUNCE_JOB;
        }

        /** Eine abgesagte Lage hat keinen Raum mehr, eine begonnene hat sich schon selbst gemeldet. */
        @Override
        public Instant run(long deploymentId) {
            areas.announce(deploymentId).ifPresent(id -> events.publishEvent(new StagingAnnounced(id)));
            return null;
        }
    }

    @Component
    static class EngageHandler implements JobHandler {

        private final StagingService staging;

        EngageHandler(StagingService staging) {
            this.staging = staging;
        }

        @Override
        public String type() {
            return ENGAGE_JOB;
        }

        @Override
        public Instant run(long missionId) {
            staging.engage(missionId);
            return null;
        }
    }

    @Component
    static class FollowHandler implements JobHandler {

        private final StagingService staging;

        FollowHandler(StagingService staging) {
            this.staging = staging;
        }

        @Override
        public String type() {
            return FOLLOW_JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            return staging.follow(vehicleId);
        }
    }

    @Component
    static class CloseHandler implements JobHandler {

        private final StagingService staging;

        CloseHandler(StagingService staging) {
            this.staging = staging;
        }

        @Override
        public String type() {
            return CLOSE_JOB;
        }

        @Override
        public Instant run(long id) {
            staging.closeIfUnused(id);
            return null;
        }
    }
}
