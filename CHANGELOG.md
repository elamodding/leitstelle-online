# Changelog

## 0.19.0

Der Discord-Bot baut den Server auf Wunsch von Grund auf neu auf und gestaltet ihn.
Stand 2026-12-24.

### Für Betreiber

- „Leeren und neu aufbauen“ löscht nach einer Sicherheitsabfrage alle Kanäle und Rollen und legt den Server dann neu an. Fehlt dem Bot
  ein Recht dafür, löscht er nichts und nennt den Grund. „Nur ergänzen“ löscht wie bisher nichts
- Emojis in den Namen von Bereichen, Kanälen, Rollen und Knöpfen, eigene Farben für die Rollen
- Alle Nachrichten des Bots sind Embeds mit Überschrift, Farbe und Logo: Willkommen, Regeln, Rollen, Tickets, Protokoll, Neuigkeiten
  und Antworten. Die Farbe ist einstellbar
- Wer die bisherigen Vorgaben gespeichert hatte, bekommt die neuen. Eigene Texte bleiben
- Wem der Discord-Server gehört, der bekommt nach dem Neuaufbau gleich die Rolle „Leitung“

## 0.18.0

Fahrzeuge können feste Dienstzeiten haben, zum Beispiel ein KTW von 06:00 bis 16:45 Uhr.
Stand 2026-12-24.

### Für Spieler

- In den Fahrzeugdetails legst du Beginn, Ende und Wochentage fest, auch über Mitternacht. Auf Wunsch gilt das gleich für alle
  Fahrzeuge desselben Typs auf der Wache oder in deinem ganzen Fuhrpark
- Außerhalb der Dienstzeit steht das Fahrzeug im Status 6 und lässt sich nicht alarmieren. Ist es bei Dienstschluss noch
  unterwegs, erledigt es seine laufenden und vorgemerkten Einsätze
- Ohne Dienstzeit bleibt ein Fahrzeug wie bisher rund um die Uhr im Dienst

### Für Betreiber

- Dienstzeiten lassen sich auch im Admin-Bereich beim Fahrzeug eines Spielers ändern
- Schnittstelle: `PUT /api/v1/vehicles/{id}/duty`, Fahrzeuge kennen `duty` und `offDuty`

## 0.17.0

Ein Discord-Bot richtet einen Discord-Server für das Spiel ein und verwaltet dort Tickets.
Stand 2026-12-24.

### Für Betreiber

- Neuer Reiter „Discord“ unter „Server und KI“: Token eintragen, Bot einladen, „Jetzt einrichten“. Der Bot legt Rollen, Kanäle,
  Regeln und Begrüßung an. Ein weiterer Lauf ergänzt nur, was fehlt
- Tickets: Knopf je Thema, Formular, eigener Kanal für Mitglied und Team, übernehmen, weitere Mitglieder dazuholen,
  schließen mit gespeichertem Verlauf
- Rollen zur Selbstwahl, `/status` mit Spielern online, laufenden Einsätzen und Version
- Neuigkeiten aus dem Spiel und neue Versionen erscheinen von selbst in Discord
- Themen, Rollen, Kanäle und alle Texte sind im Admin-Bereich einstellbar
- Der Server muss dafür `discord.com` und `gateway.discord.gg` erreichen. Ohne Token bleibt der Bot aus

## 0.16.0

Neuer Einstieg: Spieler fangen mit Feuerwehr, Polizei, THW oder Rettungsdienst an.
Stand 2026-12-24.

### Für Spieler

- Zu Beginn wählst du deine Organisation. Alle anderen kannst du jederzeit dazubauen
- Feuerwehr: erstes Löschfahrzeug frei wählbar. Rettungswache: Start mit einem RTW. Polizeirevier: Start mit einem FuStW
- THW: Du wählst einen von sieben Fachbereichen und dazu ein passendes Fahrzeug. Die Erweiterung ist im ersten
  Ortsverband enthalten, das Grundpersonal hat die nötigen Ausbildungen
- Der THW-Ortsverband ist ab dem ersten Gebäude baubar, bisher erst ab drei
- 23 neue THW-Einsätze, die sich schon mit einem einzigen Fahrzeug schaffen lassen
- Die Einführung ist neu gestaltet, zeigt den Fortschritt und erklärt auch Anfahrt, Arbeit vor Ort und Sprechwünsche
- Neuer Rundgang mit zwölf Kapiteln, nach dem ersten Einsatz und jederzeit unter „Hilfe“, „Anleitung“

### Für Betreiber

- Fachbereiche zum Start lassen sich unter „Inhalte“, „Gebäude“ bearbeiten, erste Fahrzeuge über den Haken „Als erstes
  Fahrzeug beim Bau wählbar“. Mit „Ab eigenen Gebäuden“ größer als 0 steht eine Organisation nicht zur Wahl
- Selbst geänderte Mindestzahlen für den THW-Ortsverband bleiben beim Update bestehen
- Schnittstelle: `POST /api/v1/buildings` kennt `area`, der Katalog `capacity.startAreas`

## 0.15.1

Kürzere Bauzeiten, Anhänger gehören fest zu einem Zugfahrzeug, und die Premiumwährung ist entfernt.
Stand 2026-12-24.

### Für Spieler

- Kein Bau dauert mehr länger als 12 Stunden. Erweiterungen mit bisher 7, 5, 3 und 2 Tagen brauchen jetzt 12, 8, 5 und 3
  Stunden. Laufende Bauarbeiten enden spätestens 12 Stunden nach ihrem Beginn
- Anhänger lassen sich nicht mehr einzeln alarmieren. Auch Mehrzweckboot und Seenotrettungsboote sind jetzt Anhänger und
  rücken mit ihrem Zugfahrzeug aus
