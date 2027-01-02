# Änderungen für Betreiber und Team

Was sich für Spieler ändert, steht in der [Änderungsliste](../CHANGELOG.md).

## 0.155.0

- **Voralarm:** Unter „System“, „Voralarm“ stellt ihr ein, wie lange eine voralarmierte Besatzung höchstens wartet (`turnout.prealertMinutes`, 0 bis 15, Vorgabe 15). Mit 0 ist der Voralarm abgeschaltet, und die Knöpfe verschwinden
- **Migration V214** läuft automatisch

## 0.154.0

- **Neue Typen:** Fahrzeuge `ith`, `ith-winde` und `mtf-mtw`. Neue Funktionen sind `ITH` (beide ITH), `ITHWINDE` (nur der mit Winde) und `MTFMTW`. Preise, Besatzung, Lehrgänge und Gebäude ändert ihr wie immer unter „Inhalte“
- **Erweiterungen:** „Windenrettung“ schaltet jetzt auch den ITH mit Winde frei, „Medizinische Task Force“ den MTW samt einem Stellplatz. Eigene Preise, Stellplätze und weitere Fahrzeuge in diesen Erweiterungen bleiben. Habt ihr eine davon gelöscht, ist das neue Fahrzeug dort ohne Erweiterung zu kaufen, bis ihr es einer anderen zuordnet
- **Funkrufnamen:** Beide ITH übernehmen je Bundesland die Kennungen der RTH, der MTW die des MTW vom Sanitätsdienst, auch wenn ihr sie selbst geändert habt
- **Migration V213** läuft automatisch

## 0.153.1

- **Verknüpfungscodes:** Lehnt der Bot einen Code ab, steht der Grund im Protokoll des Servers, zum Beispiel „Verknüpfen abgelehnt: Wochencode eingegeben“. Code und Name stehen nicht dabei. Abgelaufene Codes bleiben dafür einen Tag in der Datenbank, gültig sind sie nicht mehr
- **Nachricht mit dem Wochencode:** Sie weist jetzt darauf hin, dass man mit ihm nicht verknüpfen kann. Das gilt ab dem nächsten Wochencode
- Eine Datenbankmigration gibt es nicht

## 0.153.0

- **Neue Typen der Wasserrettung:** Fahrzeuge `mtw-wasser`, `kdow-wasser` und `elw-wasser`, Anhänger `anh-luftkissenboot`. Neue Funktionen sind `WRMTW`, `WRFUE` (KdoW und ELW), `WRELW` (nur ELW), `LUFTKISSEN` und `SCHLAUCHB`. `SCHLAUCHB` haben RTB 1 und das Schlauchboot des THW. Preise, Besatzung und Gebäude ändert ihr wie immer unter „Inhalte“. Habt ihr an der Feuerwache die Erweiterung „Wasserrettung“ oder am Ortsverband „Wasserwacht“ gelöscht, ist das Luftkissenboot dort ohne Erweiterung zu kaufen, bis ihr es einer anderen zuordnet
- **Funkrufnamen:** Die drei Fahrzeuge übernehmen je Bundesland die Kennungen von KdoW, ELW und MTW des Sanitätsdienstes, auch wenn ihr sie selbst geändert habt. Berlin, Bremen, Hamburg und Nordrhein-Westfalen haben dafür keine, dort gelten 10, 11 und 19. Anpassen lassen sie sich bei den Funkrufnamen
- **Zugfahrzeuge:** Anhänger ohne eigenen Stellplatz brauchen beim Kauf und beim Übernehmen nur noch ein passendes Zugfahrzeug auf der Wache, nicht mehr jeder ein eigenes. Eine Obergrenze gibt es dafür nicht, sie stehen dann abgestellt auf der Wache. Für neue Einsätze zählt auch ein abgestellter Anhänger, sofern ein Zugfahrzeug der Wache ihn ziehen kann. Disponenten hängen nicht um, sie rechnen nur mit dem, was gerade angehängt ist. Wo ein Gebäudetyp Stellplätze für einen Anhänger hat, zählen wie bisher die Stellplätze
- **RTB 1 und RTB 2:** Sie sind zusätzlich auf der Wasserrettungswache erlaubt. Habt ihr ihre Kategorie oder Reihenfolge im Kaufmenü selbst geändert, bleibt eure
- **Migration V212** läuft automatisch

## 0.152.0

- **Karte im Browser:** Die Änderung betrifft nur die Oberfläche. Einzustellen gibt es nichts, und der Server hat nicht mehr zu tun. Ältere Browser, die nicht nebenher zeichnen können, zeichnen dieselbe Karte in der Seite selbst, das ist etwas langsamer. Ebenso, wenn das Zeichnen nebenher einmal ausfällt
- **Falls jemand eine leere Karte meldet:** Fragt nach dem Browser und seiner Version und lasst „Ruckeln messen“ unter „Karte und Grafik“ laufen, die Messung kommt als Ticket an
- Eine Datenbankmigration gibt es nicht

## 0.151.0

- **Pflichtausbildung am RTW:** Der Typ `rtw` verlangt einen Notfallsanitäter. Ändern lässt sich das im Admin-Bereich unter „Inhalte“ beim Fahrzeugtyp
- **Grundpersonal:** Neue Rettungswachen bekommen zwei, neue Ortsverbände des Rettungsdienstes drei Notfallsanitäter, ebenso die Ausbauten „Rettungsdienst“ (drei) und „Rettungswache“ am Krankenhaus (zwei). Für jede Erweiterung lässt sich das jetzt im Admin-Bereich beim Gebäudetyp einstellen: „Leute der Wache, die damit eine Ausbildung bekommen“. Habt ihr das Grundpersonal im Admin-Bereich selbst geändert, bleibt eure Fassung
- **Geschenkte Lehrgänge:** Die Migration gibt je vorhandenem RTW einem aus der Besatzung die Ausbildung, auf ehrenamtlichen Wachen zwei je RTW und einem dazu. Wachen ohne RTW haben danach so viele wie eine neue
- **Migration V211** läuft automatisch

## 0.150.0

- **500 Emojis und 59 Sticker:** Der Bot lädt 250 weitere Emojis (50 feste, 200 bewegte) und 30 weitere Sticker hoch. Damit sind bei Boost-Stufe 3 alle 500 Emoji-Plätze und 59 von 60 Sticker-Plätzen belegt. Habt ihr eigene, bleiben entsprechend viele vom Bot draußen. Discord bremst das Hochladen, es kann viele Stunden dauern und läuft im Hintergrund
- **Nachrichten mit eigenen Emojis:** Der Bot schreibt sie statt der normalen, auch in schon vorhandene feste Nachrichten. Abschalten im Admin-Bereich bei Discord unter „Aussehen“
- **Größe:** Das Update ist durch die Bilder rund 9 MB größer
- Eine Datenbankmigration gibt es nicht

## 0.149.1

- **Genaue Strecken auf Abruf:** Der Spielstand bleibt so klein wie bisher. Sind die Strecken darin für den gewählten Zoom zu grob, holt die Karte für die Fahrzeuge im Bild das Stück der nächsten fünf Minuten genau nach. Das trifft eigene Fahrzeuge erst bei Hunderten zugleich, Fahrzeuge des Verbunds und im Live-Leitstand auch einzelne auf langer Fahrt. Eine Anfrage gilt für bis zu 50 Fahrzeuge. Ein Fenster stellt immer nur eine zugleich und höchstens fünf in der Sekunde, bis alles im Bild genau ist, danach je Fahrzeug alle vier Minuten eine
- **Eigene Bremse:** Diese Anfragen zählen nicht zu den 100 Abfragen je zehn Sekunden, sondern haben ein eigenes Limit von 120 je Spieler
- **Anfahrten der Ehrenamtlichen:** Wachen, die ihre Wege noch nicht berechnet haben, merken sich bis zu 60 statt 24 Stützpunkte je Weg. Schon gespeicherte Wege bleiben, wie sie sind
- Eine Datenbankmigration gibt es nicht

## 0.149.0

- **Rollen für einzelne Rechte:** Der Bot legt nach dem Update von selbst 34 Rollen und die Überschrift „RECHTE“ an, je Abgleich höchstens zehn. Niemand bekommt sie automatisch
- **Vorsicht bei zwei Rollen:** „Alle Rechte“ ist der volle Administrator, und mit „Rollen verwalten“ kann jemand alle darunter vergeben
- **Platz:** Discord erlaubt 250 Rollen je Server. Ab 235 legt der Bot keine weiteren für Rechte und Verbünde an
- **Rechte des Bots:** Er kann nur vergeben, was er selbst hat. Als Administrator hat er alles, sonst fehlen einzelne Rollen
- **Abschalten:** Im Admin-Bereich bei Discord unter „Rollen und Rechte“
- Eine Datenbankmigration gibt es nicht

## 0.148.0

- **Emojis und Sticker für Discord:** Der Bot lädt 250 Emojis (200 feste, 50 bewegte) und 29 Sticker selbst hoch. Für alle braucht der Server Boost-Stufe 3, sonst kommen nur so viele, wie Plätze frei sind. Discord bremst das Hochladen, es kann einige Stunden dauern. Es läuft im Hintergrund, Tickets und Rollen warten nicht darauf
- **Rechte des Bots:** Er braucht „Ausdrücke erstellen“. Als Administrator hat er es schon, sonst lade ihn über den Einladungslink noch einmal ein
- **Beschreibung, Banner und Bild hinter der Einladung:** Sind sie auf dem Server noch leer, füllt der Bot sie jetzt von selbst, sofern „Der Bot stellt Aussehen und Einstellungen des Servers ein“ an ist. Was schon dasteht, bleibt
- **Servereigenschaften:** Der Bot versucht, fünf Eigenschaften ins Serverprofil einzutragen. Discord beschreibt dafür keinen Weg für Bots, deshalb kann es abgelehnt werden. Dann steht im Admin-Bereich ein Hinweis, und die fertigen Texte lassen sich dort kopieren
- **Abschalten:** Im Admin-Bereich bei Discord unter „Aussehen“
- Eine Datenbankmigration gibt es nicht

## 0.147.0

- **Chemieparks und große Flüsse:** Dafür liest der Server beim Update die Kartendaten einmal neu ein, so wie bei früheren neuen Ortsarten. Das dauert länger als ein gewöhnliches Update und lädt die Deutschlandkarte noch einmal herunter. Klappt das nicht, läuft das Spiel mit den bisherigen Orten weiter, und das nächste Update versucht es erneut. Solange die neuen Orte fehlen, entstehen die neuen Einsätze dort noch nicht
- **Woran sie erkannt werden:** Chemieparks, Chemiewerke und Raffinerien an ihren Angaben oder am Namen in OpenStreetMap, im Spiel genannt wird nur ein Name, der mit „Chemiepark“, „Chempark“ oder „Industriepark“ beginnt, Betriebe bleiben ohne Namen. Große Ströme wie Elbe und Rhein am Namen, andere Flüsse und Kanäle an ihrer Schifffahrtsklasse
- **Großlagen mit festem Ort:** Auch als globale Lage können sie von selbst beginnen. Ist `global.maxRoadKm` gesetzt, muss dafür eine Wache höchstens halb so weit entfernt liegen, bei 0 gilt keine Grenze
- **Geänderte Vorlagen:** Elf bestehende Vorlagen bekommen die neuen Orte dazu. Habt ihr die Orte einer davon selbst geändert, bleibt eure Fassung
- **Migration V210** läuft automatisch

## 0.146.0

- **Beladung im Alarmierungsmenü:** Zu den Regeln kommt nichts Neues dazu, es gelten dieselben wie beim Verladen im Fenster der Wache. Neu ist nur der Aufruf `PUT /api/v1/vehicles/{id}/equipment`
- Eine Datenbankmigration gibt es nicht

## 0.145.0

- **Discord-Rollen „Leitung“, „Moderation“ und „Support“ entfallen:** Der Bot gibt ihre Rechte und Kanäle an die Teamränge weiter und löscht die drei Rollen danach selbst. Das gilt auch für Kanäle, die du von Hand nur für eine dieser Rollen geöffnet hast. Die Namen und Rechte der Teamränge bleiben einstellbar
- **Protokolle auf Discord:** Alle Moderatoren, auch Test-Moderatoren, kommen in jeden Kanal unter „Protokolle“, auch in Kanäle, die du dort selbst angelegt hast. Damit lesen Test-Moderatoren in „ticket-protokoll“ auch den Verlauf geschlossener Discord-Tickets. Soll ein Kanal für einen Rang zu bleiben, verbiete ihm dort „Kanal ansehen“ ausdrücklich, dann fasst der Bot das nicht an
- **Vor dem Update kurz prüfen:** An den Rollen der Teamränge hängen jetzt Rechte. Hast du so eine Rolle jemandem von Hand gegeben, der nicht (mehr) zum Team gehört, nimm sie vorher weg
- **Gesperrte Kanäle:** Darf der Bot einen Kanal nicht bearbeiten, in dem eine der drei Rollen steht, bleiben diese Rollen bestehen, damit niemand ausgesperrt wird. Im Protokoll des Servers steht, welcher Kanal es ist. Gib dem Bot dort „Kanal ansehen“, „Kanal verwalten“ und „Berechtigungen verwalten“, dann räumt er beim nächsten Abgleich auf
- **Nur noch mit Verknüpfung:** Wem du eine der drei Rollen von Hand gegeben hast, ohne dass das Spielkonto verknüpft ist, der verliert den Zugang. Er verknüpft sein Konto und bekommt ihn über seinen Teamrang zurück
- **Migration V209** läuft automatisch

## 0.144.0

- **Freigegebene AAO-Vorlagen:** Name, Gruppe und Stichworte laufen beim Freigeben durch den Wortfilter. Freunde stehen nur zur Auswahl, wenn die Freundesliste eingeschaltet ist (`feature.friends`)
- **Ausbildungen vergeben:** `POST /api/v1/admin/players/{id}/trainings` nimmt jetzt eine Liste `trainings` statt einer einzelnen `training` an. Personal hinzufügen geht bis 500 Leute auf einmal
- **Migration V208** läuft automatisch

## 0.143.0

- **Reha:** Nach passenden Behandlungen gehen 60 % der Erwachsenen in die Reha (`clinic.rehabPercent`, 0 schaltet sie ab), sie dauert 60 Minuten (`clinic.rehabMinutes`) und bringt im Grundbetrag 120 Credits (`clinic.rehabCredits`), dazu kommen der Aufschlag der Fachabteilung und nach einer Fahrt `clinic.transferCredits`. Auf welche Krankheitsbilder und Diagnosen welche Reha folgt, steht in `seed/clinic-cases.json` unter `rehab`
- **Klinikgruppen:** `clinic.groupMax` (5) begrenzt, wie viele weitere Häuser für die Vorteile zählen, 0 schaltet die Gruppen ganz ab. Je Haus gelten `clinic.groupWalkIns` (5 %) und `clinic.groupSpeed` (2 %). Die Namen laufen durch den Wortfilter
- **Echte Marken:** Den Namen einer Klinikgruppe wählt der Spieler. Das Spiel selbst verwendet keine Namen oder Logos echter Klinikbetreiber
- **Eigene Gebäude und Erweiterungen:** Der Abschnitt „Klinikbetrieb“ kennt sechs neue Bereiche und das Feld „Mehr Credits für sie und die Reha in Prozent“ (`income`)
- **Vorhandene Häuser:** Die neuen Erweiterungen kommen bei `krankenhaus` und `bundeswehrkrankenhaus` dazu, soweit ihre Voraussetzung vorhanden ist. Was ihr geändert habt, bleibt
- **Migration V207** läuft automatisch

## 0.142.0

- **Notarzt-Rendezvous:** Unter „System“ → „Transport“ lässt es sich abschalten (`transport.rendezvous`). Dort stehen auch, wie viele Minuten der Notarzt mindestens noch brauchen muss (`transport.rendezvousMinutes`, Vorgabe 4), und die Dauer des Umsteigens (`transport.rendezvousSeconds`, Vorgabe 45)
- **Last:** Für einen Vorschlag fragt der Server den Routing-Dienst bis zu 25-mal. Das geschieht nur, wenn jemand die Akte eines passenden Patienten öffnet
- **WLF-K und AB-Kranzubehör:** Neu sind die Funktionen `FWLADEKRAN` und `KRANZUB`. Der Feuerwehrkran erfüllt `FWLADEKRAN` mit. Bei drei vorhandenen Einsätzen ersetzt `FWLADEKRAN` die bisherige Anforderung `KRAN`: `h2-baum-wohnhaus`, `fw64-auto-rollt-weiher` und `fw64-kuh-schwimmbecken`
- **Migrationen V205 und V206** laufen automatisch

## 0.141.0

- **Discord wiederherstellen:** Der Bot holt Mitglieder, die zugestimmt haben, auf Knopfdruck auf einen anderen Server. Dafür muss das Client-Secret hinterlegt sein. Im Entwicklerportal ist nichts zu ändern, die nötige Berechtigung `guilds.join` fragt das Spiel selbst an
- **Nicht rückwirkend:** Wer schon verknüpft ist, muss einmal neu zustimmen. Das Spiel fragt diese Spieler höchstens dreimal, im Abstand von `discord.reminderDays`
- **Immer derselbe Bot:** Die Zustimmungen gelten nur für diese Anwendung bei Discord. Den Token und das Client-Secret darfst du zurücksetzen, die Anwendung aber nicht löschen. Schütze dein eigenes Discord-Konto mit einem zweiten Faktor
- **Verlassen löst die Verknüpfung:** Der Bot bemerkt das nur mit dem „Server Members Intent“ und nur, solange er läuft. Ohne das Recht „Audit-Log anzeigen“ kann er Rauswürfe nicht erkennen und löst dann nichts
- **Abschalten:** `discord.restore` und `discord.unlinkOnLeave`, die Grenze für einen Angriff ist `discord.attackLeaves` (15 in einer Stunde), alle unter „System“ → „Discord“
- **Datenbank schützen:** In `discord_links.refresh_token` liegen die Zustimmungen. Sicherungen gehören deshalb wie bisher nicht in fremde Hände
- **Datenschutzerklärung:** Der Abschnitt zu Discord nennt die Erlaubnis von selbst. Eine eigene Fassung ergänzt du bitte von Hand
- **Migration V204** läuft automatisch

## 0.140.0

- **Wartung und Pannen:** Beides lässt sich unter „System“ → „Funktionen“ zusammen abschalten (`feature.maintenance`). Kilometer, Dauer und Häufigkeit stehen unter „System“ → „Wartung und Pannen“ (`maintenance.*`)
- **Wie oft:** Eine Wartung steht nach 1.000 Kilometern an, eine Panne trifft 0,3 % der Anfahrten über einer Minute, bei überfälliger Wartung fünfmal so viele. Nach dem Update beginnen alle Fahrzeuge bei 0 Kilometern
- **Migration V203** läuft automatisch

## 0.139.0

- **Brandwache und Nachschau:** Beides lässt sich unter „System“ → „Funktionen“ zusammen abschalten (`feature.fireWatch`). Zeiten, Häufigkeit und Credits stehen unter „System“ → „Brandwache und Nachschau“. Als größerer Brand gilt ein Feuer ab 420 Sekunden Einsatzdauer (`watch.minSeconds`)
- **Wie oft:** Nach 30 % der größeren Brände ohne Brandwache steht eine Nachschau an (`watch.checkPercent`), bei 12 % davon flammt das Feuer wieder auf (`watch.flarePercent`). Mit 0 kommt das jeweils nie vor. Wer gerade nicht spielt, bekommt keine Nachschau
- **Migration V202** läuft automatisch

## 0.138.0

- **Voranmeldung und Abmeldung:** Beides lässt sich unter „System“ → „Funktionen“ zusammen abschalten (`feature.preannounce`) und braucht den Klinikbetrieb. Unter „System“ → „Klinikbetrieb“ stehen die Dauer der Übergabe bei freiem Bereich (`announce.handoverPercent`, 50 %) und in einer abgemeldeten Klinik (`announce.forcedPercent`, 200 %) sowie der Aufschlag (`announce.bonusPercent`, 5 %)
- **Häufigkeit der Abmeldungen:** Im Schnitt meldet sich jede Klinik 0,3-mal am Tag ab (`announce.closuresPerDay`), für 45 Minuten (`announce.closureMinutes`). Mit 0 melden sich Kliniken nie von selbst ab, von Hand geht es weiter. Es trifft nur Häuser, deren Besitzer oder Verbund zuletzt gespielt hat und in der Nähe ausweichen kann
- **Migration V201** läuft automatisch

## 0.137.0

- **Wachbesetzung:** Abschalten lässt sie sich unter „System“ → „Funktionen“ (`feature.stationCover`). Unter „System“ → „Spielablauf“ stehen die Minuten, nach denen eine Wache als leer gilt (`cover.minMinutes`, 5), und die größte Entfernung der aushelfenden Wache (`cover.maxKm`, 30). Nach dem Abschalten fahren die Fahrzeuge innerhalb einer halben Minute heim
- **Kein eigener Bereitstellungsraum verbraucht:** Eine besetzte Wache zählt nicht zu den Räumen, die ein Spieler einrichten darf
- **Migration V200** läuft automatisch

## 0.136.0

- **Einsatzbereitschaft:** Abschalten lässt sie sich unter „System“ → „Funktionen“ (`feature.restock`), die Zeiten stehen unter „System“ → „Einsatzbereitschaft“. Feuerwehrfahrzeuge füllen nur nach Einsätzen ab 300 Sekunden Dauer auf, nach Brandwachen und Brandschutzerziehung nie (`restock.minSeconds`). Mit 0 Minuten fällt ein Arbeitsschritt ganz weg. Wird die Funktion abgeschaltet, arbeiten laufende Fahrzeuge noch zu Ende, neue kommen nicht dazu
- **Sofort einsatzbereit machen:** „Auf Status 2 setzen“ im Live-Leitstand und die Massenaktion dazu beenden die Arbeit sofort
- **Ansteckende Krankheitsbilder** sind in `seed/patient-conditions.json` mit `infectious` gekennzeichnet
- **Einsatzberichte:** Sie zeigen Einsätze, solange sie gespeichert sind, also bis zu 12 Monate. Die Zeit des Ausrückens gibt es erst für Einsätze ab diesem Update
- **Migration V199** läuft automatisch

## 0.135.1

