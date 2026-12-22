# Changelog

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
