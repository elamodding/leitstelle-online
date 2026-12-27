package de.leitstellelive.missions;

import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.rewards.BoosterService.Booster;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Beginnt ein Booster für die Fahrgeschwindigkeit, werden auch Fahrzeuge schneller, die schon unterwegs sind: Der Rest des Weges
 * bekommt einen neuen Zeitplan. Das Tempo behalten sie bis zum Ziel, wie jede Fahrt, die mit einem Booster begonnen hat.
 */
@Component
public class TripBooster implements JobHandler {

    /** Danach noch einmal: Eine Fahrt kann gerade noch mit dem alten Tempo berechnet worden sein. */
    private static final Duration AGAIN = Duration.ofSeconds(10);

    private final BoosterService boosters;
    private final VehicleRepository vehicles;
    private final MissionRepository missions;
    private final JobService jobs;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;

    TripBooster(BoosterService boosters, VehicleRepository vehicles, MissionRepository missions, JobService jobs, TransactionTemplate tx,
                ApplicationEventPublisher events) {
        this.boosters = boosters;
        this.vehicles = vehicles;
        this.missions = missions;
        this.jobs = jobs;
        this.tx = tx;
        this.events = events;
    }

    @Override
    public String type() {
        return BoosterService.TRIP_JOB;
    }

    @Override
    public Instant run(long boosterId) {
        Booster booster = boosters.running(boosterId).orElse(null);
        if (booster == null) {
            return null;
        }
        Instant now = Sql.now();
        for (long userId : boosters.reached(booster)) {
            double factor = boosters.factor(userId, Kind.SPEED);
            vehicles.travelling(List.of(userId)).forEach(id -> tx.executeWithoutResult(status -> hurry(id, factor)));
        }
        return now.isBefore(booster.startsAt().plus(AGAIN)) ? now.plus(AGAIN) : null;
    }

    private void hurry(long vehicleId, double factor) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        if (known == null) {
            return;
        }
        // Wie überall erst der Einsatz, dann das Fahrzeug.
        if (known.missionId() != null) {
            missions.lock(known.missionId());
        }
        Vehicle vehicle = vehicles.lock(vehicleId).orElse(null);
        Instant now = Sql.now();
        if (vehicle == null || !Objects.equals(vehicle.missionId(), known.missionId()) || vehicle.atScene() || vehicle.route() == null || vehicle.departAt() == null
                || vehicle.arriveAt() == null || !vehicle.arriveAt().isAfter(now) || vehicle.route().boost() >= factor) {
            return;
        }
        long elapsed = Duration.between(vehicle.departAt(), now).toMillis();
        double faster = factor / vehicle.route().boost();
        Route route = vehicle.route().hurried(elapsed, faster).withBoost(factor);
        Instant arrive = vehicle.departAt().plusMillis(route.timeMs());
        Instant doctor = vehicle.doctorDue() == null ? null : vehicle.departAt().plusMillis(
                Route.hurriedAt(Duration.between(vehicle.departAt(), vehicle.doctorDue()).toMillis(), elapsed, faster));
        if (!vehicles.reschedule(vehicle, route, arrive, doctor)) {
            return;
        }
        if (vehicle.missionId() != null) {
            missions.expect(vehicle.missionId(), vehicleId, arrive);
        }
        jobs.pullForward(StagingService.FOLLOW_JOB, vehicleId, arrive.plusSeconds(StagingService.FOLLOW_SECONDS));
        // Die Jobs für die alten Zeiten finden nichts mehr zu tun.
        jobs.schedule(VehicleService.ARRIVE_JOB, vehicleId, arrive);
        if (doctor != null) {
            jobs.schedule(MissionService.DOCTOR_JOB, vehicleId, doctor);
        }
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
    }
}
