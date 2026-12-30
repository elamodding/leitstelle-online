package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordSettings.Pick;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Was den Server lebendig macht, alles einzeln abschaltbar.
 *
 * @param suggestions Daumen und ein Thema zum Besprechen unter jedem Vorschlag
 * @param counters    Kanäle, deren Namen Zahlen zeigen
 * @param weekly      montags die Besten der letzten Woche
 * @param polls       Befehl für Umfragen
 * @param creators    Kanal mit allen Creator-Codes und kurzen Zahlen
 * @param questions   Kanal, in dem eine KI Fragen zum Spiel beantwortet
 * @param sites       Kanal mit allen Links zum Spiel
 * @param away        Erinnerung an Verknüpfte, die länger nicht gespielt haben, siehe {@link DiscordAway}
 * @param weeklyCode  jede Woche ein Code für Credits im Spiel, siehe {@link WeeklyCodes}
 */
public record DiscordLife(Rooms rooms, Levels levels, Quiz quiz, Alarm alarm, boolean suggestions, boolean counters, boolean weekly,
                          boolean polls, boolean creators, Questions questions, Sites sites, Away away, WeeklyCode weeklyCode) {

    /**
     * Eigene Sprachkanäle.
     *
     * @param name Muster, {@code {name}} ist das Mitglied
     * @param size Plätze zu Beginn, 0 = beliebig viele
     * @param max  so viele zur selben Zeit
     */
    public record Rooms(boolean on, String name, int size, int max) {
    }

    /**
     * Stufen für Aktivität.
     *
     * @param message Punkte je Nachricht
     * @param pause   Sekunden, bis die nächste Nachricht zählt
     * @param voice   Punkte je Minute im Gespräch
     * @param credits Prämie im Spiel je Stufe, nur für Verknüpfte
     * @param roles   Zeilen wie {@code 10 🎖️ Stammbesetzung #FB8C00}
     */
    public record Levels(boolean on, int message, int pause, int voice, boolean announce, int credits, List<String> roles) {

        List<Reward> rewards() {
            return roles.stream().map(Reward::of).toList();
        }
    }

    /** Rolle ab einer Stufe. */
    record Reward(int level, Pick look) {

        private static final Pattern LINE = Pattern.compile("(\\d{1,3})\\s+(\\S.*)");

        static Reward of(String line) {
            Matcher match = LINE.matcher(line.strip());
            if (!match.matches()) {
                throw ApiException.badRequest("Rollen für Stufen sehen so aus: 10 🎖️ Stammbesetzung #FB8C00");
            }
            return new Reward(Integer.parseInt(match.group(1)), Pick.of(match.group(2)));
        }

        String key() {
            return LEVEL_ROLE + level;
        }
    }

    /**
     * @param hour      ab dieser Stunde kommt täglich eine Frage
     * @param ai        eine KI stellt jeden Tag eine neue Frage, die Liste springt nur ein, wenn sie nicht antwortet
     * @param questions Zeilen wie {@code Frage | richtig | falsch | falsch}
     */
    public record Quiz(boolean on, boolean ai, int hour, int points, int credits, List<String> questions) {
    }

    /** @param answers die richtige zuerst */
    record Question(String text, List<String> answers) {

        static Question of(String line) {
            List<String> parts = Arrays.stream(line.split("\\|", -1)).map(String::strip).toList();
            if (parts.size() < 3 || parts.size() > 5 || parts.get(0).length() > 250
                    || parts.stream().anyMatch(String::isEmpty) || parts.stream().skip(1).anyMatch(p -> p.length() > 80)
                    || new HashSet<>(parts).size() != parts.size()) {
                throw ApiException.badRequest("Eine Quizfrage sieht so aus: Frage | richtige Antwort | falsche | falsche. "
                        + "Möglich sind 2 bis 4 verschiedene Antworten mit je höchstens 80 Zeichen. Es stört: " + DiscordTickets.cut(line, 80));
            }
            return new Question(parts.get(0), parts.subList(1, parts.size()));
        }

        List<String> shuffled() {
            List<String> result = new ArrayList<>(answers);
            Collections.shuffle(result);
            return result;
        }
    }

    /** @param perDay so oft höchstens, nur wenn gerade jemand schreibt */
    public record Alarm(boolean on, int perDay, int points, List<String> texts) {
    }

    /**
     * @param perHour so viele Fragen kann ein Mitglied in einer Stunde stellen
     * @param perDay  so viele Fragen beantwortet die KI am Tag auf dem ganzen Server
     * @param hours   nach so vielen Stunden löscht der Bot Fragen und Antworten im Kanal, 0 = nie
     * @param notes   Wissen des Teams, je Zeile ein Hinweis. Es geht vor allem anderen vor
     */
    public record Questions(boolean on, int perHour, int perDay, int hours, List<String> notes) {
    }

    /** @param more eigene Links des Teams, je Zeile {@code 📸 Instagram | https://… | Beschreibung} */
    public record Sites(boolean on, List<String> more) {

        List<Site> links() {
            return more.stream().map(Site::of).toList();
        }
    }

    /** @param hint steht unter dem Link, darf leer sein */
    record Site(String label, String url, String hint) {

        private static final Pattern URL = Pattern.compile("https?://[A-Za-z0-9.-]+\\.[A-Za-z]{2,}(?::(\\d{1,5}))?(/[^\\s()<>]*)?");

        static Site of(String line) {
            List<String> parts = Arrays.stream(line.split("\\|", -1)).map(String::strip).toList();
            Matcher url = URL.matcher(parts.size() < 2 ? "" : parts.get(1));
            if (parts.size() < 2 || parts.size() > 3 || parts.get(0).isEmpty() || parts.get(0).length() > 60 || parts.get(0).matches(".*[\\[\\]].*")
                    || parts.get(1).length() > 400 || !url.matches() || url.group(1) != null && Integer.parseInt(url.group(1)) > 65_535 || parts.size() == 3 && parts.get(2).length() > 150) {
                throw ApiException.badRequest("Ein eigener Link sieht so aus: 📸 Instagram | https://www.instagram.com/name | Kurze Beschreibung. "
                        + "Der Name hat höchstens 60 Zeichen, die Beschreibung 150. Es stört: " + DiscordTickets.cut(line, 80));
            }
            return new Site(parts.get(0), parts.get(1), parts.size() == 3 ? parts.get(2) : "");
        }
    }

    /**
     * @param days  nach so vielen Tagen ohne Spiel kommt die Nachricht
     * @param texts je Zeile {@code Überschrift | Text}, Platzhalter {@code {name}} und {@code {tage}}
     */
    public record Away(boolean on, int days, List<String> texts) {

        List<Call> calls() {
            return texts.stream().map(Call::of).toList();
        }
    }

    /**
     * @param day        Wochentag, 1 = Montag
     * @param ping       leer für niemanden, {@code everyone}, {@code here} oder eine Rolle aus {@link DiscordSetup#PINGS}
     * @param linkedOnly einlösen kann nur, wer sein Spielkonto verknüpft hat
     */
    public record WeeklyCode(boolean on, int day, int hour, int credits, String ping, boolean linkedOnly) {
    }

    record Call(String title, String text) {

        static Call of(String line) {
            String[] parts = line.split("\\|", 2);
            if (parts.length < 2 || parts[0].isBlank() || parts[1].isBlank() || parts[0].strip().length() > 150 || parts[1].strip().length() > 1500) {
                throw ApiException.badRequest("Eine Erinnerung sieht so aus: Überschrift | Text. Die Überschrift hat höchstens 150 Zeichen, der Text 1500. Es stört: " + DiscordTickets.cut(line, 80));
            }
            return new Call(parts[0].strip(), parts[1].strip());
        }
    }

    static final String LEVEL_ROLE = "xp:";

    static void check(DiscordLife l) {
        require(l.rooms.name.contains("{name}") && l.rooms.name.length() <= 60, "Der Name eigener Sprachkanäle enthält {name} und hat höchstens 60 Zeichen.");
        require(between(l.rooms.size, 0, 99) && between(l.rooms.max, 1, 50), "Eigene Sprachkanäle haben 0 bis 99 Plätze, höchstens 50 zur selben Zeit.");
        require(between(l.levels.message, 0, 100) && between(l.levels.pause, 0, 3600) && between(l.levels.voice, 0, 100)
                && between(l.levels.credits, 0, 1_000_000), "Eine Zahl für die Stufen liegt außerhalb des Erlaubten.");
        require(Stream.of(l.levels.roles, l.quiz.questions, l.alarm.texts, l.questions.notes, l.sites.more, l.away.texts).flatMap(List::stream).noneMatch(Objects::isNull), "Es fehlen Angaben.");
        require(l.levels.roles.size() <= 20, "Mehr als 20 Rollen für Stufen sind nicht möglich.");
        Set<Integer> levels = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (Reward r : l.levels.rewards()) {
            require(r.level >= 1 && r.level <= 200 && levels.add(r.level), "Rollen gibt es für die Stufen 1 bis 200, je Stufe eine.");
            require(r.look.name().length() <= 100 && names.add(r.look.name().toLowerCase(java.util.Locale.ROOT)),
                    "Rollen für Stufen brauchen verschiedene Namen mit höchstens 100 Zeichen.");
        }
        require(between(l.quiz.hour, 0, 23) && between(l.quiz.points, 0, 10_000) && between(l.quiz.credits, 0, 1_000_000)
                && between(l.alarm.perDay, 1, 24) && between(l.alarm.points, 0, 10_000), "Eine Zahl für Quiz oder Blitzalarm liegt außerhalb des Erlaubten.");
        require(l.quiz.questions.size() <= 1000 && (!l.quiz.on || !l.quiz.questions.isEmpty()), "Das Quiz braucht 1 bis 1000 Fragen.");
        l.quiz.questions.forEach(Question::of);
        require(l.alarm.texts.size() <= 200 && (!l.alarm.on || !l.alarm.texts.isEmpty())
                && l.alarm.texts.stream().allMatch(t -> !t.isBlank() && t.length() <= 200), "Der Blitzalarm braucht 1 bis 200 Meldungen mit je höchstens 200 Zeichen.");
        require(between(l.questions.perHour, 1, 100) && between(l.questions.perDay, 1, 10_000) && between(l.questions.hours, 0, 720), "Eine Zahl für den Fragen-Kanal liegt außerhalb des Erlaubten.");
        require(l.sites.more.size() <= 10, "Mehr als 10 eigene Links sind nicht möglich.");
        require(l.sites.links().stream().mapToInt(s -> s.label.length() + s.url.length() + s.hint.length()).sum() <= 2500, "Eure eigenen Links sind zusammen zu lang. Kürzt Adressen oder Beschreibungen.");
        require(between(l.away.days, 2, 365), "Die Erinnerung kommt nach 2 bis 365 Tagen.");
        require(l.away.texts.size() <= 100 && (!l.away.on || !l.away.texts.isEmpty()), "Für die Erinnerung braucht es 1 bis 100 Texte.");
        l.away.calls();
        require(between(l.weeklyCode.day, 1, 7) && between(l.weeklyCode.hour, 0, 23), "Der Wochencode braucht einen Wochentag und eine Uhrzeit.");
        require(between(l.weeklyCode.credits, 1, 1_000_000), "Ein Wochencode bringt 1 bis 1.000.000 Credits.");
        require(l.weeklyCode.ping != null && (List.of("", "everyone", "here").contains(l.weeklyCode.ping) || DiscordSetup.PINGS.contains(l.weeklyCode.ping)), "Diese Benachrichtigung gibt es nicht.");
        require(l.questions.notes.size() <= 200 && l.questions.notes.stream().allMatch(n -> !n.isBlank() && n.length() <= 800),
                "Für den Fragen-Kanal sind höchstens 200 Hinweise mit je höchstens 800 Zeichen möglich.");
    }

    private static boolean between(int value, int min, int max) {
        return value >= min && value <= max;
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw ApiException.badRequest(message);
        }
    }
}
