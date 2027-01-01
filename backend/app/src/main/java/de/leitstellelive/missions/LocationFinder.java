package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog.Site;
import de.leitstellelive.geo.PlaceService.Address;
import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.geo.Poi;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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

    /** Zu einem Wald oder Feld führt oft nur ein Weg in der Nähe. */
    private static final double MAX_POI_ROAD_DISTANCE = 500;
    /** Die Mitte eines Stroms wie der unteren Elbe liegt weit vom Ufer. */
    private static final double MAX_RIVER_ROAD_DISTANCE = 1500;
    /** In großen Umkreisen reicht es, an ein paar zufälligen Stellen zu suchen. */
    private static final double SEARCH_RADIUS = 10_000;
    private static final int SEARCHES = 4;
    private static final Set<Poi> ON_WATER = Set.of(Poi.RIVER, Poi.HARBOUR, Poi.LOCK);

    private final PlayArea germany;
    private final PlaceService places;
    private final RoutingClient routing;

    LocationFinder(PlayArea germany, PlaceService places, RoutingClient routing) {
        this.germany = germany;
        this.places = places;
        this.routing = routing;
    }

    /**
     * Sucht einen Ort für eine Vorlage. Die Angaben kommen in zufälliger Reihenfolge dran, bis eine in der Nähe etwas findet.
     *
     * @param types    Ortsangaben der Vorlage: Arten aus {@link Poi}, Gelände, ADDRESS oder ROAD
     * @param anywhere Gibt es keinen passenden Ort, kommt eine Adresse in Frage, statt dass der Einsatz ausfällt
     */
    Optional<Location> find(LatLon station, double base, double extra, List<String> types, boolean anywhere) {
        List<String> order = new ArrayList<>(types);
        Collections.shuffle(order, ThreadLocalRandom.current());
        // Ein Frachter gehört auf den Strom. Nur ohne einen in der Nähe kommt ein anderes Gewässer in Frage.
        if (types.contains(Poi.RIVER.name())) {
            Optional<Location> river = poi(station, PlaceService.terrainReach(base) + extra, Poi.RIVER);
            if (river.isPresent()) {
                return river;
            }
        }
        for (String type : order) {
            Optional<Location> found = Poi.isKind(type) ? poi(station, base + extra, Poi.valueOf(type)) : find(station, base, extra, type);
            if (found.isPresent()) {
                return found;
            }
        }
        List<Poi> kinds = order.stream().filter(Poi::isKind).map(Poi::valueOf).toList();
        if (kinds.isEmpty()) {
            return Optional.empty();
        }
        // Eine Klinik oder ein Bahnhof darf weiter weg liegen als ein beliebiges Haus.
        double reach = PlaceService.terrainReach(base) + extra;
        // Große Umkreise wie die von Verbandsevents reichen schon.
        for (Poi kind : base > SEARCH_RADIUS ? List.<Poi>of() : kinds) {
            Optional<Location> found = poi(station, reach, kind);
            if (found.isPresent()) {
                return found;
            }
        }
        // Was am Ufer liegen soll, fällt ohne Gewässer aus, statt an einer Straße zu entstehen.
        boolean terrain = types.stream().anyMatch(t -> !Poi.isKind(t) && !t.equals("ADDRESS") && !t.equals("ROAD"))
                || kinds.stream().allMatch(Poi::irreplaceable);
        if (!terrain && (anywhere || !places.hasPois())) {
            return find(station, base, extra, kinds.stream().allMatch(Poi::outdoors) ? "ROAD" : "ADDRESS");
        }
        log.info("Kein Ort der Arten {} im Umkreis von {} m um {}", types, reach, station);
        return Optional.empty();
    }

    private Optional<Location> terrain(LatLon station, double reach, String type) {
        return places.terrainNear(type, station, reach, TERRAIN_CANDIDATES).stream()
                .filter(t -> germany.isNear(t.position()))
                .filter(t -> routing.snap(t.position()).filter(r -> r.distance() <= MAX_TERRAIN_ROAD_DISTANCE).isPresent())
                .filter(t -> routing.matrix(List.of(station), t.position()).get(0) != null)
                .findFirst().map(t -> new Location(t.position(), describe(t, type)));
    }

    /**
     * Ein Ort in dem Gebiet, an das eine Großlage gebunden ist. Passt dort keiner zur Vorlage, genügt eine Straße, außer für
     * Lagen am Wasser oder im Gebirge.
     */
    Optional<Location> at(Site site, List<String> types) {
        LatLon center = new LatLon(site.lat(), site.lon());
        double radius = site.km() * 1000;
        List<String> order = new ArrayList<>(types);
        Collections.shuffle(order, ThreadLocalRandom.current());
        boolean onRoad = types.stream().noneMatch(t -> TERRAIN.containsKey(t) || Poi.isKind(t) && ON_WATER.contains(Poi.valueOf(t)));
        return order.stream().map(t -> Poi.isKind(t) ? poi(center, radius, Poi.valueOf(t))
                        : TERRAIN.containsKey(t) ? terrain(center, radius, t) : find(center, radius, t)).flatMap(Optional::stream).findFirst()
                .or(() -> onRoad ? find(center, radius, "ROAD") : Optional.empty()).filter(l -> distance(center, l.position()) <= radius)
                .map(l -> l.address().contains(site.name()) ? l : new Location(l.position(), site.name() + ", " + l.address()));
    }

    private Optional<Location> poi(LatLon center, double radius, Poi kind) {
        for (int i = 0; radius > 1.5 * SEARCH_RADIUS && i < SEARCHES; i++) {
            Optional<Location> found = poi(center, randomPoint(center, radius - SEARCH_RADIUS), SEARCH_RADIUS, kind);
            if (found.isPresent()) {
                return found;
            }
        }
        return poi(center, center, radius, kind);
    }

    private Optional<Location> poi(LatLon station, LatLon around, double radius, Poi kind) {
        return places.poisNear(kind.name(), around, radius, TERRAIN_CANDIDATES).stream().filter(t -> germany.contains(t.position()))
                .filter(t -> distance(station, t.position()) >= MIN_DISTANCE / 2)
                .filter(t -> routing.snap(t.position()).filter(r -> r.distance() <= (kind == Poi.RIVER ? MAX_RIVER_ROAD_DISTANCE : MAX_POI_ROAD_DISTANCE)).isPresent())
                .filter(t -> routing.matrix(List.of(station), t.position()).get(0) != null)
                .findFirst().map(t -> new Location(t.position(), describe(t, kind)));
    }

    private String describe(PlaceService.Terrain place, Poi kind) {
        String name = place.name().isEmpty() ? kind.label() : place.name();
        Optional<Address> address = kind.outdoors() ? Optional.empty() : places.addressNear(place.position(), 150);
        return address.map(a -> name + ", " + format(a))
                .orElseGet(() -> places.nearestPlace(place.position()).map(p -> name.contains(p) ? name : name + " bei " + p).orElse(name));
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
            Optional<Location> found = terrain(station, reach, locationType);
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
