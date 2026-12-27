package de.leitstellelive.geo;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Echte Orte aus OpenStreetMap, an denen Einsätze entstehen. Der Import ordnet sie zu ({@code PoiKinds} im Routing-Modul).
 * Die Bezeichnung steht in der Adresse, wenn der Ort keinen öffentlichen Namen hat.
 */
public enum Poi {
    SCHOOL("Schule"), KINDERGARTEN("Kindergarten"), UNIVERSITY("Hochschule"), HOSPITAL_SITE("Krankenhaus"), NURSING_HOME("Pflegeheim"),
    DOCTORS("Arztpraxis"), PHARMACY("Apotheke"), FUEL("Tankstelle"), SUPERMARKET("Supermarkt"), SHOP("Geschäft"), MALL("Kaufhaus"),
    RESTAURANT("Gaststätte"), NIGHTCLUB("Diskothek"), HOTEL("Hotel"), BANK("Bank"), OFFICE("Bürogebäude"), STATION("Bahnhof"),
    SUBWAY("U-Bahnhof"), RAILWAY("Bahnstrecke"), TRAM("Straßenbahn"), CROSSING("Bahnübergang"), BUS_STOP("Bushaltestelle"),
    AIRPORT("Flugplatz"), INDUSTRY("Industriegebiet"), WAREHOUSE("Lagerhalle"), WORKSHOP("Werkstatt"), RECYCLING("Recyclinghof"),
    WATERWORKS("Wasserwerk"), WASTEWATER("Kläranlage"), SUBSTATION("Umspannwerk"), WINDTURBINE("Windrad"), SOLAR("Solarpark"),
    BIOGAS("Biogasanlage"), TOWER("Turm"), FARM("Bauernhof"), FIELD("Feld"), FOREST("Wald"), MOOR("Moor"), PARK("Park"),
    ALLOTMENTS("Kleingartenanlage"), PLAYGROUND("Spielplatz"), SPORTS("Sportanlage"), STADIUM("Stadion"), SWIMMING("Schwimmbad"),
    CHURCH("Kirche"), MOTORWAY("Autobahn"), TUNNEL("Tunnel"), BRIDGE("Brücke"), CONSTRUCTION("Baustelle"), PARKING("Parkplatz"),
    GARAGE("Parkhaus"), VENUE("Veranstaltungsort"), TOWNHALL("Rathaus"), MUSEUM("Museum"), CAMPING("Campingplatz"), VET("Tierarztpraxis"),
    ANIMAL_SHELTER("Tierheim"), QUARRY("Steinbruch"), HIGHRISE("Hochhaus"), DYKE("Deich"), SQUARE("Marktplatz"),
    FIRE_STATION("Feuerwehrhaus");

    private static final Map<String, Poi> BY_KEY = Arrays.stream(values()).collect(Collectors.toMap(Enum::name, p -> p));

    private final String label;

    Poi(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static boolean isKind(String key) {
        return BY_KEY.containsKey(key);
    }

    /** Strecken und Landschaften haben keine Hausnummer. */
    public boolean outdoors() {
        return switch (this) {
            case RAILWAY, TRAM, FIELD, FOREST, MOOR, MOTORWAY, TUNNEL, BRIDGE, DYKE, WINDTURBINE, SOLAR, QUARRY, CROSSING -> true;
            default -> false;
        };
    }
}
