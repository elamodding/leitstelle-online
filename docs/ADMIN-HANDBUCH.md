# Admin-Handbuch

Verwaltung von Leitstelle-Live, Stand Version 0.6.0. Technische Angaben: [API](api.md),
[Architektur](architektur.md). Betrieb des Servers: [INSTALL.md](../INSTALL.md).

## Zugang

- Adresse: `/admin`, im Spiel über den Knopf „Admin“ in der Kopfzeile (nur für Teamkonten sichtbar)
- Voraussetzung: Teamrolle (Support, Content-Editor, Moderator, Admin oder Owner). Ohne Teamrolle meldet der
  Server „nicht gefunden“, die Seite zeigt „Kein Zugang“
- Anmeldung wie im Spiel, danach zusätzlich ein sechsstelliger Code aus einer Authenticator-App
- Erstes Teamkonto (Owner): vom Installer angelegt, weitere über die Seite „Team und Rechte“ oder
  `leitstelle-live create-admin`

### Zweiten Faktor einrichten

Einmalig beim ersten Öffnen von `/admin`:

1. Passwort erneut eingeben
2. QR-Code mit der Authenticator-App scannen oder den Schlüssel von Hand eintragen
3. Sechsstelligen Code aus der App bestätigen

Hinweise:

- Bestätigung gilt 12 Stunden für diese Sitzung. Danach oder nach neuer Anmeldung ist wieder ein Code fällig
- Jeder Code gilt nur einmal. Nach „Der Code wurde schon benutzt“ den nächsten abwarten
- Uhr des Telefons und des Servers müssen stimmen (Toleranz ein Zeitfenster von 30 Sekunden)
- Höchstens 8 Versuche in 15 Minuten
- „Zum Spiel“ verlässt den Admin-Bereich und verwirft die Bestätigung, die Anmeldung im Spiel bleibt

### Verlorenes Telefon

- Owner: „Team und Rechte“, beim Mitglied „2FA zurücksetzen“ (auch in der Spielerakte)
- Ohne verfügbaren Owner auf dem Server: `sudo leitstelle-live reset-2fa`, dann Benutzername eingeben

In beiden Fällen enden alle Sitzungen des Kontos. Beim nächsten Besuch wird die App neu eingerichtet.

## Rollen und Rechte

Der Owner hat immer alle Rechte. Die Rechte der anderen Teamrollen ändert nur der Owner („Team und Rechte“,
Abschnitt „Rechte je Rolle“). Speichern meldet alle Mitglieder der Rolle ab.

Vorgabe nach der Installation bzw. dem Update:

| Recht | Admin | Moderator | Content-Editor | Support |
|---|---|---|---|---|
| Dashboard und Systemzustand ansehen | ja | ja | ja | ja |
| Live-Leitstand ansehen | ja | ja | | ja |
| Einsätze erzeugen und steuern, Fahrzeuge zurückholen | ja | | | |
| Spieler ansehen | ja | ja | | ja |
| Gebäude, Fahrzeuge, Personal und Verbund von Spielern ändern | ja | | | |
| Credits und Premiumwährung ändern | ja | | | |
| Sperren, stummschalten, Notizen und Nachrichten | ja | ja | | |
| Name, E-Mail-Adresse und Passwort ändern | ja | | | |
| Konten löschen | ja | | | |
| Massenaktionen | ja | | | |
| Verbünde verwalten | ja | | | |
| Inhalte bearbeiten | ja | | ja | |
| Audit-Log ansehen | ja | | | |

Nur der Owner: Rollen vergeben, Rechte ändern, zweiten Faktor zurücksetzen, Seite „Team und Rechte“.

Rangschutz: Wer nicht Owner ist, kann Konten gleichen oder höheren Ranges nicht ändern (Ausnahme: das eigene
Konto). Reihenfolge: Support, Content-Editor, Moderator, Admin, Owner. Nicht erfasst: Postfachnachrichten,
Verbundsaktionen, Massenaktionen und Eingriffe in Einsätze. Die eigene Rolle lässt sich nicht ändern.

