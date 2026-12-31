package de.leitstellelive.admin;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * Einzelrechte im Admin-Bereich, geordnet wie seine Seiten. Welche Rolle welche hat, legt der Owner fest. Rollen vergibt nur der Owner.
 * Das erste Recht eines Bereichs erlaubt nur das Ansehen, die weiteren bauen darauf auf.
 */
public enum Permission {
    DASHBOARD(Area.OVERVIEW, null, "Übersicht ansehen", "Kennzahlen von heute, Verläufe und Systemzustand"),
    STATISTICS(Area.OVERVIEW, null, "Statistiken ansehen", "Zahlen über Spieler, Einsätze, Wirtschaft und Server"),
    AUDIT(Area.OVERVIEW, null, "Audit-Log ansehen", "Wer wann was geändert hat"),

    LIVE_VIEW(Area.LIVE, null, "Live-Leitstand ansehen", "Karte, laufende und geplante Einsätze, Fahrzeuge und Bereitstellungsräume"),
    LIVE_CREATE(Area.LIVE, LIVE_VIEW, "Einsätze erstellen", "Einsätze und Großlagen sofort starten, planen und wieder absagen"),
    LIVE_CONTROL(Area.LIVE, LIVE_VIEW, "Laufende Einsätze ändern", "Anforderungen ändern, eskalieren, Personen hinzufügen"),
    LIVE_FINISH(Area.LIVE, LIVE_VIEW, "Einsätze beenden und löschen", "Mit oder ohne Belohnung, auch auf der Seite eines Spielers"),
    LIVE_VEHICLES(Area.LIVE, LIVE_VIEW, "Fahrzeuge zurückholen", "Zur Wache zurückrufen oder auf Status 2 setzen"),
    LIVE_STAGING(Area.LIVE, LIVE_VIEW, "Bereitstellungsräume verwalten", "Einrichten, umbenennen, einer Lage zuordnen und auflösen"),

    PLAYERS_VIEW(Area.PLAYERS, null, "Spieler ansehen", "Konto, Gebäude, Fahrzeuge, Buchungen und Anmeldungen"),
    PLAYERS_MESSAGE(Area.PLAYERS, PLAYERS_VIEW, "Spielern schreiben", "Nachricht ins Postfach, Frage nach technischen Daten"),
    PLAYERS_ACCOUNT(Area.PLAYERS, PLAYERS_VIEW, "Sperren und stummschalten", "Ohne Höchstdauer, dazu Notizen des Teams zum Konto"),
    PLAYERS_EDIT(Area.PLAYERS, PLAYERS_VIEW, "Gebäude, Fahrzeuge und Personal ändern", "Auch Lehrgänge, Fahrzeuge zurückholen und den Verbund des Spielers"),
    PLAYERS_MONEY(Area.PLAYERS, PLAYERS_VIEW, "Credits ändern", "Gutschreiben, abziehen oder festlegen"),
    PLAYERS_RANK(Area.PLAYERS, PLAYERS_VIEW, "Rangpunkte und Social-Media-Status ändern", "Rang eines Spielers, Kennzeichen für Social-Media-Accounts"),
    PLAYERS_LOGIN(Area.PLAYERS, PLAYERS_VIEW, "Zugangsdaten ändern", "Name, E-Mail-Adresse und neues Passwort"),
    PLAYERS_DELETE(Area.PLAYERS, PLAYERS_VIEW, "Konten löschen", "Endgültig, mit allen Gebäuden und Daten"),
    BULK(Area.PLAYERS, null, "Massenaktionen ausführen", "Credits, Ausbildungen, Nachrichten und mehr für viele Spieler auf einmal"),

    ALLIANCES(Area.ALLIANCES, null, "Verbünde ansehen", "Profil, Mitglieder, Kasse, Events und Schwarzes Brett"),
    ALLIANCES_EDIT(Area.ALLIANCES, ALLIANCES, "Verbünde anlegen und bearbeiten", "Profil, Bilder, Ränge, Gebäude, Events, Werbung und Schwarzes Brett"),
    ALLIANCES_MEMBERS(Area.ALLIANCES, ALLIANCES, "Mitglieder verwalten", "Aufnehmen, Rang ändern, Leitung übertragen, entfernen"),
    ALLIANCES_MONEY(Area.ALLIANCES, ALLIANCES, "Kasse und Projekte ändern", "Buchungen, Abgabe, Projektstufen, Zuschüsse und Wochenziele"),
    ALLIANCES_DELETE(Area.ALLIANCES, ALLIANCES, "Verbünde zusammenlegen und auflösen", "Lässt sich nicht rückgängig machen"),

