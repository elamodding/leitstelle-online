package de.leitstellelive.statistics;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.routing.RoutingClient.Coverage;
import de.leitstellelive.routing.RoutingClient.Source;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.VehicleRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** Gebietsabdeckung: was die Fahrzeuge erreichen, die gerade einsatzbereit auf ihren Wachen stehen. */
@Service
class CoverageService {

    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final MissionService missions;
    private final RoutingClient routing;

    CoverageService(BuildingService buildings, VehicleRepository vehicles, Catalog catalog, MissionService missions,
                    RoutingClient routing) {
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.missions = missions;
        this.routing = routing;
    }

    /** @param org nur Fahrzeuge dieser Organisation, {@code null} für alle */
    Coverage of(long userId, String org, int minutes) {
        // Je Wache zählt das schnellste Fahrzeug. Leere Wachen fallen weg und hinterlassen Lücken.
        Map<Long, Double> fastest = new TreeMap<>();
        vehicles.ofUser(userId).stream().filter(v -> v.status() == 2).forEach(v -> {
            var type = catalog.vehicleType(v.typeId());
            if (org == null || org.equals(type.org())) {
                fastest.merge(v.buildingId(), type.speedFactor(), Math::max);
            }
        });
        Map<Long, Building> own = buildings.ofUser(userId).stream()
                .collect(Collectors.toMap(Building::id, Function.identity()));
        double speed = missions.emergencySpeed();
        List<Source> sources = fastest.entrySet().stream().filter(e -> own.containsKey(e.getKey()))
                .map(e -> new Source(own.get(e.getKey()).position().lat(), own.get(e.getKey()).position().lon(),
                        speed * e.getValue()))
                .sorted(Comparator.comparingDouble(Source::lat).thenComparingDouble(Source::lon)).toList();
        return routing.coverage(userId, sources, 60 * minutes);
    }
}
