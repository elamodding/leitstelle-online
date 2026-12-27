package de.leitstellelive.missions;

import de.leitstellelive.geo.PlaceService.Address;
import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Sucht reale, per Straße erreichbare Einsatzorte im Umkreis einer Wache. */
@Component
public class LocationFinder {

    public record Location(LatLon position, String address) {
    }

    private static final Logger log = LoggerFactory.getLogger(LocationFinder.class);
    private static final int ATTEMPTS = 12;
    private static final int TERRAIN_CANDIDATES = 40;
    private static final double MIN_DISTANCE = 400;
    private static final double MAX_ROAD_DISTANCE = 300;
    /** Ortsangaben, die Gelände aus dem OSM-Import brauchen, mit der Bezeichnung ohne eigenen Namen. */
    private static final Map<String, String> TERRAIN = Map.of("WATER", "Ufer", "MOUNTAIN", "Gelände", "COAST", "Küste");
    /** Von der Straße geht es zu Fuß oder mit dem Boot weiter. */
    private static final double MAX_TERRAIN_ROAD_DISTANCE = 1000;

    private final PlayArea germany;
    private final PlaceService places;
    private final RoutingClient routing;

    LocationFinder(PlayArea germany, PlaceService places, RoutingClient routing) {
        this.germany = germany;
        this.places = places;
        this.routing = routing;
    }

    /** Leer, wenn nach mehreren Versuchen kein passender Ort gefunden wurde (z. B. Wache auf einer Insel). */
    Optional<Location> find(LatLon station, double radius, String locationType) {
        return find(station, radius, 0, locationType);
    }

    /** @param extra Zuschlag in Metern aus Erweiterungen der Wache, er zählt im Gelände nicht mehrfach */
    Optional<Location> find(LatLon station, double base, double extra, String locationType) {
        double radius = base + extra;
        if (TERRAIN.containsKey(locationType)) {
            double reach = PlaceService.terrainReach(base) + extra;
            Optional<Location> found = places.terrainNear(locationType, station, reach, TERRAIN_CANDIDATES).stream()
                    .filter(t -> germany.isNear(t.position()))
                    .filter(t -> routing.snap(t.position())
                            .filter(r -> r.distance() <= MAX_TERRAIN_ROAD_DISTANCE).isPresent())
                    .filter(t -> routing.matrix(List.of(station), t.position()).get(0) != null)
                    .findFirst().map(t -> new Location(t.position(), describe(t, locationType)));
            if (found.isEmpty()) {
                log.info("Kein erreichbarer Ort der Art {} im Umkreis von {} m um {}", locationType, reach, station);
            }
            return found;
        }
        // Adresse und Straße liegen bis zu 1,5 km neben dem Zufallspunkt. Außerhalb des Radius zählt nur, wenn sich
        // darin nichts findet.
        Location outside = null;
        for (int i = 0; i < ATTEMPTS; i++) {
            LatLon candidate = randomPoint(station, radius);
            Location location = "ADDRESS".equals(locationType)
                    ? places.addressNear(candidate, 1500)
                            .map(a -> new Location(a.position(), format(a))).orElseGet(() -> onRoad(candidate))
                    : onRoad(candidate);
            if (location != null && germany.contains(location.position())
                    && routing.matrix(List.of(station), location.position()).get(0) != null) {
                if (distance(station, location.position()) <= radius) {
                    return Optional.of(location);
                }
                outside = location;
            }
        }
        return Optional.ofNullable(outside);
    }

    /** Stelle, die ein Spieler auf der Karte gewählt hat, verschoben auf die nächste Straße. */
    Optional<Location> at(LatLon point) {
        if (!germany.contains(point)) {
            return Optional.empty();
        }
        return routing.snap(point).filter(r -> r.distance() <= MAX_ROAD_DISTANCE).map(road -> {
            LatLon position = new LatLon(road.lat(), road.lon());
            Location named = places.addressNear(position, 150).map(a -> new Location(position, format(a)))
                    .orElseGet(() -> onRoad(position));
            return named == null ? new Location(position, "Straße ohne Namen") : named;
        });
    }

    private Location onRoad(LatLon candidate) {
        var road = routing.snap(candidate).filter(r -> r.distance() < 1000).orElse(null);
        if (road == null) {
            return null;
        }
        LatLon position = new LatLon(road.lat(), road.lon());
        String place = places.nearestPlace(position).orElse("");
        String street = road.street() == null ? "" : road.street();
        if (street.isEmpty() && place.isEmpty()) {
            return null;
        }
        String address = street.isEmpty() ? "Straße bei " + place : place.isEmpty() ? street : street + ", " + place;
        return new Location(position, address);
    }

    private String describe(PlaceService.Terrain terrain, String locationType) {
        String name = terrain.name().isEmpty() ? TERRAIN.get(locationType) : terrain.name();
        return places.nearestPlace(terrain.position()).map(p -> name + " bei " + p).orElse(name);
    }

    private static String format(Address a) {
        return a.street() + " " + a.houseNumber() + ", " + (a.postcode() + " " + a.city()).trim();
    }

    /** Luftlinie in Metern, für den Umkreis einer Wache genau genug. */
    static double distance(LatLon a, LatLon b) {
        double north = (b.lat() - a.lat()) * 111_320;
        double east = (b.lon() - a.lon()) * 111_320 * Math.cos(Math.toRadians((a.lat() + b.lat()) / 2));
        return Math.hypot(north, east);
    }

    private static LatLon randomPoint(LatLon center, double radius) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        double distance = Math.max(MIN_DISTANCE, radius * Math.sqrt(random.nextDouble()));
        double angle = random.nextDouble(2 * Math.PI);
        double lat = center.lat() + distance * Math.cos(angle) / 111_320;
        double lon = center.lon() + distance * Math.sin(angle) / (111_320 * Math.cos(Math.toRadians(center.lat())));
        return new LatLon(lat, lon);
    }
}
