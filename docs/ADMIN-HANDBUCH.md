# Admin-Handbuch

Verwaltung von Leitstelle-Live, Stand Version 0.9.3. Technische Angaben: [API](api.md),
[Architektur](architektur.md). Betrieb des Servers: [INSTALL.md](../INSTALL.md).

## Zugang

- Adresse: `/admin`, im Spiel über den Knopf „Admin“ in der Kopfzeile (nur für Teamkonten sichtbar)
- Voraussetzung: Teamrolle (Support, Content-Team, Moderator, Admin oder Owner). Ohne Teamrolle meldet der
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

- Bestätigung gilt 12 Stunden für diese Sitzung. Danach oder nach neuer Anmeldung ist wieder ein Code fällig, außer das Gerät ist gemerkt
- Jeder Code gilt nur einmal. Nach „Der Code wurde schon benutzt“ den nächsten abwarten
- Uhr des Telefons und des Servers müssen stimmen (Toleranz ein Zeitfenster von 30 Sekunden)
- Höchstens 8 Versuche in 15 Minuten
- „Zum Spiel“ verlässt den Admin-Bereich und verwirft die Bestätigung, die Anmeldung im Spiel bleibt

### Gerät merken

Setzt du bei der Eingabe des Codes den Haken „Dieses Gerät 30 Tage merken“, öffnet sich die Verwaltung in diesem Browser 30 Tage lang ohne neuen Code. Danach ist einmal wieder einer fällig.

- **Anmelden musst du dich trotzdem:** Gemerkt wird nur der Code, nicht dein Passwort. Ein anderes Konto hat im selben Browser nichts davon
- **Geräte ansehen und abmelden:** Unten links im Admin-Bereich auf das Schild-Symbol. Dort steht, welcher Browser gemerkt ist, wann er zuletzt benutzt wurde und wie lange er noch gilt
- **Von selbst abgemeldet:** Ein neues Passwort, ein anderer Teamrang, geänderte Rechte des Rangs und „2FA zurücksetzen“ melden alle Geräte des Kontos ab
- **Owner:** „Team und Rechte“ zeigt je Mitglied, wie viele Geräte gemerkt sind, und meldet sie mit „Geräte abmelden“ ab. Das Mitglied wird dabei auch überall aus dem Spiel abgemeldet, damit auf einem verlorenen Gerät nichts offen bleibt
- **Dauer:** „System“ → „Spieleinstellungen“ → „Anmeldung im Admin-Bereich“, 1 bis 90 Tage. Mit 0 ist das Merken ausgeschaltet, auch für schon gemerkte Geräte

Kreuze das nur auf eigenen Geräten an. Ist eines verloren, melde es hier ab und ändere dein Passwort.

### Verlorenes Telefon

- Owner: „Team und Rechte“, beim Mitglied „2FA zurücksetzen“ (auch in der Spielerakte)
- Ohne verfügbaren Owner auf dem Server: `sudo leitstelle-live reset-2fa`, dann Benutzername eingeben

In beiden Fällen enden alle Sitzungen des Kontos. Beim nächsten Besuch wird die App neu eingerichtet.

## Teamränge und Rechte

Der Owner hat immer alle Rechte. Name, Farbe und Rechte der anderen Teamränge ändert nur der Owner („Team und Rechte“, Abschnitt
„Teamränge und Rechte“). Neue Rechte melden alle Mitglieder des Rangs ab, ein neuer Name nicht.

Die 62 Rechte stehen dort nach Bereichen geordnet. Das erste eines Bereichs erlaubt nur das Ansehen, die eingerückten darunter das Ändern. Setzt
du einen Haken beim Ändern, kommt der fürs Ansehen von selbst dazu. „Alle“, „Nur ansehen“ und „Keine“ stellen einen ganzen Bereich ein. Wem das
Recht zum Ändern fehlt, der sieht die Seite, Knöpfe und Felder sind gesperrt oder ausgeblendet.

**Teamkonto löschen:** unter „Mitglieder“ mit „Konto löschen“. Zur Bestätigung tippst du den Namen ein, danach ist das Konto mit allen Gebäuden,
Fahrzeugen und Daten endgültig weg. Soll jemand nur das Team verlassen, wähle beim Teamrang „Spieler (aus dem Team)“. Wer einen Verbund mit weiteren
Mitgliedern leitet, muss die Leitung vorher abgeben. Das eigene Konto lässt sich hier nicht löschen.

Die 18 Ränge vom höchsten zum niedrigsten, mit den Rechten nach der Installation bzw. dem Update:

| Rang | Rechte zu Beginn |
|---|---|
| Owner, Co-Owner, Admin-Leitung | alle |
| Admin | siehe Tabelle unten |
| Entwicklung | Übersicht, Audit-Log, Live-Leitstand ansehen, alles zu Inhalten, alles zum System |
| Moderations-Leitung | wie Senior-Moderator, dazu alles zu Kommunikation, Sicherheit und Bewerbungen, Audit-Log |
| Senior-Moderator | wie Moderator, dazu alles zu Verbünden |
| Moderator | siehe Tabelle unten |
| Test-Moderator | Übersicht, Spieler ansehen, alles zur Moderation |
| Support-Leitung | wie Supporter, dazu Spielern schreiben, sperren und stummschalten, alles zu Moderation, Verbünden und Bewerbungen |
| Senior-Supporter, Supporter | siehe Tabelle unten, Spalte Supporter |
| Test-Supporter | Übersicht, Spieler ansehen, Tickets lesen und bearbeiten |
| Community-Leitung | Übersicht, Spieler ansehen, Tickets lesen und bearbeiten, alles zu Kommunikation, Bewerbungen, Events, Boostern und Belohnungen |
| Eventteam | Übersicht, alles im Live-Leitstand, alles zu Events, Boostern und Belohnungen |
| Content-Leitung | Übersicht, Statistiken, alles zu Inhalten, Events, Wirtschaft, Boostern, Belohnungen und Bewerbungen |
| Content-Team, Grafikteam | Übersicht, alles zu Inhalten |

Die Ränge sind nach Bereichen geordnet: Leitung und Administration, Technik, Moderation, Support, Community, Inhalte. In jedem Bereich
steht die Leitung oben und der Einstieg unten.

Die Ränge mit vielen Rechten im Einzelnen:

| Recht | Admin | Moderator | Content-Team | Supporter |
|---|---|---|---|---|
| **Überblick** | | | | |
| Übersicht ansehen | ja | ja | ja | ja |
| Statistiken ansehen | ja | | | |
| Audit-Log ansehen | ja | | | |
| **Live-Leitstand** | | | | |
| Live-Leitstand ansehen | ja | ja | | ja |
| Einsätze erstellen | ja | | | |
| Laufende Einsätze ändern | ja | | | |
| Einsätze beenden und löschen | ja | | | |
| Fahrzeuge zurückholen | ja | | | |
| Bereitstellungsräume verwalten | ja | | | |
| **Spieler** | | | | |
| Spieler ansehen | ja | ja | | ja |
| Spielern schreiben | ja | ja | | |
| Sperren und stummschalten | ja | ja | | |
| Gebäude, Fahrzeuge und Personal ändern | ja | | | |
| Credits ändern | ja | | | |
| Rangpunkte und Social-Media-Status ändern | ja | | | |
| Zugangsdaten ändern | ja | | | |
| Konten löschen | ja | | | |
| Massenaktionen ausführen | ja | | | |
| **Verbünde** | | | | |
| Verbünde ansehen | ja | | | |
| Verbünde anlegen und bearbeiten | ja | | | |
| Mitglieder verwalten | ja | | | |
| Kasse und Projekte ändern | ja | | | |
| Verbünde zusammenlegen und auflösen | ja | | | |
| **Moderation** | | | | |
| Moderation ansehen | ja | ja | | |
| Meldungen bearbeiten | ja | ja | | |
| Grafiken, Töne und Einsätze prüfen | ja | ja | | |
| Wortfilter ändern | ja | ja | | |
| **Tickets und Bewerbungen** | | | | |
| Tickets lesen | ja | ja | | ja |
| Tickets bearbeiten | ja | ja | | ja |
| Antwortvorlagen ändern | ja | | | |
| Bewerbungen lesen | ja | | | |
| Bewerbungen entscheiden | ja | | | |
| Bewerbungsformular ändern | ja | | | |
| **Kommunikation** | | | | |
| Kommunikation ansehen | ja | | | |
| Ankündigungen und Pop-ups | ja | | | |
| Nachrichten an viele Spieler | ja | | | |
| Neuigkeiten und News-Website | ja | | | |
| Newsletter | ja | | | |
| Forum einrichten | ja | | | |
| Wiki bearbeiten | ja | | | |
| **Spielinhalte und Events** | | | | |
| Inhalte ansehen | ja | | ja | |
| Inhalte bearbeiten | ja | | ja | |
| Texte, Funkrufnamen und Symbole | ja | | ja | |
| Video-Fenster verwalten | ja | | ja | |
| Globale Schulen verwalten | ja | | ja | |
| Events ansehen | ja | | | |
| Events planen | ja | | | |
| **Wirtschaft und Belohnungen** | | | | |
| Wirtschaft und Ränge ansehen | ja | | | |
| Preise und Vergütung ändern | ja | | | |
| Ränge der Spieler ändern | ja | | | |
| Belohnungen ansehen | ja | | | |
| Booster und Auszeichnungen vergeben | ja | | | |
| Belohnungen einstellen | ja | | | |
| Creator-Codes ansehen | ja | | | |
| Creator-Codes verwalten | ja | | | |
| **Sicherheit und System** | | | | |
| Sicherheit ansehen | ja | | | |
| Adressen sperren | ja | | | |
| System ansehen | | | | |
| Spieleinstellungen ändern | | | | |
| Wartungsmodus schalten | | | | |
| Warteschlange neu starten | | | | |
| Backups erstellen | | | | |

Nur der Owner: Audit-Log leeren, Ränge vergeben, Rechte ändern, zweiten Faktor zurücksetzen, Seite „Team und Rechte“, Backup
wiederherstellen, Straßendaten neu importieren. Die Seite „System“ haben nach der Installation Owner, Co-Owner, Admin-Leitung und Entwicklung.

Rangschutz: Wer nicht Owner ist, kann Konten gleichen oder höheren Ranges nicht ändern (Ausnahme: das eigene
Konto). Es gilt die Reihenfolge der Tabelle oben. Nicht erfasst: Postfachnachrichten,
Verbundsaktionen, Massenaktionen und Eingriffe in Einsätze. Den eigenen Rang kann niemand ändern.

Neben den Namen im Verbund, im Chat und in der Rangliste steht der Teamrang als Schild. Abschalten: „System“, „Funktionen“.
Nach dem Wiedereinschalten sehen Spieler die Schilder im Verbund, sobald sie neu laden.

## Seiten

| Seite | Recht | Aufgaben |
|---|---|---|
| Übersicht | Übersicht ansehen | Was zu erledigen ist, Termine, Kennzahlen, Verläufe, Systemzustand |
| Statistiken | Statistiken ansehen | Zehn Themen mit Kennzahlen, Diagrammen und Tabellen |
| Live-Leitstand | Live-Leitstand ansehen | Lage aller Spieler, Einsätze erzeugen und steuern |
| Spieler | Spieler ansehen | Suche, Spielerakte, Eingriffe |
| Verbünde | Verbünde ansehen | Profil, Mitglieder, Kasse, Zusammenlegen, Auflösen |
| Massenaktionen | Massenaktionen ausführen | Credits, Ausbildung oder Nachricht für viele, offene Einsätze beenden, alle Fahrzeuge auf Status 2 |
| Inhalte | Inhalte ansehen | Einsatzvorlagen, Fahrzeug-, Gebäude- und Lehrgangstypen |
| Texte und Symbole | Inhalte ansehen | Textbausteine, Funkrufnamen, eigene Symbole, Video-Fenster |
| Wirtschaft | Wirtschaft und Ränge ansehen | Preise und Vergütung, Auswertung |
| Ränge | Wirtschaft und Ränge ansehen | Ränge der Spieler, Schwellen und Prämien |
| Events | Events ansehen | zeitlich begrenzte Aktionen |
| Auszeichnungen | Belohnungen ansehen | Ziele und Credits, Verleihen von Hand |
| Booster und Belohnungen | Belohnungen ansehen | Booster vergeben, besondere Belohnungen planen |
| Moderation | Moderation ansehen | gemeldete Nachrichten und Profile, Wortfilter |
| Kommunikation | Kommunikation ansehen | Banner, Pop-ups, Neuigkeiten, Nachrichten an viele |
| Tickets | Tickets lesen | Anfragen der Spieler |
| Bewerbungen | Bewerbungen lesen | Wer ins Team möchte, Formular mit Posten und Fragen |
| Sicherheit | Sicherheit ansehen | Auffälligkeiten, Adressen, Anmeldungen, IP-Sperren |
| System | System ansehen | Wartung, Warteschlange, Backups, Spieleinstellungen |
| Server und KI | nur Owner | KI, Discord-Bot, E-Mail, Anmeldung, Dienste, Auslastung, Updates, Domain, Speicher, Straßendaten, Protokolle |
| Spendenseite | nur Owner | Text, Wege zum Spenden, Empfänger und Ziel der Spendenseite |
| Audit-Log | Audit-Log ansehen | Nachvollziehen aller Änderungen |
| Team und Rechte | nur Owner | Teamkonten, Teamränge, Rechte, zweiter Faktor |

Genannt ist das Recht, mit dem sich die Seite öffnet. Die Navigation zeigt nur Seiten, für die es vorliegt.

- **Gruppen:** Überblick, Spieler, Spielinhalte, Wirtschaft und Belohnungen, Betrieb. Ein Klick auf den Namen klappt eine Gruppe zu, das merkt
  sich der Browser. Auf dem Handy öffnet der Knopf oben links das Menü
- **Rote Zahlen** neben einer Seite: So viel wartet dort, etwa Meldungen oder offene Tickets. Jeder sieht nur, was er selbst bearbeiten darf
- **Suchen** (oben links oder Strg+K): findet Seiten, Reiter, jede Einstellung, Spieler (Name, E-Mail, Nummer), Verbünde und Tickets. Pfeiltasten
  und Eingabe genügen. Ein Treffer bei den Einstellungen führt genau zu diesem Feld
  Ohne Suchtext stehen dort die Spieler, Verbünde und Tickets, die du zuletzt geöffnet hast. Das merkt sich nur dieser Browsertab
- **Reiter stehen in der Adresse.** Du kannst einen Link auf „System“ → „Warteschlange“ oder auf die Kontobewegungen eines Spielers also kopieren und im Team weitergeben
- **Listen:** Die Suche läuft beim Tippen von selbst. Ein Klick irgendwo in die Zeile öffnet den Eintrag, bei Spielern, Verbünden und Tickets geht der Name auch in einem neuen Browsertab auf.
  Bei Spielern, Verbünden und Tickets steht hinter den Filtern, wie viele Einträge es gibt (bei Tickets immer alle, auch während einer Suche). Lange Listen zeigen erst den Anfang, der Rest kommt über „Weitere zeigen“

## Übersicht

- **Zu erledigen:** Meldungen, eingereichte Grafiken, Töne und Einsätze, Tickets, hängende Aufgaben, volle Festplatte und Ähnliches, Dringendes zuerst.
  Ein Klick führt zur richtigen Stelle
- **Läuft und steht an:** Events, geplante Lagen, Verbandsevents, geplante Updates und Wartungen der nächsten 30 Tage
- **Neue Version:** Der Owner sieht oben, wenn ein Update bereitliegt
- **Heute, verglichen mit gestern um diese Zeit:** neue und aktive Spieler, Einsätze, Alarmierungen, Chat, Tickets
- **Gerade online:** Namen mit Rang und Verbund, ein Klick öffnet die Spielerakte (nur mit dem Recht „Spieler ansehen“)
- Kacheln: Spieler online, Registrierungen (heute, 7 Tage), offene Einsätze, Alarmierungen je Minute (Mittel
  der letzten 5 Minuten), Verbünde, offene Meldungen (Chatnachrichten und Profile), offene Tickets, Credits im
  Umlauf
- Diagramme (24 Stunden oder 7 Tage): Spieler online, neue Einsätze je Stunde, Credits im Umlauf
- Messwerte alle 5 Minuten, Aufbewahrung 800 Tage. Direkt nach dem Update sind die Verläufe noch leer
- Systemzustand: Version, Laufzeit, Prozessor, Arbeitsspeicher, Datenbank- und Live-Verbindungen,
  überfällige Aufgaben, Antwortzeit Routing, Fehlerrate der letzten 15 Minuten
- Karte: Schwerpunkte der offenen Einsätze

## Statistiken

Eigenes Recht „Statistiken ansehen“.
Manches braucht ein weiteres Recht: Namen und Listen einzelner Spieler das Recht, Spieler anzusehen, das Thema „Support und Team“ das Protokoll, das Thema „Server“ die
Systemeinstellungen.

- **Themen:** Spieler, Einsätze, Wirtschaft, Gebäude und Fahrzeuge, Personal, Verbünde, Community, Support und Team, Geräte, Server
- **Geräte:** Womit gespielt wird, zum Beispiel Grafikkarten, Prozessorkerne, Arbeitsspeicher und Browser, und wo es ruckelt. Es zählen nur Spieler, die es erlaubt haben und im Zeitraum da waren. Browser runden den Arbeitsspeicher, Firefox und Safari nennen ihn gar nicht, und den Namen des Prozessors verrät keiner. Gefragt wird nur, solange die Datenschutzerklärung veröffentlicht ist. Ganz abschalten kannst du die Frage in den Spieleinstellungen unter „Funktionen“
- **Zeitraum:** 24 Stunden bis 2 Jahre. Jede Kennzahl zeigt die Veränderung zum gleich langen Zeitraum davor: Grün ist gut, Rot ist schlecht, Grau ist neutral
- **Diagramme:** Fahre mit der Maus darüber oder tippe darauf, um die Werte zu sehen. „Tabelle“ zeigt dieselben Zahlen als Liste, „CSV“ speichert sie für Excel
- **Tabellen:** Ein Klick auf einen Spaltenkopf sortiert. Spieler und Verbünde führen zu ihrem Eintrag
- **Stand:** Die Zahlen werden kurz zwischengespeichert, „Neu berechnen“ holt sie frisch. Der Server rechnet immer nur ein Thema zugleich, damit das Spiel nichts davon merkt.
  Dauert eine Abfrage länger als eine Minute, bricht er sie ab
- **Gelöschte Daten:** Chatnachrichten bewahrt der Server 30 Tage auf, Anmeldungen 90 Tage. Reicht der Vergleich weiter zurück, fehlt er bei diesen Zahlen
- **Spielzeit** misst der Server erst seit diesem Update. Davor zählen nur die Tage, an denen jemand sich angemeldet oder Fahrzeuge alarmiert hat, höchstens 90 Tage zurück. Anfragen, Fehler und Antwortzeiten des Servers
  gibt es ebenfalls erst ab jetzt
- Social-Media-Accounts zählen nirgends mit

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
6. Vorlage „Wasser im Keller“ wählen: Ein Teil des Namens im Suchfeld genügt, die Knöpfe darüber filtern nach Organisation. Alternativ „Frei definiert“: Stichwort, Organisation, Lagebeschreibung, Dauer,
   Credits und Anforderungen selbst festlegen
7. Sonderbelohnung: Zuschlag in Credits je Einsatz (0 = keiner)
8. Kennzeichnung „Admin-Einsatz“ oder „Event“. Mit „Tarnen“ gibt es keine Kennzeichnung und keinen Hinweis, die Sonderbelohnung steckt dann in den Credits. Im Live-Leitstand steht „Getarnt“, im
   Audit-Log, wer ihn erstellt hat
9. Hinweis, zum Beispiel „Unwetter über der Region, mit Wassereinsätzen ist zu rechnen“. Erscheint beim Start
   als Banner mit Ton
10. Optional „Als Notruf“ (nur bei Vorlagen mit Meldebild): Der Spieler muss erst abfragen und einstufen. Wer Notrufe
    für sich abgeschaltet hat, bekommt einen gewöhnlichen Einsatz
11. Optional „Später starten“ mit Startzeit (höchstens 90 Tage im Voraus)
12. „Einsatz senden“ bzw. „Einplanen“

Regeln:

- Höchstens 200 Einsätze je Empfänger und 2000 je Auftrag
- Einsatzorte liegen an befahrbaren Straßen in Deutschland. Die Einsätze entstehen nacheinander im
  Hintergrund, auch über einen Neustart hinweg
