package de.leitstellelive.staff;

import de.leitstellelive.vehicles.DoctorPickup;
import de.leitstellelive.core.GameEvents.StaffArrived;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.Staff;
import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingBuilt;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.StaffingChanged;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.staff.PersonnelRepository.Member;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Aufnehmen, Entlassen und Einteilen von Personal. Gesperrt wird erst das Gebäude, dann das Fahrzeug. Die Besatzung
 * eines Fahrzeugs ändert sich nur auf der Wache. Unterwegs gilt, womit es ausgerückt ist.
 */
@Service
@Order(1)
public class PersonnelService implements ApplicationRunner {

    private final JdbcClient db;
    private final PersonnelRepository personnel;
    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final GameSettings settings;
    private final VolunteerCrews volunteers;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    PersonnelService(JdbcClient db, PersonnelRepository personnel, BuildingService buildings,
                     VehicleRepository vehicles, Catalog catalog, GameSettings settings,
                     VolunteerCrews volunteers, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.personnel = personnel;
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.settings = settings;
        this.volunteers = volunteers;
        this.events = events;
        this.tx = tx;
    }

    /** Wachen aus Versionen ohne Personal erhalten beim ersten Start Grundpersonal und volle Besatzungen. */
    @Override
    public void run(ApplicationArguments args) {
        db.sql("SELECT id FROM buildings b WHERE NOT staffed AND NOT EXISTS (SELECT 1 FROM "
                        + "constructions c WHERE c.building_id = b.id AND c.kind = 'BUILDING') ORDER BY id").query(Long.class).list()
                .forEach(id -> tx.executeWithoutResult(status -> equip(id)));
        // Bis 0.13 hatten auch Freiwillige feste Besatzungen.
        settleVolunteers();
        // Bis 0.50.0 konnte der einzige Zugführer auf einem HLF sitzen, und der ELW blieb stehen.
        db.sql("SELECT DISTINCT building_id FROM vehicles WHERE status = 6 AND NOT out_of_service ORDER BY building_id").query(Long.class).list()
                .forEach(id -> tx.executeWithoutResult(status -> crewWaiting(id)));
    }

    /** Auf der Wache gehört bei Freiwilligen niemand zu einem Fahrzeug, etwa nach einem Update oder Hard-Reset. */
    public void settleVolunteers() {
        db.sql("""
                SELECT b.id FROM buildings b WHERE b.volunteer AND EXISTS (SELECT 1 FROM vehicles v
                    WHERE v.building_id = b.id AND v.staging_id IS NULL AND (
                        v.status = 6 AND NOT v.out_of_service AND v.unavailable_until IS NULL
                        OR v.status = 2 AND v.crew = 0
                        OR v.status IN (2, 6) AND EXISTS (SELECT 1 FROM personnel p WHERE p.vehicle_id = v.id)))
                ORDER BY b.id""")
                .query(Long.class).list().forEach(id -> tx.executeWithoutResult(status -> {
                    buildings.lock(id);
                    refreshVolunteers(id);
                }));
    }

    @EventListener
    void onBuilt(BuildingBuilt event) {
        equip(event.buildingId());
    }

    /** Wie beim Grundpersonal einer Wache gibt es beim Abriss keine volle Erstattung, solange jemand woanders arbeitet. */
    @EventListener
    void onStaffArrived(StaffArrived event) {
        Building building = buildings.lock(event.buildingId()).orElseThrow();
        long last = db.sql("SELECT coalesce(max(id), 0) FROM personnel").query(Long.class).single();
        join(building, event.count());
        db.sql("UPDATE personnel SET starter_of = building_id WHERE building_id = :id AND id > :last")
                .param("id", building.id()).param("last", last).update();
        event.trained().forEach((training, count) -> train(building.id(), training, count));
    }

    /** Sorgt für so viele Leute mit der Ausbildung. Zuerst bekommt sie, wer gerade kein Fahrzeug besetzt. */
    private void train(long buildingId, String training, int count) {
        List<Member> staff = personnel.ofBuilding(buildingId);
        long trained = staff.stream().filter(m -> !lacks(m, training)).count();
        List<Member> chosen = staff.stream().filter(m -> lacks(m, training) && !m.isAway())
                .sorted(Comparator.comparing(m -> m.vehicleId() != null)).limit(Math.max(0, count - trained)).toList();
        if (chosen.isEmpty()) {
            return;
        }
        // Erst die Fahrzeuge, dann die Leute sperren, wie bei der Rückkehr eines Fahrzeugs.
        chosen.stream().map(Member::vehicleId).filter(Objects::nonNull).distinct().sorted().forEach(vehicles::lock);
        personnel.addTraining(chosen.stream().map(Member::id).toList(), training);
        chosen.stream().map(Member::vehicleId).filter(Objects::nonNull).distinct().sorted().forEach(this::refresh);
        refreshVolunteers(buildingId);
        crewWaiting(buildingId);
    }

    /** Bei Freiwilligen gehört niemand fest zu einem Fahrzeug, eine Berufsfeuerwehr teilt feste Besatzungen ein. */
    @EventListener
    void onStaffingChanged(StaffingChanged event) {
        if (event.volunteer()) {
            refreshVolunteers(event.buildingId());
        } else {
            vehicles.ofBuilding(event.buildingId()).forEach(v -> crewNew(v.id()));
        }
    }

