package de.leitstellelive.blueprints;

import de.leitstellelive.vehicles.DutyHours;
import de.leitstellelive.vehicles.DutyHours.Day;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Was eine Zeile über den Dienst eines Fahrzeugs sagt: „(24 h)“, „(Mo–Fr 7–19 Uhr)“, „(Reserve, Rotation mit 82-02)“ oder
 * „(Springerbesatzung von HLF 10)“.
 *
 * @param duty {@code null} = rund um die Uhr
 * @param note was der Spieler dazu wissen soll, sonst {@code null}
 * @param staffed die Zeile nennt selbst eine Dienstzeit, auch „24 h“, und keine Reserve
 */
record LineTimes(DutyHours duty, boolean reserve, String note, boolean staffed) {

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String CLOCK = "(\\d{1,2})(?:[:.](\\d{2}))?";
    private static final Pattern SPAN = Pattern.compile("(?<![\\d/–-])" + CLOCK + "\\s{0,3}(?:Uhr\\s{0,3})?(?:-|–|—|bis)\\s{0,3}" + CLOCK + "(?!\\d)(\\s{0,3}(?:Uhr|h)(?!\\p{L}))?", FLAGS);
    private static final Pattern ROUND = Pattern.compile("(?<![\\d/-])24\\s?/\\s?7(?!\\d)|(?<![\\d/-])24\\s{0,3}-?(?:h|Std\\.?|Stunden)(?!\\p{L})|rund um die Uhr", FLAGS);
    private static final Pattern HOURS = Pattern.compile("(?<![\\d/-])(\\d{1,2})\\s{0,3}-?(?:h|Std\\.?|Stunden)(?!\\p{L})", FLAGS);
    private static final String NAME = "(Mo|Di|Mi|Do|Fr|Sa|So)(?:ntag|enstag|ttwoch|nnerstag|eitag|mstag|nntag)?\\.?(?!\\p{L})";
    private static final Pattern DAYS = Pattern.compile("(?<!\\p{L})" + NAME + "(?:\\s{0,3}(?:-|–|—|bis)\\s{0,3}" + NAME + ")?|(?<!\\p{L})(werktags|wochentags|wochenende?s?)(?!\\p{L})", FLAGS);
    private static final List<String> WEEK = List.of("mo", "di", "mi", "do", "fr", "sa", "so");
    /** „SO“ und „FR“ sind auch Kürzel im Funkrufnamen. Allein und in einer Schreibweise gelten sie nur direkt neben einer Zeit als Tag. */
    private static final Pattern CODE = Pattern.compile("[A-Z]{2}|[a-z]{2}");
    private static final Pattern NEXT_TO = Pattern.compile("[\\s,;:&+/().]{0,6}(?:(?:und|u\\.|von|jeweils)\\s{0,3}){0,2}", FLAGS);
    private static final Pattern RESERVE = Pattern.compile("(?<!\\p{L})(?:Reserve|Ersatzfahrzeug|Reservefahrzeug)(?!\\p{L})|(?<!\\p{L})Res\\.", FLAGS);
    private static final Pattern JUMP = Pattern.compile("((?<!\\p{L})Springer(?:besatzung)?(?!\\p{L})(?:\\s+von\\s+[^,;)]{1,40})?)", FLAGS);
    /** „(tageweise auf FuRW 3 bzw. 5 im Dienst)“ */
    private static final Pattern SOMETIMES = Pattern.compile("(?<!\\p{L})(?:tage|zeit|stunden)weise(?!\\p{L})|(?<!\\p{L})(?:bei Bedarf|nach Bedarf)(?!\\p{L})", FLAGS);
    private static final String JUMP_NOTE = ": Im Spiel besetzt freies Personal der Wache das Fahrzeug von selbst.";
    private static final LocalTime USUAL = LocalTime.of(7, 0);
    /** Klammern, in denen nur etwas zum Dienst steht. Die Fahrzeuge darin sind andere. */
    private static final Pattern ASIDE = Pattern.compile("\\([^()]{0,160}\\)", FLAGS);
    private static final Pattern OTHERS = Pattern.compile("Rotation|im Wechsel|besetzt (?:durch|von)|Besatzung|(?:Reserve|Ersatz(?:fahrzeug)?) (?:für|von|zu)(?!\\p{L})", FLAGS);

    /** Tage oder eine Zeit, in der Reihenfolge der Zeile. Von beidem ist immer eins gesetzt. */
    private record Mark(int start, int end, TreeSet<Integer> days, LocalTime from, LocalTime to) {
        boolean time() {
            return from != null;
        }
    }

