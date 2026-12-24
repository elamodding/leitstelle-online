package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Frei wählbare Kanäle als Text. {@code # Name} beginnt einen Bereich, mit {@code (lesen)} schreibt dort nur das Team, mit
 * {@code (team)} sieht ihn nur das Team. {@code name: Thema} ist ein Textkanal, {@code + Name} ein Sprachkanal.
 */
record DiscordLayout(List<Section> sections) {

    enum Access { OPEN, READ, TEAM }

    /** @param topic {@code null} bei Sprachkanälen */
    record Channel(String name, String topic) {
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
                Access access = Access.OPEN;
                String name = line.substring(1).strip();
                if (name.endsWith("(team)")) {
                    access = Access.TEAM;
                } else if (name.endsWith("(lesen)")) {
                    access = Access.READ;
                }
                name = access == Access.OPEN ? name : name.substring(0, name.lastIndexOf('(')).strip();
                check(name, number);
                require(seen.add("#" + plain(name).toLowerCase(Locale.ROOT)), number, "Diesen Bereich gibt es schon.");
                sections.add(new Section(name, access, new ArrayList<>()));
                continue;
            }
            require(!sections.isEmpty(), number, "Beginne mit einem Bereich, zum Beispiel „# Gemeinschaft“.");
            Section section = sections.get(sections.size() - 1);
            Channel channel;
            if (line.startsWith("+")) {
                channel = new Channel(line.substring(1).strip(), null);
            } else {
                int colon = line.indexOf(':');
                channel = colon < 0 ? new Channel(line, "")
                        : new Channel(line.substring(0, colon).strip(), line.substring(colon + 1).strip());
                require(channel.topic.length() <= 1000, number, "Das Thema ist zu lang.");
            }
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

    /** So schreibt Discord die Namen von Textkanälen. */
    static String normal(String name) {
        return name.toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", "-");
    }

    /** Ohne Emojis und Zierzeichen am Anfang. Daran erkennt der Bot Angelegtes auch nach einer neuen Gestaltung. */
    static String plain(String name) {
        String plain = name.replaceFirst("^[^\\p{L}\\p{N}]+", "").strip();
        return plain.isEmpty() ? name.strip() : plain;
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
