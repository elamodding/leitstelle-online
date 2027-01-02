# Leitstelle-Live

Browserbasierte Mehrspieler-Simulation einer Leitstelle in Deutschland. Spieler bauen Wachen auf einer
echten Karte, kaufen Fahrzeuge und alarmieren sie zu Einsätzen. Die Fahrzeuge fahren auf realen Straßen
(GraphHopper auf OpenStreetMap-Daten). Der Server prüft jede Aktion, der Browser zeigt nur an.

## Stand: Version 0.14.0

### Was geht

- Registrierung, Anmeldung (Spielername oder E-Mail-Adresse), neues Passwort per Code (E-Mail oder Discord), Abmeldung
- Newsletter per E-Mail zu Updates, Events und Neuigkeiten, mit einmaliger Belohnung
- Karte auf Deutschland begrenzt (Grenzen zum Bauen und für Einsätze einstellbar), Ortssuche, Ebenen für
  Wachen, Krankenhäuser, Einsätze und Fahrzeuge, Vollbild
- Feuerwache, Rettungswache, Notarztstandort, Polizeirevier, Bereitschaftspolizei, Krankenhaus,
  Feuerwehrschule, Rettungsdienstschule und Polizeischule bauen (nur in Deutschland, nahe einer befahrbaren
  Straße)
- Einstieg mit Feuerwehr, Polizei, THW oder Rettungsdienst, beim THW mit einem von sieben Fachbereichen
- THW-Ortsverband ab dem ersten Gebäude; Ortsverband des Rettungsdienstes, Wasser-, Berg- und Seenotrettung, Luftrettungsstation und
  Polizeihubschrauberstaffel, jeweils ab drei bzw. fünf eigenen Gebäuden; Wasser-, Berg- und Seenotrettung nur nahe
  an Gewässern, Bergen oder der Küste. Dazu vier weitere Schulen
- Bauzeiten, Ausbaustufen (je Stufe ein Stellplatz), Überspringen gegen Credits, Verschieben, Abriss mit Erstattung in den ersten 24 Stunden
- Erweiterungen für Feuerwache (z. B. Rettungsdienst, Wasserrettung, Werk- und Flughafenfeuerwehr, Bahnrettung, Waldbrand),
  Polizeirevier, THW-Ortsverband, Krankenhaus und Schulen. Sie schalten Fahrzeuge frei, bringen eigene Plätze und Einsätze
- Ausrüstung: 59 Anhänger, Abrollbehälter und Rollcontainer. Sie gehören fest zu einem Fahrzeug und rücken mit ihm aus
- 313 Fahrzeugtypen (darunter TSF-W, TSF-L, LF 20, HLF 20, DLK 23, ELW 1, ELW 2, RW, GW Gefahrgut, GW Höhenrettung,
  GW Taucher, RTW, NEF, KTW, ITW, KdoW OrgL, Sichtereinsatzfahrzeug, Wünschewagen, FuStW, Diensthundewagen, GruKw, Befehlskraftwagen, Rettungs- und Polizeihubschrauber), Kauf in einem großen Fenster mit Zeichnung, Wassertank, Pumpenleistung, Filtern und Vergleich;
  Funkrufnamen nach Landesschema vergeben und ändern, auf eine andere Wache verlegen, Einsatzhistorie ansehen
- Personal: Grundpersonal beim Bau, einstellen und entlassen, Besatzungen einteilen, Fahrzeuge außer Dienst
  oder nur zu festen Zeiten in Dienst nehmen (Status 6 bei „außer Dienst“, ohne Besatzung oder bei fehlender Pflichtausbildung), Atemschutzgeräteträger
- Weiteralarmieren: bis zu fünf Folgeeinsätze je Fahrzeug
- Es entstehen nur Einsätze, die der eigene Fuhrpark mit Fahrzeugen, Personal, Wasser und Pumpen schaffen kann
- 50 Lehrgänge in sieben Schulen, Dauer in Echtzeit
- Alarm- und Ausrückeordnung (AAO): eigene Vorlagen bearbeiten und im Einsatzfenster per Knopf oder Taste
  1–9 die nächsten freien Fahrzeuge auswählen
- 20 Spielerränge mit Prämien, Punkte aus verdienten Credits, Rollen auf Discord; 17 Teamränge mit eigenen Rechten
- Verbünde mit eigenen Rängen, Logo und Banner, Bewerbungen und Einladungen, Verbundskasse und Abgabe
- Einsätze für den Verbund freigeben und gemeinsam bearbeiten; 57 Großlagen
- Verbundsgebäude: Krankenhaus, Schulen und Zentralgewahrsam
- Notrufabfrage: Es klingelt, der Spieler hebt ab, fragt den Anrufer aus, führt das Einsatzprotokoll und wählt das
  Stichwort. Die wahre Lage zeigt sich erst vor Ort. Wählbar für alle, einen Teil oder keinen der Einsätze
