package de.leitstellelive.vehicles;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fahrzeuge mit Ehrenamtlichen melden auf der Anfahrt über Funk, wie viele Kräfte mitfahren, bei der Feuerwehr vor
 * allem, wie viele davon Atemschutzgeräteträger sind.
 */
@Component
public class CrewReport implements JobHandler {

    private static final String JOB = "vehicle.crewReport";
    /** Die Meldung kommt nach diesem Teil der Fahrt. */
    private static final double EARLIEST = 0.15;
    private static final double LATEST = 0.5;

    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final GameSettings settings;
    private final RadioService radio;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    CrewReport(VehicleRepository vehicles, Catalog catalog, GameSettings settings, RadioService radio,
               JobService jobs, ApplicationEventPublisher events) {
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.settings = settings;
        this.radio = radio;
        this.jobs = jobs;
        this.events = events;
    }

    /** Nach der Alarmierung von der Wache aus. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void plan(Vehicle vehicle, Instant depart, Instant arrive) {
        double share = ThreadLocalRandom.current().nextDouble(EARLIEST, LATEST);
        jobs.schedule(JOB, vehicle.id(),
                depart.plusMillis(Math.round(Duration.between(depart, arrive).toMillis() * share)));
    }

    /** Nur bei der Feuerwehr ist von Atemschutz die Rede. Für alle anderen gibt es zu jedem Text eine eigene Fassung. */
    public String text(String key, Vehicle vehicle) {
        boolean fire = catalog.vehicleType(vehicle.typeId()).org().equals("fire");
        return settings.text(fire ? key : key + "Other", "agt",
                        String.valueOf(vehicle.trainings().getOrDefault(Catalog.BREATHING_APPARATUS, 0)))
                .replace("{rufname}", vehicle.callsign()).replace("{kräfte}", String.valueOf(vehicle.crew()));
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    @Transactional
    public Instant run(long vehicleId) {
        Vehicle vehicle = vehicles.lock(vehicleId).orElse(null);
        // Zurückgerufen, angekommen oder schon wieder neu alarmiert: Dann gehört die Meldung nicht mehr hierher.
        if (vehicle == null || vehicle.status() != 3 || vehicle.departAt() == null
                || vehicle.departAt().isAfter(Sql.now())) {
            return null;
        }
        radio.send(vehicle.userId(), vehicleId, vehicle.missionId(), 3, text("texts.radio.crew", vehicle));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        return null;
    }
}
