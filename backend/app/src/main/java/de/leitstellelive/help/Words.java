package de.leitstellelive.help;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Zerlegt deutschen Text in vergleichbare Wortstämme. Einfach gehalten, dafür ohne fremden Dienst und sofort fertig. */
final class Words {

    private static final Pattern WORD = Pattern.compile("[a-z0-9]+");
    private static final List<String> ENDINGS = List.of("ern", "em", "er", "en", "es", "e", "s", "n", "t");
    private static final Set<String> STOP = Set.of(("aber allein alleine alle allem allen als also am an auch auf aus bei beim bin bis bist da dabei damit dann das dass dein deine deinem deinen dem den denn der des die dies "
            + "diese diesem dieser dieses doch dort du durch ein eine einem einen einer eines er es etwas fur gar geht gibt habe haben hab hallo hat hatte hi ich ihr im immer in ins ist ja jemand jetzt "
            + "kann kannst kein keine konnen konnt lang lange los live machen mach macht man mal mehr mein meine meinem meinen meiner mich mir mit muss mussen nach nicht nichts noch nun nur ob oder schon sein seine selbst sich sie sind so "
            + "soll sollen spiel uber um und uns unter viel viele vom von vor war warum was weg weil weiss welche welcher welches wenn wer werd werden wie wieder will wir wird wo wofur woher wozu zu zum zur bitte danke eigentlich eigene moin hey").split(" "));
    /** Damit bedankt oder begrüßt man sich, eine Frage ist es nicht. */
    private static final Set<String> CHAT = Set.of(("abend alles cool danke dankeschon dir euch guten gut jo klar klasse morgen nice ok okay perfekt prima super tag top toll tschuss dank verstanden vielen").split(" "));
    private static final Pattern NAME = Pattern.compile("leitstelle[ -]?live");
    /** Was Spieler sagen und wie es im Spiel heißt. */
    private static final Map<String, List<String>> SAME = stems(Map.ofEntries(Map.entry("verband", List.of("verbund")), Map.entry("gilde", List.of("verbund")), Map.entry("clan", List.of("verbund")),
            Map.entry("geld", List.of("credit")), Map.entry("coin", List.of("credit")), Map.entry("kohle", List.of("credit")), Map.entry("account", List.of("konto")), Map.entry("acc", List.of("konto")),
            Map.entry("auto", List.of("fahrzeug")), Map.entry("fzg", List.of("fahrzeug")), Map.entry("kfz", List.of("fahrzeug")), Map.entry("leute", List.of("personal")), Map.entry("mitarbeiter", List.of("personal")),
            Map.entry("krankenwag", List.of("rtw", "rettungswag")), Map.entry("streifenwag", List.of("fustw", "streifenwag")), Map.entry("quest", List.of("mission")), Map.entry("bug", List.of("fehl")),
            Map.entry("kaputt", List.of("fehl")), Map.entry("delet", List.of("losch")), Map.entry("verschwind", List.of("losch")), Map.entry("ausbild", List.of("lehrgang")), Map.entry("schulung", List.of("lehrgang")),
            Map.entry("darlehen", List.of("kredit")), Map.entry("handy", List.of("browser")), Map.entry("app", List.of("browser")), Map.entry("skin", List.of("grafikpack")), Map.entry("bild", List.of("grafikpack"))));

    private Words() {
    }

    static List<String> of(String text) {
        List<String> result = new ArrayList<>();
        for (String word : split(text)) {
            if (!STOP.contains(word)) {
                result.add(stem(word));
            }
        }
        return result;
    }

    /** Nur Dank, Gruß oder Füllwörter. */
    static boolean smallTalk(String text) {
        return split(text).stream().allMatch(w -> STOP.contains(w) || CHAT.contains(w));
    }

    private static Map<String, List<String>> stems(Map<String, List<String>> words) {
        return words.entrySet().stream().collect(Collectors.toMap(e -> stem(split(e.getKey()).get(0)), e -> e.getValue().stream().map(Words::stem).toList()));
    }

    private static List<String> split(String text) {
        String plain = text.toLowerCase(Locale.GERMAN).replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
                .replace("ae", "a").replace("oe", "o").replace("ue", "u");
        List<String> result = new ArrayList<>();
        Matcher found = WORD.matcher(NAME.matcher(plain).replaceAll(" "));
        while (found.find()) {
            result.add(found.group());
        }
        return result;
    }

    /** Die Wörter einer Frage, dazu die im Spiel üblichen. */
    static Set<String> asked(String question) {
        Set<String> result = new LinkedHashSet<>(of(question));
        for (String word : List.copyOf(result)) {
            result.addAll(SAME.getOrDefault(word, List.of()));
        }
        return result;
    }

    static String stem(String word) {
        String result = word;
        for (int i = 0; i < 2; i++) {
            String now = result;
            // Kurze Wörter sind meist Abkürzungen wie „elw“ oder „wls“.
            result = ENDINGS.stream().filter(e -> now.endsWith(e) && now.length() - e.length() >= 4).findFirst()
                    .map(e -> now.substring(0, now.length() - e.length())).orElse(now);
        }
        return result;
    }
}