- Ein gekaufter Anhänger kommt sofort an ein passendes Fahrzeug auf der Wache. Umhängen geht unter „Ausrüstung“
- Das MZF hat jetzt eine Ladefläche mit 15 Plätzen und nimmt dieselben Rollcontainer mit wie das MTF-L
- Das Einsatzfenster zeigt bei jedem Fahrzeug, was es mitnimmt
- Neues Zugfahrzeug für die Seenotrettung (ZF-See). Der Lkw mit Netzersatzanlage des THW heißt jetzt „Lkw NEA 50“
- Vorhandene Boots-Gespanne werden zu Zugfahrzeug und Anhänger, Besatzung und laufende Einsätze bleiben. Das Mehrzweckboot
  hängt dann an einem GW-Wasser. Feuerwachen bekommen den nötigen Anhänger-Stellplatz geschenkt
- Erweiterungen lassen sich nur noch mit Credits bauen, die Preise in Credits bleiben gleich

### Für Betreiber

- Premiumwährung und „Premium bis“ sind aus Spielerakte, Inhalten und Einstellungen verschwunden
- Vorhandene Guthaben sind nicht mehr sichtbar und nicht mehr nutzbar, bleiben aber unverändert in der Datenbank
- Neue Einstellung „Längste Bauzeit in Stunden“ unter „Wirtschaft“, „Bauen“. Sie gilt auch für selbst angepasste Gebäude
- Alarmvorlagen mit einem Boots-Gespann suchen jetzt nach der Funktion des Bootes
- Die alten Gespanne bleiben als abgeschaltete Fahrzeugtypen unter „Inhalte“ stehen
- Schnittstelle: `currency` beim Buchen und alle Felder mit `premium` entfallen

## 0.15.0

Alle Fahrzeuge und Erweiterungen der Fahrzeugtabelle für Feuerwehr, Rettungsdienst, Polizei und THW, dazu Anhänger,
Abrollbehälter und Rollcontainer zum Verladen.
Stand 2026-12-24.

### Für Spieler

- Neue Fahrzeuge für Feuerwehr, Rettungsdienst, Polizei und THW, insgesamt gibt es jetzt 161. Namen und
  Einteilung folgen der Tabelle, Preise, Werte und Texte sind eigene
- Neu ist die Ausrüstung: 57 Anhänger, Abrollbehälter und Rollcontainer. In den Wachendetails unter „Ausrüstung“ auf ein
  passendes Fahrzeug verladen, bringen sie ihm zusätzliche Funktionen, Wasser oder Pumpenleistung
- Die Feuerwache lässt sich um Rettungsdienst, Wasserrettung, Flughafen- und Werkfeuerwehr, Netzersatzanlagen, Großlüfter,
  Drohnen, Verpflegung, Bahnrettung, Tierrettung, Waldbrand, Stellplätze für Abrollbehälter und Anhänger und einen Lagerraum
  erweitern
- Das Polizeirevier bekommt weitere Zellen, Diensthundestaffel, Kriminalpolizei, Dienstgruppenleitung, Motorradstaffel,
  Autobahnpolizei und Gefangenenkraftwagen, der THW-Ortsverband zwei Technische Züge und seine Fachgruppen
- Die Erweiterung Wasserrettung braucht wie die Wasserrettungswache ein Gewässer im Umkreis von 10 km
- Viele Erweiterungen bringen eigene Plätze für ihre Fahrzeuge, die keinen allgemeinen Stellplatz belegen
- Spezialisierungen: Eine Wache bekommt auf Wunsch nur noch Einsätze für Flughafen, Wasserrettung, Werk oder Autobahn. Das
  lässt sich unter „Ausbau“ jederzeit umschalten
- Neue Einsätze und Lehrgänge zu den neuen Erweiterungen. Die Einsätze entstehen nur an Wachen, die sie gebaut haben
- Das Kaufmenü zeigt Kategorien und Fahrzeuge in der Reihenfolge der Tabelle. Es nennt zu gesperrten Fahrzeugen die nötige
  Erweiterung und zeigt, als was ein Fahrzeug im Einsatz zählt
- Großraumrettungswagen und Gefangenenkraftwagen nehmen mehrere Personen auf einmal mit
- Schlauchwagen und ähnliche Fahrzeuge bringen mehr aus dem Löschwasser vor Ort heraus
- Feste Gespanne aus Wechsellader und Abrollbehälter gibt es nicht mehr zu kaufen, vorhandene bleiben im Dienst. Dafür gibt es
  das WLF mit frei wählbaren Abrollbehältern
- Der bisherige GW-L2 heißt GW-L2-Wasser und kann dasselbe wie vorher. Der neue GW-L2 lädt Rollcontainer

### Für Betreiber

- Neuer Bereich „Ausrüstung“ unter „Inhalte“, dort lässt sich jede Eigenschaft ändern
- Erweiterungen können Fahrzeuge freischalten, eigene Plätze und Lagerplätze bringen und eine Wache spezialisieren,
  Einsatzvorlagen können eine Erweiterung verlangen
- In der Spielerakte lässt sich Ausrüstung hinzufügen, verladen und entfernen
- Die Reihenfolge im Kaufmenü steht je Fahrzeug unter „Fähigkeiten“ (`order`)
- Selbst geänderte Fahrzeuge behalten beim Update ihre Kategorie und Funktionen. Ein neuer Import der Straßendaten ist nicht nötig

## 0.14.0

56 neue Feuerwehrfahrzeuge, eine Kaufübersicht nach Kategorien, ein kleinerer Einsatzradius und Freiwillige
Feuerwehren, die mit den Leuten ausrücken, die gerade kommen.
Stand 2026-12-24.

### Für Spieler

- Bei Freiwilligen Feuerwehren gibt es keine feste Besatzung mehr. Bei jedem Alarm kommt ein zufälliger Teil der Leute
  zur Wache und verteilt sich auf die alarmierten Fahrzeuge, daraus ergibt sich auch die Zahl der
  Atemschutzgeräteträger (AGT)
- Zum Ausrücken braucht ein Fahrzeug der Freiwilligen mindestens 2 AGT. Finden sich nicht genug, meldet es mit Status 5
  „nicht ausrückefähig“ und steht danach 5 Minuten auf Status 6
