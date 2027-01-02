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
    private static final String WORD = "(?<![\\p{L}\\d/-])(?i:Florian|Florentine|Heros|Rettung|Rettungsdienst|Rotkreuz|Rot ?Kreuz|Akkon|Johannes|Sama|Ambulanz(?! Mobile)|Kater|Katastrophenschutz|Leopold|Pelikan|Aurora"
            + "|Bergwacht|Wasserwacht|Triton|Rafael|Pirol|Christoph|Christophorus|Edelweiß|Adler|SAR|Rettungshubschrauber|Polizeihubschrauber)";
    /** Ort oder Kürzel zwischen Kennwort und Nummer: „Bad Musterstadt“, „SO“, „(Oder)“. */
    private static final String PLACE = "(?: \\(?\\p{L}[\\p{L}.'/()-]{0,40}){0," + MAX_WORDS + "}";
    /** Bindestrich, wie ihn auch Webseiten und Textprogramme setzen. */
    private static final String DASH = "[-‐‑–]";
    /** Dahinter darf die Zahl nicht weitergehen und nichts folgen, was sie zu einer Uhrzeit oder Anzahl macht. */
    private static final String END = "(?![\\p{L}\\d]|(?:[/.:]|" + DASH + ")\\d|\\s{0,3}(?:Uhr|h|Std|Stunden|[x×])(?!\\p{L}))";
    /** „1/83-1“, „22/51“, „1-83-1“ */
    private static final String PARTS = "\\d{1,4}(?:(?:[/.]|" + DASH + ")\\d{1,3}){1,3}" + END;
    /** „38“, aber kein Baujahr und nicht der Anfang von „1-GW-L2“. */
    private static final String SINGLE = "(?!(?:19|20)\\d\\d(?!\\d))\\d{1,4}" + END + "(?!" + DASH + "\\p{L})";
    /** Typen, zu deren Namen eine Zahl gehört: „LF 20“, „ELW 1“. */
    private static final String SIZED = "(?:\\p{L}{0,4}LF ?(?:8|10|16|20|24|25|30|40|50)|(?:ELW|RW|GKW) ?[1-3]|DL\\p{L}{0,2} ?\\d\\d)(?![\\p{L}\\d]|(?:" + DASH + "\\p{L}[\\p{L}\\d]{0,11})?(?: |" + DASH + ")\\d{1,2}(?!\\d))";
    /** In Nordrhein-Westfalen steht statt einer Kennzahl der Typ im Namen: „1-HLF20-1“, „05 RTW 02“, „01-GW-L2-01“. „44 LF 20“ ist dagegen die 44 und ein LF 20. */
    private static final String TYPED = "(?!\\d{1,3} " + SIZED + ")\\d{1,3}(?: |" + DASH + ")\\p{Lu}\\p{L}{1,6}(?:\\([A-Z]\\))?(?: ?\\d{1,4}(?:/\\d{1,2}|\\p{L}{1,6})?)?(?:"
            + DASH + "\\p{L}[\\p{L}\\d]{0,11})?(?: |" + DASH + ")\\d{1,2}" + END;
    /** Zwischen Ort und Nummer steht manchmal ein Satzzeichen, das nicht zum Namen gehört. */
    private static final Pattern GAP = Pattern.compile("(?:[:,]| [-–])(?= \\d)");
    private static final Pattern SPOKEN = Pattern.compile(WORD + PLACE + "(?: |(?:[:,]| [-–]) (?=\\d{1,3}/\\d))(?:" + TYPED + "|" + PARTS + "|" + SINGLE + ")");
    /** Ein anderes Kennwort, etwa das der Polizei. Ohne das Muster aus Wache und Kennzahl wäre es nur irgendein Wort. */
    private static final Pattern OTHER_WORD = Pattern.compile("^\\p{Lu}\\p{Ll}{2,30}" + PLACE + " \\d{1,3}/\\d{1,3}(?:(?:/|" + DASH + ")\\d{1,3}){0,2}" + END);
    private static final Pattern BARE = Pattern.compile("^(?:\\d{1,3}/\\d{1,3}(?:(?:/|" + DASH + ")\\d{1,3}){0,2}|\\d{1,3}" + DASH + "\\d{1,3}(?:" + DASH + "\\d{1,3})?|"
            + TYPED.replace("(?: |" + DASH + ")", DASH) + ")" + END);
    /** Manche Hubschrauber heißen nur nach dem Ort: „Christoph Berlin“. */
    private static final Pattern AIR = Pattern.compile("(?<![\\p{L}\\d/-])Christoph \\p{Lu}\\p{Ll}{2,20}(?=\\s*(?:$|[-–,:(/]|[RI]TH))");
    /** Steht der Name nicht vorn, muss er drei Teile haben. „RTW 1/83-1“ ist einer, „LF 8/6“ nicht. */
    private static final Pattern INSIDE = Pattern.compile("(?<![\\p{L}\\d/.-])\\d{1,3}/\\d{1,3}(?:/|" + DASH + ")\\d{1,3}" + END);
    /** Bezeichnungen von Fahrzeugen, hinter denen Zahlen wie „20/16“ den Typ nennen. */
    private static final Pattern VEHICLE = Pattern.compile("(?:^|[ (/-])(?:[HKTMS]?LF|(?-i:\\p{L}{0,5}LF)|LHF|KTLF|P?TLF|TSF|TLK|TM[FB]?|DL[AK]?|DLAK|RW|GW|SW|ELW|KdoW|MTW|MTF|MZF|WLF|AB|RC|Anh|FwA|LKW|PKW|RTW|NEF|KTW|ITW|NAW|RTH|ITH|GKW|MzKW|MzGW|MLW|NEA|FuStW|Unimog"
            + "|Magirus|Mercedes|Iveco|Scania|Volvo|Rosenbauer|Ziegler|Schlingmann|Metz|Daimler|Renault|Robur|Baujahr|Löschzug)(?![\\p{L}])"
            + "|(?:fahrzeuge?|wagen|leitern?|löscher|behälter|anhänger|container|boote?|pumpen?)(?!\\p{L})", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Kennzeichen von Orten, die wie ein Fahrzeug aussehen: Schweinfurt, Rottweil, Aschaffenburg. */
    private static final Pattern SHORT_PLACE = Pattern.compile("\\p{L}+ (?:SW|RW|AB) \\d{1,3}/\\d{1,3}" + DASH + "\\d{1,3}");
    /** Hinter diesen Typen kann auch eine dreiteilige Zahl zum Typ gehören: „LF 16/12-2“. */
    private static final Pattern NUMBERED = Pattern.compile("(?:LF|LHF|DL|DLK|DLA|DLAK|DLA\\(K\\)|TM[FB]?|SW|leiter|(?:lösch|gruppen)fahrzeug)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DATE = Pattern.compile("(?:0?[1-9]|[12]\\d|3[01])([-/.])(?:0?[1-9]|1[0-2])\\1(?:19|20)?\\d\\d");
    private static final Pattern COUNT = Pattern.compile("^\\d{1,2}\\s?[x×]\\s?", Pattern.CASE_INSENSITIVE);

    private ListedCallsigns() {
    }

    /** @return höchstens so viele wie Fahrzeuge, in der Reihenfolge der Zeile */
    static List<String> of(String row, int count) {
        String text = COUNT.matcher(StationReader.FORMER.matcher(LineTimes.beforeOthers(row)).replaceAll(" ")).replaceFirst("").strip();
        Set<String> found = new LinkedHashSet<>();
        for (Pattern pattern : List.of(SPOKEN, OTHER_WORD, BARE, AIR)) {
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
                boolean number = NUMBERED.matcher(type).find() && Integer.parseInt(name.substring(0, name.indexOf('/'))) > 7;
                if (!number && !DATE.matcher(name).matches() && found.stream().noneMatch(f -> f.endsWith(name))) {
                    found.add(name);
                }
            }
        }
        return new ArrayList<>(found).subList(0, Math.min(count, found.size()));
    }

    private static void collect(Set<String> found, Matcher matcher, String text) {
        while (matcher.find()) {
            String name = GAP.matcher(matcher.group()).replaceFirst("");
            // „Florian Musterdorf LF 20“ nennt keine Nummer, sondern den Typ.
            String words = name.replaceFirst("\\d.*$", "");
            if (name.length() <= MAX_LENGTH && (!VEHICLE.matcher(words).find() || SHORT_PLACE.matcher(name).matches()) && !name.endsWith("24/7") && !DATE.matcher(name).matches()) {
                found.add(name);
            }
        }
    }
}
