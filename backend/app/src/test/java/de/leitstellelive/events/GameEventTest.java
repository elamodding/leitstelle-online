package de.leitstellelive.events;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.routing.LatLon;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class GameEventTest {

    private static GameEvent event(List<LatLon> area) {
        return new GameEvent(1, "Test", "", GameEvent.Theme.STORM, Instant.ofEpochSecond(100),
                Instant.ofEpochSecond(200), 0, 0, 0, List.of(), 1, area, 0, 0, false);
    }

    @Test
    void runsFromStartUntilJustBeforeTheEnd() {
        assertThat(event(null).isRunning(Instant.ofEpochSecond(99))).isFalse();
        assertThat(event(null).isRunning(Instant.ofEpochSecond(100))).isTrue();
        assertThat(event(null).isRunning(Instant.ofEpochSecond(200))).isFalse();
    }

    @Test
    void areaLimitsTheStations() {
        GameEvent storm = event(List.of(new LatLon(50, 10), new LatLon(50, 11), new LatLon(51, 11), new LatLon(51, 10)));

        assertThat(storm.covers(new LatLon(50.5, 10.5))).isTrue();
        assertThat(storm.covers(new LatLon(50.5, 11.5))).isFalse();
        assertThat(event(null).covers(new LatLon(0, 0))).isTrue();
    }
}
