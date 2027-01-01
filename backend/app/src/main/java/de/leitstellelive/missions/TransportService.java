package de.leitstellelive.missions;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.clinics.ClinicDesk;
import de.leitstellelive.clinics.ClinicService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.missions.PersonRepository.State;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Transport von Patienten und Gefangenen: Sprechwunsch (5), Fahrt zum Ziel (7), Übergabe (8), danach ist das
 * Fahrzeug wieder frei.
 */
@Service
public class TransportService {

    private static final Logger log = LoggerFactory.getLogger(TransportService.class);

    static final String HANDOVER_JOB = "person.handover";
    private static final List<String> GUARDS = List.of("FUSTW", "BPOL", "ZOLL");
    static final String ESCORT_JOB = "vehicle.escorted";
    /** So viel später als der Patient fährt das begleitende Notarztfahrzeug los. */
    private static final int ESCORT_GAP_SECONDS = 2;
    static final String LEAVE_JOB = "person.leave";
    static final String DEPART_JOB = "person.depart";
    private static final int FAR_PENALTY = -10;
    /** Jedes Ziel kostet eine Abfrage beim Routing-Dienst. */
    private static final int MAX_DESTINATIONS = 15;
    /** Mindestens so viele Plätze der Liste bleiben für abgemeldete Häuser. */
    private static final int MAX_CLOSED = 3;

    /**
     * @param suitable passende Fachabteilung vorhanden (bei Gefangenen immer)
     * @param seconds  Fahrzeit, fehlt ohne Straßenverbindung
     * @param credits  Vergütung, mit Aufschlag der Fachabteilung oder Abzug, wenn sie fehlt
     * @param far      für einen rot eingestuften Patienten zu weit entfernt, das mindert die Vergütung
     * @param owner    eigenes Gebäude, Verbundsgebäude oder das des Einsatzbesitzers
     * @param room     Bereich, in dem der Patient angemeldet wird, etwa der Schockraum
     * @param closure  die Klinik hat sich abgemeldet, {@code null} = sie nimmt an
     */
    public record Destination(long buildingId, String name, boolean suitable, int free, int capacity, Long seconds,
                              Long meters, long credits, boolean far, Owner owner, ClinicDesk.Room room, ClinicDesk.Closure closure) {
    }

    public enum Owner { OWN, ALLIANCE, MISSION }

    /**
     * @param person  erste Person im Fahrzeug
     * @param persons alle im Fahrzeug, bei einem Großraumfahrzeug mehrere
     * @param escort  Rufname des Notarztfahrzeugs, das bei schweren Verletzungen mitfährt
     * @param posts   Behandlungsplätze an derselben Einsatzstelle
     * @param noPad   so viele Krankenhäuser scheiden für den Hubschrauber aus, weil ihnen der Landeplatz fehlt
     */
    public record Options(Person person, List<Person> persons, List<Destination> destinations, String escort, List<Post> posts, int noPad) {
    }

    /** @param vehicleId das Fahrzeug, das ihn aufgebaut hat @param credits Vergütung für alle, die noch Platz finden */
    public record Post(long vehicleId, String callsign, int free, int places, long credits, boolean own) {
    }

    private final PersonRepository persons;
    private final MissionRepository missions;
    private final MissionService missionService;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final BuildingService buildings;
    private final Memberships memberships;
    private final PatientConditions conditions;
    private final PersonCare care;
    private final Catalog catalog;
    private final Journeys journeys;
    private final TreasuryService treasury;
    private final RadioService radio;
    private final GameSettings settings;
    private final JobService jobs;
    private final BoosterService boosters;
    private final ClinicService clinics;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final Restocking restocking;
    private final ClinicDesk desk;
    private final Rendezvous rendezvous;

    TransportService(PersonRepository persons, MissionRepository missions, MissionService missionService,
                     VehicleRepository vehicles, VehicleService vehicleService, BuildingService buildings, Memberships memberships,
                     PatientConditions conditions, PersonCare care,
                     Catalog catalog, Journeys journeys, TreasuryService treasury, RadioService radio,
                     GameSettings settings, JobService jobs, BoosterService boosters, ClinicService clinics, ApplicationEventPublisher events,
                     TransactionTemplate tx, Restocking restocking, ClinicDesk desk, Rendezvous rendezvous) {
        this.rendezvous = rendezvous;
        this.desk = desk;
        this.restocking = restocking;
        this.persons = persons;
        this.missions = missions;
        this.missionService = missionService;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.buildings = buildings;
        this.memberships = memberships;
        this.conditions = conditions;
        this.care = care;
        this.catalog = catalog;
        this.journeys = journeys;
        this.treasury = treasury;
        this.radio = radio;
        this.settings = settings;
        this.jobs = jobs;
        this.boosters = boosters;
        this.clinics = clinics;
        this.events = events;
        this.tx = tx;
    }

