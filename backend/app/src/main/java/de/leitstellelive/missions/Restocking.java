package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.Care;
import de.leitstellelive.content.Catalog.Refit;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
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
import de.leitstellelive.vehicles.VehicleService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Nach einem größeren Brand füllt ein Fahrzeug auf der Wache Wasser auf und tauscht Schläuche und Atemschutzgeräte, nach der Fahrt mit
 * einem ansteckenden Patienten wird es desinfiziert. So lange bleibt es im Status 6. Auf dem Heimweg fährt es noch zum nächsten Einsatz
 * und holt alles danach nach. Genauso laufen die Wartung nach vielen Kilometern und die Reparatur nach einer Panne. Dabei springt ein
 * Reservefahrzeug ein, siehe {@link Breakdowns}.
 */
@Component
class Restocking implements JobHandler {

    private static final Duration LOOK = Duration.ofMinutes(1);
    private static final String JOB = "vehicle.restock";
    static final String MAINTENANCE = "feature.maintenance";
    /** So weit weg darf eine Reserve stehen, die nach einer Panne einspringt. */
    private static final int STAND_IN_METERS = 50_000;
    private static final Pattern FIRE = Pattern.compile("brand(?!schutz|wache|melde|sicher)|\\bfeuer(?!wehr|werk)|brenn", Pattern.CASE_INSENSITIVE);
    private static final Pattern INFECTIOUS = Pattern.compile("infekt|grippe|seuche|magen-darm", Pattern.CASE_INSENSITIVE);

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final VehicleService trips;
    private final BuildingService buildings;
    private final PersonnelService personnel;
    private final PatientConditions conditions;
    private final FireDepot depot;
    private final Catalog catalog;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    Restocking(JdbcClient db, VehicleRepository vehicles, VehicleService trips, BuildingService buildings, PersonnelService personnel, PatientConditions conditions, FireDepot depot,
               Catalog catalog, GameSettings settings, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.vehicles = vehicles;
        this.trips = trips;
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

    static boolean isFire(Mission mission) {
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
        if (!vehicle.atStation() || vehicle.restock() != null && vehicle.restock().until() != null) {
            return;
        }
        if (overdue(vehicle)) {
            note(vehicleId, List.of(Work.SERVICE));
            vehicle = vehicles.find(vehicleId).orElseThrow();
        }
        if (vehicle.restock() == null) {
            return;
        }
        Duration time = duration(vehicle);
        if (time.isZero()) {
            if (inWorkshop(vehicle)) {
                vehicles.setServiced(vehicleId);
            }
            clear(vehicleId);
            return;
        }
        Instant until = Sql.now().plus(time);
        db.sql("UPDATE restocks SET ends_at = :until WHERE vehicle_id = :id").param("until", Sql.ts(until)).param("id", vehicleId).update();
        jobs.replaceUnique(JOB, vehicleId, until);
        if (inWorkshop(vehicle) && !hasStandIn(vehicleId)) {
            standIn(vehicle, true);
        }
    }

    /** Wie {@link #begin}, nach einer Fahrt, die nicht mit Status 1 endet: von der Schule, vom Umrüsten oder nach einer Panne. */
    void arrived(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        if (known == null || !known.atStation() || known.restock() == null && !overdue(known)) {
            return;
        }
        tx.executeWithoutResult(status -> {
            buildings.lock(known.buildingId());
            vehicles.lock(vehicleId);
            begin(vehicleId);
            personnel.refresh(vehicleId);
            events.publishEvent(new VehicleChanged(known.userId(), vehicleId));
        });
    }

    /** Hat es so viele Kilometer hinter sich, dass es in die Werkstatt muss? */
    boolean overdue(Vehicle vehicle) {
        return settings.getBoolean(MAINTENANCE) && vehicle.sinceService() >= 1000 * settings.getLong("maintenance.intervalKm") && !catalog.typeOf(vehicle).isAirborne();
    }

    /** Der Spieler zieht die Wartung vor, solange das Fahrzeug ohnehin auf der Wache steht. */
    Vehicle service(long userId, long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).filter(v -> v.userId() == userId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        return tx.execute(status -> {
            buildings.lock(known.buildingId());
            Vehicle vehicle = vehicles.lock(vehicleId).filter(v -> v.userId() == userId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
            if (!settings.getBoolean(MAINTENANCE) || catalog.typeOf(vehicle).isAirborne()) {
                throw ApiException.conflict("Dieses Fahrzeug braucht keine Wartung.");
            }
            if (!vehicle.atStation() || vehicle.serviced()) {
                throw ApiException.conflict("In die Werkstatt geht es nur von der Wache aus und nicht während anderer Arbeiten.");
            }
            if (vehicle.sinceService() == 0) {
                throw ApiException.conflict("Seit der letzten Wartung ist es noch nicht gefahren.");
            }
            note(vehicleId, List.of(Work.SERVICE));
            begin(vehicleId);
            personnel.refresh(vehicleId);
            events.publishEvent(new VehicleChanged(userId, vehicleId));
            return vehicles.find(vehicleId).orElseThrow();
        });
    }

    /**
     * Es steht mit einer Panne auf der Straße und fährt nach der Pannenhilfe zur Reparatur heim. Das Fahrzeug muss gesperrt sein.
     *
     * @return das Reservefahrzeug, das einspringt, {@code null} ohne
     */
    Long strand(Vehicle vehicle, Instant until) {
        note(vehicle.id(), List.of(Work.REPAIR));
        db.sql("UPDATE restocks SET ends_at = :until WHERE vehicle_id = :id").param("until", Sql.ts(until)).param("id", vehicle.id()).update();
        jobs.replaceUnique(JOB, vehicle.id(), until);
        return standIn(vehicle, false);
    }

    private static boolean inWorkshop(Vehicle vehicle) {
        return vehicle.restock().work().contains(Work.SERVICE) || vehicle.restock().work().contains(Work.REPAIR);
    }

    private boolean hasStandIn(long vehicleId) {
        return standIn(vehicleId) != null;
    }

    private Long standIn(long vehicleId) {
        return db.sql("SELECT stand_in FROM restocks WHERE vehicle_id = :id AND stand_in IS NOT NULL").param("id", vehicleId).query(Long.class).optional().orElse(null);
    }

    /** Sucht eine freie Reserve desselben Typs, zuerst auf derselben Wache. Bis das Fahrzeug repariert ist, gilt sie als gewöhnliches Fahrzeug. */
    private Long standIn(Vehicle vehicle, boolean sameStation) {
        if (vehicle.reserve() || vehicle.standsInFor() != null) {
            return null;
        }
        Vehicle reserve = db.sql("""
                        SELECT v.id FROM vehicles v WHERE v.user_id = :user AND v.type_id = :type AND v.reserve AND v.status = 2 AND v.staging_id IS NULL
                            AND NOT v.out_of_service AND NOT EXISTS (SELECT 1 FROM restocks r WHERE r.stand_in = v.id OR r.vehicle_id = v.id)
                            AND CASE WHEN :same THEN v.building_id = :building
                                ELSE ST_DWithin(v.geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :radius) END
                        ORDER BY v.building_id = :building DESC, ST_Distance(v.geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography), v.id""")
                .param("user", vehicle.userId()).param("type", vehicle.typeId()).param("same", sameStation).param("building", vehicle.buildingId())
                .param("lat", vehicle.lat()).param("lon", vehicle.lon()).param("radius", STAND_IN_METERS).query(Long.class).list().stream()
                .map(vehicles::find).flatMap(Optional::stream).filter(Vehicle::isAvailable).findFirst().orElse(null);
        if (reserve == null) {
            return null;
        }
        db.sql("UPDATE restocks SET stand_in = :reserve WHERE vehicle_id = :id").param("reserve", reserve.id()).param("id", vehicle.id()).update();
        events.publishEvent(new VehicleChanged(vehicle.userId(), reserve.id()));
        return reserve.id();
    }

    /** Streicht den Eintrag. Die Reserve ist danach wieder Reserve. */
    private void delete(Vehicle vehicle) {
        Long reserve = standIn(vehicle.id());
        db.sql("DELETE FROM restocks WHERE vehicle_id = :id").param("id", vehicle.id()).update();
        if (reserve != null) {
            events.publishEvent(new VehicleChanged(vehicle.userId(), reserve));
        }
    }

    private Duration duration(Vehicle vehicle) {
        Building station = buildings.find(vehicle.buildingId()).orElseThrow();
        double quick = 1 - settings.getLong("restock.supportPercent") / 100.0;
        double minutes = 0;
        for (Work work : vehicle.restock().work()) {
            boolean workshop = work == Work.SERVICE || work == Work.REPAIR;
            if (!settings.getBoolean(workshop ? MAINTENANCE : "feature.restock")) {
                continue;
            }
            double full = settings.getDouble(switch (work) {
                case WATER -> "restock.waterMinutes";
                case HOSES -> "restock.hoseMinutes";
                case BREATHING -> "restock.breathingMinutes";
                case DISINFECTION -> "restock.disinfectionMinutes";
                case SERVICE -> "maintenance.serviceMinutes";
                case REPAIR -> "maintenance.repairMinutes";
            });
            if (workshop) {
                boolean depotNear = full > 0 && catalog.typeOf(vehicle).org().equals("fire") && depot.workshopNear(vehicle.userId(), station.position());
                minutes += full * (depotNear ? 1 - settings.getLong("maintenance.supportPercent") / 100.0 : 1);
                continue;
            }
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
        vehicles.find(vehicleId).ifPresent(this::delete);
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
        if (known.restock().until() == null && !known.atStation() && known.restock().work().contains(Work.REPAIR)) {
            return Sql.now().plus(LOOK);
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
        boolean driving = known.stranded();
        tx.executeWithoutResult(status -> {
            buildings.lock(known.buildingId());
            Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
            if (vehicle.restock() == null || vehicle.restock().until() == null || vehicle.restock().until().isAfter(Sql.now())) {
                return;
            }
            if (vehicle.stranded()) {
                // Wieder fahrbereit. Die eigentliche Reparatur folgt auf der Wache.
                db.sql("UPDATE restocks SET ends_at = NULL WHERE vehicle_id = :id").param("id", vehicleId).update();
                trips.leaveSchool(vehicleId, Sql.now(), 0);
                return;
            }
            if (inWorkshop(vehicle)) {
                vehicles.setServiced(vehicleId);
            }
            delete(vehicle);
            personnel.refresh(vehicleId);
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        });
        personnel.crewWaiting(known.buildingId());
        // Die Reparatur beginnt mit der Ankunft. Ging dort etwas schief, holt dieser Job es nach.
        return driving ? Sql.now().plus(LOOK) : null;
    }
}
