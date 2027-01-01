package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.Care;
import de.leitstellelive.content.Catalog.Refit;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository.Work;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Nach einem größeren Brand füllt ein Fahrzeug auf der Wache Wasser auf und tauscht Schläuche und Atemschutzgeräte, nach der Fahrt mit
 * einem ansteckenden Patienten wird es desinfiziert. So lange bleibt es im Status 6. Auf dem Heimweg fährt es noch zum nächsten Einsatz
 * und holt alles danach nach.
 */
@Component
class Restocking implements JobHandler {

    private static final String JOB = "vehicle.restock";
    private static final Pattern FIRE = Pattern.compile("brand(?!schutz|wache|melde|sicher)|\\bfeuer(?!wehr|werk)|brenn", Pattern.CASE_INSENSITIVE);
    private static final Pattern INFECTIOUS = Pattern.compile("infekt|grippe|seuche|magen-darm", Pattern.CASE_INSENSITIVE);

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final PersonnelService personnel;
    private final PatientConditions conditions;
    private final FireDepot depot;
    private final Catalog catalog;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    Restocking(JdbcClient db, VehicleRepository vehicles, BuildingService buildings, PersonnelService personnel, PatientConditions conditions, FireDepot depot,
               Catalog catalog, GameSettings settings, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.personnel = personnel;
        this.conditions = conditions;
        this.depot = depot;
        this.catalog = catalog;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Ein Fahrzeug verlässt die Einsatzstelle. Kleine Einsätze, Übungen und welche, an denen noch niemand gearbeitet hat, kosten nichts. */
    void used(Mission mission, Vehicle vehicle) {
        if (!vehicle.atScene() || !mission.begun() || mission.unpaid() || !active()
                || mission.durationSeconds() < settings.getLong("restock.minSeconds")) {
            return;
        }
        VehicleType type = catalog.typeOf(vehicle);
        if (!type.org().equals("fire") || type.isAirborne()) {
            return;
        }
        List<Work> work = new ArrayList<>();
        if (isFire(mission)) {
            if (Refit.TANK.value(type) > 0) {
                work.add(Work.WATER);
            }
            if (Refit.TANK.value(type) > 0 || Refit.PUMP.value(type) > 0) {
                work.add(Work.HOSES);
            }
        }
        if (asks(mission, "training", Catalog.BREATHING_APPARATUS) && vehicle.trainings().getOrDefault(Catalog.BREATHING_APPARATUS, 0) > 0
                && type.maxCrew() >= settings.getLong("restock.breathingSeats")) {
            work.add(Work.BREATHING);
        }
        note(vehicle.id(), work);
    }

    /** Ein Patient ist übergeben. War er ansteckend, muss das Fahrzeug desinfiziert werden. */
    void carried(Mission mission, Person person, Vehicle vehicle) {
        PatientConditions.Condition condition = conditions.find(person.condition());
        if (person.kind() == PersonRepository.Kind.PATIENT && active() && !mission.unpaid()
                && (condition != null ? condition.infectious() : INFECTIOUS.matcher(mission.keyword()).find())) {
            note(vehicle.id(), List.of(Work.DISINFECTION));
        }
    }

    private boolean active() {
        return settings.getBoolean("feature.restock");
    }

    private static boolean isFire(Mission mission) {
        return !mission.guard() && (FIRE.matcher(mission.keyword()).find() || asks(mission, "capability", "water") || asks(mission, "capability", "foam"));
    }

    private static boolean asks(Mission mission, String type, String key) {
        return StreamSupport.stream(mission.requirements().spliterator(), false)
                .anyMatch(r -> r.path("type").asText().equals(type) && r.path("key").asText().equals(key));
    }

    private void note(long vehicleId, List<Work> work) {
        if (work.isEmpty()) {
            return;
        }
        db.sql("""
                        INSERT INTO restocks (vehicle_id, work) VALUES (:vehicle, string_to_array(:work, ','))
                        ON CONFLICT (vehicle_id) DO UPDATE SET ends_at = NULL,
                            work = ARRAY(SELECT DISTINCT w FROM unnest(restocks.work || excluded.work) w)""")
                .param("vehicle", vehicleId).param("work", String.join(",", work.stream().map(Work::name).toList())).update();
    }

    /** Das Fahrzeug steht wieder auf seiner Wache. Danach muss der Aufrufer den Status neu ableiten. */
    void begin(long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).orElseThrow();
        if (vehicle.restock() == null || vehicle.restock().until() != null || vehicle.stagingId() != null || !vehicle.atStation()) {
            return;
        }
        Duration time = active() ? duration(vehicle) : Duration.ZERO;
        if (time.isZero()) {
            clear(vehicleId);
            return;
        }
        Instant until = Sql.now().plus(time);
        db.sql("UPDATE restocks SET ends_at = :until WHERE vehicle_id = :id").param("until", Sql.ts(until)).param("id", vehicleId).update();
        jobs.replaceUnique(JOB, vehicleId, until);
    }

