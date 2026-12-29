package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Plan;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.ConstructionService.Account;
import de.leitstellelive.buildings.ConstructionService.Demolition;
import de.leitstellelive.buildings.ConstructionService.Relocation;
import de.leitstellelive.buildings.ConstructionService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.routing.LatLon;
import java.util.function.BiConsumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Verbundsgebäude: Bau und Erweiterung aus der Verbundskasse. Nutzen dürfen sie alle Mitglieder. */
@Service
public class AllianceBuildingService {

    private final Memberships memberships;
    private final TreasuryService treasury;
    private final BuildingService buildings;
    private final ConstructionService constructions;
    private final Catalog catalog;
    private final Prices prices;
    private final GameSettings settings;
    private final TransactionTemplate tx;

    AllianceBuildingService(Memberships memberships, TreasuryService treasury, BuildingService buildings,
                            ConstructionService constructions, Catalog catalog, Prices prices, GameSettings settings, TransactionTemplate tx) {
        this.memberships = memberships;
        this.treasury = treasury;
        this.buildings = buildings;
        this.constructions = constructions;
        this.catalog = catalog;
        this.prices = prices;
        this.settings = settings;
        this.tx = tx;
    }

    public Building build(long userId, String typeKey, String name, LatLon position) {
        if (!settings.getBoolean("feature.allianceBuildings")) {
            throw ApiException.forbidden("Verbundsgebäude sind zurzeit abgeschaltet.");
        }
        // Das Recht zuerst, denn der Bauplatz fragt den Routing-Dienst.
        Membership asking = memberships.require(userId);
        catalog.buildingTypes().stream().filter(t -> t.key().equals(typeKey)).findFirst().ifPresent(t -> Memberships.check(asking, right(t)));
        Plan plan = buildings.plan(typeKey, position, true);
        return tx.execute(status -> {
            Membership member = memberships.holdWith(userId, right(plan.type()));
            long id = buildings.insert(plan, name, null, member.allianceId());
            Building building = buildings.find(id).orElseThrow();
            buildings.changed(building);
            treasury.book(member.allianceId(), userId, -prices.building(plan.type().cost()), "Bau: " + building.name(), id);
            constructions.begin(building);
            return buildings.find(id).orElseThrow();
        });
    }

    public Building extend(long userId, long buildingId, String key) {
        return change(userId, buildingId, (building, account) -> constructions.extend(building, key, account));
    }

    public Building raise(long userId, long buildingId) {
        return change(userId, buildingId, constructions::raise);
    }

    public Building skip(long userId, long buildingId, long constructionId) {
        return change(userId, buildingId,
                (building, account) -> constructions.skip(building, constructionId, false, account));
    }

    public Demolition demolition(long userId, long buildingId) {
        return tx.execute(status -> constructions.demolition(locked(memberships.hold(userId)
                .orElseThrow(Memberships::noAlliance), buildingId)));
    }

    public void demolish(long userId, long buildingId, long acceptedFee) {
        change(userId, buildingId, (building, account) -> constructions.demolish(building, acceptedFee, account));
    }

    public Relocation relocation(long userId, long buildingId) {
        return tx.execute(status -> constructions.relocation(locked(memberships.hold(userId)
                .orElseThrow(Memberships::noAlliance), buildingId)));
    }

    public Building relocate(long userId, long buildingId, LatLon position, long acceptedFee) {
        // Der Bauplatz wird vor der Transaktion geprüft, denn das fragt den Routing-Dienst.
        Building before = tx.execute(status -> {
            Membership member = memberships.hold(userId).orElseThrow(Memberships::noAlliance);
            Building building = locked(member, buildingId);
            Memberships.check(member, right(catalog.buildingType(building.typeId())));
            return building;
        });
        Plan plan = buildings.planMove(before, position);
        return change(userId, buildingId, (building, account) -> constructions.relocate(building, plan, acceptedFee, account));
    }

    public Building rename(long userId, long buildingId, String name) {
        return change(userId, buildingId, (building, account) -> buildings.rename(building, name));
    }

    private Building change(long userId, long buildingId, BiConsumer<Building, Account> action) {
        return tx.execute(status -> {
            Membership member = memberships.hold(userId).orElseThrow(Memberships::noAlliance);
            Building building = locked(member, buildingId);
            Memberships.check(member, right(catalog.buildingType(building.typeId())));
            buildings.changed(building);
            action.accept(building, (amount, reason, refType, id) ->
                    treasury.book(member.allianceId(), userId, amount, reason, id));
            return buildings.find(buildingId).orElse(null);
        });
    }

    private Building locked(Membership member, long buildingId) {
        return buildings.lock(buildingId).filter(b -> Long.valueOf(member.allianceId()).equals(b.allianceId()))
                .orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
    }

    private static Right right(Catalog.BuildingType type) {
        return type.capacity().classrooms() > 0 ? Right.SCHOOLS : Right.FINANCE;
    }
}
