package de.leitstellelive.content;

import de.leitstellelive.content.Catalog.VehicleType;
import java.util.Set;

/** Hilfe, ohne die ein Einsatz auch zu schaffen ist. Kommt sie dazu, gibt es mehr Credits. */
public enum Extra {
    /** Unfallfahrzeuge abschleppen. */
    TOW("Abschleppdienst", Set.of("ABSCHLEPP", "PLATEAU", "LKWABS", "BERGEKRAN", "TIEFLADER"), "tow"),
    /** Angehörige, Zeugen und Einsatzkräfte betreuen. */
    PSNV("Krisenintervention", Set.of("PSNV", "PSNVBUS"), null),
    /** Betroffene unterbringen und verpflegen. */
    CARE("Betreuungsdienst", Set.of("BTFUE", "BTLKW", "BTMTW"), "care"),
    /** Volle Flaschen und frische Geräte für die Trupps. Damit geht auch die Arbeit schneller, siehe {@code missions.breathingSpeed}. */
    BREATHING("Atemschutz-Nachschub", Set.of("GWA"), null);

    private final String label;
    private final Set<String> roles;
    private final String capability;

    Extra(String label, Set<String> roles, String capability) {
        this.label = label;
        this.roles = roles;
        this.capability = capability;
    }

    public String label() {
        return label;
    }

    public boolean helps(VehicleType type) {
        return roles.stream().anyMatch(type::hasRole)
                || capability != null && type.capabilities().path(capability).asInt() > 0;
    }
}
