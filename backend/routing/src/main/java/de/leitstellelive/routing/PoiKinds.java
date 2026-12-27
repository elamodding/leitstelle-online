package de.leitstellelive.routing;

import com.graphhopper.reader.ReaderElement;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ordnet Schulen, Tankstellen, Bahnhöfe, Wälder und andere echte Orte aus OpenStreetMap den Arten zu, die Einsatzvorlagen
 * nennen. Die Arten stehen gleichlautend in {@code Poi} im Spiel.
 */
final class PoiKinds {

    /** Strecken: Von ihnen zählen viele Punkte. */
    private static final Set<String> LINES = Set.of("MOTORWAY", "RAILWAY", "TRAM", "DYKE");
    /** Große Flächen: Einzelne Punkte am Rand genügen, sie liegen dafür verteilt. */
    private static final Set<String> AREAS = Set.of("FOREST", "FIELD", "MOOR", "TRAINING_AREA");
    /** Davon gibt es sehr viele, ein Ort je Rasterzelle genügt. */
    private static final Set<String> COMMON = Set.of("FOREST", "FIELD", "MOOR", "PARKING", "BUS_STOP", "RAILWAY", "TRAM", "MOTORWAY", "DYKE",
            "PLAYGROUND", "WINDTURBINE", "TOWER", "TRAINING_AREA", "HARBOUR", "CAVE");
    /**
     * Nur öffentliche Einrichtungen und Landschaften behalten ihren Namen. In einem erfundenen Einsatz soll kein Geschäft
     * und kein Betrieb genannt werden. Militärische Orte, Gefängnisse und Grenzübergänge bleiben immer ohne Namen.
     */
    private static final Set<String> NAMED = Set.of("SCHOOL", "KINDERGARTEN", "UNIVERSITY", "HOSPITAL_SITE", "STATION", "SUBWAY", "AIRPORT",
            "FOREST", "MOOR", "PARK", "CHURCH", "STADIUM", "SWIMMING", "MOTORWAY", "MUSEUM", "SQUARE", "FIRE_STATION", "LOCK",
            "POLICE_STATION", "RESCUE_STATION", "THW_SITE", "WATER_RESCUE", "MOUNTAIN_RESCUE");

    private static final Map<String, String> AMENITIES = Map.ofEntries(Map.entry("school", "SCHOOL"), Map.entry("kindergarten", "KINDERGARTEN"),
            Map.entry("childcare", "KINDERGARTEN"), Map.entry("university", "UNIVERSITY"), Map.entry("college", "UNIVERSITY"),
            Map.entry("research_institute", "UNIVERSITY"), Map.entry("hospital", "HOSPITAL_SITE"), Map.entry("clinic", "DOCTORS"),
            Map.entry("nursing_home", "NURSING_HOME"), Map.entry("doctors", "DOCTORS"), Map.entry("dentist", "DOCTORS"),
            Map.entry("pharmacy", "PHARMACY"), Map.entry("fuel", "FUEL"), Map.entry("restaurant", "RESTAURANT"), Map.entry("pub", "RESTAURANT"),
            Map.entry("bar", "RESTAURANT"), Map.entry("cafe", "RESTAURANT"), Map.entry("fast_food", "RESTAURANT"),
            Map.entry("biergarten", "RESTAURANT"), Map.entry("nightclub", "NIGHTCLUB"), Map.entry("bank", "BANK"),
            Map.entry("bus_station", "BUS_STOP"), Map.entry("recycling", "RECYCLING"), Map.entry("theatre", "VENUE"), Map.entry("cinema", "VENUE"),
            Map.entry("events_venue", "VENUE"), Map.entry("exhibition_centre", "VENUE"), Map.entry("conference_centre", "VENUE"),
            Map.entry("community_centre", "VENUE"), Map.entry("townhall", "TOWNHALL"), Map.entry("library", "MUSEUM"),
            Map.entry("veterinary", "VET"), Map.entry("animal_shelter", "ANIMAL_SHELTER"), Map.entry("marketplace", "SQUARE"),
            Map.entry("fire_station", "FIRE_STATION"), Map.entry("police", "POLICE_STATION"), Map.entry("prison", "PRISON"), Map.entry("ferry_terminal", "HARBOUR"));
    /** Nur zum Einblenden auf der Karte, Einsätze entstehen dort nicht. */
    private static final Map<String, String> RESCUE = Map.of("ambulance_station", "RESCUE_STATION", "water_rescue", "WATER_RESCUE", "water_rescue_station", "WATER_RESCUE",
            "mountain_rescue", "MOUNTAIN_RESCUE", "disaster_response", "THW_SITE");
    private static final Map<String, String> SHOPS = Map.of("supermarket", "SUPERMARKET", "mall", "MALL", "department_store", "MALL",
            "car_repair", "WORKSHOP", "car", "WORKSHOP");
    private static final Map<String, String> TOURISM = Map.of("hotel", "HOTEL", "hostel", "HOTEL", "guest_house", "HOTEL", "motel", "HOTEL",
            "museum", "MUSEUM", "camp_site", "CAMPING", "caravan_site", "CAMPING", "theme_park", "THEME_PARK", "zoo", "THEME_PARK");
    private static final Map<String, String> LEISURE = Map.of("park", "PARK", "playground", "PLAYGROUND", "sports_centre", "SPORTS",
            "sports_hall", "SPORTS", "pitch", "SPORTS", "stadium", "STADIUM", "swimming_area", "SWIMMING", "water_park", "SWIMMING", "marina", "HARBOUR");
    private static final Map<String, String> LANDUSE = Map.ofEntries(Map.entry("industrial", "INDUSTRY"), Map.entry("landfill", "RECYCLING"),
            Map.entry("farmyard", "FARM"), Map.entry("farmland", "FIELD"), Map.entry("meadow", "FIELD"), Map.entry("forest", "FOREST"),
            Map.entry("allotments", "ALLOTMENTS"), Map.entry("construction", "CONSTRUCTION"), Map.entry("quarry", "QUARRY"),
            Map.entry("harbour", "HARBOUR"), Map.entry("port", "HARBOUR"));
    private static final Map<String, String> MILITARY = Map.of("barracks", "BARRACKS", "base", "BARRACKS", "training_area", "TRAINING_AREA",
            "range", "TRAINING_AREA", "airfield", "MILITARY_AIRFIELD");
    private static final Set<String> LIFTS = Set.of("gondola", "cable_car", "chair_lift", "mixed_lift");
    private static final Map<String, String> MAN_MADE = Map.of("works", "INDUSTRY", "water_works", "WATERWORKS", "wastewater_plant", "WASTEWATER",
            "mast", "TOWER", "tower", "TOWER", "chimney", "TOWER", "dyke", "DYKE", "bridge", "BRIDGE");
    private static final Set<String> BIG_ROADS = Set.of("motorway", "trunk", "primary", "secondary", "tertiary");
    private static final Set<String> HOMES = Set.of("nursing_home", "assisted_living", "group_home");
    private static final Set<String> VENUES = Set.of("theatre", "cinema");