    static LineTimes of(String row) {
        boolean reserve = RESERVE.matcher(row).find();
        List<String> notes = new ArrayList<>();
        Matcher jump = JUMP.matcher(row);
        if (jump.find()) {
            notes.add(jump.group(1).strip() + JUMP_NOTE);
        }
        Matcher sometimes = SOMETIMES.matcher(row);
        if (sometimes.find()) {
            notes.add("In der Liste steht „" + sometimes.group() + "“, aber keine Uhrzeit. Bitte prüfe, wann es im Dienst sein soll.");
        }
        List<Mark> found = days(row);
        found.addAll(times(row, found));
        if (found.stream().noneMatch(Mark::time)) {
            Matcher hours = HOURS.matcher(row);
            int length = hours.find() ? Integer.parseInt(hours.group(1)) : 0;
            if (length >= 4 && length < 24) {
                found.add(new Mark(hours.start(), hours.end(), null, USUAL, USUAL.plusHours(length)));
                notes.add("In der Liste stehen nur " + length + " Stunden ohne Uhrzeit. Bitte prüfe Beginn und Ende.");
            }
        }
        TreeMap<Integer, Day> duty = new TreeMap<>();
        boolean twice = false;
        for (var e : assigned(row, found)) {
            for (int d : e.days()) {
                Day before = duty.get(d);
                twice |= before != null;
                duty.put(d, new Day(d, before == null ? e.from() : before.from(), e.to()));
            }
        }
        if (twice) {
            notes.add("Für manche Tage stehen mehrere Zeiten da, im Spiel gibt es je Tag eine. Bitte prüfen.");
        }
        boolean always = duty.isEmpty() || duty.size() == 7 && duty.values().stream().allMatch(d -> d.from().equals(d.to()));
        return new LineTimes(always ? null : new DutyHours(new ArrayList<>(duty.values())), reserve, notes.isEmpty() ? null : String.join(" ", notes),
                !reserve && found.stream().anyMatch(Mark::time));
    }

    /** Dasselbe unter einer Überschrift wie „Reserve:“ oder „Springerfahrzeuge:“. */
    LineTimes below(boolean asReserve, boolean asJump) {
        String more = asJump && (note == null || !note.contains(JUMP_NOTE)) ? "Springerfahrzeug" + JUMP_NOTE + (note == null ? "" : " " + note) : note;
        return new LineTimes(duty, reserve || asReserve, more, staffed);
    }

    private static List<Mark> days(String row) {
        List<Mark> result = new ArrayList<>();
        Matcher found = DAYS.matcher(row);
        while (found.find()) {
            result.add(new Mark(found.start(), found.end(), week(found), null, null));
        }
        return result;
    }

    /**
     * Eine Spanne zählt mit „Uhr“, mit Minuten oder direkt hinter einem Wochentag, denn „83-02“ ist ein Funkrufname. „RTW 1 - 24 h“ ist
     * keine Spanne, sondern das erste Fahrzeug, das rund um die Uhr besetzt ist.
     */
    private static List<Mark> times(String row, List<Mark> days) {
        List<Mark> result = new ArrayList<>();
        Matcher span = SPAN.matcher(row);
        for (int at = 0; span.find(at); ) {
            at = span.start() + 1;
            LocalTime from = clock(span.group(1), span.group(2));
            LocalTime to = clock(span.group(3), span.group(4));
            boolean minutes = span.group(2) != null && span.group(4) != null;
            boolean day = days.stream().anyMatch(d -> d.end <= span.start() && beside(row, d.end, span.start()));
            boolean unit = span.group(5) != null && (span.group(5).strip().equalsIgnoreCase("Uhr") || row.lastIndexOf('(', span.start()) > row.lastIndexOf(')', span.start()));
            if (from != null && to != null && (minutes || day || unit)) {
                result.add(new Mark(span.start(), span.end(), null, from, to));
                at = span.end();
            }
            if (at >= row.length()) {
                break;
            }
        }
        Matcher round = ROUND.matcher(row);
        while (round.find()) {
            if (result.stream().noneMatch(m -> m.start < round.end() && round.start() < m.end)) {
                result.add(new Mark(round.start(), round.end(), null, USUAL, USUAL));
            }
        }
        return result;
    }