- Mehr Leute und mehr AGT-Lehrgänge helfen, während eines Dienstes sind alle da
- Berufsfeuerwehren teilen ihre Besatzungen weiter fest ein. Beim Umstellen einer Wache passt sich alles von selbst an
- Verlegt eine Freiwillige Feuerwehr ein Fahrzeug, bleiben ihre Leute bei der alten Wache
- Kräftigeres Blaulicht auf Einsatzfahrt (Status 3): Zwei Lichter blitzen abwechselnd, auch bei weiter entfernter Karte,
  bei Hubschraubern und bei eigenen Fahrzeugbildern
- 56 neue Fahrzeuge für die Feuerwehr, darunter weitere Lösch- und Tanklöschfahrzeuge, Drehleitern, Gerätewagen für Öl,
  Atemschutz, Messtechnik, Dekontamination, Licht und Tierrettung, Schlauchwagen, Logistikfahrzeuge, ein Feuerwehrkran
  und elf Wechsellader mit Abrollbehälter
- 14 neue Einsätze, in denen die neuen Fahrzeuge gebraucht werden
- Die Kaufübersicht ist nach Kategorien geordnet: Löschfahrzeuge, Tanklöschfahrzeuge, Hubrettung, Rüst- und
  Kranfahrzeuge, Gerätewagen, Logistik, Wechsellader, Führung. Eine einzelne Kategorie lässt sich auswählen
- Einsätze liegen näher an der Wache, im Umkreis von 3 statt 6 km. Wasser-, Berg- und Seenotrettung decken weiter
  ein größeres Gebiet ab, jetzt 10 statt 15 km
- Beim Bauen zeigt ein Kreis auf der Karte den Einsatzradius der neuen Wache, dazu die Kreise der vorhandenen Wachen
  derselben Organisation. Am Handy erscheint er beim Antippen, „Hier bauen“ bestätigt die Stelle

### Für Betreiber

- Neue Einstellungen unter „System“: Anteil der Leute, die mindestens kommen, nötige AGT und Dauer der Pause. Der
  bisherige Anteil einsatzbereiter AGT entfällt
- Zwei neue Funksprüche unter „Texte“
- Fahrzeuge haben eine Kategorie für die Kaufübersicht, sie steht im Admin-Bereich beim Fahrzeug unter „Fähigkeiten“
- Der Einsatzradius sinkt beim Update auf 3000 m, wenn er noch auf 6000 m steht. Ändern lässt er sich unter „System“
- Beim Update lösen sich die festen Besatzungen der Freiwilligen Feuerwehren von selbst auf. Ein neuer Import der
  Straßendaten ist nicht nötig

## 0.13.0

Fahrzeuge kaufen in einem eigenen Fenster, lebendige Fahrzeuge auf der Karte, Atemschutz, mehrere Folgeeinsätze je
Fahrzeug und eine überarbeitete Oberfläche.
Stand 2026-12-24.

### Für Spieler

- Eigenes großes Fenster für den Fahrzeugkauf: Zeichnung jedes Fahrzeugs, Balken für Wassertank, Pumpenleistung,
  Besatzung und Tempo, dazu Filter und Sortierung
- Pumpenleistung zählt: Einsätze zum Abpumpen verlangen Liter pro Minute. Alle Fahrzeuge vor Ort pumpen zusammen, mit
  mehr Leistung als nötig geht es bis zu dreimal so schnell
- Zwei neue Fahrzeuge: Gerätewagen Hochwasser und Mehrzweckgerätewagen mit Schmutzwasserpumpe
- Vier neue Einsätze: Unterführung, Baugrube und Lagerhalle unter Wasser, überlaufendes Rückhaltebecken
- Animierte Fahrzeuge auf der Karte: Blaulicht, Bremslichter und weiches Lenken. Mit Blaulicht bremsen sie vor
  Kreuzungen ab und beschleunigen danach. Die Ankunftszeit bleibt gleich
- Beim Heranzoomen ist das Horn zu hören, je nach Fahrzeug Presslufthorn oder E-Horn. Der Ton-Schalter schaltet es ab
- Ein Klick auf ein Fahrzeug bietet „Verfolgen“ und „Fahrzeug-Infos“ an. Beim Verfolgen stehen Tempo und Ankunft dabei
- Einsatzkräfte der Freiwilligen Feuerwehr fahren als kleine Privatwagen zur Wache
- Fahrzeuge rücken auch unterbesetzt aus. Nur wo eine Fachkraft Pflicht ist, etwa der Notarzt, geht es ohne sie nicht
- Atemschutzgeräteträger (AGT): neuer Lehrgang. Wer beim Wachenbau oder im ersten Fahrzeug mitkommt, hat ihn schon,
  angeworbene Leute müssen ihn erst machen. Brände und ähnliche Einsätze verlangen AGT vor Ort
- Freiwillige Feuerwehren melden auf der Anfahrt über Funk, wie viele AGT an Bord sind. Die Zahl ist zufällig,
  mindestens die Hälfte ist immer dabei
- Weiteralarmieren für bis zu fünf Folgeeinsätze je Fahrzeug. Es fährt sie der Reihe nach an, mit jedem begonnenen
  Einsatz wird ein Platz frei. Reihenfolge und Abbestellen stehen im Fahrzeugfenster
- Es entstehen nur noch Einsätze, die alle eigenen Fahrzeuge zusammen schaffen: Fahrzeuge, Personal, Wasser,
  Pumpenleistung und Ausbildungen. Mit 1.000 Litern Wasser kommt also kein Einsatz, der 1.500 braucht
- Überarbeitete Oberfläche: einheitliche Abstände und Symbole, ruhigere Leisten, einklappbare Wachen und kurze
  Animationen bei neuen Einsätzen, Fenstern und Statuswechseln. „Bewegung reduzieren“ im System schaltet sie ab

### Für Betreiber

- Neue Einstellung unter „Wirtschaft“, wie viel schneller mehr Pumpenleistung höchstens abpumpt
- Neue Einstellungen: Folgeeinsätze je Fahrzeug, Anteil der AGT bei Freiwilligen. Der Funkspruch zur Besatzung steht
  unter „Texte“
- Beim Update bekommen alle vorhandenen Feuerwehrleute den AGT-Lehrgang, unterbesetzte Fahrzeuge werden einsatzbereit
- Fahrzeugtypen: Horn wählbar, Wassertank und Pumpenleistung sind klar beschriftet
- Beim Update bekommen vorhandene Löschfahrzeuge eine Pumpenleistung und fünf Einsätze eine Anforderung daran. Von dir
  bearbeitete Einsätze bleiben unverändert
