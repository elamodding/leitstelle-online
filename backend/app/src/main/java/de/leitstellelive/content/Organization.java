package de.leitstellelive.content;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Alle Organisationen an einer Stelle. Eine weitere braucht hier und in {@code frontend/src/lib/orgs.ts} einen Eintrag, dazu
 * den Schlüssel in den Schemas unter {@code seed/schema}. Alles andere sind Inhalte.
 */
public enum Organization {
    FIRE("fire", "Feuerwehr", "Einsatzkräfte der Feuerwehr", false, false),
    EMS("ems", "Rettungsdienst", "Kräfte des Rettungsdienstes", false, false),
    POLICE("police", "Landespolizei", "Kräfte der Landespolizei", false, false),
    THW("thw", "Katastrophenschutz", "Kräfte des Katastrophenschutzes", true, true),
    WATER("water", "Wasserrettung", "Kräfte der Wasserrettung", false, true),
    MOUNTAIN("mountain", "Bergrettung", "Kräfte der Bergrettung", false, true),
    SEA("sea", "Seenotrettung", "Kräfte der Seenotrettung", false, true),
    BUNDESWEHR("bundeswehr", "Bundeswehr", "Soldaten", true, true),
    FEDERAL_POLICE("federal-police", "Bundespolizei", "Kräfte der Bundespolizei", false, true),
    CUSTOMS("customs", "Zoll", "Zollkräfte", false, true),
    EOD("eod", "Kampfmittelräumdienst", "Kräfte des Kampfmittelräumdienstes", true, true),
    TOWING("towing", "Abschleppdienst", "Kräfte des Abschleppdienstes", false, true);

    /** Alle Schlüssel, zum Prüfen von Eingaben. */
    public static final String PATTERN = "fire|ems|police|thw|water|mountain|sea|bundeswehr|federal-police|customs|eod|towing";

    /** Einstellung, mit der das Team die Organisation abschaltet. */
    public static final String SETTING = "feature.org.";
    private static final Map<String, Organization> BY_KEY = Arrays.stream(values())
            .collect(Collectors.toMap(Organization::key, Function.identity()));

    private final String key;
    private final String label;
    private final String personnel;
    private final boolean nationwide;
    private final boolean optional;

    Organization(String key, String label, String personnel, boolean nationwide, boolean optional) {
        this.key = key;
        this.label = label;
        this.personnel = personnel;
        this.nationwide = nationwide;
        this.optional = optional;
    }

    public String key() {
        return key;
    }

    public String label() {
        return label;
    }

    /** Bezeichnung für ihr Personal in den Anforderungen eines Einsatzes. */
    public String personnel() {
        return personnel;
    }

    /** Hilft bundesweit, für ihre Fahrzeuge gilt keine Entfernungsgrenze. */
    public boolean nationwide() {
        return nationwide;
    }

    /** Lässt sie sich im Admin-Panel abschalten? Mit den übrigen fangen neue Spieler an. */
    public boolean optional() {
        return optional;
    }

    /** {@code null} bei einem unbekannten Schlüssel. */
    /** Die Schlüssel aller Organisationen. */
    public static Set<String> keys() {
        return BY_KEY.keySet();
    }

    public static Organization of(String key) {
        return BY_KEY.get(key);
    }
}