- **Sprachkanäle fürs Team auf Discord:** Der Bot legt in der Teamzentrale vier Sprachkanäle an, die nur Leitung, Moderation und Support sehen und betreten. Auf eingerichteten Servern kommen sie wenige Minuten nach dem Update von selbst dazu, wenn er Kanäle und Rollen verwalten und Sprachkanäle betreten darf. Kanäle, die ihr löscht, bleiben weg, bis ihr unter „Bot und Aufbau“ die Einrichtung noch einmal startet, etwa mit „Nur ergänzen“. Wurde die Teamzentrale selbst gelöscht, kommen sie ebenfalls erst damit
- **Zuständige Leitstelle:** Bei „Automatisch die nächste“ zählt eine neue Leitstelle ab ihrer Fertigstellung, nicht erst mit dem ersten ausgebildeten Disponenten. Bis dahin übernimmt die nächste besetzte Leitstelle die Arbeit
- **Keine Punkte für Gespräche im Team:** Vom Bot angelegte Sprachkanäle, die nur das Team sieht, zählen nicht mehr für die Stufen auf Discord. Bei Nachrichten war das schon so
- Eine Datenbankmigration gibt es nicht

## 0.135.0

- **Psychiatrie und Kinderstation:** Das Update ergänzt die neuen Erweiterungen in eurem bestehenden Krankenhaus. Eigene Erweiterungen mit demselben Schlüssel bleiben, wie sie sind. Ohne die Erweiterung Pädiatrie kommen Kinderstation und Kinder- und Jugendpsychiatrie nicht dazu
- **Anteil der Kinder:** `patients.childShare`, Vorgabe 12 Prozent der weiteren Verletzten. Mit 0 gibt es Kinder nur bei Einsätzen, die für sie gemacht sind. Auf Baustellen, in Betrieben, bei der Polizei und bei der Bundeswehr kommen keine Kinder zufällig dazu
- **Ältere Patienten:** Wer vor dem Update verletzt wurde, hat kein Alter, die Anzeige lässt es weg
- **Neue Anhänger der Feuerwache:** AL 18, FwA CO2, FwA SWW 500 und FwA TSA stehen auf allen Anhänger-Stellplätzen, auf denen auch der Anhänger der Jugendfeuerwehr erlaubt ist. Der Anhänger für Schläuche heißt „Schlauchtransportanhänger (STA)“, außer ihr habt ihn umbenannt
- **Migration V198** läuft automatisch

## 0.134.0

- **Zufällig gemischte Einsätze:** Es gilt das Recht „Einsätze erstellen“ im Live-Leitstand, jeder Auftrag steht im Audit-Log. Höchstens 200 Einsätze je Spieler und 2000 je Auftrag. Die Anleitung steht im [Admin-Handbuch](ADMIN-HANDBUCH.md) unter „Viele verschiedene Einsätze auf einmal“
- **Wer leer ausgeht:** Spieler ganz ohne Wache zählen gar nicht erst zu den Empfängern. Hat jemand eine Wache, aber keine passenden Fahrzeuge, steht unter „Erstellte Einsätze“ „ohne Ergebnis“ mit einem Grund
- **Arbeitsspeicher:** Die Übersicht zeigt jetzt den wirklich belegten Speicher des Servers, ohne den Zwischenspeicher von Linux
- Eine Datenbankmigration gibt es nicht

## 0.133.0

- **Neue Arten echter Wachen:** Dafür liest der Server beim Update die Kartendaten einmal neu ein, so wie bei früheren neuen Ortsarten. Das dauert länger als ein gewöhnliches Update und lädt die Deutschlandkarte noch einmal herunter. Klappt das nicht, läuft das Spiel mit den bisherigen Orten weiter, und das nächste Update versucht es erneut
- **Woran die Wachen erkannt werden:** an ihren Angaben in OpenStreetMap, sonst am Namen oder Betreiber. Kasernen, Kampfmittelräumdienste und Abschleppdienste erscheinen ohne Namen

## 0.132.0

- **Discord-Zugang fürs Team:** Wer im Spiel Tickets lesen darf und sein Discord-Konto verknüpft hat, bekommt auf Discord von selbst die Rolle „Support“. Damit sind Tickets und Teambereich zu sehen. Die Rolle kommt wenige Minuten nach dem Update oder nach der Beförderung und geht wieder, wenn das Recht oder die Verknüpfung wegfällt. Rollen, die ihr von Hand vergeben habt, fasst der Bot nicht an. „Moderation“ und „Leitung“ vergebt ihr weiter selbst
- **Wenn jemand trotzdem nichts sieht:** Prüfe, ob das Konto verknüpft ist, ob der Teamrang das Recht „Tickets lesen“ hat und ob auf Discord die Rolle des Bots über „Support“ steht. Abschalten lässt sich das unter „System“ → „Funktionen“
- **Messung im Ticket:** Gerät und Messung stehen jetzt auch auf Discord unter der Nachricht, mit der sie kamen, solange nur der Spieler selbst und das Team mitlesen. Sind weitere Spieler am Ticket, entfernt der Bot die Angaben aus dem Kanal. Am Ticket im Admin-Bereich steht der neueste Stand
- **Flughafenfeuerwehr:** Die Grenze „nur in jedem 10. Gebäude“ entfernt das Update auch aus eurem bestehenden Spiel. Wollt ihr sie zurück, steht sie im Inhalte-Editor bei der Erweiterung
- **Migration V197** läuft automatisch

## 0.131.0

- **Personal verlegen:** Die Bearbeitungsgebühr je Person stellst du unter „Wirtschaft“ → „Kosten“ ein (Vorgabe 150 Credits). Abschalten lässt sich die Funktion unter „System“ → „Funktionen“
- Eine Datenbankmigration gibt es nicht

## 0.130.0

- **Bagger und Stapler auf Tieflader:** Der Server stellt Kettenbagger, Schreitbagger und Geländestapler der Spieler nach dem Update von selbst um, jedes, sobald es auf seiner Wache steht. Alle fünf Minuten schaut er nach
- **Einstellen:** Ein Fahrzeug gibt es nur noch auf dem Tieflader, solange im Inhalte-Editor ein aktiver Anhänger mit `carries` und seinem Schlüssel steht. Schaltest du den Anhänger ab, lässt sich das Fahrzeug wieder einzeln kaufen
- **Migration V196** läuft automatisch

## 0.129.0

- **Neujahrsgruß:** Kommt am 1. Januar um 0:00 Uhr deutscher Zeit als Pop-up und auf Discord. Das Update muss vorher installiert sein. War der Server um Mitternacht aus, holt er den Gruß bis zum 3. Januar nach
- **Migration V195** läuft automatisch

## 0.128.0

- **Wenn ein Spieler Ruckeln meldet:** Lass ihn unter „Einstellungen“ → „Karte und Grafik“ auf „Ruckeln messen“ drücken und das Ergebnis als Ticket schicken. Wie ihr die Werte lest, steht im Admin-Handbuch bei den Tickets
- **Datenschutzerklärung:** Der Punkt „Tickets“ nennt jetzt auch das Ergebnis der Messung. Gemessen wird nur im Browser, gespeichert wird es erst mit dem Ticket
- Eine Datenbankmigration gibt es nicht

## 0.127.0

- **Rechte aufgeteilt:** Aus 24 Rechten werden 62, geordnet nach Bereichen. Jeder Rang bekommt beim Update alles, was in seinen bisherigen Rechten steckte. Schau danach einmal unter „Team und Rechte“ durch, welcher Rang nur ansehen soll
- **Antwortvorlagen für Tickets:** Dafür gibt es ein eigenes Recht. Ab Werk haben es die Ränge, die Tickets und Inhalte bearbeiten durften
- **Teamkonten löschen:** Der Knopf steht unter „Team und Rechte“, die Seite hat nur der Owner. In der Spielerakte geht es wie bisher mit dem Recht „Konten löschen“, dort nur bei niedrigerem Rang. Das eigene Konto löscht hier niemand. Gelöschtes kommt nur aus einem Backup zurück. Was das Konto im Team geändert hat, bleibt im Audit-Log
- **Instagram mit „Unified login“:** Schlüssel neuer Apps bei Meta gelten für `graph.facebook.com`. Beschränkst du ausgehende Verbindungen, gib diese Adresse frei. Verlängern lässt sich ein solcher Schlüssel nicht, mit dem Ablaufdatum „Nie“ ist das auch nicht nötig
- **Migration V193 und V194** laufen automatisch

## 0.126.0

- **Löschen nach 12 Monaten:** Jede Nacht um 3:23 Uhr löscht der Server beendete Einsätze und Buchungen, die älter sind. Die Frist steht unter „System“, „Aufräumen“ in Monaten: 0 schaltet das Löschen ab, sonst gelten mindestens 3. Gelöschtes kommt nur aus einem Backup zurück
- **Was bleibt:** Summen für Laufbahn, Auszeichnungen und Verbünde sowie Kaufbuchungen, solange es das Gebäude, das Fahrzeug oder die Ausrüstung gibt. Offene Einsätze löscht der Server nie, ebenso keine, die noch ein Fahrzeug oder einen abgestellten Behälter haben
- **Teamzentrale auf Discord:** Der Bot legt den Bereich auf eingerichteten Servern beim nächsten Durchlauf selbst an, wenn er Kanäle und Rollen verwalten darf. Abschalten: „Server und KI“, „Discord“, „Kanäle und Texte“. Kanäle, die ihr löscht, bleiben weg, bis ihr unter „Bot und Aufbau“ „Nur ergänzen“ wählt
- **Datenschutzerklärung:** Der Abschnitt „Wie lange wir Daten behalten“ nennt die Frist. Ist das Löschen abgeschaltet, fehlt der Satz
- **Migration V192** läuft automatisch

## 0.125.0

- **Neu in den Spieldaten:** Fahrzeugtypen „KdoW RD“, „SEF“ und „Wünschewagen“ für Rettungswachen, dazu zwölf Einsatzvorlagen, deren Schlüssel mit `rd125-` beginnen. Alles lässt sich unter „Inhalte“ ändern oder abschalten
- **Schon übernommene Wachen** bekommen die Fahrzeuge nicht nachträglich. Wer sie möchte, kauft sie dazu

## 0.124.0

- **Frage nach technischen Daten erneut senden:** Auf der Seite eines Spielers im Reiter „Technische Daten“ steht der Knopf „Frage erneut senden“. Er geht bei Spielern, die abgelehnt, nicht geantwortet oder nur dem früheren Text zugestimmt haben. Spielt jemand gerade, erscheint die Frage sofort, sonst beim nächsten Besuch
- **Stand der Frage:** Im Reiter steht, ob der Spieler sie schon gesehen und wann er zuletzt geantwortet hat. Bis zu einer neuen Antwort gilt die alte, ein Nein bleibt also ein Nein
- **Recht:** Nötig ist dasselbe Recht wie für Nachrichten an Spieler. Jede gesendete Frage steht im Protokoll
- **Datenschutzerklärung:** Der Abschnitt zu den technischen Daten sagt jetzt auch, dass das Team einzelne Spieler noch einmal fragen kann
- **Migration V191** läuft automatisch

## 0.123.2

- **Wochencode nur mit Verknüpfung:** Nach dem Update nimmt das Spiel Wochencodes nur noch von Konten an, die mit Discord verknüpft sind, auch den laufenden. Den Haken „Nur mit verknüpftem Discord-Konto einlösen“ setzt das Update für euch. Ihr findet ihn unter „Server und KI“ → „Discord“ → „Wochencode“
- **Nachricht auf Discord:** Der Bot ergänzt den Hinweis in der Nachricht zum laufenden Code, ohne noch einmal jemanden zu benachrichtigen
- **Schon eingelöste Codes** bleiben gültig, niemand verliert Credits
- **Migration V190** läuft automatisch

## 0.123.1

- **Ankündigung globaler Lagen:** Der Bot meldet jede geplante Lage einmal im Kanal der Großschadenslagen, sobald ihre Vorlaufzeit beginnt („Bereitstellungsraum so viele Stunden vor Beginn offen“ in den Spieleinstellungen). Bisher meldete er nur das erste Öffnen eines Raums. Ein Raum, der dauerhaft steht und für mehrere Lagen dient, blieb deshalb stumm. Im Spiel öffnet sich dazu ein Fenster. Ohne Vorlaufzeit (0 Stunden) oder ohne Raum gibt es wie bisher nur die Meldung zum Beginn
- **Schon geplante Lagen** werden nach dem Update ebenfalls angekündigt
- **Updates zu Zeiten mit vielen Spielern:** Der Installer wartet bis zu 10 statt 3 Minuten auf das Spiel und wiederholt die Prüfungen danach bis zu 3 Minuten lang. Stürzt das Spiel beim Start viermal ab, bricht er sofort ab. Das gilt schon für das Update auf diese Version. Scheitert eins trotzdem, steht der Grund in der Meldung
- **Migration V189** läuft automatisch

## 0.123.0

- **Bewerbungen für das Team:** sind nach dem Update sofort möglich, ab 16 Jahren und mit 30 Tagen Wartezeit nach einer Entscheidung. Gesucht sind zu Beginn Support, Moderation, Inhalte, Grafik sowie Events und Community, „Technik“ ist vorbereitet, aber nicht offen. Alles ändert ihr unter „Bewerbungen“ → „Formular“
- **Wer sie liest:** das neue Recht „Bewerbungen“ haben zu Beginn Owner, Co-Owner, Admin-Leitung, Admin und die Leitungen von Moderation, Support, Community und Inhalten. Ändern unter „Team und Rechte“
- **Teamrang:** Eine Zusage vergibt keinen Rang, das macht nur der Owner, auch direkt in der angenommenen Bewerbung
- **Link für Discord:** Hängt an die Adresse des Spiels `/?bewerben` an, dann öffnet sich gleich das Formular
- **Datenschutz:** Die eingebaute Datenschutzerklärung nennt die Bewerbungen. Habt ihr einen eigenen Text eingetragen, ergänzt ihn. Bewerbungen löscht das Spiel 180 Tage nach der Entscheidung, unentschiedene 180 Tage nach dem Absenden. Im Audit-Log bleibt nur, wer wann entschieden hat
- **Migration V188** läuft automatisch

## 0.122.0

- **Wochencode auf Discord:** Kurz nach dem Update legt der Bot im Bereich „Mitmachen“ den Kanal „wochencode“ an und stellt den ersten Code hinein. Danach kommt freitags um 18 Uhr ein neuer, frühestens drei Tage nach dem letzten. Er bringt 10.000 Credits und benachrichtigt die Rolle für Events. Alles ändert ihr unter „Server und KI“ → „Discord“ → „Wochencode“
- **Kanal gelöscht?** Der Bot legt ihn nicht von selbst neu an, dann kommt auch kein neuer Code. Mit „Nur ergänzen“ unter „Bot und Aufbau“ entsteht er wieder, kurz darauf steht ein neuer Code darin. Der Hinweis steht auch auf der Seite „Wochencode“
- **Weitergegebene Codes:** Wer den Code kennt, kann ihn einlösen, auch ohne auf eurem Discord zu sein. Wollt ihr das nicht, setzt den Haken „Nur mit verknüpftem Discord-Konto einlösen“
- **Hinweis im Spiel:** Der Streifen oben und der Punkt „Discord“ in der Leiste erscheinen nur, solange der Bot verbunden ist oder ein Code gilt. Das Fenster „Komm zu uns auf Discord“ kommt wie bisher alle sieben Tage, einstellbar unter „Spieleinstellungen“ → „Start“
- **Migration V187** läuft automatisch

## 0.121.0

- **Markierungen im Forum:** Sie entsprechen den Tags der Forenkanäle auf Discord und werden in beide Richtungen abgeglichen: Name, Emoji, Reihenfolge, „nur Team“ und die Pflicht, eine zu wählen. Höchstens 20 je Bereich und 5 je Thema, mehr erlaubt Discord nicht
- **Beim ersten Abgleich nach dem Update** führt der Bot beide Seiten zusammen: Tags, die eure Kanäle schon haben, bleiben und kommen ins Forum. Dazu kommen Vorschläge für die Bereiche „Fragen und Hilfe“, „Ideen und Vorschläge“, „Fehler melden“ und „Verbünde“, falls sie noch so heißen. Bei gleichem Namen gilt die Fassung aus dem Web. Was ihr nicht wollt, löscht ihr unter „Kommunikation“ → „Forum“
- **Rechte des Bots:** Für die Tags braucht er im Forenkanal „Kanal verwalten“, zum Vergeben und Schließen „Threads verwalten“. Fehlt etwas, steht es beim Bereich
- **Schließen mit Bestätigung:** `/beitrag-fertig` sehen auf Discord alle, die Mitglieder in eine Pause schicken dürfen. Wer das sonst noch darf, stellt ihr in den Servereinstellungen unter „Integrationen“ ein. Frage, Rücknahme und ein Schließen durch das Team stehen im Protokoll. Löscht jemand auf Discord die Nachricht mit der Frage, ist sie ohne Eintrag zurückgezogen
- **Migration V186** läuft automatisch

## 0.120.0

- **Geländestapler auf Tieflader:** Preis, Zugfahrzeuge und Ausbildung ändert ihr unter „Inhalte“. Der Umbau eines vorhandenen Staplers kostet den Unterschied zwischen den Preisen von Anhänger und Stapler
- **Ruhigeres Protokoll:** Trennt ein Browser die Verbindung, etwa beim Neuladen, steht das nicht mehr als „Unerwarteter Fehler“ im Protokoll. Was dort jetzt noch so heißt, solltet ihr euch ansehen
- **Migration V185** gibt dem neuen Anhänger seine Plätze am Ortsverband. Eigene Änderungen an den Erweiterungen bleiben

## 0.119.1

- **Schutz vor Speichermangel:** Ein Spielstand enthält höchstens rund 60.000 Stützpunkte für eigene und ebenso viele für fremde Fahrzeuge, mindestens aber 40 je Fahrzeug. Vorher waren es bei Hunderten Fahrzeugen auf langen Strecken über 40 Megabyte je Abruf
- **Gleichzeitige Abrufe:** Bei 1 oder 2 Gigabyte Speicher für das Spiel (`APP_HEAP`) entstehen 2 oder 5 Spielstände auf einmal, bei 4 Gigabyte 10, nie mehr als 12. Alle anderen warten bis zu 20 Sekunden, danach fragt der Browser von selbst noch einmal. Im Protokoll steht dann „Zu viele Spielstände auf einmal gefragt“
- **So erkennt ihr Speichermangel:** Im Protokoll (Admin-Bereich, Seite „Server“, oder `leitstelle-live logs`) steht „Terminating due to java.lang.OutOfMemoryError“. Findet ihr das nach diesem Update noch, meldet es bitte
- **Keine Migration**

## 0.119.0

- **Neu in den Spieldaten:** Fahrzeugtyp TSF-L mit der Funktion „Tragkraftspritzenfahrzeug Logistik“ und sechs Einsatzvorlagen, deren Schlüssel mit `fw119-tsfl` beginnen. Alles lässt sich unter „Inhalte“ ändern oder abschalten
- **Anhänger und Rollcontainer:** 16 Anhänger und 11 Rollcontainer nennen das TSF-L zusätzlich als Zugfahrzeug oder Träger. Eure eigenen Änderungen daran bleiben erhalten
- **Schon übernommene Wachen** behalten ihr TSF, auch wenn in der Liste „TSF-L“ stand. Wer das neue Fahrzeug möchte, kauft es dazu
- **Migration V184** läuft automatisch

## 0.118.0

- **Plugin für das Stream Deck:** Es liegt im Installer und steht nach dem Update unter `/streamdeck/leitstelle-live.streamDeckPlugin` bereit. Spieler laden es in den Einstellungen unter „Stream Deck“ herunter, ihr müsst nichts einrichten
- **Abschalten:** im Admin-Bereich bei den Einstellungen, „Stream Deck“
- **Sicherheit:** Ein Gerät bekommt gegen einen Code, der zehn Minuten und nur einmal gilt, einen eigenen Schlüssel. Damit sieht es den Stand für die Tasten und löst Tastendrücke im geöffneten Spiel aus, mehr nicht. Ein neues Passwort oder eine Sperre beendet die Verbindung, ebenso 180 Tage ohne Benutzung
- **Datenschutzerklärung:** ein neuer Abschnitt „Stream Deck“, solange die Funktion eingeschaltet ist
- **Elgato Marketplace:** Das Plugin ist dort nicht eingetragen. Dafür bräuchtet ihr ein eigenes Konto bei Elgato, nötig ist es nicht
- **Migration V183** läuft automatisch

## 0.117.0

- **Erinnerung nach Pause:** Der Bot schreibt allen verknüpften Spielern nach 5 Tagen ohne Spiel eine Direktnachricht. Das ist nach dem Update sofort eingeschaltet. Tage, Texte und Schalter stehen im Admin-Bereich bei Discord unter „Erinnerung nach Pause“
- **Nach dem Update** bekommen auch alle eine Nachricht, die schon länger weg sind. Der Bot verschickt höchstens zwei in der Minute und nur von 10 bis 20 Uhr, damit Discord ihn nicht für Werbung hält. Lehnt Discord etwas ab, wartet er eine Stunde
- **Nicht angeschrieben** werden gesperrte Spieler, Social-Media-Accounts und alle, die die Erinnerung abgeschaltet haben
- **Datenschutzerklärung:** Der Abschnitt zu Discord nennt die Erinnerung, solange sie eingeschaltet ist
- **Migration V182** läuft automatisch

## 0.116.0

- **Neu in den Spieldaten:** Motorrettungsboot auf Anhänger (Funktion „MRB“, zählt auch als Rettungsboot), vier Einsätze dafür und drei Betreuungseinsätze für die Feuerwehr
- **GW-Bt auf Feuerwachen:** freigeschaltet durch „Verpflegungsdienst“. Das Motorrettungsboot kommt mit „Wasserrettung“ und „Wasserwacht“. Eigene Änderungen an diesen Erweiterungen bleiben erhalten. Habt ihr eine davon gelöscht, sind die Fahrzeuge dort ohne Ausbau zu kaufen, bis ihr sie im Admin-Bereich einer anderen zuordnet
- **„Echte Wache übernehmen“** erkennt GW-Bt, GW-V, GW-WR und MRB auf Feuerwachen. Offene Tickets dazu könnt ihr nach dem Update schließen
- **Migration V181** läuft automatisch

## 0.115.0

