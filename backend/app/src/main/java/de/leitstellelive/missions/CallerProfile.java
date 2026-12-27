package de.leitstellelive.missions;

import de.leitstellelive.speech.Speaker;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Schätzt aus den Worten eines Anrufers, ob eine Frau, ein Mann oder ein Kind spricht. Stimme und Name sollen dazu passen. */
final class CallerProfile {

    private static final Pattern CHILD = Pattern.compile(
            "\\bich bin (erst )?(sechs|sieben|acht|neun|zehn|elf|zwölf)\\b|(Papa|Mama) hat gesagt|meine[rn]? Mama", Pattern.CASE_INSENSITIVE);
    private static final String START = "^(?:Ich bin |Hier ist |Hier spricht |Hier |Ich bin hier )?";
    private static final Pattern FEMALE = Pattern.compile(START
            + "(?:(?:die|eine|seine|ihre) |(?:die |eine )?(?:Mama|Mutter|Oma|Tochter|Schwester|Tante|Ehefrau|Frau)\\b|[A-ZÄÖÜ][a-zäöüß]{3,}in\\b)");
    private static final Pattern MALE = Pattern.compile(START
            + "(?!Hier|Uns|Mein|Dein|Sein|Ihr|Dies|Jed|Ein|Kein|Leider|Aber|Immer|Der |Mutter|Tochter|Schwester)(?:(?:der|ein|sein|ihr) |(?:der )?(?:Papa|Vater|Opa|Sohn|Bruder|Onkel|Ehemann|Herr)\\b|[A-ZÄÖÜ][a-zäöüß]*(?:er|wart|wirt|mann|ist|ant|ent|or|eur)\\b)");
    private static final Pattern HUSBAND = Pattern.compile("\\b[Mm]ein Mann\\b");
    private static final Pattern WIFE = Pattern.compile("\\b[Mm]eine Frau\\b");
    /** Endet auf -in, bezeichnet aber niemanden. */
    private static final Pattern THING = Pattern.compile(START + "[A-ZÄÖÜ][a-zäöüß]*(?:verein|schein|termin|rhein|magazin)\\b");
    private static final Set<String> WOMEN = Set.of("Anna", "Clara", "Elif", "Emma", "Fatma", "Greta", "Hannah", "Ida", "Ingrid", "Julia",
            "Katrin", "Lea", "Lina", "Marie", "Mia", "Mila", "Nele", "Olga", "Paula", "Petra", "Renate", "Sofia", "Ursula", "Yasmin", "Zoe",
            "Aylin", "Gisela", "Sabine", "Monika", "Claudia", "Susanne", "Andrea", "Laura", "Lisa", "Sarah", "Birgit", "Heike", "Karin");
    private static final Set<String> MEN = Set.of("Ben", "David", "Emil", "Felix", "Finn", "Henry", "Jan", "Jonas", "Karl", "Leon", "Lukas",
            "Markus", "Mehmet", "Milan", "Noah", "Oskar", "Paul", "Samuel", "Stefan", "Theo", "Tim", "Werner", "Bernd", "Thomas", "Michael",
            "Andreas", "Peter", "Wolfgang", "Klaus", "Jürgen", "Frank", "Uwe", "Ali", "Max", "Moritz", "Tobias");

    private CallerProfile() {
    }

    /** @return {@code null}, wenn der Text nichts verrät */
    static Speaker of(String caller, String opening) {
        if (CHILD.matcher(caller).find()) {
            return Speaker.CHILD;
        }
        if (FEMALE.matcher(caller).find() && !THING.matcher(caller).find() || HUSBAND.matcher(caller + " " + opening).find()) {
            return Speaker.FEMALE;
        }
        return MALE.matcher(caller).find() || WIFE.matcher(caller + " " + opening).find() ? Speaker.MALE : null;
    }

    private static final Pattern WORD = Pattern.compile("\\p{Lu}\\p{Ll}+");

    /** Nach dem Vornamen, den der Anrufer nennt. @return {@code null} bei unbekannten Namen */
    static Speaker byName(String text) {
        Matcher words = WORD.matcher(text);
        while (words.find()) {
            if (WOMEN.contains(words.group())) {
                return Speaker.FEMALE;
            }
            if (MEN.contains(words.group())) {
                return Speaker.MALE;
            }
        }
        return null;
    }

    /** Passt der Name zu dem, der spricht? Unbekannte Namen passen immer. */
    static boolean fits(Speaker speaker, String name) {
        Speaker named = byName(name);
        return speaker == null || speaker == Speaker.CHILD || named == null || named == speaker;
    }
}
