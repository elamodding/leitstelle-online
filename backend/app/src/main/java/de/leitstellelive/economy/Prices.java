package de.leitstellelive.economy;

import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.events.EventService;
import org.springframework.stereotype.Component;

/** Kaufpreise: Katalogpreis mal Faktor aus den Einstellungen, abzüglich des Rabatts laufender Events. */
@Component
public class Prices {

    private final GameSettings settings;
    private final EventService events;

    Prices(GameSettings settings, EventService events) {
        this.settings = settings;
        this.events = events;
    }

    public double buildingFactor() {
        return settings.getDouble("economy.buildingCostFactor") * events.discountFactor();
    }

    public double vehicleFactor() {
        return settings.getDouble("economy.vehicleCostFactor") * events.discountFactor();
    }

    /** Gebäude eines Verbunds und Erweiterungen. */
    public long building(long cost) {
        return Math.round(cost * buildingFactor());
    }

    /** @param stations vorhandene eigene Wachen, die ersten können kostenlos sein */
    public long building(BuildingType type, int stations) {
        return type.baseSlots() > 0 && stations < settings.getLong("game.freeStations") ? 0 : building(type.cost());
    }

    /** Preis des allerersten Gebäudes eines Spielers. Teure Wachen können dafür günstiger sein, damit das Startkapital reicht. */
    public long firstBuilding(BuildingType type) {
        long normal = building(type, 0);
        Long cost = type.capacity().firstCost();
        return cost == null ? normal : Math.min(normal, building(cost));
    }

    public long vehicle(long cost) {
        return Math.round(cost * vehicleFactor());
    }
}
