package de.leitstellelive.medals;

import de.leitstellelive.medals.MedalPlan.Medal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Alle Auszeichnungen des Spiels, in der Reihenfolge der Anzeige. */
public record MedalPlan(List<Medal> medals) {

    /** Wofür es eine Auszeichnung gibt. Gezählt wird alles seit der Registrierung. */
    public enum Metric {
        /** Abgeschlossene eigene Einsätze, ohne die der Disponenten. Mit Organisation nur deren Einsätze. */
        MISSIONS,
        /** Einsätze anderer, zu denen eigene Fahrzeuge gefahren sind. */
        HELPED,
        /** Großlagen des Verbunds und für alle Spieler, bei denen eigene Fahrzeuge waren. */
        MAJORS,
        /** Eigene Einsätze, die der Spieler für den Verbund freigegeben hat. */
        SHARED,
        /** Personen in eigenen abgeschlossenen Einsätzen. */
        PERSONS,
        /** Richtig eingestufte Notrufe. */
        CALLS,
        /** Meiste Einsätze an einem Tag. */
        BEST_DAY,
        /** Längste Reihe von Tagen mit mindestens einem Einsatz. */
        STREAK,
        /** Tage seit der Registrierung. */
        MEMBER_DAYS,
        /** Tage im jetzigen Verbund. */
        ALLIANCE_DAYS,
        /** Punkte für den Rang. */
        POINTS,
        /** Eigene Gebäude zur selben Zeit. */
        BUILDINGS,
        /** Eigene Fahrzeuge zur selben Zeit. */
        VEHICLES,
        /** Eigenes Personal zur selben Zeit. */
        STAFF,
        /** Verschiedene Organisationen mit eigenen Fahrzeugen. */
        ORGS,
        /** Tage mit mindestens einem eigenen Einsatz. Mit Organisation nur deren Einsätze. */
        DUTY_DAYS,
        /** Eigene Einsätze, die zwischen 22 und 6 Uhr zu Ende gingen. */
        NIGHTS,
        /** Eigene Einsätze an Samstagen und Sonntagen. */
        WEEKENDS,
        /** Eigene Einsätze an Weihnachten (24. bis 26.12.), Silvester und Neujahr. */
        HOLIDAYS,
        /** Eigene Absicherungen, die Fahrzeuge für längere Zeit gebunden haben. */
        GUARDS,
        /** Eigene Verfolgungsfahrten. */
        CHASES,
        /** Behandelte Patienten in eigenen Einsätzen. */
        PATIENTS,
        /** Festgenommene in eigenen Einsätzen. */
        PRISONERS,
        /** Verschiedene Einsatzstichworte. */
        VARIETY,
        /** Einsätze aus Verbandsevents, eigene und fremde. */
        EVENTS,
        /** Wie oft der Spieler Belohnungen für Missionen abgeholt hat. */
        QUESTS,
        /** Eigenes Personal mit mindestens einem Lehrgang. */
        TRAINED,
        /** Meiste Einsätze einer einzelnen Kraft. */
        VETERAN,
        /** Freunde im Spiel. */
        FRIENDS,
        /** Nur von Hand durch das Team. */
        MANUAL
    }

    public enum Shape { CROSS, STAR, SHIELD, ROUND, MALTESE, PIN, SUN, CLASP }

    /** Bild in der Mitte. */
    public enum Symbol { PLUS, FLAME, PULSE, BADGE, GEAR, WAVE, PEAK, ANCHOR, EAGLE, KEY, BOLT, HOOK, TREE, WIND, SNOW, ROAD, RAIL, HEART, PAW, LENS, DROP, ROPE, TICKET, PLANE, BARN, HOUSE, MOON,
        CALENDAR, HAND, STAR, CROWN, LAUREL, BOOK, PHONE, BRICK }

    public enum Metal {
        BRONZE("Bronze"), SILVER("Silber"), GOLD("Gold"), PLATINUM("Platin");

        final String label;

        Metal(String label) {
            this.label = label;
        }
    }

