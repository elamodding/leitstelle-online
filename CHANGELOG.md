# Changelog

## 0.2.0

Phase 2: Einsatzfenster.

### Für Spieler

- Einsatzliste mit Statusfiltern, Sortierung (älteste, neueste, Entfernung, Credits) und Suche
- Neues Einsatzfenster: Fortschritt, Kräfte vor Ort, Anforderungen, Fahrzeuge vor Ort und auf Anfahrt mit
  sortierbaren Tabellen
- Freie Fahrzeuge mit Reitern nach Art, Textfilter, maximaler Entfernung (wird gespeichert) und Markierung
  benötigter Fahrzeuge
- Fahrzeuge aus anderen eigenen Einsätzen weiteralarmieren
- Blättern zwischen Einsätzen; Tasten: Enter alarmiert, Leertaste alarmiert und wechselt zum nächsten offenen
  Einsatz, Pfeiltasten wechseln den Einsatz
- Rückmeldungen mit Textbausteinen und Verlauf im Einsatz
- Einsätze können eskalieren oder Nachforderungen auslösen
- Neun weitere Einsatzvorlagen (insgesamt 14)
- Noch nicht enthalten: Freigeben, Verbundschat, AAO-Vorlagen und Tasten 1–9, Patienten und Personen,
  Luftfahrzeuge. Dafür vorhandene Schaltflächen sind deaktiviert; die Entfernungsauswahl für Luftfahrzeuge
  wird gespeichert, wirkt aber noch nicht.

### Für Betreiber

- Die Datenbankmigration V3 läuft automatisch
- Eskalationen und Nachforderungen der mitgelieferten Vorlagen werden auch bei bereits vorhandenen Vorlagen
  nachgetragen; einmal gesetzte Werte überschreibt ein Update nicht
- Offene Live-Verbindungen enden bei Sperre, Passwort- oder Rollenwechsel binnen rund 10 Sekunden
- Der Release-Workflow ergänzt ein vorhandenes Release, statt abzubrechen

## 0.1.0

Phase 1: Grundgerüst.

### Für Spieler

- Konto anlegen und anmelden
- Deutschlandkarte mit Ortssuche
- Feuerwachen bauen, fünf Fahrzeugtypen kaufen, Funkrufnamen ändern
- Einsätze aus fünf Vorlagen im Umkreis der eigenen Wachen
- Alarmieren mit Anzeige der Fahrzeit, Rückalarmieren
- Fahrzeuge fahren auf realen Straßen, FMS-Status 1 bis 4, Funkmeldungen
- Credits und Kontoauszug
- Spielgeschwindigkeit 1x, 2x, Pause
- Änderungen erscheinen sofort, ohne Neuladen

### Für Betreiber

- Installation auf Debian 12 aus einer Datei, interaktiv oder mit `--non-interactive`
- Update mit automatischem Backup und Rollback, auch nach einem Abbruch
- Verwaltungsbefehl `leitstelle-live` (Status, Logs, Backup, Restore, Teamkonten, Passwort neu setzen, Wartungsmodus, Update)
- Tägliches Backup mit 14 Tagen Aufbewahrung
- TLS per Let's Encrypt, Firewall, Kachel-Cache
- Eigener Routing-Dienst, Ortssuche und Einsatzadressen aus dem OSM-Import
