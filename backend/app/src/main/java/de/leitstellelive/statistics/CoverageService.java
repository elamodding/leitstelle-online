package de.leitstellelive.statistics;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.routing.RoutingClient.Coverage;
import de.leitstellelive.routing.RoutingClient.Source;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.Turnout;
import de.leitstellelive.vehicles.VehicleRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Gebietsabdeckung: was die Fahrzeuge erreichen, die gerade einsatzbereit auf ihren Wachen stehen. */
@Service
class CoverageService {

    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final Journeys journeys;
    private final RoutingClient routing;
    private final Turnout turnout;
    private final StagingAreas staging;

    CoverageService(BuildingService buildings, VehicleRepository vehicles, Catalog catalog, Journeys journeys,
                    RoutingClient routing, Turnout turnout, StagingAreas staging) {
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.journeys = journeys;
        this.routing = routing;
        this.turnout = turnout;
        this.staging = staging;
    }

    /** @param org nur Fahrzeuge dieser Organisation, {@code null} für alle */
    Coverage of(long userId, String org, int minutes) {
        // Je Wache zählt das schnellste Fahrzeug. Leere Wachen fallen weg und hinterlassen Lücken, außer ein anderes Fahrzeug besetzt sie.
        Set<Long> covers = staging.covers(userId);
        Map<Long, VehicleType> standing = new TreeMap<>();
        Map<Long, VehicleType> fastest = new TreeMap<>();
        Comparator<VehicleType> bySpeed = Comparator.comparingDouble(journeys::coverageSpeed).thenComparingDouble(t -> journeys.topSpeed(t, true));
        vehicles.ofUser(userId).stream().filter(v -> v.status() == 2 && (v.atStation() || v.stagingId() != null && covers.contains(v.stagingId()))).forEach(v -> {
            var type = catalog.typeOf(v);
            // Luftfahrzeuge sind nicht an Straßen gebunden und würden die Karte nur überdecken.
            if (!type.isAirborne() && (org == null || org.equals(type.org()))) {
                (v.stagingId() == null ? fastest : standing).merge(v.stagingId() == null ? v.buildingId() : v.stagingId(), type, BinaryOperator.maxBy(bySpeed));
            }
        });
        Map<Long, Building> own = buildings.ofUser(userId).stream()
                .collect(Collectors.toMap(Building::id, Function.identity()));
        // Dort sitzt die Mannschaft schon im Fahrzeug.
        Stream<Source> covering = standing.entrySet().stream().flatMap(e -> staging.find(e.getKey()).stream()
                .map(a -> new Source(a.lat(), a.lon(), journeys.coverageSpeed(e.getValue()), 0, top(e.getValue()))));
        List<Source> sources = Stream.concat(covering, fastest.entrySet().stream().filter(e -> own.containsKey(e.getKey()))
                .map(e -> new Source(own.get(e.getKey()).position().lat(), own.get(e.getKey()).position().lon(),
                        journeys.coverageSpeed(e.getValue()), turnout.meanSeconds(own.get(e.getKey())), top(e.getValue()))))
                .sorted(Comparator.comparingDouble(Source::lat).thenComparingDouble(Source::lon)).toList();
        return routing.coverage(userId, sources, 60 * minutes);
    }

    private double top(VehicleType type) {
        double top = journeys.topSpeed(type, true);
        return top == Double.MAX_VALUE ? 0 : top * journeys.serverSpeed();
    }
}
