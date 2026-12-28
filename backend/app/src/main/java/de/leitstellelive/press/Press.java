package de.leitstellelive.press;

import java.time.Instant;
import java.util.List;

/** Was die News-Website zeigt. Browser, Suchmaschinen und Feed bekommen dasselbe. */
public final class Press {

    public enum Kind {
        UPDATE("updates", "Updates", "Update", "Was mit jeder neuen Version dazugekommen ist, ausführlich erklärt."),
        EVENT("events", "Events", "Event", "Laufende, kommende und vergangene Events mit allen Vorteilen."),
        NEWS("ankuendigungen", "Ankündigungen", "Ankündigung", "Neuigkeiten direkt vom Team.");

        final String key;
        final String title;
        final String one;
        final String about;

        Kind(String key, String title, String one, String about) {
            this.key = key;
            this.title = title;
            this.one = one;
            this.about = about;
        }

        static Kind of(String key) {
            for (Kind kind : values()) {
                if (kind.key.equals(key)) {
                    return kind;
                }
            }
            return null;
        }
    }

    /** Nur bei Events. */
    enum Phase { SOON, RUNNING, OVER }

    /**
     * @param at     Tag des Updates, Beginn des Events oder Zeitpunkt der Veröffentlichung, {@code null} bei sehr alten Versionen
     * @param until  Ende eines Events
     * @param day    es zählt nur der Tag, eine Uhrzeit ist nicht bekannt
     * @param teaser der Anfang ohne Formatierung
     * @param image  Pfad des Titelbilds unter der Adresse der Website
     */
    record Entry(Kind kind, String path, String title, String teaser, Instant at, Instant until, boolean day, Phase phase, boolean pinned, String image) {
    }

    /** Eintrag mit allem, was seine Seite braucht. */
    record Story(Entry entry, String text, List<String> facts, String author, Instant changedAt) {
    }

    record Neighbor(String path, String title) {
    }

    /** @param newer der nächste Eintrag derselben Art, @param older der vorige */
    record Page(Entry entry, String text, List<String> facts, String author, Instant changedAt, Neighbor newer, Neighbor older) {
    }

    private Press() {
    }
}
