package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.StreamSupport;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;

class AddressSearchTest extends IntegrationTest {

    @Autowired
    private List<ApplicationRunner> runners;

    private Client player;

    @BeforeEach
    void load(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("geo.tsv.gz");
        try (var out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write("""
                    P\tcity\tAdorf\t10001\t90000\t52.0\t10.0
                    P\ttown\tBeburg\t20002\t9000\t50.0\t11.0
                    H\tHauptstraße\t1\t10001\tAdorf\t52.001\t10.001
                    H\tHauptstraße\t12 a\t10001\tAdorf\t52.002\t10.002
                    H\tHauptstraße\t12\t20002\tBeburg\t50.002\t11.002
                    H\tHauptstraßenweg\t3\t20002\tBeburg\t50.003\t11.003
                    H\tStraße des 17. Juni\t135\t10001\tAdorf\t52.004\t10.004
                    H\tAm Markt\t5\t\t\t50.005\t11.005
                    R\tDISTRICT\tLandkreis Muster\t0\t\t0\t0
                    R\tCITY\tMusterstadt\t1\t\t0\t0
                    B\t0\t11.0 52.1,11.0 52.0,11.2 52.0\t\t\t0\t0
                    B\t0,1\t11.2 52.0,11.0 52.1\t\t\t0\t0
                    B\t1\t11.0 52.1,11.2 52.1,11.2 52.0\t\t\t0\t0
                    """.getBytes(StandardCharsets.UTF_8));
        }
        for (ApplicationRunner runner : runners) {
            if (runner.getClass().getSimpleName().startsWith("GeodataImporter")) {
                runner.run(new DefaultApplicationArguments("--import-geodata", "--file=" + file));
            }
        }
        player = player();
    }

    private List<String> find(String text) {
        return find(text, "");
    }

    private List<String> find(String text, String near) {
        JsonNode body = player.get("/api/v1/places?q=" + URLEncoder.encode(text, StandardCharsets.UTF_8) + near).body();
        return StreamSupport.stream(body.spliterator(), false).map(p -> p.get("name").asText() + "|"
                + p.get("kind").asText() + "|" + p.get("postcode").asText() + "|" + p.get("lat").asText()).toList();
    }

    @Test
    void bordersComeFromTheImport() {
        JsonNode known = player.get("/api/v1/borders").body();
        assertThat(known.get("lines")).hasSize(3);
        assertThat(known.get("lines").findValuesAsText("kinds")).containsExactlyInAnyOrder("DISTRICT", "CITY DISTRICT", "CITY");
        JsonNode city = known.get("regions").get(0);
        assertThat(city.get("name").asText()).isEqualTo("Musterstadt");
        // Der Name steht im Gebiet, hier im oberen rechten Dreieck.
        assertThat((city.get("lat").asDouble() - 52.0) / 0.1 + (city.get("lon").asDouble() - 11.0) / 0.2).isGreaterThan(1);

        db.sql("DELETE FROM borders").update();
        JsonNode states = player.get("/api/v1/borders").body();
        assertThat(states.get("regions")).hasSize(16);
        assertThat(states.get("lines").get(0).get("path").asText()).hasSizeGreaterThan(50);
    }

    @Test
    void realStationsComeFromTheImport() {
        assertThat(player.get("/api/v1/real-stations/mountain").body()).isEmpty();
        assertThat(player.get("/api/v1/real-stations/kiosk").status()).isEqualTo(404);
        db.sql("INSERT INTO pois (kind, name, geom) VALUES ('THW_SITE', 'THW Musterstadt', ST_SetSRID(ST_MakePoint(11.5, 50.25), 4326)::geography)").update();
        try {
            assertThat(player.get("/api/v1/real-stations/thw").body().toString()).isEqualTo("[[50.25,11.5,\"THW Musterstadt\"]]");
        } finally {
            db.sql("DELETE FROM pois WHERE kind = 'THW_SITE'").update();
        }
    }

