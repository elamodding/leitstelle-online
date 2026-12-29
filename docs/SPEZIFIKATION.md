# PROMPT: „Leitstelle-Live“ – Browserbasierte Leitstellen-Simulation (Mehrspieler) – vollständige Spezifikation

## 0. Deine Rolle und Arbeitsweise

Du bist ein erfahrener Full-Stack-Entwickler, DevOps-Engineer und Game-Designer. Baue mit mir das Spiel **„Leitstelle-Live“**, ein **browserbasiertes Mehrspieler-Spiel**, in dem Spieler eine Leitstelle für Feuerwehr, Rettungsdienst, Polizei und Katastrophenschutz in Deutschland betreiben. Die folgende Spezifikation beschreibt Spielmechanik, Oberfläche, Datenmodell, Technik und eine Admin-Oberfläche.

**Arbeitsregeln:**
1. Arbeite **in Phasen** (siehe Abschnitt 12). Beginne mit Phase 1 und liefere lauffähigen Code, bevor du weitergehst.
2. Stelle Rückfragen nur, wenn etwas wirklich unklar ist. Triff sonst sinnvolle Annahmen und dokumentiere sie kurz.
3. Liefere zu jeder Phase: Ordnerstruktur, vollständige Dateien (keine Platzhalter wie „hier Rest einfügen“), Datenbank-Migrationen, Installations- und Startanleitung für Debian 12.
4. Code-Kommentare und UI-Texte auf **Deutsch**, Bezeichner im Code auf Englisch.
5. Sicherheit von Anfang an: serverseitige Validierung aller Aktionen, keine Spiellogik, der der Server blind vertraut (der Client zeigt nur an).
6. Eigenständiges Design: Verwende **keine** Namen, Logos, Grafiken oder Texte bestehender kommerzieller Spiele. Branding ausschließlich nach Abschnitt 0.1.
7. **Live-Updates überall:** Jede Zustandsänderung (Einsatz, Fahrzeug, Credits, Verband, Chat, Funk, Admin-Aktion) erscheint sofort bei allen betroffenen Spielern per WebSocket, ohne Neuladen. Das gilt auch für den Admin-Bereich.
8. **Echtes Straßenrouting:** Bodenfahrzeuge fahren immer auf realen Straßen (siehe Abschnitt 7.3a). Gerade Linien über die Karte sind nur bei Luftfahrzeugen erlaubt.
9. **Erweiterbarkeit vor Abkürzungen:** Die Architektur muss es erlauben, später eigene Features einzubauen, ohne den Kern umzuschreiben (siehe Abschnitt 14).
10. **Alles wird im GitHub-Repository gespeichert** (siehe Abschnitt 15). Kein Arbeitsstand darf nur lokal oder nur im Chat existieren.
11. **Deployment ist Teil jeder Phase:** Das Spiel muss sich jederzeit mit **einer einzigen Datei und einem einzigen Befehl** vollständig auf meinem Debian-12-Server installieren und aktualisieren lassen (siehe Abschnitt 13). Liefere das Installer-Skript schon in Phase 1 mit und erweitere es in jeder Phase.

## 0.1 Name und Branding

- **Spielname:** Leitstelle-Live (Schreibweise exakt so, mit Bindestrich; technischer Kurzname `leitstelle-live`)
- **Logo:** liegt als PNG bei (`logo.png`). Schriftzug „Leitstelle-“ in Weiß, „Live“ in Rot, beides fette, kursive, kantige Sans-Serif-Schrift. Darunter eine rote horizontale Linie mit einem **EKG-/Herzschlag-Ausschlag** mittig unter dem Bindestrich. Hintergrund Schwarz.
- **Verwendung des Logos:** Login-/Registrierungsseite (groß, zentriert), Topbar links (klein, nur Schriftzug), Ladebildschirm, E-Mails, Admin-Bereich. **Favicon/App-Icon:** nur der rote Herzschlag-Ausschlag als eigenes SVG nachzeichnen.
- **Farbpalette aus dem Logo ableiten:**
  - `--brand-black: #000000` / Panel-Hintergründe in Anthrazit-Abstufungen (`#121212`, `#1c1c1c`, `#262626`)
  - `--brand-white: #FFFFFF` für Überschriften
  - `--brand-red: #E3121B` (Akzent: Topbar-Akzent, primäre Buttons, aktive Tabs, Hervorhebungen)
  - Statusfarben (FMS, Einsatzstatus) bleiben davon getrennt und gut unterscheidbar.
- **Typografie:** Überschriften fett und kursiv im Stil des Logos (freie Schrift, z. B. „Saira Condensed“ oder „Exo 2“ Bold Italic, lokal ausgeliefert, kein externes CDN), Fließtext in einer gut lesbaren Sans-Serif (z. B. „Inter“).
- **Ladeanimation:** die Herzschlaglinie läuft von links nach rechts (SVG-Stroke-Animation).
- **Seitentitel:** „Leitstelle-Live“, im Spiel „Leitstelle-Live – {Seitenname}“.

## 0.2 Vorbild und Referenz

Leitstelle-Live soll sich in **Spielgefühl, Spielmechanik, Bedienung und Bildschirmaufbau** stark an etablierten Leitstellen-Browserspielen orientieren. Als Referenz für die Mechaniken (Gebäude, Fahrzeuge, Einsatzanforderungen, Ausbauten, Verbandskasse, Events, Kostenstruktur) dient dieses öffentliche Community-Wiki:

**https://wiki.leitstellenspiel.de/index.php?title=Hauptseite**

Relevante Bereiche dort: Einsätze, Fahrzeuge, Gebäude, Kostenübersicht, Verbandskasse, Premium Account, Events, Abkürzungen, FAQ, Changelog.

**Regeln für die Nutzung dieser Referenz:**
- Übernimm **Mechaniken, Abläufe und Bedienlogik** (wie Einsätze, Anforderungen, Ausbauten, Verbände und Wirtschaft funktionieren). Spielmechaniken sind frei nutzbar.
- Übernimm **keine** Texte, Einsatzbeschreibungen, Grafiken, Icons, Fahrzeugbilder, Logos oder Code 1:1. Alle Einsatztexte, Meldebilder und Grafiken werden neu und eigenständig formuliert bzw. gestaltet.
- Zahlenwerte (Kosten, Credits, Dauer) dienen als **Orientierung für das Balancing** und werden als eigene, vom Admin anpassbare Werte angelegt.
- Alle Inhalte sind **datengetrieben** (Datenbank, nicht im Code fest verdrahtet), damit ich sie später im Admin-Bereich ändern und um eigene Ideen erweitern kann.

---

## 1. Spielidee

Der Spieler leitet eine Leitstelle. Er baut Wachen auf einer **echten Karte von Deutschland**, beschafft Fahrzeuge, stellt Personal ein, bildet es aus und bearbeitet Einsätze, die im Umkreis seiner Wachen entstehen. Fahrzeuge fahren über **reale Straßen** zum Einsatzort. Spieler schließen sich zu **Verbünden** zusammen und arbeiten große Lagen gemeinsam ab.

**Core Loop:**
1. Einsatz entsteht auf der Karte (im Umkreis eigener Wachen).
2. Spieler öffnet den Einsatz und sieht Meldebild, Adresse, Anforderungen (Fahrzeugtypen, Personal, Ausbildungen) und Patienten.
3. Spieler alarmiert Fahrzeuge (manuell oder per Alarmierungsregel/AAO).
4. Fahrzeuge fahren mit Sonderrechten auf echten Straßen an (berechnete Fahrzeit).
5. Sind alle Anforderungen vor Ort erfüllt, läuft ein Abarbeitungs-Timer.
6. Nachgang: Patiententransport (Krankenhauswahl), Rückfahrt, Fahrzeug wieder frei.
7. Belohnung in Spielwährung (Credits) und Erfahrung, Investition in den Ausbau, neue Einsatzarten werden freigeschaltet.

---

## 2. Spielmechanik im Detail

### 2.1 Organisationen und Gebäude
| Bereich | Gebäude | Freischaltung |
|---|---|---|
| Feuerwehr | Feuerwache (Berufsfeuerwehr oder freiwillige Feuerwehr) | Start |
| Rettungsdienst | Rettungswache, Notarztstandort, Luftrettungsstation | früh |
| Polizei | Polizeirevier, Bereitschaftspolizei, Polizeihubschrauber | mittel |
| Katastrophenschutz | Technisches Hilfswerk (Ortsverband), SEG/Betreuung, Wasserrettung, Bergrettung, Seenotrettung | mittel bis spät |
| Infrastruktur | Krankenhaus (mit Fachabteilungen), Schulen je Organisation, Leitstellengebäude, Bereitstellungsraum, Zellen | nach Bedarf |

- Gebäude haben **Ausbaustufen** (Stellplätze, Personalkapazität) und **Erweiterungen** (z. B. Rettungsdienst-Anbau an Feuerwache, Spezialisierungen wie Gefahrgut, Höhenrettung, Taucher).
- Krankenhäuser haben Fachabteilungen (Innere, Chirurgie, Neurologie, Kardiologie, Unfallchirurgie, Pädiatrie …) und eine Bettenkapazität.
- Gebäude werden per Klick auf die Karte platziert (nur innerhalb Deutschlands).

