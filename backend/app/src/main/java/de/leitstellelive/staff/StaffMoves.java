package de.leitstellelive.staff;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.routing.Route;
import de.leitstellelive.staff.PersonnelRepository.Member;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verlegt Personal mit einem Fahrzeug auf eine andere eigene Wache. Eine Person bleibt am Steuer und fährt danach zurück. Wer mitfährt,
 * gehört schon ab der Abfahrt zur neuen Wache, dort anfangen kann er erst nach der Ankunft. So zählt sein Platz nie doppelt.
 */
@Service
public class StaffMoves {

    private final PersonnelRepository personnel;
    private final PersonnelService staff;
    private final VehicleRepository vehicles;
    private final VehicleService trips;
    private final Journeys journeys;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final GameSettings settings;
    private final EconomyService economy;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    StaffMoves(PersonnelRepository personnel, PersonnelService staff, VehicleRepository vehicles, VehicleService trips, Journeys journeys, BuildingService buildings,
               Catalog catalog, GameSettings settings, EconomyService economy, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.personnel = personnel;
        this.staff = staff;
        this.vehicles = vehicles;
        this.trips = trips;
        this.journeys = journeys;
        this.buildings = buildings;
        this.catalog = catalog;
        this.settings = settings;
        this.economy = economy;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** @param fee Gebühr, die der Spieler gesehen und bestätigt hat */
    public void start(long userId, long fromId, long targetId, long vehicleId, Set<Long> ids, long fee) {
        if (!settings.getBoolean("feature.staffMoves")) {
            throw ApiException.conflict("Das Verlegen von Personal ist derzeit abgeschaltet.");
        }
        if (fromId == targetId) {
            throw ApiException.badRequest("Wähle eine andere Wache als Ziel.");
        }
        Building target = buildings.find(targetId).filter(b -> b.userId() == userId && b.allianceId() == null).orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
        Vehicle known = vehicles.find(vehicleId).filter(v -> v.userId() == userId && v.buildingId() == fromId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        CourseService.requireParked(known);
        // Eine Route zu berechnen dauert, deshalb vor den Sperren.
        Route route = journeys.route(userId, catalog.typeOf(known), known.position(), target.position(), false)
                .orElseThrow(() -> ApiException.conflict(known.callsign() + " findet keinen Weg zu dieser Wache."));
        tx.executeWithoutResult(status -> depart(userId, known, target, route, ids, fee));
    }

    private void depart(long userId, Vehicle known, Building planned, Route route, Set<Long> ids, long fee) {
        LongStream.of(known.buildingId(), planned.id()).sorted().forEach(buildings::lock);
        Building from = own(userId, known.buildingId());
        Building target = own(userId, planned.id());
        List<Member> members = personnel.findAll(ids);
        if (members.size() != ids.size() || members.stream().anyMatch(m -> m.buildingId() != from.id())) {
            throw ApiException.notFound("Mindestens eine Person gehört nicht zu dieser Wache.");
        }
        members.stream().filter(Member::isAway).findFirst().ifPresent(m -> {
            throw ApiException.conflict(m.name() + " ist gerade in einem Lehrgang oder unterwegs.");
        });
        requireSuitable(from, target, members.size());
        staff.requireRest(from, members);
        List<Vehicle> affected = staff.lockAtStation(members, Set.of(known.id()));
        Vehicle vehicle = affected.stream().filter(v -> v.id() == known.id()).findFirst().orElseThrow();
        CourseService.requireParked(vehicle);
        trips.requireNotLent(vehicle.id());
        if (vehicle.buildingId() != from.id() || !vehicle.position().equals(known.position()) || !target.position().equals(planned.position())) {
            throw ApiException.conflict("Das Fahrzeug oder die Wache steht inzwischen woanders. Versuch es noch einmal.");
        }
        Catalog.VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        if (type.isAirborne()) {
            throw ApiException.badRequest("Personal verlegst du mit einem Fahrzeug, das auf der Straße fährt.");
        }
        if (members.size() > type.maxCrew() - 1) {
            throw ApiException.conflict("In " + vehicle.callsign() + (type.maxCrew() < 2 ? " ist neben dem Fahrer kein Platz." : " ist neben dem Fahrer nur Platz für " + (type.maxCrew() - 1) + "."));
        }
        if (fee != settings.getLong("staff.moveFee") * members.size()) {
            throw ApiException.conflict("Die Bearbeitungsgebühr hat sich geändert. Bitte sieh sie dir noch einmal an.");
        }
        Member driver = driver(vehicle, ids);
        Instant now = Sql.now();
        Instant arrive = now.plusMillis(route.timeMs());
        personnel.transfer(ids, target.id(), vehicle.id());
        personnel.board(List.of(driver.id()), vehicle.id());
        if (driver.vehicleId() == null && !from.volunteer()) {
            // Sonst käme ein Fahrzeug, dessen ganze Besatzung wechselt, leer zurück.
            personnel.assign(List.of(driver.id()), vehicle.id());
        }
        vehicles.update(vehicle, 6, null, vehicle.position(), route, now, arrive);
        vehicles.setCrew(vehicle.id(), members.size() + 1, PersonnelService.countTrainings(Stream.concat(members.stream(), Stream.of(driver)).toList()), 6);
        vehicles.setSchoolTrip(vehicle.id(), true, null);
        jobs.schedule(VehicleService.ARRIVE_JOB, vehicle.id(), arrive);
        affected.forEach(v -> staff.refresh(v.id()));
        staff.refreshVolunteers(from.id());
        events.publishEvent(new VehicleChanged(userId, vehicle.id()));
        events.publishEvent(new BuildingChanged(userId, from.id()));
        events.publishEvent(new BuildingChanged(userId, target.id()));
        if (fee > 0) {
            economy.book(userId, -fee, "Bearbeitungsgebühr: " + members.size() + (members.size() == 1 ? " Person" : " Personen") + " nach " + target.name(), "staff-move", target.id());
        }
        buildings.requireFirstVehicleAffordable(userId);
    }

    private Building own(long userId, long id) {
        return buildings.find(id).filter(b -> b.userId() == userId && b.allianceId() == null).orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
    }

    private void requireSuitable(Building from, Building target, int people) {
        if (target.unfinished()) {
            throw ApiException.conflict(target.name() + " ist noch im Bau.");
        }
        if (!catalog.buildingType(from.typeId()).org().equals(catalog.buildingType(target.typeId()).org())) {
            throw ApiException.conflict("Das Personal kann nur auf eine Wache derselben Organisation wechseln.");
        }
        int free = Math.max(0, target.personnelCapacity() - target.personnel());
        if (people > free) {
            throw ApiException.conflict("Auf " + target.name() + (free == 0 ? " ist kein Platz für weiteres Personal." : " ist nur noch Platz für " + free + "."));
        }
    }

    /** Wer eingeteilt ist, fährt zuerst, sonst jemand Freies. Andere Fahrzeuge behalten ihre Besatzung. */
    private Member driver(Vehicle vehicle, Set<Long> passengers) {
        return personnel.ofBuilding(vehicle.buildingId()).stream().filter(m -> !m.isAway() && !passengers.contains(m.id()))
                .filter(m -> m.vehicleId() == null || m.vehicleId() == vehicle.id())
                .min(Comparator.comparing((Member m) -> !Objects.equals(m.vehicleId(), vehicle.id())).thenComparing(m -> m.trainings().size()).thenComparing(Member::id))
                .orElseThrow(() -> ApiException.conflict("Eine Person muss fahren und kommt mit dem Fahrzeug zurück. Lass dafür jemanden zurück, der frei oder auf " + vehicle.callsign() + " eingeteilt ist."));
    }

    /** Am Ziel steigen alle aus, die dorthin gehören. Das Fahrzeug fährt mit einer Person heim. */
    public void arrive(Vehicle known) {
        tx.executeWithoutResult(status -> {
            LongStream.of(known.buildingId(), known.movingTo()).sorted().forEach(buildings::lock);
            Vehicle vehicle = vehicles.lock(known.id()).orElse(null);
            // Hat das Team die Fahrt inzwischen beendet, ist schon alles erledigt.
            if (vehicle == null || !Objects.equals(vehicle.movingTo(), known.movingTo()) || vehicle.arriveAt() == null || vehicle.arriveAt().isAfter(Sql.now())) {
                return;
            }
            personnel.alightAt(vehicle.id(), vehicle.movingTo());
            List<Member> driver = personnel.aboard(vehicle.id());
            vehicles.setCrew(vehicle.id(), driver.size(), PersonnelService.countTrainings(driver), 6);
            trips.leaveSchool(vehicle.id(), Sql.now(), 0);
            staff.joined(vehicle.userId(), vehicle.movingTo());
        });
    }
}
