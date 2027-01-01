package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.missions.PersonRepository.State;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Notarzt-Rendezvous: Ist der Notarzt noch weit weg, versorgt die Besatzung des Rettungswagens den Patienten allein und
 * fährt ihm entgegen Richtung Klinik. Die Fahrt selbst plant {@link TransportService#depart}.
 */
@Service
class RendezvousService {

    /** Weniger bringt niemandem etwas. */
    private static final int WORTHWHILE_SECONDS = 60;

    /**
     * Vorschlag für einen wartenden Patienten.
     *
     * @param carrier      Rettungswagen vor Ort
     * @param doctor       Notarztfahrzeug auf der Anfahrt
     * @param doctorIn     Sekunden, bis es an der Einsatzstelle wäre
     * @param clinicId     vorgeschlagenes Ziel
     * @param place        Treffpunkt in Worten, fehlt, wenn der Notarzt noch während der Versorgung eintrifft
     * @param meetIn       Sekunden bis zum Treffen
     * @param savedSeconds so viel früher ist der Patient in der Klinik
     */
    record Offer(String carrier, String doctor, long doctorIn, long clinicId, String clinic, String place, LatLon spot, Long meetIn, long savedSeconds) {
    }

    private final Rendezvous rendezvous;
    private final TransportService transports;
    private final PersonRepository persons;
    private final PersonCare care;
    private final MissionRepository missions;
    private final MissionService missionService;
    private final VehicleRepository vehicles;
    private final Journeys journeys;
    private final Catalog catalog;
    private final GameSettings settings;
    private final RadioService radio;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    RendezvousService(Rendezvous rendezvous, TransportService transports, PersonRepository persons, PersonCare care, MissionRepository missions, MissionService missionService,
                      VehicleRepository vehicles, Journeys journeys, Catalog catalog, GameSettings settings, RadioService radio,
                      ApplicationEventPublisher events, TransactionTemplate tx) {
        this.rendezvous = rendezvous;
        this.transports = transports;
        this.persons = persons;
        this.care = care;
        this.missions = missions;
        this.missionService = missionService;
        this.vehicles = vehicles;
        this.journeys = journeys;
        this.catalog = catalog;
        this.settings = settings;
        this.radio = radio;
        this.events = events;
        this.tx = tx;
    }

    /** Wer fährt und wer entgegenkommt. */
    private record Pair(Vehicle carrier, Vehicle doctor) {
    }

    /** Kommt ein Rendezvous für diesen Patienten infrage? Ob es Zeit spart, zeigt erst {@link #offer}. */
    private Optional<Pair> pair(long userId, Person p, Instant now) {
        if (!rendezvous.enabled() || p.kind() != Kind.PATIENT || p.state() != State.WAITING || !p.assessed() || !p.needsTransport() || !p.waitsForDoctor()
                || rendezvous.doctorAtScene(p.missionId())) {
            return Optional.empty();
        }
        List<Person> others = persons.atScene(p.missionId()).stream().filter(o -> o.id() != p.id()).toList();
        // Die nächsten sind schon anderen versprochen.
        List<Vehicle> doctors = rendezvous.coming(p.missionId(), userId).stream().skip(others.stream().filter(Person::rendezvous).count()).toList();
        // Der einzige Notarzt fährt nicht weg, wenn an der Einsatzstelle noch jemand auf ihn wartet.
        if (doctors.size() < 2 && others.stream().anyMatch(Person::waitsForDoctor)) {
            return Optional.empty();
        }
        long least = settings.getLong("transport.rendezvousMinutes") * 60;
        Vehicle doctor = doctors.stream().findFirst().filter(v -> Duration.between(now, v.arriveAt()).toSeconds() >= least).orElse(null);
        if (doctor == null) {
            return Optional.empty();
        }
        return vehicles.atScene(p.missionId()).stream().filter(v -> v.userId() == userId && free(v, p)).findFirst().map(v -> new Pair(v, doctor));
    }

    private boolean free(Vehicle vehicle, Person person) {
        Catalog.VehicleType type = catalog.vehicleType(vehicle.typeId());
        return vehicle.status() == 4 && !vehicle.post() && !type.isAirborne() && type.hasRole(person.role()) && persons.allOfVehicle(vehicle.id(), State.TREATING).isEmpty()
                && persons.allOfVehicle(vehicle.id(), State.READY).isEmpty();
    }

    /** Treffpunkt und gesparte Zeit, leer, wenn das Warten nicht länger dauert. */
    Optional<Offer> offer(long userId, Person person) {
        Instant now = Sql.now();
        Pair pair = pair(userId, person, now).orElse(null);
        if (pair == null) {
            return Optional.empty();
        }
        TransportService.Destination clinic = transports.destinations(userId, pair.carrier, List.of(person)).stream()
                .filter(d -> d.free() > 0 && d.seconds() != null && d.closure() == null).findFirst().orElse(null);
        if (clinic == null) {
            return Optional.empty();
        }
        long wait = Duration.between(now, pair.doctor.arriveAt()).toSeconds();
        if (wait * 1000 <= person.remainingMs()) {
            return wait < WORTHWHILE_SECONDS ? Optional.empty()
                    : Optional.of(new Offer(pair.carrier.callsign(), pair.doctor.callsign(), wait, clinic.buildingId(), clinic.name(), null, null, null, wait));
        }
        Instant leave = now.plusMillis(person.remainingMs());
        Route route = transports.way(pair.carrier, clinic.buildingId()).orElse(null);
        Rendezvous.Meeting meeting = route == null ? null : rendezvous.plan(pair.doctor, route, leave).orElse(null);
        if (meeting == null) {
            return Optional.empty();
        }
        long saved = wait - (meeting.carrier().timeMs() - route.timeMs()) / 1000;
        return saved < WORTHWHILE_SECONDS ? Optional.empty() : Optional.of(new Offer(pair.carrier.callsign(), pair.doctor.callsign(), wait, clinic.buildingId(), clinic.name(),
                rendezvous.place(meeting.spot()), meeting.spot(), Duration.between(now, meeting.boarded()).toSeconds(), saved));
    }

    /** Die Besatzung fängt ohne den Notarzt an und meldet den Patienten gleich in der Klinik an. */
    void agree(long userId, long personId, long buildingId) {
        tx.executeWithoutResult(status -> {
            Person known = persons.find(personId).orElseThrow(() -> ApiException.notFound("Person nicht gefunden."));
            Mission mission = missions.lock(known.missionId()).orElseThrow(() -> ApiException.notFound("Person nicht gefunden."));
            Person person = persons.find(personId).orElseThrow();
            Instant now = Sql.now();
            Pair pair = pair(userId, person, now).orElseThrow(() -> ApiException.conflict("Ein Rendezvous ist hier nicht mehr möglich."));
            persons.meetDoctor(personId);
            care.treat(person, pair.carrier, now.plusMillis(person.remainingMs()));
            if (transports.isDestination(userId, persons.find(personId).orElseThrow(), buildingId)) {
                persons.target(pair.carrier.id(), buildingId);
            }
            radio.send(userId, pair.carrier.id(), mission.id(), 4, "Rendezvous mit " + pair.doctor.callsign() + " vereinbart, versorgen den Patienten und fahren dann entgegen");
            missions.addReport(mission.id(), null, "Notarzt-Rendezvous: " + pair.carrier.callsign() + " versorgt " + person.name() + " und fährt "
                    + pair.doctor.callsign() + " entgegen.", now);
            missionService.evaluate(mission.id(), now);
        });
    }

    /** Am Treffpunkt: Der Notarzt ist in den Rettungswagen umgestiegen. Nach einem Zeitwechsel durch einen Booster gibt es einen neuen Job. */
    void boarded(long vehicleId) {
        tx.executeWithoutResult(status -> {
            Vehicle vehicle = vehicles.lock(vehicleId).orElse(null);
            if (vehicle == null || vehicle.status() != 7 || vehicle.doctorDue() == null || vehicle.doctorDue().isAfter(Sql.now())) {
                return;
            }
            vehicles.reschedule(vehicle, vehicle.route(), vehicle.arriveAt(), null);
            radio.send(vehicle.userId(), vehicleId, null, 7, "Notarzt ist zugestiegen, fahren weiter zur Klinik");
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        });
    }
}