### 2.2 Fahrzeuge
- Fahrzeugkatalog nach deutschen Normen, z. B. LF, HLF, TSF-W, TLF, DLK, RW, ELW 1, ELW 2, GW-Öl, GW-Gefahrgut, GW-Atemschutz, SW, RTW, NEF, KTW, ITW, RTH, Funkstreifenwagen (FuStW), Gruppenkraftwagen, THW-Fahrzeuge, Boote.
- Jedes Fahrzeug hat: Typ, Mindest- und Maximalbesatzung, benötigte Ausbildungen, Geschwindigkeitsfaktor, Kaufpreis, Fähigkeiten (Wasser, Schaum, Patiententransport, Gefangenentransport …), zulässige Gebäudetypen.
- Fahrzeuge tragen einen **Funkrufnamen** (frei editierbar, Vorschlag nach Landesschema, z. B. „Florian Ort 11/43-01“, „Rettung Ort 41/83-01“).

### 2.3 Personal und Ausbildung
- Personal gehört zu einer Wache, wird eingestellt (Kosten) und Fahrzeugen zugewiesen.
- **Lehrgänge** in Schulen: Dauer in Echtzeit, Kosten, begrenzte Plätze. Beispiele: Notarzt, Notfallsanitäter, ELW-2-Führung, Gefahrgut, Höhenrettung, Taucher, Zugführer.
- Ein Fahrzeug kann nur ausrücken, wenn Mindestbesatzung und Pflichtausbildungen vorhanden sind.

### 2.4 Fahrzeugstatus (FMS)
| Status | Bedeutung | Farbe |
|---|---|---|
| 1 | Einsatzbereit über Funk | Grün |
| 2 | Einsatzbereit auf Wache | Grün |
| 3 | Einsatz übernommen / Anfahrt | Gelb |
| 4 | Am Einsatzort | Orange |
| 5 | Sprechwunsch | Rot |
| 6 | Nicht einsatzbereit / außer Dienst | Schwarz |
| 7 | Patient aufgenommen | Blau |
| 8 | Am Transportziel | Blau |

- **Status 5** erzeugt eine Funkmeldung, die der Spieler bearbeiten muss (z. B. Krankenhaus wählen, Gefangenen-Zielort wählen).

### 2.5 Einsätze
- **Einsatzvorlagen** (vom Admin pflegbar, siehe Abschnitt 9): Stichwort, Meldebild-Text, Organisationskategorie, Anforderungen (Fahrzeugtypen + Anzahl, Personal, Ausbildungen, Fähigkeiten wie Wassermenge), Patienten (min/max, Wahrscheinlichkeit, benötigte Fachabteilung, Notarztpflicht), Gefangene, Abarbeitungsdauer, Credits, Mindestausbau (welche Gebäude und wie viele), Ortsart (Wohngebiet, Autobahn, Industrie, Gewässer, Wald …), Generierungsgewicht.
- **Eskalation:** Ein Einsatz kann sich mit Wahrscheinlichkeit X in einen anderen Einsatz umwandeln (z. B. Kellerbrand → Feuer im Einfamilienhaus). Das alte Stichwort bleibt in der Anzeige **durchgestrichen** sichtbar.
- **Nachforderungen:** Während der Abarbeitung können zusätzliche Anforderungen entstehen.
- **Patienten** bekommen einen generierten Namen, eine Behandlungsdauer und einen Transportbedarf.
- **Geplante Einsätze** (Großveranstaltungen mit Startzeit), **Großlagen** (nur im Verbund schaffbar), **saisonale Events** (Silvester, Unwetter, Hochwasser, Hitze, Weihnachten).
- **Generierung:** Pro Spieler ein Einsatz-Timer, abhängig von Ausbaustufe und eingestellter Spielgeschwindigkeit. Maximal N gleichzeitige eigene Einsätze (anzeigen als `aktiv/maximal`). Einsätze nur für eingeloggte oder kürzlich aktive Spieler erzeugen. Position: zufällige reale Adresse (Reverse-Geocoding oder vorab importierte Adresspunkte) im Umkreis einer eigenen Wache, passend zur Ortsart.

### 2.6 Alarmierungsregeln (AAO)
- Der Spieler legt Vorlagen an, z. B. „B2 = 2× LF, 1× DLK, 1× ELW 1“.
- Beim Auslösen wählt das System automatisch die **nächstgelegenen freien** passenden Fahrzeuge (nach Fahrzeit).
- AAO-Vorlagen erscheinen als Buttons und Tabs im Einsatzfenster, mit Tastenkürzeln.

### 2.7 Verbünde (Mehrspieler)
- Gründen, bewerben, einladen, austreten. **Ränge mit Rechten:** Leitung, Co-Leitung, Ausbildung, Finanzen, Moderation, Mitglied.
- **Einsätze freigeben:** Andere Mitglieder können Fahrzeuge schicken und erhalten anteilig Credits.
- **Großlagen** für den Verbund, gestartet von berechtigten Mitgliedern.
- **Verbundsgebäude:** gemeinsame Krankenhäuser, Schulen, Zellen, finanziert aus der **Verbundskasse** (freiwillige Spenden oder prozentuale Abgabe).
- Verbundschat, Verbundsfunk (Funkmeldungen der Mitglieder sichtbar), Mitteilungen der Leitung.

### 2.8 Wirtschaft
- **Credits (Spielwährung):** durch Einsätze verdient, für Bau, Fahrzeuge, Personal und Lehrgänge ausgegeben.
- **Optionale laufende Kosten** (Personal, Unterhalt), damit Wachstum geplant werden muss.
- **Premiumwährung (optional, Phase später):** nur Komfort und Optik (Bauzeit verkürzen, eigene Fahrzeugbilder, Wappen). **Kein Pay-to-Win.**
- Kontoauszug mit allen Buchungen.

### 2.9 Realismus-Features (Alleinstellungsmerkmale)
- **Notrufabfrage (optional pro Einsatz):** Ein Einsatz kann als „Anruf“ eingehen. Durch strukturierte Abfrage (Wo? Was? Wie viele? Welche Verletzungen? Wer ruft an?) ermittelt der Spieler das Stichwort. Eine falsche Einstufung führt zu falschen oder fehlenden Einsatzmitteln.
- **Hilfsfrist-Statistik:** Anteil der Einsätze, die innerhalb einer einstellbaren Frist erreicht wurden (z. B. 12 Minuten, p95-Wert).
- **Gebietsabdeckung:** Heatmap auf der Karte, welche Bereiche in X Minuten erreichbar sind. Leere Wachen erzeugen Lücken.
- **Tag-/Nacht-Faktor** für Fahrzeiten und Einsatzhäufigkeit.
- **Funkrufnamen-Schemata** pro Bundesland wählbar.

---

## 3. Oberfläche – Hauptfenster (Dashboard)

### 3.1 Grundraster
```
┌──────────────────────────── Topbar (volle Breite) ────────────────────────────┐
├──────────────────────────────────────────────┬────────────────────────────────┤
│                                              │  Einsatz-Zähler/Filter         │
│              KARTE (~65 % Breite)            │  Sortierung + Suche            │
│                                              │  EINSATZLISTE (scrollbar)      │
├───────────────────┬──────────────────────────┼────────────────────────────────┤
│  WACHEN           │  CHAT                    │  FUNK                          │
└───────────────────┴──────────────────────────┴────────────────────────────────┘
```
- CSS Grid, volle Viewport-Höhe, **die Seite scrollt nicht**, jedes Panel scrollt einzeln.
- Obere Reihe etwa 60 % Höhe, untere Reihe etwa 40 %. Karte über Spalten 1–2, Einsatzliste Spalte 3.
- Dunkles Theme (Panels in Anthrazit), eine eigene Akzentfarbe für die Topbar, Status- und Organisationsfarben als CSS-Variablen (`--fms-1` … `--fms-8`, `--org-fire`, `--org-ems`, `--org-police`, `--org-thw`).
- Panels haben eine einheitliche Kopfzeile (Titel links, Aktionen rechts).
- Responsiv: Unter 1200 px Breite werden die Panels zu Tabs.

### 3.2 Topbar (links nach rechts)
1. Logo/Home
2. **Ortssuche** (Textfeld mit Autovervollständigung): Karte springt zum Ort
3. Logbuch-Dropdown (Einsatzprotokoll, Ereignisse)
4. Profil-Dropdown (Profil, Einstellungen, Statistiken, Logout)
5. Verbund-Dropdown (Übersicht, Mitglieder, Kasse, Gebäude, Großlagen)
6. Event-/Belohnungs-Button (hervorgehoben, wenn ein Event läuft)
7. **Credits** (Icon + formatierte Zahl, z. B. „709.425“), Klick öffnet den Kontoauszug
8. Premiumwährung (Icon + Zahl), Klick öffnet den Shop
9. **Postfach** mit Badge für ungelesene Nachrichten
10. Hilfe-Dropdown (FAQ, Tutorial, Regeln)
11. Avatar/Wappen des Spielers

Die Topbar kann bei Events ein dezentes saisonales Hintergrundmuster zeigen.

### 3.3 Karte (oben links)
- Leaflet mit OSM-Kacheln. Zoom-Buttons und Vollbild-Button oben links, Maßstab unten links, Attribution unten rechts.
- **Nur Deutschland:** `maxBounds` auf Deutschland, außerhalb eine halbtransparente Maske (Polygon mit Loch in Form der Deutschlandgrenze), Bauen und Einsätze nur innerhalb.
- **Layer-Button** oben rechts: Wachen, Einsätze, Fahrzeuge, Krankenhäuser, POIs, Verbundseinsätze, Abdeckungs-Heatmap ein/aus.
- **Marker:**
  - Gebäude: eigenes Icon je Typ
  - Einsätze: farbig nach Status (Rot = unbearbeitet, Gelb = Anfahrt, Grün = in Arbeit), Icon nach Organisation
  - Fahrzeuge: kleines Icon, bewegt sich flüssig entlang der Route
