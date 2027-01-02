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
| `core` | Event-Bus (`GameEvents`), Fehlerformat, Spieleinstellungen (`GameSettings`), JSON- und SQL-Hilfen |
| `users` | Konten, Anmeldung, Rollen, Sicherheit, IP-Sperren, Rate-Limits, Anmeldeprotokoll, Postfach, `--create-admin`, `--reset-password`, `--reset-2fa` |
| `admin` | REST unter `/api/v1/admin`, Rechte, zweiter Faktor, Audit-Log, Spielerverwaltung, Massenaktionen, Dashboard |
| `insights` | Auswertungen für das Team: je Thema eine Klasse `…Sheet`, die Kennzahlen, Diagramme und Tabellen beschreibt; `PlayerDays` zählt Spielminuten je Tag |
| `content` | Katalog (Gebäude, Fahrzeuge, Lehrgänge, Einsatzvorlagen), Laden der Startdaten, Bearbeiten der Inhalte (`ContentService`), Symbole (`IconService`) |
| `buildings` | Gebäude bauen, Bauzeiten, Ausbaustufen, Erweiterungen und Abriss (`ConstructionService`, Job `building.construction`), Betten und Zellen, Dienste der Freiwilligen (`DutyPlan`, `DutyService`) |
| `vehicles` | Fahrwege und Fahrzeiten (`Journeys`), Ausrückzeit der Freiwilligen (`Turnout`), Fahrzeuge kaufen, umbenennen, verlegen, freigeben, Rückfahrt, Einsatzhistorie, Funkrufnamen |
| `staff` | Personal, Besatzungen, Status 6, Lehrgänge, Gehälter (`SalaryService`). `ShiftService` hält Dienstzeiten ein: Je Fahrzeug wartet ein Job `vehicle.duty` auf den nächsten Wechsel, `vehicles/DutyHours` rechnet in deutscher Ortszeit |
| `recruiting` | Personalwerbung und Öffentlichkeitsarbeit, Bewertung durch KI (`AiRater`) oder Regeln (`RuleRater`), Zugang zur KI (`AiSettings`), `--ai-models`, `--ai-save`, `--ai-off` |
| `aao` | AAO-Vorlagen |
| `missions` | Erzeugung, Alarmierung, Ankunft, Abarbeitung, Abschluss, Anforderungsregeln, Lageentwicklung, Einsatzverlauf, Patienten und Gefangene, Sichtung und Patientenakte (`PatientService`, `PatientConditions`), Transport, Notrufabfrage (`EmergencyCalls`), Lagemeldungen (`SituationReports`), Freigabe und Großlagen (`SharedMissions`), automatische Disposition (`Dispatchers`) |
| `alliances` | Verbünde, Mitgliedschaften und Ränge, Verbundskasse, Verbundsgebäude |
| `chat` | Verbundschat, Flüstern, Löschen, Melden |
| `moderation` | Wortfilter (`TextFilter`), Melden von Profilen |
| `sounds` | Töne und Soundpacks der Spieler (`SoundPacks`, `SoundFiles`), Galerie und Freigabe (`SoundGallery`) |
| `graphics` | Bilder und Grafikpacks der Spieler (`GraphicsService`, `ImageStore`), Galerie und Freigabe (`GalleryService`) |
| `events` | zeitlich begrenzte Events, Fortschritt, Belohnung |
| `creators` | Creator-Codes: Registrieren mit Code, Nachtragen, Stufen auszahlen (`CreatorService`) |
| `quests` | Tägliche, wöchentliche und monatliche Missionen (`QuestService`) sowie Feiertage mit eigenen Missionen (`Holiday`, `HolidayCalendar`). `QuestCounter` sammelt Spielereignisse und verbucht sie kurz darauf in eigenen Transaktionen, damit Einsätze nie darauf warten |
| `milestones` | Meilensteine der Gemeinschaft (`MilestoneService`): legt beim Erreichen eine besondere Belohnung an, `DiscordBot` bedankt sich dafür |
| `rewards` | tägliche und besondere Belohnungen (`RewardService`), Booster und ihre Wirkung (`BoosterService`) |
| `news` | Ankündigungen und Neuigkeiten |
| `support` | Tickets |
| `economy` | einziger Weg, Credits zu ändern; Kontoauszug, Preise (`Prices`) |
| `ranks` | Ränge der Spieler und Namen der Teamränge (`RankService`). `EconomyService` zählt die Punkte und bucht Prämien, `discord/DiscordRanks` hält die Rollen aktuell |
| `clinics` | Klinikbetrieb: Behandlungspläne, Verlegungen, Ruf, Abrechnung (`ClinicPlan`, `ClinicService`, `ClinicOperations`) |
| `radio` | Funkmeldungen und Sprechwünsche |
| `jobs` | zeitgesteuerte Ereignisse |
| `routing` | Client für den Routing-Dienst, Routen mit Zeitstempeln |
| `geo` | Deutschlandgrenze, Kartengrenzen (`PlayArea`), Bundesländer, Ortssuche, Adressen, Import |
| `help` | Wissen über das Spiel für Antworten der KI (`Knowledge`), Texte in `handbuch.md` |
| `discord` | Discord-Bot: Verbindung, Einrichtung und Gestaltung des Servers, Tickets, Verknüpfung, Moderation, Meldungen |
| `realtime` | WebSocket, Live-Updates, Anwesenheit, Trennen ungültiger Verbindungen (`LiveSessions`) |
| `statistics` | Hilfsfrist, Auslastung, Rangliste (`StatisticsService`), Gebietsabdeckung (`CoverageService`) |
| `system` | Snapshot, Spielwelt (`WorldService`), Konfiguration, Gesundheit, `/internal`, Wartungsmodus, Aufträge an den Server |

Der Routing-Dienst liegt getrennt in `backend/routing`.

## Event-Bus

`core/GameEvents` definiert die Ereignisse, verteilt über den `ApplicationEventPublisher` von Spring:
`UserRegistered`, `CreditsChanged`, `ProfileChanged`, `SettingsChanged`, `BuildingBuilt`, `BuildingChanged`,
`CourseFinished`, `AaoChanged`, `VehicleChanged`,
`VehicleArrived`, `MissionCreated`, `MissionUpdated`, `MissionFinished`, `RadioMessageCreated`,
`MaintenanceChanged`, `StateReset`, `NoticeSent`, `InboxChanged`, `CatalogChanged`, `MissionDeleted`, `AllianceBuildingChanged`, `AllianceChanged`, `TreasuryChanged`, `MembershipChanged`,
`AllianceRequestsChanged`, `AllianceMembersRemoved`, `ChatMessageChanged`, `MissionShared`, `MissionWithdrawn`,
`WorldChanged`, `EventProgressChanged`, `TicketChanged`.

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
| `mission.phase` | Ende eines Abschnitts vor der Arbeit |
| `mission.chase` | Verfolgungsfahrt: Beginn, spätestes Ende und danach die neue Adresse (`Chases`) |
| `mission.escalate` | Eskalation zur ausgewürfelten Zielvorlage |
| `mission.reinforce` | Nachforderung während der Abarbeitung |
| `vehicle.booster` | Ein Booster für die Fahrgeschwindigkeit beginnt: laufende Fahrten bekommen einen neuen Zeitplan (`missions/TripBooster`) |
| `mission.booster` | Ein Booster für die Einsatzgeschwindigkeit beginnt oder endet: laufende Abarbeitungen neu berechnen |
| `mission.dispatch` | Disponenten eines Spielers nach den Regeln ihrer Leitstelle: Einsatz übernehmen, nachfordern, Sprechwünsche beantworten (`Dispatchers`) |
| `alliance.event` | nächster Einsatz eines Verbandsevents, sein Ende und danach das Aufräumen liegen gebliebener Einsätze (`AllianceEvents`) |
| `mission.pace` | dasselbe für einen Spieler, etwa nach einem Verbundwechsel |
| `mission.expire` | Einsatz ohne zugeordnete Fahrzeuge und ohne laufende Abarbeitung läuft ab, wenn seit der letzten Alarmierung, Abfahrt oder Änderung der Freigabe die Frist um ist (`missions.expireHours`, freigegeben `missions.sharedExpireHours`, Großlage `alliance.majorExpireHours`). Danach stündlich neu geprüft |
| `vehicle.arrive` | Ankunft am Einsatzort, am Transportziel (Status 7) oder auf der Wache |
| `vehicle.return` | Rückfahrtroute eines freigegebenen Fahrzeugs berechnen |
| `staging.announce` | ruft zum Beginn der Vorlaufzeit für eine geplante globale Lage zum Sammeln auf, im Spiel und über den Bot auf Discord (`StagingService`) |
| `staging.open`, `staging.close` | globaler Bereitstellungsraum: öffnet vor der geplanten Lage, schließt, wenn keine Lage mehr dazugehört und er nicht bleiben soll, dann fahren alle heim (`StagingService`) |
| `vehicle.next` | freigegebenes Fahrzeug zu seinem Folgeeinsatz schicken, ist der erledigt, zur Wache |
| `person.treated` | Ende der Versorgung einer Person |
| `vehicle.doctor` | Der Notarzt steigt am Krankenhaus zu |
| `vehicle.escorted` | Das begleitende Notarztfahrzeug ist nach der Übergabe wieder frei |
| `person.handover` | Ende der Übergabe am Transportziel |
| `person.leave` | Bett oder Zelle wird wieder frei |
| `course.finish` | Ende eines Lehrgangs |
| `course.open` | nächster Termin einer globalen Schule beginnt, danach öffnet der folgende |
| `mission.crewcall`, `mission.crewcall.end` | Einzelruf einer Besatzung, sein Ende ohne Antwort |
| `deployment.start` | Auftrag des Teams starten: Empfänger bestimmen |
| `deployment.item` | einen Einsatz daraus erzeugen |
| `admin.bulk` | Massenaktion, je Lauf 100 Spieler |
| `world.refresh` | Beginn oder Ende eines Events oder einer Ankündigung an die Clients melden |
| `system.maintenance` | geplante Wartung einschalten |

`JobService` plant Jobs in der Transaktion des Aufrufers (`schedule`, `scheduleUnique`, `pullForward`).
`JobWorker` fragt alle 150 ms fällige Jobs ab, reserviert sie mit `FOR UPDATE SKIP LOCKED` für 60 Sekunden
und führt sie in 8 Threads aus. Fehler führen zu Wiederholungen mit wachsendem Abstand (höchstens
5 Minuten). Ein `JobHandler` liefert den nächsten Zeitpunkt oder `null`. Handler müssen idempotent sein:
Sie prüfen den aktuellen Zustand und ignorieren veraltete Jobs, weil ein Job nach einem Absturz erneut
laufen kann.

Ein Einsatz-Generator läuft nur, solange der Spieler eine Wache hat, nicht pausiert und in den letzten
`missions.activeMinutes` Minuten verbunden war.

Zur Wahl stehen nur Vorlagen, die der Spieler allein schafft (`MissionGenerator.isPossible`): freigeschaltet, für
Personen gibt es Transport und Ziel, und `RequirementRules.covers` meldet mit allen eigenen Fahrzeugen zusammen
nichts Fehlendes, auch nicht bei Wasser und Pumpenleistung. Fahrzeuge in Status 6 zählen nicht, gerade gebundene schon.
Dieselbe Rechnung (`MissionService.dependable`) entscheidet über Eskalationen und Nachforderungen. Bei Freiwilligen
zählen auf der Wache nur die Leute, die bei jedem Alarm sicher kommen (`VolunteerCrews.dependable`). Großlagen und Einsätze des Teams sind ausgenommen.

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

### Brandwache und Nachschau

`FireWatch` kennt die Regeln, `FireChecks` die beiden Jobs. Endet ein größerer eigener Brand regulär, behält `MissionService.conclude` entweder das kleinste eigene Löschfahrzeug für den Folgeeinsatz „Brandwache“ oder plant mit `fire.check` eine „Nachschau“. Beendet das Team oder ein Update den Einsatz, folgt nichts. Ob das Feuer wieder aufflammt, steht schon beim Anlegen der Nachschau in `missions.flares`. Statt sie abzuschließen, macht `fire.flare` daraus über `MissionDevelopment.flareUp` einen neuen Brand. Derselbe Job löst Nachschauen und Brandwachen auf, an denen niemand mehr ist.

### Wartung und Pannen

`VehicleRepository.tryUpdate` zählt beim Ende oder Abbruch jeder Fahrt die gefahrenen Meter in `vehicles.odometer_m`, `serviced_m` ist der Stand beim letzten Werkstattbesuch. Wartung und Reparatur laufen wie das Auffüllen über `restocks` und `Restocking`. Ob und wo ein Fahrzeug liegen bleibt, würfelt `Breakdowns` bei der Abfahrt und plant `vehicle.breakdown`. `MissionService.breakDown` löst es aus dem Einsatz. Es steht dann mit `school_trip` im Status 6 auf der Straße, denn so zählt es nirgends als einsatzbereit oder auf der Wache, und fährt nach der Pannenhilfe wie nach einem Lehrgang heim. `restocks.stand_in` nennt die einspringende Reserve. Solange der Eintrag besteht, liefert das Repository sie mit `reserve = false` und `standsInFor`.

## Notrufabfrage

`missions/EmergencyCalls` steuert Einsätze, die als Anruf hereinkommen. Der Einsatz entsteht wie jeder andere mit
seiner wahren Lage; dazu speichert `missions.call_json` das Gespräch, die Auswahl der Stichworte und die Einstufung.
`call_state` ist leer (kein Notruf), `RINGING`, `CLASSIFIED` oder `CONFIRMED`.

Was der Spieler sieht, entscheidet allein `MissionService.view`: vor der Einstufung nur das Gespräch, danach die
Werte seiner Einstufung. Personen, wahres Stichwort und die Richtigkeit der Einstufung verlassen den Server erst
mit `reveal`: beim Eintreffen des ersten Fahrzeugs, bei einer Eskalation oder wenn das Team eingreift. Neue Stellen,
die ein Stichwort ausgeben (Funk, Chat, Verlauf), müssen `Mission.knownKeyword()` benutzen. Der Leitstand zeigt dem
Team immer die wahre Lage (`fullView`).

Der Generator macht aus Einsätzen Notrufe, wenn die Vorlage ein Meldebild (`call`) hat: je nach Einstellung `calls` des
Spielers aus keinem, aus dem Anteil `calls.share` oder aus allen. Die falschen Antworten kommen zuerst aus `call.similar`, dann aus derselben
Organisation, immer nur aus Vorlagen, die der Spieler selbst bekommen könnte.

