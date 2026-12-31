package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.StreamSupport;

/**
 * Wofür ein Gebäude bei der Auswahl von Einsätzen zählt.
 *
 * @param types      Schlüssel des Gebäudetyps und derer, für die es dank Erweiterungen mitzählt
 * @param extensions gebaute Erweiterungen, die eigene Einsätze bringen können
 */
record StationProfile(Set<String> types, Set<String> extensions) {

    /** Alles, was das Gebäude kann. Danach richtet sich, welche Einsätze ein Spieler überhaupt bekommt. */
    static StationProfile of(Building building, Catalog catalog) {
        BuildingType type = catalog.buildingType(building.typeId());
        Set<String> types = new HashSet<>(Set.of(type.key()));
        type.extensions().stream().filter(e -> e.countsAs() != null && building.extensions().contains(e.key()))
                .forEach(e -> types.add(e.countsAs()));
        return new StationProfile(types, Set.copyOf(building.extensions()));
    }

    /** Welche Einsätze bei diesem Gebäude entstehen. Eine aktive Spezialisierung lässt nur ihre eigenen zu. */
    static StationProfile generating(Building building, Catalog catalog) {
        List<Extension> all = catalog.buildingType(building.typeId()).extensions();
        String only = all.stream().filter(e -> e.key().equals(building.specialization()))
                .map(Extension::specialization).findFirst().orElse(null);
        if (only == null) {
            return of(building, catalog);
        }
        Set<String> types = new HashSet<>();
        all.stream().filter(e -> e.key().equals(only) && e.countsAs() != null).forEach(e -> types.add(e.countsAs()));
        return new StationProfile(types, Set.of(only));
    }

    /** Verlangt eine Vorlage eine Erweiterung, zählt nur die. Sonst muss der Gebäudetyp passen. */
    boolean suits(JsonNode unlock) {
        return unlock.path("extensions").isEmpty() ? isNamed(unlock) : hasExtension(unlock);
    }

    /** Nennt die Vorlage diesen Gebäudetyp? */
    boolean isNamed(JsonNode unlock) {
        return types.stream().anyMatch(t -> isNamed(unlock, t));
    }

    static boolean isNamed(JsonNode unlock, String type) {
        return unlock.path("buildings").has(type) || isOneOf(unlock, type);
    }

    /** Von diesen Gebäuden genügt eines, zum Beispiel Ortsverband oder Feuerwache. */
    static List<String> anyOf(JsonNode unlock) {
        return StreamSupport.stream(unlock.path("anyBuildings").spliterator(), false).map(JsonNode::asText).toList();
    }

    private static boolean isOneOf(JsonNode unlock, String type) {
        return anyOf(unlock).contains(type);
    }

    static boolean hasAny(JsonNode unlock, List<StationProfile> buildings) {
        return unlock.path("anyBuildings").isEmpty() || buildings.stream().anyMatch(b -> b.types.stream().anyMatch(t -> isOneOf(unlock, t)));
    }

    private boolean hasExtension(JsonNode unlock) {
        return StreamSupport.stream(unlock.path("extensions").spliterator(), false)
                .anyMatch(e -> extensions.contains(e.asText()));
    }

    /**
     * Hat der Spieler die Gebäude, Erweiterungen und Fahrzeuge für eine Vorlage?
     *
     * @param vehicleCount eigene Fahrzeuge der Organisation, zu der die Vorlage gehört
     */
    static boolean isUnlocked(JsonNode unlock, List<StationProfile> buildings, int vehicleCount) {
        if (vehicleCount < unlock.path("vehicles").asInt(0)
                || !unlock.path("extensions").isEmpty() && buildings.stream().noneMatch(b -> b.hasExtension(unlock))
                || !hasAny(unlock, buildings)) {
            return false;
        }
        Map<String, Integer> counts = new HashMap<>();
        buildings.forEach(b -> b.types.forEach(t -> counts.merge(t, 1, Integer::sum)));
        return StreamSupport.stream(((Iterable<Map.Entry<String, JsonNode>>) () -> unlock.path("buildings").fields())
                .spliterator(), false).allMatch(e -> counts.getOrDefault(e.getKey(), 0) >= e.getValue().asInt());
    }
}