- Klick auf Einsatz öffnet das Einsatzfenster, Klick auf Wache öffnet die Wachendetails, Klick auf Fahrzeug öffnet die Fahrzeugdetails.
- Bei vielen Markern: Clustering.

### 3.4 Einsatzliste (oben rechts)
**Zeile 1 – Zähler-Kacheln** (Icon + Zahl, gleichzeitig Filter-Toggles):
- Spielgeschwindigkeit/Pause (`▶ 1x`, Klick wechselt 1x/2x/Pause)
- Eigene Einsätze `aktiv/maximal` (z. B. `11/11`)
- Verbundseinsätze `0/0`, Großlagen `0/0`, geplante Einsätze `0/0`

**Zeile 2 – Statusfilter mit Zählern:** 🔺 nicht alarmiert · 🟡 Anfahrt · 🟢 in Arbeit · ✚ Patienten · 👤 Personen

**Zeile 3:** Sortier-Dropdown (Älteste, Neueste, Entfernung, Credits, Freigegebene zuerst), darunter ein Suchfeld.

**Einsatzkarte (pro Einsatz):**
```
┌─[Alarm]─ 👤 ~~Altes Stichwort~~ Neues Stichwort, Straße, PLZ Ort ──────────┐ ← Kopfzeile, Farbe = Status
│ [Org-Icon]  ███████████████░░░░░░░░  ← Fortschrittsbalken                  │
│             ┌──────────────────────────────────────────────┐              │
│             │ Fehlende Fahrzeuge: 2 Löschfahrzeuge (LF),    │ ← roter Kasten│
│             │ 1 Drehleiter, 1 ELW 1                         │              │
│             │ Fehlendes Personal: 24 Einsatzkräfte          │              │
│             └──────────────────────────────────────────────┘              │
│  Patientenzeile: Name · [Behandlungsbalken] · „Wir benötigen: RTW“         │
└────────────────────────────────────────────────────────────────────────────┘
```
- **[Alarm]-Button** öffnet das Einsatzfenster.
- Personen-Icon zeigt eigen/Verbund.
- Kopfzeilenfarbe: Rot = nichts alarmiert, Gelb = Anfahrt, Grün = Fahrzeuge vor Ort.
- Fortschrittsbalken: Rot bis Grün nach Abarbeitungsfortschritt.
- Neue Einsätze erscheinen animiert, optional mit Signalton.

### 3.5 Wachen-Panel (unten links)
- **Kopfzeile:** „Wachen“, Buttons „Neues Gebäude bauen“ (aktiviert den Platzierungsmodus auf der Karte) und „Neuen POI festlegen“, rechts Suchfeld „Wachen suchen“.
- **Filter-Tabs** (aktive grün, mehrere wählbar): Feuerwehr · Rettung · Polizei · Katastrophenschutz · Wasserrettung · Bergrettung · Seenotrettung · Schulen · Leitstelle · Gebäudekomplexe, rechts „Alle anzeigen“.
- **Wachenliste** (aufklappbar):
```
[Org-Icon] WACHENNAME                                    [Details]
   ⊙ [2] Rettung Ort 41/82-01
   ⊙ [6] Rettung Ort 41/85-01     ← Status-Badge in FMS-Farbe
   ⊙ [5] Rettung Ort 41/83-01
```
- ⊙ zentriert die Karte auf das Fahrzeug. Klick auf den Namen öffnet die Fahrzeugdetails (Besatzung, Status manuell ändern, umstationieren, umbenennen).
- [Details] öffnet die Wachenseite (Ausbau, Erweiterungen, Personal, Fahrzeug kaufen).

### 3.6 Chat-Panel (unten Mitte)
- **Kopfzeile:** „Chat“, Button „Nachrichten verwalten“, Lautsprecher-Toggle.
- **Angepinnte Info-Box** (blau) mit der Mitteilung der Verbundsleitung.
- Nachrichtenverlauf: Zeit, Spielername (klickbar), Text. Erwähnungen (@Name) hervorgehoben. Einsatz-Links klickbar.
- **Eingabezeile unten:** Präfix-Dropdown (Verbund / Flüstern an …), Textfeld, Senden mit Enter.
- Moderation: Melden-Button pro Nachricht.

### 3.7 Funk-Panel (unten rechts)
- **Kopfzeile:** „Funk“, Toggle „Verbundsfunk: An/Aus“, Hilfe-Icon.
- Funkmeldungen, neueste oben:
```
[5] ⊙ [Funkrufname]  [Zum Einsatz]  Sprechwunsch
[4] ⊙ [Funkrufname]  [Zum Einsatz]  Ankunft am Einsatzort
```
- Klick auf eine Status-5-Meldung öffnet den Dialog „Sprechwunsch bearbeiten“, z. B. Krankenhausauswahl als Tabelle (Name, Entfernung/Fahrzeit, passende Fachabteilung ja/nein, freie Betten, eigenes/Verbund).
- Erledigte Meldungen verschwinden automatisch.

---

## 4. Oberfläche – Einsatzfenster (Modal)

Modal über dem Dashboard, etwa 95 % Breite, fast volle Höhe, dunkler Hintergrund, ✕ oben rechts, schließen mit Esc.