Vor dem Abheben (`call_state` `RINGING`, `answered: false`) gibt der Server nur das Klingeln preis. Angaben zum Patienten
(`PatientDetails`) würfelt er aus `seed/patient-details.json` passend zur wahren Lage; ohne Verletzte sagt der Anrufer
das. Die Rückrufnummern stammen aus dem Bereich, den die Bundesnetzagentur für Film und Fernsehen freihält. Das
Protokoll hat keinen Einfluss auf den Einsatz. Bei freigegebenen Einsätzen liest es der Verbund, deshalb läuft es durch
den Wortfilter.

Eigene Worte des Spielers (`call/talk`) beantwortet `CallerVoice`. Die KI bekommt das Meldebild, das bisherige Gespräch und den neuen Satz
und liefert Antwort und angesprochene Themen. Die Anfrage läuft außerhalb der Transaktion, gespeichert wird nur, wenn das Gespräch dann noch
läuft. Als Ort zählt eine Antwort erst, wenn die Adresse wirklich darin steht, sonst hängt der Server sie an. Bei Fehler, leerem Kontingent
oder unbrauchbarer Antwort sucht `CallerVoice` das Thema per Stichwort und nimmt die feste Antwort; nach einem Fehler pausiert die KI eine
Minute.

## Lagemeldungen

`SituationReports` kündigt nach der Ankunft eine Meldung an (Job `mission.situation`, höchstens zwei je Einsatz und
Spieler). Sie entsteht aus `seed/situation-reports.json` erst beim Antworten und beschreibt deshalb immer den
aktuellen Stand. Das Fahrzeug bleibt in Status 4: Status 5 ist in der Datenbank Transporten vorbehalten und würde das
Fahrzeug aus der Arbeit nehmen. Die 5 zeigt nur der Client (`statusOf`). Verlässt das Fahrzeug die Stelle, verfällt der
Sprechwunsch.

`ControlTalks` leitet einen Teil davon an das Leitstellengebäude: fünf Funkmeldungen nacheinander (`radio_talks`), was die Leitstelle sagt, trägt
`radio_messages.control`.

## Einzelruf

`CrewCalls` plant nach der Ankunft einen Anruf (`crew_calls`), wenn am Einsatz noch Kräfte fehlen, der Mindestabstand je Spieler vorbei ist und
sie nicht ohnehin gleich da sind. `CrewVoice` gibt der KI den wahren Stand mit Fahrzeugen und Ankunftszeiten, sie vergleicht den Satz
des Spielers damit und formuliert die Antwort. Ohne KI vergleicht `rate` genannte Minuten und Stichwörter mit demselben Stand.

## Stimmen

Die Sprechwünsche und die festen Sätze der Leitstelle liegen als Aufnahmen in `frontend/public/funk`, vier Stimmen für Besatzungen und eine für die
Leitstelle. `lib/voices.json` ordnet jede Textvorlage ihrer Aufnahme zu, `lib/voice.ts` sucht sie heraus. Adressen, Zahlen und Texte, für die es
keine Aufnahme gibt, spricht niemand. Wer Texte in `seed/situation-reports.json` ändert, braucht dafür neue Aufnahmen, sonst bleiben sie stumm.

Gesprochen wird nur, was der Spieler annimmt (`answerReport` und `openTransport` in `game.ts`) oder mit ▶ anhört, ein neuer Sprechwunsch meldet
sich mit einem Ton. Die Aufnahmen sind sauber, erst `lib/radioSound.ts` macht daraus im Browser einen Funkspruch: schmales Band, Verzerrung, Rauschen,
Sprechtaste. Dazu mischt es die Geräusche aus `public/funk/umgebung`, die `scene` in `lib/voices.json` je Thema nennt, und das Horn des nächsten
Fahrzeugs, das in weniger als 30 Sekunden eintrifft.

**Am Telefon** spricht `telephone.ts` die Zeilen aus `lib/callLines.ts` nacheinander, `hangUp` bricht sofort ab. Die Leitstelle hat Aufnahmen, eigene Worte des Spielers liest niemand vor. Anrufer spricht der
Browser (`speechSynthesis`), `lib/callVoice.ts` wählt eine deutsche Stimme passend zu `call.speaker`, ohne Zustimmung nur solche, die auf dem Gerät laufen. Besatzungen nutzen die Aufnahmen aus dem Funk, soweit es
sie gibt. Wer am Apparat ist, leitet `CallerProfile` aus den Worten des Anrufers ab, der Name für den Rückruf passt dazu.

**Echte Stimmen** liefert das Paket `speech` über ElevenLabs. Der Browser nennt nur Einsatz und Zeile, den Text nimmt der Server aus dem Gespräch, damit niemand fremde Texte auf Kosten des Betreibers sprechen lässt.
`SpeechService` hebt jede Aufnahme unter dem Hash aus Stimme, Modell und Text in `speech_clips` auf, bucht die Zeichen vor der Anfrage in `speech_usage` und gibt sie bei Fehlern zurück. Grenze erreicht, gestört oder nicht
eingerichtet heißt 204, dann spricht der Browser. Der Schlüssel steht in `speech_settings` und verlässt den Server nur in Richtung ElevenLabs.

## Notarzt vom Krankenhaus

`vehicles.doctor_pickup` wählt der Spieler. Fehlt dann der eigene Notarzt, genügt ein Notfallsanitäter (`DoctorPickup.ready`).
Beim Alarm hängt `Route.then` zwei Straßenrouten mit einem Halt aneinander: zum am schnellsten erreichbaren Krankenhaus (drei
nächste aus `terrain` mit Art `HOSPITAL`, eigenen und Verbundsgebäuden im Umkreis von 80 km) und weiter zum Einsatz.
`doctor_due` und der Job `vehicle.doctor` lassen den Notarzt zusteigen, erst dann kostet es Credits. Jede neue Fahrt löscht
`doctor_due`. Auf der Wache wird die Besatzung neu berechnet, damit ist er wieder weg.

Muss ein Patient mit Notarztpflicht ins Krankenhaus, fährt ein freies NEF mit (`TransportService.escort`), außer es ist das letzte
und jemand an der Einsatzstelle wartet noch auf einen Notarzt. Es hat Status 7 und 8 ohne Personen an Bord.

Beim Rendezvous (`mission_persons.rendezvous`) versorgt der RTW ohne Notarzt, `waitsForDoctor()` ist dann falsch. `RendezvousService.offer` schlägt es vor,
`agree` prüft noch einmal unter der Sperre des Einsatzes. Beim Abtransport sucht `Rendezvous.plan` unter acht Stellen der Strecke die mit der kürzesten
Wartezeit und hängt mit `Route.then` den Halt an, auf beiden Strecken. `doctor_due` mit Status 7 ist der Zeitpunkt des Umsteigens, derselbe Job `vehicle.doctor`
beendet ihn. Das NEF wird wie eine Begleitung behandelt. Hat es sich seit der Planung verändert (`version`), muss der Spieler neu wählen. Ist kein NEF mehr unterwegs,
setzt `PersonCare.update` den Patienten auf `WAITING` zurück, ohne Notarzt fährt also niemand in die Klinik.

## Ausrückzeit und ehrenamtliche Wachen

`Turnout` verzögert die Abfahrt (`departAt` in der Zukunft), wenn das Fahrzeug noch auf der Wache steht, auch beim
Verlegen. Hauptamtliche Kräfte brauchen eine kurze, je Organisation einstellbare Zeit (`turnout.*`), je Fahrzeug neu
gewürfelt. Ehrenamtlich besetzt sind Freiwillige Feuerwehren, THW-Ortsverbände, Ortsverbände des Rettungsdienstes
und Rettungswachen, wenn der Spieler das beim Bau gewählt hat (`capacity.volunteerOption`). Dort kommen die Leute erst zur Wache.

Wer schon unterwegs ist, fährt sofort. Je Wache gibt es bis zu 30 Wohnorte mit echter Straßenroute zur Wache, einmal
berechnet und außerhalb der Transaktion geladen (`homes_json`). Beim ersten Alarm wird die Ausrückzeit gewürfelt, und die
Anfahrten enden passend dazu (`muster_json`). Alle fahren im Tempo der Straße und warten an manchen Kreuzungen (`volunteer.redLights`). Reicht die
Zeit für den ganzen Weg nicht, beginnt die Fahrt näher an der Wache. Fahrzeuge desselben Alarms teilen
sich die Anfahrt. Jeder weitere Alarm bringt eigene Einsatzkräfte dazu, höchstens 80 sind je Wache zugleich unterwegs.

Eine feste Besatzung gibt es nicht. `VolunteerCrews.draw` lost beim Alarm unter der Sperre der Wache aus, wer kommt: ein
zufälliger Teil der freien Leute, mindestens der Anteil `volunteer.available`, während eines Dienstes alle. Fahrzeuge
desselben Alarms teilen sich die Leute: zuerst Pflichtausbildungen und die nötigen Atemschutzgeräteträger (`agt`), dann
die Mindestbesatzungen, dann der Rest. Auf der Anfahrt meldet der Job `vehicle.crewReport` die Zahl der AGT über Funk
(`texts.radio.crew`). Zurück auf der Wache löst `PersonnelService.refresh` die Zuordnung auf. `crew` und `trainings`
nennen dort, wer höchstens mitfahren könnte.

**Voralarm:** `PrealertService` würfelt die Ausrückzeit schon vor dem Alarm und merkt sich am Fahrzeug, wann die Besatzung fertig ist (`prealert_ready`) und
wann sie wieder wegtritt (`prealert_until`). Auf ehrenamtlichen Wachen beginnt damit die Anfahrt der Leute, und steht die Besatzung beim Alarm bereit, sind alle freien da. `Turnout`
nimmt beim Alarm nur noch den Rest. Ein Job ist nicht nötig, beim Lesen zählt der Voralarm nur bis zum Ablauf, und wer Status 2 verlässt, verliert ihn.
`Vehicle.heldBack()` hält Disponenten, Wachbesetzung und den Beginn globaler Lagen von Reserve und voralarmierten Fahrzeugen ab. Eine Wache mit einem
voralarmierten Fahrzeug gilt trotzdem als besetzt.

Führungskräfte hält `draw` zurück, solange ein Fahrzeug der Wache sie braucht und noch auf der Wache steht. Auf ein anderes
Fahrzeug kommen sie nur, wenn dort sonst die Mindestbesatzung fehlt. Beim THW gilt das für die Leute jeder Fachgruppe. `StandbyLeaders` stellt den Führungsdienst: je
Führungsausbildung, die ein Fahrzeug der Wache verlangt, eine Person, reihum alle `volunteer.watchHours` Stunden. Wer dran
ist, folgt aus Uhrzeit und Wache, gespeichert wird nichts. Fehlt die Person, springt die nächste ein. Ihr Fahrzeug rückt in
der Zeit eines Dienstes aus und wartet nicht auf weitere Leute (`Turnout.Kind.WATCH`).

Fehlen AGT (`volunteer.minBreathing`, höchstens so viele wie Sitzplätze) oder eine Pflichtausbildung, läuft statt der
Ankunft zur Abfahrtszeit der Job `vehicle.notReady`: Funkspruch mit Status 5 (`texts.radio.notReady`), das Fahrzeug
verlässt den Einsatz und bleibt bis `unavailable_until` im Status 6. `vehicle.readyAgain` beendet die Pause.

Dienste ergeben sich aus einem geheimen Zufallswert je Wache (`duty_seed`): ein- bis zweimal die Woche, abends oder am
Samstag. Spieler bekommen den Plan nie, sichtbar ist nur der laufende Dienst. So kann ihn niemand vorhersehen oder
ausnutzen.

## Karte des Verbunds

`AllianceMap` liefert fertige Gebäude der anderen Mitglieder und ihre Fahrzeuge, die gerade unterwegs sind. Beides steht im
Snapshot und kommt danach live (`alliance.building`, `alliance.vehicle`). Bei abgeschaltetem `feature.allianceMap` gehen
Fahrzeuge nur noch an Mitglieder, die denselben freigegebenen Einsatz sehen. Ob ein Spieler sie immer oder nur in
freigegebenen Einsätzen sehen will, wählt er im Browser unter „Ebenen“ (`localStorage`).

Ein Spielstand trägt zusammen höchstens rund 60.000 Stützpunkte für eigene und ebenso viele für fremde Fahrzeuge
(`FittedRoutes`). Bei sehr vielen Fahrzeugen schneiden diese groben Strecken Kurven ab. `Route.deviation` merkt sich, um wie viele
Meter. Sähe man das beim aktuellen Zoom, holt `exactRoutes` im Browser für alles im Bild das Stück genau nach, auf dem das Fahrzeug
gerade fährt (`ExactRoutes`, `Route.near`), und eine Minute vor dessen Ende das nächste. Nur für das ausgewählte Fahrzeug kommt die ganze
Strecke, wegen der Linie. Es läuft immer nur eine Anfrage zugleich, der Browser behält höchstens 400.000 Stützpunkte und wirft zuerst weg,
was am längsten nicht im Bild war. Genaue Strecken aus Live-Meldungen überstehen den nächsten Spielstand (`keepFiner`).

Wie viele Spielstände zugleich entstehen, begrenzt `Snapshots` nach dem Speicher des Servers.

Fremde Fahrzeuge tragen höchstens 500 Stützpunkte ihrer Strecke (`Vehicle.shared()`), gespeichert werden höchstens 2000 je Abschnitt. `LiveUpdates` schreibt eine Nachricht an viele Empfänger nur einmal. Mehrere Fahrzeuge fahren im Abstand
von `speed.departGap` Sekunden los, so verteilen sich Routen und Nachrichten am Ende einer großen Lage.

## Hilfsfrist und Abdeckung

`missions.first_arrival_at` hält das erste Eintreffen fest, `mission_vehicles.released_at` das Ende der Bindung eines
Fahrzeugs. Daraus berechnet `statistics/StatisticsService` alles bei der Abfrage, es gibt keine Summentabellen.

Für die Abdeckung schickt `CoverageService` je Wache das schnellste Fahrzeug in Status 2 an `/coverage` des
Routing-Dienstes. `CoverageMap` sucht von allen Wachen gleichzeitig über das Straßennetz (Dijkstra mit mehreren
Startpunkten) und trägt die Fahrzeit in Rasterzellen der Zoomstufe 17 ein, bei mehr als 60.000 Zellen gröber. Das
letzte Ergebnis jedes Spielers liegt zwei Minuten in Redis.

