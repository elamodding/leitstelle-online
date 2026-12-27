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

    /** Der Routing-Dienst rechnet mit 90 Prozent des Tempolimits. */
    private static final double WITHIN_LIMIT = 1 / 0.9;

    /** Mehr Stützpunkte sieht auf der Karte niemand, sie machen nur Datenbank und Nachrichten schwer. */
    private static final int MAX_POINTS = 2000;

    private final RoutingClient routing;
    private final GameSettings settings;
    private final DayNight dayNight;
    private final BoosterService boosters;
    private final WeatherService weather;
    private final Traffic traffic;
    private final TrafficLights lights;

    Journeys(RoutingClient routing, GameSettings settings, DayNight dayNight, BoosterService boosters, WeatherService weather, Traffic traffic, TrafficLights lights) {
        this.lights = lights;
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
     * @param userId Besitzer des Fahrzeugs, seine Booster gelten für die ganze Fahrt. Beginnt unterwegs einer, zieht {@code missions/TripBooster} nach
     */
    public Optional<Route> route(long userId, VehicleType type, LatLon from, LatLon to, boolean wanted) {
        // Ohne Blaulicht am Fahrzeug gibt es auch keine Sonderrechte.
        boolean emergency = wanted && type.hasLights();
        double booster = boosters.factor(userId, Kind.SPEED);
        double boost = settings.getDouble("routing.speedFactor") * booster;
        double sky = weather.speedFactor(to, Sql.now(), type.isAirborne());
        Optional<Route> route = type.isAirborne() ? Optional.of(Route.straight(from, to, type.airSpeed() * boost * sky))
                : routing.route(from, to).map(r -> {
                    Route road = traffic.through(r, from, to, emergency).faster(tempo(emergency) * pace(type, emergency) * sky);
                    // Wer ohnehin nur 80 fährt, den bremst Regen auf der Autobahn nicht noch einmal.
                    double most = topSpeed(type, emergency);
                    road = emergency ? road.cappedWithBraking(most) : road.capped(most);
                    return (emergency ? road : lights.through(road)).faster(boost);
                });
        return route.map(r -> r.simplified(MAX_POINTS).withEmergency(emergency).withBoost(booster));
    }

    /** Dauer und Strecke in der Reihenfolge der Startpunkte, {@code null} ohne Straßenverbindung. */
    public List<TravelTime> times(long userId, List<Start> starts, LatLon to, boolean emergency) {
        List<LatLon> onRoad = starts.stream().filter(s -> !s.type.isAirborne()).map(Start::position).distinct().toList();
        List<RoutingClient.TravelTime> matrix = onRoad.isEmpty() ? List.of() : routing.matrix(onRoad, to);
        double boost = boost(userId);
        double air = boost * weather.speedFactor(to, Sql.now(), true);
        double wet = weather.speedFactor(to, Sql.now(), false);
        List<TravelTime> result = new ArrayList<>();
        for (Start start : starts) {
            if (start.type.isAirborne()) {
                Route flight = Route.straight(start.position, to, start.type.airSpeed() * air);
                result.add(new TravelTime(Math.round(flight.timeMs() / 1000.0), Math.round(flight.distance())));
                continue;
            }
            RoutingClient.TravelTime time = matrix.get(onRoad.indexOf(start.position));
            boolean lights = emergency && start.type.hasLights();
            // Auch im Schnitt geht es nicht schneller als mit dem Höchsttempo.
            result.add(time == null ? null : new TravelTime(Math.round(Math.max(time.timeMs() / (tempo(lights) * pace(start.type, lights) * wet) / 1000,
                    time.distance() / (topSpeed(start.type, lights) / 3.6)) / boost), Math.round(time.distance())));
        }
        return result;
    }

    /**
     * Die Fahrzeiten des Routing-Dienstes liegen etwas unter dem Tempolimit der Straße. Ohne Sonderrechte macht ein flottes Fahrzeug
     * sie deshalb nicht kürzer, sonst führe es zu schnell. Schwere Fahrzeuge schwimmen im Verkehr mit, bis ihr Höchsttempo sie bremst.
     */
    private double pace(VehicleType type, boolean emergency) {
        return emergency ? type.speedFactor() : settings.getBoolean("speed.capped") ? 1 : Math.min(1, type.speedFactor());
    }

    /** Dieselbe Fahrt eines gewöhnlichen Wagens, der an roten Ampeln wartet. */
    public Route ordinary(Route route) {
        return lights.through(route);
    }

    /** Schneller fährt dieses Fahrzeug auch auf freier Autobahn nicht, in km/h. Umrüstungen zählen mit. */
    public double topSpeed(VehicleType type, boolean emergency) {
        if (!settings.getBoolean("speed.capped")) {
            return Double.MAX_VALUE;
        }
        String size = type.size();
        double plain = settings.getDouble("speed." + size + "Normal");
        double own = type.capabilities().path("topSpeed").asDouble(settings.getDouble("speed." + size));
        return emergency ? own * (1 + type.capabilities().path("tuned").asDouble() / 100) : Math.min(own, plain);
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
        double free = dayNight.speedFactor();
        return emergency ? free * settings.getDouble("routing.emergencyFactor") : Math.min(free, WITHIN_LIMIT);
    }
}
