package de.leitstellelive.buildings;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Construction;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Baut Erweiterungen zurück und bricht laufende ab. Das geht nur, wenn nichts mehr daran hängt. */
@Service
public class DismantleService {

    /** @param running die Erweiterung ist noch im Bau, dann gibt es alles zurück */
    public record Removal(long refund, boolean running) {
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final EconomyService economy;
    private final Prices prices;
    private final GameSettings settings;

    DismantleService(JdbcClient db, BuildingService buildings, Catalog catalog, EconomyService economy, Prices prices, GameSettings settings) {
        this.db = db;
        this.buildings = buildings;
        this.catalog = catalog;
        this.economy = economy;
        this.prices = prices;
        this.settings = settings;
    }

    public Removal removal(long userId, long buildingId, String key) {
        return removal(buildings.find(buildingId).filter(b -> b.userId() == userId).orElseThrow(DismantleService::unknown), key);
    }

    private Removal removal(Building building, String key) {
        Extension extension = extension(building, key);
        boolean running = running(building, key) != null;
        if (!running && !building.extensions().contains(key)) {
            throw ApiException.conflict("Diese Erweiterung ist hier nicht gebaut.");
        }
        // Es zählt der letzte Bau und was dafür wirklich bezahlt wurde. Eine geschenkte Erweiterung bringt nichts.
        long paid = db.sql("SELECT -amount FROM transactions WHERE user_id = :user AND ref_type = 'building' AND ref_id = :id AND amount < 0 "
                        + "AND starts_with(reason, :reason) ORDER BY id DESC LIMIT 1").param("user", building.userId()).param("id", building.id())
                .param("reason", "Erweiterung: " + extension.name() + ", ").query(Long.class).optional().orElse(0L);
        return new Removal(running ? paid : Math.min(paid, prices.building(extension.cost())) * settings.getLong("demolition.extensionPercent") / 100, running);
    }

    /** @param expected Erstattung, die der Spieler gesehen und bestätigt hat */
    @Transactional
    public Building remove(long userId, long buildingId, String key, long expected) {
        // Der Rückbau einer Leitstelle ändert auch die Wachen, die zu ihr gehören. Wie überall aufsteigend sperren.
        db.sql("SELECT id FROM buildings WHERE id = :id OR center_id = :id AND user_id = :user ORDER BY id FOR UPDATE").param("id", buildingId).param("user", userId)
                .query(Long.class).list();
        Building before = buildings.lock(buildingId).filter(b -> b.userId() == userId).orElseThrow(DismantleService::unknown);
        // Vor der Buchung, damit der Generator-Job wie im Einsatzablauf vor dem Konto gesperrt wird.
        buildings.changed(before);
        Extension extension = extension(before, key);
        Removal removal = removal(before, key);
        if (removal.refund != expected) {
            throw ApiException.conflict("Die Erstattung hat sich geändert. Bitte sieh sie dir noch einmal an.");
        }
        Construction running = running(before, key);
        if (running != null) {
            db.sql("DELETE FROM constructions WHERE id = :id").param("id", running.id()).update();
        } else {
            if (extension.atBuild()) {
                throw ApiException.conflict(extension.name() + ": Das gehört fest zu dieser Wache und lässt sich nicht zurückbauen.");
            }
            requireUnneeded(before, extension);
            db.sql("UPDATE buildings SET extensions_json = extensions_json - :key, specialization = nullif(specialization, :key) WHERE id = :id")
                    .param("key", key).param("id", buildingId).update();
            requireFits(before, buildings.find(buildingId).orElseThrow(), extension);
            if (extension.controlCenter()) {
                db.sql("UPDATE buildings SET center_id = NULL WHERE center_id = :id").param("id", buildingId).update();
            }
        }
        if (removal.refund > 0) {
            // Unter derselben Art wie der Bau: Sonst zahlte ein späterer Abriss in der Erstattungsfrist alles noch einmal aus.
            economy.book(userId, removal.refund, (running != null ? "Bau abgebrochen: " : "Rückbau: ") + extension.name() + ", " + before.name(), "building", buildingId);
        }
        return buildings.find(buildingId).orElseThrow();
    }

