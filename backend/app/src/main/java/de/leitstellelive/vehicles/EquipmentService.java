package de.leitstellelive.vehicles;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Equipment;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.EquipmentKind;
import de.leitstellelive.content.Catalog.EquipmentType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.StartEquipmentOrdered;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Anhänger, Abrollbehälter und Rollcontainer. Sie gehören zu einer Wache und lassen sich dort auf passende Fahrzeuge
 * verladen. Ihr Platz bleibt für sie reserviert, auch solange sie unterwegs sind.
 */
@Service
public class EquipmentService {

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final EconomyService economy;
    private final Prices prices;
    private final Resale resale;
    private final DroppedContainers containers;
    private final ApplicationEventPublisher events;

    EquipmentService(JdbcClient db, VehicleRepository vehicles, BuildingService buildings, Catalog catalog,
                     EconomyService economy, Prices prices, Resale resale, DroppedContainers containers,
                     ApplicationEventPublisher events) {
        this.db = db;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.catalog = catalog;
        this.economy = economy;
        this.prices = prices;
        this.resale = resale;
        this.containers = containers;
        this.events = events;
    }

    @Transactional
    public Building buy(long userId, long buildingId, String key) {
        EquipmentType type = type(key);
        if (!type.active()) {
            throw ApiException.conflict("Diese Ausrüstung wird nicht mehr angeboten.");
        }
        long id = add(userId, buildingId, type);
        if (type.kind() == EquipmentKind.TRAILER && !towed(buildingId, type)
                && !catalog.buildingType(buildings.find(buildingId).orElseThrow().typeId()).needsBay(type)) {
            throw ApiException.conflict("Für " + type.shortName() + " fehlt auf dieser Wache ein passendes Zugfahrzeug.");
        }
        economy.book(userId, -prices.vehicle(type.cost()), "Ausrüstung: " + type.shortName(), "equipment", id);
        buildings.requireFirstVehicleAffordable(userId);
        return buildings.find(buildingId).orElseThrow();
    }

    /** Mehrmals dieselbe Ausrüstung. Reicht Geld oder Platz nicht für alle, wird nichts gekauft. */
    @Transactional
    public Building buy(long userId, long buildingId, String key, int count) {
        Building building = null;
        for (int i = 0; i < count; i++) {
            building = buy(userId, buildingId, key);
        }
        return building;
    }

    /** Stellt Ausrüstung ohne Bezahlung in die Wache (Admin-Bereich). */
    @Transactional
    public Building grant(long userId, long buildingId, String key) {
        add(userId, buildingId, type(key));
        return buildings.find(buildingId).orElseThrow();
    }

    /**
     * Ausrüstung zur allerersten Wache, etwa das Boot der Seenotrettung. Sie steht schon auf der Baustelle, das erste Fahrzeug hängt
     * sie bei seiner Ankunft an. Was das Team inzwischen abgeschaltet hat, fehlt einfach.
     */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onStart(StartEquipmentOrdered event) {
        for (EquipmentType type : catalog.equipmentTypes()) {
            if (!type.active() || !event.types().contains(type.key())) {
                continue;
            }
            long id = db.sql("INSERT INTO equipment (user_id, building_id, bought_in, type_id) "
                            + "VALUES (:user, :building, :building, :type) RETURNING id")
                    .param("user", event.userId()).param("building", event.buildingId()).param("type", type.id())
                    .query(Long.class).single();
            economy.book(event.userId(), -prices.vehicle(type.cost()), "Ausrüstung: " + type.shortName(), "equipment", id);
        }
    }