    /**
     * @param key     bleibt für immer gleich, daran hängen die verliehenen Auszeichnungen
     * @param org     nur bei {@link Metric#MISSIONS} und {@link Metric#DUTY_DAYS}, sonst {@code null}
     * @param ribbon  Farbe des Bands, zum Beispiel {@code #e3121b}
     * @param stripe  Farbe der Streifen im Band, {@code null} für Weiß
     * @param symbol  Bild in der Mitte, {@code null} für ein Kreuz
     * @param words   nur bei {@link Metric#MISSIONS}: Es zählen Einsätze, deren Stichwort eins davon enthält, siehe {@link Topic}. {@code null} für alle
     * @param credits einmalig beim Verleihen
     */
    public record Medal(String key, String name, String text, Metric metric, String org, long target, Shape shape, Metal metal, String ribbon, long credits,
                        Symbol symbol, String stripe, String words) {

        Medal(String key, String name, String text, Metric metric, String org, long target, Shape shape, Metal metal, String ribbon, long credits) {
            this(key, name, text, metric, org, target, shape, metal, ribbon, credits, null, null, null);
        }
    }

    /** Steigt, sobald das Spiel neue Auszeichnungen mitbringt. */
    static final int EDITION = 2;

    private static final String RED = "#e3121b";
    private static final String GOLD = "#f2b705";
    private static final String GREEN = "#3f8f4f";
    private static final String GREY = "#8a9099";
    private static final String WHITE = "#ffffff";

    private static final long[] CREDITS = {5_000, 25_000, 100_000, 250_000};
    private static final long[] FURTHER_CREDITS = {5_000, 15_000, 50_000, 150_000};
    /** Alle seit Stand 2. */
    private static final List<Medal> ADDED = added();
    static final MedalPlan DEFAULT = new MedalPlan(Stream.concat(defaults().stream(), ADDED.stream()).toList());

    /** Eigene Auszeichnungen des Teams bleiben, dazu kommen einmal die neuen des Spiels. */
    MedalPlan extended() {
        Set<String> known = medals.stream().map(Medal::key).collect(Collectors.toSet());
        return new MedalPlan(Stream.concat(medals.stream(), ADDED.stream().filter(m -> !known.contains(m.key))).toList());
    }

