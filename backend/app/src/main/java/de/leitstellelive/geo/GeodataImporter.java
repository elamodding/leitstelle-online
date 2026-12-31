package de.leitstellelive.geo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.List;
import java.util.zip.GZIPInputStream;
import javax.sql.DataSource;
import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** CLI: {@code --import-geodata --file=geodata.tsv.gz} ersetzt alle Orte, Adressen, Geländepunkte und Einrichtungen. */
@Component
@Order(10)
class GeodataImporter implements ApplicationRunner {

    /** Hochzählen, sobald neue Ortsarten dazukommen, auch in installer/install.sh. Dann liest jedes Update sie einmal nach. */
    static final String VERSION = "ortsarten-7";

    /**
     * Fertige Antwort für die Karte: vereinfachte Grenzlinien, jede nur einmal und mit den Arten der Gebiete daneben, dazu die Namen mit
     * einer Stelle mitten im Gebiet.
     */
    private static final String BORDERS = """
            INSERT INTO borders (data_json)
            WITH regions AS (SELECT c::int AS number, a AS kind, b AS name FROM geo_import WHERE k = 'R'),
            parts AS (SELECT string_to_array(a, ',')::int[] AS numbers, ST_GeomFromText('LINESTRING(' || b || ')', 4326) AS line FROM geo_import WHERE k = 'B'),
            labels AS (SELECT r.kind, r.name, ST_PointOnSurface(coalesce(ST_BuildArea(ST_Collect(p.line)), ST_Collect(p.line))) AS spot
                FROM regions r JOIN parts p ON r.number = ANY (p.numbers) GROUP BY r.number, r.kind, r.name),
            merged AS (SELECT (SELECT string_agg(DISTINCT r.kind, ' ') FROM regions r WHERE r.number = ANY (p.numbers)) AS kinds,
                    ST_LineMerge(ST_Collect(p.line)) AS line FROM parts p GROUP BY p.numbers),
            lines AS (SELECT kinds, ST_Simplify((ST_Dump(line)).geom, 0.0012, true) AS line FROM merged)
            SELECT json_build_object(
                'regions', (SELECT json_agg(json_build_object('kind', kind, 'name', name, 'lat', round(ST_Y(spot)::numeric, 4), 'lon', round(ST_X(spot)::numeric, 4))
                    ORDER BY kind, name) FROM labels),
                'lines', (SELECT json_agg(json_build_object('kinds', kinds, 'path', ST_AsEncodedPolyline(line, 4))) FROM lines))
            WHERE EXISTS (SELECT 1 FROM parts)""";

    private final DataSource dataSource;

    GeodataImporter(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (args.containsOption("import-geodata")) {
            Path file = Path.of(args.getOptionValues("file").get(0));
            System.out.println(importFile(file) + " Orte, Straßen, Einsatzorte, Geländepunkte und Einrichtungen importiert.");
        }
    }

    /** Kaputte Grenzen in den Kartendaten dürfen nicht verhindern, dass die Orte ins Spiel kommen. Dann gilt der alte Stand weiter. */
    private static void borders(Connection connection, Statement sql) throws SQLException {
        Savepoint before = connection.setSavepoint();
        try {
            sql.execute("DELETE FROM borders");
            sql.executeUpdate(BORDERS);
            connection.releaseSavepoint(before);
        } catch (SQLException e) {
            connection.rollback(before);
            LoggerFactory.getLogger(GeodataImporter.class).error("Die Grenzen für die Karte ließen sich nicht übernehmen", e);
        }
    }

    long importFile(Path file) throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement sql = connection.createStatement()) {
            connection.setAutoCommit(false);
            sql.execute("CREATE TEMP TABLE geo_import (k text, a text, b text, c text, d text, "
                    + "lat double precision, lon double precision) ON COMMIT DROP");
            CopyIn copy = connection.unwrap(PGConnection.class).getCopyAPI()
                    .copyIn("COPY geo_import FROM STDIN");
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    new GZIPInputStream(Files.newInputStream(file)), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
                    copy.writeToCopy(bytes, 0, bytes.length);
                }
                copy.endCopy();
            } finally {
                if (copy.isActive()) {
                    copy.cancelCopy();
                }
            }
            // Kein TRUNCATE: Das würde Ortssuche, Bauen und neue Einsätze bis zum Ende des Imports sperren.
            for (String table : List.of("places", "addresses", "terrain", "pois", "streets")) {
                sql.executeUpdate("DELETE FROM " + table);
            }
            long places = sql.executeUpdate("INSERT INTO places (kind, name, postcode, population, geom) "
                    + "SELECT a, b, c, d::int, ST_SetSRID(ST_MakePoint(lon, lat), 4326)::geography "
                    + "FROM geo_import WHERE k = 'P'");
            long addresses = sql.executeUpdate("INSERT INTO addresses (street, house_number, postcode, city, geom) "
                    + "SELECT a, b, c, d, ST_SetSRID(ST_MakePoint(lon, lat), 4326)::geography "
                    + "FROM geo_import WHERE k = 'A'");
            long terrain = sql.executeUpdate("INSERT INTO terrain (kind, name, geom) "
                    + "SELECT a, b, ST_SetSRID(ST_MakePoint(lon, lat), 4326)::geography "
                    + "FROM geo_import WHERE k = 'T'");
            long pois = sql.executeUpdate("INSERT INTO pois (kind, name, geom) "
                    + "SELECT a, b, ST_SetSRID(ST_MakePoint(lon, lat), 4326)::geography "
                    + "FROM geo_import WHERE k = 'O'");
            borders(connection, sql);
            // Sortiert viele Millionen Zeilen, mit mehr Speicher geht das deutlich schneller.
            sql.execute("SET LOCAL work_mem = '256MB'");
            long streets = sql.executeUpdate("INSERT INTO streets (key, name, postcode, city, geom, houses) "
                    + "SELECT street_key(a), min(a), c, d, "
                    + "ST_SetSRID(ST_MakePoint((array_agg(lon))[1], (array_agg(lat))[1]), 4326)::geography, "
                    + "string_agg(replace(translate(b, ';,', '//'), ' ', '') || ',' || round(lat * 100000)::int || ',' "
                    + "|| round(lon * 100000)::int, ';') "
                    + "FROM geo_import WHERE k = 'H' AND street_key(a) <> '' GROUP BY street_key(a), c, d");
            // Daran erkennt der Installer, ob die Ortsarten dieser Version schon eingelesen sind.
            sql.execute("COMMENT ON TABLE pois IS '" + VERSION + "'");
            connection.commit();
            sql.execute("ANALYZE places, addresses, terrain, pois, streets");
            connection.commit();
            return places + addresses + terrain + pois + streets;
        }
    }
}
