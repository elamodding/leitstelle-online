# REST-API

Stand: Version 0.9.3.

Alle Spiel-Endpunkte liegen unter `/api/v1` und verwenden JSON. Änderungen an Daten erfolgen nur über REST,
Benachrichtigungen kommen über den [WebSocket](websocket.md). Felder ohne Wert (`null`) fehlen in den
Antworten. Zeitangaben sind ISO-8601 in UTC.

## Anmeldung, Sitzung, CSRF

- Neues Passwort, neue Rolle oder Sperre beenden alle Sitzungen des Kontos (nächste Anfrage: 401). Offene
  [Live-Verbindungen](websocket.md) werden binnen rund 10 Sekunden getrennt.
- Die Sitzung liegt in Redis, das Cookie `LLSESSION` ist `HttpOnly`, `SameSite=Lax`, gilt 14 Tage und ist
  bei TLS `Secure`.
- Ohne Anmeldung erreichbar: `GET /api/health`, `GET /api/v1/config`, `POST /api/v1/auth/login`,
  `POST /api/v1/auth/register`, `GET /api/v1/auth/creator`, `GET /api/v1/icons/{id}.png`. Alles andere unter `/api/v1` verlangt eine
  Sitzung.
- CSRF: Der Server setzt das Cookie `XSRF-TOKEN`. Jede Anfrage außer `GET` schickt dessen Wert im Header
  `X-XSRF-TOKEN`, auch Login, Registrierung und Abmeldung. Fehlt das Cookie, holt es ein
  `GET /api/v1/config`. `/internal` ist von CSRF ausgenommen.
