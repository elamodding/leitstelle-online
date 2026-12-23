package de.leitstellelive.users;

/** Spielerstufe nach Zahl der eigenen Gebäude, für Zielgruppen und Auswertungen. */
public enum PlayerLevel {
    BEGINNER("Einsteiger", 0, 2),
    ADVANCED("Fortgeschritten", 3, 9),
    EXPERT("Profi", 10, Integer.MAX_VALUE);

    /** SQL-Ausdruck für die Stufe eines Kontos mit dem Tabellennamen {@code u}. */
    public static final String SQL = "(SELECT CASE WHEN count(*) < 3 THEN 'BEGINNER' WHEN count(*) < 10 "
            + "THEN 'ADVANCED' ELSE 'EXPERT' END FROM buildings lb WHERE lb.user_id = u.id)";

    private final String label;
    private final int min;
    private final int max;

    PlayerLevel(String label, int min, int max) {
        this.label = label;
        this.min = min;
        this.max = max;
    }

    public String label() {
        return label;
    }

    public static PlayerLevel of(int buildings) {
        for (PlayerLevel level : values()) {
            if (buildings >= level.min && buildings <= level.max) {
                return level;
            }
        }
        throw new IllegalArgumentException("Anzahl: " + buildings);
    }
}
