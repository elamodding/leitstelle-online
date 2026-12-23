# Architektur

## Komponenten und Datenfluss

```mermaid
flowchart LR
  B[Browser: Vue 3, Leaflet, Pinia]
  N[Nginx]
  A[Backend :8080<br/>Spring Boot]
  R[Routing-Dienst :8990<br/>GraphHopper]
  P[(PostgreSQL + PostGIS)]
  C[(Redis)]
  T[tile.openstreetmap.org]

  B -- "statische Dateien, REST /api, WebSocket /ws, /tiles" --> N
  N -- "/api, /ws" --> A
  N -- "/tiles (mit Cache)" --> T
  A -- "Spielstand, Jobs, Ortsdaten" --> P
  A -- "Sitzungen, Rate-Limits, Routen-Cache" --> C
  A -- "route, matrix, snap" --> R
  A -. "Deltas nach Commit" .-> B
```

Aktionen laufen immer über REST. Der WebSocket liefert nur Änderungen an den Client.

## Module des Backends

Pakete unter `backend/app/src/main/java/de/leitstellelive`:

| Paket | Aufgabe |
|---|---|
| `core` | Event-Bus (`GameEvents`), Fehlerformat, Spieleinstellungen, JSON- und SQL-Hilfen |
| `users` | Konten, Anmeldung, Rollen, Sicherheit, Rate-Limits, `--create-admin` |
| `content` | Katalog (Gebäude, Fahrzeuge, Lehrgänge, Einsatzvorlagen), Laden der Startdaten |
| `buildings` | Gebäude bauen, Erweiterungen, Betten und Zellen |
| `vehicles` | Fahrzeuge kaufen, umbenennen, verlegen, freigeben, Rückfahrt, Einsatzhistorie |
| `staff` | Personal, Besatzungen, Status 6, Lehrgänge |
| `aao` | AAO-Vorlagen |
| `missions` | Erzeugung, Alarmierung, Ankunft, Abarbeitung, Abschluss, Anforderungsregeln, Lageentwicklung, Einsatzverlauf, Patienten und Gefangene, Transport |
| `economy` | einziger Weg, Credits zu ändern; Kontoauszug |
| `radio` | Funkmeldungen und Sprechwünsche |
| `jobs` | zeitgesteuerte Ereignisse |
| `routing` | Client für den Routing-Dienst, Routen mit Zeitstempeln |
| `geo` | Deutschlandgrenze, Ortssuche, Adressen, Import |
| `realtime` | WebSocket, Live-Updates, Anwesenheit, Trennen ungültiger Verbindungen (`LiveSessions`) |
| `system` | Snapshot, Konfiguration, Gesundheit, `/internal`, Wartungsmodus |

Der Routing-Dienst liegt getrennt in `backend/routing`.

## Event-Bus

`core/GameEvents` definiert die Ereignisse, verteilt über den `ApplicationEventPublisher` von Spring:
`UserRegistered`, `CreditsChanged`, `ProfileChanged`, `SettingsChanged`, `BuildingBuilt`, `BuildingChanged`,
`CourseFinished`, `AaoChanged`, `VehicleChanged`,
`VehicleArrived`, `MissionCreated`, `MissionUpdated`, `MissionFinished`, `RadioMessageCreated`,
`MaintenanceChanged`.

- `@EventListener` läuft sofort, in der Transaktion des Auslösers. Eine Ausnahme im Listener rollt die
  gesamte Aktion zurück.
- `@TransactionalEventListener` läuft erst nach dem Commit (so arbeitet `realtime/LiveUpdates`). Wer dort
  in die Datenbank schreibt, braucht eine neue Transaktion.

Beispiel für einen neuen Hook, der bei erfolgreich beendeten Einsätzen einen Bonus bucht, ohne
`MissionService` zu ändern:

```java
package de.leitstellelive.bonus;

import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.economy.EconomyService;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
class MissionBonus {

    private final EconomyService economy;

    MissionBonus(EconomyService economy) {
        this.economy = economy;
    }

    @EventListener
    void on(MissionFinished event) {
        if (event.success()) {
            // Gleiche Transaktion wie der Einsatzabschluss; book() setzt eine laufende Transaktion voraus.
            economy.book(event.userId(), 100, "Einsatzbonus", "mission", event.missionId());
        }
    }
}
```

## Job-Warteschlange

Zeitabhängige Aktionen sind Zeilen in der Tabelle `jobs`; es gibt keinen Spiel-Tick.