    record Poi(String kind, String name) {
    }

    private PoiKinds() {
    }

    static boolean isLine(String kind) {
        return LINES.contains(kind);
    }

    static boolean isArea(String kind) {
        return AREAS.contains(kind);
    }

    static boolean isCommon(String kind) {
        return COMMON.contains(kind);
    }

    /** Ampeln sind keine Einsatzorte, an ihnen halten Fahrzeuge ohne Blaulicht. */
    static final String SIGNAL = "SIGNAL";

    /** Leer bei allem, was das Spiel nicht braucht. */
    static Poi of(ReaderElement e) {
        if (!e.hasTags() || "yes".equals(e.getTag("disused", "")) || "yes".equals(e.getTag("abandoned", ""))) {
            return null;
        }
        String kind = kind(e);
        if (kind == null) {
            return null;
        }
        String name = !NAMED.contains(kind) ? "" : kind.equals("MOTORWAY") ? e.getTag("ref", "").split(";")[0] : e.getTag("name", "");
        return new Poi(kind, name.trim());
    }

    private static String kind(ReaderElement e) {
        // Zuerst, denn Militärgelände trägt oft zugleich Angaben wie Wald oder Flugplatz.
        if (!e.getTag("military", "").isEmpty() || e.getTag("landuse", "").equals("military")) {
            return MILITARY.get(e.getTag("military", ""));
        }
        String kind = AMENITIES.get(e.getTag("amenity", ""));
        if (kind != null) {
            // Einzelne Altglascontainer sind kein Recyclinghof.
            return kind.equals("RECYCLING") && !"centre".equals(e.getTag("recycling_type", "")) ? null : kind;
        }
        kind = RESCUE.get(e.getTag("emergency", ""));
        if (kind != null) {
            return kind;
        }
        String amenity = e.getTag("amenity", "");
        if (isThw(e, amenity)) {
            return "THW_SITE";
        }
        if (amenity.equals("social_facility") && HOMES.contains(e.getTag("social_facility", ""))) {
            return "NURSING_HOME";
        }
        if (amenity.equals("place_of_worship")) {
            return Set.of("", "christian").contains(e.getTag("religion", "")) ? "CHURCH" : null;
        }
        if (amenity.equals("parking")) {
            return Set.of("underground", "multi-storey").contains(e.getTag("parking", "")) ? "GARAGE"
                    : "private".equals(e.getTag("access", "")) || "street_side".equals(e.getTag("parking", "")) ? null : "PARKING";
        }
        String shop = e.getTag("shop", "");
        if (!shop.isEmpty() && !Set.of("no", "vacant").contains(shop)) {
            return SHOPS.getOrDefault(shop, "SHOP");
        }
        for (var group : List.of(Map.entry("tourism", TOURISM), Map.entry("leisure", LEISURE))) {
            kind = group.getValue().get(e.getTag(group.getKey(), ""));
            if (kind != null) {
                return kind;
            }
        }
        if (e.getTag("leisure", "").equals("swimming_pool") && Set.of("yes", "public", "customers", "permissive").contains(e.getTag("access", ""))) {
            return "SWIMMING";
        }
        kind = traffic(e);
        if (kind != null) {
            return kind;
        }
        kind = energy(e);
        if (kind != null) {
            return kind;
        }
        kind = MAN_MADE.get(e.getTag("man_made", ""));
        if (kind != null) {
            return kind;
        }
        if (!e.getTag("craft", "").isEmpty()) {
            return "WORKSHOP";
        }
        if (!e.getTag("office", "").isEmpty()) {
            return "OFFICE";
        }
        kind = building(e);
        if (kind != null) {
            return kind;
        }
        if (e.getTag("natural", "").equals("wood")) {
            return "FOREST";
        }
        if (e.getTag("natural", "").equals("wetland")) {
            return Set.of("bog", "fen").contains(e.getTag("wetland", "")) ? "MOOR" : null;
        }
        if (e.getTag("natural", "").equals("cave_entrance")) {
            return "CAVE";
        }
        if (e.getTag("place", "").equals("square") && !e.getTag("name", "").isEmpty()) {
            return "SQUARE";
        }
        return LANDUSE.get(e.getTag("landuse", ""));
    }