- Ein neuer Import der Straßendaten ist nicht nötig

## 0.12.0

Mehr Fachabteilungen fürs Krankenhaus, und der Server lässt sich vollständig im Admin-Bereich verwalten.
Stand 2026-12-24.

### Für Spieler

- Neue Fachabteilungen: Gynäkologie, Urologie, Neurochirurgie und Kardiochirurgie
- Fachabteilungen erhöhen die Vergütung für ihre Patienten: Innere Medizin, Chirurgie und Unfallchirurgie um 15 %, die
  übrigen um 50 % (Pädiatrie ohne Aufschlag)
- Diese Abteilungen kosten jetzt 70.000 Credits oder 15 Premium und brauchen 7 Tage Bauzeit. Das gilt auch für
  Unfallchirurgie, Neurologie und Kardiologie. Dafür brauchen sie keine Intensivstation mehr. Schon gebaute bleiben
- Großkrankenhaus: 10 weitere Betten für 200.000 Credits oder 50 Premium, Bauzeit 7 Tage, eines je fünf Krankenhäuser
- Acht neue Einsätze für die neuen Abteilungen, von der Geburt bis zur Verlegung zur Herzoperation
- Die Zielauswahl zeigt je Krankenhaus die tatsächliche Vergütung

### Für Betreiber

- Neue Seite „Server und KI“, nur für den Owner:
  - KI einrichten, prüfen, ausprobieren und abschalten, auch mit anderem Anbieter. Das gilt sofort, ohne Neustart
  - Zustand der Dienste, Festplatte und Arbeitsspeicher ansehen, Spiel neu starten
  - Updates suchen, Änderungen lesen und installieren
  - Domain, E-Mail-Adresse und Port ändern, Zertifikat holen, Server reparieren
  - Arbeitsspeicher von Spiel und Routing ändern, Gebiet der Straßendaten wechseln
  - Protokolle live ansehen und speichern, auch die Ausgabe laufender Aufträge
- „Team und Rechte“: neue Teamkonten anlegen, das Passwort erzeugt der Server
- Der KI-Schlüssel liegt jetzt in der Datenbank statt in der `.env`. Ein dort schon eingetragener gilt weiter, bis du die KI
  neu einrichtest oder abschaltest. Backups der Datenbank enthalten ihn
- Hast du das Krankenhaus im Editor bearbeitet, bleiben seine Werte. Es bekommt nur die neuen Abteilungen und das
  Großkrankenhaus dazu. Bearbeitete Einsätze bleiben ganz unverändert. Aufschlag, Preis in Premiumwährung und die Grenze je
  Gebäudezahl sind unter „Inhalte“ einstellbar
- Neuer Befehl `leitstelle-live memory`. `leitstelle-live restart` wartet, bis das Spiel wieder antwortet
- Nur noch auf dem Server gehen: Deinstallation, Update aus einer Datei und die Hilfe bei ausgesperrtem Owner

- Neuer Befehl `leitstelle-live unlock` hebt die Sperre nach zu vielen Anmeldeversuchen auf

### Behoben

- „Zu viele Anfragen“ nennt jetzt die Wartezeit. Nach einer erfolgreichen Anmeldung beginnt die Zählung für diesen
  Namen neu
- Direkt nach dem Abruf wurde ein Fahrzeug bei der nächsten Alarmierung manchmal abgelehnt

## 0.11.0

Bauzeiten, Ausbaustufen, Abriss, kostenlose KI und Hard-Reset. Stand 2026-12-23.

### Für Spieler

- Neue Gebäude, Ausbaustufen und Erweiterungen haben Bauzeit. Überspringen kostet Credits je Minute Restzeit. Dein erstes
  Gebäude darfst du kostenlos sofort fertigstellen, die Einführung zeigt, wie
- Wachen starten auf Stufe 0 mit einem Stellplatz. Jede Stufe bringt einen weiteren und wird teurer und langsamer. Bei
  bestehenden Wachen werden zusätzliche Stellplätze in Stufen umgerechnet
- Höchstens zwei Bauarbeiten je Gebäude laufen gleichzeitig. Unfallchirurgie, Neurologie und Pädiatrie brauchen
  andere Abteilungen oder genug Betten. Neu ist die Intensivstation
- Gebäude lassen sich abreißen: 24 Stunden lang kostenlos mit voller Erstattung, danach gegen Gebühr je nach Ausbau
- Die Details eines Gebäudes öffnen sich in einem großen Fenster mit Übersicht, Fahrzeugen, Personal, Lehrgängen und Ausbau

### Für Betreiber

- **Die KI für die Öffentlichkeitsarbeit läuft jetzt über Groq**, dort gibt es einen kostenlosen Tarif. Ein Schlüssel von
  Anthropic wird nicht mehr benutzt: Richte die KI mit `leitstelle-live ai` neu ein, bis dahin gelten feste Regeln
- Hard-Reset: ausgewählte Teile des Spielstands oder wirklich alles löschen, im Admin-Bereich unter „System“ oder mit
  `leitstelle-live reset`. Vorher entsteht ein Backup
- Wachen, deren Stufe im Admin-Bereich erhöht wurde, behalten ihre Stellplätze, aber nicht die zusätzlichen Zellen.
  Im Admin-Bereich bearbeitete Gebäudetypen bekommen Bauzeit und Stufen erst, wenn du sie dort einträgst
- Bauzeiten, Preis fürs Überspringen und Abriss sind unter „Wirtschaft“ einstellbar, Stufen und Anforderungen unter „Inhalte“

## 0.10.0

Freiwillige Feuerwehr, Personalwerbung und richtige Notrufabfrage. Stand 2026-12-23.

### Für Spieler

- Vor der Einführung wählst du, wie du spielen willst: Notrufe selbst annehmen, gemischt oder Einsätze einfach
  aufploppen lassen, und ob sich Fahrzeuge an jedem Einsatz mit Status 5 melden. Beides steht auch in den Einstellungen
