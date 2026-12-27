# Konzept: neue Organisationen

Bundeswehr zuerst, dann Bundespolizei, danach Zoll, Kampfmittelräumdienst, Abschleppdienst, Notfallseelsorge und Betreuungszug.
Alle Preise, Zeiten und Mengen sind Startwerte und im Admin-Panel änderbar.

## 1. Grundregeln für alle

1. **Jede Organisation spielt sich anders.** Keine ist nur eine Feuerwehr in anderer Farbe. Die Besonderheit steht jeweils am Anfang des Abschnitts.
2. **Niemand muss.** Wer keine Kaserne baut, bekommt keinen Einsatz, der eine braucht. Bestehende Einsätze bleiben ohne die neuen Organisationen lösbar.
3. **Alles, was andere Organisationen haben, gibt es auch hier:** Gebäude, Erweiterungen, Fahrzeuge, eigene Schule mit allen nötigen Lehrgängen, Einsätze, Funkrufnamen, Lagemeldungen, AAO-Vorschläge, Missionen, Statistik, Grafikpacks, Filter in Kaufmenü und Alarmfenster, Disponenten, Bereitstellungsraum, Verbandshilfe, Verwaltung im Admin-Panel.
4. **Einsätze entstehen an passenden echten Orten.** Dafür kommen neue Ortsarten dazu (Kaserne, Übungsplatz, Militärflugplatz, Grenzübergang). Namen militärischer Orte zeigt das Spiel nie an, nur „Übungsplatz“ oder „Kaserne“.
5. **Eigene Zeichnungen und Texte**, keine echten Hoheitszeichen oder Wappen.

---

## 2. Bundeswehr

### 2.1 Die Idee

Die Bundeswehr ist die **schwere Hilfe im Hintergrund**: Sie kommt später als alle anderen, bringt dafür Gerät mit, das sonst niemand hat. Rechtlich ist das Amtshilfe nach Artikel 35 des Grundgesetzes: Zivile Stellen fordern an, wenn ihre eigenen Mittel nicht reichen.

- **Keine Gefechte, keine Waffeneinsätze.** Es geht um Hochwasser, Waldbrand, Räumen, Brücken, Suche, Transport und Verletzte.
- **Keine Polizeiaufgaben.** Feldjäger sichern Militärgelände und begleiten Kolonnen, sie ersetzen keine Streife.

### 2.2 Was sie besonders macht

**a) Antrag auf Amtshilfe**

| Lage | Wartezeit bis zum Ausrücken |
|---|---|
| Eigene Einsätze (Kaserne, Übungsplatz, Konvoi) | keine |
| Rettungshubschrauber (SAR) | keine |
| Großschadenslagen, Verbands- und globale Lagen | 1 Minute |
| Alle anderen zivilen Einsätze | 5 Minuten |
| dasselbe mit „Verbindungskommando“ | 2 Minuten |

- Der Antrag läuft von selbst, sobald man das erste Bundeswehrfahrzeug alarmiert. Es gibt nichts auszufüllen und er wird immer genehmigt.
- Er gilt für den ganzen Einsatz: Wer später nachalarmiert, wartet nicht noch einmal. Bei freigegebenen Einsätzen gilt er für alle Mitspieler.
- Im Einsatzfenster steht „Amtshilfe beantragt, noch 3:20“, danach „Amtshilfe genehmigt“.

**b) Fahren ohne Blaulicht, schneller mit Feldjägern**

- Lkw, Pionier- und Transportfahrzeuge fahren ohne Blaulicht, also mit normalem Tempo. Blaulicht haben nur Feldjäger, Sanitäter, Bundeswehrfeuerwehr und Kampfmittelabwehr.
- **Kolonne:** Fahren mindestens drei Fahrzeuge derselben Kaserne und ein Feldjäger-Fahrzeug gemeinsam los, begleitet er sie. Die Kolonne bleibt zusammen und ist 25 % schneller. Auf der Karte fährt sie sichtbar hintereinander.

**c) Panzer fahren nicht selbst**

- Berge-, Pionier- und Brückenlegepanzer werden auf einen **Schwerlasttransporter** verladen, wie ein Abrollbehälter auf das Wechselladerfahrzeug.
- Am Einsatzort kann man sie abladen. Der Transporter ist dann frei und holt den nächsten. Später holt man den Panzer mit einem Klick darauf wieder ab.
- Das baut direkt auf „Abrollbehälter absetzen“ aus 0.64.0 auf.

