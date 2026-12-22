package de.leitstellelive.buildings;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.geo.GermanyArea;
import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class BuildingService {

    public record Building(long id, long userId, long typeId, String name, String place, double lat, double lon,
                           int level, int slots) {
        public LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    /** Weiter darf eine Wache nicht von der nächsten Straße entfernt sein. */
    private static final double MAX_ROAD_DISTANCE = 300;
    private static final String SELECT = """
            SELECT b.id, b.user_id, b.type_id, b.name, b.place, ST_Y(b.geom::geometry) AS lat,
                   ST_X(b.geom::geometry) AS lon, b.level, t.base_slots * b.level AS slots
            FROM buildings b JOIN building_types t ON t.id = b.type_id
            """;

    private final JdbcClient db;
    private final Catalog catalog;
    private final GermanyArea germany;
    private final PlaceService places;
    private final RoutingClient routing;
    private final EconomyService economy;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public BuildingService(JdbcClient db, Catalog catalog, GermanyArea germany, PlaceService places,
                           RoutingClient routing, EconomyService economy, ApplicationEventPublisher events,
                           TransactionTemplate tx) {
        this.db = db;
        this.catalog = catalog;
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
            events.publishEvent(new BuildingChanged(userId, id));
            return find(id).orElseThrow();
        });
    }

    public Optional<Building> find(long id) {
        return db.sql(SELECT + "WHERE b.id = :id").param("id", id).query(BuildingService::map).optional();
    }

    public List<Building> ofUser(long userId) {
        return db.sql(SELECT + "WHERE b.user_id = :user ORDER BY b.id").param("user", userId)
                .query(BuildingService::map).list();
    }

    private static Building map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Building(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getString(4), rs.getString(5),
                rs.getDouble(6), rs.getDouble(7), rs.getInt(8), rs.getInt(9));
    }
}
