package de.leitstellelive.geo;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.routing.LatLon;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FederalStatesTest {

    private final FederalStates states = new FederalStates(new ObjectMapper());

    FederalStatesTest() throws IOException {
    }

    @ParameterizedTest
    @CsvSource({"BB, 52.396, 13.058", "BE, 52.52, 13.405", "BW, 48.775, 9.182", "BY, 48.137, 11.575",
            "HB, 53.079, 8.801", "HB, 53.55, 8.58", "HE, 50.11, 8.682", "HH, 53.551, 9.993", "MV, 53.63, 11.415",
            "NI, 52.375, 9.732", "NW, 51.227, 6.773", "RP, 49.99, 8.247", "SH, 54.323, 10.122", "SL, 49.24, 6.997",
            "SN, 51.05, 13.738", "ST, 52.12, 11.627", "TH, 50.978, 11.029", "SH, 54.18, 7.888"})
    void capitalsAndExclavesBelongToTheirState(String key, double lat, double lon) {
        assertThat(states.at(new LatLon(lat, lon))).contains(key);
    }

    @Test
    void placesFarAwayHaveNoState() {
        assertThat(states.at(new LatLon(48.85, 2.35))).isEmpty();
    }
}