    /**
     * Gleicht die Fahrzeuge einer Freiwilligen Feuerwehr mit ihrem Personal ab, sonst geschieht nichts. Nach jeder
     * Änderung am Personal unter der Sperre des Gebäudes aufrufen.
     */
    void refreshVolunteers(long buildingId) {
        if (volunteers.isVolunteer(buildingId)) {
            vehicles.ofBuilding(buildingId).forEach(v -> refresh(v.id()));
        }
    }

    private void equip(long buildingId) {
        Building building = buildings.lock(buildingId).orElseThrow();
        boolean open = db.sql("UPDATE buildings SET staffed = true WHERE id = :id AND NOT staffed")
                .param("id", buildingId).update() == 1;
        if (!open) {
            return;
        }
        List<Staff> basic = catalog.buildingType(building.typeId()).capacity().staff();
        // Diese Ausbildungen bringt das ganze Grundpersonal mit, bei der Feuerwehr den Atemschutz.
        List<String> common = basic.isEmpty() ? List.of() : basic.get(0).trainings().stream()
                .filter(t -> basic.stream().allMatch(s -> s.trainings().contains(t))).toList();
        int crews = 0;
        for (Vehicle listed : vehicles.ofBuilding(buildingId)) {
            // Beim Start laufen schon überfällige Jobs. Erst die Sperre schützt den Status, den setCrew mitschreibt.
            Vehicle vehicle = vehicles.lock(listed.id()).orElseThrow();
            VehicleType type = catalog.vehicleType(vehicle.typeId());
            List<String> trainings = new ArrayList<>();
            type.requiredTrainings().forEach(n -> trainings.addAll(Collections.nCopies(n.count(), n.key())));
            for (int i = 0; i < type.maxCrew(); i++) {
                Set<String> own = new TreeSet<>(common);
                if (i < trainings.size()) {
                    own.add(trainings.get(i));
                }
                hireOne(building, vehicle.id(), List.copyOf(own));
                crews++;
            }
            setCrew(vehicle, personnel.ofVehicle(vehicle.id()));
        }
        // Das Grundpersonal steckt in den Besatzungen vorhandener Fahrzeuge, aufgefüllt wird nur der Rest.
        for (Staff staff : basic) {
            for (int i = 0; i < staff.count(); i++) {
                if (crews > 0) {
                    crews--;
                } else {
                    hireOne(building, null, staff.trainings());
                }
            }
        }
        db.sql("UPDATE personnel SET starter_of = building_id WHERE building_id = :id").param("id", buildingId).update();
        refreshVolunteers(buildingId);
        events.publishEvent(new BuildingChanged(building.userId(), buildingId));
    }

    /** Das Grundpersonal einer neuen Wache kann ihr erstes Fahrzeug bedienen, auch wenn es Fachkräfte braucht. */
    public void qualify(long buildingId, VehicleType type) {
        for (Catalog.TrainingNeed need : type.requiredTrainings()) {
            List<Member> staff = personnel.ofBuilding(buildingId);
            long trained = staff.stream().filter(m -> m.trainings().contains(need.key())).count();
            List<Long> chosen = staff.stream().filter(m -> !m.trainings().contains(need.key())).map(Member::id)
                    .limit(Math.max(0, need.count() - trained)).toList();
            if (!chosen.isEmpty()) {
                personnel.addTraining(chosen, need.key());
            }
        }
    }

    private void hireOne(Building building, Long vehicleId, List<String> trainings) {
        personnel.insert(building.userId(), building.id(), vehicleId, settings.randomName(), trainings);
    }

    public List<Member> ofUser(long userId) {
        return personnel.ofUser(userId);
    }

    /**
     * Nimmt neue Leute auf, soweit Platz ist, und besetzt mit ihnen unterbesetzte Fahrzeuge. Das
     * Gebäude muss gesperrt sein.
     *
     * @return so viele fanden Platz
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int join(Building building, int count) {
        int joined = Math.max(0, Math.min(count, building.personnelCapacity() - building.personnel()));
        for (int i = 0; i < joined; i++) {
            hireOne(building, null, List.of());
        }
        if (joined > 0 && building.volunteer()) {
            refreshVolunteers(building.id());
            buildings.changed(building);
        } else if (joined > 0) {
            fillGaps(building.id());
            buildings.changed(building);
        }
        return joined;
    }

    /** Besetzt mit freien Leuten die Fahrzeuge einer hauptamtlichen Wache, denen jemand fehlt. */
    private void fillGaps(long buildingId) {
        vehicles.ofBuilding(buildingId).stream().filter(v -> v.atStation() && !v.outOfService()
                        && (v.status() == 6 && !v.offDuty() && !v.serviced() || v.crew() < catalog.vehicleType(v.typeId(), v.drone()).minCrew()
                        || !catalog.vehicleType(v.typeId(), v.drone()).canRespond(v.crew(), v.trainings())))
                .forEach(v -> crewNew(v.id()));
    }

    /** Personal für Videos und Bilder: Social-Media-Accounts holen es sich selbst auf eine eigene Wache. */
    @Transactional
    public void grantSelf(long userId, long buildingId, int count, List<String> trainings) {
        requireSocial(userId);
        lockOwn(userId, buildingId);
        grant(buildingId, count, trainings);
    }