- Empfänger werden erst zum Startzeitpunkt bestimmt
- Admin-Einsätze und Events zählen nicht zur Höchstzahl gleichzeitiger Einsätze
- „Alle Spieler“ meint alle mit mindestens einem Fahrzeug
- Bei „Vorlage“ und „Frei definiert“ wird nicht geprüft, ob der Fuhrpark der Empfänger die Anforderungen erfüllen kann

Reiter „Erstellte Einsätze“: Zustand (geplant, gestartet, abgesagt, fehlgeschlagen), Fortschritt und
Fehlschläge. Geplante Aufträge lassen sich absagen, gestartete nicht.

### Viele verschiedene Einsätze auf einmal

1. Reiter „Einsatz erstellen“, Empfänger „Ein Spieler“, „Mehrere ausgewählte Spieler“, „Spieler in einer Region“ oder „Alle Spieler, jeder für sich“
2. Bei „Mehrere ausgewählte Spieler“ jeden Namen suchen und anklicken, er landet in der Auswahl (höchstens 200)
3. Statt „Vorlage“ die Art „Zufällig gemischt“ wählen. Als Ort stellt sich „Nahe einer Wache des Spielers“ ein
4. Anzahl je Spieler eintragen und senden

Jeder Spieler bekommt nur Einsätze, die bei ihm gerade auch von selbst entstehen könnten: passend zu seinen Wachen, seinem Fuhrpark und dem
Wetter. Kein Einsatz wiederholt sich, solange es genug verschiedene für ihn gibt. Spieler ganz ohne Wache zählen nicht zu
den Empfängern. Wer eine Wache hat, aber keine passenden Fahrzeuge, bekommt keinen, das steht dann unter „Erstellte Einsätze“. Sonderbelohnung, Tarnen, Hinweis, Notruf und Startzeit gehen wie sonst.

### Großlage bei Verbünden

- Empfänger „Ein Verbund (Großlage)“, Verbund suchen
- Ort: Punkt oder Gebiet, „Nahe einer Wache“ entfällt
- Zur Wahl stehen nur Großlagen-Vorlagen, alternativ freie Definition
- Alle Mitglieder können Fahrzeuge schicken, die Vergütung wird nach helfenden Fahrzeugen geteilt
- Höchstzahl, Wartezeit und Mindestmitgliederzahl für Großlagen der Spieler gelten hier nicht

### Globale Großschadenslage

Ein einziger Einsatz, den alle Spieler gemeinsam abarbeiten, unabhängig vom Verbund.

- Empfänger „Alle gemeinsam (globale Großschadenslage)“, Vorlage und Ort (Punkt oder Gebiet) wählen
- Umfang: Anforderungen, Patienten (höchstens 100) und Credits der Vorlage mal diesem Wert. Mit 0 richtet er sich nach den gerade aktiven Spielern
- Vergütung: geteilt nach helfenden Fahrzeugen. Patienten werden vor Ort versorgt, Transporte und Gefangene gibt es nicht
- Die Lage endet spätestens nach 8 Stunden. Wird gerade gearbeitet, wartet sie das Ende der Arbeit ab. Ist die Arbeit
  getan und nur noch jemand zu versorgen, gibt es trotzdem die volle Vergütung
- Bereitstellungsraum: neu einrichten („Ort setzen“ auf der Karte, am besten in der Nähe des Einsatzortes), einen vorhandenen nutzen oder ohne. Fahrzeuge fahren ohne Entfernungsgrenze dorthin.
  Endet die Lage oder wird sie abgesagt, schließt der Raum, und alle fahren heim, außer eine andere Lage nutzt ihn noch oder „Bleibt auch ohne Lage stehen“ ist gesetzt
- Beginn: „Automatisch“ rechnet von jetzt an 12 Stunden vor, solange steht der Raum schon offen. Mit „Eigene Zeit“ öffnet er 12 Stunden vorher, bei weniger Zeit sofort. „Sofort“ öffnet ihn mit
  der Lage. Die Stunden stehen unter „Globale Großschadenslagen“, 0 = der Raum öffnet erst mit dem Beginn
- Läuft die Lage schon: den Einsatz im Live-Leitstand öffnen und unter „Bereitstellungsraum“ einen wählen, neu einrichten oder entfernen
- Alle globalen Räume stehen im Live-Leitstand unter „Räume“, mit den Fahrzeugen jedes Spielers. Dort lassen sie sich auch ohne Lage einrichten, umbenennen und auflösen
- Beenden oder ändern wie jeden anderen Einsatz im Live-Leitstand

Ohne Zutun des Teams startet eine Lage von selbst, wenn die letzte mindestens 24 Stunden her ist und drei Spieler mit Fahrzeugen aktiv
sind. Hat das Team für die nächsten 8 Stunden selbst eine geplant, wartet die Automatik. Sie liegt nahe der Wache eines aktiven Spielers und verlangt nur, was die aktiven Spieler zusammen haben. Alle Werte und der
Schalter dafür stehen unter Einstellungen, „Globale Großschadenslagen“, ganz abschalten lässt es sich unter „Funktionen“.

### Laufende Einsätze steuern

Einsatz in der Liste oder auf der Karte öffnen:

| Aktion | Wirkung |
|---|---|
| Anforderungen ändern | ersetzt die Anforderungen, Eintrag im Einsatzverlauf |
| Eskalieren zu | sofortiger Wechsel auf die gewählte Vorlage, auch während der Abarbeitung. Danach keine weitere Eskalation von selbst |
| Personen hinzufügen | 1 bis 20 Patienten oder Gefangene. Mit „Kinder“ sind die Patienten unter 18. Transport setzt Betten bzw. Zellen beim Empfänger voraus |
| Mit Belohnung beenden | volle Vergütung, Personen werden entlassen |
| Ohne Belohnung beenden | Abbruch |
| Löschen | Einsatz verschwindet ohne Hinweis, Fahrzeuge rücken ein. Nicht bei laufenden Transporten |

Bei einem Notruf zeigt der Leitstand immer die wahre Lage und den Stand der Abfrage. Ändern der Anforderungen,
Eskalieren und Hinzufügen von Personen decken die Lage für den Spieler auf.

Fahrzeuge: „Zur Wache zurückholen“ (Fahrt über die Straße) oder „Auf Status 2 setzen“ (sofort auf der Wache,
für hängende Fahrzeuge, ein laufender Transport endet).

## Was Spieler sehen

- Kennzeichnung „Admin-Einsatz“ oder „Event“ in der Einsatzliste, dazu eine Meldung beim Entstehen
- Hinweis als Banner über der Spielfläche, bis zum Schließen, mit Signalton (falls eingeschaltet)
- Postfach in der Leiste links („Kontakte“, „Postfach“) mit Zähler für Ungelesenes. Nachrichten lassen sich lesen und löschen,
  nicht beantworten
- Buchungen im Kontoauszug als „Admin-Buchung: <Begründung>“. Die Begründung ist also für den Spieler lesbar
- Ankündigungen und ein Wartungshinweis (in der letzten Stunde mit Countdown) als Leiste über der Spielfläche
- „Belohnungen“ → „Events“ im Hauptmenü, solange eines läuft oder eine Belohnung offen ist
- „Hilfe“ mit den Reitern „Neuigkeiten“ und „Tickets“
- Klick auf den eigenen Namen: Einstellungen, darunter das Funkrufnamen-Schema
- Bei Verwarnung oder Stummschaltung durch die Moderation: Nachricht im Postfach
- Bei Sperre: Abmeldung, bei der Anmeldung Ende und Sperrgrund
- Bei Stummschaltung: keine Chatnachrichten, Hinweis mit Ende
- Geänderte Inhalte, Gebäude oder Fahrzeuge erscheinen ohne Neuladen

## Spielerverwaltung

**Liste:** Neben der Suche wählst du, wen du sehen willst: gerade online, neu, seit 30 Tagen weg, ohne Gebäude, ohne Verbund, Team, verwarnt, gesperrt und mehr.
Ein Klick auf einen Spaltenkopf sortiert. „Als CSV speichern“ sichert die ganze Auswahl.

Suche nach Teil von Name oder E-Mail-Adresse, genauer Nummer oder genauer IP-Adresse, 50 Treffer je Seite.

Ein grüner Punkt vor dem Namen heißt: gerade online.

Reiter der Spielerakte. Wofür dir das Recht fehlt, fehlt auch der Reiter:

| Reiter | Inhalt |
|---|---|
| Übersicht | Kennzahlen zum Anklicken, Fakten, Notizen des Teams, letzte Buchungen und Anmeldungen |
| Konto | Credits und Rangpunkte buchen, Name, E-Mail-Adresse und Passwort, Social-Media-Account, Konto löschen |
| Moderation | Verwarnungen, Maßnahme ohne vorherige Meldung (Recht „Meldungen bearbeiten“), Sperre, Stummschaltung, Nachricht. Übliche Zeiträume setzt ein Klick |
| Gebäude und Fahrzeuge | Beide Listen mit Suche. Ein Klick öffnet das Gebäude darunter, bei einem Fahrzeug dessen Wache |
| Personal | Kurze Liste aller Wachen mit Personal, freien Plätzen und laufenden Lehrgängen, sortierbar, mit Suche nach Wache, Name oder Ausbildung und Auswahl der Organisation. Jede Wache öffnet sich in einem eigenen Fenster |
| Einsätze | Offene Einsätze, mit oder ohne Belohnung beenden |
| Kontobewegungen | Einnahmen und Ausgaben in 24 Stunden, 7 und 30 Tagen, die Herkunft in den letzten 30 Tagen, darunter alle Buchungen mit Suche |
| Tickets | Alle Anfragen des Spielers, auch erledigte |
| Anmeldungen | Zeit, Adresse und Gerät, dazu Konten mit derselben Adresse |
| Technische Daten | Grafikkarte, Prozessorkerne, Arbeitsspeicher, Bildschirm, Browser und Bilder je Sekunde seiner Geräte. Nur mit seiner Erlaubnis, sonst steht dort, woran es liegt. „Frage erneut senden“ fragt ihn noch einmal, auch nach einem Nein (gleiches Recht wie für Nachrichten) |
| Auszeichnungen | Von Hand verleihen und zurücknehmen |
| Verlauf | Was das Team an diesem Konto geändert hat |

| Bereich | Aufgaben |
|---|---|
| Geld | Credits buchen (dazu, abziehen, setzen), Begründung Pflicht, kein Stand unter 0 |
| Sperre und Notizen | Sperre befristet oder dauerhaft mit Grund, Stummschaltung bis Zeitpunkt, interne Notizen |
| Anmeldung | Name und E-Mail-Adresse ändern, neues Passwort erzeugen (nur einmal sichtbar, selbst weitergeben) |
| Nachricht | Betreff und Text ins Postfach |
| Gebäude | anlegen, Name, Ausbaustufe (0 bis 20) und Erweiterungen setzen, verschieben, löschen, alles ohne Kosten |
| Fahrzeuge | hinzufügen, umbenennen, Dienstzeit festlegen (unter „Dienst: …“), versetzen (nur Status 2), zurückrufen, zurücksetzen, löschen |
| Ausrüstung | Anhänger, Abrollbehälter und Rollcontainer hinzufügen, verladen, entfernen, alles ohne Kosten |
| Personal | Im Fenster der Wache: Ausbildungen anklicken, dann bis zu 500 Leute auf einmal damit hinzufügen oder vorhandene ausbilden (alle oder ausgewählte). „Vorige Wache“ und „Nächste Wache“ blättern weiter. Unter der Liste: eine Ausbildung an alle Wachen vergeben, laufende Lehrgänge sofort beenden |
| Konto löschen | endgültig, Bestätigung durch Eingabe des Namens |

Einschränkungen:

- Sich selbst sperren oder löschen ist nicht möglich
- Gebäude lassen sich nur löschen, wenn alle zugehörigen Fahrzeuge auf der Wache sind und kein Transport
  dorthin läuft. Fahrzeuge lassen sich nur auf der Wache löschen, die Besatzung bleibt

### Social-Media-Account

Für Accounts, mit denen Videos und Bilder entstehen (Recht „Rangpunkte und Social-Media-Status ändern“, beim Spieler unter „Konto“). Unbegrenzt Geld bei gleichbleibendem
Guthaben, kein Verbund, keine Statistik. Bei globalen Einsätzen kann so ein Account nur zusehen. Unter „Sitzung“ im Spiel wählt so ein Account einen anderen Spieler und spielt mit einer Kopie von dessen Wachen.
Das Original bekommt nur eine Nachricht ins Postfach. „Status entfernen“ beendet eine laufende Sitzung und löscht die Kopie.

### Leseansicht

„Als Spieler ansehen“ öffnet das Spiel in einem neuen Tab (`/?ansicht=<Nummer>`) mit dem Stand des Spielers.
Ändern lässt sich nichts, ein Banner weist darauf hin. Aktualisierung alle 5 Sekunden statt live. Die
Bestätigung des zweiten Faktors muss gültig sein. Geflüsterte Nachrichten zeigt die Ansicht nicht.

## Verbünde

Liste mit Suche nach Name, Kürzel oder Nummer. Zur Auswahl stehen aktive Verbünde, solche, in denen seit 7 Tagen niemand da war, Verbünde mit nur einem Mitglied,
mit offenen Einsätzen und neue. Jede Spalte außer der Leitung lässt sich sortieren. Anlegen mit Name, Kürzel, Beschreibung und Leitung.

Verbundsakte, aufgeteilt in Reiter:

- Profil: Name, Kürzel, Motto, Farbe, Beschreibung, Regeln, Aushang, Begrüßung neuer Mitglieder, Bewerbungen an oder aus, Logo und Banner
- Ränge: jeder Verbund hat eigene, höchstens 20. Name, Farbe, Reihenfolge und Rechte. Mitglieder eines gestrichenen Rangs bekommen den für neue Mitglieder
- Mitglieder: aufnehmen (verlässt dabei den bisherigen Verbund), Rang ändern, Leitung übertragen, entfernen.
  Die Oberfläche verlangt dafür zusätzlich das Recht an Spielern. Wer leitet, wird erst nach Übertragung der Leitung entfernt
- Kasse: gutschreiben, abziehen oder Stand setzen mit Begründung, Abgabe 0 bis 50 %
- Verbundsgebäude: anlegen und ändern wie bei Spielern
- Zusammenlegen: Mitglieder, Kasse und Gebäude eines zweiten Verbunds gehen über, dieser wird aufgelöst,
  seine Großlagen und ein laufendes Verbandsevent enden (das Event ohne Erstattung), noch nicht gesendete Werbung wird erstattet. Die Höchstzahl der Mitglieder gilt
- Auflösen: endgültig, Bestätigung durch Eingabe des Kürzels, eine laufende Werbung endet
- Verbandsevents: Unter „Events“ startest du ein Event mit Name, Dauer, Umkreis und Stelle auf der Karte. Für den Verbund ist es kostenlos, die Pause
  gilt nicht. Darunter stehen die letzten Events mit Zahl der Einsätze, Vergütung und Kosten
- Werbung auf Discord: Liste unter den Verbünden. „Beenden“ verlangt eine Begründung und bucht auf Wunsch den Anteil für noch nicht
  gesendete Nachrichten in die Kasse zurück

## Massenaktionen

Empfänger: alle Spieler (einschließlich Teamkonten), die Mitglieder eines Verbunds oder einzelne Spieler (bis zu 500, über die Suche hinzufügen).

| Aktion | Angaben |
|---|---|
| Credits | 1 bis 100.000.000 je Spieler, Begründung (höchstens 200 Zeichen, im Kontoauszug sichtbar) |
| Ausbildung | Lehrgang, geht an das gesamte passende Personal |
| Nachricht | Betreff und Text ins Postfach |
| Einsätze beenden | mit voller Vergütung wie nach regulärer Abarbeitung oder ohne Belohnung, Begründung (steht nur im Audit-Log) |
| Alle Fahrzeuge auf Status 2 | Begründung (steht nur im Audit-Log) |

Ablauf: Eingaben, „Vorschau“ mit Zahl der Betroffenen, „Jetzt starten“. Der Lauf arbeitet im Hintergrund,
übersteht Neustarts und bedenkt niemanden doppelt. Später registrierte Konten zählen nicht. Spieler, bei
denen die Aktion scheitert, stehen unter „Übersprungen“.
Ein Lauf lässt sich nicht abbrechen oder rückgängig machen.

Bei Einsätzen heißt „alle Spieler“ jeder offene Einsatz, auch Großlagen und globale Lagen. Mit einem Verbund sind es die Einsätze seiner
Mitglieder und seine Großlagen, bei einzelnen Spielern nur ihre eigenen ohne Großlagen. Alle Fahrzeuge rücken ein, wer noch vor Ort versorgt wird, wird entlassen. Einsätze, die nach dem Start
dazukommen, bleiben offen.

**Alle Fahrzeuge auf Status 2** stellt jedes Fahrzeug sofort auf seine Wache, auch von der Fahrt, vom Einsatz, vom Krankenhaus, vom Lehrgang und
aus dem Bereitstellungsraum. Vorgemerkte Folgeeinsätze entfallen, Personen an Bord gelten als übergeben. Die Einsätze bleiben offen und brauchen
neue Fahrzeuge. Auf Status 6 bleibt, was nicht ausrücken kann: außer Dienst, außerhalb der Dienstzeit, im Umbau oder ohne genug Personal.
Für einen Spieler geht es auch auf seiner Seite unter „Gebäude und Fahrzeuge“ mit dem Knopf „Alle Fahrzeuge auf Status 2“. Beides braucht das Recht „Massenaktionen ausführen“.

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

### Meldebild für den Notruf

Im Formular einer Einsatzvorlage unter „Notruf“. Ist es ausgefüllt, kann der Einsatz als Anruf hereinkommen.

- „Erster Satz“ sieht der Spieler sofort. Er sollte die Lage nur andeuten und das Stichwort nicht nennen
- Die übrigen Antworten erscheinen auf Nachfrage. „Welche Verletzungen“ ist Pflicht, wenn Patienten vorkommen;
  Adresse und Zahl der Verletzten ergänzt das Spiel
- „Leicht zu verwechseln mit“: Vorlagen, die als falsche Stichworte zur Wahl stehen. Fehlen welche, füllt das Spiel
  aus derselben Organisation auf
- Ohne Meldebild kommt der Einsatz immer direkt herein

### Gelände, Mindestzahl und Luftfahrzeuge

- Gebäudetyp, „Ab eigenen Gebäuden“: So viele Gebäude braucht ein Spieler vorher. Leer oder 0 heißt sofort baubar.
  Wer schon ein Gebäude hat, braucht die genannte Zahl fertiger Gebäude
- Gebäudetyp, „Als allererstes Gebäude“: Neue Spieler wählen beim Start zwischen allen zwölf Organisationen. Feuerwache,
  Rettungswache, Polizeirevier und THW-Ortsverband haben keine Mindestzahl und stehen immer zur Wahl. Bei den anderen acht
  Wachen sorgt der Haken „Neue Spieler dürfen damit anfangen“ dafür. „Baukosten als erstes Gebäude“ macht eine teure
  Wache nur für den Anfang günstiger (Kaserne: 130.000 statt 150.000 Credits). Anhänger, die zum Start dazugehören, werden
  mit dem ersten Fahrzeug bezahlt (Seenotrettung: Boot für 13.000 Credits). Reicht das Startkapital nicht, ist die
  Organisation im Startfenster ausgegraut. Inaktive Wachen und abgeschaltete Organisationen fehlen dort
- Gebäudetyp, „Fachbereiche zum Start“: Beim Bau wählt der Spieler einen davon und dazu eines seiner Fahrzeuge. Die
  genannte Erweiterung ist nur im ersten Gebäude dieser Art kostenlos dabei. Die Fahrzeuge brauchen den Haken „Als erstes
  Fahrzeug beim Bau wählbar“. Fachkräfte dafür bringt das Grundpersonal mit
- Gebäudetyp, Erweiterung, „Leute der Wache, die damit eine Ausbildung bekommen“: So viele haben den Lehrgang, sobald die
  Erweiterung fertig ist. Wer ihn schon hat, zählt mit, zuerst bekommen ihn Leute ohne Fahrzeug. So rückt der erste RTW
  nach dem Ausbau „Rettungsdienst“ einer Feuerwache gleich aus. Bestehende Wachen ändert das nicht
- Gebäudetyp, „Nötiges Gelände“: Gewässer, Berge oder Meeresküste im Umkreis von 10 km
- Einsatzvorlage, „Orte“: Schule, Tankstelle, Bahnhof, Wald und über 50 weitere Arten echter Orte aus OpenStreetMap. Der Einsatz
  entsteht an einem davon, ist keiner in der Nähe, entsteht er nicht. „Beliebige Adresse“ und „Beliebige Straße“ gehen überall
