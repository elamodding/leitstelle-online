package de.leitstellelive.blueprints;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.ConstructionService;
import de.leitstellelive.buildings.Parking;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.Bay;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.EquipmentKind;
import de.leitstellelive.content.Catalog.EquipmentType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.Levels;
import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.vehicles.VehicleService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Rechnet aus, welche Ausbauten eine Wache für ihre Fahrzeuge braucht, was das kostet und wie lange es dauert. */
@Component
class StationPlanner {

    /** @param key Schlüssel eines Fahrzeugs oder einer Ausrüstung */
    record Item(String key, int count) {
    }

    /** Was nicht in den Plan passt, mit dem Grund für den Spieler. */
    record Dropped(String key, int count, String reason) {
    }

    /**
     * @param extensions in der Reihenfolge, in der sie gebaut werden
     * @param first      Preis des Gebäudes mit der Art der Wache, sofort fällig
     * @param minutes    reine Bauzeit ohne Booster, zwei Bauarbeiten laufen zugleich
     * @param trainings  Lehrgänge, ohne die Fahrzeuge und Ausrüstung des Plans nicht ausrücken
     * @param notice     was der Spieler vorher noch tun muss, damit der Plan vorankommt, sonst {@code null}
     */
    record Draft(int level, List<String> extensions, List<Item> items, List<Dropped> dropped, long first, long works, long goods, long minutes,
                 List<TrainingNeed> trainings, String notice) {
    }

    static final int MAX_ITEMS = 100;

    private final Catalog catalog;
    private final BuildingService buildings;
    private final ConstructionService constructions;
    private final Prices prices;
    private final GameSettings settings;
    private final VehicleService garage;

    StationPlanner(Catalog catalog, BuildingService buildings, ConstructionService constructions, Prices prices, GameSettings settings, VehicleService garage) {
        this.catalog = catalog;
        this.buildings = buildings;
        this.constructions = constructions;
        this.prices = prices;
        this.settings = settings;
        this.garage = garage;
    }

    BuildingType station(String key) {
        return catalog.buildingTypes().stream().filter(t -> t.key().equals(key) && t.active() && t.baseSlots() > 0 && t.capacity().buildableBy(false))
                .findFirst().orElseThrow(() -> ApiException.badRequest("Diese Wache kannst du nicht bauen."));
    }

    /**
     * @param kind     Art der Wache wie Werkfeuerwehr, {@code null} ohne
     * @param extras   Erweiterungen, die der Spieler zusätzlich will
     * @param position Bauplatz, {@code null} solange er noch nicht feststeht
     */
    Draft draft(long userId, BuildingType type, String kind, boolean volunteer, List<Item> wanted, List<String> extras, LatLon position) {
        return new Work(userId, type, kind, volunteer, position).draft(wanted, extras);
    }

    /** Eine einzelne Rechnung. */
    private final class Work {
        private final BuildingType type;
        private final String kind;
        private final boolean volunteer;
        private final LatLon position;
        private final long userId;
        private final List<Building> own;
        private final Map<String, String> obstacles = new HashMap<>();
        private final Set<String> built = new LinkedHashSet<>();
        private final List<VehicleType> vehicles = new ArrayList<>();
        private final List<EquipmentType> equipment = new ArrayList<>();
        private final Map<String, Dropped> dropped = new LinkedHashMap<>();
        private int level;

        Work(long userId, BuildingType type, String kind, boolean volunteer, LatLon position) {
            this.userId = userId;
            this.type = type;
            this.kind = kind;
            this.volunteer = volunteer;
            this.position = position;
            this.own = buildings.ofUser(userId).stream().filter(b -> b.typeId() == type.id()).toList();
            if (kind != null) {
                Extension special = extension(kind);
                if (special == null || !special.atBuild()) {
                    throw ApiException.badRequest(type.name() + ": Diese Art gibt es hier nicht.");
                }
                built.add(kind);
            }
        }

        Draft draft(List<Item> wanted, List<String> extras) {
            List<String> asked = new ArrayList<>();
            for (String key : extras) {
                Extension extension = extension(key);
                if (extension != null && !extension.atBuild()) {
                    String obstacle = add(extension);
                    if (obstacle != null) {
                        dropped.put(key, new Dropped(key, 1, obstacle));
                    }
                }
            }
            asked.addAll(built);
            for (Item item : wanted) {
                take(item);
            }
            couple();
            store();
            park(asked);
            return result();
        }

