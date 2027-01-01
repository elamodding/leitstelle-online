package de.leitstellelive.buildings;

import de.leitstellelive.buildings.BuildingService.Building;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Welche Leitstelle für welche Wache zuständig ist. */
public final class Centers {

    private Centers() {
    }

    /** Fertige Leitstellen, auch die in einer Berufsfeuerwehr. */
    public static List<Building> of(List<Building> buildings) {
        return buildings.stream().filter(b -> b.control() != null && !b.unfinished()).toList();
    }

    /**
     * Welche Leitstelle je Gebäude eines Spielers die Arbeit macht. Ohne Festlegung gehört eine Wache zur nächsten. Solange dort noch
     * niemand fertig ausgebildet ist, vertritt sie die nächste, in der jemand arbeitet. Ohne Leitstelle bleibt das Ergebnis leer.
     */
    public static Map<Long, Long> assignments(List<Building> buildings) {
        List<Building> centers = of(buildings);
        Instant now = Instant.now();
        List<Building> manned = centers.stream()
                .filter(c -> c.control().dispatchers().stream().anyMatch(d -> !d.trainedAt().isAfter(now))).toList();
        Map<Long, Long> result = new HashMap<>();
        for (Building b : buildings) {
            if (b.centerId() != null && centers.stream().anyMatch(c -> c.id() == b.centerId())) {
                result.put(b.id(), b.centerId());
            } else {
                (manned.isEmpty() ? centers : manned).stream()
                        .min(Comparator.<Building>comparingDouble(c -> distance(b, c)).thenComparing(Building::id))
                        .ifPresent(c -> result.put(b.id(), c.id()));
            }
        }
        return result;
    }

    /** Nur zum Vergleichen, dafür reicht eine ebene Rechnung. */
    private static double distance(Building a, Building b) {
        double x = (a.lon() - b.lon()) * Math.cos(Math.toRadians(a.lat()));
        double y = a.lat() - b.lat();
        return x * x + y * y;
    }
}