```
┌─────────────────────────────────────────────────────────────────────────────┐
│ [Org-Icon][👤] EINSATZSTICHWORT          ████████████░░░░░░  (Fortschritt) ✕│
│ Adresse | ⟲ „vor einem Tag (gestern um 11:27 Uhr)“                          │
│                                   FEUERWEHR [6] RETTUNG [0] POLIZEI [0] KAT [0]│
├─────────────────────────────────────────────────────────────────────────────┤
│ ███ Fehlende Fahrzeuge: 1 FuStW ███████████████████████████████████████████ │
├──────────────────────────────────────┬──────────────────────────────────────┤
│ LINKS                                │ RECHTS                               │
│ • Fahrzeuge an der Einsatzstelle     │ • Rückmeldung schreiben              │
│ • Fahrzeuge auf Anfahrt              │ • Einsatzinfo-Box                    │
│ • Entfernungsfilter                  │ • Freie Fahrzeuge (Tabs + Tabelle)   │
├──────────────────────────────────────┴──────────────────────────────────────┤
│ [Alarmieren (n)] [📞→] [←][→] [🏁 Freigeben]          ← fixierte Fußleiste  │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 4.1 Kopfbereich
- Links: Org-Icon, Eigentümer-Icon, Stichwort in Großbuchstaben (eskalierte Stichwörter mit durchgestrichenem Vorgänger), darunter Adresse und relative Entstehungszeit.
- Rechts: großer Fortschrittsbalken, darunter **Personal vor Ort pro Organisation** als Badges in Org-Farbe.
- **Banner** (volle Breite): rot mit „Fehlende Fahrzeuge: …“, „Fehlendes Personal: …“, „Fehlende Ausbildungen: …“. Grün, sobald alles erfüllt ist.

### 4.2 Linke Spalte
**„Fahrzeuge an der Einsatzstelle“** (sortierbare Tabelle):
| Status | Fahrzeug (Typ) | Wache | 👥 | Besitzer | Aktion |
|---|---|---|---|---|---|
| [4] | Florian Ort 46-01 (TSF-W) | Wachenname | 6 | Spielername | [Rückalarmieren] |

- Darunter: **„Alle eigenen Fahrzeuge rückalarmieren“**, **„Eigenen Rettungsdienst rückalarmieren“**.
- **„Fahrzeuge auf Anfahrt“** mit Restfahrzeit-Countdown.
- **„Maximale Entfernung der Fahrzeuge“:** Segment-Buttons `1 | 5 | 10 | 20 | 40 | 50 | 100 | 200 | 300 | 400 km`. Der aktive Wert ist grün, filtert die freien Fahrzeuge und wird pro Spieler gespeichert.
- **„Maximale Entfernung der Luftfahrzeuge“:** `50 | 100 | 200 | 500 | 1000 km | unbegrenzt`.

### 4.3 Rechte Spalte
1. **„Rückmeldung schreiben“:** Checkbox „Im Verbundschat posten“. Eingabezeile mit Textbaustein-Dropdown (💬▾), Textfeld und [Absenden]. Rückmeldungen erscheinen als Verlauf im Einsatz.
2. **Einsatzinfo-Box** (Hintergrund in Org-Farbe): Titel = Stichwort, Abschnitt „Fahrzeuge“ mit Anforderungsliste (`1 Funkstreifenwagen`, `1 Löschfahrzeug`), optional Personal, Patienten, Sonderanforderungen. Badge unten „~450 Credits“. Icons oben rechts: teilen, einklappen, aktualisieren, Vollbild.
3. **„Freie Fahrzeuge“:**
   - Aktionen oben rechts: [Alarmieren] [📞→ alarmieren + nächster Einsatz] [←] [→].
   - **Tabs (zweizeilig):** Alle · LF · FW Andere · Rettung · Polizei · Bereitschaftspolizei · Katastrophenschutz · Wasser · Bergrettung · Seenotrettung · Weiteralarmieren, plus **AAO-Vorlagen** des Spielers als eigene Buttons.
   - **Tabelle:**

     | ☐ | Status | Fahrzeug | Entfernung ▾ | Wache |
     |---|---|---|---|---|
     | ☐ | [2] | Florian Ort 11/31-01 | 03 Min. 34 Sek. | Wachenname |

   - Entfernung = **Fahrzeit aus dem Routing**, standardmäßig aufsteigend sortiert.
   - Klick auf die Zeile setzt den Haken. Lupe im Tabellenkopf blendet ein Filterfeld ein.
   - Fahrzeuge, die eine offene Anforderung erfüllen, werden hervorgehoben.

### 4.4 Fixierte Fußleiste
- **[Alarmieren ⓪]:** Zähler = ausgewählte Fahrzeuge
- **[📞→]:** alarmieren und zum nächsten offenen Einsatz springen
- **[←] [→]:** vorheriger/nächster Einsatz ohne Alarmierung
- **[🏁]:** Einsatz für den Verbund freigeben

### 4.5 Tastenkürzel
`Enter` = alarmieren · `Leertaste` = alarmieren + weiter · `←/→` = Einsatz wechseln · `1–9` = AAO-Vorlage · `Esc` = schließen

---

## 5. Weitere Seiten (Spieler)
- **Wachendetails:** Übersicht, Ausbau, Erweiterungen, Personal (einstellen, entlassen, Lehrgänge), Fahrzeuge (kaufen, verkaufen, umbenennen, verlegen).
- **Fahrzeugdetails:** Status, Besatzung, Einsatzhistorie, Funkrufname.
- **Schulen:** Lehrgang starten (Schule wählen, Teilnehmer aus mehreren Wachen auswählen).
- **AAO-Editor:** Vorlagen anlegen, Reihenfolge, Tastenkürzel, Farbe.
- **Statistiken:** Einsätze gesamt, Credits, Hilfsfrist-Quote, Fahrzeugauslastung, Rangliste.
- **Verbund-Seiten:** Übersicht, Mitglieder und Ränge, Bewerbungen, Kasse, Gebäude, Großlagen starten, Regeln.
- **Postfach**, **Profil** (Wappen, Beschreibung), **Einstellungen** (Ton, Spielgeschwindigkeit, Kartendarstellung, Funkrufnamen-Schema).
- **Registrierung/Login** mit E-Mail-Bestätigung, Passwort-Reset, optional 2FA.
- **Tutorial** für neue Spieler: erste Feuerwache platzieren, erstes Fahrzeug, erster Einsatz.

---

## 6. Abläufe und Echtzeit-Verhalten
1. **Neuer Einsatz:** Server erzeugt den Einsatz und pusht ihn per WebSocket. Marker und Listenkarte erscheinen, optional ein Ton.
2. **Alarmierung:** Client sendet `alarm(missionId, vehicleIds[])`. Server validiert (Besitz, Status, Besatzung, Verbundsrechte), berechnet die Route, setzt Status 3 und pusht Route + Ankunftszeit.
3. **Fahrt:** Client interpoliert die Position entlang der Polyline anhand von Startzeit und Ankunftszeit. Der Server sendet keine Positions-Ticks.
4. **Ankunft:** Server-Timer setzt Status 4, Funkmeldung, Einsatz-Update (Fahrzeuge vor Ort, Banner).
5. **Anforderungen erfüllt:** Abarbeitungs-Timer startet, Karte wird grün.
6. **Patienten:** RTW meldet Status 5, Spieler wählt Krankenhaus, Status 7 (Fahrt), 8 (Übergabe), dann frei.
7. **Einsatzende:** Credits werden gutgeschrieben (Animation in der Topbar), Fahrzeuge fahren zurück (Status 1, dann 2 bei Ankunft).
8. **Alle Panels und ein offenes Modal aktualisieren sich live** ohne Neuladen.
9. Nach einem Reconnect holt sich der Client den vollständigen Zustand (Snapshot) und dann wieder Deltas.

---

## 7. Technik

### 7.1 Zielserver
Debian 12, Java 17 vorhanden, 8 Kerne, 20 GB RAM, 130 GB SSD, Root-Zugang. Alles soll auf diesem einen Server laufen.

### 7.2 Bevorzugter Stack (Abweichungen begründen)
- **Backend:** Java 17 + Spring Boot 3 (REST + WebSocket/STOMP), Spring Security, Flyway-Migrationen.
- **Datenbank:** PostgreSQL 15 + **PostGIS** (räumliche Abfragen: Einsätze im Umkreis, nächste Fahrzeuge, Abdeckung).
- **Cache/Queues/Timer:** Redis (Sessions, Pub/Sub, verzögerte Jobs für Ankunft, Abarbeitung, Lehrgangsende).
- **Routing:** **GraphHopper** (Java, eingebettet oder als eigener Dienst) mit dem Deutschland-Extrakt von Geofabrik, Profil „Einsatzfahrzeug“ (Faktor für Sonderrechte). Ergebnisse für häufige Wache→Zelle-Paare cachen.
- **Frontend:** TypeScript + Vite, Leaflet, ein leichtes Framework (Vue 3 bevorzugt), kein schweres UI-Kit.
- **Reverse Proxy:** Nginx mit TLS (Let's Encrypt), Kartenkacheln über einen Kachel-Proxy oder Cache.
- **Betrieb:** native systemd-Dienste (kein Docker nötig), tägliche Backups, Logrotation. Details zur Installation in Abschnitt 13.

### 7.3a Straßenrouting der Fahrzeuge (Pflicht)
- **Bodenfahrzeuge fahren ausschließlich auf realen Straßen.** Jede Fahrt (Anfahrt, Patiententransport, Rückfahrt zur Wache, Umleitung) wird serverseitig mit GraphHopper auf Basis der OSM-Daten berechnet.
- Start- und Zielpunkt werden auf die nächste befahrbare Straße „gesnappt“ (Wache → Zufahrt, Einsatzort → nächste Straße).
- Die Route wird als **Polyline mit Zeitstempeln pro Segment** gespeichert (Fahrzeit pro Abschnitt aus dem Routing, also langsamer in Ortschaften, schneller auf Autobahnen). Die Fahrzeugbewegung ist dadurch **nicht gleichförmig**, sondern folgt den realen Segmentgeschwindigkeiten.
- Eigenes Routing-Profil „Einsatzfahrt“: höhere Geschwindigkeit als normaler Verkehr (Sonderrechte-Faktor, im Admin einstellbar), Einbahnstraßen dürfen optional ignoriert werden, Fußwege und Feldwege nicht. Für große Fahrzeuge (DLK, Wechsellader) optional Höhen- und Gewichtsbeschränkungen beachten.
- **Client:** Das Fahrzeug-Icon bewegt sich flüssig entlang der Polyline (requestAnimationFrame, Interpolation anhand der Segment-Zeitstempel, Icon dreht sich in Fahrtrichtung). Optional wird die Route als Linie angezeigt, wenn das Fahrzeug ausgewählt ist.
- **Server:** Die aktuelle Position eines fahrenden Fahrzeugs ist jederzeit aus Route und Zeit berechenbar. Das ist wichtig für Entfernungsberechnungen und Umleitungen.
- **Umleitung / Weiteralarmierung während der Fahrt:** Eine neue Route startet an der aktuellen Position, nicht an der Wache.
- **Rückfahrt:** Nach dem Einsatz fährt das Fahrzeug (Status 1) über die Straße zurück zur Wache und ist unterwegs alarmierbar. Bei Ankunft wird es Status 2.
- **Luftfahrzeuge** (RTH, Polizeihubschrauber) fliegen in gerader Linie mit eigener Geschwindigkeit.
- **Fahrzeitanzeige** im Einsatzfenster („03 Min. 34 Sek.“): Schnelle Vorberechnung per Routing-Matrix für die Kandidaten im Entfernungsradius, mit Cache.
- **Performance:** Routing-Cache (Redis) für häufige Strecken, Matrix-Abfragen statt Einzelanfragen, Fallback-Schätzung (Luftlinie × Faktor) nur für die Vorsortierung, **nie** für die eigentliche Fahrt.

### 7.3 Spiel-Engine (serverseitig)
- **Ereignisgetrieben statt Dauer-Tick:** Jede zeitabhängige Aktion (Ankunft, Abarbeitungsende, Lehrgangsende, Baufertigstellung, nächste Einsatzgenerierung) ist ein geplanter Job mit Zeitstempel.
- Spielgeschwindigkeit pro Spieler als Faktor auf die Einsatzgenerierung (nicht auf Fahrzeiten im Verbund, damit es fair bleibt).
- Alle Zustandsänderungen sind transaktional, auch bei parallelen Alarmierungen durch mehrere Verbundsmitglieder (Optimistic Locking).
- Rate-Limits auf Aktionen (Anti-Bot).

### 7.4 Datenmodell (Kern)
```
users(id, name, email, password_hash, role, credits, premium_currency, created_at, last_seen, settings_json, banned_until)
alliances(id, name, tag, description, treasury, tax_percent, created_by)
alliance_members(alliance_id, user_id, rank, joined_at)
building_types(id, key, name, org, base_cost, base_slots, extensions_json, icon)
buildings(id, user_id, alliance_id NULL, type_id, name, geom POINT, level, extensions_json, created_at)
vehicle_types(id, key, name, org, min_crew, max_crew, required_trainings_json, capabilities_json, speed_factor, cost, allowed_building_types_json, icon)
vehicles(id, user_id, building_id, type_id, callsign, status, current_mission_id NULL, route_json NULL, depart_at NULL, arrive_at NULL, geom POINT)
personnel(id, user_id, building_id, vehicle_id NULL, name, trainings_json, in_training_until NULL)
trainings(id, key, name, org, duration_minutes, cost, school_building_type_id)
mission_templates(id, key, keyword, description, org, requirements_json, patients_json, prisoners_json, duration_seconds, credits, unlock_json, location_types_json, weight, escalations_json, season NULL, active)
missions(id, user_id, alliance_id NULL, template_id, previous_template_id NULL, geom POINT, address, state, shared, progress, created_at, started_at, finished_at)
mission_vehicles(mission_id, vehicle_id, state, arrive_at)
patients(id, mission_id, name, department, needs_doctor, treated_until, transport_vehicle_id NULL, hospital_id NULL, state)
radio_messages(id, user_id, vehicle_id, mission_id NULL, status, text, created_at, handled)
chat_messages(id, alliance_id, user_id, text, created_at, deleted_by NULL)
aao_presets(id, user_id, name, hotkey, color, requirements_json, sort)
transactions(id, user_id, amount, reason, ref_type, ref_id, created_at)
events(id, key, name, start_at, end_at, config_json, active)
admin_audit_log(id, admin_id, action, target_type, target_id, payload_json, created_at)
```
Räumliche Indizes (GiST) auf allen `geom`-Spalten.

### 7.5 API-Skizze
- REST: `/api/auth/*`, `/api/me`, `/api/buildings`, `/api/vehicles`, `/api/missions`, `/api/missions/{id}/alarm`, `/api/missions/{id}/recall`, `/api/missions/{id}/share`, `/api/radio/{id}/handle`, `/api/aao`, `/api/alliance/*`, `/api/trainings`, `/api/admin/*`
- WebSocket-Kanäle: `/user/queue/state` (persönlich), `/topic/alliance/{id}` (Verbund), `/topic/global` (Ankündigungen, Wartung)
- Event-Typen: `mission.created`, `mission.updated`, `mission.finished`, `vehicle.status`, `vehicle.route`, `radio.message`, `chat.message`, `credits.changed`, `announcement`

### 7.6 Sicherheit
- Passwort-Hashing mit Argon2 oder BCrypt, CSRF-Schutz, sichere Cookies, Input-Validierung, Prepared Statements.
- Jede Aktion prüft serverseitig Besitz und Rechte.
- Logging aller Admin-Aktionen (Audit-Log).
- Schutz gegen Multi-Accounts (IP-/Geräte-Hinweise) und Bots (Rate-Limits, Auffälligkeitserkennung).
- DSGVO: Impressum, Datenschutzerklärung, Konto-Löschung, Datenexport.

---

## 8. Design-Richtlinien
- Dunkles, ruhiges Theme für lange Sessions. Klare Statusfarben, hoher Kontrast.
- Eigene Icon-Sprache pro Organisation (einheitlicher Stil, z. B. SVG-Outline).
- Kompakte, dichte Tabellen (Leitstellen-Feeling), Hover-Zustände, sortierbare Spalten.
- Animationen sparsam: neue Einsätze einblenden, Credits hochzählen, Fortschrittsbalken.
- Zahlenformat deutsch (`709.425`), Zeiten als „03 Min. 34 Sek.“, relative Zeiten („vor 5 Minuten“).

---

## 9. Admin-Oberfläche

Eigener Bereich unter `/admin`, nur für Rollen mit Admin-Rechten, eigenes Layout (Seitenleiste links, Inhalt rechts), jede Änderung im **Audit-Log**.

### 9.1 Rollen und Rechte
| Rolle | Rechte |
|---|---|
| Owner | alles, inklusive Rollenvergabe und Server-Einstellungen |
| Admin | Spieler, Verbünde, Inhalte, Wirtschaft, Events |
| Moderator | Chat, Meldungen, Verwarnungen, temporäre Sperren |
| Content-Editor | Einsatz-, Fahrzeug-, Gebäude- und Lehrgangsvorlagen |
| Support | Spieler ansehen, Tickets bearbeiten, keine Änderungen an der Wirtschaft |

Rechte feingranular (Permission-Liste pro Rolle), editierbar durch den Owner. 2FA ist für alle Admin-Rollen Pflicht.

### 9.1a Live-Leitstand für Admins (Kernfunktion)
Eine eigene Admin-Ansicht mit großer Karte von ganz Deutschland, die sich **live** aktualisiert (alle Einsätze, alle fahrenden Fahrzeuge, optional nach Spieler/Verband gefiltert).

**Live-Einsätze erstellen:**
1. Ort per Klick auf die Karte, über die Adresssuche oder als Polygon (Region) wählen.
2. Einsatz wählen: eine bestehende **Vorlage** oder einen **frei definierten Einsatz** direkt im Formular (Stichwort, Meldebild, Anforderungen, Patienten, Gefangene, Dauer, Credits, Eskalationen).
3. **Empfänger:** ein bestimmter Spieler, ein ganzer Verband (als Verbandseinsatz), alle Spieler in einer Region oder alle Spieler.
4. Optionen: sofort oder zu einer geplanten Uhrzeit, Anzahl (z. B. 20 Einsätze verteilt im Polygon für eine Unwetterlage), Sonderbelohnung, Hervorhebung als „Admin-Einsatz“ oder Event.
5. **Absenden:** Der Einsatz erscheint sofort per WebSocket bei den Empfängern (Karte, Einsatzliste, optional mit Ton und Banner).

**Laufende Einsätze steuern:** jeden Einsatz ansehen, Anforderungen ändern, eskalieren, Patienten hinzufügen, sofort beenden (mit oder ohne Belohnung), löschen. Alle Änderungen sind sofort beim Spieler sichtbar.

**Fahrzeuge steuern:** Fahrzeug eines Spielers anzeigen, Status setzen (z. B. bei Bugs auf 2 zurücksetzen), zur Wache zurückholen.

### 9.1b Spieler komplett verwalten (live)
In der Spieler-Detailansicht kann ein Admin alles ändern. Jede Änderung wird **sofort** im Spiel des betroffenen Spielers sichtbar:
- **Geld:** Credits und Premiumwährung setzen, gutschreiben oder abziehen (Pflichtfeld Begründung, erscheint im Kontoauszug des Spielers als „Admin-Buchung“).
- **Verband:** Spieler einem Verband zuweisen, aus dem Verband entfernen, Rang ändern.
- **Gebäude:** ansehen, verschieben, ausbauen/zurückbauen, Erweiterungen setzen, löschen, für den Spieler neu anlegen.
- **Fahrzeuge:** hinzufügen, entfernen, umstationieren, umbenennen, Status zurücksetzen.
- **Personal und Ausbildungen:** Personal hinzufügen, Ausbildungen vergeben, laufende Lehrgänge sofort abschließen.
- **Einsätze des Spielers:** alle aktiven Einsätze sehen, beenden, löschen, neue Einsätze für ihn erzeugen.
- **Konto:** Rolle, Premium-Status, Sperre, Stummschaltung, Notizen, Benachrichtigung ins Postfach.
- **Massenaktionen:** z. B. allen Spielern 10.000 Credits als Weihnachtsgeschenk, allen Mitgliedern eines Verbands eine Ausbildung.

### 9.1c Verbände komplett verwalten (live)
Verband anlegen, umbenennen, Tag und Beschreibung ändern, Mitglieder hinzufügen oder entfernen, Ränge setzen, Leitung übertragen, **Verbandskasse** setzen/gutschreiben/abziehen, Verbandsgebäude verwalten, Verbandseinsätze und Großlagen starten oder beenden, Verband auflösen oder zwei Verbände zusammenlegen.

### 9.2 Dashboard
- Kacheln: Spieler online, Registrierungen heute/Woche, aktive Einsätze, Alarmierungen pro Minute, Verbünde, offene Meldungen und Tickets.
- Diagramme: Online-Spieler über 24 h/7 Tage, Einsätze pro Stunde, Credits im Umlauf (Inflation beobachten).
- **Live-Karte:** alle aktiven Einsätze deutschlandweit als Heatmap.
- Systemzustand: CPU, RAM, DB-Verbindungen, WebSocket-Verbindungen, Job-Warteschlange, Routing-Antwortzeit, Fehlerrate.

### 9.3 Spielerverwaltung
- Suche nach Name, E-Mail, ID, IP. Detailansicht: Konto, Wachen, Fahrzeuge, Kontoauszug, Logins, Verbund, Verwarnungen.
- Aktionen: verwarnen, temporär oder dauerhaft sperren (mit Grund und Dauer), Chat-Stummschaltung, Passwort-Reset-Mail auslösen, E-Mail bestätigen, Credits gutschreiben oder abziehen (mit Pflicht-Begründung), Konto löschen (DSGVO), **„Als Spieler ansehen“** (nur lesend).
- Multi-Account-Hinweise: gleiche IP/Gerät, Credit-Transfers zwischen verdächtigen Konten.

### 9.4 Verbundsverwaltung
- Liste aller Verbünde mit Mitgliederzahl, Kasse und Aktivität. Name/Beschreibung moderieren, Leitung übertragen, Verbund auflösen, Kasse korrigieren.

### 9.5 Inhalts-Editor (wichtigster Teil)
- **Einsatzvorlagen-Editor:**
  - Formular mit allen Feldern aus 2.5. Anforderungen per Auswahl aus dem Fahrzeug-/Ausbildungskatalog statt Freitext.
  - **Eskalations-Editor:** Ziel-Vorlage + Wahrscheinlichkeit + Zeitpunkt.
  - **Vorschau:** So sieht die Einsatzkarte und die Info-Box aus.
  - **Testen:** „Einsatz bei mir erzeugen“ bzw. an einer Adresse für einen Testaccount.
  - Status Entwurf/Aktiv, Versionierung, Import/Export als JSON, Massenbearbeitung (z. B. alle Credits einer Kategorie +10 %).
- **Fahrzeugtypen-Editor:** Besatzung, Ausbildungen, Fähigkeiten, Preis, Geschwindigkeit, Icon-Upload, zulässige Gebäude.
- **Gebäudetypen-Editor:** Kosten, Ausbaustufen, Erweiterungen, Freischaltbedingungen, Icon.
- **Lehrgangs-Editor:** Dauer, Kosten, Schule, Voraussetzungen.
- **Funkrufnamen-Schemata** pro Bundesland pflegen.
- **Textbausteine** (Rückmeldungen, Funkmeldungen, Patientennamen-Pools, Meldebilder für die Notrufabfrage).

### 9.6 Wirtschaft und Balancing
- Globale Multiplikatoren: Einsatz-Credits, Baukosten, Fahrzeugpreise, Lehrgangsdauer, Einsatzhäufigkeit, maximale gleichzeitige Einsätze pro Ausbaustufe.
- Auswertungen: durchschnittliche Credits pro Stunde nach Spielerstufe, beliebteste und unbeliebteste Einsätze, Einsätze, die oft ablaufen oder abgebrochen werden (zu schwer?).
- Bonus-Aktionen planen, z. B. „Wochenende +25 % Credits“.

### 9.7 Event-Manager
- Saisonale Events mit Start/Ende, eigenen Einsatzvorlagen, Belohnungen, Topbar-Thema.
- **Großlagen auslösen:** Admin platziert eine Großlage auf der Karte (z. B. Hochwasser in einer Region) für alle Spieler oder einen Verbund.
- Unwetterlage für eine Region: erhöhte Einsatzrate bestimmter Typen in einem gezeichneten Polygon.

### 9.8 Moderation
- Gemeldete Chatnachrichten und Profile mit Kontext, Aktionen: löschen, verwarnen, stummschalten, sperren.
- Wortfilter (Liste pflegbar), Spam-Erkennung.
- Verwarnungshistorie pro Spieler.

### 9.9 Kommunikation
- **Ankündigungen:** Banner im Spiel (Info/Warnung) mit Zeitraum, Zielgruppe (alle, Verbund, Spielerstufe).
- **Newsartikel/Changelog** mit Editor.
- Systemnachricht ins Postfach aller oder ausgewählter Spieler.

### 9.10 Support-Tickets
- Spieler schicken Tickets aus dem Hilfe-Menü. Admin-Ansicht mit Status (offen, in Arbeit, erledigt), Zuweisung, interne Notizen, Antwortvorlagen.

### 9.11 Anti-Cheat und Sicherheit
- Auffälligkeiten: unmenschlich schnelle Alarmierungsserien, 24/7-Aktivität, identische Klickmuster, Credit-Flüsse zwischen Konten.
- IP-/Geräte-Übersicht, Sperrlisten.
- Login-Protokoll, fehlgeschlagene Logins, Admin-Logins mit Ort/IP.

### 9.12 System und Betrieb
- **Wartungsmodus** (mit Countdown-Ankündigung, Admins bleiben drin).
- **Feature-Flags** (z. B. Notrufabfrage, Premiumwährung, Verbundsgebäude an/aus).
- Spieleinstellungen: Kartengrenzen, Startkapital, Startgebäude, maximale Spielgeschwindigkeit.
- Routing-Dienst: Status, OSM-Datenstand, Neuimport anstoßen.
- Job-Warteschlange einsehen (hängende Jobs neu starten).
- Backups: Liste, manuell auslösen, Wiederherstellung nur mit Owner-Bestätigung.
- **Audit-Log** durchsuchbar (wer hat wann was geändert, vorher/nachher).

---

## 10. Nicht-funktionale Anforderungen
- Ziel: 500+ gleichzeitige Spieler auf dem genannten Server.
- Alarmierung bis Anzeige der Route unter 300 ms (mit Routing-Cache).
- Frontend-Bundle schlank halten, Karte flüssig auch bei 200+ Markern.
- Alle Zeitstempel in UTC speichern, in Europe/Berlin anzeigen.

---

## 11. Abgrenzung
- Keine Übernahme von Namen, Texten, Grafiken, Icons oder Code bestehender Spiele.
- Nur öffentlich nutzbare Daten (OpenStreetMap mit korrekter Attribution, Geofabrik-Extrakte).

---

## 12. Umsetzungsphasen

**Phase 1 – Grundgerüst (MVP-Kern) + Installer**
Projektstruktur, **Build-Skript und Installer nach Abschnitt 13**, Branding nach 0.1, Registrierung/Login, Dashboard-Layout mit allen Panels (leer oder mit Testdaten), Leaflet-Karte auf Deutschland begrenzt, Feuerwache bauen, Fahrzeug kaufen, einfache Einsatzgenerierung aus 5 Beispielvorlagen, Alarmierung mit GraphHopper-Routing, Fahrzeuganimation, FMS-Status 1–4, Abarbeitung, Credits. WebSocket-Live-Updates.

**Phase 2 – Einsatzfenster komplett**
Modal wie in Abschnitt 4 (alle Bereiche, Tabs, Entfernungsfilter, Rückalarmieren, Fußleiste, Tastenkürzel), Einsatzliste mit Filtern, Zählern und Sortierung, Eskalation, Nachforderungen.

**Phase 3 – Rettungsdienst und Polizei**
Rettungswachen, Krankenhäuser, Patienten, Status 5/7/8, Funk-Panel mit Sprechwunsch-Dialog, Polizei inkl. Gefangene.

**Phase 4 – Personal, Lehrgänge, AAO**
Personalverwaltung, Schulen, Lehrgänge, AAO-Editor und AAO-Alarmierung.

**Phase 5 – Verbünde**
Verbund gründen, Ränge, Chat, Einsätze freigeben, Verbundsfunk, Kasse, Verbundsgebäude, Großlagen.

**Phase 6 – Admin-Oberfläche**
Rollen, **Live-Leitstand mit Live-Einsätzen (9.1a)**, vollständige Spieler- und Verbandsverwaltung (9.1b/9.1c), Dashboard, Spieler- und Verbundsverwaltung, Inhalts-Editoren, Audit-Log, danach Wirtschaft, Events, Moderation, Tickets, System.

**Phase 7 – Realismus und Feinschliff**
Notrufabfrage, Hilfsfrist-Statistik, Abdeckungs-Heatmap, weitere Organisationen (Katastrophenschutz, Wasser-, Berg-, Seenotrettung), saisonale Events, Tutorial, Responsive-Ansicht.

---

## 13. Deployment: eine Datei, ein Befehl

### 13.1 Ziel
Ich lade **genau eine Datei** auf meinen Server und führe **genau einen Befehl** aus. Danach läuft Leitstelle-Live vollständig: Backend, Frontend, Datenbank, Redis, Routing, Nginx, TLS, Dienste, Backups und ein Admin-Konto.

**Zielserver:** Debian 12 (bookworm), Root-Zugang per SSH, Java 17 bereits installiert, 8 Kerne, 20 GB RAM, 130 GB SSD.

### 13.2 Build-Seite (auf meinem PC oder in CI)
Liefere ein Skript `build-release.sh`, das:
1. Backend (Gradle oder Maven, ausführbares Spring-Boot-JAR) und Frontend (Vite-Production-Build) baut.
2. JAR, Frontend-Dateien, Flyway-Migrationen, Nginx-Vorlage, systemd-Units, GraphHopper-Konfiguration, Logo/Assets und die Installer-Logik in ein Verzeichnis legt.
3. Daraus **eine selbstentpackende Datei** erzeugt: `leitstelle-live-installer-<version>.run` (z. B. mit `makeself`, alternativ Bash-Skript mit angehängtem `tar.gz`-Payload und SHA-256-Prüfsumme).

### 13.3 Hochladen und Installieren (genau so dokumentieren)
```bash
# Auf meinem PC:
scp leitstelle-live-installer-1.0.0.run root@MEIN-SERVER:/root/

# Auf dem Server – der eine Befehl:
sudo bash /root/leitstelle-live-installer-1.0.0.run
```
Optional ein nicht-interaktiver Modus für Updates und Automatisierung:
```bash
sudo bash leitstelle-live-installer-1.0.0.run --domain spiel.example.de --email admin@example.de --admin-user Florian --non-interactive
```

### 13.4 Was der Installer tun muss
Der Installer ist ein robustes Bash-Skript (`set -euo pipefail`, farbige Fortschrittsausgabe mit Schrittnummern, vollständiges Log nach `/var/log/leitstelle-live/install.log`, verständliche Fehlermeldungen):

1. **Prüfungen:** Root, Debian 12, freie Ports 80/443, genug RAM und Speicher (mind. 40 GB frei für Routing-Daten), Java 17 vorhanden (sonst `openjdk-17-jre-headless` installieren).
2. **Abfragen** (nur im interaktiven Modus): Domain (oder „keine“ für reinen IP-Betrieb ohne TLS), E-Mail für Let's Encrypt, Admin-Benutzername, Admin-E-Mail, Admin-Passwort (verdeckte Eingabe, zweimal).
3. **Pakete installieren:** `postgresql-15`, `postgresql-15-postgis-3`, `redis-server`, `nginx`, `certbot`, `python3-certbot-nginx`, `ufw`, `curl`, `osmium-tool` (falls benötigt), `cron`.
4. **Systembenutzer** `leitstelle` ohne Login-Shell anlegen. Verzeichnisse:
   - `/opt/leitstelle-live/` (App, Versionen als `releases/<version>` + Symlink `current`)
   - `/etc/leitstelle-live/` (Konfiguration, `.env` mit Rechten `600`)
   - `/var/lib/leitstelle-live/` (Routing-Graph, Uploads)
   - `/var/log/leitstelle-live/`, `/var/backups/leitstelle-live/`
5. **Datenbank:** PostgreSQL-Rolle und Datenbank `leitstelle_live` anlegen, **zufälliges sicheres Passwort** generieren (`openssl rand`), PostGIS-Extension aktivieren, Zugangsdaten nur in `/etc/leitstelle-live/.env` speichern. Migrationen laufen beim App-Start per Flyway.
6. **Redis:** nur auf `127.0.0.1`, Passwort setzen, in `.env` speichern.
7. **Secrets:** JWT-/Session-Secret und weitere Schlüssel zufällig erzeugen.
8. **Routing-Daten:** Deutschland-Extrakt von Geofabrik (`germany-latest.osm.pbf`) herunterladen, Prüfsumme kontrollieren und den GraphHopper-Graphen importieren (Java-Heap passend zum RAM, z. B. `-Xmx12g`). Fortschritt anzeigen und darauf hinweisen, dass das 30–90 Minuten dauern kann. Bei vorhandenem Graphen überspringen.
9. **systemd-Dienste:** `leitstelle-live.service` (Spiel-Backend, JVM-Heap ca. 4 GB) und `leitstelle-live-routing.service` (falls Routing als eigener Dienst), mit `Restart=always`, Sicherheitsoptionen (`NoNewPrivileges`, `ProtectSystem=strict`, `ReadWritePaths` nur auf die nötigen Verzeichnisse). Aktivieren und starten.
10. **Nginx:** Site-Konfiguration für die Domain: Frontend statisch ausliefern, `/api` und `/ws` (WebSocket-Upgrade) an das Backend proxyen, gzip/Brotli, Cache-Header für Assets, Security-Header, Upload-Limit. Kartenkacheln über einen eigenen Nginx-Cache-Proxy (`/tiles/`) mit OSM-konformem User-Agent und Attribution.
11. **TLS:** Wenn eine Domain angegeben ist, Zertifikat per `certbot --nginx` holen, automatische Verlängerung prüfen und HTTP auf HTTPS umleiten.
12. **Firewall:** `ufw` mit SSH (vorhandenen SSH-Port erkennen, **nicht aussperren!**), 80, 443. Datenbank und Redis nicht von außen erreichbar.
13. **Admin-Konto** mit der Rolle Owner über einen CLI-Befehl des Backends anlegen (`java -jar app.jar --create-admin ...` oder ein Management-Endpunkt, der nur lokal erreichbar ist).
14. **Backups:** Cronjob für die tägliche `pg_dump`-Sicherung (komprimiert, 14 Tage aufbewahren) plus Sicherung von `/etc/leitstelle-live`.
15. **Logrotation** für App- und Installer-Logs.
16. **Gesundheitsprüfung** am Ende: Dienste laufen, `/api/health` antwortet, WebSocket erreichbar, Datenbank-Migrationen ok, Routing-Testanfrage (z. B. Berlin → Potsdam) erfolgreich.
17. **Abschlussausgabe:** URL des Spiels, URL des Admin-Bereichs, Admin-Benutzername, Pfad zur Konfiguration und die wichtigsten Befehle (Status, Logs, Update, Backup).

### 13.5 Idempotenz und Updates
- Erneutes Ausführen einer **neueren** Installer-Datei auf einem bestehenden System erkennt die Installation automatisch und macht ein **Update**: vorher automatisches Datenbank-Backup, neue Version nach `releases/<version>`, Symlink umstellen, Dienst neu starten, Gesundheitsprüfung, bei Fehlern **automatischer Rollback** auf die vorherige Version.
- Vorhandene Passwörter, Secrets, `.env`, Datenbank und Routing-Graph werden **nie** überschrieben.
- Zusätzliche Optionen: `--update`, `--repair` (Dienste/Nginx/Rechte neu setzen), `--rebuild-routing` (OSM-Daten neu laden), `--backup-now`, `--uninstall` (mit Sicherheitsabfrage; Datenbank nur mit `--purge` löschen), `--help`.

### 13.6 Verwaltungs-Befehl nach der Installation
Installiere ein Hilfskommando `/usr/local/bin/leitstelle-live` mit:
```
leitstelle-live status        # Dienste, Version, Online-Spieler
leitstelle-live logs [-f]     # Backend-Logs
leitstelle-live restart
leitstelle-live backup        # sofortiges Backup
leitstelle-live restore <datei>
leitstelle-live create-admin  # weiteres Admin-Konto
leitstelle-live maintenance on|off
leitstelle-live update <installer.run>
```

### 13.7 Lieferumfang je Phase
Zu jeder Phase lieferst du:
1. den vollständigen Quellcode,
2. `build-release.sh`,
3. die Installer-Logik (`installer/install.sh` + Vorlagen),
4. eine `INSTALL.md` mit genau den Befehlen aus 13.3 und einer Fehlerbehebung (z. B. Port belegt, Zertifikat fehlgeschlagen, zu wenig RAM beim Routing-Import),
5. eine `CHANGELOG.md`.

## 14. Erweiterbarkeit (für spätere eigene Features)

Ich möchte nach dem Grundspiel eigene Ideen einbauen. Die Architektur muss dafür vorbereitet sein:

1. **Datengetriebene Inhalte:** Gebäude-, Fahrzeug-, Einsatz-, Ausbildungs- und Eventtypen liegen in der Datenbank mit flexiblen JSON-Feldern für Eigenschaften und Fähigkeiten. Neue Fahrzeugtypen oder Einsatzarten brauchen **keinen** neuen Code.
2. **Modulare Backend-Struktur:** klar getrennte Module (`missions`, `vehicles`, `buildings`, `personnel`, `alliances`, `economy`, `routing`, `chat`, `radio`, `admin`, `events`), jedes mit eigener Service-Schicht. Module sprechen über einen **internen Event-Bus** miteinander (z. B. `MissionFinished`, `VehicleArrived`, `CreditsChanged`).
3. **Hooks/Erweiterungspunkte:** Neue Features hängen sich an Events des Event-Busses (z. B. ein späteres Erfolge-System reagiert auf `MissionFinished`), statt bestehenden Code zu ändern.
4. **Regel-Engine für Einsätze:** Anforderungen, Eskalationen und Belohnungen werden aus Vorlagen ausgewertet. Neue Anforderungsarten (z. B. „Wassermenge“, „Spezialausbildung“, „Uhrzeit“) lassen sich als eigene Regel-Klassen ergänzen.
5. **Feature-Flags:** Jedes größere Feature ist per Admin ein- und ausschaltbar, auch für einzelne Testspieler (Beta-Funktionen).
6. **Frontend-Komponenten:** Jedes Panel und jeder Modal-Bereich ist eine eigene Komponente. Neue Panels oder Tabs (z. B. „Wetter“, „Krankenhausbelegung“) lassen sich ergänzen, ohne das Layout umzubauen.
7. **Versionierte API** (`/api/v1/...`) und dokumentierte WebSocket-Events, damit später auch eine App oder Userscripts möglich sind.
8. **Ideen, die später möglich sein sollen** (nicht jetzt bauen, nur ermöglichen): Notrufabfrage mit Sprachausgabe, Wetter-System mit Auswirkung auf Einsätze, echte Schichtpläne, Erfolge/Abzeichen, Ranglisten-Saisons, Anbindung an FiveM (Einsätze aus dem Rollenspiel-Server), Leitstellen-Tisch-Ansicht für mehrere Monitore.

---

---

## 15. Versionsverwaltung: GitHub-Repository (Pflicht)

**Repository:** das GitHub-Repository, das in dieser **Claude-Code-Sitzung** angegeben bzw. ausgecheckt ist (dein aktuelles Arbeitsverzeichnis). Du hast darauf Lese- und Schreibzugriff und arbeitest direkt darin.

Das Repository ist bereits angelegt. Der **gesamte** Projektstand wird dort gespeichert, damit nichts verloren geht. Prüfe zu Beginn mit `git remote -v` und `git status`, dass du im richtigen Repository bist, und nenne mir kurz die Remote-URL.

### 15.1 Arbeitsweise
1. **Zu Beginn:** Repository klonen bzw. den aktuellen Stand holen (`git pull`) und auf dem vorhandenen Stand aufbauen, nicht von vorne anfangen. Ist das Repository leer, die Projektstruktur anlegen und als ersten Commit pushen.
2. **Häufig committen und pushen:** nach jedem abgeschlossenen Teilschritt (z. B. „Datenmodell Fahrzeuge“, „Einsatzfenster Tabs“), mindestens aber am Ende jeder Arbeitssitzung. **Immer pushen**, nicht nur lokal committen.
3. **Commit-Nachrichten** auf Deutsch nach dem Schema `typ(bereich): beschreibung`, z. B. `feat(routing): Fahrzeuge fahren entlang der GraphHopper-Route`, `fix(admin): Credits-Buchung aktualisiert Topbar live`.
4. **Branches:** `main` ist immer lauffähig. Entwicklung pro Phase auf `phase-<n>-<thema>` (z. B. `phase-2-einsatzfenster`), nach Abschluss und Test per Pull Request oder Merge nach `main`.
5. **Tags und Releases:** Jede abgeschlossene Phase bekommt einen Versions-Tag (`v0.1.0`, `v0.2.0` …) und ein **GitHub Release**, an das die fertige Installer-Datei `leitstelle-live-installer-<version>.run` als Asset angehängt wird, mit Changelog-Text.
6. **Du committest und pushst selbst** mit `git` bzw. der `gh`-CLI (Branches anlegen, Pull Requests öffnen, Tags setzen, Releases erstellen und die `.run`-Datei hochladen). Am Ende jedes Arbeitsschritts meldest du mir kurz: Branch, letzter Commit und ob der Push erfolgreich war.
7. **Schlägt ein Push fehl** (z. B. Authentifizierung), brich nicht ab: Melde den Fehler, arbeite lokal committet weiter und gib mir die exakten Befehle, mit denen ich den Push selbst nachholen kann.
8. **Niemals** `git push --force` auf `main`, keine History umschreiben auf geteilten Branches, keine Dateien löschen, ohne vorher zu fragen.

### 15.2 Repository-Struktur
```
leitstelle-live/
├── backend/            # Spring Boot
├── frontend/           # Vite + Vue + Leaflet
├── installer/          # install.sh, Vorlagen (nginx, systemd, cron), Verwaltungsbefehl
├── assets/branding/    # logo.png, favicon.svg, Schriften
├── docs/               # Architektur, API, WebSocket-Events, Admin-Handbuch
├── seed/               # Startdaten (Gebäude-, Fahrzeug-, Einsatz-, Ausbildungsvorlagen als JSON)
├── .github/workflows/  # CI
├── build-release.sh
├── INSTALL.md
├── CHANGELOG.md
├── README.md
└── .gitignore
```

### 15.3 Was NIE ins Repository darf
- Passwörter, Secrets, API-Schlüssel, `.env`-Dateien (nur eine `.env.example` mit Platzhaltern)
- Datenbank-Dumps und Backups
- OSM-Daten (`*.osm.pbf`) und der berechnete Routing-Graph (zu groß, werden vom Installer geladen)
- Build-Artefakte (`node_modules/`, `target/`, `build/`, `dist/`, `*.run`). Die Installer-Datei kommt nur als Release-Asset.

Lege eine passende `.gitignore` an und prüfe vor jedem Commit, dass keine geheimen Daten enthalten sind.

### 15.4 GitHub Actions (CI)
- Bei jedem Push: Backend und Frontend bauen, Tests ausführen, Linting.
- Bei jedem Tag `v*`: `build-release.sh` ausführen und die `.run`-Datei automatisch als Release-Asset hochladen.
- Der Installer bietet zusätzlich an, die neueste Version direkt vom GitHub Release zu laden: `leitstelle-live update --latest`.

---

## 16. Modellwahl in Claude Code

Dieses Projekt wird mit Claude Code gebaut. Nutze die Modelle gezielt nach Aufgabe, um Qualität und Nutzungskontingent auszubalancieren.

### 16.1 Grundregel
- **Hauptsitzung: Claude Opus 5.5.** Sie plant, entscheidet über Architektur und baut alle anspruchsvollen Teile selbst.
- **Routinearbeit an Subagenten mit Claude Sonnet 5.5 delegieren.**
- **Claude Fable 5.2** nur auf meinen ausdrücklichen Wunsch für besonders schwierige Probleme.
- **Haiku** wird für Code in diesem Projekt nicht verwendet. Höchstens für reine Suchaufgaben im Code (Dateien finden), wenn sinnvoll.

### 16.2 Zuordnung
| Aufgabe | Modell |
|---|---|
| Architektur, Datenmodell, Modulgrenzen, Event-Bus | Opus 5.5 |
| Routing-Integration (GraphHopper, Segmentzeiten, Umleitung, Matrix-Abfragen) | Opus 5.5 |
| Echtzeit-Logik (WebSocket, Synchronisation, gleichzeitige Alarmierung, Jobs/Timer, Locking) | Opus 5.5 |
| Spiel-Engine (Einsatzgenerierung, Eskalation, Regel-Engine, Wirtschaft) | Opus 5.5 |
| Installer, Update/Rollback, systemd, Nginx, Sicherheit | Opus 5.5 |
| Admin-Live-Leitstand und Live-Verwaltung (Abschnitt 9.1a–c) | Opus 5.5 |
| Fehlersuche über mehrere Module, Performance-Probleme | Opus 5.5 |
| Code-Review vor jedem Merge nach `main` | Opus 5.5 |
| UI-Panels, Tabellen, Formulare nach klarer Vorgabe | Sonnet 5.5 (Subagent) |
| Seed-Daten (Fahrzeug-, Gebäude-, Einsatz-, Ausbildungsvorlagen als JSON) | Sonnet 5.5 (Subagent) |
| Admin-CRUD-Seiten nach bestehendem Muster | Sonnet 5.5 (Subagent) |
| Tests für bestehende Logik schreiben | Sonnet 5.5 (Subagent) |
| Dokumentation, README, CHANGELOG, Kommentare | Sonnet 5.5 (Subagent) |
| Kleinere, klar abgegrenzte Bugfixes | Sonnet 5.5 (Subagent) |

**Faustregel:** Muss erst entschieden werden, *wie* etwas funktionieren soll, oder hängen mehrere Systeme davon ab, dann Opus. Ist das Muster schon da und es muss nur nach Vorgabe umgesetzt werden, dann Sonnet.

### 16.3 Subagenten im Repository anlegen
Lege in Phase 1 diese Subagent-Definitionen unter `.claude/agents/` an und committe sie mit:

`.claude/agents/ui-builder.md`
```markdown
---
name: ui-builder
description: Baut Frontend-Komponenten (Panels, Tabellen, Formulare, Tabs) nach vorhandener Spezifikation und bestehenden Mustern in frontend/. Keine Architekturentscheidungen.
model: sonnet
---
Du baust Vue-3-Komponenten für Leitstelle-Live nach der Spezifikation in docs/ und dem bestehenden Stil (CSS-Variablen, dunkles Theme, Branding Abschnitt 0.1). Halte dich an vorhandene Komponenten als Vorlage. Ändere keine Backend-APIs. Melde Unklarheiten zurück, statt Entscheidungen zu treffen.
```

`.claude/agents/content-seeder.md`
```markdown
---
name: content-seeder
description: Erstellt und erweitert Seed-Daten (Fahrzeug-, Gebäude-, Einsatz-, Ausbildungsvorlagen) als JSON in seed/ nach dem vorhandenen Schema.
model: sonnet
---
Du erstellst Spielinhalte als JSON nach dem Schema in seed/schema/. Alle Texte formulierst du eigenständig neu (keine Übernahme fremder Texte). Prüfe jede Datei gegen das Schema.
```

`.claude/agents/admin-crud.md`
```markdown
---
name: admin-crud
description: Baut Admin-Verwaltungsseiten (Listen, Detailansichten, Formulare) nach dem bestehenden Admin-Muster, inklusive Audit-Log-Eintrag.
model: sonnet
---
Du baust Admin-Seiten nach dem bestehenden Muster in frontend/src/admin und backend/.../admin. Jede schreibende Aktion prüft Rechte serverseitig, schreibt ins Audit-Log und sendet ein Live-Update per WebSocket.
```

`.claude/agents/test-writer.md`
```markdown
---
name: test-writer
description: Schreibt Unit- und Integrationstests für bestehenden Code (Backend JUnit, Frontend Vitest). Ändert keinen Produktivcode außer bei offensichtlichen Bugs, die gemeldet werden.
model: sonnet
---
Du schreibst Tests für vorhandenen Code. Wenn ein Test einen Bug aufdeckt, melde ihn mit Datei und Zeile, statt den Produktivcode umzubauen.
```

`.claude/agents/docs-writer.md`
```markdown
---
name: docs-writer
description: Pflegt README, INSTALL.md, CHANGELOG.md und docs/ (API, WebSocket-Events, Admin-Handbuch) auf Deutsch.
model: sonnet
---
Du hältst die Dokumentation auf Deutsch aktuell und konsistent mit dem Code.
```

`.claude/agents/reviewer.md`
```markdown
---
name: reviewer
description: Prüft Änderungen vor dem Merge nach main auf Fehler, Sicherheitslücken, fehlende Live-Updates, fehlendes Straßenrouting und Verstöße gegen die Architektur.
model: opus
---
Du prüfst den Diff eines Branches gegen die Spezifikation. Achte besonders auf: serverseitige Validierung, Rechteprüfung, Audit-Log bei Admin-Aktionen, WebSocket-Updates, Routing über Straßen, keine Secrets im Repo, Migrationen vorhanden. Liefere eine priorisierte Liste mit Datei und Zeile.
```

### 16.4 Ablauf in der Praxis
1. Opus plant die Aufgabe, legt Schnittstellen, Datenmodell und das erste Beispiel einer Komponente oder Seite selbst an (das „Muster“).
2. Routine-Umsetzung nach diesem Muster geht an den passenden Sonnet-Subagenten, mit klarer Aufgabenbeschreibung und den betroffenen Dateien.
3. Opus prüft das Ergebnis, integriert es und lässt vor jedem Merge nach `main` den `reviewer` laufen.
4. Wenn ich in der Hauptsitzung auf ein anderes Modell wechseln sollte (z. B. für eine lange Phase reiner UI-Arbeit auf Sonnet 5.5 oder für ein sehr schweres Problem auf Fable 5.2), **sag mir das ausdrücklich** mit dem Befehl, z. B.: „Empfehlung: jetzt `/model sonnet` für die restlichen UI-Arbeiten in Phase 2.“ Du kannst das Modell der Hauptsitzung nicht selbst umstellen.

---

**Starte jetzt mit Phase 1.** Liefere zuerst eine kurze Architekturübersicht (Komponenten und Datenfluss), dann den vollständigen Code, `build-release.sh`, den Installer nach Abschnitt 13 und die `INSTALL.md`. Speichere alles im GitHub-Repository nach Abschnitt 15 (erster Commit, Push, Branch `phase-1-grundgeruest`).