- Notrufe klingeln jetzt in einem eigenen Fenster. Du hebst ab, fragst nach Ort, Lage, Alter, Bewusstsein, Atmung,
  Vorerkrankungen, Medikamenten und Rückrufnummer, führst das Einsatzprotokoll und vergibst das Stichwort
- Lagemeldungen: Antworte mit „Kommen“, dann schildert die Besatzung, was vor Ort los ist
- Feuerwachen sind Freiwillige oder Berufsfeuerwehr, wechseln geht einmal am Tag. Freiwillige bekommen kein Gehalt,
  fahren nach dem Alarm aber erst zur Wache (45 bis 120 Sekunden). Du siehst sie als Punkte auf der Karte. An manchen
  Tagen haben sie Dienst, dann geht es viel schneller. Fahrzeuge, die schon unterwegs sind, fahren sofort
- **Bestehende Feuerwachen bleiben Berufsfeuerwehr und zahlen ab jetzt Gehalt**, aber nur für Stunden, in denen du spielst
- Neues Personal kommt nur noch über Werbung von bis zu drei Tagen. Freiwillige Feuerwehren beschreiben eigene Aktionen;
  je sinnvoller sie sind, desto mehr Leute kommen
- Neue Feuerwachen haben 1 Stellplatz und kosten weniger. Das erste Fahrzeug wählst du beim Bau: TSF, TSF-W, KLF, MLF, LF, HLF oder
  TLF. Bestehende Wachen behalten ihre Stellplätze
- Fahrzeuge verschwinden von der Karte, sobald sie am Einsatzort sind

### Für Betreiber

