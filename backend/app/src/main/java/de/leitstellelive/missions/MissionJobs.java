package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.staff.CourseService;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.staff.StaffMoves;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.RefitService;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Zeitgesteuerte Ereignisse rund um Einsätze. */
final class MissionJobs {

    private MissionJobs() {
    }

    /** Ankunft: am Einsatzort (Status 3 → 4), am Transportziel (7 → 8) auf der Wache (1 → 2) oder an Schule und Werkstatt (bleibt 6). */
    @Component
    static class VehicleArrivalHandler implements JobHandler {

        private final VehicleRepository vehicles;
        private final VehicleService service;
        private final BuildingService buildings;
        private final StagingAreas staging;
        private final MissionService missions;
        private final TransportService transports;
        private final PersonnelService personnel;
        private final CourseService courses;
        private final RefitService refits;
        private final StaffMoves staffMoves;
        private final ApplicationEventPublisher events;
        private final ContainerService containers;
        private final TransactionTemplate tx;
        private final Restocking restocking;

        VehicleArrivalHandler(VehicleRepository vehicles, VehicleService service, BuildingService buildings, StagingAreas staging, MissionService missions,
                              TransportService transports, PersonnelService personnel, CourseService courses, RefitService refits, StaffMoves staffMoves,
                              ContainerService containers, ApplicationEventPublisher events, TransactionTemplate tx, Restocking restocking) {
            this.restocking = restocking;
            this.vehicles = vehicles;
            this.service = service;
            this.buildings = buildings;
            this.staging = staging;
            this.missions = missions;
            this.transports = transports;
            this.personnel = personnel;
            this.courses = courses;
            this.refits = refits;
            this.staffMoves = staffMoves;
            this.containers = containers;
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
            if (vehicle.movingTo() != null) {
                staffMoves.arrive(vehicle);
                restocking.arrived(vehicleId);
            } else if (vehicle.schoolTrip()) {
                // Dieselbe Art Fahrt führt auch in die Werkstatt.
                if (!refits.arrive(vehicle)) {
                    // Wurde die Umrüstung eben erst abgebrochen, ist es schon auf dem Heimweg.
                    vehicles.find(vehicleId).filter(v -> v.schoolTrip() && v.arriveAt() != null && !v.arriveAt().isAfter(Sql.now()))
                            .ifPresent(courses::arrive);
                    restocking.arrived(vehicleId);
                }
            } else if (vehicle.status() == 3 && vehicle.missionId() == null) {
                // Den Einsatz gibt es nicht mehr.
                service.release(vehicle, Sql.now());
            } else if (vehicle.status() == 3) {
                missions.arrive(vehicle.missionId(), vehicleId);
            } else if (vehicle.status() == 7) {
                transports.arrive(vehicle);
            } else if (vehicle.status() == 1 && !containers.arrive(vehicle)) {
                var home = vehicle.stagingId() != null ? staging.position(vehicle.stagingId())
                        : buildings.find(vehicle.buildingId()).orElseThrow().position();
                tx.executeWithoutResult(status -> {
                    vehicles.update(vehicle, 2, null, home, null, null, null);
                    restocking.begin(vehicleId);
                    personnel.refresh(vehicleId);
                    events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
                });
                if (vehicle.stagingId() != null) {
                    return null;
                }
                // Vielleicht ist damit jemand zurück, den ein anderes Fahrzeug zum Ausrücken braucht.
                personnel.crewWaiting(vehicle.buildingId());
                containers.continueErrand(vehicleId);
            }
            return null;
        }
    }

    @Component
    static class BreakdownHandler implements JobHandler {

        private final MissionService missions;
        private final MissionGenerator generator;
        private final VehicleRepository vehicles;

        BreakdownHandler(MissionService missions, MissionGenerator generator, VehicleRepository vehicles) {
            this.missions = missions;
            this.generator = generator;
            this.vehicles = vehicles;
        }

        @Override
        public String type() {
            return Breakdowns.JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            // Wer nicht spielt, könnte auf eine Panne nicht reagieren.
            if (vehicles.find(vehicleId).filter(v -> generator.isPlaying(v.userId())).isPresent()) {
                missions.breakDown(vehicleId);
            }
            return null;
        }
    }

    @Component
    static class FollowUpHandler implements JobHandler {

        private final MissionService missions;

        FollowUpHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return VehicleService.NEXT_JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            missions.followUp(vehicleId);
            return null;
        }
    }

    @Component
    static class BoosterHandler implements JobHandler {

        private final MissionService missions;

        BoosterHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return BoosterService.JOB;
        }

        @Override
        public Instant run(long boosterId) {
            missions.applyBooster(boosterId);
            return null;
        }
    }

    @Component
    static class PaceHandler implements JobHandler {

        private final MissionService missions;

        PaceHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return BoosterService.PACE_JOB;
        }

        @Override
        public Instant run(long userId) {
            missions.applyPace(List.of(userId));
            return null;
        }
    }

    @Component
    static class ChaseHandler implements JobHandler {

        private final MissionService missions;

        ChaseHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return MissionService.CHASE_JOB;
        }

        @Override
        public Instant run(long missionId) {
            missions.chase(missionId);
            return null;
        }
    }

    @Component
    static class DoctorHandler implements JobHandler {

        private final MissionService missions;

        private final RendezvousService rendezvous;

        DoctorHandler(MissionService missions, RendezvousService rendezvous) {
            this.rendezvous = rendezvous;
            this.missions = missions;
        }

        @Override
        public String type() {
            return MissionService.DOCTOR_JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            missions.pickUpDoctor(vehicleId);
            rendezvous.boarded(vehicleId);
            return null;
        }
    }

    @Component
    static class NotReadyHandler implements JobHandler {

        private final MissionService missions;

        NotReadyHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return MissionService.NOT_READY_JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            missions.notReady(vehicleId);
            return null;
        }
    }

    @Component
    static class ReadyAgainHandler implements JobHandler {

        private final MissionService missions;

        ReadyAgainHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return MissionService.READY_AGAIN_JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            missions.readyAgain(vehicleId);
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
    static class PhaseHandler implements JobHandler {

        private final MissionService missions;

        PhaseHandler(MissionService missions) {
            this.missions = missions;
        }

        @Override
        public String type() {
            return MissionService.PHASE_JOB;
        }

        @Override
        public Instant run(long missionId) {
            missions.phase(missionId);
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
