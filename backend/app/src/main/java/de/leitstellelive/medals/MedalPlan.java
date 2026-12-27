package de.leitstellelive.medals;

import de.leitstellelive.medals.MedalPlan.Medal;
import java.util.ArrayList;
import java.util.List;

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
        /** Nur von Hand durch das Team. */
        MANUAL
    }

    public enum Shape { CROSS, STAR, SHIELD, ROUND }

    public enum Metal { BRONZE, SILVER, GOLD, PLATINUM }

    /**
     * @param key     bleibt für immer gleich, daran hängen die verliehenen Auszeichnungen
     * @param org     nur bei {@link Metric#MISSIONS}, sonst {@code null}
     * @param ribbon  Farbe des Bands, zum Beispiel {@code #e3121b}
     * @param credits einmalig beim Verleihen
     */
    public record Medal(String key, String name, String text, Metric metric, String org, long target, Shape shape, Metal metal, String ribbon, long credits) {
    }

    private static final String RED = "#e3121b";
    private static final String GOLD = "#f2b705";
    private static final String GREEN = "#3f8f4f";
    private static final String GREY = "#8a9099";

    private static final long[] CREDITS = {5_000, 25_000, 100_000, 250_000};
    static final MedalPlan DEFAULT = new MedalPlan(defaults());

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
            String step = switch (metal) {
                case BRONZE -> "Bronze";
                case SILVER -> "Silber";
                case GOLD -> "Gold";
                case PLATINUM -> "Platin";
            };
            all.add(new Medal(key + "-" + (i + 1), name + " in " + step, text.formatted(String.format(java.util.Locale.GERMANY, "%,d", targets[i])), metric, org,
                    targets[i], shape, metal, ribbon, CREDITS[i]));
        }
    }
}
