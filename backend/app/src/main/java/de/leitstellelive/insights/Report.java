package de.leitstellelive.insights;

import java.util.List;

/**
 * Auswertung eines Themas für die Statistikseite. Überschriften und Beschriftungen stehen fertig darin,
 * die Oberfläche stellt sie nur dar. Neue Zahlen brauchen deshalb nur hier eine Abfrage.
 */
public record Report(List<Figure> figures, List<Chart> charts, List<Table> tables) {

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
    }

    public record Table(String title, String hint, List<Column> columns, List<List<Object>> rows) {
    }

    /** Verweis auf einen Eintrag im Admin-Bereich. */
    public record Link(long id, String name) {
    }
}