| Typ | Bedeutung |
|---|---|
| `mission.generate` | nächster Einsatz eines aktiven Spielers (höchstens ein Job pro Spieler) |
| `mission.finish` | Ende der Abarbeitung |
| `mission.escalate` | Eskalation zur ausgewürfelten Zielvorlage |
| `mission.reinforce` | Nachforderung während der Abarbeitung |
| `mission.expire` | Einsatz ohne zugeordnete Fahrzeuge und ohne laufende Abarbeitung läuft ab |
| `vehicle.arrive` | Ankunft am Einsatzort, am Transportziel (Status 7) oder auf der Wache |
| `vehicle.return` | Rückfahrtroute eines freigegebenen Fahrzeugs berechnen |
| `person.treated` | Ende der Versorgung einer Person |
| `person.handover` | Ende der Übergabe am Transportziel |
| `person.leave` | Bett oder Zelle wird wieder frei |
| `course.finish` | Ende eines Lehrgangs |

`JobService` plant Jobs in der Transaktion des Aufrufers (`schedule`, `scheduleUnique`, `pullForward`).
`JobWorker` fragt alle 150 ms fällige Jobs ab, reserviert sie mit `FOR UPDATE SKIP LOCKED` für 60 Sekunden
und führt sie in 8 Threads aus. Fehler führen zu Wiederholungen mit wachsendem Abstand (höchstens
5 Minuten). Ein `JobHandler` liefert den nächsten Zeitpunkt oder `null`. Handler müssen idempotent sein:
Sie prüfen den aktuellen Zustand und ignorieren veraltete Jobs, weil ein Job nach einem Absturz erneut
laufen kann.

Ein Einsatz-Generator läuft nur, solange der Spieler eine Wache hat, nicht pausiert und in den letzten
`missions.activeMinutes` Minuten verbunden war.

## Lageentwicklung

`missions/MissionDevelopment` setzt Eskalationen und Nachforderungen um. Beide stehen je Vorlage mit einer
Wahrscheinlichkeit in `escalations` und `reinforcements`. Beim Entstehen des Einsatzes wird jeweils höchstens
ein Eintrag ausgewürfelt und am Einsatz gespeichert (`escalates_to`, `reinforcement_json`); der Client erfährt
davon nichts.

**Eskalation:** Der Job läuft nach `afterSeconds`, zufällig um bis zu 30 % verkürzt oder verlängert. Sie tritt
nur ein, wenn in diesem Moment die Abarbeitung nicht läuft, die Zielvorlage für den Spieler freigeschaltet ist
und sein gesamter Fuhrpark deren Anforderungen erfüllen kann; sonst entfällt sie endgültig. Der Einsatz
übernimmt die Werte der Zielvorlage, der noch offene Anteil der Arbeit bleibt erhalten,
mindestens aber 30 %. Für die neue Lage wird
erneut gewürfelt.

**Nachforderung:** Der Job wird beim Beginn der Abarbeitung geplant, nach 20 bis 70 % der dann verbleibenden
Zeit. Ruht die Abarbeitung bei Fälligkeit, wird 30 Sekunden später erneut geprüft. Die zusätzlichen
Anforderungen werden auf die vorhandenen addiert. Decken die Kräfte vor Ort das nicht, ruht die Abarbeitung,
bis sie ergänzt sind. Könnte der Fuhrpark des Spielers die Summe nicht erfüllen, entfällt die Nachforderung.

Beides schreibt einen Eintrag in den Einsatzverlauf (`mission_reports`).

## Patienten und Gefangene

Vorlagen beschreiben Personen in `patients` und `prisoners`; die Zeilen stehen in `mission_persons`.
`missions/PersonCare` würfelt sie beim Entstehen des Einsatzes und bei einer Eskalation (nur die Differenz zu
den vorhandenen) aus. Personen entstehen nur, wenn der Spieler sie versorgen kann:

- Patienten nur mit einem Fahrzeug der verlangten Funktion (Standard `RTW`), Gefangene nur mit Fahrzeug
  (Standard `FUSTW`) und Zellen.
- Notarztpflicht nur mit NEF im Fuhrpark, Patiententransport nur mit mindestens einem Bett.
- Eine Vorlage kommt erst infrage, wenn der Fuhrpark jede verlangte Fahrzeugfunktion mindestens einmal hat
  und die Besatzungen genug Personen mit jeder verlangten Ausbildung (Anforderungsart `training`).
- Vorlagen, die Personen sicher enthalten (`min` > 0, `probability` 1), werden ohne diese Voraussetzungen gar
  nicht erzeugt (bei Patienten: Fahrzeug; bei Gefangenen: Fahrzeug und Zellen).

