package de.leitstellelive.help;

/**
 * Ein Stück Wissen über das Spiel, das für sich allein verständlich ist.
 *
 * @param weight wie viel es gegenüber anderen Stücken zählt, 1 = üblich
 */
public record Piece(Source source, String title, String text, double weight) {

    /** Woher es kommt und wie viel davon höchstens in eine Anfrage kommt. */
    public enum Source {
        NOTE("Hinweise des Teams", 8), HANDBOOK("Handbuch", 5), SETTING("Aktuelle Einstellungen", 14), CONTENT("Inhalte", 10), CHANGE("Letzte Änderungen", 4);

        final String label;
        final int most;

        Source(String label, int most) {
            this.label = label;
            this.most = most;
        }

        public String label() {
            return label;
        }
    }
}