- Lagemeldungen per Sprechwunsch von jedem Einsatz (wählbar)
- Freiwillige oder Berufsfeuerwehr: Freiwillige fahren nach dem Alarm sichtbar erst zur Wache und haben an manchen Tagen
  Dienst. Ihre Besatzung ergibt sich bei jedem Alarm neu, ohne zwei AGT rückt nichts aus. Berufsfeuerwehren rücken sofort aus und bekommen Gehalt
- Personal durch Werbung über bis zu 36 Stunden; Freiwillige Feuerwehren planen Öffentlichkeitsarbeit, die eine KI oder
  feste Regeln bewerten, oder lassen sie gegen Credits planen
- Statistik mit Einsätzen, Verdienst, Hilfsfrist, Auslastung und Rangliste; Liste, wer gerade online ist; Abdeckungskarte über das Straßennetz
- Nachts freiere Straßen und weniger Einsätze
- Verbundschat mit Flüstern, Löschen und Melden; Verbundsfunk
- Einsätze aus 223 Vorlagen für alle Organisationen im Umkreis der eigenen Wachen, mit
  Eskalationen und Nachforderungen; 22 saisonale Vorlagen während passender Events
- Patienten und Gefangene: Versorgung an der Einsatzstelle, Sprechwunsch, Transport ins Krankenhaus oder in
  die Zelle, Übergabe
- Einsatzliste mit Status- und Personenfiltern, Sortierung und Suche
- Einsatzfenster mit Anforderungen, Fahrzeiten, Alarmieren, Weiteralarmieren aus anderen eigenen Einsätzen,
  Rückalarmieren, Rückmeldungen und Verlauf
- Fahrzeugauswahl mit Reitern, Textfilter und maximaler Entfernung; Blättern und Tastenkürzel (Enter,
  Leertaste, Pfeiltasten)
- Anfahrt und Rückfahrt über Straßen, Hubschrauber in gerader Linie, FMS-Status 1 bis 8
- Animierte Fahrzeuge mit Blaulicht, Abbremsen vor Kreuzungen und Horn beim Heranzoomen; Fahrzeuge lassen sich verfolgen
- Abpumpen: Pumpenleistung als Anforderung, mehr Leistung vor Ort ist schneller fertig
- Abarbeitung, Credits, Kontoauszug, Funkmeldungen
- Spielgeschwindigkeit 1x, 2x, Pause; Signalton bei neuen Einsätzen
- Geführte Einführung für neue Spieler, Rundgang durch alle Funktionen und Anleitung mit häufigen Fragen unter „Hilfe“
- Bedienbar am Handy, Tablet und großen Bildschirm
- Live-Updates per WebSocket, Wiederherstellung des Zustands nach Verbindungsabbruch
- Admin-Bereich unter `/admin` mit Rollenrechten und zweitem Faktor: Dashboard, Live-Leitstand,
  Spieler- und Verbundsverwaltung, Massenaktionen, Inhalts-Editor, Texte und Symbole, Wirtschaft, Events,
  Moderation mit Wortfilter, Kommunikation, Tickets, Sicherheit, System, Audit-Log
  ([Handbuch](docs/ADMIN-HANDBUCH.md))
- Impressum und Datenschutzerklärung für das Spiel und alle Websites, im Admin-Bereich auszufüllen
- Admin-Einsätze, Events mit Belohnung, Ankündigungen, Neuigkeiten, Tickets, Postfach, Spieler melden
- Wartungsmodus mit Ankündigung, Backups und Wiederherstellung (auch aus dem Admin-Bereich), Installer mit
  Update und Rollback für Debian 12

### Was bewusst noch fehlt

- Zweiter Faktor für Spielerkonten
- Schiffe auf dem Wasser: Boote fahren auf Anhängern über Straßen ans Ufer
- Automatische Maßnahmen gegen Betrug (Auffälligkeiten sind nur Hinweise) und Ortsbestimmung zu Anmeldungen
- Verkauf von Fahrzeugen
- Konto-Löschung durch Spieler und Datenexport, beides erledigt das Team auf Anfrage

Der vollständige Zielumfang steht in [docs/SPEZIFIKATION.md](docs/SPEZIFIKATION.md).

## Repository-Struktur

| Pfad | Inhalt |
|---|---|
| `backend/app` | Spiel-Backend (Java 17, Spring Boot), Migrationen, Tests |
| `backend/routing` | Routing-Dienst (GraphHopper) und OSM-Import |
| `frontend` | Vue 3, TypeScript, Vite, Leaflet |
| `streamdeck` | Plugin für das Elgato Stream Deck, TypeScript |
| `installer` | `install.sh`, Vorlagen (Nginx, systemd, Cron), Befehl `leitstelle-live` |
| `seed` | Startdaten als JSON mit Schemata, Landes- und Bundesländergrenzen, Spieleinstellungen |
| `assets/branding` | Logo und Favicon |
| `docs` | Spezifikation, [Architektur](docs/architektur.md), [API](docs/api.md), [WebSocket](docs/websocket.md), [Admin-Handbuch](docs/ADMIN-HANDBUCH.md) |
| `.github/workflows` | CI und Release |
| `build-release.sh` | erzeugt die Installer-Datei |