## Seiten

| Seite | Recht | Aufgaben |
|---|---|---|
| Dashboard | Dashboard | Kennzahlen, Verläufe, Systemzustand |
| Live-Leitstand | Leitstand ansehen | Lage aller Spieler, Einsätze erzeugen und steuern |
| Spieler | Spieler ansehen | Suche, Spielerakte, Eingriffe |
| Verbünde | Verbünde verwalten | Profil, Mitglieder, Kasse, Zusammenlegen, Auflösen |
| Massenaktionen | Massenaktionen | Credits, Ausbildung oder Nachricht für viele |
| Inhalte | Inhalte bearbeiten | Einsatzvorlagen, Fahrzeug-, Gebäude- und Lehrgangstypen |
| Audit-Log | Audit-Log ansehen | Nachvollziehen aller Änderungen |
| Team und Rechte | nur Owner | Rollen, Rechte, zweiter Faktor |

Die Navigation zeigt nur Seiten, für die das Recht vorliegt.

## Dashboard

- Kacheln: Spieler online, Registrierungen (heute, 7 Tage), offene Einsätze, Alarmierungen je Minute
  (Mittel der letzten 5 Minuten), Verbünde, offene Chat-Meldungen, Credits im Umlauf
- Diagramme (24 Stunden oder 7 Tage): Spieler online, neue Einsätze je Stunde, Credits im Umlauf
- Messwerte alle 5 Minuten, Aufbewahrung 90 Tage. Direkt nach dem Update sind die Verläufe noch leer
- Systemzustand: Version, Laufzeit, Prozessor, Arbeitsspeicher, Datenbank- und Live-Verbindungen,
  überfällige Aufgaben, Antwortzeit Routing, Fehlerrate der letzten 15 Minuten
- Karte: Schwerpunkte der offenen Einsätze
- Chat-Meldungen werden nur gezählt. Die Bearbeitung folgt in 0.7.0

## Live-Leitstand

Links die Karte mit offenen Einsätzen und ausgerückten Fahrzeugen (live), rechts die Reiter „Lage“, „Einsatz
erstellen“ und „Erstellte Einsätze“.

- Lage: Liste der Einsätze (höchstens 200 Zeilen), Filter nach Text, Spieler, Verbund und „Nur
  Admin-Einsätze und Events“, Ortssuche auf der Karte
- Fahrzeug anklicken: Status, Besitzer, zugehöriger Einsatz, Rückruf und „Auf Status 2 setzen“
  (Knöpfe nur mit Recht an Spielern)

### Einsatz erstellen: Beispiel Unwetterlage

Ziel: je Spieler im betroffenen Gebiet drei Einsätze „Wasser im Keller“.

1. Reiter „Einsatz erstellen“
2. Empfänger „Spieler in einer Region“, „Region zeichnen“: mindestens drei Punkte auf der Karte um das
   betroffene Gebiet. Empfänger ist, wer dort mindestens ein Gebäude hat
3. „Nur gerade aktive Spieler“ eingeschaltet lassen, damit Abwesende keine Einsätze sammeln
4. Ort „Verteilt in einem Gebiet“, „Gebiet zeichnen“: Fläche, in der die Einsätze entstehen (mindestens drei
   Punkte). Alternativ „Nahe einer Wache des Spielers“, dann liegt jeder Einsatz beim Empfänger
5. Anzahl je Spieler: 3
6. Vorlage „Wasser im Keller“ wählen. Alternativ „Frei definiert“: Stichwort, Organisation, Meldebild, Dauer,
   Credits und Anforderungen selbst festlegen
7. Sonderbelohnung: Zuschlag in Credits je Einsatz (0 = keiner)
8. Kennzeichnung „Admin-Einsatz“ oder „Event“
9. Hinweis, zum Beispiel „Unwetter über der Region, mit Wassereinsätzen ist zu rechnen“. Erscheint beim Start
   als Banner mit Ton
