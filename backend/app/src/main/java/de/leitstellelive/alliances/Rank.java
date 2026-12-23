package de.leitstellelive.alliances;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Ränge im Verbund und ihre Rechte. Neue Rechte werden nur hier zugeordnet. */
public enum Rank {
    LEADER("Leitung", 3, EnumSet.allOf(Right.class)),
    CO_LEADER("Co-Leitung", 2, EnumSet.allOf(Right.class)),
    TRAINING("Ausbildung", 1, EnumSet.of(Right.SCHOOLS, Right.MAJOR)),
    FINANCE("Finanzen", 1, EnumSet.of(Right.FINANCE, Right.SCHOOLS)),
    MODERATION("Moderation", 1, EnumSet.of(Right.NOTICE, Right.MEMBERS, Right.CHAT)),
    MEMBER("Mitglied", 0, EnumSet.noneOf(Right.class));

    public enum Right {
        /** Name, Kürzel, Beschreibung und Regeln ändern. */
        PROFILE,
        /** Mitteilung der Leitung ändern. */
        NOTICE,
        /** Bewerbungen bearbeiten, einladen, Mitglieder entfernen. */
        MEMBERS,
        /** Ränge vergeben. */
        RANKS,
        /** Abgabe festlegen, alle Verbundsgebäude bauen und erweitern. */
        FINANCE,
        /** Schulen bauen und erweitern. */
        SCHOOLS,
        /** Großlagen starten und beenden. */
        MAJOR,
        /** Fremde Chatnachrichten löschen. */
        CHAT
    }

    private final String label;
    private final int power;
    private final Set<Right> rights;

    Rank(String label, int power, Set<Right> rights) {
        this.label = label;
        this.power = power;
        this.rights = rights;
    }

    public String label() {
        return label;
    }

    public boolean has(Right right) {
        return rights.contains(right);
    }

    public List<Right> rights() {
        return List.copyOf(rights);
    }

    /** Nur wer über dem anderen Rang steht, darf ihn vergeben oder seinen Inhaber entfernen. */
    public boolean isAbove(Rank other) {
        return power > other.power;
    }
}