    MODERATION(Area.MODERATION, null, "Moderation ansehen", "Meldungen, eingereichte Grafiken, Töne und Einsätze, Wortfilter"),
    MODERATION_REPORTS(Area.MODERATION, MODERATION, "Meldungen bearbeiten", "Verwarnen, stummschalten, bis 30 Tage sperren, Beiträge im Forum löschen"),
    MODERATION_REVIEW(Area.MODERATION, MODERATION, "Grafiken, Töne und Einsätze prüfen", "Freigeben, ablehnen, löschen und das Gestalten sperren"),
    MODERATION_WORDS(Area.MODERATION, MODERATION, "Wortfilter ändern", "Wörter, die im Spiel nicht erlaubt sind"),

    TICKETS(Area.SUPPORT, null, "Tickets lesen", "Alle Anfragen samt internen Notizen"),
    TICKETS_ANSWER(Area.SUPPORT, TICKETS, "Tickets bearbeiten", "Antworten, übernehmen, zuweisen, erledigen und zusammenfassen"),
    TICKETS_TEMPLATES(Area.SUPPORT, TICKETS, "Antwortvorlagen ändern", "Anlegen, ändern und löschen"),
    APPLICATIONS(Area.SUPPORT, null, "Bewerbungen lesen", "Wer ins Team möchte, mit allen Antworten"),
    APPLICATIONS_DECIDE(Area.SUPPORT, APPLICATIONS, "Bewerbungen entscheiden", "Annehmen, ablehnen, löschen und Notizen schreiben"),
    APPLICATIONS_FORM(Area.SUPPORT, APPLICATIONS, "Bewerbungsformular ändern", "Posten, Fragen, Mindestalter und ob Bewerbungen offen sind"),

    COMMUNICATION(Area.COMMUNITY, null, "Kommunikation ansehen", "Ankündigungen, Nachrichten, Antworten auf Pop-ups, Forum und Wiki"),
    COMMUNICATION_ANNOUNCE(Area.COMMUNITY, COMMUNICATION, "Ankündigungen und Pop-ups", "Schreiben, ändern und löschen"),
    COMMUNICATION_MESSAGES(Area.COMMUNITY, COMMUNICATION, "Nachrichten an viele Spieler", "Rundnachrichten ins Postfach"),
    COMMUNICATION_NEWS(Area.COMMUNITY, COMMUNICATION, "Neuigkeiten und News-Website", "Artikel veröffentlichen, Website öffnen und schließen"),
    COMMUNICATION_NEWSLETTER(Area.COMMUNITY, COMMUNICATION, "Newsletter", "E-Mails an alle, die ihn bestellt haben"),
    COMMUNICATION_FORUM(Area.COMMUNITY, COMMUNICATION, "Forum einrichten", "Bereiche, Markierungen und der Abgleich mit Discord"),
    COMMUNICATION_WIKI(Area.COMMUNITY, COMMUNICATION, "Wiki bearbeiten", "Anleitungen und Hinweise des Teams"),

    CONTENT(Area.CONTENT, null, "Inhalte ansehen", "Einsätze, Fahrzeuge, Gebäude, Lehrgänge, Texte und Globale Schulen"),
    CONTENT_EDIT(Area.CONTENT, CONTENT, "Inhalte bearbeiten", "Anlegen, ändern, einspielen und eigene Einsätze ins Spiel übernehmen"),
    CONTENT_TEXTS(Area.CONTENT, CONTENT, "Texte, Funkrufnamen und Symbole", "Textbausteine und Funkrufnamen ändern, Symbole hochladen"),
    CONTENT_VIDEOS(Area.CONTENT, CONTENT, "Video-Fenster verwalten", "Video des Teams und Videos der Spieler"),
    CONTENT_SCHOOLS(Area.CONTENT, CONTENT, "Globale Schulen verwalten", "Bauen, Lehrgänge festlegen und abreißen"),
    EVENTS(Area.CONTENT, null, "Events ansehen", "Laufende, geplante und beendete Events"),
    EVENTS_EDIT(Area.CONTENT, EVENTS, "Events planen", "Anlegen, ändern und löschen"),