**d) Bereitschaft statt Dauerbetrieb**

- Von jeder Kaserne steht ein Teil in **Sofortbereitschaft** (Start: 6 Fahrzeuge, einstellbar bis zur Hälfte aller Fahrzeuge). Sie rücken nach 1 bis 2 Minuten aus.
- Der Rest braucht 5 bis 8 Minuten. Man entscheidet also vorher, was schnell da sein soll.
- Die Wartezeit für den Antrag läuft gleichzeitig, sie kommt nicht oben drauf.

### 2.3 Gebäude

| Gebäude | Kosten | Bauzeit | Voraussetzung | Zweck |
|---|---:|---:|---|---|
| **Kaserne** | 150.000 | 2 h | 4 andere Gebäude | Hauptstandort, wird mit Einheiten ausgebaut |
| **SAR-Kommando** | 240.000 | 2 h | 5 andere Gebäude | Rettungs- und Transporthubschrauber |
| **Heimatschutzstützpunkt** | 60.000 | 45 min | eine Kaserne | Reservisten, läuft wie eine Wache mit Ehrenamtlichen |
| **Bundeswehrkrankenhaus** | 350.000 | 6 h | eine Kaserne | Krankenhaus mit allen Fachabteilungen, nimmt auch zivile Patienten |
| **Ausbildungszentrum** | 120.000 | 1 h | eine Kaserne | Schule für alle Lehrgänge der Bundeswehr |

Die Kaserne hat zu Beginn 4 Stellplätze, 20 Soldaten und ein Startfahrzeug nach Wahl: „Wolf“ oder Lkw 5 t. Der **Gebäudekomplex** mit 15 Stellplätzen gilt auch hier. Das Einsatzgebiet ist deutlich größer als bei einer Feuerwache und lässt sich wie beim THW in fünf Stufen ausbauen.

### 2.4 Einheiten (Erweiterungen der Kaserne)

| Einheit | Kosten | Bauzeit | Bringt |
|---|---:|---:|---|
| **Verbindungskommando** | 40.000 | 1 h | schnellerer Antrag, Führungsfahrzeug |
| **Pionierzug** | 60.000 | 2 h | Bagger, Radlader, Boote, Sandsäcke |
| **Schwerer Pionierzug** | 140.000 | 4 h | Schwerlasttransporter, Berge- und Pionierpanzer (braucht Pionierzug) |
| **Brückenzug** | 160.000 | 5 h | Faltschwimmbrücke, Amphibien, Brückenlegepanzer (braucht Pionierzug) |
| **Sanitätszug** | 70.000 | 2 h | Krankenwagen, Notarzt, mobile Behandlungsstelle |
| **ABC-Abwehrzug** | 110.000 | 3 h | Spüren, Messen, Dekontaminieren |
| **Transportzug** | 50.000 | 1,5 h | Lkw, Mannschaft, Sandsäcke, Evakuierung |
| **Versorgungszug** | 60.000 | 2 h | Feldküche, Trinkwasser, Kraftstoff, Strom, Zelte |
| **Feldjäger** | 55.000 | 1,5 h | Kolonnen begleiten, Militärgelände sichern |
| **Kampfmittelabwehr** | 120.000 | 3 h | Munitionsfunde auf Militärgelände |
| **Bundeswehrfeuerwehr** | 80.000 | 2 h | Feuerwehr für Übungsplatz und Militärflugplatz |
| **Aufklärungstrupp** | 45.000 | 1,5 h | Drohnen und Wärmebild für die Suche |

Am SAR-Kommando:

| Erweiterung | Kosten | Bauzeit | Bringt |
|---|---:|---:|---|
| **Transporthubschrauber** | 200.000 | 5 h | mittlerer und schwerer Transporthubschrauber |
| **Löschflug** | 90.000 | 3 h | Außenlastbehälter für Löschwasser (braucht Transporthubschrauber) |
| **SAR See** | 150.000 | 4 h | Marinehubschrauber, nur an der Küste |

### 2.5 Fahrzeuge