    /**
     * Angelehnt an das, was es in Deutschland wirklich gibt: Dienstzeit-Ehrenzeichen, Einsatzmedaillen für große Lagen, Leistungsabzeichen und Ehrennadeln.
     * Gezeichnet sind sie frei, keine zeigt ein echtes Ehrenzeichen.
     */
    private static List<Medal> added() {
        List<Medal> all = new ArrayList<>();
        String served = "An %s Tagen Einsätze ";
        long[] service = {25, 40, 100, 250};
        further(all, "service-fire", "Feuerwehr-Ehrenzeichen", served + "der Feuerwehr gefahren", Metric.DUTY_DAYS, "fire", Shape.MALTESE, Symbol.FLAME, RED, WHITE, service);
        further(all, "service-ems", "Rettungsdienst-Dienstzeitspange", served + "des Rettungsdienstes gefahren", Metric.DUTY_DAYS, "ems", Shape.CLASP, Symbol.PULSE, "#f76707", WHITE, service);
        further(all, "service-police", "Polizei-Dienstauszeichnung", served + "der Landespolizei gefahren", Metric.DUTY_DAYS, "police", Shape.SUN, Symbol.BADGE, GREEN, WHITE, service);
        further(all, "service-thw", "THW-Ehrenzeichen", served + "des THW gefahren", Metric.DUTY_DAYS, "thw", Shape.PIN, Symbol.GEAR, "#5f6b7a", GOLD, service);
        further(all, "service-water", "Ehrennadel der Wasserrettung", served + "der Wasserrettung gefahren", Metric.DUTY_DAYS, "water", Shape.PIN, Symbol.WAVE, "#0b7285", RED, service);
        further(all, "service-mountain", "Ehrenzeichen der Bergrettung", served + "der Bergrettung gefahren", Metric.DUTY_DAYS, "mountain", Shape.PIN, Symbol.PEAK, GREEN, WHITE, service);
        further(all, "service-sea", "Ehrenzeichen der Seenotrettung", served + "der Seenotrettung gefahren", Metric.DUTY_DAYS, "sea", Shape.MALTESE, Symbol.ANCHOR, "#495057", RED, service);
        further(all, "service-bundeswehr", "Ehrenzeichen für Amtshilfe", served + "der Bundeswehr gefahren", Metric.DUTY_DAYS, "bundeswehr", Shape.MALTESE, Symbol.STAR, "#5c6b3a", GOLD, service);
        further(all, "service-federal-police", "Bundespolizei-Dienstauszeichnung", served + "der Bundespolizei gefahren", Metric.DUTY_DAYS, "federal-police", Shape.SUN, Symbol.EAGLE, GREY, GREEN, service);
        further(all, "service-customs", "Zoll-Dienstauszeichnung", served + "des Zolls gefahren", Metric.DUTY_DAYS, "customs", Shape.SUN, Symbol.KEY, "#2b8a3e", GOLD, service);
        further(all, "service-eod", "Ehrenzeichen der Kampfmittelräumung", served + "des Kampfmittelräumdienstes gefahren", Metric.DUTY_DAYS, "eod", Shape.CLASP, Symbol.BOLT, GOLD, "#212529", 10, 25, 50, 100);
        further(all, "service-towing", "Haken des Abschleppdienstes", served + "des Abschleppdienstes gefahren", Metric.DUTY_DAYS, "towing", Shape.CLASP, Symbol.HOOK, GOLD, "#212529", 10, 25, 50, 100);
        further(all, "service", "Treuedienst-Ehrenzeichen", "An %s Tagen im Einsatz gewesen", Metric.DUTY_DAYS, null, Shape.SUN, Symbol.LAUREL, RED, GOLD, 50, 150, 365, 1000);

        topic(all, "flood", "Einsatzmedaille Fluthilfe", "Hochwasser und überfluteten Orten", Topic.FLOOD, Shape.ROUND, Symbol.WAVE, "#0b7285", WHITE);
        topic(all, "forest", "Waldbrand-Einsatzmedaille", "Wald-, Moor- und Flächenbränden", Topic.FOREST, Shape.ROUND, Symbol.TREE, GREEN, RED);
        topic(all, "storm", "Sturm-Einsatzmedaille", "Sturm und Unwetter", Topic.STORM, Shape.ROUND, Symbol.WIND, GREY, GOLD);
        topic(all, "winter", "Schneelage-Medaille", "Schnee und Eis", Topic.WINTER, Shape.ROUND, Symbol.SNOW, "#e9ecef", RED);
        topic(all, "road", "Leistungsabzeichen Technische Hilfe", "Unfällen", Topic.ROAD, Shape.CLASP, Symbol.ROAD, "#343a40", GOLD);
        topic(all, "rail", "Einsatzzeichen Bahn", "Bahn und Gleisen", Topic.RAIL, Shape.SHIELD, Symbol.RAIL, "#343a40", RED);
        topic(all, "collapse", "Bergungszeichen", "Einstürzen, Trümmern und Verschütteten", Topic.COLLAPSE, Shape.SHIELD, Symbol.BRICK, "#a0522d", GOLD);
        topic(all, "hazmat", "Gefahrgut-Leistungsabzeichen", "Gas und gefährlichen Stoffen", Topic.HAZMAT, Shape.CLASP, Symbol.DROP, "#f76707", "#212529");
        topic(all, "height", "Höhenretterzeichen", "Einsätzen in der Höhe", Topic.HEIGHT, Shape.PIN, Symbol.ROPE, RED, "#212529");
        topic(all, "heart", "Herzretter-Medaille", "Herz- und Kreislaufnotfällen", Topic.HEART, Shape.ROUND, Symbol.HEART, WHITE, RED);
        topic(all, "child", "Schutzengel", "Kindern in Not", Topic.CHILD, Shape.STAR, Symbol.HEART, "#ffd8a8", RED);
        topic(all, "animal", "Tierretter-Plakette", "Tieren in Not", Topic.ANIMAL, Shape.ROUND, Symbol.PAW, "#a0522d", WHITE);
        topic(all, "search", "Suchmedaille", "Vermissten und Suchen", Topic.SEARCH, Shape.ROUND, Symbol.LENS, "#5c6b3a", WHITE);
        topic(all, "party", "Sicherheitswachdienst-Abzeichen", "Festen, Spielen und Versammlungen", Topic.PARTY, Shape.CLASP, Symbol.TICKET, "#cc5de8", GOLD);
        topic(all, "power", "Einsatzmedaille Stromausfall", "Stromausfällen und fehlendem Licht", Topic.POWER, Shape.ROUND, Symbol.BOLT, "#212529", GOLD);
        topic(all, "crime", "Ermittlerzeichen", "Einbruch, Diebstahl und Raub", Topic.CRIME, Shape.SHIELD, Symbol.KEY, "#343a40", GREEN);
        topic(all, "air", "Luftnotlage-Spange", "Flugzeugen, Drohnen und Ballons", Topic.AIR, Shape.CLASP, Symbol.PLANE, GREY, RED);
        topic(all, "farm", "Landhelfer", "Höfen, Ställen und Feldern", Topic.FARM, Shape.STAR, Symbol.BARN, GREEN, GOLD);
        topic(all, "ship", "Bootsnotfall-Medaille", "Booten und Schiffen in Not", Topic.SHIP, Shape.ROUND, Symbol.ANCHOR, "#0b7285", GOLD);
        topic(all, "house", "Brandmedaille", "Bränden aller Art", Topic.HOUSE, Shape.MALTESE, Symbol.HOUSE, RED, "#212529");

        further(all, "nights", "Nachteule", "%s Einsätze zwischen 22 und 6 Uhr abgeschlossen", Metric.NIGHTS, null, Shape.STAR, Symbol.MOON, "#212529", GOLD, 25, 250, 2500, 10_000);
        further(all, "weekends", "Wochenenddienst", "%s Einsätze am Wochenende abgeschlossen", Metric.WEEKENDS, null, Shape.CLASP, Symbol.CALENDAR, GREEN, WHITE, 50, 500, 5000, 20_000);
        further(all, "holidays", "Festtagsdienst", "%s Einsätze an Weihnachten, Silvester und Neujahr abgeschlossen", Metric.HOLIDAYS, null, Shape.STAR, Symbol.STAR, RED, GREEN, 10, 100, 500, 2500);
        further(all, "guards", "Wachposten", "%s Absicherungen begleitet", Metric.GUARDS, null, Shape.SHIELD, Symbol.CALENDAR, GOLD, WHITE, 5, 50, 250, 1000);
        further(all, "chases", "Bluthund", "%s Verfolgungsfahrten beendet", Metric.CHASES, null, Shape.SUN, Symbol.ROAD, GREEN, "#212529", 5, 25, 100, 500);
        further(all, "patients", "Rettungsmedaille", "%s Patienten behandelt", Metric.PATIENTS, null, Shape.ROUND, Symbol.HAND, GOLD, WHITE, 100, 1000, 10_000, 50_000);
        further(all, "prisoners", "Eiserne Acht", "%s Personen festgenommen", Metric.PRISONERS, null, Shape.SHIELD, Symbol.BADGE, GREY, "#212529", 25, 250, 1000, 5000);
        further(all, "variety", "Alleskönner", "%s verschiedene Einsatzstichworte abgeschlossen", Metric.VARIETY, null, Shape.SUN, Symbol.STAR, "#f8f9fa", RED, 50, 250, 750, 1500);
        further(all, "events", "Eventmedaille", "Bei %s Einsätzen aus Verbandsevents dabei", Metric.EVENTS, null, Shape.STAR, Symbol.CROWN, "#cc5de8", GOLD, 10, 100, 500, 2500);
        further(all, "quests", "Auftrag erfüllt", "%s-mal Belohnungen für Missionen abgeholt", Metric.QUESTS, null, Shape.PIN, Symbol.STAR, RED, WHITE, 10, 50, 250, 1000);
        further(all, "trained", "Ausbilder-Ehrenzeichen", "%s Einsatzkräfte mit Lehrgang", Metric.TRAINED, null, Shape.PIN, Symbol.BOOK, "#1c7c54", GOLD, 25, 150, 750, 3000);
        further(all, "veteran", "Alte Garde", "Eine deiner Einsatzkräfte hat %s Einsätze hinter sich", Metric.VETERAN, null, Shape.MALTESE, Symbol.LAUREL, "#a0522d", GOLD, 50, 250, 1000, 3000);
        further(all, "friends", "Freundschaftsnadel", "%s Freunde im Spiel", Metric.FRIENDS, null, Shape.PIN, Symbol.HAND, "#ffd8a8", RED, 1, 5, 15, 40);
        further(all, "points", "Leistungsspange", "%s Punkte für den Rang gesammelt", Metric.POINTS, null, Shape.CLASP, Symbol.LAUREL, RED, WHITE, 100_000, 2_500_000, 30_000_000, 250_000_000);

        // Für alle, die über die vierte Stufe hinaus sind.
        further(all, "missions-grand", "Großes Einsatzkreuz", "%s Einsätze abgeschlossen", Metric.MISSIONS, null, Shape.MALTESE, Symbol.CROWN, RED, GOLD, 75_000, 100_000, 200_000, 500_000);
        further(all, "persons-grand", "Großes Lebensretterkreuz", "%s Personen versorgt", Metric.PERSONS, null, Shape.MALTESE, Symbol.HEART, WHITE, GOLD, 50_000, 100_000, 200_000, 500_000);
        further(all, "helped-grand", "Großer Kameradschaftsstern", "Bei %s Einsätzen anderer geholfen", Metric.HELPED, null, Shape.SUN, Symbol.HAND, "#cc5de8", GOLD, 5000, 10_000, 25_000, 50_000);
        further(all, "majors-grand", "Katastrophenschutz-Ehrenzeichen", "Bei %s Großlagen dabei gewesen", Metric.MAJORS, null, Shape.MALTESE, Symbol.STAR, "#f76707", GOLD, 500, 1000, 2000, 5000);

        manual(all, "founder", "Gründungsnadel", "Von Anfang an dabei", Shape.PIN, Symbol.CROWN, Metal.GOLD, RED, GOLD);
        manual(all, "bug-hunter", "Fehlerjäger", "Hat dem Team einen wichtigen Fehler gemeldet", Shape.ROUND, Symbol.LENS, Metal.SILVER, GREEN, WHITE);
        manual(all, "ideas", "Ideengeber", "Ein Vorschlag wurde ins Spiel übernommen", Shape.SUN, Symbol.BOLT, Metal.GOLD, GOLD, WHITE);
        manual(all, "creator", "Creator-Ehrennadel", "Zeigt Leitstelle-Live der Welt", Shape.PIN, Symbol.STAR, Metal.GOLD, "#cc5de8", WHITE);
        manual(all, "artist", "Künstlerpreis", "Für besonders schöne Grafik- oder Soundpacks", Shape.STAR, Symbol.CROWN, Metal.SILVER, "#cc5de8", GOLD);
        manual(all, "winner", "Siegerkranz", "Gewinner eines Wettbewerbs", Shape.SUN, Symbol.LAUREL, Metal.GOLD, GOLD, RED);
        manual(all, "helper", "Helfende Hand", "Unterstützt neue Spieler mit Rat und Tat", Shape.STAR, Symbol.HAND, Metal.SILVER, "#f76707", WHITE);
        manual(all, "merit", "Großes Verdienstkreuz der Leitstelle", "Höchste Auszeichnung, die das Team vergibt", Shape.MALTESE, Symbol.CROWN, Metal.PLATINUM, RED, GOLD);
        return List.copyOf(all);
    }

