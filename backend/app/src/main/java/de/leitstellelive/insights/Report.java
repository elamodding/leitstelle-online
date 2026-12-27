package de.leitstellelive.insights;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Auswertung eines Themas für die Statistikseite, Stand {@code at}. Überschriften und Beschriftungen stehen fertig darin,
 * die Oberfläche stellt sie nur dar. Neue Zahlen brauchen deshalb nur hier eine Abfrage.
 */
public record Report(Instant at, List<Figure> figures, List<Chart> charts, List<Table> tables) {

    /** Ohne Namen einzelner Spieler: Listen über Spieler entfallen, in anderen Listen fehlt die Spalte. */
    public Report withoutPlayers() {
        return new Report(at, figures, charts, tables.stream().filter(t -> !t.columns.get(0).isPlayer()).map(Table::withoutPlayers).toList());
    }

    public enum Unit { NUMBER, CREDITS, PERCENT, MINUTES, SECONDS, MILLIS, GIGABYTES, DECIMAL }

    /** Ob mehr davon gut oder schlecht ist, bestimmt die Farbe des Vergleichs. */
    public enum Trend { GOOD, BAD, NEUTRAL }

    /**
     * Eine Kennzahl.
     *
     * @param value  {@code null}, wenn es im Zeitraum nichts zu messen gab
     * @param before derselbe Wert im gleich langen Zeitraum davor, {@code null} bei Beständen
     */
    public record Figure(String label, Double value, Double before, Unit unit, Trend trend, String note) {
    }

    /** LINE für Bestände, BARS für Mengen, STACK für Mengen aus mehreren Teilen, RANK für Rangfolgen, GRID für Stunde und Wochentag. */
    public enum Kind { LINE, BARS, STACK, RANK, GRID }

    /** @param values ein Wert je Beschriftung, {@code null} wo nichts gemessen wurde */
    public record Series(String name, List<Double> values) {
    }

    /**
     * @param labels kurze Beschriftung der Achse
     * @param names  ausführliche Beschriftung für Hinweis und Tabelle, leer wenn die kurze genügt
     */
    public record Chart(String title, String hint, Kind kind, Unit unit, List<String> labels, List<String> names, List<Series> series) {
    }

    /** TEXT, ORG (Organisation), MONEY (Art einer Buchung), STAMP (Zeitpunkt), PLAYER und ALLIANCE (Verweis: Nummer und Name) oder eine Zahl mit Einheit. */
    public record Column(String label, String type) {

        private boolean isPlayer() {
            return type.equals("PLAYER");
        }
    }

    public record Table(String title, String hint, List<Column> columns, List<List<Object>> rows) {

        private Table withoutPlayers() {
            int[] left = IntStream.range(0, columns.size()).filter(i -> !columns.get(i).isPlayer()).toArray();
            return new Table(title, hint, Arrays.stream(left).mapToObj(columns::get).toList(),
                    rows.stream().map(row -> Arrays.stream(left).mapToObj(row::get).toList()).toList());
        }
    }

    /** Verweis auf einen Eintrag im Admin-Bereich. */
    public record Link(long id, String name) {
    }
}