10. Optional „Später starten“ mit Startzeit (höchstens 90 Tage im Voraus)
11. „Einsatz senden“ bzw. „Einplanen“

Regeln:

- Höchstens 200 Einsätze je Empfänger und 2000 je Auftrag
- Einsatzorte liegen an befahrbaren Straßen in Deutschland. Die Einsätze entstehen nacheinander im
  Hintergrund, auch über einen Neustart hinweg
- Empfänger werden erst zum Startzeitpunkt bestimmt
- Admin-Einsätze und Events zählen nicht zur Höchstzahl gleichzeitiger Einsätze
- „Alle Spieler“ meint alle mit mindestens einem Fahrzeug
- Geprüft wird nicht, ob der Fuhrpark der Empfänger die Anforderungen erfüllen kann

Reiter „Erstellte Einsätze“: Zustand (geplant, gestartet, abgesagt, fehlgeschlagen), Fortschritt und
Fehlschläge. Geplante Aufträge lassen sich absagen, gestartete nicht.

### Großlage bei Verbünden

- Empfänger „Ein Verbund (Großlage)“, Verbund suchen
- Ort: Punkt oder Gebiet, „Nahe einer Wache“ entfällt
- Zur Wahl stehen nur Großlagen-Vorlagen, alternativ freie Definition
- Alle Mitglieder können Fahrzeuge schicken, die Vergütung wird nach helfenden Fahrzeugen geteilt
- Höchstzahl, Wartezeit und Mindestmitgliederzahl für Großlagen der Spieler gelten hier nicht

### Laufende Einsätze steuern

Einsatz in der Liste oder auf der Karte öffnen:

| Aktion | Wirkung |
|---|---|
| Anforderungen ändern | ersetzt die Anforderungen, Eintrag im Einsatzverlauf |
| Eskalieren zu | sofortiger Wechsel auf die gewählte Vorlage, auch während der Abarbeitung. Danach keine weitere Eskalation von selbst |
| Personen hinzufügen | 1 bis 20 Patienten oder Gefangene. Transport setzt Betten bzw. Zellen beim Empfänger voraus |
| Mit Belohnung beenden | volle Vergütung, Personen werden entlassen |
| Ohne Belohnung beenden | Abbruch |
| Löschen | Einsatz verschwindet ohne Hinweis, Fahrzeuge rücken ein. Nicht bei laufenden Transporten |

Fahrzeuge: „Zur Wache zurückholen“ (Fahrt über die Straße) oder „Auf Status 2 setzen“ (sofort auf der Wache,
für hängende Fahrzeuge, ein laufender Transport endet).

## Was Spieler sehen

- Kennzeichnung „Admin-Einsatz“ oder „Event“ in der Einsatzliste, dazu eine Meldung beim Entstehen
- Hinweis als Banner über der Spielfläche, bis zum Schließen, mit Signalton (falls eingeschaltet)
- Postfach in der Kopfzeile („Post“) mit Zähler für Ungelesenes. Nachrichten lassen sich lesen und löschen,
  nicht beantworten
- Buchungen im Kontoauszug als „Admin-Buchung: <Begründung>“. Die Begründung ist also für den Spieler lesbar
- Bei Sperre: Abmeldung, bei der Anmeldung Ende und Sperrgrund
- Bei Stummschaltung: keine Chatnachrichten, Hinweis mit Ende
- Geänderte Inhalte, Gebäude oder Fahrzeuge erscheinen ohne Neuladen

## Spielerverwaltung

Suche nach Teil von Name oder E-Mail-Adresse, genauer Nummer oder genauer IP-Adresse, 50 Treffer je Seite.

Spielerakte, Reiter: Übersicht, Gebäude und Fahrzeuge, Personal, Einsätze, Kontoauszug, Anmeldungen,
Verlauf (Audit-Einträge zum Konto, mit Recht „Audit-Log ansehen“).