    private EquipmentType type(String key) {
        return catalog.equipmentTypes().stream().filter(t -> t.key().equals(key)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Unbekannte Ausrüstung."));
    }

    private long add(long userId, long buildingId, EquipmentType type) {
        Building building = lockOwn(userId, buildingId);
        requireOffered(building, type.key(), type.allowedBuildings(), type.shortName());
        long id = db.sql("INSERT INTO equipment (user_id, building_id, bought_in, type_id) "
                        + "VALUES (:user, :building, :building, :type) RETURNING id")
                .param("user", userId).param("building", buildingId).param("type", type.id())
                .query(Long.class).single();
        requireRoom(buildings.find(buildingId).orElseThrow());
        if (type.kind() == EquipmentKind.TRAILER) {
            couple(buildingId, id);
        }
        events.publishEvent(new BuildingChanged(userId, buildingId));
        return id;
    }

    /** Gibt einem Anhänger ein passendes Zugfahrzeug auf der Wache, am liebsten das, das in der Liste zuerst steht. Das Gebäude muss gesperrt sein. */
    private void couple(long buildingId, long equipmentId) {
        Building building = buildings.find(buildingId).orElseThrow();
        EquipmentType type = catalog.equipmentType(item(building, equipmentId).typeId());
        List<Vehicle> suitable = vehicles.ofUser(building.userId()).stream()
                .sorted(Comparator.comparingInt((Vehicle v) -> type.carriers().indexOf(catalog.vehicleType(v.typeId()).key()))).toList();
        for (Vehicle known : suitable) {
            if (known.buildingId() == buildingId && known.atStation() && problem(building, type, known) == null
                    && vehicles.lock(known.id()).filter(Vehicle::atStation).isPresent()) {
                setVehicle(equipmentId, known.id());
                events.publishEvent(new VehicleChanged(building.userId(), known.id()));
                return;
            }
        }
    }

    /** Hängt einem neuen Fahrzeug einen Anhänger an, der auf der Wache noch auf eines wartet. */
    @Transactional(propagation = Propagation.MANDATORY)
    void coupleWaiting(long buildingId, Vehicle vehicle) {
        Building building = buildings.find(buildingId).orElseThrow();
        building.equipment().stream().filter(e -> e.vehicleId() == null)
                .filter(e -> catalog.equipmentType(e.typeId()).kind() == EquipmentKind.TRAILER)
                .filter(e -> problem(building, catalog.equipmentType(e.typeId()), vehicle) == null)
                .findFirst().ifPresent(e -> setVehicle(e.id(), vehicle.id()));
    }

    /**
     * Stellt den Anhänger zu einem Fahrzeug hin, das gerade daraufgestellt wurde. Steht ein leerer Tieflader da, kommt es auf den.
     *
     * @return seine Nummer, das Zugfahrzeug, falls eines frei ist, und ob es ein vorhandener Tieflader ist
     */
    @Transactional(propagation = Propagation.MANDATORY)
    Placed place(long userId, long buildingId, EquipmentType type) {
        Building building = lockOwn(userId, buildingId);
        String empty = type.capabilities().path("loader").asText(null);
        Optional<Equipment> loader = building.equipment().stream().filter(e -> !e.dropped() && catalog.equipmentType(e.typeId()).key().equals(empty))
                .filter(e -> e.vehicleId() == null || vehicles.lock(e.vehicleId()).filter(Vehicle::atStation).isPresent()).findFirst();
        if (loader.isEmpty()) {
            long id = add(userId, buildingId, type);
            return new Placed(id, item(buildings.find(buildingId).orElseThrow(), id).vehicleId(), false);
        }
        requireOffered(building, type.key(), type.allowedBuildings(), type.shortName());
        db.sql("UPDATE equipment SET type_id = :type WHERE id = :id").param("type", type.id()).param("id", loader.get().id()).update();
        requireRoom(buildings.find(buildingId).orElseThrow());
        if (loader.get().vehicleId() == null) {
            couple(buildingId, loader.get().id());
        }
        return new Placed(loader.get().id(), item(buildings.find(buildingId).orElseThrow(), loader.get().id()).vehicleId(), true);
    }

    record Placed(long id, Long vehicleId, boolean merged) {
    }

    /** Gehört ein Fahrzeug, das den Anhänger ziehen kann, zur Wache? Mehrere Anhänger dürfen sich eines teilen, auch wenn es gerade unterwegs ist. */
    private boolean towed(long buildingId, EquipmentType type) {
        return !type.carriers().isEmpty() && db.sql("SELECT EXISTS (SELECT 1 FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id WHERE v.building_id = :building AND t.key IN (:carriers))")
                .param("building", buildingId).param("carriers", type.carriers()).query(Boolean.class).single();
    }

    private Building lockOwn(long userId, long buildingId) {
        return buildings.lock(buildingId).filter(b -> b.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
    }

    /** Passt dieses Fahrzeug oder diese Ausrüstung hierher, und ist eine der nötigen Erweiterungen gebaut? */
    void requireOffered(Building building, String key, List<String> allowed, String name) {
        BuildingType station = catalog.buildingType(building.typeId());
        if (!allowed.contains(station.key())) {
            throw ApiException.badRequest(name + " passt nicht zu diesem Gebäude.");
        }
        if (!station.offers(key, building.extensions())) {
            throw ApiException.conflict(name + ": Dafür brauchst du hier zuerst die Erweiterung "
                    + station.unlocking(key).stream().map(Extension::name).collect(Collectors.joining(" oder "))
                    + ".");
        }
    }

    /** Aufruf nach dem Einfügen eines Fahrzeugs, das Gebäude muss gesperrt sein. */
    void requireVehicleRoom(Building building) {
        if (!buildings.hasVehicleRoom(building)) {
            throw ApiException.conflict("Alle Stellplätze dieser Wache sind belegt.");
        }
    }

    /** Aufruf nach dem Einfügen, das Gebäude muss gesperrt sein. */
    void requireRoom(Building building) {
        if (!buildings.hasStorage(building)) {
            throw ApiException.conflict("Im Lager dieser Wache ist nicht genug Platz.");
        }
        if (!buildings.hasRoom(building)) {
            throw ApiException.conflict(building.equipment().isEmpty() ? "Alle Stellplätze dieser Wache sind belegt."
                    : "Dafür ist auf dieser Wache kein passender Stellplatz mehr frei.");
        }
    }

    /**
     * Verlädt Ausrüstung auf ein Fahrzeug derselben Wache oder lädt sie ab. Beides geht nur auf der Wache.
     *
     * @param vehicleId {@code null} zum Abladen
     */
    @Transactional
    public Building load(long userId, long equipmentId, Long vehicleId) {
        Building building = lockHome(userId, equipmentId);
        Equipment item = item(building, equipmentId);
        requireNotDropped(item);
        if (Objects.equals(item.vehicleId(), vehicleId)) {
            return building;
        }
        // Der Alarm sperrt aufsteigend, in anderer Reihenfolge könnten sich beide gegenseitig blockieren.
        Stream.of(item.vehicleId(), vehicleId).filter(Objects::nonNull).sorted()
                .forEach(id -> lockAtStation(id, building));
        if (item.vehicleId() != null) {
            unload(building, item, lockAtStation(item.vehicleId(), building));
        }
        if (vehicleId != null) {
            Vehicle vehicle = lockAtStation(vehicleId, building);
            requireFits(buildings.find(building.id()).orElseThrow(), catalog.equipmentType(item.typeId()), vehicle);
            setVehicle(equipmentId, vehicleId);
            events.publishEvent(new VehicleChanged(userId, vehicleId));
        }
        events.publishEvent(new BuildingChanged(userId, building.id()));
        return buildings.find(building.id()).orElseThrow();
    }

    /**
     * Legt auf einmal fest, was ein Fahrzeug mitnimmt: Abrollbehälter, Anhänger und Rollcontainer. Alles andere lädt es ab. Was noch auf einem
     * anderen Fahrzeug der Wache steht, wechselt herüber. Geht ein Teil nicht, bleibt alles, wie es war.
     */
    @Transactional
    public Building arrange(long userId, long vehicleId, Collection<Long> equipmentIds) {
        long home = vehicles.find(vehicleId).filter(v -> v.userId() == userId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden.")).buildingId();
        Building building = lockOwn(userId, home);
        List<Equipment> wanted = equipmentIds.stream().distinct().map(id -> item(building, id))
                .sorted(Comparator.comparing(e -> kind(e) == EquipmentKind.MODULE)).toList();
        wanted.forEach(EquipmentService::requireNotDropped);
        // Der Alarm sperrt aufsteigend, in anderer Reihenfolge könnten sich beide gegenseitig blockieren.
        Map<Long, Vehicle> locked = new HashMap<>();
        Stream.concat(Stream.of(vehicleId), wanted.stream().map(Equipment::vehicleId).filter(Objects::nonNull)).distinct().sorted()
                .forEach(id -> locked.put(id, lockAtStation(id, building)));
        building.equipment().stream().filter(e -> Objects.equals(e.vehicleId(), vehicleId)).forEach(e -> setVehicle(e.id(), null));
        wanted.stream().filter(e -> e.vehicleId() != null && e.vehicleId() != vehicleId)
                .forEach(e -> unload(buildings.find(home).orElseThrow(), e, locked.get(e.vehicleId())));
        for (Equipment item : wanted) {
            // Rollcontainer zuletzt, sie stehen auch auf dem Abrollbehälter.
            requireFits(buildings.find(home).orElseThrow(), catalog.equipmentType(item.typeId()), locked.get(vehicleId));
            setVehicle(item.id(), vehicleId);
        }
        events.publishEvent(new VehicleChanged(userId, vehicleId));
        events.publishEvent(new BuildingChanged(userId, home));
        return buildings.find(home).orElseThrow();
    }

    private Building lockHome(long userId, long equipmentId) {
        long home = db.sql("SELECT building_id FROM equipment WHERE id = :id AND user_id = :user")
                .param("id", equipmentId).param("user", userId).query(Long.class).optional()
                .orElseThrow(EquipmentService::notFound);
        return lockOwn(userId, home);
    }

    private static Equipment item(Building building, long id) {
        return building.equipment().stream().filter(e -> e.id() == id).findFirst()
                .orElseThrow(EquipmentService::notFound);
    }

    public static ApiException notFound() {
        return ApiException.notFound("Ausrüstung nicht gefunden.");
    }

    private Vehicle lockAtStation(long vehicleId, Building building) {
        Vehicle vehicle = vehicles.lock(vehicleId).filter(v -> v.buildingId() == building.id())
                .orElseThrow(() -> ApiException.notFound("Dieses Fahrzeug steht nicht auf dieser Wache."));
        if (!vehicle.atStation()) {
            throw ApiException.conflict("Auf- und abladen geht nur auf der Wache.");
        }
        return vehicle;
    }

    private void unload(Building building, Equipment item, Vehicle vehicle) {
        setVehicle(item.id(), null);
        if (catalog.equipmentType(item.typeId()).kind() == EquipmentKind.CONTAINER) {
            // Rollcontainer auf dem Abrollbehälter stehen danach wieder im Lager.
            List<Equipment> rest = building.equipment().stream()
                    .filter(e -> e.id() != item.id() && Objects.equals(e.vehicleId(), vehicle.id())).toList();
            if (freeLoad(vehicle, rest) < 0) {
                rest.stream().filter(e -> catalog.equipmentType(e.typeId()).kind() == EquipmentKind.MODULE)
                        .forEach(e -> setVehicle(e.id(), null));
            }
        }
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
    }

    private void setVehicle(long equipmentId, Long vehicleId) {
        db.sql("UPDATE equipment SET vehicle_id = :vehicle WHERE id = :id")
                .param("vehicle", vehicleId, java.sql.Types.BIGINT).param("id", equipmentId).update();
    }

    private void requireFits(Building building, EquipmentType type, Vehicle vehicle) {
        String problem = problem(building, type, vehicle);
        if (problem != null) {
            throw ApiException.conflict(problem);
        }
    }

    private static void requireNotDropped(Equipment item) {
        if (item.dropped()) {
            throw ApiException.conflict("Das steht noch an einer Einsatzstelle. Hol es zuerst ab.");
        }
    }

    /**
     * Setzt den Abrollbehälter eines Fahrzeugs samt seinen Rollcontainern dort ab, wo es steht. Einsatz, Gebäude und Fahrzeug müssen
     * gesperrt sein. Was die Besatzung in Betrieb nehmen konnte, läuft auch ohne sie weiter.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void drop(Vehicle vehicle, long missionId, String address) {
        List<Equipment> loaded = buildings.find(vehicle.buildingId()).orElseThrow().equipment().stream()
                .filter(e -> Objects.equals(e.vehicleId(), vehicle.id())).toList();
        Equipment container = loaded.stream().filter(e -> kind(e) == EquipmentKind.CONTAINER).findFirst()
                .orElseThrow(() -> ApiException.conflict("Dieses Fahrzeug trägt keinen Abrollbehälter."));
        List<Equipment> modules = loaded.stream().filter(e -> kind(e) == EquipmentKind.MODULE).toList();
        containers.insert(container.id(), missionId, vehicle.position(), address, Stream.concat(Stream.of(container), modules.stream())
                .map(e -> catalog.equipmentType(e.typeId())).filter(t -> t.usableBy(vehicle.crew(), vehicle.trainings()))
                .map(EquipmentType::id).toList());
        setVehicle(container.id(), null);
        for (Equipment module : modules) {
            db.sql("UPDATE equipment SET vehicle_id = NULL, container_id = :container WHERE id = :id")
                    .param("container", container.id()).param("id", module.id()).update();
        }
        events.publishEvent(new BuildingChanged(vehicle.userId(), vehicle.buildingId()));
    }

    private EquipmentKind kind(Equipment item) {
        return catalog.equipmentType(item.typeId()).kind();
    }

    /** Steht dieser Abrollbehälter frei auf der Wache des Fahrzeugs? */
    public void requireStored(Vehicle vehicle, long equipmentId) {
        Equipment item = item(buildings.find(vehicle.buildingId()).orElseThrow(), equipmentId);
        requireNotDropped(item);
        if (item.vehicleId() != null || kind(item) != EquipmentKind.CONTAINER) {
            throw ApiException.conflict("Dieser Abrollbehälter steht nicht frei auf der Wache.");
        }
        requireCarrier(item.typeId(), vehicle);
    }

    /** Kann das Fahrzeug diesen Abrollbehälter tragen, und hat es gerade keinen? */
    public void requireCarrier(long typeId, Vehicle vehicle) {
        EquipmentType type = catalog.equipmentType(typeId);
        VehicleType carrier = catalog.vehicleType(vehicle.typeId());
        if (!type.carriers().contains(carrier.key())) {
            throw ApiException.conflict(type.shortName() + " passt nicht zu " + carrier.shortName() + ".");
        }
        if (vehicles.find(vehicle.id()).orElseThrow().equipment().stream().anyMatch(id -> catalog.equipmentType(id).kind() == EquipmentKind.CONTAINER)) {
            throw ApiException.conflict("Dieses Fahrzeug trägt schon einen Abrollbehälter.");
        }
    }

    /** Verlädt einen abgesetzten Behälter samt Rollcontainern. Gebäude und Fahrzeug müssen gesperrt sein. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void pickUp(long containerId, Vehicle vehicle) {
        db.sql("UPDATE equipment SET vehicle_id = :vehicle, container_id = NULL WHERE id = :id OR container_id = :id")
                .param("vehicle", vehicle.id()).param("id", containerId).update();
        containers.delete(containerId);
        events.publishEvent(new BuildingChanged(vehicle.userId(), vehicle.buildingId()));
    }

    /** Warum sich die Ausrüstung nicht auf dieses Fahrzeug verladen lässt, {@code null} wenn es geht. */
    private String problem(Building building, EquipmentType type, Vehicle vehicle) {
        VehicleType carrier = catalog.vehicleType(vehicle.typeId());
        List<Equipment> loaded = building.equipment().stream()
                .filter(e -> Objects.equals(e.vehicleId(), vehicle.id())).toList();
        Set<String> keys = loaded.stream().map(e -> catalog.equipmentType(e.typeId()).key())
                .collect(Collectors.toSet());
        keys.add(carrier.key());
        if (type.carriers().stream().noneMatch(keys::contains)) {
            return type.shortName() + " passt nicht zu " + carrier.shortName() + ".";
        }
        if (type.kind() == EquipmentKind.MODULE) {
            if (freeLoad(vehicle, loaded) < type.size()) {
                return "Auf der Ladefläche ist nicht genug Platz für " + type.shortName() + ".";
            }
        } else if (loaded.stream().anyMatch(e -> catalog.equipmentType(e.typeId()).kind() == type.kind())) {
            return type.kind() == EquipmentKind.TRAILER
                    ? "Dieses Fahrzeug zieht schon einen Anhänger." : "Dieses Fahrzeug trägt schon einen Abrollbehälter.";
        }
        return null;
    }

    /** Freie Ladefläche für Rollcontainer, negativ wenn zu viel verladen ist. */
    private int freeLoad(Vehicle vehicle, List<Equipment> loaded) {
        int free = catalog.typeOf(vehicle).load();
        for (Equipment e : loaded) {
            EquipmentType type = catalog.equipmentType(e.typeId());
            free += type.kind() == EquipmentKind.MODULE ? -type.size() : type.capabilities().path("load").asInt();
        }
        return free;
    }

    /** Entfernt Ausrüstung ohne Erstattung, damit ihr Platz wieder frei wird. */
    @Transactional
    public Building remove(long userId, long equipmentId) {
        Building building = lockHome(userId, equipmentId);
        Equipment item = item(building, equipmentId);
        requireNotDropped(item);
        if (item.vehicleId() != null) {
            unload(building, item, lockAtStation(item.vehicleId(), building));
        }
        db.sql("DELETE FROM equipment WHERE id = :id").param("id", equipmentId).update();
        events.publishEvent(new BuildingChanged(userId, building.id()));
        return buildings.find(building.id()).orElseThrow();
    }

    /** Was der Spieler für diese Ausrüstung bekäme. */
    public Resale.Offer resale(long userId, long equipmentId) {
        long typeId = db.sql("SELECT type_id FROM equipment WHERE id = :id AND user_id = :user").param("id", equipmentId).param("user", userId)
                .query(Long.class).optional().orElseThrow(EquipmentService::notFound);
        return resale.offer(userId, "equipment", equipmentId, prices.vehicle(catalog.equipmentType(typeId).cost()));
    }

    /** @param price Betrag, den der Spieler gesehen und bestätigt hat, {@code null} ohne Vergleich */
    @Transactional
    public Building sell(long userId, long equipmentId, Long price) {
        Building building = lockHome(userId, equipmentId);
        String name = catalog.equipmentType(item(building, equipmentId).typeId()).shortName();
        Resale.Offer offer = resale(userId, equipmentId);
        remove(userId, equipmentId);
        resale.pay(userId, offer, price, name, building.id());
        return buildings.find(building.id()).orElseThrow();
    }

    /** Anhänger ohne Zugfahrzeug bekommen ein anderes, das hier steht. Das Gebäude muss gesperrt sein. */
    @Transactional(propagation = Propagation.MANDATORY)
    void coupleAgain(long buildingId) {
        buildings.find(buildingId).orElseThrow().equipment().stream().filter(e -> e.vehicleId() == null
                        && catalog.equipmentType(e.typeId()).kind() == EquipmentKind.TRAILER).forEach(e -> couple(buildingId, e.id()));
    }

    /** Verladene Ausrüstung zieht mit ihrem Fahrzeug um. Beide Gebäude und das Fahrzeug müssen gesperrt sein. */
    @Transactional(propagation = Propagation.MANDATORY)
    void moveWith(Vehicle vehicle, Building target) {
        for (long typeId : vehicle.equipment()) {
            EquipmentType type = catalog.equipmentType(typeId);
            requireOffered(target, type.key(), type.allowedBuildings(), type.shortName());
        }
        db.sql("UPDATE equipment SET building_id = :target WHERE vehicle_id = :vehicle")
                .param("target", target.id()).param("vehicle", vehicle.id()).update();
    }
}
