package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MissionUnlockTest {

    private static final StationProfile FIRE = new StationProfile(Set.of("feuerwache"), Set.of());
    /** Mit Rettungsdienst zählt eine Feuerwache auch als Rettungswache. */
    private static final StationProfile WITH_AMBULANCES =
            new StationProfile(Set.of("feuerwache", "rettungswache"), Set.of("rettungsdienst"));

    @Test
    void emptyConditionIsAlwaysUnlocked() throws Exception {
        assertThat(StationProfile.isUnlocked(json("{}"), List.of(), 0)).isTrue();
    }

    @Test
    void requiresBuildingsAndVehiclesTogether() throws Exception {
        JsonNode unlock = json("{\"buildings\":{\"feuerwache\":2},\"vehicles\":3}");
        assertThat(StationProfile.isUnlocked(unlock, List.of(FIRE, WITH_AMBULANCES), 3)).isTrue();
        assertThat(StationProfile.isUnlocked(unlock, List.of(FIRE), 3)).isFalse();
        assertThat(StationProfile.isUnlocked(unlock, List.of(FIRE, FIRE), 2)).isFalse();
        assertThat(StationProfile.isUnlocked(unlock, List.of(), 10)).isFalse();
    }

    @Test
    void extensionsUnlockMissionsAndCountAsOtherBuildings() throws Exception {
        JsonNode ambulance = json("{\"buildings\":{\"rettungswache\":1}}");
        assertThat(StationProfile.isUnlocked(ambulance, List.of(FIRE), 0)).isFalse();
        assertThat(StationProfile.isUnlocked(ambulance, List.of(WITH_AMBULANCES), 0)).isTrue();
        JsonNode special = json("{\"buildings\":{\"feuerwache\":1},\"extensions\":[\"flughafen\",\"rettungsdienst\"]}");
        assertThat(StationProfile.isUnlocked(special, List.of(FIRE), 0)).isFalse();
        assertThat(StationProfile.isUnlocked(special, List.of(WITH_AMBULANCES), 0)).isTrue();
        assertThat(FIRE.suits(special)).isFalse();
        assertThat(WITH_AMBULANCES.suits(special)).isTrue();
    }

    @Test
    void oneOfSeveralBuildingsIsEnough() throws Exception {
        JsonNode unlock = json("{\"buildings\":{\"rettungswache\":1},\"anyBuildings\":[\"seg-standort\",\"feuerwache\"]}");
        StationProfile ambulances = new StationProfile(Set.of("rettungswache"), Set.of());
        StationProfile branch = new StationProfile(Set.of("seg-standort"), Set.of());
        assertThat(StationProfile.isUnlocked(unlock, List.of(ambulances), 0)).isFalse();
        assertThat(StationProfile.isUnlocked(unlock, List.of(FIRE), 0)).isFalse();
        assertThat(StationProfile.isUnlocked(unlock, List.of(ambulances, branch), 0)).isTrue();
        assertThat(StationProfile.isUnlocked(unlock, List.of(WITH_AMBULANCES), 0)).isTrue();
        assertThat(branch.suits(unlock)).isTrue();
        assertThat(FIRE.suits(json("{\"anyBuildings\":[\"seg-standort\"]}"))).isFalse();
    }

    private static JsonNode json(String text) throws Exception {
        return new ObjectMapper().readTree(text);
    }
}