| Fahrzeug | Besatzung | Kosten | Einheit | Aufgabe |
|---|---|---:|---|---|
| Geländewagen „Wolf“ | 1–4 | 7.000 | Kaserne | Erkundung, Führung vor Ort |
| Lkw 5 t gl | 1–2 | 12.000 | Kaserne | Transport, zieht Anhänger |
| Mannschafts-Lkw | 2–20 | 16.000 | Kaserne | viele Hände auf einmal |
| Führungsfahrzeug Verbindungskommando | 2–4 | 20.000 | Verbindungskommando | Führung bei Großlagen |
| Pionier-Lkw mit Ladekran | 2–3 | 28.000 | Pionierzug | Material, Sandsäcke |
| Radlader (auf Tieflader) | 2 | 38.000 | Pionierzug | Räumen |
| Feldarbeitsgerät (Bagger) | 2 | 42.000 | Pionierzug | Graben, Schneisen |
| Schwerlasttransporter | 2 | 65.000 | Schwerer Pionierzug | trägt genau einen Panzer |
| Faltschwimmbrücken-Lkw | 2–3 | 48.000 | Brückenzug | Brücke oder Fähre, mehrere ergeben mehr Länge |
| Amphibie | 3 | 130.000 | Brückenzug | Fähre für Fahrzeuge und Menschen |
| Krankenkraftwagen | 2–3 | 22.000 | Sanitätszug | transportiert Patienten |
| Beweglicher Arzttrupp | 3 | 38.000 | Sanitätszug | Notarzt |
| Großraum-Krankenkraftwagen | 2–4 | 80.000 | Sanitätszug | viele Verletzte |
| Gerätewagen Behandlungsstelle | 3–6 | 50.000 | Sanitätszug | Behandlungsplatz |
| ABC-Spürfahrzeug | 3–4 | 85.000 | ABC-Abwehrzug | Messen und Spüren |
| Dekontaminationsfahrzeug | 3 | 60.000 | ABC-Abwehrzug | Personen und Fahrzeuge |
| Lkw 15 t mit Wechselpritsche | 1–2 | 24.000 | Transportzug | große Mengen |
| Bus | 1–2 | 30.000 | Transportzug | Evakuierung, bis 40 Personen |
| Tankwagen Kraftstoff | 2 | 32.000 | Versorgungszug | hält lange Lagen am Laufen |
| Tankwagen Trinkwasser | 2 | 28.000 | Versorgungszug | Ausfall der Wasserversorgung |
| Feldjäger-Streifenwagen | 2–3 | 14.000 | Feldjäger | Absichern, Kolonne führen |
| Feldjäger-Mannschaftswagen | 3–9 | 18.000 | Feldjäger | größere Absperrungen |
| Fahrzeug Kampfmittelabwehr | 3–5 | 70.000 | Kampfmittelabwehr | Entschärfen, mit Roboter |
| Feuerlösch-Kfz Gebäude | 3–6 | 38.000 | Bundeswehrfeuerwehr | Löschfahrzeug |
| Feuerlösch-Kfz Waldbrand | 3 | 45.000 | Bundeswehrfeuerwehr | geländegängig, viel Wasser |
| Flugfeldlöschfahrzeug | 2–3 | 120.000 | Bundeswehrfeuerwehr | Militärflugplatz |
| Drohnentrupp-Fahrzeug | 2–4 | 34.000 | Aufklärungstrupp | Suche aus der Luft |
| Rettungshubschrauber SAR | 3–4 | 190.000 | SAR-Kommando | Suche, Winde, Notfälle |
| Mittlerer Transporthubschrauber | 3–4 | 320.000 | Transporthubschrauber | Evakuierung, Material |
| Schwerer Transporthubschrauber | 3–5 | 450.000 | Transporthubschrauber | Lasten, mit Behälter 5.000 l Löschwasser |
| Marinehubschrauber | 4 | 380.000 | SAR See | Seenotfälle |

**Auf dem Schwerlasttransporter:** Bergepanzer (150.000), Pionierpanzer (170.000), Brückenlegepanzer (190.000).
**Anhänger:** Feldküche (12.000), Stromerzeuger (15.000), Trinkwasseraufbereitung (35.000), Sturmboot (14.000), Zelte für 50 Personen (10.000).
**Am schweren Hubschrauber:** Löschwasserbehälter (40.000).

### 2.6 Lehrgänge

Alle am Ausbildungszentrum: Pionier, Pionierpanzer, Brückenbau und Fähren, Einsatzsanitäter, ABC-Abwehr, Feldjäger, Kampfmittelabwehr, Flugdienst SAR, Lastenflug, Windenrettung, Schwertransport, Führung Amtshilfe. Notarzt, Notfallsanitäter, Atemschutz, Drohne und Verpflegung gibt es dort ebenfalls, damit niemand eine fremde Schule braucht.

