package de.leitstellelive.geo;

import de.leitstellelive.routing.LatLon;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Orte und Adressen aus dem OSM-Import. */
@Service
public class PlaceService {

    public record Place(String name, String kind, String postcode, double lat, double lon) {
    }

    public record Address(String street, String houseNumber, String postcode, String city, LatLon position) {
    }

    /** Ufer, Berg oder Küste. {@code name} kann leer sein. */
    public record Terrain(String name, LatLon position) {
    }

    private static final String POINT = "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography";

    private final JdbcClient db;

    public PlaceService(JdbcClient db) {
        this.db = db;
    }

    /** Autovervollständigung: Orte, deren Name mit der Eingabe beginnt, große Orte zuerst. */
    public List<Place> search(String query) {
        String prefix = query.trim().toLowerCase(java.util.Locale.GERMAN)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        if (prefix.length() < 2) {
            return List.of();
        }
        return db.sql("""
                        SELECT name, kind, postcode, ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon
                        FROM places WHERE lower(name) LIKE :prefix
                        ORDER BY population DESC,
                                 array_position(ARRAY['city','town','village','borough','suburb'], kind) NULLS LAST,
                                 length(name)
                        LIMIT 8""")
                .param("prefix", prefix + "%")
                .query((rs, i) -> new Place(rs.getString(1), rs.getString(2), rs.getString(3), rs.getDouble(4),
                        rs.getDouble(5))).list();
    }

    /** Name des nächstgelegenen Ortes (Stadt, Gemeinde oder Dorf). */
    public Optional<String> nearestPlace(LatLon p) {
        return db.sql("SELECT name FROM places WHERE kind IN ('city', 'town', 'village') "
                        + "AND ST_DWithin(geom, " + POINT + ", 20000) ORDER BY geom <-> " + POINT + " LIMIT 1")
                .param("lat", p.lat()).param("lon", p.lon()).query(String.class).optional();
    }

    /** So nah muss Gelände an einer Wache liegen, die es braucht. */
    public static final int TERRAIN_DISTANCE = 10_000;
    /** Spezialrettung deckt ein größeres Gebiet ab als eine Feuerwache. */
    private static final double TERRAIN_RADIUS_FACTOR = 2.5;

    /** Umkreis für Einsätze im Gelände, wenn der übliche Einsatzradius `radiusMeters` ist. */
    public static double terrainReach(double radiusMeters) {
        return Math.max(radiusMeters * TERRAIN_RADIUS_FACTOR, TERRAIN_DISTANCE);
    }

    /** Zufällige Stellen eines Geländes im Umkreis. */
    public List<Terrain> terrainNear(String kind, LatLon p, double radiusMeters, int limit) {
        return db.sql("SELECT name, ST_Y(geom::geometry), ST_X(geom::geometry) FROM terrain WHERE kind = :kind "
                        + "AND ST_DWithin(geom, " + POINT + ", :radius) ORDER BY random() LIMIT :limit")
                .param("kind", kind).param("lat", p.lat()).param("lon", p.lon()).param("radius", radiusMeters)
                .param("limit", limit).query((rs, i) -> new Terrain(rs.getString(1),
                        new LatLon(rs.getDouble(2), rs.getDouble(3)))).list();
    }

    /** Nach einem Update fehlen die Geländedaten, bis der Installer die Ortsdaten neu eingelesen hat. */
    public boolean hasTerrain() {
        return db.sql("SELECT EXISTS (SELECT 1 FROM terrain)").query(Boolean.class).single();
    }

    /** Eine zufällige der nächstgelegenen echten Adressen im Umkreis. */
    public Optional<Address> addressNear(LatLon p, double radiusMeters) {
        return db.sql("""
                        SELECT * FROM (
                            SELECT street, house_number, postcode, city,
                                   ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon
                            FROM addresses WHERE ST_DWithin(geom, %1$s, :radius)
                            ORDER BY geom <-> %1$s LIMIT 5) nearest
                        ORDER BY random() LIMIT 1""".formatted(POINT))
                .param("lat", p.lat()).param("lon", p.lon()).param("radius", radiusMeters)
                .query((rs, i) -> new Address(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        new LatLon(rs.getDouble(5), rs.getDouble(6)))).optional();
    }
}
