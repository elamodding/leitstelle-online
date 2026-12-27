package de.leitstellelive.medals;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Themen für Einsatzmedaillen. Ein Einsatz gehört dazu, wenn in seinem Stichwort ein Wort so beginnt. Mit {@code *} davor darf es auch mitten im
 * Wort stehen, mit {@code =} davor zählt nur das ganze Wort.
 */
enum Topic {
    FLOOD("hochwasser, überflut, überschwemm, deich, starkregen, wasser im, sandsack, *flut", 10, 75, 300, 1000),
    FOREST("*waldbrand, flächenbrand, vegetationsbrand, böschungsbrand, moorbrand, feldbrand, wiesenbrand", 5, 40, 150, 500),
    STORM("sturm, orkan, unwetter, =baum, bäume, umgestürzt, abgedeckt, tornado", 10, 75, 300, 1000),
    WINTER("schnee, lawine, glatteis, eisfläche, =eis, eisregen, eisschollen, eingeschneit", 5, 50, 200, 750),
    ROAD("*unfall", 10, 100, 500, 2000),
    RAIL("bahn, *bahnhof, gleis, s bahn, u bahn, güterzug, regionalzug, personenzug, straßenbahn, =lok, lokführer, lokomotive", 10, 75, 300, 1000),
    COLLAPSE("*einsturz, *eingestürzt, trümmer, erdrutsch, *verschüttet, *explosion", 5, 40, 150, 500),
    HAZMAT("gefahrgut, gefahrstoff, chemi, säure, ammoniak, *chlorgas, =gas, gasgeruch, gasleitung, gasunglück, gasexplosion, *dämpfe, *austritt", 5, 40, 150, 500),
    HEIGHT("*höhenrett, *absturz, *abgestürzt, kletter, gerüst, seilbahn, windrad, =dach, fassade", 5, 40, 150, 500),
    HEART("reanimation, herz, brustschmerz, bewusstlos, wiederbelebung, schlaganfall", 10, 75, 300, 1000),
    CHILD("kind, kinder, baby, säugling, schüler, neugeboren, frühchen, frühgeburt", 10, 75, 300, 1000),
    ANIMAL("=tier, =tiere, tierklinik, katze, hund, pferd, kuh, kühe, =schwan, schwäne, =reh, =rehe, rehkitz, rind, kalb, schaf, bienen, schlange, igel, vogel", 10, 50, 200, 750),
    SEARCH("*vermisst, =suche, suchkette, *personensuche", 5, 40, 150, 500),
    PARTY("volksfest, stadtfest, schützenfest, musikfest, straßenfest, *festival, *konzert, karneval, weihnachtsmarkt, jahrmarkt, kirmes, stadion, fußball, marathon, "
            + "*demonstration, sanitätsdienst, theaterwache, *absichern", 10, 75, 300, 1000),
    POWER("*stromausfall, *notstrom, strom, *beleuchtung, netzersatz", 5, 40, 150, 500),
    CRIME("einbruch, *einbrecher, *dieb, *diebstahl, raub, *überfall, *schmuggel", 10, 75, 300, 1000),
    AIR("*flugzeug, flughafen, ballon, drohne, gleitschirm, fallschirm", 5, 40, 150, 500),
    FARM("*scheune, bauernhof, *stall, landwirt, traktor, mähdrescher, heu, stroh, silo, acker", 5, 40, 150, 500),
    SHIP("*schiff, boot, *boot, *yacht, *kutter, fähre, segler, frachter", 5, 50, 200, 750),
    HOUSE("*brand, brennt, brennen, brennend, rauch", 25, 250, 1500, 10_000);

    final String words;
    final long[] targets;

    Topic(String words, long... targets) {
        this.words = words;
        this.targets = targets;
    }

    /** Kleinbuchstaben, alles andere wird zu Lücken. So findet „s bahn“ auch „S-Bahn“. */
    static String plain(String keyword) {
        return " " + keyword.toLowerCase(Locale.GERMAN).replaceAll("[^\\p{L}\\d]+", " ").strip() + " ";
    }

    /** @param words durch Kommas getrennt @return Suchtexte für {@link #plain} */
    static List<String> terms(String words) {
        return Arrays.stream(words.split(",")).map(String::strip).filter(w -> !w.isEmpty()).map(w -> {
            String word = plain(w).strip();
            return word.isEmpty() ? "" : switch (w.charAt(0)) {
                case '*' -> word;
                case '=' -> " " + word + " ";
                default -> " " + word;
            };
        }).filter(w -> !w.isEmpty()).toList();
    }
}
