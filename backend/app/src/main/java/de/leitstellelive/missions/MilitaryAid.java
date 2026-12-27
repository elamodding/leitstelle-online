package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Bundeswehr im Inneren: Zu zivilen Einsätzen kommt sie erst nach einem Antrag auf Amtshilfe. Und mehrere Fahrzeuge einer
 * Kaserne fahren mit den Feldjägern als Kolonne.
 */
@Component
class MilitaryAid {

    static final String ORG = "bundeswehr";
    private static final String LIAISON = "verbindungskommando";
    private static final int MIN_CONVOY = 3;
    /** Abstand der Fahrzeuge einer Kolonne. */
    private static final int GAP_SECONDS = 3;

    /** Ein Fahrzeug auf Anfahrt. */
    record Ride(Vehicle vehicle, Route route, Instant depart) {
    }

    private final Catalog catalog;
    private final BuildingService buildings;
    private final GameSettings settings;

    MilitaryAid(Catalog catalog, BuildingService buildings, GameSettings settings) {
        this.catalog = catalog;
        this.buildings = buildings;
        this.settings = settings;
    }

    /** Such- und Rettungshubschrauber starten ohne Antrag, sie sind für den Notfall da. */
    boolean needsAid(Mission mission, Vehicle vehicle) {
        VehicleType type = catalog.vehicleType(vehicle.typeId());
        return type.org().equals(ORG) && !type.callsignGroup().equals("sar") && !mission.org().equals(ORG);
    }

    /** So lange dauert die Genehmigung, wenn noch niemand einen Antrag gestellt hat. */
    Duration approval(long userId, Mission mission) {
        String key = mission.major() || mission.global() || mission.allianceId() != null ? "aid.majorSeconds"
                : hasLiaison(userId) ? "aid.liaisonSeconds" : "aid.seconds";
        return Duration.ofSeconds(settings.getLong(key));
    }

    private boolean hasLiaison(long userId) {
        return buildings.ofUser(userId).stream().anyMatch(b -> b.extensions().contains(LIAISON));
    }

    /** Neue Route und Abfahrt aller Fahrzeuge, die in einer Kolonne fahren. */
    Map<Long, Ride> convoys(List<Ride> rides) {
        double faster = settings.getDouble("aid.convoySpeed");
        Map<Long, Ride> result = new HashMap<>();
        if (faster <= 1) {
            return result;
        }
        Map<Long, List<Ride>> perStation = rides.stream().filter(r -> {
            VehicleType type = catalog.vehicleType(r.vehicle.typeId());
            return type.org().equals(ORG) && !type.isAirborne() && r.vehicle.atStation();
        }).collect(Collectors.groupingBy(r -> r.vehicle.buildingId()));
        for (List<Ride> group : perStation.values()) {
            if (group.size() < MIN_CONVOY || group.stream().noneMatch(this::leads)) {
                continue;
            }
            List<Ride> order = new ArrayList<>(group);
            order.sort(Comparator.comparing((Ride r) -> !leads(r)).thenComparing(r -> r.vehicle.id()));
            long slowest = order.stream().mapToLong(r -> r.route.timeMs()).max().orElseThrow();
            double together = Math.max(1, slowest / faster);
            Instant depart = order.stream().map(Ride::depart).max(Comparator.naturalOrder()).orElseThrow();
            for (int i = 0; i < order.size(); i++) {
                Ride ride = order.get(i);
                result.put(ride.vehicle.id(), new Ride(ride.vehicle, ride.route.faster(ride.route.timeMs() / together),
                        depart.plusSeconds((long) i * GAP_SECONDS)));
            }
        }
        return result;
    }

    private boolean leads(Ride ride) {
        return catalog.vehicleType(ride.vehicle.typeId()).capabilities().path("escort").asInt() > 0;
    }
}
