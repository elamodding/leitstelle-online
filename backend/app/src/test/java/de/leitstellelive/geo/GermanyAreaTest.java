package de.leitstellelive.geo;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.routing.LatLon;
import java.io.IOException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class GermanyAreaTest {

    private static GermanyArea germany;

    @BeforeAll
    static void load() throws IOException {
        germany = new GermanyArea(new ObjectMapper());
    }

    @ParameterizedTest(name = "{0} is inside")
    @CsvSource({"Berlin,52.520,13.405", "Munich,48.137,11.575", "Ruegen,54.417,13.433"})
    void containsGermanLocations(String name, double lat, double lon) {
        assertThat(germany.contains(new LatLon(lat, lon))).isTrue();
    }

    /** Orte direkt an der Grenze: Hier wäre eine grobe Landesgrenze falsch. */
    @ParameterizedTest(name = "{0} is inside")
    @CsvSource({"Konstanz,47.663,9.175", "Goerlitz,51.155,14.988", "Passau,48.575,13.460",
            "HelgolandTown,54.182,7.886"})
    void containsBorderTowns(String name, double lat, double lon) {
        assertThat(germany.contains(new LatLon(lat, lon))).isTrue();
    }

    @ParameterizedTest(name = "{0} is outside")
    @CsvSource({"Paris,48.857,2.352", "Vienna,48.208,16.373", "Zurich,47.377,8.541", "Prague,50.075,14.437",
            "GermanBight,54.400,7.000", "Slubice,52.350,14.560", "Kreuzlingen,47.645,9.170", "Strasbourg,48.580,7.750"})
    void rejectsForeignLocations(String name, double lat, double lon) {
        assertThat(germany.contains(new LatLon(lat, lon))).isFalse();
    }
}
