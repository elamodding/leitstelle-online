# WebSocket-Ereignisse

Stand: Version 0.9.3.

## Verbindung

- Endpunkt `/ws`, Protokoll STOMP über WebSocket (`wss://` bei TLS).
- Anmeldung über das Sitzungs-Cookie `LLSESSION`. Ohne Sitzung antwortet der Server mit 401.
- Nur Verbindungen derselben Herkunft sind erlaubt.
- Heartbeats alle 15 Sekunden in beide Richtungen.
- Der Client darf nur abonnieren. `SEND` und Abonnements anderer Ziele werden abgewiesen. Aktionen laufen
  über die [REST-API](api.md).
- Der Server prüft offene Verbindungen alle 10 Sekunden und trennt sie mit Code 1008 (Policy Violation),
  wenn das Konto gesperrt ist oder nicht mehr existiert oder Passwort bzw. Rolle seit der Anmeldung geändert
  wurden. Eine Sperre durch die Moderation zählt dazu.
- Von einer [gesperrten IP-Adresse](api.md#sicherheit) wird der Aufbau von `/ws` mit 401 abgewiesen
  (Teammitglieder ausgenommen). Bestehende Verbindungen bleiben bis zum nächsten Verbindungsaufbau offen; die
  REST-Aufrufe dieses Anschlusses antworten nach wenigen Sekunden mit 401.

## Kanäle

| Ziel | Inhalt |
|---|---|
| `/user/queue/state` | eigene Änderungen und die des Verbunds |
| `/topic/global` | Meldungen an alle (`maintenance`, `catalog.changed`, `world.changed`, `graphics.changed`) |
| `/topic/admin` | [Lage für den Live-Leitstand](#topicadmin), nur Team |

## Umschlag

```json
{ "type": "mission.updated", "at": "2026-01-10T12:00:00Z", "data": { } }
```

`at` ist der Sendezeitpunkt. Nachrichten werden erst nach dem Commit der Änderung gesendet und enthalten den
dann aktuellen Datensatz.

## Ereignistypen

| `type` | Kanal | `data` |
|---|---|---|
| `mission.created` | persönlich | Einsatz (wie im Snapshot) |
| `mission.updated` | persönlich | Einsatz |
| `mission.shared` | persönlich | Einsatz, der gerade für den Verbund freigegeben wurde |
| `mission.withdrawn` | persönlich | `{ "id": 21 }`; der Besitzer hat den Verbund verlassen |
| `mission.finished` | persönlich | `{ "id": 21, "success": true, "credits": 800 }`; `credits` ist der eigene Anteil vor der Verbundsabgabe (ohne Beteiligung 0), `success: false` = abgelaufen oder abgebrochen |
| `vehicle.status` | persönlich | Fahrzeug ohne Route |
| `vehicle.route` | persönlich | Fahrzeug mit `route`, `departAt`, `arriveAt` |
| `building.updated` | persönlich | Gebäude (nach Neubau, Beginn und Ende von Bauarbeiten, Fahrzeugkauf und Verlegung, bei Änderungen an Personal, Besatzung, Dienst oder Lehrgängen, wenn Betten oder Zellen belegt oder frei werden, bei Personalwerbung und Wechsel der Besetzung, bei der Anfahrt der Freiwilligen und wenn ein Dienst beginnt oder endet) |
| `construction.finished` | persönlich | `{ "buildingId": 3, "building": "Wache 1", "work": "Ausbaustufe 2" }`; ohne `work` ist das Gebäude selbst fertig |
| `campaign.finished` | persönlich | `{ "buildingId": 3, "building": "Wache 1", "joined": 6, "noSpace": false }`; `noSpace`: Für weitere Leute fehlte der Platz |
| `course.finished` | persönlich | `{ "id": 4, "training": "Gefahrgut", "participants": 3, "followUp": "Zugführer", "problem": "kein Lehrsaal ist frei" }`; `training` ist der Name des Lehrgangs, `followUp` der des Folgelehrgangs, der jetzt beginnt, `problem` der Grund, warum jemand trotz gewähltem Folgelehrgang heimfährt |
| `crew.call` | persönlich | [Einzelruf](api.md#einzelruf) in seinem neuen Stand |
| `alliance.schools` | persönlich | `{}`; Schulen oder Lehrgänge im Verbund geändert, `GET /api/v1/alliance/schools` neu laden |
| `aao.updated` | persönlich | alle AAO-Vorlagen in ihrer Reihenfolge (wie `aao` im Snapshot) |
| `aao.shared` | persönlich | `{}`; im Verbund oder unter den Freunden hat sich eine freigegebene Vorlage geändert, `GET /api/v1/aao/shared` neu laden |
| `radio.message` | persönlich | Funkmeldung; mit `handled: true` ist sie erledigt |
| `credits.changed` | persönlich | `{ "transactionId": 12, "credits": 59000, "rankPoints": 12000, "amount": -11000, "reason": "..." }`; `credits` ist der neue Stand |
| `rank.reached` | persönlich | `{ "rankId": 6, "reward": 5000 }`; erreichter Rang aus `world.ranks` und Summe der Prämien |
| `alliance.vehicle` | persönlich | Fahrzeug eines anderen Mitglieds, die Strecke mit höchstens 500 Stützpunkten. Außerhalb von Einsätzen des Verbunds ohne Besatzung, Ausbildungen, Dienstzeit, Ausrüstung und Einsätze |
| `alliance.building` | persönlich | neues oder geändertes Gebäude eines anderen Mitglieds: `{ id, userId, typeId, name, lat, lon }` |
| `alliance.buildingRemoved` | persönlich | `{ "id": 12 }` |
| `alliance.updated` | persönlich | eigener Verbund (wie `GET /api/v1/alliance`, je Mitglied mit seinen Rechten) |
| `alliance.treasury` | persönlich | `{ "version": 9, "treasury": 12240 }` |
| `sounds.changed` | persönlich | `{}`; das gewählte Soundpack hat sich geändert, `GET /api/v1/sounds/active` neu laden |
| `graphics.changed` | persönlich, global | `{ "everyone": false }`; Gestaltung im eigenen Verbund geändert, `GET /api/v1/graphics/designs` neu laden. An alle mit `true`, wenn sich ein Pack der Galerie geändert hat oder verschwunden ist |
| `alliance.membership` | persönlich | `{}`; man ist beigetreten oder gehört keinem Verbund mehr an, Snapshot neu laden |
| `alliance.requests` | persönlich | eigene Bewerbungen und Einladungen |
| `alliance.radio` | persönlich | Funkmeldung eines anderen Mitglieds, nur bei eingeschaltetem Verbundsfunk |
| `chat.message` | persönlich | Chatnachricht; `deleted: true` mit leerem `text`, wenn sie gelöscht wurde; `fromDiscord: true`, wenn sie auf Discord geschrieben wurde |
| `me.updated` | persönlich | Profil (z. B. nach Änderung der Spielgeschwindigkeit oder der Einstellungen) |
| `mission.deleted` | persönlich | `{ "id": 21 }`; vom Team gelöscht |
| `state.reset` | persönlich | `{}`; Snapshot neu laden (Gebäude verlegt oder gelöscht, Fahrzeug gelöscht) |
| `moderation.waiting` | persönlich, nur Team: bei Meldungen mit dem Recht `MODERATION_REPORTS`, bei Grafiken, Tönen und Einsätzen `MODERATION_REVIEW`, bei Bewerbungen `APPLICATIONS_DECIDE` | `{ "text": "Grafikpack gemeldet: …" }`; Neues zum Prüfen |
| `admin.notice` | persönlich | `{ "text": "..." }`; Banner des Teams |
| `application.changed` | persönlich | `{}`; die eigene [Bewerbung für das Team](api.md#bewerbungen-für-das-team) hat einen neuen Stand, `GET /api/v1/team-applications` neu laden |
| `device.question` | persönlich | `{}`; das Team fragt noch einmal nach technischen Daten, `POST /api/v1/me/device-data/question?team=true` aufrufen, sobald kein Fenster offen ist, ebenso nach jedem Verbinden |
| `inbox.updated` | persönlich | `{ "unread": 2 }`; Nachricht neu, gelesen oder gelöscht |
| `staging.updated` | persönlich, beim globalen alle | ein [Bereitstellungsraum](api.md#bereitstellungsräume), neu, angekündigt, umbenannt oder eben geöffnet |
| `staging.announced` | alle | der [Bereitstellungsraum](api.md#bereitstellungsräume): Ab jetzt sammeln sich alle für die nächste geplante globale Lage, einmal je Lage, auch wenn der Raum schon offen war |
| `staging.removed` | persönlich, beim globalen alle | `{ "id" }`: aufgelöst |
| `staging.vehicles` | alle | `{ "id" }`: im globalen Raum hat sich ein Fahrzeug bewegt, höchstens einmal je Sekunde. Wer ihn offen hat, lädt die Liste nach |
| `globalSchool.updated` | alle | eine [globale Schule](api.md#globale-schulen) nach einer Änderung, An- oder Abmeldung oder einem neuen Termin |
| `globalSchool.removed` | alle | `{ "id" }`: abgerissen oder geschlossen |
| `events.updated` | persönlich | eigene [Events](api.md#events) (wie `world.events`), nach einem gezählten Einsatz und nach dem Abholen der Belohnung |
| `rewards.updated` | persönlich | eigene [Belohnungen und Booster](api.md#belohnungen-und-booster) (wie `world.rewards`), nach dem Abholen, wenn ein Booster dazukommt, startet oder beendet wird, bei Verbandsboostern an alle Mitglieder. Das Ablaufen meldet der Server nicht, es ergibt sich aus `endsAt` |
| `quests.changed` | persönlich | `{}`; Fortschritt oder Abholung bei den [Missionen](api.md#missionen), der Client lädt sie neu |
| `ticket.updated` | persönlich | `{ "id": 8, "unread": 1 }`; Ticket `id` neu, beantwortet, geändert oder gelesen, `unread` = Tickets mit ungelesener Antwort |
| `traffic.updated` | alle | Liste der Staus und Sperrungen, bei jeder Änderung |
| `patrols.updated` | persönlich | eigene [Strecken und Streifen](api.md#eigene-einsätze-und-streifen) |
| `containers.updated` | persönlich | eigene [abgesetzte Abrollbehälter](api.md#abgesetzte-abrollbehälter) |
| `notes.updated` | persönlich | `{ "notes", "ignored" }`: private Notizen und ausgeblendete Spieler |
| `board.changed` | alle Mitglieder des Verbunds | `{}`: Termine, Umfragen oder Forum geändert, wer sie offen hat, lädt nach |
| `friends.changed` | persönlich | `{ "request" }`: Name bei einer neuen Anfrage, sonst leer |
| `medals.earned` | persönlich | `{ "names", "credits" }`: neue Auszeichnungen |
| `clinic.changed` | persönlich, bei Kliniken des Verbunds an alle Mitglieder | `{ "id", "trips" }`: In dieser Klinik hat sich etwas geändert. `trips`: Auch Verlegungen sind betroffen, die Karte lädt [`GET /api/v1/clinics`](api.md#kliniken) neu |
| `mission.board` | wer den Einsatz sieht | Kurzfassung der [Lagetafel](api.md#lagetafel) nach Änderungen, je Einsatz höchstens einmal je Sekunde: `{ "missionId", "rate", "tasks" }`. Wer sie offen hat, lädt sie neu |
| `list.changed` | persönlich | `{ "list": "sites" \| "market" \| "bank" \| "blueprints" \| "plans" \| "funds" }`: vorgeplante Wachen, Fahrzeugmarkt, Bank, Baupläne, [Ausgaben der Verbundskasse](api.md#ausgaben-der-verbundskasse) oder [Einsatzplanung](api.md#einsatzplanung) neu laden |
| `deck.changed` | persönlich | `{}`; ein Stream Deck wurde verbunden oder getrennt |
| `deck.command` | persönlich | `{ "tab", "action", "value" }`: Tastendruck am [Stream Deck](api.md#stream-deck). Nur das Fenster mit dieser Kennung führt ihn aus |
| `maintenance` | `/topic/global` | `{ "enabled": true }` |
| `catalog.changed` | `/topic/global` | `{}`; Inhalte geändert, Snapshot neu laden |
| `world.changed` | `/topic/global`, nach dem Verknüpfen mit Discord oder dem Lösen persönlich | `{}`; [`GET /api/v1/world`](api.md#get-apiv1world) neu laden |

`world.changed` folgt auf geänderte Spieleinstellungen, Ränge, Textlisten, Ankündigungen, Neuigkeiten, Events, besondere
Belohnungen und Wartungspläne, auf Booster für alle Spieler, auf einen neuen Wochencode auf Discord, auch wenn ein Event oder eine Ankündigung zeitgesteuert beginnt oder endet. Der Inhalt hängt vom
Spieler ab (Zielgruppen), deshalb ist `data` leer. Interne Notizen an Tickets lösen kein `ticket.updated` aus.

`mission.updated` folgt unter anderem auf Alarmierung, Rückalarmierung, Ankunft, Eskalation, Nachforderung und
Rückmeldung, außerdem auf Versorgung, Transport und Übergabe von Patienten und Gefangenen (`persons` im
Einsatz). Eigene Ereignistypen für Eskalation, Nachforderung und Rückmeldung gibt es nicht: Die Nachricht
enthält den ganzen Einsatz samt `reports`. Auch Fragen und Einstufung eines [Notrufs](api.md#notruf) kommen so an; beim
Eintreffen des ersten Fahrzeugs fehlt `call`, und der Einsatz zeigt die wahre Lage. Der Client erkennt eine Eskalation am geänderten `keyword` und zeigt
dann einen Hinweis (mit Signalton, falls eingeschaltet). Ist ein Fahrzeug vor Ort, kommt bei Eskalation und
Nachforderung zusätzlich `radio.message`.

`radio.message` wird für eine vorhandene `id` erneut gesendet, wenn ein Sprechwunsch erledigt ist
(`handled: true`): Der Client entfernt die Meldung dann aus dem Funk.

Für Personal gibt es keinen eigenen Ereignistyp: Die Liste steht nicht im Snapshot, `GET /api/v1/personnel`
liefert den aktuellen Stand. Änderungen daran meldet `building.updated`. Ändern sich Besatzung oder Status
eines Fahrzeugs, kommt zusätzlich `vehicle.status`.

Die Objekte sind in [api.md](api.md) beschrieben. `vehicle.status` und `vehicle.route` sind gleich aufgebaut.
Bei `maintenance` bleibt die Verbindung bestehen; die REST-API antwortet Spielern dann mit 503.

## Verbundsereignisse

Ereignisse eines Verbunds gehen einzeln an jedes Mitglied über `/user/queue/state`, ein gemeinsames Topic gibt
es nicht.

- `mission.created`, `mission.updated` und `mission.finished` freigegebener Einsätze und Großlagen erhalten alle
  Mitglieder, `mission.finished` außerdem jeder, der einen Anteil bekommt.
- `building.updated` für Verbundsgebäude erhalten alle Mitglieder.
- `chat.message` erhalten alle Mitglieder, beim Flüstern nur die beiden Beteiligten.
- `alliance.radio` überträgt alle Funkmeldungen der anderen, nicht nur die zu gemeinsamen Einsätzen.
- Für ein Fahrzeug, das einen Einsatz verlässt, kommt kein `alliance.vehicle`. Maßgeblich ist `vehicleIds` des
  Einsatzes: Der Client zeigt fremde Fahrzeuge nur, solange sie dort stehen. Nach `mission.shared` werden die
  schon zugeordneten Fahrzeuge nachgeliefert.

## Globale Großschadenslagen

`mission.created`, `mission.updated`, `mission.finished`, `mission.deleted` und `alliance.vehicle` zu einer globalen Lage (`global: true`)
gehen an alle über `/topic/global`. `alliance.vehicle` enthält dort auch eigene Fahrzeuge, der Client übergeht sie. Dienstzeit
und Folgeeinsätze fehlen, die Route hat höchstens 120 Punkte. `mission.finished`
trägt `credits: 0` und in `rewarded` die Nummern der Beteiligten. Diese bekommen das Ereignis zusätzlich persönlich mit ihrem Anteil.

## `/topic/admin`

Abonnement nur mit Teamrolle, in der Sitzung bestätigtem zweiten Faktor (höchstens 12 Stunden alt) und Recht
`LIVE_VIEW`. Sonst wird es abgewiesen. Der Stand der Bestätigung wird beim Verbindungsaufbau übernommen: Nach
`session/verify` ist eine neue Verbindung nötig. Der Server trennt Verbindungen mit diesem Abonnement, sobald das
Teammitglied den Admin-Bereich verlässt (`DELETE /admin/session`), und spätestens nach zehn Sekunden, wenn die
Bestätigung abläuft oder sich Rolle, Rechte oder Passwort ändern.

Nachrichten entstehen nur, solange jemand abonniert hat. Anfangsstand: `GET /api/v1/admin/live`.

| `type` | `data` |
|---|---|
| `mission` | `id`, `version`, `userId`, `owner`, `allianceId`, `allianceTag`, `major`, `global`, `special`, `org`, `keyword`, `address`, `lat`, `lon`, `credits`, `working`, `enroute`, `onSite`, `createdAt` |
| `mission.removed` | `{ "id": 21 }`; beendet oder gelöscht |
| `vehicle` | `id`, `version`, `userId`, `owner`, `allianceId`, `callsign`, `typeId`, `status`, `missionId`, `route` (auf 60 Punkte ausgedünnt), `departAt`, `arriveAt`, `lat`, `lon` |

Fahrzeuge in Status 2 oder 6 verschwinden von der Karte.

## Versionsregel

Einsätze, Fahrzeuge (auch fremde) und der Verbund tragen `version`. Der Client übernimmt einen Datensatz nur, wenn seine Version nicht
kleiner als die vorhandene ist. Nach `mission.finished` werden weitere Meldungen zu diesem Einsatz ignoriert.
Funkmeldungen werden anhand der `id` nur einmal eingetragen und bei `handled: true` entfernt. Offene
Sprechwünsche bleiben auch über die Grenze von 50 Meldungen hinaus stehen. Der Client behält höchstens 200 Chatnachrichten.
Gebäude, AAO-Vorlagen, Profil und Credits haben keine
Version; die zuletzt empfangene Nachricht gilt.

## Reconnect-Ablauf

Umsetzung in `frontend/src/game.ts` und `frontend/src/lib/live.ts`:

1. Beim Start lädt der Client `GET /api/v1/config` und `GET /api/v1/state`, dann öffnet er den WebSocket.
2. Nach jedem Verbindungsaufbau abonniert er beide Spielerkanäle und puffert eingehende Ereignisse.
3. Nach 200 ms (der Server registriert Abonnements asynchron) lädt er den Snapshot neu, ersetzt seinen
   Zustand und wendet danach die gepufferten Ereignisse an.
4. Bricht die Verbindung ab, fragt er den Snapshot ab, danach höchstens alle 10 Sekunden erneut. Eine abgelaufene Sitzung führt so zur
   Anmeldung, Wartung zur Wartungsansicht. Ein neuer Verbindungsversuch folgt alle 2 Sekunden.
5. War die Seite länger als 20 Sekunden verborgen oder angehalten (gesperrtes Tablet, anderer Tab) oder ist das Netz gerade zurück, verwirft
   er die alte Verbindung und baut eine neue auf. Safari hält sie sonst für offen, obwohl nichts mehr ankommt. Dasselbe geschieht, wenn
   vier Sekunden nach einem Alarm noch kein Ereignis da war. Gescheiterte Abfragen wiederholt er nach etwa
   fünf Sekunden, dann in wachsendem Abstand bis etwa eine Minute.
6. Zur Sicherheit lädt er den Snapshot außerdem alle 2 Minuten und wenn der Browser-Tab wieder sichtbar
   wird.

`serverTime` aus dem Snapshot dient als Zeitbasis für die Fahrzeugbewegung und die Fortschrittsbalken.

Die Leseansicht (`/?ansicht=<Nummer>`) öffnet keinen WebSocket, sondern lädt
`GET /api/v1/admin/players/{id}/state` alle 5 Sekunden.
