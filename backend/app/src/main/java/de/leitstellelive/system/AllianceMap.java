package de.leitstellelive.system;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService.MemberBuilding;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.EquipmentKind;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.FittedRoutes;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository.Way;
import de.leitstellelive.vehicles.VehicleRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Was ein Spieler von den Gebäuden und Fahrzeugen der anderen Mitglieder seines Verbunds sieht. */
@Component
public class AllianceMap {

    /** @param vehicles unterwegs oder in einem Einsatz des Verbunds, außerhalb davon nur mit dem, was die Karte zeigt */
    public record View(List<MemberBuilding> buildings, List<Vehicle> vehicles) {
    }

    private static final int MAX_WAYS = 25;

    private record Slim(long version, Route route) {
    }

    /** So viele Strecken zu höchstens 500 Punkten bleiben im Speicher, bei 32 Kilobyte je Strecke zusammen höchstens ein Achtel davon. */
    private static final int KEPT_ROUTES = (int) Math.max(1500, Runtime.getRuntime().maxMemory() / 8 / 32_768);

    private final Map<Long, Slim> routes = Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Slim> eldest) {
            return size() > KEPT_ROUTES;
        }
    });

    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final Memberships memberships;
    private final GameSettings settings;
    private final Catalog catalog;
    private final FittedRoutes fitted;

    AllianceMap(BuildingService buildings, VehicleRepository vehicles, Memberships memberships, GameSettings settings,
                Catalog catalog, FittedRoutes fitted) {
        this.fitted = fitted;
        this.catalog = catalog;
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.memberships = memberships;
        this.settings = settings;
    }

    public View of(long userId) {
        Set<Long> globals = vehicles.openGlobals();
        List<Vehicle> shared = withRoutes(vehicles.ofComrades(userId)).stream()
                .map(v -> globals.contains(v.missionId()) ? forEveryone(v) : v.shared()).toList();
        if (!active()) {
            return new View(List.of(), fitting(shared));
        }
        return new View(buildings.ofComrades(userId), fitting(Stream.concat(shared.stream(),
                withRoutes(vehicles.movingOfComrades(userId)).stream().map(this::onMap)).collect(Collectors.toMap(Vehicle::id, v -> v, (a, b) -> a))
                .values()));
    }

    /** Sind sehr viele Fahrzeuge zu sehen, bekommt jedes eine einfachere Strecke. */
    private List<Vehicle> fitting(Collection<Vehicle> all) {
        int points = FittedRoutes.pointsEach((int) all.stream().filter(v -> v.route() != null).count());
        return all.stream().map(v -> fitted.fit(v, points)).toList();
    }

    /**
     * Dasselbe Fahrzeug mit der Strecke für die Karten der anderen. Sie zu vereinfachen kostet Rechenzeit und hängt nur an der Version
     * des Fahrzeugs, deshalb wird sie einmal berechnet und nicht für jeden Zuschauer neu.
     */
    public Vehicle slim(Vehicle vehicle) {
        Slim known = routes.get(vehicle.id());
        if (known == null || known.version != vehicle.version()) {
            known = new Slim(vehicle.version(), vehicle.shared().route());
            routes.put(vehicle.id(), known);
        }
        return vehicle.withRoute(known.route);
    }

    /**
     * Ergänzt die Strecken. Gelesen werden nur die, die noch nicht bekannt sind. Wer inzwischen nicht mehr beim selben Einsatz ist,
     * fehlt: Ob ein Spieler ihn sehen darf, wurde am alten Stand geprüft, und die Änderung kommt ohnehin als Meldung.
     */
    private List<Vehicle> withRoutes(List<Vehicle> brief) {
        Map<Long, Vehicle> result = new LinkedHashMap<>();
        List<Long> unknown = new ArrayList<>();
        for (Vehicle vehicle : brief) {
            Slim known = routes.get(vehicle.id());
            boolean fits = known != null && known.version == vehicle.version();
            result.put(vehicle.id(), fits ? vehicle.withRoute(known.route) : vehicle);
            if (!fits) {
                unknown.add(vehicle.id());
            }
        }
        if (!unknown.isEmpty()) {
            Map<Long, Vehicle> now = new HashMap<>();
            for (int i = 0; i < unknown.size(); i += VehicleRepository.READ_AT_ONCE) {
                vehicles.findAll(unknown.subList(i, Math.min(unknown.size(), i + VehicleRepository.READ_AT_ONCE))).forEach(v -> now.put(v.id(), slim(v)));
            }
            unknown.forEach(id -> result.computeIfPresent(id, (k, old) -> {
                Vehicle vehicle = now.get(id);
                return vehicle == null || !Objects.equals(vehicle.missionId(), old.missionId()) ? null : vehicle;
            }));
        }
        return List.copyOf(result.values());
    }

    /** Genaue Strecken für alles, was im Bild ist. Der Spielstand selbst enthält bei vielen Fahrzeugen nur grobe. */
    public List<Way> ways(long userId, List<Long> ids) {
        return vehicles.ways(userId, atMost(ids), active());
    }

    /** So viele gibt es mit einer Anfrage, jede Strecke hat bis zu 2.000 Stützpunkte. */
    public static List<Long> atMost(List<Long> ids) {
        if (ids.size() > MAX_WAYS) {
            throw ApiException.badRequest("Höchstens " + MAX_WAYS + " Fahrzeuge auf einmal.");
        }
        return ids;
    }

    /** Von der Ausrüstung sind nur Anhänger auf der Karte zu sehen. */
    public Vehicle onMap(Vehicle vehicle) {
        return vehicle.forMembers(this::isTrailer);
    }

    /** Fahrzeug an einer globalen Lage, wie es alle Spieler sehen. */
    public Vehicle forEveryone(Vehicle vehicle) {
        return vehicle.forEveryone(this::isTrailer);
    }

    private boolean isTrailer(long type) {
        return catalog.equipmentType(type).kind() == EquipmentKind.TRAILER;
    }

    /** Die anderen Mitglieder, die Gebäude und Fahrzeuge dieses Spielers sehen. Leer, wenn die Funktion aus ist. */
    public List<Long> watchers(long userId) {
        return !active() ? List.of() : memberships.of(userId).map(m -> memberships.memberIds(m.allianceId()).stream()
                .filter(id -> id != userId).toList()).orElse(List.of());
    }

    private boolean active() {
        return settings.getBoolean("feature.allianceMap");
    }
}
