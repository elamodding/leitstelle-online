package de.leitstellelive.admin;

/** Einzelrechte im Admin-Bereich. Welche Rolle welche hat, legt der Owner fest. Rollen vergibt nur der Owner. */
public enum Permission {
    DASHBOARD("Dashboard und Systemzustand ansehen"),
    STATISTICS("Statistiken über Spieler, Einsätze, Wirtschaft und Server ansehen"),
    LIVE_VIEW("Live-Leitstand ansehen"),
    LIVE_CONTROL("Einsätze erzeugen und steuern, Fahrzeuge zurückholen"),
    PLAYERS_VIEW("Spieler ansehen"),
    PLAYERS_EDIT("Gebäude, Fahrzeuge, Personal und Verbund von Spielern ändern"),
    PLAYERS_MONEY("Credits ändern"),
    PLAYERS_ACCOUNT("Sperren, stummschalten, Notizen und Nachrichten"),
    PLAYERS_LOGIN("Name, E-Mail-Adresse und Passwort ändern"),
    PLAYERS_DELETE("Konten löschen"),
    BULK("Massenaktionen"),
    ALLIANCES("Verbünde verwalten"),
    CONTENT("Inhalte, Texte, Funkrufnamen und Symbole bearbeiten"),
    ECONOMY("Wirtschaft einstellen und auswerten"),
    EVENTS("Events planen"),
    BOOSTERS("Booster vergeben und besondere Belohnungen planen"),
    CREATORS("Creator-Codes anlegen und ihre Belohnungen festlegen"),
    MODERATION("Meldungen bearbeiten, verwarnen, stummschalten, bis 30 Tage sperren"),
    APPLICATIONS("Bewerbungen für das Team lesen, entscheiden und das Formular einstellen"),
    COMMUNICATION("Ankündigungen, Neuigkeiten und Rundnachrichten"),
    TICKETS("Tickets bearbeiten"),
    SECURITY("Auffälligkeiten, Anmeldungen und IP-Sperren"),
    SYSTEM("Wartung, Spieleinstellungen, Warteschlange und Backups"),
    AUDIT("Audit-Log ansehen");

    private final String label;

    Permission(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
