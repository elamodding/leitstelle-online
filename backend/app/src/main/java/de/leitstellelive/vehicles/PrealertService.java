package de.leitstellelive.vehicles;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.vehicles.VehicleRepository.Prealert;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Voralarm. Die Besatzung macht sich schon fertig, bei Ehrenamtlichen kommt sie zur Wache. Beim Alarm fährt das Fahrzeug dann ohne
 * Ausrückzeit los. Nach einer einstellbaren Zeit endet der Voralarm von selbst, verlängern lässt er sich nicht.
 */
@Service
public class PrealertService {

    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final Turnout turnout;
    private final GameSettings settings;
    private final TransactionTemplate tx;
    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    PrealertService(VehicleRepository vehicles, BuildingService buildings, Turnout turnout, GameSettings settings, TransactionTemplate tx,
                    JdbcClient db, ApplicationEventPublisher events) {
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.turnout = turnout;
        this.settings = settings;
        this.tx = tx;
        this.db = db;
        this.events = events;
    }

    /**
     * Voralarmiert, was davon einsatzbereit auf seiner Wache steht. Ein laufender Voralarm bleibt, wie er ist.
     *
     * @return die neu voralarmierten Fahrzeuge
     */
    public List<Vehicle> call(long userId, Collection<Long> ids) {
        long minutes = settings.getLong("turnout.prealertMinutes");
        if (minutes <= 0) {
            throw ApiException.conflict("Der Voralarm ist gerade abgeschaltet.");
        }
        List<Vehicle> wanted = own(userId, ids).stream().filter(PrealertService::isReady).toList();
        // Fragt den Routing-Dienst und gehört deshalb vor die Transaktion.
        turnout.prepare(wanted);
        List<Long> called = tx.execute(status -> {
            wanted.stream().map(Vehicle::buildingId).collect(Collectors.toCollection(TreeSet::new)).forEach(buildings::lock);
            List<Vehicle> ready = new ArrayList<>();
            wanted.stream().map(Vehicle::id).sorted().forEach(id -> vehicles.lock(id).filter(v -> v.userId() == userId && isReady(v)).ifPresent(ready::add));
            Instant now = Sql.now();
            Map<Long, Turnout.Delay> delays = turnout.roll(ready, now);
            for (Vehicle vehicle : ready) {
                Turnout.Delay delay = delays.get(vehicle.id());
                vehicles.setPrealert(vehicle.id(), new Prealert(delay == null ? now : now.plus(delay.time()), now.plus(Duration.ofMinutes(minutes))));
                events.publishEvent(new VehicleChanged(userId, vehicle.id()));
            }
            new TreeMap<>(ready.stream().collect(Collectors.groupingBy(Vehicle::buildingId))).forEach((station, group) -> turnout.attend(station, now,
                    Turnout.shared(delays, group.stream().map(Vehicle::id).toList()), Math.min(people(station), group.stream().mapToInt(Vehicle::crew).sum())));
            return ready.stream().map(Vehicle::id).toList();
        });
        if (called.isEmpty()) {
            throw ApiException.conflict("Voralarmieren geht nur einsatzbereit auf der Wache (Status 2).");
        }
        return vehicles.findAll(called);
    }

    /** Die Besatzung darf wieder wegtreten. */
    public List<Vehicle> cancel(long userId, Collection<Long> ids) {
        List<Long> known = own(userId, ids).stream().map(Vehicle::id).sorted().toList();
        tx.executeWithoutResult(status -> known.forEach(id -> vehicles.lock(id).filter(v -> v.userId() == userId && v.prealert() != null).ifPresent(v -> {
            vehicles.setPrealert(id, null);
            events.publishEvent(new VehicleChanged(userId, id));
        })));
        return vehicles.findAll(known);
    }

    private List<Vehicle> own(long userId, Collection<Long> ids) {
        List<Vehicle> own = vehicles.findAll(new TreeSet<>(ids)).stream().filter(v -> v.userId() == userId).toList();
        if (own.isEmpty()) {
            throw ApiException.notFound("Fahrzeug nicht gefunden.");
        }
        return own;
    }

    private static boolean isReady(Vehicle vehicle) {
        return vehicle.status() == 2 && vehicle.atStation() && vehicle.isAvailable() && vehicle.prealert() == null;
    }

    private int people(long buildingId) {
        return db.sql("SELECT count(*) FROM personnel WHERE building_id = :id").param("id", buildingId).query(Integer.class).single();
    }
}