## Tag und Nacht

`core/DayNight` liefert zwei Faktoren nach deutscher Zeit: `night.speedFactor` für alle Fahrten (ohne Blaulicht nie schneller als am Tag, dort gilt das Tempolimit) und
`night.missionsFactor` für die Häufigkeit neuer Einsätze. Gleicher Beginn und gleiches Ende schalten beides ab.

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

**Folgeeinsatz:** Weiteralarmierte Fahrzeuge behalten ihren Einsatz, das Ziel danach steht in der
Warteschlange `vehicle_queue`, bis zu `missions.followUps` (5) je Fahrzeug. Wird das Fahrzeug frei, plant `VehicleService.release` statt der Rückfahrt den Job
`vehicle.next`, der es über die normale Alarmierung zum ersten noch erreichbaren losschickt. Die übrigen bleiben
vorgemerkt, und ein Platz ist wieder frei. Annahme: Die Spezifikation regelt nur die Umleitung
während der Fahrt, sie bleibt als „Sofort abziehen“ erhalten. Bekannte Grenze: Brauchen zwei Einsätze gegenseitig ihre weiteralarmierten
Fahrzeuge, warten beide, bis der Spieler eines abzieht oder zurückruft.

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

**Lehrgänge:** `CourseService` holt die Routen zur Schule, bevor es Zeilen sperrt. Danach steigen die Teilnehmer ein (`personnel.trip_vehicle_id`),
und das Fahrzeug fährt mit `vehicles.school_trip` im Status 6. `Vehicle.atStation` ist damit falsch, deshalb lässt es sich weder alarmieren noch
umbesetzen, verlegen oder verkaufen. Der Unterricht beginnt frühestens mit der letzten Ankunft. `VehicleService.leaveSchool` leert `course_id` und
schickt es heim, `PersonnelService.backFromSchool` gibt Fahrzeug und Leute wieder frei. Eine Schule lehrt, was zu ihrem Typ gehört oder was eine
gebaute Erweiterung mit `teaches` dazunimmt.

**Übernahme alter Spielstände:** `PersonnelService` läuft beim Start nach dem `SeedLoader` und besetzt jede
Wache mit `staffed = false` einmal: je vorhandenem Fahrzeug `maxCrew` Personen samt Pflichtausbildungen, dazu
Grundpersonal, soweit die Besatzungen es nicht schon abdecken.

**Verlegen:** Das Fahrzeug wechselt sofort mit seiner Besatzung die Wache, wird freigegeben (Status 1) und
fährt über den Job `vehicle.return` dorthin.

## Alarm- und Ausrückeordnung

`aao/AaoService` speichert nur die Vorlagen (`aao_presets`). Die Auswahl der Fahrzeuge macht das Einsatzfenster
aus den Fahrzeiten von `travel-times`; alarmiert wird über den normalen Endpunkt. Welche Vorlage zu einem Einsatz passt
und was beim Auffüllen schon mitzählt, entscheidet ebenfalls der Browser (`frontend/src/lib/aao.ts`). Dort stehen auch
die Vorschläge für den Anfang (`STARTERS`).

`aao/AaoSharing` kennt die freigegebenen Vorlagen. Wer einer folgt, hat eine eigene Zeile mit `source_id`. Deshalb wissen Einsatzfenster,
Reihenfolge und Stream Deck nichts davon. Speichert der Besitzer, schreibt `passOn` den neuen Stand in alle diese Zeilen und löst die,
deren Spieler die Vorlage nicht mehr sehen dürfen. Nach einem Austritt oder dem Ende einer Freundschaft erledigt `detach` das sofort.

## Verbünde

Ein Spieler gehört höchstens einem Verbund an (`alliance_members.user_id` ist Primärschlüssel). Ränge und
Rechte stehen allein in `alliances/Rank`. `alliances.version` steigt mit jeder Änderung an Verbund, Mitgliedern
oder Kasse; der Client verwirft damit überholte Ereignisse.

### Gemeinsame Einsätze und Vergütung

`missions.alliance_id` kennzeichnet freigegebene Einsätze, `major` zusätzlich Großlagen. Zugriff haben der
Besitzer und alle Mitglieder. Die Freigabe endet, wenn der Besitzer sie zurücknimmt oder den
Verbund verlässt; Fahrzeuge anderer rücken dann ein. Für Personen, Eskalationen und Nachforderungen eines freigegebenen Einsatzes zählen weiter die
Möglichkeiten des Besitzers. Bei Großlagen zählen für Eskalationen und Nachforderungen die Fahrzeuge aller
Mitglieder; Patiententransporte und Gefangene setzen Betten bzw. Zellen in Verbundsgebäuden voraus. Einsätze eines Verbandsevents tragen `major` und
`special = 'ALLIANCE_EVENT'` (`Mission.isAllianceEvent`): Sie gehören wie Großlagen dem Verbund, zählen aber nicht zu deren Pause und
Höchstzahl. Großlagen zählen nicht zur Höchstzahl gleichzeitiger Einsätze und entstehen nie durch den Generator. Damit ein abwesender
Helfer nichts blockiert, darf der Besitzer eines freigegebenen Einsatzes auch fremde Fahrzeuge entlassen.

`MissionService.shares` teilt die Vergütung beim Abschluss:

- Nicht freigegeben: alles an den Besitzer.
- Freigegeben: Der Besitzer behält `alliance.ownerShare`; der Rest geht nach der Zahl der helfenden Fahrzeuge an
  alle Beteiligten, ihn eingeschlossen.
- Großlage: alles nach der Zahl der helfenden Fahrzeuge. Hat bei einer globalen niemand geholfen, verfällt es.

Als helfend gilt ein Fahrzeug, das vor Ort ist oder von dort jemanden abtransportiert hat und das, in der
Reihenfolge der Ankunft, noch etwas zu den Anforderungen oder zur Versorgung der Personen beitrug. Sonst lohnte
es sich, überzählige mitzuschicken. Wer nach einem Abtransport den Verbund verlässt, behält diesen Anteil. Der Rundungsrest geht an den
Besitzer, bei Großlagen an den Beteiligten mit der kleinsten ID (ohne helfendes Fahrzeug an den Starter).
`TreasuryService.income` bucht die Anteile und zieht danach je Spieler die Abgabe seines Verbunds ab
(abgerundet). Das gilt für alle Einnahmen aus Einsätzen und Transporten, auch ohne Freigabe.

### Globale Großschadenslagen

`missions.global` kennzeichnet Großlagen ohne Verbund: Zugriff haben alle Spieler. `GlobalMissions` legt sie an, für das Team über
`Deployments` (`Audience.GLOBAL`), automatisch alle fünf Minuten nach den Einstellungen `global.*`. Eine Datenbanksperre sorgt dafür, dass
nie mehr als `global.max` zugleich laufen. `missions.scale` ist der Umfang: Anforderungen, Vergütung und Patienten der Vorlage, auch nach
einer Eskalation, mal diesem Wert, höchstens 100 Patienten. `user_id` nennt nur, in wessen Namen sie begann, und geht beim Löschen des Kontos auf ein anderes
Teammitglied über. Spieler sehen den Namen nicht. Transporte und Gefangene gibt es nicht, denn es ist offen, wessen Betten zählen würden.
Der letzte Beginn steht in `global_missions_state`, denn das Team kann Lagen löschen. Ihre Ereignisse gehen einmal über `/topic/global` statt einzeln an jeden Spieler. Rückmeldungen lesen alle, deshalb dürfen stummgeschaltete
Spieler dort nicht schreiben.

### Werbung auf Discord

`AllianceAds` bucht den Preis aus der Kasse und legt eine Zeile in `alliance_ads` an, je Verbund höchstens eine laufende. `DiscordBot` sendet
jede Minute, was fällig ist. War der Bot länger weg, verschieben sich die übrigen Nachrichten, keine fällt aus. Der Knopf zur Beitrittsseite
braucht die Adresse des Spiels: `GameAddress` nimmt die eingetragene, sonst die Domain aus `ServerInfo`. `retrofit` gibt früheren
Nachrichten den Knopf, je Kanal und Adresse einmal.

### Austritt, Rauswurf und Auflösung

`AllianceService` löscht die Mitgliedschaft und veröffentlicht `AllianceMembersRemoved`; `SharedMissions`
räumt in derselben Transaktion auf, nachdem es alle betroffenen Einsätze aufsteigend gesperrt hat.

| Fall | Folge |
|---|---|
| eigener Einsatz des Ausscheidenden | Freigabe entfällt (`mission.withdrawn`), Fahrzeuge anderer rücken ein |
| Einsatz eines anderen oder Großlage | Fahrzeuge des Ausscheidenden rücken ein; die Großlage bleibt, auch wenn er sie gestartet hat |
| Person wartet auf Transport, dem Besitzer fehlen nun Betten bzw. Zellen | sie wird vor Ort entlassen |
| Auflösung | Großlagen werden ohne Vergütung abgebrochen, freigegebene Einsätze gehen an ihre Besitzer zurück |

Laufende Transportfahrten gehen weiter. Bei einer Auflösung werden Kasse, Chat (bis auf gemeldete Nachrichten)
und Verbundsgebäude gelöscht;
solange Transporte dorthin unterwegs sind, wird sie abgelehnt. Lehrgänge in Verbundsschulen laufen weiter
(`courses.building_id` wird leer).

### Verbundsgebäude

`buildings` gehört entweder einem Spieler (`user_id`) oder einem Verbund (`alliance_id`), nie beiden. `owner` in
der Ausstattung (`capacity`) des Gebäudetyps legt fest, wer es bauen darf (`PLAYER`, `ALLIANCE`, `BOTH`).
Verbundsgebäude haben weder Stellplätze noch Personal. Alle Mitglieder nutzen ihre Betten, Zellen und
Lehrsäle; sie zählen auch beim Freischalten von Einsatzvorlagen. Die Regel zum ersten Grundfahrzeug betrachtet
nur eigene Gebäude.

### Ereignisse und Chat

`realtime/LiveUpdates` schickt Verbundsereignisse einzeln an jedes Mitglied über `/user/queue/state`, siehe
[websocket.md](websocket.md).

`chat/ChatService` hält Nachrichten 30 Tage, ein stündlicher Lauf entfernt ältere. Gemeldete Nachrichten
bleiben, bis die Meldung bearbeitet ist, und danach noch 30 Tage, auch wenn der Verbund aufgelöst wird
(`alliance_id` ist dann leer). Löschen setzt nur `deleted_by`, der Text
wird danach nicht mehr ausgeliefert. Geflüstertes sehen nur die beiden Beteiligten. Wird
eine geflüsterte Nachricht gemeldet, sieht die Moderation sie samt den Nachrichten davor und danach aus diesem
Gespräch.

## Admin-Bereich

Das Frontend (`frontend/src/admin`) wird nur unter `/admin` nachgeladen. Im Backend liegen die Endpunkte im
Paket `admin`; Eingriffe in Spielobjekte liegen in den Fachpaketen (`missions/MissionControl`,
`missions/Deployments`, `alliances/AllianceAdminService`, `content/ContentService`). Rechte und Audit-Log
übernimmt der Aufrufer in `admin`. `system/SnapshotService` baut den Snapshot für Spieler und Leseansicht.

### Rechteprüfung

`AdminGuard` ist ein Interceptor auf `/api/v1/admin/**`: Teamrolle (sonst 404), bestätigter zweiter Faktor
(sonst 428), Recht aus `@Requires` an Methode oder Klasse (sonst 403). Ohne `@Requires` darf nur der Owner.
`@Requires(team = true)` lässt jede Teamrolle zu, die Antwort richtet sich dann nach ihren Rechten (`OverviewController`).
Die Ausnahme vom zweiten Faktor ist `AdminSessionController`. Rechte je Rolle stehen in `role_permissions`,
`OWNER` hat alle. Änderungen erhöhen `session_version` und beenden damit die Sitzungen der Rolle.

### Seiten, Reiter und Statistiken

`admin/pages.ts` ist die eine Liste aller Seiten, Gruppen und Reiter. Navigation und Suche lesen daraus. `useTab` liest den Reiter aus der Adresse
(`/admin/<Seite>/<Reiter>`), Aufgaben und Treffer der Suche verweisen auf dieselben Schlüssel.

Ein neues Diagramm braucht nur eine Zeile in der passenden `…Sheet`-Klasse: Das Frontend zeichnet jeden `Report`, ohne die Themen zu kennen. Die Farben in
`admin/insights.ts` sind in dieser Reihenfolge auf Unterscheidbarkeit geprüft.

### Zweiter Faktor

`Totp` setzt RFC 6238 um (SHA-1, 6 Stellen, 30 s). `users.totp_secret` wird erst mit dem ersten gültigen Code
gespeichert, `totp_step` verhindert die Wiederverwendung. Die Bestätigung steht als Zeitstempel in der
Sitzung (`adminVerifiedAt`, 12 Stunden) und wird beim WebSocket-Handshake übernommen.
`AdminDevices` merkt sich auf Wunsch den Browser: Im Cookie `LLDEVICE` (HttpOnly, SameSite=Strict, nur unter `/api/v1/admin`) steht ein Zufallswert, in `admin_devices` nur sein Hash,
gebunden an Konto und `users.session_version`. `AdminGuard` erneuert damit eine abgelaufene Bestätigung.

Die Markierungen eines Bereichs (`forum_tags`) sind die Tags seines Forenkanals. `ForumTags.merge` führt beide Listen zusammen: Steht `tags_stale`, hat das Team im Web etwas geändert, dann gilt das Web und auf Discord Neues kommt dazu, sonst gilt Discord. Verglichen wird immer mit einer frischen Antwort von Discord, denn der Zwischenspeicher der Bibliothek hinkt der eigenen Änderung kurz hinterher.

Das Forum läuft unter eigener Adresse und bekommt eine eigene Sitzung. `SignIn.loginOnly` beschränkt sie auf `/api/v1/forum`, der `SessionCheckFilter` behandelt jeden anderen Aufruf wie ohne Anmeldung.

Das Wiki hat keine eigenen Daten außer den Texten des Teams (`wiki_articles`). `WikiIndex` baut aus Inhalten, Preisen und Handbuch alle Einträge und hält sie eine Minute, `WikiPages` rechnet eine Seite beim Aufruf aus. Browser, Suchmaschinen (`WikiSite`) und Discord zeigen dasselbe Modell aus `Wiki`. Neue Websites neben dem Spiel stehen in `Subsites.KEYS` und in `SUBSITES` im Installer, ihre Seiten für Suchmaschinen baut `SubsitePages`, im Frontend teilen sie sich `src/site/`.