### 2.7 Einsätze (Ziel: 100)

| Gruppe | Anzahl | Beispiele |
|---|---:|---|
| Eigene Einsätze auf Militärgelände | 25 | Brand auf dem Übungsplatz, Fahrzeug überschlagen, Verletzter bei einer Übung, Munitionsfund, Notlandung |
| Straße und Konvoi | 10 | Panzertransporter liegengeblieben, Unfall in der Kolonne, Ladung verrutscht |
| Hochwasser und Sturm | 20 | Deich sichern, Ort abgeschnitten, Behelfsbrücke, Trümmer nach Tornado |
| Waldbrand | 10 | Löschflug, Schneise mit Pionierpanzer, brennender Wald mit Munition im Boden |
| Suche und Rettung | 15 | vermisstes Kleinflugzeug, Vermisste im Watt oder Gebirge, Notfunksignal |
| Sanität | 10 | viele Verletzte, Verlegung aus einem ausgefallenen Krankenhaus |
| Versorgung | 10 | Stromausfall in einem Stadtteil, kein Trinkwasser, eingeschneite Autobahn |

- **Vermisstes Flugzeug:** Man kennt anfangs nur ein Suchgebiet. Hubschrauber, Drohnen und Suchtrupps verkleinern es, erst danach steht der genaue Einsatzort auf der Karte.
- **Ausweitung:** Laufende Einsätze von Feuerwehr und THW können zur Amtshilfe werden („Der Deich weicht auf, Sandsäcke reichen nicht mehr“), aber nur bei Spielern mit passender Einheit in Reichweite.
- **Neue Großlagen:** 15 Großschadenslagen mit Bundeswehr. In einem Verbund genügt es, wenn ein Mitglied eine Kaserne hat.

### 2.8 Zusammenspiel

| Mit | Wie |
|---|---|
| THW | Radlader, Stromerzeuger und Pumpen zählen in Amtshilfe-Einsätzen gegenseitig, bei eigenen THW-Einsätzen nicht |
| Rettungsdienst | Krankenkraftwagen zählen bei vielen Verletzten als Transportmittel, im normalen Notfall nicht |
| Luftrettung | SAR-Hubschrauber hilft als Rettungshubschrauber aus, wenn kein ziviler frei ist |
| Feuerwehr | Bundeswehrfeuerwehr löscht auf Militärgelände allein, außerhalb zählt sie als Löschfahrzeug |
| Kampfmittelräumdienst | Fliegerbomben in Städten sind Sache des Räumdienstes, Munition auf Militärgelände Sache der Bundeswehr |
| Leitstellen | Kasernen werden einer Leitstelle zugeordnet, Disponenten stellen den Antrag selbst |

### 2.9 Darstellung

- Eigene Farbe: gedecktes Oliv, passend zum Grau und Rot der Oberfläche. Fahrzeuge oliv, Feldjäger und Sanitäter mit klar erkennbarer Beschriftung.
- Funkrufnamen: „Pionier Musterstadt 21“, „Feldjäger Musterstadt 11“, „SAR Musterstadt 1“. Im Admin-Panel änderbar.

---

## 3. Bundespolizei

### 3.1 Die Idee

Die Bundespolizei ist **an Orte gebunden**: Bahn, Flughafen, Grenze und Küste. Sie arbeitet neben der Landespolizei, nicht an ihrer Stelle.

- **Zuständigkeit:** Einsätze an Bahnhof, Gleis, Flughafen und Grenze gehören ihr. Die Landespolizei darf dort als Erste eingreifen und zählt für die Hälfte des Bedarfs. Wer keine Bundespolizei hat, bekommt dort weiter die normalen Polizeieinsätze.
- **Bahnstrecke sperren:** Bei Personen oder Gegenständen im Gleis muss erst die Strecke gesperrt werden. Das erledigt der erste Streifenwagen vor Ort in 1 bis 3 Minuten. Vorher dürfen Feuerwehr und Rettungsdienst nicht mit der Arbeit beginnen.
- **Kontrollstelle:** Man stellt an einer Straße nahe der Grenze eine Kontrollstelle auf (2 bis 6 Fahrzeuge, 30 bis 120 Minuten). Sie meldet von selbst Funde, die zu kleinen Einsätzen werden: gesuchte Person, gefälschte Papiere, gestohlenes Auto, Schleusung. Der Zoll nutzt dieselbe Funktion.

### 3.2 Gebäude und Erweiterungen