- Einsatzvorlage, Ort „Chemiepark“: Chemieparks, Chemiewerke und Raffinerien. „Industriegebiet“ findet sie mit. „Großer Fluss“:
  Ströme wie Elbe und Rhein und Kanäle mit Schiffsverkehr. „Ufer“ steht weiter für jedes größere Gewässer
- Großlagen-Vorlage, „Immer im selben Gebiet“: Name, Mitte und Umkreis. Verbünde wählen dann keine Stelle auf der Karte, die Lage
  entsteht im Umkreis an einem der gewählten Orte, sonst an einer Straße. Lagen am Wasser oder im Gebirge beginnen dann nicht. Im Live-Leitstand gilt der dort gewählte Ort
- Einsatzvorlage, Ort „Ufer“, „Berg oder Fels“, „Küste“: Der Einsatz entsteht nur, wo es solches Gelände nahe einer
  Wache gibt. Verlange dafür in der Freischaltung ein Gebäude, das dasselbe Gelände braucht
- Fahrzeugtyp, „Luftfahrzeug“: fliegt in gerader Linie mit der angegebenen Geschwindigkeit. Der
  Geschwindigkeitsfaktor gilt nur für Straßenfahrzeuge

### Wassertank, Pumpe und Horn

- Fahrzeugtyp, Fähigkeit `water`: Wassertank in Litern. Fähigkeit `pump`: Pumpenleistung in Litern pro Minute. Beide zeigt
  das Kauffenster
- Einsatzvorlage: Eine Anforderung an die Fähigkeit `pump` macht den Einsatz zum Abpump-Einsatz. Mehr Leistung als
  gefordert pumpt schneller ab. Wie viel schneller höchstens, steht unter „Wirtschaft“, „Einsätze“
- Fahrzeugtyp, „Horn auf der Karte“: Automatisch haben große Fahrzeuge der Feuerwehr ein Presslufthorn. Beim THW
  wählt der Spieler, der Aufpreis steht unter „Wirtschaft“. Rettungswagen und NEF wechseln an Kreuzungen vom E-Horn zum Presslufthorn, alle
  anderen haben ein E-Horn. Legst du hier ein Horn fest, gilt es für alle Fahrzeuge dieses Typs

### Ausrüstung, Erweiterungen und Kaufmenü

- „Ausrüstung“ sind Anhänger, Abrollbehälter und Rollcontainer. Verladen gibt sie ihrem Fahrzeug ihre Funktionen und Werte dazu,
  aber nur, wenn genug Kräfte und die nötigen Ausbildungen im Fahrzeug sind
- „Schaltet Fahrzeuge und Ausrüstung frei“ an einer Erweiterung sperrt diese Typen, bis sie gebaut ist. Nennen mehrere
  Erweiterungen denselben Typ, genügt eine davon. Vorhandene Fahrzeuge bleiben
- „Eigene Plätze“ nehmen nur die gewählten Typen auf. Abrollbehälter stehen nur dort, Rollcontainer brauchen
  Lagerplätze. Anhänger stehen nur dort, wenn der Gebäudetyp irgendeinen Platz für sie hat, sonst bei ihrem Zugfahrzeug
- Anhänger lassen sich nicht einzeln alarmieren. Beim Kauf kommen sie an das erste passende Zugfahrzeug
  auf der Wache, das noch keinen zieht. Ist keines frei, bleiben sie abgestellt, bis der Spieler sie anhängt
  oder ein passendes Zugfahrzeug dazukommt
- „Bringt Einsätze wie“ lässt die Wache für die Einsätze eines anderen Gebäudetyps mitzählen
- Einsatzvorlage, „Nur an Wachen mit einer dieser Erweiterungen“: Der Einsatz entsteht nur in deren Umkreis
- Die Reihenfolge im Kaufmenü bestimmt die Fähigkeit `order` (kleine Zahlen zuerst), eine Kategorie steht an der Stelle ihres
  ersten Fahrzeugs. Weitere Fähigkeiten: `load` (Ladefläche für Rollcontainer), `persons` (Personen je Transport), `waterBonus`
  (mehr Löschwasser in Prozent), `foam` (Sonderlöschmittel)

### Inaktiv statt löschen

- Inaktive Einsatzvorlagen entstehen nicht mehr
- Inaktive Typen lassen sich nicht mehr kaufen oder bauen, vorhandene bleiben bei den Spielern
- Löschen geht nur bei selbst angelegten Entwürfen, die nirgends vorkommen. Mitgelieferte Inhalte lassen
  sich nur deaktivieren
- Gebaute Erweiterungen lassen sich aus einem Gebäudetyp nicht entfernen

### Verhältnis zu den Updates

Maßgeblich ist die Datenbank. Updates ergänzen nur neue Einträge, geänderte Werte bleiben. Was im Editor
geleert wurde, bleibt leer.

## Texte und Symbole

- **Textbausteine:** Rückmeldungen (Auswahl im Einsatzfenster), Etiketten für Tickets, Funkmeldungen und
  die Namen für Patienten, Gefangene und Personal. Ein Eintrag je Zeile. Antwortvorlagen stehen bei den Tickets. Manche Listen brauchen in jedem Eintrag
  einen Platzhalter, zum Beispiel `{lage}` bei der Eskalation; die Seite nennt ihn. Dazu gehören auch die
  Antworten des Anrufers zu Ort und Verletzten, die fünf Sätze im Funk mit der Leitstelle, Fragen und Antworten beim Einzelruf und die
  Bauplätze der Übungsstadt, je Zeile „Name; Breite; Länge“. Eigene Sätze im Funk haben keine Stimme und bleiben stumm
- **Funkrufnamen:** Oben wählst du das Bundesland. „Kennung je Fahrzeugtyp“ enthält die Zahl, die im Funkrufnamen für `{kennung}` steht, mit Suche und Beispiel. Länder ohne Kennzahlen sagen den
  Fahrzeugtyp an. Ist ein Feld leer, gilt die allgemeine Funkkennung aus „Inhalte“ → „Fahrzeuge“. „Aufbau je Organisation“ ist das Muster mit den Platzhaltern `{ort}`, `{wache}`, `{kennung}`,
  `{typ}`, `{nr}`, `{nr:2}` füllt auf zwei Stellen auf. Pflicht ist `{nr}` oder `{ov}`. Mit `{ov}` teilen sich alle Spieler die Namen, wie beim THW: Er steht für die Nummer des Ortsverbands am Ort
  - **Kennwörter nach Ort:** Landespolizei, Autobahnpolizei, Bundespolizei, Zoll und Luftrettung melden sich mit dem Kennwort ihrer Dienststelle, zum Beispiel „Hanno“ in Hannover oder „Christoph 4“. Je Bereich gibt es
    eine Liste, eine Zeile je Eintrag. Eine Wache bekommt das Kennwort des nächsten Ortes. Die Lage neuer Orte sucht das Spiel selbst, höchstens 300 Einträge je Bereich. Im Muster steht dafür `{kennwort}`.
    `{folge}` ergänzt erst ab dem zweiten Fahrzeug eine Nummer. Findet sich kein Eintrag, bleibt es bei „Polizei“ und dem Ort
  - „Vorlage dieses Landes einsetzen“ holt die mitgelieferten Werte zurück, erst „Speichern“ übernimmt sie
  - Änderungen gelten für neue Fahrzeuge. „Für alle Spieler neu vergeben“ benennt auch vorhandene um, außer den Namen, die Spieler selbst geschrieben haben
- **Symbole:** PNG oder JPEG bis 1 MB, wird quadratisch auf höchstens 96 Pixel gerechnet. Zuweisen unter
  „Inhalte“ beim Fahrzeug- oder Gebäudetyp. Verwendete Symbole lassen sich nicht löschen
- **Video-Fenster:** MP4 (H.264) oder WebM bis 40 MB, das Spieler unter „Einstellungen“ → „Video“ als verschiebbares Fenster einblenden. Ein neues ersetzt das alte bei allen sofort. Nur Videos, an denen ihr die
  Rechte habt
  Darunter steht, welcher Spieler wie viel Speicher mit eigenen Videos belegt. „Ansehen“ zeigt Namen, Größe und YouTube-Links, die Videos selbst seht ihr nicht. Einzelne oder alle Videos eines Spielers lassen sich löschen

## Wirtschaft

Spieler bekommen nur Einsätze, die ihr Fuhrpark komplett abdeckt. Verlangt eine Vorlage viel Wasser, Pumpenleistung oder
AGT, erscheint sie also erst bei entsprechend großen Fuhrparks. „Folgeeinsätze, für die ein Fahrzeug zugleich vorgemerkt sein kann“ (Vorgabe 5) begrenzt das
Weiteralarmieren.

Einstellungen zu Vergütung, Preisen, Personal, Lehrgängen, Verbundsgründung, Einsatzaufkommen, Notrufen und Nachtzeit. Faktoren
stehen in Prozent. „Speichern“ übernimmt nur Geändertes, es gilt innerhalb weniger Sekunden.

Verlegen Spieler Personal auf eine andere Wache, zahlen sie eine Bearbeitungsgebühr je Person (Vorgabe 150 Credits, „Wirtschaft“ → „Kosten“, 0 = kostenlos).
Unter „System“ → „Funktionen“ lässt sich das Verlegen abschalten.

Personal gewinnen Spieler nur über Werbung. Laufzeit (Vorgabe 12 Stunden je Schritt), Preis, Wirkung und das Gehalt der Hauptamtlichen (Vorgabe 20 Credits alle 4 Stunden) stehen hier, die
Notarzt vom Krankenhaus: Ohne eigenen Notarzt holt ein Fahrzeug auf Wunsch des Spielers unterwegs einen ab. Der Preis (Vorgabe
500 Credits) steht unter „Wirtschaft“, die Dauer des Halts unter „System“, „Transport“. Dort schaltest du auch ab, dass ein NEF
schwer Verletzte ins Krankenhaus begleitet, und stellst Übergabe- und Liegezeiten ein. Auch das Notarzt-Rendezvous steht dort: ob es
erlaubt ist, wie weit der Notarzt dafür noch weg sein muss (Vorgabe 4 Minuten) und wie lange das Umsteigen dauert (Vorgabe 45 Sekunden). Die Krankenhäuser stammen aus den
Kartendaten, dazu kommen eigene und die des Verbunds.

Patienten bekommen beim Entstehen ein Krankheitsbild und eine Sichtungskategorie. Unter „System“, „Patienten“ legst du fest, nach wie vielen
Minuten sich der Zustand Wartender verschlechtert (Vorgabe 4 bei Rot, doppelt bei Gelb, dreifach bei Grün, höchstens zweimal) und ab welcher
Fahrzeit ein Krankenhaus für Rot als zu weit gilt (Vorgabe 15 Minuten). Unter „Wirtschaft“ stehen die Credits je vor Ort versorgtem
Patienten (Vorgabe 100) und der Preis des Telenotarztes (Vorgabe 400). Entscheidungen der Spieler ändern die Vergütung um höchstens 30 %.

