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
| 409 | Konflikt (z. B. Name vergeben, Credits reichen nicht, Stellplätze, Betten oder Zellen belegt, Einsatz beendet, Sprechwunsch erledigt) |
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
{ "status": "ok", "version": "0.3.0", "database": true, "redis": true, "routing": true }
```

Bei einem Ausfall ist `status` `"gestört"`.

### GET /api/v1/config

Öffentliche Angaben für die Anmeldeseite.

```json
{ "version": "0.3.0", "registrationOpen": true, "maintenance": false }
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
  "buildingTypes": [ ], "vehicleTypes": [ ],
  "buildings": [ ], "vehicles": [ ], "missions": [ ], "radio": [ ],
  "limits": { "maxBase": 2, "maxPerBuilding": 3 }
}
```

`radio` enthält die letzten 50 Funkmeldungen und alle offenen Sprechwünsche, ohne erledigte (`handled`).
Meldungen werden nach einem Tag gelöscht, offene Sprechwünsche bleiben. `missions` enthält nur offene
Einsätze.

Objekte:

Gebäudetyp (`buildingTypes`):

```json
{ "id": 6, "key": "krankenhaus", "name": "Krankenhaus", "org": "ems", "cost": 90000, "baseSlots": 0,
  "icon": "hospital",
  "capacity": { "beds": 8, "cells": 0, "departments": ["Innere Medizin", "Chirurgie"] },
  "extensions": [ { "key": "kardiologie", "name": "Fachabteilung Kardiologie", "cost": 40000, "slots": 0,
                    "beds": 2, "cells": 0, "departments": ["Kardiologie"] } ] }
```

`capacity` ist die Grundausstattung, `extensions` sind die kaufbaren Erweiterungen.

Gebäude:

```json
{ "id": 3, "userId": 7, "typeId": 1, "name": "Wache 1", "place": "Bremen",
  "lat": 53.08, "lon": 8.80, "level": 1, "slots": 4,
  "extensions": [], "beds": 0, "cells": 0, "departments": [], "occupied": 0 }
```

`extensions` enthält die Schlüssel der gebauten Erweiterungen. `slots`, `beds`, `cells` und `departments`
rechnen diese ein. `occupied` zählt belegte Betten oder Zellen einschließlich der Transporte, die dorthin
unterwegs sind. Ein Krankenhaus hat keine Stellplätze (`slots: 0`).

Fahrzeug:

```json
{ "id": 11, "userId": 7, "buildingId": 3, "typeId": 2, "callsign": "Florian Bremen 1/44-1", "crew": 9,
  "status": 3, "missionId": 21, "lat": 53.08, "lon": 8.80, "version": 4, "available": false,
  "route": { "distance": 2400.0, "timeMs": 160000, "points": [[8.80, 53.08], [8.81, 53.09]],
             "times": [0, 160000] },
  "departAt": "2026-01-10T12:00:00Z", "arriveAt": "2026-01-10T12:02:40Z" }
```

Während einer Fahrt sind `route`, `departAt`, `arriveAt` gesetzt; `lat`/`lon` ist dann der letzte feste
Standort.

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
die Vorlage nicht nennt (z. B. RTW oder NEF), stehen diese mit in der Liste. `vehiclesOnSite` zählt Status 4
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
`bereitschaftspolizei`, `krankenhaus`). Es muss in Deutschland liegen und höchstens 300 m von einer
befahrbaren Straße entfernt sein. `name` höchstens 60 Zeichen, ohne Steuerzeichen. Antwort: Gebäude.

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

Fremdes oder unbekanntes Gebäude: 404. Gibt es die Erweiterung dort nicht: 400. Schon gebaut oder Credits
reichen nicht: 409.

### POST /api/v1/buildings/{id}/vehicles

Kauft ein Fahrzeug. Der Typ muss zum Gebäude passen (`allowedBuildings`). Antwort: Fahrzeug.

| Typ | Gebäude |
|---|---|
| `tsf-w`, `lf-20`, `hlf-20`, `dlk-23`, `elw-1` | `feuerwache` |
| `rtw`, `ktw` | `rettungswache` |
| `nef` | `rettungswache`, `notarztstandort` |
| `fustw` | `polizeirevier` |
| `grukw` | `bereitschaftspolizei` |

```json
{ "type": "lf-20" }
```

Je Organisation muss das erste Fahrzeug das Grundfahrzeug sein (Löschfahrzeug, Rettungswagen bzw.
Funkstreifenwagen), sonst antwortet der Server mit 409.

Solange der Spieler noch kein Grundfahrzeug besitzt, lehnt der Server auch Bauten und Erweiterungen mit 409 ab,
nach denen keine passende Wache da wäre oder das Geld für das Grundfahrzeug fehlen würde.

### PATCH /api/v1/vehicles/{id}

Ändert den Funkrufnamen (höchstens 60 Zeichen). Antwort: Fahrzeug.

```json
{ "callsign": "Florian Bremen 1/44-1" }
```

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
Straßenverbindung fehlen.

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
{ "version": "0.3.0", "online": 3, "maintenance": false, "overdueJobs": 0 }
```

`overdueJobs` zählt Jobs, die seit mehr als 60 Sekunden fällig sind.

### POST /internal/maintenance?enabled=true

Schaltet den Wartungsmodus.

```json
{ "maintenance": true }
```