    /** @see #teach */
    @Transactional
    public int teachSelf(long userId, String training, Set<Long> ids) {
        requireSocial(userId);
        return teach(userId, List.of(training), ids);
    }

    private void requireSocial(long userId) {
        if (!db.sql("SELECT social FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.forbidden("Das geht nur mit einem Social-Media-Account.");
        }
    }

    /** Stellt Personal ohne Bezahlung ein (Admin-Bereich). */
    @Transactional
    public void grant(long buildingId, int count, List<String> trainings) {
        Building building = buildings.lock(buildingId).filter(b -> b.allianceId() == null)
                .orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
        if (building.personnel() + count > building.personnelCapacity()) {
            throw ApiException.conflict("Hier ist nur Platz für " + building.personnelCapacity() + " Personen.");
        }
        requireTrainings(building, trainings);
        for (int i = 0; i < count; i++) {
            hireOne(building, null, trainings);
        }
        refreshVolunteers(buildingId);
        crewWaiting(buildingId);
        buildings.changed(building);
    }

    /**
     * Gibt Personal ohne Lehrgang Ausbildungen (Admin-Bereich). Wer eine hat oder gerade erwirbt, behält sie.
     *
     * @param ids nur diese Personen, {@code null} für alle, die sie brauchen können
     * @return Zahl der neu vergebenen Ausbildungen
     */
    @Transactional
    public int teach(long userId, Collection<String> trainings, Set<Long> ids) {
        List<Catalog.Training> wanted = catalog.trainings().stream().filter(t -> trainings.contains(t.key())).toList();
        if (wanted.size() < Set.copyOf(trainings).size()) {
            throw ApiException.badRequest("Unbekannter Lehrgang.");
        }
        Set<Long> homes = ids == null ? null : personnel.homesOf(ids);
        int count = 0;
        for (Building listed : buildings.ofUser(userId)) {
            if (homes != null && !homes.contains(listed.id())) {
                continue;
            }
            List<String> useful = wanted.stream().filter(t -> catalog.isUseful(t, catalog.buildingType(listed.typeId())))
                    .map(Catalog.Training::key).toList();
            if (useful.isEmpty()) {
                continue;
            }
            buildings.lock(listed.id());
            List<Member> members = personnel.ofBuilding(listed.id()).stream()
                    .filter(m -> (ids == null || ids.contains(m.id())) && useful.stream().anyMatch(t -> lacks(m, t))).toList();
            if (members.isEmpty()) {
                continue;
            }
            // Erst die Fahrzeuge, dann die Leute sperren, wie bei der Rückkehr eines Fahrzeugs.
            vehicles.ofBuilding(listed.id()).stream().map(Vehicle::id).sorted().forEach(vehicles::lock);
            for (String training : useful) {
                List<Long> learners = members.stream().filter(m -> lacks(m, training)).map(Member::id).toList();
                if (!learners.isEmpty()) {
                    personnel.addTraining(learners, training);
                    count += learners.size();
                }
            }
            // Unterwegs bleibt die Besatzung, wie sie ist, der Abgleich folgt dann bei der Rückkehr.
            members.stream().map(Member::vehicleId).filter(Objects::nonNull).distinct().sorted().forEach(this::refresh);
            refreshVolunteers(listed.id());
            crewWaiting(listed.id());
            events.publishEvent(new BuildingChanged(userId, listed.id()));
        }
        return count;
    }

    private static boolean lacks(Member member, String training) {
        return !member.trainings().contains(training) && !training.equals(member.course());
    }

    private void requireTrainings(Building building, List<String> trainings) {
        for (String key : trainings) {
            if (catalog.trainings().stream().noneMatch(t -> t.key().equals(key)
                    && catalog.isUseful(t, catalog.buildingType(building.typeId())))) {
                throw ApiException.badRequest("Die Ausbildung passt nicht zu dieser Wache.");
            }
        }
    }

    /**
     * Das Grundpersonal samt Ausbildungen und die Fachkräfte der ersten Fahrzeuge müssen bleiben, sonst könnte ein
     * Spieler ohne Credits festsitzen.
     */
    @Transactional
    public void dismiss(long userId, long buildingId, Set<Long> ids) {
        Building building = lockOwn(userId, buildingId);
        List<Member> members = members(buildingId, ids);
        if (members.stream().anyMatch(Member::isAway)) {
            throw ApiException.conflict("Wer in einem Lehrgang oder unterwegs ist, den kannst du nicht entlassen.");
        }
        requireRest(building, members);
        List<Vehicle> affected = lockAtStation(members, Set.of());
        personnel.delete(ids);
        affected.forEach(v -> refresh(v.id()));
        refreshVolunteers(buildingId);
        events.publishEvent(new BuildingChanged(userId, buildingId));
    }

    /** Bleibt ohne diese Personen genug Personal auf der Wache? */
    void requireRest(Building building, List<Member> members) {
        List<Staff> basic = catalog.buildingType(building.typeId()).capacity().staff();
        int minimum = basic.stream().mapToInt(Staff::count).sum();
        if (building.personnel() - members.size() < minimum) {
            throw ApiException.conflict("Mindestens " + minimum + " Personen müssen auf dieser Wache bleiben.");
        }
        List<Catalog.TrainingNeed> starters = vehicles.ofBuilding(building.id()).stream()
                .map(v -> catalog.vehicleType(v.typeId())).filter(VehicleType::isStarter)
                .flatMap(t -> t.requiredTrainings().stream()).toList();
        Map<String, Integer> present = countTrainings(personnel.ofBuilding(building.id()));
        countTrainings(members).forEach((key, leaving) -> {
            int needed = Math.max(
                    basic.stream().filter(s -> s.trainings().contains(key)).mapToInt(Staff::count).sum(),
                    starters.stream().filter(n -> n.key().equals(key)).mapToInt(Catalog.TrainingNeed::count).max().orElse(0));
            if (needed > 0 && present.get(key) - leaving < needed) {
                throw ApiException.conflict("Auf dieser Wache muss bleiben: " + needed + " "
                        + catalog.trainingName(key) + ".");
            }
        });
    }

    /** Legt die Besatzung fest. Wer nicht in {@code ids} steht, gehört danach nicht mehr zum Fahrzeug. */
    @Transactional
    public Vehicle assign(long userId, long vehicleId, Set<Long> ids) {
        Vehicle vehicle = lockVehicle(userId, vehicleId);
        requireProfessional(vehicle);
        if (ids.size() > catalog.vehicleType(vehicle.typeId()).maxCrew()) {
            throw ApiException.badRequest("So viele Sitzplätze hat dieses Fahrzeug nicht.");
        }
        for (Member m : members(vehicle.buildingId(), ids)) {
            boolean here = Objects.equals(m.vehicleId(), vehicleId);
            if (!here && (m.vehicleId() != null || m.isAway())) {
                throw ApiException.conflict(m.name() + " ist nicht mehr frei.");
            }
        }
        personnel.assign(personnel.ofVehicle(vehicleId).stream().map(Member::id).toList(), null);
        personnel.assign(ids, vehicleId);
        return changed(vehicle);
    }

    /** Füllt die Besatzung mit freien Kräften der Wache auf. */
    @Transactional
    public Vehicle autoAssign(long userId, long vehicleId) {
        lockVehicle(userId, vehicleId);
        Vehicle vehicle = vehicles.find(vehicleId).orElseThrow();
        requireProfessional(vehicle);
        fill(vehicle, Crew.FULL);
        Vehicle after = changed(vehicle);
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        if (!type.canRespond(after.crew(), after.trainings()) && !DoctorPickup.ready(after, type, after.crew(), after.trainings())) {
            throw ApiException.conflict("Auf der Wache fehlen freie Kräfte." + (type.requiredTrainings().isEmpty() ? ""
                    : type.requiredTrainings().stream().map(n -> n.count() + " mit " + catalog.trainingName(n.key()))
                    .collect(Collectors.joining(", ", " Nötig sind mindestens ", "."))));
        }
        return after;
    }

    /**
     * @param crewed so viele Fahrzeuge haben jetzt eine ausreichende Besatzung
     * @param open   Kennungen der Fahrzeuge, für die freie Kräfte oder eine Ausbildung fehlen
     */
    public record Crewing(int crewed, List<Long> open) {
    }

    /**
     * Besetzt alle Fahrzeuge der Wache, denen jemand fehlt. Erst bekommt jedes seine Mindestbesatzung, dann füllen die übrigen Leute
     * sie auf, die Reserve jeweils nach den anderen und ganz zuletzt, was gerade nicht ausrücken kann. Keinem Fahrzeug fehlt danach
     * mehr als vorher. Unterwegs und außer Dienst bleibt alles, wie es ist.
     */
    @Transactional
    public Crewing crewAll(long userId, long buildingId) {
        lockOwn(userId, buildingId);
        if (volunteers.isVolunteer(buildingId)) {
            throw ApiException.conflict("Bei Ehrenamtlichen entscheidet sich erst beim Alarm, wer mitfährt.");
        }
        // Alle gleich und in fester Reihenfolge sperren, damit sich nichts gegenseitig blockiert.
        vehicles.ofBuilding(buildingId).stream().filter(Vehicle::atStation).map(Vehicle::id).sorted().forEach(vehicles::lock);
        List<Vehicle> waiting = open(buildingId);
        waiting.forEach(v -> crew(v.id(), Crew.LEAST));
        if (personnel.ofBuilding(buildingId).stream().anyMatch(m -> m.vehicleId() == null && !m.isAway())) {
            waiting.forEach(v -> crew(v.id(), Crew.REST));
        }
        List<Long> open = open(buildingId).stream().map(Vehicle::id).toList();
        if (!waiting.isEmpty()) {
            events.publishEvent(new BuildingChanged(userId, buildingId));
        }
        return new Crewing((int) waiting.stream().filter(v -> !open.contains(v.id())).count(), open);
    }

    /** Fahrzeuge auf der Wache, denen jemand fehlt, die Reserve nach den anderen und zuletzt, was gerade nicht ausrücken kann. */
    private List<Vehicle> open(long buildingId) {
        return vehicles.ofBuilding(buildingId).stream().filter(v -> v.atStation() && !v.outOfService() && !ready(v))
                .sorted(Comparator.comparing(PersonnelService::isIdle).thenComparing(Vehicle::reserve).thenComparing(Vehicle::id)).toList();
    }

    /** Nach Dienstschluss oder in der Werkstatt rückt es auch voll besetzt nicht aus. */
    private static boolean isIdle(Vehicle vehicle) {
        return vehicle.offDuty() || vehicle.serviced();
    }

    /** Reicht die Besatzung zum Ausrücken und für die Mindeststärke? */
    private boolean ready(Vehicle vehicle) {
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        // Den Platz des Notarztes, der unterwegs zusteigt, besetzt auf der Wache niemand.
        boolean pickup = DoctorPickup.ready(vehicle, type, vehicle.crew(), vehicle.trainings());
        return vehicle.crew() >= type.minCrew() - (pickup ? 1 : 0) && (pickup || type.canRespond(vehicle.crew(), vehicle.trainings()));
    }

    private void requireProfessional(Vehicle vehicle) {
        if (volunteers.isVolunteer(vehicle.buildingId())) {
            throw ApiException.conflict("Bei Ehrenamtlichen entscheidet sich erst beim Alarm, wer mitfährt.");
        }
    }

    /** Besetzt ein Fahrzeug auf der Wache, soweit möglich. Das Gebäude ist bereits gesperrt. */
    public void crewNew(long vehicleId) {
        crew(vehicleId, Crew.FULL);
    }

    private enum Crew {
        /** Bis zur Höchstbesatzung, Fachkräfte kommen auch von anderen Fahrzeugen. */
        FULL,
        /** Nur bis zur Mindestbesatzung, damit die Leute für weitere Fahrzeuge reichen. Keinem anderen fehlt danach jemand. */
        LEAST,
        /** Mit freien Leuten bis zur Höchstbesatzung. */
        REST
    }

    private void crew(long vehicleId, Crew goal) {
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (vehicle.atStation() && !volunteers.isVolunteer(vehicle.buildingId())) {
            fill(vehicle, goal);
        }
        refresh(vehicleId);
    }

    /** Die Besatzung zieht mit um. Teilnehmer von Lehrgängen wechseln die Wache nicht, siehe {@link CourseService}. */
    public void moveCrew(long vehicleId, Building target) {
        List<Member> crew = personnel.ofVehicle(vehicleId);
        if (crew.stream().anyMatch(Member::isAway)) {
            throw ApiException.conflict("Ein Teil der Besatzung ist gerade in einem Lehrgang.");
        }
        if (target.personnel() + crew.size() > target.personnelCapacity()) {
            throw ApiException.conflict("Auf " + target.name() + " ist nicht genug Platz für die Besatzung.");
        }
        personnel.move(vehicleId, target.id());
    }

    /** Nimmt ein Fahrzeug außer Dienst (Status 6) oder wieder in Dienst. */
    @Transactional
    public Vehicle setOutOfService(long userId, long vehicleId, boolean outOfService) {
        Vehicle vehicle = lockVehicle(userId, vehicleId);
        vehicles.setOutOfService(vehicleId, outOfService);
        return changed(vehicle);
    }

    /** Holt ohne eigenen Notarzt bei Alarm einen im Krankenhaus ab. */
    @Transactional
    public Vehicle setDoctorPickup(long userId, long vehicleId, boolean pickup) {
        Vehicle vehicle = lockVehicle(userId, vehicleId);
        if (!DoctorPickup.suits(catalog.vehicleType(vehicle.typeId()))) {
            throw ApiException.badRequest("Dieses Fahrzeug braucht keinen Notarzt.");
        }
        vehicles.setDoctorPickup(vehicleId, pickup);
        Vehicle after = changed(vehicle);
        if (after.status() == 6 && !after.outOfService() && !volunteers.isVolunteer(vehicle.buildingId())) {
            fill(after, Crew.FULL);
            after = changed(after);
        }
        return after;
    }

    /** Nimmt die Drohne mit oder lässt sie auf der Wache, dann ist Platz für die ganze Mannschaft. */
    @Transactional
    public Vehicle setDrone(long userId, long vehicleId, boolean drone) {
        Vehicle vehicle = lockVehicle(userId, vehicleId);
        if (!catalog.vehicleType(vehicle.typeId()).droneChoice()) {
            throw ApiException.badRequest("Dieses Fahrzeug fährt nicht wahlweise mit Drohne.");
        }
        vehicles.setDrone(vehicleId, drone);
        Vehicle after = changed(vehicle);
        VehicleType type = catalog.vehicleType(vehicle.typeId(), drone);
        // Mehr Plätze füllen freie Kräfte. Mit Drohne bleibt die Einteilung stehen, wenn sie dafür reicht.
        if (!volunteers.isVolunteer(vehicle.buildingId()) && (!drone || !type.canRespond(after.crew(), after.trainings()))) {
            fill(after, Crew.FULL);
            after = changed(after);
        }
        events.publishEvent(new VehicleChanged(userId, vehicleId));
        return after;
    }

    /**
     * Leitet Besatzung und Status aus dem Personal ab. Unterwegs bleibt alles, wie es ist, der nächste Aufruf folgt
     * dann bei der Rückkehr. Die Fahrzeugsperre sorgt dafür, dass dabei keine Änderung verloren geht.
     */
    @Transactional
    public void refresh(long vehicleId) {
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (!vehicle.atStation()) {
            return;
        }
        List<Member> assigned = personnel.ofVehicle(vehicleId);
        if (volunteers.isVolunteer(vehicle.buildingId())) {
            personnel.assign(assigned.stream().map(Member::id).toList(), null);
            Vehicle potential = volunteers.potential(vehicle);
            VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
            setCrew(vehicle, potential.crew(), potential.trainings(), (volunteers.canLeave(type, potential.crew(), potential.trainings())
                    || DoctorPickup.ready(vehicle, type, potential.crew(), potential.trainings()))
                    && (vehicle.unavailableUntil() == null || !vehicle.unavailableUntil().isAfter(Sql.now())));
        } else {
            setCrew(vehicle, assigned);
        }
    }

    private void setCrew(Vehicle vehicle, List<Member> assigned) {
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        List<Member> crew = riders(type, assigned.stream().filter(m -> !m.isAway()).toList());
        Map<String, Integer> trainings = countTrainings(crew);
        setCrew(vehicle, crew.size(), trainings,
                type.canRespond(crew.size(), trainings) || DoctorPickup.ready(vehicle, type, crew.size(), trainings));
    }

    /** Neben der Drohne ist nur für einen Teil der Besatzung Platz, zuerst für die Drohnensteuerer. Die übrigen bleiben auf der Wache. */
    private static List<Member> riders(VehicleType type, List<Member> crew) {
        if (!type.droneChoice() || crew.size() <= type.maxCrew()) {
            return crew;
        }
        List<String> wanted = type.requiredTrainings().stream().map(TrainingNeed::key).toList();
        return crew.stream().sorted(Comparator.comparing(m -> !m.trainings().containsAll(wanted))).limit(type.maxCrew()).toList();
    }

    private void setCrew(Vehicle vehicle, int crew, Map<String, Integer> trainings, boolean canLeave) {
        int status = !vehicle.atStation() ? vehicle.status() : canLeave && !vehicle.serviced() && !vehicle.outOfService() && !vehicle.offDuty() ? 2 : 6;
        if (vehicle.crew() != crew || vehicle.status() != status || !vehicle.trainings().equals(trainings)) {
            vehicles.setCrew(vehicle.id(), crew, trainings, status);
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        }
    }

    /**
     * Erst die Pflichtausbildungen, auch die für verladene Ausrüstung, dann bis zur Höchstbesatzung, jeweils zuerst aus der bisherigen Besatzung.
     * Wer wenig Ausbildungen hat, kommt zuerst dran, damit Spezialisten für andere Fahrzeuge frei bleiben. Atemschutz
     * zählt dabei nicht als Spezialisierung, sondern wird bevorzugt. Fehlt eine Pflichtausbildung, wechselt jemand von einem Fahrzeug
     * der Wache, das sie nicht braucht, und freie Kräfte rücken dort nach. Teilnehmer von Lehrgängen geben ihren Platz ab, wenn
     * er gebraucht wird. Reicht es nicht zum Ausrücken, bleibt alles beim Alten.
     * Gebäude und Fahrzeug müssen gesperrt sein. Andere Fahrzeuge zählen nur, wenn gerade niemand mit ihnen arbeitet.
     */
    private void fill(Vehicle vehicle, Crew goal) {
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        List<Vehicle> others = vehicles.ofBuilding(vehicle.buildingId()).stream().filter(v -> v.id() != vehicle.id() && v.atStation())
                .flatMap(v -> vehicles.tryLock(v.id()).stream()).filter(Vehicle::atStation).toList();
        List<Member> staff = personnel.ofBuilding(vehicle.buildingId());
        List<Member> assigned = staff.stream().filter(m -> Objects.equals(m.vehicleId(), vehicle.id())).toList();
        List<Member> pool = new ArrayList<>(assigned.stream().filter(m -> !m.isAway()).toList());
        List<Member> free = staff.stream().filter(m -> m.vehicleId() == null && !m.isAway())
                .sorted(Comparator.comparingInt((Member m) -> m.trainings().size() - (hasBreathing(m) ? 1 : 0))
                        .thenComparing(m -> !hasBreathing(m))).toList();
        pool.addAll(free);
        List<Member> crew = new ArrayList<>();
        // Ohne eigenen Notarzt fährt ein Notfallsanitäter, und ein Platz bleibt frei.
        boolean pickup = vehicle.doctorPickup() && DoctorPickup.suits(type)
                && pool.stream().noneMatch(m -> m.trainings().contains(DoctorPickup.DOCTOR));
        int seats = type.maxCrew() - (pickup ? 1 : 0);
        List<TrainingNeed> needs = catalog.trainingNeeds(vehicle.typeId(), vehicle.drone(), vehicle.equipment());
        int least = Math.min(type.minCrew(), seats);
        int room = goal == Crew.LEAST ? Math.min(seats, Math.max(Math.max(least, assigned.size()), needs.stream().mapToInt(TrainingNeed::count).sum())) : seats;
        // Außer Dienst und nach Dienstschluss behält ein Fahrzeug seine Leute, und für die Reserve gibt keines der anderen jemanden ab.
        // Wer gerade gar nicht ausrücken kann, bekommt nur freie Leute.
        List<Vehicle> donors = goal == Crew.REST || isIdle(vehicle) ? List.of() : others.stream().filter(v -> !v.outOfService() && !v.offDuty() && (v.reserve() || !vehicle.reserve())).toList();
        // In dieser Reihenfolge rücken Leute nach, zuerst dort, wo mit ihnen gerechnet ist.
        Map<Long, Integer> moved = new LinkedHashMap<>();
        for (TrainingNeed listed : needs) {
            TrainingNeed need = pickup && listed.key().equals(DoctorPickup.DOCTOR) ? new TrainingNeed(DoctorPickup.PARAMEDIC, 1) : listed;
            take(pool, crew, need, seats);
            if (type.requiredTrainings().contains(listed) && Specialists.isRare(need)) {
                long missing = need.count() - crew.stream().filter(m -> m.trainings().contains(need.key())).count();
                // Unter die Mindestbesatzung fällt ein anderes nur, wenn dieses dadurch voll wird, und auf den Knopfdruck des Spielers
                // nur, wenn dort jemand nachrückt.
                int successors = goal == Crew.LEAST ? (int) Math.max(0, pool.size() + missing - room) : pool.size() + missing >= least ? Integer.MAX_VALUE : 0;
                for (Vehicle other : donors) {
                    List<Member> spare = spare(other, need, successors, staff.stream().filter(m -> Objects.equals(m.vehicleId(), other.id()) && !m.isAway()
                            && !crew.contains(m)).toList());
                    int before = crew.size();
                    take(spare, crew, need, seats);
                    moved.merge(other.id(), crew.size() - before, Integer::sum);
                    successors = Math.max(0, successors - (crew.size() - before));
                }
            }
        }
        // Wen ein anderes Fahrzeug zum Ausrücken braucht, der bleibt frei, solange es ohne ihn geht.
        Set<Long> reserved = Specialists.reserve(free.stream().filter(m -> !crew.contains(m)).toList(), others.stream()
                .filter(v -> v.status() == 6 && !isIdle(v) && !v.outOfService()).flatMap(v -> catalog.vehicleType(v.typeId(), v.drone()).requiredTrainings().stream()).toList());
        pool.stream().filter(m -> !crew.contains(m) && !reserved.contains(m.id())).limit(Math.max(0, room - crew.size())).toList()
                .forEach(crew::add);
        pool.stream().filter(m -> !crew.contains(m)).limit(Math.max(0, least - crew.size())).toList().forEach(crew::add);
        if (crew.size() <= seats && (type.canRespond(crew.size(), countTrainings(crew))
                || DoctorPickup.ready(vehicle, type, crew.size(), countTrainings(crew)))) {
            assigned.stream().filter(Member::isAway).limit(seats - crew.size()).forEach(crew::add);
            personnel.assign(assigned.stream().map(Member::id).toList(), null);
            personnel.assign(crew.stream().map(Member::id).toList(), vehicle.id());
            // Nachrücken kann auch, wer hier gerade seinen Platz verloren hat.
            List<Long> left = new ArrayList<>(Stream.concat(free.stream(), assigned.stream().filter(m -> !m.isAway()))
                    .filter(m -> !crew.contains(m) && (goal == Crew.LEAST || !reserved.contains(m.id())))
                    .sorted(Comparator.comparing(m -> reserved.contains(m.id()))).map(Member::id).toList());
            moved.forEach((id, count) -> {
                List<Long> successors = List.copyOf(left.subList(0, Math.min(count, left.size())));
                left.removeAll(successors);
                personnel.assign(successors, id);
                if (count > 0) {
                    refresh(id);
                    events.publishEvent(new VehicleChanged(vehicle.userId(), id));
                }
            });
        }
    }

    private static void take(List<Member> from, List<Member> crew, TrainingNeed need, int seats) {
        long missing = need.count() - crew.stream().filter(m -> m.trainings().contains(need.key())).count();
        crew.addAll(from.stream().filter(m -> !crew.contains(m) && m.trainings().contains(need.key()))
                .limit(Math.max(0, Math.min(missing, seats - crew.size()))).toList());
    }

    /**
     * Wen dieses Fahrzeug abgeben kann und trotzdem noch ausrückt.
     *
     * @param successors so viele freie Leute können nachrücken. Sind es zu wenige für die Mindestbesatzung, gibt es niemanden ab
     */
    private List<Member> spare(Vehicle vehicle, TrainingNeed need, int successors, List<Member> crew) {
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        // Auch verladene Ausrüstung verlangt Fachkräfte.
        Map<String, Integer> all = countTrainings(crew);
        List<TrainingNeed> met = catalog.trainingNeeds(vehicle.typeId(), vehicle.drone(), vehicle.equipment()).stream()
                .filter(n -> all.getOrDefault(n.key(), 0) >= n.count()).toList();
        List<Member> rest = new ArrayList<>(crew);
        List<Member> result = new ArrayList<>();
        for (Member member : crew) {
            if (member.trainings().contains(need.key())) {
                rest.remove(member);
                Map<String, Integer> left = countTrainings(rest);
                if ((vehicle.status() == 2 || vehicle.serviced()) && (!type.canRespond(rest.size(), left) && !DoctorPickup.ready(vehicle, type, rest.size(), left)
                        || met.stream().anyMatch(n -> left.getOrDefault(n.key(), 0) < n.count())
                        || rest.size() + Math.min(successors, result.size() + 1) < Math.min(type.minCrew(), crew.size()))) {
                    rest.add(member);
                } else {
                    result.add(member);
                }
            }
        }
        return result;
    }

    /**
     * Besetzt Spezialfahrzeuge einer Berufsfeuerwehr oder anderen hauptamtlichen Wache, denen zum Ausrücken jemand fehlt. Aufgerufen, sobald
     * Personal oder ein Fahrzeug zurück ist oder jemand eine Ausbildung dazubekommen hat.
     */
    @Transactional
    public void crewWaiting(long buildingId) {
        if (volunteers.isVolunteer(buildingId) || vehicles.ofBuilding(buildingId).stream().noneMatch(this::lacksCrew)) {
            return;
        }
        buildings.lock(buildingId);
        vehicles.ofBuilding(buildingId).stream().filter(this::lacksCrew).sorted(Comparator.comparing(Vehicle::id)).forEach(v -> {
            crewNew(v.id());
            if (vehicles.find(v.id()).orElseThrow().status() == 2) {
                events.publishEvent(new VehicleChanged(v.userId(), v.id()));
                events.publishEvent(new BuildingChanged(v.userId(), buildingId));
            }
        });
    }

    private boolean lacksCrew(Vehicle vehicle) {
        return vehicle.atStation() && vehicle.status() == 6 && !vehicle.serviced() && !vehicle.outOfService() && !vehicle.offDuty()
                && !Specialists.rare(catalog.vehicleType(vehicle.typeId(), vehicle.drone()).requiredTrainings()).isEmpty();
    }

    private static boolean hasBreathing(Member member) {
        return member.trainings().contains(Catalog.BREATHING_APPARATUS);
    }

    static Map<String, Integer> countTrainings(List<Member> members) {
        Map<String, Integer> result = new HashMap<>();
        members.forEach(m -> m.trainings().forEach(t -> result.merge(t, 1, Integer::sum)));
        return result;
    }

    private Vehicle changed(Vehicle vehicle) {
        refresh(vehicle.id());
        // Zeigt anderen offenen Ansichten, dass sich die Einteilung geändert hat.
        events.publishEvent(new BuildingChanged(vehicle.userId(), vehicle.buildingId()));
        return vehicles.find(vehicle.id()).orElseThrow();
    }

    /** Zurück vom Lehrgang: Fahrzeug und Mitfahrer sind wieder auf der Wache. */
    @Transactional
    public void backFromSchool(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElseThrow();
        // Bricht das Team eine Fahrt mit Personal für eine andere Wache ab, ist es trotzdem dort.
        Set<Long> others = known.movingTo() == null ? Set.of() : Set.of(known.movingTo());
        Stream.concat(Stream.of(known.buildingId()), others.stream()).sorted().forEach(buildings::lock);
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (!vehicle.schoolTrip()) {
            return;
        }
        LatLon home = buildings.find(vehicle.buildingId()).orElseThrow().position();
        vehicles.update(vehicle, 6, null, home, null, null, null);
        vehicles.setSchoolTrip(vehicleId, false, null);
        Set<Long> affected = personnel.alight(vehicleId).stream().map(Member::vehicleId).filter(Objects::nonNull)
                .collect(Collectors.toCollection(TreeSet::new));
        affected.add(vehicleId);
        affected.forEach(this::refresh);
        refreshVolunteers(vehicle.buildingId());
        crewWaiting(vehicle.buildingId());
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        events.publishEvent(new BuildingChanged(vehicle.userId(), vehicle.buildingId()));
        others.forEach(id -> joined(vehicle.userId(), id));
    }

    /** Auf dieser Wache ist jemand dazugekommen. Sie ist schon gesperrt. */
    void joined(long userId, long buildingId) {
        if (volunteers.isVolunteer(buildingId)) {
            refreshVolunteers(buildingId);
        } else {
            fillGaps(buildingId);
        }
        events.publishEvent(new BuildingChanged(userId, buildingId));
    }

    /** Sperrt die Fahrzeuge dieser Personen und die übrigen genannten in fester Reihenfolge und verlangt, dass sie auf der Wache stehen. */
    List<Vehicle> lockAtStation(List<Member> members, Set<Long> more) {
        Set<Long> ids = members.stream().map(Member::vehicleId).filter(Objects::nonNull)
                .collect(Collectors.toCollection(TreeSet::new));
        ids.addAll(more);
        List<Vehicle> result = ids.stream().map(id -> vehicles.lock(id).orElseThrow()).toList();
        result.forEach(PersonnelService::requireAtStation);
        return result;
    }

    private Vehicle lockVehicle(long userId, long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        buildings.lock(known.buildingId());
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        requireAtStation(vehicle);
        return vehicle;
    }

    private static void requireAtStation(Vehicle vehicle) {
        if (!vehicle.atStation()) {
            throw ApiException.conflict(vehicle.callsign() + (vehicle.isStaged() ? " steht im Bereitstellungsraum. " : " ist unterwegs. ") + "Das geht nur auf der Wache.");
        }
    }

    private Building lockOwn(long userId, long buildingId) {
        return buildings.lock(buildingId).filter(b -> b.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
    }

    private List<Member> members(long buildingId, Set<Long> ids) {
        List<Member> members = personnel.findAll(ids);
        if (members.size() != ids.size() || members.stream().anyMatch(m -> m.buildingId() != buildingId)) {
            throw ApiException.notFound("Mindestens eine Person gehört nicht zu dieser Wache.");
        }
        return members;
    }
}
