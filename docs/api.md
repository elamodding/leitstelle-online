# REST-API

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
| 403 | Zugriff verweigert, CSRF-Token fehlt, Konto gesperrt, Registrierung geschlossen |
| 404 | nicht gefunden (auch: gehört einem anderen Spieler) |
| 409 | Konflikt (z. B. Name vergeben, Credits reichen nicht, Stellplätze, Betten, Zellen oder Lehrsäle belegt, Einsatz beendet, Sprechwunsch erledigt, Fahrzeug nicht auf der Wache) |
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

Ist Redis nicht erreichbar, werden die Grenzen nicht geprüft.

## Gesundheit und Konfiguration

### GET /api/health

Prüft Datenbank, Redis und Routing. Status 200, bei einem Ausfall 503.

```json
{ "status": "ok", "version": "0.4.0", "database": true, "redis": true, "routing": true }
```

Bei einem Ausfall ist `status` `"gestört"`.

### GET /api/v1/config

Öffentliche Angaben für die Anmeldeseite.

```json
{ "version": "0.4.0", "registrationOpen": true, "maintenance": false }
```

## Konto

### POST /api/v1/auth/register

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
  "settings": { "maxDistanceKm": 50, "maxAirDistanceKm": 0 } }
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
{ "maxDistanceKm": 50, "maxAirDistanceKm": 0 }
```

| Feld | Bedeutung | erlaubte Werte | Vorgabe |
|---|---|---|---|
| `maxDistanceKm` | größte Fahrstrecke angezeigter Fahrzeuge im Einsatzfenster | 1, 5, 10, 20, 40, 50, 100, 200, 300, 400 | 50 |
| `maxAirDistanceKm` | dasselbe für Luftfahrzeuge, 0 = unbegrenzt | 0, 50, 100, 200, 500, 1000 | 0 |

Sende immer beide Felder: Fehlende oder unzulässige Zahlen werden durch die Vorgabe ersetzt und so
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
  "limits": { "maxBase": 2, "maxPerBuilding": 3, "hireCost": 300, "courseFactor": 1.0 }
}
```