    /** Jede Zeit mit ihren Tagen. Die Tage stehen davor, oder in der ganzen Zeile dahinter: „7–19 Uhr Mo–Fr, 8–14 Uhr Sa“. */
    private static List<Mark> assigned(String row, List<Mark> found) {
        List<Mark> marks = new ArrayList<>(found);
        marks.sort(Comparator.comparingInt(Mark::start));
        // Ein Kürzel wie „SO“ ohne Zeit daneben ist kein Sonntag.
        marks.removeIf(m -> !m.time() && CODE.matcher(row.substring(m.start, m.end)).matches()
                && found.stream().noneMatch(o -> o != m && (o.start >= m.end ? beside(row, m.end, o.start) : beside(row, o.end, m.start))));
        List<Mark> result = new ArrayList<>();
        if (marks.isEmpty()) {
            return result;
        }
        boolean after = marks.get(0).time();
        if (after) {
            Collections.reverse(marks);
        }
        TreeSet<Integer> open = new TreeSet<>();
        TreeSet<Integer> last = null;
        for (Mark m : marks) {
            if (!m.time()) {
                open.addAll(m.days);
                continue;
            }
            // Ohne eigene Tage gilt die Zeit an denselben Tagen wie die vorige: „Mo–Fr 7–12 Uhr und 13–17 Uhr“.
            last = !open.isEmpty() ? open : last != null ? last : all();
            open = new TreeSet<>();
            result.add(new Mark(m.start, m.end, last, m.from, m.to));
        }
        if (after) {
            Collections.reverse(result);
        }
        return result;
    }

    private static boolean beside(String row, int from, int to) {
        return to >= from && to - from < 30 && NEXT_TO.matcher(row.substring(from, to)).matches();
    }

    /** Die Zeile ohne die Angaben zum Dienst, damit „RTW-MANV (Springerbesatzung von HLF 10)“ kein HLF ist. */
    static String without(String row) {
        return ASIDE.matcher(row).replaceAll(m -> {
            String part = m.group();
            boolean aside = RESERVE.matcher(part).find() || others(part) || SOMETIMES.matcher(part).find() || ROUND.matcher(part).find()
                    || HOURS.matcher(part).find() || SPAN.matcher(part).results().anyMatch(s -> s.group(5) != null);
            return aside ? " " : Matcher.quoteReplacement(part);
        });
    }

    /** Nur ohne Klammern, die ein anderes Fahrzeug nennen. In „1/83-1 (RTW, 24 h)“ steht das eigene in der Klammer. */
    static String withoutOthers(String row) {
        return ASIDE.matcher(row).replaceAll(m -> others(m.group()) ? " " : Matcher.quoteReplacement(m.group()));
    }

    /** Die Zeile bis zu der Stelle, ab der von anderen Fahrzeugen die Rede ist, und ohne solche Klammern. */
    static String beforeOthers(String row) {
        String own = withoutOthers(row);
        int end = Stream.of(JUMP, OTHERS).map(p -> p.matcher(own)).filter(Matcher::find).mapToInt(Matcher::start).min().orElse(own.length());
        return own.substring(0, end);
    }

    /** „(Springerbesatzung von BF-RTW)“ oder „(Rotation mit 82-02)“: Hier steht ein anderes Fahrzeug. */
    static boolean others(String part) {
        return JUMP.matcher(part).find() || OTHERS.matcher(part).find();
    }

    private static TreeSet<Integer> all() {
        return new TreeSet<>(IntStream.rangeClosed(1, 7).boxed().toList());
    }

    private static TreeSet<Integer> week(Matcher found) {
        TreeSet<Integer> result = new TreeSet<>();
        if (found.group(3) != null) {
            boolean weekend = found.group(3).toLowerCase(Locale.GERMAN).startsWith("wochenend");
            IntStream.rangeClosed(weekend ? 6 : 1, weekend ? 7 : 5).forEach(result::add);
            return result;
        }
        int from = WEEK.indexOf(found.group(1).toLowerCase(Locale.GERMAN)) + 1;
        int to = found.group(2) == null ? from : WEEK.indexOf(found.group(2).toLowerCase(Locale.GERMAN)) + 1;
        for (int d = from; ; d = d % 7 + 1) {
            result.add(d);
            if (d == to) {
                return result;
            }
        }
    }

    private static LocalTime clock(String hour, String minute) {
        int h = Integer.parseInt(hour);
        int m = minute == null ? 0 : Integer.parseInt(minute);
        return h > 24 || m > 59 || h == 24 && m > 0 ? null : LocalTime.of(h % 24, m);
    }
}
