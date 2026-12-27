package de.leitstellelive.geo;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.zip.GZIPInputStream;
import javax.sql.DataSource;
import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** CLI: {@code --import-geodata --file=geodata.tsv.gz} ersetzt alle Orte, Adressen, Geländepunkte und Einrichtungen. */
@Component
@Order(10)
class GeodataImporter implements ApplicationRunner {

    /** Hochzählen, sobald neue Ortsarten dazukommen, auch in installer/install.sh. Dann liest jedes Update sie einmal nach. */
    static final String VERSION = "ortsarten-2";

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
