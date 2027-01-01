package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/**
 * Selten bleibt ein Fahrzeug auf dem Weg zum Einsatz liegen, häufiger, wenn die Wartung überfällig ist. Ob und wo, steht schon bei der
 * Abfahrt fest. Was dann geschieht, regelt {@link MissionService#breakDown}, die Reparatur {@link Restocking}.
 */
@Component
class Breakdowns {

    static final String JOB = "vehicle.breakdown";
    /** Auf kürzeren Fahrten lohnt sich das Warten auf eine Reserve nicht. */
    private static final Duration SHORTEST = Duration.ofSeconds(60);

    private final Restocking restocking;
    private final Catalog catalog;
    private final GameSettings settings;
    private final JobService jobs;

    Breakdowns(Restocking restocking, Catalog catalog, GameSettings settings, JobService jobs) {
        this.restocking = restocking;
        this.catalog = catalog;
        this.settings = settings;
        this.jobs = jobs;
    }

    /** Würfelt für ein Fahrzeug, das gerade zu diesem Einsatz losgeschickt wurde. Großlagen, Übungen und Verfolgungen bleiben verschont. */
    void plan(Mission mission, Vehicle vehicle) {
        jobs.cancelUnique(JOB, vehicle.id());
        if (!possible(mission, vehicle)) {
            return;
        }
        double percent = settings.getDouble("maintenance.breakdownPercent") * (restocking.overdue(vehicle) ? settings.getDouble("maintenance.overdueFactor") : 1);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (random.nextDouble(100) < percent) {
            long drive = Duration.between(vehicle.departAt(), vehicle.arriveAt()).toMillis();
            jobs.replaceUnique(JOB, vehicle.id(), vehicle.departAt().plusMillis(Math.round(drive * random.nextDouble(0.2, 0.8))));
        }
    }

    /** Mit einem geliehenen Notarzt an Bord bleibt keins liegen, er käme sonst nicht mehr zum Patienten. */
    boolean possible(Mission mission, Vehicle vehicle) {
        return settings.getBoolean(Restocking.MAINTENANCE) && !mission.major() && !mission.global() && !mission.unpaid() && mission.flight() == null
                && vehicle.doctorDue() == null && !vehicle.doctorAboard() && vehicle.departAt() != null && vehicle.arriveAt() != null
                && Duration.between(vehicle.departAt(), vehicle.arriveAt()).compareTo(SHORTEST) >= 0 && !catalog.typeOf(vehicle).isAirborne();
    }

    Duration stranded() {
        return Duration.ofSeconds(Math.round(60 * settings.getDouble("maintenance.strandedMinutes")));
    }
}
