package de.leitstellelive.missions;

import de.leitstellelive.geo.GermanyArea;
import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.geo.PlaceService.Address;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;

/** Sucht reale, per Straße erreichbare Einsatzorte im Umkreis einer Wache. */
@Component
class LocationFinder {

    record Location(LatLon position, String address) {
    }

    private static final int ATTEMPTS = 12;
    private static final double MIN_DISTANCE = 400;
    private static final double MAX_ROAD_DISTANCE = 300;

    private final GermanyArea germany;
    private final PlaceService places;
    private final RoutingClient routing;

    LocationFinder(GermanyArea germany, PlaceService places, RoutingClient routing) {
        this.germany = germany;
        this.places = places;
        this.routing = routing;
    }

    /** Leer, wenn nach mehreren Versuchen kein passender Ort gefunden wurde (z. B. Wache auf einer Insel). */
    Optional<Location> find(LatLon station, double radius, String locationType) {
        for (int i = 0; i < ATTEMPTS; i++) {
            LatLon candidate = randomPoint(station, radius);
            Location location = "ADDRESS".equals(locationType)
                    ? places.addressNear(candidate, 1500)
                            .map(a -> new Location(a.position(), format(a))).orElseGet(() -> onRoad(candidate))
                    : onRoad(candidate);
            if (location != null && germany.contains(location.position())
                    && routing.matrix(List.of(station), location.position()).get(0) != null) {
                return Optional.of(location);
            }
        }
        return Optional.empty();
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

    private static String format(Address a) {
        return a.street() + " " + a.houseNumber() + ", " + (a.postcode() + " " + a.city()).trim();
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
