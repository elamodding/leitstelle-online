package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Frei wählbare Kanäle als Text. {@code # Name} beginnt einen Bereich, mit {@code (lesen)} schreibt dort nur das Team, mit
 * {@code (team)} sieht ihn nur das Team. {@code name: Thema} ist ein Textkanal, {@code + Name} ein Sprachkanal. Dieselben Zusätze
 * gelten auch hinter dem Namen eines einzelnen Kanals.
 */
record DiscordLayout(List<Section> sections) {

    /**
     * {@code TEAM} ist für alle Teamränge, {@code DESK} nur für die, die Tickets bearbeiten, {@code LOGS} dazu für die ganze Moderation, {@code SHOW} zeigt nur einen Namen, betreten kann
     * ihn niemand.
     */
    enum Access {
        OPEN, READ, TEAM, DESK, LOGS, SHOW;

        /** Für Spieler unsichtbar. */
        boolean hidden() {
            return this == TEAM || this == DESK || this == LOGS;
        }
    }

    /** @param topic {@code null} bei Sprachkanälen */
    record Channel(String name, String topic, Access access) {
        boolean voice() {
            return topic == null;
        }
    }

    record Section(String name, Access access, List<Channel> channels) {
    }

    private static final int MAX_CHANNELS = 100;

    static DiscordLayout parse(String text) {
        List<Section> sections = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int number = 0;
        int channels = 0;
        for (String raw : text.split("\n")) {
            number++;
            String line = raw.strip();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("#")) {
                String name = line.substring(1).strip();
                Access access = access(name);
                name = bare(name);
                check(name, number);
                require(seen.add("#" + plain(name).toLowerCase(Locale.ROOT)), number, "Diesen Bereich gibt es schon.");
                sections.add(new Section(name, access, new ArrayList<>()));
                continue;
            }
            require(!sections.isEmpty(), number, "Beginne mit einem Bereich, zum Beispiel „# Gemeinschaft“.");
            Section section = sections.get(sections.size() - 1);
            boolean voice = line.startsWith("+");
            int colon = voice ? -1 : line.indexOf(':');
            String name = (voice ? line.substring(1) : colon < 0 ? line : line.substring(0, colon)).strip();
            String topic = voice ? null : colon < 0 ? "" : line.substring(colon + 1).strip();
            require(voice || topic.length() <= 1000, number, "Das Thema ist zu lang.");
            // Ein Kanal kann enger sein als sein Bereich, aber nicht offener.
            Access own = access(name);
            Channel channel = new Channel(bare(name), topic, own.compareTo(section.access) > 0 ? own : section.access);
            check(channel.name, number);
            require(seen.add(plain(section.name).toLowerCase(Locale.ROOT) + "/" + channel.voice()
                            + normal(plain(channel.name))), number,
                    "Diesen Kanal gibt es in dem Bereich schon.");
            // Discord erlaubt 50 Kanäle je Kategorie.
            require(section.channels.size() < 50, number, "Mehr als 50 Kanäle passen nicht in einen Bereich.");
            require(++channels <= MAX_CHANNELS, number, "Mehr als " + MAX_CHANNELS + " Kanäle legt der Bot nicht an.");
            section.channels.add(channel);
        }
        require(sections.size() <= 30, number, "Mehr als 30 Bereiche legt der Bot nicht an.");
        return new DiscordLayout(sections);
    }

    private static Access access(String name) {
        return name.endsWith("(team)") ? Access.TEAM : name.endsWith("(lesen)") ? Access.READ : Access.OPEN;
    }

    private static String bare(String name) {
        return access(name) == Access.OPEN ? name : name.substring(0, name.lastIndexOf('(')).strip();
    }

    /** So schreibt Discord die Namen von Textkanälen. */
    static String normal(String name) {
        return name.toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", "-");
    }

    /** Ohne Emojis und Zierzeichen am Anfang. Daran erkennt der Bot Angelegtes auch nach einer neuen Gestaltung. */
    static String plain(String name) {
        String plain = name.replaceFirst("^[^\\p{L}\\p{N}]+", "").strip();
        return plain.isEmpty() ? name.strip() : plain;
    }

    /** Auch ohne Zierzeichen am Ende, etwa bei Bereichen. Nur zum Vergleichen, nicht als Schlüssel. */
    static boolean alike(String one, String other) {
        return core(one).equalsIgnoreCase(core(other));
    }

    private static String core(String name) {
        return plain(name).replaceFirst("[^\\p{L}\\p{N})!?.]+$", "");
    }

    private static void check(String name, int line) {
        require(!name.isEmpty() && name.length() <= 100, line, "Der Name fehlt oder ist zu lang.");
    }

    private static void require(boolean ok, int line, String message) {
        if (!ok) {
            throw ApiException.badRequest("Kanäle, Zeile " + line + ": " + message);
        }
    }
}
