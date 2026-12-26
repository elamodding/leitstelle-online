package de.leitstellelive.mail;

import java.util.ArrayList;
import java.util.List;

/**
 * Newsletter an einen Empfänger, noch ohne Gestaltung.
 *
 * @param text        Absätze, dazu Überschriften mit {@code ##}, Punkte mit {@code -} und Fettes zwischen {@code **}
 * @param reason      warum die Person diese E-Mail bekommt
 * @param unsubscribe Abmeldung im Browser, {@code null} solange die Adresse des Spiels nicht bekannt ist
 * @param oneClick    Abmeldung direkt aus dem Mailprogramm, {@code null} ohne HTTPS
 * @param imprint     Angaben zum Betreiber, leer ohne
 */
public record Bulletin(String subject, String name, String text, String reason, String unsubscribe, String oneClick, String imprint) {

    enum Kind { HEADING, ITEM, TEXT }

    record Block(Kind kind, String text) {
    }

    /** Zeilen ohne Leerzeile dazwischen gehören zusammen, wie in der Änderungsliste. */
    static List<Block> blocks(String text) {
        List<Block> result = new ArrayList<>();
        boolean open = false;
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty()) {
                open = false;
            } else if (line.matches("#{1,6} .+")) {
                result.add(new Block(Kind.HEADING, line.replaceFirst("#+ +", "")));
                open = false;
            } else if (line.startsWith("- ")) {
                result.add(new Block(Kind.ITEM, line.substring(2).strip()));
                open = true;
            } else if (open) {
                Block last = result.remove(result.size() - 1);
                result.add(new Block(last.kind, last.text + " " + line));
            } else {
                result.add(new Block(Kind.TEXT, line));
                open = true;
            }
        }
        return result;
    }
}