Die Spendenseite (`donations`) besteht aus zwei Einstellungen, `donation.open` und `donation.page`, und dem Zugang zu PayPal in `donation_paypal`. `PayPal` legt die Zahlung über die Orders-API an und löst sie nach der Rückkehr des Spenders aus, dieselbe Kennung je Auftrag verhindert doppelte Buchungen. Gespeichert wird darüber nichts. Zu Spielerkonten gibt es keine Verbindung. Schreiben darf nur der Owner.

Die News-Website (`press`) hat keine eigenen Daten. `PressReader` führt Änderungsliste, Events und die Artikel aus `news` zu einer Liste zusammen und baut sie bei jedem `WorldChanged` neu auf. `PressSite` liefert daraus HTML und den RSS-Feed.

### Audit

`AuditService.log` verlangt eine laufende Transaktion (`Propagation.MANDATORY`): Änderung und Eintrag in
`admin_audit_log` entstehen gemeinsam. Beim Löschen eines Kontos entfernt `forget` Name und Werte aus den
Einträgen zu diesem Spieler. `clear` löscht Einträge auf Wunsch des Owners und hinterlässt selbst einen.

### Aufträge und Massenaktionen

`Deployments.check` prüft vor der Transaktion (fragt den Routing-Dienst). `create` speichert den Auftrag in
`deployments` und plant `deployment.start`. Der Start bestimmt die Empfänger, legt je Einsatz eine Zeile in
`deployment_items` an und plant `deployment.item`; die Zeile verhindert doppelte Einsätze bei
Wiederholungen. `missions.special` kennzeichnet diese Einsätze, sie zählen nicht zur Höchstzahl und lösen
keine Wartezeit für Großlagen aus. `BulkService` bearbeitet Spieler aufsteigend nach ID, je Spieler eine
Transaktion samt Fortschritt (`bulk_actions.last_user_id`). Bei `VEHICLES` bekommt jedes Fahrzeug eine eigene Transaktion
(`MissionControl.reset`), sonst hielte ein Lauf die Sperren aller Einsätze eines Spielers zugleich.

### Live-Leitstand

`realtime/AdminLive` übersetzt Ereignisse in Meldungen auf `/topic/admin`, aber nur, wenn jemand abonniert
hat. Sonst entstehen weder Abfragen noch Nachrichten.

### Inhalte

