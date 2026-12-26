package de.leitstellelive.staff;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.vehicles.DutyHours;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Dienstzeiten von Fahrzeugen. Außerhalb steht ein Fahrzeug im Status 6 auf der Wache. Ist es bei Dienstschluss unterwegs,
 * erledigt es seine Einsätze noch und nimmt nur keine neuen mehr an.
 */
@Service
public class ShiftService implements JobHandler, ApplicationRunner {

    /** Für welche Fahrzeuge desselben Typs eine Dienstzeit gelten soll. */
    public enum Scope { VEHICLE, STATION, ALL }

    static final String JOB = "vehicle.duty";

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final PersonnelService personnel;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    ShiftService(JdbcClient db, VehicleRepository vehicles, BuildingService buildings, PersonnelService personnel,
                 JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.personnel = personnel;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /**
     * Jedes Fahrzeug in einer eigenen Transaktion, damit große Fuhrparks keine langen Sperren halten.
     *
     * @param duty {@code null} für rund um die Uhr
     */
    public List<Vehicle> set(long userId, long vehicleId, DutyHours duty, Scope scope) {
        Vehicle chosen = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        Stream<Vehicle> targets = switch (scope) {
            case VEHICLE -> Stream.of(chosen);
            case STATION -> vehicles.ofBuilding(chosen.buildingId()).stream();
            case ALL -> vehicles.ofUser(userId).stream();
        };
        List<Long> ids = targets.filter(v -> v.typeId() == chosen.typeId()).map(Vehicle::id).toList();
        ids.forEach(id -> tx.executeWithoutResult(status -> save(id, duty)));
        return vehicles.findAll(ids);
    }

    private void save(long id, DutyHours duty) {
        if (lock(id) == null) {
            return;
        }
        vehicles.setDuty(id, duty);
        if (duty == null) {
            jobs.cancelUnique(JOB, id);
        } else {
            jobs.replaceUnique(JOB, id, duty.nextChange(Sql.now()));
        }
        update(id);
    }

    /** Setzt den nächsten Wechsel eines Fahrzeugs mit Dienstzeit an, das nicht über {@link #save} dazu kam. */
    @Transactional
    public void plan(long id) {
        run(id);
        vehicles.find(id).filter(v -> v.duty() != null).ifPresent(v -> jobs.replaceUnique(JOB, id, v.duty().nextChange(Sql.now())));
    }

    private Vehicle lock(long id) {
        Vehicle known = vehicles.find(id).orElse(null);
        if (known == null) {
            return null;
        }
        buildings.lock(known.buildingId());
        return vehicles.lock(id).orElse(null);
    }

    private void update(long id) {
        personnel.refresh(id);
        vehicles.find(id).ifPresent(v -> events.publishEvent(new VehicleChanged(v.userId(), id)));
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    @Transactional
    public Instant run(long id) {
        Vehicle vehicle = lock(id);
        if (vehicle == null || vehicle.duty() == null) {
            return null;
        }
        update(id);
        return vehicle.duty().nextChange(Sql.now());
    }

    @Override
    public void run(ApplicationArguments args) {
        settle();
    }

    /** Nach einem Start oder Hard-Reset: Status und geplante Wechsel passen wieder zur Uhrzeit. */
    public void settle() {
        db.sql("SELECT id FROM vehicles WHERE duty_json IS NOT NULL ORDER BY id").query(Long.class).list()
                .forEach(id -> tx.executeWithoutResult(status -> {
                    Vehicle vehicle = lock(id);
                    if (vehicle != null && vehicle.duty() != null) {
                        personnel.refresh(id);
                        jobs.replaceUnique(JOB, id, vehicle.duty().nextChange(Sql.now()));
                    }
                }));
    }
}
