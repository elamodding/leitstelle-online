package de.leitstellelive.missions;

/** Arten von Aufgaben auf der Lagetafel, siehe {@link Puzzles}. */
enum PuzzleKind {
    /** Straßen so sperren, dass niemand mehr zur Gefahrenstelle kommt. */
    CORDON("Straßen sperren"),
    /** Schlauchstücke drehen, bis das Wasser durchläuft. */
    PIPES("Wasserversorgung aufbauen"),
    /** Verletzte nach Dringlichkeit einteilen. */
    TRIAGE("Verletzte sichten"),
    /** Mit wenigen Suchtrupps ein Feld eingrenzen. */
    SEARCH("Suchgebiet eingrenzen");

    private final String label;

    PuzzleKind(String label) {
        this.label = label;
    }

    String label() {
        return label;
    }
}