    /** Ende der Versorgung: vor Ort entlassen oder Sprechwunsch für den Transport. */
    @Transactional
    public Optional<Dismissed> treated(long personId) {
        Person known = persons.find(personId).orElse(null);
        if (known == null || missions.lock(known.missionId()).isEmpty()) {
            return Optional.empty();
        }
        Person person = persons.find(personId).orElseThrow();
        Instant now = Sql.now();
        Dismissed dismissed = null;
        // Nach einer Unterbrechung gibt es einen neuen Endzeitpunkt mit eigenem Job, dieser hier ist dann veraltet.
        if (person.state() != State.TREATING || person.treatedUntil().isAfter(now)) {
            return Optional.empty();
        }
        Vehicle treating = vehicles.find(person.vehicleId()).orElseThrow();
        if (person.needsTransport() && !treating.post()) {
            // Den Sprechwunsch sendet das Fahrzeug bei der Auswertung, wenn alle seine Personen versorgt sind.
            persons.ready(personId);
        } else {
            persons.dismiss(personId);
            radio.send(treating.userId(), treating.id(), person.missionId(), 4,
                    person.name() + (person.needsTransport() ? " auf dem Behandlungsplatz versorgt" : " vor Ort versorgt, kein Transport"));
            dismissed = new Dismissed(person, treating.userId());
        }
        missionService.evaluate(person.missionId(), now);
        return Optional.ofNullable(dismissed);
    }

    /** Vor Ort versorgt von einem Fahrzeug des Spielers {@code helperId}. */
    public record Dismissed(Person person, long helperId) {
    }

    /**
     * Eigene Transaktion nach {@link #treated}: Dort kann der Einsatz enden und mehrere Konten sperren, eine zweite Buchung
     * davor oder danach verletzt deren feste Reihenfolge.
     */
    @Transactional
    public void payOnSite(Dismissed dismissed) {
        Person person = dismissed.person;
        double factor = missions.find(person.missionId()).map(TransportService::share).orElse(0.0);
        if (person.postPaid()) {
            return;
        }
        if (person.kind() == Kind.PATIENT && person.needsTransport()) {
            treasury.income(boosters.boosted(Map.of(dismissed.helperId, Math.round(postReward(person) * factor))),
                    "Behandlungsplatz: " + person.name(), "person", person.id());
        } else if (person.kind() == Kind.PATIENT && person.condition() != null && factor > 0) {
            treasury.income(boosters.boosted(Map.of(dismissed.helperId, missionService.reward(
                            Math.round(settings.getLong("patients.onSiteCredits") * careFactor(person) * factor)))),
                    "Versorgung vor Ort: " + person.name(), "person", person.id());
        }
    }

    /** Mögliche Ziele für ein Fahrzeug mit Sprechwunsch, die besten zuerst. */
    public Options options(long userId, long vehicleId) {
        Vehicle vehicle = requireWaiting(userId, vehicleId);
        List<Person> aboard = requireReady(vehicle);
        return new Options(aboard.get(0).visible(conditions), aboard.stream().map(p -> p.visible(conditions)).toList(),
                destinations(userId, vehicle, aboard), escort(vehicle, aboard).map(Vehicle::callsign).orElse(null), posts(vehicle, aboard),
                (int) care.places(userId, aboard.get(0)).stream().filter(b -> b.beds() > 0 && !reachable(b, vehicle, aboard.get(0).kind())).count());
    }

    /** Behandlungsplätze an der Einsatzstelle, auch die der anderen Spieler. Die mit den meisten freien Plätzen zuerst. */
    private List<Post> posts(Vehicle carrier, List<Person> aboard) {
        // Ohne Notarzt ist die Versorgung auch auf dem Behandlungsplatz nicht zu Ende.
        if (carrier.missionId() == null || aboard.get(0).kind() != Kind.PATIENT || rendezvous.needed(carrier.missionId(), aboard)) {
            return List.of();
        }
        Map<Long, Integer> lying = persons.atPosts(carrier.missionId());
        return vehicles.atScene(carrier.missionId()).stream().filter(v -> v.status() == 4 && v.post()).map(v -> {
            int places = catalog.vehicleType(v.typeId()).treatmentPlaces();
            int free = Math.max(0, places - lying.getOrDefault(v.id(), 0) - persons.allOfVehicle(v.id(), State.TREATING).size());
            return new Post(v.id(), v.callsign(), free, places,
                    aboard.stream().limit(Math.max(1, free)).filter(p -> !p.postPaid()).mapToLong(this::postReward).sum(), v.userId() == carrier.userId());
        }).filter(p -> p.places() > 0).sorted(Comparator.comparing(Post::free).reversed().thenComparing(Post::vehicleId)).toList();
    }

    /** Übergibt die Patienten auf einem Behandlungsplatz an der Einsatzstelle, das Fahrzeug ist dort gleich wieder frei. */
    public void deliver(long userId, long vehicleId, long postVehicleId) {
        long missionId = requireReady(requireWaiting(userId, vehicleId)).get(0).missionId();
        List<Person> handed = tx.execute(status -> {
            missions.lock(missionId);
            Vehicle vehicle = requireWaiting(userId, vehicleId);
            List<Person> aboard = requireReady(vehicle);
            if (rendezvous.needed(missionId, aboard)) {
                throw ApiException.conflict("Dieser Patient hat noch keinen Notarzt gesehen. Er trifft ihn erst auf dem Weg in die Klinik.");
            }
            Post post = posts(vehicle, aboard).stream().filter(p -> p.vehicleId() == postVehicleId).findFirst()
                    .orElseThrow(() -> ApiException.notFound("Diesen Behandlungsplatz gibt es hier nicht mehr."));
            if (post.free() == 0) {
                throw ApiException.conflict("Auf dem Behandlungsplatz ist gerade kein Platz frei.");
            }
            Instant now = Sql.now();
            Instant until = now.plus(Duration.ofMinutes(settings.getLong("treatment.bedMinutes")));
            List<Person> leaving = aboard.stream().limit(post.free()).toList();
            leaving.forEach(p -> {
                persons.toPost(p.id(), postVehicleId, until);
                persons.markPostPaid(p.id());
                jobs.schedule(LEAVE_JOB, p.id(), until);
            });
            aboard.stream().skip(post.free()).forEach(p -> persons.interrupt(p.id(), 0));
            vehicles.update(vehicle, 4, vehicle.missionId(), vehicle.positionAt(now), null, null, null);
            radio.markHandled(vehicleId);
            radio.send(userId, vehicleId, missionId, 4, (leaving.size() > 1 ? leaving.size() + " Patienten" : "Patient")
                    + " am Behandlungsplatz übergeben, wieder frei an der Einsatzstelle");
            events.publishEvent(new VehicleChanged(userId, vehicleId));
            missionService.evaluate(missionId, now);
            return leaving;
        });
        // Eigene Transaktionen, siehe payOnSite.
        handed.stream().filter(p -> !p.postPaid()).forEach(p -> tx.executeWithoutResult(status -> payOnSite(new Dismissed(p, userId))));
    }