| Zustand | Bedeutung | weiter mit |
|---|---|---|
| `WAITING` | wartet auf Fahrzeug oder Notarzt | `TREATING` |
| `TREATING` | wird versorgt, Job `person.treated` | `READY`, ohne Transport `DONE`; zurück zu `WAITING`, wenn Fahrzeug oder nötiger Notarzt fehlt |
| `READY` | Fahrzeug meldet Status 5 | `TRANSPORT`; zurück zu `WAITING`, wenn das Fahrzeug abgezogen wird |
| `TRANSPORT` | Fahrt zum Ziel (Status 7) | `HANDOVER` |
| `HANDOVER` | Übergabe (Status 8), Job `person.handover` | `ADMITTED` |
| `ADMITTED` | belegt Bett oder Zelle, Job `person.leave` | `DONE` |
| `DONE` | abgeschlossen | |

**Zusammenspiel:** `MissionService.evaluate` ruft bei Änderungen an den Fahrzeugen vor Ort
`PersonCare.update` auf. Dieses ordnet jeder wartenden Person ein freies Fahrzeug passender Funktion zu (ein
Fahrzeug je Person, ein Notarzt für alle) und unterbricht Versorgungen, denen Fahrzeug oder Notarzt fehlt.
`TransportService` übernimmt ab dem Ende der Versorgung: Sprechwunsch, Abfahrt, Ankunft, Übergabe mit
Vergütung und Freiwerden des Platzes.

**Anforderungen:** Der Bedarf der Personen erscheint in den angezeigten Anforderungen. Für den Start der
Abarbeitung zählen nur die Anforderungen des Einsatzes. Fahrzeuge mit Status 4 oder 5 gelten als vor Ort.
Beim Abtransport erhält die Zeile in `mission_vehicles` das Kennzeichen `transported`; das Fahrzeug zählt für
diesen Einsatz weiter, auch wenn es später dorthin zurückkehrt (dann einmal).

**Einsatzende:** Ist die Abarbeitungszeit abgelaufen, aber noch jemand an der Einsatzstelle (`WAITING`,
`TREATING`, `READY`), bleibt der Einsatz offen (`work_remaining_ms = 0`). Eskalation und Nachforderung
entfallen dann. Er endet, sobald dort niemand mehr ist; laufende Transporte halten ihn nicht auf.

## Personal, Besatzung und Lehrgänge

Personen stehen in `personnel` und gehören zu einer Wache, optional fest zu einem Fahrzeug und zu einem
laufenden Lehrgang (`courses`). Ein neues Gebäude erhält sein Grundpersonal in der Transaktion des Baus
(Ereignis `BuildingBuilt`).

Am Fahrzeug stehen abgeleitet `crew` und `crew_trainings_json`, jeweils ohne Lehrgangsteilnehmer.
`PersonnelService.refresh` berechnet sie und den Status neu, aber nur auf der Wache (Status 2 oder 6):
Status 2, wenn das Fahrzeug im Dienst ist und `VehicleType.canRespond` Mindestbesatzung und Pflichtausbildungen
bestätigt, sonst 6. Unterwegs gilt, womit es ausgerückt ist; bei der Rückkehr wird erneut berechnet.

Fahrzeuge in Status 6 zählen nicht, wenn geprüft wird, welche Einsätze, Personen, Eskalationen und
Nachforderungen der Fuhrpark erfüllen kann.

**Übernahme alter Spielstände:** `PersonnelService` läuft beim Start nach dem `SeedLoader` und besetzt jede
Wache mit `staffed = false` einmal: je vorhandenem Fahrzeug `maxCrew` Personen samt Pflichtausbildungen, dazu
Grundpersonal, soweit die Besatzungen es nicht schon abdecken.

**Verlegen:** Das Fahrzeug wechselt sofort mit seiner Besatzung die Wache, wird freigegeben (Status 1) und
fährt über den Job `vehicle.return` dorthin.

## Alarm- und Ausrückeordnung

`aao/AaoService` speichert nur die Vorlagen (`aao_presets`). Die Auswahl der Fahrzeuge macht das Einsatzfenster
aus den Fahrzeiten von `travel-times`; alarmiert wird über den normalen Endpunkt.

## Sperren und Gleichzeitigkeit

- Reihenfolge der Sperren: **erst Einsatz, dann Gebäude, dann Fahrzeug**. `MissionRepository.lock` und
  `BuildingService.lock` sperren die jeweilige Zeile (`SELECT ... FOR UPDATE`).
- Umleitungen (`alarm` mit `redirect`) betreffen mehrere Einsätze: Zuerst werden Ziel- und Herkunftseinsätze
  aufsteigend nach ID gesperrt, danach werden die Fahrzeuge geschrieben. So blockieren sich gegenläufige
  Umleitungen nicht.
