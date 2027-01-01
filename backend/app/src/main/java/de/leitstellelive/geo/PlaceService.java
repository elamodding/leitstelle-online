package de.leitstellelive.geo;

import de.leitstellelive.routing.LatLon;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Orte und Adressen aus dem OSM-Import. */
@Service
public class PlaceService {

    /**
     * @param kind Art des Orts, {@code street} für eine Straße oder {@code address} für ein Haus
     * @param city Ort einer Straße, sonst {@code null}
     */
    public record Place(String name, String kind, String postcode, String city, double lat, double lon) {
    }

    public record Address(String street, String houseNumber, String postcode, String city, LatLon position) {
    }

    /** Ufer, Berg oder Küste. {@code name} kann leer sein. */
    public record Terrain(String name, LatLon position) {
    }

    private static final String POINT = "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography";

    private static final int MAX_QUERY = 120;
    private static final int MAX_RESULTS = 8;
    /** Kürzere Anfänge passen auf zu viele Straßen. */
    private static final int MIN_STREET = 4;
    /** So weit vom Zentrum liegen Straßen noch in einer Stadt. */
    private static final int CITY_REACH = 25_000;

    private final JdbcClient db;

    public PlaceService(JdbcClient db) {
        this.db = db;
    }

    /**
     * Orte, Straßen und Adressen, etwa „Bremen“, „Hauptstr. 12“, „Goethestraße 5a, 95444 Bayreuth“ oder „Am Markt Celle“.
     *
     * @param near Mitte der Karte, gleichnamige Straßen in der Nähe kommen zuerst. {@code null} = egal
     */
    public List<Place> search(String query, LatLon near) {
        String text = query.strip().replaceAll("\\s+", " ");
        if (text.length() < 2 || text.length() > MAX_QUERY) {
            return List.of();
        }
        List<Place> result = new ArrayList<>(towns(text));
        AddressQuery wanted = AddressQuery.parse(text);
        if (wanted.street().length() >= MIN_STREET && result.size() < MAX_RESULTS) {
            List<Place> found = streets(wanted, near);
            if (found.isEmpty() && wanted.isPlain()) {
                // Ohne Komma und Hausnummer: Der Ort könnte am Ende stehen.
                String[] words = text.split(" ");
                for (int i = words.length - 1; i > 0 && i >= words.length - 3 && found.isEmpty(); i--) {
                    found = streets(new AddressQuery(String.join(" ", Arrays.copyOf(words, i)), "", "",
                            String.join(" ", Arrays.copyOfRange(words, i, words.length))), near);
                }
            }
            if (found.isEmpty() && !wanted.number().isEmpty()) {
                // „Straße des 17 Juni“: Die Zahl gehört zum Namen.
                found = streets(new AddressQuery(text, "", "", ""), near);
            }
            result.addAll(found);
        }
        return result.stream().limit(MAX_RESULTS).toList();
    }

    private List<Place> streets(AddressQuery wanted, LatLon near) {
        if (wanted.street().length() < MIN_STREET) {
            return List.of();
        }
        LatLon centre = near;
        if (!wanted.city().isEmpty()) {
            Optional<LatLon> town = towns(wanted.city()).stream().findFirst().map(p -> new LatLon(p.lat, p.lon));
            if (town.isEmpty() && wanted.postcode().isEmpty()) {
                return List.of();
            }
            centre = town.orElse(near);
        }
        String distance = centre == null ? "key" : "geom <-> " + POINT;
        String only = wanted.city().isEmpty() || centre == near ? "" : "AND ST_DWithin(geom, " + POINT + ", :reach) ";
        var sql = db.sql("SELECT name, postcode, city, houses, ST_Y(geom::geometry), ST_X(geom::geometry) FROM streets "
                        + "WHERE key LIKE street_key(:street) || '%' AND street_key(:street) <> '' "
                        + "AND postcode LIKE :postcode || '%' " + only
                        + "ORDER BY key = street_key(:street) DESC, " + distance + ", id LIMIT 40")
                .param("street", wanted.street()).param("postcode", wanted.postcode()).param("reach", CITY_REACH);
        if (centre != null) {
            sql = sql.param("lat", centre.lat()).param("lon", centre.lon());
        }
        List<Place> all = sql.query((rs, i) -> house(rs.getString(4), wanted.number())
                .map(p -> new Place(row(rs, 1) + " " + wanted.number(), "address", row(rs, 2), row(rs, 3), p.lat(), p.lon()))
                .orElse(new Place(row(rs, 1), "street", row(rs, 2), row(rs, 3), rs.getDouble(5), rs.getDouble(6)))).list();
        // Straßen ohne die gesuchte Hausnummer nur, wenn es sonst nichts gibt.
        List<Place> houses = all.stream().filter(p -> p.kind.equals("address")).toList();
        return (houses.isEmpty() ? all : houses).stream().limit(MAX_RESULTS).toList();
    }

    private static String row(ResultSet rs, int column) {
        try {
            return rs.getString(column);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    static Optional<LatLon> house(String houses, String number) {
        if (number.isEmpty()) {
            return Optional.empty();
        }
        String wanted = number.toLowerCase(Locale.ROOT) + ",";
        return Arrays.stream(houses.split(";")).filter(h -> h.toLowerCase(Locale.ROOT).startsWith(wanted)).findFirst()
                .map(h -> h.split(",")).map(h -> new LatLon(Integer.parseInt(h[1]) / 100_000.0,
                        Integer.parseInt(h[2]) / 100_000.0));
    }

    /** Autovervollständigung: Orte, deren Name mit der Eingabe beginnt, große Orte zuerst. */
    private List<Place> towns(String query) {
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
                .query((rs, i) -> new Place(rs.getString(1), rs.getString(2), rs.getString(3), null,
                        rs.getDouble(4), rs.getDouble(5))).list();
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

    /** Zufällige Orte dieser Art aus {@link Poi} im Umkreis. */
    public List<Terrain> poisNear(String kind, LatLon p, double radiusMeters, int limit) {
        return db.sql("SELECT name, ST_Y(geom::geometry), ST_X(geom::geometry) FROM pois WHERE kind IN (:kinds) "
                        + "AND ST_DWithin(geom, " + POINT + ", :radius) ORDER BY random() LIMIT :limit")
                // Ein Chemiepark ist auch ein Industriegebiet.
                .param("kinds", kind.equals("INDUSTRY") ? List.of(kind, "CHEMPARK") : List.of(kind)).param("lat", p.lat()).param("lon", p.lon()).param("radius", radiusMeters)
                .param("limit", limit).query((rs, i) -> new Terrain(rs.getString(1),
                        new LatLon(rs.getDouble(2), rs.getDouble(3)))).list();
    }

    /** Nach einem Update fehlen sie, bis der Installer die Ortsdaten neu eingelesen hat. */
    public boolean hasPois() {
        return db.sql("SELECT EXISTS (SELECT 1 FROM pois)").query(Boolean.class).single();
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