    ECONOMY(Area.REWARDS, null, "Wirtschaft und Ränge ansehen", "Preise, Vergütung und die Laufbahn der Spieler"),
    ECONOMY_EDIT(Area.REWARDS, ECONOMY, "Preise und Vergütung ändern", "Alle Einstellungen der Wirtschaft"),
    RANKS_EDIT(Area.REWARDS, ECONOMY, "Ränge der Spieler ändern", "Namen, Schwellen und Prämien"),
    BOOSTERS(Area.REWARDS, null, "Belohnungen ansehen", "Booster, Missionen, Auszeichnungen, Meilensteine und Feiertage"),
    BOOSTERS_GIVE(Area.REWARDS, BOOSTERS, "Booster und Auszeichnungen vergeben", "An Spieler verschenken und wieder zurücknehmen"),
    BOOSTERS_EDIT(Area.REWARDS, BOOSTERS, "Belohnungen einstellen", "Besondere Belohnungen, Missionen, Auszeichnungen, Meilensteine und Feiertage"),
    CREATORS(Area.REWARDS, null, "Creator-Codes ansehen", "Codes und die geworbenen Spieler"),
    CREATORS_EDIT(Area.REWARDS, CREATORS, "Creator-Codes verwalten", "Anlegen, abschalten, löschen und ihre Belohnungen festlegen"),

    SECURITY(Area.SYSTEM, null, "Sicherheit ansehen", "Auffälligkeiten, Adressen, Anmeldungen und Sperrliste"),
    SECURITY_BLOCK(Area.SYSTEM, SECURITY, "Adressen sperren", "IP-Adressen sperren und Sperren aufheben"),
    SYSTEM(Area.SYSTEM, null, "System ansehen", "Spieleinstellungen, Wartung, Warteschlange und Backups"),
    SYSTEM_SETTINGS(Area.SYSTEM, SYSTEM, "Spieleinstellungen ändern", "Alle Schalter und Werte, dazu die Adressen der Websites"),
    SYSTEM_MAINTENANCE(Area.SYSTEM, SYSTEM, "Wartungsmodus schalten", "Einschalten, planen und beenden"),
    SYSTEM_JOBS(Area.SYSTEM, SYSTEM, "Warteschlange neu starten", "Hängende Aufgaben noch einmal ausführen"),
    SYSTEM_BACKUP(Area.SYSTEM, SYSTEM, "Backups erstellen", "Wiederherstellen darf nur der Owner");

    /** Überschriften der Liste, in dieser Reihenfolge. */
    public enum Area {
        OVERVIEW("Überblick"), LIVE("Live-Leitstand"), PLAYERS("Spieler"), ALLIANCES("Verbünde"), MODERATION("Moderation"),
        SUPPORT("Tickets und Bewerbungen"), COMMUNITY("Kommunikation"), CONTENT("Spielinhalte und Events"),
        REWARDS("Wirtschaft und Belohnungen"), SYSTEM("Sicherheit und System");

        private final String label;

        Area(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private final Area area;
    private final Permission needs;
    private final String label;
    private final String hint;

    Permission(Area area, Permission needs, String label, String hint) {
        this.area = area;
        this.needs = needs;
        this.label = label;
        this.hint = hint;
    }

    public Area area() {
        return area;
    }

    /** Recht zum Ansehen, ohne das dieses nichts nützt. {@code null}, wenn es für sich steht. */
    public Permission needs() {
        return needs;
    }

    public String label() {
        return label;
    }

    public String hint() {
        return hint;
    }

    /** Ergänzt die Rechte zum Ansehen, auf denen die übrigen aufbauen. */
    static Set<Permission> complete(Collection<Permission> chosen) {
        Set<Permission> result = EnumSet.noneOf(Permission.class);
        for (Permission p : chosen) {
            result.add(p);
            if (p.needs != null) {
                result.add(p.needs);
            }
        }
        return result;
    }
}