- Personal wird unter der Sperre seines Gebäudes geändert. Sind mehrere Gebäude betroffen (Verlegen,
  Lehrgänge), werden sie aufsteigend nach ID gesperrt.
- Änderungen an AAO-Vorlagen eines Spielers laufen über eine Advisory-Sperre nacheinander.
- Fahrzeuge haben eine optimistische Sperre: `VehicleRepository.tryUpdate` schreibt nur, wenn `version`
  unverändert ist. `update` wirft sonst `OptimisticLockingFailureException` (Transaktion wird
  zurückgerollt, Jobs werden wiederholt, REST antwortet mit 503).
- Bei der Alarmierung werden die Routen vor der Transaktion berechnet. Fahrzeuge, die inzwischen nicht mehr
  verfügbar sind, landen in `rejected`, die übrigen rücken aus.
- Beim Fahrzeugkauf und bei Erweiterungen sperrt die Gebäudezeile parallele Käufe, beim Transport verhindert
  sie, dass das letzte Bett doppelt vergeben wird.
- Credits ändert nur `EconomyService.book` mit einem bedingten `UPDATE`, der negative Stände verhindert.

## Routing und Zeitstempel

Der Routing-Dienst lauscht nur auf 127.0.0.1 und bietet `/route`, `/matrix`, `/snap` und `/health`. Das
Profil `einsatzfahrt` schließt Fuß-, Feld- und Waldwege aus.

Eine Route ist eine Polyline aus `[lon, lat]` mit `times[i]` = Millisekunden seit Abfahrt je Punkt.
GraphHopper liefert die Fahrzeit je Straßenabschnitt; innerhalb eines Abschnitts wird sie nach Strecke auf
die Punkte verteilt. Das Backend skaliert die Zeiten: Anfahrt mit `routing.emergencyFactor` mal
`speedFactor` des Fahrzeugtyps, Rückfahrt nur mit `speedFactor`. Beim Transport gilt der Faktor für
Sonderrechte nur für Patienten, Gefangene werden nur mit `speedFactor` gefahren.

Gespeichert werden Route, `depart_at` und `arrive_at`. Server (`Route.positionAt`) und Client
(`frontend/src/lib/route.ts`) berechnen die Position daraus; der Server sendet keine Positionen. Eine
Alarmierung auf der Rückfahrt startet an der aktuellen Position.

Einzelrouten werden eine Stunde in Redis gespeichert. Fahrzeiten im Einsatzfenster kommen aus `/matrix`. Ist der
Dienst nicht erreichbar, gibt es keine Luftlinien-Ersatzroute, die Aktion schlägt mit 503 fehl.

## Snapshot und Deltas

`GET /api/v1/state` liefert den vollständigen Zustand in einer Transaktion (`REPEATABLE_READ`), danach
kommen Änderungen über den WebSocket. Jede Änderungsnachricht zu Einsätzen und Fahrzeugen enthält den
ganzen aktuellen Datensatz mit `version`; der Client verwirft ältere Versionen. Details:
[websocket.md](websocket.md).

## Frontend-Muster

- `missionList.ts` (Pinia-Store) hält Statusfilter, Suche und Sortierung der Einsatzliste. Das Einsatzfenster
  blättert in derselben Reihenfolge. Die Sortierung wird in `localStorage` gespeichert.
- `lib/vehicles.ts` bündelt Verfügbarkeit, Entfernungsfilter und benötigte Typen. Die Reiter der freien
  Fahrzeuge stehen in `VEHICLE_TABS`; ein neuer Reiter ist ein Eintrag dort.
- `lib/sorting.ts` (`useSorting`) liefert die Sortierung per Spaltenkopf (Komponente `SortHeader`) für die
  Fahrzeugtabellen.

## Neue Anforderungsart ergänzen

1. Eine Spring-Komponente schreiben, die `missions/RequirementRule` implementiert: `type()` liefert den
   Wert des Feldes `type` in der Anforderung, `evaluate(requirement, units)` liefert
   `Status(category, label, required, present)`. Vorbilder stehen in `RequirementRules`. Soll die Art in
   Nachforderungen vorkommen, muss die Menge in `count` oder `amount` stehen (`MissionDevelopment.merge`).
2. Die neue Form in `seed/schema/mission-templates.schema.json` unter `$defs/requirement` ergänzen, sonst schlägt `SeedDataTest` fehl.
3. Vorlagen in `seed/mission-templates.json` damit versehen.
4. Optional: Bei einer neuen `category` das passende Wort in `PREFIX` in `frontend/src/lib/mission.ts`
   eintragen (sonst steht dort „Fehlt:“).