| Gebäude | Kosten | Erweiterungen |
|---|---:|---|
| **Bundespolizeirevier** | 60.000 | Bahnpolizei, Flughafendienst, Grenzfahndung, Diensthunde, Entschärfer, Ermittlungen, Gewahrsam |
| **Bundesbereitschaftspolizei** | 90.000 | Wasserwerfer, Beweissicherung und Festnahme, Technischer Zug |
| **Fliegerstaffel der Bundespolizei** | 240.000 | zweiter Hubschrauber, Transporthubschrauber |
| **Bundespolizei See** (nur Küste) | 120.000 | zweites Boot |
| **Bundespolizeiakademie** | 115.000 | Lehrsäle |

### 3.3 Fahrzeuge

Streifenwagen, Zivilstreife, Halbgruppenwagen für Bahnhöfe, Hundewagen, Entschärferfahrzeug mit Roboter, Lichtbildwagen, Kontrollstellenfahrzeug, Gefangenentransporter, Gruppenwagen, Führungskraftwagen, Wasserwerfer, geschütztes Fahrzeug für Flughäfen, Bahn-Einsatzfahrzeug, Hubschrauber (leicht und schwer), Kontrollboot auf Anhänger.

### 3.4 Lehrgänge und Einsätze

- **Lehrgänge:** Bahnpolizei, Luftsicherheit, Grenzfahndung, Dokumentenprüfung, Entschärfer, Diensthund, Beweissicherung und Festnahme, Flugdienst, Bootsdienst.
- **Einsätze (Ziel: 100):** Bahn 40, Flughafen 20, Grenze 20, Küste 8, Großveranstaltungen und Fußball-Sonderzüge 12. Beispiele: herrenloser Koffer, Personen im Gleis, Kabeldiebstahl, Schlägerei im Zug, Drohne über dem Flughafen, randalierender Fluggast, Schleuserfahrzeug, Hafenkontrolle.

---

## 4. Die fünf weiteren Organisationen

| Organisation | Besonderheit | Gebäude | Fahrzeuge | Einsätze |
|---|---|---|---|---:|
| **Zoll** | Kontrollstellen wie bei der Bundespolizei. Beschlagnahmtes bringt eine kleine Prämie | Zollamt mit Zollhunden, Zollfahndung, Kontrolleinheit | Streifenwagen, Zivilwagen, Hundewagen, Röntgenwagen | 30 |
| **Kampfmittelräumdienst** | Bombenfund in festen Schritten: sichern, Sperrkreis räumen, entschärfen oder sprengen, Rückkehr | Räumdienst-Stützpunkt | Einsatzwagen, Bergungsfahrzeug mit Bagger, Transportfahrzeug, Sondierfahrzeug | 20 |
| **Abschleppdienst** | Fährt zuletzt: Nach dem Unfall räumt er die Fahrbahn. Ohne ihn endet der Einsatz wie bisher, mit ihm gibt es zusätzliche Credits | Betriebshof mit Schwerlast-Abteilung | Pannenwagen, Abschleppwagen, Bergekran, Lkw-Abschlepper | 25 |
| **Notfallseelsorge und Krisenintervention** | Ehrenamtlich, kein Blaulicht. Betreut Angehörige und Einsatzkräfte, der Einsatz bringt danach mehr Credits | Erweiterung an Rettungswache, SEG-Standort und Feuerwache | Einsatzwagen, Betreuungsbus | 20 |
| **Betreuungszug** | Versorgt Unverletzte: Bei Evakuierungen entsteht eine Betreuungsstelle mit Plätzen, Essen und Betten | Erweiterung am SEG-Standort | Führungswagen, Betreuungs-Lkw, Küchen-Lkw, zwei Mannschaftswagen, alarmierbar als Zug mit einem Klick | 25 |

Bei allen gilt: Fehlt die Organisation, bleibt der Einsatz trotzdem lösbar.

---

## 5. Verwaltung im Admin-Panel

- Jede Organisation einzeln an- und ausschaltbar. Beim Ausschalten bleiben Gebäude und Fahrzeuge stehen, es kommen nur keine neuen Einsätze und Käufe mehr.
- Einstellbar: Wartezeiten der Amtshilfe, Tempo der Kolonne, Größe der Sofortbereitschaft, Dauer und Fundhäufigkeit der Kontrollstellen, Prämien, Zeiten für Streckensperrung und Bombenentschärfung.
- Gebäude, Einheiten, Fahrzeuge, Lehrgänge, Einsätze und Funkrufnamen wie gewohnt unter „Inhalte“.