- [Gesperrte Adressen](#sicherheit) erhalten 403 mit „Von diesem Anschluss ist Leitstelle-Live zurzeit nicht
  erreichbar.“, auch beim WebSocket-Aufbau. Erreichbar bleiben `/api/health`, `/api/v1/config`, `login`,
  `logout` und `/internal`; `login` weist Spieler erst nach richtigem Passwort ab. Angemeldete
  Teammitglieder sind ausgenommen. Sitzungen werden nicht beendet.

## Fehlerformat

```json
{ "message": "Dafür reichen deine Credits nicht aus." }
```

Im Wartungsmodus zusätzlich `"maintenance": true`.

| Status | Bedeutung |
|---|---|
| 400 | ungültige Eingabe |
| 401 | nicht angemeldet oder falsche Zugangsdaten |
| 403 | Zugriff verweigert, CSRF-Token fehlt, Konto oder Adresse gesperrt, Registrierung geschlossen, Funktion abgeschaltet, Recht im Verbund oder im Admin-Bereich fehlt, im Chat stummgeschaltet, Passwort oder Code beim zweiten Faktor falsch |
| 404 | nicht gefunden (auch: gehört einem anderen Spieler; `/api/v1/admin` ohne Teamrolle) |
| 409 | Konflikt (z. B. Name vergeben, Credits reichen nicht, Stellplätze, Betten, Zellen oder Lehrsäle belegt, Einsatz beendet, Sprechwunsch erledigt, Fahrzeug nicht auf der Wache, kein bzw. schon ein Verbund, Verbundskasse reicht nicht) |
| 428 | [Admin-Bereich](#admin-bereich): zweiter Faktor fehlt oder ist abgelaufen |
| 429 | Rate-Limit, wiederholte Chatnachricht |
| 500 | interner Fehler |
| 503 | Wartung, Routing nicht erreichbar oder vorübergehender Datenbankfehler |

Standardfehler des Frameworks (z. B. unbekannter Pfad oder falsche Methode) tragen den englischen
Statustext als `message`.

## Rate-Limits

| Bereich | Grenze |
|---|---|
| angemeldet, `GET` unter `/api/v1` | 100 je 10 Sekunden und Spieler |
| davon ausgenommen: genaue Strecken (`GET /api/v1/routes` und die beiden im Admin-Bereich) | 120 je 10 Sekunden und Spieler |
| angemeldet, andere Methoden unter `/api/v1` | 40 je 10 Sekunden und Spieler |
| Registrierung | 10 je Stunde und IP |
| Login | 30 je 15 Minuten und IP |
| Login | 8 je 15 Minuten je IP und Anmeldename |
| Code für ein neues Passwort | 5 je 15 Minuten je IP und 5 je Stunde je Konto, einlösen 20 je 15 Minuten je IP |
| Rückmeldungen | 20 je Minute und Spieler |
| Bewerbungen und Einladungen zusammen | 20 je Minute und Spieler |
| Chatnachrichten | 20 je Minute und Spieler |
| Chatmeldungen | 20 je Minute und Spieler |
| dieselbe Chatnachricht | 2 je 60 Sekunden und Spieler, die dritte wird abgewiesen |
| [Tickets](#tickets): anlegen und antworten zusammen | 10 je 10 Minuten und Spieler |
| [Profil melden](#spieler-melden) | 10 je Stunde und Spieler |
| [Notruf](#notruf): eigene Worte | 20 je Minute und Spieler |
| [Grafikpacks](#grafikpacks): Bilder hochladen | 120 je Stunde und Spieler |
| Grafikpacks: einreichen / melden | je 10 je Stunde und Spieler |
| Grafikpacks: Mitarbeiter hinzufügen | 20 je 10 Minuten und Spieler |
| [Soundpacks](#soundpacks) | wie Grafikpacks |
| [Statistik](#statistik-und-abdeckung) / Abdeckung | 60 / 40 je Minute und Spieler |
| zweiter Faktor (`session/setup`, `session/verify`) | 8 je 15 Minuten und Konto |

Ist Redis nicht erreichbar, werden die Grenzen nicht geprüft.

## Gesundheit und Konfiguration

### GET /api/health

Prüft Datenbank, Redis und Routing. Status 200, bei einem Ausfall 503.

```json
{ "status": "ok", "version": "0.9.3", "database": true, "redis": true, "routing": true }
```

Bei einem Ausfall ist `status` `"gestört"`.

### GET /api/v1/config

Öffentliche Angaben für die Anmeldeseite.

```json
{ "version": "0.9.3", "registrationOpen": true, "passwordReset": ["DISCORD", "MAIL"], "logins": ["DISCORD", "GOOGLE"], "creatorCodes": true, "maintenance": false,
  "holidays": [ { "key": "NEW_YEAR", "startsAt": "2026-12-30T23:00:00Z", "endsAt": "2027-01-02T23:00:00Z", "decoration": true, "falling": true, "catchSeconds": 30, "missions": 1840233 } ] }
```

`holidays`: laufender Feiertag und die der nächsten drei Wochen, ohne Überschneidung, auch in `world.holidays`. `key` ist einer von `NEW_YEAR`, `CHRISTMAS`,
`EPIPHANY`, `NICHOLAS`, `EMERGENCY_DAY`, `VALENTINE`, `EASTER`, `MAY`, `FATHERS_DAY`, `PENTECOST`, `UNITY`, `HALLOWEEN`, `MARTIN`, `CARNIVAL`, `WINTER`. Alle `catchSeconds` Sekunden zeigt der Client eine Figur zum
Anklicken, bei 0 keine. `missions` ist nur eine Kennung: Ändert sie sich, hat das Team die Missionen geändert.

`logins`: Anbieter, mit denen man sich gerade registrieren und anmelden kann.

`passwordReset`: Wege, auf denen ein Code für ein neues Passwort kommt. Leer: Das kann nur das Team.

## Konto

### POST /api/v1/auth/register

Die Anmeldung (auch Registrierung) beginnt immer eine neue Sitzung; eine Bestätigung des zweiten Faktors geht
dabei verloren. Bei gesperrtem Konto nennt die 403-Meldung Ende und Grund.

Legt ein Konto an, bucht das Startkapital und meldet an. Antwort: Profil.

```json
{ "name": "Florian_1", "email": "spieler@example.de", "password": "mindestens10", "creator": "Blaulicht" }
```

Name: 3 bis 24 Zeichen (Buchstaben, Ziffern, `_ . -`), ohne Wörter aus dem [Wortfilter](#moderation) (400).
Passwort: mindestens 10 Zeichen, höchstens 72 Bytes. Im Wartungsmodus gesperrt.
`creator` ist ein Creator-Code und freiwillig. Gibt es ihn nicht, entsteht kein Konto (400).

### Anmelden mit Discord und Google

| Aufruf | Wirkung |
| --- | --- |
| `POST /api/v1/auth/external/{discord,google}` | `{ "url" }`: Seite des Anbieters. Nicht eingerichtet: 409 |
| `GET /api/v1/auth/google/callback` | Hierher schickt Google den Browser zurück, Discord nach `/api/v1/discord/callback`. Leitet nach `/` (angemeldet) oder `/?anmeldung=` mit `neu` (Spielername fehlt), `verbunden`, `grund` (siehe nächste Zeile), `geschlossen`, `abgebrochen` oder `fehler` |
| `GET /api/v1/auth/external` | `error`: Grund einer Ablehnung, nur einmal. `pending`: `provider`, `name` (Vorschlag), `email`, wenn das Konto noch fehlt |
| `POST /api/v1/auth/register/external` | `{ "name", "creator" }` legt das Konto an und meldet an, `creator` freiwillig. Ohne vorherigen Weg über den Anbieter oder bei vergebenem Namen: 409 |
| `GET /api/v1/me/account` | `email`, `verified`, `waiting` (dorthin ist ein Code unterwegs), `available` (Mailversand eingerichtet), `reward` (Credits für das Bestätigen), `password` (Konto hat eins), `logins` |
| `PUT /api/v1/me/email` | `{ "email", "password" }` schickt einen Code, 30 Minuten gültig. Für eine andere Adresse als bisher braucht es das Passwort (400) oder bei Konten ohne Passwort eine höchstens 30 Minuten alte Anmeldung (409). Antwort wie `account` |
| `POST /api/v1/me/email/confirm` | `{ "code" }`, Antwort `{ "account", "credits" }`. Erst jetzt gilt die Adresse. Falsch oder abgelaufen: 400 |
| `GET /api/v1/auth/creator?code=` | ohne Anmeldung: `{ "code", "creator", "reward" }`, was ein Creator-Code neuen Spielern bringt. Unbekannt oder abgeschaltet: 400. Höchstens 60 Anfragen je 15 Minuten und Netz |
| `GET /api/v1/creator` | eigene Creator-Codes: `code`, `active`, `registrations`, `welcome` und `steps` (`count`, `reward`, `reachedAt`). Belohnungen sind `{ "credits", "points", "boosters" }` |
| `POST /api/v1/creator/ask` | `{ "ask" }`: ob das Spiel jetzt nach einem Code fragt. Zählt mit, nur für vor Version 0.45.0 Registrierte |
| `DELETE /api/v1/creator/ask` | nicht mehr fragen |
| `PUT /api/v1/discord/away` | `{ "on" }`: Erinnerung per Direktnachricht nach einer Pause an- oder abschalten. Antwort wie `GET /api/v1/discord`, darin `awayDays` (nach so vielen Tagen, 0 = nie) und `away` |
| `DELETE /api/v1/discord/restore` | Erlaubnis zum Zurückholen zurückziehen, die Verknüpfung bleibt. Antwort wie `GET /api/v1/discord` |
| `POST /api/v1/discord/reminder` | `{ "ask", "restore" }`: ob das Spiel jetzt an das Verknüpfen mit Discord erinnert oder einen Verknüpften um die Erlaubnis zum Zurückholen bittet. Merkt sich den Zeitpunkt |
| `POST /api/v1/discord/weekly-code` | `{ "code" }`: löst den Wochencode von Discord ein, Schreibweise und Striche sind egal. Antwort `{ "credits", "offer" }`, `offer` wie `world.discord`. Unbekannt: 400. Abgelaufen, schon eingelöst, Codes abgeschaltet oder Verknüpfung nötig: 409. Höchstens 15 Versuche in 10 Minuten |
| `GET /api/v1/me/device-data` | technische Daten der eigenen Geräte: `available` (das Team fragt danach und die Datenschutzerklärung ist veröffentlicht), `allowed` (fehlt ohne Antwort), `personal` (bei der Antwort war bekannt, dass das Team die Geräte beim Konto sieht), `devices` (`id`, `device`, `seenAt`) |
| `POST /api/v1/me/device-data/question` | Mit `?team=true` nur, ob das Team gefragt hat. `{ "ask", "team" }`: ob das Spiel jetzt nach der Erlaubnis fragt. Merkt sich den Zeitpunkt. `team` heißt: Das Team hat diesen Spieler gefragt. Das bleibt so, bis `question/shown` kommt oder er antwortet. Sonst nach einer Antwort nie wieder, außer sie bezog sich noch auf den früheren Text (`personal` ist `false`), ohne Antwort frühestens nach 14 Tagen |
| `POST /api/v1/me/device-data/question/shown` | das Fenster mit der Frage des Teams ist offen, sie gilt als gesehen. 204 |
| `PUT /api/v1/me/device-data` | `{ "allowed", "personal": true }`, Antwort wie `GET`. `personal` heißt: Der Spieler hat gelesen, dass das Team die Geräte beim Konto sieht. Ohne das Feld sieht es sie nicht einzeln. `false` löscht alle gespeicherten Geräte. Erlauben bei abgeschalteter Funktion: 409 |
| `PUT /api/v1/me/device-data/{id}` | ein Gerät melden, `id` ist eine zufällige UUID: `kind` (`COMPUTER`, `TABLET`, `PHONE`), `system`, `browser`, `gpu`, `cores`, `memoryGb`, `width`, `height`, `ratio`, `quality`, `fps`. `gpu`, `cores`, `memoryGb` und `fps` dürfen fehlen. Ohne Erlaubnis: 409. Höchstens zehn Geräte, das älteste fällt weg |
| `GET /api/v1/me/deck` | Stream Deck: `available`, `devices` (`id`, `name`, `createdAt`, `lastUsedAt`) |
| `POST /api/v1/me/deck/code` | neuer Code zum Verbinden: `code` (acht Zeichen), `expiresAt` (zehn Minuten). Der vorige gilt dann nicht mehr. Schon zehn Geräte oder abgeschaltet: 409 |
| `DELETE /api/v1/me/deck/{id}` | Gerät trennen, Antwort wie `GET`. Fremdes oder unbekanntes: 404 |
| `PUT /api/v1/me/deck/view/{tab}` | meldet, was ein Browserfenster zeigt: `idle` (seit so vielen Millisekunden unbenutzt, das kleinste gewinnt), `mission`, `keyword`, `selected`, `missing`, `open`, `lacking`, `muted`, `volume`. `tab` ist eine zufällige Kennung. Ohne Meldung gilt das Fenster nach 150 Sekunden als geschlossen, `DELETE` meldet es sofort ab |
| `POST /api/v1/creator/redeem` | `{ "code" }` nachtragen, Antwort: die Belohnung. Nicht in den letzten 24 Stunden gefragt, eigener Code oder schon einer eingegeben: 409 |
| `GET /api/v1/newsletter` | `active`, `verified` (Adresse bestätigt), `available` (Mailversand eingerichtet), `reward` (Credits fürs erste Aktivieren), `keepHours`, `loss` und `lossUntil` (so viel kostet das Abbestellen bis dahin) |
| `PUT /api/v1/newsletter` | `{ "active" }`, Antwort `{ "newsletter", "credits" }`, `credits` negativ, wenn sie zurückgehen. Aktivieren ohne bestätigte Adresse oder Mailversand: 409 |
| `GET /api/v1/newsletter/unsubscribe?token=` | ohne Anmeldung: `{ "credits" }`, die das Abbestellen kosten würde. Unbekannter Schlüssel: 404 |
| `POST /api/v1/newsletter/unsubscribe?token=` | ohne Anmeldung und ohne CSRF-Token abbestellen, Antwort wie eben. Geht auch bei Wartungsarbeiten |
| `POST /api/v1/me/logins/{discord,google}` | `{ "password" }` verbindet den Anbieter mit dem eigenen Konto (Passwort oder frische Anmeldung wie bei `/me/email`), Antwort `{ "url" }` |
| `DELETE /api/v1/me/logins/{discord,google}` | Trennen. Ohne Passwort muss ein anderer Weg bleiben, sonst 409 |

### POST /api/v1/auth/forgot und /reset

`forgot` mit `{ "login": "Name oder E-Mail" }` schickt einen Code über die Wege aus `passwordReset` und antwortet immer mit 200, ob es das Konto
gibt oder nicht, mit `{ "request" }`. Der Code gilt nur zusammen mit dieser Kennung. `reset` mit `{ "login", "request", "code", "password" }` setzt das Passwort und beendet alle Sitzungen des Kontos, sonst 400. Der Code gilt
15 Minuten, einmal und für höchstens fünf Versuche. Der zweite Faktor des Teams bleibt bestehen.

### POST /api/v1/auth/login

`login` ist Spielername oder E-Mail-Adresse. Antwort: Profil.

```json
{ "login": "Florian_1", "password": "mindestens10" }
```

Profil:

```json
{ "id": 7, "name": "Florian_1", "role": "PLAYER", "credits": 150000, "rankPoints": 0, "gameSpeed": 1,
  "tempo": { "maxOpen": 0, "pauseAway": false },
  "settings": { "maxDistanceKm": 50, "allianceRadio": true, "callsignScheme": "",
                "calls": "SOME", "situationReports": false, "tutorial": false, "setup": false,
                "learning": false, "lessons": [] } }
```

### POST /api/v1/auth/logout

Beendet die Sitzung. Antwort 204.

### GET /api/v1/me

Eigenes Profil.

### PUT /api/v1/me/speed

Häufigkeit neuer Einsätze: 0 (Pause), 0.25, 0.5, 0.75, 1, 1.5, 2, 3, 5 oder 10. Anderes: 400. Antwort: Profil. Über
`limits.maxSpeed` (Einstellung `game.maxSpeed`): 409.

```json
{ "speed": 2 }
```

### PUT /api/v1/me/tempo

Alles zum Einsatztempo auf einmal: Häufigkeit wie oben, `maxOpen` höchstens so viele offene eigene Einsätze zugleich (0 bis
1000, 0 = nur die Grenze der Wachen; Extras vom Team, Kontrollen, Übungen und laufende Absicherungen zählen nicht mit), `pauseAway` ohne offenes Spiel keine neuen. Antwort: Profil.

```json
{ "speed": 1.5, "maxOpen": 10, "pauseAway": true }
```

### PUT /api/v1/me/settings

Speichert die persönlichen Einstellungen. Antwort: Profil.

```json
{ "maxDistanceKm": 50, "allianceRadio": true, "callsignScheme": "BY", "calls": "ALL",
  "situationReports": true, "tutorial": false, "setup": false, "foreignDesigns": true,
  "learning": true, "lessons": ["screen", "expand"], "simple": false,
  "layout": { "left": [{ "key": "missions", "size": 1, "collapsed": false }], "right": [{ "key": "stations", "size": 3, "collapsed": false }],
    "bottom": [], "hidden": ["chat"],
    "floating": [{ "key": "radio", "x": 0.4, "y": 0.5, "width": 0.25, "height": 0.35, "collapsed": false }], "menu": "left",
    "leftWidth": 370, "rightWidth": 370, "bottomHeight": 260 } }
```

| Feld | Bedeutung | erlaubte Werte | Vorgabe |
|---|---|---|---|
| `maxDistanceKm` | größte Fahrstrecke angezeigter Bodenfahrzeuge im Einsatzfenster, 250 = alle im erlaubten Umkreis | 1, 5, 10, 20, 40, 50, 100, 200, 250 | 50 |
| `allianceRadio` | Verbundsfunk mithören | `true`, `false` | `true` |
| `callsignScheme` | Funkrufnamen-Schema für neue Fahrzeuge, leer = nach dem Bundesland der Wache | `""` oder zwei Großbuchstaben aus `world.callsignSchemes` | `""` |
| `calls` | welche neuen Einsätze als [Notruf](#notruf) hereinkommen: keine, ein Teil (`calls.share`) oder alle, für deren Vorlage es ein Meldebild gibt | `NONE`, `SOME`, `ALL` | `SOME` |
| `situationReports` | Fahrzeuge melden sich an jedem Einsatz mit einem Sprechwunsch zur [Lage](#lagemeldungen) | `true`, `false` | `false` |
| `fireWatch` | Nach größeren Bränden bleibt ein Löschfahrzeug als Brandwache | `true`, `false` | `false` |
| `autoTransport` | Leichtverletzte und Krankentransporte fahren ohne Sprechwunsch ins nächste passende Krankenhaus mit freiem Bett | `true`, `false` | `false` |
| `showOnline` | steht namentlich in der [Liste, wer gerade spielt](#wer-gerade-spielt) | `true`, `false` | `true` |
| `tutorial` | die Einführung läuft; solange kommen keine Notrufe. Neue Konten beginnen mit `true` | `true`, `false` | `false` |
| `setup` | die Fragen zur Spielweise stehen noch aus. Neue Konten beginnen mit `true` | `true`, `false` | `false` |
| `learning` | nach der Einführung das nächste Ziel anzeigen. Neue Konten beginnen mit `true` | `true`, `false` | `false` |
| `lessons` | erledigte Lektionen, geschaffte (`done…`) und übersprungene (`skip…`) Ziele | höchstens 30 Namen aus 2 bis 20 Kleinbuchstaben | `[]` |
| `simple` | einfache Ansicht: Seltenes ist ausgeblendet. Neue Konten beginnen mit `true` | `true`, `false` | `false` |
| `foreignDesigns` | [Grafiken](#grafikpacks) der Verbundsmitglieder zeigen | `true`, `false` | `true` |
| `layout` | Anordnung der Fenster links, rechts und unter der Karte. `size` ist der Anteil am Platz (0,05 bis 20), die drei Maße sind Pixel (100 bis 3000). `floating` sind frei schwebende Fenster, das letzte liegt oben. Lage und Größe sind Anteile der Spielfläche (0 bis 1, Breite und Höhe mindestens 0,05). `menu` ist die Seite des Menüs, `left` oder `right` | Fensternamen aus 2 bis 20 Kleinbuchstaben, jeder höchstens einmal | fehlt, dann gilt die Vorgabe der Oberfläche |

Sende immer alle Felder: Fehlende oder unzulässige Werte werden durch die Vorgabe ersetzt und so
gespeichert. Nur ein fehlendes `layout` lässt die gespeicherte Anordnung stehen. Andere gespeicherte Einstellungen bleiben erhalten. Die Entfernung filtert nur die Anzeige im
Client; `alarm` prüft sie nicht.

### GET /api/v1/me/transactions?before={id}

Kontoauszug, neueste zuerst, 50 Einträge je Seite. `before` ist optional (ID der ältesten gelesenen
Buchung).

```json
[ { "id": 12, "amount": -11000, "balanceAfter": 59000, "reason": "Fahrzeugkauf: Florian Bremen 1/44-1",
    "createdAt": "2026-01-10T12:00:00Z" } ]
```

## Stream Deck

Für das Plugin in [`streamdeck/`](../streamdeck). Diese Wege kennen keine Sitzung: Der Schlüssel steht als `Authorization: Bearer <Schlüssel>` im Kopf, Cookies zählen hier nicht, ein CSRF-Token ist nicht nötig. Umgekehrt öffnet der Schlüssel nur diese Wege. Fehlt er oder gilt er nicht mehr (getrennt, neues Passwort, Sperre, 180 Tage unbenutzt): 401. Abgeschaltet: 409, Wartung: 503.

| Anfrage | Beschreibung |
| --- | --- |
| `POST /api/v1/deck/pair` | ohne Schlüssel: `{ "code", "name" }` tauscht den Code aus dem Spiel gegen `{ "key", "player" }`. Der Schlüssel erscheint nur hier, gespeichert ist sein SHA-256. Falscher, abgelaufener oder benutzter Code: 400. Höchstens zehn Versuche je Netz in zehn Minuten |
| `GET /api/v1/deck/state?vehicles=1,2` | Stand für die Tasten: `player`, `credits`, `browser` (Spiel irgendwo geöffnet), `view` (was das zuletzt benutzte Fenster zeigt), `calls` (Notrufe, die noch niemand angenommen hat), `crewCall`, `requests` (Sprechwünsche), `mail`, `fms` (Organisation → Status → Anzahl), `vehicles` (nur die angefragten eigenen, höchstens 64) |
| `GET /api/v1/deck/options` | zur Auswahl beim Einrichten: `presets` (AAO-Vorlagen), `vehicles` |
| `POST /api/v1/deck/press` | `{ "action", "value" }`: geht als [`deck.command`](websocket.md) an das zuletzt benutzte Fenster. Kein Fenster offen: 409. Die Aktionen stehen in `frontend/src/deck.ts` |
| `DELETE /api/v1/deck/device` | das Gerät meldet sich selbst ab |

## Spielzustand

### GET /api/v1/state

Vollständiger Zustand für Start und Wiederverbindung.

```json
{
  "serverTime": "2026-01-10T12:00:00Z",
  "me": { },
  "buildingTypes": [ ], "vehicleTypes": [ ], "vehicleRoles": [ ], "trainings": [ ], "aao": [ ],
  "buildings": [ ], "vehicles": [ ], "missions": [ ], "radio": [ ],
  "world": { },
  "alliance": { }, "allianceRequests": [ ], "allianceVehicles": [ ], "allianceBuildings": [ ], "allianceRadio": [ ],
  "chat": [ ], "inboxUnread": 0, "crewCall": { }
}
```

Laden sehr viele Spieler gleichzeitig, wartet die Abfrage bis zu 20 Sekunden und endet danach mit `503`. Der Client fragt nach
einer Pause noch einmal. Sind sehr viele Fahrzeuge unterwegs, haben ihre Strecken weniger Stützpunkte als in `vehicle.updated`.
`route.deviation` sagt dann, wie viele Meter die grobe Strecke höchstens neben der echten liegt. Die genaue gibt es mit
[GET /api/v1/routes](#get-apiv1routes).

`radio` enthält die letzten 50 Funkmeldungen und alle offenen Sprechwünsche, ohne erledigte (`handled`).
Meldungen werden nach einem Tag gelöscht, offene Sprechwünsche bleiben. `missions` enthält nur offene
Einsätze. `aao` sind die eigenen [AAO-Vorlagen](#alarm--und-ausrückeordnung-aao). Das Personal ist nicht
enthalten, siehe [Personal und Lehrgänge](#personal-und-lehrgänge).

`crewCall` ist ein laufender [Einzelruf](#einzelruf) und fehlt sonst. `me.practice` ist wahr, solange der Spieler in der
[Übungsstadt](#übungsstadt) ist.

`inboxUnread` zählt die ungelesenen Nachrichten im [Postfach](#postfach).

Mit einem [Verbund](#verbünde) gilt außerdem: `buildings` enthält auch die Verbundsgebäude, `missions` auch die
freigegebenen Einsätze und Großlagen des Verbunds. `vehicles` bleiben die eigenen.

| Feld | Inhalt |
|---|---|
| `alliance` | der eigene Verbund wie bei `GET /api/v1/alliance`; fehlt ohne Verbund |
| `allianceRequests` | eigene Bewerbungen und erhaltene Einladungen |
| `allianceVehicles` | Fahrzeuge anderer Mitglieder, die unterwegs sind oder zu Einsätzen des Verbunds gehören. Ohne `feature.allianceMap` nur die aus Einsätzen |
| `allianceBuildings` | fertige Gebäude anderer Mitglieder: `{ id, userId, typeId, name, lat, lon }`; leer ohne `feature.allianceMap` |
| `allianceRadio` | die neuesten 50 unerledigten Funkmeldungen der anderen Mitglieder; leer bei abgeschaltetem Verbundsfunk |
| `chat` | die neuesten 100 sichtbaren [Chatnachrichten](#chat), älteste zuerst, ohne gelöschte |

`world` enthält alles, was das Team für die Spielwelt einstellt, siehe [GET /api/v1/world](#get-apiv1world).
Die früheren Felder `limits` und `majorTemplates` des Snapshots liegen seit 0.7.0 darin.

Objekte:

Gebäudetypen, Fahrzeugtypen und Lehrgänge tragen `active` (`true`/`false`). Inaktive stehen weiter in den Listen,
lassen sich aber nicht mehr bauen, kaufen oder beginnen.

Gebäudetyp (`buildingTypes`):

```json
{ "id": 6, "key": "krankenhaus", "name": "Krankenhaus", "org": "ems", "cost": 90000, "baseSlots": 0,
  "icon": "hospital",
  "capacity": { "beds": 8, "cells": 0, "departments": ["Innere Medizin", "Chirurgie"], "personnel": 0,
                "staff": [], "classrooms": 0, "seats": 0, "owner": "BOTH", "minBuildings": 0, "firstStation": false, "startEquipment": [],
                "volunteerOption": false, "startAreas": [], "buildMinutes": 60, "bonus": 15 },
  "extensions": [ { "key": "kardiologie", "name": "Fachabteilung Kardiologie", "cost": 70000, "slots": 0,
                    "beds": 2, "cells": 0, "departments": ["Kardiologie"], "personnel": 0, "classrooms": 0,
                    "minutes": 720, "requires": [], "minBeds": 0, "bonus": 50,
                    "perBuildings": 0 } ] }
```

`capacity` ist die Grundausstattung, `extensions` sind die kaufbaren Erweiterungen. `personnel` ist die
Höchstzahl an Personal, `staff` das Grundpersonal (z. B. `[{ "count": 1, "trainings": ["notarzt"] }]`),
`classrooms` die Zahl gleichzeitiger Lehrgänge, `seats` die Teilnehmerzahl je Lehrgang. `owner` sagt, wer das
Gebäude bauen darf: `PLAYER`, `ALLIANCE` oder `BOTH`. `minBuildings` ist die Zahl eigener Gebäude, die ein Spieler
vorher braucht (sonst 409). Mit `firstStation: true` gilt das nicht für das allererste Gebäude, es kostet dann `firstCost`
(fehlt es, `cost`), und `startEquipment` (Schlüssel von Anhängern) wird mit dem ersten Fahrzeug mitgekauft. `terrain` (`WATER`, `MOUNTAIN`, `COAST`) steht nur bei Gebäuden, die solches Gelände im
Umkreis von 10 km brauchen (sonst 400; 409, wenn der Server keine Geländedaten hat).
`startAreas` sind Fachbereiche, von denen der Spieler beim Bau einen wählt: `{ "key": "elektro", "name", "text",
"extension": "fachgruppe-elektroversorgung", "vehicles": ["lkw-7-lbw-e"] }`. `extension` kann fehlen.
`buildMinutes` und `minutes` sind Bauzeiten, sie gelten mal `limits.buildTimeFactor`, höchstens
`limits.buildMaxHours` Stunden. `requires` nennt Erweiterungen, die
vorher fertig sein müssen, `minBeds` die nötigen Betten. Wachen haben `levels` (`{ "max", "cost", "minutes", "personnel" }`):
Stufe n kostet und dauert n-mal so viel wie die erste und bringt einen Stellplatz und `personnel` Personalplätze.
`bonus` ist der Aufschlag in Prozent auf die Vergütung für Patienten der Fachabteilungen in `departments`. `perBuildings`: Die Erweiterung
geht nur in jedem so vielten fertigen Gebäude dieses Typs, gezählt je Spieler oder Verbund (0: in jedem).
`unlocks` nennt Fahrzeug- und Ausrüstungstypen, die es dort erst mit dieser Erweiterung gibt. `bays`
(`[{ "count": 1, "types": ["wlf"] }]`) sind zusätzliche Plätze nur für diese Typen, `storage` Lagerplätze für Rollcontainer.
`staff` Personen fangen mit der Erweiterung an, `trained` (`[{ "key": "notfallsanitaeter", "count": 2 }]`) sagt, wie viele Leute der Wache
danach mindestens diese Ausbildung haben. Mit `flexible` nehmen die `slots` der Erweiterung auch Anhänger und Abrollbehälter auf.
`countsAs` ist ein Gebäudetyp, für dessen Einsätze die Wache mitzählt. Mit `specialization` (Schlüssel einer anderen
Erweiterung) kann sich die Wache auf deren Einsätze beschränken. `teaches` ist ein Gebäudetyp: Eine Schule bietet mit der Erweiterung
auch dessen Lehrgänge an. `controlCenter` an einer Erweiterung macht eine hauptamtliche Wache zur Leitstelle: Das Gebäude hat dann `control` wie
ein Leitstellengebäude. `control` an einer Erweiterung ist Ausstattung für Disponenten: `desks` Arbeitsplätze, `perDay` Einsätze je Disponent und Tag, `speed`, `training` und `turnout`
Prozent kürzer (Pause, Ausbildung, Ausrücken Hauptamtlicher), `credits` Prozentpunkte, `courses` Fachlehrgänge.
`extraRadius` vergrößert den Umkreis der Einsätze dieser Wache um so viele Meter, `extraMissions` erhöht, wie viele sie zugleich haben kann.
`controlCenter`: Leitstelle, in der Disponenten arbeiten. `maxPerPlayer`: so viele darf ein Spieler davon haben, 0 = beliebig viele.
`volunteerOption`: Beim Bau lässt sich zwischen ehrenamtlich und hauptamtlich wählen. `freeStaff`: Hauptamtliche Kräfte kosten
dort kein Gehalt.

Organisationen (`org`): `fire`, `ems`, `police`, `thw` (Katastrophenschutz), `water`, `mountain`, `sea`.

Fahrzeugtyp (`vehicleTypes`):

```json
{ "id": 9, "key": "nef", "name": "Notarzteinsatzfahrzeug", "shortName": "NEF", "org": "ems", "minCrew": 2,
  "maxCrew": 2, "radioCode": "82", "capabilities": { "roles": ["NEF"] }, "speedFactor": 1.15, "cost": 10000,
  "allowedBuildings": ["rettungswache", "notarztstandort"], "icon": "car",
  "requiredTrainings": [ { "key": "notarzt", "count": 1 } ] }
```

Luftfahrzeuge tragen in `capabilities` zusätzlich `"air": true` und `speedKmh` (Vorgabe 220, die mitgelieferten Muster 240 bis 280). Ihre Route hat nur Start
und Ziel. `callsign` (`seg`, `air`, `police-air`, `highway-police`) wählt ein eigenes Muster für den Funkrufnamen.
`starter: true` heißt: als erstes Fahrzeug beim Bau einer Wache wählbar.

Weitere Angaben in `capabilities`: `category` und `order` (Überschrift und Platz in der Kaufübersicht), `water`, `foam`
(Liter), `pump` (l/min), `waterBonus` (Prozent mehr aus dem Löschwasser aller Fahrzeuge vor Ort, zusammen höchstens 100),
`load` (Ladefläche für Rollcontainer), `persons` (Patienten oder Gefangene gleichzeitig).

Ausrüstungstyp (`equipmentTypes`):

```json
{ "id": 10, "key": "ab-ruest", "name": "Abrollbehälter Rüst", "shortName": "AB-Rüst", "kind": "CONTAINER", "cost": 19000,
  "size": 0, "carriers": ["wlf"], "capabilities": { "roles": ["RW"], "category": "Abrollbehälter" }, "minCrew": 0,
  "requiredTrainings": [], "allowedBuildings": ["feuerwache"], "active": true }
```

`kind`: `TRAILER`, `CONTAINER` oder `MODULE` (Rollcontainer). `carriers` sind die Fahrzeuge, bei Rollcontainern auch
Abrollbehälter, die es mitnehmen. Verladen ergänzt es Funktionen und Werte seines Fahrzeugs, solange dessen Besatzung `minCrew`
und `requiredTrainings` erfüllt.

Fahrzeugfunktion (`vehicleRoles`):

```json
{ "key": "LF", "label": "Löschfahrzeug", "labelPlural": "Löschfahrzeuge" }
```

Lehrgang (`trainings`):

```json
{ "id": 3, "key": "gefahrgut", "name": "Gefahrgut", "org": "fire", "durationMinutes": 180, "cost": 3500,
  "school": "feuerwehrschule", "alsoAt": [], "requires": ["agt"], "description": "..." }
```

`school` ist der Gebäudetyp, der den Lehrgang anbietet, `alsoAt` nennt weitere. Dazu kommen Schulen mit einer Erweiterung, deren `teaches` eine davon nennt. `cost` gilt je
Teilnehmer. `requires` nennt Lehrgänge, die jeder Teilnehmer schon haben muss.

Gebäude:

```json
{ "id": 3, "userId": 7, "typeId": 1, "name": "Wache 1", "place": "Bremen",
  "lat": 53.08, "lon": 8.80, "level": 0, "slots": 1, "constructions": [],
  "extensions": [], "beds": 0, "cells": 0, "departments": [], "bonuses": {}, "occupied": 0,
  "personnel": 12, "personnelCapacity": 40, "classrooms": 0, "seats": 0, "courses": [],
  "volunteer": true, "duty": false, "staffingLockedUntil": "2026-01-11T12:00:00Z",
  "campaign": { "id": 5, "kind": "PUBLIC", "strength": 4, "days": 3, "reason": "Eine starke Aktion mit klarem Plan.",
                "ratedBy": "RULES", "joined": 2, "startedAt": "2026-01-10T12:00:00Z", "endsAt": "2026-01-13T12:00:00Z" },
  "muster": { "alarmedAt": "2026-01-10T12:00:00Z", "readyAt": "2026-01-10T12:01:20Z",
              "responders": [ { "route": { }, "departAt": "2026-01-10T12:00:06Z", "arriveAt": "2026-01-10T12:01:02Z" } ] } }
```

`extensions` enthält die Schlüssel der gebauten Erweiterungen. `slots`, `beds`, `cells` und `departments`
rechnen diese ein. `bonuses` nennt je Fachabteilung den Aufschlag in Prozent, z. B. `{ "Kardiologie": 50 }`. `occupied` zählt belegte Betten oder Zellen einschließlich der Transporte, die dorthin
unterwegs sind. Krankenhäuser und Schulen haben keine Stellplätze (`slots: 0`). `personnel` ist die Zahl der
Personen, `personnelCapacity` die Höchstzahl. Verbundsgebäude haben `allianceId` und `userId: 0`. `courses` enthält die Lehrgänge einer Schule:
`{ "id": 4, "training": "gefahrgut", "userId": 7, "participants": 3, "startsAt": "2026-01-10T12:10:00Z", "endsAt": "2026-01-10T15:10:00Z",
"shared": false, "price": 3500 }`. Vor `startsAt` sind sie angemeldet, `userId` ist der Veranstalter. `sharedRooms` und `courseFee` sind die für
den Verbund freigegebenen Lehrsäle und ihre Gebühr je Teilnehmer.

- `constructions`: laufende Bauarbeiten `{ "id", "kind", "key", "vehicle", "startedAt", "endsAt" }`, `kind` `BUILDING`,
  `LEVEL` oder `EXTENSION`. Solange `BUILDING` läuft, hat das Gebäude keine Ausstattung (alle Werte 0)
- `control`: nur bei einer Leitstelle: `{ "kind": "ILS", "dispatchers": [ { "id": 3, "name": "...", "hiredAt", "trainedAt", "day": "2026-12-25",
  "handled": 2, "experience": 31, "focus": "fire", "focusUntil", "shift": "ALWAYS", "lead": false } ], "gear": { "desks", "perDay", "speed", "credits", "training", "turnout", "courses" },
  "rules": { "mode": "AWAY", "waitMinutes": 5, "orgs": [], "reserve": 0, "maxKm": 0, "minCredits": 0, "newMissions": true, "cover": false } }`. `handled` gilt für den Tag `day` nach deutscher Zeit.
  `experience` zählt alle übernommenen Einsätze. Liegt `focusUntil` in der Zukunft, läuft der Fachlehrgang noch. `gear` ist die Summe aus den Erweiterungen, Prozent als ganze Zahl
- `volunteer`: Freiwillige Feuerwehr. Sie bekommt kein Gehalt, rückt aber erst aus, wenn genug Leute an der Wache sind
- `staffingLockedUntil`: vorher ist kein [Wechsel](#put-apiv1buildingsidstaffing) möglich, fehlt ohne Sperre
- `campaign`: laufende [Personalwerbung](#personalwerbung), `kind` `PAID` oder `PUBLIC`. `reason` und `ratedBy`
  (`AI`, `RULES`) nur bei `PUBLIC`
- `equipment`: Ausrüstung der Wache `[{ "id", "typeId", "vehicleId" }]`, `vehicleId` nur bei verladener
- `specialization`: Erweiterung, auf deren Einsätze sich die Wache beschränkt, fehlt sonst
- `duty`: Auf der Wache ist gerade Dienst, das Ausrücken geht schneller. Die Termine der nächsten Tage nennt dem Besitzer
  `GET /api/v1/buildings/{id}/duties` als `[ { "from", "to" } ]`
- `GET /api/v1/buildings/{id}/watch`: Führungsdienst einer eigenen ehrenamtlichen Wache, je Führungsausbildung `{ "training", "name"?, "until", "next"?, "vehicles" }`.
  Ohne `name` ist gerade niemand mit der Ausbildung frei, `vehicles` sind Funkrufnamen
- `muster`: laufende Anfahrt der Freiwilligen, fehlt sonst. `readyAt` ist der Zeitpunkt des Ausrückens, `responders`
  sind höchstens acht Kräfte mit ihrer Route (Aufbau wie beim Fahrzeug)

Fahrzeug:

```json
{ "id": 11, "userId": 7, "buildingId": 3, "typeId": 2, "callsign": "Florian Bremen 1/44-1", "crew": 9,
  "status": 3, "missionId": 21, "trainings": {}, "equipment": [], "outOfService": false, "lat": 53.08, "lon": 8.80, "version": 4, "available": false,
  "route": { "distance": 2400.0, "timeMs": 160000, "points": [[8.80, 53.08], [8.81, 53.09]],
             "times": [0, 160000],
             "junctions": [], "emergency": true },
  "departAt": "2026-01-10T12:00:00Z", "arriveAt": "2026-01-10T12:02:40Z" }
```

`route.junctions` sind die Stützpunkte, vor denen eine Blaulichtfahrt abbremst, `route.emergency` kennzeichnet sie. Beide
fehlen bei Fahrten, die vor 0.13.0 begannen.

Während einer Fahrt sind `route`, `departAt`, `arriveAt` gesetzt; `lat`/`lon` ist dann der letzte feste
Standort. `crew` ist die einsatzfähige Besatzung ohne Teilnehmer laufender Lehrgänge, `trainings` zählt, wie
viele davon welche Ausbildung haben. Status 6 (auf der Wache, nicht einsatzbereit): `outOfService`, keine
Besatzung oder eine Pflichtausbildung aus `requiredTrainings` fehlt. Mit weniger als `minCrew` Personen rückt es
unterbesetzt aus. `nextMissionIds` sind die Einsätze, zu denen das Fahrzeug weiteralarmiert ist, in der Reihenfolge,
in der es sie anfährt, sobald es frei wird. Liegt `departAt` in der Zukunft,
steht das Fahrzeug noch auf der Wache und wartet auf die Freiwilligen.

`prealert`: `{ "readyAt", "until" }`, solange das Fahrzeug voralarmiert ist. Ab `readyAt` fährt es beim Alarm ohne Ausrückzeit los. Um `until` endet der
Voralarm von selbst, eine eigene Nachricht kommt dann nicht. `limits.prealertMinutes` nennt die Dauer, 0 heißt abgeschaltet.

`schoolTrip`: Das Fahrzeug bringt Leute zu einem Lehrgang, wartet dort oder fährt sie heim, oder es bringt Personal auf die Wache `movingTo`. So lange hat es Status 6, ist nicht alarmierbar und
hat unterwegs trotzdem eine Route. `courseId` nennt den Lehrgang und fehlt auf dem Heimweg.

`doctorPickup`: holt ohne eigenen Notarzt einen im Krankenhaus ab. Während der Anfahrt dorthin nennt `doctorDue` (beim Rendezvous mit Status 7: wann er in den RTW steigt), wann er
zusteigt, danach ist `doctorAboard` bis zur Rückkehr wahr und er zählt in `crew` und `trainings` mit.

Bei Freiwilligen Feuerwehren nennen `crew` und `trainings` auf der Wache, wer höchstens mitfahren könnte. Beim Alarm
wird die Besatzung ausgelost. Sind darunter weniger als `limits.minBreathing` AGT, kommt zur Abfahrtszeit eine Funkmeldung
mit Status 5, und das Fahrzeug steht bis `unavailableUntil` (sonst nicht vorhanden) im Status 6.

Einsatz:

```json
{ "id": 21, "version": 2, "org": "fire", "keyword": "Pkw in Vollbrand", "description": "...",
  "address": "Hauptstraße, Bremen", "lat": 53.09, "lon": 8.81, "credits": 800, "durationSeconds": 150,
  "workRemainingMs": 150000, "createdAt": "2026-01-10T11:59:00Z",
  "vehiclesEnroute": 1, "vehiclesOnSite": 0, "personnelOnSite": {},
  "requirements": [ { "type": "vehicle", "key": "LF", "category": "Fahrzeuge", "label": "Löschfahrzeug", "required": 1, "present": 0 } ],
  "withEnroute": [ { "type": "vehicle", "key": "LF", "category": "Fahrzeuge", "label": "Löschfahrzeug", "required": 1, "present": 1 } ],
  "helpfulTypes": [ [ 1, 2, 3 ] ], "helpfulEquipment": [ [] ],
  "persons": [ { "id": 8, "userId": 7, "missionId": 21, "kind": "PATIENT", "name": "Anna Becker",
                 "department": "Chirurgie", "needsDoctor": false, "needsTransport": true, "role": "RTW",
                 "state": "TREATING", "treatmentMs": 90000, "remainingMs": 90000,
                 "treatedUntil": "2026-01-10T12:03:00Z", "vehicleId": 14,
                 "condition": "Unterarmbruch", "severity": 3, "assessed": true, "score": 0,
                 "urgent": false, "worsened": 0 } ],
  "reports": [ { "id": 4, "author": "Florian_1", "text": "Feuer aus.", "createdAt": "2026-01-10T12:01:00Z" } ],
  "ownerId": 7, "ownerName": "Florian_1", "allianceId": 2, "major": false, "vehicleIds": [14],
  "queued": [ { "id": 13, "userId": 7, "typeId": 2, "callsign": "Florian Bremen 1/44-2" } ] }
```

`requirements` zählt Fahrzeuge vor Ort (Status 4 und 5) und solche, die von diesem Einsatz aus jemanden
abtransportiert haben; `withEnroute` zusätzlich die anfahrenden und
die weiteralarmierten aus `queued`. Brauchen die Personen vor Ort Fahrzeuge, die
die Vorlage nicht nennt (z. B. RTW oder NEF), stehen diese mit in der Liste. Anforderungen an Ausbildungen
haben die `category` `"Ausbildungen"`. `type` ist `vehicle`, `personnel`, `training` oder `capability`, `key` die Fahrzeugfunktion,
Organisation, Ausbildung oder Eigenschaft dazu; `present` zählt die Personen mit dieser Ausbildung in den Besatzungen. `vehiclesOnSite` zählt Status 4
und 5. `workEndsAt` ist gesetzt, solange abgearbeitet wird. `workRemainingMs: 0` ohne `workEndsAt` heißt: Die
Arbeit ist fertig, der Einsatz wartet auf den Abtransport.

- `phases`: Abschnitte vor der Arbeit, `kind` ist `CLOSURE`, `SEARCH`, `CHASE`, `SECURE`, `EVACUATE` oder `DEFUSE`.
- `fireWatch`: nur bei eigenen größeren Bränden, sonst nicht gesetzt. `DEFAULT` folgt der Einstellung des Spielers, `ON` und `OFF` gelten für diesen Einsatz.
- `guard`: Absicherung. Sie dauert nach der Uhr, Booster kürzen sie nicht. Läuft sie, zählt sie nicht zur Höchstzahl offener Einsätze.
- `flight`: nur solange ein Wagen flüchtet: `route`, `departAt`, `arriveAt`. `lat` und `lon` sind dann sein Ort beim Abruf. Fahrzeuge in
  der Verfolgung behalten Status 4 und haben trotzdem eine `route`.
- `protocol`: das Einsatzprotokoll aus der Notrufabfrage, ohne eines leer.
- `call`: nur bei einem [Notruf](#notruf), dessen Lage noch nicht vor Ort bestätigt ist.
- `special`: `"ADMIN"`, `"EVENT"` oder `"TEST"` (ohne Vergütung) bei vom Team erzeugten Einsätzen, `"ALLIANCE_EVENT"` bei
  [Verbandsevents](#verbandsevents) (dann auch `major`), sonst fehlt das Feld. Solche Einsätze
  zählen nicht zur Höchstzahl und nicht als laufende Großlage.
- `ownerId`, `ownerName`: Besitzer, bei Großlagen wer sie gestartet hat. `allianceId` ist gesetzt, wenn der
  Einsatz für den Verbund freigegeben ist oder eine Großlage ist (`major`). `vehicleIds` nennt die zugeordneten
  Fahrzeuge aller Beteiligten.
- `global`: globale Großschadenslage für alle Spieler, dann ist auch `major` gesetzt, `allianceId` fehlt, `ownerId` ist 0 und `ownerName`
  leer. `expiresAt` ist ihr spätestes Ende, `helpers` nennt die Namen der Beteiligten nach Nummer des Spielers.
- `persons`: Patienten (`PATIENT`) und Gefangene (`PRISONER`), auch bereits abtransportierte. `role` ist die
  Fahrzeugfunktion, die die Person versorgt und transportiert. `department` und `needsDoctor` betreffen nur
  Patienten. `state`: `WAITING`, `TREATING`, `READY` (an der Einsatzstelle), `TRANSPORT`, `HANDOVER`,
  `ADMITTED` (belegt Bett oder Zelle), `DONE`. `remainingMs` ist die offene Versorgungszeit; während
  `TREATING` gilt `treatedUntil`. `vehicleId` und `buildingId` fehlen, solange nicht zugeordnet.
  `age` ist das Alter in Jahren, es fehlt bei Gefangenen und Patienten aus älteren Versionen.
  `condition` (Krankheitsbild) und `severity` (1 rot, 2 gelb, 3 grün) fehlen, bis Rettungsdienst vor Ort ist (`assessed`), ebenso `department`. Die ersten beiden fehlen immer bei
  Gefangenen und Krankentransporten. `worsensAt`: Beginnt bis dahin keine Versorgung, verschlechtert sich der Zustand. Entscheidungen
  des Spielers stehen in `measures`, `course`, `urgent` und `targetId`, siehe [Patientenakte](#patientenakte). `score` ist der Zu- oder
  Abschlag auf die Vergütung in Prozent.

- `workSpeed`: Tempo der laufenden Abarbeitung. Mit mehr Pumpenleistung als gefordert ist es größer als 1.
  `workRemainingMs` gilt für Tempo 1, `workEndsAt` berücksichtigt das Tempo.
- `helpfulEquipment`: wie `helpfulTypes`, aber die IDs der Ausrüstungstypen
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

`request` (`SITUATION`, `PROGRESS`) steht nur bei Sprechwünschen, hinter denen eine [Lagemeldung](#lagemeldungen)
steckt.

Eine Meldung mit `status: 5` und `handled: false` ist ein offener Sprechwunsch (siehe
[Transport](#transport-sprechwunsch)). Meldungen ab der Abfahrt zum Transportziel haben keine `missionId`.

### GET /api/v1/routes

Genaue Strecken zu den groben aus dem Snapshot. Antwort: `[ { "id", "version", "route", "exactMs" } ]`.

| Parameter | Bedeutung |
| --- | --- |
| `ids=1,2,3` | höchstens 50 Fahrzeuge |
| `meters=12` | so viele Meter darf die Strecke neben der Straße liegen, weil man es beim aktuellen Zoom nicht sieht. Ohne Angabe und bis 4 alle gespeicherten Stützpunkte |
| `whole=true` | die ganze Strecke, höchstens 5 Fahrzeuge. Ohne Angabe ist nur das Stück von einer halben Minute zurück bis fünf Minuten voraus genau, der Rest hat höchstens rund 50 Stützpunkte |

`exactMs` sagt, wie viele Millisekunden das Fahrzeug noch auf dem genauen Stück fährt. Es fehlt, wenn das bis zum Ziel reicht.
`route.deviation` gilt für die ganze Strecke, also auch für den groben Teil. Es gibt nur Strecken von Fahrzeugen, die der Spieler auf der Karte sieht: eigene, die in freigegebenen Einsätzen und Großlagen und bei
eingeschalteter Verbundskarte alle fahrenden des Verbunds. Andere und stehende Fahrzeuge fehlen in der Antwort ohne Fehler.

Die Karte fragt damit nach allem, was im Bild ist und dessen `deviation` beim aktuellen Zoom zu sehen wäre, und eine Minute vor dem Ende
des genauen Stücks noch einmal.

### GET /api/v1/world

Der Teil `world` des Snapshots allein, zum Nachladen nach [`world.changed`](websocket.md).

```json
{ "limits": { "foundingCost": 25000, "maxMembers": 50, "majorMinMembers": 2, "maxMajors": 1,
              "ownerShare": 0.5, "missionsPerStation": 3, "vehiclesPerExtra": 3, "courseFactor": 1.0, "courseMaxWait": 1440, "leaderBonus": 0.1, "leaderVehicles": 3,
              "buildingFactor": 1.0, "vehicleFactor": 1.0, "freeStations": 0, "maxSpeed": 2,
              "responseMinutes": 12, "callBonus": 0.1, "salary": 20, "salaryHours": 4, "staffMoveFee": 150, "campaignCost": 400, "campaignPlanCost": 800, "campaignHours": 12,
              "campaignMembers": 1.0, "turnoutMin": 45, "turnoutMax": 120, "fireTurnoutMin": 20, "fireTurnoutMax": 40, "emsTurnoutMin": 10, "emsTurnoutMax": 30, "policeTurnoutMin": 5, "policeTurnoutMax": 15, "otherTurnoutMin": 15, "otherTurnoutMax": 35, "minBreathing": 2, "pauseMinutes": 5, "switchHours": 24, "buildTimeFactor": 1.0, "buildMaxHours": 12, "skipPerMinute": 500, "airHornCost": 5000, "dispatchers": 5, "dispatchPerDay": 5, "dispatchTrainingMinutes": 360.0, "dispatchCredits": 0.5, "dispatcherCost": 5000, "dispatchInterval": 10, "dispatchLevel2": 15, "dispatchLevel3": 50, "dispatchLevel4": 120, "dispatchLevel5": 250, "dispatchLevelMissions": 1, "dispatchLevelCredits": 0.02, "dispatchLeadMissions": 1, "dispatchFocusCredits": 0.1, "dispatchFocusCost": 10000, "dispatchFocusMinutes": 240.0, "pumpMaxFactor": 3.0, "refundHours": 24,
              "demolitionPercent": 10, "missionRadius": 3000.0, "terrainRadius": 10000.0 },
  "features": { "chat": true, "allianceBuildings": true, "allianceMap": true, "majorMissions": true, "tickets": true,
                "emergencyCalls": true, "callTalk": true, "aiRating": false, "graphicPacks": true,
                "graphicGallery": true, "dailyRewards": true, "boosters": true, "dispatchCenter": true,
                "radioVoice": true, "phoneVoice": true, "realVoices": false, "practice": true },
  "practiceSites": [ { "name": "Alexanderplatz", "lat": 52.5219, "lon": 13.4132 } ],
  "creator": false,
  "snippets": [ "Feuer aus." ],
  "callsignSchemes": [ { "key": "BY", "name": "Bayern" } ],
  "majorTemplates": [ ], "events": [ ], "rewards": { },
  "banners": [ { "id": 4, "text": "...", "level": "INFO" } ],
  "maintenanceAt": "2026-12-24T03:00:00Z", "newsAt": "2026-12-23T10:00:00Z", "unreadTickets": 0 }
```

`missionRadius` ist der Einsatzradius einer Wache in Metern, `terrainRadius` der für Wasser-, Berg- und Seenotrettung.

| Feld | Inhalt |
|---|---|
| `limits` | Grenzwerte und Faktoren zur Anzeige, geprüft wird auf dem Server. `buildingFactor` und `vehicleFactor` enthalten den Rabatt laufender Events |
| `features` | abschaltbare Funktionen. Abgeschaltet antworten die betroffenen Aufrufe mit 403 |
| `snippets` | Textbausteine für Rückmeldungen |
| `callsignSchemes` | Bundesländer mit Funkrufnamen-Schema |
| `majorTemplates` | startbare [Großlagen](#großlagen) (auch ohne Verbund gefüllt) |
| `events` | laufende [Events](#events) und beendete mit noch abholbarer Belohnung |
| `rewards` | [Belohnungen und Booster](#belohnungen-und-booster) des Spielers |
| `discord` | was Discord dem Spieler gerade bringt, fehlt ohne etwas: `open` (kann sein Konto verknüpfen und hat es noch nicht), `reward` (Credits dafür), `invite` (Link zum Server), `code` mit `id`, `credits`, `redeemed`, `nextAt` und `locked` (dieser Spieler muss dafür erst sein Konto verknüpfen, auch wenn das mit `open` = `false` gerade nicht geht). Den Wochencode selbst nennt die API nicht |
| `banners` | laufende Ankündigungen für diesen Spieler, Warnungen zuerst; `level` `INFO` oder `WARNING` |
| `maintenanceAt` | geplanter Beginn einer Wartung, sonst fehlt das Feld |
| `newsAt` | letzte Veröffentlichung einer [Neuigkeit](#neuigkeiten) |
| `unreadTickets` | [Tickets](#tickets) mit ungelesener Antwort |
| `ranks` | Ränge der Spieler vom niedrigsten zum höchsten: `id`, `name`, `icon`, `color`, `points` (Schwelle), `reward`. Der eigene ergibt sich aus `rankPoints` im Profil |
| `staffRanks` | Teamränge: `role`, `name`, `color`; leer, wenn `feature.staffTags` aus ist |

## Orte

### GET /api/v1/places?q={text}&lat={lat}&lon={lon}

Orte, Straßen und Adressen (mindestens 2 Zeichen, höchstens 8 Treffer): „Bremen“, „Hauptstr.“, „Goethestraße 5a, 95444
Bayreuth“ oder „Am Markt Celle“. `lat` und `lon` sind freiwillig, gleichnamige Straßen in der Nähe kommen dann zuerst.
`kind` ist die Art des Orts, `street` oder `address`. Hat eine Straße die gesuchte Hausnummer nicht, kommt sie als
`street`. `city` steht nur bei Straßen und Adressen.

```json
[ { "name": "Bremen", "kind": "city", "postcode": "", "city": null, "lat": 53.08, "lon": 8.80 } ]
```

## Gebäude und Fahrzeuge

### POST /api/v1/buildings

Baut ein Gebäude (`feuerwache`, `rettungswache`, `notarztstandort`, `polizeirevier`,
`bereitschaftspolizei`, `krankenhaus`, `feuerwehrschule`, `rettungsschule`, `polizeischule`). Es muss in
Deutschland und innerhalb der Kartengrenzen (`map.*`) liegen und höchstens 300 m von einer befahrbaren Straße
entfernt sein. `name` höchstens 60 Zeichen, ohne Steuerzeichen und ohne gefilterte Wörter. Antwort: Gebäude.

Preise: `cost` des Katalogs mal `limits.buildingFactor` (Gebäude und Erweiterungen) bzw.
`limits.vehicleFactor` (Fahrzeuge), gerundet. Eigene Wachen mit Stellplätzen sind kostenlos, solange man
weniger als `limits.freeStations` davon hat.
Gebäude mit `owner: "ALLIANCE"` (`zentralgewahrsam`) lassen sich hier nicht bauen (400), siehe
[Verbundsgebäude](#verbundsgebäude).

Das Grundpersonal ist im Preis enthalten:

| Gebäudetyp | Grundpersonal (Mindestzahl) | Höchstzahl |
|---|---|---|
| `feuerwache` | 12 | 40 |
| `rettungswache` | 4, davon 2 mit Ausbildung Notfallsanitäter | 14 |
| `notarztstandort` | 2, davon 1 mit Ausbildung Notarzt | 6 |
| `polizeirevier` | 6 | 16 |
| `bereitschaftspolizei` | 9 | 60 |

```json
{ "type": "feuerwache", "name": "Wache Nord", "lat": 53.08, "lon": 8.80, "volunteer": true, "vehicle": "lf-20" }
```

`volunteer`, `kind`, `vehicle`, `area` und `control` (`ILS` oder `IRLS`, nur Leitstelle) sind optional. `kind` ist die Art der Wache: der Schlüssel einer Erweiterung mit `atBuild`, z. B. `werkfeuerwehr` (sonst 400). Ihr Preis kommt dazu, die Bauzeit ist die längere von beiden. Im Ausbau (409) und beim Rückbau (409) gibt es sie nicht. `volunteer` geht nur bei Gebäudetypen mit `volunteerOption`. `vehicle`
ist der Schlüssel eines Fahrzeugtyps mit `starter`; Bau und Kauf gelingen nur zusammen. Hat der Gebäudetyp `startAreas`,
gehört zum Fahrzeug immer `area`, der Schlüssel eines Fachbereichs, der es anbietet (sonst 400). Seine `extension` ist
dann sofort gebaut, aber nur im ersten eigenen Gebäude dieses Typs (sonst 409).

### Leitstelle und Disponenten

| Aufruf | Zweck |
|---|---|
| `PUT /api/v1/buildings/{id}/control` | `{ "kind": "IRLS" }` ändert die Bezeichnung |
| `POST /api/v1/buildings/{id}/dispatchers` | Disponent einstellen, die Ausbildung beginnt sofort. 409 im Bau, ohne freien Arbeitsplatz oder ohne Guthaben |
| `DELETE /api/v1/buildings/{id}/dispatchers/{dispatcher}` | entlassen |
| `PUT /api/v1/buildings/{id}/dispatchers/{dispatcher}` | `{ "shift": "NIGHT", "lead": true }`, `shift` ist `ALWAYS`, `EARLY` (6 bis 14 Uhr), `LATE` (14 bis 22 Uhr) oder `NIGHT`. Wer die Schicht leitet, löst die bisherige Leitung ab. 409 unter Stufe 3 |
| `POST /api/v1/buildings/{id}/dispatchers/{dispatcher}/course` | `{ "org": "ems" }` beginnt den Fachlehrgang. 409 ohne Schulungsraum, unter Stufe 2, während einer Ausbildung oder ohne Guthaben |
| `PUT /api/v1/buildings/{id}/control/rules` | Regeln der Leitstelle, alle Felder von `rules`. `mode`: `AWAY` nur ohne den Spieler, `ANSWER` sonst nur Sprechwünsche, `ALWAYS` sonst auch Einsätze, die `waitMinutes` (1 bis 60) liegen. Leeres `orgs` = alle, `maxKm` 0 = beliebig weit, `cover` = leere Wachen besetzen |
| `GET /api/v1/dispatched?center=ID` | die letzten 50 automatisch disponierten Einsätze, mit `center` nur die einer Leitstelle: `missionId`, `keyword`, `address`, `dispatcher`, `at`, `state`, `credits`, `centerId` |
| `GET /api/v1/centers` | je eigener Leitstelle `id`, `days` (14 Tage, nur mit Einsätzen: `day`, `missions`, `credits`) und `orgs` (Einsätze je Organisation) |

Alle außer den letzten beiden antworten mit dem Gebäude. Ein so disponierter Einsatz trägt `dispatcher` (Name), seine `credits` enthalten den Abzug schon.

### PUT /api/v1/buildings/{id}/staffing

`{ "volunteer": false }` stellt eine eigene Wache auf Freiwillige oder Berufsfeuerwehr um. Antwort: Gebäude. 409 vor
Ablauf von `limits.switchHours` seit dem letzten Wechsel, während einer Personalwerbung oder solange ein Fahrzeug der
Wache unterwegs ist.

Hauptamtliche und Disponenten kosten alle `limits.salaryHours` Stunden `limits.salary` Credits je Person, auch wenn der Spieler
nicht im Spiel ist. Gebäudetypen mit `freeStaff` und ehrenamtliche Wachen kosten nichts. Das Guthaben wird dadurch nie negativ.

### POST /api/v1/buildings/{id}/extensions

Beginnt den Bau einer Erweiterung aus `extensions` des Gebäudetyps. Jede gibt es je Gebäude einmal. Antwort: Gebäude.

```json
{ "key": "kardiologie" }
```

Die Schlüssel stehen in `extensions` des Gebäudetyps. Braucht der Gebäudetyp aus `countsAs` ein Gelände, gilt das auch für die
Erweiterung: Wasserrettung lässt sich nur mit einem Gewässer im Umkreis von 10 km bauen, sonst 400.

Fremdes oder unbekanntes Gebäude: 404. Gibt es die Erweiterung dort nicht: 400. Schon gebaut, Anforderung
fehlt, zwei Bauarbeiten laufen schon, zu wenige Gebäude dieses Typs oder das Geld reicht nicht: 409.

### PUT /api/v1/buildings/{id}/specialization

`{ "key": "spezialisierung-werkfeuerwehr" }` beschränkt die Wache auf die Einsätze dieser gebauten Erweiterung, `{}` hebt das auf.
Antwort: Gebäude. Keine Spezialisierung oder nicht gebaut: 400.

### Ausrüstung

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/buildings/{id}/equipment` | `{ "type": "ab-ruest" }` kauft Ausrüstung |
| `PUT /api/v1/equipment/{id}/vehicle` | `{ "vehicleId": 11 }` verlädt sie, `{}` lädt sie ab |
| `PUT /api/v1/vehicles/{id}/equipment` | `{ "equipment": [31, 32] }` legt auf einmal fest, was das Fahrzeug mitnimmt, alles andere lädt es ab. Was auf einem anderen Fahrzeug der Wache steht, wechselt herüber, Rollcontainer auf einem abgegebenen Behälter kommen dabei ins Lager. Antwort ist das Gebäude. Passt ein Teil nicht oder ist ein Fahrzeug nicht auf der Wache: 409, und es ändert sich nichts. Unbekannte oder fremde Ausrüstung: 404 |
| `GET /api/v1/equipment/{id}/resale`, `GET /api/v1/vehicles/{id}/resale` | `{ "price": 50000, "paid": 100000, "boughtAt": "…" }`, was es beim Verkauf gibt |
| `DELETE /api/v1/equipment/{id}?price=` | verkauft sie. Weicht `price` vom aktuellen Betrag ab: 409 |
| `DELETE /api/v1/vehicles/{id}?price=` | verkauft ein Fahrzeug, das auf der Wache steht. Besatzung und Ausrüstung bleiben dort. Danach kommt `state.reset` |
| `POST /api/v1/vehicles/{id}/trailer` | stellt ein Fahrzeug, das auf der Wache steht, auf seinen Tieflader (Anhänger mit `capabilities.carries`). Das kostet nichts, ein leerer Tieflader aus `capabilities.loader` wird mitbenutzt. Antwortet mit der Wache, danach kommt `state.reset` |
| `POST /api/v1/buildings/{id}/personnel` | `{ "count": 5, "trainings": ["agt"] }`, nur für Social-Media-Accounts |
| `POST /api/v1/personnel/trainings` | `{ "training": "agt", "ids": [1, 2] }`, nur für Social-Media-Accounts, antwortet mit `count` |

Antwort ist immer das Gebäude. Abrollbehälter brauchen einen eigenen Platz aus einer Erweiterung, Anhänger nur in Gebäuden, die
Plätze für sie haben, Rollcontainer Lagerplätze. Ein gekaufter Anhänger kommt sofort an das erste passende Fahrzeug auf der Wache.
Ist keines frei, wartet er auf das nächste gekaufte, ohne eigenen Platz schlägt der Kauf fehl (409). Verladen geht nur, solange das Fahrzeug auf derselben Wache steht. Fehlt die Erweiterung, der Platz oder das Geld,
passt sie nicht aufs Fahrzeug oder ist dieses unterwegs: 409. Fremde oder unbekannte Ausrüstung: 404.

### Ausbaustufen, Überspringen und Abriss

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/buildings/{id}/level` | Beginnt die nächste Ausbaustufe. Antwort: Gebäude. Höchste Stufe, schon eine Stufe oder zwei Arbeiten im Bau: 409 |
| `POST /api/v1/buildings/{id}/constructions/{construction}/skip` | Stellt sofort fertig: `limits.skipPerMinute` je angefangener Minute Restzeit, der Bau des ersten eigenen Gebäudes ist frei. Antwort: Gebäude |
| `GET /api/v1/buildings/{id}/demolition` | `{ "refund", "fee", "freeUntil" }`, beide Beträge in Credits |
| `PUT /api/v1/buildings/{id}/name` | `{ "name" }` benennt um, höchstens 60 Zeichen. Antwort: Gebäude |
| `GET /api/v1/buildings/{id}/relocation` | `{ "fee", "freeUntil", "nextAt" }`. `nextAt` nur, wenn das Gebäude erst dann wieder verschoben werden kann |
| `PUT /api/v1/buildings/{id}/position` | `{ "lat", "lon", "fee" }` verschiebt das Gebäude samt Fahrzeugen. `fee` ist der bestätigte Preis, ist er inzwischen höher: 409. Auch 409, solange Fahrzeuge unterwegs sind oder ein Lehrgang läuft |
| `PUT /api/v1/stations/center` | `{ "stations": [1, 2], "centerId": 7 }` ordnet eigene Wachen einer eigenen Leitstelle zu, ohne `centerId` ist wieder die nächste zuständig. Antwort: die geänderten Gebäude mit `centerId`. 404 bei fremden Wachen und wenn das Gebäude keine Leitstelle ist |
| `DELETE /api/v1/buildings/{id}?fee=0` | Reißt ab. `fee` ist die bestätigte Gebühr, ist sie inzwischen höher: 409. Auch 409, solange Fahrzeuge unterwegs sind, Transporte dorthin laufen, ein Lehrgang läuft oder (vor `freeUntil`) Grundpersonal auf eine andere Wache verlegt ist |

Bis `freeUntil` (`limits.refundHours`) ist der Abriss frei, alle Ausgaben für das Gebäude und dort gekaufte, noch dort stehende Fahrzeuge kommen zurück. Danach kostet er
`limits.demolitionPercent` Prozent des Baupreises je Ausbau.

### POST /api/v1/buildings/{id}/vehicles

Kauft ein Fahrzeug. Der Typ muss zum Gebäude passen (`allowedBuildings`). Antwort: Fahrzeug.
`capabilities.category` ist die Überschrift, unter der ihn die Kaufübersicht zeigt.

Welche Typen wohin passen und welche Pflichtausbildungen sie haben, steht im Katalog (`allowedBuildings`,
`requiredTrainings`). Nennt eine Erweiterung den Typ in `unlocks`, muss eine davon gebaut sein, sonst 409.

Das neue Fahrzeug wird mit freien Kräften der Wache besetzt. Reichen sie nicht für Mindestbesatzung und
Pflichtausbildungen, bleibt es unbesetzt in Status 6.

```json
{ "type": "lf-20", "airHorn": false }
```

`airHorn: true` baut für `limits.airHornCost` Credits ein Presslufthorn ein. Das geht nur bei Bodenfahrzeugen des THW, deren Typ kein `horn`
vorgibt, sonst 400.

Je Organisation muss das erste Fahrzeug das Grundfahrzeug sein (Löschfahrzeug, Rettungswagen, Funkstreifenwagen bzw.
GKW oder ein anderes Fahrzeug mit `starter`), sonst antwortet der Server mit 409. Im Katastrophenschutz genügt das
Grundfahrzeug irgendeiner Organisation.

Solange der Spieler noch kein Grundfahrzeug besitzt, lehnt der Server auch Bauten, Erweiterungen, Einstellungen
und Lehrgänge mit 409 ab,
nach denen keine passende Wache da wäre oder das Geld für das Grundfahrzeug fehlen würde.

### PATCH /api/v1/vehicles/{id}

Ändert den Funkrufnamen (höchstens 60 Zeichen, ohne gefilterte Wörter). Antwort: Fahrzeug.

Beim Kauf vergibt der Server den Namen nach dem Schema des Bundeslands der Wache oder nach
`settings.callsignScheme`, mit der Kennung, die dieses Land für den Fahrzeugtyp vorsieht.

```json
{ "callsign": "Florian Bremen 1/44-1" }
```

### POST /api/v1/vehicles/callsigns

`{ "all": false }` vergibt die Namen der eigenen Fahrzeuge neu, selbst geschriebene bleiben. Mit `true` auch diese. Antwort: `{ "changed": 12 }`.

### PUT /api/v1/vehicles/{id}/station

Verlegt ein Fahrzeug auf eine andere eigene Wache. Bei einer Berufsfeuerwehr zieht die Besatzung mit um, bei
Freiwilligen bleiben die Leute auf der alten Wache. Dann lässt es sich erst nach der Ankunft alarmieren. Antwort: Fahrzeug.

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

## Übungsstadt

`POST /api/v1/me/practice` beginnt die Übung in der Übungsstadt, `DELETE` beendet sie und nimmt alles zurück, was dabei entstanden ist: Gebäude,
Fahrzeuge, Einsätze, Credits und Rangpunkte. Geschenke des Teams und abgeholte Belohnungen bleiben. Antwort: Profil. 409 mit eigenen Gebäuden, in
einem Verbund, bei abgeschaltetem `features.practice` oder wenn keine Übung läuft. Die Bauplätze stehen in `world.practiceSites`.

## Social-Media-Accounts

Nur für Konten mit `social: true` im Profil, sonst 403. In einer temporären Sitzung enthält das Profil `session` mit `name` und `until`, `id` ist dann die der
Kopie. Schreibende Anfragen, die nicht zum Spielen gehören, antworten in der Sitzung mit 409.

| Anfrage | Wirkung |
|---|---|
| `GET /api/v1/social/accounts?q=` | bis zu 20 Konten mit Wachen: `[ { "id": 13, "name": "…", "buildings": 13, "vehicles": 25 } ]` |
| `POST /api/v1/social/session` | `{ "userId": 13 }`: beginnt eine Sitzung mit einer Kopie, eine laufende endet vorher. Antwort: Profil. Höchstens 20 je Stunde |
| `DELETE /api/v1/social/session` | beendet die Sitzung, löscht die Kopie und meldet wieder im eigenen Konto an. Antwort: Profil |

## Personal und Lehrgänge

Besatzungen ändern sich nur, solange das Fahrzeug auf der Wache steht (Status 2 oder 6, ohne `schoolTrip`). Sonst antworten
`crew`, `crew/auto` und `service` mit 409, ebenso Entlassungen und Lehrgänge, die die Besatzung eines
ausgerückten Fahrzeugs betreffen. Fremde oder unbekannte Wachen, Fahrzeuge und Personen: 404.

### GET /api/v1/personnel

Das gesamte eigene Personal.

```json
[ { "id": 31, "userId": 7, "buildingId": 3, "name": "Anna Becker", "vehicleId": 11,
    "trainings": ["gefahrgut"], "course": "zugfuehrer", "courseEndsAt": "2026-01-10T14:00:00Z" } ]
```

`vehicleId` ist das fest zugeteilte Fahrzeug; die Zuteilung bleibt während eines Lehrgangs bestehen. `course`
und `courseEndsAt` sind nur während eines Lehrgangs gesetzt. `followUp` ist der gewählte Folgelehrgang und fehlt bei der Heimfahrt. `tripVehicleId` ist das Fahrzeug, das die Person zur Schule und wieder heim oder auf eine andere Wache bringt. Solange eines von beiden gesetzt ist, zählt sie nicht zur Besatzung.

### Personalwerbung

Neues Personal kommt nur über Werbung, eine je Wache zur selben Zeit. Die Leute kommen verteilt über die Laufzeit. Ein laufender Booster `STAFF`
verkürzt sie und bringt entsprechend mehr Leute.
Läuft schon eine, oder ist die Wache voll: 409.

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/buildings/{id}/advertising` | `{ "strength": 2, "days": 3 }`: bezahlte Werbung, Stärke 1 bis 5, `days` 1 bis 3 Laufzeitschritte zu je `limits.campaignHours` Stunden, `limits.campaignCost` × Stärke × `days` Credits. Antwort: Gebäude. Nicht bei Freiwilligen Feuerwehren (409) |
| `POST /api/v1/buildings/{id}/public-relations` | `{ "description": "...", "days": 3 }`: kostenlose Öffentlichkeitsarbeit einer Freiwilligen Feuerwehr, 20 bis 800 Zeichen. Eine frühere Beschreibung noch einmal: 409. Höchstens 10 je Stunde |
| `POST /api/v1/buildings/{id}/public-relations/planned` | `{ "strength": 2, "days": 3 }`: geplante Aktion für Ehrenamtliche ohne eigene Beschreibung und Bewertung, `limits.campaignPlanCost` × Stärke × `days` Credits. Antwort: Gebäude; `campaign.reason` nennt die Aktion, `ratedBy` fehlt. Nur bei ehrenamtlichen Wachen (sonst 409) |
| `POST /api/v1/buildings/{id}/public-relations/answers` | `{ "answers": ["...", ""] }`: Antworten auf die Rückfragen in deren Reihenfolge, je höchstens 400 Zeichen, leer ist erlaubt. Danach steht die Bewertung fest. Ohne offene Rückfragen: 409 |

Die Antwort der Öffentlichkeitsarbeit nennt die Bewertung. Bei `started: false` war die Aktion nicht sinnvoll genug,
es beginnt nichts, und man kann es gleich noch einmal versuchen.

```json
{ "started": true, "strength": 4, "reason": "Eine starke Aktion mit klarem Plan.", "ratedBy": "RULES", "questions": [], "building": { } }
```

Reicht die Beschreibung nicht aus, enthält `questions` ein bis drei Rückfragen, `reason` fehlt, und es beginnt noch nichts. Eine neue
Beschreibung ersetzt offene Rückfragen. `campaigns.questions` schaltet sie ab.

Bewertet wird durch eine KI (`features.aiRating`) oder nach festen Regeln, auch wenn die KI ausfällt.

### POST /api/v1/buildings/{id}/personnel/dismiss

Entlässt Personen dieser Wache (höchstens 200), ohne Erstattung. Antwort 204.

```json
{ "ids": [31, 32] }
```

Es muss mindestens so viel Personal bleiben wie das Grundpersonal, samt dessen Ausbildungen. Darunter oder bei Teilnehmern eines
Lehrgangs: 409.

### POST /api/v1/buildings/{id}/personnel/move

Verlegt Personen dieser Wache (höchstens 200) mit einem ihrer Fahrzeuge auf eine andere eigene Wache. Antwort 204.

```json
{ "ids": [31, 32], "vehicleId": 12, "targetId": 9, "fee": 300 }
```

`fee` ist die angezeigte Bearbeitungsgebühr, `limits.staffMoveFee` je Person. Hat sie sich geändert: 409. Eine weitere Person fährt, zuerst aus
der Besatzung des Fahrzeugs, sonst jemand Freies, und kommt damit zurück. Die Personen gehören ab der Abfahrt zur neuen Wache und haben bis zur
Ankunft `tripVehicleId`. Das Fahrzeug hat so lange `schoolTrip` und `movingTo`, auf dem Heimweg nur noch `schoolTrip`.

409, wenn das Ziel noch im Bau ist, einer anderen Organisation gehört oder keinen Platz hat, wenn auf der alten Wache das Grundpersonal samt
Ausbildungen fehlen würde, niemand fahren kann, die Plätze nicht reichen oder jemand unterwegs ist. `feature.staffMoves` schaltet die Funktion ab.

### PUT /api/v1/vehicles/{id}/crew

Legt die Besatzung fest; wer nicht genannt ist, gehört danach nicht mehr zum Fahrzeug. Eine leere Liste ist
erlaubt. Antwort: Fahrzeug. Bei Freiwilligen Feuerwehren gibt es keine feste Besatzung: 409, auch bei `crew/auto`.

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

### POST /api/v1/buildings/{id}/crew/auto

Besetzt alle Fahrzeuge der eigenen Wache, denen jemand fehlt. Erst bekommt jedes seine Mindestbesatzung, dann füllen die übrigen
Leute diese Fahrzeuge auf, die Reserve jeweils nach den anderen. Nach Dienstschluss und in der Werkstatt kommen sie ganz zuletzt
und bekommen nur freie Leute. Wer schon ausreichend besetzt ist, bekommt niemanden dazu und fällt nicht
unter die Mindestbesatzung. Ohne Anfragekörper, Antwort
`{ "crewed": 2, "open": [17] }`: so viele sind jetzt ausreichend besetzt, `open` sind die Fahrzeuge, für die freie Kräfte oder
Ausbildungen fehlen. Fahrzeuge unterwegs und außer Dienst bleiben unverändert. Ehrenamtliche Wache: 409.

### PUT /api/v1/vehicles/{id}/duty

```json
{ "days": [{ "day": 1, "from": "06:00", "to": "16:45" }, { "day": 6, "from": "08:00", "to": "13:00" }], "scope": "STATION" }
```

Dienstzeiten in deutscher Ortszeit, für jeden Wochentag eine eigene. `day`: Tag, an dem der Dienst beginnt (1 = Montag bis 7 =
Sonntag), fehlende Tage sind dienstfrei. Liegt `to` nicht nach `from`, endet er am nächsten Tag, gleiche Zeiten sind 24 Stunden. Ohne
`days` gilt wieder rund um die Uhr. `scope`: `VEHICLE` (Vorgabe), `STATION` (alle desselben Typs auf der Wache) oder `ALL` (alle
eigenen desselben Typs). Antwort: Liste der geänderten Fahrzeuge.

Fahrzeuge haben dann `duty` (`days`), dazu immer `offDuty`. Außerhalb der Dienstzeit stehen sie im Status 6, und eine
Alarmierung landet in `rejected`. Laufende und vorgemerkte Einsätze erledigen sie noch. Beginn und Ende meldet `vehicle.status`.
Leere Liste, doppelte Tage oder fehlende Zeiten: 400. Geht auch unterwegs.

### POST /api/v1/vehicles/{id}/air-horn

Rüstet ein Presslufthorn nach, ohne Anfragekörper, zum selben Preis wie beim Kauf. Antwort: Fahrzeug mit `airHorn: true`. Andere
Fahrzeugtypen: 400, schon eingebaut oder zu wenig Credits: 409.

### PUT /api/v1/vehicles/{id}/drone

`{"drone": false}` lässt die Drohne auf der Wache. Das geht bei Fahrzeugtypen mit der Fähigkeit `droneSeats`, etwa dem MTF Drohne. Mit Drohne fahren
höchstens `droneSeats` Leute mit, zuerst die mit der Pflichtausbildung, und das Fahrzeug zählt nicht als `MTF`. Ohne sie gilt `maxCrew`, es zählt nicht
als `DROHNE` und braucht keine Drohnensteuerer. Freie Kräfte der Wache füllen die Plätze auf. Antwort: Fahrzeug mit `drone`, `crew` und `trainings`.
Andere Fahrzeugtypen: 400, unterwegs: 409.

### PUT /api/v1/vehicles/{id}/doctor

Legt fest, ob das Fahrzeug ohne eigenen Notarzt bei Alarm einen im nächsten Krankenhaus abholt. Es braucht dann einen
Notfallsanitäter und einen freien Platz. Jede Abholung kostet `limits.doctorCost` Credits, gebucht beim Einstieg. Antwort: Fahrzeug.

```json
{ "pickup": true }
```

Fahrzeug braucht keinen Notarzt oder fliegt: 400. Nicht auf der Wache: 409. Bei der Alarmierung landet das Fahrzeug ohne
erreichbares Krankenhaus in `rejected`. Reichen die Credits nicht: 409, mit anderen Fahrzeugen zusammen ebenfalls `rejected`.

### PUT /api/v1/vehicles/{id}/service

Nimmt ein Fahrzeug außer Dienst (Status 6) oder wieder in Dienst. Zeiten: siehe [Dienstzeit](#put-apiv1vehiclesidduty). Antwort: Fahrzeug.

```json
{ "outOfService": true }
```

### POST /api/v1/buildings/{id}/courses

Meldet in der Schule `{id}` einen Lehrgang an und schickt die Fahrzeuge los. Antwort: Gebäude (die Schule), bei der Schule eines anderen
Spielers 204.

```json
{ "training": "gefahrgut", "ids": [31, 32], "vehicleIds": [11], "waitMinutes": 0, "shared": false, "fee": 500, "followUp": "zugfuehrer", "followUpPrice": 3500 }
```

`followUp` ist der [Folgelehrgang](#folgelehrgang), `followUpPrice` sein angezeigter Preis je Person. Beide dürfen fehlen, dann fahren alle danach heim.

`fee` ist die angezeigte Gebühr je Teilnehmer. Ist sie inzwischen höher, kommt 409. Ohne das Feld entfällt die Prüfung.

`vehicleIds` sind ein bis zwanzig eigene Fahrzeuge, die auf den Wachen der Teilnehmer stehen und nicht außer Dienst sind. Jedes nimmt nur Leute
seiner Wache mit, höchstens `maxCrew`. Jeder braucht einen Platz, keines fährt leer. Die Entfernung ist unbegrenzt. Der Unterricht beginnt nach
`waitMinutes` (0 bis 1440, höchstens `limits.courseMaxWait`, sonst 400), frühestens bei der letzten Ankunft. Fahrzeuge und Teilnehmer sind gesperrt, bis sie wieder auf der Wache sind.
Mit `shared` dürfen sich Mitglieder des Verbunds bis zum Beginn dazusetzen.

Die Schule ist eine eigene, eine des Verbunds oder eine mit freigegebenen Lehrsälen eines Mitglieds, dann kommt dessen `courseFee` je
Teilnehmer dazu. Teilnehmer können von verschiedenen eigenen Wachen der
Organisation des Lehrgangs kommen. Jeder zahlt `cost` aus dem eigenen Guthaben, auch in Verbundsschulen; deren
Lehrsäle teilen sich alle Mitglieder. Der Lehrgang dauert `durationMinutes` in Echtzeit, multipliziert mit `trainings.durationFactor`;
die Spielgeschwindigkeit wirkt nicht darauf. Danach haben die Teilnehmer die Ausbildung und fahren heim oder bleiben zum [Folgelehrgang](#folgelehrgang).

Unbekannter Lehrgang, falsche Schule, kein Fahrzeug oder Teilnehmerzahl außerhalb von 1 bis `seats`: 400. Fremde Schule oder
Person, fremdes Fahrzeug, Person einer anderen Organisation: 404. Alle Lehrsäle belegt, Person schon in einem Lehrgang oder mit
dieser Ausbildung, ein nötiger Lehrgang fehlt, Fahrzeug nicht auf der Wache, zu wenige Plätze, kein Weg zur Schule oder Credits reichen
nicht: 409.

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/courses/{id}/participants` | `{ "ids": [33], "vehicleIds": [12], "followUp": "zugfuehrer", "followUpPrice": 3500 }`: eigene Leute dazusetzen, solange der Lehrgang nicht begonnen hat. 409, wenn der Weg länger dauert |
| `POST /api/v1/courses/{id}/start` | Der Veranstalter beginnt sofort statt zu warten. Antwort: Gebäude. 409, solange ein Fahrzeug unterwegs ist oder wenn der Unterricht schon läuft |
| `DELETE /api/v1/courses/{id}` | vor Beginn: Der Veranstalter sagt ab, andere melden nur ihre Leute ab. Alle Beteiligten bekommen ihr Geld zurück, die Fahrzeuge kehren um |
| `PUT /api/v1/courses/{id}/follow-up` | `{ "training": "zugfuehrer", "price": 3500 }`: Folgelehrgang für alle eigenen Leute in diesem Lehrgang, die ihn besuchen können, `null` für die Heimfahrt. Geht bis zum Ende des Unterrichts. 400, wenn die Schule ihn nicht anbietet, 404 ohne eigene Leute, 409, wenn ihn niemand besuchen kann, er mehr als `price` kostet oder an einer globalen Schule zu wenige Plätze hat |
| `PUT /api/v1/buildings/{id}/sharing` | `{ "rooms": 2, "fee": 500 }`: Lehrsäle der eigenen Schule für den Verbund freigeben. `limits.courseSharing` sagt, ob das geht, `limits.courseMaxFee` nennt die Höchstgebühr |
| `POST /api/v1/courses/{id}/share` | Der Veranstalter öffnet einen Lehrgang vor dem Beginn nachträglich für seinen Verbund |
| `GET /api/v1/alliance/courses` | alle offenen Lehrgänge des Verbunds, auch die eigenen: `id`, `training`, `userId`, `organiser`, `schoolId`, `typeId`, `extensions`, `school`, `place`, `participants`, `seats`, `startsAt`, `endsAt`, `price` je Teilnehmer für den Anfragenden, `fee` (heutige Gebühr der Schule, gilt für Folgelehrgänge) |
| `GET /api/v1/alliance/schools` | Schulen anderer Mitglieder mit freigegebenen Lehrsälen oder offenen Lehrgängen, Felder wie beim Gebäude, dazu `owner` |

### Folgelehrgang

Am Ende eines Lehrgangs bleiben Leute mit `followUp` (Feld im [Personal](#get-apiv1personnel)) an der Schule und beginnen sofort den nächsten. Eine Ausbildung, die er
voraussetzt, darf der laufende Lehrgang gerade erst vermitteln. Alle, die an dieser Schule denselben Folgelehrgang gewählt haben, sitzen zusammen in einem
Lehrsaal. An einer globalen Schule geht es mit dem nächsten Termin mit genug Plätzen weiter.

- Bezahlt wird erst beim Beginn, höchstens der Preis zum Zeitpunkt der Wahl
- Reichen die Credits nicht, ist kein Lehrsaal frei, ist er teurer geworden oder gibt es ihn dort nicht mehr, fahren die Leute heim. `course.finished` nennt den Grund
- Ein Fahrzeug wartet, solange noch jemand von seinen Leuten an der Schule lernt. Wer nicht weiterlernt, wartet mit
- Die Wahl gilt für einen Folgelehrgang. Danach lässt sich der nächste wählen

### Globale Schulen

Schulen des Teams stehen in `world.globalSchools` von [GET /api/v1/world](#get-apiv1world). Änderungen kommen als `globalSchool.updated` und
`globalSchool.removed` an alle.

```json
{ "id": 1, "typeId": 12, "name": "Landesschule", "place": "Neudrossenfeld", "lat": 50.0, "lon": 11.5, "active": true,
  "plans": [{ "id": 4, "training": "gefahrgut", "seats": 20, "price": 25000, "firstMinute": 0, "everyMinutes": 120, "durationMinutes": 180 }],
  "courses": [{ "id": 77, "training": "gefahrgut", "startsAt": "…", "endsAt": "…", "participants": 3, "seats": 20, "price": 25000 }] }
```

- Je Lehrgang im Plan ist immer der nächste Termin offen. `firstMinute` ist eine Minute des Tages nach deutscher Zeit
- Anmelden und abmelden geht wie bei anderen Lehrgängen mit `POST /api/v1/courses/{id}/participants` und `DELETE /api/v1/courses/{id}`, Antwort `204`
- Kommt das Fahrzeug erst nach dem Beginn an, bucht der Server den nächsten Termin nach der Ankunft mit genug freien Plätzen
- `409` in der Übungsstadt und wenn der Unterricht schon läuft

**Verwaltung** (lesen mit `CONTENT`, ändern mit `CONTENT_SCHOOLS`): `GET`, `POST /api/v1/admin/global-schools`, `PUT` und `DELETE /api/v1/admin/global-schools/{id}`. Der Body hat
`type` (Schlüssel eines Gebäudetyps mit Lehrsälen), `name`, `lat`, `lon`, `active` und `plans` wie oben, `id` fehlt bei neuen Lehrgängen.
`everyMinutes` liegt zwischen 15 und 1440 und teilt einen Tag ohne Rest, `durationMinutes` geht bis 720. `409`, solange ein entfernter Lehrgang oder
eine abgerissene Schule noch Teilnehmer hat.

## Alarm- und Ausrückeordnung (AAO)

Eine AAO-Vorlage nennt, wie viele Fahrzeuge welcher Art alarmiert werden sollen. Die Vorlagen stehen in `aao`
im Snapshot. Jeder der folgenden Aufrufe antwortet mit der vollständigen Liste in ihrer Reihenfolge.

```json
[ { "id": 2, "name": "B2", "hotkey": 1, "color": "#d32f2f",
    "items": [ { "kind": "role", "key": "LF", "count": 2, "or": [ { "kind": "type", "key": "tlf-4000" } ], "buildingId": 12 },
               { "kind": "type", "key": "dlk-23", "count": 1 } ],
    "folder": "Brand", "words": ["Kellerbrand"], "orgs": ["fire"], "fillUp": true, "direct": false } ]
```

`kind` `role` meint eine Fahrzeugfunktion (`vehicleRoles`), `type` genau einen Fahrzeugtyp (`vehicleTypes`).
`hotkey` fehlt, wenn keine Taste belegt ist. `or` nennt gleichwertige Fahrzeuge, `buildingId` beschränkt den Eintrag
auf eine eigene Wache; beide fehlen, wenn sie nicht gesetzt sind. `folder` ist die Gruppe im Einsatzfenster, leer für keine.
`words` (Teile des Stichworts) und `orgs` sagen, bei welchen Einsätzen die Vorlage vorgeschlagen wird; sind beide gesetzt,
muss beides passen. `fillUp` zieht ab, was schon ausgewählt, unterwegs oder vor Ort ist. `direct` alarmiert sofort, wenn alle
Fahrzeuge frei sind und vorher nichts ausgewählt war.

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/aao` | Vorlage anlegen (ans Ende der Liste) |
| `PUT /api/v1/aao/{id}` | Vorlage ersetzen |
| `DELETE /api/v1/aao/{id}` | Vorlage löschen |
| `PUT /api/v1/aao/order` | Reihenfolge setzen: `{ "ids": [3, 2] }` mit allen eigenen Vorlagen |
| `PUT /api/v1/aao/{id}/share` | nur die Freigabe ändern: `{ "share": "alliance" }`. Folgt die Vorlage einer anderen: 409 |
| `GET /api/v1/aao/shared` | was Verbund und Freunde freigegeben haben |
| `POST /api/v1/aao/shared/adopt` | freigegebene Vorlagen übernehmen: `{ "ids": [7, 8], "follow": true }` |

**Freigabe:** `share` ist `none` (Vorgabe, auch wenn das Feld beim Ändern fehlt), `alliance` oder `friends` (Verbund und Freunde).
`GET /api/v1/aao/shared` nennt, was andere für den Spieler freigegeben haben: wie oben ohne `hotkey`, `direct` und `share`, dafür mit
`ownerId`, `owner`, `friend` und `followed`. `buildingId` fehlt dort, gleiche Arten sind zusammengezählt. Beim Übernehmen entsteht mit
`follow: false` eine unabhängige Kopie. Mit `follow: true` steht der Besitzer in `source` (`id`, `owner`), und seine Änderungen an Name,
Farbe, Fahrzeugen, Stichworten und Organisationen kommen von selbst an. `PUT` mit `follow: true` ändert an einer solchen Vorlage nur `hotkey`,
`folder`, `fillUp` und `direct`, ohne `follow` wird sie zu einer eigenen. Endet die Freigabe, fällt `source` weg und der letzte Stand
bleibt. Nicht (mehr) freigegeben: 404. Kein Platz: 409. Ein gefiltertes Wort in einer freigegebenen Vorlage: 400.

Anfrage für Anlegen und Ändern:

```json
{ "name": "B2", "hotkey": 1, "color": "#d32f2f", "items": [ { "kind": "role", "key": "LF", "count": 2 } ] }
```

`name` höchstens 30 Zeichen, `hotkey` optional 1 bis 9, `color` als `#rrggbb`, 1 bis 20 `items` (jede Art je Wache nur
einmal, `count` 1 bis 50, höchstens 5 `or`). `folder` (30 Zeichen), `words` (10 zu je 40 Zeichen), `orgs`, `fillUp` und
`direct` dürfen fehlen. Ungültige Werte: 400. Fremde oder unbekannte Vorlage: 404. Taste schon vergeben,
mehr als 50 Vorlagen oder `ids` passt nicht zum Bestand: 409.

Der Server alarmiert nicht nach AAO: Das Einsatzfenster wählt anhand der [Fahrzeiten](#get-apiv1missionsidtravel-times)
die nächsten freien Fahrzeuge aus, alarmiert wird über `alarm` mit allen Prüfungen des Servers.

## Einsätze

Spieler können keine Einsätze anlegen. Sie entstehen auf dem Server, auch durch das Team über den
[Admin-Bereich](#admin-bereich).

### POST /api/v1/missions/{id}/alarm

Alarmiert 1 bis 50 eigene Fahrzeuge zu einem eigenen Einsatz, einem freigegebenen Einsatz oder einer Großlage
des Verbunds. Dasselbe Zugriffsrecht gilt für `recall`, `reports` und `travel-times`. Verfügbar sind Fahrzeuge in Status 1 oder 2 ohne Einsatz.
Bodenfahrzeuge dürfen höchstens `limits.maxRoadKm` (250) Kilometer Luftlinie entfernt sein, sonst landen sie in `rejected`. Für Luftfahrzeuge gibt es
keine Grenze, für das THW (`org` `thw`) ebenso wenig.

```json
{ "vehicleIds": [11, 12, 13], "redirect": false, "followUp": true }
```

`followUp` und `redirect` sind optional (Vorgabe `false`) und schließen sich aus. Beide machen zusätzlich Fahrzeuge
alarmierbar, die bei einem anderen Einsatz auf Anfahrt oder vor Ort sind (Status 3 oder 4, nicht mit Sprechwunsch):

- `followUp` (Weiteralarmieren): Das Fahrzeug bleibt bis zum Ende im bisherigen Einsatz, zählt dort weiter und fährt
  von dort direkt hierher, auch nach einer vorzeitigen Entlassung oder einem Transport. Bis dahin steht dieser Einsatz
  in seinem Feld `nextMissionIds`, und es zählt hier in `withEnroute`. Jedes Fahrzeug hat höchstens `limits.followUps`
  Folgeeinsätze (Vorgabe 5) und fährt sie der Reihe nach an. Sind alle Plätze belegt, wird es abgelehnt. Endete einer
  vorher, kommt gleich der nächste, nach dem letzten geht es zur Wache.
- `redirect` (Umleiten): Das Fahrzeug verlässt den bisherigen Einsatz sofort. Reichen die verbliebenen Kräfte dort
  nicht mehr, ruht die Abarbeitung. Seine Folgeeinsätze behält es.

Antwort: alarmierte, weiteralarmierte (`queued`) und abgelehnte Fahrzeuge (nicht verfügbar oder ohne Straßenverbindung).

```json
{ "alarmed": [11], "queued": [13], "rejected": [12] }
```

### POST /api/v1/missions/{id}/recall

Ruft eigene Fahrzeuge zurück, auf Anfahrt oder vor Ort, auch mit Sprechwunsch; die Person wartet dann wieder.
Weiteralarmierte (`nextMissionIds`) werden abbestellt und bleiben in ihrem jetzigen Einsatz.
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

`text` darf nicht leer sein und höchstens 500 Zeichen haben (sonst 400). Gefilterte Wörter werden durch Sterne
ersetzt. Grenze: 20 Rückmeldungen je Minute
und Spieler (429). Fremde oder unbekannte Einsätze: 404, beendete: 409.

### GET /api/v1/missions/{id}/travel-times

Fahrzeiten zum Einsatzort, schnellstes zuerst, für alle verfügbaren eigenen Fahrzeuge und für jene, die bei
einem anderen eigenen Einsatz auf Anfahrt oder vor Ort sind. `meters` ist die Fahrstrecke. Fahrzeuge ohne
Straßenverbindung, jenseits von `limits.maxRoadKm` und solche in Status 6 fehlen.

```json
[ { "vehicleId": 11, "seconds": 160, "meters": 2400 } ]
```

### Notruf

Ein Einsatz kann als Anruf hereinkommen. Solange die Lage nicht bestätigt ist, enthält er `call`:

```json
{ "state": "RINGING", "answered": true, "opening": "Hallo? Hier am Gehweg qualmt was!",
  "answers": [ { "topics": [ "LOCATION" ], "said": "Wo sind Sie?", "text": "Ich bin hier: Hauptstraße 4, Bremen. Bitte beeilen Sie sich." } ],
  "options": [ { "key": "b1-muellbehaelter", "keyword": "Brennt Müllbehälter", "org": "fire" } ] }
```

| `state` | Bedeutung |
|---|---|
| `RINGING` | klingelt (`answered: false`) oder wird abgefragt. Solange es klingelt, sind `opening`, `answers` und `options` leer. `org` ist `"call"`, `keyword` „Notruf“, Anforderungen und Credits sind leer. Vor der Frage `LOCATION` fehlt die Adresse, und die Position ist auf 0,01° gerundet. `alarm`, `reports`, `share` und `travel-times`: 409 |
| `CLASSIFIED` | eingestuft. Stichwort, Anforderungen, Dauer und Credits gehören zur eigenen Einstufung, `options` ist leer. Ob sie stimmt, teilt der Server nicht mit |

Trifft das erste Fahrzeug ein, eskaliert der Einsatz oder greift das Team ein, entfällt `call`, und der Einsatz
zeigt die wahre Lage samt Personen. Bei richtiger Einstufung steigen die Credits um `limits.callBonus`, sonst nennt
`previousKeyword` das falsche Stichwort. Eskalationen beginnen erst mit der Einstufung.

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/missions/{id}/call/answer` | nimmt das Gespräch an. Vorher antworten die anderen Aufrufe mit 409. Antwort 204 |
| `POST /api/v1/missions/{id}/call/questions` | `{ "question": "WHAT" }`: `LOCATION`, `WHAT`, `COUNT`, `INJURIES`, `AGE`, `CONSCIOUSNESS`, `BREATHING`, `HISTORY`, `MEDICATION`, `CALLER` oder `CALLBACK`. Antwort 204, die Antwort des Anrufers kommt mit `mission.updated`. Wiederholungen ändern nichts |
| `POST /api/v1/missions/{id}/call/talk` | `{ "text": "Atmet er normal?" }`, 1 bis 200 Zeichen: eigene Worte. Es antwortet die KI oder ein fester Text. Antwort 204 nach höchstens rund 10 Sekunden. Schalter `callTalk` aus oder `calls.maxTurns` erreicht: 409 |
| `GET /api/v1/missions/{id}/call/voice/{line}` | Aufnahme des Anrufers als `audio/mpeg`: `0` die ersten Worte, `1` die Antwort auf die erste Frage und so weiter. 204, wenn echte Stimmen nicht eingerichtet sind, eine Grenze erreicht ist oder der Dienst nicht antwortet, dann spricht der Browser. 404, solange es klingelt, bei fremden Einsätzen und Zeilen, die es noch nicht gibt. `call.speaker` (`FEMALE`, `MALE`, `CHILD`) nennt nach dem Abheben, wer spricht |
| `POST /api/v1/missions/{id}/call/classification` | `{ "template": "b1-muellbehaelter" }`, ein `key` aus `options` (sonst 400). Ohne vorherige Frage `LOCATION`: 409 |
| `PUT /api/v1/missions/{id}/call/protocol` | `{ "fields": { "ADDRESS": "Hauptstraße 4" } }`: ersetzt das Einsatzprotokoll. Felder `ADDRESS`, `CALLBACK`, `WHAT`, `COUNT`, `AGE`, `CONDITION`, `HISTORY`, `MEDICATION`, `NOTES`, je höchstens 300 Zeichen, höchstens 60-mal je Minute. Antwort 204 |

Das darf nur der Besitzer (sonst 404), nach der Einstufung 409.

In `answers` nennt `topics` die Fragen, die der Text beantwortet (auch leer), `said` die eigenen Worte des Spielers; ohne `said` war es
eine der festen Fragen.

## Einsatzberichte

Beendete Einsätze, die dem Spieler gehören oder an denen seine Fahrzeuge beteiligt waren.

| Aufruf | Zweck |
|---|---|
| `GET /api/v1/mission-records?before=` | 30 Einsätze, zuletzt beendete zuerst: `id`, `org`, `keyword`, `address`, `success`, `createdAt`, `firstArrivalAt`, `finishedAt` und `credits` (eigener Verdienst samt Transporten). `before` ist das `finishedAt` des letzten Eintrags der vorigen Seite. Bei Einsätzen anderer zählen je Seite die 60 Tage vor der letzten eigenen Alarmierung |
| `GET /api/v1/mission-records/{id}` | `mission` wie in der Liste, `measured` (zählt für die Hilfsfrist, Großlagen nicht), `limitMinutes`, `startedAt`, `patients`, `prisoners`, `units` (`callsign`, `typeId`, `owner` bei fremden, `alarmedAt`, `departedAt`, `arrivedAt`, `releasedAt`, `transported`) und die letzten 30 `reports`, älteste zuerst. Läuft der Einsatz noch oder war der Spieler nicht dabei: 404 |

## Statistik und Abdeckung

### GET /api/v1/statistics/stations?days={1|7|30}

Alle eigenen Wachen mit Stellplätzen. `open`/`limit`: offene und höchstens zugleich mögliche Einsätze, `generated`: hier entstanden,
`driven`: Einsätze, an denen Fahrzeuge der Wache eintrafen, `credits`: Einnahmen vor der Verbundsabgabe.

```json
[ { "buildingId": 12, "open": 2, "limit": 4, "generated": 31, "expired": 1, "driven": 28, "credits": 14200 } ]
```

### GET /api/v1/statistics/stations/{id}?days={1|7|30}

`summary` wie oben, dazu `generated` und `driven` (Stichwort und Anzahl), `vehicles` (Funkrufname und Anzahl) als
`{ "name", "count" }` sowie `possible` mit `{ "keyword", "org" }`: was dort zurzeit entstehen kann. Fremde Wache: 404.

### GET /api/v1/statistics?days={1|7|30}

```json
{ "days": 7, "finished": 42, "expired": 3, "credits": 38200,
  "response": { "limitMinutes": 12, "inTime": 38, "late": 4, "missed": 2, "median": 260, "p95": 810 },
  "perDay": [ { "day": "2026-01-10", "inTime": 6, "late": 1 } ],
  "calls": { "classified": 11, "correct": 9 },
  "utilization": [ { "org": "fire", "vehicles": 5, "share": 0.31 } ],
  "ranking": [ { "rank": 1, "userId": 7, "name": "Florian_1", "missions": 42 } ],
  "own": { "rank": 1, "userId": 7, "name": "Florian_1", "missions": 42 } }
```

- `response`: Zeit vom Eingang bis zum ersten Fahrzeug vor Ort, in Echtzeit. `median` und `p95` in Sekunden, sie
  fehlen ohne Messwert. `missed`: Frist ohne Fahrzeug verstrichen. Großlagen und Testeinsätze zählen nicht.
- `perDay`: Tage nach deutscher Zeit, `late` einschließlich nicht erreichter Einsätze.
- `utilization`: Anteil der Zeit in Einsätzen je Organisation, 0 bis 1.
- `ranking`: die ersten 20 nach abgeschlossenen eigenen Einsätzen, höchstens eine Minute alt. `own` fehlt ohne
  abgeschlossenen Einsatz.

### GET /api/v1/statistics/activity?days={1|7|30}

```json
{ "now": { "finished": 42, "expired": 3, "credits": 38200 }, "before": { "finished": 30, "expired": 1, "credits": 25000 },
  "perDay": [ { "day": "2026-01-10", "missions": 6, "credits": 5400 } ], "hours": [ 0, 0, 1 ],
  "orgs": [ { "name": "fire", "count": 30 } ], "keywords": [ { "name": "Mülleimerbrand", "count": 9 } ],
  "vehicles": [ { "name": "Florian Berlin 1/44/1 (LF 20)", "count": 21 } ],
  "money": [ { "source": "mission", "income": 38200, "expense": 0 } ],
  "career": { "since": "2026-01-01T10:00:00Z", "totals": { "finished": 210, "expired": 9, "credits": 190000 },
    "bestDay": { "day": "2026-01-05", "missions": 40, "credits": 36000 }, "longestStreak": 9,
    "buildings": 6, "vehicles": 14, "personnel": 88 } }
```

- `before`: der gleich lange Zeitraum davor. `credits`: Einnahmen aus Einsätzen und Transporten.
- `hours`: 24 Werte, eingegangene Einsätze nach Stunde des Tages. Tage und Stunden nach deutscher Zeit.
- `orgs`, `keywords`, `vehicles`: abgeschlossene Einsätze, bei Fahrzeugen erreichte. Höchstens zehn Einträge bei den beiden letzten.
- `money`: alle Buchungen, `source` ist `mission`, `person` (Transporte), `reward`, `build`, `staff` oder `other`.
- Großlagen und Testeinsätze zählen bei den Einsätzen nicht. `bestDay` fehlt ohne abgeschlossenen Einsatz.

### Wer gerade spielt

`GET /api/v1/online`, höchstens 30 Abfragen je Minute. 404, wenn das Team die Liste abgeschaltet hat (`world.features.onlineList`).

```json
{ "count": 14, "hidden": 1,
  "list": [ { "userId": 7, "name": "Florian_1", "points": 5200, "staff": "MODERATOR", "alliance": "FWB", "comrade": true } ],
  "today": 25, "players": 31, "peak": { "online": 17, "at": "2026-01-09T19:20:00Z" },
  "hours": [ { "at": "2026-01-10T18:00:00Z", "online": 12 } ] }
```

- `list`: erst man selbst, dann der eigene Verbund (`comrade`), höchstens 500. `staff` und `alliance` (Kürzel) können fehlen.
- `hidden`: Spieler, die `showOnline` abgeschaltet haben. Sie zählen in `count` mit.
- `today`: verschiedene Spieler in den letzten 24 Stunden. `peak`: Höchstwert der letzten 30 Tage.
- `hours`: höchster Wert je Stunde, `online` fehlt ohne Messung.

### GET /api/v1/coverage?minutes={1–20}&org={fire}

Was die Fahrzeuge erreichen, die jetzt in Status 2 auf eigenen Wachen stehen. `org` ist optional.

```json
{ "zoom": 17, "cells": [ 69535, 42990, 0, 69536, 42990, 14 ] }
```

`cells` enthält je Zelle drei Zahlen: Spalte und Zeile im Web-Mercator-Raster der Stufe `zoom` und die Fahrzeit in
Sekunden. Bei sehr großen Gebieten sinkt `zoom`. Routing nicht erreichbar: 503.

## Transport (Sprechwunsch)

Ein Fahrzeug mit Status 5 wartet auf ein Ziel für seinen Patienten oder Gefangenen.

### GET /api/v1/vehicles/{id}/transport

Mögliche Ziele: eigene und Verbundsgebäude, bei freigegebenen Einsätzen auch die des Besitzers, mit Betten (Patient) bzw. Zellen (Gefangener), höchstens 15. Zuerst stehen
erreichbare mit freiem Platz, darunter passende Fachabteilungen vor unpassenden, dann nach Fahrzeit.

```json
{ "person": { }, "persons": [ { } ],
  "destinations": [ { "buildingId": 9, "name": "Krankenhaus 1", "suitable": true, "free": 7, "capacity": 8,
                      "seconds": 210, "meters": 3400, "credits": 345, "far": false, "owner": "OWN" } ],
  "noPad": 0,
  "escort": "Rettung Bremen 1/82-1" }
```

Hubschrauber mit Patienten sehen nur Häuser mit Landeplatz (`helipad` an `capacity` oder einer gebauten Erweiterung), `noPad` zählt die übrigen. Andere Ziele lehnt der Server mit 409 ab.
`escort` ist der Rufname des Notarztfahrzeugs, das bei schweren Verletzungen mitfährt, und fehlt sonst.
`persons` sind alle im Fahrzeug, bei Großraumfahrzeugen mehrere, `person` ist die erste davon, beide aufgebaut wie in
`persons` des Einsatzes. Wer am Ziel keinen Platz findet, bleibt an der Einsatzstelle. `credits` ist die Vergütung an diesem Ziel: bei passender
Fachabteilung mit deren Aufschlag, bei fehlender nur der Anteil `economy.wrongDepartmentFactor`. `owner` ist `OWN` (eigenes Gebäude), `ALLIANCE`
(Verbundsgebäude) oder `MISSION` (Gebäude des Einsatzbesitzers). Die Vergütung erhält, wem das Fahrzeug
gehört, abzüglich der [Verbundsabgabe](#verbundskasse). `far` heißt: für einen rot eingestuften Patienten zu weit weg, 10 % weniger. Ohne Straßenverbindung fehlen `seconds` und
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

Ein vorab angemeldetes Ziel oder die Einstellung `autoTransport` ersetzen den Sprechwunsch: Das Fahrzeug fährt von selbst los. Geht das
nicht, etwa weil kein Bett frei ist, kommt der Sprechwunsch doch.

### Patientenakte

`GET /api/v1/persons/{id}` liefert allen, die den Einsatz sehen:

```json
{ "person": { }, "findings": "Starke Schmerzen im rechten Unterbauch ...",
  "vitals": { "pulse": 104, "pressure": [118, 73], "oxygen": 97, "pain": 7 },
  "choices": [ { "key": "infusion", "name": "Infusion legen" } ], "right": [], "decidable": true,
  "destinations": [ ], "teleDoctor": 400, "mayHurry": false }
```

Vor der Sichtung fehlen `findings` und `vitals`, `choices` ist leer. `right` und `bestCourse` verraten die Lösung erst nach der Entscheidung.
`destinations` ist wie beim [Transport](#transport-sprechwunsch) aufgebaut und nur gefüllt, solange ein eigenes Fahrzeug die Person versorgt.
`teleDoctor` ist der Preis und fehlt, wenn der Telenotarzt hier nicht helfen kann.
`rendezvous` schlägt vor, dem Notarzt entgegenzufahren, und fehlt, wenn das keine Zeit spart: `{ "carrier": "…", "doctor": "…", "doctorIn": 720, "clinicId": 9, "clinic": "…",
"place": "…", "spot": { "lat": 52.5, "lon": 13.4 }, "meetIn": 410, "savedSeconds": 380 }`. `place`, `spot` und `meetIn` fehlen, wenn der Notarzt noch während der Versorgung eintrifft.

| Methode und Pfad | Wirkung (Antwort 204) |
|---|---|
| `POST /persons/{id}/measures` | `{ "measures": ["infusion", "pain"] }`, genau zwei aus `choices`, einmalig. Je passender 5 % mehr Vergütung und 10 % kürzere Restzeit, je unpassender umgekehrt |
| `POST /persons/{id}/course` | `{ "course": "GO" }` halbiert die Restzeit, `"STAY"` verlängert sie um 30 %. Einmalig, 10 % mehr oder weniger Vergütung |
| `PUT /persons/{id}/destination` | `{ "buildingId": 9 }` meldet alle Personen des Fahrzeugs dort an, ohne `buildingId` nimmt es die Anmeldung zurück. Ein Bett ist damit nicht reserviert |
| `POST /persons/{id}/urgent` | zieht eine wartende Person vor. Nur Besitzer des Einsatzes und wer ein Fahrzeug vor Ort hat, sonst 403 |
| `POST /persons/{id}/tele-doctor` | ersetzt gegen Credits den Notarzt. Nur bei Gelb und Grün, mit eigenem passendem Fahrzeug vor Ort und solange dort kein Notarzt ist |
| `POST /persons/{id}/rendezvous` | `{ "buildingId": 9 }`: Die Besatzung versorgt ohne Notarzt und trifft ihn auf dem Weg in diese Klinik. Geht es nicht (mehr): 409 |

Die ersten drei darf nur, wessen Fahrzeug die Person gerade versorgt (sonst 403), und nur währenddessen (sonst 409). Unbekannte Personen und
fremde Einsätze: 404.

`GET /api/v1/buildings/{id}/persons` nennt, wer in einem eigenen oder Verbundsgebäude liegt oder dorthin unterwegs ist:
`[ { "id": 8, "kind": "PATIENT", "name": "Anna Becker", "department": "Chirurgie", "condition": "Unterarmbruch", "severity": 3, "score": 10, "age": 8,
"arrived": true, "leavesAt": "2026-01-10T12:20:00Z" } ]`

### Lagemeldungen

Mit der Einstellung `situationReports` drückt nach der Ankunft ein Fahrzeug die 5, später oft noch einmal. Die
Funkmeldung hat dann `status: 5` und `request`, das Fahrzeug selbst bleibt in Status 4 und arbeitet weiter.

`POST /api/v1/radio/{id}/answer` hört sie an: Die Schilderung kommt als Funkmeldung mit Status 4 und steht in den
`reports` des Einsatzes. Antwort 204. Fremde oder unbekannte Meldung: 404, schon erledigt oder Fahrzeug abgefahren: 409.

Hat der Spieler eine Leitstelle, geht ein Teil der Meldungen an sie. Das Gespräch kommt dann in fünf Funkmeldungen nacheinander, `control: true`
kennzeichnet, was die Leitstelle sagt. Diese Meldungen brauchen keine Antwort.

### Einzelruf

Fehlen an einem Einsatz nachgeforderte Kräfte, ruft selten eine Besatzung an und fragt nach.

```json
{ "id": 9, "missionId": 21, "vehicleId": 11, "callsign": "Florian Bremen 1/44-1", "keyword": "Pkw in Vollbrand", "state": "ACTIVE",
  "opening": "...", "talk": [ ], "options": [ "..." ], "bonus": 0, "createdAt": "2026-01-10T12:05:00Z" }
```

`state`: `RINGING`, `ACTIVE`, `DONE` oder `MISSED`. `options` sind Vorschläge, nicht alle stimmen. `rating` (`RIGHT`, `VAGUE`, `WRONG`) und `bonus`
in Credits stehen erst am Ende. Neuer Stand: [`crew.call`](websocket.md).

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/crew-calls/{id}/answer` | annehmen |
| `POST /api/v1/crew-calls/{id}/say` | `{ "text": "Der RTW ist in vier Minuten bei euch." }`, höchstens 300 Zeichen, 20 je Minute |
| `DELETE /api/v1/crew-calls/{id}` | auflegen oder ablehnen, 204 |
| `GET /api/v1/crew-calls/{id}/voice/{line}` | Aufnahme der Besatzung, wie beim Notruf |

Die ersten beiden antworten mit dem neuen Stand. Fremder oder unbekannter Anruf: 404, schon beendet: 409.

## Verbünde

Unter `/api/v1/alliances` stehen alle Verbünde, unter `/api/v1/alliance` der eigene. Ohne Verbund antworten die
Aufrufe des eigenen Verbunds mit 409 (`GET /api/v1/alliance`: 404), ohne das nötige Recht mit 403.

Jeder Verbund hat eigene Ränge: `{ "id", "name", "color", "position", "kind", "rights" }`. `position` 0 steht ganz oben. `kind` ist `LEADER`
(Leitung, genau ein Mitglied, darf alles), `CUSTOM` oder `MEMBER` (Rang für neue Mitglieder, steht unten, darf auch Rechte haben).

`PROFILE` (Name, Aussehen, Texte und Aufnahme), `NOTICE` (Mitteilung), `MEMBERS` (Bewerbungen, Einladungen,
Entfernen), `RANKS` (Ränge vergeben), `FINANCE` (Abgabe, Gebäude ohne Lehrsäle), `SCHOOLS` (Schulen),
`MAJOR` (Großlagen), `EVENTS` ([Verbandsevents](#verbandsevents)), `CHAT` (fremde Nachrichten löschen).

### Suchen, gründen und beitreten

| Aufruf | Wirkung | Antwort |
|---|---|---|
| `GET /api/v1/alliances?q=` | höchstens 30 Verbünde, deren Name die Eingabe enthält oder deren Kürzel so beginnt; ohne `q` die größten | `{ id, name, tag, description, members, taxPercent, leader, color, motto, logo, banner, applications }` |
| `GET /api/v1/alliance-images/{id}` | Logo oder Banner, auch ohne Anmeldung | Bild |
| `GET /api/v1/alliances/{id}` | ein Verbund für seine Beitrittsseite `/?verbund={id}`; unbekannt: 404 | wie ein Eintrag der Suche |
| `POST /api/v1/alliances` | Verbund gründen: `{ "name", "tag", "description" }` | eigener Verbund |
| `POST /api/v1/alliances/{id}/application` | bewerben: `{ "text": "..." }` (höchstens 500 Zeichen, darf leer sein) | eigene Anfragen |
| `DELETE /api/v1/alliances/{id}/request` | Bewerbung zurückziehen oder Einladung ablehnen | eigene Anfragen |
| `POST /api/v1/alliances/{id}/join` | Einladung annehmen | eigener Verbund |

Eigene Anfragen: `{ allianceId, name, tag, kind, createdAt }`, `kind` ist `APPLICATION` oder `INVITATION`.

`name` hat 3 bis 40 Zeichen, `tag` 2 bis 6 Buchstaben oder Ziffern, `description` höchstens 1000, `rules`
höchstens 4000 Zeichen. Name, Kürzel, Beschreibung, Regeln, Mitteilung, Bewerbungstext und Gebäudenamen dürfen
keine Wörter aus dem Wortfilter enthalten (400). Name und Kürzel sind ohne Rücksicht auf Groß- und
Kleinschreibung eindeutig. Die Gründung kostet `alliance.foundingCost` (25.000) Credits; die Regel zum ersten
Fahrzeug gilt auch hier. Ein Spieler hat höchstens 5 offene Bewerbungen, ein Verbund höchstens
`alliance.maxMembers` (50) Mitglieder. Mit dem Beitritt verfallen alle anderen Bewerbungen und Einladungen.
Verstöße: 409.

### GET /api/v1/alliance

```json
{ "id": 2, "version": 8, "name": "Nordverbund", "tag": "NORD", "description": "...", "rules": "...",
  "color": "#e3121b", "motto": "...", "welcome": "...", "applications": true, "logo": "0b6f…", "banner": "91ac…",
  "notice": "...", "treasury": 12000, "taxPercent": 5, "createdAt": "2026-01-10T12:00:00Z",
  "ranks": [ { "id": 11, "name": "Leitung", "color": "#e3121b", "position": 0, "kind": "LEADER", "rights": ["PROFILE", "…"] } ],
  "rank": { "id": 11, "name": "Leitung", "…": "…" }, "rights": ["PROFILE", "NOTICE", "MEMBERS", "RANKS", "FINANCE", "SCHOOLS", "MAJOR", "CHAT"],
  "members": [ { "id": 7, "name": "Florian_1", "rank": { "id": 11, "…": "…" }, "joinedAt": "2026-01-10T12:00:00Z",
                 "lastSeen": "2026-01-10T12:05:00Z" } ],
  "requests": [ { "userId": 9, "name": "Anna", "kind": "APPLICATION", "message": "Hallo",
                  "createdAt": "2026-01-10T12:00:00Z" } ],
  "majorAvailableAt": "2026-01-10T16:00:00Z" }
```

`rank` und `rights` gelten für den abrufenden Spieler, `ranks` sind alle von oben nach unten. `logo` und `banner` sind Nummern von Bildern und fehlen,
wenn es keines gibt. `welcome` geht neuen Mitgliedern ins Postfach. Ohne `applications` nimmt der Verbund keine Bewerbungen an, nur Einladungen (409). `requests` ist ohne das Recht `MEMBERS` leer.
`majorAvailableAt` fehlt, wenn keine Wartezeit läuft.

### Verwalten

| Aufruf | Recht | Wirkung |
|---|---|---|
| `GET /api/v1/alliance/map` | keines | Karte: `{ "buildings", "vehicles" }` wie `allianceBuildings` und `allianceVehicles` im Snapshot |
| `PUT /api/v1/alliance/profile` | `PROFILE` | `{ "name", "tag", "description", "rules", "color", "motto", "welcome", "applications" }`; die letzten vier dürfen fehlen und bleiben dann. `motto` höchstens 80, `welcome` höchstens 1000 Zeichen |
| `POST /api/v1/alliance/images/{kind}` | `PROFILE` | Bild ersetzen, `kind` ist `LOGO` oder `BANNER`; PNG oder JPEG bis 4 MB als Inhalt, 10 je Stunde. Das Team bekommt einen Hinweis |
| `DELETE /api/v1/alliance/images/{kind}` | `PROFILE` | Bild entfernen |
| `PUT /api/v1/alliance/ranks` | nur Leitung | `{ "ranks": [ { "id", "name", "color", "rights" } ], "known": [ 11 ] }` von oben nach unten, höchstens 20. Ohne `id` entsteht ein Rang, fehlende werden gestrichen, ihre Mitglieder bekommen den Rang für neue Mitglieder. `known` sind die Nummern, von denen der Entwurf ausging; hat sich der Bestand geändert: 409 |
| `GET /api/v1/alliance/overview` | keines | Zahlen für die Startseite, siehe unten; 30 je Minute |
| `PUT /api/v1/alliance/notice` | `NOTICE` | `{ "text": "..." }`, höchstens 500 Zeichen |
| `POST /api/v1/alliance/invitations` | `MEMBERS` | einladen: `{ "name": "Spielername" }` |
| `POST /api/v1/alliance/requests/{userId}/accept` | `MEMBERS` | Bewerbung annehmen |
| `DELETE /api/v1/alliance/requests/{userId}` | `MEMBERS` | Bewerbung ablehnen oder Einladung zurückziehen |
| `PUT /api/v1/alliance/members/{userId}/rank` | `RANKS` | `{ "rankId": 14 }` |
| `DELETE /api/v1/alliance/members/{userId}` | `MEMBERS`, für die eigene Nummer keines | entfernen bzw. austreten (204) |
| `DELETE /api/v1/alliance` | nur Leitung | Verbund auflösen (204) |

Die übrigen Aufrufe antworten mit dem eigenen Verbund. Ränge vergeben und Mitglieder entfernen geht nur unterhalb
des eigenen Rangs (403). Den eigenen Rang kann niemand ändern (400). Vergibt die Leitung ihren eigenen Rang, wechselt das
Amt und sie bekommt den zweithöchsten Rang. Die Leitung kann erst nach der Übergabe austreten (409). Beim Auflösen gehen
Kasse, Gebäude und Chat verloren; solange Transporte zu Verbundsgebäuden unterwegs sind, geht es nicht (409).

### GET /api/v1/alliance/overview

```json
{ "place": 2, "alliances": 14, "points": 59315, "missions": 120, "majors": 3, "stations": 15, "vehicles": 28, "online": [ 7 ],
  "days": [ { "day": "2026-01-10", "missions": 4, "income": 1200 } ],
  "contributors": [ { "userId": 7, "name": "Florian_1", "paid": 5000, "missions": 12 } ],
  "news": [ { "kind": "BOOKING", "at": "2026-01-10T12:00:00Z", "name": "Florian_1", "text": "Spende", "amount": 1000 } ] }
```

`place` zählt nach der Summe der Rangpunkte aller Mitglieder. `days` sind die letzten 14 Tage, `contributors` höchstens fünf aus den letzten 30 Tagen,
`news` höchstens zehn: `JOINED`, `MAJOR` (geschaffte Großlage) oder `BOOKING`.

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
und Tag (deutsche Zeit) eine Zeile, deren Betrag wächst. Mit jeder Einnahme bekommt sie eine neue `id` und die aktuelle Zeit, `taxDay` nennt den Tag. `member` fehlt, wenn es das Konto nicht mehr gibt.

### Verbundsgebäude

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/alliance/buildings` | `{ "type", "name", "lat", "lon" }`; Antwort: Gebäude |
| `POST /api/v1/alliance/buildings/{id}/extensions` | `{ "key" }`; Antwort: Gebäude |
| `/name`, `/level`, `/constructions/{construction}/skip`, `/demolition`, `/relocation`, `/position`, `DELETE` | wie bei [eigenen Gebäuden](#ausbaustufen-überspringen-und-abriss), es zahlt die Kasse |

Baubar sind Typen mit `owner` `ALLIANCE` oder `BOTH`: `krankenhaus`, `feuerwehrschule`, `rettungsschule`,
`polizeischule` und `zentralgewahrsam` (85.000 Credits, 12 Zellen, Erweiterungen `gewahrsamstrakt` und
`gewahrsamstrakt-2` mit je 10 Zellen). Es zahlt die Verbundskasse. Schulen verlangen `SCHOOLS`, die übrigen
`FINANCE`. Faktor und Event-Rabatt auf Gebäude gelten auch hier; bei abgeschalteter Funktion 403. Die
Bauplatzregeln sind dieselben wie für eigene Gebäude. Nutzen können die Gebäude alle Mitglieder.

## Werbung auf Discord

| Aufruf | Wirkung |
|---|---|
| `GET /api/v1/alliance/ads` | `available` (gerade buchbar), `pricePerDay`, `perDay`, `maxDays`, `ads` (die letzten zehn des Verbunds) |
| `POST /api/v1/alliance/ads` | `{ "text", "days": 2, "price": 20000 }`: buchen (Recht `FINANCE`), Antwort wie `GET` |
| `DELETE /api/v1/alliance/ads/{id}` | ohne Erstattung beenden (Recht `FINANCE`), Antwort wie `GET` |

`text` hat 20 bis 1000 Zeichen ohne Links und Erwähnungen, sonst 400. `price` ist der angezeigte Preis, stimmt er nicht mehr: 409. Ebenso 409,
wenn schon eine Werbung läuft, die Kasse nicht reicht oder der Bot nicht bereit ist. `state` einer Werbung: `RUNNING`, `DONE` oder `STOPPED`.

## Ausgaben der Verbundskasse

Projekte, Booster, Zuschüsse, Startpaket und Wochenziele. Lesen dürfen alle Mitglieder, ausgeben nur mit dem Recht `FINANCE` (sonst 403).
Jeder Aufruf antwortet mit dem ganzen Stand: `projects`, `boosters`, `grants`, `grantPercent`, `grantDays`, `grantMinDays`, `grantPerWeek`, `starter`, `starterMax`,
`startersPerDay`, `goals`, `goalDays`, `goalMinimum`, `goalMaxPool`. Ändert ihn jemand anderes, meldet
[`list.changed`](websocket.md) mit `funds` das allen Mitgliedern.

| Aufruf | Wirkung |
|---|---|
| `GET /api/v1/alliance/funds` | Stand |
| `POST /api/v1/alliance/funds/projects/{kind}` | `{ "stage": 1, "amount": 50000 }`: auf die nächste Stufe einzahlen. `kind`: `TRAINING`, `BUILD`, `STAFF` oder `WORK`. Abgebucht wird höchstens, was bis zur Stufe fehlt. Ist `stage` nicht mehr die nächste: 409 |
| `POST /api/v1/alliance/funds/boosters` | `{ "kind": "WORK", "hours": 2, "price": 48000 }`: Verbandsbooster sofort starten. `CREDITS` gibt es hier nicht (400), ein veralteter Preis ergibt 409 |
| `POST /api/v1/alliance/funds/grants` | `{ "vehicleType": "lf-20", "amount": 5000, "reason" }`: Zuschuss beantragen, für jedes Mitglied höchstens ein laufender Antrag |
| `PUT /api/v1/alliance/funds/grants/{id}` | `{ "approve": true }`: zusagen oder ablehnen. Den eigenen Antrag entscheidet nur die Leitung selbst (sonst 403) |
| `DELETE /api/v1/alliance/funds/grants/{id}` | eigenen Antrag zurückziehen oder auf die Zusage verzichten |
| `PUT /api/v1/alliance/funds/starter` | `{ "credits": 10000 }`: Startpaket für neue Mitglieder, 0 schaltet es ab |
| `POST /api/v1/alliance/funds/goals` | `{ "kind": "HELP", "minimum": 25, "pool": 50000, "places": 3 }`: Wochenziel starten. `kind`: `MISSIONS`, `HELP` oder `TASKS`, `places`: 1, 3, 5 oder 10 |
| `DELETE /api/v1/alliance/funds/goals/{id}` | Wochenziel abbrechen, die Prämie geht zurück |

Ein zugesagter Zuschuss (`APPROVED`) verlässt die Kasse sofort und wird beim nächsten Kauf dieses Fahrzeugtyps vor dem Preis gutgeschrieben. Nach
`validUntil`, beim Verzicht und beim Verlassen des Verbunds geht er zurück. `standings[].place` ist 0, solange der Mindestwert fehlt.
Die dauerhafte Wirkung der Projekte steht für jeden Spieler in `world.rewards.projects`, zum Beispiel `{ "WORK": 1.02 }`. Sie wirkt
zusätzlich zu Boostern. Abgeschaltet (`feature.allianceFunds`) antworten alle Änderungen mit 409.

## Gemeinsame Einsätze

### POST /api/v1/missions/{id}/share

Gibt einen eigenen offenen Einsatz für den Verbund frei (204, auch wenn er schon freigegeben ist). Ohne Verbund, bei
beendetem Einsatz oder weniger als eine Minute nach dem Zurücknehmen: 409; fremder Einsatz oder Großlage: 404.

### DELETE /api/v1/missions/{id}/share

Stellt den Einsatz wieder privat (204, auch wenn er nicht freigegeben ist). Fahrzeuge anderer rücken ein, die übrigen
Mitglieder bekommen `mission.withdrawn`. Beendeter Einsatz: 409; fremder Einsatz oder Großlage: 404.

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

Manche Vorlagen haben ein festes Gebiet, `"site": { "name": "Chemiepark Marl", "lat": 51.688, "lon": 7.093, "km": 2 }`. Dann zählt die
gesendete Stelle nicht, der Einsatz liegt immer in diesem Umkreis. Findet sich dort nichts Befahrbares: 409.

Die Stelle muss in Deutschland und höchstens 300 m von einer befahrbaren Straße liegen; der Einsatz liegt auf der
Straße. Unbekannte Vorlage oder ungeeignete Stelle: 400. Weniger als `alliance.majorMinMembers` (2) Mitglieder,
schon `alliance.maxMajors` (1) offene Großlagen oder seit dem Start der letzten weniger als
`alliance.majorCooldownMinutes` (240) Minuten: 409. Eine Großlage ohne Fahrzeuge und laufende Abarbeitung läuft
nach `alliance.majorExpireHours` (24) Stunden ab. Die Vergütung wird ganz nach zählenden Fahrzeugen geteilt;
Rundungsreste gehen an den Beteiligten mit der kleinsten ID. Bei abgeschalteten Großlagen: 403.

### Verbandsevents

In einem Umkreis entsteht alle `alliance.eventIntervalSeconds` (60) ein Einsatz für den ganzen Verbund, passend zu dessen Fahrzeugen. Die
Einsätze verhalten sich wie Großlagen, haben `special: "ALLIANCE_EVENT"` und bringen `alliance.eventBonusPercent` (25) mehr. Das laufende
Event steht als `event` in `alliance`, Beginn und Ende melden sich über `alliance.updated`.

| Aufruf | Wirkung |
|---|---|
| `GET /api/v1/alliance/events` | `{ "running", "past", "availableAt" }`. `running` und die letzten zehn in `past` sind `{ "event", "counts" }`, `counts` ist `{ "missions", "open", "done", "credits" }` |
| `POST /api/v1/alliance/events` | `{ "name": "Sturmnacht", "lat": 53.08, "lon": 8.80, "radius": 10000, "minutes": 60, "price": 30000 }` (Recht `EVENTS`), `radius` in Metern. Antwort wie oben |
| `DELETE /api/v1/alliance/events/running` | beendet das laufende (Recht `EVENTS`), Antwort wie oben |

`price` ist der angezeigte Preis (`minutes` × `alliance.eventCostPerMinute`, 500), er geht von der Verbundskasse ab. Weicht er ab, reicht die Kasse
nicht, läuft schon eines, fehlen Mitglieder (`alliance.eventMinMembers`, 2) oder ist seit dem letzten Ende weniger als
`alliance.eventCooldownHours` (12) vergangen: 409. Weniger als 10 oder mehr als `alliance.eventMaxMinutes` (120) Minuten, ein Umkreis unter 1 km
oder über `alliance.eventMaxRadiusKm` (50) oder eine ungeeignete Stelle: 400. Höchstens `alliance.eventMaxOpen` (60) Einsätze sind gleichzeitig
offen. Was `alliance.eventLeftoverMinutes` (60) nach dem Ende niemand bearbeitet, verschwindet.

## Chat

Der Verbundschat. Neue Nachrichten kommen über den [WebSocket](websocket.md).

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/chat` | `{ "text": "...", "recipientId": 9 }`; mit `recipientId` wird geflüstert (204) |
| `DELETE /api/v1/chat/{id}` | Nachricht löschen (204) |
| `POST /api/v1/chat/{id}/report` | Nachricht melden (204); hat das Team sie nach der eigenen Meldung schon geprüft: 409 |

```json
{ "id": 77, "allianceId": 2, "userId": 7, "author": "Florian_1", "recipientId": 9, "recipient": "Anna",
  "missionId": 21, "text": "...", "createdAt": "2026-01-10T12:00:00Z", "deleted": false }
```

`text` darf nicht leer sein, höchstens 500 Zeichen, ohne Steuerzeichen. Gefilterte Wörter werden durch Sterne
ersetzt. Die dritte gleiche Nachricht innerhalb von 60 Sekunden: 429. Abgeschalteter Chat: 403. Flüstern an
sich selbst oder an Nicht- Mitglieder: 404. `missionId` verweist bei Rückmeldungen auf den Einsatz. Eigene
Nachrichten darf jeder löschen, fremde öffentliche nur mit dem Recht `CHAT` (403); Geflüstertes anderer sieht
und löscht die Moderation nicht. Nicht sichtbare oder gelöschte Nachrichten: 404. Nachrichten werden nach 30
Tagen entfernt. Gemeldete bleiben, bis das Team die Meldung [bearbeitet](#moderation) hat, und danach noch 30
Tage, auch nach dem Auflösen des Verbunds.

## Behandlungsplatz

`POST /api/v1/vehicles/{id}/treatment-post` baut an der Einsatzstelle einen Behandlungsplatz auf, `DELETE` baut ihn ab, beide antworten mit 204. Das Fahrzeug braucht `treatmentPlaces` (sonst 400) und Status 4 (sonst 409). Außer
bei Großlagen verlangt der Einsatz `limits.treatmentMinPatients` Patienten (sonst 409). Das Fahrzeug trägt `postAt`, ab dann steht der Platz. `GET …/transport` nennt unter `posts` die Plätze der Einsatzstelle: `vehicleId`,
`callsign`, `free`, `places`, `credits`, `own`. `POST …/transport` mit `{ "postId": 12 }` statt `buildingId` übergibt dort, das Fahrzeug bleibt mit Status 4 am Einsatz. Personen auf dem Platz haben `postId` und den Zustand
`ADMITTED`.

## Bereitstellungsräume

`stagingAreas` im Snapshot nennt die eigenen Räume und alle globalen, die offen sind oder für die schon eine Lage geplant ist (Fahrzeuge erst ab `opensAt`): `id`, `userId` (fehlt bei globalen), `name`, `address`, `lat`, `lon`,
`opensAt`, `startsAt` (Beginn der nächsten geplanten globalen Lage), `calls` (geplante Lagen, für die schon zum Sammeln aufgerufen ist, je `id` und `startsAt`), `missionIds` (laufende globale Lagen, für die er da ist), `keep` (bleibt auch ohne Lage), `coversId` (diese leere Wache besetzt er, er löst sich von selbst auf). Fahrzeuge nennen ihren Raum als `stagingId`. Änderungen kommen als `staging.updated` und `staging.removed`, der Aufruf zum Sammeln als `staging.announced`.

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/staging` | `{ "name": "Raum Süd", "position": { "lat": 48.13, "lon": 11.57 } }`: neuer Raum an der nächsten Straße. 400 ohne Straße in Deutschland, 409 bei mehr als `limits.stagingAreas` |
| `PATCH /api/v1/staging/{id}` | `{ "name" }`: umbenennen |
| `DELETE /api/v1/staging/{id}` | auflösen, alle Fahrzeuge fahren zu ihren Wachen, aus Einsätzen erst danach |
| `POST /api/v1/staging/{id}/send` | `{ "vehicleIds": [12], "emergency": true }`, höchstens 100: freie eigene Fahrzeuge hinschicken, ohne Entfernungsgrenze, mit `emergency` mit Blaulicht. Antwort `{ "sent", "unmanned", "rejected" }`; `unmanned` = es kamen zu wenige Freiwillige |
| `GET /api/v1/staging/{id}/vehicles` | alle Fahrzeuge des Raums, im globalen auch die der anderen Spieler: `id`, `userId`, `owner`, `typeId`, `callsign`, `status`, `missionId` und `keyword` (nur globale Lagen), `arriveAt` |
| `GET /api/v1/staging/gaps` | leere eigene Wachen mit Vorschlag: `buildingId`, `station`, `since`, `vehicleId`, `callsign`, `type`, `fromId`, `from`, `seconds` (ungefähre Fahrzeit). Leer, wenn `feature.stationCover` aus ist |
| `POST /api/v1/staging/covers` | `{ "buildingId": 3, "vehicleId": 12 }`: eigenes Fahrzeug mit Blaulicht zu einer leeren eigenen Wache. Antwort ist der Raum mit `coversId`. 409, wenn sie schon besetzt ist oder dort wieder ein eigenes Fahrzeug steht |
| `POST /api/v1/staging/{id}/recall` | `{ "vehicleIds": [12] }`: zurück zu den Wachen, aus einem Einsatz erst danach |

Globale Räume legt das Team mit dem [Auftrag](#live-leitstand) oder hier an, umbenennen und auflösen können Spieler sie nicht (404). Lesen braucht `LIVE_VIEW`, ändern `LIVE_STAGING`, Änderungen stehen im Protokoll.

| Aufruf | Wirkung |
|---|---|
| `GET /api/v1/admin/staging` | alle globalen Räume: `area`, `planned` (geplante Lagen), `vehicles` wie oben |
| `POST /api/v1/admin/staging` | `{ "name", "position", "missionId" }`: neuer, sofort offener Raum. Mit `missionId` gehört er zu dieser laufenden globalen Lage (sonst 409), ohne sie bleibt er, bis das Team ihn auflöst |
| `PUT /api/v1/admin/staging/{id}` | `{ "name", "keep" }`; ohne `keep` und ohne Lage schließt er |
| `DELETE /api/v1/admin/staging/{id}` | auflösen, auch wenn Lagen dazugehören |
| `PUT /api/v1/admin/missions/{id}/staging` | `{ "stagingId" }`: Raum der laufenden globalen Lage wählen, `null` = keiner. 409, wenn sie nicht mehr läuft |

## Events

Events stehen in `world.events`, Änderungen am eigenen Fortschritt kommen als
[`events.updated`](websocket.md).

```json
{ "event": { "id": 3, "name": "Winterwochen", "description": "...", "theme": "WINTER",
             "startAt": "2026-12-23T08:00:00Z", "endAt": "2027-01-06T22:00:00Z", "creditsPercent": 25,
             "discountPercent": 10, "ratePercent": 20, "templates": ["sai-winter-glatteis"],
             "templateFactor": 5, "goal": 30, "rewardCredits": 20000 },
  "running": true, "missions": 4, "claimed": false }
```

`theme`: `NONE`, `WINTER`, `NEW_YEAR`, `CARNIVAL`, `EASTER`, `SUMMER`, `AUTUMN`, `HALLOWEEN`, `STORM`.
`area` (Punkte `{ "lat", "lon" }`) fehlt ohne Gebiet. `goal: 0` = keine Belohnung. `missions` zählt die eigenen
erfolgreich abgeschlossenen Einsätze mit Vergütung während des Events.

- Zuschläge (`creditsPercent`) und Einsatzraten (`ratePercent`) gleichzeitiger Events zählen zusammen, beim
  Rabatt gilt der höchste, je Vorlage der höchste `templateFactor`.
- Der Zuschlag wird beim Entstehen des Einsatzes eingerechnet, bei Transporten beim Buchen.
- Mit `area` gelten Einsatzrate und Vorlagen nur bei Wachen darin, Zuschlag, Rabatt und Belohnung überall.
- Vorlagen mit Saison (`season`) entstehen nur, solange ein Event sie nennt oder der gleichnamige Feiertag läuft.

### POST /api/v1/events/{id}/claim

Holt die Belohnung ab, ohne Anfragekörper. Antwort: alle eigenen Events wie in `world.events`. Möglich bis
7 Tage nach dem Ende. Unbekannt oder vorbei: 404; Ziel nicht erreicht oder schon abgeholt: 409.

## Missionen

Ziele für Tag, Woche und Monat (Zeitzone Berlin), im Code `quests`, weil `missions` die Einsätze sind. Änderungen meldet
[`quests.changed`](websocket.md).

### GET /api/v1/quests

```json
{ "enabled": true,
  "rounds": [ { "period": "DAY", "endsAt": "2026-12-26T23:00:00Z",
                "quests": [ { "id": 7, "progress": 2, "claimed": false,
                              "quest": { "metric": "MISSIONS", "org": "fire", "target": 3, "credits": 3000, "boosters": [] } } ],
                "bonus": { "credits": 5000, "random": false, "boosters": [] }, "bonusPaid": false } ] }
```

- `period`: `HOLIDAY` (nur an Feiertagen, dann zuerst und mit `holiday`), `DAY`, `WEEK`, `MONTH`. Die Auswahl entsteht beim ersten Ansehen oder ersten Fortschritt. Geschaffte, nicht abgeholte
  schreibt der Server beim Wechsel gut. Wer erst spät im Zeitraum dazukommt, bekommt kleinere Ziele und entsprechend weniger Credits.
- `metric`: `MISSIONS`, `ARRIVALS` (beide wahlweise mit `org`), `EARNED`, `BIG`, `PERSONS`, `CALLS`, `HELPED`, `SHARED`, `MAJORS`,
  `DAYS`, `RECRUITED`, `TRAINED`, `VEHICLES`, `BUILT`, `DAILIES`, `WEEKLIES`, `CATCH` (nur an Feiertagen). `title` nur bei eigenem Text des Teams.
  `ARRIVALS` zählt beim Abschluss des Einsatzes jedes Fahrzeug einmal, das dort ankam.
- Abgeschaltet, in der Übungsstadt oder in einer temporären Sitzung: `enabled` ist `false`, `rounds` leer.

### POST /api/v1/quests/catch

Eine Figur des Feiertags wurde angeklickt. Zählt für alle offenen Ziele `CATCH` und antwortet wie `GET /api/v1/quests`. Kommt der Klick schneller, als Figuren
erscheinen, zählt er nicht. Ohne Feiertag mit Figuren: 409.

### POST /api/v1/quests/{id}/claim, POST /api/v1/quests/claim

Holt eine oder alle geschafften ab. Antwort: `{ "credits": 3000, "boosters": [], "quests": { ... } }`, samt Bonus, wenn es die letzte
war. Nichts bereit, noch nicht geschafft oder schon abgeholt: 409.

## Belohnungen und Booster

Stehen in `world.rewards`, Änderungen kommen als [`rewards.updated`](websocket.md).

```json
{ "daily": { "enabled": true, "streak": 3, "day": 4, "claimed": false, "nextAt": "2026-12-26T23:00:00Z",
             "credits": [2000, 3000, 4000, 5000, 6000, 7000, 8000] },
  "specials": [ { "reward": { "id": 1, "title": "Silvester 2027", "text": "...", "startAt": "2026-12-31T23:00:00Z",
                              "endAt": "2027-01-01T11:00:00Z", "credits": 100000,
                              "boosters": [ { "kind": "CREDITS", "scope": "PLAYER", "factor": 2.0, "minutes": 120 } ] },
                  "claimed": false } ],
  "boostersEnabled": true,
  "boosters": [ { "id": 7, "userId": 12, "owner": "Florian", "kind": "SPEED", "scope": "ALLIANCE", "factor": 2.0, "minutes": 60,
                  "source": "Tägliche Belohnung, Tag 7", "createdAt": "2026-12-25T10:00:00Z" } ],
  "active": [ ] }
```

- `daily`: Tage wechseln um Mitternacht deutscher Zeit. `day` (1 bis 7) ist der heute abgeholte oder der nächste Tag, `streak` die Zahl
  der Tage in Folge, 0 nach einer Lücke.
- `specials`: laufende und in den nächsten 14 Tagen beginnende besondere Belohnungen.
- `boosters`: Bestand, höchstens 200. `active`: laufende und eingereihte mit `startsAt`, `endsAt` und bei Verbandsboostern `allianceId`.
- `kind`: `SPEED` (Fahrten, die währenddessen beginnen oder schon laufen: `route` und `arriveAt` ändern sich dann unterwegs), `WORK` (Abarbeitung von Einsätzen, auch laufender, ohne globale Lagen), `CREDITS`
  (Einsätze, Transporte, Versorgung), `BUILD` und `TRAINING` (Bauarbeiten und Lehrgänge, die währenddessen beginnen).
- `scope`: `PLAYER` wirkt nur für den Besitzer, `ALLIANCE` für alle Mitglieder des Verbunds, in dem er eingesetzt wurde. Es zählt immer der
  stärkste, die Faktoren vervielfachen sich nicht. Für Gebäude des Verbunds zählen nur Verbandsbooster.

| Aufruf | Wirkung |
|---|---|
| `POST /api/v1/rewards/daily/claim` | tägliche Belohnung abholen. Schon abgeholt oder abgeschaltet: 409 |
| `POST /api/v1/rewards/specials/{id}/claim` | besondere Belohnung abholen. Außerhalb des Zeitraums oder schon abgeholt: 409, unbekannt: 404 |
| `POST /api/v1/boosters/{id}/use` | Booster einsetzen, Antwort: `world.rewards`. Läuft schon ein gleicher, beginnt er danach. Schon eingesetzt, ohne Verbund, abgeschaltet oder überflüssig, weil ein gleicher des Verbunds läuft: 409; fremd oder unbekannt: 404 |

Alle ohne Anfragekörper. Abholen antwortet mit `{ "credits", "boosters", "rewards" }`: was es gab und der neue Stand.

## Neuigkeiten

### GET /api/v1/news

Die neuesten 30 veröffentlichten Artikel: `[{ "id", "title", "text", "author", "publishedAt", "updatedAt" }]`.

## Bewerbungen für das Team

| Aufruf | Wirkung |
|---|---|
| `GET /api/v1/team-applications` | `{ "open", "intro", "minAge", "posts", "questions", "blocked", "own", "keepDays" }`. `posts` enthält nur gesuchte Posten, `blocked` den Grund, warum es gerade nicht geht. `own` sind die eigenen Bewerbungen mit `state` und `reply` |
| `POST /api/v1/team-applications` | `{ "post", "answers": { "<Schlüssel der Frage>": "..." }, "oldEnough" }`, je Antwort höchstens 2000 Zeichen. Fehlende Angaben: 400. Schon eine offen, noch in der Wartezeit, abgeschaltet oder schon im Team: 409 |
| `DELETE /api/v1/team-applications/{id}` | offene eigene Bewerbung zurückziehen und löschen, sonst 409 |

Die Funktion `teamApplications` in `world.features` sagt, ob der Spieler den Punkt sieht. Der Link `/?bewerben` öffnet das Formular direkt.

## Tickets

Anfragen an das Team. Interne Notizen bekommt der Spieler nicht zu sehen, die Namen der Teammitglieder nur im Ticketkanal auf Discord.

| Aufruf | Wirkung |
|---|---|
| `GET /api/v1/tickets` | die 50 zuletzt geänderten Tickets, eigene und solche, zu denen der Spieler hinzugefügt wurde |
| `GET /api/v1/tickets/{id}` | `{ "ticket", "messages", "players", "ai" }`, `ai` sagt, ob die KI auf die nächste Nachricht antwortet; eine neue Antwort gilt damit als gelesen |
| `POST /api/v1/tickets` | `{ "category": "BUG", "subject": "...", "text": "...", "images": [ ], "tech": { } }`, Antwort wie oben. `tech`: freiwillige Angaben zum Gerät |
| `POST /api/v1/tickets/{id}/messages` | `{ "text": "...", "images": [ ], "tech": { } }`, Text oder Bild genügt; `tech` wie beim Anlegen, zählt nur vom Ersteller und ersetzt die bisherigen Angaben am Ticket; öffnet ein erledigtes oder wartendes Ticket wieder. Solange niemand vom Team übernommen hat, antwortet die KI als Nachricht mit `kind` `AI` |
| `POST /api/v1/tickets/images` | Bild als PNG oder JPEG im Rumpf, Antwort `{ "id", "width", "height" }`. Die Nummer kommt in `images` der nächsten Nachricht, ohne Nachricht verfällt das Bild |
| `GET /api/v1/tickets/images/{id}` | das Bild, nur für Beteiligte, sonst 404 |
| `POST /api/v1/tickets/{id}/close`, `POST /api/v1/tickets/{id}/reopen` | schließen und wieder öffnen, nur wer das Ticket eröffnet hat (403) |
| `POST /api/v1/tickets/{id}/rating` | `{ "stars": 1 bis 5, "text": "..." }` für erledigte Tickets, sonst 409. Abgeschaltet (`ticketRating`): 403 |
| `POST /api/v1/tickets/{id}/players` | `{ "name": "..." }`: Spieler hinzufügen, nur wer das Ticket eröffnet hat, höchstens zehn. Antwort wie oben |
| `DELETE /api/v1/tickets/{id}/players/{userId}` | Spieler entfernen oder sich selbst herausnehmen, 204 |
| `GET /api/v1/discord` | `available` (Verknüpfen möglich), `login` (auch mit einem Klick über Discord), `required` (ohne Verknüpfung antwortet das Spiel mit 403 und `"discordRequired": true`), `invite` (Link oder leer), `reward` (Credits, die das Verknüpfen diesem Konto noch bringt), `alliance` (Link in den Bereich des eigenen Verbunds auf Discord oder leer), `name` des verknüpften Discord-Kontos, `restore` (`ALLOWED`: der Bot darf ihn auf einen neuen Server holen, `ASK`: noch nicht, `OFF`: abgeschaltet) |
| `POST /api/v1/discord/login` | `{ "url" }`: Seite von Discord, auf der der Spieler zustimmt. Nicht eingerichtet: 409 |
| `GET /api/v1/discord/callback` | Hierher schickt Discord den Browser zurück (`code`, `state`). Leitet immer nach `/?discord=` mit `belohnt` (verknüpft, mit Credits), `verknuepft`, `erlaubt` (war schon verknüpft, hat dem Zurückholen zugestimmt), `abgebrochen`, `abgemeldet`, `server` (nicht auf dem Discord-Server) oder `fehler`. Bei Wartung oder gesperrter Adresse nach `/` |
| `POST /api/v1/discord/code` | `{ "code", "expiresAt" }`: Code zum Verknüpfen, 30 Minuten gültig. Gilt noch einer, kommt derselbe und seine Zeit beginnt von vorn. Mit `{ "fresh": true }` gibt es einen neuen, der vorige verfällt |
| `DELETE /api/v1/discord` | Verknüpfung lösen, Antwort wie `GET` |

```json
{ "ticket": { "id": 8, "userId": 7, "player": "Florian_1", "subject": "...", "category": "BUG",
              "state": "OPEN", "unread": false, "createdAt": "...", "updatedAt": "..." },
  "messages": [ { "id": 20, "kind": "PLAYER", "author": "Florian_1", "text": "...", "createdAt": "..." } ] }
```

`category`: `QUESTION`, `BUG`, `ACCOUNT`, `PLAYER`, `IDEA`. `state`: `OPEN`, `IN_PROGRESS`, `WAITING` (auf den Spieler), `DONE`. Eine Nachricht mit Bildern trägt sie als `images`, `closes` nennt,
wann sich ein wartendes Ticket schließt, `rating` und `ratingText` die Bewertung. Dringlichkeit, Etiketten und Verlauf bekommt nur das Team. `kind`:
`PLAYER`, `STAFF` (Autor „Team“). `subject` höchstens 100, `text` höchstens 4000 Zeichen. So viele nicht
erledigte Tickets, wie `tickets.maxOpen` erlaubt, auch beim Wiederöffnen (409). Bei abgeschalteten Tickets sind nur neue gesperrt (403). Fremde Tickets: 404.

## Spieler melden

### POST /api/v1/players/{id}/report

`{ "reason": "..." }`, höchstens 500 Zeichen, Antwort 204. Eine weitere Meldung zum selben Spieler wird
verworfen, solange die erste offen ist. Sich selbst: 400, unbekannt: 404.

## Video-Fenster

`world.video` ist die Nummer des Videos, das Spieler über die Karte legen können, sonst fehlt es. `GET /api/v1/videos/{id}` liefert es, auch in Abschnitten (`Range`), dauerhaft im Cache.
Schalter `videoWindow`.

Eigene Videos liegen unter `/api/v1/my-videos`, Schalter `playerVideos` und `youtubeVideos`, Grenzen in `limits` (`videoFiles`, `videoMegabytes`, `videoLinks`). Nur der Besitzer kommt daran, andere bekommen 404.

| Aufruf | Wirkung |
|---|---|
| `GET /my-videos` | `videos`: `id`, `name`, `bytes`, `youtubeId`, `portrait`, `createdAt`, dazu `partBytes` |
| `POST /my-videos/files` | Datei beginnen mit `{ "name", "bytes" }`, Antwort: `{ "id" }` |
| `POST /my-videos/files/{id}/parts?offset=` | nächster Teil als `application/octet-stream`, höchstens `partBytes`. `offset` ist, was schon da ist, sonst 409 |
| `POST /my-videos/files/{id}/finish` | prüfen, MP4 oder WebM, Antwort wie `GET` |
| `GET /my-videos/files/{id}` | Datei, auch in Abschnitten (`Range`) |
| `POST /my-videos/links` | YouTube-Video merken: `{ "name", "youtubeId", "portrait" }`, die Kennung hat 11 Zeichen |
| `DELETE /my-videos/{id}` | löschen |

## Pop-ups

`world.popups` sind die Nachrichten des Teams, die der Spieler noch nicht geschlossen hat. `POST /api/v1/news/popups/{id}/read` merkt sich das für alle Geräte. Eine unbekannte oder abgelaufene Nummer bleibt ohne Wirkung. `round` steigt, wenn das Team ein Pop-up allen noch einmal zeigt.

Mit `question` stellt das Team eine Frage: `text`, `kind`, `options` (nur bei `CHOICE` und `MULTI`) und `comment`, wenn dazu etwas geschrieben werden darf.
`POST /api/v1/news/popups/{id}/answer` nimmt `{ "rating"?, "picks", "text" }`, höchstens 1000 Zeichen Text, und schließt das Pop-up damit auch. Eine zweite Antwort gibt 409, außer das Team hat das Pop-up noch einmal gezeigt, dann ersetzt sie die erste.

| `kind` | Antwort |
|---|---|
| `STARS`, `FACES` | `rating` 1 bis 5 |
| `SCALE` | `rating` 0 bis 10 |
| `YES_NO` | `rating` 1 für Ja, 0 für Nein |
| `CHOICE`, `MULTI` | `picks`: Nummern der Antworten ab 0, bei `CHOICE` genau eine |
| `TEXT` | `text` |

## Grafikpacks

Eigene Bilder für Fahrzeuge, Anhänger, Abrollbehälter, Kartensymbole und Banner. Schalter `graphicPacks` und `graphicGallery`, Grenzen in `limits`
(`graphicPacks`, `graphicImages`, `graphicMegabytes`, `graphicLights`). Alle Pfade unter `/api/v1/graphics`. Aufrufe, die etwas ändern,
antworten mit der Übersicht.

| Aufruf | Wirkung |
|---|---|
| `GET /` | Übersicht: `packs` (eigene, mit `members`), `shared` (Packs anderer, an denen man mitarbeitet, mit `author`, `members` und den verwendbaren `images`), `adopted` (aus der Galerie), `images`, `packId` (für das ganze Konto), `stations`, `blocked` |
| `GET /designs` | `{ "players", "packs" }`: angewendete Gestaltung von sich und dem Verbund, für die Karte |
| `GET /drive?lat=&lon=&vehicle=` | Strecke hin und zurück für die Probefahrt auf der Karte, `vehicle` ist der Schlüssel des Fahrzeugtyps. Ohne Straße in der Nähe: 404 |
| `GET /images/{id}` | Bild, dauerhaft im Cache |
| `POST /images?kind=VEHICLE&name=RTW` | Bild als Inhalt der Anfrage, PNG oder JPEG, höchstens zehnmal so lang wie breit. `kind`: `VEHICLE`, `ICON`, `BANNER`. `pack`: Pack eines anderen, für das ein Mitarbeiter hochlädt. Das Bild gehört dann dessen Besitzer. Antwort: `{ "id", "overview" }` |
| `DELETE /images/{id}` | eigenes Bild löschen, verwendet: 409 |
| `GET /search?kind=ICON&q=&page=` | Bildersuche, 40 je Seite: `id`, `kind`, `name`, `width`, `height`, `authorId`, `author`. Schalter `imageSearch`, sonst 409 |
| `POST /search/{id}/copy` | Bild übernehmen. `pack` wie beim Hochladen. Antwort: `{ "id", "overview" }`, wer es schon hat, bekommt dieselbe Kopie |
| `POST /images/{id}/share` | `{ "rights": true, "name" }`: für die Bildersuche vorschlagen, das Team entscheidet. Nur eigene Uploads. Stand in `images[].share`: `PENDING`, `APPROVED`, `REJECTED`, `WITHDRAWN` |
| `DELETE /images/{id}/share` | Freigabe beenden, übernommene Kopien bleiben |
| `POST /packs` | `{ "name" }`, Antwort: `{ "id", "overview" }` |
| `PUT /packs/{id}` | `{ "name", "description", "content", "base" }`, auch für Mitarbeiter. `base` ist `updatedAt` des Stands, auf dem die Änderung beruht: Hat inzwischen jemand gespeichert, 409. Fehlt es, wird überschrieben |
| `POST /packs/{id}/members` | `{ "name" }`: Mitarbeiter hinzufügen, höchstens zehn je Pack. Nur für den Besitzer |
| `DELETE /packs/{id}/members/{userId}` | Mitarbeiter entfernen, sich selbst nimmt jeder heraus. Das Pack verschwindet aus dessen Konto und Wachen |
| `DELETE /packs/{id}` | löschen, auch aus der Galerie |
| `POST /packs/{id}/submission` | `{ "rights": true }`: für die Galerie einreichen. `DELETE` zieht Einreichung und Veröffentlichung zurück |
| `PUT /choice` | `{ "packId": 3 }`, `null` = mitgelieferte Grafiken |
| `PUT /stations/{buildingId}` | `{ "packId", "icon", "banner" }`, `null` = wie im Konto |
| `GET /gallery?q=&page=` | freigegebene Packs, 24 je Seite |
| `POST`, `DELETE /gallery/{id}/adoption` | Pack übernehmen oder abgeben |
| `POST /reports` | `{ "userId" }` oder `{ "packId" }` mit `reason`, höchstens 300 Zeichen. Antwort 204 |

`content` eines Packs:

```json
{ "vehicles": { "rtw": { "side": { "image": "63f9…", "ratio": 0.4563, "right": true, "size": 1.0, "cycle": 1200,
      "lights": [ { "x": 0.67, "y": 0.04, "size": 0.06, "color": "#1e6bff", "shape": "ROUND",
                    "pattern": "1101100000000000" } ] } } },
  "equipment": { "anh-schlauch": { "top": { "image": "7c1e…" }, "shift": 2.5, "sideShift": 0, "lift": 0 } },
  "icons": { "feuerwache": "5b60…" }, "banners": { } }
```

- Schlüssel sind Fahrzeug- und Gebäudetypen, unbekannte lässt der Server weg. Ein Fahrzeug hat `side`, `top` (Front nach oben) oder beides
- `equipment`: Anhänger und Abrollbehälter, Bilder der Art `VEHICLE` wie beim Fahrzeug, Deichsel oder Bügel zeigt nach oben. `shift` (von oben), `sideShift` und `lift` (von der Seite) verschieben sie
  nach hinten und nach oben, in Bildpunkten der Karte, -20 bis 20
- `ratio`: Höhe durch Breite, setzt der Server. `right`: Die Seitenansicht schaut nach rechts. `size` auf der Karte 0,5 bis 2,5
- `x`, `y`, `size` einer Leuchte sind Anteile der Bildbreite und -höhe. `pattern` sind 16 Takte, `cycle` deren Dauer zusammen in ms
- `motion` an einem Bild bewegt es im Flug, nur bei Luftfahrzeugen zu sehen: `{ "rotors": [ { "image", "x", "y", "size", "blades", "color", "turnMs", "flat" } ], "frames": [ ], "frameMs": 120 }`.
  Ohne `image` zeichnet das Spiel den Rotor. `size` ist der Durchmesser (0,03 bis 3, Anteil der Bildbreite), `flat` heißt genau von der Seite gesehen. `frames` sind weitere Bilder, die sich mit
  dem ersten abwechseln. Grenzen in `limits`: `graphicRotors`, `graphicFrames`
- Vorrang: Einstellung der Wache, Pack der Wache, Pack des Kontos, mitgelieferte Grafik

## Soundpacks

Eigene Töne und Hörner. Schalter `soundPacks` und `soundGallery`, Grenzen in `limits` (`soundPacks`, `soundFiles`, `soundMegabytes`, `soundSeconds`). Alle Pfade unter `/api/v1/sounds`. Aufrufe, die
etwas ändern, antworten mit der Übersicht. Mitarbeiter, Einreichung, Übernahme und `base` arbeiten wie bei den [Grafikpacks](#grafikpacks).

| Aufruf | Wirkung |
|---|---|
| `GET /` | Übersicht: `packs`, `shared`, `adopted`, `files`, `packId` (gewähltes Pack), `blocked` |
| `GET /active` | `{ "packId", "content" }`: Töne, die gerade gelten |
| `GET /files/{id}` | Ton als `audio/wav`, dauerhaft im Cache |
| `POST /files?name=Horn` | WAV als Inhalt der Anfrage: PCM, ein Kanal, 16 Bit, 24.000 Hz. `pack`: Pack eines anderen, für das ein Mitarbeiter hochlädt. Antwort: `{ "id", "overview" }` |
| `DELETE /files/{id}` | eigenen Ton löschen, verwendet: 409 |
| `POST /packs`, `PUT`, `DELETE /packs/{id}` | anlegen, speichern, löschen |
| `POST /packs/{id}/members`, `DELETE /packs/{id}/members/{userId}` | Mitarbeiter hinzufügen, entfernen |
| `POST`, `DELETE /packs/{id}/submission` | einreichen mit `{ "rights": true }`, zurückziehen |
| `PUT /choice` | `{ "packId": 3 }`, `null` = Töne des Spiels |
| `GET /gallery?q=&page=` | freigegebene Packs, 24 je Seite, mit `files` |
| `POST`, `DELETE /gallery/{id}/adoption` | Pack übernehmen oder abgeben |
| `POST /reports` | `{ "packId", "reason" }`, höchstens 300 Zeichen. Antwort 204 |

`content`: `{ "sounds": { "ring": { "file": "63f9…", "volume": 100 } }, "horns": { "rtw": { "file": "7c1e…", "volume": 80 } } }`. `volume` ist in Prozent, 10 bis 200. Schlüssel in `sounds`: `alert`,
`ring`, `call`, `chat`, `alarm`, `done`, `horn-air`, `horn-electric` und `horn-` mit einer Organisation. Schlüssel in `horns` sind Fahrzeugtypen. Vorrang: Fahrzeugtyp, Organisation, Art des Horns.

## Symbole

### GET /api/v1/icons/{id}.png

Hochgeladenes Symbol, ohne Anmeldung, ein Jahr im Cache (`immutable`). Unbekannt: 404. Ein Gebäude- oder
Fahrzeugtyp verweist mit `"icon": "img:{id}"` darauf.

## Lagetafel

Bei Absicherungen (`guard`) ab 20 Minuten Dauer, Großlagen und globalen Lagen, sobald das erste Fahrzeug vor Ort ist. Schalter `feature.missionBoards`. Sehen und bearbeiten darf sie, wer den Einsatz sieht. Verteilen lassen sich nur eigene Fahrzeuge vor Ort.

| Methode | Pfad | Zweck |
|---|---|---|
| GET | `/api/v1/boards` | Kurzfassung aller sichtbaren Tafeln: `missionId`, `rate` (gedeckter Anteil des Bedarfs, 0 bis 1), `tasks` (freie Aufgaben) |
| GET | `/api/v1/boards/{missionId}` | Ganze Tafel: `theme`, `sections` (`label`, `needed`, `vehicles`), `quality` (Stand beim Laden), `coveredMs`, `rate`, `since`, `startedAt` (damit rechnet der Client weiter), `nextShiftAt`, `news`, `bonusPercent`, `tasks`, `taskCredits`, `tasksLeft` |
| PUT | `/api/v1/boards/{missionId}/units` | `{ "vehicles": [1, 2], "section": 0 }` teilt ein, `section: null` nimmt heraus. Antwort ist die ganze Tafel |
| POST | `/api/v1/boards/tasks/{id}` | Aufgabe für drei Minuten übernehmen. Wer sie schon hat, bekommt den letzten Stand |
| PUT | `/api/v1/boards/tasks/{id}` | `{ "answer": [ … ] }`: gesperrte Felder, Drehungen je Schlauchstück, Stufe je Person (1 rot, 2 gelb, 3 grün) oder ein Suchfeld. Antwort: `solved`, `over`, `task`, `credits` |
| DELETE | `/api/v1/boards/tasks/{id}` | Aufgabe ungelöst zurückgeben |

Die Lösung einer Aufgabe kennt nur der Server. Das gesuchte Feld einer Suche schickt er nie mit.

## Einsatzplanung

Aufträge mit festem Beginn und Ablösungen. Schalter `missionPlans`, Grenzen unter `plans.*`. Neue Aufträge entstehen von selbst, solange der Spieler im Spiel ist. Jede Änderung antwortet wie `GET`.

| Endpunkt unter `/api/v1/plans` | Bedeutung |
|---|---|
| `GET` | `{ "plans", "reliefs" }`. Ein Auftrag hat `id`, `keyword`, `description`, `org`, `address`, `lat`, `lon`, `buildingId`, `startsAt`, `minutes` (0 = Krankentransport), `credits`, `needs` wie die Anforderungen eines Einsatzes, `accepted`, `shifts` (Fahrzeuge der ersten Schicht und der Ablösung) und `reliefAt` (fehlt unter 60 Minuten). Eine Ablösung hat `id`, `missionId`, `dueAt`, `leaving`, `arriving` und `coming` |
| `PUT /{id}` | `{ "first", "second" }`: zusagen oder die Einteilung ändern |
| `DELETE /{id}` | ablehnen oder absagen |
| `POST /reliefs` | `{ "missionId", "leaving", "arriving", "minutes" }`: eigene Fahrzeuge in einem laufenden Einsatz ablösen lassen, Abfahrt in höchstens 600 Minuten |
| `DELETE /reliefs/{id}` | Ablösung streichen, wer schon fährt, bleibt beim Einsatz |

Zum Beginn entsteht ein gewöhnlicher Einsatz, und die erste Schicht wird alarmiert. Wer gerade einen Patienten fährt, wird bis zu 30 Minuten lang jede Minute neu alarmiert, erst danach gibt es Zuschlag, Ablösung und gegebenenfalls die Nachricht über fehlende Fahrzeuge. Nicht zugesagte Aufträge verfallen.

## Eigene Einsätze und Streifen

| Endpunkt | Bedeutung |
|---|---|
| `GET /api/v1/missions/possible` | alle Einsätze mit dem, was dafür noch fehlt. `filter` = `READY`, `NEAR` (höchstens zwei fehlende Dinge) oder `ALL`, dazu `org`, `q` (Suche) und `offset`. Antwort `entries`, `total`, `ready`, `near`, `all`. Ein Feiertagseinsatz trägt in `holiday` den Namen des laufenden Feiertags, sonst `null` |
| `POST /api/v1/missions/{id}/recall-surplus` | eigene Fahrzeuge heimschicken, die dort niemand mehr braucht. Antwort `{ "vehicles" }` |
| `PUT /api/v1/missions/{id}/fire-watch` | `{ "on" }`: Ob nach diesem Brand ein Löschfahrzeug als Brandwache bleibt. `404` bei fremden oder beendeten Einsätzen, `409`, wenn es hier keine gibt |
| `POST /api/v1/operations/checkpoint` | `{ "buildingId", "guard", "vehicles", "minutes" }`: Kontrollstelle in der Nähe der Wache. Antwort `{ "id" }`, ein Einsatz mit `special` = `CHECKPOINT` |
| `POST /api/v1/operations/exercise` | `{ "buildingId", "template" }`: Übung nach einer Einsatzvorlage, ohne Credits. Antwort `{ "id" }`, `special` = `EXERCISE` |
| `DELETE /api/v1/operations/{missionId}` | beides vorzeitig beenden, eine Kontrollstelle zahlt die gestandene Zeit |
| `POST /api/v1/patrols/preview` | `{ "points" }`: Strecke auf echten Straßen, ohne zu speichern |
| `POST /api/v1/patrols/{id}` | `{ "name", "points" }`: Strecke speichern, `0` = neu |
| `DELETE /api/v1/patrols/{id}` | Strecke löschen |
| `POST /api/v1/patrols/{id}/start` | `{ "vehicleIds", "rounds" }`: losfahren. Die Fahrzeuge bleiben im Status 1 |
| `POST /api/v1/patrols/stop` | `{ "vehicleIds" }`: zurück zur Wache |

## Einsätze der Spieler

Schalter `ownMissions`. Alle Pfade unter `/api/v1/own-missions`. Aufrufe, die etwas ändern, antworten mit der Übersicht. Die Vergütung (`credits`) berechnet immer der Server, mitgeschickte Werte zählen nur in den Aufrufen des Teams. `POST /pay` mit `{ "data" }` rechnet sie für einen Entwurf aus, ohne zu speichern: `{ "credits", "parts": [{ "label", "credits" }], "reinforcements": [Credits je Nachforderung] }`. Zu lange Listen beantworten Speichern und `/pay` mit `400`. Beim Einreichen rechnet der Server noch einmal. In der Übersicht und in der Prüfung steht unter `credits` die Vergütung der freigegebenen Fassung, falls es eine gibt.

| Aufruf | Wirkung |
|---|---|
| `GET /` | Übersicht: `missions` (eigene), `adopted` (aus der Galerie), `trialsLeft`, `maxOwn`, `maxAdopted`, `maxSeconds`, `blocked` |
| `GET /choices` | Auswahl für den Baukasten: `roles`, `trainings`, `departments`, `capabilities`, `buildings`, `templates` |
| `POST /` | `{ "data" }`: neuer Entwurf. Antwort: `{ "id", "overview" }` |
| `PUT /{id}` | `{ "data", "base" }`: speichern. `base` ist `updatedAt` des Stands, auf dem die Änderung beruht, sonst 409 |
| `DELETE /{id}` | löschen, auch aus der Galerie. Im Spiel für alle bleibt der Einsatz |
| `PUT /{id}/consent` | `{ "consent" }`: Darf ins Spiel für alle |
| `POST /{id}/submission` | `{ "consent" }`: für die Galerie einreichen. `DELETE` zieht Einreichung und Veröffentlichung zurück |
| `POST /{id}/trial` | `{ "buildingId", "call" }`: Probelauf ohne Credits, `special` = `TEST`. Antwort: `{ "id", "overview" }`. Beenden: `DELETE /api/v1/operations/{id}` |
| `GET /gallery?q=&org=&page=` | freigegebene Einsätze, 24 je Seite, `missing` nennt, was dem Spieler fehlt |
| `POST`, `DELETE /gallery/{id}/adoption` | übernehmen oder ablegen |
| `POST /gallery/{id}/report` | `{ "reason" }`, höchstens 300 Zeichen. Antwort 204 |

`data` hat die Felder einer Einsatzvorlage aus dem Admin-Bereich. Der Server behält nur Erlaubtes (keine Großlagen, keine Jahreszeit), setzt `key` und rechnet `credits` selbst aus. Entwürfe
dürfen unvollständig sein, `problem` nennt dann den ersten Fehler.

## Abgesetzte Abrollbehälter

| Endpunkt | Bedeutung |
|---|---|
| `POST /api/v1/vehicles/{id}/container/drop` | Wechsellader setzt seinen Behälter am Einsatzort ab. `{ "next" }` = Behälter auf der Wache, den er danach bringt, darf fehlen |
| `GET /api/v1/containers/{id}/fetchers` | freie passende Fahrzeuge mit Fahrzeit in Sekunden |
| `POST /api/v1/containers/{id}/fetch` | `{ "vehicleId" }`: abholen. Antwort `{ "sent" }`, `false` = zu wenige Freiwillige |

## Wetter

`GET /api/v1/weather?lat=…&lon=…` liefert das Wetter am Ort: `kind`, `until`, `road` und `air` (Tempo am Boden und in der Luft, 1 = wie immer). Es wird berechnet,
nicht von einem Wetterdienst geladen.

## Vorgeplante Wachen

`/api/v1/planned-sites`: `GET` Liste, `POST` `{ "type", "name", "lat", "lon" }`, `PUT /{id}` `{ "name", "lat", "lon" }`, `DELETE /{id}`. Nur der Spieler selbst sieht sie, höchstens
`limits.plannedSites`. Nach dem Bauen an dieser Stelle löscht der Client den Eintrag. `wish` (`keep`, `plan`) steht nur bei einer vorgeplanten echten Wache, siehe unten.

## Echte Wachen übernehmen

Aus einer eingefügten Fahrzeugliste wird ein Bauplan. Schalter `blueprints`, höchstens `blueprints.max` Pläne je Spieler. Nicht in der Übungsstadt. Der Server ruft keine fremden Seiten ab.

| Endpunkt unter `/api/v1/blueprints` | Bedeutung |
|---|---|
| `GET` | eigene Baupläne: `id`, `buildingId`, `paused`, `keep`, `level`, `extensions`, `items` (`key`, `count`, `left`, `marks`), `cost` (was noch zu zahlen ist), `note` (worauf der Plan wartet) |
| `POST /read` | `{ "text", "type"? }`, höchstens 40.000 Zeichen. Antwort: `name`, `type`, `staffing` (`VOLUNTEER`, `PROFESSIONAL` oder Schlüssel einer Art der Wache), `address`, `lines` (`text`, `key`, `count`, `sure`, `duty` = Dienstzeiten, ohne rund um die Uhr, `reserve`, `note` = Hinweis zum Dienst, `callsigns` = Funkrufnamen aus der Zeile, höchstens einer je Stück). Ohne `type` rät der Server das Gebäude |
| `POST /draft` | `{ "type", "volunteer", "kind", "items": [{ "key", "count" }], "extensions", "lat", "lon" }`: `level`, `extensions`, `items`, `dropped` (`key`, `count`, `reason`), `first`, `works`, `goods`, `minutes`, `trainings`, `notice` (was der Spieler vorher noch braucht), `taken` (Funkrufnamen des THW aus `marks`, die es schon gibt). Höchstens 150 Fahrzeuge und Geräte. Legt nichts an |
| `POST` | `{ "name", "keep", "plan" }`, `plan` wie bei `/draft` mit Position. Je Eintrag in `items` stellt `marks` (`[{ "days", "reserve", "callsign" }]`, eine Angabe je Stück) Fahrzeuge nach dem Kauf ein, ohne `callsign` (höchstens 60 Zeichen) vergibt das Spiel den Namen, `days` wie bei `PUT /vehicles/{id}/duty`; unter gleichen Fahrzeugen wird die Reserve zuletzt gekauft. Baut das Gebäude und legt den Plan an. Antwort: Gebäude |
| `POST /sites` | `{ "start": wie bei `POST`, "replaces"? }`: merkt die ganze Wache nur als vorgeplante Wache vor, kostenlos und unabhängig von `blueprints.max`. `replaces` ist die Vormerkung, an deren Stelle sie tritt. Antwort: alle vorgeplanten Wachen |
| `PUT /{id}` | `{ "paused", "keep" }` |
| `DELETE /{id}/steps/{key}` | Fahrzeug, Gerät, Erweiterung oder `level` weglassen. Was davon abhängt, fällt mit weg |
| `DELETE /{id}` | Plan abbrechen, Gebautes bleibt |

## Fahrzeugmarkt im Verbund

| Endpunkt | Bedeutung |
|---|---|
| `GET /api/v1/market` | Angebote, die der Spieler sieht, und laufende Leihen |
| `GET /api/v1/market/range/{vehicleId}` | erlaubte Preisspanne für dieses Fahrzeug |
| `POST /api/v1/market/offers` | `{ "vehicleId", "kind": "SALE" \| "LOAN", "buyerId", "price", "days" }`; ohne `buyerId` an alle Mitglieder. Gilt drei Tage |
| `DELETE /api/v1/market/offers/{id}` | eigenes Angebot zurückziehen |
| `POST /api/v1/market/offers/{id}/accept` | `{ "buildingId", "price" }`; `price` ist der gesehene Preis, hat er sich geändert, kommt 409 |
| `DELETE /api/v1/market/loans/{vehicleId}` | Leihe beenden, von beiden Seiten möglich |

## Umrüsten

Nur für eigene Feuerwehrfahrzeuge. Alle drei antworten mit derselben Übersicht.

| Aufruf | Zweck |
|---|---|
| `GET /api/v1/vehicles/{id}/refit` | `options` (je Art `label`, `base`, `now` und `max` in Prozent, `rate` als Preisklasse), `price`, `minutesPer10`, `minMinutes`, `maxMinutes`, `running`, Arbeitsplätze `places` und `used`, `freeAt` und `reason`, warum gerade nichts geht |
| `POST /api/v1/vehicles/{id}/refit` | `{ "targets": { "TANK": 25, "PUMP": 10, "LOAD": 5, "SPEED": 5 }, "cost" }`, nur die gewünschten Bereiche, in Prozent über dem Serienwert. Das Fahrzeug fährt danach zur Werkstatt; `cost` ist der gesehene Preis, hat er sich geändert, kommt 409 |
| `DELETE /api/v1/vehicles/{id}/refit` | Umrüstung abbrechen, das Geld kommt ganz zurück und das Fahrzeug fährt heim |

Fahrzeuge tragen `refits` (Prozent je Art) und `refitUntil`. Was nach einem Einsatz auf der Wache nachzuholen ist, steht in `restock`: `work` (`WATER`, `HOSES`, `BREATHING`, `DISINFECTION`, `SERVICE`, `REPAIR`) und `until`; ohne `until` ist das Fahrzeug noch nicht zurück. Das Team setzt die Werte mit `PUT /api/v1/admin/vehicles/{id}/refits` `{ "TANK": 20, … }`. Mit `REPAIR`, `until` und `schoolTrip` steht es mit einer Panne auf der Straße. `standsInFor` nennt das Fahrzeug, für das eine Reserve gerade einspringt, so lange ist ihr `reserve` `false`.

## Webforum

Eigene Seite unter einer Subdomain mit eigener Sitzung. Lesen dürfen Gäste nur, wenn das Team es erlaubt. Schreiben braucht ein Konto, das alt genug und nicht stummgeschaltet ist.

| Endpunkt unter `/api/v1/forum` | Bedeutung |
|---|---|
| `GET /info` | `me` (fehlt ohne Anmeldung), `open`, `guests`, Adresse des Spiels, `title`, `text` |
| `GET` | Startseite: Bereiche, neueste Themen, Zahlen |
| `GET /version?topic` | Zähler, an dem die Seite erkennt, ob es Neues gibt |
| `GET /boards/{id}?page&tag`, `GET /topics/{id}?page` | Bereich und Thema. `tag` zeigt nur Themen mit dieser Markierung, `closing` steht beim Thema für den Verfasser und das Team, solange die Frage zum Schließen offen ist. Seite 0 eines Themas ist die mit dem ersten ungelesenen Beitrag |
| `GET /posts/{id}`, `GET /search?q` | Stelle eines Beitrags (`id`, `topicId`, `page`) und Suche |
| `POST /boards/{id}/topics` | `{ "title", "text", "tags" }` mit den Kennungen der Markierungen, höchstens 5, Antwort `id` |
| `POST /topics/{id}/posts` | `{ "text" }`, Antwort ist die Stelle des Beitrags |
| `PUT /posts/{id}`, `DELETE /posts/{id}` | eigenen Beitrag ändern oder löschen, das Team auch fremde, aber nicht die von Teammitgliedern mit gleichem oder höherem Rang |
| `POST /posts/{id}/report` | `{ "text" }`, meldet dem Team |
| `PUT /topics/{id}`, `DELETE /topics/{id}` | nur Team: `{ "title", "board", "pinned", "closed", "tags" }`. Den Titel und die Markierungen ändert auch der Verfasser, solange das Thema offen ist. Markierungen des Teams bleiben dabei |
| `PUT /topics/{id}/closing`, `DELETE …/closing` | nur Team: fragt den Verfasser, ob das Thema geschlossen werden kann, oder zieht die Frage zurück |
| `POST /topics/{id}/closing` | Verfasser: `{ "close" }`, schließt das Thema oder lässt es offen |
| `PUT /topics/{id}/follow`, `DELETE …/follow` | Thema folgen, bei Antworten kommt eine Nachricht ins Postfach |
| `POST /topics/{id}/read/{post}`, `POST /read` | gelesen bis zu diesem Beitrag, alles gelesen |
| `POST /code` | im Spiel: `{ "state", "path" }`, Antwort `url` zurück ins Forum mit einem Code, der einmal und 60 Sekunden gilt |
| `POST /login` | im Forum: `{ "code", "state" }`, beginnt eine Sitzung, die nur unter `/api/v1/forum` gilt. War der zweite Faktor im Spiel bestätigt, gilt das im Forum bis zum selben Zeitpunkt |

Moderieren kann nur, wer den zweiten Faktor bestätigt hat. Sonst meldet `GET /info` in `me` das Feld `locked`.

Verwaltung unter `/api/v1/admin/forum` (ansehen mit `COMMUNICATION`, ändern mit `COMMUNICATION_FORUM`, die Adresse nur mit `SYSTEM_SETTINGS`): `GET`, `PUT /options`, `PUT /address`, `POST /address/check`, `POST /boards`, `PUT /boards/{id}`, `POST /boards/order`, `DELETE /boards/{id}?into&topics`.
Gemeldete Beiträge erledigt `POST /api/v1/admin/moderation/posts/{id}/resolve`.

## Suchmaschinen

Ohne Anmeldung. Nginx liefert `page`, `changelog`, `robots`, `sitemap`, `impressum` und `datenschutz` unter kurzen Adressen aus.

| Aufruf | Zweck |
|---|---|
| `GET /api/v1/site/page` | Startseite `/` mit Titel, Beschreibung, Vorschau und lesbarem Text |
| `GET /api/v1/site/changelog` | `/neuigkeiten`, die letzten Versionen aus dem Changelog |
| `GET /api/v1/site/robots`, `GET /api/v1/site/sitemap` | `/robots.txt` und `/sitemap.xml`; die Sitemap gibt es erst mit bekannter Adresse |
| `GET /api/v1/site/intro` | `text` unter der Anmeldung |
| `GET /api/v1/site/impressum`, `GET /api/v1/site/datenschutz` | `/impressum` und `/datenschutz` als fertige Seiten, 404 vor der Veröffentlichung |
| `GET /api/v1/site/legal` | `imprint` und `privacy` mit den Adressen der veröffentlichten Seiten, auch auf den anderen Websites |
| `GET`, `PUT /api/v1/admin/legal`, `POST /api/v1/admin/legal/preview` | Nur für den Owner: `draft` mit `imprintOpen`, `privacyOpen`, `imprint` und `privacy`, dazu `links` und `preview`. Die Vorschau speichert nichts |
| `GET`, `PUT /api/v1/admin/site` | `content` mit `title`, `description`, `text`, `code` und `indexed`, dazu `url` |

## Grenzen

`GET /api/v1/borders` liefert `regions` (`kind` `STATE`, `DISTRICT`, `CITY` für kreisfreie Städte, `SEAT` für Kreisstädte und Große Kreisstädte oder `TOWN` für alle anderen Städte, `name`, `lat`, `lon`) und `lines` (`kinds`, `path`). `path` ist eine kodierte Polylinie mit vier Nachkommastellen, gemeinsame
Grenzen kommen nur einmal. Vor dem ersten Einlesen enthält die Antwort nur die Länder.

## Echte Wachen und Schulen

`GET /api/v1/real-stations/{art}` mit `fire`, `ftz`, `ems`, `doctor` (Notarzt), `air`, `aid` (Ortsverband Rettungsdienst), `care` (Notfallseelsorge), `hospital`, `control`, `police`, `riot`, `police-air`, `police-water`, `federal-police`, `customs`, `balm`, `thw`, `water`, `mountain`, `sea`, `bundeswehr`, `eod`, `towing`, `academy` (Schulen für Einsatzkräfte, am Namen erkannt) oder `school` (alle übrigen) liefert eine Liste aus `[lat, lon, name]`. Der Name kann leer sein. Leer ist die Liste, solange die
Ortsdaten noch eingelesen werden.

## Bank

`GET /api/v1/bank` zeigt Kreditrahmen, Zinsen und den laufenden Kredit. `POST /api/v1/bank/credit` `{ "amount", "days" }` nimmt einen auf (7, 14 oder 30 Tage), `POST /api/v1/bank/payoff`
`{ "amount" }` löst ihn ab; `amount` ist der gesehene Betrag.

## Kliniken

`GET /api/v1/clinics` liefert die eigenen Krankenhäuser und die des Verbunds: Ruf, belegte Betten, Patienten in Behandlung, Wartende, Engpässe, offene Einnahmen und laufende Verlegungen mit ihrer Route.
`GET /api/v1/clinics/{id}` liefert dazu Bereiche, Anfahrende, Patienten mit allen Behandlungsschritten, zuletzt Entlassene, die letzten 14 Tage, häufige Diagnosen und fehlende Fachabteilungen. Fremde Häuser:
404. Wer gerade behandelt wird und wer wartet, berechnet der Browser aus `start` und `end` der Schritte.

`PUT /api/v1/clinics/{id}/closure` `{ "minutes" }` (30, 60 oder 120) meldet die Klinik für neue Notfälle ab, `DELETE` wieder an. Beides antwortet wie die Abfrage einer Klinik. `overview.closure` nennt Ende (`until`)
und Grund (`reason`), `overview.mayClose`, ob der Spieler das darf. 400 bei anderen Minuten, 403 ohne das Recht im Verbund, 404 bei fremden Häusern, 409, wenn die Funktion aus ist. `incoming[].room` nennt den Bereich,
der für einen angemeldeten Patienten frei gehalten wird.

`GET /api/v1/clinics/groups` liefert die eigenen Klinikgruppen und die des Verbunds (`id`, `name`, `allianceId`, `clinics`). `POST` `{ "name", "clinics": [ ] }` gründet eine, `PUT /api/v1/clinics/groups/{id}` ändert sie,
`DELETE` löst sie auf, alle antworten mit der Liste. Eine Gruppe braucht mindestens zwei Kliniken desselben Besitzers, beim Verbund das Recht zum Bauen. 400 bei zu wenigen oder gemischten, 404 bei fremden Kliniken, 409 ohne die Funktion.
Ein Haus, das schon zu einer anderen Gruppe gehört, wechselt. `overview.group` nennt den Namen, `overview.mayManage`, ob der Spieler das Haus aufnehmen darf. `origin` eines Patienten ist `RESCUE`, `WALK_IN` oder `REHAB` (Anschlussreha).

Bei den Zielen eines Sprechwunschs steht `room` (`label`, `free`), also der Bereich, in dem der Patient angemeldet wird, und `closure` wie oben, wenn sich das Haus abgemeldet hat. Dorthin fährt ein Fahrzeug nur mit
`"forced": true` neben `buildingId`, sonst 409.

## Wiki

Öffentlich, ohne Anmeldung. Ist das Wiki geschlossen, antwortet alles außer der Übersicht mit 403. Inhalte und Suche kommen aus einem Stand im Speicher, der höchstens eine Minute alt ist.

| Endpunkt unter `/api/v1/wiki` | Bedeutung |
|---|---|
| `GET` | `open`, `game`, `forum`, `sections` mit der Zahl der Einträge |
| `GET /{bereich}` | Liste mit Filtern: `org`, `gruppe`, `art` (Funktion eines Fahrzeugs, Ausbildung oder Gebäude), `q`, `sort` (Spalte ab 0, `-1` = Name), `ab`, `seite`. Bereiche: `fahrzeuge`, `gebaeude`, `ausruestung`, `lehrgaenge`, `einsaetze`, `anleitungen` |
| `GET /{bereich}/{schluessel}` | Seite eines Eintrags: `facts`, `blocks` mit Verweisen, `notes` vom Team, `drawing` |
| `GET /suche?q=` | beste Treffer je Bereich |

`GET /api/v1/site/wiki/**` liefert dieselben Seiten als HTML für Suchmaschinen, dazu `robots.txt` und `sitemap.xml`.

Verwaltung unter `/api/v1/admin/wiki` (ansehen mit `COMMUNICATION`, ändern mit `COMMUNICATION_WIKI`, die Adresse nur mit `SYSTEM_SETTINGS`): `GET`, `PUT /options`, `PUT /address`, `POST /address/check`, `GET /search?q=`, `POST /articles`, `PUT /articles/{id}`, `DELETE /articles/{id}`.

## Spendenseite

`GET /api/v1/donation` ist öffentlich und liefert `open`, `game`, `forum` und, solange die Seite geöffnet ist, `page` mit `text`, `operator`, `receipts`, `imprint`, `privacy`, `ways` und `goal`. Ist PayPal eingeschaltet, kommt `paypal` mit `test`, `amounts` (ganze Euro), `least` und `most` (Cent) dazu. `GET /api/v1/site/donation/**` liefert sie als HTML für Suchmaschinen, dazu `robots.txt` und `sitemap.xml`.

| Öffentlicher Endpunkt | Bedeutung |
|---|---|
| `POST /api/v1/donation/paypal` | `{ "cents": 1250 }`, Antwort `{ "url" }` = Seite bei PayPal. Höchstens 10 in 10 Minuten je Adresse |
| `POST /api/v1/donation/paypal/finish` | `{ "order" }` aus `token` der Rückkehradresse. Bucht ab und antwortet mit `status` (`DONE`, `PENDING`, `DECLINED`, `OPEN`, `ACTION`), `cents` und bei `ACTION` der `url` für die Freigabe bei PayPal. Wiederholen ist erlaubt, 503 heißt „noch einmal versuchen“ |

Verwaltung unter `/api/v1/admin/donation`, nur für den Owner: `GET`, `PUT` mit `open` und `page`, `PUT /paypal` mit `active`, `test`, `clientId`, `secret` (leer = behalten), `brand` und `amounts`, `DELETE /paypal`, `PUT /address`, `POST /address/check`. Beträge sind ganze Euro. Der Tag des Stands (`goal.asOf`) ist ohne Angabe heute und nie in der Zukunft.

## News-Website

Öffentlich, ohne Anmeldung. Geschlossen antwortet alles außer der Übersicht mit 403. Der Stand im Speicher ist höchstens 30 Sekunden alt, Änderungen des Teams gelten sofort.

| Endpunkt unter `/api/v1/news/web` | Bedeutung |
|---|---|
| `GET` | `open`, `game`, `forum`, `wiki`, `kinds` mit der Zahl der Einträge, `now` = laufende und angekündigte Events |
| `GET /liste?art=&seite=` | Meldungen, neueste zuerst, angeheftete davor. `art`: `updates`, `events`, `ankuendigungen` oder leer |
| `GET /{art}/{schluessel}` | Eine Meldung mit `text`, `facts`, `newer` und `older`. Der Schlüssel ist die Version oder beginnt mit der Nummer |
| `GET /bild/{id}` | Titelbild eines Artikels |

`GET /api/v1/site/news/**` liefert dieselben Seiten als HTML für Suchmaschinen, dazu `robots.txt`, `sitemap.xml` und `feed.xml` (RSS).

Verwaltung unter `/api/v1/admin/news-site` (ansehen mit `COMMUNICATION`, ändern mit `COMMUNICATION_NEWS`, die Adresse nur mit `SYSTEM_SETTINGS`): `GET`, `PUT /options`, `PUT /address`, `POST /address/check`.

## Termine, Umfragen und Forum im Verbund

Alles unter `/api/v1/alliance/board`. `GET` liefert Termine, Umfragen und Themen. Termine und Umfragen anlegen und löschen braucht das Recht `BOARD`, fremde Beiträge löschen `CHAT`.

| Endpunkt | Bedeutung |
|---|---|
| `POST /dates`, `DELETE /dates/{id}` | Termin anlegen, löschen |
| `PUT /dates/{id}/answer` | `{ "answer": "YES" \| "MAYBE" \| "NO" }` |
| `POST /polls`, `POST /polls/{id}/end`, `DELETE /polls/{id}` | Umfrage anlegen, beenden, löschen |
| `PUT /polls/{id}/vote` | `{ "choices": [0, 2] }` |
| `POST /topics`, `GET /topics/{id}`, `DELETE /topics/{id}` | Thema eröffnen, lesen, löschen |
| `PUT /topics/{id}` | `{ "pinned", "closed" }` |
| `POST /topics/{id}/posts`, `PUT /posts/{id}`, `DELETE /posts/{id}` | antworten, ändern, löschen |

## Profile, Auszeichnungen und Freunde

| Endpunkt | Bedeutung |
|---|---|
| `GET /api/v1/players/{id}` | Profil: Rang, Verbund, Zahlen, Auszeichnungen. `online` fehlt, wenn der Spieler das nicht zeigt |
| `GET /api/v1/medals` | alle Auszeichnungen mit eigenem Stand |
| `GET /api/v1/friends`, `POST /api/v1/friends` | Liste; Anfrage nach `{ "name" }` |
| `POST /api/v1/friends/{id}`, `DELETE /api/v1/friends/{id}` | anfragen oder annehmen; ablehnen, zurückziehen oder entfernen |
| `PUT /api/v1/notes` | `{ "kind", "refId", "text" }`: private Notiz zu Wache, Fahrzeug oder Einsatz, leerer Text löscht sie |
| `PUT /api/v1/players/{id}/ignored` | `{ "ignored" }`: Chat dieses Spielers ausblenden |

## Weitere Aktionen an Wachen und Fahrzeugen

| Endpunkt | Bedeutung |
|---|---|
| `POST /api/v1/buildings/{id}/vehicles/several` | wie der Kauf eines Fahrzeugs, dazu `count` (höchstens 20): alle oder keins |
| `GET /api/v1/buildings/{id}/extensions/{key}/removal` | was der Rückbau einer Erweiterung zurückbringt oder warum er nicht geht |
| `DELETE /api/v1/buildings/{id}/extensions/{key}?refund=…` | zurückbauen oder Bau abbrechen; `refund` ist der gesehene Betrag |
| `PUT /api/v1/vehicles/{id}/partner` | `{ "partnerId" }`: fest koppeln, ohne `partnerId` lösen |
| `PUT /api/v1/vehicles/{id}/reserve` | `{ "reserve" }`: Reserve, fährt nur, wenn der Spieler das Fahrzeug selbst auswählt |
| `POST /api/v1/vehicles/{id}/service` | zieht die Wartung vor. Nur auf der Wache und nicht während anderer Arbeiten, sonst 409. Fahrzeuge tragen dazu `odometer` und `sinceService` in Metern, `limits.serviceKm` nennt den Abstand |
| `PUT /api/v1/vehicles/prealert` | `{ "vehicleIds", "on" }` (1 bis 200): Voralarm setzen oder mit `on: false` aufheben. Antwort: die geänderten Fahrzeuge, 409, wenn keins einsatzbereit auf seiner Wache steht, schon alle voralarmiert sind oder der Voralarm abgeschaltet ist. Ein laufender Voralarm verlängert sich nicht |
| `PUT /api/v1/vehicles/{id}/standby` | `{ "standby" }`: Sofortbereitschaft bei der Bundeswehr |

## Interne Schnittstelle (/internal)

Nur für den Befehl `leitstelle-live`. Nginx leitet `/internal` nicht weiter, das Backend lauscht nur auf
127.0.0.1. Jeder Aufruf braucht den Header `X-Internal-Token` mit `INTERNAL_TOKEN` aus der Konfiguration;
ist kein Token gesetzt, antwortet alles mit 403.

### GET /internal/status

```json
{ "version": "0.9.3", "online": 3, "maintenance": false, "overdueJobs": 0 }
```

`overdueJobs` zählt Jobs, die seit mehr als 60 Sekunden fällig sind.

### POST /internal/update?soon=true

Meldet den Spielern ein bevorstehendes Update (`world.updateAt` im Stand, dazu `world.changed`). Der Installer ruft es vor dem Update auf. Gilt
höchstens 30 Minuten und endet mit dem Neustart.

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

Rechte: `DASHBOARD`, `STATISTICS`, `AUDIT`, `LIVE_VIEW`, `LIVE_CREATE`, `LIVE_CONTROL`, `LIVE_FINISH`, `LIVE_VEHICLES`,
`LIVE_STAGING`, `PLAYERS_VIEW`, `PLAYERS_MESSAGE`, `PLAYERS_ACCOUNT`, `PLAYERS_EDIT`, `PLAYERS_MONEY`, `PLAYERS_RANK`,
`PLAYERS_LOGIN`, `PLAYERS_DELETE`, `BULK`, `ALLIANCES`, `ALLIANCES_EDIT`, `ALLIANCES_MEMBERS`, `ALLIANCES_MONEY`,
`ALLIANCES_DELETE`, `MODERATION`, `MODERATION_REPORTS`, `MODERATION_REVIEW`, `MODERATION_WORDS`, `TICKETS`, `TICKETS_ANSWER`,
`TICKETS_TEMPLATES`, `APPLICATIONS`, `APPLICATIONS_DECIDE`, `APPLICATIONS_FORM`, `COMMUNICATION`, `COMMUNICATION_ANNOUNCE`,
`COMMUNICATION_MESSAGES`, `COMMUNICATION_NEWS`, `COMMUNICATION_NEWSLETTER`, `COMMUNICATION_FORUM`, `COMMUNICATION_WIKI`,
`CONTENT`, `CONTENT_EDIT`, `CONTENT_TEXTS`, `CONTENT_VIDEOS`, `CONTENT_SCHOOLS`, `EVENTS`, `EVENTS_EDIT`, `ECONOMY`,
`ECONOMY_EDIT`, `RANKS_EDIT`, `BOOSTERS`, `BOOSTERS_GIVE`, `BOOSTERS_EDIT`, `CREATORS`, `CREATORS_EDIT`, `SECURITY`,
`SECURITY_BLOCK`, `SYSTEM`, `SYSTEM_SETTINGS`, `SYSTEM_MAINTENANCE`, `SYSTEM_JOBS`, `SYSTEM_BACKUP`.
Das kürzere Recht eines Bereichs (z. B. `TICKETS`) erlaubt meist nur das Lesen, die übrigen bauen darauf auf und schließen es ein.
In den Tabellen heißt „A oder B“:
eines genügt. Änderungen stehen im Audit-Log.

Wo ein Konto geändert wird, gilt zusätzlich: Wer nicht Owner ist, darf Konten gleichen oder höheren Ranges
nicht ändern (403, eigenes Konto ausgenommen). Ausgenommen sind Nachrichten, Verbundsaktionen, Massenaktionen
und Einsätze.

### Sitzung und zweiter Faktor

Kein Recht nötig, nur eine Teamrolle.

| Aufruf | Wirkung |
|---|---|
| `GET /session` | `{ "id", "name", "role", "enrolled", "verified", "permissions", "staffRanks", "ranks", "deviceDays" }`; `permissions` leer, solange nicht bestätigt. Ein gemerktes Gerät (Cookie `LLDEVICE`) bestätigt die Sitzung dabei von selbst, ebenso bei jedem anderen Aufruf unter `/api/v1/admin`. `deviceDays` 0: Merken ist ausgeschaltet |
| `POST /session/setup` | `{ "password" }`, Antwort `{ "secret", "uri" }` (`otpauth://`). Schon eingerichtet: 409, Passwort falsch: 403 |
| `POST /session/verify` | `{ "code": "123456", "remember": false }` (TOTP, 30 s, ein Fenster Toleranz, jeder Code nur einmal). Antwort wie `GET /session` |
| `DELETE /session` | Bestätigung verwerfen, die Anmeldung bleibt. Ein gemerktes Gerät bleibt gemerkt |
| `GET /devices` | eigene gemerkte Geräte: `id`, `userAgent`, `ip`, `createdAt`, `lastUsedAt`, `expiresAt`, `current` |
| `DELETE /devices`, `DELETE /devices/{id}` | alle oder eines abmelden |

### Allgemein, Übersicht und Team

| Aufruf | Recht | Inhalt |
|---|---|---|
| `GET /choices` | `LIVE_VIEW`, `PLAYERS_VIEW`, `ALLIANCES`, `CONTENT` oder `BULK` | `buildingTypes`, `vehicleTypes`, `roles`, `trainings`, `templates` (`key`, `keyword`, `org`, `major`, `credits`) |
| `GET /targets?q=` | `LIVE_VIEW`, `PLAYERS_EDIT`, `ALLIANCES`, `BULK`, `BOOSTERS` oder `CREATORS` | `{ "players": [{ "id", "name" }], "alliances": [ ] }`, je höchstens 15 |
| `GET /dashboard` | `DASHBOARD` | `tiles` (u. a. `openReports`, `openTickets`), `samples` (7 Tage), `missionsPerHour` (168 Stunden), `heat` (`[lat, lon]`), `system` |
| `GET /tasks` | jede Teamrolle | `[{ "key", "page", "entry", "label", "count", "level": "INFO" \| "WARN" \| "URGENT", "note", "badge" }]`, nur was zu den eigenen Rechten passt |
| `GET /overview` | jede Teamrolle | `tasks`, `dates` (`kind`, `title`, `note`, `at`, `until`, `page`), `today` (`key`, `label`, `value`, `yesterday`), `online` (`id`, `name`, `rankPoints`, `alliance`), je nach Rechten leer |
| `GET /search?q=` | jede Teamrolle | `[{ "kind": "PLAYER" \| "ALLIANCE" \| "TICKET" \| "SETTING", "page", "entry", "label", "note" }]`, je nach Rechten |
| `GET /insights` | `STATISTICS` | `topics` (`key`, `label`), `days` (wählbare Zeiträume). `support` nur mit `AUDIT`, `server` nur mit `SYSTEM` |
| `GET /insights/{topic}?days=&fresh=` | `STATISTICS` | `at` (Stand), `figures` (`label`, `value`, `before`, `unit`, `trend`, `note`), `charts` (`title`, `hint`, `kind`, `unit`, `labels`, `names`, `series`), `tables` (`title`, `hint`, `columns`, `rows`). `fresh=true` übergeht den Zwischenspeicher. Ohne `PLAYERS_VIEW` fehlen Listen und Spalten mit Spielern. 202 ohne Inhalt: Die Auswertung läuft noch, bitte ohne `fresh` erneut fragen. 409: Sie dauert länger als erlaubt |
| `GET /audit?q=&type=&target=&before=` | `AUDIT` | 50 Einträge, neueste zuerst: `id`, `adminId`, `adminName`, `action`, `targetType`, `targetId`, `targetName`, `reason`, `before`, `after`, `ip`, `createdAt` |
| `DELETE /audit?days=` | Owner | löscht Einträge, die älter als `days` Tage sind, `0` = alle. Antwort: `count`. Das Leeren selbst steht danach im Log |
| `GET /team` | Owner | `permissions` (`key`, `area`: Überschrift, `needs`: Recht zum Ansehen oder `null`, `label`, `hint`), `roles` (Rechte je Rolle), `members` (`id`, `name`, `role`, `secondFactor`, `lastSeen`, `devices`: Zahl der gemerkten Geräte), `ranks` (`role`, `name`, `color`) |
| `DELETE /team/{id}/devices` | Owner | alle gemerkten Geräte dieses Teammitglieds abmelden |
| `POST /team/members` | Owner | `{ "login": { "name", "email" }, "role" }`, Antwort `{ "id", "password" }`. `PLAYER`: 400, vergeben: 409 |
| `PUT /team/roles/{role}` | Owner | `{ "permissions": [ ] }`, fehlende Rechte zum Ansehen kommen dazu; nicht für `OWNER` und `PLAYER` (400). Meldet alle Konten der Rolle ab |
| `PUT /team/roles/{role}/look` | Owner | `{ "name", "color": "#E3141B" }`: Name und Farbe des Teamrangs. Name schon vergeben: 409 |
| `PUT /players/{id}/role` | Owner | `{ "role": "SUPPORT" }`; eigene Rolle: 409. Beendet die Sitzungen |
| `DELETE /players/{id}/second-factor` | Owner | zweiten Faktor zurücksetzen, beendet die Sitzungen |

### Ränge der Spieler

Lesen mit `ECONOMY`, ändern je nach Aufruf mit `ECONOMY_EDIT` oder `RANKS_EDIT`. Alle Antworten: `{ "ranks": [{ "id", "name", "icon", "color", "points", "reward" }], "players": { "7": 12 } }`, `players`
zählt die Spieler je Rang.

| Aufruf | Wirkung |
|---|---|
| `GET /ranks` | Liste |
| `PUT /ranks` | `{ "ranks": [ ], "loaded": [ ] }` ersetzt die ganze Liste. Ohne `id` entsteht ein neuer Rang, fehlende werden gestrichen. `discord`: eigene Rolle auf Discord, höchstens 60. `loaded` ist die Liste vor dem Ändern: Passt sie nicht mehr, 409. Ungültig: 400 |
| `POST /ranks/restore` | Auslieferungszustand, die Nummern bleiben |

### Live-Leitstand

| Aufruf | Recht | Wirkung |
|---|---|---|
| `GET /live` | `LIVE_VIEW` | `{ "serverTime", "missions", "vehicles" }`, Objekte wie auf [`/topic/admin`](websocket.md#topicadmin) |
| `GET /live/routes?ids=1,2` | `LIVE_VIEW` | genaue Strecken wie [GET /api/v1/routes](#get-apiv1routes), auch für fremde Fahrzeuge |
| `GET /deployments` | `LIVE_VIEW` | 50 Aufträge (geplante zuerst): `id`, `title`, `target` (Name des Spielers oder Verbunds), `createdBy`, `runAt`, `state` (`PLANNED`, `STARTED`, `CANCELLED`, `FAILED`), `error`, `request`, `items`, `done`, `failed` |
| `POST /deployments` | `LIVE_CREATE` | Einsätze erzeugen oder planen, Antwort `{ "id", "recipients" }`. Mit `staging` oder `stagingId` ist auch `LIVE_STAGING` nötig |
| `DELETE /deployments/{id}` | `LIVE_CREATE` | geplanten Auftrag absagen, sonst 409 |
| `GET /missions/{id}` | `LIVE_VIEW` | `{ "mission", "requirements", "escalatesTo", "vehicles" }` |
| `PUT /missions/{id}/requirements` | `LIVE_CONTROL` | `{ "requirements": [ ] }` im Format der Vorlagen |
| `POST /missions/{id}/escalate` | `LIVE_CONTROL` | `{ "template": "schluessel" }`, sofort |
| `POST /missions/{id}/persons` | `LIVE_CONTROL` | `{ "kind": "PATIENT", "count": 2, "department": "Chirurgie", "child": false, "needsDoctor": false, "needsTransport": true }`; 1 bis 20. `child` macht aus Patienten Kinder. Ohne Bett bzw. Zelle beim Empfänger: 409 |
| `POST /missions/{id}/finish` | `LIVE_FINISH` | `{ "reward": true }` |
| `DELETE /missions/{id}` | `LIVE_FINISH` | spurlos löschen; laufende Transporte: 409 |
| `POST /vehicles/{id}/recall` | `LIVE_VEHICLES` oder `PLAYERS_EDIT` | Rückfahrt zur Wache |
| `POST /vehicles/{id}/reset` | `LIVE_VEHICLES` oder `PLAYERS_EDIT` | sofort Status 2 auf der Wache |

Anfrage für `POST /deployments`:

```json
{ "audience": "REGION", "region": [ { "lat": 53.0, "lon": 8.7 }, { "lat": 53.2, "lon": 8.7 }, { "lat": 53.1, "lon": 9.0 } ],
  "place": "AREA", "area": [ { "lat": 53.0, "lon": 8.7 }, { "lat": 53.1, "lon": 8.7 }, { "lat": 53.1, "lon": 8.9 } ],
  "template": "h1-wasser-keller", "count": 3, "bonus": 500, "special": "EVENT",
  "notice": "Unwetter über der Region.", "activeOnly": true, "asCall": false, "at": "2026-01-10T18:00:00Z" }
```

| Feld | Bedeutung |
|---|---|
| `audience` | `PLAYER`, `PLAYERS` (die in `audienceIds`), `ALLIANCE` (Großlage), `REGION` (Spieler mit Gebäude in `region`), `ALL` (Spieler mit Fahrzeug), `GLOBAL` (ein Einsatz für alle gemeinsam, `count` 1). Läuft schon eine globale Lage: 409 |
| `scale` | nur `GLOBAL`: Umfang 1 bis 50, 0 = passend zu den aktiven Spielern. Patienten gibt es höchstens 100 |
| `audienceId` | Spieler oder Verbund bei `PLAYER` und `ALLIANCE` |
| `audienceIds` | nur `PLAYERS`: 1 bis 200 Spieler |
| `random` | `true` statt `template` und `custom`: jeder Spieler bekommt `count` zufällige, möglichst verschiedene Einsätze, die bei ihm gerade entstehen können. Nicht bei `ALLIANCE` und `GLOBAL` |
| `place` | `POINT` (mit `point`), `AREA` (mit `area`), `STATION` (nahe einer Wache, nicht bei `ALLIANCE` und `GLOBAL`) |
| `template` oder `custom` | Vorlagenschlüssel oder freier Einsatz mit den Feldern einer Vorlage |
| `count`, `bonus` | 1 bis 200 Einsätze je Empfänger; Zuschlag in Credits, 0 bis 10.000.000 |
| `special` | `ADMIN` oder `EVENT` |
| `notice` | Banner, höchstens 200 Zeichen, optional |
| `asCall` | als [Notruf](#notruf); nur mit `template`, das ein Meldebild hat, oder mit `random` (Einsätze ohne Meldebild kommen dann gewöhnlich), nicht bei `ALLIANCE` und `GLOBAL`. 409, wenn die Notrufabfrage abgeschaltet ist. Spieler, die sie für sich abgeschaltet haben, bekommen einen gewöhnlichen Einsatz |
| `activeOnly` | nur zuletzt aktive Spieler (`REGION`, `ALL`) |
| `at` | Startzeit, höchstens 90 Tage im Voraus, sonst sofort |
| `staging` | nur `GLOBAL`: Ort eines neuen Bereitstellungsraums für alle. Er öffnet `global.stagingHours` (12) Stunden vor `at`, bei weniger Zeit sofort |
| `stagingId` | nur `GLOBAL`, statt `staging`: vorhandener globaler Raum, sonst 404 |

Höchstens 2000 Einsätze je Auftrag, Vielecke mit 3 bis 200 Punkten. Keine Empfänger: 409.

### Spieler

| Aufruf | Recht | Wirkung |
|---|---|---|
| `GET /players?q=&page=&filter=&sort=&ascending=` | `PLAYERS_VIEW` | 50 je Seite; `q`: Teil von Name oder E-Mail, genaue Nummer oder IP. `filter`: `ALL`, `ONLINE`, `ACTIVE`, `AWAY`, `NEW`, `TEAM`, `BANNED`, `MUTED`, `WARNED`, `SOCIAL`, `LONELY`, `EMPTY`, `UNCONFIRMED`. `sort`: `SEEN`, `NAME`, `CREATED`, `CREDITS`, `RANK`, `BUILDINGS`, `VEHICLES`, `ALLIANCE`, `NUMBER` |
| `GET /players/counts?q=` | `PLAYERS_VIEW` | Treffer je `filter`: `{ "ALL": 120, "ONLINE": 7, … }` |
| `GET /players/{id}` | `PLAYERS_VIEW` | `online`, `account`, `alliance`, `buildings`, `vehicles`, `personnel`, `missions`, `transactions`, `logins` (30), `related` (gleiche IP), `warnings` (`id`, `adminName`, `reason`, `createdAt`) |
| `GET /players/{id}/transactions?before=&q=&sign=` | `PLAYERS_VIEW` | Kontoauszug, 50 je Abruf; `before`: nur ältere als diese Nummer, `q`: Teil des Grunds, `sign`: `1` Einnahmen, `-1` Ausgaben |
| `GET /players/{id}/devices` | `PLAYERS_VIEW` | technische Daten seiner Geräte, Aufbau wie `GET /api/v1/me/device-data`. `devices` ist leer, solange `personal` fehlt. Dazu `requestedAt` (das Team hat gefragt, der Spieler hat es noch nicht gesehen), `askedAt` (zuletzt gezeigt und seitdem nicht beantwortet) und `answeredAt` |
| `POST /players/{id}/devices/question` | `PLAYERS_MESSAGE` | fragt den Spieler noch einmal, auch nach einem Nein. Antwort wie `GET`. 409, wenn er schon zugestimmt oder die Frage noch nicht gesehen hat oder das Spiel gerade nicht fragt |
| `GET /players/{id}/balance` | `PLAYERS_VIEW` | `spans` (`days`, `income`, `expense` für 1, 7 und 30 Tage), `parts` (`label`, `income`, `expense`, `count` der letzten 30 Tage) |
| `GET /players/{id}/state` | `PLAYERS_VIEW` | Snapshot wie `GET /api/v1/state` (Leseansicht), aber ohne geflüsterte Nachrichten |
| `GET /players/{id}/routes?ids=1,2` | `PLAYERS_VIEW` | genaue Strecken wie [GET /api/v1/routes](#get-apiv1routes), für die Fahrzeuge, die dieser Spieler sieht |
| `PUT /players/{id}/social` | `PLAYERS_RANK` | `{ "social": true }`: Social-Media-Account ein oder aus, 409 bei Verbundsleitungen und in der Übungsstadt |
| `PUT /players/{id}/rank-points` | `PLAYERS_RANK` | `{ "points": 65000, "reason": "..." }`: Punkte für den Rang, ohne Prämien |
| `POST /players/{id}/money` | `PLAYERS_MONEY` | `{ "mode": "ADD", "amount": 1000, "reason": "..." }`; `mode` auch `SUBTRACT`, `SET` |
| `PUT /players/{id}/account` | `PLAYERS_ACCOUNT` | `{ "bannedUntil", "banReason", "mutedUntil", "notes", "before" }`; `before` (optional) enthält dieselben vier Felder im angezeigten Stand, weicht er ab: 409; fehlende Frist hebt auf, dauerhaft: `9999-01-01T00:00:00Z` |
| `PUT /players/{id}/login` | `PLAYERS_LOGIN` | `{ "name", "email" }` |
| `POST /players/{id}/password` | `PLAYERS_LOGIN` | Antwort `{ "password" }`, beendet die Sitzungen |
| `POST /players/{id}/messages` | `PLAYERS_MESSAGE` | `{ "title", "text" }` ins Postfach (100 bzw. 4000 Zeichen) |
| `DELETE /players/{id}` | `PLAYERS_DELETE` | Konto löschen; eigenes Konto, Leitung mit Mitgliedern oder laufende fremde Transporte: 409 |

### Gebäude, Fahrzeuge, Personal

Ohne Bezahlung. Bei Verbundsgebäuden gilt `ALLIANCES_EDIT` statt `PLAYERS_EDIT`.

| Aufruf | Wirkung |
|---|---|
| `POST /buildings` | `{ "userId" oder "allianceId", "type", "name", "lat", "lon" }` |
| `PUT /buildings/{id}` | `{ "name", "level": 0, "extensions": [ ] }` (Stufe 0 bis 20) |
| `PUT /buildings/{id}/position` | `{ "lat", "lon" }` |
| `PUT /buildings/{id}/center` | `{ "centerId" }`, `null` = automatisch die nächste Leitstelle. Nur Gebäude von Spielern |
| `DELETE /buildings/{id}` | 409, solange Fahrzeuge unterwegs sind oder Transporte dorthin laufen |
| `POST /vehicles` | `{ "buildingId", "type" }` |
| `PUT /vehicles/{id}/callsign` | `{ "callsign" }` |
| `PUT /vehicles/{id}/duty` | `{ "from", "to", "days" }`, leer für rund um die Uhr |
| `PUT /vehicles/{id}/station` | `{ "buildingId" }` |
| `DELETE /vehicles/{id}` | nur auf der Wache |
| `POST /personnel` | `{ "buildingId", "count": 1, "trainings": [ ] }` (1 bis 50) |
| `POST /players/{id}/trainings` | `{ "trainings": [ ], "ids": [ ] }`, ohne `ids` alle passenden; Antwort `{ "count" }` mit der Zahl neu vergebener Ausbildungen |
| `POST /players/{id}/courses/finish` | laufende Lehrgänge beenden, Antwort `{ "count" }` |

### Verbünde

Lesen mit `ALLIANCES`, ändern je nach Aufruf mit `ALLIANCES_EDIT`, `ALLIANCES_MEMBERS`, `ALLIANCES_MONEY` oder `ALLIANCES_DELETE`. Für Mitglieder und Ränge (`members`, `rank`, `alliance`) genügt laut Rechteprüfung
`ALLIANCES_MEMBERS` oder `PLAYERS_EDIT`.

| Aufruf | Wirkung |
|---|---|
| `GET /alliances?q=&page=&filter=&sort=&ascending=` | 50 je Seite; `filter`: `ALL`, `ACTIVE`, `ASLEEP` (7 Tage niemand da), `ALONE`, `BUSY` (offene Einsätze), `NEW`; `sort`: `MEMBERS`, `NAME`, `TAG`, `ACTIVE`, `TREASURY`, `TAX`, `MISSIONS`, `CREATED` |
| `GET /alliances/counts?q=` | Treffer je `filter` |
| `GET /alliances/{id}` | Profil, Kasse, Mitglieder, Gebäude, Buchungen |
| `POST /alliances` | `{ "name", "tag", "description", "leaderId" }`, Antwort `{ "id" }` |
| `PUT /alliances/{id}` | `{ "name", "tag", "description", "rules", "notice", "color", "motto", "welcome", "applications" }`, die letzten vier dürfen fehlen |
| `PUT /alliances/{id}/ranks` | alle Ränge wie `PUT /api/v1/alliance/ranks` |
| `POST /alliances/{id}/images/{kind}` | `LOGO` oder `BANNER` ersetzen, PNG oder JPEG bis 4 MB als Inhalt; `DELETE` entfernt das Bild |
| `POST /alliances/{id}/members` | `{ "userId" }`; ein bisheriger Verbund wird verlassen |
| `PUT /players/{userId}/rank` | `{ "rankId" }`; mit dem Rang der Leitung bekommt die bisherige den zweithöchsten |
| `DELETE /players/{userId}/alliance` | entfernen; Leitung: 409 |
| `POST /alliances/{id}/treasury` | `{ "amount", "set": false, "reason" }` |
| `GET /alliances/{id}/events` | Verbandsevents, Antwort wie für Spieler |
| `GET /alliances/{id}/funds` | Projekte, Zuschüsse und Wochenziele, Antwort wie für Spieler |
| `PUT /alliances/{id}/funds/projects/{kind}` | `{ "stage": 2 }`: Stufe setzen |
| `DELETE /alliances/{id}/funds/grants/{grant}`, `DELETE /alliances/{id}/funds/goals/{goal}` | Zuschuss oder Wochenziel beenden, das Geld geht zurück in die Kasse |
| `POST /alliances/{id}/events`, `DELETE /alliances/{id}/events/running` | Event starten (wie für Spieler, ohne `price`, kostenlos und ohne Pause) und beenden |
| `PUT /alliances/{id}/tax` | `{ "percent": 10 }` (0 bis 50) |
| `POST /alliances/{id}/merge` | `{ "sourceId" }` geht in `{id}` auf |
| `DELETE /alliances/{id}` | auflösen |
| `GET /alliance-ads` | Werbung aller Verbünde, laufende zuerst, höchstens 100 |
| `POST /alliance-ads/{id}/stop` | `{ "refund": true, "reason" }`: beenden, mit `refund` den Rest zurück in die Kasse buchen |

### Massenaktionen

Recht `BULK`.

| Aufruf | Wirkung |
|---|---|
| `GET /bulk` | letzte 30 Läufe: `id`, `createdBy`, `request`, `done`, `skipped`, `total`, `createdAt`, `finishedAt` |
| `GET /bulk/count?allianceId=&userIds=1,2&action=` | `{ "count" }`, mit `action=MISSIONS` offene Einsätze statt Konten |
| `POST /bulk` | `{ "action": "CREDITS", "allianceId": 2, "amount": 1000, "text": "..." }`, Antwort `{ "id" }`. `action`: `CREDITS`, `TRAINING`, `MESSAGE`, `MISSIONS`, `VEHICLES` (alle Fahrzeuge auf die Wache). Statt `allianceId` geht `userIds` mit 1 bis 500 Konten |

`action`: `CREDITS` (`amount` 1 bis 100.000.000, `text` höchstens 200 Zeichen), `TRAINING` (`training`),
`MESSAGE` (`title`, `text`), `MISSIONS` (`reward`: alle beim Start offenen Einsätze mit oder ohne Vergütung beenden, mit `allianceId` die der
Mitglieder und die Großlagen des Verbunds). Ohne `allianceId` alle Konten. `amount` wird immer mitgeschickt. Niemand betroffen:
409.

### Inhalte

Lesen mit `CONTENT`, ändern je nach Aufruf mit `CONTENT_EDIT`, `CONTENT_TEXTS`, `CONTENT_VIDEOS` oder `CONTENT_SCHOOLS`. `{kind}`: `mission-templates`, `vehicle-types`, `equipment-types`, `building-types`, `trainings`.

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

### Wirtschaft

Lesen mit `ECONOMY`, ändern je nach Aufruf mit `ECONOMY_EDIT` oder `RANKS_EDIT`.

| Aufruf | Wirkung |
|---|---|
| `GET /economy` | `settings`, `income`, `templates` |
| `PUT /economy` | `{ "staff.salary": 25 }`: Schlüssel und neue Werte; Antwort: `settings` |

- `settings`: `[{ "group", "key", "label", "kind", "min", "max", "value" }]`, `kind` `INTEGER`, `DECIMAL`,
  `FACTOR` (1.0 = 100 %) oder `BOOLEAN`.
- `income`: je Rang `rankId`, `label`,
  `players`, `credits`, `activeHours`, `creditsPerHour` aus den Einnahmen aus Einsätzen und Transporten der
  letzten 7 Tage.
- `templates`: je aktiver Vorlage `key`, `keyword`, `created`, `done`, `expired`, `handled` (mit mindestens
  einem Fahrzeug) der letzten 30 Tage, ohne Admin-Einsätze.

| Schlüssel | erlaubte Werte |
|---|---|
| `economy.missionCreditsFactor` | 0,1 bis 10 |
| `economy.patientCredits`, `economy.prisonerCredits` | 0 bis 100.000 |
| `economy.wrongDepartmentFactor` | 0 bis 1 |
| `construction.maxHours` | 1 bis 720 |
| `economy.buildingCostFactor`, `economy.vehicleCostFactor` | 0 bis 10 |
| `staff.salary`, `economy.doctorCost`, `patients.teleDoctorCost`, `patients.onSiteCredits` | 0 bis 100.000 |
| `staff.salaryHours` | 1 bis 168 |
| `campaigns.questions` | Wahrheitswert |
| `campaigns.stepHours` | 1 bis 24 |
| `campaigns.costPerDay`, `campaigns.planCostPerDay` / `campaigns.membersPerDay` / `campaigns.aiPerDay` | 0 bis 1.000.000 / 0,1 bis 20 / 0 bis 100.000 |
| `alliance.foundingCost` | 0 bis 100.000.000 |
| `trainings.durationFactor` | 0,01 bis 10 |
| `trainings.sharing` / `trainings.maxFee` | Wahrheitswert / 0 bis 1.000.000 |
| `crewCalls.recorded` | `true`: Besatzungen antworten im Einzelruf mit aufgenommenen Sätzen, solange keine eigenen Stimmen eingerichtet sind |
| `crewCalls.share` / `crewCalls.pauseMinutes` / `crewCalls.maxTurns` / `crewCalls.bonus` | 0 bis 1 / Minuten / 1 bis 20 / 0 bis 1.000.000 |
| `radio.controlShare` | 0 bis 1 |
| `missions.intervalSeconds` | 10 bis 3600 |
| `missions.perStation` / `missions.vehiclesPerExtra` | 1 bis 50 / 0 bis 100 |
| `missions.pumpMaxFactor` | 1 bis 20 |
| `calls.share` / `calls.bonus` | 0 bis 1 / 0 bis 2 |

Unbekannter Schlüssel (auch einer der anderen Seite) oder Wert außerhalb des Bereichs: 400.

### Events

Lesen mit `EVENTS`, ändern je nach Aufruf mit `EVENTS_EDIT`.

| Aufruf | Wirkung |
|---|---|
| `GET /events` | `{ "events": [{ "event", "players", "claimed" }], "templates": [{ "key", "keyword", "org", "season" }] }`, höchstens 100 Events |
| `PUT /events/{id}` | anlegen (`id` 0) oder ändern, Antwort: Event |
| `DELETE /events/{id}` | löschen, samt Fortschritt und nicht abgeholten Belohnungen |

Anfrage wie das Objekt `event` unter [Events](#events) ohne `id`. `name` höchstens 60, `description`
höchstens 1000 Zeichen; Ende nach Beginn, höchstens 366 Tage später; `creditsPercent` 0 bis 500,
`discountPercent` 0 bis 90, `ratePercent` 0 bis 400; höchstens 200 `templates` (keine Großlagen),
`templateFactor` 1 bis 50; `area` optional mit 3 bis 200 Punkten; `goal` 0 bis 100.000, `rewardCredits` bis
100.000.000 und bei `goal` > 0 nicht 0. Sonst 400, unbekanntes Event 404.

### Booster und Belohnungen

Lesen mit `BOOSTERS`, ändern je nach Aufruf mit `BOOSTERS_GIVE` oder `BOOSTERS_EDIT`.

| Aufruf | Wirkung |
|---|---|
| `GET /boosters` | `{ "enabled", "active": [Booster], "stock", "specials": [{ "reward", "claims" }] }`, höchstens 300 laufende und 100 Belohnungen |
| `GET /boosters/players/{id}` | laufende, eingereihte und nicht eingesetzte Booster eines Spielers |
| `POST /boosters` | vergeben: `{ "userId" oder "allianceId", "booster": `{ "kind", "scope", "factor", "minutes" }`, "count", "reason" }`, ohne beide an alle Spieler. Antwort: `{ "players": 12 }` |
| `DELETE /boosters/{id}` | aus dem Bestand nehmen oder sofort beenden |
| `PUT /boosters/specials/{id}` | besondere Belohnung anlegen (`id` 0) oder ändern |
| `DELETE /boosters/specials/{id}` | löschen |

### Missionen

Lesen mit `BOOSTERS`, ändern je nach Aufruf mit `BOOSTERS_GIVE` oder `BOOSTERS_EDIT`. `GET /api/v1/admin/quests` liefert `enabled`, `plan` und `stats` (laufender Zeitraum: Spieler, Missionen, geschafft,
abgeholt). `PUT` speichert den ganzen Plan (`daily`, `weekly`, `monthly` mit `count`, `bonus`, `quests`), `DELETE` stellt die Vorgabe
wieder her. Laufende Missionen ändern sich nicht. Ohne Belohnung oder mit unbekannter Organisation: 400, ebenso `DAILIES` unter den täglichen, `WEEKLIES` unter den täglichen und
wöchentlichen und mehr `DAYS`, als der Zeitraum hat.

### Feiertage

Lesen mit `BOOSTERS`, ändern je nach Aufruf mit `BOOSTERS_GIVE` oder `BOOSTERS_EDIT`. `GET /api/v1/admin/holidays` liefert `questsEnabled`, `active` und `holidays` mit `key`, `name`, `movable`, `changed`, `plan`, `start`, `end`,
`stats` und `missions` (`key`, `keyword`, `org` der Vorlagen, deren `season` so heißt wie der Feiertag). `PUT /api/v1/admin/holidays/{key}` speichert einen Plan (`enabled`, `from`, `to`, `decoration`, `falling`, `catchSeconds`, `missionPercent` von 0 bis 100, `quests`), `DELETE` stellt die
Vorgabe wieder her. `from` und `to` sind Monat mal 100 plus Tag, bei `movable` Tage ab Ostersonntag. 400 bei ungültigem Datum, mehr als 150 Tagen, `catchSeconds`
zwischen 1 und 9 oder über 3600 sowie Zielen `DAILIES` und `WEEKLIES`.

### Meilensteine

Lesen mit `BOOSTERS`, ändern je nach Aufruf mit `BOOSTERS_GIVE` oder `BOOSTERS_EDIT`. Alle drei Aufrufe antworten mit `{ "enabled", "online", "players", "plan", "reached" }`.

| Aufruf | Wirkung |
|---|---|
| `GET /milestones` | Stand, Stufen und schon Erreichtes: `id`, `kind` (`ONLINE`, `PLAYERS`), `count`, `reachedAt`, `skipped`, `rewardId`, `claims` |
| `PUT /milestones` | `{ "days", "discord", "online", "players" }`, die letzten beiden als `{ "title", "text", "stages": [{ "count", "credits", "boosters" }] }`. Doppelte Anzahl oder Stufe ohne Belohnung: 400 |
| `DELETE /milestones` | Auslieferungszustand |

### Auszeichnungen

`/api/v1/admin/medals`, Recht wie bei Boostern: `GET` alle mit Zahl der Inhaber, `PUT` `{ "medals" }` (höchstens 800; `symbol`, `stripe` und `words` dürfen fehlen), `DELETE` stellt die mitgelieferten wieder her. `GET /players/{id}`,
`POST /players/{id}/{key}` und `DELETE /players/{id}/{key}` zeigen, verleihen und nehmen einzelne. Die Pinnwand eines Verbunds: `GET /api/v1/admin/alliances/{id}/board`,
`GET …/board/topics/{topic}`, `DELETE …/board/{kind}/{item}`.

### Creator-Codes

Lesen mit `CREATORS`, ändern je nach Aufruf mit `CREATORS_EDIT`. `plan` ist `{ "welcome": Belohnung, "stages": [{ "count", "reward": Belohnung }] }`, eine Belohnung `{ "credits", "points", "boosters" }`.

| Aufruf | Wirkung |
|---|---|
| `GET /creators` | `{ "enabled", "plan", "codes", "address" }`, `plan` ist die Vorlage für neue Codes |
| `PUT /creators/plan` | Vorlage ändern |
| `PUT /creators/{id}` | anlegen (`id` 0) oder ändern: `{ "code", "userId", "active", "note", "plan" }`. Vergebener Code: 409; leere Belohnung oder doppelte Anzahl: 400; für sich selbst nur als Owner, sonst 403; anderer Spieler nach der ersten Registrierung: 409 |
| `PUT /creators/{id}/active` | `{ "active" }`: nur ein- oder ausschalten |
| `DELETE /creators/{id}` | löschen |
| `GET /creators/{id}/players` | wer den Code eingegeben hat, höchstens 1000: `id`, `name`, `late`, `shared` (gleiches Netz wie der Creator oder ein anderer mit dem Code), `createdAt` |
| `DELETE /creators/{id}/players/{userId}` | Registrierung nicht mehr mitzählen |

`factor` 1,1 bis 10, `minutes` 1 bis 10.080, `count` 1 bis 20, `reason` höchstens 100 Zeichen, die Spieler sehen ihn. Besondere Belohnung
wie `reward` unter [Belohnungen und Booster](#belohnungen-und-booster) ohne `id`: Ende nach Beginn, höchstens 366 Tage später, `credits` bis
100.000.000, höchstens 10 `boosters`, nicht beides leer.

### Moderation

Lesen mit `MODERATION`, ändern je nach Aufruf mit `MODERATION_REPORTS`, `MODERATION_REVIEW` oder `MODERATION_WORDS`.

| Aufruf | Wirkung |
|---|---|
| `GET /moderation/waiting?after={id}` | `{ "open", "latest", "fresh": [{ "id", "kind", "text" }] }`: Zahl der offenen Fälle und was seit `after` dazukam, ohne `after` bleibt `fresh` leer |
| `GET /moderation/reports` | `{ "messages", "profiles" }`: offene Fälle, älteste zuerst, je höchstens 50; Fälle zu gleichem oder höherem Rang sieht nur der Owner |
| `POST /moderation/messages/{id}/resolve` | Meldung zu einer Chatnachricht abschließen |
| `POST /moderation/profiles/{userId}/resolve` | Meldungen zu einem Profil abschließen |
| `POST /moderation/players/{userId}` | Maßnahme ohne Meldung (nicht `NONE`) |
| `DELETE /moderation/players/{userId}/warnings/{id}` | Verwarnung zurücknehmen |
| `GET /moderation/graphics` | Grafikpacks: `pending` (eingereicht), `images` (Bilder für die Bildersuche), `reports`, `usage` |
| `GET /moderation/graphics/packs?q=&page=` | Galerie, 24 je Seite |
| `POST /moderation/graphics/packs/{id}/approve` | freigeben |
| `POST /moderation/graphics/packs/{id}/reject`, `…/remove` | `{ "reason" }`: ablehnen, aus der Galerie nehmen |
| `GET /moderation/graphics/images?q=&user=&page=` | Bilder der Spieler, 60 je Seite. `user` ist der Besitzer, `uploader` hat hochgeladen, `blocked` gilt für ihn |
| `POST /moderation/graphics/images/{id}/approve` | Bild für die Bildersuche freigeben |
| `POST /moderation/graphics/images/{id}/reject` | `{ "reason" }`: ablehnen oder aus der Bildersuche nehmen |
| `POST /moderation/graphics/images/{id}/delete` | `{ "reason" }`: Bild überall löschen, auch übernommene Kopien |
| `GET /moderation/graphics/alliance-images?q=&page=` | Logos und Banner der Verbünde, 60 je Seite |
| `POST /moderation/graphics/alliance-images/{id}/delete` | `{ "reason" }`: entfernen, wer es hochgeladen hat, bekommt die Begründung ins Postfach |
| `PUT /moderation/graphics/players/{id}/block` | `{ "blocked", "reason" }`: Gestalten sperren oder erlauben |
| `DELETE /moderation/graphics/reports?user=` oder `?pack=` | Meldungen erledigen |
| `GET /moderation/sounds` | Soundpacks: `pending`, `reports`, `usage` |
| `GET /moderation/sounds/packs?q=&page=` | Galerie, 24 je Seite |
| `POST /moderation/sounds/packs/{id}/approve` | freigeben |
| `POST /moderation/sounds/packs/{id}/reject`, `…/remove` | `{ "reason" }`: ablehnen, aus der Galerie nehmen |
| `GET /moderation/sounds/files?q=&page=` | Töne der Spieler, 60 je Seite |
| `POST /moderation/sounds/files/{id}/delete` | `{ "reason" }`: Ton überall löschen |
| `DELETE /moderation/sounds/reports/{pack}` | Meldungen erledigen |
| `GET /moderation/own-missions` | Einsätze der Spieler: `pending`, `reports`, `blocked` (gesperrte Spieler darunter) |
| `GET /moderation/own-missions/published?q=&org=&page=` | Galerie, 24 je Seite |
| `POST /moderation/own-missions/{id}/approve` | `{ "base", "data"? }`: freigeben, mit `data` in geänderter Fassung. `base` ist `updatedAt` des geprüften Stands |
| `PUT /moderation/own-missions/{id}` | `{ "base", "data" }`: freigegebenen Einsatz ändern, `409` wenn er seit `base` (`updatedAt`) geändert wurde |
| `POST /moderation/own-missions/{id}/reject`, `…/remove` | `{ "reason" }`: ablehnen, aus der Galerie nehmen |
| `POST /moderation/own-missions/{id}/consent` | den Spieler um sein Einverständnis bitten, höchstens alle sieben Tage |
| `POST /moderation/own-missions/{id}/game` | `{ "base" }`: diese Fassung ins Spiel für alle übernehmen, dazu das Recht `CONTENT_EDIT` |
| `DELETE /moderation/own-missions/{id}/reports` | Meldungen erledigen |
| `PUT /moderation/own-missions/players/{id}/block` | `{ "blocked", "reason" }`: Bauen sperren oder erlauben |
| `GET /moderation/clinic-groups` | Klinikgruppen mit Besitzer und Häusern |
| `PUT /moderation/clinic-groups/{id}` | `{ "name" }`, 3 bis 50 Zeichen; Antwort: Liste |
| `DELETE /moderation/clinic-groups/{id}` | löst die Gruppe auf; Antwort: Liste |
| `GET /moderation/words` | Wortfilter als Liste |
| `PUT /moderation/words` | `{ "words": [ ] }`, höchstens 1000 Einträge zu 2 bis 40 Zeichen; Antwort: Liste |

- Fall einer Nachricht: `messageId`, `subject` (`id`, `name`, `role`, `warnings`, `mutedUntil`,
  `bannedUntil`), `alliance`, `reporters` (`id`, `name`, `reason` (bei Nachrichten leer), `at`), `context`
  (bis 5 Nachrichten davor und danach: `id`, `author`, `recipient`, `text`, `createdAt`, `deleted`,
  `reported`; bei Geflüstertem nur aus diesem Gespräch). Ein Profilfall hat `subject` und `reporters`.
- Anfrage der drei `POST`: `{ "delete": true, "measure": "MUTE", "until": "...", "reason": "..." }`. `measure`:
  `NONE`, `WARN`, `MUTE`, `BAN`. `delete` löscht nur bei Nachrichtenfällen. Außer bei `NONE` ist `reason`
  Pflicht (höchstens 300 Zeichen, der Spieler sieht sie); `until` bei `MUTE` und `BAN` höchstens 30 Tage.
  Fälle und Verwarnungen zum eigenen Konto: 409, zu gleichem oder höherem Rang: 403 (auch bei `NONE`).
  Eine längere bestehende Frist bleibt.
- Gleich- oder höherrangiges Konto: 403; sich selbst oder Meldung schon bearbeitet: 409.
- Filtereinträge treffen ganze Wörter; `*` am Anfang oder Ende auch Wortteile.

### Kommunikation

Lesen mit `COMMUNICATION`, ändern je nach Aufruf mit `COMMUNICATION_ANNOUNCE`, `COMMUNICATION_MESSAGES`, `COMMUNICATION_NEWS`, `COMMUNICATION_NEWSLETTER`, `COMMUNICATION_FORUM` oder `COMMUNICATION_WIKI`.

| Aufruf | Wirkung |
|---|---|
| `GET /communication` | `announcements` (100), `popups`, `news` (200), `messages` (Rundnachrichten unter den letzten 30 Massenaktionen) |
| `GET /communication/alliances?q=` | höchstens 20 Verbünde `{ "id", "name", "tag" }` |
| `PUT /communication/announcements/{id}` | anlegen (`id` 0) oder ändern |
| `DELETE /communication/announcements/{id}` | löschen |
| `PUT /communication/popups/{id}` | Pop-up anlegen (`id` 0) oder ändern, mit `again` bekommen es alle noch einmal. `question` wie unter [Pop-ups](#pop-ups) oder weglassen. Gibt es schon Antworten, bleiben `kind` und `options`, sonst 409 |
| `GET /communication/popups/{id}/answers?q=&value=&written=&page=` | Auswertung: `question`, `total`, `average`, `counts` (`label`, `count`, `share` in Prozent), `written`, `found` und je Seite 50 `answers`. `value` filtert nach Zahl oder Auswahl, `written` nach Antworten mit Text |
| `DELETE /communication/popups/{id}` | löschen |
| `PUT /communication/news/{id}` | `{ "title", "text", "published", "onSite", "pinned" }`, `id` 0 = neu. Ohne `onSite` steht der Artikel auf der News-Website |
| `POST`, `GET`, `DELETE /communication/news/{id}/image` | Titelbild als PNG oder JPEG bis 4 MB |
| `DELETE /communication/news/{id}` | löschen |
| `GET /communication/newsletter` | `overview` (`available`, `address`, `subscribers`, `readers`, `version`, `imprint`, `issues`) und `problem`, wenn der Versand stockt |
| `POST /communication/newsletter` | `{ "subject", "text" }` an alle Abonnenten, Antwort `{ "count" }`. Ohne Mailversand oder Abonnenten: 409 |
| `POST /communication/newsletter/test` | wie eben, nur an die eigene bestätigte Adresse |
| `POST /communication/newsletter/{id}/stop` | nicht Verschicktes bleibt liegen |
| `PUT /communication/newsletter/imprint` | `{ "imprint" }`, Angaben zum Betreiber |
| `POST /communication/messages` | Nachricht ins Postfach vieler Spieler, Antwort `{ "count" }` |

- Ankündigung: `{ "text", "level", "audience", "allianceId", "rankFrom", "rankTo", "startAt", "endAt" }`, `text`
  höchstens 300 Zeichen, `level` `INFO` oder `WARNING`, `audience` `ALL`, `ALLIANCE` oder `LEVEL`.
- Neuigkeit: `title` höchstens 120, `text` höchstens 20.000 Zeichen. `published: false` speichert einen Entwurf
  bzw. zieht zurück; das Datum der ersten Veröffentlichung bleibt bei Korrekturen.
- Nachricht: `{ "title", "text", "allianceId", "level", "names" }`, `title` höchstens 100, `text` höchstens
  4000 Zeichen, `names` höchstens 200 Spielernamen. Ohne Einschränkung an alle Konten. Unbekannte Namen: 400,
  niemand betroffen: 409.

### Bewerbungen

Lesen mit `APPLICATIONS`, ändern je nach Aufruf mit `APPLICATIONS_DECIDE` oder `APPLICATIONS_FORM`. Posten, Antworten und Notizen stehen nicht im Audit-Log. Die eigene Bewerbung und die von Leuten mit gleichem oder höherem Rang fehlen in der Liste, ändern lassen sie sich auch nicht (403), außer für den Owner. `lastSeen`, `discord` und `warnings` fehlen ohne `PLAYERS_VIEW`.

| Aufruf | Wirkung |
|---|---|
| `GET /api/v1/admin/applications` | `{ "form", "applications", "keepDays" }`. Bewerbung: `id`, `userId`, `name`, `role`, `post`, `answers` (`question`, `answer`), `state` (`NEW`, `REVIEW`, `ACCEPTED`, `REJECTED`), `note`, `reply`, `createdAt`, `decidedAt`, `decidedBy`, `registeredAt`, `lastSeen`, `rankPoints`, `discord`, `warnings` |
| `PUT /api/v1/admin/applications/form` | `{ "open", "intro", "minAge", "waitDays" (0 bis 180), "posts": [{ "key", "name", "text", "open" }], "questions": [{ "key", "text", "hint", "required" }] }`, höchstens 20 Posten und 1 bis 15 Fragen |
| `PUT /api/v1/admin/applications/{id}` | `{ "review" }`: in Arbeit nehmen oder zurücksetzen. `{ "note", "noteSeen" }`: Notiz speichern, `noteSeen` ist die Notiz vor der Änderung. Steht dort inzwischen eine andere: 409 |
| `POST /api/v1/admin/applications/{id}/decision` | `{ "accept", "reply" }`: entscheiden, die Nachricht geht ins Postfach. Schon entschieden: 409. Der Teamrang ändert sich nicht |
| `DELETE /api/v1/admin/applications/{id}` | löschen |

### Tickets

Lesen mit `TICKETS`, ändern je nach Aufruf mit `TICKETS_ANSWER` oder `TICKETS_TEMPLATES`.

| Aufruf | Wirkung |
|---|---|
| `GET /tickets?q=&state=&category=&priority=&label=&assignee=&needsAnswer=&order=&page=` | 50 je Seite; `order`: `NEWEST`, `OLDEST`, `PRIORITY`; ohne `state` alle nicht erledigten, `assignee` 0 = ohne Zuständige, `needsAnswer=true` = das Team ist dran, `q` sucht in Nummer, Betreff und Spielername, ab drei Zeichen auch in den Nachrichten |
| `GET /tickets/counts` | `{ "states": Anzahl je Status, "load": { "free", "needsAnswer", "urgent", "mine" } }` |
| `GET /tickets/players/{id}` | Anfragen eines Spielers, auch erledigte |
| `GET /tickets/options` | `{ "staff": [{ "id", "name" }], "templates": [{ "id", "title", "category", "text" }], "labels": [ ], "images": 4 }` |
| `GET /tickets/{id}` | `{ "ticket", "messages", "players", "ai" }` mit `assigneeId`, `assignee` und Notizen (`kind` `NOTE`) |
| `POST /tickets/{id}/messages` | `{ "text", "note": false, "images": [ ], "then": "WAITING", "related": false }`, höchstens 4000 Zeichen; `then` setzt den Status gleich mit, `related` schickt den Text auch an alle zugehörigen Tickets (nicht bei Notizen, 400) |
| `PUT /tickets/{id}` | `{ "state", "assigneeId", "priority", "addLabel", "removeLabel", "parentId", "related": false }`, was fehlt, bleibt unverändert; `assigneeId` 0 = niemand, sonst nur Teammitglieder (400); `parentId` = Sammelticket, 0 = keins; `related` setzt `state` auch an allen offenen Tickets, die daran hängen |
| `POST /tickets/bulk` | `{ "ids": [ ], "state", "assigneeId", "priority", "addLabel", "parentId" }`, Antwort `{ "changed" }` |
| `POST /tickets/{id}/presence` | `{ "typing" }`: wer das Ticket sonst noch offen hat (`others`) und `updatedAt`. Die Seite ruft es alle paar Sekunden auf |
| `POST /tickets/images`, `GET /tickets/images/{id}` | Bild hochladen und lesen, wie bei den Spielern |
| `POST /tickets/templates`, `PUT /tickets/templates/{id}`, `DELETE /tickets/templates/{id}` | Antwortvorlagen, Recht `TICKETS_TEMPLATES` |
| `POST /tickets/{id}/players`, `DELETE /tickets/{id}/players/{userId}` | Spieler hinzufügen (`{ "name" }`) und entfernen, beides im Protokoll |

Die letzten Aufrufe mit Nummer antworten mit dem Gespräch. Eine Antwort ohne `then` ändert den Status nicht.

### Sicherheit

Lesen mit `SECURITY`, ändern je nach Aufruf mit `SECURITY_BLOCK`.

| Aufruf | Wirkung |
|---|---|
| `GET /security/suspicions` | `[{ "kind", "userId", "name", "detail" }]` |
| `GET /security/addresses` | höchstens 100 Adressen der letzten 30 Tage mit mehreren Konten oder mindestens 10 Fehlversuchen, bei IPv6 je /64 zusammengefasst: `ip`, `accounts` (`id`, `name`, `bannedUntil`), `failed`, `devices`, `lastSeen` |
| `GET /security/logins?q=&kind=&before=` | 100 Einträge, neueste zuerst: `id`, `kind`, `userId`, `player`, `ip`, `userAgent`, `createdAt`; `q`: Teil des Namens oder genaue IP |
| `GET /security/blocks` | Sperrliste: `id`, `network`, `reason`, `untilAt`, `createdBy`, `createdAt` |
| `POST /security/blocks` | `{ "network": "203.0.113.0/24", "reason": "...", "untilAt": null }`, Antwort: Liste |
| `DELETE /security/blocks/{id}` | Sperre aufheben, Antwort: Liste |

`kind` bei Anmeldungen: `REGISTER`, `LOGIN`, `FAILED`, `ADMIN`, `RESET` (neues Passwort per Code). `userId` und `player` fehlen bei Fehlversuchen
mit unbekanntem Namen. `network` ist eine Adresse oder ein Netz in CIDR-Schreibweise, höchstens `/16` (IPv4)
bzw. `/32` (IPv6); `reason` höchstens 200 Zeichen; ohne `untilAt` dauerhaft. Ungültig, zu groß oder Ende in
der Vergangenheit: 400. Eigene Adresse darin oder schon auf der Liste: 409; eine
abgelaufene Sperre wird ersetzt. Eine Sperre wirkt innerhalb weniger Sekunden: Angemeldete Spieler bekommen 401,
Anmeldung und Registrierung 403. Teammitglieder melden sich weiter an.

Auffälligkeiten sind Hinweise, sie haben keine Folgen. Die ersten vier betrachten die eigenen Einsätze der
letzten 48 Stunden ohne Großlagen und Admin-Einsätze:

| `kind` | Auslöser |
|---|---|
| `FAST` | ab 30 Einsätzen: Median bis zur Alarmierung unter 1,5 s |
| `REGULAR` | ab 30 Einsätzen: Streuung unter 10 % des Mittels |
| `SERIES` | 30 oder mehr Einsätze in einer Minute alarmiert |
| `NONSTOP` | in mindestens 44 der 48 Stunden alarmiert |
| `SHARED_IP` | Mitglied eines Verbunds mit gemeinsamer Adresse zu einem anderen Mitglied |
| `DONATIONS` | in 7 Tagen ab 100.000 Credits gespendet und mindestens 80 % der Einnahmen |

### Server und KI

Nur der Owner. Die Aufträge (`POST /server/…`) verhalten sich wie die unter [System](#system).

| Aufruf | Wirkung |
|---|---|
| `GET /server` | `version`, `startedAt`, `online`, `tasks` (wie bei System), `server` |
| `GET /server/logs/{quelle}` | `{ "text" }`, die letzten Zeilen. Quellen: `APP`, `ROUTING`, `TASK`, `INSTALL`, `IMPORT`, `NGINX` |
| `POST /server/restart` | Auftrag: Dienste neu starten |
| `GET /server/release?fresh=true` | `current`, `latest`, `newer`, `notes`, `publishedAt`, `checkedAt`; ohne `fresh` bis zu 15 Minuten alt |
| `POST /server/update` | Auftrag: neueste Version installieren. Läuft sie schon: 409 |
| `PUT /server/update/plan` | `{at}`: Termin, zu dem der Server die dann neueste Version installiert, höchstens 60 Tage voraus. Ohne `at` abgesagt. Der Termin steht in `GET /server` als `plannedAt` und für Spieler im Spielstand als `world.plannedUpdateAt` |
| `POST /server/setup` | `{ "domain": "spiel.example.de", "email": "...", "port": 80 }`: Auftrag, Server neu einrichten. Leere Domain: nur IP-Adresse |
| `POST /server/memory` | `{ "app": 4, "routing": 6 }` in GB |
| `GET /login-setup` | `discord`, `google` (anbieten), `googleId`, `hasSecret`, `redirect` (Weiterleitungs-URI für Google), `ready` (wie `logins`) |
| `PUT /login-setup` | `{ "discord", "google", "googleId", "googleSecret" }`, leeres `googleSecret` behält das gespeicherte, solange die Client-ID gleich bleibt. Es wird nie zurückgegeben |
| `GET /mail` | `active`, `host`, `port`, `security` (`TLS`, `STARTTLS`, `NONE`), `username`, `hasPassword`, `sender`, `channels` (wie `passwordReset`) |
| `PUT /mail` | `{ "host", "port", "security", "username", "password", "sender" }`, leeres `password` behält das gespeicherte, solange Server und Benutzername gleich bleiben |
| `DELETE /mail` | schaltet den Mailversand ab |
| `POST /mail/test` | `{ "to", "christmas" }` schickt eine Probe, `christmas` (`true`/`false`) wählt die Gestaltung und gilt ohne Angabe wie heute, 409 mit der Ursache, wenn das nicht geht |
| `GET /ai` | `active`, `hasKey`, `model`, `url`, `today`, `perDay`, `last` (`at`, `rating` oder `error`) |
| `POST /ai/models` | `{ "key", "url" }`: prüft den Schlüssel, Antwort Liste der Modelle |
| `PUT /ai` | `{ "key", "url", "model" }`, Antwort wie `GET /ai` |
| `DELETE /ai` | KI abschalten und Schlüssel löschen |
| `GET /ai/radio` | Funksprüche der KI: `lines` (`id`, `key` der festen Texte zum selben Anlass, `text`, `createdAt`) und `last` (`at`, `added`, `error`) |
| `POST /ai/radio` | sofort neue schreiben, ohne eingerichtete KI oder während eines anderen Laufs 409 |
| `DELETE /ai/radio/{id}` | einen Funkspruch löschen |
| `GET /speech` | echte Stimmen, wie alle `/speech` nur für `OWNER`: `active`, `model`, `voices` (Kennungen je `FEMALE`, `MALE`, `CHILD`, `CREW`), `usage` (`month` Zeichen, `clips`, `bytes`), `perMonth`, `last` (`at`, `error`) |
| `POST /speech/choices` | `{ "key" }`, leer = gespeicherter: `models` und `voices` des Kontos, 409 mit der Ursache, wenn der Schlüssel nicht gilt |
| `POST /speech/sample` | `{ "key", "model", "voice", "text" }`: Probesatz als `audio/mpeg` |
| `PUT /speech` | `{ "key", "model", "voices" }`, leerer `key` behält den gespeicherten. Antwort wie `GET /speech` |
| `DELETE /speech` | abschalten und Schlüssel löschen |
| `DELETE /speech/clips` | gespeicherte Aufnahmen löschen |
| `POST /ai/test` | `{ "text" }`, Antwort `{ "at", "rating": { "strength", "reason", "source", "questions" } }` oder `{ "at", "error" }` |
| `GET /discord` | `bot`, `login` (`secret` hinterlegt, `redirect` für das Entwicklerportal), `options`, `defaults`, `rights` (vergebbare Rechte: `key`, `label`, `team`), `grants` (Namen der Rollen für einzelne Rechte, `options.rightRoles` legt sie an), `tickets` (offene) |
| `PUT /discord/token` | `{ "token" }`: prüft den Token bei Discord, speichert ihn und verbindet den Bot |
| `PUT /discord/secret` | `{ "secret" }`: Client-Secret für das Verknüpfen mit einem Klick, leer schaltet es ab. Falsche Form: 400, ohne Bot: 409. Es wird nie zurückgegeben |
| `DELETE /discord` | Bot abschalten und Token löschen, die Einstellungen bleiben |
| `POST /discord/reconnect` | neu verbinden |
| `PUT /discord/server` | `{ "server": "…" }`: Server wählen, Kennung aus `bot.servers` |
| `PUT /discord/options` | alle Einstellungen in der Form von `options`, Fehlendes oder Falsches: 400 |
| `POST /discord/setup` | `{ "mode": "RESET", "server": "…" }`: löscht vorher alle Kanäle und Rollen, `server` muss der gewählte sein, sonst 409. `STYLE` gestaltet um und setzt die Rechte, `EXTEND` ergänzt nur. Läuft im Hintergrund |
| `GET /discord/portal` | `ping`, `members`, `linked`, `invite`, `channels` (`id`, `name`), `links`, `incidents` |
| `POST /discord/posts` | `{ "channel", "title", "text", "ping" }`: als Bot schreiben, `ping` leer, `ping:news`, `ping:updates`, `ping:events`, `ping:globals`, `ping:tiktok` oder `ping:instagram` |
| `GET /discord/tiktok` | `checkedAt`, `error`, `hint` (warum niemand benachrichtigt würde), `videos` (`id`, `title`, `link`, `createdAt`, `posted`), `channels` |
| `POST /discord/tiktok/check` | sofort nach neuen Videos sehen, Antwort wie `GET`. Meldungen aus oder Bot nicht verbunden: 409 |
| `POST /discord/tiktok/posts` | `{ "link" }`: dieses Video melden, auch ein älteres. Kein TikTok-Link: 400, kein Kanal: 409, Antwort wie `GET` |
| `GET /discord/restore` | Mitglieder zurückholen: `on` (das Spiel fragt nach der Erlaubnis), `linked`, `allowed`, `server`, `problem` (warum es gerade nicht geht), `run` (letzter Lauf: `server`, `startedAt`, `finishedAt`, `stopped`, `open`, `joined`, `present`, `revoked`, `banned`, `full`, `failed`) |
| `POST /discord/restore` | `{ "server": "…" }`: alle mit Erlaubnis auf den gewählten Server holen, zur Bestätigung dessen Name. Falscher Name: 400, läuft schon oder geht gerade nicht: 409. Läuft im Hintergrund, Antwort wie `GET` |
| `DELETE /discord/restore` | anhalten, läuft nichts: 409. Antwort wie `GET` |
| `GET /discord/away` | Erinnerung nach einer Pause: `waiting`, `reminded`, `back`, `closed` (kam nicht an, etwa keine Direktnachrichten erlaubt oder Discord verlassen), `off` (abgeschaltet) |
| `POST /discord/away/test` | Erinnerung zur Probe an das eigene Discord-Konto. Nicht verknüpft oder von Discord abgelehnt: 409 |
| `GET /discord/codes` | Wochencodes: `nextAt` (dann kommt der nächste, fehlt, wenn zurzeit keiner kommen kann), `hint` (warum keiner kommt oder niemand benachrichtigt würde), `codes` (die letzten 12 mit `id`, `code`, `credits`, `postedAt`, `uses`) |
| `POST /discord/codes` | sofort einen neuen Wochencode auf Discord stellen, der bisherige gilt dann nicht mehr. Abgeschaltet, kein Kanal, Bot nicht verbunden oder von Discord abgelehnt: 409. Antwort wie `GET` |
| `GET /discord/art` | Emojis und Sticker, die der Bot hochlädt: `emojis` und `stickers` je mit `on`, `done`, `all`, `missing` (auf Discord gelöscht), `full` (kein Platz mehr frei), dazu `working`, `checkedAt` und `notes` (was zuletzt geschah, auch am Serverprofil) |
| `POST /discord/art` | Fehlendes sofort hochladen, auch Gelöschtes. Bot nicht verbunden, noch beschäftigt oder beides abgeschaltet: 409. Läuft im Hintergrund, Antwort wie `GET` |
| `GET /discord/art/emojis` | alle Emojis des Bots: `name`, `file`, `moving`, `there` (auf dem Server), `gone` (dort gelöscht), `replaces` (normale Emojis, an deren Stelle der Bot es schreibt) |
| `GET /discord/art/emojis/{file}` | Bild dazu als PNG oder GIF. Nicht in der Liste: 404 |
| `GET /discord/instagram` | `account` (fehlt ohne Verbindung), `expiresAt` (bis dahin gilt der Schlüssel, fehlt, wenn er nicht abläuft), `renews` (der Server verlängert ihn vorher), `checkedAt`, `error`, `hint`, `posts` (`id`, `title`, `link`, `createdAt`, `posted`), `channels` |
| `PUT /discord/instagram/token` | `{ "token" }`: prüft den Zugangsschlüssel bei Instagram und speichert ihn. Falsche Form: 400, von Instagram abgelehnt: 409. Er wird nie zurückgegeben, Antwort wie `GET` |
| `DELETE /discord/instagram/token` | trennen und Schlüssel löschen, Antwort wie `GET` |
| `POST /discord/instagram/check` | sofort nach neuen Beiträgen sehen, Antwort wie `GET`. Nicht verbunden oder Meldungen aus: 409 |
| `POST /discord/instagram/posts` | `{ "id" }`: diesen Beitrag aus der Liste melden, auch einen älteren. Nicht mehr in der Liste: 404, Antwort wie `GET` |
| `GET /discord/giveaways` | Gewinnspiele, neueste zuerst: `id`, `title`, `text`, `credits`, `booster`, `winners`, `createdBy`, `createdAt`, `endsAt`, `endedAt`, `cancelled`, `entries`, `won` (Namen) |
| `POST /discord/giveaways` | `{ "title", "text", "credits", "booster", "winners", "endsAt" }`: starten, `booster` wie beim Vergeben oder weglassen. Ohne Preis: 400, ohne Kanal: 409, Antwort wie `GET` |
| `DELETE /discord/giveaways/{id}` | absagen, niemand gewinnt. Schon vorbei: 409, Antwort wie `GET` |
| `GET /discord/questions` | die letzten 200 Fragen an die KI, neueste zuerst: `id`, `name`, `question`, `answer` und `sure` (fehlen ohne Antwort), `helpful` (fehlt ohne Bewertung), `createdAt` |
| `POST /discord/questions/trial` | `{ "question" }`: Probe, erscheint nicht auf Discord. Antwort: `answer`, `sure`, `sources` (verwendetes Wissen). Kein Schlüssel oder keine Antwort der KI: 409 |
| `DELETE /discord/questions/{id}` | Frage aus der Liste löschen, Antwort wie `GET` |
| `DELETE /discord/links/{spieler}` | Verknüpfung lösen, Antwort wie `GET /discord/portal` |
| `DELETE /discord/incidents/{id}` | Eintrag der Moderation löschen, Antwort wie `GET /discord/portal` |
| `GET /server/usage?days=1` | `now`, `samples` (Mittelwerte, höchstens rund 300), `tables` (`name`, `size`); 1 bis 90 Tage. Je Messung `at`, `cpu` (Prozent), `memory`, `memoryTotal`, `heap`, `heapMax`, `disk`, `diskTotal`, `database` in Byte |
| `POST /server/clean` | Speicher des Spiels aufräumen, Antwort: neue Messung |

- `server`: `services` (Zustand laut systemd), `domain`, `email`, `port`, `tls`, `certificateUntil`, `osmUrl`, `ramGb`,
  `appHeap`, `routingHeap`, `memory` (Byte je Dienst), `diskFree`, `diskTotal`. Fehlt, wenn der Server keine Auskunft gibt.
- `key` leer: der gespeicherte Schlüssel, nur bei unveränderter `url` (sonst 400). Keine Antwort enthält ihn. Lehnt der
  Anbieter ab oder ist er nicht erreichbar: 409.
- `bot`: `status` (`OFF`, `CONNECTING`, `ONLINE`, `ERROR`), `error`, `name`, `invite` (Link), `content` (darf Texte lesen),
  `members` (erfährt von Beitritten), `missing` (fehlende Rechte),
  `servers`, `server`, `ready` (eingerichtet), `running` und `progress` der Einrichtung. Keine Antwort enthält den Token.
  Lehnt Discord ihn ab: 400, nicht erreichbar: 409. Wo nichts anderes steht, antworten die Aufrufe unter `/discord` wie `GET /discord`.

### System

Lesen mit `SYSTEM`, ändern je nach Aufruf mit `SYSTEM_SETTINGS`, `SYSTEM_MAINTENANCE`, `SYSTEM_JOBS` oder `SYSTEM_BACKUP`; `restore`, `reset` und `routing` nur der Owner.

| Aufruf | Wirkung |
|---|---|
| `GET /system` | `settings`, `maintenance`, `routing`, `jobs`, `stuck`, `tasks`, `resetParts` (`key`, `label`, `includes`) |
| `PUT /system/settings` | wie `PUT /economy` |
| `POST /system/maintenance` | `{ "enabled": true, "at": "..." }`, Antwort `{ "enabled", "at" }` |
| `POST /system/jobs/restart` | überfällige und gescheiterte Jobs neu starten, Antwort `{ "count" }` |
| `POST /system/backup` | Auftrag: Backup |
| `POST /system/restore` | `{ "name": "db-2026-12-23_041700.dump", "confirm": "db-2026-12-23_041700.dump" }` |
| `POST /system/reset` | `{ "parts": ["missions"], "confirm": "LÖSCHEN" }`: Hard-Reset, Teile aus `resetParts` |
| `POST /system/routing` | Auftrag: Straßendaten neu importieren, optional `{ "url": "https://download.geofabrik.de/…-latest.osm.pbf" }` für ein anderes Gebiet |

- `maintenance`: ohne `at` sofort an bzw. aus; `enabled: true` mit `at` plant den Beginn (höchstens 30 Tage,
  sonst 400; schon an: 409). `enabled: false` hebt auch eine Planung auf.
- `routing`: `{ "available", "dataDate" }`. `jobs`: je Art `type`, `count`, `overdue`, `failed`, `next`.
  `stuck`: höchstens 50 mit `id`, `type`, `refId`, `runAt`, `attempts`, `error`.
- `tasks`: `{ "available", "busy", "waiting", "status": { "task", "state", "message", "startedAt", "finishedAt",
  "backups": [{ "name", "size", "createdAt" }] } }`, `state` `RUNNING`, `DONE` oder `FAILED`.
  `busy`: zurzeit geht kein neuer Auftrag.
- `backup`, `restore`, `reset`, `routing` legen nur einen [Auftrag](architektur.md#aufträge-an-den-server) ab (200 ohne
  Inhalt), den Stand liefert `GET /system`. Nicht eingerichtet oder es läuft schon eine Aufgabe: 409.
  Unbekanntes Backup: 404, `confirm` ungleich `name`: 400.

| Schlüssel für `system/settings` | erlaubte Werte |
|---|---|
| `system.registrationOpen` | `true`, `false` |
| `updates.nightly` | `true`, `false`: fertige Updates nachts von selbst installieren |
| `updates.hour` | 0 bis 23, Stunde deutscher Zeit |
| `updates.finishMissions` | `true` oder `false`: beim ersten Start einer neuen Version einmal alle offenen Einsätze beenden, außer Großlagen eines Verbunds und globalen Lagen, vergütet wird die geleistete Arbeit |
| `updates.enrouteShare` | 0 bis 100, Mindestvergütung in Prozent, sobald ein Fahrzeug alarmiert ist |
| `updates.noticeMinutes` | 0 bis 1440, so lange vorher sehen die Spieler ein geplantes Update, 0 = nie |
| `economy.startCredits` | 0 bis 1.000.000.000 |
| `economy.discordLinkCredits` | 0 bis 1.000.000.000, 0 = keine Belohnung |
| `economy.newsletterCredits` / `newsletter.keepHours` | 0 bis 1.000.000.000 / 0 bis 8760, 0 = keine Belohnung / keine Frist |
| `creator.asks` | 0 bis 20, 0 = nie fragen |
| `discord.reminderDays` | 0 bis 365, 0 = nie erinnern |
| `discord.staffAccess` | 0 oder 1, Teamränge mit Ticketrecht sehen auch auf Discord Tickets und Protokolle |
| `newsletter.updates`, `newsletter.events`, `newsletter.news` | `true`, `false` |
| `newsletter.updateHours` / `newsletter.perMinute` | 0 bis 720 / 1 bis 200 |
| `game.freeStations` / `game.maxSpeed` | 0 bis 10 / 1 bis 10 |
| `speed.departGap` | 0 bis 30, Sekunden zwischen zwei Abfahrten |
| `missions.workFactor`, `routing.speedFactor` / `routing.emergencyFactor` | 0,25 bis 10 / 1 bis 3 |
| `missions.radiusMeters` | 1000 bis 50.000 |
| `missions.expireHours` / `missions.sharedExpireHours` / `missions.activeMinutes` | 1 bis 168 / 1 bis 336 / 1 bis 1440 |
| `missions.maxRoadKm` | 10 bis 250 |
| `turnout.containerSeconds` | 0 bis 300 |
| `turnout.prealertMinutes` | 0 bis 15 |
| `transport.doctorSeconds` / `transport.handoverSeconds` | 0 bis 600 / 1 bis 3600 |
| `transport.bedMinutes`, `transport.cellMinutes` | 1 bis 10.000 |
| `transport.escort` | Wahrheitswert |
| `patients.worsenMinutes`, `patients.farMinutes` | 1 bis 1440 |
| `patients.childShare` | 0 bis 100 |
| `radio.ai` / `radio.aiHours` / `radio.aiShare` / `radio.aiKeep` | Schalter / 1 bis 168 / 0 bis 100 / 5 bis 200 |
| `alliance.maxMembers` | 2 bis 500 |
| `alliance.ownerShare` | 0 bis 1 |
| `alliance.missionKm` | 0 bis 2.000 km, 0 = alle. Freigegebene Einsätze anderer blendet die Oberfläche darüber aus |
| `alliance.thwMissionKm` | 0 bis 2.000 km, 0 = alle. Dasselbe für THW-Einsätze bei Spielern mit einem THW-Gebäude |
| `alliance.maxMajors` / `alliance.majorMinMembers` | 1 bis 10 / 1 bis 50 |
| `alliance.majorCooldownMinutes` | 0 bis 10.080 |
| `alliance.event…` | [Verbandsevents](#verbandsevents), Preis `alliance.eventCostPerMinute` |
| `map.south`, `map.north` / `map.west`, `map.east` | 47 bis 56 / 5 bis 16; Süden unter Norden, Westen unter Osten |
| `stats.responseMinutes` | 1 bis 60 |
| `night.from`, `night.to` | 0 bis 23, gleiche Werte = keine Nacht |
| `night.speedFactor` / `night.missionsFactor` | 0,5 bis 2 / 0,1 bis 3 |
| `volunteer.turnoutMinSeconds`, `volunteer.turnoutMaxSeconds`, `volunteer.dutyMinSeconds`, `volunteer.dutyMaxSeconds` | 0 bis 900 |
| `turnout.fireMinSeconds`, `turnout.fireMaxSeconds`, ebenso `ems`, `police`, `other` | 0 bis 900 |
| `volunteer.available`, `volunteer.redLights` | 0 bis 1 |
| `volunteer.minBreathing` | 0 bis 9 |
| `volunteer.watchHours` | 0 bis 168, 0 = kein Führungsdienst |
| `volunteer.pauseMinutes` | 1 bis 120 |
| `volunteer.switchHours` | 0 bis 720 |
| `feature.chat`, `feature.allianceBuildings`, `feature.allianceMap`, `feature.majorMissions`, `feature.allianceEvents`, `feature.tickets`, `feature.emergencyCalls`, `feature.crewCalls`, `feature.radioVoice`, `feature.phoneVoice`, `feature.practice` | `true`, `false` |
| `speech.monthlyCharacters` (0 bis 50 Millionen), `speech.perPlayerDay` (1 bis 5000), `speech.keepDays` (1 bis 3650) | Zahl |

### Texte, Funkrufnamen und Symbole

Lesen mit `CONTENT`, ändern je nach Aufruf mit `CONTENT_EDIT`, `CONTENT_TEXTS`, `CONTENT_VIDEOS` oder `CONTENT_SCHOOLS`.

| Aufruf | Wirkung |
|---|---|
| `GET /texts` | `[{ "key", "label", "placeholder", "maxLength", "optional", "values" }]` |
| `PUT /texts/{key}` | `{ "values": [ ] }`, höchstens 2000; Antwort: alle Listen |
| `GET /callsigns` | `{ "schemes": [{ "key", "name", "patterns", "codes", "words" }], "standards" }`. `words`: je Bereich `[{ "place", "word", "lat", "lon" }]`. `codes`: Kennung je Fahrzeugtyp, `standards`: dasselbe je Land, wie es mitgeliefert wird |
| `PUT /callsigns/{key}` | `{ "patterns": { "fire", "ems", "police", "thw", "water", "mountain", "sea", "seg", "air", "police-air" … }, "codes": { "hlf-20": "49/1" }, "words": { "police": [{ "place": "Hannover", "word": "Hanno" }] } }`, alle Muster Pflicht. Ohne `words` bleiben die Kennwörter, wie sie sind. Je Bereich höchstens 300, ein Kennwort hat höchstens 30 Zeichen, ohne `lat` und `lon` sucht der Server den Ort. Ein Fahrzeugtyp ohne Eintrag in `codes` nimmt seine allgemeine Kennung. Antwort wie `GET` |
| `POST /callsigns/renumber` | vergibt automatische Namen aller Spieler neu, selbst geschriebene bleiben. Antwort: `{ "changed": 120 }` |
| `GET /icons` | `[{ "id", "ref", "name", "used", "createdAt" }]` |
| `POST /icons?name=` | Bild als Anfragekörper, `Content-Type` `image/png` oder `image/jpeg`; Antwort: Liste |
| `DELETE /icons/{id}` | nur unbenutzte Symbole (409); Antwort: Liste |
| `GET /video`, `DELETE /video` | Video für das Fenster über der Karte: `video`, `maxBytes`, `partBytes`. Löschen |
| `POST /video?name=&bytes=` | neues Video beginnen, Antwort: `{ "id" }` |
| `POST /video/{id}/parts?offset=` | nächster Teil als `application/octet-stream`, höchstens `partBytes`. `offset` ist, was schon da ist, sonst 409 |
| `POST /video/{id}/finish` | prüfen und statt des bisherigen zeigen |
| `GET /video/players` | Speicher der Spieler: `bytes`, `maxBytes`, `players` mit `userId`, `name`, `files`, `bytes`, `links` |
| `GET /video/players/{userId}` | Namen und Größe seiner Videos und seine YouTube-Links, nicht den Inhalt der Dateien |
| `DELETE /video/players/{userId}/{id}`, `DELETE /video/players/{userId}` | eines oder alle löschen |

| `key` | Zeichen je Eintrag | Platzhalter | darf leer sein |
|---|---|---|---|
| `texts.reports` | 300 | | ja |
| `texts.ticketLabels` | 30 | | ja |
| `texts.radio.accepted`, `.arrived`, `.aborted`, `.finished`, `.handedOver` | 150 | | nein |
| `texts.radio.escalated`, `.callWrong` | 150 | `{lage}` | nein |
| `texts.radio.reinforcement` | 150 | `{kräfte}` | nein |
| `texts.call.location` | 200 | `{ort}` | nein |
| `texts.call.injured` | 200 | `{anzahl}` | nein |
| `texts.call.nobody`, `texts.call.unknown` | 200 | | nein |
| `texts.talk.call`, `.confirm` | 150 | `{rufname}` | nein |
| `texts.talk.report`, `.repeat` | 150 | `{lage}` | nein |
| `texts.talk.answer` | 150 | | nein |
| `texts.crew.arrival`, `.missing` | 250 | `{kräfte}`, auch `{rufname}` und `{ort}` | nein |
| `texts.crew.right`, `.vague`, `.wrong` | 200 | | nein |
| `tutorial.sites` | 100 | Zeile „Name; Breite; Länge“ | nein |
| `texts.firstNames`, `texts.childFirstNames`, `texts.lastNames` | 30 | | nein |

- Funkrufnamen: je Organisation genau ein Muster mit höchstens 80 Zeichen und dem Platzhalter `{nr}` oder `{ov}`. Mit `{ov}` sind die Namen
  über alle Spieler eindeutig, es ist die Nummer des Standorts am Ort samt Schrägstrich, beim ersten leer. Weitere:
  `{ort}`, `{wache}`, `{kennung}`, `{typ}`. `{wache:2}` und `{nr:2}` füllen mit Nullen auf (1 bis 4).
- Symbole: `name` 1 bis 60 Zeichen, höchstens 1 MB und 2048 × 2048 Pixel. Der Server berechnet das Bild neu
  als quadratisches PNG mit höchstens 96 Pixeln Kantenlänge. SVG ist nicht erlaubt. `ref` (`img:{id}`) gehört
  ins Feld `icon` eines Fahrzeug- oder Gebäudetyps.