- **Bergwacht an Rettungswachen:** neue Erweiterung mit allen Fahrzeugen der Bergrettung und vier eigenen Stellplätzen. Preis, Bauzeit und Fahrzeuge ändert ihr im Admin-Bereich bei der Rettungswache. Gibt es dort schon eine Erweiterung mit dem Schlüssel „bergwacht“, bleibt sie unverändert. Prüft dann, ob sie die Bergfahrzeuge freischaltet, sonst lassen sie sich auf jeder Rettungswache ohne Ausbau kaufen
- **Neu in den Spieldaten:** Fahrzeug „Schneemobil“ und sechs Einsätze bei Schnee und Glätte
- **„Echte Wache übernehmen“** versteht „Bergwacht:“ als Überschrift
- **Lehrgänge:** Seil und Winde, Suchhundeführung, Höhlenrettung und Drohnenpilot gibt es auch an der Rettungsdienstschule
- **MZF des Sanitätsdienstes** gibt es auch auf Rettungswachen. Offene Tickets zum MZF auf einer Rettungswache könnt ihr nach dem Update schließen
- **Migration V180** läuft automatisch

## 0.114.0

- **Technische Daten je Spieler:** Auf der Seite eines Spielers gibt es den Reiter „Technische Daten“ mit allen gespeicherten Geräten. Nötig ist das Recht „Spieler ansehen“. Hat der Spieler nicht zugestimmt oder fragt das Spiel gerade nicht, steht dort der Grund
- **Neue Zustimmung:** Bisher hieß es in der Frage, das Team sehe nur Zahlen über alle zusammen. Wer schon zugestimmt hat, wird deshalb noch einmal gefragt. Bis dahin zählen seine Geräte nur in den Statistiken mit und fehlen auf seiner Seite
- **Datenschutzerklärung:** Der erzeugte Text ist angepasst. Habt ihr einen eigenen Text veröffentlicht, ergänzt dort vor dem Update, dass das Team die Daten beim Konto mit dem Spielernamen sieht
- **Folgelehrgang oder Heimfahrt:** Personal kann nach einem Lehrgang gleich an der Schule weiterlernen. Preise, Dauer und Zahl der Lehrsäle gelten wie bei jedem anderen Lehrgang, neue Einstellungen gibt es dafür nicht. Beendet ihr Lehrgänge von Hand, beginnen gewählte Folgelehrgänge ebenfalls sofort
- **Migrationen V178 und V179** laufen automatisch

## 0.113.0

- **Technische Daten der Geräte:** Jeder Spieler wird einmal gefragt, ob das Spiel Grafikkarte, Prozessorkerne, Arbeitsspeicher und Ähnliches speichern darf. Ohne Ja wird nichts gespeichert. **Die Frage erscheint erst, wenn ihr die Datenschutzerklärung veröffentlicht habt:** im Admin-Bereich unter „Impressum und Datenschutz“, Haken ganz unten
- **Auswertung:** „Statistiken“ → „Geräte“ zeigt, womit gespielt wird und wo es ruckelt, ohne Namen von Spielern
- **Abschalten:** „Spieleinstellungen“ → „Funktionen“ → „Spieler um technische Daten ihrer Geräte bitten …“. Dann fragt das Spiel niemanden mehr und nimmt nichts mehr an. Gespeichertes bleibt noch höchstens 180 Tage, zurücknehmen können die Spieler weiterhin
- **Datenschutzerklärung:** Der erzeugte Text bekommt dazu einen eigenen Abschnitt. Habt ihr einen eigenen Text veröffentlicht, ergänzt ihn vor dem Update selbst oder schaltet die Frage bis dahin ab, denn sie kommt dann sofort
- **Zurücksetzen:** Wer beim Zurücksetzen des Spiels die Protokolle löscht, löscht auch die gespeicherten Geräte. Die Antworten der Spieler bleiben
- **Migration V177** läuft automatisch

## 0.112.1

- **Prüfung des ganzen Spiels:** Leistung, Sicherheit und Fehler. Es gab keine Lücke, über die jemand an fremde Konten, Daten oder Credits kam. Neue Funktionen sind nicht dabei
- **Globale Lagen:** Der Server hat bei jeder Änderung die kompletten Strecken aller beteiligten Fahrzeuge gelesen. Das passiert nur noch, wo sie gebraucht werden. Vereinfachte Strecken für die Karten der anderen bleiben im Speicher, höchstens 50 MB
- **Antwortet der Routing-Dienst nicht,** laufen Aufträge und Live-Verbindungen jetzt trotzdem weiter. Sie haben eigene Threads
- **Sicherheit:**
  - Ein Beitrag mit sehr vielen eckigen Klammern konnte die öffentlichen Forenseiten ausbremsen
  - Bei Werbeaktionen ließ sich die KI häufiger befragen, als die Grenze je Stunde erlaubt
  - Gesperrte Adressen verlieren auch schon offene Live-Verbindungen. Wird ein gemerktes Gerät abgemeldet, gilt das sofort auch für offene Fenster der Einsatzzentrale. Das Team ist von Adresssperren weiterhin ausgenommen
  - Namen mit eckigen Klammern können auf Discord keine Links mehr vortäuschen
- **Backup und Wiederherstellung:** `leitstelle-live backup` lässt nach einem Fehler keine halben Dateien mehr liegen. Bricht eine Wiederherstellung ab, startet das Spiel wieder, statt aus zu bleiben
- **Keine Migration**

## 0.112.0

- **Anhänger-Stellplätze im THW-Ortsverband:** Sechs neue Stufen mit zusammen zehn Plätzen, Preise und Bauzeiten wie in der Grundeinstellung der Feuerwache. Habt ihr sie dort geändert, passt sie hier von Hand an. Ihr ändert sie wie jede Erweiterung unter „Spielinhalte“ beim Gebäude „THW-Ortsverband“
- **Welche Anhänger passen:** Alle, die bei euch in einer Erweiterung des Ortsverbands schon einen festen Platz haben, auch selbst angelegte. Legt ihr später einen neuen Anhänger an, tragt ihn bei den Stellplätzen selbst ein
- **Eigene Änderungen bleiben:** Gibt es im Ortsverband schon eine Erweiterung, deren Schlüssel mit „thw-anhaenger-stellplatz“ beginnt, kommt nichts dazu. Dasselbe gilt, wenn dort keine Erweiterung mehr einen festen Platz für Anhänger hat
- **Migration V176** läuft automatisch

## 0.111.0