Installation auf einem Server: [INSTALL.md](INSTALL.md).

## Lokale Entwicklung

Voraussetzungen: JDK 17 oder neuer, Maven, Node.js 22 oder neuer, PostgreSQL 15 mit PostGIS, Redis.
Alle Befehle gelten ab dem Wurzelverzeichnis des Repositorys.

### 1. Datenbank und Redis

```bash
sudo -u postgres psql -c "CREATE ROLE leitstelle LOGIN PASSWORD 'dev'"
sudo -u postgres createdb -O leitstelle leitstelle_live
sudo -u postgres psql -d leitstelle_live -c "CREATE EXTENSION IF NOT EXISTS postgis"
redis-server --daemonize yes          # Port 6379, ohne Passwort
```

### 2. Konfiguration

```bash
cp .env.example .env                  # DB_PASSWORD und INTERNAL_TOKEN anpassen
set -a; . ./.env; set +a              # in jedem Terminal, das Java startet
```

### 3. Bauen und Kartenausschnitt importieren

Für die Entwicklung genügt ein kleiner Ausschnitt von Geofabrik, zum Beispiel Bremen. Gebaut werden kann
dann nur dort, wo der Ausschnitt Straßen enthält.

```bash
(cd backend && mvn -DskipTests package)
mkdir -p routing-data
curl -L -o routing-data/bremen.osm.pbf https://download.geofabrik.de/europe/germany/bremen-latest.osm.pbf
java -jar backend/routing/target/leitstelle-live-routing.jar \
  --import routing-data/bremen.osm.pbf routing-data/graph routing-data/geodata.tsv.gz
java -jar backend/app/target/leitstelle-live.jar --import-geodata --file=routing-data/geodata.tsv.gz
```

Der letzte Befehl legt auch das Datenbankschema an (Flyway) und liefert Ortssuche und Einsatzadressen.

### 4. Starten

```bash
java -jar backend/routing/target/leitstelle-live-routing.jar   # Terminal 1, Port 8990
java -jar backend/app/target/leitstelle-live.jar               # Terminal 2, Port 8080
cd frontend && npm ci && npm run dev                           # Terminal 3
```

Vite zeigt die Adresse an (üblicherweise `http://localhost:5173`) und leitet `/api`, `/ws` und `/tiles`
weiter. Kacheln kommen in der Entwicklung direkt von OpenStreetMap.

## Tests

Die Backend-Tests brauchen eine eigene Datenbank und Redis. Routing wird in den Integrationstests ersetzt.

```bash
sudo -u postgres createdb -O leitstelle leitstelle_test
sudo -u postgres psql -d leitstelle_test -c "CREATE EXTENSION IF NOT EXISTS postgis"
redis-server --port 6390 --daemonize yes
(cd backend && mvn package)
(cd frontend && npm ci && npm run lint && npm test && npm run typecheck)
(cd streamdeck && npm ci && npm run lint && npm test && npm run build)
```

Vorgaben aus `backend/app/src/test/resources/application-test.yml`, per Umgebungsvariable änderbar:

| Variable | Vorgabe |
|---|---|
| `DB_URL` | `jdbc:postgresql://127.0.0.1:5432/leitstelle_test` |
| `DB_USER` | `leitstelle` |
| `DB_PASSWORD` | `dev` |
| `REDIS_PORT` | `6390` |
| `REDIS_TEST_DB` | `5` |

Achtung: Die Tests in einer Shell starten, in der `.env` **nicht** geladen ist. Sonst überschreiben `DB_URL`
und `REDIS_PORT` die Testvorgaben, und die Tests schreiben in die Entwicklungsdatenbank.

## Release bauen

```bash
./build-release.sh               # mit Tests (Testdatenbank und Redis nötig)
./build-release.sh --skip-tests
```

Die Version steht in der Datei `VERSION`. Ergebnis: `dist/leitstelle-live-installer-<version>.run` mit
`.sha256`-Datei.

Veröffentlicht wird von selbst: Kommt eine neue `VERSION` auf `main` und ist die CI grün, legt GitHub Actions den Tag
`v<version>` und das Release mit dieser Datei und dem Changelog-Abschnitt an (`.github/workflows/release.yml`).

## Lizenzen und Daten

- Karten-, Straßen-, Adress- und Grenzdaten: © OpenStreetMap-Mitwirkende, ODbL
  (https://www.openstreetmap.org/copyright)
- Lage der Orte bei den Kennwörtern (`seed/callsigns.json`): GeoNames, CC BY 4.0
- Landesgrenze (`seed/geo/germany.geojson`): aus geo-maps, Datenquelle OpenStreetMap, ODbL
- Grenzen der Bundesländer (`seed/geo/states.geojson`, vereinfacht): Natural Earth, gemeinfrei
- Schriften Exo 2, Saira Condensed und Barlow: SIL Open Font License (OFL), lokal ausgeliefert
- GraphHopper: Apache License 2.0
