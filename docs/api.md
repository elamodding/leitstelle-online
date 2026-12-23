# REST-API

Stand: Version 0.6.0.

Alle Spiel-Endpunkte liegen unter `/api/v1` und verwenden JSON. Änderungen an Daten erfolgen nur über REST,
Benachrichtigungen kommen über den [WebSocket](websocket.md). Felder ohne Wert (`null`) fehlen in den
Antworten. Zeitangaben sind ISO-8601 in UTC.

## Anmeldung, Sitzung, CSRF

- Neues Passwort, neue Rolle oder Sperre beenden alle Sitzungen des Kontos (nächste Anfrage: 401). Offene
  [Live-Verbindungen](websocket.md) werden binnen rund 10 Sekunden getrennt.
- Die Sitzung liegt in Redis, das Cookie `LLSESSION` ist `HttpOnly`, `SameSite=Lax`, gilt 14 Tage und ist
  bei TLS `Secure`.
- Ohne Anmeldung erreichbar: `GET /api/health`, `GET /api/v1/config`, `POST /api/v1/auth/login`,
  `POST /api/v1/auth/register`. Alles andere unter `/api/v1` verlangt eine Sitzung.
- CSRF: Der Server setzt das Cookie `XSRF-TOKEN`. Jede Anfrage außer `GET` schickt dessen Wert im Header
  `X-XSRF-TOKEN`, auch Login, Registrierung und Abmeldung. Fehlt das Cookie, holt es ein
  `GET /api/v1/config`. `/internal` ist von CSRF ausgenommen.

## Fehlerformat

```json
{ "message": "Dafür reichen deine Credits nicht aus." }
```

Im Wartungsmodus zusätzlich `"maintenance": true`.