        private void take(Item item) {
            VehicleType vehicle = catalog.vehicleTypes().stream().filter(v -> v.key().equals(item.key)).findFirst().orElse(null);
            EquipmentType thing = catalog.equipmentTypes().stream().filter(e -> e.key().equals(item.key)).findFirst().orElse(null);
            if (vehicle == null && thing == null) {
                throw ApiException.badRequest("Unbekanntes Fahrzeug: " + item.key);
            }
            if (!(vehicle == null ? thing.active() : vehicle.active())) {
                drop(item.key, item.count, "Das gibt es zurzeit nicht zu kaufen.");
                return;
            }
            if (!(vehicle == null ? thing.allowedBuildings() : vehicle.allowedBuildings()).contains(type.key())) {
                drop(item.key, item.count, "Das gibt es in diesem Gebäude nicht.");
                return;
            }
            if (!type.offers(item.key, built)) {
                String obstacle = null;
                boolean open = false;
                for (Extension e : byPrice(type.unlocking(item.key))) {
                    obstacle = add(e);
                    if (obstacle == null) {
                        open = true;
                        break;
                    }
                }
                if (!open) {
                    drop(item.key, item.count, obstacle);
                    return;
                }
            }
            for (int i = 0; i < item.count; i++) {
                if (vehicle != null) {
                    vehicles.add(vehicle);
                } else {
                    equipment.add(thing);
                }
            }
        }

        /** Anhänger ohne eigenen Platz stehen beim Zugfahrzeug, jeder braucht dort ein eigenes. */
        private void couple() {
            List<Bay> hooks = vehicles.stream().map(v -> new Bay(1, equipment.stream().filter(e -> e.kind() == EquipmentKind.TRAILER && e.carriers().contains(v.key()))
                    .map(EquipmentType::key).distinct().toList())).toList();
            shed(() -> Parking.missing(0, hooks, equipment.stream().filter(e -> e.kind() == EquipmentKind.TRAILER && !type.needsBay(e)).map(EquipmentType::key).toList()) > 0,
                    e -> e.kind() == EquipmentKind.TRAILER && !type.needsBay(e), "Dafür fehlt im Plan ein eigenes Zugfahrzeug.");
        }

        private void store() {
            while (stored() > extensions().mapToInt(Extension::storage).sum()) {
                if (!grow(e -> e.storage() > 0)) {
                    break;
                }
            }
            shed(() -> stored() > extensions().mapToInt(Extension::storage).sum(), e -> e.kind() == EquipmentKind.MODULE, "Dafür reicht das Lager nicht, auch voll ausgebaut.");
        }

        private int stored() {
            return equipment.stream().filter(e -> e.kind() == EquipmentKind.MODULE).mapToInt(EquipmentType::size).sum();
        }

        private void park(List<String> asked) {
            // Zuerst eigene Plätze für Anhänger und Behälter, dann allgemeine Stellplätze für alles Übrige.
            while (missing() > 0) {
                int before = missing();
                if (!grow(e -> {
                    built.add(e.key());
                    boolean better = missing() < before;
                    built.remove(e.key());
                    return better;
                })) {
                    break;
                }
            }
            shed(() -> missing() > 0, type::needsBay, "Dafür gibt es hier keinen Platz mehr, auch voll ausgebaut.");
            Levels levels = type.capacity().levels();
            int most = levels == null ? 0 : levels.max();
            while (!fits(most) && grow(e -> e.slots() > 0)) {
                // Eine Erweiterung mit Stellplätzen mehr, dann noch einmal prüfen.
            }
            while (!fits(most) && !vehicles.isEmpty()) {
                // Zuerst, was einen allgemeinen Stellplatz braucht. Ein Fahrzeug mit eigenem Platz macht dort nichts frei.
                int at = vehicles.size() - 1;
                while (at > 0 && ownBay(vehicles.get(at).key())) {
                    at--;
                }
                VehicleType last = vehicles.remove(ownBay(vehicles.get(at).key()) ? vehicles.size() - 1 : at);
                drop(last.key(), 1, "Dafür gibt es hier keinen Stellplatz mehr, auch voll ausgebaut.");
                couple();
            }
            if (!dropped.isEmpty()) {
                tidy(asked, most);
            }
            while (level < most && !fits(level)) {
                level++;
            }
            // Viele Ausbaustufen sind manchmal teurer als eine Erweiterung mit Stellplätzen.
            Extension wide = byPrice(type.extensions().stream().filter(e -> e.slots() > 0 && !built.contains(e.key()) && obstacle(e) == null).toList()).stream().findFirst().orElse(null);
            if (wide != null) {
                Set<String> before = new LinkedHashSet<>(built);
                add(wide);
                int less = 0;
                while (less < level && !fits(less)) {
                    less++;
                }
                long costs = built.stream().filter(k -> !before.contains(k)).mapToLong(k -> extension(k).cost()).sum();
                if (raised(level) - raised(less) > costs) {
                    level = less;
                } else {
                    built.clear();
                    built.addAll(before);
                }
            }
        }

