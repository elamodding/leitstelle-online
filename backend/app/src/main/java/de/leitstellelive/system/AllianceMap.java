package de.leitstellelive.system;

import java.util.Set;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService.MemberBuilding;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.EquipmentKind;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Was ein Spieler von den Gebäuden und Fahrzeugen der anderen Mitglieder seines Verbunds sieht. */
@Component
public class AllianceMap {

    /** @param vehicles unterwegs oder in einem Einsatz des Verbunds, außerhalb davon nur mit dem, was die Karte zeigt */
    public record View(List<MemberBuilding> buildings, List<Vehicle> vehicles) {
    }

    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final Memberships memberships;
    private final GameSettings settings;
    private final Catalog catalog;

    AllianceMap(BuildingService buildings, VehicleRepository vehicles, Memberships memberships, GameSettings settings,
                Catalog catalog) {
        this.catalog = catalog;
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.memberships = memberships;
        this.settings = settings;
    }

    public View of(long userId) {
        Set<Long> globals = vehicles.openGlobals();
        List<Vehicle> shared = vehicles.ofComrades(userId).stream()
                .map(v -> globals.contains(v.missionId()) ? forEveryone(v) : v.shared()).toList();
        if (!active()) {
            return new View(List.of(), shared);
        }
        return new View(buildings.ofComrades(userId), Stream.concat(shared.stream(),
                vehicles.movingOfComrades(userId).stream().map(this::onMap)).collect(Collectors.toMap(Vehicle::id, v -> v, (a, b) -> a))
                .values().stream().toList());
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