## 6. Technische Grundlage

- Neue Kennungen: `bundeswehr`, `federal-police`, `customs`, `eod`, `towing`. Notfallseelsorge und Betreuungszug gehören zu `ems`.
- Heute stehen die Organisationen an mehreren Stellen fest im Code (`RequirementRules`, `CallsignService`, `QuestPlan`, `types.ts`, `vehicles.ts`, `MissionDialog.vue`, `StationPanel.vue`, `aao.ts`, `voices.json`). Zuerst wird daraus **eine** Liste, danach ist jede weitere Organisation fast nur noch Inhalt.
- Wiederverwendet werden: Ausrücken (`Turnout`) für Antrag und Bereitschaft, Trägerfahrzeug und Absetzen (0.64.0) für Panzer, Erweiterungen, Ehrenamt für Reservisten, Großraumfahrzeuge für Busse, Einsatzgebiet-Stufen vom THW.
- Wirklich neu: Amtshilfe-Status je Einsatz, Kolonne, Suchgebiet, Kontrollstelle, Streckensperrung, Ablauf der Bombenentschärfung.
- Fahrzeuge am Boden fahren weiter nur auf echten Straßen. Hubschrauber fliegen direkt.
- Neue Ortsarten werden für alle Organisationen auf einmal eingelesen, damit das nur ein Update länger dauert.

## 7. Reihenfolge

Die Einsatzzahlen in diesem Konzept waren der erste Plan. In 0.64.0 bekommt jede neue Organisation 300 Einsätze, die Bundeswehr dazu 15 Großlagen.

| Schritt | Inhalt |
|---|---|
| 1 | Abrollbehälter absetzen und abholen (0.64.0), Grundlage für die Panzer |
| 2 | **Bundeswehr I:** gemeinsame Organisationsliste, neue Ortsarten, Kaserne, Amtshilfe, Verbindungskommando, Pionier-, Transport- und Sanitätszug, Feldjäger mit Kolonne, Ausbildungszentrum, 40 Einsätze |
| 3 | **Bundeswehr II:** SAR-Kommando mit Suchgebiet, Transporthubschrauber, Löschflug, schwere Pioniere mit Panzern, Brückenzug, 35 Einsätze |
| 4 | **Bundeswehr III:** ABC-Abwehr, Versorgung, Kampfmittelabwehr, Bundeswehrfeuerwehr, Aufklärung, Heimatschutz, Krankenhaus, 25 Einsätze, 15 Großlagen |
| 5 | **Bundespolizei**, vollständig |
| 6 | Zoll und Kampfmittelräumdienst |
| 7 | Abschleppdienst, Notfallseelsorge, Betreuungszug |

Die Tabelle zeigt die Baureihenfolge. Auf Wunsch kommen alle Schritte zusammen in einem Update, 0.64.0.

## 8. Quellen zum Vorbild

- [Bundeswehr: Amtshilfe](https://www.bundeswehr.de/de/organisation/operatives-fuehrungskommando-der-bundeswehr/auftrag-und-aufgaben/amtshilfe)
- [Bundeswehr: Landeskommandos](https://www.bundeswehr.de/de/organisation/operatives-fuehrungskommando-der-bundeswehr/landeskommando)
- [Bundeswehr: Leitstelle des Such- und Rettungsdienstes](https://www.bundeswehr.de/de/organisation/heer/struktur/division-schnelle-kraefte/kommando-hubschrauber/leitstelle-des-such-und-rettungsdienstes-der-bundeswehr)
- [Bundeswehr: Löscheinsätze der Luftwaffe](https://www.bundeswehr.de/de/organisation/luftwaffe/aktuelles/loescheinsaetze-amtshilfe-luftwaffe-5961790)
- [Bundespolizeigesetz](https://www.gesetze-im-internet.de/bpolg/BPolG.pdf)
- [bpb: Bundespolizei](https://www.bpb.de/themen/innere-sicherheit/dossier-innere-sicherheit/577690/bundespolizei/)

Vereinfacht gegenüber Abschnitt 2.8: Radlader, Stromerzeuger, Küchen, Dekon, Drohnen und Löschfahrzeuge der Bundeswehr zählen überall mit, sobald die Amtshilfe genehmigt ist.

Einheiten, Preise, Zeiten und Zahlen im Spiel sind frei gewählt und dem Spielgefühl angepasst.
