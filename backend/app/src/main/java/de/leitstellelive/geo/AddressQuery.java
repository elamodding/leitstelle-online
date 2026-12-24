package de.leitstellelive.geo;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Eine eingetippte Adresse. Was fehlt, ist leer. */
record AddressQuery(String street, String number, String postcode, String city) {

    /** Straße, Hausnummer wie 12, 12a, 12 a oder 12-14, danach beliebiger Rest. */
    private static final Pattern NUMBER =
            Pattern.compile("(.*?[^\\d\\s,].*?)\\s+(\\d{1,4}(?:\\s?[a-zA-Z])?(?:[-/]\\d{1,4}[a-zA-Z]?)?)(?:\\s*,\\s*|\\s+|$)(.*)");
    private static final Pattern POSTCODE = Pattern.compile("(\\d{5})\\b\\s*(.*)");

    static AddressQuery parse(String text) {
        Matcher number = NUMBER.matcher(text);
        if (number.matches()) {
            return of(number.group(1), number.group(2).replace(" ", ""), number.group(3));
        }
        int comma = text.indexOf(',');
        if (comma > 0) {
            return of(text.substring(0, comma), "", text.substring(comma + 1));
        }
        Matcher code = Pattern.compile("(.*?\\D)\\s+(\\d{5}\\b.*)").matcher(text);
        return code.matches() ? of(code.group(1), "", code.group(2)) : of(text, "", "");
    }

    private static AddressQuery of(String street, String number, String place) {
        String rest = place.replace(',', ' ').strip();
        Matcher code = POSTCODE.matcher(rest);
        return code.matches() ? new AddressQuery(clean(street), number, code.group(1), code.group(2).strip())
                : new AddressQuery(clean(street), number, "", rest);
    }

    private static String clean(String street) {
        return street.replace(',', ' ').strip();
    }

    /** Nur Text ohne erkannte Hausnummer und ohne Ort. */
    boolean isPlain() {
        return number.isEmpty() && postcode.isEmpty() && city.isEmpty();
    }
}
