package de.leitstellelive.content;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.routing.LatLon;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WeatherServiceTest {

    private static final LatLon HERE = new LatLon(52.5, 13.4);

    @Test
    void neighboursShareTheWeatherForThreeHours() {
        Instant slot = Instant.parse("2026-01-10T06:00:00Z");
        for (int i = 0; i < 200; i++) {
            Instant start = slot.plus(Duration.ofHours(3L * i));
            assertThat(WeatherService.natural(HERE, start.plus(Duration.ofMinutes(179)))).isEqualTo(WeatherService.natural(HERE, start));
            assertThat(WeatherService.natural(new LatLon(52.6, 13.3), start)).isEqualTo(WeatherService.natural(HERE, start));
        }
    }

    @Test
    void theSeasonDecides() {
        Map<Weather, Integer> winter = count("2026-01-01T00:00:00Z");
        Map<Weather, Integer> summer = count("2026-07-01T00:00:00Z");
        assertThat(winter).containsKeys(Weather.SNOW, Weather.ICE, Weather.CLEAR).doesNotContainKeys(Weather.HEAT, Weather.THUNDER);
        assertThat(summer).containsKeys(Weather.HEAT, Weather.THUNDER, Weather.CLEAR).doesNotContainKeys(Weather.SNOW, Weather.ICE);
    }

    @Test
    void chancesNeverExceedOne() {
        for (int month = 1; month <= 12; month++) {
            for (int hour = 0; hour < 24; hour++) {
                assertThat(WeatherService.chances(month, hour).values().stream().mapToDouble(d -> d).sum()).isLessThan(0.95);
            }
        }
    }

    private static Map<Weather, Integer> count(String from) {
        Map<Weather, Integer> result = new EnumMap<>(Weather.class);
        for (int i = 0; i < 30 * 8; i++) {
            for (int area = 0; area < 5; area++) {
                result.merge(WeatherService.natural(new LatLon(48 + 1.5 * area, 9), Instant.parse(from).plus(Duration.ofHours(3L * i))), 1, Integer::sum);
            }
        }
        return result;
    }
}