- `leitstelle-live ai` richtet auf Wunsch eine KI für die Bewertung der Öffentlichkeitsarbeit ein, siehe
  [INSTALL.md](INSTALL.md#ki-für-die-öffentlichkeitsarbeit). Ohne sie gelten feste Regeln
- Gehalt, Werbung und Ausrückzeiten sind im Admin-Bereich einstellbar. `economy.hireCost` entfällt

## 0.9.3

Weiteralarmieren ohne Lücke im alten Einsatz. Stand 2026-12-23.

### Für Spieler

- Weiteralarmierte Fahrzeuge bleiben jetzt bis zum Ende in ihrem bisherigen Einsatz und fahren danach direkt zum
  nächsten. Bisher verließen sie ihn sofort, und dort fehlten sie wieder
- Das Einsatzfenster zeigt sie unter „Weiteralarmiert“, dort lassen sie sich auch abbestellen
- Wer ein Fahrzeug sofort braucht, setzt beim Weiteralarmieren den Haken „Sofort abziehen“

## 0.9.2

Fortschrittsanzeige im Installer. Stand 2026-12-23.

### Für Betreiber

- Download und Berechnung der Routing-Daten zeigen laufend den Gesamtfortschritt, den aktuellen Abschnitt und die
  Dauer. Meldet sich der Import länger als 90 Sekunden nicht, steht das dabei
- Das ausführliche Protokoll des Imports steht in `/var/log/leitstelle-live/import.log`

## 0.9.1

Betrieb neben anderen Diensten. Stand 2026-12-23.

### Für Betreiber

- Neue Installer-Option `--port`: Sind 80 und 443 schon belegt, zum Beispiel durch einen Proxy in Docker, läuft das
  Spiel auf einem eigenen Port dahinter. Der vorhandene Proxy übernimmt TLS (siehe INSTALL.md)
- Der Installer erkennt belegte interne Ports (8080, 8990, 5432, 6379) vor der Installation und nennt bei belegtem
  Port 80 oder 443 den Ausweg
- INSTALL.md nennt für das Update auf 0.9.0 oder neuer den richtigen Speicherbedarf: rund 10 GB

## 0.9.0

Phase 7, Teil 2: Feinschliff. Stand 2026-12-23.

### Für Spieler

- Neue Organisationen mit eigenen Wachen, Fahrzeugen, Lehrgängen und 46 Einsätzen: Katastrophenschutz (THW und SEG),
  Wasserrettung, Bergrettung und Seenotrettung. Sie lassen sich ab drei eigenen Gebäuden bauen. Die drei
  Rettungsdienste für Wasser, Berg und See brauchen passendes Gelände im Umkreis von 10 km, ihre Einsätze liegen am
  Ufer, am Berg oder an der Küste
- Rettungs- und Polizeihubschrauber ab fünf eigenen Gebäuden. Sie fliegen in gerader Linie, alle anderen Fahrzeuge
  fahren weiter auf Straßen
- Einführung für neue Spieler in drei Schritten: Wache bauen, Fahrzeug kaufen, ersten Einsatz abarbeiten. Unter
  „Hilfe“, „Anleitung“ lässt sie sich jederzeit starten, dort stehen auch häufige Fragen und Regeln
- Am Handy: Kopfzeile mit Menü, Fenster in voller Größe, Tabellen als Karten, größere Knöpfe. Im Einsatzfenster
  stehen Lage und freie Fahrzeuge zuerst
- Das Baumenü ist nach Organisationen geordnet und zeigt, was noch fehlt

### Für das Team

- Im Formular für Gebäudetypen: Mindestzahl eigener Gebäude und nötiges Gelände. Für Fahrzeugtypen: Luftfahrzeug mit
  Fluggeschwindigkeit und eigenes Muster für den Funkrufnamen. Für Einsätze: Ufer, Berg und Küste als Ort
- Funkrufnamen-Muster für die neuen Organisationen, die SEG und die Hubschrauber

### Für Betreiber

- Die Datenbankmigration V10 läuft automatisch
- Das erste Update auf 0.9.0 lädt die OSM-Daten noch einmal (rund 4,5 GB) und liest Ufer, Berge und Küste aus. Das
  Spiel läuft dabei weiter, der Routing-Graph bleibt unverändert. Schlägt der Schritt fehl, bleibt das Update gültig;
  nur Wasser-, Berg- und Seenotrettung lassen sich bis zum nächsten Versuch nicht bauen

### Noch offen

- Boote fahren auf Anhängern über Straßen ans Ufer, Schiffe auf dem Wasser gibt es nicht
- Bergrettung gibt es nur nahe Gipfeln ab 400 m Höhe oder Felsen


## 0.8.0

Phase 7, Teil 1: Realismus. Stand 2026-12-23.

### Für Spieler

- Notrufabfrage: Etwa drei von zehn Einsätzen kommen als Anruf herein. Frage den Anrufer aus und vergib das
  Stichwort. Was wirklich los ist, zeigt sich, sobald das erste Fahrzeug eintrifft; eine richtige Einstufung bringt
  10 % mehr Credits. In den Einstellungen abschaltbar
- „Statistik“ in der Kopfzeile: Hilfsfrist mit Verlauf und 95-%-Wert, abgeschlossene Einsätze, Auslastung der
  Fahrzeuge, Rangliste
- Kartenebene „Abdeckung“: Was deine einsatzbereiten Fahrzeuge in 1 bis 20 Minuten über das Straßennetz erreichen.
  Leere Wachen hinterlassen Lücken
- Zwischen 22 und 6 Uhr fahren Fahrzeuge 10 % schneller, und es gibt weniger Einsätze

### Für das Team

- Meldebilder an 72 mitgelieferten Einsatzvorlagen, bearbeitbar unter „Inhalte“; Sätze des Anrufers unter „Texte“
- Einsätze aus dem Leitstand auf Wunsch als Notruf
- Neue Einstellungen für Anteil und Zuschlag der Notrufe, Hilfsfrist und Nachtzeit, dazu ein Schalter für die
  Notrufabfrage

### Für Betreiber

- Die Datenbankmigration V9 läuft automatisch. Meldebilder werden beim Start ergänzt, auch bei bearbeiteten Vorlagen
- Backend und Routing-Dienst müssen dieselbe Version haben, der Installer aktualisiert beide

### Noch offen

- Die Auslastung zählt nur Einsätze seit dem Update, weil das Ende früherer Zuordnungen nicht gespeichert wurde
- Großlagen, Verkehrskontrollen, Demonstrationen, Krankentransporte und ähnliche Einsätze kommen nie als Notruf
- Weitere Organisationen, Tutorial und eine vollständige Ansicht für Mobilgeräte folgen mit 0.9.0

## 0.7.0

Phase 6, Teil 2: Verwaltung. Stand 2026-12-23.

### Für Spieler

- Events mit Zuschlag, Rabatt, mehr Einsätzen, eigenem Muster in der Kopfzeile und abholbarer Belohnung; dazu
  20 saisonale Einsatzvorlagen, die nur während eines passenden Events vorkommen
- „Hilfe“ mit Neuigkeiten und Tickets an das Team
- Ankündigungen des Teams und Wartungshinweis mit Countdown
- Funkrufnamen neuer Fahrzeuge nach dem Schema des Bundeslands, in den Einstellungen wählbar (Klick auf den
  eigenen Namen). Vorhandene Fahrzeuge behalten ihren Namen
- Spieler lassen sich aus der Mitgliederliste des Verbunds melden
- Wortfilter in Chat, Rückmeldungen und Namen (nach der Installation leer)

### Für das Team

- Neue Seiten: Texte und Symbole, Wirtschaft, Events, Moderation, Kommunikation, Tickets, Sicherheit, System
- Gemeldete Nachrichten und Profile bearbeiten, verwarnen, stummschalten, bis 30 Tage sperren
- Preise, Vergütung und Spieleinstellungen ohne Neustart ändern, Funktionen abschalten, Kartengrenzen setzen
- Eigene Symbole für Gebäude und Fahrzeuge, pflegbare Textbausteine und Funkrufnamen
- Auffälligkeiten (schnelle oder gleichförmige Alarmierung, Dauerbetrieb, Mehrfachkonten, Spendenflüsse) und
  IP-Sperren
- Wartung planen, hängende Aufgaben neu starten, Backups anstoßen und wiederherstellen
- Neue Rechte je Rolle: Moderatoren bearbeiten Meldungen, Support bearbeitet Tickets; die Seite „System“ hat
  zunächst nur der Owner

### Für Betreiber

- Die Datenbankmigration V8 läuft automatisch
- Neuer Dienst `leitstelle-live-task` für Backup, Wiederherstellung und Neuimport aus dem Admin-Bereich; das
  Spiel selbst bekommt keine Systemrechte. Details in [INSTALL.md](INSTALL.md#aufträge-aus-dem-admin-bereich)
- Die Schnittstelle ändert sich: `limits` und `majorTemplates` im Snapshot liegen jetzt unter
  `world`
- Die Grenzen der Bundesländer werden mitgeliefert, die Einsatzvorlagen und Funkrufnamen beim Start ergänzt

### Noch offen

- Meldebilder als pflegbare Textbausteine (folgen mit der Notrufabfrage)
- Keine Ortsbestimmung zu Admin-Anmeldungen. Auffälligkeiten sind Hinweise, es gibt keine automatischen Strafen
- Meldungen und Tickets erscheinen im Admin-Bereich erst beim nächsten Nachfragen (15 bzw. 20 s)
- Eine IP-Sperre trennt bestehende Live-Verbindungen nicht sofort
- Nach einer Wiederherstellung aus dem Admin-Bereich fehlt der zugehörige Audit-Eintrag

## 0.6.0

Phase 6, Teil 1: Admin-Bereich. Stand 2026-12-23.

### Für Spieler

- Einsätze vom Team sind als „Admin-Einsatz“ oder „Event“ gekennzeichnet, teils mit Sonderbelohnung. Sie
  zählen nicht zur Höchstzahl gleichzeitiger Einsätze
- Hinweise des Teams erscheinen als Banner mit Ton
- Neues Postfach für Nachrichten des Teams
- Bei einer Sperre nennt die Anmeldung Ende und Grund; Stummschaltung im Chat ist möglich
- Geänderte Fahrzeuge, Gebäude und Inhalte erscheinen ohne Neuladen
- Anmeldungen werden mit IP-Adresse und Browserkennung 90 Tage protokolliert

### Für das Team

- Verwaltung unter `/admin` mit Rollenrechten und zweitem Faktor (Authenticator-App)
- Dashboard mit Kennzahlen, Verläufen und Systemzustand
- Live-Leitstand: Lage aller Spieler, Einsätze sofort oder geplant für Spieler, Verbund (Großlage), Region oder
  alle, laufende Einsätze und Fahrzeuge steuern
- Spielerverwaltung mit Leseansicht, Verbundsverwaltung, Massenaktionen
- Inhalts-Editor für Einsatzvorlagen, Fahrzeug-, Gebäude- und Lehrgangstypen mit Prüfung, Testlauf, Versionen
  und Import/Export
- Audit-Log
- Handbuch: [docs/ADMIN-HANDBUCH.md](docs/ADMIN-HANDBUCH.md)

### Für Betreiber

- Die Datenbankmigration V7 läuft automatisch
- Jedes Teammitglied richtet beim ersten Öffnen von `/admin` den zweiten Faktor ein
- Neuer Befehl `leitstelle-live reset-2fa`
- Das Geheimnis der Authenticator-Apps steht in der Datenbank: Sicherungen vertraulich behandeln
- Anmeldung beginnt immer eine neue Sitzung

### Folgt in 0.7.0

- Wirtschaft, Events, Moderation (auch gemeldete Chatnachrichten), Kommunikation, Tickets, System
  (Spieleinstellungen)

### Noch offen

- Symbol-Upload, regionale Funkrufnamen-Schemata, Textbausteine, Verwarnungen, Anti-Cheat

## 0.5.0

Phase 5: Verbünde. Stand 2026-12-23.

### Für Spieler

- Verbund gründen (25.000 Credits), suchen, bewerben oder einladen; höchstens 50 Mitglieder, jeder Spieler
  gehört höchstens einem Verbund an
- Ränge Leitung, Co-Leitung, Ausbildung, Finanzen, Moderation und Mitglied mit eigenen Rechten; Profil, Regeln
  und Mitteilung der Leitung
- Verbundskasse mit Spenden, Abgabe von 0 bis 50 % auf Einnahmen aus Einsätzen und Transporten und Kontoauszug
  für alle Mitglieder
- Eigene Einsätze für den Verbund freigeben (nicht zurücknehmbar). Alle Mitglieder können Fahrzeuge schicken;
  der Besitzer behält die Hälfte der Vergütung sicher, der Rest geht nach helfenden Fahrzeugen an alle
  Beteiligten, überzählige zählen nicht. Er kann auch fremde Fahrzeuge entlassen
- Sieben Großlagen, die berechtigte Mitglieder an einer selbst gewählten Stelle starten; die Vergütung wird
  ganz nach Fahrzeugen geteilt
- Verbundsgebäude aus der Kasse: Krankenhaus, die drei Schulen und neu der Zentralgewahrsam
- Verbundschat mit Flüstern, Löschen und Melden; Rückmeldungen aus Einsätzen lassen sich dort mitposten
- Verbundsfunk: Funkmeldungen der anderen Mitglieder mithören (abschaltbar)
- Wer den Verbund verlässt, nimmt seine Einsätze und Fahrzeuge mit
- Noch nicht enthalten: Bearbeitung gemeldeter Chatnachrichten (kommt mit der Admin-Oberfläche in Phase 6)

### Für Betreiber

- Die Datenbankmigration V6 läuft automatisch
- Der Zentralgewahrsam, die Großlagen und die Einstellungen `alliance.*` werden beim Start ergänzt.
  Krankenhäuser und Schulen erhalten die neue Angabe, dass auch Verbünde sie bauen dürfen
- Chatnachrichten werden nach 30 Tagen gelöscht, gemeldete nicht

## 0.4.0

Phase 4: Personal, Lehrgänge und Alarm- und Ausrückeordnung (AAO). Stand 2026-12-23.

### Für Spieler

- Jede Wache hat Personal. Beim Bau ist Grundpersonal im Preis enthalten; weitere Kräfte stellst du ein
  (300 Credits je Person, bis zur Höchstzahl der Wache), entlassen kannst du bis zur Zahl und
  den Ausbildungen des Grundpersonals
- Fahrzeuge haben eine Besatzung aus dem Personal ihrer Wache. Sie ändert sich nur, solange das Fahrzeug auf
  der Wache steht
- Status 6: Ein Fahrzeug mit zu kleiner Besatzung, fehlender Pflichtausbildung oder „außer Dienst“ kann nicht
  alarmiert werden
- Neue Gebäude: Feuerwehrschule, Rettungsdienstschule und Polizeischule (zusätzliche Lehrsäle als Erweiterung)
- Zwölf Lehrgänge, die in Echtzeit laufen. Teilnehmer fehlen bis zum Ende auf ihrem Fahrzeug
- Neun neue Fahrzeuge: ELW 2, GW Gefahrgut, GW Höhenrettung, GW Taucher, RW, ITW, KdoW OrgL,
  Diensthundewagen und Befehlskraftwagen
- Das NEF braucht jetzt eine Person mit der Ausbildung Notarzt. Ein Notarztstandort bringt eine im
  Grundpersonal mit, weitere bildet die Rettungsdienstschule aus
- 16 weitere Einsatzvorlagen (insgesamt 60); manche verlangen ausgebildete Kräfte
- Fahrzeuge lassen sich auf eine andere eigene Wache verlegen; sie fahren mit ihrer Besatzung über die Straße
  dorthin
- Einsatzhistorie je Fahrzeug
- AAO-Vorlagen mit Fahrzeugfunktionen oder -typen, Farbe, Reihenfolge und Taste 1 bis 9. Im Einsatzfenster
  wählen sie die nach Fahrzeit nächsten freien Fahrzeuge aus
- Oberfläche: Personal, Besatzung und Lehrgänge in den Wachendetails, Fahrzeugdetails, AAO-Editor in der
  Kopfzeile, Filter „Schulen“
- Noch nicht enthalten: laufende Kosten für Personal

### Für Betreiber

- Die Datenbankmigration V5 läuft automatisch
- Vorhandene Wachen erhalten beim ersten Start Grundpersonal und ihre Fahrzeuge volle Besatzungen samt
  Pflichtausbildungen. Niemand muss etwas tun
- Lehrgänge, Gebäude, Fahrzeuge, Vorlagen und die Einstellungen `economy.hireCost` und
  `trainings.durationFactor` werden beim Start ergänzt. Neue Felder vorhandener Gebäude- und Fahrzeugtypen
  werden nachgefüllt, geänderte Werte bleiben

## 0.3.0

Phase 3: Rettungsdienst und Polizei. Stand 2026-12-22.

### Für Spieler

- Neue Gebäude: Rettungswache, Notarztstandort, Polizeirevier, Bereitschaftspolizei und Krankenhaus, gebaut
  über „Neues Gebäude bauen“
- Fünf neue Fahrzeuge: RTW, NEF, KTW, Funkstreifenwagen und Gruppenkraftwagen. Je Organisation muss das erste
  Fahrzeug das Grundfahrzeug sein (Löschfahrzeug, Rettungswagen bzw. Funkstreifenwagen)
- Schutz am Spielstart: Ein Bau, nach dem kein erstes Fahrzeug mehr bezahlbar wäre, wird abgelehnt
- Einsätze entstehen nur, wenn du jede verlangte Fahrzeugart mindestens einmal hast
- 30 weitere Einsatzvorlagen (insgesamt 44) für Rettungsdienst, Polizei und gemeinsame Einsätze
- Patienten und Gefangene: Ein Fahrzeug versorgt eine Person, manche Patienten brauchen zusätzlich einen
  Notarzt. Ein NEF reicht für alle an der Einsatzstelle
- Sprechwunsch (Status 5): Du wählst Krankenhaus oder Zelle. Das Fahrzeug fährt hin (Status 7), übergibt
  (Status 8) und ist wieder frei. Patienten werden mit Sonderrechten gefahren, Gefangene nicht
- Credits je Transport: 300 je Patient (die Hälfte ohne passende Fachabteilung), 200 je Gefangenem
- Betten und Zellen sind begrenzt und werden nach 20 Minuten wieder frei
- Erweiterungen: Fachabteilungen und Bettenhaus für Krankenhäuser, Zellentrakt für Polizeireviere
- Ein Einsatz endet erst, wenn niemand mehr an der Einsatzstelle wartet
- Filter für Patienten und Gefangene in der Einsatzliste, Wachen nach Organisation filtern, eigene
  Kartenebene für Krankenhäuser
- Noch nicht enthalten: Luftrettung und Polizeihubschrauber, Bauzeiten, Verbundkrankenhäuser,
  Fahrzeugverkauf

### Für Betreiber

- Die Datenbankmigration V4 läuft automatisch
- Neue Gebäude, Fahrzeuge, Vorlagen und Spieleinstellungen werden beim Start ergänzt; vorhandene Vorlagen
  erhalten die Angaben zu Patienten nachgetragen
- Offene Sprechwünsche werden nicht wie andere Funkmeldungen nach einem Tag gelöscht

## 0.2.0

Phase 2: Einsatzfenster.

### Für Spieler

- Einsatzliste mit Statusfiltern, Sortierung (älteste, neueste, Entfernung, Credits) und Suche
- Neues Einsatzfenster: Fortschritt, Kräfte vor Ort, Anforderungen, Fahrzeuge vor Ort und auf Anfahrt mit
  sortierbaren Tabellen
- Freie Fahrzeuge mit Reitern nach Art, Textfilter, maximaler Entfernung (wird gespeichert) und Markierung
  benötigter Fahrzeuge
- Fahrzeuge aus anderen eigenen Einsätzen weiteralarmieren
- Blättern zwischen Einsätzen; Tasten: Enter alarmiert, Leertaste alarmiert und wechselt zum nächsten offenen
  Einsatz, Pfeiltasten wechseln den Einsatz
- Rückmeldungen mit Textbausteinen und Verlauf im Einsatz
- Einsätze können eskalieren oder Nachforderungen auslösen
- Neun weitere Einsatzvorlagen (insgesamt 14)
- Noch nicht enthalten: Freigeben, Verbundschat, AAO-Vorlagen und Tasten 1–9, Patienten und Personen,
  Luftfahrzeuge. Dafür vorhandene Schaltflächen sind deaktiviert; die Entfernungsauswahl für Luftfahrzeuge
  wird gespeichert, wirkt aber noch nicht.

### Für Betreiber

- Die Datenbankmigration V3 läuft automatisch
- Eskalationen und Nachforderungen der mitgelieferten Vorlagen werden auch bei bereits vorhandenen Vorlagen
  nachgetragen; einmal gesetzte Werte überschreibt ein Update nicht
- Offene Live-Verbindungen enden bei Sperre, Passwort- oder Rollenwechsel binnen rund 10 Sekunden
- Der Release-Workflow ergänzt ein vorhandenes Release, statt abzubrechen

## 0.1.0

Phase 1: Grundgerüst.

### Für Spieler

- Konto anlegen und anmelden
- Deutschlandkarte mit Ortssuche
- Feuerwachen bauen, fünf Fahrzeugtypen kaufen, Funkrufnamen ändern
- Einsätze aus fünf Vorlagen im Umkreis der eigenen Wachen
- Alarmieren mit Anzeige der Fahrzeit, Rückalarmieren
- Fahrzeuge fahren auf realen Straßen, FMS-Status 1 bis 4, Funkmeldungen
- Credits und Kontoauszug
- Spielgeschwindigkeit 1x, 2x, Pause
- Änderungen erscheinen sofort, ohne Neuladen

### Für Betreiber

- Installation auf Debian 12 aus einer Datei, interaktiv oder mit `--non-interactive`
- Update mit automatischem Backup und Rollback, auch nach einem Abbruch
- Verwaltungsbefehl `leitstelle-live` (Status, Logs, Backup, Restore, Teamkonten, Passwort neu setzen, Wartungsmodus, Update)
- Tägliches Backup mit 14 Tagen Aufbewahrung
- TLS per Let's Encrypt, Firewall, Kachel-Cache
- Eigener Routing-Dienst, Ortssuche und Einsatzadressen aus dem OSM-Import