| Bereich | Aufgaben |
|---|---|
| Geld | Credits oder Premiumwährung buchen (dazu, abziehen, setzen), Begründung Pflicht, kein Stand unter 0 |
| Sperre und Notizen | Sperre befristet oder dauerhaft mit Grund, Stummschaltung bis Zeitpunkt, Premium bis, interne Notizen |
| Anmeldung | Name und E-Mail-Adresse ändern, neues Passwort erzeugen (nur einmal sichtbar, selbst weitergeben) |
| Nachricht | Betreff und Text ins Postfach |
| Gebäude | anlegen, Name, Ausbaustufe (1 bis 10) und Erweiterungen setzen, verschieben, löschen, alles ohne Kosten |
| Fahrzeuge | hinzufügen, umbenennen, versetzen (nur Status 2), zurückrufen, zurücksetzen, löschen |
| Personal | Personal einstellen, Ausbildungen ohne Lehrgang vergeben, laufende Lehrgänge sofort beenden |
| Konto löschen | endgültig, Bestätigung durch Eingabe des Namens |

Einschränkungen:

- Sich selbst sperren oder löschen ist nicht möglich
- Gebäude lassen sich nur löschen, wenn alle zugehörigen Fahrzeuge auf der Wache sind und kein Transport
  dorthin läuft. Fahrzeuge lassen sich nur auf der Wache löschen, die Besatzung bleibt
- Premiumwährung und „Premium bis“ haben im Spiel noch keine Wirkung

### Leseansicht

„Als Spieler ansehen“ öffnet das Spiel in einem neuen Tab (`/?ansicht=<Nummer>`) mit dem Stand des Spielers.
Ändern lässt sich nichts, ein Banner weist darauf hin. Aktualisierung alle 5 Sekunden statt live. Die
Bestätigung des zweiten Faktors muss gültig sein. Geflüsterte Nachrichten zeigt die Ansicht nicht.

## Verbünde

Liste mit Suche nach Name, Kürzel oder Nummer. Anlegen mit Name, Kürzel, Beschreibung und Leitung.

Verbundsakte:

- Profil: Name, Kürzel, Beschreibung, Regeln, Aushang
- Mitglieder: aufnehmen (verlässt dabei den bisherigen Verbund), Rang ändern, Leitung übertragen, entfernen.
  Die Oberfläche verlangt dafür zusätzlich das Recht an Spielern. Wer leitet, wird erst nach Übertragung der Leitung entfernt
- Kasse: gutschreiben, abziehen oder Stand setzen mit Begründung, Abgabe 0 bis 50 %
- Verbundsgebäude: anlegen und ändern wie bei Spielern
- Zusammenlegen: Mitglieder, Kasse und Gebäude eines zweiten Verbunds gehen über, dieser wird aufgelöst,
  seine Großlagen enden. Die Höchstzahl der Mitglieder gilt
- Auflösen: endgültig, Bestätigung durch Eingabe des Kürzels

## Massenaktionen

Empfänger: alle Spieler (einschließlich Teamkonten) oder die Mitglieder eines Verbunds.

| Aktion | Angaben |
|---|---|
| Credits | 1 bis 100.000.000 je Spieler, Begründung (höchstens 200 Zeichen, im Kontoauszug sichtbar) |
| Ausbildung | Lehrgang, geht an das gesamte passende Personal |
| Nachricht | Betreff und Text ins Postfach |

Ablauf: Eingaben, „Vorschau“ mit Zahl der Betroffenen, „Jetzt starten“. Der Lauf arbeitet im Hintergrund,
übersteht Neustarts und bedenkt niemanden doppelt. Später registrierte Konten zählen nicht. Spieler, bei
denen die Aktion scheitert, stehen unter „Übersprungen“. Ein Lauf lässt sich nicht abbrechen oder rückgängig
machen.

## Inhalte

Vier Arten: Einsatzvorlagen, Fahrzeugtypen, Gebäudetypen, Lehrgänge. Liste mit Suche, Filter nach
Organisation und Zustand, Spalte „Verwendet“.

