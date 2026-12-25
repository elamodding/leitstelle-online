package de.leitstellelive.users;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Vom Spieler gewählte Anordnung der Fenster rund um die Karte. Welche Fenster es gibt, weiß nur die Oberfläche, hier
 * zählt allein, dass die Angaben brauchbar sind.
 *
 * @param left         Fenster links von der Karte, von oben nach unten
 * @param right        Fenster rechts von der Karte, von oben nach unten
 * @param bottom       Fenster unter der Karte, von links nach rechts
 * @param hidden       ausgeblendete Fenster
 * @param leftWidth    Breite der linken Spalte in Pixeln
 * @param rightWidth   Breite der rechten Spalte in Pixeln
 * @param bottomHeight Höhe der unteren Reihe in Pixeln
 */
public record WindowLayout(List<Slot> left, List<Slot> right, List<Slot> bottom, List<String> hidden,
                           Integer leftWidth, Integer rightWidth, Integer bottomHeight) {
    private static final int MAX_WINDOWS = 12;
    private static final int MIN_PIXELS = 100;
    private static final int MAX_PIXELS = 3000;

    /**
     * @param size      Anteil am Platz seiner Spalte oder Reihe
     * @param collapsed nur die Titelzeile ist zu sehen
     */
    public record Slot(String key, Double size, Boolean collapsed) {
        private static final double MIN_SIZE = 0.05;
        private static final double MAX_SIZE = 20;

        public Slot {
            size = size == null || size.isNaN() ? 1 : Math.max(MIN_SIZE, Math.min(size, MAX_SIZE));
            collapsed = collapsed != null && collapsed;
        }
    }

    /** Jedes Fenster steht nur an einer Stelle, Unbrauchbares fällt weg. */
    public WindowLayout {
        Set<String> used = new HashSet<>();
        left = slots(left, used);
        right = slots(right, used);
        bottom = slots(bottom, used);
        hidden = hidden == null ? List.of() : hidden.stream().filter(key -> valid(key) && used.add(key)).limit(MAX_WINDOWS).toList();
        leftWidth = pixels(leftWidth, 360);
        rightWidth = pixels(rightWidth, 360);
        bottomHeight = pixels(bottomHeight, 260);
    }

    private static List<Slot> slots(List<Slot> slots, Set<String> used) {
        return slots == null ? List.of()
                : slots.stream().filter(s -> s != null && valid(s.key) && used.add(s.key)).limit(MAX_WINDOWS).toList();
    }

    private static boolean valid(String key) {
        return key != null && key.matches("[a-z]{2,20}");
    }

    private static int pixels(Integer value, int fallback) {
        return value == null ? fallback : Math.max(MIN_PIXELS, Math.min(value, MAX_PIXELS));
    }
}