    private static void topic(List<Medal> all, String key, String name, String what, Topic topic, Shape shape, Symbol symbol, String ribbon, String stripe) {
        for (int i = 0; i < topic.targets.length; i++) {
            all.add(step(key, name, "%s Einsätze mit " + what + " abgeschlossen", Metric.MISSIONS, null, topic.targets[i], i, shape, symbol, ribbon, stripe, topic.words));
        }
    }

    private static void further(List<Medal> all, String key, String name, String text, Metric metric, String org, Shape shape, Symbol symbol, String ribbon, String stripe, long... targets) {
        for (int i = 0; i < targets.length; i++) {
            all.add(step(key, name, targets[i] == 1 && metric == Metric.FRIENDS ? "Ein Freund im Spiel" : text, metric, org, targets[i], i, shape, symbol, ribbon, stripe, null));
        }
    }

    private static Medal step(String key, String name, String text, Metric metric, String org, long target, int step, Shape shape, Symbol symbol, String ribbon, String stripe, String words) {
        Metal metal = Metal.values()[step];
        return new Medal(key + "-" + (step + 1), name + " in " + metal.label, text.formatted(String.format(Locale.GERMANY, "%,d", target)), metric, org, target, shape, metal, ribbon,
                FURTHER_CREDITS[step], symbol, stripe, words);
    }

