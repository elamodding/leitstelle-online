package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Plan;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.routing.LatLon;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Verbundsgebäude: Bau und Erweiterung aus der Verbundskasse. Nutzen dürfen sie alle Mitglieder. */
@Service
public class AllianceBuildingService {

    private final Memberships memberships;
    private final TreasuryService treasury;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final Prices prices;
    private final GameSettings settings;
    private final TransactionTemplate tx;

    AllianceBuildingService(Memberships memberships, TreasuryService treasury, BuildingService buildings,
                            Catalog catalog, Prices prices, GameSettings settings, TransactionTemplate tx) {
        this.memberships = memberships;
        this.treasury = treasury;
        this.buildings = buildings;
        this.catalog = catalog;
        this.prices = prices;
        this.settings = settings;
        this.tx = tx;
    }

    public Building build(long userId, String typeKey, String name, LatLon position) {
        if (!settings.getBoolean("feature.allianceBuildings")) {
            throw ApiException.forbidden("Verbundsgebäude sind zurzeit abgeschaltet.");
        }
        memberships.require(userId);
        Plan plan = buildings.plan(typeKey, position, true);
        return tx.execute(status -> {
            Membership member = memberships.holdWith(userId, right(plan.type()));
            long id = buildings.insert(plan, name, null, member.allianceId());
            Building building = buildings.find(id).orElseThrow();
            buildings.changed(building);
            treasury.book(member.allianceId(), userId, -prices.building(plan.type().cost()), "Bau: " + building.name());
            return building;
        });
    }

    public Building extend(long userId, long buildingId, String key) {
        return tx.execute(status -> {
            Membership member = memberships.hold(userId).orElseThrow(Memberships::noAlliance);
            Building building = buildings.lock(buildingId)
                    .filter(b -> Long.valueOf(member.allianceId()).equals(b.allianceId()))
                    .orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
            Memberships.check(member, right(catalog.buildingType(building.typeId())));
            Extension extension = buildings.addExtension(building, key);
            buildings.changed(building);
            treasury.book(member.allianceId(), userId, -prices.building(extension.cost()),
                    "Erweiterung: " + extension.name() + ", " + building.name());
            return buildings.find(buildingId).orElseThrow();
        });
    }

    private static Right right(Catalog.BuildingType type) {
        return type.capacity().classrooms() > 0 ? Right.SCHOOLS : Right.FINANCE;
    }
}