Ausrückzeiten der ehrenamtlichen und der hauptamtlichen Wachen unter „System“. Dort steht auch, welcher Anteil der Leute bei jedem Alarm
mindestens kommt, wie viele AGT ein Fahrzeug zum Ausrücken braucht (Vorgabe 2, 0 schaltet die Regel ab) und wie lange es
sonst nicht einsatzbereit ist (Vorgabe 5 Minuten). Öffentlichkeitsarbeit bewertet auf Wunsch eine KI, siehe
[INSTALL.md](../INSTALL.md#ki-für-die-öffentlichkeitsarbeit). „Bewertungen durch die KI in 24 Stunden“ begrenzt die
Kosten, danach gelten bis zum nächsten Tag feste Regeln.

Unter „System“, „Voralarm“ stellst du ein, wie lange eine voralarmierte Besatzung höchstens am Fahrzeug wartet (Vorgabe und Höchstwert 15 Minuten). Mit 0
verschwinden die Knöpfe bei allen Spielern, laufende Voralarme gelten noch bis zu ihrem Ende.

Unter „Bauen“ stehen der Faktor auf alle Bauzeiten (0 = sofort fertig), die längste Bauzeit (12 Stunden), der Preis fürs Überspringen je Minute, die Frist für
den kostenlosen Abriss und dessen Gebühr danach. Ebenso für das Verschieben von Gebäuden: kostenlose Stunden, danach Prozent des Baupreises
und der Abstand zum nächsten Mal. Bauzeiten und Stufen einzelner Gebäude stehen unter „Inhalte“.
Dort stehen auch je Erweiterung der Aufschlag für Patienten einer Fachabteilung und die Grenze
„nur in jedem x-ten Gebäude“. Diese Grenze gilt beim Baubeginn, ein späterer
Abriss anderer Gebäude ändert nichts mehr.

Vor dem Ändern lohnt der Blick darunter:

- „Einnahmen nach Rang“ (7 Tage), mit Credits je aktiver Stunde
- „Einsatzvorlagen der letzten 30 Tage“: erzeugt, erledigt, verfallen, bearbeitet. Viele verfallene Einsätze
  deuten auf zu hohe Anforderungen oder zu niedrige Vergütung. Geändert wird das unter „Inhalte“

## Events

Ein Event beginnt und endet von selbst. Möglich sind Zuschlag auf die Vergütung, Rabatt auf Gebäude und
Fahrzeuge, mehr Einsätze, bevorzugte Vorlagen, ein Gebiet, ein Muster in der Kopfzeile und eine Belohnung.
Laufen mehrere, zählen Zuschläge und Einsatzraten zusammen, beim Rabatt gilt der höchste.

### Beispiel: Winter-Event anlegen

1. „Events“, „Neues Event“
2. Name „Winterwochen“, Beginn und Ende, Muster „Winter“, Beschreibung für die Spieler
3. Bonus: zum Beispiel 25 % mehr Vergütung, 20 % mehr Einsätze
4. „Bevorzugte Einsätze“: Gruppe „Saison: Winter“, „Alle wählen“. „So viel häufiger als sonst“ bleibt auf 5
5. Belohnung: zum Beispiel 30 erfolgreiche Einsätze, 20.000 Credits
6. Gebiet weglassen (gilt überall), „Event speichern“

Mit Gebiet entstehen die zusätzlichen Einsätze nur bei Wachen darin. Wer dort keine Wache hat, bekommt keine.

Saison-Vorlagen entstehen nur, während ein Event sie nennt. Heißt die Saison wie ein Feiertag, entstehen sie auch an diesem Feiertag, siehe [Feiertage](#feiertage). Spieler holen die Belohnung über „Events“ ab, bis
7 Tage nach dem Ende. Löschen beendet ein laufendes Event sofort, offene Belohnungen verfallen.

## Booster und Belohnungen

**Booster vergeben:** Empfänger wählen (ein Spieler, alle Mitglieder eines Verbunds oder alle Spieler), dazu Art, Reichweite, Stärke, Dauer,
Stückzahl und Anlass. Der Booster landet beim Spieler unter „Belohnungen“ → „Booster“, einlösen muss er ihn selbst. Ein Einzelspielerbooster wirkt nur für ihn, ein
Verbandsbooster für alle Mitglieder seines Verbunds.

| Art | Wirkung |
|---|---|
| Fahrgeschwindigkeit | Fahrten, die schon laufen oder währenddessen beginnen. Einmal beschleunigt, behält ein Fahrzeug das Tempo bis zum Ziel |
| Einsatzgeschwindigkeit | Abarbeitung, auch laufender Einsätze. Nicht bei globalen Großschadenslagen |
| Credits | Einsätze, Transporte und versorgte Patienten |
| Baugeschwindigkeit | Bauarbeiten, neue und schon laufende |
| Lehrgangsgeschwindigkeit | Lehrgänge, die währenddessen beginnen |
| Personalgewinnung | Werbung und Öffentlichkeitsarbeit, neue und schon laufende: kürzere Laufzeit und mehr Leute |

Gleiche Booster laufen nacheinander. Wirken der eigene und einer des Verbunds zugleich, zählt der stärkere. Laufende kannst du beenden,
ungenutzte unter „Nach Spieler“ zurücknehmen. Die Booster „Baugeschwindigkeit“ und „Personalgewinnung“ wirken einmalig auch auf laufende Bauarbeiten und
Werbeaktionen. Was sie dabei verkürzt haben, bleibt so, auch wenn du sie danach beendest.

**Besondere Belohnungen:** Credits und Booster, die jeder Spieler in einem festen Zeitraum einmal abholen kann. Angelegt ist „Silvester 2027“
(1. Januar, 0 bis 12 Uhr).

**Tägliche Belohnungen:** Sieben Tage mit steigenden Credits, am siebten ein zufälliger Booster, danach beginnt es von vorn. Ein ausgelassener
Tag setzt die Serie zurück. Beträge, Stärke, Dauer und der Anteil an Verbandsboostern stehen unter „Wirtschaft“, die Schalter unter „System“.

## Missionen

Jeder Spieler bekommt Ziele für den Tag, die Woche und den Monat. Woraus sie gezogen werden, steht hier in drei Listen: Ziel, Organisation, Anzahl, Credits,
Booster und auf Wunsch ein eigener Text. Dazu kommen die Zahl je Spieler und der Bonus, wenn alle geschafft sind.

- Unpassendes bekommt niemand: Verbandsziele nur Mitglieder, Ziele einer Organisation nur, wer dort ein Fahrzeug hat
- Wer erst spät in der Woche oder im Monat anfängt, bekommt kleinere Ziele und entsprechend weniger Credits, auch beim Bonus. Ist nur noch ein Drittel der Zeit übrig, entfallen die Booster des Bonus. Missionen mit eigenem Text bleiben, wie sie sind
- Ein Abriss mit voller Erstattung nimmt den Fortschritt fürs Bauen und Kaufen wieder zurück
- Änderungen gelten ab dem nächsten Zeitraum. „Auf Vorgabe zurücksetzen“ stellt die Listen des Spiels wieder her
- Oben in jeder Liste steht, wie viele der laufenden Missionen geschafft und abgeholt sind

## Auszeichnungen

Die Seite „Auszeichnungen“ (Recht „Belohnungen ansehen“) zeigt alle Auszeichnungen mit Ziel, Credits und Zahl der Inhaber. Das Spiel verleiht sie alle paar Minuten von selbst. Je Auszeichnung wählst du Form, Metall, Bild in der
Mitte sowie Farbe von Band und Streifen. Bei „Eigene Einsätze“ grenzt du auf Wunsch nach Organisation und nach Wörtern im Stichwort ein: „bahn“ findet Wörter, die so beginnen, „*bahn“ auch mitten im
Wort, „=eis“ nur das ganze Wort. Höchstens 800 Auszeichnungen sind möglich. Änderst du ein Ziel, behalten
Spieler, was sie schon haben. Von Hand verleihst du sie in der Spielerakte unter „Auszeichnungen“. Dort nimmst du sie auch wieder, die Credits behält der Spieler und von selbst kommt sie nicht zurück. Termine, Umfragen und Forum eines Verbunds siehst du beim Verbund und kannst dort einzelne
Einträge löschen.

## Feiertage

Recht `BOOSTERS`. Zu jedem Feiertag gehören ein Zeitraum, das Aussehen des Spiels und eigene Missionen. Er beginnt und endet von selbst um Mitternacht.

| Einstellung | Wirkung |
|---|---|
| Erster und letzter Tag | Tag und Monat, auch über den Jahreswechsel. Bei Ostern und Karneval zählen Tage vor oder nach dem Ostersonntag |
| Deko, Fallendes | Girlande unter der Kopfzeile sowie Schnee, Feuerwerk, Blüten oder Ähnliches über der Seite. Spieler können beides für ihr Gerät abschalten |
| Sekunden zwischen zwei Figuren | So oft taucht etwas zum Anklicken auf, solange ein Spieler dazu eine Mission offen hat. 0 für keine |
| Anteil der Feiertagseinsätze | So viel Prozent der neuen Einsätze gehören zum Feiertag, Vorgabe 25, im Winter 0. Mit 0 gibt es keine. Läuft zugleich ein Event, teilen sich dessen bevorzugte Einsätze den Rest mit den gewöhnlichen |
| Missionen und Bonus | Wie im Bereich „Missionen“, dazu das Ziel „Figuren anklicken“ |

- Welche Einsätze an einem Feiertag kommen können, steht dort unter „Einsätze ansehen“. Jeder Spieler bekommt nur, was sein Fuhrpark schafft
- Eigene Feiertagseinsätze legst du unter „Inhalte“ → „Einsätze“ an. Trag bei „Saison“ genau den Namen des Feiertags ein, zum Beispiel „Halloween“
- Vor dem Feiertag und danach entstehen sie nicht. Einsätze, die schon offen sind, bleiben
- Überschneiden sich zwei, gilt der weiter oben in der Liste. Ein unterbrochener Feiertag läuft danach mit demselben Stand weiter
- Geschaffte, nicht abgeholte Missionen schreibt das Spiel am Ende gut
- Änderungen am Zeitraum und Aussehen gelten sofort. Missionen, die ein Spieler schon hat, bleiben. Verlängerst du einen vergangenen Feiertag, geht es mit demselben Stand weiter, Abgeholtes gibt es nicht noch einmal
- „Auf Vorgabe zurücksetzen“ stellt einen Feiertag wieder her. Jede Änderung steht im Protokoll

## Meilensteine

Recht `BOOSTERS`. Oben steht, wie viele Spieler gerade online und wie viele registriert sind. Erreicht eine der beiden Zahlen zum ersten Mal eine Stufe, legt
das Spiel eine besondere Belohnung an, die jeder Spieler unter „Belohnungen“ → „Boni“ abholt, und der Bot bedankt sich im Ankündigungskanal.

- **Stufen:** Anzahl, Credits und Booster, höchstens 40 je Liste. Eine Stufe ohne Belohnung nimmt das Spiel nicht an
- **Texte:** `{anzahl}` wird durch die Zahl ersetzt. Die Überschrift erscheint im Spiel und auf Discord
- **Abholbar** 1 bis 60 Tage, danach verfällt die Belohnung
- Werden mehrere Stufen auf einmal erreicht, zählt nur die höchste, die übrigen stehen als übersprungen in der Liste. Eine erreichte Zahl zählt nie wieder
- „Auf Vorgabe zurücksetzen“ stellt Stufen und Texte des Spiels wieder her. Abschalten lässt sich alles unter „System“

## Creator-Codes

Recht `CREATORS`. Ein Creator-Code gehört einem Spieler. Wer ihn bei der Registrierung eingibt, bekommt eine Belohnung. Der Creator bekommt seine, sobald er
eine Stufe erreicht, zum Beispiel 10 Registrierungen.

**Code anlegen:** „Neuer Code“, Code eintragen (3 bis 20 Zeichen, Groß- und Kleinschreibung ist beim Eingeben egal), Spieler suchen, Belohnungen prüfen,
speichern. Beim Spieler erscheint unter „Belohnungen“ sofort der Punkt „Creator“ mit eigenem Fenster. Ein Spieler kann mehrere Codes haben.

**Link:** „Link kopieren“ gibt `https://deine-adresse/?creator=CODE`. Wer ihn öffnet, landet bei der Registrierung und hat den Code schon ausgefüllt, auch beim
Registrieren über Discord oder Google.

**Belohnungen:** Credits, Rangpunkte und bis zu 10 Booster, für neue Spieler und für jede Stufe. „Alle zufällig füllen“ würfelt alles neu aus, jede Stufe höher
als die davor. Gespeichert wird erst mit „Code speichern“. Bis zu 30 Stufen mit eigener Anzahl sind möglich.

- Jede Stufe zahlt das Spiel je Code nur einmal aus. Änderst du eine erreichte Stufe, gibt es nichts nach. Neue Stufen, die schon erreicht sind, gibt es sofort
- Die „Vorlage für neue Codes“ bestimmt, womit ein neuer Code beginnt. Vorhandene Codes ändern sich dadurch nicht

**Abschalten oder löschen:** Einen abgeschalteten Code kann niemand mehr eingeben, der Stand bleibt. Beim Löschen geht die Zählung verloren, Ausgezahltes bleibt.

**Registrierungen:** Beim Bearbeiten steht unten, wer den Code eingegeben hat. „Nicht zählen“ nimmt zum Beispiel Zweitkonten heraus. Der Hinweis „gleiches Netz“ zeigt, wer sich vom selben
Anschluss angemeldet hat wie der Creator oder ein anderer Geworbener, das können aber auch Mitbewohner sein. Sobald sich jemand registriert hat, bleibt der
Code bei seinem Spieler. Einen Code für das eigene Konto kann nur der Owner anlegen. Der Creator selbst sieht
nur die Anzahl, keine Namen.

**Bestehende Spieler:** Wer sich vor Version 0.45.0 registriert hat, wird beim Öffnen der Seite gefragt, ob er einen Code nachtragen möchte. Wie oft, steht unter
„System“ bei „Start“, 0 schaltet die Frage ab. Alle anderen können den Code nur bei der Registrierung eingeben.

## Zugführer

Jeder Einsatzleitwagen der Feuerwehr braucht einen Zugführer, einstellbar unter „Inhalte“, „Fahrzeuge“, Ausbildungen. Führt ein Zugführer von einem
Fahrzeug mit der Funktion ELW 1 oder ELW 2 aus (auch KdoW und MZF), gibt es ab
`missions.leaderVehicles` Fahrzeugen den Zuschlag `missions.leaderBonus`, beide unter „Wirtschaft“. 0 schaltet den Zuschlag ab.

## Lehrgänge

Welche Schulen einen Lehrgang anbieten, steht unter „Inhalte“ → „Lehrgänge“ bei „Schule“ und „Gibt es auch an diesen Schulen“. Das gilt auch für
Globale Schulen: Dort lassen sich alle Lehrgänge einplanen, die eine Schule dieser Art anbietet.

„Schulen warten höchstens“ unter „Wirtschaft“ begrenzt, wie lange eine Anmeldung offen bleibt, 0 bis 24 Stunden.

Ein Fahrzeug bringt die Teilnehmer zur Schule, wartet dort im Status 6 und fährt sie heim. Hängt eines fest, holt „Status zurücksetzen“ im Leitstand oder
beim Spieler es samt seinen Leuten sofort zurück. „Laufende Lehrgänge sofort beenden“ schickt alle auf den Heimweg.

- Unter „Inhalte“, „Lehrgänge“ stehen Dauer (höchstens 720 Minuten), Kosten, Schule und vorher nötige Lehrgänge
- Unter „Inhalte“, „Gebäude“ hat jede Erweiterung das Feld „Bietet auch Lehrgänge der“. So lehrt die Feuerwehrschule mit „Katastrophenschutz“ auch
  dessen Lehrgänge
- Unter „Wirtschaft“, „Ausbildung“ stehen die Freigabe von Lehrsälen für den Verbund und die höchste Gebühr

## Einführung in der Übungsstadt

Neue Spieler wählen, ob sie in der eigenen Stadt oder in einer Übungsstadt in Berlin anfangen. Danach ist dort alles weg, und sie starten mit dem normalen
Startgeld. Die Bauplätze stehen unter „Texte“, der Schalter unter „System“, „Funktionen“. Ohne Schalter beginnen alle in der eigenen Stadt.

## Einzelruf, Funk der Leitstelle und Stimmen

- **Einzelruf:** Fehlen an einem Einsatz Kräfte, ruft selten eine Besatzung an und fragt nach. Mit KI spricht der Spieler frei, ohne KI ordnet das Spiel seine
  Antwort selbst ein. Häufigkeit (Vorgabe 25 % je eintreffendem Fahrzeug), Mindestabstand (20 Minuten), Zahl der Antworten (4) und Credits für die richtige
  Auskunft (250) stehen unter „Wirtschaft“, „Einzelruf“
- **Funk der Leitstelle:** Wer eine Leitstelle hat, sieht einen Teil der Lagemeldungen als Gespräch mit ihr im Funk. Den Anteil (50 %) stellst du unter „Wirtschaft“,
  „Leitstellengebäude“ ein. Zu hören ist es erst, wenn der Spieler im Funk auf ▶ drückt
- **Stimmen:** „Lagemeldungen und Einzelrufe mit Stimme vorlesen“ unter „System“, „Funktionen“. Gesprochen wird ein Sprechwunsch erst, wenn der Spieler
  ihn annimmt. Die Geräusche im Hintergrund schaltet er einzeln ab. Spieler schalten die Stimmen für sich im Funk oder in den Einstellungen ab
- **Stimmen am Telefon:** Bei Notrufen und Einzelrufen sprechen Anrufer und Besatzungen. Ab Werk liest der Browser des Spielers vor. Schalter unter „System“, „Funktionen“
- **Echte Stimmen:** Unter „Server und KI“, „KI“ richtet die Inhaberin oder der Inhaber ElevenLabs ein:
  1. Schlüssel dort anlegen, mit Zugriff auf Sprachausgabe, Stimmen und Modelle, und passende deutsche Stimmen zu „My Voices“ hinzufügen
  2. Schlüssel eintragen und „Schlüssel prüfen und Stimmen laden“ drücken
  3. Modell wählen („Flash“ ist am schnellsten und verbraucht am wenigsten) und Stimmen für Anruferinnen, Anrufer, Kinder und Besatzungen ankreuzen. „Anhören“ spielt einen Probesatz
  4. „Speichern und einschalten“
- Jeder Satz wird je Stimme nur einmal aufgenommen und dann aufgehoben. Grenzen für Zeichen im Monat, neue Sätze je Spieler und Tag und die Aufbewahrung stehen unter „System“, „Stimmen am Telefon“.
  Ist eine Grenze erreicht oder der Dienst gestört, liest der Browser vor. „Aufnahmen löschen“ leert den Vorrat, zum Beispiel nach einem Wechsel der Stimmen

## Leitstelle und Disponenten

Jeder Spieler kann ab drei eigenen Gebäuden Leitstellen bauen und dort Disponenten ausbilden. Alternativ baut er in einer Berufsfeuerwehr die
Erweiterung „Integrierte Leitstelle (ILS)“, sie kann dasselbe. Die Zahl ist nicht begrenzt, unter „Inhalte“ → „Leitstelle“ lässt sich eine
Grenze je Spieler setzen. Jede Leitstelle arbeitet für sich, mit eigener Pause zwischen zwei Einsätzen. Preis und Bauzeit stehen unter „Inhalte“ beim
Gebäude „Feuerwache“, dort lässt sich „Leitstelle in der Wache“ auch bei anderen Wachen setzen. Ohne andere Regel arbeiten Disponenten nur, wenn er nicht im Spiel ist,
und alarmieren nur Einsätze, die seine freien Fahrzeuge ganz abdecken. Zuerst nehmen sie begonnene Einsätze, denen
etwas fehlt, dann wartende, sonst entsteht ein neuer. Sprechwünsche der Fahrzeuge ihrer Wachen beantworten sie immer, auch über das Tagespensum hinaus.
Großlagen, freigegebene Einsätze und vom Team erzeugte bleiben liegen. Wer das Spiel pausiert hat, bekommt keine neuen.

Jede Wache gehört zu genau einer Leitstelle, deren Disponenten nur Fahrzeuge dieser Wachen alarmieren. Ohne Festlegung ist es die nächste, auch eine gerade erst gebaute.
Ist dort noch niemand fertig ausgebildet, vertritt sie so lange die nächste Leitstelle, in der Disponenten arbeiten. Bei fester Zuordnung gibt es keine Vertretung.
Der Spieler ändert das in der Übersicht der Wache oder in der Leitstelle. Du änderst es unter „Spieler“ → „Gebäude“ beim gewählten Gebäude („Zuständige Leitstelle“),
das steht im Protokoll.

| Einstellung unter „Wirtschaft“ | Vorgabe |
|---|---|
| Einstellen und Ausbilden, Credits je Disponent | 5.000 |
| Disponenten je Leitstelle | 5 |
| Ausbildung je Disponent in Minuten | 360 |
| Einsätze je Disponent und Tag | 5 |
| Anteil der Credits | 0,5 |
| Beginn nach dem Verlassen des Spiels, Minuten | 5 |
| Minuten zwischen zwei Einsätzen | 10 |
| Ende nach Tagen ohne Besuch | 14 |
| Stufe 2, 3, 4 und 5 ab so vielen Einsätzen | 15, 50, 120, 250 |
| Mehr Einsätze am Tag je Stufe | 1 |
| Mehr Anteil der Credits je Stufe | 0,02 |
| Mehr Einsätze am Tag mit Schichtleitung | 1 |
| Mehr Anteil der Credits im Fachgebiet | 0,1 |
| Fachlehrgang, Credits | 10.000 |
| Fachlehrgang, Minuten | 240 |

Jede Leitstelle hat eigene Regeln, die nur der Spieler ändert: wann sie arbeitet (nur ohne ihn, zusätzlich Sprechwünsche, immer), welche Organisationen, ab wie vielen Credits, wie viele Fahrzeuge je
Wache zurückbleiben, wie weit der Weg sein darf und ob neue Einsätze entstehen. Was Erweiterungen bringen, stellst du unter „Inhalte“ → „Gebäude“ im Abschnitt „Ausstattung der Leitstelle“ ein.

Das Gehalt ist dasselbe wie bei allen Hauptamtlichen. Der Schalter „Disponenten arbeiten für den Spieler“
steht unter „System“. Abgeschaltet übernehmen sie nichts Neues, begonnene Einsätze bringen sie noch zu Ende. Gebäude und Disponenten bleiben.

## Moderation

Reiter „Meldungen“ (älteste zuerst), „Grafiken“, „Töne“, „Einsätze“, „Klinikgruppen“ und „Wortfilter“.

### Meldung bearbeiten

1. Fall ansehen: gemeldete Nachricht mit je fünf Nachrichten davor und danach bzw. gemeldetes Profil mit
   Begründung, dazu bisherige Verwarnungen und laufende Stummschaltung oder Sperre
2. Bei Bedarf „Nachricht löschen“ ankreuzen
3. Maßnahme wählen: keine, Verwarnen, Stummschalten oder Sperren
4. Außer bei „Keine Maßnahme“ eine Begründung eingeben, der Spieler sieht sie. Bei Stummschalten und Sperren
   ein Ende wählen, höchstens 30 Tage
5. „Meldung erledigen“ bzw. „Maßnahme verhängen“

Längere oder dauerhafte Sperren setzt man in der Spielerakte (Recht „Sperren und stummschalten“). Eine bestehende längere Frist
wird nicht verkürzt, ihr Grund bleibt. Der Rangschutz gilt: Meldungen gegen ein Teammitglied sehen und bearbeiten
nur höhere Ränge, über sich selbst entscheidet niemand.

### Grafikpacks freigeben

Spieler gestalten Fahrzeuge, Kartensymbole und Banner mit eigenen Bildern. Ohne Freigabe sieht das nur ihr Verbund. In die Galerie für
alle kommt ein Pack erst durch das Team.

1. Reiter „Grafiken“, „Zu erledigen“: alle Bilder des eingereichten Packs ansehen. Bilder, die nur im Flug zu sehen sind, stehen einzeln am Ende
2. „Freigeben“ oder „Ablehnen“ mit Begründung. Der Spieler bekommt die Antwort ins Postfach
3. Eine neue Fassung eines Packs durchläuft dieselbe Prüfung. Bis dahin bleibt die alte in der Galerie

Nicht freigeben: echte Logos und Wappen ohne Erlaubnis, lesbare Kennzeichen, erkennbare Personen, Bilder aus anderen Spielen, alles
Anstößige. Der Spieler hat beim Einreichen bestätigt, dass er die Rechte hat.

Gemeldete Gestaltungen stehen auf derselben Seite. Auch hier gilt der Rangschutz: Über Teammitglieder entscheiden nur höhere Ränge. Unter „Alle Bilder“ löschst du einzelne Bilder, sie verschwinden sofort überall. Arbeiten mehrere Spieler an einem
Pack, steht dort, wer ein Bild hochgeladen hat und wem es gehört, und die Sperre trifft den, der es hochgeladen hat. „Spieler
sperren“ nimmt nur das Gestalten, spielen geht weiter. Grenzen je Spieler (Packs, Bilder, Speicherplatz, Leuchten, Rotoren und Bilder für den Flug) und die Schalter
„Grafikpacks“ und „Galerie“ stehen unter „System“.

### Bilder für die Bildersuche freigeben

Spieler suchen bei der Auswahl eines Bildes auch in den Bildern der anderen. Zu finden sind Bilder aus Packs in der Galerie und einzelne Bilder, die ein Spieler für alle freigeben möchte.

1. „Moderation“, Reiter „Grafiken“, „Zu erledigen“, „Bilder für die Bildersuche“: Bild und Namen ansehen, der Name entscheidet, wer es findet
2. „Freigeben“ oder „Ablehnen“ mit Begründung. Der Spieler bekommt die Antwort ins Postfach und kann das Bild in jedem Fall selbst weiter benutzen

Es gelten dieselben Regeln wie bei Grafikpacks. Unter „Alle Bilder“ steht „in der Bildersuche“ bei jedem Bild, das zu finden ist, auch über ein Pack. „Aus der Suche nehmen“ gilt für dieses Bild, das Pack bleibt in der Galerie. Wer ein Bild übernimmt, bekommt
eine eigene Kopie. „Löschen“ entfernt das Original und alle Kopien, egal bei wem ihr es löscht, und sagt den Spielern Bescheid. Nicht betroffen sind Logos und Banner von Verbünden, die daraus zugeschnitten
wurden: Die prüft und löscht ihr unter „Verbünde“ im selben Reiter. Der Schalter „Bildersuche“ steht unter „System“ → „Funktionen“.

### Soundpacks freigeben

Spieler geben ihrem Spiel eigene Klingeltöne, Hinweistöne und Hörner. Ohne Freigabe hört sie nur der Spieler selbst.

1. „Moderation“, Reiter „Töne“, „Zu erledigen“: jeden Ton des eingereichten Packs ganz anhören
2. „Freigeben“ oder „Ablehnen“ mit Begründung. Der Spieler bekommt die Antwort ins Postfach
3. Eine neue Fassung durchläuft dieselbe Prüfung. Bis dahin bleibt die alte in der Galerie

Nicht freigeben: bekannte Musik, Stimmen echter Personen, Beleidigungen, erschreckend laute Stellen und Töne aus anderen Spielen. Der Spieler hat beim Einreichen bestätigt, dass er die Rechte hat.

Unter „Alle Töne“ löschst du einzelne Töne, sie verschwinden sofort überall. „Spieler sperren“ nimmt ihm das Gestalten bei Bildern und Tönen, spielen geht weiter.

### Einsätze der Spieler freigeben

Spieler bauen eigene Einsätze und reichen sie für die Galerie ein. Entwürfe und Probeläufe sieht nur der Spieler selbst.

1. „Moderation“, Reiter „Einsätze“, „Zu erledigen“: Alle Angaben stehen auf einen Blick da
2. „Freigeben“, „Ändern und freigeben“ oder „Ablehnen“ mit Begründung. Der Spieler bekommt die Antwort ins Postfach
3. Eine neue Fassung durchläuft dieselbe Prüfung. Bis dahin bleibt die alte in der Galerie

Nicht freigeben: echte Namen und Adressen, abgeschriebene Texte, Beleidigendes, Einsätze ohne erkennbaren Sinn. Die Vergütung rechnet das Spiel aus, nur das Team kann sie ändern.

Unter „Galerie“ stehen alle freigegebenen Einsätze. „Ins Spiel übernehmen“ legt einen Einsatz für alle Spieler unter „Inhalte“ an. Der Knopf erscheint nur mit dem Recht „Inhalte bearbeiten“ und wenn der Spieler
zugestimmt hat. „Um Einverständnis bitten“ schickt ihm eine Nachricht, höchstens alle sieben Tage. Übernommene Einsätze bleiben im Spiel, auch wenn der Spieler seinen löscht. Abschalten kannst du sie
unter „Inhalte“. „Bauen sperren“ nimmt nur das Bauen und Einreichen, spielen geht weiter.

### Logos und Banner der Verbünde

Sie sind sofort für alle sichtbar. Jedes neue Bild erscheint als Hinweis für das Team, unter „Moderation“, „Grafiken“ stehen alle, die neuesten zuerst.
„Entfernen“ verlangt eine Begründung, sie geht ins Postfach des Spielers, der das Bild hochgeladen hat. „Gestalten sperren“ gilt auch für diese Bilder. Es gelten dieselben Regeln wie bei Grafikpacks.

### Klinikgruppen

Alle Klinikgruppen mit Spieler oder Verbund und ihren Häusern, neueste zuerst und mit Suche. Mit dem Recht „Meldungen bearbeiten“ benennst du eine Gruppe um oder löst sie auf. Die Kliniken und ihre Patienten bleiben. Beides steht im Audit-Log.

### Wortfilter

Ein Eintrag je Wort, `*` am Anfang oder Ende trifft auch Wortteile (`idiot*`). In Chat und Rückmeldungen werden
Treffer zu Sternen, Namen und Beschreibungen mit Treffer werden abgewiesen. Vorhandene Texte bleiben. Die
Liste ist nach der Installation leer.

## Kommunikation

| Reiter | Wirkung |
|---|---|
| Ankündigungen | Leiste im Spiel von Beginn bis Ende, „Info“ oder „Warnung“, für alle, einen Verbund oder von einem Rang bis zu einem anderen |
| Pop-ups | Fenster mitten im Spiel, jeder Spieler sieht es einmal |
| Neuigkeiten | Artikel unter „Hilfe“, als Entwurf speichern oder veröffentlichen |
| Nachrichten | ins Postfach: alle, ein Verbund, nach Rang oder einzelne Namen (einer je Zeile) |
| Newsletter | E-Mails an alle, die den Newsletter aktiviert haben |

Nachrichten lassen sich nicht zurückholen, vor dem Senden fragt die Seite nach.

### Forum

Unter „Kommunikation“ → „Forum“. Es ist eine eigene Webseite, die Spieler melden sich mit ihrem Spielkonto an.

- **Adresse:** Ab Werk „forum.“ vor der Domain des Spiels. Hier siehst du, ob sie erreichbar ist, und prüfst sie neu. Der Link im Spiel erscheint von selbst, sobald die Adresse antwortet. Ändern darf sie nur, wer das Recht „Spieleinstellungen ändern“ hat. Was dafür am Server nötig ist, steht in der
  [Installationsanleitung](../INSTALL.md#forum-auf-einer-eigenen-adresse)
- **Zugang:** Forum öffnen oder schließen und festlegen, ob Gäste mitlesen. Nur dann finden es auch Suchmaschinen
- **Bereiche:** Anlegen, sortieren, ändern und löschen. Beim Löschen wählst du, ob die Themen in einen anderen Bereich umziehen. In Bereichen „nur das Team“ eröffnet nur ihr Themen, antworten darf jeder
- **Markierungen:** Beim Bearbeiten eines Bereichs legst du sie an, höchstens 20. Jede hat einen Namen, wenn du magst ein Emoji, und den Schalter „nur Team“. Auf Discord sind es die Tags des Forenkanals. Du kannst sie auch dort ändern. Ein eigenes Emoji eures Servers erscheint nur auf Discord
- **Thema fertig?** Frag den Verfasser: im Forum mit „Fertig? Verfasser fragen“, auf Discord mit `/beitrag-fertig` im Beitrag. Er bekommt Knöpfe und eine Nachricht ins Postfach. Stimmt er zu, ist das Thema geschlossen: Lesen geht weiter, schreiben kann dort nur noch das Team. Sagt er „Noch offen“, bekommst du eine Nachricht ins Postfach, wenn du mit einem Spielkonto gefragt hast. Drückt das Team auf Discord selbst einen der Knöpfe, schließt es den Beitrag sofort oder zieht die Frage zurück. Der Befehl noch einmal stellt die Frage erneut ans Ende des Beitrags, löschst du ihre Nachricht, ist sie zurückgezogen
- **Discord:** Je Bereich wählst du einen Forenkanal. Beiträge laufen dann in beide Richtungen, auch Änderungen und Löschungen. Vorhandene Beiträge holt der Bot ins Forum. Dafür braucht er den „Message Content Intent“
- **Abgleich pausieren:** Ist er aus, wirken Löschungen auf Discord nicht im Web. Schaltest du ihn wieder ein, kommt dort Gelöschtes aus dem Web noch einmal an. Nur einen einzeln gelöschten ersten Beitrag kann der Bot auf Discord nicht ersetzen, im Web bleibt er stehen
- **Moderieren:** Direkt im Forum heftest du Themen an, schließt, verschiebst oder löschst sie. Gemeldete Beiträge stehen unter „Moderation“. Dafür brauchst du das Recht für Meldungen und einen im Admin-Bereich bestätigten Code. Fehlt er, sagt dir das Forum, was zu tun ist. Beiträge von Teammitgliedern mit gleichem oder höherem Rang ändert nur der Owner
- **Grenzen:** „System“ → „Spieleinstellungen“ → „Forum“

### Spendenseite

Unter „Betrieb“ → „Spendenseite“, nur für den Owner. Die Seite sammelt freiwillige Spenden mit echtem Geld und verspricht keine Gegenleistung im Spiel.

- **Text:** Warum ihr um Spenden bittet und wofür ihr sie braucht, mit Formatierung und Vorschau
- **PayPal:** Client-ID und Secret kommen aus einer App im Entwicklerbereich von PayPal. Das Secret zeigt das Spiel danach nie wieder an, auch nicht im Audit-Log. Du legst fest, welcher Name auf der Bezahlseite steht und welche Beträge vorgeschlagen werden. „Testumgebung“ braucht eigene Zugangsdaten. „Entfernen“ löscht den Zugang
- **Andere Wege zum Spenden:** Bis zu acht, jeder mit Namen und entweder einer Adresse beim Anbieter oder Angaben wie einer Bankverbindung. Die Reihenfolge auf der Seite ist dieselbe wie hier
- **Empfänger:** Wer das Geld bekommt. Der Haken für Spendenquittungen ist nur richtig, wenn der Empfänger als gemeinnützig anerkannt ist. Ohne ihn steht auf der Seite, dass es keine gibt. Impressum und Datenschutzerklärung stehen unten auf der Seite, sobald du sie unter „Impressum und Datenschutz“ veröffentlicht hast. Die Felder hier brauchst du nur, wenn sie woanders liegen
- **Ziel:** Freiwillig. Den Stand tragt ihr von Hand nach, denn das Spiel speichert keine Zahlungen. Auf der Seite steht dazu ein Tag. Ohne Angabe ist es der heutige
- **Öffnen:** Geht erst mit Empfänger und mindestens einem Weg, PayPal zählt mit. Solange die Seite geschlossen ist, fehlt der Link im Spiel
- **Adresse:** Ab Werk „donation.“ vor der Domain des Spiels, eingerichtet wird sie wie beim Forum

Jede Änderung steht mit ihrem Inhalt im Audit-Log, also auch eine Bankverbindung oder Anschrift. Lesen können sie dort alle mit dem Recht für das Audit-Log.

### Impressum und Datenschutz

Unter „Betrieb“ → „Impressum und Datenschutz“, nur für den Owner. Beide Seiten liegen unter `/impressum` und `/datenschutz` der Domain des Spiels, alle Websites verlinken dorthin.

- **Wer die Website betreibt:** Vor- und Nachname, eine Anschrift, an der Post zugestellt werden kann, und eine E-Mail-Adresse sind Pflicht. Ein Postfach genügt nicht. Wer seine private Anschrift nicht nennen möchte, nutzt einen Anbieter für Impressumsadressen, der Post annehmen darf und zuverlässig weiterleitet
- **Freiwillige Angaben:** Zweiter schneller Kontakt (empfohlen), Verantwortlicher für redaktionelle Texte, Umsatzsteuer-Identifikationsnummer und eigener Text
- **Datenschutzerklärung vom Spiel:** Sie nennt, was das Spiel speichert, wofür und wie lange. Abschnitte zu Discord, Google, KI, Stimmen, YouTube, Forum, Spenden und E-Mails stehen nur da, wenn der Dienst eingeschaltet ist. Trag ein, bei wem der Server steht und wer die E-Mails verschickt
- **Eigener Text:** Beginnt mit dem Text des Spiels und ist frei änderbar. Danach passt er sich nicht mehr an, prüf ihn also nach jedem Update und wenn du einen Dienst einschaltest
- **Vorschau:** Zeigt beide Seiten mit den eingetippten Angaben, auch ungespeichert
- **Veröffentlichen:** Je Seite ein Haken. Vorher ist sie nicht erreichbar, und nirgends steht ein Link

Im Audit-Log steht, wer wann welche Angaben geändert hat, aber nicht ihr Inhalt. Die Texte sind eine Vorlage und keine Rechtsberatung.

### News-Website

Unter „Kommunikation“ → „Neuigkeiten“. Die Website sammelt Updates, Events und eure Artikel, jeder liest ohne Anmeldung.

- **Updates:** Kommen mit jeder Version von selbst aus der Änderungsliste. Abschnitte für das Team und für Betreiber fehlen dort
- **Events:** Laufende und vergangene erscheinen von selbst. Ein kommendes steht nur dort, wenn beim Event „Schon vor dem Beginn auf der News-Website ankündigen“ angehakt ist
- **Artikel:** Mit Titelbild, Formatierung und Vorschau. „Auch auf der News-Website zeigen“ entscheidet, ob er nur im Spiel steht. Ohne Haken meldet ihn auch der Discord-Bot nicht, der Newsletter an die Spieler enthält ihn weiterhin. „Dort oben anheften“ hält ihn oben. Entwürfe sieht nur das Team
- **Discord:** Der Bot verlinkt unter seinen Meldungen die passende Seite, sobald die Adresse erreichbar ist
- **Adresse, öffnen und schließen:** Im aufklappbaren Kasten „News-Website“. Ab Werk „news.“ vor der Domain des Spiels, eingerichtet wird sie wie beim Forum

### Wiki

Unter „Kommunikation“ → „Wiki“. Es ist eine eigene Webseite zum Nachschlagen, jeder liest ohne Anmeldung.

- **Inhalt:** Fahrzeuge, Gebäude, Anhänger und Behälter, Lehrgänge und Einsätze liest das Wiki selbst aus dem Spiel, dazu die Anleitungen aus dem Handbuch der KI. Was ihr bei den Inhalten oder Preisen ändert, steht spätestens nach einer Minute dort. Ausgeschaltete Fahrzeuge, Gebäude, Ausrüstungen und Lehrgänge haben dort keine Seite (ein Einsatz nennt sie höchstens noch ohne Link als Voraussetzung)
- **Texte des Teams:** Schreib eigene Anleitungen, sie stehen in der Gruppe „Vom Team“. Suchst du beim Schreiben einen Eintrag aus, erscheint der Text als Hinweis auf dessen Seite, zum Beispiel bei einem Fahrzeug. Mit dem Haken bei „Für alle sichtbar“ bereitest du Texte in Ruhe vor
- **Überraschungen:** Ein Haken bestimmt, ob bei Einsätzen steht, was nachgefordert werden kann und wozu sie sich ausweiten
- **Öffnen und schließen:** Geschlossen zeigt das Wiki nur einen Hinweis, und Suchmaschinen nehmen es nicht auf
- **Adresse:** Wie beim Forum, ab Werk „wiki.“ vor der Domain des Spiels. Wie du sie einrichtest, steht in der
  [Installationsanleitung](../INSTALL.md#forum-auf-einer-eigenen-adresse)
- **Discord:** Der Befehl `/wiki` schlägt direkt auf Discord nach und macht schon beim Tippen Vorschläge

### Pop-ups

„Neues Pop-up“ legt eine Nachricht an, die bei allen Spielern als Fenster im Spiel aufgeht: sofort bei denen, die gerade spielen, bei den übrigen nach dem Anmelden, solange der Zeitraum läuft.

- **Inhalt:** Überschrift und Text mit Formatierung, dazu auf Wunsch ein Knopf mit Link (nur https). „Vorschau“ zeigt das Fenster so, wie es die Spieler sehen
- **Art:** „Normal“ oder „Wichtig“, dann ist es orange markiert
- **Für wen:** alle, ein Verbund oder von einem Rang bis zu einem anderen
- **Wann:** Beginn und Ende. Ein späterer Beginn geht auch, die Liste zeigt dann „geplant“
- **Gelesen:** Die Liste zählt, wie viele Spieler das Fenster geschlossen haben und wie viele es bekommen sollen
- **Ändern:** Wer es schon geschlossen hat, sieht es nach einer Änderung nicht noch einmal. Setz dafür den Haken „Allen noch einmal zeigen“
- Während des Tutorials und beim Platzieren eines Gebäudes wartet das Fenster
- **Neujahrsgruß:** Am 1. Januar um 0:00 Uhr wünscht das Spiel allen von selbst ein frohes neues Jahr im Namen des Teams, jedes Jahr wieder. Das Pop-up steht ab dem 25. Dezember als „geplant“ in der Liste, dort könnt ihr den Text ändern. Denselben Text schreibt der Bot auf Discord zu den Ankündigungen, ohne jemanden zu erwähnen. Löscht ihr das Pop-up vorher, bleibt es in diesem Jahr überall still. Ganz abschalten geht unter „System“ bei den Funktionen

#### Feedback-Fragen

Mit „Feedback-Frage stellen“ bekommt ein Pop-up eine Frage, die Spieler direkt im Fenster beantworten.

| Art | Antwort der Spieler |
|---|---|
| Sterne | 1 bis 5 Sterne |
| Gesichter | fünf Stufen von „Sehr schlecht“ bis „Super“ |
| Skala | 0 bis 10 |
| Ja oder Nein | ein Klick |
| Eine Auswahl | eine von 2 bis 10 eigenen Antworten |
| Mehrere Auswahlen | beliebig viele davon |
| Freitext | eigene Worte |

- **Kommentar:** Außer beim Freitext könnt ihr ein Textfeld dazu anbieten. Ausfüllen muss es niemand
- **Freiwillig:** Wer nicht antworten will, drückt auf „Nicht antworten“
- **Ergebnisse:** Der Knopf mit der Zahl der Antworten in der Liste zeigt Durchschnitt, Verteilung und jede Antwort mit Namen. Ihr könnt suchen und nach einer Antwort oder „Nur mit Text“ filtern
- **Discord:** Neue Antworten schreibt der Bot in den Kanal „feedback“ im Teambereich, bis zu zehn in einer Nachricht. Endet das Pop-up, folgt das Gesamtergebnis. Abschalten geht unter „Server und KI“ → „Discord“
- **Ändern:** Gibt es schon Antworten, bleiben Art und Auswahl. Für eine andere Frage legt ihr ein neues Pop-up an. Zeigt ihr ein Pop-up allen noch einmal, ersetzt eine neue Antwort die alte

Nutzt Pop-ups sparsam, sie unterbrechen das Spiel. Für Hinweise am Rand reicht eine Ankündigung.

### Newsletter

Spieler aktivieren ihn in ihren Einstellungen, sobald ihre E-Mail-Adresse bestätigt ist. Sie bekommen dann alle Newsletter. Beim ersten Mal gibt es
einmalig Credits. Wer ihn in den ersten 48 Stunden abbestellt, gibt sie zurück, notfalls bis ins Minus.

Von selbst gehen hinaus:

- **Updates** mit der Änderungsliste. Höchstens einer am Tag, der nächste fasst alle Versionen seit dem letzten zusammen
- **Events und besondere Belohnungen**, sobald sie beginnen. Löschst oder beendest du sie vorher, bleibt der Rest liegen
- **Neuigkeiten** fünf Minuten nach dem Veröffentlichen. So lange kannst du Fehler noch ausbessern

„Eigener Newsletter“ geht sofort an alle Abonnenten. „Probe an mich“ schickt ihn vorher an die bestätigte Adresse deines eigenen Kontos. Die Angaben
zum Betreiber stehen unter jeder E-Mail. „Verlauf“ zeigt, wie viele verschickt, offen oder nach drei Versuchen gescheitert sind, „Anhalten“ stoppt den Rest.
Antwortet der Mailserver nicht oder ist das Limit deines Anbieters erreicht, macht das Spiel eine Pause, versucht es weiter und nennt oben den Grund.

Jeden Anlass, das Tempo und den Abstand zwischen Update-Newslettern stellst du in den Einstellungen bei „Newsletter“ ein, die Credits und die Frist bei „Start“.
Gesperrte Konten und nicht bestätigte Adressen bekommen nichts. In den ersten 48 Stunden führt der Abmeldelink auf eine Seite, die vor dem Abzug
warnt, danach bieten viele Mailprogramme auch selbst einen Knopf zum Abmelden an (nur mit HTTPS).

## Tickets

Übernimmt jemand ein Ticket, steht der Name auf Discord vorn im Namen des Kanals, zum Beispiel „florian-ticket-0012“. Gibt jemand anderes das Ticket weiter, ändert er sich mit. Discord lässt je Kanal nur zwei Umbenennungen
in zehn Minuten zu, danach holt der Bot es nach.

Solange niemand vom Team ein neues Ticket übernommen oder beantwortet hat, antwortet darin die KI-Hilfe mit dem Wissen aus Handbuch, Einstellungen und Änderungsliste. Übernimmst du das Ticket oder antwortest du dem Spieler, ist
sie still, eine interne Notiz zählt nicht. Schreibt der Spieler, dass sein Problem gelöst ist, schließt sie das Ticket. Voraussetzung ist ein Schlüssel unter „Server und KI“ → „KI“. Schalter und Grenzen stehen unter „System“.

**Liste:** Die Knöpfe oben zeigen mit einem Klick, wo das Team dran ist, was niemandem gehört, was dir gehört und was dringend ist. Darunter stehen Suche (Nummer, Betreff, Spieler, ab drei Zeichen auch Nachrichten) und Filter für Status, Art, Dringlichkeit,
Zuständige und Etikett. „Reihenfolge“ sortiert nach Dringlichkeit, letzter Änderung oder Wartezeit. Hakst du Tickets an, änderst du alle auf einmal: Status, Zuständige, Dringlichkeit, Etikett oder Sammelticket.

**Im Ticket:**

- **Antworten:** mit Text und Bildern (auswählen oder mit Strg+V einfügen). Spieler sehen als Absender „Team“. „Antworten und warten“ setzt das Ticket auf „Wartet auf Spieler“, „Antworten und erledigen“ schließt es.
  „Antworten“ allein lässt den Status, wie er ist, nur ein wartendes oder erledigtes Ticket bleibt dabei nicht hängen: Schreibt der Spieler, geht es zurück an das Team
- **Interne Notiz:** sieht nur das Team
- **Wer ist noch da:** Oben steht, wer das Ticket gerade offen hat und wer schreibt
- **Dringlichkeit und Etiketten:** sieht der Spieler nicht. Vorschläge für Etiketten stehen unter „Texte und Symbole“, jedes andere Wort geht auch
- **Sammelticket:** Trag die Nummer eines anderen Tickets ein, dann hängt dieses daran. Im Sammelticket stehen alle zugehörigen. Deine Antwort geht mit einem Haken an alle, Bilder und Notizen nicht. „Alle zusammen erledigen“ schließt sie
- **Gerät des Spielers:** Version, Browser, Fenster, Grafikstufe, Sprache und Zeitzone, wenn der Spieler sie mitgeschickt hat. Bei der Grafikstufe steht, ob er sie selbst gewählt hat. Hat er das Ruckeln gemessen, stehen dort auch diese Werte:
  - **Spiel blockiert:** Ab etwa 5 % rechnet das Spiel selbst zu lange. Bei wenigen, aber langen Aussetzern reicht auch weniger. „Rechnet am längsten“ nennt die Stellen für die Entwicklung
  - **Viele Aussetzer, aber kaum blockiert:** Dann liegt es meist am Browser oder am PC, zum Beispiel an Erweiterungen, abgeschalteter Grafikbeschleunigung oder anderen Programmen
  - **Antwort des Servers:** Über 400 ms ist langsam, dann hilft oft Kabel statt WLAN
- **Verlauf:** jede Änderung mit Name und Zeit
- **Bewertung:** Sterne und Kommentar des Spielers nach dem Erledigen

**Antwortvorlagen** (Knopf über der Liste) haben Titel, Art und Text. `{spieler}`, `{nummer}` und `{betreff}` füllt das Spiel beim Einfügen aus. Ändern darf sie, wer das Recht „Antwortvorlagen ändern“ hat, benutzen jeder, der Tickets bearbeiten darf.

**Von selbst:** Antwortet ein Spieler auf eine Rückfrage nicht, erinnert ihn das Spiel nach 3 Tagen und schließt das Ticket nach 7. Bilder werden 180 Tage nach dem Erledigen gelöscht. Wartet ein Spieler 24 Stunden auf das Team,
erinnert der Bot einmal im Kanal „ticket-protokoll“. Alles stellst du unter „System“ → „Spieleinstellungen“ → „Tickets“ ein. Die Bewertung schaltest du unter „Funktionen“ ab.

## Bewerbungen

Spieler bewerben sich im Spiel unter „Hilfe“ → „Ins Team“ (linke Leiste, auch im Hilfefenster). Mit dem Zusatz `/?bewerben` an der Adresse des Spiels kommen sie direkt zum Formular.

**Eingegangen:** Offene Bewerbungen stehen oben, entschiedene darunter. Kommt eine neue, sieht das Team mit dem Recht „Bewerbungen entscheiden“ einen Hinweis, die Übersicht führt sie unter „Zu erledigen“, und der Bot meldet sie ohne Namen auf Discord im Kanal
„bewerbungen“ der Teamzentrale. In der Bewerbung stehen die Antworten, daneben Angaben zum Konto: seit wann dabei, zuletzt da, Rang, Verwarnungen, Discord. Verwarnungen, Discord und die letzte Anmeldung sieht nur, wer auch das Recht „Spieler ansehen“ hat.
Gibt es die Teamzentrale nicht, steht die Meldung im Kanal „moderation“, solange der Bot dort auch sonst Neues meldet.

Über die eigene Bewerbung und die von Leuten mit gleichem oder höherem Rang liest und entscheidet nur der Owner. Bekommt jemand mit offener Bewerbung einen Teamrang, ist sie erledigt und wird gelöscht.

- **Als „Wird geprüft“ markieren:** Der Spieler sieht den Stand in seinem Fenster
- **Notiz fürs Team:** sieht der Spieler nicht. Hat sie jemand anderes geändert, während du schreibst, warnt dich die Seite, bevor etwas verloren geht
- **Annehmen oder Ablehnen:** Der Spieler bekommt eine Nachricht ins Postfach, auf Wunsch mit deinem Text. Danach steht die Entscheidung fest
- **Teamrang:** Annehmen allein vergibt keinen Rang. Der Owner kann ihn gleich in der angenommenen Bewerbung vergeben oder wie bisher unter „Team und Rechte“
- **Löschen:** Der Spieler erfährt nichts davon und kann sich gleich wieder bewerben. Von selbst verschwinden Bewerbungen 180 Tage nach der Entscheidung, ohne Entscheidung 180 Tage nach dem Absenden

**Formular:** Bewerbungen an- und abschalten, Text darüber, Mindestalter (0 = keins), Tage bis zur nächsten Bewerbung (höchstens 180), Posten und Fragen. Spieler sehen nur Posten mit dem Haken „gesucht“. Das Alter bestätigen sie mit einem Haken, das Spiel speichert es nicht.
Schon eingegangene Bewerbungen behalten die Fragen, wie sie beim Absenden waren.

## Sicherheit

| Reiter | Inhalt |
|---|---|
| Auffälligkeiten | sehr schnelle oder gleichförmige Alarmierung, Serien, Dauerbetrieb, gleiche Adresse im Verbund, Spendenflüsse |
| Adressen | IP-Adressen mit mehreren Konten oder vielen Fehlversuchen, „Sperren …“ übernimmt die Adresse |
| Anmeldungen | Protokoll mit Suche nach Name oder IP-Adresse, „Sperren …“, „Ältere laden“ |
| Sperrliste | gesperrte Adressen und Netze anlegen und aufheben |

- Auffälligkeiten sind Hinweise. Es passiert nichts von selbst; vor einer Maßnahme die Spielerakte ansehen
- Eine IP-Sperre trifft oft mehrere Menschen (Haushalt, Schule, Mobilfunk). Besser befristen
- Bei IPv6 wechselt die einzelne Adresse ständig, gesperrt wird deshalb das Netz des Anschlusses (`/64`).
  „Sperren …“ schlägt es vor
- Gesperrte Adressen können weder spielen noch sich registrieren, Teammitglieder sind ausgenommen. Die eigene
  Adresse lässt sich nicht sperren
- Abgelaufene Sperren bleiben in der Liste. Erneutes Sperren derselben Adresse ersetzt sie

## System

### Spieleinstellungen

- Links stehen die Gruppen, rechts die Felder der gewählten Gruppe. Das Suchfeld durchsucht alle Gruppen auf einmal
- **Vom Standard abgewichen:** Neben der Gruppe steht, wie viele Werte ihr geändert habt. Am Feld steht der Standard, „zurücksetzen“ trägt ihn wieder ein.
  „Nur vom Standard abweichende“ zeigt alle auf einen Blick
- Gespeichert wird erst mit „Speichern“. Geänderte Felder sind bis dahin gelb markiert
- Unter „Wirtschaft“ sieht das Formular genauso aus

### Wartung ankündigen

1. „System“ → „Wartungsmodus“, bei „Beginn planen“ Datum und Uhrzeit wählen (höchstens 30 Tage voraus),
   „Planen“
2. Spieler sehen „Wartung ab … Uhr“, in der letzten Stunde mit Countdown
3. Zum Zeitpunkt schaltet sich der Wartungsmodus ein. Teammitglieder können weiterspielen und prüfen
4. Danach „Wartung beenden“

„Sofort einschalten“ geht ohne Ankündigung, „Planung aufheben“ nimmt den Termin zurück.

### Warteschlange

Offene, überfällige und fehlerhafte Aufgaben je Art. „Hängende Aufgaben neu starten“ setzt sie sofort wieder
an.

### Backups und Straßendaten

„Backup jetzt erstellen“ legt zusätzlich zum täglichen Backup eines an. „Straßendaten neu importieren“ (Owner,
Bestätigung `STRASSENDATEN`) lädt die OSM-Daten neu. Während der Berechnung sind Spiel und Admin-Bereich nicht
erreichbar, für ganz Deutschland etwa 30 bis 90 Minuten. Der Stand der Aufgabe steht auf der Seite.
Einrichtung und Fehlersuche:
[INSTALL.md](../INSTALL.md#aufträge-aus-dem-admin-bereich).

### Backup wiederherstellen

Nur der Owner. Alles seit dem Backup geht verloren.

1. Spieler vorwarnen (Ankündigung oder Wartung)
2. Beim gewünschten Backup „Wiederherstellen“, zur Bestätigung den Dateinamen eintippen
3. Der Server sichert zuerst den aktuellen Stand, spielt das Backup ein und startet das Spiel neu. Alle müssen
   sich neu anmelden
4. Nach der Anmeldung den Stand prüfen. Ein zuvor eingeschalteter Wartungsmodus richtet sich nach dem Backup

### Hard-Reset

Nur der Owner. Löscht die angehakten Teile des Spielstands endgültig, „Wirklich alles“ hakt alle an. Was
zwangsläufig mit verschwindet, ist fest angehakt, zum Beispiel Einsätze beim Löschen der Gebäude.

1. Teile auswählen, „Auswahl löschen …“, zur Bestätigung LÖSCHEN eintippen
2. Der Server legt ein Backup an, löscht und startet das Spiel neu. Alle melden sich neu an
3. Wurden die Teamkonten gelöscht, ist auch das eigene weg. Ein neues Konto entsteht auf dem Server mit
   `leitstelle-live create-admin`

### Spieleinstellungen

Registrierung, Startguthaben, kostenlose erste Wachen, höchste Spielgeschwindigkeit, Einsatzradius und
-dauer, Hilfsfrist, Grenzen für Verbünde und Großlagen, Kartengrenzen (Bauen und Einsätze) und Schalter für Chat,
Verbundsgebäude, Großlagen, Tickets und Notrufabfrage.

Der Einsatzradius legt fest, wie weit Einsätze von einer Wache entfernt liegen, voreingestellt sind 3000 m. Beim Bauen
sehen Spieler ihn als Kreis auf der Karte. Wasser-, Berg- und Seenotrettung decken das 2,5-Fache ab, mindestens 10 km.

### Organisationen, Abläufe und Verkehr

Alles auf der Seite „System“, die Preise und Prämien dazu unter „Wirtschaft“:

- **Organisationen:** Bundeswehr, Bundespolizei, Zoll, Kampfmittelräumdienst, Abschleppdienst, THW, Wasser-, Berg- und Seenotrettung lassen sich einzeln abschalten. Gebäude und Fahrzeuge
  bleiben den Spielern, es gibt nur keine neuen Einsätze und Käufe. Einsätze, bei denen eine solche Organisation nur hilft, bleiben lösbar
- **Bundeswehr:** Wartezeiten der Amtshilfe, Größe der Sofortbereitschaft und Tempo der Kolonne. Die Ausrückzeiten stehen bei den hauptamtlichen Wachen
- **Kontrollen, Streifen, Übungen:** Dauer, Anzahl, wie oft etwas gefunden wird und wie viele Übungen es am Tag gibt
- **Besondere Abläufe:** Dauer der Streckensperrung, Anteile für Suche und Bombenentschärfung, dazu wie lange genug Streifen an einem flüchtenden Wagen dran sein müssen (0 schaltet
  Verfolgungen ab) und wann der Fahrer von selbst aufgibt
- **Absicherungen und Krankentransporte:** wie viel häufiger beide vorkommen, welcher Anteil der Absicherungen lange dauert, von wann bis wann und ab wie vielen Fahrzeugen des Spielers.
  Die Credits je Fahrzeug und Minute stehen unter „Wirtschaft“
- Eigene Einsatzvorlagen bekommen beides unter „Besonderer Ablauf“. Bei Absicherungen werden Verletzte immer vor Ort versorgt, damit die Fahrzeuge bleiben
- In der Live-Leitstand-Karte steht ein Einsatz während der Verfolgung noch am Startpunkt, er zieht erst um, wenn der Wagen hält
- **Fehlalarme:** Anteile der Einsätze, die harmloser, schlimmer oder gar keine sind
- **Wetter:** wie stark es bremst und wie viel häufiger passende Einsätze kommen. „Wetter für alle“ legt es für ganz Deutschland fest
- **Staus und Sperrungen:** für Autobahnen die Zahl der Staus zugleich in ganz Deutschland, ihre mittlere Länge und Dauer. Das Spiel verteilt sie nach Wochentag und Uhrzeit, im Berufsverkehr sind es am meisten.
  Für Innenstädte Häufigkeit, Dauer, Anteil der Sperrungen und ab welcher Einwohnerzahl ein Ort zählt. Für beide, wie langsam es im Stau wird. Voreingestellt sind Werte nach der ADAC-Staubilanz 2025

Unter „Funktionen“ schaltest du jeden dieser Bereiche ganz ab.

### Fahrzeugmarkt und Bank

Damit niemand über Zweitkonten Geld verschiebt, hat der Fahrzeugmarkt eine Preisspanne, eine Wartezeit für neue Mitglieder und eine Grenze je Woche („System“ → „Fahrzeugmarkt“). Geschenkte Fahrzeuge
lassen sich nur verleihen, und wer einen Kredit hat, kann mit Mitgliedern keine Fahrzeuge handeln (Leihen geht) und nichts in die Verbundskasse einzahlen. Kreditrahmen, Zinsen und Gebühren stehen unter „Wirtschaft“ → „Bank“. Fahrzeuge oder
Gebäude nimmt die Bank nie.

### Feuerwehrtechnisches Zentrum

„System“ → „Feuerwehrtechnisches Zentrum“: höchste Umrüstung in Prozent für Tank, Pumpe, Ladefläche und Tempo, Dauer je zehn Prozent mit kürzester und längster Standzeit sowie Umkreis und Wirkung der
Schlauch- und Atemschutzwerkstatt. Die Preisklasse jedes Bereichs findest du unter „Wirtschaft“ → „Kosten“. Der Preis steigt mit jedem Prozent. Eigene Höchstwerte je Fahrzeugtyp stehen unter „Inhalte“ → „Fahrzeuge“ bei den
Fähigkeiten. Die Umrüstung eines einzelnen Fahrzeugs änderst du beim Gebäude des Spielers unter „Umrüstungen“. Ist es gerade in der Werkstatt, fährt es dann heim.

### Brandwache und Nachschau

„System“ → „Brandwache und Nachschau“ regelt, was nach größeren Bränden passiert: ab welcher Einsatzdauer ein Brand als größer gilt, wie lange eine Brandwache bleibt, wie oft und wann ohne sie eine Nachschau ansteht und wie oft das Feuer dabei wieder aufflammt. Dazu kommen Dauer und Credits. Mit 0 Prozent gibt es keine Nachschau oder kein neues Feuer. Ganz abschalten lässt sich beides unter „System“ → „Funktionen“. Laufende Brandwachen enden dann wie geplant.

### Wartung und Pannen

„System“ → „Wartung und Pannen“ regelt, nach wie vielen Kilometern ein Fahrzeug in die Werkstatt geht und wie lange Wartung, Pannenhilfe und Reparatur dauern. Dazu kommt, wie viel Prozent der Anfahrten mit einer Panne enden und wie viel häufiger das bei überfälliger Wartung ist. 0 Prozent heißt keine Pannen, 0 Minuten Wartung heißt keine Wartung. Ganz abschalten lässt sich beides unter „System“ → „Funktionen“. Was gerade in der Werkstatt steht, wird dann noch fertig. Ein einzelnes Fahrzeug machst du mit „Auf Status 2 setzen“ sofort wieder einsatzbereit.

### Einsatzbereitschaft nach dem Einsatz

„System“ → „Einsatzbereitschaft“ regelt, wie lange Fahrzeuge nach einem Einsatz auf der Wache im Status 6 bleiben: Minuten für Wasser, Schläuche, Atemschutzgeräte und Desinfektion. 0 Minuten lassen einen Schritt weg. Dazu gehören die
Mindestdauer des Einsatzes, unter der nichts anfällt, die Sitzplätze, ab denen ein Fahrzeug Atemschutzgeräte tauscht, und wie viel schneller es mit einer Werkstatt im Umkreis geht. Dieser Umkreis steht beim Feuerwehrtechnischen Zentrum.
Ganz abschalten lässt sich das unter „Funktionen“. Setzt du ein Fahrzeug auf Status 2, ist es sofort fertig.

### Behandlungsplatz

„System“ → „Behandlungsplatz“ regelt Aufbauzeit, Mindestzahl an Patienten außerhalb von Großlagen und wie lange ein übergebener Patient einen Platz belegt. Die Vergütung in Prozent eines Transports und der Grundbetrag
für den Krankentransport nach dem Auflösen stehen unter „Wirtschaft“ → „Einnahmen“, der Schalter unter „Funktionen“. Welches Fahrzeug wie viele Plätze aufbaut, steht unter „Inhalte“ → „Fahrzeuge“ → „Fähigkeiten“.

### Höchsttempo und Ampeln

„System“ → „Einsatztempo“ nennt das Höchsttempo je Fahrzeugklasse, einmal mit und einmal ohne Sonderrechte. Hat ein Fahrzeugtyp unter „Inhalte“ → „Fahrzeuge“ ein eigenes Höchsttempo, gilt dieses. Ohne Sonderrechte
gilt der kleinere der beiden Werte und dazu das Tempolimit der Straße. „Staus und Sperrungen“ regelt, wie viel Prozent der Ampeln rot sind und wie lange Fahrzeuge ohne Blaulicht dort höchstens warten. Mit 0
Prozent halten sie nirgends. Nachts zeigt nur halb so oft eine Ampel Rot, und mehr als ein Fünftel der Fahrzeit wartet niemand.

Der Schalter „Fahrzeuge fahren an, bremsen vor Kurven, Kreuzungen und Ampeln und rollen am Ziel aus“ steuert das Fahrverhalten. Ausgeschaltet fahren sie mit gleichmäßigem Tempo je Straße. Fahrten sind
dann etwas kürzer, dafür springt der Tacho.

Ebenfalls dort steht, in welchem Abstand mehrere Fahrzeuge nacheinander losfahren (Vorgabe 1 Sekunde, 0 = alle zugleich). Das entlastet den Server, wenn eine große Lage endet.

### Klinikbetrieb

Krankenhäuser behandeln ihre Patienten von selbst Schritt für Schritt. „System“ → „Klinikbetrieb“ regelt, wie viele Patienten je Stunde von selbst kommen, welchen Anteil der Plätze sie höchstens belegen, wie
lange jemand höchstens wartet, wie weit verlegt wird und wie viele Tage die Übersicht zurückreicht. Kliniken von Spielern, die lange nicht da waren, bekommen keine neuen Patienten. Die Credits stehen unter „Wirtschaft“ → „Einnahmen“,
der Schalter unter „Funktionen“. Plätze je Bereich änderst du unter „Inhalte“ → „Gebäude“, am Gebäude selbst und an jeder Erweiterung.

**Reha:** Nach schweren Krankheiten und Verletzungen geht ein Teil der Erwachsenen in die Reha, im selben Haus oder mit dem Krankenwagen in ein anderes. Anteil und Dauer stehen ebenfalls unter „Klinikbetrieb“, Anteil 0 schaltet die Anschlussreha ab. Plätze bringt der Bereich „Rehaplätze“, dazu braucht das Haus die Fachabteilung Rehabilitation.

**Klinikgruppen:** Spieler und Verbünde verbinden mehrere Kliniken unter einem eigenen Namen. Wie viele Häuser zählen und was jedes bringt, steht unter „Klinikbetrieb“. Bei 0 Häusern gibt es keine Klinikgruppen, vorhandene ruhen dann. Unpassende Namen änderst du unter „Moderation“ → „Klinikgruppen“.

### Laufbahn des Personals

„System“ → „Laufbahn des Personals“ legt fest, wie lange ein Lebensjahr dauert, wann der Ruhestand kommt und wie viele Einsätze eine Beförderung braucht. Die Namen der Dienstgrade je Organisation
stehen unter „Texte und Symbole“. Wer in den Ruhestand geht, bekommt sofort einen gleich ausgebildeten Nachfolger.

## Server und KI

Nur der Owner. Oben steht der laufende oder letzte Auftrag, „Ausgabe ansehen“ zeigt, was der Server gerade tut. Startet das
Spiel dabei neu, meldet die Seite das und verbindet sich von selbst wieder.

### E-Mail und „Passwort vergessen“

Spieler fordern auf der Anmeldeseite einen Code an und setzen damit selbst ein neues Passwort. Er kommt als Discord-Nachricht, wenn der Bot
verbunden und das Konto seit mindestens sieben Tagen verknüpft ist, und per E-Mail, wenn du den Reiter „E-Mail“ ausfüllst:

Die sieben Tage schützen vor Fremden, die kurz an eine offene Sitzung kommen und dort ihr eigenes Discord verknüpfen. Team-Konten bekommen den
Code über Discord nur mit eingerichtetem zweitem Faktor.

1. Beim Mailanbieter ein Postfach anlegen und die Angaben zum Postausgang (SMTP) heraussuchen
2. Server, Verschlüsselung, Port, Benutzername, Passwort und Absenderadresse eintragen, „Speichern“
3. Unter „Probe“ eine E-Mail an dich selbst schicken. Geht sie nicht, steht dort der Grund. Bei „Gestaltung“ wählst du,
   ob sie normal oder weihnachtlich aussehen soll

Vom 1. bis zum 27. Dezember sehen Bestätigungen von E-Mail-Adressen und Newsletter weihnachtlich aus, danach von selbst wieder normal. In den Einstellungen bei
„E-Mail“ schaltest du das ab oder verlängerst es um bis zu elf Tage nach dem 26. Dezember. Codes für neue Passwörter und Hinweise auf eine
geänderte Adresse bleiben immer sachlich. Den Knopf „Zum Spiel“ gibt es, sobald der Server seine Domain kennt.

Das Passwort des Postfachs wird nie wieder angezeigt. „Abschalten“ löscht es. Ein neues Passwort beendet alle Sitzungen des Kontos, der zweite
Faktor von Teammitgliedern bleibt.

### Anmelden mit Discord und Google

Unter „Server und KI“ → „Anmeldung“ legst du fest, welche Anbieter auf der Anmeldeseite stehen. Ein Anbieter ohne Zugangsdaten erscheint dort nicht.

- **Discord** nutzt deinen Bot. Trage unter „Discord“ das Client-Secret ein, dieselbe Weiterleitung wie beim Verknüpfen genügt
- **Google** braucht eine eigene Domain mit HTTPS und einen kostenlosen OAuth-Client. Die Schritte stehen auf der Seite, auch die Adresse, die du
  bei Google einträgst. Vergiss „App veröffentlichen“ nicht, sonst kommen nur Testpersonen hinein

Solche Konten haben kein Passwort. Wer eins möchte, nimmt „Passwort vergessen?“. Wer sich mit Discord registriert, bekommt für die erste bestätigte
E-Mail-Adresse Credits, einstellbar unter den Einstellungen bei „Start“. Dafür muss der Mailversand eingerichtet sein. Beim Spieler siehst du unter
„Fakten“, ob seine Adresse bestätigt ist und womit er sich anmeldet. Wer schon ein Konto hat, fügt Discord oder Google
in den Einstellungen hinzu, die Verknüpfung mit Discord allein reicht dafür nicht. Ein neues Passwort trennt die Anbieter wieder.

Setzt du mit dem Hard-Reset die Einstellungen zurück, sind auch Google, Bot und Mailserver weg. Bis du sie neu eingerichtet hast, kommen Konten
ohne Passwort nicht hinein.

### KI einrichten

1. Reiter „KI“: Anbieter wählen (Google Gemini, Mistral, Groq, eigene KI auf dem Server oder ein anderer). Darunter steht, was er
   kostet und wo es den Schlüssel gibt
2. Schlüssel eintragen, „Schlüssel prüfen und Modelle laden“
3. Modell wählen, ein passendes ist meist vorgewählt, „Speichern und einschalten“
4. Mit „Bewerten lassen“ einen Text ausprobieren

Der Reiter zeigt auch Verbrauch und letzten Fehler. Die Tagesgrenze steht unter „Wirtschaft“. „KI abschalten“ löscht den
Schlüssel, danach bewerten feste Regeln.

Dieselbe KI schreibt ab und zu neue Funksprüche, solange gespielt wird. Unter „Neue Funksprüche“ siehst du sie nach Anlass sortiert,
löschst unpassende und lässt mit „Jetzt neue schreiben“ sofort welche schreiben. Abschalter, Abstand, Anteil am Funk und Vorrat stehen
unter „System“. Deine festen Texte unter „Texte“ bleiben, wie sie sind, und kommen weiter vor.

Beim Notruf spielt die KI außerdem den Anrufer, wenn ein Spieler eigene Worte eintippt. Sie kennt nur, was der Anrufer wissen kann, und
hält sich an die Lage. Ist sie aus, zu langsam oder ihre Tagesgrenze erreicht, antworten die festen Texte, das Gespräch bricht nie ab. Unter
„Wirtschaft“, „Notrufabfrage“ stehen Abschalter, Antworten je Tag und die Zahl der Fragen je Gespräch. Den Schalter für eigene Worte
überhaupt findest du unter „System“, die Rückfragen („Wie bitte?“) unter „Texte“.

### Discord-Bot

Der Bot läuft im Spiel mit. Er gestaltet deinen Discord-Server mit Rollen, Rechten und Kanälen, nimmt Tickets an, verbindet Spielkonten mit
Discord, begrüßt neue Mitglieder, moderiert und meldet Neuigkeiten.

1. In Discord einen leeren Server anlegen
2. Im [Entwicklerportal](https://discord.com/developers/applications) mit „New Application“ eine Anwendung anlegen
3. Dort unter „Bot“ den „Server Members Intent“ und den „Message Content Intent“ einschalten und mit „Reset Token“ einen Token erzeugen. „Public Bot“ ausschalten, dann
   kann niemand sonst den Bot auf andere Server einladen
4. Reiter „Discord“: Token eintragen, „Prüfen und verbinden“
5. „Bot auf einen Server einladen“ und in Discord bestätigen
6. „Leeren und neu aufbauen“, zur Bestätigung `LÖSCHEN` eintippen. Danach verknüpft jeder aus dem Team sein
   Spielkonto mit Discord, dann gibt ihm der Bot die Rolle seines Teamrangs und damit alle Rechte und Kanäle

**Von einer früheren Version kommend:** den „Server Members Intent“ einschalten, den Bot über den Einladungslink noch einmal einladen
(er braucht mehr Rechte, es bleibt alles erhalten) und „Neu verbinden“. Dann „Leeren und neu aufbauen“ oder „Gestaltung und Rechte anwenden“.

#### Nach einem Angriff wiederherstellen

Wer sich mit „Mit Discord verknüpfen“ verknüpft und zustimmt, den darf der Bot auf einen anderen Server holen. Wie viele das sind, steht unter
„Wiederherstellen“.

1. Auf Discord einen neuen Server anlegen. Steht der alte noch, geht es auch dort
2. Hatte jemand Zugriff auf den Bot, zuerst im Entwicklerportal seinen Token zurücksetzen und den neuen eintragen. Keine neue Anwendung anlegen,
   die Zustimmungen gelten nur für diese
3. Den Bot einladen, unter „Bot und Aufbau“ den neuen Server wählen und „Leeren und neu aufbauen“
4. Unter „Wiederherstellen“ auf „Mitglieder zurückholen“ drücken und den Namen des Servers eingeben

Der Bot holt etwa 50 Mitglieder in der Minute. Nach einem Neustart macht er weiter, wo er war. Jeder bekommt seine Rollen von selbst, eine Begrüßung
schreibt der Bot dabei nicht. Wechselst du währenddessen den Server, hält er an.

Ist Discord gestört, wartet der Lauf und versucht es jede Minute wieder. Fehlt dem Bot das Recht „Einladung erstellen“, hält er an. Zugestimmt haben die
Spieler genau dieser Bot-Anwendung. Trägst du den Token einer anderen ein, bleiben die Zustimmungen gespeichert, holen kann aber nur die bisherige.

| Ergebnis | Bedeutung |
|---|---|
| Waren schon da | auf dem Server schon Mitglied |
| Erlaubnis zurückgezogen | auf Discord unter „Autorisierte Apps“ entfernt |
| Auf dem Server gebannt | erst den Bann aufheben, dann noch einmal starten |
| Schon auf zu vielen Servern | Discord erlaubt nur eine begrenzte Zahl je Konto |

**Wer den Server verlässt,** verliert nach zehn Minuten seine Verknüpfung und damit die Zustimmung. Nach einem Rauswurf oder Bann bleibt beides, ebenso
wenn in der Stunde davor oder danach 15 oder mehr Verknüpfte gegangen sind oder jemand 500 hinausgeworfen hat. Ab einem Drittel dieser Zahl wartet der Bot eine volle Stunde, bevor er entscheidet. War der Bot währenddessen weg, holt er
diese Prüfung nach. Ändern und abschalten lässt sich das unter „System“ → „Discord“. Ist die Verknüpfung Pflicht, muss
sich jemand, der gegangen ist, vor dem Weiterspielen neu verknüpfen.

**Leeren und neu aufbauen** löscht zuerst alle Kanäle samt Nachrichten und alle Rollen, auch die von anderen angelegten, und baut den
Server danach neu auf. Offene Tickets gehen ohne Verlauf verloren, Einladungslinks gelten nicht mehr, Mitglieder bleiben. Rückgängig
machen lässt es sich nicht. Rollen anderer Bots kann nur Discord löschen, sie bleiben. Könnte der Bot etwas nicht löschen, löscht er
gar nichts und nennt den Grund:

| Meldung | Lösung in Discord |
|---|---|
| Rollen stehen über der des Bots | Servereinstellungen, „Rollen“: Rolle des Bots ganz nach oben ziehen |
| Der Bot kommt an Kanäle nicht heran | der Rolle des Bots vorübergehend „Administrator“ geben |
| Der Bot hat Rechte aus Rollen, die er löscht | den Bot über den Einladungslink noch einmal einladen |
| Community-Server | Servereinstellungen, „Community“: Funktion abschalten |

Danach darf jeder die offenen Kanäle sehen und dort schreiben, auch wenn das vorher eine eigene Rolle regelte.

**Gestaltung und Rechte anwenden** löscht nichts. Der Bot benennt, färbt und ordnet seine Rollen und Kanäle wie eingestellt, setzt alle
Rechte neu und passt den Server an. Rechte, die jemand an diesen Rollen und Kanälen von Hand geändert hat, gelten danach nicht mehr. Kanäle und
Rollen, die nicht vom Bot stammen, rührt er nicht an.

**Nur ergänzen** legt an, was fehlt, und erneuert die Nachrichten des Bots. Auch Umbenanntes bleibt. Setzt du bei einem Bereich „(team)“ oder
„(lesen)“ dazu, zieht es die Rechte nach. Gibt es schon eine Rolle mit dem Namen eines Teamrangs, legt der Bot trotzdem eine eigene an, denn sie
sieht die Kanäle des Teams. Aus den Einstellungen entfernte Kanäle und Rollen löschst du in Discord selbst.

| Seite im Reiter | Was du dort einstellst |
|---|---|
| Überblick | Mitglieder, Verzögerung, Nachricht als Bot schreiben, Eingriffe der Moderation, verknüpfte Konten |
| Kanäle und Texte | Bereiche und Kanäle, Muster für deren Namen, Themen und Zahl der Tickets, alle Texte |
| Rollen und Rechte | Namen und Farben der Rollen, Rollen zur Wahl, Rechte für alle Mitglieder und für die Teamränge: Leitung und Admins, Moderatoren, übrige Ränge mit Ticketrecht, dazu Rollen für einzelne Rechte |
| Aussehen | Name, Beschreibung, Servereigenschaften, Bild, Banner und Schutz des Servers, Emojis und Sticker des Spiels hochladen und ihr Stand, Name und Profil des Bots, Farbe und Titelbilder der Nachrichten |
| Verknüpfen und Begrüßen | Verknüpfung und ob sie Pflicht ist, Tickets aus dem Spiel, Begrüßung im Kanal und per Direktnachricht |
| Leben und Spiele | eigene Sprachkanäle, Stufen und ihre Rollen, Tagesquiz, Blitzalarm, Wochenbeste, Adresse des Spiels und Zahlen ganz oben in der Kanalliste, Vorschläge, Umfragen, Kanal mit allen Creator-Codes, Kanal mit allen Links zum Spiel und eigenen Links dazu |
| Gewinnspiele | Gewinnspiel mit Credits oder Booster starten und absagen, frühere mit ihren Gewinnern |
| Wochencode | Wochentag, Uhrzeit, Credits und Benachrichtigung für den wöchentlichen Code, sofort einen neuen stellen, die letzten Codes und wie oft sie eingelöst wurden |
| TikTok | Account, Kanal, Benachrichtigung und Text für neue Videos, Stand der letzten Abfrage, Video von Hand melden |
| Instagram | Account mit Zugangsschlüssel verbinden, Kanal, Benachrichtigung und Text für neue Beiträge, Stand der letzten Abfrage, Beitrag von Hand melden |
| Moderation | Grenzen für Spam, Links, Wörter, Folgen bei mehreren Verstößen |

Manches erlaubt Discord erst unter Bedingungen. Der Ablauf nennt dann den Grund: Das Bild hinter der Einladung braucht Boost-Stufe 1, das Banner
Stufe 2. Nimmt Discord die Beschreibung nicht an, schalte die Community-Funktion ein. Die Rechte „Administrator“, „Rollen verwalten“ und „Kanäle verwalten“ gibt
der Bot von sich aus niemandem außer sich selbst.

**Rollen für einzelne Rechte:** Im Abschnitt „RECHTE“ der Rollenliste hat jedes Recht eine eigene Rolle, von „Alle Rechte“ über „Bannen“, „Kicken“ und
„Muten“ bis „Soundboard nutzen“. Der Bot legt sie an, sobald „Je Recht eine eigene Rolle anlegen“ unter „Rollen und Rechte“ an ist (Vorgabe).

- Vergeben: in Discord das Mitglied anklicken und die Rolle hinzufügen. Der Bot gibt sie niemandem von selbst und nimmt sie auch niemandem weg, auch nicht, wenn jemand das Team verlässt
- Sie stehen unter den Teamrängen und über den Spielern. „Bannen“, „Kicken“ und „Muten“ wirken deshalb gegen Spieler, nicht gegen das Team
- „Alle Rechte“ ist der volle Administrator. Mit „Rollen verwalten“ kann jemand alle Rollen vergeben, die darunter stehen, auch „Bannen“
- Mit „Kanäle verwalten“ gilt jemand für den Bot als Teil des Teams: Die automatische Moderation greift nicht mehr, und sichtbare Tickets lassen sich übernehmen und schließen. Auch „Nachrichten löschen“ nimmt von der automatischen Moderation aus
- Was ohnehin alle dürfen, zum Beispiel Nachrichten schreiben, hat keine eigene Rolle
- Name und Farbe kannst du in Discord ändern. Gelöschte Rollen bleiben weg. „Gestaltung und Rechte anwenden“ stellt beides wieder her
- Ein vollständiger Neuaufbau löscht alle Rollen und legt sie neu an, danach vergibst du diese noch einmal

**Emojis, Sticker und Serverprofil:** Der Bot bringt 500 Emojis (250 davon bewegt) und 59 Sticker mit und lädt sie selbst hoch, das Wichtigste zuerst. Er
beginnt wenige Minuten nach dem Start und sieht danach jede Stunde nach, ob etwas fehlt. Den Stand siehst du unter „Aussehen“.

- Eigene Emojis und Sticker des Servers bleiben unberührt. Gibt es schon ein Emoji mit demselben Namen, lässt der Bot seins weg
- Sind alle Plätze belegt, wartet der Rest, bis welche frei werden
- Löschst du eins auf Discord, kommt es nicht von selbst zurück. „Jetzt hochladen“ holt alle zurück
- Schaltest du Emojis oder Sticker ab, lädt der Bot keine mehr hoch. Vorhandene löschst du bei Bedarf in Discord
- „Alle Emojis“ zeigt jedes mit Bild und Namen, getrennt nach fest und bewegt, und ob es auf dem Server ist, noch fehlt oder dort gelöscht wurde. Du kannst suchen und filtern
- Mehr als 250 feste und 250 bewegte Emojis lässt Discord auch bei Boost-Level 3 nicht zu. Habt ihr eigene, bleiben entsprechend viele vom Bot draußen
- In den Nachrichten des Bots stehen diese Emojis statt der normalen: in Überschriften, Texten, Knöpfen und Auswahllisten. „statt 🎫“ in der Übersicht zeigt, welches normale Emoji eines ersetzt. Fehlt eins auf dem Server, bleibt das normale stehen. Abschalten lässt sich das mit „In den Nachrichten des Bots stehen diese Emojis statt der normalen“
- Ältere feste Nachrichten wie Regeln, Willkommen und Ticket-Auswahl stellt der Bot nach dem Hochladen selbst um. Schreibst du in den Texten unter „Texte“ normale Emojis, tauscht er auch die. Das gilt ebenso für Texte, die er aus dem Spiel nach Discord überträgt
- Normal bleiben Namen von Kanälen und Rollen, die Zeile mit dem Absender über einer Nachricht, Fußzeilen, Eingabefenster, Emojis mitten in der Beschriftung eines Knopfs und die Daumen unter Vorschlägen
- Ist die Beschreibung des Servers, das Banner oder das Bild hinter der Einladung noch leer, füllt der Bot sie. Vorhandenes ersetzt er nur mit „Gestaltung und Rechte anwenden“
- Die fünf Servereigenschaften versucht er ebenfalls einzutragen. Discord beschreibt dafür keinen Weg für Bots. Klappt es nicht, steht das dort, und du kopierst die fertigen Texte mit einem Klick und fügst sie in den Servereinstellungen unter „Serverprofil“ ein

**Rolle des Bots:** Ist der Bot auf dem Server „Administrator“, legt er „Leitstellen-Bot“ mit diesem Recht an und gibt sie sich. Fehlt ihm das
Recht, steht es unter „Bot und Aufbau“, dann lädst du ihn über den Knopf dort einmal neu ein. Discord erlaubt einem Bot keine Rolle über seiner
höchsten: Zieh die Rolle, die er beim Einladen bekommen hat, in den Servereinstellungen nach ganz oben, seine eigene folgt direkt darunter.

| Was | Wie es funktioniert |
|---|---|
| Ticket öffnen | Knopf in „ticket-eröffnen“, Formular, danach ein eigener Kanal für Mitglied und Team |
| Übernehmen, Schließen | Knöpfe im Ticket. Schließen darf auch, wer es eröffnet hat |
| Verlauf | Beim Schließen als Textdatei in „ticket-protokoll“, danach verschwindet der Kanal. Bilder werden nur mit Dateinamen genannt |
| Konto verknüpfen | Der Spieler drückt im Spiel auf „Mit Discord verknüpfen“ und bestätigt auf der Seite von Discord, sobald unter „Bot und Aufbau“ das Client-Secret hinterlegt ist. Oder er holt sich in den Einstellungen des Spiels einen Code (30 Minuten gültig) und gibt ihn auf Discord ein. Lehnt der Bot ab, nennt er den Grund: abgelaufen, schon verknüpft oder ein anderer Code (Wochencode, Stream Deck, Creator). Derselbe Grund steht ohne den Code im Protokoll des Servers. Danach trägt er die Rolle seines Rangs, im Team auch die seines Teamrangs. Aufstiege kommen nach höchstens einer Minute an. Ist die Verknüpfung Pflicht (Vorgabe), kommt niemand ohne sie ins Spiel. Der Admin-Bereich bleibt offen, und ohne verbundenen Bot ruht die Pflicht. Für das Verknüpfen gibt es einmalig 15.000 Credits, je Spielkonto und je Discord-Konto nur einmal. Den Betrag änderst du unter „Einstellungen“ im Bereich „Start“, mit 0 schaltest du die Belohnung ab |
| Ticket aus dem Spiel | bekommt einen Kanal „spiel-0001“ für das Team, den verknüpften Spieler und alle verknüpften Spieler, die im Spiel zum Ticket hinzugefügt wurden. Nachrichten erscheinen auf beiden Seiten, interne Notizen nur im Admin-Bereich, Bilder gehen in beide Richtungen. „Rückfrage“ und „Mit Antwort erledigen“ öffnen ein Formular, das Menü setzt die Dringlichkeit. „Erledigt“ schließt es überall |
| Übersicht | Der Kanal „ticket-übersicht“, nur für das Team, zeigt alle offenen Tickets aus dem Spiel nach Dringlichkeit. Der Bot legt ihn selbst an und hält ihn jede Minute aktuell |
| Teamzentrale | Fünf Textkanäle und vier Sprachkanäle nur für das Team, jeder Teamrang hat Zugang. „team-übersicht“ zeigt Spieler online, offene Tickets, Arbeit in der Moderation, neue Bewerbungen, Aufgaben und wer fehlt. In „aufgaben“ und „abwesenheiten“ trägt sich das Team über Knöpfe ein, „team-ankündigungen“ erwähnt alle Teamränge, „bewerbungen“ meldet neue ohne Namen. An Aufgaben mit Termin erinnert der Bot am Tag selbst ab 9 Uhr. Löschst du die Nachricht einer Aufgabe, ist auch die Aufgabe weg. Zum Sprechen gibt es „Team-Funk 1“, „Team-Funk 2“, „Teambesprechung“ und „Gespräch mit Spielern“. Spieler sehen die Kanäle nicht. In „Gespräch mit Spielern“ holst du jemanden, der gerade in einem anderen Sprachkanal ist, per Rechtsklick und „Verschieben nach“. Dafür braucht deine Rolle das Recht „In andere Sprachkanäle verschieben“. Gespräche in diesen Kanälen bringen keine Punkte für Stufen |
| Rollen für Ränge | legt der Bot selbst an und hält Name, Farbe und Reihenfolge aktuell. Die der Spieler haben keine Rechte. Über die der Teamränge laufen alle Rechte und Kanäle des Teams, siehe „Zugang des Teams“ |
| Zugang des Teams | Alle Teamränge sehen die Teamzentrale und jeden Bereich mit „(team)“. Tickets sehen die Leitung, die Moderatoren ohne Test-Moderator und jeder Rang, der unter „Team und Rechte“ Tickets lesen darf. Den Bereich „Protokolle“ sehen dieselben Ränge und dazu die Test-Moderatoren. In „ticket-protokoll“ liegt auch der Verlauf geschlossener Discord-Tickets, den lesen sie damit mit. In Kanäle, die du dort selbst anlegst, kommen alle Moderatoren samt Test-Moderatoren. Fehlt einem Rang der Zugang zu einem dieser Kanäle, trägt der Bot ihn nach. Sperrst du einen Rang in Discord ausdrücklich, bleibt das so. Voraussetzung ist immer das verknüpfte Spielkonto: Ohne Verknüpfung kennt der Bot den Rang nicht |
| Rollen für alle | „Nicht verknüpft“ und die Überschriften trägt jeder, auch wer schon vor dem Bot da war. Mit der Verknüpfung wird daraus „Verknüpft“. Die Überschrift des Teams kommt mit dem Teamrang und geht mit ihm |
| Eigene Sprachkanäle | Wer „Kanal öffnen“ betritt, landet im eigenen Kanal. Knöpfe im Chat des Kanals: umbenennen, Plätze, schließen, übernehmen. Ist er leer, verschwindet er |
| Stufen | Punkte für Nachrichten (mit Pause dazwischen) und Minuten im Gespräch, nicht für das Team unter sich, nicht allein und nicht stumm. Jede Stufe bringt verknüpften Spielern einmal Credits, manche eine Rolle |
| Tagesquiz, Blitzalarm | Beim Quiz zählt die erste Antwort, aufgelöst wird nach 23 Stunden, eine Stunde vor der nächsten Frage. Den Blitzalarm bekommt, wer zuerst drückt. Mit eingerichteter KI schreibt sie die Quizfrage, eine zweite Anfrage prüft die Antwort, und was schon gefragt wurde, kommt nicht wieder. Antwortet sie nicht, kommt die Frage aus der Liste |
| Bereiche der Verbünde | Jeder Verbund mit verknüpften Mitgliedern bekommt eine Rolle und acht Kanäle, die nur er sieht: Regeln, Mitteilungen, Chat, Daten, Einsätze, Bewerbungen und einen Sprachkanal, dazu die Kategorie. Der Bot hält alles aktuell und legt von Hand gelöschte Kanäle neu an. Der Chat läuft in beide Richtungen, es gelten Wortliste, Stummschaltung und Sperren des Spiels. Ohne verknüpftes Mitglied verschwindet der Bereich nach sieben Tagen, mit dem Verbund sofort. Dazu trägt jeder die Rolle seines Verbandsrangs (🔰), gleichnamige Ränge verschiedener Verbünde teilen sich eine |
| Gewinnspiele | Mitmachen können nur verknüpfte Spieler. Zum Ende zieht der Bot die Gewinner und schreibt Credits und Booster gut |
| Wochencode | Jede Woche stellt der Bot einen neuen Code in den Kanal „wochencode“. Im Spiel bringt er jedem Spieler einmal Credits und gilt, bis der nächste auf Discord steht. War der Bot zur geplanten Zeit nicht da, holt er es nach. Einlösen können ihn nur Spieler mit verknüpftem Konto, das lässt sich abschalten. Der Bot passt dann auch die Nachricht zum laufenden Code an. Im Spiel weist ein Streifen oben darauf hin, ohne den Code zu verraten |
| Rollen | Knöpfe in „rollen“. Eine Rolle, der du in Discord Rechte gibst, kann sich niemand mehr selbst nehmen |
| Neuigkeiten, Versionen | erscheinen nach höchstens einer Minute, nur solche ab dem Einschalten. Benachrichtigt wird, wer die Rolle dafür gewählt hat |
| Events, Großschadenslagen | Beginn und Ende stehen in „events“ und „großschadenslagen“, bei einer Lage mit Dauer, Beteiligten und Credits |
| Neue Registrierungen | Name, Zeitpunkt und Zahl der Spieler erscheinen sofort in „registrierungen“. Den Kanal sehen nur Teamränge, die auch Tickets sehen. Teamkonten, die der Admin-Bereich anlegt, zählen nicht. Abschalten: „Kanäle und Texte“ |
| Neue TikToks | Der Bot liest alle paar Minuten die öffentliche Profil-Einbettung von TikTok, ohne Zugang und Schlüssel. Gemeldet wird, was nach dem Einschalten entsteht, jedes Video einmal. Kommen mehrere zugleich, benachrichtigt nur das neueste. Private Accounts gehen nicht. Gibt TikTok keine Liste heraus, steht der Grund unter „TikTok“, der Bot versucht es in größeren Abständen weiter, und du meldest ein Video dort mit seinem Link |
| Neue Instagram-Beiträge | Der Bot fragt alle paar Minuten bei Instagram nach, dafür verbindest du deinen Account einmal mit einem Zugangsschlüssel, siehe [Instagram verbinden](#instagram-verbinden). Gemeldet werden Beiträge und Reels, die nach dem Einschalten entstehen, jeder einmal, mit Bild und Knopf zum Beitrag. Storys gehören nicht dazu. Kommen mehrere zugleich, benachrichtigt nur der neueste. Klappt etwas nicht, steht der Grund unter „Instagram“ |
| Verbandswerbung | Wer im Verbund die Kasse verwaltet, bucht im Spiel unter „Verbund“, „Werbung“. Der Text erscheint viermal täglich in „verbandswerbung“, höchstens drei Tage. Beenden und neu buchen bringt keine zusätzlichen Nachrichten am selben Tag. Links und Erwähnungen lehnt das Spiel ab, die Wortliste gilt. Darunter steht ein Knopf zur Beitrittsseite des Verbunds. Er braucht die Domain des Servers oder die Adresse unter „Aussehen“, frühere Werbung bekommt ihn nachträglich |
| Automatische Moderation | löscht die Nachricht, nennt kurz den Grund und schreibt ins Team-Protokoll. Nach drei Verstößen in 24 Stunden folgen 30 Minuten Pause |

| Befehl | Für wen |
|---|---|
| `/verknuepfen`, `/profil`, `/auszeichnungen`, `/rangliste`, `/status` | alle |
| `/ticket-hinzufuegen`, `/ticket-entfernen`, `/ticket-schliessen` | Team |
| `/beitrag-fertig` | wer Mitglieder in eine Pause schicken darf: fragt im Forumsbeitrag den Verfasser, ob er geschlossen werden kann |
| `/verwarnen`, `/verwarnungen`, `/stumm` | wer Mitglieder in eine Pause schicken darf |
| `/aufraeumen` | wer Nachrichten verwalten darf: löscht die letzten Nachrichten im Kanal |

Löschst du den Kanal eines Tickets aus dem Spiel von Hand, läuft es im Spiel weiter. Erst eine neue Nachricht öffnet wieder einen Kanal.
Emojis sind in allen Namen erlaubt. „# Titel“ in der ersten Zeile eines Textes wird zur Überschrift. „Bot abschalten“ löscht den Token.

#### Instagram verbinden

Instagram gibt Beiträge nur mit einem Zugangsschlüssel des eigenen Accounts heraus. Das richtest du einmal ein:

1. Stelle deinen Instagram-Account in der App auf ein professionelles Konto um, „Creator“ oder „Business“. Das kostet nichts
2. Öffne [developers.facebook.com/apps](https://developers.facebook.com/apps/), melde dich an und lege eine App an. Setze dabei den Haken
   nur beim Anwendungsfall „Messaging und Content auf Instagram verwalten“. Hast du schon eine App, füge ihn unter „Anwendungsfälle“ mit „Anwendungsfälle hinzufügen“ dazu. „Facebook Login“ allein
   genügt nicht
3. Klicke bei diesem Anwendungsfall auf „Anpassen“ und öffne links „API setup with Unified login“. Ältere Apps haben dort stattdessen
   „API setup with Instagram login“, beides geht
4. Trag den Account unter „App-Rollen“ als Instagram-Tester ein, nimm die Einladung in Instagram an und erzeuge dann den Schlüssel:
   - **Unified login:** „Neue Konfiguration erstellen“, dann „Mit Vorlage erstellen“. Der Schlüssel läuft damit nie ab. Darunter
     „Zugriffstokens generieren“ öffnen, dein Instagram-Konto hinzufügen und den Schlüssel erzeugen. Die Konfigurations-ID ist nicht der Schlüssel
   - **Instagram login:** unter „Generate access tokens“ deinen Account hinzufügen, die Anfrage in Instagram bestätigen und auf „Generate token“
     klicken. Die Berechtigung `instagram_business_basic` genügt.

   Eine Prüfung durch Meta ist für den eigenen Account nicht nötig, die App darf unveröffentlicht bleiben
5. Füge den Schlüssel unter „Server und KI“ → „Discord“ → „Instagram“ ein und klicke auf „Prüfen und verbinden“
6. Schalte die Meldungen darunter ein und speichere. Den Kanal legt der Bot an, die Rolle für die Benachrichtigung „Bot und Aufbau“ mit
   „Nur ergänzen“

Ein Schlüssel aus „Instagram login“ gilt 60 Tage, der Server verlängert ihn vorher von selbst. Einer aus „Unified login“ mit dem Ablaufdatum
„Nie“ läuft nicht ab. Gilt ein Schlüssel nicht mehr, etwa weil du in Instagram den Zugriff entzogen hast,
steht das auf der Seite, und du holst einen neuen. Gib den Schlüssel niemandem, auch nicht im Chat oder in einem Ticket.

### Auslastung

Prozessor, Arbeitsspeicher, Speicher des Spiels, Festplatte und Datenbank jetzt und im Verlauf bis 90 Tage. Dazu der Speicher je Dienst, die
größten Tabellen und eine Empfehlung, wie du den Speicher aufteilst. „Speicher des Spiels aufräumen“ geht im laufenden Betrieb. Mehr Speicher
gibst du den Diensten unter „Speicher und Straßendaten“, dafür startet das Spiel neu.

### Updates

„Nach Updates suchen“, Änderungen lesen, „Version … installieren“. Vorher entsteht ein Backup, eine Version, die nicht
startet, wird zurückgenommen. Danach „Seite neu laden“.

„Update planen“ legt Tag und Uhrzeit fest, höchstens 60 Tage voraus. Zum Termin installiert der Server die Version, die dann die neueste ist, gibt es keine neue, passiert nichts. Bis dahin installiert er auch nachts
nichts von selbst. Die Spieler sehen vorher einen Hinweis mit der Uhrzeit, wie lange vorher steht unter „System“ → „Updates“. „Absagen“ nimmt den Termin zurück. Alles steht im Audit-Log.

Startet eine neue Version zum ersten Mal, beendet der Server einmal alle offenen Einsätze, außer Großlagen der Verbünde und globalen Lagen. Bezahlt wird die geleistete Arbeit, auf Wunsch mit einer Mindestvergütung, sobald ein Fahrzeug alarmiert ist.
Kontrollstellen zählen nach der gestandenen Zeit. Der Lauf steht unter „Massenaktionen“ → „Läufe“. Abschalten unter „System“ → „Updates“.

### Domain und HTTPS

1. Beim Anbieter der Domain einen A-Eintrag auf die IP-Adresse des Servers setzen und warten, bis er gilt
2. Domain, E-Mail-Adresse und Port 80 eintragen, „Adresse ändern“, zur Bestätigung `ADRESSE` eintippen
3. Das Spiel unter der neuen Adresse öffnen und neu anmelden

Läuft auf dem Server schon ein anderer Webserver, bleibt der eigene Port (zum Beispiel 8090), und dieser Webserver übernimmt
HTTPS. Mit unveränderten Angaben repariert der Knopf die Einrichtung. Führt die neue Adresse nicht zum Spiel, hilft der
Befehl in [INSTALL.md](../INSTALL.md#aufträge-aus-dem-admin-bereich).

### Google

„Server und KI“ → „Google“ zeigt, wie das Spiel in der Suche erscheint. Titel und Beschreibung stehen im Suchergebnis und in der Vorschau, wenn jemand den Link teilt. Der Text darunter steht auf der Startseite unter
der Anmeldung. Rechts steht, wie du das Spiel in der Google Search Console anmeldest. Den HTML-Tag von Google kopierst du ganz in das Feld, das Spiel sucht sich den Code heraus. Schaltest du „Suchmaschinen dürfen das Spiel
aufnehmen“ aus, nehmen Suchmaschinen es nach und nach wieder heraus.

### Speicher und Straßendaten

Starten Spiel oder Routing mit den neuen Speicherwerten nicht, stellt der Server die alten wieder her. Außerhalb eines neu gewählten
Gebiets fahren keine Fahrzeuge mehr.

### Neues Teamkonto

Auf der Seite „Team und Rechte“ mit Name, E-Mail-Adresse und Rolle. Das Passwort erscheint nur einmal, gib es weiter. Beim
ersten Besuch von `/admin` richtet das Mitglied den zweiten Faktor ein.

## Ränge der Spieler

Mitgeliefert sind 50 Ränge, möglich sind 100. Der Haken „Discord-Rolle“ legt fest, welche davon auf Discord eine eigene Rolle haben, höchstens 60. Wer einen Rang ohne Haken hat, trägt die Rolle des
nächstniedrigeren mit Haken.

Seite „Ränge“. Jeder Credit aus Einsätzen und Transporten ist ein Punkt, die Abgabe an den Verbund mindert ihn nicht. Prämien, Startkapital,
Event-Belohnungen und Buchungen des Teams zählen nicht, Ausgaben ziehen nichts ab.

- Ändern: Symbol (am besten ein Emoji), Name, Farbe, Schwelle, Prämie und Discord-Rolle. Der erste beginnt bei 0 Punkten
- Höhere Schwellen können Spieler zurückstufen. Eine Prämie gibt es für dieselben Punkte nie zweimal. Hebst du
  eine Schwelle an, bekommt sie bei der neuen auch, wer die alte schon erreicht hatte
- Streichst du einen Rang, gelten Ankündigungen und laufende Nachrichten dafür für den nächstniedrigeren
- „Vorgaben wiederherstellen“ setzt die Liste zurück, die Punkte der Spieler bleiben
- Einen einzelnen Spieler befördern: Spielerakte, „Rang“, mit Begründung (Recht „Rangpunkte und Social-Media-Status ändern“). Prämien gibt es dafür nicht
- Ein Hard-Reset der Credits setzt auch die Punkte auf 0, einer der Einstellungen die Rangliste

## Bekannte Grenzen

- Neue Meldungen und Tickets werden nicht live gemeldet; die Seiten fragen alle 15 bzw. 20 Sekunden nach
- Bestehende Live-Verbindungen einer gesperrten IP-Adresse bleiben bis zum nächsten Verbindungsaufbau
- Nach einer Wiederherstellung fehlt der Audit-Eintrag dazu, weil auch das Audit-Log zurückspringt
- Anmeldungen zeigen IP-Adresse und Browser, keinen Ort

## Audit-Log

Jede Änderung im Admin-Bereich: Zeit, Teammitglied, Aktion, Ziel, Begründung, vorher und nachher, IP-Adresse.
Suche über Name, Aktion, Ziel oder Begründung und Auswahl nach Bereich, 50 Einträge je Abruf. Viele Änderungen auf einmal sind gekürzt, ein Klick zeigt alle.
Betrifft ein Eintrag einen Spieler, Verbund oder ein Ticket, führt der Name dorthin. Einträge lassen sich nicht bearbeiten
und werden nicht automatisch gelöscht. Nicht protokolliert: Ansehen, Anmeldungen (siehe unten), Eingriffe
über die Kommandozeile.

Der Owner kann das Log leeren: alle Einträge oder nur die, die älter als 30 Tage, 90 Tage oder ein Jahr sind. Zur Sicherheit gibt er „LEEREN“ ein.
Das gilt für das ganze Team und ist endgültig, die Einträge fehlen danach auch in den Akten der Spieler und in den Statistiken zum Team. Im Log steht
danach, wer es wann geleert hat und wie viele Einträge es waren. Diese Zeile bleibt auch beim nächsten Leeren stehen. Versuche des nächtlichen Updates aus den letzten 30 Tagen bleiben, damit das Spiel
eine Version, die nicht startet, nicht endlos neu versucht.

## Datenschutz

### Spielzeit

- Gespeichert: je Spieler und Tag, wie viele Minuten er verbunden war. Uhrzeiten, Orte und Inhalte nicht
- Nötig für die Statistiken über Spielzeit und wiederkehrende Spieler. Mit dem Konto verschwinden die Einträge. In der Datenschutzerklärung des Spiels steht es schon
- Die CSV-Datei der Spielerliste enthält keine E-Mail-Adressen

### Echte Stimmen

- Nur mit eingerichtetem ElevenLabs. Dorthin geht der Text des Anrufers oder der Besatzung, auch Einsatzadresse, Funkrufname und Antworten der KI. Name, E-Mail und IP-Adresse des Spielers nicht
- Die Aufnahmen liegen in der Datenbank, ohne Bezug zum Spieler, und verschwinden, wenn sie 60 Tage niemand gehört hat

### Anmeldeprotokoll

- Erfasst: Registrierung, Anmeldung, neues Passwort per Code, fehlgeschlagene Anmeldung (bei unbekanntem Namen ohne Konto),
  Bestätigung des zweiten Faktors, jeweils mit IP-Adresse, Browserkennung und Zeit
- Löschung nach 90 Tagen
- Sichtbar mit Recht „Spieler ansehen“ (letzte 30 Einträge), dazu Konten mit gleicher IP-Adresse als Hinweis
  auf Mehrfachkonten; mit dem Recht „Sicherheit ansehen“ außerdem unter „Sicherheit“. Gleiche IP allein ist kein
  Beweis (Haushalt, Mobilfunk)

### Einsätze und Buchungen

- Beendete Einsätze und Buchungen löscht der Server jede Nacht, wenn sie älter sind als die Frist unter „System“, „Aufräumen“ (Standard: 12 Monate)
- Es bleiben Summen für Laufbahn, Auszeichnungen und Verbünde, dazu Kaufbuchungen, solange es das Gekaufte gibt. Danach richten sich Verkaufspreis
  und Erstattung

### Discord

- Verknüpfung: Kennung und Name bei Discord zum Spielkonto, mit Zustimmung auch ein Schlüssel zum Zurückholen. Gelöscht, sobald der Spieler sie löst,
  den Server verlässt oder das Konto gelöscht wird. Den Schlüssel löscht auch, wer nur die Erlaubnis zurückzieht
- Moderation: Name und Kennung bei Discord, Art, Grund und wer eingegriffen hat, gelöscht nach 180 Tagen oder einzeln im „Überblick“.
  Der Wortlaut gelöschter Nachrichten steht nur in Discord, im Team-Kanal „moderation“
- Registrierungen: Name und Zeitpunkt stehen im Team-Kanal „registrierungen“, E-Mail- und IP-Adressen nie. Löschst du ein Konto, bleibt die
  Nachricht auf Discord stehen, bis das Team sie dort löscht
- Teamzentrale: Name und Kennung von Teammitgliedern zu Aufgaben und Abwesenheiten, dazu der freiwillige Grund. Erledigte Aufgaben löscht der Bot
  nach 90 Tagen aus der Datenbank, Abwesenheiten, sobald sie vorbei sind. Die Nachrichten zu erledigten Aufgaben bleiben auf Discord stehen
- Stufen: Kennung, Name, Punkte, Zahl der Nachrichten und Minuten im Gespräch je Mitglied, keine Inhalte. Quiz und Gewinnspiele: wer
  mitgemacht hat
- Bereiche der Verbünde: Namen, Ränge, Buchungen der Kasse, Bewerbungen und der Verbandschat, auch von Mitgliedern ohne Verknüpfung. Geflüstertes
  nie. Gelöscht, sobald der Bereich verschwindet oder du die Bereiche abschaltest
- Tickets aus dem Spiel erscheinen mit Name und Nachrichten auf Discord, solange „Tickets aus dem Spiel auch auf Discord führen“ an ist.
  Schaltest du es ab oder löschst das Konto, entfernt der Bot die Kanäle, sobald er verbunden ist

### Grafiken der Spieler

- Gespeichert: hochgeladene Bilder ohne Aufnahmeort und andere Zusatzangaben, dazu Packs und Meldungen
- Wer angemeldet ist und die Adresse eines Bildes kennt, kann es abrufen
- Mit dem Konto verschwinden Bilder und Packs, auch aus der Galerie

### KI

- An den Anbieter gehen die Beschreibung einer Werbeaktion und beim Notruf das Gespräch samt erfundener Lage und Einsatzadresse
- Namen, E-Mail- und IP-Adressen der Spieler gehen nicht hinaus. Was jemand selbst eintippt, geht mit

### TikTok

- Der Server ruft die öffentliche Seite des eingestellten Accounts ab. Daten von Spielern gehen dabei nicht hinaus
- Gespeichert werden nur die Kennungen gemeldeter Videos

### Instagram

- Der Server ruft Name und Beiträge des verbundenen Accounts ab. Daten von Spielern gehen dabei nicht hinaus
- Gespeichert werden der Zugangsschlüssel, Name und Nummer des Accounts und die Kennungen gemeldeter Beiträge. „Trennen“ löscht den Schlüssel

### Bewerbungen für das Team

- Gespeichert: Posten, Fragen mit Antworten, Stand, Notiz des Teams, Nachricht an den Spieler und wer entschieden hat
- Lesen kann sie nur, wer das Recht „Bewerbungen lesen“ hat. Auf Discord und im Audit-Log stehen keine Antworten. Das Audit-Log hält fest, wer wann bearbeitet und entschieden hat, ohne Posten und Notiz
- Löschung 180 Tage nach der Entscheidung, ohne Entscheidung 180 Tage nach dem Absenden, beim Zurückziehen sofort, sonst mit dem Konto

### Discord-Tickets

- Erfasst: Name und Kennung bei Discord, Thema, Betreff, Zeiten, wer es übernommen und geschlossen hat
- Löschung 90 Tage nach dem Schließen. Der Verlauf liegt nur in Discord, in „ticket-protokoll“
- Ist das Konto verknüpft, liegt das Ticket stattdessen wie jedes andere mit Betreff und Nachrichten im Spiel, bis das Konto gelöscht wird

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

## 3D-Karte

Spieler schalten die 3D-Karte selbst zu, auf der Karte unter „Ebenen“ oder in ihren Einstellungen. Die Wahl gilt je Gerät, ohne sie bleibt die normale
Karte. Für alle abschalten: „System“ → „Spieleinstellungen“ → „Funktionen“ → „3D-Karte“. Gebäude und Höhen holt der Server von OpenFreeMap und Tilezen und
hebt sie im selben Zwischenspeicher auf wie die Kartenbilder. Fällt einer der beiden aus, fehlen neue Häuser oder Berge, die Karte selbst läuft weiter.