`ContentService` liest und schreibt die Katalogtabellen im Format der Seed-Dateien, prüft gegen dieselben
Schemas und die Verweise, sichert frühere Stände in `content_versions` und lädt danach den `Catalog` neu
(`CatalogChanged`). Speichern läuft über eine Tabellensperre nacheinander. Zum Verhältnis zu den Seed-Dateien
siehe [Neue Inhalte über seed/](#neue-inhalte-über-seed).

## Spieleinstellungen

Alles, was das Team ohne Neustart ändern kann, steht in `game_settings` (Schlüssel und JSON-Wert).
`GameSettings` lädt die Tabelle und hält sie 5 Sekunden im Speicher; `set` verwirft den Zwischenspeicher beim
Schreiben und noch einmal nach dem Commit. Neue Schlüssel aus `seed/settings.json` trägt `addNew()` beim Start ein, bevor ein anderer Dienst sie liest. Deshalb gelten Änderungen ohne Umweg sofort, auch in laufenden
Jobs. `admin/SettingsService` legt fest, welche Schlüssel die Seiten „Wirtschaft“ und „System“ ändern dürfen,
und prüft Art und Bereich. Was Clients brauchen, fasst `system/WorldService` als `world` zusammen (Grenzwerte,
Schalter, Textbausteine, Banner, Events); nach Änderungen meldet `world.changed` nur, dass neu zu laden ist.

## Events

`events/EventService` hält die Events ebenfalls 5 Sekunden im Speicher und liefert daraus Zuschlag, Rabatt,
Einsatzrate und bevorzugte Vorlagen. Verwendet wird das beim Erzeugen der Einsätze (`MissionGenerator`), beim
Festlegen der Vergütung und bei den Preisen (`economy/Prices`). Der Fortschritt wird in der Transaktion des
Einsatzabschlusses gezählt (`MissionFinished`, Erfolg und eigener Anteil über 0). Beginn und Ende plant der Job
`world.refresh`. Vorlagen mit `season` erzeugt der Generator nur, solange ein laufendes Event sie nennt und
eine Wache des Spielers in dessen Gebiet liegt, oder solange der Feiertag läuft, der so heißt wie ihre Saison.
Dann würfelt er zuerst, ob der Einsatz zum Feiertag gehört (`missionPercent` im Plan), und zieht erst danach
die Vorlage. So bleibt der Anteil gleich, egal wie viele gewöhnliche Vorlagen es gibt.

## Aufträge an den Server

Das Backend läuft als Benutzer `leitstelle` ohne Systemrechte (systemd-Sandbox). Backups, Updates, Einrichtung der Domain
und Ähnliches erledigt deshalb ein zweiter Dienst mit root-Rechten:

```mermaid
flowchart LR
  A[Backend<br/>Benutzer leitstelle] -- "requests/request" --> P[leitstelle-live-task.path]
  P --> T[leitstelle-live task<br/>root]
  T -- "status.json, task.log" --> A
  A -- "requests/info" --> Q[leitstelle-live-info.path]
  Q --> I[leitstelle-live info<br/>root, nur lesend]
  I -- "info" --> A
```

Die Vertrauensgrenze liegt bei der Auftragsdatei (`/var/lib/leitstelle-live/requests/request`): Ihr Inhalt gilt
als nicht vertrauenswürdig. `leitstelle-live task` liest sie als Benutzer `leitstelle` (höchstens 600 Zeichen)
und führt nur aus, was vollständig einem dieser Muster entspricht:

| Auftrag | erlaubte Angaben |
|---|---|
| `backup`, `restart`, `update`, `routing` | keine |
| `restore <Name>` | `db-JJJJ-MM-TT_HHMMSS.dump`, muss im Backup-Ordner liegen |
| `reset <Teile>` | bekannte Teile, durch Komma getrennt |
| `routing <Adresse>` | `https://download.geofabrik.de/…-latest.osm.pbf` |
| `setup <Domain> <E-Mail> <Port>` | Domain oder `keine`, Adresse oder `-` |
| `memory <Spiel> <Routing>` | ganze GB, zusammen weniger als der Server hat |

Befehle oder Pfade lassen sich nicht übergeben. `update` nennt absichtlich keine Version: root fragt GitHub selbst nach dem
neuesten Release. Den Stand schreibt nur root nach `/var/lib/leitstelle-live-tasks/status.json`, die Ausgabe nach `task.log`;
das Backend liest beides. Ein übernommenes Backend kann damit höchstens eine dieser Aufgaben auslösen. Startet ein Auftrag den
Installer, richtet dieser die Dienste neu ein und ruft dabei wieder `leitstelle-live task` auf; die Umgebungsvariable
`LEITSTELLE_TASK` verhindert, dass er auf sich selbst wartet.

Auskünfte (`ServerInfo`) laufen getrennt davon: Die Anfrage besteht aus einer zufälligen Kennung und `status` oder
`log-<Quelle>`, die Antwort beginnt mit derselben Kennung. So bleibt sie auch während eines Auftrags möglich, ohne dass das
Backend die Protokolle des ganzen Systems lesen darf.

## Zugang zur KI

`AiSettings` hält Schlüssel, Modell und Adresse in der Tabelle `ai_settings`, damit Änderungen ohne Neustart gelten. Ohne Zeile
gelten `AI_API_KEY`, `AI_MODEL` und `AI_URL` aus der `.env`, eine Zeile mit leerem Schlüssel heißt „abgeschaltet“. Der Schlüssel
steht dort lesbar, weil das Backend ihn senden muss, und verlässt es nur zum Anbieter: API, Audit-Log und Protokolle nennen ihn
nie. Wird die Adresse geändert, verlangt der Server den Schlüssel neu, sonst ließe er sich an eine fremde Adresse schicken.

`radio/RadioLines` wählt den Wortlaut jedes Funkspruchs: feste Texte des Teams (`texts.radio.*`) oder Fassungen aus `radio_lines`, die die
KI geschrieben hat. Von diesen kommt der seit dem Start seltenste zuerst. Geschrieben wird im eigenen Thread, nur wenn in der letzten Stunde
gefunkt wurde, für acht Anlässe reihum. Angenommen werden nur Texte ohne Zahlen, mit denselben Platzhaltern wie ein fester Text und ohne
gesperrte Wörter. Schlägt eine Anfrage fehl, bleibt der Vorrat, der nächste Versuch kommt nach einer Stunde.

## Moderation und Wortfilter

`moderation/TextFilter` liest die Liste `moderation.words` und baut daraus einen regulären Ausdruck für ganze
Wörter (`*` am Anfang oder Ende auch für Wortteile). `mask` ersetzt in Chat und Rückmeldungen durch Sterne,
`requireClean` weist Namen und Beschreibungen ab, die andere sehen (Konto, Verbund, Gebäude, Fahrzeug). Der
Filter wirkt beim Speichern, Vorhandenes bleibt. Verwarnung, Stummschaltung und Sperre setzt
`admin/ModerationService`; eine Sperre erhöht `session_version` und beendet so die Sitzungen. IP-Sperren prüft
`users/IpBlocks` als Filter vor jeder Anfrage (Liste 5 Sekunden im Speicher), Teammitglieder ausgenommen.

## Ausrüstung und Erweiterungen

`vehicles/EquipmentService` kauft, verlädt und entfernt Ausrüstung (Tabelle `equipment`). `Catalog.equipped` liefert den
Fahrzeugtyp samt der Funktionen und Werte seiner verladenen Ausrüstung, alle Anforderungsprüfungen rechnen damit.
`buildings/Parking` verteilt Fahrzeuge und Ausrüstung auf eigene Plätze der Erweiterungen, der Rest braucht allgemeine
Stellplätze; `frontend/src/lib/equipment.ts` rechnet genauso. `missions/StationProfile` sagt, für welche Einsätze eine Wache
in Frage kommt (Gebäudetyp, `countsAs`, Erweiterungen, Spezialisierung).

## Funkrufnamen

`vehicles/CallsignService` vergibt beim Fahrzeugkauf den Namen aus dem Muster der Organisation. Das Land kommt
aus der Einstellung des Spielers oder aus der Lage der Wache (`geo/FederalStates`, vereinfachte Grenzen aus
`seed/geo/states.geojson`). Das THW hat bundesweit ein Muster nach seiner Funk-Rufnamen-Regelung (Stand 12.10.2021): `{ov}` zählt die Ortsverbände
eines Orts über alle Spieler (`buildings.radio_number`), eine Sperre hält die Namen eindeutig. Ohne Schema gilt `Florian {ort} {wache}/{kennung}-{nr}`. Die 16 Schemata stehen in
`callsign_schemes`, `codes_json` hält die Kennung je Fahrzeugtyp; `seed/callsigns.json` füllt nur fehlende. `vehicles.callsign_own` merkt sich, dass ein Spieler den Namen selbst geschrieben hat. Ortsverbände des Rettungsdienstes (`seg`) und Hubschrauber haben eigene Muster, die
`capabilities.callsign` des Fahrzeugtyps wählt.

`{kennwort}` steht für den Rufnamen der Dienststelle. `words_json` hält je Bereich (`police`, `highway-police`, `federal-police`, `customs`, `air`) eine
Liste aus Ort, Kennwort und Lage, `CallsignService.word` nimmt den Eintrag, der der Wache am nächsten liegt. Bei Hubschraubern zählt nur ein Standort im
Umkreis von 25 km, sonst heißt die Maschine „Christoph {ort}“. Die Autobahnpolizei nimmt ohne eigene Liste die der Polizei, ohne jeden Eintrag bleibt es bei
„Polizei {ort}“. `{folge}` ist beim ersten Fahrzeug leer, danach „-2“, „-3“. Nach einem Update, das Muster ändert, stehen die Spieler in
`callsign_renewals`; `VehicleService.renewCallsigns` benennt ihre automatischen Namen beim Start einmal um.

## Symbole

Gebäude- und Fahrzeugtypen verweisen im Feld `icon` auf ein mitgeliefertes Symbol oder mit `img:<Nummer>` auf
ein hochgeladenes. `content/IconService` nimmt nur PNG und JPEG an (kein SVG, das Skripte enthalten kann),
prüft die Bildgröße vor dem Entpacken und speichert das Bild neu berechnet als PNG in der Tabelle `icons`. So
ist es Teil jedes Datenbank-Backups. Verwendete Symbole lassen sich nicht löschen.

## Grafikpacks

Bilder der Spieler liegen neu berechnet in `graphic_images`, ein Pack als JSON in `graphic_packs`. `PackContent` prüft und begrenzt jeden Wert,
denn Farbe, Muster und Bildnummer landen im Browser in einer Stilangabe. Die Galerie zeigt eine Kopie der freigegebenen Fassung. Änderungen
am eigenen Pack wirken dort erst nach neuer Freigabe.

Mitarbeiter (`graphic_pack_members`) bearbeiten ein fremdes Pack unter der Sperre des Besitzers. Ihre Bilder gehören dem Besitzer, `uploader_id` hält
fest, von wem sie kommen. So bleibt das Pack vollständig, wenn jemand geht. Speichern mehrere, führt `mergePacks` im Browser die Änderungen zusammen,
`base` schützt den Rest.

Der Snapshot enthält keine Gestaltung. Der Client lädt `graphics/designs` getrennt und nach jedem `graphics.changed`. `looksOf` in
`frontend/src/lib/graphics.ts` löst auf, welches Bild gilt. Zuschneiden und Freistellen (`lib/imaging.ts`) laufen im Browser. Jedes Blitzmuster
wird einmal als CSS-Animation angelegt, deshalb kostet Blaulicht im Spiel keine Rechenzeit in JavaScript.

Fahrzeug, Anhänger und Abrollbehälter zeichnet und bewegt `frontend/src/lib/rig.ts`: `rigOf` baut das Bild, `poseRig` bringt es in jedem Bild in seine Lage. Karte und Probefahrt im Packeditor
(`RigPreview.vue`) nutzen beides, deshalb zeigt die Probefahrt genau das, was später auf der Karte fährt.
Im Spiel stehen diese Zeichen nur noch unter dem Mauszeiger, beim Verfolgen und in 3D. Alle übrigen malt die Karte aus `lib/figures.ts` und `lib/convoy.ts` mit denselben Maßen, siehe „Zeichnen der Karte“.
Wer `rig.ts` oder die Stile dazu ändert, ändert beide Seiten.
`MapTrial.vue` lässt den Entwurf auf einer eigenen Leaflet-Karte fahren. Die Strecke kommt von `GET graphics/drive` (`TestDrives`), gespeichert wird nichts.
`Picture.tune` (Farben, Strecken, Drehung) setzt `tuneStyle` als CSS-Filter um. Maße für Kupplung und Ladefläche liefert `extentOf`, denn sie hängen von Streckung und Drehung ab.
Hubschrauber bewegen sich über `Picture.motion`: Rotoren und Bildfolgen laufen als CSS-Animation, sobald die Karte dem Zeichen die Klasse `flying` gibt.

## Soundpacks

Töne liegen als WAV in `sound_files`, ein Pack als JSON in `sound_packs`. Galerie, Mitarbeiter und Sperren arbeiten wie bei den Grafikpacks. Umrechnen, Zuschneiden und der Tonbaukasten
(`lib/soundpack.ts`) laufen im Browser. Der Server nimmt nur ein festes Format an (`Wave`) und schreibt den Kopf der Datei neu, damit nichts anderes mitkommt.

Im Browser läuft jeder Ton über den Regler seiner Art (`bus` in `lib/sound.ts`) und den für alles zusammen. `loadSamples` in `sounds.ts` holt die Töne des gewählten Packs beim Start und nach jedem
`sounds.changed`. Fehlt einer, klingt es an dieser Stelle wie im Spiel üblich.

## Einsätze der Spieler

`own_missions` enthält Entwürfe und freigegebene Fassungen. Die freigegebene ist eine eigene Zeile (`state = APPROVED`, `origin_id` = Entwurf), deshalb wirkt eine Änderung erst nach neuer Freigabe, und
wer den Einsatz übernommen hat, behält ihn. `OwnMissionRules` lässt nur erlaubte Felder durch und rechnet die Vergütung aus. `OwnTemplates.of(userId)` liefert dem Generator die Vorlagen, die nur für diesen
Spieler gelten: eigene freigegebene und übernommene. Sie haben die ID 0, ihre Einsätze verweisen auf keine Zeile in `mission_templates`. „Ins Spiel für alle“ speichert die Vorlage über den
`ContentService` wie jede andere Änderung an Inhalten.

## Sperren und Gleichzeitigkeit

Reihenfolge der Sperren:

1. Beratungssperre je Verbund (`Memberships.lockAlliance`, `pg_advisory_xact_lock`): ordnet Beitritt, Ränge,
   Austritt, Auflösung und den Start von Großlagen nacheinander
2. Mitgliedszeile (`Memberships.hold`, `FOR SHARE`): Wer gerade austritt oder entfernt wird, wartet, bis die
   laufende Aktion fertig ist, und räumt danach auf
3. Einsätze, aufsteigend nach ID (`MissionRepository.lock`)
4. Bereitstellungsraum (`StagingAreas`: `hold` beim Hinschicken und Zurückholen, `lock` beim Auflösen), danach Gebäude (`BuildingService.lock`)
5. Fahrzeuge
6. Bei Gestaltung: das Pack (`GraphicsService.hold`), danach Konto und Zeile in `user_graphics` (`GraphicsService.lock`), bei Soundpacks ebenso (`SoundPacks`)
7. Bei eigenen Einsätzen: das Konto des Verfassers oder Übernehmers, danach Zeilen in `own_missions`
8. Generator-Auftrag des Spielers (Job `mission.generate`)
8. Credits der Spieler, aufsteigend nach ID (`TreasuryService.income`)
9. Verbundszeile mit der Kasse, ganz zuletzt

Für Schritt 1 dient eine eigene Sperre statt der Verbundszeile, weil die Kasse diese Zeile erst am Ende eines
Einsatzes braucht. Nicht jeder Weg braucht alle Stufen.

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
- Credits ändert nur `EconomyService.book` mit einem bedingten `UPDATE`: Ausgaben brauchen genug Credits, Einnahmen gehen immer.
  Nur `takeBack` darf ins Minus buchen, für zurückgeholte Newsletter-Credits und die Verbundsabgabe auf eine Einnahme.
  Eine Prüfung in der Datenbank gibt es dafür nicht mehr.

## Bereitstellungsräume

`vehicles.staging_id` nennt den Raum, zu dem ein Fahrzeug gehört. Es bleibt dort eingetragen, bis der Spieler es heimschickt oder der Raum
verschwindet, auch während eines Einsatzes. `VehicleService.release` führt freie Fahrzeuge deshalb zum Raum statt zur Wache.

Im Raum hat ein Fahrzeug Status 2 wie auf der Wache. Was nur auf der Wache geht (Besatzung ändern, verkaufen, versetzen, Lehrgang), prüft
deshalb `Vehicle.atStation()`, im Frontend `isHome`, und nie allein den Status. Dienstzeiten gelten im Raum nicht.

Räume mit `user_id` gehören einem Spieler, ohne sie sind sie global. `staging_links` ordnet einem globalen Raum beliebig viele geplante (`deployment_id`) und laufende
(`mission_id`) globale Lagen zu, eine Lage hat höchstens einen Raum. Endet eine Lage, fällt nur die Zuordnung weg. Ob der Raum noch gebraucht wird, entscheidet der Job
`staging.close` unter der Sperre des Raums, denn wer schon einen Einsatz gesperrt hat, soll nicht auf den Raum warten.

Zum Beginn einer Lage alarmiert der Job `staging.engage` alle Fahrzeuge des Raums. Bei einer Störung des Routings läuft er noch einmal. Wen er von unterwegs nicht erreicht, den holt `staging.follow`
nach der Ankunft im Raum nach.

Eine Wachbesetzung (`StationCover`) ist ein Raum mit `covers_id` an der leeren Wache. Disponenten setzen Fahrzeuge dort anders als in den übrigen Räumen ein. Der Job `staging.cover` löst ihn auf,
sobald ein eigenes Fahrzeug zurück ist.

## Behandlungsplatz

Fahrzeuge mit `treatmentPlaces` bauen an der Einsatzstelle einen Platz auf: `vehicles.post_at` ist der Zeitpunkt, ab dem er steht. Ab dann gibt `Catalog.typeOf` dem Fahrzeug die Funktion RTW und so viele
Plätze für Personen. Übergebene Patienten sind `ADMITTED` mit `post_id`, der Job `person.leave` macht den Platz wieder frei. `post_paid` sorgt dafür, dass jede Person nur einmal vergütet wird.
`VehicleRepository.tryUpdate` löscht `post_at`, sobald das Fahrzeug die Einsatzstelle verlässt. Endet der Einsatz, legt der Job `treatment.clear` für alle, die noch dort liegen, einen Krankentransport an. Dort
ist kein neuer Behandlungsplatz erlaubt.

## Routing und Zeitstempel

Der Routing-Dienst lauscht nur auf 127.0.0.1 und bietet `/route`, `/detour`, `/matrix`, `/coverage`, `/snap` und `/health`. Das
Profil `einsatzfahrt` schließt Fuß-, Feld- und Waldwege aus.

Eine Route ist eine Polyline aus `[lon, lat]` mit `times[i]` = Millisekunden seit Abfahrt je Punkt.
GraphHopper liefert die Fahrzeit je Straßenabschnitt; innerhalb eines Abschnitts wird sie nach Strecke auf
die Punkte verteilt. Das Backend skaliert die Zeiten: Anfahrt mit `routing.emergencyFactor` mal
`speedFactor` des Fahrzeugtyps, ohne Sonderrechte zählt `speedFactor` nur, wenn `speed.capped` aus ist, jeweils mal `routing.speedFactor` und nachts mal `night.speedFactor`. Beim Transport gilt der Faktor für
Sonderrechte nur für Patienten, nicht für Gefangene. Das Wetter bremst die Straße, erst danach greift das Höchsttempo des Fahrzeugs.

Gespeichert werden Route, `depart_at` und `arrive_at`. Server (`Route.positionAt`) und Client
(`frontend/src/lib/route.ts`) berechnen die Position daraus; der Server sendet keine Positionen. Eine
Alarmierung auf der Rückfahrt startet an der aktuellen Position.

### Kreuzungen, Blaulicht und Horn

Der Routing-Dienst liefert zu jeder Route die Kreuzungen (`junctions`): Stellen mit mindestens vier befahrbaren Straßen
und jedes Abbiegen. Er liest sie aus dem vorhandenen Straßennetz, ein neuer Import ist nicht nötig. Ampeln kennt er nicht.

Bei Blaulichtfahrten (`emergency`) bremst der Client vor jeder Kreuzung auf 30 % ab und beschleunigt danach
(`brakeAtJunctions` in `lib/route.ts`). Dazwischen fährt das Fahrzeug etwas schneller, sodass es an jeder Kreuzung und am
Ziel zu den Zeiten des Servers ist. Ankunft, Hilfsfrist und AAO ändern sich dadurch nicht. Zwischen Kreuzungen
weicht die gezeichnete Position wenige Meter von `Route.positionAt` ab.

Das Horn erzeugt `lib/siren.ts` mit der Web-Audio-Schnittstelle, es gibt keine Tondateien. Zu hören ist es ab Zoomstufe
16 und nur vom Fahrzeug, das der Kartenmitte am nächsten ist. `capabilities.horn` legt es fest: `air` ist ein
Presslufthorn, `electric` ein E-Horn, `mixed` (RTW und NEF) wechselt an Kreuzungen vom E-Horn zum Presslufthorn. Beim
THW wählt der Spieler das Horn je Fahrzeug (`vehicles.air_horn`).

### Pumpenleistung

`capabilities.pump` ist die Pumpenleistung in Litern pro Minute. Verlangt ein Einsatz sie (Regel `capability` mit `key`
`pump`), bestimmt `RequirementRules.pumpSpeed` das Tempo der Abarbeitung: vorhandene durch geforderte Leistung, mindestens
1, höchstens `missions.pumpMaxFactor`. Ändern sich die Fahrzeuge vor Ort, rechnet `MissionService.evaluate` das Ende neu
aus und plant einen weiteren Job. Der alte Job läuft ins Leere, weil er `work_ends_at` prüft.

Einzelrouten werden eine Stunde in Redis gespeichert, Umleitungen (`/detour`, Strecke um gesperrte Punkte herum) nicht. Fahrzeiten im Einsatzfenster kommen aus `/matrix`. Ist der
Dienst nicht erreichbar, gibt es keine Luftlinien-Ersatzroute, die Aktion schlägt mit 503 fehl.

`vehicles/Journeys` ist der einzige Ort, der Wege und Fahrzeiten bestimmt. Luftfahrzeuge (`capabilities.air`) fliegen
mit `Route.straight` und fester Geschwindigkeit; Sonderrechte und Nachtfaktor gelten nur auf der Straße. Alles andere
fragt den Routing-Dienst.

### Staus, Sperrungen und Wetter

`vehicles/Traffic` füllt jede Minute die Autobahnen ganz Deutschlands auf die Zahl auf, die zu Wochentag und Uhrzeit passt (`traffic_events`, Orte aus den POIs der Art `MOTORWAY`), und legt Störungen in Innenstädten in
der Nähe anwesender Spieler an. Woanders entsteht nichts. Staus auf der Autobahn bremsen nur schnelle Abschnitte, nicht die Straße daneben. Sie wirken nur auf Fahrten, die danach beginnen: Im Stau dauert der betroffene Teil der
Strecke länger, um eine Sperrung wird mit `/detour` eine echte Umleitung gerechnet, sonst hält das Fahrzeug drei Minuten. `/matrix` und damit die Zeiten vor dem Alarmieren kennen Störungen nicht.
Das Wetter (`content/WeatherService`) berechnet jeder Server aus Ort und Zeit, ohne Speicher und ohne fremden Dienst.

## Organisationen

Alle Organisationen stehen an einer Stelle: `content/Organization` im Backend, `lib/orgs.ts` im Frontend. `feature.org.*` schaltet sie einzeln ab: Gebäude und Fahrzeuge bleiben, es gibt nur keine
neuen Käufe und Einsätze. Amtshilfe steht je Einsatz in `missions.aid_until`, Abschnitte (Strecke sperren, Suche, Verfolgung, Bombe) in `missions.phases_json`.

`missions/Chases` plant Verfolgungsfahrten: Trifft die erste Streife ein, entsteht aus bis zu fünf Teilstrecken ein Fluchtweg auf echten Straßen (`missions.flight_json`). Jede Streife bekommt denselben Weg
als eigene Route, etwas dahinter und bis zum Aufholen schneller. Browser und Server rechnen die Orte wie bei jeder Fahrt aus Route und Uhrzeit. Hält der Wagen, zieht `missions.geom` dorthin um.

## Laufbahn, Fahrzeugmarkt und Bank

- `staff/Careers` sammelt beendete Einsätze und verbucht sie kurz darauf in eigenen Transaktionen. Rang und Alter ergeben sich aus Einsätzen und Geburtstag, nur Beförderung und Ruhestand sind Ereignisse
- `vehicles/VehicleTrade`: Ein geliehenes Fahrzeug steht mit `building_id` beim Leihenden, `home_id` nennt die Heimatwache, deren Stellplatz belegt bleibt. Rückgaben prüft ein Zeitplan jede Minute.
  Reihenfolge der Sperren: erst Gebäude, dann Spieler, jeweils nach aufsteigender Id
- `economy/BankService` zieht die Raten täglich ein. Was fehlt, wandert mit Gebühr in die nächste Rate

## Feuerwehrtechnisches Zentrum

- Umrüstungen stehen in Prozent am Fahrzeug (`refits_json`). `Catalog.typeOf(fahrzeug)` liefert den Fahrzeugtyp mit eingerechneter Umrüstung, alles, was Tank, Pumpe, Ladefläche oder Tempo braucht, geht darüber.
  Der Browser rechnet in `lib/refit.ts` genauso
- `vehicles/RefitService` vergibt die Arbeitsplätze aller Zentren eines Spielers. Eine laufende Umrüstung ist eine Zeile in `refits` und ein Auftrag `refit.finish`. Das Fahrzeug fährt dafür hin und zurück
- `missions/FireDepot` rechnet Schlauch- und Atemschutzpflege ein. Mehrere Zentren wirken nicht mehrfach

## Tempo und Ampeln

- `vehicles/Journeys` baut jede Fahrt: Straßentempo, Zuschlag für Sonderrechte, Höchsttempo des Fahrzeugs, dann Ampeln, dann das echte Fahrverhalten, zuletzt ein Booster. Beginnt der erst unterwegs, verkürzt `Route.hurried` den Rest; `boost` in der Route merkt sich, was schon eingerechnet ist. Ohne Sonderrechte bleibt die Fahrt im Tempolimit
- `vehicles/TrafficLights` hält die Standorte der Ampeln aus `pois` (Art `SIGNAL`) sortiert im Speicher und legt Wartezeiten in die Strecke. Der Browser sieht nur die fertigen Zeiten
- `routing/Motion` macht aus dem Fahrplan eine Fahrt mit Anfahren, Bremsen vor Kurven, Kreuzungen und Halten und Ausrollen. Werte je Größenklasse. Es fügt nur so viele Stützpunkte ein, wie dafür nötig sind, und setzt `Route.smooth`. Ohne das Feld (alte Fahrten, Schalter `speed.smooth` aus) bremst wie früher der Browser vor Kreuzungen (`brakeAtJunctions`)
- Schätzungen (`Journeys.times`) und die Abdeckungskarte rechnen den üblichen Zeitverlust pauschal ein (`LOSS_*`), denn Kurven und Ampeln stehen erst mit der Route fest
- `lib/route.ts` rechnet die Geschwindigkeit aus der Bewegung, die das Fahrzeug auf der Karte wirklich macht

## Suchmaschinen

- `site/SearchSite` ergänzt die gebaute `index.html` um Titel, Beschreibung und Text. Vue ersetzt den Text beim Start. Antwortet das Spiel nicht, liefert Nginx die unveränderte Datei

## Klinikbetrieb

- `clinics/ClinicPlan` rechnet ohne Datenbank: Aus dem Weg der Diagnose (`seed/clinic-cases.json`), der Dringlichkeit und den freien Plätzen entsteht für jeden Patienten eine Liste von Schritten mit Beginn und Ende.
  Fehlt ein Bereich, springt ein anderer ein, die Behandlung dauert dann länger
- `ClinicService` nimmt Patienten auf und plant neu, sobald jemand Dringenderes kommt. Es sperrt immer zuerst das Gebäude. `TransportService` richtet die Liegezeit im Bett danach
- `ClinicOperations` erledigt den Rest im Takt weniger Sekunden, abgeleitet aus Zeitstempeln in der Datenbank: Entlassungen, Verlegungen, stündliche Abrechnung und Patienten, die von selbst kommen. Ein
  Neustart holt Versäumtes nach
- `ClinicDesk` ist die Anmeldung: Mit der Abfahrt reserviert `TransportService.depart` unter der Sperre des Gebäudes den nötigen Bereich (`mission_persons.announced_station`). `ClinicService.plan` nimmt Angemeldete schon unterwegs in den Belegungsplan auf und stellt sie allen anderen voran. Nach der Anmeldung richten sich Dauer der Übergabe und
  Aufschlag. Eine Abmeldung ist nur ein Zeitpunkt in `clinics.closed_until`, sie läuft ohne Job von selbst ab
- Anschlussreha: Bei der Entlassung legt `ClinicOperations.rehab` einen neuen Fall mit der Herkunft `REHAB` an. Der alte bleibt abgeschlossen, das Bett aus `person.leave` wird also frei. Ohne eigene Rehaplätze wartet der neue Fall auf
  eine gewöhnliche Verlegung. Plätze zählt `ClinicService.rehabPlaces`, wer unterwegs ist, belegt schon einen
- `ClinicGroups` verbindet Häuser desselben Besitzers (`clinics.group_id`). Vorteile und gemeinsame Krankenwagen werden bei jeder Abfrage berechnet, nichts davon ist gespeichert. Wem ein Krankenwagen gehört, steht in `clinic_trips.lender_id`
- Patienten, die von selbst kommen, belegen keine Betten aus `person.leave`, sondern nur Plätze in den Bereichen

## Kreisgrenzen

`routing/BoundaryScan` liest beim Aufbereiten der Ortsdaten die Grenzrelationen der Ebenen 4, 6 und 8 (davon nur Städte, die Großen Kreisstädte stehen in `grosse-kreisstaedte.txt`), `geo/GeodataImporter` vereinfacht sie und legt sie fertig für den Browser in `borders` ab.

## Echte Wachen auf der Karte

`PoiKinds` im Routing-Modul erkennt Wachen, Ortsverbände und Krankenhäuser an ihren OpenStreetMap-Angaben und legt sie als eigene Arten in `pois` ab. `geo/RealStationController` gibt sie je Art aus, der Browser
zeichnet sie weit weg als Punkte auf Kacheln und ab Zoom 11 als Zeichen (`lib/realStations.ts`). Einsätze entstehen an Polizei-, Rettungs- und THW-Standorten dadurch nicht. Schulen für Einsatzkräfte haben in OpenStreetMap kein eigenes Merkmal, der Controller erkennt sie am Namen. Luftrettung, Zoll, Bundespolizei und die übrigen Dienststellen ordnet `PoiKinds.service` nach Merkmal, Name oder Betreiber zu.

## Lehrgänge aus der Wachenübersicht

`lib/courseplan.ts` stellt aus den Lücken der Wachen fertige Anmeldungen zusammen: Leute, Fahrzeuge und Lehrsäle, niemand und nichts doppelt. `CourseStarter.vue` zeigt den Plan und schickt je Lehrgang die üblichen Anfragen `POST /buildings/{id}/courses` oder `POST /courses/{id}/participants`. Alle Regeln prüft weiter der Server.

## Hubschrauber und Landeplätze

`helipad` an `capacity` oder an einer Erweiterung macht ein Haus mit Betten anfliegbar (`BuildingType.landing`). `TransportService.reachable` filtert die Ziele. Erreicht ein Hubschrauber gar keine Klinik, gibt `PersonCare.handOver` den versorgten Patienten an ein anderes Fahrzeug vor Ort ab.

`PlayArea.contains` rechnet mit einer vereinfachten Landesgrenze. An Nord- und Ostsee und am Bodensee gilt deshalb ein Rand von rund 3 km, sonst wären Häfen und Inseln gesperrt. An den Landgrenzen sind es rund 300 Meter.

## Zeichnen der Karte

Fahrzeuge, Wachen, Krankenhäuser und Schulen sind in 2D keine Elemente der Seite, sondern Bilder auf zwei Flächen: Wachen unter den Einsätzen, Fahrzeuge darüber. So kostet ein Fahrzeug mehr kaum Zeit.

- `MapPanel.vue` rechnet weiter in jedem Bild für jedes Fahrzeug den Ort auf seiner Strecke aus. Was nicht im Ausschnitt liegt, prüft es nur ein paar Mal je Sekunde
- `lib/surface.ts` teilt jede Fläche in Kacheln. Es gibt nur Kacheln, auf denen etwas ist, und neu gemalt wird nur, wo sich etwas geändert hat. Beim Verschieben wandern sie mit der Karte (`place`), beim Gleiten mit Plus und Minus folgt `lib/camera.ts` der Bewegung der Kartenkacheln
- `lib/painterWorker.ts` malt in einem eigenen Thread. `lib/painter.ts` dreht dafür jedes Bild je Richtung nur einmal und kopiert es danach. Kann der Browser das nicht, malt die Seite mit demselben Code selbst. Stürzt der Thread ab oder hängt er rund fünf Sekunden, startet `lib/surface.ts` einen neuen, wenn er vorher schon lange gut lief, sonst übernimmt die Seite
- `lib/stamps.ts` stellt jedes Bild einmal je Zustand (Blaulicht, Bremslicht, Nacht) und Größe her, `lib/figures.ts` beschreibt, was darauf ist. Fehlt ein hochgeladenes Bild, wird der Rest gezeigt und das Bild nach 30 Sekunden noch einmal geholt
- `lib/standIns.ts` tauscht das Bild unter Mauszeiger oder Finger gegen das echte Zeichen von Leaflet. Hinweis, Menü, Verfolgen und Aufziehen eines Behälters laufen deshalb wie gewohnt. Für Tastatur und Vorlesegeräte liegt alles im Ausschnitt als unsichtbare Liste von Knöpfen neben der Karte
- Ab einer bestimmten Zahl im Bild werden Fahrzeuge zu Punkten (`crowdAt` in `lib/quality.ts`). Weit herausgezoomt liegt die Grenze viel niedriger, denn dort stehen Kolonnen so dicht, dass ihr Blaulicht Wachen und Einsätze verdeckt
- In 3D bleiben alle Zeichen echte Elemente, denn die Szene stellt jedes einzeln in den Raum

## 3D-Karte

Leaflet bleibt die Karte des Spiels. Die 3D-Ansicht (`lib/scene.ts`, MapLibre GL) liegt nur darunter und zeichnet Boden, Gelände, Gebäude, Linien und Flächen. Dafür ersetzt sie an der Leaflet-Karte `latLngToLayerPoint` und `layerPointToLatLng` durch die Rechnung der Szene, so landen Zeichen, Hinweise und Menüs an der richtigen Stelle im Raum. Alles Übrige im `MapPanel` weiß nichts von 3D. Beim Abschalten gelten wieder die Rechnungen von Leaflet.
Der Browser lädt die 3D-Technik erst beim Einschalten. Gebäude (`/stadt`) und Höhen (`/relief`) kommen über den Kachel-Cache von Nginx. `/stadt.json` nennt den aktuellen Stand der Gebäude, fehlt er, gibt es nur keine Gebäude.

## Zweites Fenster

`?fenster=karte` und `?fenster=listen` öffnen dieselbe Anwendung mit nur einem Teil der Oberfläche. Beide Fenster haben ihre eigene Verbindung zum Server und reden über einen `BroadcastChannel`
(`src/second.ts`) miteinander: Lebenszeichen, „auf der Karte zeigen“ und Bauen. Töne und Hinweise kommen nur aus dem Hauptfenster.

## Stream Deck

Das Plugin (`streamdeck/`) läuft in der App von Elgato auf dem Rechner des Spielers. Es kennt keine Spielregeln: Es fragt alle 2,5 Sekunden den Stand ab, solange eine seiner Tasten zu sehen ist, zeichnet daraus die Tasten und schickt Tastendrücke an den Server. Der reicht sie über den WebSocket an das zuletzt benutzte Browserfenster weiter, und `frontend/src/deck.ts` löst dort dasselbe aus wie ein Klick. So gelten Rechte, Prüfungen und Einstellungen des Spiels unverändert, und ein verlorener Schlüssel kann nicht mehr als diese Tasten.
Damit der Server weiß, was offen ist, meldet jedes Fenster bei verbundenem Gerät seine Auswahl (`DeckDesk`, nur im Arbeitsspeicher). `DeckFilter` meldet das Plugin mit seinem Schlüssel an und nur unter `/api/v1/deck/`.
`streamdeck/src/keys.ts` beschreibt jede Taste, `face.ts` zeichnet sie, `link.ts` spricht mit dem Server. Eine neue Taste braucht einen Eintrag in `keys.ts` und in `manifest.json`, eine Aktion in `deck.ts` und bei Einstellungen ein Feld in `ui/taste.js`. Ein Test vergleicht die Listen. `npm run build` prüft das Plugin mit den Regeln von Elgato und packt es, `build-release.sh` legt es zum Herunterladen ins Paket.

## Gelände

`TerrainScan` im Routing-Dienst liest aus den OSM-Daten Punkte an Ufern (Seen, benannte Flüsse und Kanäle), Berge
(Gipfel ab 400 m, Felsen) und die Meeresküste, höchstens zwei je Art und Quadratkilometer. Der Import schreibt sie in die
Tabelle `terrain`. `BuildingService` prüft damit den Standort, `LocationFinder` legt die Einsätze dorthin: Umkreis der
Wache mal 2,5, mindestens 10 km, höchstens 1 km von einer erreichbaren Straße. Ohne passenden Punkt entsteht kein solcher Einsatz.
Dazu kommen echte Einrichtungen und Landschaften (Schulen, Tankstellen, Bahnhöfe, Wälder …): `PoiKinds` ordnet die OSM-Tags
den Arten aus `Poi` zu, der Import schreibt sie in die Tabelle `pois`. Nennt eine Vorlage solche Arten in `locationTypes`,
sucht `LocationFinder` sie zuerst im Einsatzradius und dann so weit wie Gelände. Gibt es keine, fällt der Einsatz aus und der
Generator nimmt eine andere Vorlage. Solange `pois` leer ist, entsteht er an einer gewöhnlichen Adresse. Namen behalten nur
öffentliche Einrichtungen und Landschaften, Geschäfte und Betriebe heißen „Geschäft“ oder „Lagerhalle“.

`--geodata <osm.pbf> <ziel>` erzeugt nur Orte, Gelände und Einrichtungen, ohne den Graphen neu zu berechnen.

## Einführung

`settings.tutorial` steht bei neuen Konten auf `true`. Der Schritt wird nicht gespeichert, sondern aus Wachen,
Fahrzeugen und Einsätzen abgeleitet (`lib/tutorial.ts`). Der erste erfolgreiche eigene Einsatz beendet sie. In der
einfachen Ansicht folgt ein Glückwunsch (`CheerCard`), sonst öffnen sich die Lektionen mit Bildern (`lib/tour.ts`). `lib/tutorial.ts` beschreibt die zwölf Organisationen zum Start; angeboten wird nur, was laut
Katalog ohne andere Gebäude (`minBuildings` 0) oder als allererstes (`firstStation`) baubar ist. `ConstructionService.build`
prüft das unter der Bausperre, nimmt dann `Prices.firstBuilding` und meldet `StartEquipmentOrdered`, worauf `EquipmentService`
die Anhänger der Wache einbucht. Beim THW wählt der Spieler einen Fachbereich (`capacity.startAreas`). Dessen
Erweiterung trägt `ConstructionService.build` ohne Kosten und ohne ihre Voraussetzungen ein, aber nur im ersten Gebäude
dieses Typs. Fehlende Pflichtausbildungen des ersten Fahrzeugs ergänzt `PersonnelService.qualify`.

Neue Spieler wählen vorher zwischen ihrer eigenen Stadt und der Übungsstadt. `tutorial/PracticeService` merkt sich beim Beginn Credits und Rangpunkte
in `users.practice_json` und stellt sie am Ende wieder her. Gebäude, Einsätze und Buchungen der Übung löscht es, Geschenke des Teams bleiben. Die
Übung nutzt dieselben Regeln wie das Spiel, nur Bauen ist sofort fertig.

Die Führung im Spiel besteht aus Hinweisen (`lib/guide.ts`). Jeder zeigt auf ein Element mit passendem `data-guide`. Eine Liste
nennt zuerst das Ziel und dahinter den Weg dorthin, gezeigt wird das erste sichtbare und nicht gesperrte Element. `guide.ts` (Pinia)
wählt die Liste: Einführung nach dem abgeleiteten Schritt oder eine der Lektionen. `GuideLayer` zeichnet Rahmen, Pfeil und
Sprechblase; sie liegt einmal über dem Spiel und in jedem Fenster, nur die oberste arbeitet. Fehlt das Ziel einer Lektion, geht es
nach kurzer Zeit ohne Pfeil weiter. Erledigte Lektionen stehen in `settings.lessons`. Die Zeichnungen entstehen in `lib/pictures.ts`.

Solange `settings.learning` gesetzt ist, nennt die Leiste das nächste Ziel (`lib/goals.ts`). Ob es erreicht ist, ergibt sich aus dem
Spielstand. Geschaffte Ziele stehen zusätzlich als `done…`, übersprungene als `skip…` in `settings.lessons`, damit sie nicht wieder aufgehen.

`settings.simple` schaltet die einfache Ansicht ein (`game.simple`). Sie blendet nur aus, was gerade nichts bewirkt; was man zum Spielen
braucht, muss auf jedem Bildschirm erreichbar bleiben. Admins sehen in der Leseansicht immer die volle Ansicht.

Animationen stehen in den Styles. `lib/motion.ts` schaltet sie je Gerät ab (Klasse `still`), Code fragt `isStill()`. Endlose Animationen
ändern nur `opacity` und `transform`.

## Grenze und Statistik je Wache

`missions.building_id` nennt die Wache, in deren Umkreis ein Einsatz entstand. Der Generator wählt nur Vorlagen, für die eine Wache mit
freiem Platz in Frage kommt: `missions.perStation` plus einer je `missions.vehiclesPerExtra` Fahrzeuge. `StationStatistics` rechnet die
Vergütung nach Zahl der eingetroffenen Fahrzeuge auf deren Wachen um (`mission_vehicles.building_id`, bei Transporten
`mission_persons.carried_from`). Stichworte laufender, noch nicht geklärter Notrufe erscheinen dort nicht.

## Leben auf Discord

Jede Funktion hat eine eigene Klasse, `DiscordBot` verteilt nur Ereignisse und den Minutentakt: `DiscordBase` (Rollen, die jeder trägt, und die
eigene des Bots), `DiscordRooms` (Sprachkanäle auf Zeit), `DiscordLevels` (Punkte und Stufen), `DiscordGames` (Quiz und Blitzalarm),
`DiscordGiveaways`, `DiscordPulse` (Adresse und Zahlen oben in der Kanalliste, Vorschläge). `DiscordLife` hält ihre Einstellungen. Credits bucht immer
`EconomyService`; wer schon bekommen hat, entscheidet eine Zeile in der Datenbank, nicht der Bot, so zahlt ein Neustart nichts doppelt.

## Fragen an die KI auf Discord

`help/Knowledge` sucht zu einer Frage heraus, was das Spiel über sich weiß, höchstens 9.000 Zeichen. Quellen sind alle `KnowledgeSource`: `Handbook`
(`handbuch.md`, Platzhalter wie `{missions.perStation}` füllt es aus den Einstellungen), `ContentKnowledge` (Inhalte mit geltenden Preisen),
`ChangeKnowledge` (Changelog) und `admin/SettingsService` (Einstellungen in Worten). Abgeschaltete Funktionen stehen immer dabei. Die Suche vergleicht
Wortstämme (`Words`) ohne fremden Dienst, der Index hält fünf Minuten und entsteht nach jeder Änderung neu. `discord/DiscordQuestions` schickt Frage und Auswahl
an den eingerichteten Anbieter, ohne Namen. **Wer eine Funktion ändert, die im Handbuch vorkommt, ändert `handbuch.md` mit.**

## Verknüpfen über Discord

`DiscordLogin` nutzt den Ablauf mit Autorisierungscode und die Bereiche `identify` und, mit `discord.restore`, `guilds.join`. Ein Zufallswert in der Sitzung ordnet Hin- und
Rückweg einander zu und gilt einmal. Das Zugriffstoken dient einer einzigen Abfrage und wird nicht gespeichert, nur das Token zum Erneuern bleibt (siehe unten). Das Client-Secret
verlässt das Backend nur in Richtung Discord. Der Rückweg endet immer mit einer Weiterleitung ins Spiel.
Wie beim Code muss der Spieler auf dem Discord-Server sein.

## Mitglieder auf Discord zurückholen

Stimmt der Spieler `guilds.join` zu, steht das Token zum Erneuern in `discord_links.refresh_token`. Es gilt nur einmal, deshalb läuft in `DiscordRestore`
alles, was eins verbraucht, auf einem einzigen Faden, und das neue ist gespeichert, bevor das Zugriffstoken benutzt wird. Alle 14 Tage erneuert der
Takt jedes Token, `invalid_grant` löscht es. Das Token einer anderen Anwendung (`restore_app`) rührt er nicht an, sonst wäre es damit verloren. Beim
Beenden wartet der Server auf die laufende Anfrage. Hat der Spieler die Erlaubnis zurückgezogen (`restore_declined`), gibt eine Anmeldung mit Discord sie nicht wieder. Ein Lauf ist eine Zeile in `discord_restores`, sein Stand steht je Mitglied in `restore_id` und
`restore_result`, so geht es nach einem Neustart weiter. Kein Endpunkt gibt ein Token heraus.

Verlässt jemand den Server, setzt `DiscordBot` `left_at`. Erst zehn Minuten später löst der Takt die Verknüpfung, vorher prüft er den Audit-Log. Bei Rauswurf,
Bann, Bereinigung oder mindestens `discord.attackLeaves` Abgängen in der Stunde davor oder danach setzt er stattdessen `left_kept`, ab einem Drittel davon entscheidet er erst nach einer Stunde. Gezählt wird in `discord_departures`, denn die Zeilen in
`discord_links` sind nach dem Lösen weg. Der Zeitraum richtet sich nach `left_at` und nicht nach jetzt, sonst wirkte ein Angriff vor einem langen Ausfall harmlos. Ereignisse von JDA kommen auf mehreren Fäden
und damit auch einmal in falscher Reihenfolge, deshalb fragt er vor dem Lösen noch einmal nach, ob das Mitglied wirklich fehlt.

## Pflicht zur Verknüpfung mit Discord

`DiscordGate` weist Anfragen von Konten ohne Verknüpfung mit 403 und `discordRequired` ab, solange der Bot verbunden, die Pflicht
eingeschaltet und eine Einladung vorhanden ist. `LiveSessions` trennt offene WebSocket-Verbindungen. Ohne Verbindung zu Discord ruht
die Sperre. Frei bleiben Anmeldung, Profil, Verknüpfung und der Admin-Bereich.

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

### Fenster rund um die Karte

- `lib/layout.ts` rechnet eine Anordnung in Rechtecke um: Spalten links und rechts, eine Reihe unter der Karte, die Karte bekommt den Rest.
  Auch Ziehen, Größe ändern und Ablegen sind dort reine Funktionen, geprüft in `tests/layout.test.ts`
- `layout.ts` hält die Anordnung und speichert sie verzögert über `PUT /me/settings`. Der Server prüft nur die Form (`WindowLayout`), welche
  Fenster es gibt, weiß allein die Oberfläche. Fehlende Fenster ergänzt `normalize` an ihrem üblichen Platz
- Alle Fenster sind Geschwister mit fester Reihenfolge im Dokument und ändern nur ihre Lage. Deshalb bleiben Filter und angefangene Texte erhalten
- `floating` enthält Fenster, die frei über der Karte liegen, als Anteile der Spielfläche. Das letzte liegt oben. `menu` ist die Seite des Menüs
- `only` lässt für die einfache Ansicht Fenster weg, ohne die gespeicherte Anordnung zu ändern
- Ein neues Fenster braucht einen Schlüssel in `WindowKey`, einen Eintrag in `WINDOWS` und in der ersten Vorlage sowie ein `WindowFrame` im `Dashboard`
- Unter 1200 Pixeln gibt es Reiter statt Fenster. Während Einführung und Lektionen sind Einsätze, Wachen und Funk immer offen
- Meldet der Server nach einem neuen Verbindungsaufbau eine andere Version, lädt sich die Seite neu (`checkVersion` in `game.ts`)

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
| `equipment-types.json` | Anhänger, Abrollbehälter und Rollcontainer mit Zugfahrzeugen (`carriers`) und Fähigkeiten |
| `building-types.json` | Gebäudetypen mit Grundausstattung (`capacity`, auch Personal und Lehrsäle) und Erweiterungen (`extensions`) |
| `trainings.json` | Lehrgänge mit Dauer, Kosten und Schule |
| `mission-templates.json` | Einsatzvorlagen; `unlock` (Gebäude, Fahrzeugzahl), `locationTypes` (`ADDRESS`, `ROAD`, `WATER`, `MOUNTAIN`, `COAST` und die Arten aus `Poi`), `weight`, `escalations`, `reinforcements`, `patients`, `prisoners`, `call` (Meldebild für den Notruf) |
| `settings.json` | Spieleinstellungen |
| `patient-details.json` | Angaben des Anrufers zum Patienten |
| `situation-reports.json` | Sätze für Lagemeldungen |
| `recruiting-rules.json` | Stichwörter für die Bewertung der Öffentlichkeitsarbeit ohne KI |
| `callsigns.json` | Funkrufnamen-Schema und Kennung je Fahrzeugtyp für jedes Bundesland |
| `geo/germany.geojson`, `geo/states.geojson` | Landesgrenze und Grenzen der Bundesländer |

Vorlagen mit `major: true` sind Großlagen (bis 20 Patienten bzw. Gefangene statt 10). Mit `site` (`name`, `lat`, `lon`, `km`) liegen sie immer in
diesem Gebiet, `LocationFinder.at` sucht dort einen der `locationTypes`, sonst eine Straße.

`unlock.vehicles` zählt nur die eigenen Fahrzeuge der Organisation, zu der die Vorlage gehört (`org`).
Gebäude ohne Stellplätze erhöhen die Zahl gleichzeitiger Einsätze nicht und ziehen keine Einsätze an.

Spieleinstellungen für Personen, Transport, Personal und Verbünde:

| Schlüssel | Vorgabe | Bedeutung |
|---|---|---|
| `economy.patientCredits` | 300 | Credits je Patiententransport |
| `economy.wrongDepartmentFactor` | 0.5 | Anteil davon ohne passende Fachabteilung. Den Aufschlag mit ihr nennt der Gebäudetyp (`bonus`) |
| `economy.prisonerCredits` | 200 | Credits je Gefangenentransport |
| `transport.handoverSeconds` | 45 | Dauer der Übergabe |
| `transport.bedMinutes` | 20 | so lange ist ein Bett belegt |
| `transport.cellMinutes` | 20 | so lange ist eine Zelle belegt |
| `staff.salary` | 20 | Gehalt je Hauptamtlichem und Disponenten und Abrechnung |
| `staff.salaryHours` | 4 | Abstand der Abrechnungen in Stunden |
| `staff.moveFee` | 150 | Bearbeitungsgebühr je Person beim Verlegen auf eine andere Wache |
| `dispatch.*` | | Disponenten: Kosten, Plätze, Ausbildung, Einsätze je Tag, Anteil der Credits, Abstände, Stufen, Schichtleitung, Fachlehrgang |
| `campaigns.stepHours` | 12 | Laufzeitschritt der Werbung in Stunden, Spieler wählen einen bis drei |
| `campaigns.costPerDay` | 400 | Preis der Werbung je Laufzeitschritt und Stärke |
| `campaigns.planCostPerDay` | 800 | Preis einer geplanten Aktion ehrenamtlicher Wachen je Laufzeitschritt und Stärke |
| `campaigns.membersPerDay` | 1.0 | neue Personen je Laufzeitschritt und Stärke im Mittel (± 30 %) |
| `campaigns.aiPerDay` | 200 | Höchstzahl der KI-Bewertungen auf dem Server in 24 Stunden |
| `volunteer.turnoutMinSeconds`, `volunteer.turnoutMaxSeconds` | 45, 120 | Ausrückzeit einer ehrenamtlichen Wache |
| `turnout.fireMinSeconds`, `turnout.fireMaxSeconds` | 20, 40 | Ausrückzeit einer Berufsfeuerwehr |
| `turnout.emsMinSeconds`, `turnout.emsMaxSeconds` | 10, 30 | Ausrückzeit im Rettungsdienst |
| `turnout.policeMinSeconds`, `turnout.policeMaxSeconds` | 5, 15 | Ausrückzeit der Polizei |
| `turnout.otherMinSeconds`, `turnout.otherMaxSeconds` | 15, 35 | Ausrückzeit aller übrigen Organisationen |
| `turnout.containerSeconds` | 15 | so lange zieht ein Wechsellader vor der Abfahrt seinen Abrollbehälter auf |
| `turnout.prealertMinutes` | 15 | so lange wartet eine voralarmierte Besatzung höchstens, 0 schaltet den Voralarm ab |
| `missions.maxRoadKm` | 250 | größte Luftlinie bei der Alarmierung von Bodenfahrzeugen, Luftfahrzeuge und das THW haben keine Grenze |
| `radio.ai`, `radio.aiHours`, `radio.aiShare`, `radio.aiKeep` | an, 3, 60, 40 | Funksprüche der KI: Schalter, Abstand in Stunden, Anteil in Prozent, Vorrat je Anlass |
| `feature.allianceMap` | `true` | Gebäude und Fahrzeuge der Verbandsmitglieder auf der Karte |
| `volunteer.available` | 0.6 | Anteil der freien Leute, der bei jedem Alarm mindestens kommt |
| `volunteer.redLights` | 0.3 | Anteil der Kreuzungen, an denen Leute auf dem Weg zur Wache Rot haben |
| `volunteer.minBreathing` | 2 | AGT, die ein Fahrzeug der Freiwilligen zum Ausrücken braucht |
| `volunteer.watchHours` | 24 | so viele Stunden dauert ein Führungsdienst, 0 = aus |
| `volunteer.pauseMinutes` | 5 | Minuten im Status 6, wenn sich keine Besatzung findet |
| `volunteer.dutyMinSeconds`, `volunteer.dutyMaxSeconds` | 10, 25 | Ausrückzeit während eines Dienstes |
| `volunteer.switchHours` | 24 | Abstand zwischen zwei Wechseln der Besetzung |
| `construction.timeFactor` | 1.0 | Faktor auf alle Bauzeiten, 0 = sofort fertig |
| `construction.maxHours` | 12 | Kein Bau dauert länger, auch mit Faktor |
| `construction.skipPerMinute` | 500 | Preis je angefangener Minute beim Überspringen |
| `demolition.refundHours` | 24 | Frist für kostenlosen Abriss mit voller Erstattung |
| `demolition.feePercent` | 10 | Gebühr danach in Prozent des Baupreises, je Ausbau |
| `trainings.durationFactor` | 1.0 | Faktor auf die Dauer der Lehrgänge |
| `trainings.maxWaitHours` | 24 | So lange wartet eine Schule höchstens auf weitere Teilnehmer |
| `missions.leaderBonus`, `.leaderVehicles` | 0.1, 3 | Zuschlag mit Zugführer auf einem Einsatzleitwagen, ab so vielen Fahrzeugen vor Ort |
| `trainings.sharing`, `trainings.maxFee` | an, siehe `SettingsService` | Lehrsäle eigener Schulen für den Verbund, höchste Gebühr je Teilnehmer |
| `crewCalls.share`, `.pauseMinutes`, `.maxTurns`, `.bonus` | 0.25, 20, 4, 250 | Einzelruf: Wahrscheinlichkeit, Mindestabstand, Antworten, Credits |
| `radio.controlShare` | 0.5 | Anteil der Lagemeldungen an das Leitstellengebäude |
| `texts.firstNames`, `texts.lastNames` | Namenslisten | Namen der Patienten, Gefangenen und des Personals |
| `texts.childFirstNames` | Namensliste | Vornamen für Patienten unter 18 |
| `patients.childShare` | 12 | So viel Prozent der weiteren Verletzten bei Unfällen und Bränden sind Kinder |
| `alliance.foundingCost` | 25000 | Kosten der Gründung |
| `alliance.maxMembers` | 50 | Höchstzahl der Mitglieder |
| `alliance.ownerShare` | 0.5 | fester Anteil des Besitzers an freigegebenen Einsätzen |
| `alliance.maxMajors` | 1 | gleichzeitige Großlagen je Verbund |
| `alliance.majorMinMembers` | 2 | Mindestzahl Mitglieder für eine Großlage |
| `alliance.majorCooldownMinutes` | 240 | Abstand zwischen zwei Großlagen |
| `alliance.majorExpireHours` | 24 | Ablauf einer unbearbeiteten Großlage |
| `alliance.event…` | siehe `SettingsService` | Verbandsevents: Dauer, Takt, Umkreis, Höchstzahl, Preis je Minute, Pause, Zuschlag, Frist für Reste |
| `alliance.thwMissionKm` | 0 | Sichtweite freigegebener THW-Einsätze für alle mit THW, 0 = ohne Grenze |
| `alliance.adPricePerDay` | 10000 | Preis der Werbung auf Discord je Tag |
| `alliance.adPerDay` | 4 | Nachrichten der Werbung je Tag |
| `alliance.adMaxDays` | 3 | höchste Laufzeit der Werbung |
| `global.auto` | true | globale Großschadenslagen von selbst starten |
| `global.intervalHours` | 24 | Mindestabstand zur letzten für einen automatischen Start |
| `global.minPlayers` | 3 | aktive Spieler für einen automatischen Start |
| `global.playersPerStep` | 5 | je so viele aktive Spieler wächst der Umfang um 1 |
| `global.max` | 1 | gleichzeitig laufende globale Lagen |
| `global.expireHours` | 8 | späteste Dauer |
| `global.maxRoadKm` | 0 | größte Entfernung für Bodenfahrzeuge (Luftlinie), 0 = unbegrenzt |

Auf die Transportvergütung wirkt auch `economy.missionCreditsFactor`.

Die Dateien werden ins JAR gebaut. Beim Start übernimmt `SeedLoader` nur **neue** Schlüssel. Für vorhandene
Einträge ist die Datenbank führend, ob im Admin-Bereich bearbeitet oder nicht: Änderungen an den Dateien
erreichen eine bestehende Installation nicht; dafür braucht es eine Flyway-Migration oder eine Bearbeitung im
Admin-Bereich. Ausnahme: Sind `escalations_json` oder `reinforcements_json` (ebenso `patients_json`,
`prisoners_json` und `call_json`) einer vorhandenen Vorlage noch `NULL`, werden die mitgelieferten Werte nachgetragen. Ebenso
füllt er neue Felder vorhandener Einträge: fehlende Schlüssel in der Ausstattung (`capacity`) eines
Gebäudetyps und noch nie befüllte Pflichtausbildungen eines Fahrzeugtyps. Vorhandene Werte haben Vorrang. Eine
leere Liste bzw. `{}` bleibt und schaltet die Funktion ab. Im Editor bearbeitete Gebäudetypen (Eintrag in
`content_versions`) ergänzt er nicht, dort geleerte Felder bleiben leer. Vorlagen mit `season` entstehen nur
während eines [Events](#events), das sie nennt, oder am gleichnamigen Feiertag. Neue Tabellen und Spalten kommen als weitere Migration unter
`db/migration`.

## Abweichungen von der Spezifikation mit Begründung

| Abweichung | Begründung |
|---|---|
| Boote fahren als Anhänger ihres Zugfahrzeugs über Straßen ans Ufer | Bodenfahrzeuge müssen auf Straßen fahren, gerade Linien sind nur Luftfahrzeugen erlaubt. Ein Netz aus Wasserstraßen gibt es nicht. |
| Neue Organisationen erst ab drei, Hubschrauber ab fünf eigenen Gebäuden | Anfänger sollen zuerst Feuerwehr, Rettungsdienst oder Polizei aufbauen. |
| Verbundsereignisse gehen einzeln an jedes Mitglied über `/user/queue/state` statt über ein gemeinsames Topic | Entfernte Mitglieder bekommen sofort nichts mehr, und die Reihenfolge zu den eigenen Ereignissen bleibt erhalten. |
| Jobs liegen in PostgreSQL statt in Redis | Zustandsänderung und Folge-Job werden in einer Transaktion gespeichert. |
| Routing läuft als eigener Dienst | Ein Neustart des Spiels lädt den Graphen nicht neu. |
| Einsätze tragen eine Kopie der Vorlagenwerte | Änderungen an Vorlagen wirken nicht auf laufende Einsätze; freie Einsätze brauchen später keine Vorlage. |
| JDBC (`JdbcClient`) statt JPA | Sperren, PostGIS-Abfragen und bedingte Updates stehen direkt im SQL. |
| Ortssuche und Adressen aus dem OSM-Import statt externem Geocoder | Keine Abhängigkeit von einem fremden Dienst, keine Weitergabe von Anfragen. |
| Einbahnstraßen gelten auch für Einsatzfahrzeuge; Höhen- und Gewichtsgrenzen werden noch nicht beachtet | In der Spezifikation optional. |
| Tabellen späterer Phasen fehlen | Sie entstehen erst mit ihrer Migration. |
| Bei Anmeldungen im Admin-Bereich keine Ortsbestimmung, nur IP-Adresse und Browser | Dafür bräuchte es eine fremde Datenbank oder einen fremden Dienst. |
| Meldebilder stehen an der Einsatzvorlage statt in den Textlisten | Antworten und Verwechslungen gehören zum jeweiligen Einsatz; nur die Sätze zu Ort und Zahl der Verletzten sind Textbausteine. |
| Auffälligkeiten sind nur Hinweise ohne automatische Strafe | Die Muster treffen auch ehrliche Spieler; entscheiden soll ein Mensch. |
| Bestehende Feuerwachen bleiben Berufsfeuerwehr und behalten ihre Stellplätze | Laufende Spielstände sollen nicht langsamer werden. Umstellen kann sie der Spieler selbst. |
| Die zwei AGT braucht jedes Fahrzeug einer Freiwilligen Feuerwehr, auch ein Einsatzleitwagen. Bei weniger Sitzplätzen genügen entsprechend weniger | So war es gewünscht. Der Wert ist einstellbar, 0 schaltet die Regel ab. |
| Dass ein Fahrzeug nicht besetzt werden kann, zeigt sich erst zur Abfahrtszeit | Bis dahin könnten noch Leute kommen. |
| Verlegt eine Freiwillige Feuerwehr ein Fahrzeug, bleiben ihre Leute bei der alten Wache | Sie gehören zu keinem Fahrzeug, es wird nur überführt. |
| Alle vorhandenen Feuerwehrleute bekommen beim Update den AGT-Lehrgang | Sonst stünden laufende Spielstände ohne einen einzigen AGT da. |
| Die Zahl gleichzeitiger Einsätze richtet sich weiter nach den Wachen, nicht nach den Fahrzeugen | Ein Fahrzeug kann sechs Einsätze nacheinander übernehmen, das deckt die Grundmenge einer Wache. |
| Gehalt alle vier Stunden für alle Hauptamtlichen, auch ohne den Spieler | So gewünscht. Das Konto sinkt dabei nie unter 0, Wasser-, Berg- und Seenotrettung gelten als ehrenamtlich (`freeStaff`). |
| Die Abdeckungskarte rechnet mit der mittleren Ausrückzeit und ohne Dienste | Sonst ließen sich Dienste daran ablesen. |
| Die KI ist abschaltbar und braucht einen Schlüssel des Betreibers | Sie schickt Texte an einen fremden Dienst und hat ein begrenztes Gratis-Kontingent. Ohne sie bewerten feste Regeln. |
| Discord-Bot im Spiel statt als eigener Dienst | Er braucht Datenbank, Neuigkeiten und Version, und so entfällt für Betreiber ein weiterer Dienst. Alles läuft in eigenen Threads: Ist Discord nicht erreichbar, merkt das Spiel nichts. Angelegtes merkt er sich über Kennungen in `discord_objects`, nicht über Namen. |
| Verknüpfung mit Discord über OAuth und daneben über einen Code | OAuth braucht Client-Secret und Rücksprungadresse, der Code geht ohne Einrichtung. Er entsteht im angemeldeten Spiel und wird auf Discord eingegeben, das beweist beide Konten. |
| Der Bot gibt von sich aus niemandem außer sich selbst „Administrator“, „Rollen verwalten“ oder „Kanäle verwalten“ | Wer das hat, gibt sich alles andere selbst. Der Katalog in `DiscordRights` enthält deshalb nur Rechte, die sich nicht ausweiten lassen. Die Rollen aus `DiscordGrants` tragen auch die mächtigen, die vergibt aber nur ein Mensch von Hand. |
| Punkte für den Rang sind verdiente Credits, nicht der Kontostand | Wer ausbaut, darf nicht absteigen. Ein eigener Zähler am Konto statt einer Summe über den Kontoauszug hält das Nachschlagen billig. |
| Teamränge sind feste Schlüssel mit änderbarem Namen | Die Reihenfolge entscheidet, wer wen verwalten darf. Frei anlegbare Ränge müssten diese Reihenfolge und den Schutz des Owners mitverwalten. |
| Eigene Emojis setzt `DiscordIcons` erst beim Absenden ein, als Zwischenstück der HTTP-Verbindung von JDA | Alle Stellen schreiben weiter normale Emojis, keine kann vergessen werden, und ohne Emojis auf dem Server ändert sich nichts. Lehnt Discord die Nachricht mit 400 ab, geht dieselbe mit normalen Emojis hinaus. Was der Bot aus eigenen Nachrichten wieder einliest, geht durch `DiscordIcons.plain` |
| Rollen für Ränge haben auf Discord nie Rechte | Sie hängen am Spielkonto. Wer ein Teamkonto im Spiel übernimmt, soll damit nicht auch auf Discord moderieren können. |
| Der Abgleich der Tickets merkt sich die letzte gespiegelte Nachricht | So geht nach einem Neustart oder Ausfall von Discord nichts verloren und nichts erscheint doppelt. Was inzwischen auf Discord geschrieben wurde, liest der Bot nach dem Verbinden nach. Notizen sind schon in der Abfrage ausgeschlossen. |
| Neue TikToks aus der Profil-Einbettung statt aus der TikTok-API | Die API braucht eine geprüfte App und die Anmeldung des Accounts, die Einbettung nichts davon. Ihr Aufbau ist nicht zugesichert, deshalb sucht `TikTokFeed` nur nach Kennung und Beschreibung, und das Team kann Videos von Hand melden. Ob ein Video neu ist, zeigt der Zeitpunkt in seiner Kennung. |
| Neue Instagram-Beiträge über die Schnittstelle von Meta mit eigenem Schlüssel | Ohne Anmeldung zeigt Instagram fremden Servern keine Beiträge. Für den eigenen Account genügt ein Schlüssel aus dem Entwicklerbereich, ohne geprüfte App und ohne Facebook-Seite. `DiscordInstagram` verlängert ihn selbst, `DiscordClips` teilt sich Kanal, Benachrichtigung und das Merken gemeldeter Beiträge mit TikTok. |
| Tabelle `discord_leftovers` mit Auslösern in der Datenbank | Verschwindet ein Ticket oder eine Verknüpfung, auch mit dem ganzen Konto, merkt sie sich Kanal und Mitglied. Der Bot räumt beides auf, sobald er verbunden ist. |
| Anbieter der KI zur Wahl, Gemini zuerst | So gewünscht. Googles Bedingungen verlangen für Nutzer in der EU ein Projekt mit Zahlungsart, das steht im Adminbereich dabei. Mistral, Groq und eine eigene KI bleiben als Alternativen. |
| Andere Aufteilung und Farben als in Abschnitt 0.1 und 3: Menü links, Einsätze links, Wachen und Funk rechts, Blaugrau statt Schwarz, Blau für Auswahl, Rot nur für Alarm | So gewünscht: eigenständiger, freundlicher, weniger Kontrast. Spieler ordnen die Fenster selbst an. |
| Nach der Frist gibt es beim Abriss keine Erstattung | Sonst ließe sich Geld in Gebäuden parken; so war es gewünscht. |
