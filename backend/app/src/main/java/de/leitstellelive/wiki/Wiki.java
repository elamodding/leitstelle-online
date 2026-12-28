package de.leitstellelive.wiki;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.leitstellelive.help.Wording;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Aufbau des Wikis: Bereiche mit Einträgen, dazu je Eintrag eine Seite aus Angaben und Listen. */
public final class Wiki {

    private Wiki() {
    }

    /** Womit eine Spalte rechnet, danach richtet sich die Schreibweise. */
    enum Unit { NUMBER, CREDITS, MINUTES, SECONDS }

    record Column(String label, Unit unit) {
    }

    /** Bereiche. Der Schlüssel steht in der Adresse. */
    public enum Section {
        VEHICLES("fahrzeuge", "Fahrzeuge", "Fahrzeug", "Alle Fahrzeuge mit Preis, Besatzung, Ausstattung und den Einsätzen, bei denen sie helfen.",
                List.of(new Column("Besatzung", Unit.NUMBER), new Column("Preis in Credits", Unit.CREDITS)), "Zählt als"),
        BUILDINGS("gebaeude", "Gebäude", "Gebäude", "Wachen, Schulen, Kliniken und Leitstellen mit Baukosten, Bauzeit und allen Erweiterungen.",
                List.of(new Column("Bauzeit", Unit.MINUTES), new Column("Preis in Credits", Unit.CREDITS)), null),
        EQUIPMENT("ausruestung", "Anhänger und Behälter", "Ausrüstung", "Anhänger, Abrollbehälter und Rollcontainer, dazu die Fahrzeuge, die sie mitnehmen.",
                List.of(new Column("Preis in Credits", Unit.CREDITS)), "Zählt als"),
        TRAININGS("lehrgaenge", "Lehrgänge", "Lehrgang", "Alle Lehrgänge mit Schule, Dauer und Kosten und wofür dein Personal sie braucht.",
                List.of(new Column("Dauer", Unit.MINUTES), new Column("Credits je Person", Unit.CREDITS)), null),
        MISSIONS("einsaetze", "Einsätze", "Einsatz", "Alle Einsätze mit Bedarf, Vergütung und den Fahrzeugen, die dazu passen.",
                List.of(new Column("Arbeitszeit", Unit.SECONDS), new Column("Credits", Unit.CREDITS)), "Braucht"),
        GUIDES("anleitungen", "Anleitungen", "Anleitung", "Wie das Spiel funktioniert, kurz erklärt.", List.of(), null);

        final String key;
        final String title;
        final String one;
        final String about;
        final List<Column> columns;
        /** Überschrift des Filters nach Funktionen, {@code null} = keiner. */
        final String filter;

        Section(String key, String title, String one, String about, List<Column> columns, String filter) {
            this.key = key;
            this.title = title;
            this.one = one;
            this.about = about;
            this.columns = columns;
            this.filter = filter;
        }

        static Section of(String key) {
            for (Section section : values()) {
                if (section.key.equals(key)) {
                    return section;
                }
            }
            return null;
        }
    }

    /** Der Name ohne Leerzeichen und Zeichen, nur Buchstaben und Ziffern, damit „lf20“ auch „LF 20“ findet. */
    record Bare(String title, String name, String all) {
    }

    /** Einmal je Eintrag berechnet, sonst liefe es bei jeder Suche für alle neu. */
    static String bare(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.GERMAN), Normalizer.Form.NFD).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /**
     * Zeile einer Übersicht.
     *
     * @param title  Kurzname
     * @param name   voller Name, leer, wenn der Kurzname schon alles sagt
     * @param org    Schlüssel der Organisation, {@code null} bei Anleitungen
     * @param values Zahlen zu den Spalten des Bereichs
     * @param tags   Schlüssel der Funktionen, nach denen sich filtern lässt
     * @param bare   womit die Suche vergleicht, Name und weitere Wörter
     */
    public record Entry(@JsonIgnore Section section, String path, String title, String name, String org, String group, List<Long> values,
                        @JsonIgnore List<String> tags, @JsonIgnore Bare bare) {

        /** @param words weitere Wörter, unter denen die Suche den Eintrag findet */
        Entry(Section section, String path, String title, String name, String org, String group, List<Long> values, List<String> tags, String words) {
            this(section, path, title, name, org, group, values, tags,
                    new Bare(Wiki.bare(title), Wiki.bare(name), Wiki.bare(title + "|" + name + "|" + (org == null ? "" : Wording.org(org)) + "|" + words)));
        }

        @JsonIgnore
        String key() {
            return path.substring(path.lastIndexOf('/') + 1);
        }
    }

    /** @param path Ziel innerhalb des Wikis, {@code null} = kein Link */
    public record Link(String text, String path) {
    }

    public record Fact(String label, String value, String path) {
        Fact(String label, String value) {
            this(label, value, null);
        }
    }

    /** @param links Beispiele oder Verweise dazu */
    public record Item(String text, String path, String note, List<Link> links) {
        Item(String text, String path, String note) {
            this(text, path, note, List.of());
        }
    }

    /** @param more Verweis auf die ganze Liste, {@code null} = sie steht schon hier */
    public record Block(String title, String text, List<Item> items, Link more) {
        Block(String title, List<Item> items) {
            this(title, null, items, null);
        }
    }

    /** Womit die Zeichnung eines Fahrzeugs entsteht. */
    public record Drawing(String icon, String org, long water, long maxWater) {
    }

    /** Hinweis des Teams zu einem Eintrag. */
    public record Note(String title, String text) {
    }

    /** @param text Beschreibung mit einfacher Formatierung */
    public record Page(String section, String path, String title, String name, String org, String group, String text, List<Fact> facts, List<Block> blocks,
                       List<Note> notes, Drawing drawing) {
    }
}