    @Test
    void everyKindOfStationCanBeShown() {
        List.of("AIR_RESCUE|Christoph 99", "FIRE_TECH|", "FIRE_STATION|FTZ Musterkreis", "FIRE_STATION|Feuerwehr Muster", "BARRACKS|", "SEA_RESCUE|Seenotretter").forEach(p -> db.sql(
                "INSERT INTO pois (kind, name, geom) VALUES (:kind, :name, ST_SetSRID(ST_MakePoint(11.6, 50.35), 4326)::geography)")
                .param("kind", p.split("\\|")[0]).param("name", p.substring(p.indexOf('|') + 1)).update());
        try {
            assertThat(names("air")).containsExactly("Christoph 99");
            assertThat(names("ftz")).containsExactlyInAnyOrder("", "FTZ Musterkreis");
            assertThat(names("bundeswehr")).containsExactly("");
            assertThat(names("sea")).containsExactly("Seenotretter");
            for (String group : List.of("doctor", "aid", "care", "control", "riot", "police-air", "police-water", "federal-police", "customs", "balm", "eod", "towing")) {
                assertThat(player.get("/api/v1/real-stations/" + group).status()).as(group).isEqualTo(200);
            }
        } finally {
            db.sql("DELETE FROM pois WHERE ST_X(geom::geometry) = 11.6").update();
        }
    }

    @Test
    void schoolsForRescuersAreApartFromTheOthers() {
        List.of("SCHOOL|Goetheschule", "SCHOOL|", "SCHOOL|Grundschule am Zollstock", "SCHOOL|Landesfeuerwehrschule", "FIRE_STATION|Freiwillige Feuerwehr Schulenburg",
                "UNIVERSITY|Hochschule der Polizei", "UNIVERSITY|Universität", "FIRE_STATION|Feuerwehr- und Rettungsdienstakademie").forEach(p -> db.sql(
                "INSERT INTO pois (kind, name, geom) VALUES (:kind, :name, ST_SetSRID(ST_MakePoint(11.5, 50.25), 4326)::geography)")
                .param("kind", p.split("\\|")[0]).param("name", p.substring(p.indexOf('|') + 1)).update());
        try {
            assertThat(names("academy")).containsExactlyInAnyOrder("Landesfeuerwehrschule", "Hochschule der Polizei", "Feuerwehr- und Rettungsdienstakademie");
            assertThat(names("school")).containsExactlyInAnyOrder("Goetheschule", "", "Grundschule am Zollstock");
        } finally {
            db.sql("DELETE FROM pois WHERE kind IN ('SCHOOL', 'UNIVERSITY') OR name LIKE '%Schulenburg' OR name LIKE '%akademie'").update();
        }
    }

    private List<String> names(String group) {
        List<String> names = new java.util.ArrayList<>();
        player.get("/api/v1/real-stations/" + group).body().forEach(s -> names.add(s.get(2).asText()));
        return names;
    }

    @Test
    void findsHousesByStreetNumberAndTown() {
        assertThat(find("Hauptstr. 12, Beburg")).containsExactly("Hauptstraße 12|address|20002|50.002");
        assertThat(find("hauptstrasse 12a adorf")).containsExactly("Hauptstraße 12a|address|10001|52.002");
        assertThat(find("Haupt-Straße 12 a, 10001")).containsExactly("Hauptstraße 12a|address|10001|52.002");
        assertThat(find("Straße des 17. Juni 135")).containsExactly("Straße des 17. Juni 135|address|10001|52.004");
        assertThat(find("Am Markt 5, Beburg")).containsExactly("Am Markt 5|address||50.005");
    }

    @Test
    void findsStreetsAndPrefersTheOnesNearby() {
        assertThat(find("Hauptstr", "&lat=50.1&lon=11")).startsWith("Hauptstraße|street|20002|50.002");
        assertThat(find("Hauptstr", "&lat=52.1&lon=10")).first().asString().contains("10001");
        assertThat(find("Am Markt Beburg")).containsExactly("Am Markt|street||50.005");
        assertThat(find("Hauptstraße 99, Beburg")).first().isEqualTo("Hauptstraße|street|20002|50.002");
    }

    @Test
    void townsStayFirstAndNonsenseIsHarmless() {
        assertThat(find("Ado")).containsExactly("Adorf|city|10001|52.0");
        for (String text : List.of("%%%%", "'; --", ",,,,,", "....", "Straße 1 2 3 4", "x".repeat(500), "12345")) {
            assertThat(find(text)).isEmpty();
        }
        assertThat(player.get("/api/v1/places?q=Hauptstr&lat=9999&lon=0").status()).isEqualTo(200);
    }
}