    private static void manual(List<Medal> all, String key, String name, String text, Shape shape, Symbol symbol, Metal metal, String ribbon, String stripe) {
        all.add(new Medal(key, name, text, Metric.MANUAL, null, 1, shape, metal, ribbon, 0, symbol, stripe, null));
    }

    private static List<Medal> defaults() {
        List<Medal> all = new ArrayList<>();
        series(all, "missions", "Einsatzmedaille", "%s Einsätze abgeschlossen", Metric.MISSIONS, null, Shape.CROSS, RED, 100, 1000, 10_000, 50_000);
        series(all, "fire", "Brandschutz-Ehrenzeichen", "%s Einsätze der Feuerwehr abgeschlossen", Metric.MISSIONS, "fire", Shape.CROSS, RED, 250, 2500, 15_000);
        series(all, "ems", "Rettungsdienst-Ehrenzeichen", "%s Einsätze des Rettungsdienstes abgeschlossen", Metric.MISSIONS, "ems", Shape.CROSS, "#f76707", 250, 2500, 15_000);
        series(all, "police", "Polizei-Ehrenzeichen", "%s Einsätze der Landespolizei abgeschlossen", Metric.MISSIONS, "police", Shape.SHIELD, GREEN, 250, 2500, 15_000);
        series(all, "thw", "Helferzeichen", "%s Einsätze des THW abgeschlossen", Metric.MISSIONS, "thw", Shape.ROUND, GREY, 100, 1000, 5000);
        series(all, "water", "Wasserretter", "%s Einsätze der Wasserrettung abgeschlossen", Metric.MISSIONS, "water", Shape.ROUND, "#0b7285", 50, 500, 2500);
        series(all, "mountain", "Bergretter", "%s Einsätze der Bergrettung abgeschlossen", Metric.MISSIONS, "mountain", Shape.ROUND, GREEN, 50, 500, 2500);
        series(all, "sea", "Seenotretter", "%s Einsätze der Seenotrettung abgeschlossen", Metric.MISSIONS, "sea", Shape.ROUND, "#495057", 50, 500, 2500);
        series(all, "bundeswehr", "Amtshilfe", "%s Einsätze der Bundeswehr abgeschlossen", Metric.MISSIONS, "bundeswehr", Shape.CROSS, "#5c6b3a", 50, 500, 2500);
        series(all, "federal-police", "Grenz- und Bahnschutz", "%s Einsätze der Bundespolizei abgeschlossen", Metric.MISSIONS, "federal-police", Shape.SHIELD, GREY, 50, 500, 2500);
        series(all, "customs", "Zollzeichen", "%s Einsätze des Zolls abgeschlossen", Metric.MISSIONS, "customs", Shape.SHIELD, "#2b8a3e", 50, 500, 2500);
        series(all, "eod", "Ruhige Hand", "%s Einsätze des Kampfmittelräumdienstes abgeschlossen", Metric.MISSIONS, "eod", Shape.SHIELD, GOLD, 25, 250, 1000);
        series(all, "towing", "Freie Fahrt", "%s Einsätze des Abschleppdienstes abgeschlossen", Metric.MISSIONS, "towing", Shape.ROUND, GOLD, 50, 500, 2500);
        series(all, "helped", "Kameradschaft", "Bei %s Einsätzen anderer geholfen", Metric.HELPED, null, Shape.STAR, "#cc5de8", 25, 250, 2500);
        series(all, "majors", "Großlagen-Medaille", "Bei %s Großlagen dabei gewesen", Metric.MAJORS, null, Shape.STAR, RED, 5, 50, 250);
        series(all, "shared", "Gemeinsam stark", "%s eigene Einsätze für den Verbund freigegeben", Metric.SHARED, null, Shape.STAR, "#f76707", 25, 250, 2500);
        series(all, "persons", "Lebensretter", "%s Personen versorgt", Metric.PERSONS, null, Shape.CROSS, "#ffffff", 250, 2500, 25_000);
        series(all, "calls", "Gutes Ohr", "%s Notrufe richtig eingestuft", Metric.CALLS, null, Shape.ROUND, RED, 50, 500, 5000);
        series(all, "best-day", "Großkampftag", "%s Einsätze an einem Tag abgeschlossen", Metric.BEST_DAY, null, Shape.STAR, GOLD, 50, 150, 400);
        series(all, "streak", "Immer im Dienst", "%s Tage hintereinander im Einsatz", Metric.STREAK, null, Shape.SHIELD, RED, 7, 30, 100, 365);
        series(all, "member", "Dienstjubiläum", "Seit %s Tagen dabei", Metric.MEMBER_DAYS, null, Shape.ROUND, GOLD, 30, 180, 365, 1095);
        series(all, "alliance", "Treue zum Verbund", "Seit %s Tagen im selben Verbund", Metric.ALLIANCE_DAYS, null, Shape.STAR, GREEN, 30, 180, 365);
        series(all, "buildings", "Baumeister", "%s eigene Gebäude", Metric.BUILDINGS, null, Shape.SHIELD, "#a0522d", 10, 50, 200);
        series(all, "vehicles", "Fuhrparkleitung", "%s eigene Fahrzeuge", Metric.VEHICLES, null, Shape.SHIELD, GREY, 50, 250, 1000);
        series(all, "staff", "Personalchef", "%s eigene Einsatzkräfte", Metric.STAFF, null, Shape.ROUND, "#1c7c54", 250, 1500, 10_000);
        series(all, "orgs", "Vielseitig", "Fahrzeuge von %s Organisationen", Metric.ORGS, null, Shape.STAR, "#f8f9fa", 3, 6, 12);
        all.add(new Medal("team", "Verdienstmedaille des Teams", "Für besondere Verdienste um Leitstelle-Live, vom Team verliehen", Metric.MANUAL, null, 1, Shape.CROSS,
                Metal.PLATINUM, RED, 0));
        return List.copyOf(all);
    }

    private static void series(List<Medal> all, String key, String name, String text, Metric metric, String org, Shape shape, String ribbon, long... targets) {
        for (int i = 0; i < targets.length; i++) {
            Metal metal = Metal.values()[i];
            all.add(new Medal(key + "-" + (i + 1), name + " in " + metal.label, text.formatted(String.format(Locale.GERMANY, "%,d", targets[i])), metric, org,
                    targets[i], shape, metal, ribbon, CREDITS[i]));
        }
    }
}