    private long postReward(Person person) {
        return missionService.reward(Math.round(settings.getLong("economy.patientCredits") * settings.getLong("treatment.creditsPercent") / 100.0
                * careFactor(person)));
    }

    /** Ziele für alle Personen eines Fahrzeugs an der Einsatzstelle, die besten zuerst. */
    List<Destination> destinations(long userId, Vehicle vehicle, List<Person> aboard) {
        Person person = aboard.get(0);
        LatLon start = vehicle.positionAt(Sql.now());
        Catalog.VehicleType type = catalog.typeOf(vehicle);
        List<Building> places = care.places(userId, person).stream().filter(b -> capacity(b, person.kind()) > 0 && reachable(b, vehicle, person.kind())).toList();
        Map<Long, ClinicDesk.Closure> closed = person.kind() == Kind.PATIENT ? desk.closures(places.stream().map(Building::id).toList()) : Map.of();
        List<Building> nearest = places.stream()
                .sorted(Comparator.comparing((Building b) -> isFull(b, person.kind()))
                        .thenComparing(b -> !isSuitable(b, aboard))
                        .thenComparing(b -> closed.containsKey(b.id()))
                        .thenComparingDouble(b -> airDistance(start, b.position())))
                .toList();
        // Auch in einem großen Verbund bleiben die nächsten abgemeldeten Häuser wählbar.
        List<Building> late = nearest.size() <= MAX_DESTINATIONS ? List.of() : nearest.stream().skip(MAX_DESTINATIONS - MAX_CLOSED)
                .filter(b -> closed.containsKey(b.id()) && isSuitable(b, aboard) && !isFull(b, person.kind())).limit(MAX_CLOSED).toList();
        return Stream.concat(nearest.stream().limit(MAX_DESTINATIONS - late.size()), late.stream()).distinct()
                .map(b -> {
                    Journeys.TravelTime time = journeys.times(vehicle.userId(), List.of(new Journeys.Start(type, start)),
                            b.position(), person.kind() == Kind.PATIENT).get(0);
                    int capacity = capacity(b, person.kind());
                    boolean far = time != null && aboard.stream().anyMatch(p -> isFar(p, time.seconds()));
                    return new Destination(b.id(), b.name(), isSuitable(b, aboard),
                            Math.max(0, capacity - b.occupied()), capacity,
                            time == null ? null : time.seconds(),
                            time == null ? null : time.meters(),
                            boarding(b, aboard).stream().mapToLong(p -> reward(b, p, far && isFar(p, time.seconds()) ? FAR_PENALTY : 0)).sum(), far,
                            b.allianceId() != null ? Owner.ALLIANCE : b.userId() == userId ? Owner.OWN
                                    : Owner.MISSION,
                            time == null ? null : room(b, aboard, Sql.now().plusSeconds(time.seconds())), closed.get(b.id()));
                })
                .sorted(Comparator.comparing((Destination d) -> d.seconds() == null || d.free() == 0)
                        .thenComparing(d -> !d.suitable())
                        .thenComparing(d -> d.closure() != null)
                        .thenComparing(Destination::seconds, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** Der Bereich, den jemand an Bord braucht. Vor der Sichtung ist er nicht bekannt. */
    private ClinicDesk.Room room(Building building, List<Person> aboard, Instant arrive) {
        return desk.room(building, aboard.stream().filter(p -> p.kind() == Kind.PATIENT && p.assessed()).map(TransportService::arriving).toList(), arrive).orElse(null);
    }

    private static ClinicDesk.Arriving arriving(Person person) {
        return new ClinicDesk.Arriving(person.condition(), person.severity());
    }

    /** Rot eingestufte Patienten müssen schnell in die Klinik. */
    private boolean isFar(Person person, long seconds) {
        return person.kind() == Kind.PATIENT && person.condition() != null && person.severity() == 1
                && seconds > settings.getLong("patients.farMinutes") * 60;
    }

    /** Mit Patienten an Bord braucht ein Hubschrauber einen Landeplatz. */
    private boolean reachable(Building building, Vehicle vehicle, Kind kind) {
        return kind != Kind.PATIENT || !catalog.typeOf(vehicle).isAirborne() || buildings.canLand(building);
    }

    /** Kann der Spieler die Personen dieses Fahrzeugs dort anmelden? */
    boolean isDestination(long userId, Person person, long buildingId) {
        Vehicle vehicle = vehicles.find(person.vehicleId()).orElseThrow();
        return care.places(userId, person).stream().anyMatch(b -> b.id() == buildingId && capacity(b, person.kind()) > 0 && reachable(b, vehicle, person.kind()));
    }

    /**
     * Fährt ohne Rückfrage los: zum angemeldeten Ziel oder, bei Leichtverletzten, zum nächsten passenden mit freiem Platz.
     * Geht das nicht, meldet sich die Besatzung wie sonst auch mit einem Sprechwunsch.
     */
    void departAlone(long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).filter(v -> v.status() == 5).orElse(null);
        List<Person> aboard = vehicle == null ? List.of() : persons.allOfVehicle(vehicleId, State.READY);
        if (aboard.isEmpty()) {
            return;
        }
        try {
            if (care.leavesAlone(vehicle, aboard)) {
                Long target = aboard.stream().map(Person::targetId).filter(Objects::nonNull).findFirst().orElse(null);
                if (target != null) {
                    depart(vehicle.userId(), vehicleId, target);
                    return;
                }
                if (leave(vehicle.userId(), vehicle, aboard, destinations(vehicle.userId(), vehicle, aboard).stream().filter(Destination::suitable))) {
                    return;
                }
            }
        } catch (RuntimeException e) {
            log.info("Fahrzeug {} kann nicht selbst losfahren: {}", vehicleId, e.toString());
        }
        tx.executeWithoutResult(status -> {
            missions.lock(aboard.get(0).missionId());
            List<Person> left = persons.allOfVehicle(vehicleId, State.READY);
            vehicles.find(vehicleId).filter(v -> v.status() == 5 && !left.isEmpty()).ifPresent(v -> {
                Person first = left.get(0);
                persons.target(vehicleId, null);
                care.askForDestination(v, first.missionId(), left);
                missions.touch(first.missionId());
                events.publishEvent(new MissionUpdated(first.userId(), first.missionId()));
            });
        });
    }

    /** Fahrzeuge des Spielers, die an diesem Einsatz auf ein Ziel warten. */
    List<Long> waitingAt(long missionId, long userId) {
        return vehicles.atScene(missionId).stream().filter(v -> v.status() == 5 && v.userId() == userId).map(Vehicle::id).toList();
    }

    /** Ein Disponent wählt das Ziel: das nächste passende mit freiem Platz, notfalls eines ohne die Fachabteilung. */
    void departToNearest(long userId, long vehicleId) {
        Vehicle vehicle = requireWaiting(userId, vehicleId);
        List<Person> aboard = requireReady(vehicle);
        leave(userId, vehicle, aboard, destinations(userId, vehicle, aboard).stream());
    }

    /**
     * Zum ersten erreichbaren Ziel. Ist es weit weg oder gibt es keines, auf einen Behandlungsplatz an der Einsatzstelle.
     *
     * @return false, wenn nirgends Platz ist
     */
    private boolean leave(long userId, Vehicle vehicle, List<Person> aboard, java.util.stream.Stream<Destination> destinations) {
        Destination nearest = destinations.filter(d -> d.free() > 0 && d.seconds() != null).findFirst().orElse(null);
        Post post = nearest != null && nearest.seconds() <= settings.getLong("patients.farMinutes") * 60 ? null
                : posts(vehicle, aboard).stream().filter(p -> p.free() > 0).findFirst().orElse(null);
        if (post != null) {
            deliver(userId, vehicle.id(), post.vehicleId());
        } else if (nearest != null) {
            depart(userId, vehicle.id(), nearest.buildingId());
        }
        return post != null || nearest != null;
    }

    /** Beantwortet den Sprechwunsch: Das Fahrzeug fährt mit der Person zum gewählten Gebäude. */
    public void depart(long userId, long vehicleId, long buildingId) {
        depart(userId, vehicleId, buildingId, true);
    }

    /** @param forced auch in eine abgemeldete Klinik */
    void depart(long userId, long vehicleId, long buildingId, boolean forced) {
        Vehicle known = requireWaiting(userId, vehicleId);
        Person person = requireReady(known).get(0);
        Building target = care.places(userId, person).stream().filter(b -> b.id() == buildingId).findFirst()
                .orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
        if (capacity(target, person.kind()) == 0) {
            throw ApiException.badRequest(person.kind() == Kind.PATIENT ? "Dort gibt es keine Betten."
                    : "Dort gibt es keine Zellen.");
        }
        if (!reachable(target, known, person.kind())) {
            throw ApiException.conflict(target.name() + " hat keinen Landeplatz für Hubschrauber.");
        }
        LatLon start = known.positionAt(Sql.now());
        Route route = journeys.route(userId, catalog.typeOf(known), start, target.position(),
                        person.kind() == Kind.PATIENT)
                .orElseThrow(() -> ApiException.conflict("Dorthin gibt es keine Straßenverbindung."));
        Rendezvous.Meeting meeting = meeting(known, route);
        String spot = meeting == null ? null : rendezvous.place(meeting.spot());
        Route way = meeting == null ? route : meeting.carrier();
        tx.executeWithoutResult(status -> {
            // Hält die Mitgliedschaft fest, denn mit ihr endet der Zugriff auf Verbundsgebäude.
            memberships.hold(userId);
            missions.lock(person.missionId());
            Vehicle vehicle = requireWaiting(userId, vehicleId);
            List<Person> aboard = requireReady(vehicle);
            if (aboard.get(0).id() != person.id()) {
                throw ApiException.conflict("Dieser Sprechwunsch ist bereits erledigt.");
            }
            // Zeilensperre, damit das letzte Bett nicht doppelt vergeben wird.
            Building building = buildings.lock(buildingId)
                    .orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
            if (care.places(userId, person).stream().noneMatch(b -> b.id() == buildingId)) {
                throw ApiException.notFound("Gebäude nicht gefunden.");
            }
            if (!building.position().equals(target.position())) {
                throw ApiException.conflict("Das Gebäude ist gerade umgezogen. Bitte wähle das Ziel noch einmal.");
            }
            if (isFull(building, person.kind())) {
                throw ApiException.conflict(person.kind() == Kind.PATIENT ? "Dort ist kein Bett mehr frei."
                        : "Dort ist keine Zelle mehr frei.");
            }
            if (!forced && person.kind() == Kind.PATIENT && !desk.closures(List.of(buildingId)).isEmpty()) {
                throw ApiException.conflict(building.name() + " hat sich gerade abgemeldet. Wähle ein anderes Haus oder fahre es trotzdem an.");
            }
            Instant now = Sql.now();
            if (meeting != null && vehicles.lock(meeting.doctor().id()).filter(v -> v.version() == meeting.doctor().version()).isEmpty()) {
                throw ApiException.conflict("Beim Notarztfahrzeug hat sich gerade etwas geändert. Bitte wähle das Ziel noch einmal.");
            }
            Instant arrive = now.plusMillis(way.timeMs());
            List<Person> leaving = boarding(building, aboard);
            List<ClinicDesk.Announced> announced = new ArrayList<>();
            if (meeting != null && leaving.stream().noneMatch(Person::rendezvous)) {
                throw ApiException.conflict("Dort ist nicht genug Platz für alle. Der Patient, den der Notarzt unterwegs treffen soll, bliebe zurück. Wähle ein anderes Haus.");
            }
            leaving.forEach(p -> {
                persons.transport(p.id(), buildingId);
                if (p.kind() == Kind.PATIENT) {
                    announced.add(desk.announce(building, p.id(), arriving(p), arrive));
                }
                if (isFar(p, way.timeMs() / 1000)) {
                    persons.addScore(p.id(), FAR_PENALTY);
                }
            });
            // Für wen dort kein Platz mehr ist, der wartet an der Einsatzstelle auf ein anderes Fahrzeug.
            aboard.stream().filter(p -> !leaving.contains(p)).forEach(p -> persons.interrupt(p.id(), 0));
            vehicles.update(vehicle, 7, null, start, way, now, arrive);
            if (meeting != null) {
                meet(vehicle, meeting, leaving, person.missionId(), building, spot);
            }
            missions.markTransported(person.missionId(), vehicleId);
            (meeting == null ? escort(vehicle, leaving) : Optional.<Vehicle>empty()).ifPresent(e -> {
                accompany(e, person.missionId(), building, route, now, "texts.radio.escort");
                desk.escorted(leaving.stream().map(Person::id).toList(), e.id());
            });
            guard(vehicle, leaving).ifPresent(e -> accompany(e, person.missionId(), building, way, now, "texts.radio.guard"));
            jobs.schedule(VehicleService.ARRIVE_JOB, vehicleId, arrive);
            radio.markHandled(vehicleId);
            radio.send(userId, vehicleId, null, 7, (leaving.size() > 1
                    ? leaving.size() + (person.kind() == Kind.PATIENT ? " Patienten" : " Gefangene")
                    : person.kind() == Kind.PATIENT ? "Patient" : "Gefangener")
                    + " aufgenommen, Ziel: " + building.name() + answer(announced)
                    + (meeting == null ? "" : ". Treffen " + meeting.doctor().callsign() + " unterwegs: " + spot));
            events.publishEvent(new VehicleChanged(userId, vehicleId));
            buildings.changed(building);
            missionService.evaluate(person.missionId(), now);
        });
    }

    /** Straßenroute mit Sonderrechten von der Einsatzstelle in dieses Haus. */
    Optional<Route> way(Vehicle carrier, long buildingId) {
        return buildings.find(buildingId).flatMap(b -> journeys.route(carrier.userId(), catalog.typeOf(carrier), carrier.positionAt(Sql.now()), b.position(), true));
    }

    /** Der Treffpunkt mit dem Notarzt, {@code null}, wenn ihn niemand an Bord braucht oder er doch schon da ist. */
    private Rendezvous.Meeting meeting(Vehicle carrier, Route route) {
        if (!rendezvous.needed(carrier.missionId(), persons.allOfVehicle(carrier.id(), State.READY))) {
            return null;
        }
        return rendezvous.coming(carrier.missionId(), carrier.userId()).stream().findFirst().flatMap(d -> rendezvous.plan(d, route, Sql.now()))
                .orElseThrow(() -> ApiException.conflict("Der Notarzt ist für das Rendezvous gerade nicht erreichbar."));
    }

    /** Das Notarztfahrzeug biegt zum Treffpunkt ab und fährt danach hinter dem Rettungswagen her, um den Notarzt an der Klinik abzuholen. */
    private void meet(Vehicle carrier, Rendezvous.Meeting meeting, List<Person> leaving, long missionId, Building target, String spot) {
        Vehicle doctor = meeting.doctor();
        vehicles.setDoctorDue(carrier.id(), meeting.boarded());
        jobs.schedule(MissionService.DOCTOR_JOB, carrier.id(), meeting.boarded());
        Instant arrive = meeting.departs().plusMillis(meeting.follow().timeMs());
        vehicles.update(doctor, 7, null, meeting.follow().positionAt(meeting.departs(), meeting.departs()), meeting.follow(), meeting.departs(), arrive);
        missions.markTransported(missionId, doctor.id());
        jobs.schedule(VehicleService.ARRIVE_JOB, doctor.id(), arrive);
        desk.escorted(leaving.stream().map(Person::id).toList(), doctor.id());
        radio.send(doctor.userId(), doctor.id(), null, 7, "Fahren zum Rendezvous mit " + carrier.callsign() + ": " + spot + ". Danach weiter nach " + target.name());
        events.publishEvent(new VehicleChanged(doctor.userId(), doctor.id()));
    }

    /** Was die Klinik auf die Voranmeldung geantwortet hat. */
    private static String answer(List<ClinicDesk.Announced> announced) {
        if (announced.stream().anyMatch(ClinicDesk.Announced::forced)) {
            return ". Die Klinik ist abgemeldet, Zwangsbelegung";
        }
        Map<String, List<Boolean>> rooms = announced.stream().map(ClinicDesk.Announced::room).filter(Objects::nonNull)
                .collect(Collectors.groupingBy(ClinicDesk.Room::label, LinkedHashMap::new, Collectors.mapping(ClinicDesk.Room::free, Collectors.toList())));
        return rooms.isEmpty() ? "" : ". Voranmeldung: " + rooms.entrySet().stream().map(e -> {
            long free = e.getValue().stream().filter(f -> f).count();
            return e.getKey() + (free == e.getValue().size() ? " steht bereit" : free == 0 ? " ist belegt" : " für " + free + " von " + e.getValue().size() + " frei");
        }).collect(Collectors.joining(", "));
    }

    /**
     * Bei schweren Verletzungen begleitet ein Notarztfahrzeug den Transport. Hat das Fahrzeug selbst einen Notarzt oder
     * wartet an der Einsatzstelle noch jemand auf den letzten, fährt es allein.
     */
    private Optional<Vehicle> escort(Vehicle carrier, List<Person> leaving) {
        if (carrier.missionId() == null || !settings.getBoolean("transport.escort")
                || leaving.stream().noneMatch(p -> p.kind() == Kind.PATIENT && p.needsDoctor())
                || hasDoctor(carrier)) {
            return Optional.empty();
        }
        List<Vehicle> doctors = vehicles.atScene(carrier.missionId()).stream()
                .filter(v -> v.atScene() && hasDoctor(v)).toList();
        if (doctors.size() < 2 && persons.atScene(carrier.missionId()).stream().anyMatch(Person::waitsForDoctor)) {
            return Optional.empty();
        }
        // Wer selbst jemanden versorgt oder transportieren soll, bleibt.
        return doctors.stream().filter(v -> v.status() == 4 && !catalog.vehicleType(v.typeId()).isAirborne()
                        && persons.ofVehicle(v.id(), State.TREATING).isEmpty() && persons.ofVehicle(v.id(), State.READY).isEmpty())
                .min(Comparator.comparing(v -> v.userId() != carrier.userId()));
    }

    /** Zu einem verletzten Festgenommenen fährt eine Streife mit, die an der Einsatzstelle gerade niemanden bewacht. */
    private Optional<Vehicle> guard(Vehicle carrier, List<Person> leaving) {
        // Hinter einem Hubschrauber kommt keine Streife her.
        if (carrier.missionId() == null || catalog.vehicleType(carrier.typeId()).isAirborne() || leaving.stream().noneMatch(Person::detained)) {
            return Optional.empty();
        }
        return vehicles.atScene(carrier.missionId()).stream()
                .filter(v -> v.atScene() && v.status() == 4 && GUARDS.stream().anyMatch(catalog.vehicleType(v.typeId())::hasRole)
                        && persons.ofVehicle(v.id(), State.TREATING).isEmpty() && persons.ofVehicle(v.id(), State.READY).isEmpty())
                .min(Comparator.comparing(v -> v.userId() != carrier.userId()));
    }

    private boolean hasDoctor(Vehicle vehicle) {
        return catalog.vehicleType(vehicle.typeId()).hasRole(PersonCare.DOCTOR);
    }

    private void accompany(Vehicle escort, long missionId, Building target, Route route, Instant now, String text) {
        Instant depart = now.plusSeconds(ESCORT_GAP_SECONDS);
        Instant arrive = depart.plusMillis(route.timeMs());
        vehicles.update(escort, 7, null, escort.position(), route, depart, arrive);
        missions.markTransported(missionId, escort.id());
        jobs.schedule(VehicleService.ARRIVE_JOB, escort.id(), arrive);
        radio.send(escort.userId(), escort.id(), null, 7, radio.line(text).replace("{ziel}", target.name()));
        events.publishEvent(new VehicleChanged(escort.userId(), escort.id()));
    }

    /** Die Begleitung ist am Krankenhaus. Bis zum Ende der Übergabe bleibt sie dort. */
    private void arriveEscort(Vehicle vehicle) {
        vehicles.update(vehicle, 8, null, vehicle.positionAt(vehicle.arriveAt()), null, null, null);
        jobs.schedule(ESCORT_JOB, vehicle.id(), Sql.now().plusMillis(settings.getLong("transport.handoverSeconds") * 10 * desk.escortPercent(vehicle.id())));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
    }

    /** Übergabe beendet, das begleitende Fahrzeug ist wieder frei. */
    @Transactional
    public void escorted(long vehicleId) {
        Vehicle vehicle = vehicles.lock(vehicleId).orElse(null);
        if (vehicle == null || vehicle.status() != 8 || persons.ofVehicle(vehicleId, State.HANDOVER).isPresent()) {
            return;
        }
        vehicleService.release(vehicle, Sql.now());
        radio.send(vehicle.userId(), vehicleId, null, 1, radio.line("texts.radio.handedOver"));
    }

    /** Ankunft am Transportziel (Status 7 → 8). Aufgerufen vom Ankunfts-Job. */
    @Transactional
    public void arrive(Vehicle vehicle) {
        List<Person> aboard = persons.allOfVehicle(vehicle.id(), State.TRANSPORT);
        if (aboard.isEmpty()) {
            arriveEscort(vehicle);
            return;
        }
        Person person = aboard.get(0);
        missions.lock(person.missionId());
        Building target = buildings.find(person.buildingId()).orElseThrow();
        vehicles.update(vehicle, 8, null, target.position(), null, null, null);
        Instant handover = Sql.now().plusMillis(settings.getLong("transport.handoverSeconds") * 10 * desk.handoverPercent(aboard.stream().map(Person::id).toList()));
        aboard.forEach(p -> {
            persons.setState(p.id(), State.HANDOVER);
            jobs.schedule(HANDOVER_JOB, p.id(), handover);
        });
        radio.send(vehicle.userId(), vehicle.id(), null, 8, "Am Transportziel: " + target.name());
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        missions.touch(person.missionId());
        events.publishEvent(new MissionUpdated(person.userId(), person.missionId()));
    }

    /** Übergabe beendet: Vergütung, Bett oder Zelle belegt, Fahrzeug wieder frei. */
    @Transactional
    public void handOver(long personId) {
        Person known = persons.find(personId).orElse(null);
        Mission mission = known == null ? null : missions.lock(known.missionId()).orElse(null);
        if (mission == null) {
            return;
        }
        Person person = persons.find(personId).orElseThrow();
        if (person.state() != State.HANDOVER) {
            return;
        }
        Vehicle vehicle = vehicles.find(person.vehicleId()).orElseThrow();
        Building target = buildings.find(person.buildingId()).orElseThrow();
        Instant now = Sql.now();
        persons.handOver(personId);
        Duration stay = stay(person);
        PatientConditions.Condition condition = conditions.find(person.condition());
        Instant leaves = (person.kind() == Kind.PRISONER ? Optional.<Instant>empty() : clinics.admit(target.id(), personId, person.name(), person.condition(),
                condition == null ? null : condition.name(), condition == null ? null : person.severity(), person.department(), person.age(), stay, !mission.unpaid())).orElse(now.plus(stay));
        persons.leavesAt(personId, leaves);
        jobs.schedule(LEAVE_JOB, personId, leaves);
        buildings.changed(target);
        restocking.carried(mission, person, vehicle);
        boolean empty = persons.ofVehicle(vehicle.id(), State.HANDOVER).isEmpty();
        if (empty) {
            vehicleService.release(vehicle, now);
        }
        treasury.income(boosters.boosted(Map.of(vehicle.userId(),
                        Math.round(reward(target, person, 0) * (1 + desk.bonus(personId) / 100.0) * share(mission)))),
                (person.kind() == Kind.PATIENT ? "Patiententransport: " : "Gefangenentransport: ") + target.name(),
                "person", personId);
        if (empty) {
            radio.send(vehicle.userId(), vehicle.id(), null, 1, radio.line("texts.radio.handedOver"));
        }
        missions.touch(person.missionId());
        events.publishEvent(new MissionUpdated(person.userId(), person.missionId()));
    }

    /** Schwere Fälle bleiben länger in der Klinik als leichte. */
    private Duration stay(Person person) {
        if (person.kind() == Kind.PRISONER) {
            return Duration.ofMinutes(settings.getLong("transport.cellMinutes"));
        }
        Duration bed = Duration.ofMinutes(settings.getLong("transport.bedMinutes"));
        return person.condition() == null ? bed : switch (person.severity()) {
            case 1 -> bed.multipliedBy(3).dividedBy(2);
            case 3 -> bed.dividedBy(2);
            default -> bed;
        };
    }

    /**
     * Bett oder Zelle wird wieder frei.
     *
     * @return ein späterer Zeitpunkt, falls die Klinik noch mit der Behandlung beschäftigt ist
     */
    @Transactional
    public Instant leave(long personId) {
        Instant now = Sql.now();
        Person onPost = persons.find(personId).filter(p -> p.postId() != null).orElse(null);
        if (onPost != null) {
            leavePost(onPost, now);
            return null;
        }
        // Von einer früheren Übergabe an einem Behandlungsplatz ist womöglich noch ein Job übrig, ohne Klinikbetrieb zählt dann die Zeit am Bett.
        Instant until = clinics.staysUntil(personId).or(() -> persons.find(personId).filter(Person::postPaid).flatMap(p -> persons.leavesAt(p.id()))).orElse(now);
        if (until.isAfter(now)) {
            persons.leavesAt(personId, until);
            return until;
        }
        Person person = persons.find(personId).orElse(null);
        if (person != null && person.state() == State.ADMITTED) {
            persons.setState(personId, State.DONE);
            // Mit einem aufgelösten Verbund verschwindet auch das Gebäude.
            if (person.buildingId() != null) {
                buildings.find(person.buildingId()).ifPresent(buildings::changed);
            }
        }
        return null;
    }

    /** Der Platz ist frei, vielleicht wartet schon der Nächste darauf. */
    private void leavePost(Person person, Instant now) {
        Mission mission = missions.lock(person.missionId()).orElse(null);
        if (mission == null || persons.find(person.id()).filter(p -> p.state() == State.ADMITTED && p.postId() != null).isEmpty()
                || persons.staysBeyond(person.id(), now)) {
            return;
        }
        persons.setState(person.id(), State.DONE);
        if (mission.state() == MissionRepository.State.OPEN) {
            missionService.evaluate(mission.id(), now);
        }
    }

    private Vehicle requireWaiting(long userId, long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        if (vehicle.status() != 5) {
            throw ApiException.conflict("Dieser Sprechwunsch ist bereits erledigt.");
        }
        return vehicle;
    }

    /** Alle, die im Fahrzeug auf ihr Ziel warten, mindestens eine Person. */
    private List<Person> requireReady(Vehicle vehicle) {
        List<Person> aboard = persons.allOfVehicle(vehicle.id(), State.READY);
        if (aboard.isEmpty()) {
            throw ApiException.conflict("Dieser Sprechwunsch ist bereits erledigt.");
        }
        return aboard;
    }

    /** Wer im Gebäude noch Platz findet. Zuerst die, für die es dort die passende Fachabteilung gibt. */
    private static List<Person> boarding(Building building, List<Person> aboard) {
        int free = Math.max(0, capacity(building, aboard.get(0).kind()) - building.occupied());
        return aboard.stream().sorted(Comparator.comparing((Person p) -> !isSuitable(building, p))).limit(free).toList();
    }

    private static boolean isSuitable(Building building, List<Person> aboard) {
        return aboard.stream().allMatch(p -> isSuitable(building, p));
    }

    /** Testeinsätze bringen nichts, von Disponenten übernommene nur einen Teil. */
    private static double share(Mission mission) {
        return mission.unpaid() ? 0 : mission.creditsFactor();
    }

    private static double careFactor(Person person) {
        return 1 + person.score() / 100.0;
    }

    /** @param penalty Abzug in Prozent, der erst mit der Abfahrt feststeht */
    private long reward(Building target, Person person, int penalty) {
        if (person.kind() == Kind.PRISONER) {
            return missionService.reward(settings.getLong("economy.prisonerCredits"));
        }
        int bonus = person.department() == null ? 0 : target.bonuses().getOrDefault(person.department(), 0);
        // Mit der Übergabe an einem Behandlungsplatz ist ein Teil schon bezahlt.
        double open = person.postPaid() ? Math.max(0, 1 - settings.getLong("treatment.creditsPercent") / 100.0) : 1;
        return missionService.reward(Math.round(settings.getLong("economy.patientCredits") * open
                * (isSuitable(target, person) ? 1 + bonus / 100.0 : settings.getDouble("economy.wrongDepartmentFactor"))
                * (1 + Math.max(-PatientService.MAX_SCORE, person.score() + penalty) / 100.0)));
    }

    private static int capacity(Building building, Kind kind) {
        return kind == Kind.PATIENT ? building.beds() : building.cells();
    }

    private static boolean isFull(Building building, Kind kind) {
        return building.occupied() >= capacity(building, kind);
    }

    private static boolean isSuitable(Building building, Person person) {
        return person.department() == null || building.departments().contains(person.department());
    }

    /** Nur zur Vorauswahl, die Fahrzeit kommt immer aus dem Routing. */
    private static double airDistance(LatLon a, LatLon b) {
        double x = (b.lon() - a.lon()) * Math.cos(Math.toRadians(a.lat()));
        return Math.hypot(x, b.lat() - a.lat());
    }

    @Component
    static class TreatedHandler implements JobHandler {

        private final TransportService transports;

        TreatedHandler(TransportService transports) {
            this.transports = transports;
        }

        @Override
        public String type() {
            return PersonCare.TREATED_JOB;
        }

        @Override
        public Instant run(long personId) {
            transports.treated(personId).ifPresent(transports::payOnSite);
            return null;
        }
    }

    @Component
    static class DepartHandler implements JobHandler {

        private final TransportService transports;

        DepartHandler(TransportService transports) {
            this.transports = transports;
        }

        @Override
        public String type() {
            return DEPART_JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            transports.departAlone(vehicleId);
            return null;
        }
    }

    @Component
    static class HandoverHandler implements JobHandler {

        private final TransportService transports;

        HandoverHandler(TransportService transports) {
            this.transports = transports;
        }

        @Override
        public String type() {
            return HANDOVER_JOB;
        }

        @Override
        public Instant run(long personId) {
            transports.handOver(personId);
            return null;
        }
    }

    @Component
    static class EscortHandler implements JobHandler {

        private final TransportService transports;

        EscortHandler(TransportService transports) {
            this.transports = transports;
        }

        @Override
        public String type() {
            return ESCORT_JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            transports.escorted(vehicleId);
            return null;
        }
    }

    @Component
    static class LeaveHandler implements JobHandler {

        private final TransportService transports;

        LeaveHandler(TransportService transports) {
            this.transports = transports;
        }

        @Override
        public String type() {
            return LEAVE_JOB;
        }

        @Override
        public Instant run(long personId) {
            return transports.leave(personId);
        }
    }
}
