package de.leitstellelive.admin;

/** Einzelrechte im Admin-Bereich. Welche Rolle welche hat, legt der Owner fest. Rollen vergibt nur der Owner. */
public enum Permission {
    DASHBOARD("Dashboard und Systemzustand ansehen"),
    LIVE_VIEW("Live-Leitstand ansehen"),
    LIVE_CONTROL("Einsätze erzeugen und steuern, Fahrzeuge zurückholen"),
    PLAYERS_VIEW("Spieler ansehen"),
    PLAYERS_EDIT("Gebäude, Fahrzeuge, Personal und Verbund von Spielern ändern"),
    PLAYERS_MONEY("Credits und Premiumwährung ändern"),
    PLAYERS_ACCOUNT("Sperren, stummschalten, Notizen und Nachrichten"),
    PLAYERS_LOGIN("Name, E-Mail-Adresse und Passwort ändern"),
    PLAYERS_DELETE("Konten löschen"),
    BULK("Massenaktionen"),
    ALLIANCES("Verbünde verwalten"),
    CONTENT("Inhalte bearbeiten"),
    AUDIT("Audit-Log ansehen");

    private final String label;

    Permission(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