    /** Nichts darf ohne diese Erweiterung seine Voraussetzung verlieren. */
    private void requireUnneeded(Building building, Extension extension) {
        BuildingType type = catalog.buildingType(building.typeId());
        List<String> dependent = type.extensions().stream().filter(e -> e.requires().contains(extension.key())
                && (building.extensions().contains(e.key()) || running(building, e.key()) != null)).map(Extension::name).toList();
        if (!dependent.isEmpty()) {
            throw ApiException.conflict("Darauf bauen noch andere auf: " + String.join(", ", dependent) + ". Baue sie zuerst zurück.");
        }
        List<String> left = new ArrayList<>(building.extensions());
        left.remove(extension.key());
        Stream<String> vehicles = db.sql("SELECT t.key FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id WHERE v.building_id = :id").param("id", building.id())
                .query(String.class).list().stream();
        Stream<String> equipment = building.equipment().stream().map(e -> catalog.equipmentType(e.typeId()).key());
        String orphans = Stream.concat(vehicles, equipment).distinct().filter(k -> type.offers(k, building.extensions()) && !type.offers(k, left)).map(this::shortName)
                .sorted().collect(Collectors.joining(", "));
        if (!orphans.isEmpty()) {
            throw ApiException.conflict("Diese Fahrzeuge und Geräte brauchen die Erweiterung: " + orphans + ". Verkaufe oder verlege sie zuerst.");
        }
        int places = type.extensions().stream().filter(e -> left.contains(e.key())).mapToInt(Extension::refitPlaces).sum();
        if (extension.refitPlaces() > 0 && db.sql("SELECT count(*) FROM refits WHERE building_id = :id").param("id", building.id()).query(Integer.class).single() > places) {
            throw ApiException.conflict("In der Werkstatt wird gerade ein Fahrzeug umgerüstet. Warte, bis es fertig ist, oder brich die Umrüstung ab.");
        }
        if (!building.courses().isEmpty() && (extension.classrooms() > 0 || extension.teaches() != null)) {
            throw ApiException.conflict("Hier läuft noch ein Lehrgang. Warte, bis er vorbei ist.");
        }
    }

    private void requireFits(Building before, Building after, Extension extension) {
        if (extension.controlCenter() && before.control() != null && !before.control().dispatchers().isEmpty()) {
            throw ApiException.conflict("In dieser Leitstelle arbeiten noch Disponenten. Entlasse sie zuerst.");
        }
        if (buildings.lacksDesks(before, after)) {
            throw ApiException.conflict("Danach hätten nicht mehr alle Disponenten einen Arbeitsplatz. Entlasse zuerst welche.");
        }
        if (!buildings.hasRoom(after) && buildings.hasRoom(before)) {
            throw ApiException.conflict("Danach hätten nicht mehr alle Fahrzeuge, Anhänger und Abrollbehälter einen Stellplatz.");
        }
        if (!buildings.hasStorage(after) && buildings.hasStorage(before)) {
            throw ApiException.conflict("Danach hätten nicht mehr alle Rollcontainer einen Lagerplatz.");
        }
        if (after.personnelCapacity() < before.personnelCapacity() && after.personnel() > after.personnelCapacity()) {
            throw ApiException.conflict("Danach wären es " + (after.personnel() - after.personnelCapacity()) + " Personen zu viel für dieses Gebäude. Entlasse vorher welche.");
        }
        if ((extension.beds() > 0 || extension.cells() > 0 || !extension.departments().isEmpty()) && after.occupied() > 0) {
            throw ApiException.conflict("Hier sind noch Betten oder Zellen belegt. Warte, bis alle entlassen sind.");
        }
        if (after.sharedRooms() > after.classrooms()) {
            throw ApiException.conflict("Hier sind noch Lehrsäle für den Verbund freigegeben. Nimm die Freigabe zuerst zurück.");
        }
    }

    private String shortName(String key) {
        return catalog.vehicleTypes().stream().filter(t -> t.key().equals(key)).map(Catalog.VehicleType::shortName).findFirst()
                .orElseGet(() -> catalog.equipmentTypes().stream().filter(t -> t.key().equals(key)).map(Catalog.EquipmentType::shortName).findFirst().orElse(key));
    }

    private Extension extension(Building building, String key) {
        return catalog.buildingType(building.typeId()).extensions().stream().filter(e -> e.key().equals(key)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Diese Erweiterung gibt es hier nicht."));
    }

    private static Construction running(Building building, String key) {
        return building.constructions().stream().filter(c -> key.equals(c.key())).findFirst().orElse(null);
    }

    private static ApiException unknown() {
        return ApiException.notFound("Gebäude nicht gefunden.");
    }
}
