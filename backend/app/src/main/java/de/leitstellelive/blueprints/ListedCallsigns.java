package de.leitstellelive.blueprints;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Findet in einer Zeile der Fahrzeugliste den Funkrufnamen, genau so, wie er dort steht. */
final class ListedCallsigns {

    static final int MAX_LENGTH = 60;
    private static final int MAX_WORDS = 6;
    private static final String WORD = "(?<![\\p{L}\\d/-])(?:Florian|Florentine|Heros|Rettung|Rettungsdienst|Rotkreuz|Rot ?Kreuz|Akkon|Johannes|Sama|Ambulanz|Kater|Katastrophenschutz|Leopold|Pelikan|Aurora"
            + "|Bergwacht|Wasserwacht|Triton|Rafael|Pirol|Christoph|Christophorus|Edelweiß|Adler|SAR|Rettungshubschrauber|Polizeihubschrauber)";
    /** Ort oder Kürzel zwischen Kennwort und Nummer: „Bad Musterstadt“, „SO“, „(Oder)“. */
    private static final String PLACE = "(?: \\(?\\p{L}[\\p{L}.'/()-]{0,40}){0," + MAX_WORDS + "}";
    /** „1/83-1“, „22/51“, „1-83-1“, „38“ */
    private static final String NUMBER = "\\d{1,4}(?:[/.-]\\d{1,3}){0,3}";
    /** In Nordrhein-Westfalen steht statt einer Kennzahl der Typ im Namen: „1-HLF20-1“, „05 RTW 02“. */
    private static final String TYPED = "\\d{1,3}[ -]\\p{Lu}[\\p{L}]{1,6}(?:\\([A-Z]\\))?(?: ?\\d{1,4}(?:/\\d{1,2})?)?[ -]\\d{1,2}";
    /** Dahinter darf die Zahl nicht weitergehen und nichts folgen, was sie zu einer Uhrzeit oder Anzahl macht. */
    private static final String END = "(?![\\p{L}\\d]|[/.:-]\\d|\\s{0,3}(?:Uhr|h|Std|Stunden|[x×])(?!\\p{L}))";
    private static final Pattern SPOKEN = Pattern.compile(WORD + PLACE + " (?:" + TYPED + "|" + NUMBER + ")" + END);
    /** Ein anderes Kennwort, etwa das der Polizei. Ohne das Muster aus Wache und Kennzahl wäre es nur irgendein Wort. */
    private static final Pattern OTHER_WORD = Pattern.compile("^\\p{Lu}\\p{L}{2,30}" + PLACE + " \\d{1,3}/\\d{1,3}(?:[/-]\\d{1,3}){0,2}" + END);
    private static final Pattern BARE = Pattern.compile("^(?:\\d{1,3}/\\d{1,3}(?:[/-]\\d{1,3}){0,2}|\\d{1,3}-\\d{1,3}(?:-\\d{1,3})?|" + TYPED.replace("[ -]", "-") + ")" + END);
    /** Steht der Name nicht vorn, muss er drei Teile haben. „RTW 1/83-1“ ist einer, „LF 8/6“ nicht. */
    private static final Pattern INSIDE = Pattern.compile("(?<![\\p{L}\\d/.-])\\d{1,3}/\\d{1,3}[/-]\\d{1,3}" + END);
    /** Bezeichnungen von Fahrzeugen, hinter denen Zahlen wie „20/16“ den Typ nennen. */
    private static final Pattern VEHICLE = Pattern.compile("(?:^|[ (/-])(?:[HKTMS]?LF|KTLF|P?TLF|TSF|TLK|DL[AK]?|DLAK|RW|GW|SW|ELW|KdoW|MTW|MTF|MZF|WLF|AB|RC|Anh|FwA|LKW|PKW|RTW|NEF|KTW|ITW|NAW|GKW|MzKW|MzGW|MLW|NEA|FuStW|Unimog)(?![\\p{L}])"
            + "|(?:fahrzeug|wagen|leiter|behälter|anhänger|container|boot|pumpe)(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DATE = Pattern.compile("(?:0?[1-9]|[12]\\d|3[01])([-/.])(?:0?[1-9]|1[0-2])\\1(?:19|20)?\\d\\d");
    private static final Pattern COUNT = Pattern.compile("^\\d{1,2}\\s?[x×]\\s?", Pattern.CASE_INSENSITIVE);

    private ListedCallsigns() {
    }

    /** @return höchstens so viele wie Fahrzeuge, in der Reihenfolge der Zeile */
    static List<String> of(String row, int count) {
        String text = COUNT.matcher(LineTimes.beforeOthers(row)).replaceFirst("").strip();
        Set<String> found = new LinkedHashSet<>();
        for (Pattern pattern : List.of(SPOKEN, OTHER_WORD, BARE)) {
            if (found.isEmpty()) {
                collect(found, pattern.matcher(text), text);
            }
        }
        if (found.isEmpty() || count > 1) {
            // Bei mehreren Fahrzeugen stehen die übrigen Namen oft verkürzt dahinter: „Florian Dresden 2/83-1, 2/83-2“.
            Matcher inside = INSIDE.matcher(text);
            while (inside.find()) {
                String name = inside.group();
                String type = text.substring(0, inside.start()).stripTrailing();
                boolean number = VEHICLE.matcher(type.substring(Math.max(0, type.length() - 12))).results().anyMatch(m -> m.end() == Math.min(12, type.length()))
                        && Integer.parseInt(name.substring(0, name.indexOf('/'))) > 7;
                if (!number && !DATE.matcher(name).matches() && found.stream().noneMatch(f -> f.endsWith(name))) {
                    found.add(name);
                }
            }
        }
        return new ArrayList<>(found).subList(0, Math.min(count, found.size()));
    }

    private static void collect(Set<String> found, Matcher matcher, String text) {
        while (matcher.find()) {
            String name = matcher.group();
            // „Florian Musterdorf LF 20“ nennt keine Nummer, sondern den Typ.
            String words = name.replaceFirst("\\d.*$", "");
            if (name.length() <= MAX_LENGTH && !VEHICLE.matcher(words).find() && !name.equals("24/7") && !DATE.matcher(name).matches()) {
                found.add(name);
            }
        }
    }
}