    /** Ortsverbände sind uneinheitlich eingetragen, meist als Behörde oder Rettungsorganisation mit THW im Namen. */
    private static boolean isThw(ReaderElement e, String amenity) {
        if (e.getTag("emergency_service", "").equals("technical")) {
            return true;
        }
        String who = e.getTag("name", "") + " " + e.getTag("operator", "");
        return (!e.getTag("office", "").isEmpty() || amenity.equals("emergency_service")) && (who.contains("THW") || who.contains("Technisches Hilfswerk"));
    }

    private static String traffic(ReaderElement e) {
        String rail = e.getTag("railway", "");
        String highway = e.getTag("highway", "");
        boolean tunnel = "yes".equals(e.getTag("tunnel", ""));
        switch (rail) {
            case "station", "halt" -> {
                return "subway".equals(e.getTag("station", "")) ? "SUBWAY" : "STATION";
            }
            case "tram_stop", "tram" -> {
                return tunnel ? null : "TRAM";
            }
            case "level_crossing" -> {
                return "CROSSING";
            }
            // Nebengleise und Tunnel erreicht die Feuerwehr schlecht.
            case "rail", "light_rail" -> {
                return tunnel || !e.getTag("service", "").isEmpty() ? null : "RAILWAY";
            }
            default -> {
            }
        }
        if (e.getTag("aeroway", "").equals("aerodrome")) {
            return "AIRPORT";
        }
        if (e.getTag("barrier", "").equals("border_control")) {
            return "BORDER";
        }
        if (e.getTag("lock", "").equals("yes") || e.getTag("waterway", "").equals("lock_gate")) {
            return "LOCK";
        }
        if (LIFTS.contains(e.getTag("aerialway", ""))) {
            return "CABLE_CAR";
        }
        if (highway.equals("traffic_signals")) {
            return SIGNAL;
        }
        if (highway.equals("rest_area") || highway.equals("services")) {
            return "REST_AREA";
        }
        if (highway.equals("bus_stop")) {
            return "BUS_STOP";
        }
        if (BIG_ROADS.contains(highway)) {
            return tunnel ? "TUNNEL" : highway.equals("motorway") ? "MOTORWAY" : "yes".equals(e.getTag("bridge", "")) ? "BRIDGE" : null;
        }
        return null;
    }

    private static String energy(ReaderElement e) {
        return switch (e.getTag("power", "")) {
            case "substation" -> Set.of("transmission", "distribution").contains(e.getTag("substation", "")) ? "SUBSTATION" : null;
            case "generator" -> "wind".equals(e.getTag("generator:source", "")) ? "WINDTURBINE" : null;
            case "plant" -> switch (e.getTag("plant:source", "")) {
                case "solar" -> "SOLAR";
                case "biogas", "biomass" -> "BIOGAS";
                case "wind" -> null;
                default -> "INDUSTRY";
            };
            default -> null;
        };
    }

    private static String building(ReaderElement e) {
        String building = e.getTag("building", "");
        if (building.isEmpty()) {
            return null;
        }
        String levels = e.getTag("building:levels", "");
        if (levels.matches("\\d{2}") && !levels.startsWith("0")) {
            return "HIGHRISE";
        }
        return building.equals("warehouse") ? "WAREHOUSE" : VENUES.contains(building) ? "VENUE" : null;
    }
}