        private boolean ownBay(String key) {
            return bays().stream().anyMatch(b -> b.types().contains(key));
        }

        /** Nimmt Erweiterungen wieder heraus, die nur für Gestrichenes gedacht waren. */
        private void tidy(List<String> asked, int most) {
            boolean again = true;
            while (again) {
                again = false;
                for (String key : List.copyOf(built)) {
                    if (asked.contains(key) || extensions().anyMatch(e -> e.requires().contains(key))) {
                        continue;
                    }
                    built.remove(key);
                    boolean enough = Stream.concat(vehicles.stream().map(VehicleType::key), equipment.stream().map(EquipmentType::key)).allMatch(k -> type.offers(k, built))
                            && missing() == 0 && stored() <= extensions().mapToInt(Extension::storage).sum() && fits(most);
                    if (enough) {
                        again = true;
                    } else {
                        built.add(key);
                    }
                }
            }
        }

        private long raised(int to) {
            return type.capacity().levels() == null ? 0 : type.capacity().levels().cost() * to * (to + 1) / 2;
        }

        private int flexible() {
            return extensions().filter(Extension::flexible).mapToInt(Extension::slots).sum();
        }

        private List<Bay> bays() {
            return extensions().flatMap(e -> e.bays().stream()).toList();
        }

        private List<String> standing() {
            return equipment.stream().filter(type::needsBay).map(EquipmentType::key).toList();
        }

        private int missing() {
            return Parking.missing(flexible(), bays(), standing());
        }

        private boolean fits(int atLevel) {
            return Parking.fits(type.baseSlots() + atLevel + extensions().mapToInt(Extension::slots).sum(), flexible(), bays(), vehicles.stream().map(VehicleType::key).toList(), standing());
        }

        /** Baut die günstigste passende Erweiterung dazu. */
        private boolean grow(java.util.function.Predicate<Extension> useful) {
            for (Extension e : byPrice(type.extensions().stream().filter(x -> !built.contains(x.key()) && obstacle(x) == null).toList())) {
                if (useful.test(e)) {
                    return add(e) == null;
                }
            }
            return false;
        }

        /** Nimmt Ausrüstung von hinten weg, bis es passt. */
        private void shed(java.util.function.BooleanSupplier tooMuch, java.util.function.Predicate<EquipmentType> which, String reason) {
            for (int i = equipment.size() - 1; i >= 0 && tooMuch.getAsBoolean(); i--) {
                if (which.test(equipment.get(i))) {
                    drop(equipment.remove(i).key(), 1, reason);
                }
            }
        }

        private void drop(String key, int count, String reason) {
            dropped.merge(key, new Dropped(key, count, reason), (a, b) -> new Dropped(key, a.count + b.count, b.reason));
        }

        /** Nimmt die Erweiterung mit allem auf, was sie voraussetzt. @return Hindernis oder {@code null} */
        private String add(Extension extension) {
            String obstacle = obstacle(extension);
            if (obstacle == null) {
                extension.requires().stream().map(this::extension).filter(Objects::nonNull).filter(e -> !built.contains(e.key())).forEach(this::add);
                built.add(extension.key());
            }
            return obstacle;
        }

        private String obstacle(Extension extension) {
            if (built.contains(extension.key())) {
                return null;
            }
            if (!obstacles.containsKey(extension.key())) {
                obstacles.put(extension.key(), check(extension));
            }
            return obstacles.get(extension.key());
        }

        private String check(Extension extension) {
            if (extension.atBuild()) {
                return "Das gibt es nur, wenn du als Art der Wache wählst: " + extension.name() + ".";
            }
            if (extension.controlCenter() && volunteer) {
                return extension.name() + ": Das geht nur in einer hauptamtlich besetzten Wache.";
            }
            if (extension.minBeds() > 0) {
                return extension.name() + " baust du später selbst.";
            }
            if (extension.perBuildings() > 0) {
                long finished = own.stream().filter(b -> !b.unfinished()).count() + 1;
                long used = own.stream().filter(b -> b.extensions().contains(extension.key()) || b.constructions().stream().anyMatch(c -> extension.key().equals(c.key()))).count();
                if (used >= finished / extension.perBuildings()) {
                    return extension.name() + ": Das geht nur in jedem " + extension.perBuildings() + ". Gebäude dieser Art.";
                }
            }
            if (position != null && extension.countsAs() != null) {
                BuildingType like = catalog.buildingTypes().stream().filter(t -> t.key().equals(extension.countsAs())).findFirst().orElse(null);
                if (like != null) {
                    try {
                        buildings.requireTerrain(like, extension.name(), position);
                    } catch (ApiException e) {
                        return e.getMessage();
                    }
                }
            }
            for (String key : extension.requires()) {
                Extension before = extension(key);
                String obstacle = before == null ? extension.name() + " gibt es hier nicht." : obstacle(before);
                if (obstacle != null) {
                    return obstacle;
                }
            }
            return null;
        }