- Bearbeitung als Formular oder JSON, Format wie die Dateien unter `seed/`
- Schlüssel: nach dem Anlegen fest. Organisation von Fahrzeug-, Gebäude- und Lehrgangstypen ebenfalls
- Prüfung beim Speichern: Schema, Verweise (Funktionen, Lehrgänge, Gebäude, Eskalationsziele, keine Kreise),
  Wahrscheinlichkeiten zusammen höchstens 100 %, mindestens ein aktives Grundfahrzeug je Organisation.
  Gespeichert wird alles oder nichts
- Testlauf (nur Einsatzvorlagen): erzeugt den Einsatz mit dem ungespeicherten Stand nur für dich im Spiel,
  nahe einer eigenen Wache oder an gewähltem Ort. Testeinsätze bringen keine Credits
- Versionen: jeder frühere Stand bleibt erhalten (Liste der letzten 50). „Ins Formular laden“, dann
  speichern
- Export: alle Einträge einer Art als JSON. Import: Vorschau (neu, geändert, unverändert), höchstens
  2000 Einträge. Neue Einträge werden Entwürfe, vorhandene behalten ihren Zustand
- Sammeländerung: aktivieren, deaktivieren, bei Einsätzen Credits um -90 bis +500 %

### Inaktiv statt löschen

- Inaktive Einsatzvorlagen entstehen nicht mehr
- Inaktive Typen lassen sich nicht mehr kaufen oder bauen, vorhandene bleiben bei den Spielern
- Löschen geht nur bei selbst angelegten Entwürfen, die nirgends vorkommen. Mitgelieferte Inhalte lassen
  sich nur deaktivieren
- Gebaute Erweiterungen lassen sich aus einem Gebäudetyp nicht entfernen

### Verhältnis zu den Updates

Maßgeblich ist die Datenbank. Updates ergänzen nur neue Einträge, geänderte Werte bleiben. Was im Editor
geleert wurde, bleibt leer.

## Audit-Log

Jede Änderung im Admin-Bereich: Zeit, Teammitglied, Aktion, Ziel, Begründung, vorher und nachher, IP-Adresse.
Suche über Name, Aktion, Ziel oder Begründung, 50 Einträge je Abruf. Einträge lassen sich nicht bearbeiten
und werden nicht automatisch gelöscht. Nicht protokolliert: Ansehen, Anmeldungen (siehe unten), Eingriffe
über die Kommandozeile.

## Datenschutz

### Anmeldeprotokoll

- Erfasst: Registrierung, Anmeldung, fehlgeschlagene Anmeldung bei vorhandenem Konto, Bestätigung des zweiten
  Faktors, jeweils mit IP-Adresse, Browserkennung und Zeit
- Löschung nach 90 Tagen
- Sichtbar mit Recht „Spieler ansehen“ (letzte 30 Einträge), dazu Konten mit gleicher IP-Adresse als Hinweis
  auf Mehrfachkonten. Gleiche IP allein ist kein Beweis (Haushalt, Mobilfunk)

### Konto löschen

- Entfernt Konto samt Gebäuden, Fahrzeugen, Personal, Einsätzen, Postfach und Anmeldeprotokoll
- Einziges Mitglied als Leitung: Verbund wird aufgelöst. Leitung mit weiteren Mitgliedern: zuerst Leitung
  übertragen
- Laufende Großlagen des Verbunds gehen an die aktuelle Leitung über
- Abgelehnt, solange zwischen dem Konto und anderen Spielern Transporte laufen
- Audit-Einträge zum Konto verlieren Name und Vorher-Nachher-Werte, die Nummer bleibt, ebenso Einträge zu
  Aufnahme, Rang und Austritt beim Verbund. Begründungen bleiben
- Sicherungen enthalten gelöschte Konten bis zu ihrem Ablauf
- Spieler können ihr Konto noch nicht selbst löschen