`units` enthält Fahrzeugtyp, Besatzung und Ausbildungen. Braucht eine Regel weitere Angaben (z. B. die Uhrzeit), muss
`Unit` oder die Schnittstelle erweitert werden.

## Neue Inhalte über seed/

| Datei | Inhalt |
|---|---|
| `vehicle-roles.json` | Rollen, die Anforderungen nennen, mit Einzahl und Mehrzahl |
| `vehicle-types.json` | Fahrzeugtypen mit Rollen und Fähigkeiten in `capabilities`, Pflichtausbildungen in `requiredTrainings` |
| `building-types.json` | Gebäudetypen mit Grundausstattung (`capacity`, auch Personal und Lehrsäle) und Erweiterungen (`extensions`) |
| `trainings.json` | Lehrgänge mit Dauer, Kosten und Schule |
| `mission-templates.json` | Einsatzvorlagen; `unlock` (Gebäude, Fahrzeugzahl), `locationTypes` (`ADDRESS`, `ROAD`), `weight`, `escalations`, `reinforcements`, `patients`, `prisoners` |
| `settings.json` | Spieleinstellungen |

`unlock.vehicles` zählt nur die eigenen Fahrzeuge der Organisation, zu der die Vorlage gehört (`org`).
Gebäude ohne Stellplätze erhöhen die Zahl gleichzeitiger Einsätze nicht und ziehen keine Einsätze an.

Spieleinstellungen für Personen, Transport und Personal:

| Schlüssel | Vorgabe | Bedeutung |
|---|---|---|
| `economy.patientCredits` | 300 | Credits je Patiententransport |
| `economy.wrongDepartmentFactor` | 0.5 | Anteil davon ohne passende Fachabteilung |
| `economy.prisonerCredits` | 200 | Credits je Gefangenentransport |
| `transport.handoverSeconds` | 45 | Dauer der Übergabe |
| `transport.bedMinutes` | 20 | so lange ist ein Bett belegt |
| `transport.cellMinutes` | 20 | so lange ist eine Zelle belegt |
| `economy.hireCost` | 300 | Credits je eingestellter Person |
| `trainings.durationFactor` | 1.0 | Faktor auf die Dauer der Lehrgänge |
| `texts.firstNames`, `texts.lastNames` | Namenslisten | Namen der Patienten, Gefangenen und des Personals |

Auf die Transportvergütung wirkt auch `economy.missionCreditsFactor`.

Die Dateien werden ins JAR gebaut. Beim Start übernimmt `SeedLoader` nur **neue** Schlüssel. Änderungen an
vorhandenen Einträgen erreichen eine bestehende Datenbank nicht; dafür braucht es eine Flyway-Migration oder
eine Änderung in der Datenbank mit anschließendem Neustart. Ausnahme: Sind `escalations_json` oder
`reinforcements_json` (ebenso `patients_json` und `prisoners_json`) einer vorhandenen Vorlage noch `NULL`,
werden die mitgelieferten Werte nachgetragen.
Ebenso füllt er neue Felder vorhandener Einträge: fehlende Schlüssel in der Ausstattung (`capacity`) eines
Gebäudetyps und noch nie befüllte Pflichtausbildungen eines Fahrzeugtyps. Vorhandene Werte haben Vorrang.
Eine leere Liste bzw. `{}` bleibt und schaltet die Funktion ab. Vorlagen mit `season` werden derzeit nicht
erzeugt. Neue Tabellen und Spalten kommen als weitere Migration unter `db/migration`.

## Abweichungen von der Spezifikation mit Begründung

| Abweichung | Begründung |
|---|---|
| Jobs liegen in PostgreSQL statt in Redis | Zustandsänderung und Folge-Job werden in einer Transaktion gespeichert. |
| Routing läuft als eigener Dienst | Ein Neustart des Spiels lädt den Graphen nicht neu. |
| Einsätze tragen eine Kopie der Vorlagenwerte | Änderungen an Vorlagen wirken nicht auf laufende Einsätze; freie Einsätze brauchen später keine Vorlage. |
| JDBC (`JdbcClient`) statt JPA | Sperren, PostGIS-Abfragen und bedingte Updates stehen direkt im SQL. |
| Ortssuche und Adressen aus dem OSM-Import statt externem Geocoder | Keine Abhängigkeit von einem fremden Dienst, keine Weitergabe von Anfragen. |
| Einbahnstraßen gelten auch für Einsatzfahrzeuge; Höhen- und Gewichtsgrenzen werden noch nicht beachtet | In der Spezifikation optional. |
| Tabellen späterer Phasen fehlen | Sie entstehen erst mit ihrer Migration. |
