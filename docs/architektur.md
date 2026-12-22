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
| `content` | Katalog (Gebäude, Fahrzeuge, Einsatzvorlagen), Laden der Startdaten |
| `buildings` | Wachen bauen |
| `vehicles` | Fahrzeuge kaufen, umbenennen, freigeben, Rückfahrt |
| `missions` | Erzeugung, Alarmierung, Ankunft, Abarbeitung, Abschluss, Anforderungsregeln |
| `economy` | einziger Weg, Credits zu ändern; Kontoauszug |
| `radio` | Funkmeldungen |
| `jobs` | zeitgesteuerte Ereignisse |
| `routing` | Client für den Routing-Dienst, Routen mit Zeitstempeln |
| `geo` | Deutschlandgrenze, Ortssuche, Adressen, Import |
| `realtime` | WebSocket, Live-Updates, Anwesenheit |
| `system` | Snapshot, Konfiguration, Gesundheit, `/internal`, Wartungsmodus |

Der Routing-Dienst liegt getrennt in `backend/routing`.

## Event-Bus

`core/GameEvents` definiert die Ereignisse, verteilt über den `ApplicationEventPublisher` von Spring:
`UserRegistered`, `CreditsChanged`, `SettingsChanged`, `BuildingChanged`, `VehicleChanged`,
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
| `mission.expire` | Einsatz ohne zugeordnete Fahrzeuge läuft ab |
| `vehicle.arrive` | Ankunft am Einsatzort oder auf der Wache |
| `vehicle.return` | Rückfahrtroute eines freigegebenen Fahrzeugs berechnen |

`JobService` plant Jobs in der Transaktion des Aufrufers (`schedule`, `scheduleUnique`, `pullForward`).
`JobWorker` fragt alle 150 ms fällige Jobs ab, reserviert sie mit `FOR UPDATE SKIP LOCKED` für 60 Sekunden
und führt sie in 8 Threads aus. Fehler führen zu Wiederholungen mit wachsendem Abstand (höchstens
5 Minuten). Ein `JobHandler` liefert den nächsten Zeitpunkt oder `null`. Handler müssen idempotent sein:
Sie prüfen den aktuellen Zustand und ignorieren veraltete Jobs, weil ein Job nach einem Absturz erneut
laufen kann.

Ein Einsatz-Generator läuft nur, solange der Spieler eine Wache hat, nicht pausiert und in den letzten
`missions.activeMinutes` Minuten verbunden war.

## Sperren und Gleichzeitigkeit

- Reihenfolge der Sperren: **erst Einsatz, dann Fahrzeug**. `MissionRepository.lock` sperrt die Einsatzzeile
  (`SELECT ... FOR UPDATE`).
- Fahrzeuge haben eine optimistische Sperre: `VehicleRepository.tryUpdate` schreibt nur, wenn `version`
  unverändert ist. `update` wirft sonst `OptimisticLockingFailureException` (Transaktion wird
  zurückgerollt, Jobs werden wiederholt, REST antwortet mit 503).
- Bei der Alarmierung werden die Routen vor der Transaktion berechnet. Fahrzeuge, die inzwischen nicht mehr
  verfügbar sind, landen in `rejected`, die übrigen rücken aus.
- Beim Fahrzeugkauf sperrt die Gebäudezeile parallele Käufe.
- Credits ändert nur `EconomyService.book` mit einem bedingten `UPDATE`, der negative Stände verhindert.

## Routing und Zeitstempel

Der Routing-Dienst lauscht nur auf 127.0.0.1 und bietet `/route`, `/matrix`, `/snap` und `/health`. Das
Profil `einsatzfahrt` schließt Fuß-, Feld- und Waldwege aus.

Eine Route ist eine Polyline aus `[lon, lat]` mit `times[i]` = Millisekunden seit Abfahrt je Punkt.
GraphHopper liefert die Fahrzeit je Straßenabschnitt; innerhalb eines Abschnitts wird sie nach Strecke auf
die Punkte verteilt. Das Backend skaliert die Zeiten: Anfahrt mit `routing.emergencyFactor` mal
`speedFactor` des Fahrzeugtyps, Rückfahrt nur mit `speedFactor`.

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

## Neue Anforderungsart ergänzen

1. Eine Spring-Komponente schreiben, die `missions/RequirementRule` implementiert: `type()` liefert den
   Wert des Feldes `type` in der Anforderung, `evaluate(requirement, units)` liefert
   `Status(category, label, required, present)`. Vorbilder stehen in `RequirementRules`.
2. Die neue Form in `seed/schema/mission-templates.schema.json` ergänzen, sonst schlägt `SeedDataTest` fehl.
3. Vorlagen in `seed/mission-templates.json` damit versehen.
4. Optional: Bei einer neuen `category` das passende Wort in `PREFIX` in `frontend/src/lib/mission.ts`
   eintragen (sonst steht dort „Fehlt:“).

`units` enthält Fahrzeugtyp und Besatzung. Braucht eine Regel weitere Angaben (z. B. die Uhrzeit), muss
`Unit` oder die Schnittstelle erweitert werden.

## Neue Inhalte über seed/

| Datei | Inhalt |
|---|---|
| `vehicle-roles.json` | Rollen, die Anforderungen nennen, mit Einzahl und Mehrzahl |
| `vehicle-types.json` | Fahrzeugtypen mit Rollen und Fähigkeiten in `capabilities` |
| `building-types.json` | Gebäudetypen |
| `mission-templates.json` | Einsatzvorlagen; `unlock` (Gebäude, Fahrzeugzahl), `locationTypes` (`ADDRESS`, `ROAD`), `weight` |
| `settings.json` | Spieleinstellungen |

Die Dateien werden ins JAR gebaut. Beim Start übernimmt `SeedLoader` nur **neue** Schlüssel. Änderungen an
vorhandenen Einträgen erreichen eine bestehende Datenbank nicht; dafür braucht es eine Flyway-Migration oder
eine Änderung in der Datenbank mit anschließendem Neustart. Vorlagen mit `season` werden in Phase 1 nicht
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