`radio` enthält die letzten 50 Funkmeldungen und alle offenen Sprechwünsche, ohne erledigte (`handled`).
Meldungen werden nach einem Tag gelöscht, offene Sprechwünsche bleiben. `missions` enthält nur offene
Einsätze. `aao` sind die eigenen [AAO-Vorlagen](#alarm--und-ausrückeordnung-aao). Das Personal ist nicht
enthalten, siehe [Personal und Lehrgänge](#personal-und-lehrgänge).

Objekte:

Gebäudetyp (`buildingTypes`):

```json
{ "id": 6, "key": "krankenhaus", "name": "Krankenhaus", "org": "ems", "cost": 90000, "baseSlots": 0,
  "icon": "hospital",
  "capacity": { "beds": 8, "cells": 0, "departments": ["Innere Medizin", "Chirurgie"], "personnel": 0,
                "staff": [], "classrooms": 0, "seats": 0 },
  "extensions": [ { "key": "kardiologie", "name": "Fachabteilung Kardiologie", "cost": 40000, "slots": 0,
                    "beds": 2, "cells": 0, "departments": ["Kardiologie"], "personnel": 0, "classrooms": 0 } ] }
```

`capacity` ist die Grundausstattung, `extensions` sind die kaufbaren Erweiterungen. `personnel` ist die
Höchstzahl an Personal, `staff` das Grundpersonal (z. B. `[{ "count": 1, "trainings": ["notarzt"] }]`),
`classrooms` die Zahl gleichzeitiger Lehrgänge, `seats` die Teilnehmerzahl je Lehrgang.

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
Personen, `personnelCapacity` die Höchstzahl. `courses` enthält die laufenden Lehrgänge einer Schule:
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
  "reports": [ { "id": 4, "author": "Florian_1", "text": "Feuer aus.", "createdAt": "2026-01-10T12:01:00Z" } ] }
```

`requirements` zählt Fahrzeuge vor Ort (Status 4 und 5) und solche, die von diesem Einsatz aus jemanden
abtransportiert haben; `withEnroute` zusätzlich die anfahrenden. Brauchen die Personen vor Ort Fahrzeuge, die
die Vorlage nicht nennt (z. B. RTW oder NEF), stehen diese mit in der Liste. Anforderungen an Ausbildungen
haben die `category` `"Ausbildungen"`; `present` zählt die Personen mit dieser Ausbildung in den Besatzungen. `vehiclesOnSite` zählt Status 4
und 5. `workEndsAt` ist gesetzt, solange abgearbeitet wird. `workRemainingMs: 0` ohne `workEndsAt` heißt: Die
Arbeit ist fertig, der Einsatz wartet auf den Abtransport.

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
  "createdAt": "2026-01-10T12:00:00Z", "handled": false }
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

Teilnehmer können von verschiedenen eigenen Wachen der Organisation des Lehrgangs kommen. Jeder zahlt
`cost`. Der Lehrgang dauert `durationMinutes` in Echtzeit, multipliziert mit `trainings.durationFactor`;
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

Einsätze erzeugt nur der Server; es gibt keinen Endpunkt zum Anlegen.

### POST /api/v1/missions/{id}/alarm

Alarmiert 1 bis 50 eigene Fahrzeuge. Verfügbar sind Fahrzeuge in Status 1 oder 2 ohne Einsatz.

```json
{ "vehicleIds": [11, 12], "redirect": false }
```

`redirect` ist optional (Vorgabe `false`). Mit `true` sind zusätzlich Fahrzeuge alarmierbar, die bei einem
anderen eigenen Einsatz auf Anfahrt oder vor Ort sind (Status 3 oder 4, nicht mit Sprechwunsch). Sie verlassen diesen Einsatz sofort;
reichen die verbliebenen Kräfte dort nicht mehr, ruht die Abarbeitung.

Antwort: alarmierte und abgelehnte Fahrzeuge (nicht verfügbar oder ohne Straßenverbindung).

```json
{ "alarmed": [11], "rejected": [12] }
```

### POST /api/v1/missions/{id}/recall

Ruft Fahrzeuge zurück, auf Anfahrt oder vor Ort, auch mit Sprechwunsch; die Person wartet dann wieder.
Fahrzeuge auf Transportfahrt oder bei der Übergabe gehören nicht mehr zum Einsatz. Antwort 204.

```json
{ "vehicleIds": [11] }
```

### POST /api/v1/missions/{id}/reports

Schreibt eine Rückmeldung in den Einsatzverlauf. Antwort 204.

```json
{ "text": "Feuer aus." }
```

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

Mögliche Ziele: eigene Gebäude mit Betten (Patient) bzw. Zellen (Gefangener), höchstens 15. Zuerst stehen
erreichbare mit freiem Platz, darunter passende Fachabteilungen vor unpassenden, dann nach Fahrzeit.

```json
{ "person": { },
  "credits": 300, "creditsUnsuitable": 150,
  "destinations": [ { "buildingId": 9, "name": "Krankenhaus 1", "suitable": true, "free": 7, "capacity": 8,
                      "seconds": 210, "meters": 3400 } ] }
```

`person` ist aufgebaut wie in `persons` des Einsatzes. `credits` gilt bei passender, `creditsUnsuitable` bei
fehlender Fachabteilung; bei Gefangenen sind beide gleich. Ohne Straßenverbindung fehlen `seconds` und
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

## Interne Schnittstelle (/internal)

Nur für den Befehl `leitstelle-live`. Nginx leitet `/internal` nicht weiter, das Backend lauscht nur auf
127.0.0.1. Jeder Aufruf braucht den Header `X-Internal-Token` mit `INTERNAL_TOKEN` aus der Konfiguration;
ist kein Token gesetzt, antwortet alles mit 403.

### GET /internal/status

```json
{ "version": "0.4.0", "online": 3, "maintenance": false, "overdueJobs": 0 }
```

`overdueJobs` zählt Jobs, die seit mehr als 60 Sekunden fällig sind.

### POST /internal/maintenance?enabled=true

Schaltet den Wartungsmodus.

```json
{ "maintenance": true }
```
