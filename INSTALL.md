# Installation von Leitstelle-Live

## Voraussetzungen

- Debian 12 (bookworm), Root-Zugang per SSH
- Für ganz Deutschland: mindestens 16 GB RAM und 40 GB freier Speicher unter `/var/lib`.
  Kleinere Server verwenden mit `--osm-url` ein einzelnes Bundesland.
- Ports 80 und 443 frei (oder von Nginx belegt). Läuft dort schon ein anderer Webserver oder Proxy, etwa in
  Docker: siehe [Betrieb hinter einem vorhandenen Proxy](#betrieb-hinter-einem-vorhandenen-proxy)
- Ports 8080, 8990, 5432 und 6379 frei (nur intern genutzt)
- Ausgehende Verbindungen ins Internet (Paketquellen, download.geofabrik.de, tile.openstreetmap.org,
  tiles.openfreemap.org und s3.amazonaws.com für die 3D-Karte,
  Let's Encrypt)
- Für TLS: eine Domain, deren DNS-Eintrag auf den Server zeigt, Port 80 von außen erreichbar
- Java 17; fehlt es, installiert der Installer `openjdk-17-jre-headless`

Die Installer-Datei stammt aus einem GitHub-Release oder aus `./build-release.sh` (Ordner `dist/`).

## Hochladen und installieren

Der erste Import der Routing-Daten dauert für ganz Deutschland etwa 30 bis 90 Minuten. Starte die
Installation deshalb in `tmux` oder `screen` (`apt-get install -y tmux`, dann `tmux`), damit ein
Verbindungsabbruch sie nicht beendet.

```bash
# Auf meinem PC:
scp leitstelle-live-installer-0.36.0.run root@MEIN-SERVER:/root/

# Auf dem Server – der eine Befehl:
sudo bash /root/leitstelle-live-installer-0.36.0.run
```

Nicht-interaktiv, für Updates und Automatisierung:

```bash
sudo bash leitstelle-live-installer-0.36.0.run --domain spiel.example.de --email admin@example.de --admin-user Florian --non-interactive
```

Wer direkt als `root` angemeldet ist und kein `sudo` installiert hat, lässt `sudo` weg.

Im nicht-interaktiven Modus kommt das Admin-Passwort aus `ADMIN_PASSWORD`
(`sudo ADMIN_PASSWORD='...' bash ... --non-interactive`). Ohne diese Variable wird eines erzeugt und in
`/root/leitstelle-live-admin.txt` abgelegt. Ohne `--domain` läuft das Spiel unverschlüsselt über die IP;
Passwörter werden dann im Klartext übertragen.

## Was der Installer macht

1. System prüfen (Debian 12, Ports, RAM und Speicher)
2. Einstellungen abfragen (Domain, E-Mail, Admin-Konto)
3. Pakete installieren: PostgreSQL 15 mit PostGIS, Redis, Nginx, Certbot, ufw und weitere
4. Systembenutzer `leitstelle` und Verzeichnisse anlegen
5. Zufällige Passwörter erzeugen und in `/etc/leitstelle-live/.env` ablegen
6. Datenbank `leitstelle_live` anlegen
7. Redis nur lokal und mit Passwort einrichten
8. Programm nach `/opt/leitstelle-live/releases/<version>` kopieren
9. systemd-Dienste `leitstelle-live`, `leitstelle-live-routing` und `leitstelle-live-task` anlegen
10. Nginx einrichten (Frontend, `/api`, `/ws`, Kachel-Cache `/tiles/`)
11. TLS-Zertifikat holen (nur mit Domain)
12. Firewall: alle erkannten SSH-Ports, 80 und 443 freigeben. War ufw noch nicht aktiv, werden weitere
    öffentliche Dienste angezeigt und auf Wunsch offen gelassen (nicht-interaktiv: immer offen gelassen).
13. OSM-Daten laden, Prüfsumme kontrollieren, Routing-Graph und Ortsdaten importieren
14. Admin-Konto mit Rolle `OWNER` anlegen
15. Tägliches Backup und Logrotation einrichten
16. Dienste starten
17. Gesundheitsprüfung (API, Frontend, WebSocket, Migrationen; bei ganz Deutschland auch eine Testroute)

Schlägt ein Schritt fehl, behebe die Ursache und starte denselben Befehl erneut. Vorhandene Passwörter,
Daten und der Routing-Graph bleiben erhalten.

## Fortschritt

Schritt 13 dauert am längsten. Darunter zeigt eine Zeile laufend, wie weit die gesamte Installation ist, was gerade
passiert und wie lange der Vorgang schon läuft:

```
  / [########............] gesamt ca. 41 % | 23 min | Straßennetz wird aufgebaut
```

Solange sich das Zeichen am Anfang dreht, läuft der Installer. Der Import meldet sich alle drei Sekunden. Bleibt er
länger als 90 Sekunden still, steht dort „KEINE RÜCKMELDUNG“. Geht ihm der Arbeitsspeicher aus, bricht er mit einer Fehlermeldung ab. Die Prozentzahl
ist eine Schätzung und wächst nicht gleichmäßig. Ohne Terminal kommt stattdessen alle fünf Minuten eine Zeile.

## Optionen

| Option | Wirkung |
|---|---|
| (keine) | Neuinstallation mit Abfragen oder Update einer vorhandenen Installation |
| `--update` | vorhandene Installation aktualisieren |
| `--repair` | Dienste, Nginx, TLS und Rechte neu einrichten |
| `--rebuild-routing` | OSM-Daten neu laden und Routing-Graph neu berechnen |
| `--backup-now` | sofortiges Backup |
| `--uninstall` | Programm entfernen, Datenbank und Konfiguration bleiben erhalten |
| `--purge` | zusammen mit `--uninstall`: auch Datenbank, Konfiguration, Routing-Daten und Backups löschen |
| `--yes` | Sicherheitsabfrage beim Entfernen überspringen |
| `--domain NAME` | Domain oder `keine` für Betrieb über die IP ohne TLS |
| `--email ADRESSE` | E-Mail-Adresse für Let's Encrypt |
| `--admin-user NAME` | Name des ersten Admin-Kontos (3 bis 24 Zeichen) |
| `--admin-email ADRESSE` | E-Mail-Adresse des Admin-Kontos (Standard: Wert von `--email`) |
| `--port PORT` | eigener Port (1024 bis 65535), wenn 80 und 443 belegt sind; `80` stellt den Normalbetrieb wieder her |
| `--osm-url URL` | anderer Geofabrik-Ausschnitt, z. B. ein Bundesland |
| `--non-interactive` | keine Abfragen |
| `--help` | Hilfe |

Eine Domain nachträglich einrichten oder ändern: Der DNS-Eintrag (A) muss schon auf den Server zeigen, Port 80 und 443
müssen erreichbar sein. Das geht im Admin-Bereich unter „Server und KI“, „Domain und HTTPS“ oder auf dem Server, wo der
Installer der laufenden Version liegt:

```bash
sudo bash /opt/leitstelle-live/current/installer/install.sh --repair --domain spiel.example.de --email admin@example.de
```

## Betrieb hinter einem vorhandenen Proxy

Belegt schon ein anderer Webserver oder Proxy die Ports 80 und 443 (zum Beispiel Nginx Proxy Manager, Traefik
oder Caddy in Docker), bekommt das Spiel einen eigenen Port:

```bash
sudo bash leitstelle-live-installer-0.36.0.run --port 8090 --domain spiel.example.de --email admin@example.de
```

Leite dann im vorhandenen Proxy die Domain an das Spiel weiter:

| Einstellung | Wert |
|---|---|
| Domain | `spiel.example.de` |
| Ziel | `http://172.17.0.1:8090` (Adresse des Servers aus Sicht eines Docker-Containers; Proxy ohne Docker: `http://127.0.0.1:8090`) |
| WebSockets | einschalten |
| TLS-Zertifikat | im Proxy holen, HTTP auf HTTPS umleiten |

Beispiel für Caddy:

```
spiel.example.de {
    reverse_proxy 172.17.0.1:8090
}
```

Das ist dabei anders als sonst:

- Der Proxy kümmert sich um TLS, der Installer holt kein Zertifikat. Anmelden geht nur über `https://` und die Domain.
- Der Port nimmt nur Anfragen von diesem Server, aus Docker-Netzen und anderen privaten Netzen an. Direkt aus dem
  Internet antwortet er mit 403. Ein Proxy auf einem anderen Server wird nur über ein privates Netz unterstützt.
- Der Proxy muss die Adresse des Spielers im Header `X-Forwarded-For` mitschicken (bei den genannten Proxys
  üblich). Sonst sieht das Spiel alle Spieler unter einer Adresse, und die Grenzen für Anmeldungen und
  Registrierungen gelten für alle gemeinsam.
  Es zählt nur der letzte Eintrag, also genau ein Proxy zwischen Spieler und Spiel.
- Läuft der Proxy in Docker ohne IPv6, sieht er bei IPv6-Besuchern nur eine Docker-Adresse statt der echten. Lege
  für die Domain dann keinen AAAA-Eintrag an oder schalte IPv6 im Docker-Netz ein.
- Der Installer schaltet die Firewall nicht ein, weil auf dem Server schon andere Dienste laufen. Ist ufw bereits
  aktiv, gibt er den Port für den Proxy frei.

Ohne `--domain` ist das Spiel mit `--port 8090` direkt unter `http://SERVER-IP:8090` erreichbar, unverschlüsselt
und nur zum Testen gedacht. Der Port wird gespeichert und gilt auch bei Updates. Ändern oder zurückstellen:
`--repair --port 8091` oder `--repair --port 80`. Aktualisiere eine ältere Installation vorher auf die neue Version.

## Forum auf einer eigenen Adresse

Das Forum läuft auf demselben Server unter einer eigenen Subdomain, ab Werk `forum.` vor der Domain des Spiels.

1. Lege beim Anbieter der Domain einen A-Eintrag für `forum.spiel.example.de` auf die IP-Adresse des Servers an.
2. Starte im Admin-Bereich „Server und KI“ → „Domain und HTTPS“ → „Neu einrichten und reparieren“ oder auf dem Server:

```bash
sudo bash leitstelle-live-installer-0.96.0.run --repair
```

Der Installer legt die Nginx-Seite an und holt das Zertifikat. Zeigt die Adresse noch nicht auf den Server, überspringt er sie, und das Spiel läuft weiter wie bisher. Bei jedem Update prüft er es erneut.
Wiki, News und Spendenseite richtest du genauso ein: Lege dafür zusätzlich A-Einträge für `wiki.spiel.example.de`, `news.spiel.example.de` und `donation.spiel.example.de` an.

Hinter einem vorhandenen Proxy leitest du die Adresse genauso weiter wie das Spiel, an denselben Port, und holst das Zertifikat dort. Eine andere Adresse stellst du im Admin-Bereich unter „Kommunikation“ → „Forum“, „Wiki“ oder „Neuigkeiten“ ein, die der Spendenseite unter „Betrieb“ → „Spendenseite“.

## Update und Rollback

Die neue Installer-Datei ausführen, entweder direkt oder über den Verwaltungsbefehl:

```bash
sudo bash leitstelle-live-installer-<version>.run
sudo leitstelle-live update /root/leitstelle-live-installer-<version>.run
```

Ablauf: Datenbank sichern, neue Version nach `releases/` kopieren, Symlink `current` umstellen,
systemd-Units und Nginx-Einbindung erneuern, bei geändertem Routing-Format den Graphen neu berechnen
(das Spiel steht währenddessen), Dienste neu starten, Gesundheitsprüfung. Auf das Spiel wartet der Installer bis zu 10 Minuten,
jede Prüfung versucht er mehrmals. Scheitert das Update, nennt die Meldung am Ende den Grund.

Beim ersten Update auf 0.21.0 oder neuer lädt der Installer danach noch einmal die OSM-Daten und liest daraus Straßen und
Hausnummern für die Adresssuche und die Krankenhäuser. Das Spiel läuft schon wieder, plane für Deutschland trotzdem
etwas Zeit und rund 10 GB freien Speicher ein (Download und Reserve). Misslingt dieser Schritt, meldet der Installer es am Ende. Das Update bleibt
gültig; ein erneuter Aufruf derselben Installer-Datei holt den Schritt nach.

Schlägt vor diesem Schritt etwas fehl, wird die vorige Version wieder aktiviert. Die Datenbank wird nur dann aus dem
Backup zurückgespielt, wenn die neue Version das Schema geändert hat. Auch Units, Nginx-Einbindung,
Routing-Graph und der Befehl `leitstelle-live` kommen auf den vorigen Stand. Die drei neuesten Versionen bleiben liegen.

Bricht das Update ab (Strg+C, SSH-Verbindung, Stromausfall), kommt ebenfalls die vorige Version zurück,
notfalls beim nächsten Start des Installers. Läuft die neue Version nach einem Stromausfall bereits, bleibt sie. Ein Wechsel auf eine ältere Version wird abgelehnt. Muss der
Graph neu berechnet werden, starte auch das Update in `tmux`.

### Neueste Version von GitHub

Im Admin-Bereich unter „Server und KI“, „Updates“ oder auf dem Server:

```bash
sudo leitstelle-live update --latest
```

Ist das Repository privat, braucht der Befehl ein GitHub-Token mit Lesezugriff:

```bash
read -rs GITHUB_TOKEN
sudo GITHUB_TOKEN="$GITHUB_TOKEN" leitstelle-live update --latest
```

## Verwaltungsbefehle

Fast alles davon geht auch im Admin-Bereich, siehe [Tabelle](#aufträge-aus-dem-admin-bereich).

```bash
leitstelle-live status                 # Version, Dienste, Online-Spieler, überfällige Jobs
leitstelle-live logs [-f]              # Backend-Logs
leitstelle-live restart                # Backend und Routing neu starten
leitstelle-live memory <spiel> <route> # Arbeitsspeicher der beiden Dienste in GB
leitstelle-live backup                 # sofortiges Backup
leitstelle-live restore <datei>        # Datenbank wiederherstellen
leitstelle-live reset                  # Hard-Reset, fragt ab, was gelöscht wird
leitstelle-live create-admin           # Teamkonto anlegen
leitstelle-live reset-password         # neues Passwort setzen, Rolle bleibt
leitstelle-live reset-2fa              # zweiten Faktor eines Teammitglieds zurücksetzen
leitstelle-live unlock                 # Sperre nach zu vielen Anmeldeversuchen aufheben
leitstelle-live maintenance on|off     # Wartungsmodus
leitstelle-live ai                     # KI für die Öffentlichkeitsarbeit einrichten
leitstelle-live ai off                 # KI abschalten
leitstelle-live update <installer.run> # Update aus Datei
leitstelle-live update --latest        # Update vom GitHub-Release
```

Außer `help` brauchen alle Befehle Root-Rechte. `create-admin` setzt für ein vorhandenes Konto (gleicher
Name und gleiche E-Mail-Adresse) Teamrang und Passwort neu. `reset-password` ändert nur das Passwort,
`reset-2fa` entfernt den zweiten Faktor (Telefon verloren). Alle drei beenden alle laufenden Sitzungen des
Kontos und heben Sperren wegen zu vieler Versuche auf.

Nach 8 Anmeldeversuchen ohne Erfolg je Name (30 Versuche je Anschluss) oder 8 falschen 2FA-Codes ist die Anmeldung
höchstens 15 Minuten gesperrt. `unlock` hebt das sofort auf.

Im Wartungsmodus erhalten Spieler eine Wartungsmeldung, die Registrierung ist gesperrt, Teammitglieder
(jede Rolle außer `PLAYER`) bleiben im Spiel.

### Hard-Reset

```bash
sudo leitstelle-live reset
```

Ein Menü fragt ab, was gelöscht wird: Einsätze, Gebäude, Verbände, Kontostände, Chats, Tickets, Spielerkonten, Teamkonten,
eigene Inhalte, Einstellungen, Protokolle oder alles. Zur Bestätigung tippst du LÖSCHEN. Vorher entsteht ein Backup, während
des Löschens ist das Spiel kurz gestoppt. Danach müssen sich alle neu anmelden. Hast du die Teamkonten gelöscht, legst du mit
`leitstelle-live create-admin` ein neues Admin-Konto an. Mit den Einstellungen verschwinden auch die Zugänge zu KI, echten Stimmen und Discord. Straßendaten und Adressen bleiben immer erhalten.

### Discord-Bot

Auf Wunsch richtet das Spiel einen Discord-Server ein, verwaltet dort Tickets, verbindet Spielkonten und moderiert, Schritt für Schritt im
[Admin-Handbuch](docs/ADMIN-HANDBUCH.md#discord-bot). Der Server braucht dafür ausgehend `discord.com`, `gateway.discord.gg` und
weitere Adressen unter `discord.gg` auf Port 443, für Meldungen über neue TikToks auch
`www.tiktok.com`, für Kurzlinks `vm.tiktok.com` und `vt.tiktok.com`, für Vorschaubilder die Server unter `tiktokcdn.com`, `tiktokcdn-eu.com`,
`tiktokcdn-us.com`, `ibyteimg.com` und `muscdn.com`, für neue Instagram-Beiträge `graph.instagram.com` und `graph.facebook.com`
und für deren Bilder die Server unter `cdninstagram.com` und `fbcdn.net`. Der Token steht in der Datenbank und damit auch in deren Backups. Von einem Ticket speichert
das Spiel Name und Kennung bei Discord, Thema und Betreff und löscht sie 90 Tage nach dem Schließen; der Verlauf bleibt in Discord.
Verknüpfte
Spieler speichert es mit Name und Kennung, bis sie die Verknüpfung lösen, Eingriffe der Moderation 180 Tage. Den Namen jedes
neu registrierten Spielers schickt es in einen Kanal nur für das Team, abschaltbar. Nenne das in deiner Datenschutzerklärung.

Melden sich Spieler mit Google an, braucht der Server ausgehend `oauth2.googleapis.com` und `openidconnect.googleapis.com` auf Port 443.

### KI für die Öffentlichkeitsarbeit

Freiwillige Feuerwehren gewinnen Mitglieder mit selbst beschriebenen Aktionen. Ohne weitere Einrichtung bewertet das
Spiel sie nach festen Regeln. Auf Wunsch übernimmt das eine KI. Zur Wahl stehen:

| Anbieter | Kosten |
|---|---|
| [Google Gemini](https://aistudio.google.com/apikey) | Für Angebote an Nutzer in der EU verlangt Google ein [Projekt mit Zahlungsart](https://ai.google.dev/gemini-api/terms). Bei kurzen Texten bleibt der Verbrauch klein. |
| [Mistral](https://console.mistral.ai/api-keys) | Anbieter aus der EU. Ob dein Konto Gratis-Anfragen enthält, steht dort unter den Nutzungsgrenzen. |
| [Groq](https://console.groq.com/keys) (nicht Grok von xAI) | Gratis-Tarif mit [Tagesgrenze](https://console.groq.com/docs/rate-limits) |
| Ollama auf dem eigenen Server | kostenlos, braucht einige GB Arbeitsspeicher |

1. Beim Anbieter einen Schlüssel erstellen
2. Im Admin-Bereich unter „Server und KI“, „KI“ Anbieter wählen, Schlüssel eintragen, prüfen, Modell wählen und speichern

Dasselbe geht auf dem Server:

```bash
sudo leitstelle-live ai
```

Beides gilt nach wenigen Sekunden ohne Neustart. Schlüssel und Modell stehen in der Datenbank und damit auch in deren Backups;
angezeigt wird der Schlüssel nirgends mehr. Ist das Kontingent verbraucht oder der Anbieter nicht erreichbar, gelten die festen
Regeln. Übertragen wird nur der Text der Aktion, kein Name und keine Adresse. Nenne das in deiner Datenschutzerklärung.

Andere Anbieter mit derselben Schnittstelle (OpenAI-kompatibel) trägst du im Admin-Bereich unter „Anderer Anbieter“ ein. `AI_URL`,
`AI_API_KEY` und `AI_MODEL` in der `.env` gelten nur, solange dort nichts eingerichtet wurde.
Googles kostenloses Gemini-Kontingent ist für Dienste mit Nutzern in der EU nicht zugelassen.

### Admin-Bereich

Unter `/admin`, Beschreibung im [Admin-Handbuch](docs/ADMIN-HANDBUCH.md). Jedes Teammitglied richtet beim
ersten Öffnen von `/admin` den zweiten Faktor ein (Authenticator-App). Die Server-Uhr muss stimmen, sonst
werden die Codes abgelehnt.

### Spieleinstellungen

Im Admin-Bereich unter „System“ und „Wirtschaft“; Änderungen gelten nach wenigen Sekunden. Die Seite „System“
hat nach der Installation nur der Owner. Ohne Admin-Bereich (Beispiel Registrierung):

```bash
sudo -u postgres psql -d leitstelle_live -c "SELECT * FROM game_settings ORDER BY key"
sudo -u postgres psql -d leitstelle_live -c \
  "UPDATE game_settings SET value_json = 'false' WHERE key = 'system.registrationOpen'"
```

Die Vorgaben stehen in `seed/settings.json`. Updates überschreiben geänderte Werte nicht.

## Aufträge aus dem Admin-Bereich

Das Spiel läuft ohne Systemrechte. Für alles, was sie braucht, legt es nur eine Auftragsdatei ab.
`leitstelle-live-task.path` bemerkt sie und startet `leitstelle-live-task.service`, der als root nur die folgenden
Aufgaben ausführt und den Stand für den Admin-Bereich schreibt. Backup und Wartungsmodus dürfen alle mit dem Recht
„System“ auslösen, ein neues Passwort alle mit dem passenden Recht an Konten, den Rest nur der Owner.

| Im Admin-Bereich | entspricht |
|---|---|
| System: Backup | `leitstelle-live backup` |
| System: Wiederherstellen | `leitstelle-live restore <Datei>` ohne Rückfrage, nur Dateien `db-….dump` aus dem Backup-Ordner |
| System: Hard-Reset | `leitstelle-live reset <Teile> --yes`, nur bekannte Teile |
| System: Wartungsmodus | `leitstelle-live maintenance on\|off` |
| System: Straßendaten neu importieren | Installer mit `--rebuild-routing` |
| Server und KI: Gebiet wechseln | Installer mit `--rebuild-routing --osm-url`, nur `download.geofabrik.de` |
| Server und KI: Spiel neu starten | `leitstelle-live restart` |
| Server und KI: Updates | `leitstelle-live update --latest` |
| Server und KI: Domain und HTTPS | Installer mit `--repair --domain --email --port` |
| Server und KI: Arbeitsspeicher | `leitstelle-live memory` |
| Server und KI: Dienste, Protokolle | `leitstelle-live status`, `leitstelle-live logs -f` und die Protokolle unter `/var/log` |
| Server und KI: Discord-Bot | nur im Admin-Bereich |
| Server und KI: KI | `leitstelle-live ai`, `leitstelle-live ai off` |
| Team und Rechte: Neues Teamkonto, 2FA zurücksetzen | `leitstelle-live create-admin`, `reset-2fa` |
| Spielerakte: Neues Passwort | `leitstelle-live reset-password` |

Nur auf dem Server gehen die Deinstallation, ein Update aus einer Datei (sie würde ungeprüft als root laufen) und
`create-admin`, `reset-password` und `reset-2fa` für Owner, die sich selbst nicht mehr anmelden können.

Zustand und Protokolle liefert ein eigener Dienst (`leitstelle-live-info.path`), damit sie auch während eines Auftrags
lesbar sind. Während Update, Neustart, Wiederherstellung und Berechnung des Graphen ist das Spiel nicht erreichbar. Einrichtung
und Aktualisierung der Dienste übernimmt der Installer (auch beim Update), ein Rollback auf eine ältere Version ohne
Aufträge entfernt sie.

Führt eine neue Adresse nicht zum Spiel, stellt dieser Befehl den Betrieb über die IP-Adresse wieder her (mit eigenem Port
statt 80, falls du einen nutzt):

```bash
sudo bash /opt/leitstelle-live/current/installer/install.sh --repair --domain keine --port 80
```

## Backup und Wiederherstellung

Täglich um 04:17 Uhr (Serverzeit) entstehen in `/var/backups/leitstelle-live/`:

- `db-<zeit>.dump` (Datenbank, `pg_dump -Fc`)
- `config-<zeit>.tar.gz` (`/etc/leitstelle-live`, enthält Passwörter)

Sicherungen vertraulich behandeln: Die Datenbank enthält die Geheimnisse der Authenticator-Apps (unverschlüsselt),
Passwort-Hashes, E-Mail- und IP-Adressen.

Der tägliche Lauf löscht Backups, die älter als 14 Tage sind, behält aber immer die fünf neuesten. Sie liegen nur auf diesem Server; kopiere sie
regelmäßig an einen zweiten Ort.

```bash
sudo leitstelle-live backup
sudo leitstelle-live restore /var/backups/leitstelle-live/db-<zeit>.dump
```

`restore` fragt nach, sichert den aktuellen Stand und spielt das Backup zuerst in eine neue Datenbank ein.
Erst nach Erfolg wird getauscht. Alle Spieler müssen sich danach neu anmelden. Die Konfiguration wird nicht automatisch wiederhergestellt:

```bash
sudo tar -C /etc -xzf /var/backups/leitstelle-live/config-<zeit>.tar.gz
```

## Wichtige Pfade

| Pfad | Inhalt |
|---|---|
| `/opt/leitstelle-live/current` | aktive Version (Symlink nach `releases/`) |
| `/etc/leitstelle-live/.env` | Passwörter, Token, Heap-Größen (`APP_HEAP`, `ROUTING_HEAP`) |
| `/etc/leitstelle-live/installer.conf` | Domain, E-Mail, OSM-URL |
| `/var/lib/leitstelle-live/routing` | Routing-Graph |
| `/var/lib/leitstelle-live/requests` | Aufträge aus dem Admin-Bereich |
| `/var/lib/leitstelle-live-tasks/status.json` | Stand der Aufträge und Liste der Backups |
| `/var/log/leitstelle-live` | `install.log`, `import.log` (letzter Routing-Import), `backup.log` |
| `/var/backups/leitstelle-live` | Backups |
| `/etc/nginx/sites-available/leitstelle-live` | Nginx-Site (inklusive TLS-Ergänzungen von Certbot) |
| `/etc/nginx/leitstelle-live/app.conf` | Nginx-Einbindung, wird bei Updates überschrieben |
| `/var/cache/nginx/leitstelle-tiles` | Kachel-Cache (höchstens 8 GB) |
| `/usr/local/bin/leitstelle-live` | Verwaltungsbefehl |

Die Logs der Dienste stehen im Journal: `journalctl -u leitstelle-live`,
`journalctl -u leitstelle-live-routing` und `journalctl -u leitstelle-live-task`.

## Kartenkacheln

Die Kacheln kommen über den eigenen Nginx-Cache von tile.openstreetmap.org. Dieser Server hat
Nutzungsregeln: https://operations.osmfoundation.org/policies/tiles/. Bei vielen Spielern trage einen
eigenen Kachelanbieter in `installer/templates/nginx-app.conf` ein (Block `location ~ ^/tiles/`), passe
gegebenenfalls die Quellenangabe in `frontend/src/components/MapPanel.vue` an und baue eine neue
Installer-Datei. Für die 3D-Karte kommen die Gebäude von OpenFreeMap (https://openfreemap.org, Daten von OpenStreetMap, Aufbau von
OpenMapTiles) und die Höhen aus den freien Terrain Tiles von Tilezen, beide über denselben Cache (Blöcke `/stadt` und `/relief`).
Die Quellen stehen auf der Karte. Änderungen direkt an `/etc/nginx/leitstelle-live/app.conf` gehen beim nächsten Update
verloren.

## Fehlerbehebung

Zuerst: `leitstelle-live status`, `leitstelle-live logs`, `/var/log/leitstelle-live/install.log`.

### Port 80 oder 443 ist belegt

```bash
ss -ltnp '( sport = :80 or sport = :443 )'
```

Steht dort `docker-proxy`, belegt ein Docker-Container den Port. Welcher es ist, zeigt:

```bash
docker ps --format 'table {{.Names}}\t{{.Image}}\t{{.Ports}}'
```

Wird der Dienst noch gebraucht, installiere das Spiel mit `--port`, siehe
[Betrieb hinter einem vorhandenen Proxy](#betrieb-hinter-einem-vorhandenen-proxy). Wird er nicht mehr gebraucht,
beende ihn und starte den Installer erneut: einen Container mit `docker stop NAME`, einen Dienst wie Apache mit
`systemctl disable --now apache2`.

### Zertifikat fehlgeschlagen

Die Installation läuft weiter, aber ohne TLS. Prüfe, ob der DNS-Eintrag der Domain (A und gegebenenfalls
AAAA) auf diesen Server zeigt und Port 80 von außen erreichbar ist (auch in der Firewall des Anbieters).
Dann:

```bash
sudo bash leitstelle-live-installer-0.36.0.run --repair
```

### Zu wenig RAM beim Routing-Import

Verwende ein Bundesland. Während der Erstinstallation:

```bash
sudo bash leitstelle-live-installer-0.36.0.run \
  --osm-url https://download.geofabrik.de/europe/germany/bayern-latest.osm.pbf
```

Bei einer bestehenden Installation zusätzlich `--rebuild-routing` angeben. Gebaut werden kann dann nur im
gewählten Gebiet. Die URL wird nach Erfolg gespeichert. Bricht `--rebuild-routing` ab, läuft das Spiel mit
dem alten Graphen weiter.

### Download abgebrochen

Denselben Befehl erneut ausführen. Der Download wird fortgesetzt. Passt die Prüfsumme nicht (Geofabrik hat
inzwischen einen neuen Stand veröffentlicht), lädt der Installer einmal neu.

### Backend startet nicht

```bash
leitstelle-live logs
journalctl -u leitstelle-live-routing -n 100 --no-pager
curl -s http://127.0.0.1:8080/api/health
systemctl status postgresql redis-server
```

`/api/health` zeigt, ob Datenbank, Redis oder Routing fehlen. Direkt nach dem Start lädt der Routing-Dienst
erst den Graphen. Bei Speichermangel die Werte anpassen, im Admin-Bereich oder zum Beispiel mit
`leitstelle-live memory 4 6`.

### Auftrag aus dem Admin-Bereich läuft nicht

```bash
systemctl status leitstelle-live-task.path leitstelle-live-info.path
journalctl -u leitstelle-live-task -n 100 --no-pager
ls -l /var/lib/leitstelle-live/requests /var/lib/leitstelle-live-tasks
```

Meldet die Seite, das sei auf diesem Server nicht eingerichtet, richtet `--repair` Dienste und Ordner neu ein.
Ein liegen gebliebener Auftrag läuft nach `systemctl restart leitstelle-live-task.path`; nach vielen
Fehlstarts vorher `systemctl reset-failed leitstelle-live-task.path leitstelle-live-task.service`. Einen durch
Neustart oder Absturz unterbrochenen Auftrag meldet die Seite nach dem nächsten Serverstart als fehlgeschlagen.

### Karte ohne Kacheln

```bash
curl -sI http://127.0.0.1/tiles/6/33/21.png -H 'Host: spiel.example.de'   # ohne TLS
curl -sI https://tile.openstreetmap.org/6/33/21.png -A 'Leitstelle-Live'
tail -n 50 /var/log/nginx/error.log
```

Mit TLS: `curl -sI --resolve spiel.example.de:443:127.0.0.1 https://spiel.example.de/tiles/6/33/21.png`.
Ursachen sind meist fehlende ausgehende Verbindungen, geänderte DNS-Server (dann `--repair`) oder eine
Sperre durch den Kachelanbieter.

### Firewall

```bash
ufw status verbose
ufw allow 443/tcp
```

Der Installer gibt SSH, 80 und 443 frei. Hat der Anbieter eine eigene Firewall, müssen 80 und 443 auch dort
offen sein. Datenbank, Redis, Backend und Routing lauschen nur lokal.

## Entfernen

```bash
sudo bash leitstelle-live-installer-0.36.0.run --uninstall            # Daten bleiben
sudo bash leitstelle-live-installer-0.36.0.run --uninstall --purge    # alles löschen
```

Pakete, Firewall-Regeln und Zertifikate bleiben in beiden Fällen bestehen.
