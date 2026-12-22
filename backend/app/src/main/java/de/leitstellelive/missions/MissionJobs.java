package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Zeitgesteuerte Ereignisse rund um Einsätze. */
final class MissionJobs {

    private MissionJobs() {
    }

    /** Ankunft eines Fahrzeugs: am Einsatzort (Status 3 → 4) oder auf der Wache (Status 1 → 2). */
    @Component
    static class VehicleArrivalHandler implements JobHandler {

        private final VehicleRepository vehicles;
        private final BuildingService buildings;
        private final MissionService missions;
        private final ApplicationEventPublisher events;
        private final TransactionTemplate tx;

        VehicleArrivalHandler(VehicleRepository vehicles, BuildingService buildings, MissionService missions,
                              ApplicationEventPublisher events, TransactionTemplate tx) {
            this.vehicles = vehicles;
            this.buildings = buildings;
            this.missions = missions;
            this.events = events;
            this.tx = tx;
        }

        @Override
        public String type() {
            return VehicleService.ARRIVE_JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            Vehicle vehicle = vehicles.find(vehicleId).orElse(null);
            // Nach einer Umleitung gehört dieser Job zu einer alten Fahrt. Die neue hat einen eigenen Job.
            if (vehicle == null || vehicle.arriveAt() == null || vehicle.arriveAt().isAfter(Sql.now())) {
                return null;
            }
            if (vehicle.status() == 3) {
                missions.arrive(vehicle.missionId(), vehicleId);
            } else if (vehicle.status() == 1) {
                var home = buildings.find(vehicle.buildingId()).orElseThrow().position();
                tx.executeWithoutResult(status -> {
                    vehicles.update(vehicle, 2, null, home, null, null, null);
                    events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
                });
            }
            return null;
        }
    }

    @Component
    static class FinishHandler implements JobHandler {

        private final MissionService missions;

        FinishHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return MissionService.FINISH_JOB;
        }

        @Override
        public Instant run(long missionId) {
            missions.finish(missionId);
            return null;
        }
    }

    @Component
    static class ExpireHandler implements JobHandler {

        private final MissionService missions;

        ExpireHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return MissionService.EXPIRE_JOB;
        }

        @Override
        public Instant run(long missionId) {
            return missions.expire(missionId);
        }
    }
}