    private Duration duration(Vehicle vehicle) {
        Building station = buildings.find(vehicle.buildingId()).orElseThrow();
        double quick = 1 - settings.getLong("restock.supportPercent") / 100.0;
        double minutes = 0;
        for (Work work : vehicle.restock().work()) {
            double full = settings.getDouble(switch (work) {
                case WATER -> "restock.waterMinutes";
                case HOSES -> "restock.hoseMinutes";
                case BREATHING -> "restock.breathingMinutes";
                case DISINFECTION -> "restock.disinfectionMinutes";
            });
            boolean helped = full > 0 && quick < 1 && switch (work) {
                case HOSES -> depot.near(vehicle.userId(), station.position(), Care.HOSES);
                case BREATHING -> depot.near(vehicle.userId(), station.position(), Care.BREATHING) || supplyNear(vehicle, station);
                default -> false;
            };
            minutes += full * (helped ? quick : 1);
        }
        return Duration.ofSeconds(Math.round(minutes * 60));
    }

    /** Ein eigener GW-Atemschutz, der gerade einsatzbereit auf einer Wache der Umgebung steht, bringt volle Flaschen. */
    private boolean supplyNear(Vehicle vehicle, Building station) {
        List<Long> types = catalog.vehicleTypes().stream().filter(t -> t.hasRole("GWA")).map(VehicleType::id).toList();
        return !types.isEmpty() && db.sql("""
                        SELECT EXISTS (SELECT 1 FROM vehicles WHERE user_id = :user AND type_id IN (:types) AND status = 2 AND id <> :id
                            AND ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :radius))""")
                .param("user", vehicle.userId()).param("types", types).param("id", vehicle.id())
                .param("lat", station.position().lat()).param("lon", station.position().lon())
                .param("radius", settings.getDouble("ftz.radiusKm") * 1000).query(Boolean.class).single();
    }

    /** Streicht alles, etwa wenn das Team ein Fahrzeug sofort einsatzbereit macht. */
    void clear(long vehicleId) {
        db.sql("DELETE FROM restocks WHERE vehicle_id = :id").param("id", vehicleId).update();
        jobs.cancelUnique(JOB, vehicleId);
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        if (known == null || known.restock() == null) {
            return null;
        }
        if (known.restock().until() == null) {
            tx.executeWithoutResult(status -> {
                buildings.lock(known.buildingId());
                vehicles.lock(vehicleId);
                begin(vehicleId);
                personnel.refresh(vehicleId);
                events.publishEvent(new VehicleChanged(known.userId(), vehicleId));
            });
            return vehicles.find(vehicleId).map(Vehicle::restock).map(VehicleRepository.Restock::until).orElse(null);
        }
        if (known.restock().until().isAfter(Sql.now())) {
            return known.restock().until();
        }
        tx.executeWithoutResult(status -> {
            buildings.lock(known.buildingId());
            Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
            if (vehicle.restock() == null || vehicle.restock().until() == null || vehicle.restock().until().isAfter(Sql.now())) {
                return;
            }
            db.sql("DELETE FROM restocks WHERE vehicle_id = :id").param("id", vehicleId).update();
            personnel.refresh(vehicleId);
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        });
        personnel.crewWaiting(known.buildingId());
        return null;
    }
}
