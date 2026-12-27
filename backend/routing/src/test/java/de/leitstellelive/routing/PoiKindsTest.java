package de.leitstellelive.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.graphhopper.reader.ReaderNode;
import org.junit.jupiter.api.Test;

class PoiKindsTest {

    private static String of(String... tags) {
        ReaderNode node = new ReaderNode(1, 51, 11);
        for (int i = 0; i < tags.length; i += 2) {
            node.setTag(tags[i], tags[i + 1]);
        }
        PoiKinds.Poi poi = PoiKinds.of(node);
        return poi == null ? null : poi.kind() + " " + poi.name();
    }

    @Test
    void realStationsKeepTheirNames() {
        assertThat(of("amenity", "fire_station", "name", "Feuerwache Nord")).isEqualTo("FIRE_STATION Feuerwache Nord");
        assertThat(of("amenity", "police", "name", "Polizeirevier Mitte")).isEqualTo("POLICE_STATION Polizeirevier Mitte");
        assertThat(of("emergency", "ambulance_station", "name", "Rettungswache West")).isEqualTo("RESCUE_STATION Rettungswache West");
        assertThat(of("emergency", "water_rescue", "name", "Wasserrettung am See")).isEqualTo("WATER_RESCUE Wasserrettung am See");
        assertThat(of("emergency", "mountain_rescue")).isEqualTo("MOUNTAIN_RESCUE ");
    }

    @Test
    void localThwSitesAreRecognisedByTagOrName() {
        assertThat(of("amenity", "emergency_service", "name", "THW Ortsverband Musterstadt")).isEqualTo("THW_SITE THW Ortsverband Musterstadt");
        assertThat(of("office", "government", "operator", "Technisches Hilfswerk")).startsWith("THW_SITE");
        assertThat(of("emergency_service", "technical")).startsWith("THW_SITE");
        assertThat(of("office", "government", "name", "Bauamt")).doesNotStartWith("THW_SITE");
    }
}