        private Extension extension(String key) {
            return type.extensions().stream().filter(e -> e.key().equals(key)).findFirst().orElse(null);
        }

        private Stream<Extension> extensions() {
            return built.stream().map(this::extension);
        }

        private Draft result() {
            Map<String, Integer> counts = new LinkedHashMap<>();
            Stream.concat(vehicles.stream().sorted(Comparator.comparing(v -> !v.isBasic())).map(VehicleType::key), equipment.stream().map(EquipmentType::key))
                    .forEach(k -> counts.merge(k, 1, Integer::sum));
            List<Extension> works = extensions().filter(e -> !e.atBuild()).toList();
            Extension special = kind == null ? null : extension(kind);
            long goods = vehicles.stream().mapToLong(v -> prices.vehicle(v.cost())).sum() + equipment.stream().mapToLong(e -> prices.vehicle(e.cost())).sum();
            long cost = works.stream().mapToLong(e -> prices.building(e.cost())).sum();
            for (int i = 1; i <= level; i++) {
                cost += prices.building(type.capacity().levels().cost() * i);
            }
            Map<String, Integer> trainings = new TreeMap<>();
            Stream.concat(vehicles.stream().flatMap(v -> v.requiredTrainings().stream()), equipment.stream().flatMap(e -> e.requiredTrainings().stream()))
                    .forEach(n -> trainings.merge(n.key(), n.count(), Integer::sum));
            return new Draft(level, works.stream().map(Extension::key).toList(), counts.entrySet().stream().map(e -> new Item(e.getKey(), e.getValue())).toList(),
                    List.copyOf(dropped.values()), constructions.price(userId, type) + (special == null ? 0 : prices.building(special.cost())), cost, goods,
                    Math.round(time(Math.max(type.capacity().buildMinutes(), special == null ? 0 : special.minutes())) + duration(works)),
                    trainings.entrySet().stream().map(e -> new TrainingNeed(e.getKey(), e.getValue())).toList(), notice());
        }

        private String notice() {
            if (vehicles.isEmpty() || vehicles.stream().anyMatch(VehicleType::isBasic)) {
                return null;
            }
            return vehicles.stream().map(v -> garage.missingBasic(userId, v)).filter(Objects::nonNull).findFirst()
                    .map(name -> "Du hast noch kein Grundfahrzeug: " + name + ". Kaufe zuerst eines oder nimm es in die Liste auf, vorher kommen die übrigen Fahrzeuge nicht.").orElse(null);
        }

        /** Spielt den Ablauf durch: zwei Bauplätze, Stufen nacheinander, Voraussetzungen zuerst. */
        private double duration(Collection<Extension> works) {
            double[] free = new double[ConstructionService.PARALLEL];
            Map<String, Double> done = new HashMap<>();
            double end = 0;
            for (Extension e : works) {
                double ready = e.requires().stream().mapToDouble(k -> done.getOrDefault(k, 0.0)).max().orElse(0);
                double finished = book(free, ready, time(e.minutes()));
                done.put(e.key(), finished);
                end = Math.max(end, finished);
            }
            double last = 0;
            for (int i = 1; i <= level; i++) {
                last = book(free, last, time((long) type.capacity().levels().minutes() * i));
                end = Math.max(end, last);
            }
            return end;
        }

        private double book(double[] free, double ready, double minutes) {
            int slot = 0;
            for (int i = 1; i < free.length; i++) {
                if (free[i] < free[slot]) {
                    slot = i;
                }
            }
            free[slot] = Math.max(free[slot], ready) + minutes;
            return free[slot];
        }

        private double time(long minutes) {
            return Math.min(minutes * settings.getDouble("construction.timeFactor"), settings.getLong("construction.maxHours") * 60.0);
        }
    }

    private static List<Extension> byPrice(List<Extension> extensions) {
        return extensions.stream().sorted(Comparator.comparingLong(Extension::cost)).toList();
    }
}
