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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Freiwillige Feuerwehr: Nicht jeder Atemschutzgeräteträger (AGT) ist bei jedem Alarm einsatzbereit. Beim Ausrücken
 * entscheidet der Zufall, wie viele es sind, und auf der Anfahrt meldet das Fahrzeug die Zahl über Funk. Zurück auf
 * der Wache gilt wieder die volle Einteilung, siehe {@code PersonnelService.refresh}.
 */
@Component
public class CrewReport implements JobHandler {

    private static final String JOB = "vehicle.crewReport";
    /** Die Meldung kommt nach diesem Teil der Fahrt. */
    private static final double EARLIEST = 0.15;
    private static final double LATEST = 0.5;

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final GameSettings settings;
    private final RadioService radio;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    CrewReport(JdbcClient db, VehicleRepository vehicles, Catalog catalog, GameSettings settings, RadioService radio,
               JobService jobs, ApplicationEventPublisher events) {
        this.db = db;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.settings = settings;
        this.radio = radio;
        this.jobs = jobs;
        this.events = events;
    }

    /** Nach der Alarmierung von der Wache aus, unter der Sperre des Fahrzeugs. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void leave(Vehicle vehicle, Instant depart, Instant arrive) {
        if (!catalog.vehicleType(vehicle.typeId()).org().equals("fire")) {
            return;
        }
        int trained = vehicle.trainings().getOrDefault(Catalog.BREATHING_APPARATUS, 0);
        int ready = ready(trained, settings.getDouble("volunteer.breathingReady"));
        if (ready != trained) {
            Map<String, Integer> trainings = new HashMap<>(vehicle.trainings());
            trainings.put(Catalog.BREATHING_APPARATUS, ready);
            vehicles.setCrew(vehicle.id(), vehicle.crew(), trainings, 3);
        }
        double share = ThreadLocalRandom.current().nextDouble(EARLIEST, LATEST);
        jobs.schedule(JOB, vehicle.id(), depart.plusMillis(Math.round(Duration.between(depart, arrive).toMillis() * share)));
    }

    /**
     * Dieselben Fahrzeuge, bei Freiwilligen nur mit den AGT, die bei jedem Alarm sicher dabei sind. Unterwegs steht die
     * Zahl schon fest.
     */
    public List<Vehicle> cautious(List<Vehicle> list) {
        if (list.isEmpty()) {
            return list;
        }
        Set<Long> volunteers = Set.copyOf(db.sql("SELECT id FROM buildings WHERE volunteer AND id IN (:ids)")
                .param("ids", list.stream().map(Vehicle::buildingId).distinct().toList()).query(Long.class).list());
        return list.stream().map(v -> {
            int trained = v.trainings().getOrDefault(Catalog.BREATHING_APPARATUS, 0);
            if (trained == 0 || !v.atStation() || !volunteers.contains(v.buildingId())) {
                return v;
            }
            Map<String, Integer> trainings = new HashMap<>(v.trainings());
            trainings.put(Catalog.BREATHING_APPARATUS, ready(trained, 0));
            return v.withTrainings(trainings);
        }).toList();
    }

    /** Mindestens die Hälfte ist dabei, sonst wären kleine Brände für eine einzelne Wache Glückssache. */
    static int ready(int trained, double probability) {
        int ready = 0;
        for (int i = 0; i < trained; i++) {
            if (ThreadLocalRandom.current().nextDouble() < probability) {
                ready++;
            }
        }
        return Math.max(ready, (trained + 1) / 2);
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
        int ready = vehicle.trainings().getOrDefault(Catalog.BREATHING_APPARATUS, 0);
        radio.send(vehicle.userId(), vehicleId, vehicle.missionId(), 3,
                settings.text("texts.radio.crew", "agt", String.valueOf(ready))
                        .replace("{rufname}", vehicle.callsign()).replace("{kräfte}", String.valueOf(vehicle.crew())));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        return null;
    }
}
