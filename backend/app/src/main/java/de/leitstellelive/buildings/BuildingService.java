package de.leitstellelive.buildings;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingBuilt;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.Json;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.geo.GermanyArea;
import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class BuildingService {

    /**
     * @param slots    Stellplätze für Fahrzeuge, Erweiterungen eingerechnet (wie auch beds, cells, departments)
     * @param occupied belegte Betten oder Zellen, bereits angemeldete Transporte eingerechnet
     * @param courses  laufende Lehrgänge einer Schule
     */
    public record Building(long id, long userId, long typeId, String name, String place, double lat, double lon,
                           int level, int slots, List<String> extensions, int beds, int cells,
                           List<String> departments, int occupied, int personnel, int personnelCapacity, int classrooms,
                           int seats, List<Course> courses) {
        public LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    public record Course(long id, String training, int participants, Instant endsAt) {
    }

    /** Weiter darf eine Wache nicht von der nächsten Straße entfernt sein. */
    private static final double MAX_ROAD_DISTANCE = 300;
    private static final String SELECT = """
            SELECT b.id, b.user_id, b.type_id, b.name, b.place, ST_Y(b.geom::geometry) AS lat,
                   ST_X(b.geom::geometry) AS lon, b.level, b.extensions_json,
                   (SELECT count(*) FROM mission_persons p WHERE p.building_id = b.id
                    AND p.state IN ('TRANSPORT', 'HANDOVER', 'ADMITTED')) AS occupied,
                   (SELECT count(*) FROM personnel p WHERE p.building_id = b.id) AS personnel,
                   (SELECT coalesce(jsonb_agg(jsonb_build_object('id', c.id, 'training', t.key, 'endsAt', c.ends_at,
                        'participants', (SELECT count(*) FROM personnel p WHERE p.course_id = c.id))
                        ORDER BY c.ends_at, c.id), '[]')
                    FROM courses c JOIN trainings t ON t.id = c.training_id WHERE c.building_id = b.id) AS courses
            FROM buildings b
            """;

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };

    private static final TypeReference<List<Course>> COURSES = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Catalog catalog;
    private final Json json;
    private final GermanyArea germany;
    private final PlaceService places;
    private final RoutingClient routing;
    private final EconomyService economy;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public BuildingService(JdbcClient db, Catalog catalog, Json json, GermanyArea germany, PlaceService places,
                           RoutingClient routing, EconomyService economy, ApplicationEventPublisher events,
                           TransactionTemplate tx) {
        this.db = db;
        this.catalog = catalog;
        this.json = json;
        this.germany = germany;
        this.places = places;
        this.routing = routing;
        this.economy = economy;
        this.events = events;
        this.tx = tx;
    }

    public Building build(long userId, String typeKey, String name, LatLon position) {
        Catalog.BuildingType type = catalog.buildingTypes().stream().filter(t -> t.key().equals(typeKey)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Unbekannter Gebäudetyp."));
        if (!germany.contains(position)) {
            throw ApiException.badRequest("Gebäude können nur innerhalb Deutschlands gebaut werden.");
        }
        var road = routing.snap(position);
        if (road.isEmpty() || road.get().distance() > MAX_ROAD_DISTANCE) {
            throw ApiException.badRequest("Hier gibt es keine befahrbare Straße in der Nähe.");
        }
        String place = places.nearestPlace(position).orElse("");
        return tx.execute(status -> {
            long id = db.sql("""
                            INSERT INTO buildings (user_id, type_id, name, place, geom)
                            VALUES (:user, :type, :name, :place,
                                    ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography) RETURNING id""")
                    .param("user", userId).param("type", type.id()).param("name", name.trim()).param("place", place)
                    .param("lat", position.lat()).param("lon", position.lon()).query(Long.class).single();
            economy.book(userId, -type.cost(), "Bau: " + name.trim(), "building", id);
            events.publishEvent(new BuildingBuilt(userId, id));
            requireFirstVehicleAffordable(userId);
            events.publishEvent(new BuildingChanged(userId, id));
            return find(id).orElseThrow();
        });
    }

    /** Kauft eine Erweiterung, z. B. eine Fachabteilung oder zusätzliche Betten. */
    public Building extend(long userId, long buildingId, String key) {
        return tx.execute(status -> {
            Building building = lock(buildingId).filter(b -> b.userId() == userId)
                    .orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
            Catalog.Extension extension = catalog.buildingType(building.typeId()).extensions().stream()
                    .filter(e -> e.key().equals(key)).findFirst()
                    .orElseThrow(() -> ApiException.badRequest("Diese Erweiterung gibt es hier nicht."));
            if (building.extensions().contains(key)) {
                throw ApiException.conflict("Diese Erweiterung ist bereits gebaut.");
            }
            db.sql("UPDATE buildings SET extensions_json = extensions_json || to_jsonb(:key::text) WHERE id = :id")
                    .param("key", key).param("id", buildingId).update();
            economy.book(userId, -extension.cost(), "Erweiterung: " + extension.name() + ", " + building.name(),
                    "building", buildingId);
            requireFirstVehicleAffordable(userId);
            events.publishEvent(new BuildingChanged(userId, buildingId));
            return find(buildingId).orElseThrow();
        });
    }

    /**
     * Ohne Fahrzeug gibt es keine Einnahmen, und verkaufen lässt sich nichts. Bis zum ersten Grundfahrzeug muss
     * deshalb nach jeder Ausgabe eine Wache dafür stehen und das Geld dafür übrig sein. Aufruf nach der Buchung, die
     * das Konto bis zum Ende der Transaktion sperrt.
     */
    public void requireFirstVehicleAffordable(long userId) {
        List<Long> fleet = db.sql("SELECT DISTINCT type_id FROM vehicles WHERE user_id = :user").param("user", userId)
                .query(Long.class).list();
        if (fleet.stream().anyMatch(type -> catalog.vehicleType(type).isBasic())) {
            return;
        }
        long credits = db.sql("SELECT credits FROM users WHERE id = :user").param("user", userId)
                .query(Long.class).single();
        List<String> stations = ofUser(userId).stream().filter(b -> b.slots() > 0)
                .map(b -> catalog.buildingType(b.typeId()).key()).toList();
        if (catalog.vehicleTypes().stream().noneMatch(v -> v.isBasic() && v.cost() <= credits
                && v.allowedBuildings().stream().anyMatch(stations::contains))) {
            throw ApiException.conflict("Dann könntest du dir kein erstes Fahrzeug mehr leisten. Baue zuerst eine "
                    + "Feuerwache, eine Rettungswache oder ein Polizeirevier und kaufe dort ein Fahrzeug.");
        }
    }

    /** Sperrt die Gebäudezeile bis zum Ende der Transaktion und liest danach den aktuellen Stand. */
    public Optional<Building> lock(long id) {
        db.sql("SELECT id FROM buildings WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
        return find(id);
    }

    public Optional<Building> find(long id) {
        return db.sql(SELECT + "WHERE b.id = :id").param("id", id).query(this::map).optional();
    }

    public List<Building> ofUser(long userId) {
        return db.sql(SELECT + "WHERE b.user_id = :user ORDER BY b.id").param("user", userId)
                .query(this::map).list();
    }

    private Building map(ResultSet rs, int row) throws SQLException {
        Catalog.BuildingType type = catalog.buildingType(rs.getLong("type_id"));
        int level = rs.getInt("level");
        List<String> keys = json.read(rs.getString("extensions_json"), STRINGS);
        var built = type.extensions().stream().filter(e -> keys.contains(e.key())).toList();
        return new Building(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4), rs.getString(5),
                rs.getDouble(6), rs.getDouble(7), level,
                type.baseSlots() * level + built.stream().mapToInt(Catalog.Extension::slots).sum(), keys,
                type.capacity().beds() * level + built.stream().mapToInt(Catalog.Extension::beds).sum(),
                type.capacity().cells() * level + built.stream().mapToInt(Catalog.Extension::cells).sum(),
                Stream.concat(type.capacity().departments().stream(),
                        built.stream().flatMap(e -> e.departments().stream())).distinct().toList(),
                rs.getInt("occupied"), rs.getInt("personnel"),
                type.capacity().personnel() * level + built.stream().mapToInt(Catalog.Extension::personnel).sum(),
                type.capacity().classrooms() * level + built.stream().mapToInt(Catalog.Extension::classrooms).sum(),
                type.capacity().seats(), json.read(rs.getString("courses"), COURSES));
    }
}
