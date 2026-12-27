package de.leitstellelive.vehicles;

import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.WeatherService;
import de.leitstellelive.core.DayNight;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Wege der Fahrzeuge: Bodenfahrzeuge fahren über die Straße, Luftfahrzeuge fliegen in gerader Linie mit eigener
 * Geschwindigkeit. Sonderrechte und Nacht ändern nur das Tempo auf der Straße.
 */
@Service
public class Journeys {

    public record Start(VehicleType type, LatLon position) {
    }

    public record TravelTime(long seconds, long meters) {
    }

    private final RoutingClient routing;
    private final GameSettings settings;
    private final DayNight dayNight;
    private final BoosterService boosters;
    private final WeatherService weather;
    private final Traffic traffic;

    Journeys(RoutingClient routing, GameSettings settings, DayNight dayNight, BoosterService boosters, WeatherService weather, Traffic traffic) {
        this.traffic = traffic;
        this.weather = weather;
        this.routing = routing;
        this.settings = settings;
        this.dayNight = dayNight;
        this.boosters = boosters;
    }

    /**
     * Leer, wenn es für ein Bodenfahrzeug keine Straßenverbindung gibt.
     *
     * @param userId Besitzer des Fahrzeugs, seine Booster gelten für die ganze Fahrt
     */
    public Optional<Route> route(long userId, VehicleType type, LatLon from, LatLon to, boolean wanted) {
        // Ohne Blaulicht am Fahrzeug gibt es auch keine Sonderrechte.
        boolean emergency = wanted && type.hasLights();
        double boost = boost(userId) * weather.speedFactor(to, Sql.now(), type.isAirborne());
        Optional<Route> route = type.isAirborne() ? Optional.of(Route.straight(from, to, type.airSpeed() * boost))
                : routing.route(from, to).map(r -> traffic.through(r, from, to, emergency).faster(tempo(emergency) * type.speedFactor() * boost));
        return route.map(r -> r.withEmergency(emergency));
    }

    /** Dauer und Strecke in der Reihenfolge der Startpunkte, {@code null} ohne Straßenverbindung. */
    public List<TravelTime> times(long userId, List<Start> starts, LatLon to, boolean emergency) {
        List<LatLon> onRoad = starts.stream().filter(s -> !s.type.isAirborne()).map(Start::position).distinct().toList();
        List<RoutingClient.TravelTime> matrix = onRoad.isEmpty() ? List.of() : routing.matrix(onRoad, to);
        double boost = boost(userId);
        double air = boost * weather.speedFactor(to, Sql.now(), true);
        boost *= weather.speedFactor(to, Sql.now(), false);
        List<TravelTime> result = new ArrayList<>();
        for (Start start : starts) {
            if (start.type.isAirborne()) {
                Route flight = Route.straight(start.position, to, start.type.airSpeed() * air);
                result.add(new TravelTime(Math.round(flight.timeMs() / 1000.0), Math.round(flight.distance())));
                continue;
            }
            RoutingClient.TravelTime time = matrix.get(onRoad.indexOf(start.position));
            result.add(time == null ? null : new TravelTime(
                    Math.round(time.timeMs() / (tempo(emergency && start.type.hasLights()) * boost * start.type.speedFactor()) / 1000), Math.round(time.distance())));
        }
        return result;
    }

    /** Tempo auf der Straße, bezogen auf die Fahrzeiten des Routing-Dienstes. */
    public double roadSpeed(boolean emergency) {
        return settings.getDouble("routing.speedFactor") * tempo(emergency);
    }

    /** Tempo eines Spielers auf der Straße und in der Luft: auf dem ganzen Server mal seine Booster. */
    private double boost(long userId) {
        return settings.getDouble("routing.speedFactor") * boosters.factor(userId, Kind.SPEED);
    }

    private double tempo(boolean emergency) {
        return dayNight.speedFactor() * (emergency ? settings.getDouble("routing.emergencyFactor") : 1);
    }
}
