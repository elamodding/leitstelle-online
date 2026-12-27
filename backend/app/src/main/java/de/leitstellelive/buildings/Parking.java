package de.leitstellelive.buildings;

import de.leitstellelive.content.Catalog.Bay;
import java.util.ArrayList;
import java.util.List;

/**
 * Verteilt Fahrzeuge und Ausrüstung auf Plätze. Allgemeine Stellplätze nehmen jedes Fahrzeug, Ausrüstung nur, wenn sie
 * aus einer Erweiterung kommen, die das erlaubt.
 * Plätze aus Erweiterungen sind nur für bestimmte Typen da. Wer wo steht, wird nicht gespeichert, es zählt nur, ob es
 * eine Aufteilung gibt, bei der alle unterkommen.
 */
public final class Parking {

    private Parking() {
    }

    /**
     * @param slots     allgemeine Stellplätze
     * @param flexible  so viele davon nehmen auch Ausrüstung
     * @param vehicles  Schlüssel der Fahrzeugtypen
     * @param equipment Schlüssel der Anhänger und Abrollbehälter
     */
    public static boolean fits(int slots, int flexible, List<Bay> bays, List<String> vehicles, List<String> equipment) {
        return fits(slots, flexible, bays, vehicles, equipment, true);
    }

    /** @param strict {@code false}, wenn nur die Fahrzeuge einen Platz brauchen und Ausrüstung schon zu viel sein darf */
    static boolean fits(int slots, int flexible, List<Bay> bays, List<String> vehicles, List<String> equipment, boolean strict) {
        List<List<String>> places = new ArrayList<>();
        bays.forEach(b -> {
            for (int i = 0; i < b.count(); i++) {
                places.add(b.types());
            }
        });
        String[] taken = new String[places.size()];
        // Ausrüstung zuerst: Wer einmal einen Platz hat, behält beim Umräumen immer einen.
        long loose = equipment.stream().filter(key -> !place(key, places, taken, new boolean[taken.length])).count();
        if (strict && loose > flexible) {
            return false;
        }
        return Math.min(loose, flexible) + vehicles.stream().filter(key -> !place(key, places, taken, new boolean[taken.length])).count() <= slots;
    }

    /** So viele Anhänger und Behälter fänden keinen Platz, selbst wenn kein Fahrzeug allgemeine Stellplätze bräuchte. */
    public static int missing(int flexible, List<Bay> bays, List<String> equipment) {
        List<List<String>> places = new ArrayList<>();
        bays.forEach(b -> places.addAll(java.util.Collections.nCopies(b.count(), b.types())));
        String[] taken = new String[places.size()];
        long loose = equipment.stream().filter(key -> !place(key, places, taken, new boolean[taken.length])).count();
        return (int) Math.max(0, loose - flexible);
    }

    /** Sucht einen Platz und räumt dafür andere um, wenn sie woanders unterkommen. */
    private static boolean place(String key, List<List<String>> places, String[] taken, boolean[] tried) {
        for (int i = 0; i < taken.length; i++) {
            if (!tried[i] && places.get(i).contains(key)) {
                tried[i] = true;
                if (taken[i] == null || place(taken[i], places, taken, tried)) {
                    taken[i] = key;
                    return true;
                }
            }
        }
        return false;
    }
}
