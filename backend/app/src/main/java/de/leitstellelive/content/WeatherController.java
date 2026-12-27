package de.leitstellelive.content;

import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Wetter für die Anzeige im Spiel. */
@RestController
@RequestMapping("/api/v1/weather")
class WeatherController {

    /** @param until bis dahin bleibt es so @param road Tempo am Boden, 1 = wie immer @param air Tempo in der Luft */
    record View(Weather kind, Instant until, double road, double air) {
    }

    private final WeatherService weather;

    WeatherController(WeatherService weather) {
        this.weather = weather;
    }

    @GetMapping
    View now(@RequestParam @Min(-90) @Max(90) double lat, @RequestParam @Min(-180) @Max(180) double lon) {
        Instant now = Sql.now();
        LatLon position = new LatLon(lat, lon);
        return new View(weather.at(position, now), weather.until(now), weather.speedFactor(position, now, false), weather.speedFactor(position, now, true));
    }
}