- **Einsatzlimit:** Das eigene Limit der Spieler zählt jetzt alle offenen Einsätze, bisher nur die, zu denen noch niemand alarmiert war. Wer eine Grenze gewählt hatte, behält die Zahl, sie greift aber früher. Die Grenze der Wachen bleibt gleich, die Anzeige im Spiel rechnet jetzt auch die Plätze aus Erweiterungen ein
- **Instagram auf Discord:** Unter „Server und KI“ → „Discord“ → „Instagram“ verbindet der Owner den eigenen Account mit einem Zugangsschlüssel. Die Schritte stehen dort und im [Admin-Handbuch](ADMIN-HANDBUCH.md#instagram-verbinden). Nach dem Update sind die Meldungen aus
- **Neue Rolle und neuer Kanal:** Den Kanal für Instagram legt der Bot nach dem Einschalten selbst an, die Rolle für die Benachrichtigung unter „Bot und Aufbau“ mit „Nur ergänzen“
- **Netzwerk:** Mit verbundenem Account ruft der Server `graph.instagram.com` auf, für Vorschaubilder die Server unter `cdninstagram.com` und `fbcdn.net`
- **Schlüssel:** Er steht wie der Token des Bots in der Datenbank und damit auch in Backups. „Trennen“ löscht ihn
- **Einsatzlauf:** Das Laufspiel schaltest du unter „System“ → „Spieleinstellungen“ → „Funktionen“ ab. Es läuft ganz im Browser, die Bestweite bleibt auf dem Gerät, Belohnungen gibt es keine
- **Migrationen V174 und V175** laufen automatisch

## 0.110.0

- **Funkrufnamen beim Übernehmen echter Wachen:** Die Namen aus der Liste durchlaufen den Wortfilter der Moderation wie jeder andere Name. Trifft er, nennt das Spiel den Namen, und der Plan beginnt erst nach einer Änderung
- **Bestehende Wachen:** Schon gekaufte Fahrzeuge behalten ihren Namen. Baupläne und vorgeplante Wachen von vor dem Update haben keine Funkrufnamen gespeichert, dort vergibt das Spiel sie weiter selbst
- **Audit-Log leeren:** Nur der Owner sieht den Knopf auf der Seite „Audit-Log“. Gelöschte Einträge kommen nur mit einem Backup zurück
- **Keine Migration**

## 0.109.0

- **Spenden mit PayPal:** Der Owner trägt unter „Betrieb“ → „Spendenseite“ Client-ID und Secret einer eigenen PayPal-App ein. Beim Einschalten prüft das Spiel beides bei PayPal. Die Spendenseite bleibt so lange geschlossen, bis ihr sie öffnet
- **Konto:** Für echte Zahlungen über diese Schnittstelle verlangt PayPal ein Geschäftskonto. Ob eine Privatperson damit freiwillige Spenden ohne Gegenleistung sammeln darf, klärt ihr vorher mit dem Kundendienst von PayPal
- **Was Spender sehen:** Auf der Bezahlseite steht der Name, den ihr eintragt. In der E-Mail und in der Kontoübersicht kann PayPal Namen und E-Mail-Adresse eures Kontos zeigen. Spendet euch vor dem Öffnen selbst einen kleinen Betrag von einem anderen Konto und seht nach
- **Testumgebung:** Mit den Zugangsdaten aus „Sandbox“ läuft alles ohne echtes Geld. Auf der Seite steht dann „Testbetrieb“
- **Rückkehr zur Seite:** Abgebucht wird erst, wenn der Spender nach der Bestätigung auf die Spendenseite zurückkommt. Schließt er vorher das Fenster, kommt kein Geld an, und der Vorgang verfällt bei PayPal nach einigen Stunden
- **Zurückgehaltene Spenden:** Meldet PayPal eine Spende als noch nicht gutgeschrieben, steht der Grund im Protokoll des Servers. Manchmal müsst ihr dann in eurem PayPal-Konto selbst etwas bestätigen
- **Zugriffsprotokoll:** Nginx schreibt bei Forum, Wiki, News und Spendenseite nur noch den Pfad mit, ohne den Teil nach dem Fragezeichen. Dort stünde sonst die Vorgangsnummer von PayPal
- **Nichts gespeichert:** Das Spiel führt keine Liste der Spenden, die findet ihr bei PayPal. Auch den Stand des Ziels tragt ihr weiter von Hand nach
- **Datenschutzerklärung:** Den Abschnitt zu PayPal ergänzt das Spiel von selbst, solange die Seite geöffnet und PayPal eingeschaltet ist. Bei einem eigenen Text ergänzt ihr ihn selbst
- **Netzwerk:** Der Server ruft `api-m.paypal.com` auf, in der Testumgebung `api-m.sandbox.paypal.com`. Beide müssen ausgehend erreichbar sein
- **Migration V173** läuft automatisch

## 0.108.0

- **Impressum und Datenschutzerklärung:** Das Spiel bringt jetzt beide Seiten mit, unter `/impressum` und `/datenschutz` der Domain des Spiels. Angaben, Vorschau und Veröffentlichen stehen unter „Betrieb“ → „Impressum und Datenschutz“, nur für den Owner. Nach dem Update sind beide Seiten noch leer und nicht erreichbar
- **Text zum Datenschutz:** Das Spiel schreibt ihn selbst, aus dem, was es speichert und welche Dienste eingeschaltet sind. Ihr tragt nur ein, wer den Server und die E-Mails betreibt. Ein eigener Text geht auch, passt sich dann aber nicht mehr an. Beides ist eine Vorlage und keine Rechtsberatung, lasst es prüfen
- **Links:** Alle Websites verlinken von selbst dorthin. Auf der Spendenseite zählen die bisher eingetragenen Adressen nur noch, solange die eigene Seite nicht veröffentlicht ist. Im Newsletter steht der Link zum Impressum, wenn das Feld „Angaben zum Betreiber“ leer ist
- **Löschen auf Wunsch:** Ein Spielerkonto löscht ihr wie bisher unter „Spieler“. Punkte und Name eines Mitglieds auf dem Discord-Server bleiben dabei stehen. Bittet jemand auch darum, löscht ihr die Zeile auf dem Server in der Datenbank: `DELETE FROM discord_members WHERE discord_id = KENNUNG;`
- **Suchmaschinen:** Beide Seiten bitten darum, nicht aufgenommen zu werden. Eine Garantie ist das nicht
- **Zurücksetzen des Spiels:** Die Angaben bleiben dabei erhalten, auch wenn ihr die Einstellungen zurücksetzt

## 0.107.2

- **Gebäudekomplex in sechs Stufen:** Die Stufen 2 bis 6 haben je 20 Plätze und Platz für 60 Leute. Ihr Preis richtet sich nach der ersten Stufe, ab Werk 750.000, 1.000.000, 1.250.000, 1.500.000 und 1.750.000 Credits. Die Bauzeit ist dieselbe wie bei der ersten. Preise und Plätze sind eigene Annahmen, ändern könnt ihr sie unter „Inhalte“ → „Gebäudetypen“ bei jeder Wache
- **Eigene Änderungen bleiben:** Habt ihr den Gebäudekomplex bei einer Wache entfernt, kommen dort auch keine Stufen dazu. Dasselbe gilt, wenn ihr dort schon eine Erweiterung mit dem Schlüssel „gebaeudekomplex-2“ bis „gebaeudekomplex-6“ angelegt habt
- **Migration V172** läuft automatisch

## 0.107.1

- **Einsätze nach einem Update:** Großlagen der Verbünde und globale Lagen beendet der Server beim ersten Start einer neuen Version nicht mehr. Das gilt schon für dieses Update. Alle übrigen Einsätze enden wie bisher, auch freigegebene und die aus Verbandsevents. Der Schalter unter „System“ → „Spieleinstellungen“ → „Updates“ bleibt derselbe
- **Zeit läuft weiter:** Während der Installation laufen Arbeit und Fristen der Großlagen weiter
- **Massenaktion „Offene Einsätze beenden“:** Von Hand gestartet beendet sie weiterhin auch Großlagen und globale Lagen

## 0.107.0

- **Feiertagseinsätze:** An jedem Feiertag im Kalender des Spiels gehört ab Werk ein Viertel aller neuen Einsätze dazu. Den Anteil ändert ihr unter „Spielinhalte“ → „Feiertage“, je Feiertag. Mit 0 gibt es keine. Dort seht ihr auch, welche Einsätze kommen können
- **Vier neue Feiertage:** Heilige Drei Könige (6. Januar), Vatertag, Pfingsten und St. Martin (10. und 11. November) haben eigene Deko, Figuren und Missionen. Alles lässt sich dort abschalten
- **Eigene Feiertagseinsätze:** Legt unter „Inhalte“ → „Einsätze“ eine Vorlage an und tragt bei „Saison“ genau den Namen des Feiertags ein. Vorhandene Vorlagen mit so einer Saison, zum Beispiel „Halloween“, kommen ab jetzt auch ohne Event an diesem Feiertag
- **Geänderte Feiertage:** Pläne, die ihr schon angepasst habt, bleiben und bekommen ebenfalls 25 Prozent. Der Winter hat ab Werk 0
- **Vergütung:** Feiertagseinsätze bringen etwas mehr Credits als vergleichbare Einsätze des Alltags. Sie lassen sich wie alle Vorlagen ändern
- **Fehler behoben, Events ohne Gebiet:** „So viel häufiger als sonst“ wirkte bisher nur bei Events mit Gebiet. Jetzt gilt es auch bundesweit. Prüft laufende Events, falls ihr dort zum Ausgleich hohe Werte eingetragen habt
- **Migration V171** läuft automatisch

## 0.105.0

- **Funkrufnamen werden einmal erneuert:** Beim ersten Start nach dem Update benennt der Server alle Fahrzeuge mit automatischem Namen neu. Namen, die Spieler selbst geschrieben haben, bleiben, ebenso alle beim THW. Muster, die ihr geändert habt, bleiben auch
- **Herkunft der Kennwörter:** Zusammengestellt nach öffentlich zugänglichen Listen auf funkfrequenzen01.de. Die Seite ist nicht amtlich, viele Kennwörter stammen aus der Zeit des Analogfunks, und Polizeidirektionen wurden seither neu zugeschnitten. Fehlt etwas oder ist es überholt, ändert ihr es unter „Texte und Symbole“ → „Funkrufnamen“ → „Kennwörter nach Ort“
- **Kennzahlen der Fahrzeuge:** Ergänzt sind Hessen, Rheinland-Pfalz und Bayern. Für Nordrhein-Westfalen und Niedersachsen waren die vorhandenen Angaben neuer, sie bleiben. Für die übrigen Länder nennt die Seite keine Kennzahlen je Fahrzeug
- **Mehr Stellplätze:** Die neuen Stufen übernehmen Preis, Bauzeit und erlaubte Typen von „Anhänger-Stellplatz 2“ und „Abrollbehälter-Stellplatz 2“, im FTZ von der ersten Stufe, auch wenn ihr diese geändert habt. Bei den Anhängern bringt eine Stufe zwei Plätze und kostet deshalb das Doppelte. Ändern könnt ihr sie unter „Inhalte“ → „Gebäudetypen“
- **Massenaktion „Alle Fahrzeuge auf Status 2“:** Einzelheiten stehen im [Admin-Handbuch](ADMIN-HANDBUCH.md#massenaktionen). Abbrechen oder rückgängig machen lässt sie sich nicht
- **Landeplatz am Krankenhaus:** Alle vorhandenen Krankenhäuser, auch die der Verbünde, bekommen die Erweiterung kostenlos. Preis (60.000 Credits) und Bauzeit (240 Minuten) sind eigene Annahmen. Beim Rückbau gibt es für den geschenkten nichts zurück, und beim Abriss des Hauses zählt ein Landeplatz nicht mit. Gebäude mit Betten, die ihr selbst angelegt habt, können Hubschrauber weiter ohne Ausbau anfliegen. Ändern könnt ihr das am Gebäudetyp
- **Tempo der Hubschrauber:** Die neuen Werte sind an den üblichen Reisegeschwindigkeiten der Muster ausgerichtet. Habt ihr das Tempo eines Hubschraubers selbst geändert, bleibt euer Wert. Hubschrauber, die beim Update in der Luft sind, beenden ihren Flug mit dem alten Tempo
- **Schulen auf der Karte:** Die echten Schulen kommen aus den Ortsdaten, die schon auf dem Server liegen. Neu einzulesen ist nichts. Schulen für Einsatzkräfte erkennt das Spiel am Namen
- **Migrationen V168 bis V170** laufen automatisch

## 0.104.0

- **Pop-ups mit Feedback-Frage:** Unter „Kommunikation“ → „Pop-ups“ hängt ihr eine Frage an, mit Sternen, Gesichtern, Skala, Ja oder Nein, eigenen Antworten oder Freitext. Einzelheiten stehen im [Admin-Handbuch](ADMIN-HANDBUCH.md#feedback-fragen)
- **Neuer Discord-Kanal „feedback“:** Der Bot legt ihn bei der ersten Antwort im Teambereich an, dafür braucht er das Recht „Kanäle verwalten“. Er enthält Spielernamen und ist nur für das Team sichtbar
- **Datenschutz:** Antworten werden mit dem Konto gespeichert und mit ihm oder dem Pop-up gelöscht. Nehmt das in eure Datenschutzerklärung auf
- **Führungsdienst:** Neue Einstellung unter „System“ → „Ehrenamtliche Wachen“: Stunden bis zum Wechsel, Vorgabe 24. Mit 0 ist er aus
- **Tickets auf Discord:** Antwortet jemand vom Team im Ticket, steht dort jetzt der Name. Im Spiel bleibt es bei „Team“. Bekommt ein älteres Ticket einen neuen Kanal, stehen auch bei früheren Antworten die Namen
- **Migration V167** läuft automatisch

## 0.103.0

- **Ruckeln bei Spielern:** Neue Geräte stehen auf „Automatisch“. Das Spiel misst selbst und geht bis „Minimal“ herunter. Meldet trotzdem jemand Ruckeln, fragt nach Gerät, Browser und gewählter Stufe. Auf dem Server gibt es dafür nichts einzustellen
- **Globale Lagen:** Neue Einstellung „Ort automatischer Lagen in ganz Deutschland auslosen“ unter „System“ → „Globale Großschadenslagen“, ab Werk an. Eine Höchstentfernung dort gilt weiter: Dann muss die Wache eines aktiven Spielers in Reichweite sein. Findet das Spiel keinen passenden Ort, nimmt es wie bisher einen in der Nähe eines Spielers
- **Discord:** Der Bot meldet, sobald der gemeinsame Bereitstellungsraum öffnet, im Kanal der Großschadenslagen. Einzurichten ist nichts

## 0.102.0

- **Neuer Discord-Kanal „alle-links“:** Der Bot legt ihn wenige Minuten nach dem Update im Bereich „Leitstelle“ an, dafür braucht er die Rechte „Kanäle verwalten“ und „Rollen verwalten“. Abschalten geht unter „Discord“ → „Leben und Spiele“, den Kanal löscht ihr danach in Discord
- **Migration V165** läuft automatisch. Sie trägt die drei neuen Anhänger in der Feuerwache überall dort ein, wo der Logistikanhänger Wassergefahren steht, und lässt drei Einsätze mit Ölsperre auch bei Wachen mit Stellplatz für Anhänger entstehen.
  Außerdem verlieren „Böschungsbrand am steilen Hang“ und „Schneebruch auf der Landstraße“ ihre Jahreszeit und kommen damit im normalen Spiel, der Schneebruch nur bei Schnee.
  Habt ihr deren Freischaltung selbst geändert, bleiben eure Werte

## 0.101.2

- **Einsätze nach einem Update:** Bezahlt wird nur noch die geleistete Arbeit, nicht mehr jeder Einsatz mit einem Fahrzeug auf der Anfahrt. Das gilt schon für dieses Update. Fertige Arbeit wird voll bezahlt, laufende nach dem geschafften Anteil,
  sofern alle nötigen Kräfte da sind oder waren. Unter einem Zehntel gibt es nichts, außer bei Kontrollstellen. Eine Mindestvergütung für alle Einsätze mit alarmierten Fahrzeugen stellt ihr unter „System“ → „Spieleinstellungen“ → „Updates“ ein
- **Stichtag:** Es zählt der Moment, in dem die neue Version startet. Die wenigen Minuten der Installation laufen für die Arbeit also mit
- Die Datenbankmigration V162 läuft automatisch. Habt ihr Freischaltung oder Bedarf der vier Sanitätseinsätze selbst geändert, bleiben eure Werte
- Die Migrationen V163 und V164 laufen ebenfalls automatisch. V163 trägt den AB-Kommunikation in der Feuerwache überall dort ein, wo der AB-Hochvolt steht. Habt ihr den AB-Hochvolt dort entfernt, schaltet den neuen Behälter selbst frei. V164 merkt sich je Einsatz, ob schon gearbeitet wurde

## 0.101.0

- **3D-Karte:** Spieler können sie selbst zuschalten, die normale Karte bleibt Standard. Für alle abschalten geht unter „Funktionen“
- **Neue ausgehende Verbindungen:** Der Server holt Gebäude von `tiles.openfreemap.org` und Höhen von `s3.amazonaws.com`. Erlaubt beide, wenn eine Firewall ausgehende Verbindungen einschränkt. Fehlt eine davon, bleibt die Karte benutzbar, nur ohne Gebäude oder Gelände
- **Datenschutz:** Die Browser der Spieler fragen nur euren Server. Die Anbieter sehen keine Adressen von Spielern
- **Speicher:** Beides liegt im selben Zwischenspeicher wie die Kartenkacheln, die Grenze von 8 GB gilt für alles zusammen

## 0.100.0

- **Spendenseite:** Sie läuft unter `donation.` vor der Domain des Spiels, bei `spiel.example.de` also unter `donation.spiel.example.de`. Eine andere Adresse trägt der Owner unter „Betrieb“ → „Spendenseite“ ein
- **DNS:** Legt beim Anbieter der Domain einen A-Eintrag für die Adresse auf den Server an. Zeigt er schon vor dem Update dorthin, richtet das Update die Adresse mit ein. Sonst wählt ihr danach „Server und KI“ → „Domain und HTTPS“ → „Neu einrichten und reparieren“.
  Hinter einem eigenen Proxy leitet ihr sie weiter wie das Spiel, an denselben Port
- **Geschlossen ab Werk:** Erst wenn der Owner Empfänger und einen Weg zum Spenden eingetragen und die Seite geöffnet hat, erscheint der Link im Spiel
- **Zahlungen** laufen allein über die eingetragenen Anbieter. Der Server nimmt kein Geld entgegen und speichert keine Zahlungsdaten
- **Rechtliches:** Die Seite braucht Impressum und Datenschutzerklärung. Trag ihre Adressen beim Empfänger ein, dann stehen beide Links unten auf der Seite. Spendenquittungen darf nur ausstellen, wer als gemeinnützig anerkannt ist, sonst lasst den Haken dafür weg. Ob eingehendes Geld zu versteuern ist, klärt ihr mit einer Steuerberatung
- **Neue Einstellungen** legt das Update selbst an, eine Datenbankmigration gibt es nicht

## 0.99.0

- **News-Website:** Sie läuft unter `news.` vor der Domain des Spiels, bei `spiel.example.de` also unter `news.spiel.example.de`. Eine andere Adresse tragt ihr unter „Kommunikation“ → „Neuigkeiten“ → „News-Website“ ein
- **DNS:** Legt beim Anbieter der Domain einen A-Eintrag für die Adresse auf den Server an. Zeigt er schon vor dem Update dorthin, richtet das Update die Adresse mit ein. Sonst wählt ihr danach „Server und KI“ → „Domain und HTTPS“ → „Neu einrichten und reparieren“.
  Hinter einem eigenen Proxy leitet ihr sie weiter wie das Spiel, an denselben Port
- **Schon veröffentlichte Neuigkeiten** stehen nach dem Update auch auf der Website, und damit für alle ohne Anmeldung. Soll eine nur im Spiel bleiben, nehmt den Haken „Auch auf der News-Website zeigen“ heraus. Entwürfe erscheinen nie
- **Schon geplante Events** werden nicht vorab angekündigt. Den Haken dafür setzt ihr beim Event. Bei neuen Events ist er gesetzt
- **Sichtbar ab Werk:** Die Website ist geöffnet, und Suchmaschinen nehmen sie auf, sofern sie das Spiel aufnehmen dürfen
- **Formatierung:** Texte von Neuigkeiten zeigen jetzt Überschriften, Listen und fette Stellen an. Steht in alten Artikeln zufällig ein Sternchen oder eine Raute am Zeilenanfang, sieht das anders aus als bisher
- **Impressum und Datenschutzerklärung** müssen auch von der News-Website aus erreichbar sein. Sie setzt nur ein technisch nötiges Cookie und verlangt keine Anmeldung
- Titelbilder liegen in der Datenbank und damit in den Backups. Das Spiel verkleinert sie auf höchstens 1200 Pixel
- Die Datenbankmigration V160 läuft automatisch

## 0.98.0

- **Wiki:** Es läuft unter `wiki.` vor der Domain des Spiels, bei `spiel.example.de` also unter `wiki.spiel.example.de`. Eine andere Adresse tragt ihr unter „Kommunikation“ → „Wiki“ ein
- **DNS:** Legt beim Anbieter der Domain einen A-Eintrag für die Adresse auf den Server an. Zeigt er schon vor dem Update dorthin, richtet das Update die Adresse mit ein. Sonst wählt ihr danach „Server und KI“ → „Domain und HTTPS“ → „Neu einrichten und reparieren“.
  Hinter einem eigenen Proxy leitet ihr sie weiter wie das Spiel, an denselben Port
- **Sichtbar ab Werk:** Das Wiki ist geöffnet, und Suchmaschinen nehmen es auf, sofern sie das Spiel aufnehmen dürfen. Schließen lässt es sich im selben Reiter
- **Discord:** Der neue Befehl `/wiki` meldet sich beim Start des Bots von selbst an
- **Impressum und Datenschutzerklärung** müssen auch vom Wiki aus erreichbar sein. Es setzt nur ein technisch nötiges Cookie und verlangt keine Anmeldung
- Die Datenbankmigration V159 läuft automatisch

## 0.97.0

- **Discord:** Der Bot legt den Kanal „ticket-übersicht“ für das Team selbst an und erinnert in „ticket-protokoll“, wenn ein Spieler 24 Stunden auf eine Antwort wartet
- **Von selbst geschlossen:** Wartet das Team auf einen Spieler, erinnert ihn das Spiel nach 3 Tagen und schließt das Ticket nach 7. Tickets, die schon vor dem Update offen waren, warten nicht von selbst, erst mit „Wartet auf Spieler“
- **Einstellungen:** „System“ → „Spieleinstellungen“ → „Tickets“: Zahl und Größe der Bilder, Aufbewahrung, Fristen für Spieler und Team, 0 schaltet eine Frist aus. Die Bewertung schaltet ihr unter „Funktionen“ ab
- **Antwortvorlagen:** stehen jetzt bei den Tickets statt unter „Texte und Symbole“. Die bisherigen sind übernommen
- **Speicherplatz und Datenschutz:** Bilder aus Tickets liegen in der Datenbank und damit in den Backups, bis 180 Tage nach dem Erledigen. Dazu kommen auf Wunsch des Spielers Angaben zum Gerät (Version, Browser, Fenster, Grafikstufe, Sprache, Zeitzone). Beides gehört in eure Datenschutzerklärung.
  An die KI gehen Bilder nicht
- **Schon offene Ticketkanäle auf Discord:** Die neuen Knöpfe „Rückfrage“ und „Mit Antwort erledigen“ und das Menü für die Dringlichkeit stehen nur in Kanälen, die nach dem Update entstehen. In den alten geht alles wie bisher
- Die Datenbankmigration V158 läuft automatisch

## 0.96.0

- **Forum:** Es läuft unter `forum.` vor der Domain des Spiels, bei `spiel.example.de` also unter `forum.spiel.example.de`. Eine andere Adresse tragt ihr unter „Kommunikation“ → „Forum“ ein
- **DNS:** Legt beim Anbieter der Domain einen A-Eintrag für die Adresse auf den Server an. Zeigt er schon vor dem Update dorthin, richtet das Update die Seite samt Zertifikat selbst ein.
  Sonst danach „Server und KI“ → „Domain und HTTPS“ → „Neu einrichten und reparieren“ starten
- **Eigener Proxy davor:** Leitet die Adresse genauso weiter wie das Spiel, an denselben Port, und holt dort ein Zertifikat
- **Discord:** Damit Beiträge von Discord ins Forum kommen, braucht der Bot im Entwicklerportal den „Message Content Intent“. Je Bereich wählt ihr den Forenkanal. Was dort schon steht, holt der Bot ins Forum
- **Datenschutz:** Ist das Lesen ohne Anmeldung erlaubt, sind Beiträge und Spielernamen öffentlich, auch für Suchmaschinen. Beiträge gehen an Discord, und Beiträge von Discord stehen im Forum, ohne verknüpftes
  Konto auf Wunsch ohne Namen. Nennt beides in eurer Datenschutzerklärung. Impressum und Datenschutzerklärung müssen auch vom Forum aus erreichbar sein
- **Discord-Tickets:** Übernommene Tickets tragen den Namen des Zuständigen im Kanalnamen. Alle, die den Kanal sehen, sehen damit auch diesen Namen. Der Bot braucht dafür wie bisher das Recht „Kanäle verwalten“
- **Gemerkte Geräte im Admin-Bereich:** Wer den Haken setzt, braucht 30 Tage lang keinen neuen Code. Die Dauer stellt ihr unter „System“ → „Spieleinstellungen“ → „Anmeldung im Admin-Bereich“ ein, 0 schaltet es aus.
  Gespeichert sind je Gerät Browserkennung, IP-Adresse und Zeitpunkte, bis es abgemeldet wird oder abläuft
- Die Datenbankmigrationen V155 bis V157 laufen automatisch

## 0.91.0

- **Pop-ups an alle Spieler:** Unter „Kommunikation“ → „Pop-ups“ schreibt ihr eine Nachricht, die im Spiel als Fenster aufgeht. Einzelheiten stehen im [Admin-Handbuch](ADMIN-HANDBUCH.md#pop-ups)
- **Eigene Videos der Spieler:** Sie liegen in der Datenbank und in jedem Backup. Ab Werk sind je Spieler 3 Dateien mit je 40 MB erlaubt und 5.000 MB für alle zusammen. Ist die Gesamtgrenze erreicht, nimmt der Server
  keine Videos mehr an. Prüft vorher, ob Festplatte und Backups das hergeben. Grenzen und Schalter: „System“ → „Spieleinstellungen“. Wer wie viel belegt, steht unter „Texte und Symbole“ → „Video-Fenster“
- **YouTube:** Die Videos kommen direkt von youtube-nocookie.com, erst nachdem der Spieler zugestimmt hat. Google erfährt dabei seine IP-Adresse. Ergänzt das in eurer Datenschutzerklärung.
  Wollt ihr das nicht, schaltet „Video-Fenster über der Karte: YouTube-Videos“ unter „Funktionen“ ab. War das Video-Fenster bei euch bisher abgeschaltet, bleiben auch eigene Videos und YouTube aus, bis ihr sie einschaltet
- Das Update erlaubt youtube-nocookie.com in der Sicherheitsrichtlinie von nginx. Habt ihr die nginx-Datei selbst geändert, tragt dort `frame-src https://www.youtube-nocookie.com` in die Zeile `Content-Security-Policy` ein
- Die Datenbankmigrationen V149 und V150 laufen automatisch

## 0.90.0

- **Grafik je Gerät:** Spieler wählen unter „Einstellungen“ zwischen „Automatisch“, „Hoch“, „Mittel“, „Sparsam“ und „Minimal“. Die Auswahl liegt nur im Browser, auf dem Server gibt es dafür nichts einzustellen. Meldet jemand, dass das Spiel ruckelt, verweist zuerst darauf
- Der Hinweis erscheint nach drei schlechten Messungen hintereinander, also frühestens nach gut zwei Minuten. Gemessen wird nur im Browser des Spielers, übertragen wird nichts

## 0.89.0

- **THW-Ortsverband:** Die Migration V148 ergänzt vier Ausbauten und weitere Stellplätze in vorhandenen Fachgruppen. Ausbauten, die ihr selbst unter demselben Schlüssel angelegt habt, bleiben unverändert.
  Neue Fahrzeuge, Anhänger, Funktionen und Einsätze kommen beim Start aus den mitgelieferten Daten. Preise ändert ihr wie gewohnt unter „Spielinhalte“
- Preise, Besatzungen und Einsatzzahlen der neuen Einheiten sind eigene Annahmen für das Spiel

## 0.88.0

- **Echte Wachen übernehmen:** Spieler fügen eine Fahrzeugliste ein, vergleichen und lassen die Wache nach einem Bauplan von selbst ausbauen, zu normalen Preisen und Bauzeiten.
  Schalter: „System“ → „Spieleinstellungen“ → „Funktionen“ → „Echte Wachen übernehmen“. Wie viele Baupläne ein Spieler zugleich haben darf, steht dort unter „Spielablauf“ (ab Werk 10). Schaltet ihr die Funktion ab, ruhen laufende Pläne.
  Das gilt auch während der Wartung und solange ein Spieler gesperrt ist
- **Fehlende Fahrzeuge kommen als Ticket:** Kennt das Spiel eine Zeile nicht, kann der Spieler sie mit einem Klick melden. Das Ticket steht unter „Tickets“ in der Kategorie „Vorschlag“ mit dem Betreff „Fehlende Fahrzeuge: …“
- **Kein Abruf fremder Seiten:** Der Server liest nur, was Spieler selbst einfügen. bos-fahrzeuge.info verlangt in den [AGB](https://bos-fahrzeuge.info/content/agb) für jede Nutzung der Inhalte, auch auszugsweise, eine
  vorherige Zustimmung. Wollt ihr, dass ein Link genügt, fragt dort nach einer Erlaubnis
- Die Datenbankmigration V147 läuft automatisch

## 0.87.0

- **Admin-Panel in allen Bereichen überarbeitet.** Es ist keine Funktion weggefallen, einige stehen aber an einer neuen Stelle:
  - Beim Spieler gibt es „Konto“ (Credits, Rang, Anmeldung, Social-Media-Account, Löschen) und „Moderation“ (Verwarnungen, Maßnahmen, Sperre, Stummschaltung, Nachricht). Die „Übersicht“ zeigt nur noch an.
    Der „Kontoauszug“ heißt „Kontobewegungen“ und zeigt oben, wie viel in welcher Zeit wofür kam und ging. Neu ist „Tickets“
  - Beim Verbund, bei den Missionen und bei den Boostern steht alles in Reitern statt untereinander
- **Listen:** Suche beim Tippen, Klick auf die ganze Zeile, Zahlen hinter jeder Auswahl. Verbünde lassen sich filtern und sortieren, Tickets nach Art und Wartezeit
- **Tickets** übernehmt und erledigt ihr mit einem Klick
- **Suche** (Strg+K): Ohne Suchtext stehen dort die zuletzt geöffneten Spieler, Verbünde und Tickets
- Es gibt keine neuen Rechte, keine Datenbankmigration und nichts einzustellen. Alles dazu steht im [Admin-Handbuch](ADMIN-HANDBUCH.md#seiten)

## 0.86.0

- **Bildersuche:** Spieler finden Bilder aus Packs in der Galerie und einzeln freigegebene Bilder und übernehmen sie als Kopie. Einzelne Bilder prüft das Team unter „Moderation“ → „Grafiken“ →
  „Zu erledigen“, neue melden sich wie Grafikpacks von selbst. Löscht das Team ein Bild, verschwinden auch die Kopien. Worauf zu achten ist, steht im
  [Admin-Handbuch](ADMIN-HANDBUCH.md#bilder-für-die-bildersuche-freigeben). Schalter: „System“ → „Spieleinstellungen“ → „Funktionen“ → „Bildersuche“
- Schon jetzt durchsuchbar sind alle Bilder aus freigegebenen Packs. Wollt ihr das nicht, schaltet die Bildersuche ab
- **Video-Fenster:** Unter „Texte und Symbole“ → „Video-Fenster“ ladet ihr ein Video hoch, das Spieler als verschiebbares Fenster einblenden. MP4 (H.264) oder WebM, höchstens 40 MB, am besten 4:5.
  Es liegt in der Datenbank und damit auch in jedem Backup. Ohne Video fehlt der Menüpunkt. Nehmt nur Videos, an denen ihr die Rechte habt: Aufnahmen fremder Spiele oder Filme gehören deren Herstellern,
  auch wenn „No Copyright“ dabeisteht. Schalter: „System“ → „Spieleinstellungen“ → „Funktionen“ → „Video-Fenster über der Karte“
- Die Datenbankmigrationen V145 und V146 laufen automatisch

## 0.85.0

- **Arten von Wachen:** Jede Erweiterung einer Wache kann unter „Inhalte“ → „Gebäude“ den Haken „Art der Wache“ bekommen. Dann steht sie beim Bau zur Wahl und nicht mehr im Ausbau. Ab Werk ist das
  die Werkfeuerwehr der Feuerwache. Ihre Bauzeit sinkt von 12 auf 3 Stunden, falls ihr sie nicht verändert habt
- **THW:** Der Schreitbagger ist jetzt ein Fahrzeug. Vorhandene Anhänger werden beim Update an ihrer Wache in Fahrzeuge umgewandelt, der gezahlte Preis bleibt für den Verkauf erhalten.
  Neu sind sieben Fahrzeugtypen, ein Anhänger, drei Lehrgänge, zwei Erweiterungen und 17 Einsatzvorlagen. Alles lässt sich unter „Inhalte“ ändern
- **Discord, Fragen-Kanal:** In „frag-die-ki“ kann niemand mehr schreiben, Fragen gehen nur noch über den Knopf. Der Bot löscht Fragen und Antworten nach 24 Stunden, die Nachricht mit
  dem Knopf bleibt. Die Zeit steht unter „Server und KI“ → „Discord“ → „Fragen-Kanal“, 0 heißt nie. Auf eingerichteten Servern stellt der Bot den Kanal einmal selbst um. Er braucht dafür
  die Rechte „Rollen verwalten“ und „Nachrichten verwalten“
- **Discord, Bereiche der Verbünde:** Jeder Verbund bekommt seinen Bereich jetzt sofort mit der Gründung. Bisher wartete der Bot, bis jemand aus dem Verbund sein Konto verknüpft hatte und auf dem Server
  war. Fehlende Bereiche legt er nach dem Update nach und nach an. Wird der Platz knapp, weichen Bereiche, die seit mindestens einer Stunde niemand sieht. Unter „Discord“ → „Überblick“ steht bei jedem Verbund ohne
  Bereich der Grund. Abschalten könnt ihr das unter „Kanäle und Texte“ mit dem Haken „Sofort anlegen“
- **Einzelruf:** Mit KI formulierte die Besatzung frei, und solche Sätze las der Browser vor. Jetzt bewertet die KI nur noch die Auskunft, gesprochen wird ein aufgenommener Satz. Nur bei Rückfragen antwortet sie weiter frei. Mit eigenen Stimmen
  („KI“ → „Echte Stimmen einrichten“) bleibt das freie Gespräch. Schalter: „System“ → „Spieleinstellungen“ → „Funktionen“
- **Gehalt:** Alle Hauptamtlichen kosten jetzt Geld, auch wenn der Spieler offline ist, ab Werk alle 4 Stunden 20 Credits je Person. Betrag und Abstand stehen unter „Wirtschaft“ → „Kosten“, mit 0
  Credits ist das Gehalt aus. Der alte Stundensatz entfällt, auch wenn ihr ihn geändert hattet. Unter „Inhalte“ → „Gebäude“ nimmt der Haken „Hauptamtliche kosten hier kein Gehalt“ einen
  Gebäudetyp aus, ab Werk Wasser-, Berg- und Seenotrettung. Nehmt ihr ihn irgendwo heraus, gilt das für manche Spieler erst nach dem nächsten Neustart
- **Werkfeuerwehr:** Habt ihr der Erweiterung eigene Bedingungen gegeben, etwa andere Erweiterungen oder nur jede x-te Wache, entfallen sie mit dem Update
- **Schreitbagger im Einsatz:** Hängt beim Update gerade einer an einem Fahrzeug im Einsatz, steht er danach an der Wache und muss neu alarmiert werden
- **Einsätze nach jedem Update:** Startet eine neue Version zum ersten Mal, beendet der Server einmal alle offenen Einsätze, auch Großlagen und globale. Volle Vergütung gibt es nur für Einsätze,
  zu denen Fahrzeuge unterwegs sind oder schon vor Ort waren. Das läuft als
  Massenaktion „Update auf …“ und steht dort unter „Läufe“. Ein bloßer Neustart zählt nicht. Schalter: „System“ → „Spieleinstellungen“ → „Updates“. Es gilt schon für dieses Update. Läuft gerade
  eine globale Lage, plant das Update besser danach
- Die Datenbankmigrationen V142 bis V144 laufen automatisch

## 0.84.0

- **Atemschutz-Nachschub:** Neue Einstellung unter „System“ → „Spieleinstellungen“ → „Einsatztempo“: So viel schneller geht die Arbeit, wenn ein Atemschutzfahrzeug vor Ort ist, ab Werk 20 Prozent. Mit 0
  schaltet ihr den Vorteil ab
- **Einsatzvorlagen:** 34 neue. Bei 67 vorhandenen Bränden und Gefahrguteinsätzen kommen die willkommene Hilfe „Atemschutz-Nachschub“ und meist eine mögliche Nachforderung dazu. Alles andere an
  diesen Vorlagen bleibt, auch eure Änderungen. Beides lässt sich je Vorlage unter „Inhalte“ → „Einsätze“ ändern
- Die Datenbankmigration V141 läuft automatisch

## 0.83.0

Das Admin-Panel ist neu aufgebaut. Alle bisherigen Funktionen sind noch da, manche an einem anderen Platz.

- **Navigation in Gruppen** mit Symbolen und roten Zahlen, wo etwas wartet. Auf dem Handy ein ausklappbares Menü
- **Suche mit Strg+K** über Seiten, alle Einstellungen, Spieler, Verbünde und Tickets
- **Übersicht** statt Dashboard: was zu erledigen ist, was ansteht, heute gegen gestern, wer online ist
- **Statistiken:** neun Themen, Zeiträume bis zwei Jahre, Vergleich mit dem Zeitraum davor, Tabellen und CSV. Neues Recht „Statistiken …“, nach dem Update bei allen Rängen
  mit „Wirtschaft“. Namen, Team und Server sehen sie darin nur mit den Rechten dafür
- **Spieleinstellungen** nach Gruppen, mit Suche, Standardwert und „zurücksetzen“
- **Spielerliste** mit Filtern, Sortierung und CSV ohne E-Mail-Adressen
- **System** in Reitern: Spieleinstellungen, Wartungsmodus, Warteschlange, Backups und Straßendaten, Zurücksetzen
- **Datenschutz:** Der Server speichert neu je Spieler und Tag die verbundenen Minuten. Ergänzt eure Datenschutzerklärung
- **Aufbewahrung:** Die Messwerte alle fünf Minuten bleiben jetzt 800 statt 90 Tage, damit Vergleiche über Jahre möglich sind. Das sind höchstens rund 230.000 kleine Zeilen
- Die Datenbankmigration V140 läuft automatisch

## 0.82.0

- **Reserve:** Spieler können Fahrzeuge zurückhalten, einzustellen gibt es nichts. Die Datenbankmigration V139 läuft automatisch

## 0.81.0

- **Fahrverhalten:** Neuer Schalter unter „System“ → „Einsatztempo“ für Anfahren, Bremsen und Ausrollen, nach dem Update eingeschaltet
- **Geänderte Vorgaben**, nur wo ihr nichts verstellt habt: Fahrtempo mit Sonderrechten 1,5 statt 1,3, rote Ampeln 30 statt 40 Prozent und höchstens 30 statt 45 Sekunden, Bremswirkung des Wetters 0,2 statt 0,25
- **Mehr als das 1,7-Fache** des normalen Verkehrs schafft kein Fahrzeug mit Blaulicht, außer ihr stellt das Fahrtempo mit Sonderrechten selbst höher ein. Tempo-Booster und umgerüstetes Tempo zählen extra. Das Fahrtempo bei Nacht macht Fahrten ohne Blaulicht nur langsamer, nie schneller als erlaubt
- Gespeicherte Fahrten haben etwas mehr Stützpunkte. Karte und Nachrichten werden dadurch minimal größer
- Die Datenbankmigration V138 läuft automatisch

## 0.80.2

- **Ortsdaten:** Das Update liest sie im Hintergrund einmal neu ein, damit Rettungswachen, Polizeiwachen, THW, Wasser- und Bergrettung auf der Karte erscheinen. Das Spiel läuft dabei weiter. Feuerwachen und Krankenhäuser sind sofort da
- **Herkunft:** Die Wachen stammen aus OpenStreetMap. Fehlt eine, ist sie dort nicht oder anders eingetragen

## 0.80.1

- **Absturz am Ende großer Lagen:** Nachgestellt mit 100 Fahrzeugen, 25 verbundenen Spielern und 1 GB Speicher: Die Anwendung lief voll und trennte alle Verbindungen. Mit dieser Version blieb sie bei rund 300 MB, und niemand wurde getrennt
- **Abstand beim Losfahren:** „System“ → „Einsatztempo“ → „Sekunden Abstand, in dem mehrere Fahrzeuge nacheinander losfahren“, Vorgabe 1, mit 0 fahren alle zugleich
- **Schutz des Servers:** Spiel und Routing-Dienst geben bei Überlast anderen Programmen Vorrang. Geht einem der beiden der Speicher aus, startet er sofort neu, statt hängen zu bleiben. Wird der Arbeitsspeicher des ganzen Servers
  knapp, beendet Linux zuerst diese beiden, sie starten von selbst wieder
- **Umleitungen:** Der Routing-Dienst rechnet höchstens zwei Umfahrungen von Sperrungen zugleich, weitere warten bis zu drei Sekunden. Klappt es dann nicht, nimmt das Fahrzeug die normale Strecke und wird an der Sperrung vorbeigelotst

## 0.80.0

- **Grafikpacks:** Neu sind Farben, Strecken, Drehen, Leuchten mit eigenem Anlass und die Probefahrt auf der Karte. Beim Prüfen in der Moderation siehst du die Bilder mit diesen Einstellungen und mit allen Leuchten.
  Gedreht sind sie nur auf der Karte
- **Probefahrt:** Sie fragt den Routing-Dienst, höchstens 30-mal in 10 Minuten je Spieler, meist mit zwei Strecken. Im Spiel legt sie nichts an
- **Schreitbagger:** Erweiterung, Anhänger und der Einsatz „Abgerutschtes Ufer sichern“ wechseln zur Fachgruppe Schwere Bergung. Habt ihr Namen, Voraussetzung oder Bedarf selbst geändert, bleibt eure Fassung
- Die Datenbankmigration V137 läuft automatisch

## 0.79.0

- **Startauswahl:** Unter „Inhalte“ → „Gebäude“ gibt es den Abschnitt „Als allererstes Gebäude“ mit Haken, eigenem Preis und mitgekauften Anhängern. Damit bestimmst du, womit neue Spieler anfangen dürfen
- Als erstes Fahrzeug zählen jetzt auch der Gerätewagen Wasserrettung, das Bergrettungsfahrzeug und das Küstenrettungsfahrzeug
- Berg- und Seenotrettung brauchen die Geländedaten der Karte. Deckt dein Server nur ein Bundesland ohne Küste ab, nimm bei der Seenotrettungsstation den Haken „Neue Spieler dürfen damit anfangen“ heraus

## 0.78.0

- **Behandlungsplatz:** Schalter unter „System“ → „Funktionen“. Aufbauzeit, Mindestzahl an Patienten und Belegung eines Platzes stehen unter „System“ → „Behandlungsplatz“, die Vergütung unter „Wirtschaft“ →
  „Einnahmen“. Wie viele Plätze ein Fahrzeug aufbaut, legst du unter „Inhalte“ → „Fahrzeuge“ → „Fähigkeiten“ fest (`treatmentPlaces`). So kann es auch jeder andere Fahrzeugtyp
- **Bereitstellungsraum:** Zum Beginn einer globalen Lage rücken die Fahrzeuge aus ihrem Raum von selbst aus. Abschalten: „System“ → „Globale Großschadenslagen“. Gehört ein Raum zu mehreren Lagen, fahren sie zu der, die zuerst beginnt
- **Tempo ohne Blaulicht:** Der Tempofaktor eines Fahrzeugs zählt nur noch mit Blaulicht, solange „Fahrzeuge halten ihr Höchsttempo ein“ eingeschaltet ist. Ohne gelten Tempolimit und Höchsttempo unter „System“ → „Einsatztempo“
- **Booster „Fahrgeschwindigkeit“** wirkt jetzt auch auf laufende Fahrten. Gerade laufende und eingereihte Booster gelten nach dem Update ebenfalls für Fahrzeuge, die schon unterwegs sind
- **Karte:** Fahrten fremder Fahrzeuge an globalen Lagen und im Leitstand haben mehr Stützpunkte und folgen der Straße. Die Nachrichten dafür werden etwas größer
- Die Datenbankmigrationen V134 und V135 laufen automatisch

## 0.77.0

- **KI in Tickets:** Ist unter „Server und KI“ → „KI“ ein Schlüssel hinterlegt, antwortet die KI in neuen Tickets, bis jemand vom Team das Ticket übernimmt oder schreibt. Schalter: „System“ → „Funktionen“
  → „KI in Tickets“. Grenzen: 12 Antworten je Ticket, 40 am Tag für einen Spieler und 300 am Tag insgesamt, alles einstellbar. Tickets, die vor dem Update entstanden sind, bleiben ohne KI
- **Datenschutz:** Der Text des Tickets geht ohne Kontonamen an den Anbieter der KI, Erwähnungen und E-Mail-Adressen werden unkenntlich. Was jemand sonst selbst hineinschreibt, geht mit. Das gehört in deine Datenschutzerklärung
- **Discord:** In Tickets ohne verknüpftes Konto antwortet die KI ohne „Message Content Intent“ im Entwicklerportal nur auf die erste Beschreibung
- **Ränge:** Aus 20 werden 50. Habt ihr Namen, Punkte oder die Zahl der Ränge geändert, bleibt eure Liste, wie sie ist. Eigene Prämien, Symbole und Farben der alten Ränge bleiben in jedem Fall. Ankündigungen „bis Rang …“ enden jetzt schon beim nächsten der neuen Zwischenränge. Mit „Vorgaben wiederherstellen“ auf der Seite „Ränge“ holt ihr euch die neuen. Neu ist der Haken „Discord-Rolle“ je Rang,
  höchstens 60 Ränge dürfen ihn haben, weil Discord nur 250 Rollen erlaubt
- **Auszeichnungen:** Geänderte Listen bekommen die neuen einmal dazu, was ihr danach streicht, bleibt weg. Jede Auszeichnung hat jetzt ein Bild in der Mitte, eine Farbe für die Streifen und auf Wunsch Wörter,
  die im Stichwort des Einsatzes stehen müssen. Acht neue verleiht nur das Team in der Spielerakte. Aktive Spieler bekommen nach dem Update viele auf einmal, samt Credits
- **Notfallseelsorge:** Die reinen Betreuungseinsätze hängen jetzt an der neuen Dienststelle oder der bisherigen Erweiterung. Habt ihr einen davon selbst geändert, bleibt er, wie er ist
- **Globale Lagen sind sofort angekündigt:** Planst du eine mit Bereitstellungsraum, sehen alle Spieler oben im Spiel gleich den Beginn. Das passiert von selbst. Ohne Bereitstellungsraum gibt es keinen
  Hinweis, eine Überraschung planst du also besser ohne oder erst kurz vorher
- **THW-Abrollbehälter:** Sieben Behälter ohne echtes Vorbild sind abgeschaltet (Bagger, Boot, Ortung, Pumpe, Küche, Kraftstoff, Brücke). Gekaufte werden gelöscht und mit dem gezahlten Preis erstattet (fehlt die Buchung, mit dem Preis unter „Inhalte“), auch wenn
  sie gerade im Einsatz sind. Unter „Inhalte“ stehen sie weiter und lassen sich wieder einschalten, brauchen dann aber wieder eine Erweiterung mit Platz
- Die Datenbankmigrationen V129 bis V133 laufen automatisch

## 0.76.0

- **Google:** „Server und KI“ → „Google“ legt Titel, Beschreibung und Text der Startseite fest. Dort steht auch Schritt für Schritt, wie du das Spiel bei Google anmeldest. Der Server liefert dafür
  `/robots.txt`, `/sitemap.xml`, `/neuigkeiten` und ein Vorschaubild. Voraussetzung ist eine eigene Domain mit HTTPS
- **Impressum und Datenschutz:** In Deutschland brauchen öffentliche Angebote in der Regel beides. Seit 0.108.0 bringt das Spiel eigene Seiten dafür mit
- **Höchsttempo:** Neue Werte unter „System“ → „Einsatztempo“, mit und ohne Sonderrechte je Fahrzeugklasse. „Fahrzeuge halten ihr Höchsttempo ein“ schaltet die Grenze ab. Einen eigenen Wert je Fahrzeug trägst
  du unter „Inhalte“ → „Fahrzeuge“ ein
- **Ampeln:** Beim Update liest der Server die Ortsdaten einmal neu ein, damit er die Standorte der Ampeln kennt. Das Spiel läuft dabei schon. Bis dahin gilt ein Teil der Kreuzungen als Ampel. Wie oft rot
  ist und wie lange, steht unter „System“ → „Staus und Sperrungen“
- **Umrüsten:** Preis je Bereich unter „Wirtschaft“ → „Kosten“, Höchstwerte und Dauer unter „System“ → „Feuerwehrtechnisches Zentrum“, eigene Höchstwerte je Fahrzeugtyp unter „Inhalte“ → „Fahrzeuge“. Alte Stufen
  rechnet das Update in Prozent um
- **Einsatz erstellen:** Vorlagen lassen sich suchen und nach Organisation filtern. Mit „Tarnen“ sieht ein Einsatz für Spieler wie ein gewöhnlicher aus
- **Social-Media-Account:** Er kann bei globalen Einsätzen nur noch zusehen
- **Discord:** Der Bot ersetzt die einzelnen Verbandseinsätze beim ersten Start durch die Übersicht
- Die Datenbankmigrationen V125 bis V128 laufen automatisch

## 0.75.0

- **Funkrufnamen:** Jedes Bundesland hat jetzt eine Kennung je Fahrzeugtyp. Alles lässt sich unter „Texte und Symbole“ → „Funkrufnamen“ ändern, dort steht auch „Für alle Spieler neu vergeben“. Der erste
  Start nach dem Update vergibt alle automatischen Namen einmal neu, selbst geschriebene bleiben. Habt ihr das Muster eines Landes selbst geändert, bleibt eure Fassung
- **Woher die Kennungen kommen:** Bayern, Baden-Württemberg, Hessen, Niedersachsen, Rheinland-Pfalz, Saarland und Mecklenburg-Vorpommern nach amtlichen oder örtlichen Regelungen. Thüringen, Sachsen,
  Sachsen-Anhalt, Schleswig-Holstein und Brandenburg nach anderen Quellen, dort können einzelne Zahlen abweichen. Bremen nutzt die allgemeine Kennung. Nordrhein-Westfalen, Berlin und Hamburg
  sagen den Fahrzeugtyp an, die Schreibweise folgt Beispielen
- **Staus:** Unter „System“ → „Staus und Sperrungen“ stehen neue Werte für Autobahnen (Zahl, Länge, Dauer) und Innenstädte (ab welcher Einwohnerzahl). Vorhandene Staus löscht das Update einmal.
  Staus auf Autobahnen brauchen die eingelesenen Ortsdaten
- **Ausbau in Blöcken:** Unter „Inhalte“ → „Gebäude“ hat jede Erweiterung das Feld „Block im Ausbau“. Erweiterungen mit demselben Namen dort stehen zusammen
- **Grafikpacks:** Beim Freigeben laufen die Rotoren mit, Bilder für den Flug stehen zusätzlich einzeln da. Neue Grenzen unter „System“ → „Grafikpacks“: Rotoren je Bild (4) und Bilder für den Flug (8)
- Die Datenbankmigrationen V122 bis V124 laufen automatisch

## 0.74.0

- **Stimmen am Telefon:** Anrufer und Besatzungen sprechen von selbst, ohne dass du etwas einrichten musst. Ohne weiteren Dienst liest der Browser der Spieler vor, mit den Stimmen ihres Geräts. Schalter:
  „System“ → „Funktionen“ → „Anrufer und Besatzungen am Telefon sprechen lassen“
- **Echte Stimmen, wenn du willst:** Unter „Server und KI“ → „KI“ → „Echte Stimmen einrichten“ hinterlegst du einen Schlüssel von ElevenLabs und wählst Stimmen für Anruferinnen, Anrufer, Kinder und
  Besatzungen. Das kostet Zeichen aus deinem Tarif. Grenzen im Monat, je Spieler und Tag und die Aufbewahrung stehen unter „System“ → „Stimmen am Telefon“, voreingestellt sind 100.000 Zeichen im
  Monat, 100 neue Sätze je Spieler und Tag und 60 Tage. Darüber hinaus und bei Störungen liest wieder der Browser vor
- **Netz:** Der Server braucht für echte Stimmen ausgehend `api.elevenlabs.io` auf Port 443. Ohne Schlüssel ruft er nichts ab
- **Datenschutz:** Mit echten Stimmen geht der Text des Anrufers oder der Besatzung an ElevenLabs, auch Einsatzadresse, Funkrufname und Antworten der KI, die sich auf eigene Worte des Spielers beziehen
  können. Name und Adresse des Spielers sind nicht dabei. Nenne den Dienst in deiner Datenschutzerklärung und prüfe, ob dein Tarif die Nutzung erlaubt. Wählt ein Spieler Onlinestimmen seines Browsers,
  geht der Text vom Browser an dessen Hersteller, das ist ab Werk aus
- **Ortsdaten:** Das Update liest sie im Hintergrund einmal neu ein, wegen der Grenzen der Kreisstädte und übrigen Städte. Das Spiel läuft dabei weiter. Welche Städte Große Kreisstadt sind, steht in
  `grosse-kreisstaedte.txt` im Routing-Dienst (Baden-Württemberg, Bayern, Sachsen). Eine Stadt, die dort fehlt, erscheint unter „Weitere Städte“
- **Aufnahmen:** 79 neue Sätze liegen bei, erzeugt mit ElevenLabs. Der Server braucht dafür keinen Zugang
- Die Datenbankmigration V121 läuft automatisch

## 0.73.0

- **Neue Gebäude:** „Kontrollstelle des BALM“ (Polizei) und „Notfallmanagement der Bahn“ (Bundespolizei). Vorhandene Wachen mit den Erweiterungen „Güterverkehrskontrolle“, „Bahnpolizei“ und
  „Notfallmanager der Bahn“ zählen für deren Einsätze mit („Bringt Einsätze wie“)
- **THW:** Neues Fahrzeug „WLF THW“ und 14 Abrollbehälter. Die Erweiterungen des Ortsverbands bekommen Freischaltung und Stellplatz dazu, eigene Änderungen daran bleiben. Der „Anh EGS“ braucht keine
  Erweiterung und keinen eigenen Platz mehr
- **Einsätze:** 68 neue Vorlagen. Bei 19 vorhandenen (BALM, Bahn) ändert sich das nötige Gebäude, bei 5 mit Gerüstsystem fällt die Erweiterung weg, aber nur dort, wo ihr die Freischaltung nicht selbst geändert habt
- **Baufenster:** Es zeigt alle aktiven Gebäude aus „Inhalte“ → „Gebäude“, auch eigene. Fahrzeuge und Erweiterungen findet die Suche von selbst
- Die Datenbankmigration V120 läuft automatisch

## 0.72.0

- **Leitstellen:** Disponenten haben jetzt Stufen, Fachgebiete, Schichten und eine Schichtleitung, jede Leitstelle eigene Regeln. Bestehende Leitstellen arbeiten weiter wie bisher, bis der Spieler etwas
  ändert. Die Erfahrung wird beim Update aus den bisher übernommenen Einsätzen gezählt
- **Einstellen:** Unter „Wirtschaft“ → „Leitstellengebäude“ stehen neu die Einsätze je Stufe, was eine Stufe, die Schichtleitung und das Fachgebiet bringen, und Kosten und Dauer des Fachlehrgangs
- **Erweiterungen:** Sieben neue für „Leitstelle“ und für Feuerwachen mit ILS. Unter „Inhalte“ → „Gebäude“ haben Erweiterungen dafür den Abschnitt „Ausstattung der Leitstelle“
- Die Datenbankmigration V119 läuft automatisch

## 0.71.0

- **Updates planen:** Unter „Server und KI“ → „Updates“ legst du Tag und Uhrzeit fest. Der Server installiert dann die Version, die zu diesem Zeitpunkt die neueste ist, mit Backup wie beim Knopf. Solange
  ein Termin steht, wartet auch die nächtliche Automatik darauf. Die Spieler sehen vorher einen Hinweis, voreingestellt sind 60 Minuten („System“ → „Updates“, 0 = kein Hinweis). Antwortet GitHub nicht
  oder läuft gerade ein Backup, versucht der Server es zwei Stunden lang weiter
- **Klinikbetrieb:** Schalter „Klinikbetrieb“ unter „Funktionen“. Unter „System“ → „Klinikbetrieb“ stehen Zahl und Anteil der Patienten, die von selbst kommen, die längste Wartezeit und der Umkreis für
  Verlegungen, unter „Wirtschaft“ → „Einnahmen“ die Credits je Patient und Verlegung. Ist der Schalter aus, liegen Patienten wie früher einfach ihre Zeit im Bett
- **Eigene Gebäude und Erweiterungen:** „Inhalte“ → „Gebäude“ hat dafür den Abschnitt „Klinikbetrieb“ mit Plätzen je Bereich, Krankenwagen und Tempo
- **Zurücksetzen:** Der Punkt für Einsätze löscht auch den Klinikbetrieb
- Die Datenbankmigration V118 läuft automatisch

## 0.70.0

- **Soundpacks:** Neue Aufgabe für Moderatoren unter „Moderation“ → „Töne“. Ohne Freigabe erscheint nichts in der Galerie. Neue Einreichungen und Meldungen kündigen sich wie bei den Grafikpacks von
  selbst an, auch auf Discord. Wer beim Gestalten gesperrt ist, kann auch keine Töne hochladen
- **Einstellen:** „System“ enthält die Grenzen je Spieler: 10 Packs, 60 Töne, 25 MB und 30 Sekunden je Ton. „Soundpacks“ und „Galerie der Soundpacks“ schaltest du unter „Funktionen“ ab
- **Speicherplatz:** Töne liegen in der Datenbank, eine Sekunde braucht etwa 48 KB. Sie sind damit auch in jedem Backup
- **Zurücksetzen:** Der Punkt „Grafikpacks, Bilder, Gestaltung der Wachen, Soundpacks und eigene Einsätze der Spieler“ löscht auch die Töne
- **Übersicht:** Die Zahl der offenen Fälle auf der Startseite zählt jetzt auch eingereichte Einsätze und Soundpacks mit
- Die Datenbankmigration V117 läuft automatisch

## 0.69.0

- **Grenzen auf der Karte:** Beim Update liest der Server die Ortsdaten einmal neu ein. Das Spiel läuft dabei schon. Bis das fertig ist, zeigt die Karte nur die Bundesländer. Die Daten stammen aus
  OpenStreetMap
- **Feuerwehrtechnisches Zentrum:** Stufen, Wirkung je Stufe, Dauer und Umkreis stehen unter „System“ → „Feuerwehrtechnisches Zentrum“, der Preis unter „Wirtschaft“ → „Kosten“, der Schalter „Fahrzeuge
  umrüsten“ unter „Funktionen“. Ist er aus, bleiben fertige Umrüstungen erhalten
- **Einzelne Fahrzeuge:** Beim Gebäude eines Spielers stellst du unter „Umrüstungen“ die Stufen je Fahrzeug ein. Läuft gerade eine Umrüstung, endet sie dabei ohne Erstattung
- **Eigene Erweiterungen:** „Inhalte“ → „Gebäude“ kennt „Fahrzeuge zugleich umrüsten“ und „Pflege für Einsätze in der Umgebung“
- Die Datenbankmigrationen V115 und V116 laufen automatisch

## 0.68.0

- **Einsätze der Spieler:** Neue Aufgabe für Moderatoren unter „Moderation“ → „Einsätze“. Ohne Freigabe erscheint nichts in der Galerie. Neue Einreichungen und Meldungen kündigen sich wie bei den
  Grafikpacks von selbst an, auch auf Discord
- **Ins Spiel für alle:** Hat der Spieler zugestimmt, übernimmst du den Einsatz mit einem Klick (Recht „Inhalte“). Danach steht er unter „Inhalte“ → „Einsätze“ mit einem Schlüssel, der mit `spieler-`
  beginnt. Der Spieler bekommt beim ersten Mal 25.000 Credits
- **Einstellen:** „System“ → „Eigene Einsätze der Spieler“ für Zahl der Einsätze, Probeläufe, längste Dauer und Häufigkeit. Vergütung und Belohnung stehen unter „Wirtschaft“ → „Einnahmen“,
  der Schalter unter „Funktionen“
- Die Datenbankmigration V114 läuft automatisch

## 0.67.0

- **Fragen-Kanal auf Discord:** Der Kanal „frag-die-ki“ entsteht auf eingerichteten Servern von selbst. Nötig ist ein Schlüssel unter „KI“, jede Frage ist eine Anfrage beim Anbieter
- **Einstellen:** „Server und KI“ → „Discord“ → „Fragen-Kanal“. Dort stehen der Schalter, die Grenzen (Vorgabe 10 Fragen je Mitglied und Stunde, 400 am Tag), eigene Hinweise für die KI, ein Feld
  zum Ausprobieren und alles, was gefragt wurde. Unter „Zu prüfen“ findest du unsichere und als falsch gemeldete Antworten. Berichtige sie mit einem Hinweis, er geht vor allem anderen vor
- **Datenschutz:** Der Text der Frage geht ohne Namen an den Anbieter der KI. Frage, Antwort und Discord-Name liegen 90 Tage in der Datenbank. Nenne beides in deiner Datenschutzerklärung
- Ohne „Message Content Intent“ kann der Bot im Kanal nicht mitlesen, dann bleiben der Knopf „Frage stellen“ und `/frage`
- Die Datenbankmigration V113 läuft automatisch

## 0.65.0

- **Absicherungen:** Theaterwachen, Sanitätsdienste und ähnliche Einsätze kommen doppelt so oft. Sechs von zehn dauern 60 bis 180 Minuten und bringen 10 Credits je nötigem Fahrzeug und Minute dazu.
  Lange dauern sie nur bei Spielern mit mindestens viermal so vielen Fahrzeugen, wie der Einsatz braucht. Einstellen unter „System“ → „Absicherungen und Krankentransporte“
- **Krankentransporte:** ebenfalls doppelt so oft, die Dauer bleibt
- **Verfolgungsfahrten:** Der Fluchtweg kommt vom Routing-Dienst, je Verfolgung sind das bis zu fünf Abfragen und in seltenen Fällen ein paar mehr
- Die Datenbankmigration V112 läuft automatisch

## 0.64.0

- **Kartendaten:** Beim Update liest der Installer die vorhandenen OSM-Daten noch einmal neu ein, diesmal für Kasernen, Übungsplätze, Grenzübergänge und andere neue Orte. Das Spiel läuft dabei schon
  wieder. Militärische Anlagen, Gefängnisse und Grenzübergänge erscheinen nie mit Namen
- **Neue Organisationen:** Unter „System“ → „Organisationen“ schaltest du jede einzeln ab. Gebäude und Fahrzeuge bleiben den Spielern dann erhalten
- **Neue Abschnitte unter „System“:** Bundeswehr, Kontrollen und Übungen, Besondere Abläufe, Fehlalarme, Wetter, Staus und Sperrungen, Fahrzeugmarkt, Laufbahn des Personals. Unter „Wirtschaft“ kommen
  die Bank, der Rückbau und neue Prämien dazu. Jede neue Funktion hat einen Schalter unter „Funktionen“
- **Schutz vor Zweitkonten:** Fahrzeuge im Verbund haben eine Preisspanne, höchstens 5 Käufe und Verkäufe in 7 Tagen und 7 Tage Wartezeit. Mit laufendem Kredit geht weder Kauf oder Verkauf unter Mitgliedern noch eine Spende an die Verbundskasse
- **Auszeichnungen:** Neue Seite mit allen Zielen und Credits. Nach dem Update bekommen aktive Spieler viele auf einmal, samt Credits
- **Discord:** Jeder Verbund bekommt den Kanal „termine-und-umfragen“ mit Knöpfen zum Antworten. Vom Forum steht dort nur eine Übersicht der neuesten Themen
- **Verbandsränge:** Das neue Recht „Sprechwünsche“ haben zu Beginn alle Ränge, die Mitglieder verwalten dürfen, „Termine und Umfragen“ alle mit dem Recht für Mitteilungen
- **Inhalte einlesen:** Ein Import darf jetzt 10.000 Einträge haben
- Die Datenbankmigrationen V99 bis V111 laufen automatisch

## 0.63.0

- **Echte Orte:** Beim Update liest der Installer die vorhandenen OSM-Daten einmal neu ein. Das dauert je nach Server eine Weile, das Spiel läuft dabei schon wieder. Bis es fertig ist,
  entstehen die Einsätze wie bisher an gewöhnlichen Adressen
- **Namen:** Schulen, Bahnhöfe, Wälder und andere öffentliche Orte erscheinen mit Namen, Geschäfte und Betriebe nur als „Geschäft“ oder „Lagerhalle“, weil die Einsätze erfunden sind
- **Einstellbar:** Unter „Inhalte“ → „Einsätze“ wählst du bei jeder Vorlage unter „Orte“, wo sie entsteht. Vorlagen, bei denen du den Ort selbst geändert hattest, bleiben, wie sie sind
- Die Datenbankmigration V98 läuft automatisch

## 0.62.0

- **Gebäudekomplex:** 500.000 Credits, 12 Stunden Bauzeit, 15 Stellplätze. Alles davon änderst du unter „Inhalte“ → „Gebäude“ bei der Erweiterung. Neu ist dort der Haken „Ihre Stellplätze nehmen
  auch Anhänger und Abrollbehälter auf“, er geht bei jeder Erweiterung mit Stellplätzen
- **Wechsellader:** Das WLF ist nicht mehr an die Erweiterungen „Abrollbehälter-Stellplatz 1“ und „2“ gebunden. Deren eigener Platz für ein WLF bleibt
- **Verbandsränge auf Discord:** Die Rollen stehen unter zwei neuen Überschriften „Verbünde“ und „Verbandsränge“, deutlich unter denen des Teams, und beginnen immer mit 🔰. Rechte haben sie
  keine. Der Bot legt sie nach dem Update von selbst an, Namen und Farben kommen aus dem Spiel. Weil Discord höchstens 250 Rollen erlaubt, teilen sich gleichnamige Ränge verschiedener
  Verbünde eine Rolle, und es gibt höchstens 60 davon, die häufigsten zuerst. Die Überschriften änderst du unter „Discord“ bei den Namen der Rollen
- **Updates nachts von selbst:** Zwischen 5 und 6 Uhr deutscher Zeit sucht der Server nach einer fertigen neuen Version und installiert sie, mit Backup und Hinweis an die Spieler wie sonst auch.
  Uhrzeit und An/Aus stehen unter „System“ → „Updates“. Startet eine Version nicht, kommt die alte zurück, und der Server versucht diese Version höchstens drei Nächte lang.
  Jedes nächtliche Update steht im Protokoll. Dieses Update hier startest du noch selbst
- Die Datenbankmigrationen V96 und V97 laufen automatisch

## 0.61.1

- **Bereitstellungsraum für globale Lagen:** Beim Erstellen richtest du einen neuen Raum ein, nimmst einen vorhandenen oder verzichtest darauf. Den Beginn rechnet das Formular selbst aus:
  jetzt plus 12 Stunden. Du kannst auch eine eigene Zeit wählen oder sofort beginnen, dann ist der Raum gleich offen
- **Laufende Lagen:** Im Live-Leitstand gibst du einer laufenden globalen Lage beim Einsatz einen Raum, tauschst ihn oder nimmst ihn weg. Das geht auch bei Lagen, die das Spiel selbst gestartet hat
- **Neuer Reiter „Räume“** im Live-Leitstand: alle globalen Räume mit ihren Lagen und den Fahrzeugen aller Spieler. Hier richtest du auch Räume ohne Lage ein, benennst sie um und löst sie auf.
  Ein Raum kann für mehrere Lagen da sein. Mit „Bleibt auch ohne Lage stehen“ schließt er erst, wenn du ihn auflöst
- **Geänderte Einstellung:** Mit 0 Stunden unter „Globale Großschadenslagen“ entfällt der Raum nicht mehr, er öffnet dann erst mit dem Beginn. Die 12 Stunden sind keine Pflicht mehr
- Die Datenbankmigration V95 läuft automatisch. Bestehende Räume und geplante Lagen bleiben, wie sie sind

## 0.61.0

- **Wachen und Leitstellen:** Disponenten übernehmen nur Einsätze, die die Wachen ihrer Leitstelle allein schaffen. Braucht ein Einsatz Fahrzeuge aus zwei Leitstellen, bleibt er für den
  Spieler liegen. Die Zuordnung änderst du auch im Adminbereich beim Gebäude eines Spielers, das steht im Protokoll
- **MTW TZ:** Er steht nur noch mit „Zugtrupp“ (1. oder 2. Technischer Zug) zum Kauf. „Gebäudeteil eingestürzt“, „Deichsicherung“ und „Hausecke nach Fahrzeuganprall eingebrochen“ entstehen
  ebenfalls nur noch mit dieser Erweiterung
- **THW und Feuerwehr:** Neue Fahrzeuge, Anhänger, Erweiterungen, Lehrgänge und Einsätze stehen unter „Inhalte“ und lassen sich dort ändern. Neue Lehrgänge sind „Materialwirtschaft“ und „Gabelstapler“
- **Booster:** „Baugeschwindigkeit“ und „Personalgewinnung“ verkürzen jetzt auch Bauarbeiten und Werbeaktionen, die schon laufen, jede einmal je Stärke. Gerade laufende und
  eingereihte Booster wirken nach dem Update ebenfalls nach
- Die Datenbankmigrationen V92 bis V94 laufen automatisch

## 0.60.0

- **Bereitstellungsräume:** Wie viele ein Spieler gleichzeitig haben darf (3), steht unter „System“ → „Spielablauf“, abschalten lassen sie sich unter „Funktionen“. Bestehende Räume
  bleiben dabei, bis der Spieler sie auflöst. Offline-Disponenten rühren Fahrzeuge in einem Bereitstellungsraum nicht an
- **Globale Großschadenslage:** Wer im Live-Leitstand eine anlegt, setzt jetzt auch den Ort des gemeinsamen Bereitstellungsraums und plant den Beginn mindestens 12 Stunden im Voraus. So lange
  vorher öffnet der Raum. Die Stunden stehen unter „System“ → „Globale Großschadenslagen“, mit 0 entfällt der Raum, und die Lage kann wieder sofort beginnen. Lagen, die das Spiel von selbst startet, haben
  keinen. Läuft zum geplanten Beginn noch eine andere, wartet die neue, bis diese vorbei ist
- Eine globale Lage, die du schon vor dem Update geplant hast, beginnt wie geplant, aber ohne Bereitstellungsraum. Willst du einen, sage sie ab und plane sie neu
- „Zur Wache zurückholen“ im Adminbereich holt Fahrzeuge auch aus einem Bereitstellungsraum
- Die Datenbankmigration V91 läuft automatisch

## 0.59.0

- **Feiertage:** Neuer Bereich „Feiertage“ mit dem Recht für Booster. Je Feiertag stellst du Zeitraum, Deko, Fallendes, den Abstand der Figuren, die Missionen und
  den Bonus ein oder schaltest ihn ab. Alles beginnt und endet um Mitternacht (Zeitzone Berlin), jedes Jahr wieder. Karneval und Ostern richten sich nach dem
  Osterdatum
- Überschneiden sich zwei Feiertage, gilt der weiter oben in der Liste. Der Winter steht ganz unten und füllt die Zeit dazwischen
- „System“ → „Weihnachten“ entfällt, die drei Einstellungen darin werden gelöscht. Hattest du Deko oder Schnee abgeschaltet, stelle das unter „Feiertage“ neu ein. Die
  weihnachtlichen E-Mails bleiben, wie sie sind
- Sind die Missionen unter „System“ → „Funktionen“ abgeschaltet, bleibt an Feiertagen nur das Aussehen
- **Verbandsregeln:** Die Formatierung gibt es auch beim Bearbeiten eines Verbunds im Adminbereich. Auf Discord sah sie der Bereich des Verbunds schon richtig
- Die Datenbankmigration V90 läuft automatisch

## 0.58.0

- **Verbandsevents:** Unter „System“ → „Verbünde“ stehen Höchstdauer, Abstand der Einsätze, Höchstzahl offener Einsätze, größter Umkreis, Mindestzahl der
  Mitglieder, Pause zwischen zwei Events, Aufschlag und die Frist für liegen gebliebene Einsätze. Der Preis je Minute steht unter „Wirtschaft“ → „Kosten“,
  abschalten lassen sie sich unter „System“ → „Funktionen“
- **Events durch das Team:** Unter „Verbünde“ → Verbund → „Verbandsevents“ startest und beendest du Events für einen Verbund. Das kostet ihn nichts und geht auch
  während der Pause. Es steht im Protokoll
- Ein beendetes Event gibt kein Geld zurück. Einsätze daraus, an denen niemand arbeitet, verschwinden eine Stunde nach dem Ende
- **THW-Einsätze:** Für Spieler mit einem THW-Gebäude gilt die Entfernungsgrenze freigegebener Einsätze bei THW-Einsätzen nicht mehr. Unter „System“ → „Verbünde“ kannst
  du dafür eine eigene Grenze setzen
- Das neue Recht „Events“ bekommen alle Ränge mit dem Recht für Großlagen. Die Datenbankmigration V89 läuft automatisch

## 0.57.0

- **Fahrzeuge verkaufen:** Unter „Wirtschaft“ → „Kosten“ steht, wie viel Prozent des bezahlten Preises es zurückgibt (Vorgabe 50). Es zählt höchstens der
  heutige Preis, für geschenkte Fahrzeuge gibt es nichts
- **Leitstellen:** Die Grenze von einer je Spieler ist aufgehoben. Hattest du beim Gebäude „Leitstelle“ eine andere Zahl eingestellt, bleibt sie. Die Pause
  zwischen zwei Einsätzen der Disponenten teilt sich durch die Zahl der besetzten Leitstellen, das Tagespensum gilt je Disponent
- **Creator auf Discord:** Der Kanal „creator“ entsteht auch auf schon eingerichteten Servern von selbst und wird alle zehn Minuten aktualisiert. Abschalten
  lässt er sich unter „Discord“ → „Leben und Spiele“. Einen gelöschten Kanal legt der Bot erst mit „Nur ergänzen“ wieder an
- **Social-Media-Accounts** holen sich in den Wachendetails unter „Personal“ selbst Leute mit frei gewählten Ausbildungen und geben ausgewählten eine Ausbildung
- **MTW OV:** Die Erweiterung „Ortsverbands-Mannschaftstransportwagen“ entfällt. Wer sie hatte oder gerade baute, bekommt zwei allgemeine Stellplätze
- Die Datenbankmigrationen V86 bis V88 laufen automatisch

## 0.56.0

- **Missionen:** Neuer Bereich „Missionen“ mit dem Recht für Booster. Dort stehen je Zeitraum die Zahl der Missionen, der Bonus und die Liste, aus der
  gezogen wird, mit Ziel, Organisation, Anzahl, Credits, Boostern und eigenem Text. Änderungen gelten ab dem nächsten Zeitraum. Abschalten lassen sie sich
  unter „System“ → „Funktionen“
- Einsätze, die Disponenten allein erledigen, zählen nicht. Ausgenommen sind auch die Übungsstadt und temporäre Sitzungen
- **Lehrgänge an mehreren Schulen:** Unter „Inhalte“ → „Lehrgänge“ gibt es das Feld „Gibt es auch an diesen Schulen“. In den Globalen Schulen kannst du
  die neuen Lehrgänge einplanen, bestehende Pläne ändern sich nicht
- Die Datenbankmigrationen V84 und V85 laufen automatisch

## 0.55.0

- **Weihnachten (seit 0.59.0 unter „Feiertage“):** Deko und Schnee laufen vom 1. Dezember bis zum 6. Januar und enden von selbst. Unter „System“ → „Weihnachten“ schaltest du beides
  einzeln ab oder änderst die Dauer
- **Mitarbeiter an Grafikpacks:** Unter „Moderation“ → „Grafiken“ → „Alle Bilder“ steht jetzt, wer ein Bild hochgeladen hat, wenn es nicht der Besitzer
  des Packs war. „Spieler sperren“ trifft den, der hochgeladen hat
- **Ablauf von Einsätzen:** Unter „System“ → „Spielablauf“ stehen die Fristen für eigene (12 Stunden) und freigegebene Einsätze (48 Stunden). Sie zählen ab
  der letzten Bearbeitung, Änderungen greifen innerhalb einer Stunde. Großlagen eines Verbunds haben ihre eigene Frist, globale enden wie bisher
- Die Datenbankmigrationen V82 und V83 laufen automatisch

## 0.54.0

- **Ortsverband Rettungsdienst:** Die Erweiterung „Wasserwacht“ kostet 200.000 Credits und dauert acht Stunden. Ändern kannst du das unter „Inhalte“ →
  „Gebäude“, die neuen Fahrzeuge und Boote unter „Fahrzeuge“ und „Ausrüstung“. Gewässer in der Nähe sind Pflicht, wie bei der Wasserrettung der Feuerwehr
- Neue Rollen für Einsatzvorlagen: `KRAD` und `GWTUS`. Die neuen Vorlagen beginnen mit `seg-krad-`, `seg-tus-` und `seg-boot-`
- Die Datenbankmigration V81 läuft automatisch

## 0.53.0

- **Verbünde auf Discord:** Der Bot legt die Bereiche nach dem Update von selbst nach und nach an. Ein Verbund bekommt einen, sobald ein verknüpftes
  Mitglied auf dem Server ist. Einstellen unter „Server und KI“ → „Discord“ → „Kanäle und Texte“, der Stand steht im „Überblick“. Die Mindestzahl an
  Mitgliedern gilt nur beim Anlegen
- **Grenzen von Discord:** Ein Server fasst 500 Kanäle und 250 Rollen. Ein Bereich braucht acht Kanäle und eine Rolle, deshalb gehen je nach deinen übrigen
  Kanälen etwa 45 bis 55 Verbünde. Weitere warten, bis Platz frei wird
- Der Verbandschat und die Verbandsdaten gehen damit an Discord, auch Namen und Nachrichten von Mitgliedern ohne Verknüpfung. Nenne das in deiner
  Datenschutzerklärung oder schalte die Bereiche ab. Beim Abschalten löscht der Bot sie samt Nachrichten.
  Nachrichten eines gelöschten Spielkontos bleiben auf Discord stehen, bis jemand sie dort löscht
- Was jemand auf Discord löscht, während der Bot nicht verbunden ist, bleibt im Spiel stehen. Wechselst du den Discord-Server, löschst du die Bereiche auf
  dem alten selbst
- Teammitglieder sehen die Bereiche nicht, außer sie haben auf Discord das Recht „Administrator“. Gemeldete Nachrichten stehen wie bisher unter „Moderation“
- Damit der Chat von Discord ins Spiel kommt, braucht der Bot den „Message Content Intent“. Ohne ihn bleibt der Knopf „Schreiben“
- **Tickets von Discord im Spiel:** Öffnet jemand mit verknüpftem Konto auf Discord ein Ticket, führt es das Spiel wie jedes andere, auch im
  Admin-Bereich unter „Tickets“. Ohne Verknüpfung, bei gesperrten Konten oder wenn der Abgleich unter „Verknüpfen und Begrüßen“ aus ist, gibt es das
  Ticket wie bisher nur auf Discord. Schon offene Tickets bleiben, wie sie sind
- **Tagesquiz mit KI:** Nutzt den Schlüssel unter „KI“ und braucht dafür meist zwei Anfragen am Tag, höchstens zehn. Ohne Schlüssel oder ohne Antwort kommt
  die Frage aus deiner Liste. Abschalten unter „Leben und Spiele“
- Die Datenbankmigration V80 läuft automatisch

## 0.51.0

- **Verbünde gestalten sich selbst:** Logo, Banner, Farbe, Motto und Begrüßung. Neue Bilder sind sofort sichtbar. Das Team bekommt einen Hinweis und
  entfernt sie bei Bedarf unter „Moderation“ → „Grafiken“ mit Begründung
- **Eigene Ränge je Verbund:** In der Verbundsakte änderst du Ränge, Aussehen und Bilder ebenfalls. Die bisherigen sechs Ränge bekommt jeder Verbund als Anfang
- **Werbeaktion planen lassen:** Preis je Stärke und Schritt unter „Wirtschaft“ → „Personalwerbung“ (Vorgabe 800 Credits, doppelt so viel wie Werbung
  hauptamtlicher Wachen)
- Die Datenbankmigration V79 läuft automatisch

## 0.50.2

- **Disponenten:** Einstellungen und Tagespensum bleiben gleich. Sie übernehmen jetzt auch begonnene Einsätze, denen etwas fehlt, und beantworten alle
  Sprechwünsche. Neue Einsätze entstehen für sie nur noch, wenn gerade genug Fahrzeuge frei sind
- **Mehrzweckboot:** Die Zugfahrzeuge stehen unter „Inhalte“ → „Ausrüstung“ beim Anh MZB. Die neuen Vorlagen beginnen mit `mzb-`
- **Besatzungen:** Beim ersten Start wechseln Fachkräfte auf hauptamtlichen Wachen einmal auf die Spezialfahrzeuge, die ohne sie im Status 6 stehen
- Die Datenbankmigration V78 läuft automatisch

## 0.50.1

- **Weitere Spieler im Ticket:** Auch das Team fügt im Ticket Spieler hinzu und entfernt sie, beides steht im Protokoll. Höchstens zehn je Ticket. Interne
  Notizen sehen sie nicht
- **Hinweis vor Updates:** Der Installer sagt den Spielern beim Start eines Updates Bescheid, vom Admin-Bereich wie von der Konsole aus. Das klappt ab dem
  Update nach 0.50.1, denn die laufende Version muss den Hinweis schon kennen
- Die Datenbankmigration V77.1 läuft automatisch

## 0.50.0

- **Personalwerbung:** Die Laufzeit steht unter „Wirtschaft“ → „Personalwerbung“ (Vorgabe 12 Stunden je Schritt, Spieler wählen einen bis drei). Preis und
  Zahl der Leute gelten jetzt je Schritt statt je Tag, die Werte selbst ändern sich nicht
- **Booster „Personalgewinnung“** vergibst du wie die anderen unter „Booster“. Er kommt auch als zufälliger Booster in der täglichen Belohnung vor
- Die Datenbankmigration V77 läuft automatisch

## 0.49.0

- **Social-Media-Accounts:** Unter „Spieler“ → Spieler → „Übersicht“ gibst du einem Account den Status (Recht `PLAYERS_MONEY`). Er verlässt dabei seinen
  Verbund und kann keinem mehr beitreten. Wer einen Verbund leitet, übergibt ihn vorher. Der Account kauft, was er will, sein Guthaben bleibt gleich, deshalb
  lassen sich für ihn auch keine Credits buchen. In Dashboard, Statistiken, Ranglisten, Meilensteinen und Discord-Zahlen kommt er nicht vor
- **Temporäre Sitzung:** Der Account wählt im Menü unter „Sitzung“ einen Spieler und spielt mit einer Kopie von dessen Wachen, Fahrzeugen, Personal und
  Gestaltung. Seine eigenen Wachen sind solange ausgeblendet. Der Spieler bekommt eine Nachricht ins Postfach, sonst ändert sich bei ihm nichts. Was dort gerade
  im Einsatz ist, steht in der Kopie auf der Wache, laufende Bauten fehlen
- Die Sitzung endet über „Sitzung beenden“, nach Ablauf (Vorgabe 240 Minuten, einstellbar unter „System“), nach 20 Minuten ohne Verbindung oder wenn du den
  Status entfernst. Die Kopie wird dann vollständig gelöscht
- In der Sitzung gehen Chat, Belohnungen, Verbund, globale Schulen und globale Großlagen nicht
- Die Datenbankmigration V76 läuft automatisch

## 0.48.0

- **Globale Schulen** baust du im Admin-Bereich unter „Globale Schulen“ (Recht „Inhalte bearbeiten“). Du wählst Art, Name und Bauplatz und legst je Lehrgang
  Plätze, Preis (Vorgabe 25.000 Credits je Person), ersten Beginn, Abstand und Dauer fest. „Alle passenden Lehrgänge hinzufügen“ füllt den Plan mit einem Klick
- Die Lehrgänge beginnen von selbst, Termine ohne Teilnehmer fallen aus. Wer angemeldet ist, behält Termin und Preis, auch wenn du den Plan änderst.
  Abreißen geht erst, wenn niemand mehr angemeldet ist, vorher schließt du die Schule
- Nach dem Update gibt es noch keine globale Schule. Ohne Schule erscheint der Menüpunkt bei den Spielern nicht
- **Übersprungene Versionen:** „Server“ → „Updates“ zeigt jetzt die Änderungen aller Versionen, die dir noch fehlen. Nach dem Update listet auch die
  Discord-Meldung alles seit der letzten gemeldeten Version auf, lange Listen auf bis zu fünf Nachrichten verteilt. Der Newsletter macht das schon länger so
- Bei globalen Schulen fängt jeder Tag mit dem ersten Beginn von vorn an. „Lehrgänge abschließen“ beim Spieler beendet auch seine Plätze dort, nicht die
  der anderen
- Unter „System“ → „Verbünde“ stellst du ein, bis zu welcher Entfernung Spieler freigegebene Einsätze anderer sehen (Vorgabe 250 km, 0 = alle)
- Unter „System“ → „Start“ stellst du ein, alle wie viele Tage das Spiel an das Verknüpfen mit Discord erinnert (Vorgabe 7, 0 = nie). Das Fenster kommt nur,
  wenn der Bot läuft und das Verknüpfen erlaubt ist
- **Neues in der Moderation** meldet sich jetzt von selbst: eingereichte Grafikpacks, gemeldete Packs, Gestaltungen, Chatnachrichten und Profile, einmal je
  offenem Fall. Im Admin-Bereich steht die Zahl der offenen Fälle neben „Moderation“ und im Titel des Browsertabs, dazu kommen ein Hinweis und ein Ton. Wer aus
  dem Team gerade spielt, sieht den Hinweis im Spiel. Auf Discord schreibt der Bot in den Teamkanal „moderation“ und erwähnt die Moderatoren. Das schaltest du
  unter „Server und KI“ → „Discord“ → Aufbau bei „Tickets und Meldungen“ aus
- Meldungen zu Teammitgliedern sehen nur höhere Ränge. Auf Discord steht dann kein Name, und der Grund einer Meldung steht nur im Admin-Bereich
- Die Datenbankmigrationen V73 bis V75 laufen automatisch

## 0.47.0

### Für Betreiber

- Neuer Schalter „Liste, wer gerade im Spiel ist“ unter „System“, „Funktionen“. Er gilt für den Knopf „Online“ und den Reiter in der Statistik
- Spieler können sich in ihren Einstellungen aus der Liste nehmen. Sie zählen dann weiter mit, ihr Name fehlt
- Der Verlauf und der Höchstwert kommen aus den Messungen der Server-Statistik. Direkt nach einer Neuinstallation ist er noch leer
- THW-Ortsverbände haben fünf neue Erweiterungen „Größeres Einsatzgebiet“. Kosten, Bauzeit, Radius und zusätzliche Einsätze stehen unter „Inhalte“,
  „Gebäude“. Die beiden neuen Felder gibt es dort für Erweiterungen aller Wachen
- Die Datenbankmigration V72 läuft automatisch

## 0.46.0

### Für Betreiber

- Neuer Bereich „Meilensteine“ mit dem Recht für Booster: Stufen, Credits, Booster und Texte für „gleichzeitig online“ und „registriert“, Laufzeit
  der Belohnung und ob der Bot sich im Ankündigungskanal bedankt. Der Schalter dazu steht unter „System“
- Gleich nach dem Update feiert das Spiel die höchste Stufe, die ihr schon erreicht habt. Niedrigere gelten als übersprungen, damit keine Flut von
  Nachrichten kommt
- Unter „Wirtschaft“ stehen der Zuschlag für Zugführer, ab wie vielen Fahrzeugen er gilt und wie lange Schulen höchstens warten
- Beim Update bekommt in jedem Einsatzleitwagen der Feuerwehr jemand aus der Besatzung die Ausbildung zum Zugführer, bei Freiwilligen mehrere je Wache
- Fahrzeuge mit der neuen Fähigkeit `droneSeats` (unter „Inhalte“, „Fahrzeuge“) rücken wahlweise ohne Drohne aus. Der Wert nennt die Plätze neben ihr
- Die Datenbankmigrationen V68 bis V71 laufen automatisch. V71 stellt das MTF Drohne darauf um: 2 Plätze mit Drohne, 11 ohne. V70 stellt bei allen HLF die Funktion „Rüstfahrzeug“ sicher

## 0.45.0

### Für Betreiber

- Neuer Bereich „Creator-Codes“: Codes anlegen, mit einem Spieler verknüpfen, Belohnungen je Code festlegen oder auswürfeln, Registrierungen ansehen.
  Solange kein Code gilt, sehen Spieler davon nichts
- Neues Recht „Creator-Codes anlegen und ihre Belohnungen festlegen“. Wer schon Booster vergeben und Credits gutschreiben darf, hat es von Anfang an
- Unter „System“ stehen der Schalter „Creator-Codes“ und wie oft das Spiel bestehende Spieler nach einem Code fragt, voreingestellt dreimal
- Die Datenbankmigration V67 läuft automatisch

## 0.44.0

### Für Betreiber

- Feuerwachen haben die neue Erweiterung „Integrierte Leitstelle (ILS)“ für 200.000 Credits und 3 Stunden Bauzeit. Preis, Bauzeit und der Haken
  „Leitstelle in der Wache“ stehen bei den Gebäuden unter „Inhalte“. Die Datenbankmigration V66 ergänzt sie automatisch
- Der erste Update-Newsletter geht mit dieser Version hinaus, wenn Mailversand und Newsletter eingeschaltet sind

## 0.43.0

### Für Betreiber

- Neuer Reiter „Newsletter“ unter „Kommunikation“: Abonnenten, Verlauf, eigene Newsletter mit Probe und die Angaben zum Betreiber unter jeder
  E-Mail. Trage diese Angaben ein, bevor der erste Newsletter hinausgeht
- Neue Versionen, der Beginn von Events und besonderen Belohnungen sowie Neuigkeiten werden von selbst verschickt. Voraussetzung ist der
  Mailversand unter „Server und KI“ → „E-Mail“
- In den Einstellungen bei „Newsletter“ schaltest du jeden Anlass einzeln ab und legst das Tempo fest, voreingestellt sind 10 E-Mails je Minute.
  Mailanbieter begrenzen, wie viele E-Mails am Tag oder in der Stunde hinausgehen. Bei „Start“ stehen die Credits und die 48 Stunden
- Holt das Spiel diese Credits zurück, kann ein Kontostand negativ werden. Einnahmen kommen dann weiter an, kaufen geht erst wieder im Plus
- Die Datenbankmigration V65 läuft automatisch. Der erste Update-Newsletter kommt mit der nächsten Version

## 0.42.0

### Für Betreiber

- Bestätigungen sehen vom 1. bis zum 27. Dezember weihnachtlich aus, danach von selbst wieder normal. Abschalten oder bis zum 6. Januar
  verlängern kannst du das in den Einstellungen bei „E-Mail“
- Die Probe unter „Server und KI“ → „E-Mail“ zeigt auf Wunsch beide Fassungen
- Der Knopf „Zum Spiel“ erscheint nur, wenn der Server seine Domain kennt oder die Adresse des Spiels beim Discord-Bot eingetragen ist

## 0.40.0

### Für Betreiber

- 91 neue Einsatzvorlagen, davon 83 für das THW. Du findest sie unter „Einsätze“ im Inhaltseditor und kannst sie dort ändern oder abschalten
- Zwölf vorhandene Vorlagen fordern mit einer gewissen Wahrscheinlichkeit das THW nach. Vorlagen, die du selbst geändert oder schon mit
  Nachforderungen versehen hast, bleiben unverändert. Die Datenbankmigration V64 läuft automatisch

## 0.39.0

### Für Betreiber

- Neue Massenaktion „Einsätze beenden“ schließt alle offenen Einsätze: für alle Spieler oder einen Verbund, mit voller Vergütung oder ohne Belohnung. Sie braucht das Recht
  „Massenaktionen“ und steht mit deiner Begründung im Audit-Log

## 0.38.0

### Für Betreiber

- Spieler können sich mit Discord und Google registrieren und anmelden. Einrichten unter „Server und KI“ → „Anmeldung“. Ein Anbieter ohne
  Zugangsdaten erscheint nicht auf der Anmeldeseite
- **Discord** geht sofort, wenn das Client-Secret deines Bots schon für das Verknüpfen eingetragen ist. Willst du das nicht, nimm den Haken heraus
- **Google** braucht eine Domain mit HTTPS und einen kostenlosen OAuth-Client. Die Schritte stehen auf der Seite. Der Server muss dafür
  `oauth2.googleapis.com` und `openidconnect.googleapis.com` erreichen
- Ist der Mailversand eingerichtet, bekommt jedes neue Konto einen Code zum Bestätigen seiner E-Mail-Adresse. Unbestätigte Adressen bleiben nutzbar,
  gesperrt wird deshalb niemand
- Wer sich mit Discord registriert, bekommt für die erste bestätigte Adresse 10.000 Credits. Betrag und Abschalten: Einstellung „Credits für die
  bestätigte E-Mail-Adresse nach dem Registrieren mit Discord“ unter „Start“
- In der Spielerakte steht, womit sich ein Spieler anmeldet und ob seine Adresse bestätigt ist
- Ein ersetztes Passwort trennt Discord und Google von der Anmeldung des Kontos
- Codes für ein neues Passwort kommen bei Konten ohne Passwort nur dann über Discord, wenn sich der Spieler auch mit diesem Discord anmeldet
- Die Datenbankmigration V63 läuft automatisch

## 0.37.0

### Für Betreiber

- „Passwort vergessen?“ verschickt Codes über den Discord-Bot (Direktnachricht an Konten, die seit mindestens sieben Tagen verknüpft sind) und per E-Mail. Der Bot reicht, wenn er schon
  verbunden ist. Für E-Mails trägst du unter „Server und KI“ → „E-Mail“ den Postausgang deines Mailanbieters ein und schickst dir eine Probe
- Der Server braucht dafür ausgehend den Port des Mailanbieters, meist 587 oder 465
- Ohne beide Wege nennt die Anmeldeseite das Team. Ein neues Passwort erzeugst du wie bisher in der Spielerakte
- Für das Verknüpfen mit Discord gibt es einmalig 15.000 Credits. Wer schon verknüpft ist, bekommt sie beim ersten Start nach dem Update. Betrag und
  Abschalten: Einstellung „Einmalige Credits für das Verknüpfen mit Discord“ unter „Start“
- Neue Einstellungen unter „Bauen“: Stunden, in denen das Verschieben von Gebäuden kostenlos ist, Preis danach und Abstand zwischen zwei Umzügen
- Der Lkw NEA 50 ist abgeschaltet. Vorhandene werden beim Update zu MzGW mit Anhänger, die Alarmvorlagen passen sich an. Hast du die beiden THW-Einsätze
  für Pflegeheim und Kühlhaus selbst geändert, prüfe ihre Freischaltung: Die NEA 50 gibt es nur mit der Fachgruppe Notversorgung
- **Discord:** Die Kanäle sind neu geordnet. Ganz oben steht „Auf einen Blick“ mit der Adresse des Spiels und den Zahlen, darunter „Leitstelle“ mit
  Begrüßung, Regeln, Rollen, Verknüpfen und Tickets, dann „Neuigkeiten“. Die eigenen Sprachkanäle stehen bei den übrigen Funkkreisen. Einen schon
  eingerichteten Server ordnest du unter „Server und KI“, „Discord“ mit „Gestaltung und Rechte anwenden“ um. Dabei ziehen die Kanäle samt
  Nachrichten um, gelöscht wird nichts. Namen und Rechte, die du in Discord von Hand geändert hast, setzt der Knopf zurück
- Neue Einstellung unter „Ehrenamtliche Wachen“: Anteil der Kreuzungen, an denen Ehrenamtliche auf dem Weg zur Wache Rot haben. Vorgabe 0,3, mit 0 fahren sie durch
- Behoben: Seit 0.35.0 ließ sich das Spiel nicht neu installieren, und Befehle wie `create-admin`, `reset-password`, `reset-2fa` und `hardreset` brachen ab
- Die Datenbankmigrationen V58 bis V62 laufen automatisch

## 0.36.0

### Für Betreiber

- **Einsatztempo:** Spieler wählen kein eigenes Arbeitstempo mehr, die Einstellung für die höchste Stufe entfällt. Unter „System“, „Einsatztempo“ bleibt
  „Arbeitstempo am Einsatzort für alle“. Laufende Arbeiten stellt das Update auf das gemeinsame Tempo um,
  schon begonnene Behandlungen von Patienten enden wie geplant
- **Funk:** Neue Stimmen und Hintergrundgeräusche ersetzen die alten Aufnahmen, 235 Sätze und 12 Geräusche mit zusammen 4,3 MB, erzeugt mit ElevenLabs.
  Der Server braucht dafür weiterhin keinen Zugang. Gesprochen werden nur angenommene Sprechwünsche, der Schalter unter „System“, „Funktionen“ bleibt derselbe
- Die Datenbankmigration V57 läuft automatisch

## 0.35.0

### Für Betreiber

- **Discord mit einem Klick verknüpfen:** Einmal einrichten unter „Server“, „Discord“, „Bot und Aufbau“, „Verknüpfen mit einem Klick“. Dort steht die
  Weiterleitungsadresse, die im Entwicklerportal von Discord unter „OAuth2“, „Redirects“ eingetragen wird, und das Feld für das Client-Secret.
  Voraussetzung ist die „Adresse des Spiels“ unter „Aussehen“ oder eine Domain des Servers. Ohne Einrichtung bleibt es beim Code
- Die Datenbankmigration V56 läuft automatisch

## 0.34.0

### Für Betreiber

- **Lehrgänge:** Ein Fahrzeug bringt die Teilnehmer zur Schule und steht so lange im Status 6. Lehrgänge, die beim Update schon laufen, enden wie bisher.
  Welche Lehrgänge aufeinander aufbauen, wie lange sie dauern und was eine Schule zusätzlich lehrt, änderst du unter „Inhalte“
- Lehrsäle eigener Schulen lassen sich für den Verbund freigeben. Schalter und Höchstgebühr stehen unter „Wirtschaft“, „Ausbildung“
- **Einzelruf und Funk der Leitstelle:** Häufigkeit, Abstand und Credits stehen unter „Wirtschaft“, die Schalter unter „System“, „Funktionen“, die Sätze unter
  „Texte“. Mit KI kostet jeder Einzelruf wenige Anfragen aus ihrem Kontingent, ohne KI geht es auch
- **Stimmen:** 191 Aufnahmen liegen dem Spiel bei (3,5 MB), erzeugt mit ElevenLabs. Der Server braucht dafür keinen Zugang und ruft nichts ab
- **THW:** Automatisch vergebene Funkrufnamen werden beim Update einmal auf die neue Regelung umgestellt, selbst vergebene bleiben. Das Muster steht unter
  „Texte“, „Funkrufnamen“
- **Übungsstadt:** Neue Spieler dürfen sie wählen. Bauplätze stehen unter „Texte“, der Schalter unter „System“, „Funktionen“
- Die Datenbankmigrationen V48 bis V55 laufen automatisch

## 0.33.0

### Für Betreiber

- **Einsatztempo:** Neue Werte unter „System“, „Einsatztempo“ für die größte Häufigkeit neuer Einsätze, das größte Arbeitstempo, die Dauer aller Arbeiten sowie
  Fahrgeschwindigkeit mit und ohne Sonderrechte. Die größte Häufigkeit stand bisher höchstens auf 2, das Update setzt sie auf 5
- **Teamränge** sind nach Bereichen geordnet, neu ist die Support-Leitung. Niemand verliert einen Rang oder ein Recht. Test-Supporter sehen
  jetzt Dashboard und Spieler, Moderatoren bearbeiten Tickets, Senior-Moderatoren verwalten Verbünde
- **Discord, Rollen:** Wer nicht verknüpft ist, trägt „Nicht verknüpft“. Die Überschriften der Rollen hat jeder, die des Teams nur, wer einen
  Teamrang oder eine Rolle des Teams hat. Der Bot verteilt sie von selbst, auch an alle, die schon da sind
- **Discord, Rolle des Bots:** Er gibt sich eine eigene Rolle mit „Administrator“, wenn er dieses Recht auf dem Server hat. Meldet „Bot und
  Aufbau“, dass es fehlt, lade ihn einmal über „Bot auf einen Server einladen“ neu ein, dabei bleibt alles erhalten. Ganz oben steht die Rolle
  nur, wenn du in Discord die Rolle, die er beim Einladen bekommen hat, an die Spitze ziehst
- **Discord, neue Funktionen:** eigene Sprachkanäle, Stufen, Tagesquiz, Blitzalarm, Wochenbeste, Umfragen, Vorschläge und Zahlen in der Kanalliste.
  Alles steht unter „Leben und Spiele“, ist nach dem Update an und einzeln abschaltbar. Gewinnspiele startest du unter „Gewinnspiele“
- Einmal „Nur ergänzen“ unter „Bot und Aufbau“ legt die neuen Kanäle an. Bis dahin bleiben die Funktionen, die einen eigenen Kanal brauchen, still
- Für Stufen speichert das Spiel zu jedem Mitglied, das schreibt oder spricht, Kennung, Name, Punkte, Zahl der Nachrichten und Minuten im
  Gespräch. Inhalte speichert es nicht. Nenne es in deiner Datenschutzerklärung
- **Verbandswerbung:** Der Knopf zum Beitreten braucht die Adresse des Spiels. Vorgabe ist die Domain des Servers. Läuft das Spiel ohne Domain
  oder unter einer anderen, trag sie unter „Aussehen“ ein
- Die Datenbankmigrationen V45 bis V47 laufen automatisch

## 0.32.0

### Für Betreiber

- Neues Gebäude „Leitstelle“ mit Disponenten. Anzahl, Ausbildungsdauer, Einsätze je Tag, Anteil der Credits, Einstellkosten und Abstände stehen
  unter „Wirtschaft“, „Leitstellengebäude“. Der Schalter steht unter „System“, „Funktionen“
- Preis, Bauzeit und Voraussetzungen des Gebäudes änderst du unter „Inhalte“, „Gebäude“. Dort lässt sich jetzt für jeden Typ festlegen, wie viele
  ein Spieler haben darf
- Tag und GitHub-Release entstehen ab jetzt von selbst, sobald eine neue Version auf `main` liegt und ihre Tests grün sind
- Die Datenbankmigration V44 läuft automatisch

## 0.31.0

### Für Betreiber

- Neue Seite im Admin-Bereich: „Booster und Belohnungen“. Dort vergibst du Booster an einen Spieler, einen Verbund oder alle, beendest laufende und
  planst besondere Belohnungen. Die Silvester-Belohnung 2027 ist schon angelegt und lässt sich dort ändern
- Neues Recht „Booster vergeben und besondere Belohnungen planen“. Alle Teamränge, die Credits ändern oder Events planen dürfen, haben es nach dem Update
- Beträge der täglichen Belohnung, Aufpreis für das Presslufthorn sowie Stärke, Dauer und Verbundsanteil der zufälligen Booster: „Wirtschaft“.
  Schalter für beide Funktionen: „System“
- Die Datenbankmigration V43 läuft automatisch

## 0.30.0

### Für Betreiber

- **Discord:** Der Bot meldet neue Videos eines TikTok-Accounts, mit Vorschaubild, Knopf und Benachrichtigung. Einstellen: Admin-Bereich,
  „Server“, „Discord“, „TikTok“. Danach unter „Bot und Aufbau“ einmal „Nur ergänzen“, das legt Kanal und Rolle an
- Die Funktion ist nach dem Update aus. Kanal, Benachrichtigung, Text und Abstand der Abfragen sind einstellbar
- Der Server muss dafür `www.tiktok.com` und die Bildserver von TikTok erreichen, alle Adressen stehen in [INSTALL.md](../INSTALL.md#discord-bot)
- Der Bot bekommt eine neue feste Rolle „Neue TikToks“. Gibt es bei dir schon eine Rolle zur Wahl mit diesem Namen, benenne eine davon um
- **Discord:** Neue Registrierungen meldet der Bot in „registrierungen“, sichtbar nur für Leitung, Moderation und Support. Den Kanal legt
  ebenfalls „Nur ergänzen“ an, gemeldet wird, wer sich danach registriert. Abschalten: „Discord“, „Kanäle und Texte“. Nenne es in deiner
  Datenschutzerklärung, der Spielername geht dabei an Discord
- Die Datenbankmigrationen V41 und V42 laufen automatisch

## 0.29.0

### Für Betreiber

- Das Update braucht keine Datenbankmigration und keine neuen Einstellungen
- Neue Konten beginnen in der einfachen Ansicht. Bestehende Konten behalten ihre gewohnte Ansicht und ihre Fenster, sehen aber die neuen Farben
- Der Admin-Bereich hat dieselben neuen Farben und Schriften, an den Funktionen ändert sich nichts

## 0.28.0

### Für Betreiber

- Neue Werte im Admin-Bereich: Credits je vor Ort versorgtem Patienten und Preis des Telenotarztes unter „Wirtschaft“, Minuten bis zur
  Verschlechterung und größte Fahrzeit für rot eingestufte Patienten unter „System“, „Patienten“
- `transport.bedMinutes` gilt jetzt für gelb eingestufte Patienten und Krankentransporte. Rote bleiben anderthalbmal so lang, grüne halb so lang
- Die Datenbankmigration V40 läuft automatisch. Patienten in laufenden Einsätzen werden wie bisher zu Ende versorgt, ohne Akte
- Krankheitsbilder und Maßnahmen gehören zum Spiel und stehen in `seed/patient-conditions.json`. Für eigene Einsatzvorlagen sucht das Spiel
  das Krankheitsbild nach Stichwort, Beschreibung und Fachabteilung selbst aus

## 0.27.0

### Für Betreiber

- Die Spielseite lädt sich nach einem Update selbst neu, sobald kein Dialog offen ist und niemand tippt. Das gilt ab dem nächsten Update.
  Wer dieses Update mit offener Seite erlebt, muss sie noch einmal selbst neu laden (Strg + F5)
- Neue Ausrüstung, Fahrzeugfunktionen und Einsatzvorlagen kommen beim Start von selbst dazu. Preise und Werte änderst du wie gewohnt unter „Inhalte“
- Die Datenbankmigration V39 läuft automatisch. Sie nimmt AB-Mess, AB-Teleskopstapler und die drei neuen Abrollbehälter in die
  Abrollbehälter-Stellplätze der Feuerwache auf. Die ersten zwei ließen sich bisher nicht kaufen

## 0.26.0

### Für Betreiber

- 17 Teamränge statt fünf, dazu frei wählbare Namen und Farben. Bestehende Teammitglieder behalten Rang und Rechte. Zuteilen und einstellen:
  „Team und Rechte“
- „Leitender Admin“ und „Stellvertretende Projektleitung“ beginnen mit den Rechten, die der Admin bei dir hat, dazu „System“
- Neue Seite „Ränge“ (Recht „Wirtschaft“): Namen, Symbole, Farben, Schwellen und Prämien der 20 Spielerränge ändern, Ränge anlegen und
  streichen. In der Spielerakte lassen sich die Punkte eines Spielers setzen
- Das Update berechnet die Punkte aus allen bisherigen Vergütungen im Kontoauszug, zahlt dafür aber keine Prämien
- Die drei Stufen Einsteiger, Fortgeschritten und Profi entfallen. Ankündigungen dafür gelten jetzt von einem Rang bis zu einem anderen.
  Eine Rundnachricht an eine Stufe, die beim Update noch läuft, endet
- **Discord:** Der Bot legt nach dem Update von selbst 37 Rollen für Spieler- und Teamränge an, verteilt sie an alle Verknüpften und löscht die drei
  alten Stufenrollen. Das dauert einige Minuten. Rechte haben die neuen Rollen nicht, die regeln weiter Leitung, Moderation und Support
- Teamränge neben den Namen und auf Discord lassen sich unter „System“, „Funktionen“ abschalten
- Die Datenbankmigration V38 läuft automatisch

## 0.25.0

### Für Betreiber

- Die Verknüpfung mit Discord ist nach dem Update **Pflicht**, sobald der Bot verbunden ist und ein Einladungslink besteht. Auch vorhandene
  Spieler sehen dann zuerst die Seite zum Verknüpfen. Das Team ist im Spiel ebenso betroffen, im Admin-Bereich nicht
- Abschalten: Admin-Bereich, „Server“, „Discord“, „Verknüpfen und Begrüßen“, Haken bei „Verknüpfung ist Pflicht“ entfernen
- Ist der Bot aus oder nicht verbunden, ruht die Pflicht, damit niemand ausgesperrt ist
- Hast du die Texte für Discord schon einmal gespeichert, bleibt dein Wortlaut im Kanal zum Verknüpfen. Den neuen Hinweis auf die Pflicht
  trägst du dort selbst nach
- Gleichzeitige Einsätze gelten jetzt je Wache: „Wirtschaft“, „Einsätze“, Grundwert (3) und Zahl der Fahrzeuge für einen Einsatz mehr
  (3, 0 = nie). Die alten Werte „Grundwert“ und „zusätzlich je Gebäude“ entfallen, eigene Einstellungen dazu gelten nicht mehr
- Offene Einsätze über der neuen Grenze bleiben. Neue entstehen erst, wenn die Wache wieder darunter liegt
- Einsätze der letzten 30 Tage ordnet das Update der nächstgelegenen Wache des Spielers zu, ältere bleiben ohne Wache.
  Vergütungen für Transporte zählen in der Statistik der Wache erst ab dem Update

## 0.24.0

### Für Betreiber

- **Neue Aufgabe für Moderatoren:** eingereichte Grafikpacks unter „Moderation“, „Grafiken“ prüfen. Ohne Freigabe erscheint nichts in der
  Galerie. Worauf zu achten ist, steht im [Admin-Handbuch](ADMIN-HANDBUCH.md#grafikpacks-freigeben)
- Bilder der Spieler liegen in der Datenbank und damit in jedem Backup. Die Grenze je Spieler steht unter „System“, dort lassen sich
  Grafikpacks und Galerie auch abschalten
- Ist die KI eingerichtet, spielt sie beim Notruf den Anrufer und zählt dafür auf dein Kontingent beim Anbieter, voreingestellt höchstens
  1.000 Antworten am Tag. Abschaltbar unter „Wirtschaft“, „Notrufabfrage“
- Die Datenbankmigration V36 läuft automatisch

## 0.23.0

### Für Betreiber

- **Discord, einmalig:** im Reiter „Discord“ „Nur ergänzen“ wählen. Der Bot legt dann „events“, „großschadenslagen“, „verbandswerbung“ und
  zwei Rollen für Benachrichtigungen an. Bis dahin erscheinen Events und Großschadenslagen bei den Ankündigungen, Werbung ist noch nicht buchbar
- Globale Großschadenslagen: im Live-Leitstand starten, Empfänger „Alle gemeinsam“. Dazu startet höchstens alle 24 Stunden von selbst
  eine, wenn mindestens drei Spieler aktiv sind. Abschaltbar unter Einstellungen, „Globale Großschadenslagen“
- **Ausgaben der Verbundskasse:** Projekte, Booster, Zuschüsse, Startpaket und Wochenziele stehen in den Spieleinstellungen unter „Verbünde“ (Preise, Stufen,
  Höchstbeträge, Laufzeiten) und lassen sich unter „Funktionen“ abschalten. Gegen Zweitkonten helfen dort der Mindestwert und die höchste Prämie der
  Wochenziele sowie die Höchstzahl der Startpakete in 24 Stunden. Was ein einzelner Verbund ausgibt, steht auf seiner Seite unter „Projekte und Zuschüsse“
- Verbandswerbung kostet 10.000 Credits je Tag aus der Verbundskasse, viermal täglich, höchstens drei Tage. Alles einstellbar unter
  „Verbünde“. Laufende Werbung beendet das Team auf der Seite „Verbünde“
- Die Datenbankmigration V35 läuft automatisch

## 0.22.0

### Für Betreiber

- **Discord-Bot, einmalig nötig:** im Entwicklerportal unter „Bot“ den „Server Members Intent“ einschalten, den Bot über den Einladungslink
  noch einmal einladen (er braucht mehr Rechte), „Neu verbinden“ und danach „Leeren und neu aufbauen“ oder „Gestaltung und Rechte anwenden“
- Der Bot stellt Rollen, Rechte, Kanäle und Aussehen des Discord-Servers vollständig ein, alles ist im Admin-Bereich änderbar
- Neue Rolle „Support“ für Tickets ohne Rechte zur Moderation
- Automatische Moderation gegen Spam, Einladungen und gesperrte Wörter ist eingeschaltet, Begrüßung neuer Mitglieder ebenso
- Tickets aus dem Spiel erscheinen auf Discord, interne Notizen nicht. Abschaltbar unter „Verknüpfen und Begrüßen“
- „Überblick“ für den Bot: als Bot schreiben, Eingriffe der Moderation, verknüpfte Konten
- Neuer Reiter „Auslastung“ unter „Server und KI“: Prozessor, Speicher, Festplatte und Datenbank mit Verlauf bis 90 Tage
- Die Datenbankmigration V34 läuft automatisch

## 0.21.0

### Für Betreiber

- KI: Anbieter zur Wahl (Google Gemini, Mistral, Groq, eigener Server), im Admin-Bereich und mit `sudo leitstelle-live ai`
- Rückfragen zu knappen Werbeaktionen abschaltbar (`campaigns.questions`)
- Notarzt vom Krankenhaus: Preis (`economy.doctorCost`) und Halt (`transport.doctorSeconds`) einstellbar, Begleitung durch das NEF
  abschaltbar (`transport.escort`). Übergabe- und Liegezeiten stehen jetzt ebenfalls im Admin-Bereich
- Die KI schreibt neue Funksprüche, solange gespielt wird. Liste, Löschen und „Jetzt neue schreiben“ stehen beim Einrichten der KI, Schalter,
  Abstand und Anteil unter „System“ (`radio.*`). Jeder Lauf ist eine Anfrage an den Anbieter, in der Vorgabe höchstens acht am Tag
- Bodenfahrzeuge sind höchstens 250 km weit alarmierbar, kleinere Werte sind einstellbar (`missions.maxRoadKm`)
- Zeit zum Aufziehen eines Abrollbehälters einstellbar (`turnout.containerSeconds`)
- Schnittstelle: Die Dienstzeit eines Fahrzeugs hat jetzt je Wochentag eine Zeile (`duty.days`), die Einstellung `maxAirDistanceKm` entfällt
- Aus „SEG-Standort“ wird der „Ortsverband Rettungsdienst“. Bestehende sind ab jetzt ehrenamtlich, die Besitzer können das ändern
- Das Update liest die Kartendaten neu ein, für die Adresssuche und die Krankenhäuser. Dafür braucht es rund 9 GB freien Platz und
  den Download. Backups enthalten das Straßenverzeichnis nicht
- Die Datenbankmigrationen ab V28 laufen automatisch

## 0.20.0

### Für Betreiber

- Ausrückzeiten der hauptamtlichen Kräfte je Organisation unter „System“ einstellbar (`turnout.*`)
- Schalter „Gebäude und Fahrzeuge der Mitglieder auf der Karte“ (`feature.allianceMap`)
- Die Wahl zwischen ehrenamtlich und hauptamtlich lässt sich für jeden Gebäudetyp einschalten
- Erweiterungen können Personal mitbringen („Personen, die damit anfangen“)
- Die Änderungsliste und die Discord-Meldung zu einer neuen Version enthalten nur noch Punkte für Spieler. Alles für Betreiber und
  Team steht in dieser Datei
- Schnittstelle: `GET /api/v1/alliance/map`, neue Meldungen `alliance.building` und `alliance.buildingRemoved`

## 0.19.0

### Für Betreiber

- „Leeren und neu aufbauen“ löscht nach einer Sicherheitsabfrage alle Kanäle und Rollen und legt den Server dann neu an. Fehlt dem Bot
  ein Recht dafür, löscht er nichts und nennt den Grund. „Nur ergänzen“ löscht wie bisher nichts
- Emojis in den Namen von Bereichen, Kanälen, Rollen und Knöpfen, eigene Farben für die Rollen
- Alle Nachrichten des Bots sind Embeds mit Überschrift, Farbe und Logo: Willkommen, Regeln, Rollen, Tickets, Protokoll, Neuigkeiten
  und Antworten. Die Farbe ist einstellbar
- Wer die bisherigen Vorgaben gespeichert hatte, bekommt die neuen. Eigene Texte bleiben
- Wem der Discord-Server gehört, der bekommt nach dem Neuaufbau gleich die Rolle „Leitung“

## 0.18.0

### Für Betreiber

- Dienstzeiten lassen sich auch im Admin-Bereich beim Fahrzeug eines Spielers ändern
- Schnittstelle: `PUT /api/v1/vehicles/{id}/duty`, Fahrzeuge kennen `duty` und `offDuty`

## 0.17.0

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

### Für Betreiber

- Fachbereiche zum Start lassen sich unter „Inhalte“, „Gebäude“ bearbeiten, erste Fahrzeuge über den Haken „Als erstes
  Fahrzeug beim Bau wählbar“. Mit „Ab eigenen Gebäuden“ größer als 0 steht eine Organisation nicht zur Wahl
- Selbst geänderte Mindestzahlen für den THW-Ortsverband bleiben beim Update bestehen
- Schnittstelle: `POST /api/v1/buildings` kennt `area`, der Katalog `capacity.startAreas`

## 0.15.1

### Für Betreiber

- Premiumwährung und „Premium bis“ sind aus Spielerakte, Inhalten und Einstellungen verschwunden
- Vorhandene Guthaben sind nicht mehr sichtbar und nicht mehr nutzbar, bleiben aber unverändert in der Datenbank
- Neue Einstellung „Längste Bauzeit in Stunden“ unter „Wirtschaft“, „Bauen“. Sie gilt auch für selbst angepasste Gebäude
- Alarmvorlagen mit einem Boots-Gespann suchen jetzt nach der Funktion des Bootes
- Die alten Gespanne bleiben als abgeschaltete Fahrzeugtypen unter „Inhalte“ stehen
- Schnittstelle: `currency` beim Buchen und alle Felder mit `premium` entfallen

## 0.15.0

### Für Betreiber

- Neuer Bereich „Ausrüstung“ unter „Inhalte“, dort lässt sich jede Eigenschaft ändern
- Erweiterungen können Fahrzeuge freischalten, eigene Plätze und Lagerplätze bringen und eine Wache spezialisieren,
  Einsatzvorlagen können eine Erweiterung verlangen
- In der Spielerakte lässt sich Ausrüstung hinzufügen, verladen und entfernen
- Die Reihenfolge im Kaufmenü steht je Fahrzeug unter „Fähigkeiten“ (`order`)
- Selbst geänderte Fahrzeuge behalten beim Update ihre Kategorie und Funktionen. Ein neuer Import der Straßendaten ist nicht nötig

## 0.14.0

### Für Betreiber

- Neue Einstellungen unter „System“: Anteil der Leute, die mindestens kommen, nötige AGT und Dauer der Pause. Der
  bisherige Anteil einsatzbereiter AGT entfällt
- Zwei neue Funksprüche unter „Texte“
- Fahrzeuge haben eine Kategorie für die Kaufübersicht, sie steht im Admin-Bereich beim Fahrzeug unter „Fähigkeiten“
- Der Einsatzradius sinkt beim Update auf 3000 m, wenn er noch auf 6000 m steht. Ändern lässt er sich unter „System“
- Beim Update lösen sich die festen Besatzungen der Freiwilligen Feuerwehren von selbst auf. Ein neuer Import der
  Straßendaten ist nicht nötig

## 0.13.0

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

## 0.11.0

### Für Betreiber

- **Die KI für die Öffentlichkeitsarbeit läuft jetzt über Groq**, dort gibt es einen kostenlosen Tarif. Ein Schlüssel von
  Anthropic wird nicht mehr benutzt: Richte die KI mit `leitstelle-live ai` neu ein, bis dahin gelten feste Regeln
- Hard-Reset: ausgewählte Teile des Spielstands oder wirklich alles löschen, im Admin-Bereich unter „System“ oder mit
  `leitstelle-live reset`. Vorher entsteht ein Backup
- Wachen, deren Stufe im Admin-Bereich erhöht wurde, behalten ihre Stellplätze, aber nicht die zusätzlichen Zellen.
  Im Admin-Bereich bearbeitete Gebäudetypen bekommen Bauzeit und Stufen erst, wenn du sie dort einträgst
- Bauzeiten, Preis fürs Überspringen und Abriss sind unter „Wirtschaft“ einstellbar, Stufen und Anforderungen unter „Inhalte“

## 0.10.0

### Für Betreiber

- `leitstelle-live ai` richtet auf Wunsch eine KI für die Bewertung der Öffentlichkeitsarbeit ein, siehe
  [INSTALL.md](INSTALL.md#ki-für-die-öffentlichkeitsarbeit). Ohne sie gelten feste Regeln
- Gehalt, Werbung und Ausrückzeiten sind im Admin-Bereich einstellbar. `economy.hireCost` entfällt

## 0.9.2

### Für Betreiber

- Download und Berechnung der Routing-Daten zeigen laufend den Gesamtfortschritt, den aktuellen Abschnitt und die
  Dauer. Meldet sich der Import länger als 90 Sekunden nicht, steht das dabei
- Das ausführliche Protokoll des Imports steht in `/var/log/leitstelle-live/import.log`

## 0.9.1

### Für Betreiber

- Neue Installer-Option `--port`: Sind 80 und 443 schon belegt, zum Beispiel durch einen Proxy in Docker, läuft das
  Spiel auf einem eigenen Port dahinter. Der vorhandene Proxy übernimmt TLS (siehe INSTALL.md)
- Der Installer erkennt belegte interne Ports (8080, 8990, 5432, 6379) vor der Installation und nennt bei belegtem
  Port 80 oder 443 den Ausweg
- INSTALL.md nennt für das Update auf 0.9.0 oder neuer den richtigen Speicherbedarf: rund 10 GB

## 0.9.0

### Für das Team

- Im Formular für Gebäudetypen: Mindestzahl eigener Gebäude und nötiges Gelände. Für Fahrzeugtypen: Luftfahrzeug mit
  Fluggeschwindigkeit und eigenes Muster für den Funkrufnamen. Für Einsätze: Ufer, Berg und Küste als Ort
- Funkrufnamen-Muster für die neuen Organisationen, die SEG und die Hubschrauber

### Für Betreiber

- Die Datenbankmigration V10 läuft automatisch
- Das erste Update auf 0.9.0 lädt die OSM-Daten noch einmal (rund 4,5 GB) und liest Ufer, Berge und Küste aus. Das
  Spiel läuft dabei weiter, der Routing-Graph bleibt unverändert. Schlägt der Schritt fehl, bleibt das Update gültig;
  nur Wasser-, Berg- und Seenotrettung lassen sich bis zum nächsten Versuch nicht bauen

## 0.8.0

### Für das Team

- Meldebilder an 72 mitgelieferten Einsatzvorlagen, bearbeitbar unter „Inhalte“; Sätze des Anrufers unter „Texte“
- Einsätze aus dem Leitstand auf Wunsch als Notruf
- Neue Einstellungen für Anteil und Zuschlag der Notrufe, Hilfsfrist und Nachtzeit, dazu ein Schalter für die
  Notrufabfrage

### Für Betreiber

- Die Datenbankmigration V9 läuft automatisch. Meldebilder werden beim Start ergänzt, auch bei bearbeiteten Vorlagen
- Backend und Routing-Dienst müssen dieselbe Version haben, der Installer aktualisiert beide

## 0.7.0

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

## 0.6.0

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

## 0.5.0

### Für Betreiber

- Die Datenbankmigration V6 läuft automatisch
- Der Zentralgewahrsam, die Großlagen und die Einstellungen `alliance.*` werden beim Start ergänzt.
  Krankenhäuser und Schulen erhalten die neue Angabe, dass auch Verbünde sie bauen dürfen
- Chatnachrichten werden nach 30 Tagen gelöscht, gemeldete nicht

## 0.4.0

### Für Betreiber

- Die Datenbankmigration V5 läuft automatisch
- Vorhandene Wachen erhalten beim ersten Start Grundpersonal und ihre Fahrzeuge volle Besatzungen samt
  Pflichtausbildungen. Niemand muss etwas tun
- Lehrgänge, Gebäude, Fahrzeuge, Vorlagen und die Einstellungen `economy.hireCost` und
  `trainings.durationFactor` werden beim Start ergänzt. Neue Felder vorhandener Gebäude- und Fahrzeugtypen
  werden nachgefüllt, geänderte Werte bleiben

## 0.3.0

### Für Betreiber

- Die Datenbankmigration V4 läuft automatisch
- Neue Gebäude, Fahrzeuge, Vorlagen und Spieleinstellungen werden beim Start ergänzt; vorhandene Vorlagen
  erhalten die Angaben zu Patienten nachgetragen
- Offene Sprechwünsche werden nicht wie andere Funkmeldungen nach einem Tag gelöscht

## 0.2.0

### Für Betreiber

- Die Datenbankmigration V3 läuft automatisch
- Eskalationen und Nachforderungen der mitgelieferten Vorlagen werden auch bei bereits vorhandenen Vorlagen
  nachgetragen; einmal gesetzte Werte überschreibt ein Update nicht
- Offene Live-Verbindungen enden bei Sperre, Passwort- oder Rollenwechsel binnen rund 10 Sekunden
- Der Release-Workflow ergänzt ein vorhandenes Release, statt abzubrechen

## 0.1.0

### Für Betreiber

- Installation auf Debian 12 aus einer Datei, interaktiv oder mit `--non-interactive`
- Update mit automatischem Backup und Rollback, auch nach einem Abbruch
- Verwaltungsbefehl `leitstelle-live` (Status, Logs, Backup, Restore, Teamkonten, Passwort neu setzen, Wartungsmodus, Update)
- Tägliches Backup mit 14 Tagen Aufbewahrung
- TLS per Let's Encrypt, Firewall, Kachel-Cache
- Eigener Routing-Dienst, Ortssuche und Einsatzadressen aus dem OSM-Import