| Status | Bedeutung |
|---|---|
| 400 | ungültige Eingabe |
| 401 | nicht angemeldet oder falsche Zugangsdaten |
| 403 | Zugriff verweigert, CSRF-Token fehlt, Konto gesperrt, Registrierung geschlossen, Recht im Verbund oder im Admin-Bereich fehlt, im Chat stummgeschaltet, Passwort oder Code beim zweiten Faktor falsch |
| 404 | nicht gefunden (auch: gehört einem anderen Spieler; `/api/v1/admin` ohne Teamrolle) |
| 409 | Konflikt (z. B. Name vergeben, Credits reichen nicht, Stellplätze, Betten, Zellen oder Lehrsäle belegt, Einsatz beendet, Sprechwunsch erledigt, Fahrzeug nicht auf der Wache, kein bzw. schon ein Verbund, Verbundskasse reicht nicht) |
| 428 | [Admin-Bereich](#admin-bereich): zweiter Faktor fehlt oder ist abgelaufen |
| 429 | Rate-Limit |
| 500 | interner Fehler |
| 503 | Wartung, Routing nicht erreichbar oder vorübergehender Datenbankfehler |

Standardfehler des Frameworks (z. B. unbekannter Pfad oder falsche Methode) tragen den englischen
Statustext als `message`.

## Rate-Limits

| Bereich | Grenze |
|---|---|
| angemeldet, `GET` unter `/api/v1` | 100 je 10 Sekunden und Spieler |
| angemeldet, andere Methoden unter `/api/v1` | 40 je 10 Sekunden und Spieler |
| Registrierung | 10 je Stunde und IP |
| Login | 30 je 15 Minuten und IP |
| Login | 8 je 15 Minuten je IP und Anmeldename |
| Rückmeldungen | 20 je Minute und Spieler |
| Bewerbungen und Einladungen zusammen | 20 je Minute und Spieler |
| Chatnachrichten | 20 je Minute und Spieler |
| Chatmeldungen | 20 je Minute und Spieler |
| zweiter Faktor (`session/setup`, `session/verify`) | 8 je 15 Minuten und Konto |

Ist Redis nicht erreichbar, werden die Grenzen nicht geprüft.

## Gesundheit und Konfiguration

### GET /api/health

Prüft Datenbank, Redis und Routing. Status 200, bei einem Ausfall 503.

```json
{ "status": "ok", "version": "0.6.0", "database": true, "redis": true, "routing": true }
```

Bei einem Ausfall ist `status` `"gestört"`.

### GET /api/v1/config

Öffentliche Angaben für die Anmeldeseite.

```json
{ "version": "0.6.0", "registrationOpen": true, "maintenance": false }
```

## Konto

### POST /api/v1/auth/register

Die Anmeldung (auch Registrierung) beginnt immer eine neue Sitzung; eine Bestätigung des zweiten Faktors geht
dabei verloren. Bei gesperrtem Konto nennt die 403-Meldung Ende und Grund.

Legt ein Konto an, bucht das Startkapital und meldet an. Antwort: Profil.

```json
{ "name": "Florian_1", "email": "spieler@example.de", "password": "mindestens10" }
```

Name: 3 bis 24 Zeichen (Buchstaben, Ziffern, `_ . -`). Passwort: mindestens 10 Zeichen, höchstens 72 Bytes.
Im Wartungsmodus gesperrt.

### POST /api/v1/auth/login

`login` ist Spielername oder E-Mail-Adresse. Antwort: Profil.

```json
{ "login": "Florian_1", "password": "mindestens10" }
```

Profil:

```json
{ "id": 7, "name": "Florian_1", "role": "PLAYER", "credits": 150000, "premiumCurrency": 0, "gameSpeed": 1,
  "settings": { "maxDistanceKm": 50, "maxAirDistanceKm": 0, "allianceRadio": true } }
```

### POST /api/v1/auth/logout

Beendet die Sitzung. Antwort 204.

### GET /api/v1/me

Eigenes Profil.

### PUT /api/v1/me/speed

Spielgeschwindigkeit: 0 = Pause, 1 = normal, 2 = doppelte Einsatzrate. Antwort: Profil.

```json
{ "speed": 2 }
```

### PUT /api/v1/me/settings

Speichert die persönlichen Einstellungen. Antwort: Profil.

```json
{ "maxDistanceKm": 50, "maxAirDistanceKm": 0, "allianceRadio": true }
```

| Feld | Bedeutung | erlaubte Werte | Vorgabe |
|---|---|---|---|
| `maxDistanceKm` | größte Fahrstrecke angezeigter Fahrzeuge im Einsatzfenster | 1, 5, 10, 20, 40, 50, 100, 200, 300, 400 | 50 |
| `maxAirDistanceKm` | dasselbe für Luftfahrzeuge, 0 = unbegrenzt | 0, 50, 100, 200, 500, 1000 | 0 |
| `allianceRadio` | Verbundsfunk mithören | `true`, `false` | `true` |

Sende immer alle Felder: Fehlende oder unzulässige Werte werden durch die Vorgabe ersetzt und so
gespeichert. Andere gespeicherte Einstellungen bleiben erhalten. Die Entfernung filtert nur die Anzeige im
Client; `alarm` prüft sie nicht. Luftfahrzeuge gibt es noch nicht.

### GET /api/v1/me/transactions?before={id}

Kontoauszug, neueste zuerst, 50 Einträge je Seite. `before` ist optional (ID der ältesten gelesenen
Buchung).

```json
[ { "id": 12, "amount": -11000, "balanceAfter": 59000, "reason": "Fahrzeugkauf: Florian Bremen 1/44-1",
    "createdAt": "2026-01-10T12:00:00Z" } ]
```

## Spielzustand

### GET /api/v1/state

Vollständiger Zustand für Start und Wiederverbindung.

```json
{
  "serverTime": "2026-01-10T12:00:00Z",
  "me": { },
  "buildingTypes": [ ], "vehicleTypes": [ ], "vehicleRoles": [ ], "trainings": [ ], "aao": [ ],
  "buildings": [ ], "vehicles": [ ], "missions": [ ], "radio": [ ],
  "limits": { "maxBase": 2, "maxPerBuilding": 3, "hireCost": 300, "courseFactor": 1.0,
              "foundingCost": 25000, "maxMembers": 50, "ownerShare": 0.5,
              "majorMinMembers": 2, "maxMajors": 1 },
  "alliance": { }, "allianceRequests": [ ], "allianceVehicles": [ ], "allianceRadio": [ ],
  "chat": [ ], "majorTemplates": [ ], "inboxUnread": 0
}
```

`radio` enthält die letzten 50 Funkmeldungen und alle offenen Sprechwünsche, ohne erledigte (`handled`).
Meldungen werden nach einem Tag gelöscht, offene Sprechwünsche bleiben. `missions` enthält nur offene
Einsätze. `aao` sind die eigenen [AAO-Vorlagen](#alarm--und-ausrückeordnung-aao). Das Personal ist nicht
enthalten, siehe [Personal und Lehrgänge](#personal-und-lehrgänge).

`inboxUnread` zählt die ungelesenen Nachrichten im [Postfach](#postfach).

Mit einem [Verbund](#verbünde) gilt außerdem: `buildings` enthält auch die Verbundsgebäude, `missions` auch die
freigegebenen Einsätze und Großlagen des Verbunds. `vehicles` bleiben die eigenen.

| Feld | Inhalt |
|---|---|
| `alliance` | der eigene Verbund wie bei `GET /api/v1/alliance`; fehlt ohne Verbund |
| `allianceRequests` | eigene Bewerbungen und erhaltene Einladungen |
| `allianceVehicles` | Fahrzeuge anderer Mitglieder, die Einsätzen des Verbunds zugeordnet sind |
| `allianceRadio` | die neuesten 50 unerledigten Funkmeldungen der anderen Mitglieder; leer bei abgeschaltetem Verbundsfunk |
| `chat` | die neuesten 100 sichtbaren [Chatnachrichten](#chat), älteste zuerst, ohne gelöschte |
| `majorTemplates` | startbare [Großlagen](#großlagen) (auch ohne Verbund gefüllt) |

Objekte:

Gebäudetypen, Fahrzeugtypen und Lehrgänge tragen `active` (`true`/`false`). Inaktive stehen weiter in den Listen,
lassen sich aber nicht mehr bauen, kaufen oder beginnen.

Gebäudetyp (`buildingTypes`):

```json
{ "id": 6, "key": "krankenhaus", "name": "Krankenhaus", "org": "ems", "cost": 90000, "baseSlots": 0,
  "icon": "hospital",
  "capacity": { "beds": 8, "cells": 0, "departments": ["Innere Medizin", "Chirurgie"], "personnel": 0,
                "staff": [], "classrooms": 0, "seats": 0, "owner": "BOTH" },
  "extensions": [ { "key": "kardiologie", "name": "Fachabteilung Kardiologie", "cost": 40000, "slots": 0,
                    "beds": 2, "cells": 0, "departments": ["Kardiologie"], "personnel": 0, "classrooms": 0 } ] }
```

`capacity` ist die Grundausstattung, `extensions` sind die kaufbaren Erweiterungen. `personnel` ist die
Höchstzahl an Personal, `staff` das Grundpersonal (z. B. `[{ "count": 1, "trainings": ["notarzt"] }]`),
`classrooms` die Zahl gleichzeitiger Lehrgänge, `seats` die Teilnehmerzahl je Lehrgang. `owner` sagt, wer das
Gebäude bauen darf: `PLAYER`, `ALLIANCE` oder `BOTH`.

Fahrzeugtyp (`vehicleTypes`):

```json
{ "id": 9, "key": "nef", "name": "Notarzteinsatzfahrzeug", "shortName": "NEF", "org": "ems", "minCrew": 2,
  "maxCrew": 2, "radioCode": "82", "capabilities": { "roles": ["NEF"] }, "speedFactor": 1.15, "cost": 10000,
  "allowedBuildings": ["rettungswache", "notarztstandort"], "icon": "car",
  "requiredTrainings": [ { "key": "notarzt", "count": 1 } ] }
```

Fahrzeugfunktion (`vehicleRoles`):

```json
{ "key": "LF", "label": "Löschfahrzeug", "labelPlural": "Löschfahrzeuge" }
```

Lehrgang (`trainings`):

```json
{ "id": 3, "key": "gefahrgut", "name": "Gefahrgut", "org": "fire", "durationMinutes": 180, "cost": 3500,
  "school": "feuerwehrschule", "description": "..." }
```

`school` ist der Gebäudetyp, der den Lehrgang anbietet; `cost` gilt je Teilnehmer.

Gebäude:

```json
{ "id": 3, "userId": 7, "typeId": 1, "name": "Wache 1", "place": "Bremen",
  "lat": 53.08, "lon": 8.80, "level": 1, "slots": 4,
  "extensions": [], "beds": 0, "cells": 0, "departments": [], "occupied": 0,
  "personnel": 12, "personnelCapacity": 40, "classrooms": 0, "seats": 0, "courses": [] }
```

`extensions` enthält die Schlüssel der gebauten Erweiterungen. `slots`, `beds`, `cells` und `departments`
rechnen diese ein. `occupied` zählt belegte Betten oder Zellen einschließlich der Transporte, die dorthin
unterwegs sind. Krankenhäuser und Schulen haben keine Stellplätze (`slots: 0`). `personnel` ist die Zahl der
Personen, `personnelCapacity` die Höchstzahl. Verbundsgebäude haben `allianceId` und `userId: 0`. `courses` enthält die laufenden Lehrgänge einer Schule:
`{ "id": 4, "training": "gefahrgut", "participants": 3, "endsAt": "2026-01-10T15:00:00Z" }`.

Fahrzeug:

```json
{ "id": 11, "userId": 7, "buildingId": 3, "typeId": 2, "callsign": "Florian Bremen 1/44-1", "crew": 9,
  "status": 3, "missionId": 21, "trainings": {}, "outOfService": false, "lat": 53.08, "lon": 8.80, "version": 4, "available": false,
  "route": { "distance": 2400.0, "timeMs": 160000, "points": [[8.80, 53.08], [8.81, 53.09]],
             "times": [0, 160000] },
  "departAt": "2026-01-10T12:00:00Z", "arriveAt": "2026-01-10T12:02:40Z" }
```

Während einer Fahrt sind `route`, `departAt`, `arriveAt` gesetzt; `lat`/`lon` ist dann der letzte feste
Standort. `crew` ist die einsatzfähige Besatzung ohne Teilnehmer laufender Lehrgänge, `trainings` zählt, wie
viele davon welche Ausbildung haben. Status 6 (auf der Wache, nicht einsatzbereit): `outOfService`, weniger
als `minCrew` Personen oder eine Pflichtausbildung aus `requiredTrainings` fehlt.

Einsatz:

```json
{ "id": 21, "version": 2, "org": "fire", "keyword": "Pkw in Vollbrand", "description": "...",
  "address": "Hauptstraße, Bremen", "lat": 53.09, "lon": 8.81, "credits": 800, "durationSeconds": 150,
  "workRemainingMs": 150000, "createdAt": "2026-01-10T11:59:00Z",
  "vehiclesEnroute": 1, "vehiclesOnSite": 0, "personnelOnSite": {},
  "requirements": [ { "category": "Fahrzeuge", "label": "Löschfahrzeug", "required": 1, "present": 0 } ],
  "withEnroute": [ { "category": "Fahrzeuge", "label": "Löschfahrzeug", "required": 1, "present": 1 } ],
  "helpfulTypes": [ [ 1, 2, 3 ] ],
  "persons": [ { "id": 8, "userId": 7, "missionId": 21, "kind": "PATIENT", "name": "Anna Becker",
                 "department": "Chirurgie", "needsDoctor": false, "needsTransport": true, "role": "RTW",
                 "state": "TREATING", "treatmentMs": 90000, "remainingMs": 90000,
                 "treatedUntil": "2026-01-10T12:03:00Z", "vehicleId": 14 } ],
  "reports": [ { "id": 4, "author": "Florian_1", "text": "Feuer aus.", "createdAt": "2026-01-10T12:01:00Z" } ],
  "ownerId": 7, "ownerName": "Florian_1", "allianceId": 2, "major": false, "vehicleIds": [14] }
```

`requirements` zählt Fahrzeuge vor Ort (Status 4 und 5) und solche, die von diesem Einsatz aus jemanden
abtransportiert haben; `withEnroute` zusätzlich die anfahrenden. Brauchen die Personen vor Ort Fahrzeuge, die
die Vorlage nicht nennt (z. B. RTW oder NEF), stehen diese mit in der Liste. Anforderungen an Ausbildungen
haben die `category` `"Ausbildungen"`; `present` zählt die Personen mit dieser Ausbildung in den Besatzungen. `vehiclesOnSite` zählt Status 4
und 5. `workEndsAt` ist gesetzt, solange abgearbeitet wird. `workRemainingMs: 0` ohne `workEndsAt` heißt: Die
Arbeit ist fertig, der Einsatz wartet auf den Abtransport.

- `special`: `"ADMIN"`, `"EVENT"` oder `"TEST"` (ohne Vergütung) bei vom Team erzeugten Einsätzen, sonst fehlt das Feld. Solche Einsätze
  zählen nicht zur Höchstzahl und nicht als laufende Großlage.
- `ownerId`, `ownerName`: Besitzer, bei Großlagen wer sie gestartet hat. `allianceId` ist gesetzt, wenn der
  Einsatz für den Verbund freigegeben ist oder eine Großlage ist (`major`). `vehicleIds` nennt die zugeordneten
  Fahrzeuge aller Beteiligten.
- `persons`: Patienten (`PATIENT`) und Gefangene (`PRISONER`), auch bereits abtransportierte. `role` ist die
  Fahrzeugfunktion, die die Person versorgt und transportiert. `department` und `needsDoctor` betreffen nur
  Patienten. `state`: `WAITING`, `TREATING`, `READY` (an der Einsatzstelle), `TRANSPORT`, `HANDOVER`,
  `ADMITTED` (belegt Bett oder Zelle), `DONE`. `remainingMs` ist die offene Versorgungszeit; während
  `TREATING` gilt `treatedUntil`. `vehicleId` und `buildingId` fehlen, solange nicht zugeordnet.

- `helpfulTypes`: je Anforderung (gleiche Reihenfolge wie `requirements`) die IDs der Fahrzeugtypen, die etwas
  dazu beitragen.
- `reports`: Einsatzverlauf, neueste zuerst, höchstens 30 Einträge. Ohne `author` stammt der Eintrag vom Spiel
  (Eskalation, Nachforderung).
- `previousKeyword`: nach einer Eskalation das vorherige Stichwort. Die Eskalation ersetzt Stichwort,
  Organisation, Beschreibung, Anforderungen, Dauer und Credits; eine Nachforderung erhöht Anforderungen und
  Credits. Ob und was eintritt, wird dem Client vorher nicht mitgeteilt.

Funkmeldung:

```json
{ "id": 5, "vehicleId": 11, "missionId": 21, "status": 3, "text": "Einsatz übernommen",
  "createdAt": "2026-01-10T12:00:00Z", "handled": false, "userId": 7, "callsign": "Florian Bremen 1/44-1" }
```

Eine Meldung mit `status: 5` und `handled: false` ist ein offener Sprechwunsch (siehe
[Transport](#transport-sprechwunsch)). Meldungen ab der Abfahrt zum Transportziel haben keine `missionId`.

## Orte

### GET /api/v1/places?q={text}

Orte, deren Name mit der Eingabe beginnt (mindestens 2 Zeichen, höchstens 8 Treffer).

```json
[ { "name": "Bremen", "kind": "city", "postcode": "", "lat": 53.08, "lon": 8.80 } ]
```

## Gebäude und Fahrzeuge

### POST /api/v1/buildings

Baut ein Gebäude (`feuerwache`, `rettungswache`, `notarztstandort`, `polizeirevier`,
`bereitschaftspolizei`, `krankenhaus`, `feuerwehrschule`, `rettungsschule`, `polizeischule`). Es muss in Deutschland liegen und höchstens 300 m von einer
befahrbaren Straße entfernt sein. `name` höchstens 60 Zeichen, ohne Steuerzeichen. Antwort: Gebäude.
Gebäude mit `owner: "ALLIANCE"` (`zentralgewahrsam`) lassen sich hier nicht bauen (400), siehe
[Verbundsgebäude](#verbundsgebäude).

Das Grundpersonal ist im Preis enthalten:

| Gebäudetyp | Grundpersonal (Mindestzahl) | Höchstzahl |
|---|---|---|
| `feuerwache` | 12 | 40 |
| `rettungswache` | 4 | 14 |
| `notarztstandort` | 2, davon 1 mit Ausbildung Notarzt | 6 |
| `polizeirevier` | 6 | 16 |
| `bereitschaftspolizei` | 9 | 60 |

```json
{ "type": "feuerwache", "name": "Wache Nord", "lat": 53.08, "lon": 8.80 }
```

### POST /api/v1/buildings/{id}/extensions

Kauft eine Erweiterung aus `extensions` des Gebäudetyps. Jede gibt es je Gebäude einmal. Antwort: Gebäude.

```json
{ "key": "kardiologie" }
```

| Gebäudetyp | `key` |
|---|---|
| `krankenhaus` | `unfallchirurgie`, `kardiologie`, `neurologie`, `paediatrie`, `bettenhaus` |
| `polizeirevier` | `zellentrakt` |
| `feuerwehrschule`, `rettungsschule`, `polizeischule` | `lehrsaal`, `lehrsaal-2` (je ein weiterer Lehrsaal) |

Fremdes oder unbekanntes Gebäude: 404. Gibt es die Erweiterung dort nicht: 400. Schon gebaut oder Credits
reichen nicht: 409.

### POST /api/v1/buildings/{id}/vehicles

Kauft ein Fahrzeug. Der Typ muss zum Gebäude passen (`allowedBuildings`). Antwort: Fahrzeug.

| Typ | Gebäude |
|---|---|
| `tsf-w`, `lf-20`, `hlf-20`, `dlk-23`, `elw-1`, `elw-2`, `rw`, `gw-gefahrgut`, `gw-hoehenrettung`, `gw-taucher` | `feuerwache` |
| `rtw`, `ktw`, `itw`, `kdow-orgl` | `rettungswache` |
| `nef` | `rettungswache`, `notarztstandort` |
| `fustw`, `diensthundewagen` | `polizeirevier` |
| `grukw`, `befkw` | `bereitschaftspolizei` |

Pflichtausbildungen (mindestens so viele Personen der Besatzung):

| Typ | Ausbildung |
|---|---|
| `elw-2` | 2 × `elw2-fuehrung` |
| `gw-gefahrgut` | 2 × `gefahrgut` |
| `gw-hoehenrettung` | 4 × `hoehenrettung` |
| `gw-taucher` | 3 × `taucher` |
| `nef` | 1 × `notarzt` |
| `itw` | 1 × `intensivtransport`, 1 × `notfallsanitaeter` |
| `kdow-orgl` | 1 × `orgl` |
| `diensthundewagen` | 1 × `diensthund` |
| `befkw` | 2 × `einsatzfuehrung` |

Das neue Fahrzeug wird mit freien Kräften der Wache besetzt. Reichen sie nicht für Mindestbesatzung und
Pflichtausbildungen, bleibt es unbesetzt in Status 6.

```json
{ "type": "lf-20" }
```

Je Organisation muss das erste Fahrzeug das Grundfahrzeug sein (Löschfahrzeug, Rettungswagen bzw.
Funkstreifenwagen), sonst antwortet der Server mit 409.

Solange der Spieler noch kein Grundfahrzeug besitzt, lehnt der Server auch Bauten, Erweiterungen, Einstellungen
und Lehrgänge mit 409 ab,
nach denen keine passende Wache da wäre oder das Geld für das Grundfahrzeug fehlen würde.

### PATCH /api/v1/vehicles/{id}

Ändert den Funkrufnamen (höchstens 60 Zeichen). Antwort: Fahrzeug.

```json
{ "callsign": "Florian Bremen 1/44-1" }
```

### PUT /api/v1/vehicles/{id}/station

Verlegt ein Fahrzeug samt Besatzung auf eine andere eigene Wache. Antwort: Fahrzeug.

```json
{ "buildingId": 5 }
```

Nur aus Status 2. Das Fahrzeug erhält Status 1, gehört sofort zur neuen Wache und fährt ohne Sonderrechte über
die Straße dorthin. Schon auf dieser Wache oder Typ passt nicht zum Gebäude: 400. Fremdes oder unbekanntes
Fahrzeug oder Gebäude: 404. Nicht in Status 2, kein Stellplatz, nicht genug Platz für die Besatzung oder ein
Teil davon in einem Lehrgang: 409.

### GET /api/v1/vehicles/{id}/missions

Einsatzhistorie: die letzten 20 Einsätze des Fahrzeugs, neueste Alarmierung zuerst. `state` ist `OPEN`, `DONE`
oder `EXPIRED`. Für fremde oder unbekannte Fahrzeuge ist die Liste leer.

```json
[ { "missionId": 21, "keyword": "Pkw in Vollbrand", "address": "Hauptstraße, Bremen",
    "alarmedAt": "2026-01-10T12:00:00Z", "state": "DONE" } ]
```

## Personal und Lehrgänge

Besatzungen ändern sich nur, solange das Fahrzeug auf der Wache steht (Status 2 oder 6). Sonst antworten
`crew`, `crew/auto` und `service` mit 409, ebenso Entlassungen und Lehrgänge, die die Besatzung eines
ausgerückten Fahrzeugs betreffen. Fremde oder unbekannte Wachen, Fahrzeuge und Personen: 404.

### GET /api/v1/personnel

Das gesamte eigene Personal.

```json
[ { "id": 31, "userId": 7, "buildingId": 3, "name": "Anna Becker", "vehicleId": 11,
    "trainings": ["gefahrgut"], "course": "zugfuehrer", "courseEndsAt": "2026-01-10T14:00:00Z" } ]
```

`vehicleId` ist das fest zugeteilte Fahrzeug; die Zuteilung bleibt während eines Lehrgangs bestehen. `course`
und `courseEndsAt` sind nur während eines Lehrgangs gesetzt.

### POST /api/v1/buildings/{id}/personnel

Stellt 1 bis 50 Personen ohne Ausbildung ein, je `limits.hireCost` Credits. Antwort 204. Höchstzahl der Wache
überschritten oder Credits reichen nicht: 409.

```json
{ "count": 2 }
```

### POST /api/v1/buildings/{id}/personnel/dismiss

Entlässt Personen dieser Wache (höchstens 200), ohne Erstattung. Antwort 204.

```json
{ "ids": [31, 32] }
```

Es muss mindestens so viel Personal bleiben wie das Grundpersonal, samt dessen Ausbildungen. Darunter oder bei Teilnehmern eines
Lehrgangs: 409.

### PUT /api/v1/vehicles/{id}/crew

Legt die Besatzung fest; wer nicht genannt ist, gehört danach nicht mehr zum Fahrzeug. Eine leere Liste ist
erlaubt. Antwort: Fahrzeug.

```json
{ "ids": [31, 32] }
```

Wählbar sind Personen derselben Wache, die frei sind oder schon zum Fahrzeug gehören. Mehr als `maxCrew`: 400.
Anderweitig zugeteilt oder im Lehrgang (und nicht schon auf diesem Fahrzeug): 409. Eine zu kleine oder unpassend
ausgebildete Besatzung ist zulässig und ergibt Status 6.

### POST /api/v1/vehicles/{id}/crew/auto

Füllt die Besatzung mit freien Kräften der Wache auf, zuerst für die Pflichtausbildungen, dann bis `maxCrew`;
Personen mit wenigen Ausbildungen kommen zuerst. Ohne Anfragekörper, Antwort: Fahrzeug. Reicht es nicht zum
Ausrücken, bleibt alles unverändert: 409.

### PUT /api/v1/vehicles/{id}/service

Nimmt ein Fahrzeug außer Dienst (Status 6) oder wieder in Dienst. Antwort: Fahrzeug.

```json
{ "outOfService": true }
```

### POST /api/v1/buildings/{id}/courses

Startet in der Schule `{id}` einen Lehrgang. Antwort: Gebäude (die Schule).

```json
{ "training": "gefahrgut", "ids": [31, 32] }
```

Die Schule ist eine eigene oder eine des Verbunds. Teilnehmer können von verschiedenen eigenen Wachen der
Organisation des Lehrgangs kommen. Jeder zahlt `cost` aus dem eigenen Guthaben, auch in Verbundsschulen; deren
Lehrsäle teilen sich alle Mitglieder. Der Lehrgang dauert `durationMinutes` in Echtzeit, multipliziert mit `trainings.durationFactor`;
die Spielgeschwindigkeit wirkt nicht darauf. Bis zum Ende zählen die Teilnehmer nicht zur Besatzung, danach
haben sie die Ausbildung.

Unbekannter Lehrgang, falsche Schule oder Teilnehmerzahl außerhalb von 1 bis `seats`: 400. Fremde Schule oder
Person, Person einer anderen Organisation: 404. Alle Lehrsäle belegt, Person schon in einem Lehrgang oder mit
dieser Ausbildung, Fahrzeug eines Teilnehmers nicht auf der Wache oder Credits reichen nicht: 409.

## Alarm- und Ausrückeordnung (AAO)

Eine AAO-Vorlage nennt, wie viele Fahrzeuge welcher Art alarmiert werden sollen. Die Vorlagen stehen in `aao`
im Snapshot. Jeder der folgenden Aufrufe antwortet mit der vollständigen Liste in ihrer Reihenfolge.

```json
[ { "id": 2, "name": "B2", "hotkey": 1, "color": "#d32f2f",
    "items": [ { "kind": "role", "key": "LF", "count": 2 }, { "kind": "type", "key": "dlk-23", "count": 1 } ] } ]
```

`kind` `role` meint eine Fahrzeugfunktion (`vehicleRoles`), `type` genau einen Fahrzeugtyp (`vehicleTypes`).
`hotkey` fehlt, wenn keine Taste belegt ist.

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/aao` | Vorlage anlegen (ans Ende der Liste) |
| `PUT /api/v1/aao/{id}` | Vorlage ersetzen |
| `DELETE /api/v1/aao/{id}` | Vorlage löschen |
| `PUT /api/v1/aao/order` | Reihenfolge setzen: `{ "ids": [3, 2] }` mit allen eigenen Vorlagen |

Anfrage für Anlegen und Ändern:

```json
{ "name": "B2", "hotkey": 1, "color": "#d32f2f", "items": [ { "kind": "role", "key": "LF", "count": 2 } ] }
```

`name` höchstens 30 Zeichen, `hotkey` optional 1 bis 9, `color` als `#rrggbb`, 1 bis 20 `items` (jede Art nur
einmal, `count` 1 bis 50). Ungültige Werte: 400. Fremde oder unbekannte Vorlage: 404. Taste schon vergeben,
mehr als 50 Vorlagen oder `ids` passt nicht zum Bestand: 409.

Die AAO alarmiert nicht selbst: Das Einsatzfenster wählt anhand der [Fahrzeiten](#get-apiv1missionsidtravel-times)
die nächsten freien Fahrzeuge aus, alarmiert wird über `alarm` mit allen Prüfungen des Servers.

## Einsätze

Spieler können keine Einsätze anlegen. Sie entstehen auf dem Server, auch durch das Team über den
[Admin-Bereich](#admin-bereich).

### POST /api/v1/missions/{id}/alarm

Alarmiert 1 bis 50 eigene Fahrzeuge zu einem eigenen Einsatz, einem freigegebenen Einsatz oder einer Großlage
des Verbunds. Dasselbe Zugriffsrecht gilt für `recall`, `reports` und `travel-times`. Verfügbar sind Fahrzeuge in Status 1 oder 2 ohne Einsatz.

```json
{ "vehicleIds": [11, 12], "redirect": false }
```

`redirect` ist optional (Vorgabe `false`). Mit `true` sind zusätzlich Fahrzeuge alarmierbar, die bei einem
anderen Einsatz auf Anfahrt oder vor Ort sind (Status 3 oder 4, nicht mit Sprechwunsch). Sie verlassen diesen Einsatz sofort;
reichen die verbliebenen Kräfte dort nicht mehr, ruht die Abarbeitung.

Antwort: alarmierte und abgelehnte Fahrzeuge (nicht verfügbar oder ohne Straßenverbindung).

```json
{ "alarmed": [11], "rejected": [12] }
```

### POST /api/v1/missions/{id}/recall

Ruft eigene Fahrzeuge zurück, auf Anfahrt oder vor Ort, auch mit Sprechwunsch; die Person wartet dann wieder.
Fahrzeuge auf Transportfahrt oder bei der Übergabe gehören nicht mehr zum Einsatz. Der Besitzer eines freigegebenen
Einsatzes darf auch fremde Fahrzeuge entlassen, bei Großlagen ruft jeder nur die eigenen zurück. Nicht erlaubte IDs
werden übergangen. Antwort 204.

```json
{ "vehicleIds": [11] }
```

### POST /api/v1/missions/{id}/reports

Schreibt eine Rückmeldung in den Einsatzverlauf. Antwort 204.

```json
{ "text": "Feuer aus.", "toChat": false }
```

`toChat` ist optional. Mit `true` erscheint die Rückmeldung zusätzlich im Verbundschat, mit Stichwort und
Verweis auf den Einsatz; ohne Verbund 409, und es wird nichts gespeichert.

`text` darf nicht leer sein und höchstens 500 Zeichen haben (sonst 400). Grenze: 20 Rückmeldungen je Minute
und Spieler (429). Fremde oder unbekannte Einsätze: 404, beendete: 409.

### GET /api/v1/missions/{id}/travel-times

Fahrzeiten zum Einsatzort, schnellstes zuerst, für alle verfügbaren eigenen Fahrzeuge und für jene, die bei
einem anderen eigenen Einsatz auf Anfahrt oder vor Ort sind. `meters` ist die Fahrstrecke. Fahrzeuge ohne
Straßenverbindung und solche in Status 6 fehlen.

```json
[ { "vehicleId": 11, "seconds": 160, "meters": 2400 } ]
```

## Transport (Sprechwunsch)

Ein Fahrzeug mit Status 5 wartet auf ein Ziel für seinen Patienten oder Gefangenen.

### GET /api/v1/vehicles/{id}/transport

Mögliche Ziele: eigene und Verbundsgebäude, bei freigegebenen Einsätzen auch die des Besitzers, mit Betten (Patient) bzw. Zellen (Gefangener), höchstens 15. Zuerst stehen
erreichbare mit freiem Platz, darunter passende Fachabteilungen vor unpassenden, dann nach Fahrzeit.

```json
{ "person": { },
  "credits": 300, "creditsUnsuitable": 150,
  "destinations": [ { "buildingId": 9, "name": "Krankenhaus 1", "suitable": true, "free": 7, "capacity": 8,
                      "seconds": 210, "meters": 3400, "owner": "OWN" } ] }
```

`person` ist aufgebaut wie in `persons` des Einsatzes. `credits` gilt bei passender, `creditsUnsuitable` bei
fehlender Fachabteilung; bei Gefangenen sind beide gleich. `owner` ist `OWN` (eigenes Gebäude), `ALLIANCE`
(Verbundsgebäude) oder `MISSION` (Gebäude des Einsatzbesitzers). Die Vergütung erhält, wem das Fahrzeug
gehört, abzüglich der [Verbundsabgabe](#verbundskasse). Ohne Straßenverbindung fehlen `seconds` und
`meters`.

### POST /api/v1/vehicles/{id}/transport

Schickt das Fahrzeug zum Ziel (Status 7). Antwort 204.

```json
{ "buildingId": 9 }
```

Nach der Ankunft folgt die Übergabe (Status 8). An deren Ende werden die Credits gebucht, und das Fahrzeug
ist wieder frei (Status 1). Bett oder Zelle wird später wieder frei.

Fremdes oder unbekanntes Fahrzeug oder Gebäude: 404. Ziel ohne Betten bzw. Zellen: 400. Kein Sprechwunsch
(mehr), kein Platz frei oder keine Straßenverbindung: 409.

## Verbünde

Unter `/api/v1/alliances` stehen alle Verbünde, unter `/api/v1/alliance` der eigene. Ohne Verbund antworten die
Aufrufe des eigenen Verbunds mit 409 (`GET /api/v1/alliance`: 404), ohne das nötige Recht mit 403.

| Rang (`rank`) | Rechte (`rights`) |
|---|---|
| `LEADER` Leitung, `CO_LEADER` Co-Leitung | alle |
| `TRAINING` Ausbildung | `SCHOOLS`, `MAJOR` |
| `FINANCE` Finanzen | `FINANCE`, `SCHOOLS` |
| `MODERATION` Moderation | `NOTICE`, `MEMBERS`, `CHAT` |
| `MEMBER` Mitglied | keine |

`PROFILE` (Name, Kürzel, Beschreibung, Regeln), `NOTICE` (Mitteilung), `MEMBERS` (Bewerbungen, Einladungen,
Entfernen), `RANKS` (Ränge vergeben), `FINANCE` (Abgabe, Gebäude ohne Lehrsäle), `SCHOOLS` (Schulen),
`MAJOR` (Großlagen), `CHAT` (fremde Nachrichten löschen).

### Suchen, gründen und beitreten

| Aufruf | Wirkung | Antwort |
|---|---|---|
| `GET /api/v1/alliances?q=` | höchstens 30 Verbünde, deren Name die Eingabe enthält oder deren Kürzel so beginnt; ohne `q` die größten | `{ id, name, tag, description, members, taxPercent, leader }` |
| `POST /api/v1/alliances` | Verbund gründen: `{ "name", "tag", "description" }` | eigener Verbund |
| `POST /api/v1/alliances/{id}/application` | bewerben: `{ "text": "..." }` (höchstens 500 Zeichen, darf leer sein) | eigene Anfragen |
| `DELETE /api/v1/alliances/{id}/request` | Bewerbung zurückziehen oder Einladung ablehnen | eigene Anfragen |
| `POST /api/v1/alliances/{id}/join` | Einladung annehmen | eigener Verbund |

Eigene Anfragen: `{ allianceId, name, tag, kind, createdAt }`, `kind` ist `APPLICATION` oder `INVITATION`.

`name` hat 3 bis 40 Zeichen, `tag` 2 bis 6 Buchstaben oder Ziffern, `description` höchstens 1000, `rules`
höchstens 4000 Zeichen. Name und Kürzel sind ohne Rücksicht auf Groß- und Kleinschreibung eindeutig. Die
Gründung kostet `alliance.foundingCost` (25.000) Credits; die Regel zum ersten Fahrzeug gilt auch hier. Ein
Spieler hat höchstens 5 offene Bewerbungen, ein Verbund höchstens `alliance.maxMembers` (50) Mitglieder. Mit
dem Beitritt verfallen alle anderen Bewerbungen und Einladungen. Verstöße: 409.

### GET /api/v1/alliance

```json
{ "id": 2, "version": 8, "name": "Nordverbund", "tag": "NORD", "description": "...", "rules": "...",
  "notice": "...", "treasury": 12000, "taxPercent": 5, "createdAt": "2026-01-10T12:00:00Z",
  "rank": "LEADER", "rights": ["PROFILE", "NOTICE", "MEMBERS", "RANKS", "FINANCE", "SCHOOLS", "MAJOR", "CHAT"],
  "members": [ { "id": 7, "name": "Florian_1", "rank": "LEADER", "joinedAt": "2026-01-10T12:00:00Z",
                 "lastSeen": "2026-01-10T12:05:00Z" } ],
  "requests": [ { "userId": 9, "name": "Anna", "kind": "APPLICATION", "message": "Hallo",
                  "createdAt": "2026-01-10T12:00:00Z" } ],
  "majorAvailableAt": "2026-01-10T16:00:00Z" }
```

`rank` und `rights` gelten für den abrufenden Spieler. `requests` ist ohne das Recht `MEMBERS` leer.
`majorAvailableAt` fehlt, wenn keine Wartezeit läuft.

### Verwalten

| Aufruf | Recht | Wirkung |
|---|---|---|
| `PUT /api/v1/alliance/profile` | `PROFILE` | `{ "name", "tag", "description", "rules" }` |
| `PUT /api/v1/alliance/notice` | `NOTICE` | `{ "text": "..." }`, höchstens 500 Zeichen |
| `POST /api/v1/alliance/invitations` | `MEMBERS` | einladen: `{ "name": "Spielername" }` |
| `POST /api/v1/alliance/requests/{userId}/accept` | `MEMBERS` | Bewerbung annehmen |
| `DELETE /api/v1/alliance/requests/{userId}` | `MEMBERS` | Bewerbung ablehnen oder Einladung zurückziehen |
| `PUT /api/v1/alliance/members/{userId}/rank` | `RANKS` | `{ "rank": "FINANCE" }` |
| `DELETE /api/v1/alliance/members/{userId}` | `MEMBERS`, für die eigene Nummer keines | entfernen bzw. austreten (204) |
| `DELETE /api/v1/alliance` | nur Leitung | Verbund auflösen (204) |

Die übrigen Aufrufe antworten mit dem eigenen Verbund. Ränge vergeben und Mitglieder entfernen geht nur unterhalb
des eigenen Rangs (403). Den eigenen Rang kann niemand ändern (400). Vergibt die Leitung `LEADER`, wechselt das
Amt und sie wird Co-Leitung. Die Leitung kann erst nach der Übergabe austreten (409). Beim Auflösen gehen
Kasse, Gebäude und Chat verloren; solange Transporte zu Verbundsgebäuden unterwegs sind, geht es nicht (409).

### Verbundskasse

| Aufruf | Wirkung |
|---|---|
| `PUT /api/v1/alliance/tax` | Abgabe setzen, `{ "percent": 5 }`, 0 bis 50 (Recht `FINANCE`); Antwort: eigener Verbund |
| `POST /api/v1/alliance/donations` | spenden, `{ "amount": 1000 }`, 1 bis 1.000.000.000; Antwort: eigener Verbund |
| `GET /api/v1/alliance/transactions?before={id}` | Kontoauszug für alle Mitglieder, 50 Zeilen, neueste zuerst |

```json
[ { "id": 31, "member": "Florian_1", "amount": 240, "reason": "Abgabe", "createdAt": "2026-01-10T12:00:00Z" } ]
```

Die Abgabe wird von jeder Einnahme eines Mitglieds aus Einsätzen, Großlagen und Transporten abgezogen (auf ganze
Credits abgerundet) und steht im eigenen Kontoauszug als eigene Buchung. In der Verbundskasse gibt es je Mitglied
und Tag (deutsche Zeit) eine Zeile, deren Betrag wächst. `member` fehlt, wenn es das Konto nicht mehr gibt.

### Verbundsgebäude

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/alliance/buildings` | `{ "type", "name", "lat", "lon" }`; Antwort: Gebäude |
| `POST /api/v1/alliance/buildings/{id}/extensions` | `{ "key" }`; Antwort: Gebäude |

Baubar sind Typen mit `owner` `ALLIANCE` oder `BOTH`: `krankenhaus`, `feuerwehrschule`, `rettungsschule`,
`polizeischule` und `zentralgewahrsam` (85.000 Credits, 12 Zellen, Erweiterungen `gewahrsamstrakt` und
`gewahrsamstrakt-2` mit je 10 Zellen). Es zahlt die Verbundskasse. Schulen verlangen `SCHOOLS`, die übrigen
`FINANCE`. Die Bauplatzregeln sind dieselben wie für eigene Gebäude. Nutzen können die Gebäude alle Mitglieder.

## Gemeinsame Einsätze

### POST /api/v1/missions/{id}/share

Gibt einen eigenen offenen Einsatz für den Verbund frei (204, auch wenn er schon freigegeben ist). Das lässt sich
nicht zurücknehmen. Ohne Verbund oder bei beendetem Einsatz: 409; fremder Einsatz oder Großlage: 404.

Die Vergütung eines freigegebenen Einsatzes: Der Besitzer behält den Anteil `alliance.ownerShare` (0,5). Der Rest
wird nach Fahrzeugen auf alle Beteiligten verteilt, den Besitzer eingeschlossen. Es zählen Fahrzeuge, die beim
Abschluss vor Ort sind oder von dort jemanden abtransportiert haben. In der Reihenfolge der Ankunft zählen nur
solche, die noch etwas zu den Anforderungen oder zur Versorgung der Personen beitragen; überzählige gehen leer aus.
Rundungsreste, und ohne zählendes Fahrzeug alles, gehen an den Besitzer.

### Großlagen

`majorTemplates` im Snapshot:

```json
[ { "key": "gl-vegetationsbrand", "keyword": "Vegetationsgroßbrand", "description": "...", "org": "fire",
    "credits": 26000, "durationSeconds": 900,
    "requirements": [ { "category": "Fahrzeuge", "label": "Löschfahrzeuge", "required": 9, "present": 0 } ] } ]
```

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/alliance/major-missions` | `{ "template": "gl-bahnunfall", "lat": 53.08, "lon": 8.80 }`; Antwort `{ "id": 40 }` (Recht `MAJOR`) |
| `DELETE /api/v1/alliance/major-missions/{id}` | ohne Vergütung beenden (204, Recht `MAJOR`) |

Die Stelle muss in Deutschland und höchstens 300 m von einer befahrbaren Straße liegen; der Einsatz liegt auf der
Straße. Unbekannte Vorlage oder ungeeignete Stelle: 400. Weniger als `alliance.majorMinMembers` (2) Mitglieder,
schon `alliance.maxMajors` (1) offene Großlagen oder seit dem Start der letzten weniger als
`alliance.majorCooldownMinutes` (240) Minuten: 409. Eine Großlage ohne Fahrzeuge und laufende Abarbeitung läuft
nach `alliance.majorExpireHours` (24) Stunden ab. Die Vergütung wird ganz nach zählenden Fahrzeugen geteilt;
Rundungsreste gehen an den Beteiligten mit der kleinsten ID.

## Chat

Der Verbundschat. Neue Nachrichten kommen über den [WebSocket](websocket.md).

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/chat` | `{ "text": "...", "recipientId": 9 }`; mit `recipientId` wird geflüstert (204) |
| `DELETE /api/v1/chat/{id}` | Nachricht löschen (204) |
| `POST /api/v1/chat/{id}/report` | Nachricht melden (204) |

```json
{ "id": 77, "allianceId": 2, "userId": 7, "author": "Florian_1", "recipientId": 9, "recipient": "Anna",
  "missionId": 21, "text": "...", "createdAt": "2026-01-10T12:00:00Z", "deleted": false }
```

`text` darf nicht leer sein, höchstens 500 Zeichen, ohne Steuerzeichen. Flüstern an sich selbst oder an Nicht-
Mitglieder: 404. `missionId` verweist bei Rückmeldungen auf den Einsatz. Eigene Nachrichten darf jeder löschen,
fremde öffentliche nur mit dem Recht `CHAT` (403); Geflüstertes anderer sieht und löscht die Moderation nicht.
Nicht sichtbare oder gelöschte Nachrichten: 404. Nachrichten werden nach 30 Tagen entfernt, gemeldete bleiben
erhalten, auch nach dem Auflösen des Verbunds. Meldungen werden gespeichert; bearbeitet werden sie erst mit der
Admin-Oberfläche in Phase 6.

## Interne Schnittstelle (/internal)

Nur für den Befehl `leitstelle-live`. Nginx leitet `/internal` nicht weiter, das Backend lauscht nur auf
127.0.0.1. Jeder Aufruf braucht den Header `X-Internal-Token` mit `INTERNAL_TOKEN` aus der Konfiguration;
ist kein Token gesetzt, antwortet alles mit 403.

### GET /internal/status

```json
{ "version": "0.6.0", "online": 3, "maintenance": false, "overdueJobs": 0 }
```

`overdueJobs` zählt Jobs, die seit mehr als 60 Sekunden fällig sind.

### POST /internal/maintenance?enabled=true

Schaltet den Wartungsmodus.

```json
{ "maintenance": true }
```

## Postfach

Nachrichten des Teams an den angemeldeten Spieler.

| Aufruf | Wirkung |
|---|---|
| `GET /api/v1/inbox` | neueste 100 Nachrichten: `[{ "id": 3, "title": "...", "text": "...", "createdAt": "...", "read": false }]` |
| `POST /api/v1/inbox/read` | alle als gelesen markieren, 204 |
| `DELETE /api/v1/inbox/{id}` | Nachricht löschen, 204 (auch bei unbekannter Nummer) |

## Admin-Bereich

Alle Pfade beginnen mit `/api/v1/admin`. Sitzung, CSRF und Rate-Limits wie oben. Teamkonten bleiben auch im
Wartungsmodus zugelassen.

Prüfreihenfolge:

1. nicht angemeldet: 401
2. keine Teamrolle: 404
3. zweiter Faktor fehlt oder älter als 12 Stunden: 428 (nicht für `session`)
4. Recht der Rolle fehlt: 403 (der Owner hat alle)

Rechte: `DASHBOARD`, `LIVE_VIEW`, `LIVE_CONTROL`, `PLAYERS_VIEW`, `PLAYERS_EDIT`, `PLAYERS_MONEY`,
`PLAYERS_ACCOUNT`, `PLAYERS_LOGIN`, `PLAYERS_DELETE`, `BULK`, `ALLIANCES`, `CONTENT`, `AUDIT`. In den Tabellen
heißt „A oder B“: eines genügt. Jede Änderung steht im Audit-Log.

Wo ein Konto geändert wird, gilt zusätzlich: Wer nicht Owner ist, darf Konten gleichen oder höheren Ranges
nicht ändern (403, eigenes Konto ausgenommen). Ausgenommen sind Nachrichten, Verbundsaktionen, Massenaktionen
und Einsätze.

### Sitzung und zweiter Faktor

Kein Recht nötig, nur eine Teamrolle.

| Aufruf | Wirkung |
|---|---|
| `GET /session` | `{ "id", "name", "role", "enrolled", "verified", "permissions" }`; `permissions` leer, solange nicht bestätigt |
| `POST /session/setup` | `{ "password" }`, Antwort `{ "secret", "uri" }` (`otpauth://`). Schon eingerichtet: 409, Passwort falsch: 403 |
| `POST /session/verify` | `{ "code": "123456" }` (TOTP, 30 s, ein Fenster Toleranz, jeder Code nur einmal). Antwort wie `GET /session` |
| `DELETE /session` | Bestätigung verwerfen, die Anmeldung bleibt |

### Allgemein, Dashboard und Team

| Aufruf | Recht | Inhalt |
|---|---|---|
| `GET /choices` | `LIVE_VIEW`, `PLAYERS_VIEW`, `ALLIANCES`, `CONTENT` oder `BULK` | `buildingTypes`, `vehicleTypes`, `roles`, `trainings`, `templates` (`key`, `keyword`, `org`, `major`, `credits`) |
| `GET /targets?q=` | `LIVE_CONTROL`, `PLAYERS_EDIT`, `ALLIANCES` oder `BULK` | `{ "players": [{ "id", "name" }], "alliances": [ ] }`, je höchstens 15 |
| `GET /dashboard` | `DASHBOARD` | `tiles`, `samples` (7 Tage), `missionsPerHour` (168 Stunden), `heat` (`[lat, lon]`), `system` |
| `GET /audit?q=&type=&target=&before=` | `AUDIT` | 50 Einträge, neueste zuerst: `id`, `adminId`, `adminName`, `action`, `targetType`, `targetId`, `targetName`, `reason`, `before`, `after`, `ip`, `createdAt` |
| `GET /team` | Owner | `permissions` (`key`, `label`), `roles` (Rechte je Rolle), `members` (`id`, `name`, `role`, `secondFactor`, `lastSeen`) |
| `PUT /team/roles/{role}` | Owner | `{ "permissions": [ ] }`; nicht für `OWNER` und `PLAYER` (400). Meldet alle Konten der Rolle ab |
| `PUT /players/{id}/role` | Owner | `{ "role": "SUPPORT" }`; eigene Rolle: 409. Beendet die Sitzungen |
| `DELETE /players/{id}/second-factor` | Owner | zweiten Faktor zurücksetzen, beendet die Sitzungen |

### Live-Leitstand

| Aufruf | Recht | Wirkung |
|---|---|---|
| `GET /live` | `LIVE_VIEW` | `{ "serverTime", "missions", "vehicles" }`, Objekte wie auf [`/topic/admin`](websocket.md#topicadmin) |
| `GET /deployments` | `LIVE_VIEW` | 50 Aufträge (geplante zuerst): `id`, `title`, `target` (Name des Spielers oder Verbunds), `createdBy`, `runAt`, `state` (`PLANNED`, `STARTED`, `CANCELLED`, `FAILED`), `error`, `request`, `items`, `done`, `failed` |
| `POST /deployments` | `LIVE_CONTROL` | Einsätze erzeugen oder planen, Antwort `{ "id", "recipients" }` |
| `DELETE /deployments/{id}` | `LIVE_CONTROL` | geplanten Auftrag absagen, sonst 409 |
| `GET /missions/{id}` | `LIVE_VIEW` | `{ "mission", "requirements", "escalatesTo", "vehicles" }` |
| `PUT /missions/{id}/requirements` | `LIVE_CONTROL` | `{ "requirements": [ ] }` im Format der Vorlagen |
| `POST /missions/{id}/escalate` | `LIVE_CONTROL` | `{ "template": "schluessel" }`, sofort |
| `POST /missions/{id}/persons` | `LIVE_CONTROL` | `{ "kind": "PATIENT", "count": 2, "department": "Chirurgie", "needsDoctor": false, "needsTransport": true }`; 1 bis 20. Ohne Bett bzw. Zelle beim Empfänger: 409 |
| `POST /missions/{id}/finish` | `LIVE_CONTROL` | `{ "reward": true }` |
| `DELETE /missions/{id}` | `LIVE_CONTROL` | spurlos löschen; laufende Transporte: 409 |
| `POST /vehicles/{id}/recall` | `LIVE_CONTROL` oder `PLAYERS_EDIT` | Rückfahrt zur Wache |
| `POST /vehicles/{id}/reset` | `LIVE_CONTROL` oder `PLAYERS_EDIT` | sofort Status 2 auf der Wache |

Anfrage für `POST /deployments`:

```json
{ "audience": "REGION", "region": [ { "lat": 53.0, "lon": 8.7 }, { "lat": 53.2, "lon": 8.7 }, { "lat": 53.1, "lon": 9.0 } ],
  "place": "AREA", "area": [ { "lat": 53.0, "lon": 8.7 }, { "lat": 53.1, "lon": 8.7 }, { "lat": 53.1, "lon": 8.9 } ],
  "template": "h1-wasser-keller", "count": 3, "bonus": 500, "special": "EVENT",
  "notice": "Unwetter über der Region.", "activeOnly": true, "at": "2026-01-10T18:00:00Z" }
```

| Feld | Bedeutung |
|---|---|
| `audience` | `PLAYER`, `ALLIANCE` (Großlage), `REGION` (Spieler mit Gebäude in `region`), `ALL` (Spieler mit Fahrzeug) |
| `audienceId` | Spieler oder Verbund bei `PLAYER` und `ALLIANCE` |
| `place` | `POINT` (mit `point`), `AREA` (mit `area`), `STATION` (nahe einer Wache, nicht bei `ALLIANCE`) |
| `template` oder `custom` | Vorlagenschlüssel oder freier Einsatz mit den Feldern einer Vorlage |
| `count`, `bonus` | 1 bis 200 Einsätze je Empfänger; Zuschlag in Credits, 0 bis 10.000.000 |
| `special` | `ADMIN` oder `EVENT` |
| `notice` | Banner, höchstens 200 Zeichen, optional |
| `activeOnly` | nur zuletzt aktive Spieler (`REGION`, `ALL`) |
| `at` | Startzeit, höchstens 90 Tage im Voraus, sonst sofort |

Höchstens 2000 Einsätze je Auftrag, Vielecke mit 3 bis 200 Punkten. Keine Empfänger: 409.

### Spieler

| Aufruf | Recht | Wirkung |
|---|---|---|
| `GET /players?q=&page=` | `PLAYERS_VIEW` | 50 je Seite; `q`: Teil von Name oder E-Mail, genaue Nummer oder IP |
| `GET /players/{id}` | `PLAYERS_VIEW` | `account`, `alliance`, `buildings`, `vehicles`, `personnel`, `missions`, `transactions`, `logins` (30), `related` (gleiche IP) |
| `GET /players/{id}/transactions?before=` | `PLAYERS_VIEW` | Kontoauszug, `before` Pflicht |
| `GET /players/{id}/state` | `PLAYERS_VIEW` | Snapshot wie `GET /api/v1/state` (Leseansicht), aber ohne geflüsterte Nachrichten |
| `POST /players/{id}/money` | `PLAYERS_MONEY` | `{ "currency": "CREDITS", "mode": "ADD", "amount": 1000, "reason": "..." }`; `currency` auch `PREMIUM`, `mode` auch `SUBTRACT`, `SET` |
| `PUT /players/{id}/account` | `PLAYERS_ACCOUNT` | `{ "bannedUntil", "banReason", "mutedUntil", "premiumUntil", "notes", "before" }`; `before` (optional) enthält dieselben fünf Felder im angezeigten Stand, weicht er ab: 409; fehlende Frist hebt auf, dauerhaft: `9999-01-01T00:00:00Z` |
| `PUT /players/{id}/login` | `PLAYERS_LOGIN` | `{ "name", "email" }` |
| `POST /players/{id}/password` | `PLAYERS_LOGIN` | Antwort `{ "password" }`, beendet die Sitzungen |
| `POST /players/{id}/messages` | `PLAYERS_ACCOUNT` | `{ "title", "text" }` ins Postfach (100 bzw. 4000 Zeichen) |
| `DELETE /players/{id}` | `PLAYERS_DELETE` | Konto löschen; eigenes Konto, Leitung mit Mitgliedern oder laufende fremde Transporte: 409 |

### Gebäude, Fahrzeuge, Personal

Ohne Bezahlung. Bei Verbundsgebäuden gilt `ALLIANCES` statt `PLAYERS_EDIT`.

| Aufruf | Wirkung |
|---|---|
| `POST /buildings` | `{ "userId" oder "allianceId", "type", "name", "lat", "lon" }` |
| `PUT /buildings/{id}` | `{ "name", "level": 1, "extensions": [ ] }` (Stufe 1 bis 10) |
| `PUT /buildings/{id}/position` | `{ "lat", "lon" }` |
| `DELETE /buildings/{id}` | 409, solange Fahrzeuge unterwegs sind oder Transporte dorthin laufen |
| `POST /vehicles` | `{ "buildingId", "type" }` |
| `PUT /vehicles/{id}/callsign` | `{ "callsign" }` |
| `PUT /vehicles/{id}/station` | `{ "buildingId" }` |
| `DELETE /vehicles/{id}` | nur auf der Wache |
| `POST /personnel` | `{ "buildingId", "count": 1, "trainings": [ ] }` (1 bis 50) |
| `POST /players/{id}/trainings` | `{ "training", "ids": [ ] }`, ohne `ids` alle passenden; Antwort `{ "count" }` |
| `POST /players/{id}/courses/finish` | laufende Lehrgänge beenden, Antwort `{ "count" }` |

### Verbünde

Recht `ALLIANCES`. Für Mitglieder und Ränge (`members`, `rank`, `alliance`) genügt laut Rechteprüfung
`ALLIANCES` oder `PLAYERS_EDIT`.

| Aufruf | Wirkung |
|---|---|
| `GET /alliances?q=&page=` | 50 je Seite |
| `GET /alliances/{id}` | Profil, Kasse, Mitglieder, Gebäude, Buchungen |
| `POST /alliances` | `{ "name", "tag", "description", "leaderId" }`, Antwort `{ "id" }` |
| `PUT /alliances/{id}` | `{ "name", "tag", "description", "rules", "notice" }` |
| `POST /alliances/{id}/members` | `{ "userId" }`; ein bisheriger Verbund wird verlassen |
| `PUT /players/{userId}/rank` | `{ "rank" }`; `LEADER` macht die bisherige Leitung zur Co-Leitung |
| `DELETE /players/{userId}/alliance` | entfernen; Leitung: 409 |
| `POST /alliances/{id}/treasury` | `{ "amount", "set": false, "reason" }` |
| `PUT /alliances/{id}/tax` | `{ "percent": 10 }` (0 bis 50) |
| `POST /alliances/{id}/merge` | `{ "sourceId" }` geht in `{id}` auf |
| `DELETE /alliances/{id}` | auflösen |

### Massenaktionen

Recht `BULK`.

| Aufruf | Wirkung |
|---|---|
| `GET /bulk` | letzte 30 Läufe: `id`, `createdBy`, `request`, `done`, `skipped`, `total`, `createdAt`, `finishedAt` |
| `GET /bulk/count?allianceId=` | `{ "count" }` |
| `POST /bulk` | `{ "action": "CREDITS", "allianceId": 2, "amount": 1000, "text": "..." }`, Antwort `{ "id" }` |

`action`: `CREDITS` (`amount` 1 bis 100.000.000, `text` höchstens 200 Zeichen), `TRAINING` (`training`),
`MESSAGE` (`title`, `text`). Ohne `allianceId` alle Konten. `amount` wird immer mitgeschickt. Niemand betroffen:
409.

### Inhalte

Recht `CONTENT`. `{kind}`: `mission-templates`, `vehicle-types`, `building-types`, `trainings`.

| Aufruf | Wirkung |
|---|---|
| `GET /content/{kind}` | `[{ "key", "active", "used", "data" }]`, `data` im Format der Seed-Datei |
| `GET /content/{kind}/export` | alle `data` als Datei |
| `GET /content/{kind}/{key}/versions` | letzte 50 frühere Stände: `id`, `adminName`, `createdAt`, `active`, `data` |
| `PUT /content/{kind}/{key}` | `{ "data", "active" }`, legt an oder ändert |
| `POST /content/{kind}/import` | `{ "items": [ ] }`, höchstens 2000; neue werden inaktiv |
| `POST /content/{kind}/bulk` | `{ "keys": [ ], "creditsPercent": 10, "active": true }`; Prozent nur für Einsätze |
| `POST /content/mission-templates/test` | `{ "data", "position" }`, Testeinsatz ohne Credits für das eigene Konto |
| `DELETE /content/{kind}/{key}` | nur selbst angelegte, inaktive, unbenutzte Einträge (409) |

Prüffehler: 400 mit höchstens fünf Meldungen in `message`.
