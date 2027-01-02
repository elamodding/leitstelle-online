# Changelog

## 0.155.0

Du kannst Fahrzeuge jetzt voralarmieren. Die Besatzung macht sich schon fertig und fährt beim Alarm sofort los.

Stand 2027-01-02.

### Für Spieler

- **Voralarm:** Ahnst du, dass gleich mehr Kräfte nötig werden, schickst du die Besatzung schon vorher ans Fahrzeug. Kommt dann der Alarm, entfällt die Ausrückzeit. Alarmierst du mitten in der Vorbereitung, zählt nur noch der Rest. Der Wechsellader zieht seinen Abrollbehälter trotzdem erst beim Alarm auf
- **Höchstens 15 Minuten:** So lange wartet die Besatzung, dann endet der Voralarm von selbst. Verlängern kannst du ihn nicht, danach aber neu auslösen. Mit „Voralarm aufheben“ beendest du ihn vorher
- **Wo du ihn findest:** Im Alarmierungsfenster steht „Voralarmieren“ neben „Alarmieren“ und gilt für die ausgewählten Fahrzeuge. Den Knopf gibt es auch im Fenster jedes Fahrzeugs, und in der Wache voralarmierst du unter „Fahrzeuge“ alle auf einmal. Das Fahrzeug muss im Status 2 auf der Wache stehen
- **Immer im Blick:** In der Wachenliste, in der Wache und im Alarmierungsfenster steht neben dem Fahrzeug, wie viele Minuten der Voralarm noch läuft. Die Fahrzeiten im Alarmierungsfenster rechnen ihn schon mit
- **Ehrenamtliche Wachen:** Hier bringt der Voralarm am meisten. Die Leute fahren schon zur Wache. Steht die Besatzung beim Alarm bereit, sind alle da, die gerade frei sind, statt nur ein Teil. Das gilt dann auch für die anderen Fahrzeuge der Wache, die du im selben Zug alarmierst
- **Disponenten:** Voralarmierte Fahrzeuge halten sie für dich frei. Läuft der Voralarm ab, schicken sie die Fahrzeuge wieder wie gewohnt

## 0.154.0

Die Luftrettung bekommt den Intensivtransporthubschrauber (ITH), auch mit Winde, und die Medizinische Task Force im Ortsverband Rettungsdienst ihren eigenen MTW.

Stand 2027-01-02.

### Für Spieler

- **ITH:** Der Intensivtransporthubschrauber fliegt schwer kranke Patienten von einer Klinik in die nächste. Er kostet 260.000 Credits, steht auf der Luftrettungsstation und braucht drei Leute an Bord, darunter je jemanden mit den Lehrgängen „Luftrettung“, „Notarzt“ und „Intensivtransport“. Er übernimmt auch alle Einsätze für RTH und ITW, du kannst ihn also für beides einsetzen
- **ITH mit Winde:** Er kann alles, was der ITH kann, und holt Patienten zusätzlich mit der Winde, wo niemand landen kann. Er kostet 320.000 Credits. Nötig sind die Erweiterung „Windenrettung“, vier Leute und zusätzlich der Lehrgang „Windenrettung“. RTH und ITH mit Winde teilen sich den Stellplatz dieser Erweiterung, für beide zusammen brauchst du einen weiteren freien Stellplatz
- **15 Einsätze für den ITH:** Zum Beispiel ein Lungenversagen, das in ein Zentrum mit künstlicher Lunge muss, ein Riss der Hauptschlagader oder ein Taucher, der in die Druckkammer soll. Fünf davon schafft nur der ITH mit Winde, etwa wenn das Hochwasser den Landeplatz einer Klinik überflutet hat. Landen kann der Hubschrauber nur an einem Krankenhaus mit Landeplatz. Fehlt der überall, alarmierst du bei einer Verlegung einen ITW nach, bei den übrigen Einsätzen reicht ein RTW, und der übernimmt den Patienten. Deine Disponenten denken von selbst daran
- **MTW der Medizinischen Task Force:** Beim DRK und den anderen Hilfsorganisationen fehlte der Task Force bisher ein Fahrzeug für die Mannschaft. Der MTW MedTF kostet 12.000 Credits, nimmt bis zu neun Leute mit und braucht keinen Lehrgang. Du kaufst ihn im Ortsverband Rettungsdienst mit der Erweiterung „Medizinische Task Force“, ein eigener Stellplatz ist dabei. Hast du die Erweiterung schon, kommt der Platz von selbst dazu
- **Sechs Einsätze für den MTW MedTF:** Die Mannschaft löst Helfer am Behandlungsplatz ab, trägt Bewohner aus einem Pflegeheim ohne Aufzug oder versorgt eine Notunterkunft. Ein Einsatz entsteht erst, wenn deine Wachen alles dafür haben
- **Echte Wache übernehmen:** In eingefügten Listen erkennt das Spiel jetzt ITH, ITH und RTH mit Winde und die Fahrzeuge der Medizinischen Task Force, zum Beispiel „MTW MTF“, „KTW MTF“ oder „KdoW MTF“. Steht nur „MTF“ da, bleibt es ein gewöhnliches Mannschaftstransportfahrzeug. Listen vom DRK mit vielen solchen Fahrzeugen hielt das Spiel manchmal für ein Feuerwehrtechnisches Zentrum, das passiert nicht mehr

## 0.153.1

Das Verknüpfen mit Discord klappt zuverlässiger, und der Bot sagt dir jetzt genau, warum er einen Code nicht annimmt.

Stand 2027-01-02.

### Für Spieler

- **Code gilt länger:** Der Code zum Verknüpfen gilt jetzt 30 statt 10 Minuten. Lädst du das Spiel neu oder öffnest es in einem zweiten Fenster, bekommst du mit „Code holen“ denselben Code wieder. Bisher kam ein neuer, und der, den du gerade eingeben wolltest, war ungültig. Nur der Knopf „Neuer Code“ ersetzt ihn noch
- **Der Bot nennt den Grund:** Statt nur „stimmt nicht oder ist abgelaufen“ erfährst du, ob der Code abgelaufen ist, ob dein Konto schon verknüpft ist oder ob du einen anderen Code eingegeben hast. Wochencode, Creator-Code und der Code für das Stream Deck gehen zum Verknüpfen nicht, der Bot erkennt sie und sagt dir, wo du den richtigen bekommst
- **Eingabe auf Discord:** Das Feld hinter „Code eingeben“ schneidet längere Eingaben nicht mehr ab. Hast du aus Versehen Wörter wie „Code:“ mit kopiert, findet der Bot den Code trotzdem
- **Knopf „Kopieren“:** Auch in den Einstellungen unter „Konto“ und im Hinweis auf unseren Discord kopierst du den Code jetzt mit einem Druck

## 0.153.0

Die Wasserrettungswache bekommt MTW, KdoW, ELW und ein Luftkissenboot, und „Echte Wache übernehmen“ erkennt jetzt auch Boote, von denen in der Liste nur der Name steht.

Stand 2027-01-02.

### Für Spieler

- **MTW der Wasserrettung:** Der MTW WR kostet 8.000 Credits, nimmt bis zu neun Leute mit und zieht jedes Boot der Wache. Eine kleine Wasserrettungswache braucht damit keinen Gerätewagen mehr, um mit einem Boot auszurücken
- **KdoW und ELW der Wasserrettung:** Der KdoW WR kostet 7.000 Credits, der ELW WR 20.000. Beide führen Einsätze, bei denen an mehreren Stellen gleichzeitig gesucht oder gerettet wird. Für die meisten reicht einer von beiden, bei drei großen Lagen muss es der ELW sein. Einen Lehrgang brauchen sie nicht
- **Luftkissenboot auf Anhänger:** Es fährt über Wasser, Schlick, Sand und Eis und kommt dorthin, wo jedes andere Boot stecken bleibt. Es kostet 24.000 Credits und braucht einen Bootsführer. Du kaufst es auf der Wasserrettungswache, auf der Feuerwache mit der Erweiterung „Wasserrettung“ oder im Ortsverband des Rettungsdienstes mit „Wasserwacht“. Auf der Karte hat es ein eigenes Bild, und es zählt auch als gewöhnliches Boot
- **RTB 1 und RTB 2 auf der Wasserrettungswache:** Die beiden Rettungstransportboote gab es bisher nur auf Feuerwache und Ortsverband. Im Kaufmenü stehen sie jetzt bei den anderen Booten unter „Wasserrettung“
- **17 neue Einsätze:** Vom Muschelsucher im Schlick über den Eisangler auf der Scholle bis zur Menschenkette am Badestrand. Fünf davon schafft nur das Luftkissenboot, drei sind für das Schlauchboot, weil das Wasser für andere Boote zu flach ist. Die übrigen brauchen MTW, KdoW oder ELW der Wasserrettung. Ein Einsatz entsteht erst, wenn deine Wachen alles dafür haben
- **Echte Wache übernehmen:** Auf einer Wasserrettungswache liest das Spiel jetzt MTW, KdoW, ELW, Schlauchboot, Luftkissenboot und Gerätewagen Strömungsrettung richtig ein. Steht bei einem Boot nur Funkkennung und Name, schlägt es ein Motorrettungsboot vor. Das ist geraten und entsprechend markiert, du kannst es vor dem Bauen ändern
- **Mehrere Boote, ein Zugfahrzeug:** Auf der Wasserrettungswache brauchte bisher jedes Boot ein eigenes Zugfahrzeug. Jetzt teilen sich mehrere Boote eines, so kannst du auch eine echte Wache mit einem MTW und sieben Booten vollständig übernehmen. Gleichzeitig ausrücken können aber nur so viele Boote, wie Zugfahrzeuge da sind. Welches Boot mitfährt, stellst du im Alarmierungsmenü in der Zeile des Fahrzeugs ein
  - Neue Einsätze entstehen auch für Boote, die gerade ohne Zugfahrzeug auf der Wache stehen. Disponenten hängen aber nicht um, sie nehmen das Boot, das gerade dranhängt
  - Das gilt überall, wo Anhänger bei ihrem Zugfahrzeug stehen, also auch bei den Booten im Ortsverband des Rettungsdienstes und der Seenotrettung oder beim Lichtmast-Anhänger
  - Anhänger, für die du einen Anhänger-Stellplatz baust, brauchen ihn weiterhin. Das betrifft die Boote auf der Feuerwache und die meisten Anhänger des THW
- **Boote auf der Karte:** Motorrettungsboot, RTB 1 und RTB 2 fahren jetzt mit einem Boot auf dem Anhänger, vorher war dort nur ein Kasten zu sehen

## 0.152.0

Die Karte läuft deutlich flüssiger, vor allem mit vielen Wachen und bei großen Lagen mit Hunderten Fahrzeugen.

Stand 2027-01-02.

### Für Spieler

- **Karte neu gezeichnet:** Fahrzeuge, Wachen, Krankenhäuser und Schulen malt das Spiel jetzt auf andere Weise, und zwar neben dem eigentlichen Spiel her. Bei 300 fahrenden Fahrzeugen im Bild zeigte ein gedrosselter Testrechner vorher etwa 4 Bilder in der Sekunde, jetzt rund 40. Auch beim Verschieben und Zoomen und mit sehr vielen Wachen in ganz Deutschland ruckelt es viel weniger. Wie viel du davon merkst, hängt von deinem Gerät ab
- **Am Spiel ändert sich nichts:** Alle Bodenfahrzeuge fahren weiter auf echten Straßen, gleich schnell wie vorher und mit Blaulicht, Anhänger und Abrollbehälter. Auch eigene Grafikpacks bleiben, wie sie sind. Klickst du ein Fahrzeug oder eine Wache an, öffnet sich alles wie gewohnt
- **Große Lagen zeigen echte Fahrzeuge:** Bisher wurden in der Grafik „Hoch“ ab 250 Fahrzeugen im Bild alle zu Punkten. Nah dran siehst du jetzt bei bis zu 2.500 Fahrzeugen noch jedes mit seinem Bild, in der Grafik „Mittel“ bei bis zu 1.200 und in „Sparsam“ bei bis zu 500. Punkte gibt es sonst nur noch weit herausgezoomt, damit Wachen und Einsätze nicht unter dem Blaulicht verschwinden. In „Minimal“ bleiben es immer Punkte
- **Einsätze liegen immer oben:** Steht ein Einsatz direkt an einer Wache, verdeckt sie ihn nicht mehr
- **Blaulicht blinkt versetzt:** In einer Kolonne blitzen nicht mehr alle Fahrzeuge im selben Takt
- **Umbenannte und verschobene Gebäude:** Der neue Name und der neue Platz sind auf der Karte sofort zu sehen, nicht erst nach dem Neuladen
- **Lange Listen:** Einsätze, Wachen und Funk zeichnen nur noch neu, was sich geändert hat. Das hilft, wenn im Verbund gerade viel los ist

## 0.151.0

Auf jedem Rettungswagen sitzt jetzt ein Notfallsanitäter, und ein Knopf besetzt alle Fahrzeuge einer Wache auf einmal.

Stand 2027-01-02.

### Für Spieler

- **RTW nur mit Notfallsanitäter:** Ein Rettungswagen rückt nur noch aus, wenn mindestens einer aus der Besatzung Notfallsanitäter ist, wie in echt. Den Lehrgang gibt es an der Rettungsdienstschule, an der Feuerwehrschule und am Ausbildungszentrum der Bundeswehr. Für GRTW und Schwerlast-RTW ändert sich nichts
- **Deine vorhandenen RTW fahren weiter:** Wo noch keiner mitfuhr, hat einer aus der Besatzung den Lehrgang geschenkt bekommen. Auf ehrenamtlichen Wachen sind es mehrere, weil dort nicht immer alle kommen. Auch Wachen, die noch keinen RTW haben, aber einen kaufen können, bekommen schon welche
- **Neue Wachen bringen sie mit:** Auf einer neuen Rettungswache sind zwei der vier Leute schon Notfallsanitäter, auf einem neuen Ortsverband des Rettungsdienstes drei. Baust du den Rettungsdienst an einer Feuerwache aus, haben danach mindestens drei Leute der Wache den Lehrgang, mit der Rettungswache am Krankenhaus zwei. Für weitere RTW bildest du selbst aus. Was fehlt, steht beim Fahrzeug und in der Wachenübersicht, dort startest du den Lehrgang auch gleich
- **Alle Fahrzeuge besetzen:** Öffnest du eine Wache, steht über der Fahrzeugliste dieser Knopf, sobald mindestens einem Fahrzeug jemand fehlt. Ein Klick verteilt die freien Leute: Erst bekommt jedes Fahrzeug seine Mindestbesatzung, dann füllen die übrigen die freien Plätze. Wer die passende Ausbildung hat, kommt zuerst dorthin, wo sie gebraucht wird, und Reservefahrzeuge sind jeweils nach den anderen dran. Fahrzeuge nach Dienstschluss oder in der Werkstatt kommen ganz zuletzt und nehmen keinem anderen jemanden weg. Keinem Fahrzeug, das schon bereitsteht, fehlt danach jemand. Danach liest du, wie viele Fahrzeuge jetzt besetzt sind und für welche noch Leute oder Ausbildungen fehlen. Fahrzeuge unterwegs und außer Dienst bleiben, wie sie sind, und auf ehrenamtlichen Wachen entscheidet sich weiter erst beim Alarm, wer mitfährt

### Für das Team

- **Ausbildungen mit einer Erweiterung:** Im Admin-Bereich stellt ihr bei jedem Gebäudetyp ein, wie viele Leute der Wache einen Lehrgang bekommen, sobald eine Erweiterung fertig ist. Vorgegeben ist das beim Rettungsdienst der Feuerwache und bei der Rettungswache am Krankenhaus

## 0.150.0

Unser Discord bekommt 250 weitere Emojis und 30 weitere Sticker, und der Bot schreibt seine Nachrichten jetzt mit den eigenen Emojis.

Stand 2027-01-02.

### Für Spieler

- **250 weitere Emojis auf Discord:** 200 davon bewegen sich: Einsatzfahrzeuge mit Blaulicht, der Feuerwehrhund beim Klatschen, Tanzen und Weinen, die Abzeichen der Organisationen, der Status 1 bis 8 und kurze Wörter wie „Moin“, „Danke“ und „Tatütata“. Dazu kommen 50 feste, zum Beispiel Ticket, Schild, Kalender und Kompass. Zusammen sind es jetzt 500, mehr passen auf keinen Discord-Server. Die bewegten kannst du wie überall auf Discord nur mit Nitro selbst verschicken. Discord nimmt so viele nur nach und nach an, deshalb werden es in den ersten Stunden laufend mehr
- **30 weitere Sticker:** Neu sind unter anderem „Willkommen“, „Guten Morgen“, „Mahlzeit“, „Bis später“, „Feuer aus“, „Katze gerettet“ und „Level up“, dazu Sticker für Geburtstag, Weihnachten, Neujahr, Ostern und Halloween
- **Der Bot schreibt mit unseren Emojis:** In den Nachrichten des Bots stehen jetzt die Emojis unseres Servers statt der normalen, in Überschriften, Listen und auf den Knöpfen. Ein neues Ticket, ein Gewinnspiel oder die Verbundübersicht sehen damit nach Leitstelle-Live aus. Auch die festen Nachrichten wie Regeln und Willkommen stellt der Bot um

### Für das Team

- **Übersicht aller Emojis:** Im Admin-Bereich bei Discord unter „Aussehen“ seht ihr alle 500 Emojis mit Bild und Namen, feste und bewegte getrennt. Dabei steht, welche schon auf dem Server sind, welche noch fehlen und welches normale Emoji sie in den Nachrichten des Bots ersetzen. Ihr könnt nach dem Namen suchen und nur die fehlenden anzeigen
- **Abschalten:** Sollen die Nachrichten des Bots wieder normale Emojis haben, nehmt ihr dort den Haken bei „In den Nachrichten des Bots stehen diese Emojis statt der normalen“ weg. Fehlt ein Emoji auf dem Server, nimmt der Bot an dieser Stelle von selbst das normale

## 0.149.1

Fahrzeuge bleiben auch dann auf der Straße, wenn Hunderte gleichzeitig unterwegs sind.

Stand 2027-01-01.

### Für Spieler

- **Keine abgeschnittenen Kurven mehr:** Waren sehr viele Fahrzeuge gleichzeitig unterwegs, zum Beispiel bei einer Großlage, kamen ihre Strecken stark vereinfacht auf deiner Karte an. Dann fuhren sie in langen Geraden quer über Felder und neben der Autobahn her. Jetzt holt sich die Karte für jedes Fahrzeug im Bild das Straßenstück genau, auf dem es gerade fährt, und rechtzeitig das nächste. Die Fahrzeuge und die rote Linie des ausgewählten folgen wieder jeder Kurve, auch bei den Fahrzeugen deines Verbunds. Schiebst du die Karte an eine Stelle mit Hunderten fahrenden Fahrzeugen, sind nach ein paar Sekunden alle genau
- **Ehrenamtliche und flüchtende Wagen:** Auch der Weg der Einsatzkräfte zu deiner Wache und der Weg bei einer Verfolgungsfahrt folgen den Straßen genauer. Bei den Ehrenamtlichen gilt das für Wachen, die danach zum ersten Mal alarmiert werden
- **Karte zeichnet nur, was du siehst:** Wachen, Krankenhäuser und Schulen außerhalb des Bildes liegen nicht mehr auf der Karte und erscheinen, sobald du dorthin schiebst. Mit vielen Wachen, deinen eigenen und denen des Verbunds, lässt sich die Karte dadurch leichter bewegen. Für Fahrzeuge galt das schon vorher. In der 3D-Ansicht bleiben alle Wachen auf der Karte

### Für das Team

- **Live-Leitstand:** Auch auf der Lagekarte im Admin-Bereich fahren die Fahrzeuge aus der Nähe genau auf der Straße. Dasselbe gilt, wenn ihr das Spiel als ein Spieler anseht

## 0.149.0

Auf Discord gibt es jetzt für jedes einzelne Recht eine eigene Rolle.

Stand 2027-01-01.

### Für das Team

- **Rollen für einzelne Rechte:** In der Rollenliste auf Discord steht ein neuer Abschnitt „RECHTE“ mit 34 Rollen, von „Alle Rechte“ über „Bannen“, „Kicken“, „Muten“ und „Nachrichten löschen“ bis „Umfragen starten“. Jede gibt genau ein Recht. So bekommt jemand zum Beispiel nur das Bannen dazu, ohne gleich einen höheren Teamrang zu brauchen. Ihr vergebt sie in Discord direkt am Mitglied, der Bot verteilt sie nicht von selbst
- **Das Team bleibt geschützt:** Die neuen Rollen stehen unter den Teamrängen und über den Spielern. Wer nur „Bannen“ hat, kann Spieler sperren, aber niemanden aus dem Team
- **An- und abschalten:** Den Schalter und die Liste aller Rollen findet ihr im Admin-Bereich bei Discord unter „Rollen und Rechte“. Löscht ihr eine Rolle auf Discord, bleibt sie weg, bis jemand „Gestaltung und Rechte anwenden“ startet

## 0.148.0

Unser Discord bekommt 250 eigene Emojis und 29 Sticker rund um Leitstelle-Live.

Stand 2027-01-01.

### Für Spieler

- **250 eigene Emojis auf Discord:** Auf unserem Discord gibt es jetzt Emojis passend zum Spiel, zum Beispiel einen Feuerwehrhund in vielen Stimmungen, Einsatzfahrzeuge und Zeichen für Feuerwehr, Rettungsdienst, Polizei und THW. 50 davon bewegen sich, die bewegten kannst du wie überall auf Discord nur mit Nitro selbst verschicken. Du findest sie in der Emoji-Auswahl unter dem Namen unseres Servers. Discord nimmt so viele Emojis nur nach und nach an, in den ersten Stunden werden es deshalb laufend mehr
- **29 Sticker:** Für größere Auftritte im Chat gibt es dazu Sticker wie „Moin“, „Danke“, „Verstanden“ und „Alarm“. Ein Klick auf das Sticker-Symbol neben dem Textfeld zeigt sie dir

### Für das Team

- **Emojis und Sticker verwalten:** Im Admin-Bereich bei Discord unter „Aussehen“ seht ihr, wie viele schon hochgeladen sind, und könnt beides abschalten. Löscht ihr ein Emoji auf Discord, bleibt es weg, bis jemand „Jetzt hochladen“ drückt. Eure eigenen Emojis bleiben, wie sie sind
- **Beschreibung und Servereigenschaften:** Der Bot trägt die Beschreibung des Servers selbst ein, wenn sie noch leer ist. Auch fünf Servereigenschaften mit Emoji sind vorbereitet. Lässt Discord den Bot sie nicht eintragen, steht das unter „Aussehen“, und ihr kopiert die fertigen Texte dort mit einem Klick

## 0.147.0

Chemieparks und große Flüsse wie die Elbe sind jetzt eigene Einsatzorte, und rund um Marl warten vier neue Großlagen.

Stand 2027-01-01.

### Für Spieler

- **Einsätze in echten Chemieparks:** Das Spiel kennt jetzt die Chemieparks, Chemiewerke und Raffinerien in ganz Deutschland. Liegt einer in der Nähe deiner Wachen, kommen acht neue Einsätze dazu: eine tropfende Rohrbrücke, ein undichter Kesselwagen, Überdruck in einem Reaktor, eine brennende Pumpe, ein mit Säure bespritzter Arbeiter, mehrere Arbeiter mit eingeatmeten Dämpfen, beißender Geruch in der Nachbarschaft und ein umgekippter Tanklaster am Werkstor
- **Was du dafür brauchst:** Die Einsätze direkt an den Anlagen bekommt deine Werkfeuerwehr, die du beim Bau einer Feuerwache auswählst. Geruch und Tanklaster gehen an jede Feuerwache, die Verletzten an deine Rettungswache
- **Einsätze auf Elbe, Rhein und Co.:** Auch große Flüsse und Kanäle mit Schiffsverkehr sind jetzt ein eigener Einsatzort. Acht neue Einsätze gibt es dort, zum Beispiel ein Sportboot unter dem Bug eines Frachters, Kinder auf einer überspülten Buhne, eine treibende Fähre, Feuer im Maschinenraum eines Binnenschiffs oder ein Frachter, der quer im Strom liegt. Gebraucht werden Wasserrettungswache, Feuerwache mit der Erweiterung „Wasserrettung“, Wasserschutzpolizei oder THW
- **Große Schiffe fahren auf großen Flüssen:** Unfälle mit Frachtern, Fähren und Ausflugsschiffen entstehen jetzt zuerst auf einem großen Fluss. Nur wenn bei dir keiner in der Nähe ist, trifft es ein anderes Gewässer
- **Vier Großlagen rund um Marl:** Auf Wunsch aus der Community kann dein Verbund vier Großlagen starten, die immer am selben echten Ort liegen: eine Vermisstensuche in der Haard, ein Großbrand im Chemiepark Marl, ein Gebäudeeinsturz im Chemiepark Marl und ein Flugzeugabsturz in Dortmund. Der Ort steht in der Liste dabei, auf die Karte klicken musst du hier nicht. Die genaue Stelle ist jedes Mal eine andere

### Für das Team

- **Großlagen an einen Ort binden:** In jeder Großlagen-Vorlage gibt es unter „Entstehung“ den Haken „Immer im selben Gebiet“ mit Name, Mitte und Umkreis. So könnt ihr eigene Großlagen für eine bestimmte Gegend bauen. Erstellt ihr so eine Lage im Live-Leitstand, gilt weiter der Ort, den ihr dort wählt
- **Zwei neue Orte für Vorlagen:** „Chemiepark“ und „Großer Fluss“ stehen bei allen Einsatzvorlagen zur Wahl, auch im Einsatz-Creator der Spieler

## 0.146.0

Welcher Abrollbehälter, welcher Anhänger und welche Rollcontainer mitkommen, entscheidest du jetzt direkt im Alarmierungsmenü.

Stand 2027-01-01.

### Für Spieler

- **Abrollbehälter beim Alarmieren wechseln:** Bei jedem Wechsellader, der auf der Wache steht, findest du im Alarmierungsmenü jetzt ein Auswahlfeld mit allen passenden Abrollbehältern der Wache. Brauchst du statt AB-Rüst schnell den AB-Atemschutz, wählst du ihn dort aus und alarmierst sofort. Der Umweg über das Fenster der Wache entfällt
- **Anhänger an- und abhängen:** Fahrzeuge, die einen Anhänger ziehen können, haben dasselbe Feld für Anhänger. Mit „ohne“ fährt das Fahrzeug allein los
- **Rollcontainer zusammenstellen:** Beim Gerätewagen Logistik und allen anderen Fahrzeugen mit Ladefläche siehst du die verladenen Rollcontainer einzeln. Ein Klick auf einen Container lädt ihn ab, über „dazuladen“ kommt ein weiterer dazu. Angeboten wird nur, was noch auf die Ladefläche passt
- **Das Passende steht oben:** Was der Einsatz gerade braucht, steht in der Liste ganz vorn und ist mit „wird gebraucht“ markiert
- **Vom Nachbarfahrzeug holen:** Steht ein Behälter noch auf einem anderen Fahrzeug derselben Wache, erkennst du das an dessen Funkrufnamen dahinter. Wählst du ihn trotzdem, wird er umgeladen, und das andere Fahrzeug bleibt ohne ihn zurück
- **Rollcontainer auf einem Abrollbehälter:** Nimmst du einem Fahrzeug den Abrollbehälter, auf dem Rollcontainer stehen, bleiben die Container auf der Wache, wenn sie danach keinen Platz mehr haben. Das Spiel sagt dir dann Bescheid, und beim nächsten Behälter mit Ladefläche lädst du sie wieder dazu
- **Gut zu wissen:** Wechseln geht nur, solange das Fahrzeug auf seiner Wache steht, und es kostet nichts. Die neue Beladung bleibt auch nach dem Einsatz auf dem Fahrzeug, bis du sie wieder änderst

## 0.145.0

Auf unserem Discord kommt jetzt jeder aus dem Team in alle Teamkanäle, und die Rollenliste ist aufgeräumt.

Stand 2027-01-01.

### Für das Team

- **Alle Teamränge sehen die Teamkanäle auf Discord:** Bisher kamen nur Ränge hinein, die auch Tickets lesen dürfen. Content, Grafik, Events und alle anderen standen vor verschlossener Tür. Jetzt öffnet dein Teamrang den Team-Chat, die Besprechung und die ganze Teamzentrale, auch die Knöpfe für Aufgaben und Abwesenheiten. Offene Tickets sehen weiter nur die Ränge, die damit arbeiten
- **Protokolle für die ganze Moderation:** Alle Moderatoren sehen auf Discord jeden Kanal unter „Protokolle“, jetzt auch Test-Moderatoren. So könnt ihr nachlesen, was die automatische Moderation und das Team getan haben, wer sich neu registriert hat und welche Tickets offen sind und wie geschlossene Discord-Tickets verlaufen sind
- **Drei Rollen weniger:** „Leitung“, „Moderation“ und „Support“ gibt es auf Discord nicht mehr. Was sie durften, darf jetzt direkt dein Teamrang. In der Mitgliederliste stehst du nur noch mit deinem richtigen Rang
- **Wichtig, verknüpfe dein Konto:** Der Bot erkennt deinen Teamrang nur, wenn dein Spielkonto mit Discord verbunden ist. Das geht im Spiel unter „Einstellungen“ oder auf Discord in „konto-verknüpfen“. Danach sind die Kanäle nach kurzer Zeit da

## 0.144.0

Gute Alarmvorlagen musst du nicht mehr für dich behalten: Gib deine AAO für deinen Verbund und deine Freunde frei und nutze, was andere schon gebaut haben. Dazu alarmiert „Passende auswählen“ jetzt auch weiter, wenn zu wenige Fahrzeuge frei sind.

Stand 2027-01-01.

### Für Spieler

- **AAO freigeben:** Bei jeder deiner Vorlagen stellst du unter „Planung“ → „AAO“ jetzt ein, wer sie nutzen darf: nur du, dein Verbund oder dein Verbund und deine Freunde. Die Auswahl steht direkt bei der Vorlage und lässt sich jederzeit ändern. Ohne dein Zutun sieht niemand etwas, alle vorhandenen Vorlagen bleiben erst einmal privat
- **Vorlagen von anderen nutzen:** Im neuen Reiter „Von Verbund und Freunden“ findest du alles, was für dich freigegeben ist, nach Spielern sortiert und mit Suche. Du siehst vorher, welche Fahrzeuge alarmiert werden und zu welchen Einsätzen die Vorlage passt
- **Folgen:** Folgst du einer Vorlage, steht sie wie eine eigene im Einsatzfenster und bleibt immer auf dem neuesten Stand. Ergänzt jemand im Verbund zum Beispiel eine Drehleiter, ist sie auch bei dir dabei. So kann ein Verbund eine gemeinsame AAO pflegen. Mit einem Klick folgst du auch allen Vorlagen eines Spielers
- **Das bleibt deins:** Taste, Gruppe, „Nur auffüllen“ und „Sofort alarmieren“ stellst du auch bei einer Vorlage, der du folgst, selbst ein. Sofort alarmiert sie erst, wenn du das einschaltest
- **Kopieren:** Möchtest du etwas anpassen, kopierst du die Vorlage. Dann gehört sie dir, und spätere Änderungen des anderen Spielers kommen nicht mehr an. Auch eine Vorlage, der du folgst, kannst du jederzeit lösen und selbst ändern
- **Nichts geht verloren:** Nimmt jemand die Freigabe zurück, löscht die Vorlage oder verlässt den Verbund, behältst du deinen letzten Stand als eigene Vorlage
- **Deine Wachen bleiben unter dir:** Hast du bei einer Vorlage „nur von dieser Wache“ gewählt, gilt das nur bei dir. Bei anderen zählen an der Stelle alle ihre Wachen
- **„Passende auswählen“ alarmiert weiter:** Der Knopf im Alarmierungsmenü (Taste 0) nimmt zuerst wie bisher deine nächsten freien Fahrzeuge. Reichen sie nicht, wählt er jetzt zusätzlich passende Fahrzeuge aus, die gerade bei einem anderen Einsatz sind. Sie bringen diesen Einsatz zu Ende und fahren danach direkt weiter. In der Auswahl unten sind sie mit „danach“ markiert, und du kannst sie vor dem Alarmieren wieder abwählen. Niemand wird von selbst aus einem laufenden Einsatz abgezogen, und Fahrzeuge von Einsätzen, bei denen noch etwas fehlt, bleiben dort

### Für das Team

- **Personal eines Spielers übersichtlicher:** Der Reiter „Personal“ zeigt jetzt eine kurze Liste aller Wachen mit Personal, freien Plätzen und laufenden Lehrgängen. Du suchst nach Wache, Name oder Ausbildung, filterst nach Organisation und sortierst mit einem Klick auf die Spalte. Das lange Scrollen ist vorbei
- **Jede Wache in einem eigenen Fenster:** Ein Klick auf die Wache öffnet sie. Mit „Vorige Wache“ und „Nächste Wache“ blätterst du weiter, ohne zur Liste zurückzugehen
- **Viele Leute auf einmal:** In jedem Fenster klickst du zuerst die Ausbildungen an und fügst dann mit einem Knopf bis zu 500 Leute damit hinzu oder füllst alle freien Plätze. Vorhandene Leute bildest du genauso mit mehreren Ausbildungen zugleich aus, alle oder nur ausgewählte

## 0.143.0

Das große Krankenhaus-Update: Deine Klinik bekommt eine Rehaklinik, elf weitere Fachabteilungen und viele neue Bereiche. Und aus mehreren Häusern machst du eine Klinikgruppe mit eigenem Namen.

Stand 2027-01-01.

### Für Spieler

- **Rehaklinik:** Im Krankenhaus und im Bundeswehrkrankenhaus baust du unter „Ausbau“ jetzt eine Rehaklinik. Sie beginnt mit 12 Plätzen und lässt sich in zwei Stufen auf 32 erweitern, zuletzt mit Bewegungsbad und Trainingshalle. Hier lernen Patienten nach einer neuen Hüfte wieder Treppensteigen, trainieren nach einem Herzinfarkt ihre Ausdauer oder üben nach einem Schlaganfall das Sprechen
- **Nach der Behandlung in die Reha:** Ist ein Erwachsener nach einem Knochenbruch, Herzinfarkt, Schlaganfall oder einer anderen schweren Krankheit fertig behandelt, geht es für ihn oft mit der Reha weiter. Das läuft von selbst und bringt zusätzliche Credits. Ein Bett für deine Einsätze belegt er dabei nicht mehr
- **Mit dem Krankenwagen in die Reha:** Hat das Haus keine eigene Rehaklinik oder ist sie voll, bringt dein Verlegungsdienst den Patienten in eine andere Klinik von dir oder deinem Verbund, in der ein Platz frei ist. Die Fahrt siehst du auf der Karte. Ohne Verlegungsdienst geht der Patient einfach nach Hause
- **Elf weitere Fachabteilungen:** Hals-Nasen-Ohren-Heilkunde, Augenheilkunde, Gastroenterologie, Pneumologie, Nephrologie, Onkologie, Orthopädie, Geriatrie, Verbrennungsmedizin, Infektiologie und Palliativmedizin. Jede bringt eigene Betten, eigene Krankheitsbilder und Patienten mit, die von selbst kommen. Das Bundeswehrkrankenhaus bekommt davon die sieben, die zu ihm passen
- **25 neue Einsätze:** Von der Fischgräte im Hals über die Stichflamme am Grill bis zur Fahrt in die Herz-Reha. Sie kommen erst, wenn du die passende Abteilung gebaut hast. Darunter sind auch sechs neue Krankentransporte für den KTW
- **Neue Bereiche in der Klinik:** Endoskopie, Dialyse, Infusionsambulanz, Verbrennungseinheit, Isolierzimmer und Rehabilitation. Fehlt ein Bereich, springt wie bisher ein anderer ein, dann dauert es länger. Für deine bisherigen Patienten ändert sich dadurch nichts, mit dem neuen Bereich werden manche aber passender behandelt, zum Beispiel Brandverletzte
- **Weiterer Ausbau:** Endoskopiezentrum, Dialysezentrum, onkologische Tagesklinik, Verbrennungszentrum, Infektionsstation, zweite Intensivstation, Station für Frühgeborene, Hybrid-OP, ambulantes OP-Zentrum, Blutbank, Krankenhausapotheke und zwei weitere Krankenwagen für Verlegungen
- **Komfortstation und Lehrkrankenhaus:** Beide erhöhen, was Patienten bringen, die von selbst kommen oder in der Reha sind, zusammen um 25 %. Zum akademischen Lehrkrankenhaus kann dein Haus ab 40 Betten werden
- **Klinikgruppe gründen:** Verbinde zwei oder mehr Kliniken unter einem gemeinsamen Namen, wie es die großen Klinikbetreiber machen. Den Namen wählst du selbst. Du findest das unter „Wachen“ → „Kliniken“ gleich oben, es kostet nichts und lässt sich jederzeit ändern oder auflösen. Im Verbund geht das auch mit den gemeinsamen Kliniken, wenn du dort bauen darfst
- **Das bringt eine Klinikgruppe:** Die Häuser leihen sich gegenseitig ihre Krankenwagen, wenn sie nicht zu weit auseinanderliegen, und verlegen Patienten zuerst untereinander. Jedes weitere Haus bringt 5 % mehr Patienten, die von selbst kommen, und 2 % schnellere Behandlung, gezählt werden bis zu fünf weitere Häuser
- **Erweiterungen suchen:** Bei Gebäuden mit vielen Erweiterungen gibt es auf der Seite „Ausbau“ jetzt ein Suchfeld. Gib zum Beispiel „Reha“, „OP“ oder „Betten“ ein

### Für das Team

- **Klinikgruppen prüfen:** Unter „Moderation“ → „Klinikgruppen“ stehen alle Gruppen mit Besitzer und Häusern. Passt ein Name nicht, kannst du ihn ändern oder die Gruppe auflösen, die Kliniken bleiben
- **Alles einstellbar:** Wie viele Patienten in die Reha gehen, wie lange sie dauert und was eine Klinikgruppe bringt, steht unter „System“ → „Klinikbetrieb“, die Credits dafür unter „Wirtschaft“ → „Einnahmen“. Die Plätze der neuen Bereiche änderst du wie gewohnt am Gebäude

## 0.142.0

Ist der Notarzt noch weit weg, muss dein Rettungswagen nicht mehr auf ihn warten. Er fährt ihm jetzt entgegen und nimmt ihn unterwegs auf. Außerdem bekommt die Feuerwehr ein Wechselladerfahrzeug mit Kran.

Stand 2027-01-01.

### Für Spieler

- **Notarzt-Rendezvous:** Bisher stand der RTW beim Patienten, bis der Notarzt da war, und fuhr erst danach los. Jetzt kann die Besatzung den Patienten schon versorgen und sich auf den Weg in die Klinik machen, während das NEF ihr entgegenkommt. Unterwegs halten beide kurz an, der Notarzt steigt in den RTW um und fährt beim Patienten mit. Das NEF folgt bis zur Klinik und holt ihn dort wieder ab
- **So vereinbarst du es:** Braucht ein Patient einen Notarzt und ist dein NEF noch mindestens 4 Minuten entfernt, steht beim Patienten im Einsatz der Knopf „Rendezvous“. In der Patientenakte siehst du dann den Treffpunkt, die vorgeschlagene Klinik und wie viel Zeit ihr spart. Ein Klick auf „Rendezvous vereinbaren“ genügt, danach fährt der RTW nach der Versorgung von selbst los. Eine andere Klinik kannst du vorher noch in der Akte anmelden
- **Lohnt sich vor allem auf dem Land:** Das Spiel sucht die Stelle auf der Strecke, an der möglichst niemand warten muss, und bietet das Rendezvous nur an, wenn es mindestens eine Minute spart. Bringt es nichts, steht auch das in der Akte
- **Auf der Karte zu sehen:** Klickst du den RTW an, zeigt die Karte seine Strecke und darauf den Treffpunkt. Im Fahrzeugfenster steht, wie lange es bis dahin noch dauert
- **Wenn etwas dazwischenkommt:** Rufst du das NEF zurück, fällt das Rendezvous aus. Der RTW bleibt dann beim Patienten und meldet sich über Funk, bis ein neuer Notarzt unterwegs ist. Wartet an der Einsatzstelle noch jemand auf deinen einzigen Notarzt, bietet das Spiel kein Rendezvous an
- **Wechselladerfahrzeug mit Kran (WLF-K):** Das neue Fahrzeug der Feuerwehr kostet 32.000 Credits, fährt mit ein bis drei Leuten und steht auf der Feuerwache oder im FTZ. Es nimmt alle Abrollbehälter der Feuerwehr auf und hebt mit seinem Ladekran leichtere Lasten selbst, zum Beispiel ein Auto aus einem Bach oder einen Baum vom Dach. Dafür brauchst du keinen Feuerwehrkran mehr
- **Feuerwehrkran und Ladekran zusammen:** Der FwK kann weiterhin alles, was ein Ladekran kann. Richtig schwere Lasten wie ein umgestürzter Sattelzug bleiben ihm vorbehalten, bei manchen Einsätzen arbeiten beide Seite an Seite
- **Neuer Abrollbehälter AB-Kranzubehör:** Er bringt Arbeitskorb, Greifzange und Palettengabel für den Ladekran mit, dazu Platz für Sandsäcke und anderes Material. Du brauchst ihn, wenn Stämme zu greifen, Paletten am Deich abzuladen oder Bleche in großer Höhe zu sichern sind. Er steht auf den Plätzen für Abrollbehälter und kostet 21.000 Credits
- **Lehrgang „Wechselladerfahrer Kran“:** Auf jedem WLF-K muss jemand mit dieser Ausbildung sitzen. Der Lehrgang an der Feuerwehrschule dauert 2 Stunden und baut auf dem „Wechselladerfahrer“ auf
- **Acht neue Einsätze:** Vom umgekippten Baucontainer über das Pferd in der Jauchegrube bis zum tonnenschweren Betonteil auf der Autobahn
- **Beim Übernehmen erkannt:** „Echte Wache übernehmen“ liest „WLF-Kran“, „WLF-K“ und „AB-Kran“ jetzt richtig ein. Bisher wurde daraus ein gewöhnliches WLF

## 0.141.0

Wird unser Discord-Server einmal zerstört oder müssen wir umziehen, kann der Bot dich jetzt auf den neuen Server holen, wenn du das erlaubst. Und wer den Server verlässt, ist dort auch nicht mehr verknüpft.

Stand 2027-01-01.

### Für Spieler

- **Wir holen dich zurück:** Verknüpfst du dein Spielkonto über „Mit Discord verknüpfen“, fragt Discord jetzt zusätzlich, ob unser Bot dich einem Server hinzufügen darf. Das nutzen wir nur für unseren eigenen Server: Wird er angegriffen oder ziehen wir um, bist du auf dem neuen sofort wieder dabei, mit deinen Rollen und dem Bereich deines Verbunds
- **Schon verknüpft?** Dann fragt dich das Spiel ein paar Mal danach, denn die Erlaubnis kannst nur du selbst geben. Ein Klick auf „Auf Discord erlauben“ genügt. Das geht auch jederzeit in den Einstellungen unter „Konto“ bei Discord
- **Du entscheidest:** Die Erlaubnis ziehst du an derselben Stelle mit „Erlaubnis zurückziehen“ wieder zurück, deine Verknüpfung bleibt dabei bestehen. Mit einem Code verknüpfst du dich ganz ohne diese Frage. Auch beim Anmelden mit Discord erscheint sie, hast du die Erlaubnis aber zurückgezogen, bleibt es dabei
- **Discord verlassen löst die Verknüpfung:** Gehst du von unserem Discord-Server, endet deine Verknüpfung nach 10 Minuten von selbst. Kommst du vorher zurück, passiert nichts. Später verknüpfst du dich einfach neu, die Credits dafür gibt es aber nur einmal. Dein Spielkonto und alles darin bleiben immer erhalten

### Für das Team

- **Mitglieder zurückholen:** Unter „Server und KI“ → „Discord“ → „Wiederherstellen“ steht, wie viele Mitglieder zugestimmt haben. Ein Knopf holt sie alle auf den gerade gewählten Server. Zur Sicherheit gibst du dessen Namen ein. Die Seite zeigt den Fortschritt und warum jemand nicht gekommen ist, und anhalten lässt es sich jederzeit. Das darf nur der Owner
- **Schutz bei Angriffen:** Wird jemand hinausgeworfen oder gebannt, bleibt die Verknüpfung bestehen. Dasselbe gilt, wenn innerhalb einer Stunde 15 oder mehr Verknüpfte fehlen. So lassen sich auch nach einem Angriff alle zurückholen. Die Zahl und beide Funktionen stellst du unter „System“ → „Discord“ ein

## 0.140.0

Fahrzeuge sammeln jetzt Kilometer, müssen ab und zu in die Werkstatt und bleiben ganz selten auch mal liegen. Dafür springen deine Reservefahrzeuge von selbst ein.

Stand 2027-01-01.

### Für Spieler

- **Kilometerstand und Wartung:** Jede Fahrt zählt. Nach 1.000 Kilometern fährt ein Fahrzeug bei der nächsten Rückkehr zur Wache in die Werkstatt und steht dafür 10 Minuten auf Status 6. Die Wartung kostet keine Credits, und laufende Einsätze unterbricht sie nie. Hubschrauber und Flugzeuge brauchen keine
- **Wartung vorziehen:** Im Fahrzeugfenster gibt es den neuen Abschnitt „Wartung“. Dort siehst du die gefahrenen Kilometer und wie weit es noch bis zur nächsten Wartung ist. Mit „Zur Wartung schicken“ schickst du das Fahrzeug in die Werkstatt, wann es dir passt, zum Beispiel in einer ruhigen Stunde
- **Pannen:** Ganz selten bleibt ein Fahrzeug auf dem Weg zum Einsatz liegen, im Schnitt bei 3 von 1.000 Anfahrten. Es meldet sich über Funk, steht auf der Karte am Straßenrand und wartet rund 4 Minuten auf die Pannenhilfe. Danach fährt es heim und wird noch 10 Minuten repariert. Wer die Wartung aufschiebt und ein Fahrzeug immer weiter direkt zum nächsten Einsatz schickt, hat deutlich häufiger Pannen
- **Reserve springt ein:** Hast du ein Fahrzeug desselben Typs als Reserve eingetragen, übernimmt es. Bei einer Panne fährt die nächste freie Reserve im Umkreis von 50 Kilometern sofort zum Einsatz. Steht ein Fahrzeug in der Werkstatt, rückt die Reserve derselben Wache so lange ganz normal mit aus, auch über Vorlagen und Disponenten. Danach ist sie wieder Reserve
- **Werkstatt im FTZ:** Hast du ein Feuerwehrtechnisches Zentrum im Umkreis, dauern Wartung und Reparatur bei Feuerwehrfahrzeugen nur halb so lange
- **Wann es keine Pannen gibt:** In Großlagen, globalen Lagen, Übungen und Verfolgungen bleibt niemand liegen, ebenso auf ganz kurzen Anfahrten und solange du nicht spielst

### Für das Team

- **Alles einstellbar:** Unter „System“ → „Wartung und Pannen“ stehen Kilometer, Dauer und Häufigkeit. Mit 0 Prozent gibt es keine Pannen, mit 0 Minuten keine Wartung. Unter „Funktionen“ lässt sich beides zusammen abschalten
- **Sofort einsatzbereit:** „Auf Status 2 setzen“ beendet auch eine Panne, eine Reparatur oder eine Wartung
- **Funksprüche:** Was die Besatzung bei einer Panne sagt, änderst du bei den Texten

## 0.139.0

Ein großer Brand ist jetzt nicht mehr vorbei, sobald die Flammen aus sind: Auf Wunsch bleibt ein Löschfahrzeug als Brandwache da, sonst musst du später manchmal noch einmal nachsehen.

Stand 2027-01-01.

### Für Spieler

- **Brandwache:** Bei größeren Bränden gibt es im Einsatzfenster den neuen Abschnitt „Nach dem Brand“ mit dem Schalter „Brandwache stellen“. Ist er an, bleibt nach dem Löschen dein kleinstes Löschfahrzeug 10 Minuten vor Ort und passt auf, dass nichts wieder aufflammt. Alle anderen fahren schon heim. Die Brandwache steht als eigener Einsatz in der Liste und bringt 600 Credits
- **Immer so machen:** Mit dem zweiten Schalter gilt das für alle größeren Brände. Du findest ihn auch in den Einstellungen unter „Nach größeren Bränden Brandwache stellen“. Für einen einzelnen Brand kannst du jederzeit etwas anderes einstellen. Ab Werk ist er aus
- **Nachschau:** Ohne Brandwache meldet sich nach manchen größeren Bränden 15 bis 30 Minuten später eine „Nachschau“ an derselben Stelle. Ein Löschfahrzeug fährt hin und sucht mit der Wärmebildkamera nach Glutnestern. Das dauert nur kurz und bringt ein paar Credits. Sie kommt nur, während du spielst
- **Das Feuer flammt wieder auf:** Selten findet die Besatzung dabei wirklich noch Glut, und es brennt erneut. Aus der Nachschau wird dann ein neuer Brand, für den du meist ein zweites Löschfahrzeug brauchst. Fährt 15 Minuten lang niemand zur Nachschau, erledigt sie sich meistens von selbst, mit etwas Pech brennt es aber auch dann wieder
- **Gilt für deine eigenen Brände:** Großlagen, globale Lagen und Übungen enden wie bisher. Hast du einen Brand mit deinem Verbund geteilt, bleibt als Brandwache immer eins deiner eigenen Fahrzeuge. Wartet auf ein Löschfahrzeug schon der nächste Einsatz, fährt es dorthin und nicht zur Brandwache

## 0.138.0

Der Rettungsdienst meldet schwere Fälle jetzt im Krankenhaus an, damit der Schockraum schon bereitsteht. Und wenn es in einer Klinik zu viel wird, kann sie sich eine Zeit lang abmelden.

Stand 2027-01-01.

### Für Spieler

- **Voranmeldung:** Fährt dein Rettungswagen mit einem schwer verletzten oder erkrankten Patienten los, meldet die Besatzung ihn von selbst in der Klinik an. Je nach Krankheitsbild bereitet sich dort der Schockraum, das Herzkatheterlabor oder die Stroke Unit vor. Du musst dafür nichts tun, im Funk liest du die Antwort der Klinik. Ab dann hält sie den Platz frei, andere Patienten müssen dort so lange warten
- **Schnellere Übergabe und mehr Credits:** Ist der Bereich dann frei, wenn der Patient ihn braucht, dauert die Übergabe nur halb so lang, und für den Transport gibt es 5 % mehr. Ist er schon belegt oder für einen anderen Patienten auf der Fahrt reserviert, läuft alles wie bisher. Liegen zwei schwere Fälle im selben Fahrzeug, müssen beide einen Platz bekommen
- **Vorher sehen, wo Platz ist:** Beim Sprechwunsch steht unter dem Namen jedes Krankenhauses, ob der nötige Bereich frei ist. So kannst du auch ein Haus wählen, das etwas weiter weg liegt, aber sofort behandeln kann
- **Kliniken melden sich ab:** Selten meldet sich eine Klinik für 45 Minuten ab, etwa weil die Notaufnahme überlastet oder das CT ausgefallen ist. Das passiert nur, wenn in der Nähe ein anderes Haus von dir oder deinem Verbund weiter Notfälle annimmt
- **Selbst abmelden:** Auf der Seite „Klinik“ eines Krankenhauses meldest du es für 30 Minuten, 1 Stunde oder 2 Stunden ab und jederzeit wieder an. Bei Kliniken des Verbunds können das alle, die dort auch bauen dürfen
- **Trotzdem hinfahren geht immer:** Ein abgemeldetes Haus steht beim Sprechwunsch hinter den anderen passenden. Wählst du es doch, ist das eine Zwangsbelegung: Die Klinik nimmt den Patienten auf, die Übergabe dauert aber doppelt so lang. Disponenten und Besatzungen, die selbst entscheiden, nehmen es nur, wenn kein anderes passendes Haus Platz hat. Hast du in der Patientenakte schon selbst ein Haus ausgesucht, bleibt es dabei

## 0.137.0

Steht eine Wache leer, springt jetzt ein Fahrzeug aus der Nachbarwache dort ein, auf Wunsch schicken es deine Disponenten. Und Hubschrauber fliegen nicht mehr mit Blaulicht.

Stand 2027-01-01.

### Für Spieler

- **Wachbesetzung:** Sind alle Fahrzeuge einer Wache im Einsatz, ist das Gebiet drumherum ohne Schutz. Nach 5 Minuten meldet das Spiel das jetzt oben im Fenster „Wachen“ und schlägt ein passendes Fahrzeug aus der Nachbarschaft vor, mit ungefährer Fahrzeit. Mit „Verlegen“ fährt es mit Blaulicht hin und stellt sich dort bereit
- **Ausrücken von der fremden Wache:** Dort hat das Fahrzeug Status 2 und rückt zu jedem Einsatz von da aus. Danach kehrt es zur besetzten Wache zurück. Ist das erste eigene Fahrzeug wieder da, fährt die Aushilfe von selbst nach Hause
- **Nur, wenn es niemandem fehlt:** Vorgeschlagen werden nur Fahrzeuge von Wachen bis 30 km Luftlinie, auf denen danach noch ein gleichwertiges bleibt. Ist auf einer Feuerwache kein Löschfahrzeug mehr, kommt also ein Löschfahrzeug und kein Gerätewagen
- **Disponenten übernehmen das:** Unter „Wachen“ → „Leitstellen“ gibt es bei den Regeln den neuen Haken „Leere Wachen mit einem Fahrzeug aus der Nachbarschaft besetzen“. Er gilt, während sie für dich alarmieren, und für die Wachen ihrer Leitstelle. Ab Werk ist er aus
- **Gebietsabdeckung zeigt es mit:** Auf der Karte zählt ein Fahrzeug, das eine leere Wache besetzt, von dort aus. Du siehst also sofort, ob die Lücke geschlossen ist
- **Zu viele Hinweise?** „Nicht jetzt“ blendet einen Vorschlag aus, bis die Wache wieder einmal leer wird. In den Einstellungen schaltest du sie mit „Leere Wachen melden“ auf deinem Gerät ganz ab
- **Hubschrauber ohne Blaulicht:** Auf der Karte tragen sie im Flug jetzt Lichter wie echte Luftfahrzeuge: links rot, rechts grün, dazu ein kurzer weißer Blitz am Heck. Das gilt auch für Bilder aus Grafikpacks: Blaulicht an Hubschraubern bleibt aus, andere Farben und Leuchten mit „immer“ oder „nachts“ bleiben, wie du sie eingestellt hast. Ohne eigene Leuchten kommen die neuen Lichter von selbst dazu

## 0.136.0

Nach einem großen Brand oder einem ansteckenden Patienten macht sich dein Fahrzeug erst wieder einsatzbereit, und zu jedem beendeten Einsatz gibt es jetzt einen Bericht mit dem ganzen Ablauf.

Stand 2027-01-01.

### Für Spieler

- **Wieder einsatzbereit machen nach einem Brand:** Kommt ein Löschfahrzeug von einem größeren Brand zurück, füllt es auf der Wache Wasser auf und tauscht die benutzten Schläuche. War die Mannschaft unter Atemschutz im Einsatz, kommen auch frische Atemschutzgeräte an Bord. So lange steht das Fahrzeug auf Status 6, zusammen meist 3 bis 5 Minuten. Das gilt auch für andere größere Feuerwehreinsätze, bei denen Atemschutz nötig war
- **Kleine Einsätze kosten keine Zeit:** Nach einem Mülleimerbrand oder einer Ölspur ist dein Fahrzeug sofort wieder bereit. Auch auf dem Heimweg kannst du es wie bisher zum nächsten Einsatz schicken. Was noch zu tun ist, holt es danach auf der Wache nach
- **So geht es schneller:** Ein Feuerwehrtechnisches Zentrum mit Schlauchwerkstatt oder Atemschutzwerkstatt in der Umgebung halbiert die jeweilige Zeit. Für die Atemschutzgeräte reicht auch ein eigener GW-Atemschutz, der einsatzbereit auf einer Wache in der Nähe steht
- **Desinfektion nach ansteckenden Patienten:** Hat dein Rettungswagen jemanden mit einer ansteckenden Krankheit gefahren, wird er auf der Wache 4 Minuten lang desinfiziert. Ob ein Patient ansteckend ist, liest du im Befund
- **Immer sichtbar, was gerade passiert:** Auf der Wache und beim Fahrzeug steht, woran gearbeitet wird und bis wann. Ist das Fahrzeug noch unterwegs, siehst du beim Fahrzeug schon, was nach der Rückkehr ansteht
- **Einsatzberichte:** Zu jedem beendeten Einsatz gibt es jetzt einen Zeitstrahl: Eingang, Alarm, Ausrücken, Eintreffen, Beginn der Arbeit, Nachforderungen, Abfahrten und Ende. Du siehst, ob die Hilfsfrist eingehalten wurde, was du verdient hast und wie lange jedes Fahrzeug gebraucht hat. Auch bei Einsätzen anderer, an denen deine Fahrzeuge beteiligt waren, kannst du nachlesen, wie es lief
- **Hier findest du die Berichte:** Links unter „Planung“ → „Einsatzberichte“, mit dem Knopf „Bericht“ in der Meldung am Ende eines Einsatzes und beim Fahrzeug unter „Letzte Einsätze“. Bei älteren Einsätzen fehlt die Uhrzeit des Ausrückens
- **Drei neue Einsätze für den Rettungsdienst:** ein Mann mit Grippe und über 40 Grad Fieber, ein Magen-Darm-Infekt im Pflegeheim mit zwei Patienten und eine Studentin mit Verdacht auf Hirnhautentzündung. Grippe, Magen-Darm-Infekt, Hirnhautentzündung und resistente Keime haben eigene Befunde und einen eigenen Weg durch deine Klinik

## 0.135.1

Eine neue Leitstelle ist jetzt sofort für die Wachen in ihrer Nähe zuständig, und das Team bekommt auf Discord eigene Sprachkanäle.

Stand 2027-01-01.

### Für Spieler

- **Neue Leitstelle ist sofort zuständig:** Steht bei einer Wache „Automatisch die nächste“, gehört sie jetzt zur neuen Leitstelle, sobald diese fertig gebaut ist und näher liegt. Bisher blieb sie bei der alten, bis in der neuen ein Disponent fertig ausgebildet war. Wachen, denen du selbst eine Leitstelle gegeben hast, bleiben dort
- **Vertretung, damit nichts liegen bleibt:** Solange in der neuen Leitstelle noch niemand fertig ausgebildet ist, alarmieren die Disponenten der bisherigen weiter. Das steht bei der Wache, in der Übersicht und in beiden Leitstellen dabei und endet von selbst. Hast du eine Wache selbst zugeordnet, gibt es keine Vertretung: Dann alarmiert nur die gewählte Leitstelle, sobald dort jemand arbeitet

### Für das Team

- **Sprachkanäle in der Teamzentrale:** Auf Discord gab es für das Team bisher fast nur Textkanäle. Jetzt kommen „Team-Funk 1“, „Team-Funk 2“, „Teambesprechung“ und „Gespräch mit Spielern“ dazu. Nur Leitung, Moderation und Support sehen und betreten sie. Nach dem Update legt der Bot sie von selbst an
- **Mit einem Spieler in Ruhe reden:** In „Gespräch mit Spielern“ holst du jemanden, der gerade in einem anderen Sprachkanal ist. Klick auf seinen Namen mit der rechten Maustaste und wähle „Verschieben nach“. Deine Rolle braucht dafür das Recht „In andere Sprachkanäle verschieben“, ab Werk haben es alle drei Teamrollen. Von selbst kommt dort kein Spieler hinein
- **Punkte für Stufen:** Gespräche in den Sprachkanälen des Teams zählen nicht für die Stufen auf Discord. So war es bei Nachrichten im Team auch schon

## 0.135.0

Dein Krankenhaus bekommt eine Psychiatrie, Patienten können jetzt auch Kinder und Jugendliche sein, und die Feuerwehr bekommt vier neue Anhänger.

Stand 2026-12-31.

### Für Spieler

- **Psychiatrie im Krankenhaus:** Unter „Ausbau“ baust du im Krankenhaus die neue Fachabteilung Psychiatrie mit 4 Betten und 2 Therapieräumen. Für ihre Patienten gibt es 50 Prozent Aufschlag. Danach kannst du eine Station mit 6 weiteren Betten und eine Tagesklinik anbauen. Die Tagesklinik bringt 3 Therapieräume und mehr Patienten, die von selbst kommen. Das Bundeswehrkrankenhaus behandelt solche Patienten von Anfang an, für die neuen Einsätze brauchst du aber die Psychiatrie in einem Krankenhaus
- **Neue Einsätze dazu:** Sobald die Psychiatrie in deinem Krankenhaus fertig ist, wirst du zu Menschen in seelischen Krisen gerufen, zum Beispiel bei einer Psychose, im Alkoholentzug oder wenn jemand mit Demenz verwirrt an der Haltestelle sitzt. Es reicht, wenn jemand in deinem Verbund eine Psychiatrie hat. Ohne Psychiatrie bekommst du diese Einsätze nicht. Das gilt jetzt auch für die Krankenfahrt „Ruhige Fahrt zur stationären Aufnahme“, die es bisher ohne passende Klinik gab
- **In Ruhe zuhören und reden:** Diese Maßnahme steht neu beim Behandeln zur Auswahl. In einer Krise hilft sie oft mehr als jedes Medikament
- **Kinder und Jugendliche als Patienten:** Jeder neue Patient hat jetzt ein Alter. Es steht neben dem Namen, am Einsatz, beim Transport und in der Klinik. Bei Kindereinsätzen sind es wirklich Kinder, und auch unter mehreren Verletzten bei Unfällen und Bränden ist manchmal ein Kind. Puls und Blutdruck passen zum Alter, und der Anrufer nennt am Telefon das richtige Alter
- **Neue Kindereinsätze:** zum Beispiel eine Perle in der Nase, ein Sturz aus dem Einkaufswagen, eine umgewehte Hüpfburg oder eine Unterzuckerung beim Schulausflug. Du bekommst sie, wenn du die Fachabteilung Pädiatrie gebaut hast
- **Kinderstation und Kinderintensivstation:** Zur Pädiatrie kannst du eine Kinderstation mit 8 Betten und eine Kinderintensivstation mit 2 Betten anbauen. Hast du keine Pädiatrie, versorgt dein Krankenhaus verletzte Kinder aus Unfällen ohne Abzug mit
- **Kinder- und Jugendpsychiatrie:** Hast du Psychiatrie und Pädiatrie, kannst du auch diese Fachabteilung bauen. Sie bringt eigene Einsätze mit Jugendlichen
- **Mehr Leben in der Klinik:** Auch Patienten, die von selbst kommen, haben ein Alter, und es gibt 13 neue Anlässe, vom gebrochenen Arm bis zur Schulangst
- **Anhängeleiter AL 18 für die Feuerwache:** Diese Leiter fährt auf einem Anhänger mit und wird am Einsatzort von Hand aufgestellt. Sie kommt dorthin, wo eine Drehleiter nicht durchpasst, zum Beispiel in enge Hinterhöfe. Du kaufst sie auf einem Anhänger-Stellplatz deiner Feuerwache, ziehen kann sie fast jedes Löschfahrzeug. Dazu gibt es vier neue Einsätze. Eine Drehleiter ersetzt sie nicht
- **Anhänger Kohlendioxid (FwA CO2):** Er bringt 240 Kilogramm Kohlendioxid in acht Flaschen mit. Das Gas löscht dort, wo Wasser gefährlich wäre oder alles zerstören würde, zum Beispiel in Schaltanlagen, Druckmaschinen und Serverräumen. Er zählt als Fahrzeug mit Sonderlöschmitteln und hilft damit auch bei den bisherigen Einsätzen, die Kohlendioxid verlangen. Dazu gibt es drei neue Einsätze
- **Anhänger Schaum-Wasserwerfer (FwA SWW 500):** Ein großer Werfer auf Rädern mit 500 Litern Schaummittel. Er löscht aus sicherer Entfernung, wenn es für die Mannschaft zu heiß wird. Vier neue Einsätze warten auf ihn: ein brennendes Strohlager, ein Schrotthaufen, Heizöl unter einem Tank und Palettenstapel neben einer Halle
- **Tragkraftspritzenanhänger (FwA TSA):** Eine tragbare Pumpe mit 1.000 Litern in der Minute, die auch kleine Wehren gut gebrauchen können. Die Mannschaft stellt sie an einen Bach oder Teich, wenn es keinen Hydranten gibt oder der Weg für Löschfahrzeuge zu schmal ist. Dazu gibt es vier neue Einsätze, vom brennenden Gartenhaus bis zum überlaufenden Fischteich
- **Schlauchtransportanhänger heißt jetzt auch so:** Den bisherigen „Anhänger Schlauchtransport“ findest du nun unter seinem üblichen Kürzel FwA STA. An deinen vorhandenen Anhängern ändert sich sonst nichts
- **Echte Wache übernehmen:** Das Spiel erkennt jetzt „Anhängeleiter“, „AL 18“, „AL 16/4“, „FwA CO2“, „FwA STA“, „FwA SWW 500“ und „FwA TSA“ in deiner Fahrzeugliste. Danke für die Meldungen

### Für das Team

- **Kinder hinzufügen:** Im Live-Leitstand hat „Personen hinzufügen“ einen neuen Haken „Kinder“
- **Einstellen, wie oft Kinder dabei sind:** Der Anteil unter weiteren Verletzten steht in den Einstellungen bei „Patienten“, die Vornamen der Kinder bei den Texten

## 0.134.0

Die Karte läuft am PC deutlich flüssiger, beim Verschieben, beim Zoomen und auch dann, wenn du gar nichts anfasst.

Stand 2026-12-31.

### Für Spieler

- **Warum die Karte geruckelt hat:** Über der Karte lagen mehrere große Flächen, zum Beispiel die abgedunkelte Umgebung rund um Deutschland, die Fahrtrouten und das Silvester-Feuerwerk. Dazu war jedes Stück der Karte eine eigene Ebene. Dein Browser musste das alles in jedem Bild neu übereinanderlegen, auch wenn auf den Flächen nichts zu sehen war. Deshalb half es auch nicht, die Grafik auf „Minimal“ zu stellen
- **Was jetzt anders ist:** Leere Flächen verschwinden ganz, und alle Kartenstücke teilen sich eine Ebene. In unserem Test mit 190 fahrenden Fahrzeugen auf einem breiten Bildschirm kamen beim Verschieben mehr als doppelt so viele Bilder pro Sekunde heraus wie vorher. Wie viel es bei dir ausmacht, hängt von deinem Gerät ab
- **Dunkle Karte:** Sie war besonders langsam, weil der Browser ihre Farben ständig neu umgerechnet hat. Das passiert jetzt nur noch einmal je Kartenstück
- **Feuerwerk, Schnee und andere Feiertagseffekte:** Solange du die Karte bewegst, machen sie kurz Pause. Danach geht es von selbst weiter. Ganz abschalten kannst du sie wie bisher in den Einstellungen
- **Keine hellen Linien mehr:** Zwischen den Kartenstücken waren manchmal feine helle Linien zu sehen. Die sind weg
- **Wenn es bei dir weiter ruckelt:** Starte unter „Einstellungen“ → „Karte und Grafik“ noch einmal „Ruckeln messen“ und schick uns das Ergebnis mit einem Ticket

### Für das Team

- **Viele verschiedene Einsätze auf einmal:** Im Live-Leitstand gibt es unter „Einsatz erstellen“ die neue Art „Zufällig gemischt“. Damit bekommt jeder ausgewählte Spieler auf einen Schlag bis zu 200 Einsätze, und zwar verschiedene. Es kommen nur solche, die bei ihm gerade auch von selbst entstehen könnten, also passend zu seinen Wachen, seinen Fahrzeugen und dem Wetter
- **Mehrere Spieler auswählen:** Als Empfänger gibt es neu „Mehrere ausgewählte Spieler“. Du suchst sie nacheinander heraus und schickst allen gleichzeitig Einsätze, zufällige oder eine bestimmte Vorlage
- **Arbeitsspeicher auf der Übersicht:** Die Anzeige zählte Zwischenspeicher mit, den der Server jederzeit freigeben kann. So sah er fast voll aus, obwohl viel frei war. Jetzt steht dort derselbe Wert wie unter „Server und KI“ → „Auslastung“

## 0.133.0

Unter „Ebenen“ blendest du jetzt alle Arten echter Wachen auf der Karte ein, auch die Luftrettung.

Stand 2026-12-31.

### Für Spieler

- **Alle echten Wachen auf der Karte:** Bisher konntest du unter „Ebenen“ nur Feuerwachen, Rettungswachen, Polizei, THW, Wasserrettung, Bergrettung und Krankenhäuser einblenden. Neu dabei sind Luftrettung, Notarztstandorte, Ortsverbände des Rettungsdienstes, Notfallseelsorge, Leitstellen, Feuerwehrtechnische Zentren, Bereitschaftspolizei, Polizeihubschrauber, Wasserschutzpolizei, Bundespolizei, Zoll, BALM, Seenotrettung, Bundeswehr, Kampfmittelräumdienst und Abschleppdienste
- **Nach Bereichen sortiert:** Die Liste ist in Feuerwehr, Rettungsdienst, Polizei und Zoll, THW und weitere sowie Schulen gegliedert. Mit „Alle Wachen“ blendest du alles auf einmal ein, mit „Keine“ wieder aus. Die gewöhnlichen Schulen schaltest du einzeln zu, weil es davon sehr viele gibt
- **Bauen am echten Ort:** Wie bisher setzt ein Klick auf ein Zeichen den Bauplatz genau dorthin, wenn du gerade ein Gebäude baust. So steht deine Luftrettungsstation da, wo es sie wirklich gibt
- **Woher die Orte kommen:** Sie stammen aus OpenStreetMap. Was dort fehlt oder ungenau eingetragen ist, fehlt auch im Spiel. Das Notfallmanagement der Bahn hat dort keine eigenen Standorte. Direkt nach dem Update liest der Server die Orte neu ein, so lange können die neuen Arten noch leer sein und Bundespolizei oder Wasserschutzpolizei noch unter „Landespolizei“ stehen

## 0.132.0

Die Karte läuft am PC leichter, Messungen kommen sicher im Ticket an, und das THW bekommt eine Hubarbeitsbühne.

Stand 2026-12-31.

### Für Spieler

- **Karte am PC:** Bisher lag jedes Zeichen auf der Karte, also jede Wache und jeder Einsatz, auf einer eigenen Ebene. Die Grafikkarte musste sie in jedem Bild alle übereinanderlegen, auch wenn sich gar nichts bewegte. Jetzt teilen sich alle ruhenden Zeichen eine Ebene, und auch Landesgrenze, Fahrtrouten und Kreise werden sparsamer gezeichnet. Auf Bildschirmen mit mehr als 110 Hz berechnet das Spiel Fahrzeuge nicht mehr öfter, als man sieht. Ruckelt es bei dir weiterhin, miss bitte noch einmal und schick uns das Ergebnis
- **Messung mitschicken:** Das Ergebnis von „Ruckeln messen“ hing bisher nur an neuen Tickets der Art „Fehler“ und ging verloren, sobald du den Hinweis geschlossen hast. Jetzt bleibt es eine Stunde lang erhalten und geht mit jedem Ticket mit. Auch bei einer Antwort in einem Ticket, das du schon geschrieben hast, kannst du es mitschicken oder gleich dort messen. Was genau verschickt wird, siehst du vorher, und mit einem Haken schaltest du es ab
- **Flugfeldlöschfahrzeug und Rettungstreppe ohne Wartezeit:** Die Erweiterung „Flughafenfeuerwehr“ ging bisher nur auf jeder zehnten Feuerwache. Diese Grenze ist weg. Du kannst sie auf jeder Feuerwache bauen, auch auf deiner ersten, und danach FLF und Rettungstreppe kaufen
- **Neu beim THW, Hubarbeitsbühne auf Anhänger:** Von ihrem Korb aus arbeitet dein Trupp sicher in der Höhe, wo eine Leiter nicht reicht. Du kaufst sie im Ortsverband für 38.000 Credits, eine Erweiterung brauchst du dafür nicht. Ziehen können sie GKW, MzGW und MLW 5
- **Vier neue Einsätze für die Hubarbeitsbühne:** lose Dachbleche an einer Halle, lockere Fassadenplatten an einem Bürohaus, eine abgebrochene Baumkrone über einem Spielplatz und ein beschädigtes Hochregal
- **Echte Wache übernehmen:** Das Spiel versteht jetzt mehr Schreibweisen von THW-Anhängern, zum Beispiel „BrG Bagger“, „Anh SEA 85“, „Anh ÖGA-Boot“, „Anhänger Logistik 1,3 t“, „Anhänger 1,8 t“, „Anhänger BDF“, „Anhänger Drucklufterzeuger“, „Anhänger Plane/Spriegel“ und „Anhänger Lichtmast“. Gibt es den genauen Anhänger im Spiel nicht, schlägt es den ähnlichsten vor. Du kannst ihn vor dem Kauf ändern

## 0.131.0

Du kannst Personal jetzt von einer Wache auf eine andere verlegen.

Stand 2026-12-31.

### Für Spieler

- **Personal verlegen:** Hat eine Wache zu viele Leute und eine andere zu wenige, musst du niemanden mehr entlassen und neu anwerben. Öffne die Wache, wähle unter „Personal“ die Leute aus und drücke auf „Personal verlegen“. Dann suchst du die neue Wache und ein Fahrzeug aus, das sie hinbringt. Ausbildungen und Erfahrung nehmen alle mit
- **Das Fahrzeug fährt wirklich hin:** Du siehst es auf der Karte. Eine weitere Person sitzt am Steuer, setzt die anderen an der neuen Wache ab und fährt wieder zurück. Mitfahren kann also eine Person weniger, als das Fahrzeug Plätze hat. Bis es zurück ist, steht es auf Status 6 und lässt sich nicht alarmieren
- **Bearbeitungsgebühr:** Ein bisschen Papierkram gehört dazu. Das Verlegen kostet 150 Credits je Person, den Betrag siehst du vor der Abfahrt
- **Das ist zu beachten:** Beide Wachen gehören zur selben Organisation, die neue ist fertig gebaut und hat Platz für die Leute. Auf der alten Wache bleibt mindestens das Grundpersonal mit seinen Ausbildungen. Wer gerade im Einsatz oder in einem Lehrgang ist, kann nicht wechseln. Sind die Leute angekommen, besetzen sie auf einer hauptamtlichen Wache gleich Fahrzeuge, denen jemand fehlt. Wechselt jemand von einer ehrenamtlichen auf eine hauptamtliche Wache, bekommt er dort Gehalt

## 0.130.0

Bagger und Stapler des THW fahren nicht mehr selbst zum Einsatz, ein Lkw bringt sie auf dem Tieflader hin.

Stand 2026-12-31.

### Für Spieler

- **Kettenbagger, Schreitbagger und Geländestapler kommen auf dem Tieflader:** Wie in echt werden sie für den Transport verladen und von einem Lkw gezogen. Sie sind damit so schnell am Einsatzort wie der Lkw und kriechen nicht mehr mit eigener Kraft über die Landstraße. Beim Alarmieren wählst du das Zugfahrzeug aus, das Gerät ist dann dabei
- **Diese Fahrzeuge ziehen sie:** den Kettenbagger der Lkw K 9, den Schreitbagger der Lkw K 9, der MLW 5, der MzGW der Schweren Bergung und der GKW, den Geländestapler der Lkw 9 Lkr Log-MW, der MLW 4 Log-VG, der Lkw 7 Lbw Log-V und der Lkw K 9. Jeder zieht nur einen Anhänger. Im Zugfahrzeug muss jemand mit der passenden Ausbildung sitzen, „Räumgerät“ für die Bagger und „Geländestapler“ für den Stapler
- **Was du schon hast, wird umgestellt:** Steht dein Bagger oder Stapler auf seiner Wache, stellt ihn das Spiel nach wenigen Minuten von selbst auf einen Tieflader. Das kostet nichts, und beim Verkauf zählt weiter, was du bezahlt hast. Ist er gerade im Einsatz, kommt er danach dran. Steht beim Kettenbagger schon dein leerer Tieflader, wird der benutzt und sein Stellplatz frei
- **Kein Platz oder kein Lkw?** Ohne freien Platz für den Anhänger fährt das Gerät vorerst weiter selbst. Baue dann einen Anhänger-Stellplatz, den Rest macht das Spiel. Ist der passende Lkw gerade unterwegs, wartet das Spiel auf ihn. Hat die Wache keinen, steht der Tieflader dort, bis du einen kaufst. Zieht der Lkw schon einen anderen Anhänger, musst du ihn selbst umhängen. Ohne Zugfahrzeug rückt das Gerät nicht aus
- **Im Kaufmenü:** Bagger und Stapler findest du jetzt bei den Anhängern. „Kettenbagger auf Tieflader“ kostet so viel wie bisher Bagger und Tieflader zusammen und zählt am Einsatz auch als beides. Der leere Tieflader bleibt für andere Transporte im Spiel
- **Alarmvorlagen:** Stand ein Bagger oder Stapler in deiner Vorlage, sucht sie jetzt das Zugfahrzeug mit dem Gerät. Verlangt sie Kettenbagger und Tieflader einzeln, streiche den Tieflader, denn ein Fahrzeug zählt in einer Vorlage nur einmal
- **Das fällt weg:** Funkrufname, Notizen, eigenes Bild, Presslufthorn und Umrüstungen des Geräts, dazu Einstellungen wie „Reserve“ oder „außer Dienst“. Stelle sie bei Bedarf am Zugfahrzeug ein. Handeln kannst du Anhänger nicht. Was gerade auf dem Fahrzeugmarkt steht, bleibt dort, bis das Angebot abläuft. Bilder für Anhänger gibt es weiterhin über Grafikpacks
- **Baupläne und „Echte Wache übernehmen“** planen ab jetzt gleich das Gerät auf dem Tieflader ein. Laufende Baupläne sind schon umgestellt. Steht darin auch noch ein leerer Tieflader, wird er zusätzlich gekauft

## 0.129.0

Zum Jahreswechsel meldet sich das Team bei allen Spielern.

Stand 2026-12-31.

### Für Spieler

- **Frohes neues Jahr vom Team:** Am 1. Januar um Punkt 0:00 Uhr öffnet sich im Spiel ein Fenster, in dem euch das Team ein frohes neues Jahr wünscht. Schläfst du schon oder bist unterwegs, siehst du es beim nächsten Anmelden, bis einschließlich 3. Januar. Auch auf unserem Discord steht der Gruß pünktlich um Mitternacht bei den Ankündigungen

### Für das Team

- **Neujahrsgruß jedes Jahr von selbst:** Ihr müsst nichts dafür tun. Der Text steht ab dem 25. Dezember unter „Kommunikation“ bei den Pop-ups, dort könnt ihr ihn ändern oder löschen. Im Spiel und auf Discord steht immer derselbe. Ganz abschalten lässt sich der Gruß unter „System“ bei den Funktionen

## 0.128.0

Das Spiel braucht auf vollen Karten weniger Leistung, und wenn es trotzdem ruckelt, misst es selbst, woran das liegt.

Stand 2026-12-31.

### Für Spieler

- **Ruckeln messen:** Unter „Einstellungen“ → „Karte und Grafik“ gibt es bei der Grafik den Knopf „Ruckeln messen“. Du spielst 20 Sekunden ganz normal weiter, am besten machst du genau das, was sonst ruckelt. Danach steht oben, wie viele Bilder je Sekunde du hattest, wie oft es gestockt hat und ob es eher am Spiel, an deinem Browser oder an der Verbindung liegt. Am genauesten geht das mit Chrome, Edge oder Opera, andere Browser verraten nicht, ob gerade das Spiel rechnet
- **Messung an das Team schicken:** Mit „An das Team schicken“ öffnet sich ein Ticket, in dem die Messung schon steht. Vor dem Absenden siehst du genau, was mitgeht. Ohne deinen Klick wird nichts übertragen. Meldest du einen Fehler über „Hilfe“ → „Tickets“, kannst du von dort aus ebenfalls erst messen, dein angefangener Text bleibt dabei stehen
- **Automatische Grafik geht wieder hinauf:** Bisher blieb „Automatisch“ nach einem Ruckeln für immer auf der kleineren Stufe. Läuft es jetzt länger flüssig, geht es Stufe für Stufe wieder hinauf, nach einem Ruckeln frühestens am nächsten Tag und nach jedem weiteren später. Hast du die Stufe selbst gewählt, bleibt sie, wie sie ist
- **Lange Einsatzliste läuft leichter:** Einsätze, die du gerade nicht siehst, zeichnet und bewegt der Browser nicht mehr mit. Das entlastet vor allem Spieler mit vielen offenen Einsätzen
- **Karte läuft leichter:** Stauschilder außerhalb deines Ausschnitts rechnet die Karte beim Verschieben und Zoomen nicht mehr mit

### Für das Team

- **Messwerte im Ticket:** Unter „Gerät des Spielers“ steht jetzt, ob die Grafikstufe automatisch oder selbst gewählt ist. Hat der Spieler gemessen, stehen dort auch Bilder je Sekunde, Aussetzer, Antwortzeit des Servers, die Stellen im Spiel, die am längsten rechnen, und wie viele Fahrzeuge, Wachen und Einsätze er hat

## 0.127.0

Die Rechte im Team lassen sich viel genauer vergeben, und Teamkonten kann der Owner jetzt direkt löschen.

Stand 2026-12-31.

### Für das Team

- **Rechte genauer vergeben:** Aus 24 Rechten sind 62 geworden. In fast jedem Bereich darf ein Rang jetzt entweder nur ansehen oder auch einzelne Dinge ändern. Im Live-Leitstand gibt es zum Beispiel eigene Rechte fürs Ansehen, für das Erstellen von Einsätzen, das Ändern laufender Einsätze, das Beenden, das Zurückholen von Fahrzeugen und die Bereitstellungsräume
- **Übersichtlich sortiert:** Unter „Team und Rechte“ stehen die Rechte nach Bereichen geordnet, vom Live-Leitstand bis zur Sicherheit. Unter jedem Recht steht, was es erlaubt. Mit „Alle“, „Nur ansehen“ und „Keine“ stellst du einen ganzen Bereich auf einmal ein
- **Ansehen kommt von selbst dazu:** Wer etwas ändern darf, darf es auch sehen. Setzt du den Haken beim Ändern, kommt der fürs Ansehen mit
- **Nur zum Ansehen:** Fehlt dir das Recht zum Ändern, siehst du die Seite trotzdem. Knöpfe und Felder sind dann gesperrt oder ausgeblendet, und ein Hinweis nennt den Grund
- **Es bleibt, wie es war:** Jeder Rang behält beim Update alles, was er bisher durfte. Weniger darf er erst, wenn der Owner das einstellt
- **Teamkonten löschen:** Der Owner findet unter „Team und Rechte“ bei jedem Mitglied den Knopf „Konto löschen“. Das Konto ist danach mit allen Gebäuden und Fahrzeugen endgültig weg. Soll jemand nur aus dem Team und weiterspielen, wählst du beim Rang „Spieler (aus dem Team)“
- **Instagram auch mit neuen Apps verbinden:** Meta gibt neuen Apps andere Zugangsschlüssel als früher, sie entstehen über „Unified login“. Das Spiel nimmt jetzt beide Arten an. Ein Schlüssel der neuen Art läuft meist nie ab. Die Anleitung unter „Server und KI“ → „Discord“ → „Instagram“ erklärt beide Wege

## 0.126.0

Beendete Einsätze und alte Buchungen werden nach 12 Monaten gelöscht, und das Team bekommt auf Discord einen eigenen Bereich.

Stand 2026-12-31.

### Für Spieler

- **Alte Daten werden gelöscht:** Beendete Einsätze und alte Buchungen löscht das Spiel nach 12 Monaten von selbst. Aus dem Verlauf verschwinden sie dann. Deine Credits, deine Laufbahn, deine Auszeichnungen und die Zahlen deines Verbunds bleiben aber, wie sie sind. Auch beim Verkaufen und Abreißen bekommst du genauso viel zurück wie vorher. In der Datenschutzerklärung steht es ebenfalls

### Für das Team

- **Teamzentrale auf Discord:** Ein neuer Bereich mit fünf Kanälen, den nur das Team sieht. Er kommt nach dem Update von selbst dazu
- **Team-Übersicht:** Eine Nachricht zeigt, wie viele Spieler online sind, welche Tickets offen sind, was in der Moderation wartet, wie viele Bewerbungen neu sind, welche Aufgaben offen sind und wer gerade fehlt. Sie aktualisiert sich jede Minute
- **Aufgaben:** Mit „Neue Aufgabe“ legst du an, was zu tun ist, auf Wunsch mit Termin. Wer sich kümmert, drückt „Übernehmen“ und am Ende „Erledigt“. Am Tag des Termins erinnert der Bot ab 9 Uhr
- **Abwesenheiten:** Mit „Abwesend melden“ trägst du ein, wann du nicht da bist. Ist die Zeit um, verschwindet der Eintrag. Bist du früher zurück, drückst du „Ich bin wieder da“
- **Ankündigungen:** Mit „Neue Ankündigung“ schreibst du dem ganzen Team, der Bot erwähnt dabei alle Teamrollen
- **Bewerbungen:** Neue Bewerbungen meldet der Bot jetzt in einem eigenen Kanal statt zwischen den Meldungen der Moderation, weiter ohne Namen
- **Statistik:** Beim Zeitraum von 730 Tagen fehlen Einsätze und Buchungen, die schon gelöscht sind. Bei den Zahlen steht das dabei, in den Diagrammen sind diese Monate leer. Den Vergleich mit dem Jahr davor gibt es bei diesen Zahlen nicht mehr

## 0.125.0

Drei neue Fahrzeuge für deine Rettungswache: Kommandowagen, Sichtereinsatzfahrzeug und Wünschewagen.

Stand 2026-12-31.

### Für Spieler

- **Sichtereinsatzfahrzeug (SEF):** Bei vielen Verletzten geht der Sichter von einem zum anderen und legt fest, wer zuerst versorgt und gefahren wird. Das SEF kostet 18.000 Credits und hat Platz für 2 Personen. Eine davon braucht den Lehrgang Organisatorischer Leiter. Dafür zählt das Fahrzeug bei Einsätzen auch als Kommandowagen OrgL
- **Kommandowagen Rettungsdienst (KdoW RD):** Er führt den Rettungsdienst vor Ort, kostet 8.000 Credits und braucht keinen Lehrgang. Bis zu 3 Personen fahren mit. Er zählt auch als Einsatzleitwagen
- **Wünschewagen:** Er bringt schwer kranke Menschen noch einmal an einen Ort, der ihnen viel bedeutet. Er kostet 22.000 Credits, hat Platz für 3 Personen, braucht keinen Lehrgang und fährt ohne Blaulicht
- **Zwölf neue Einsätze:** Für den Sichter gibt es einen verunglückten Schulbus, Reizgas in der Schule, Kohlenmonoxid im Vereinsheim und eine Vollbremsung der Straßenbahn. Der Kommandowagen ordnet zwei Unfallstellen, ein Pflegeheim ohne Strom und einen Stadtlauf bei Schwüle. Der Wünschewagen fährt ans Wasser, ins Stadion, zur Hochzeit der Enkelin, ins Konzert und auf den alten Hof
- **„Echte Wache übernehmen“** erkennt diese Fahrzeuge jetzt auf Rettungswachen, auch wenn in der Liste nur „KdoW“ oder „Sichterfahrzeug“ steht. Hast du deine Wache schon übernommen, kaufst du sie einfach dazu

## 0.124.0

Ruckelt das Spiel bei dir, kann dich das Team jetzt noch einmal nach den technischen Daten deiner Geräte fragen.

Stand 2026-12-31.

### Für Spieler

- **Neue Frage vom Team:** Hast du die Frage nach den technischen Daten deiner Geräte abgelehnt oder weggeklickt, kann das Team sie dir noch einmal stellen, zum Beispiel wenn du ein Ruckeln gemeldet hast. Im Fenster steht dann, dass sie vom Team kommt. Du darfst wieder ablehnen und hast dadurch keine Nachteile. Bis du antwortest, bleibt alles, wie du es zuletzt entschieden hast

### Für das Team

- **Frage erneut senden:** Auf der Seite eines Spielers gibt es im Reiter „Technische Daten“ den Knopf „Frage erneut senden“. Ist der Spieler gerade im Spiel, sieht er die Frage sofort, sonst beim nächsten Besuch. Darunter siehst du, ob sie noch unterwegs ist oder wann er sie zuletzt gesehen hat

## 0.123.2

Den Wochencode von Discord lösen jetzt nur noch Spieler ein, die ihr Spielkonto mit Discord verknüpft haben.

Stand 2026-12-31.

### Für Spieler

- **Wochencode nur mit Verknüpfung:** Damit das Spiel den Code annimmt, muss dein Spielkonto mit Discord verknüpft sein. Das gilt auch für den Code, der gerade läuft. Hast du ihn schon eingelöst, behältst du deine Credits
- **Direkt verknüpfen:** Bist du noch nicht verknüpft, steht unter „Belohnungen“ → „Boni“ beim Wochencode statt des Eingabefelds der Knopf „Mit Discord verknüpfen“. Kommst du über den Knopf unter der Nachricht auf Discord, merkt sich das Spiel den Code und trägt ihn nach dem Verknüpfen für dich ein, solange du das Spiel im selben Tab offen lässt
- **Sofort bereit:** Gibst du den Code zum Verknüpfen auf Discord ein, während das Spiel offen ist, kannst du den Wochencode gleich danach einlösen, ohne neu zu laden

### Für das Team

- **Haken ist gesetzt:** „Nur mit verknüpftem Discord-Konto einlösen“ ist auf der Seite „Wochencode“ jetzt an. Ihr könnt ihn dort jederzeit wieder ändern, der Bot passt die Nachricht auf Discord an
- **Hinweis bei abgeschaltetem Verknüpfen:** Ist das Verknüpfen aus, warnt die Seite, dass neue Spieler dann keinen Code einlösen können

## 0.123.1

Vor jeder globalen Großschadenslage bekommst du jetzt sicher Bescheid, sobald du Fahrzeuge in den Bereitstellungsraum schicken kannst.

Stand 2026-12-31.

### Für Spieler

- **Aufruf zur globalen Großschadenslage:** Sobald der Bereitstellungsraum für eine Lage offen ist, normalerweise zwölf Stunden vor dem Beginn, öffnet sich im Spiel ein Fenster. Es zeigt, wie lange es noch dauert, wo der Raum liegt und wann es losgeht. Mit „Bereitstellungsraum öffnen“ schickst du gleich Fahrzeuge hin
- **Auch wenn du gerade nicht da warst:** Wer erst später ins Spiel kommt, sieht das Fenster beim nächsten Öffnen, solange die Lage noch nicht begonnen hat. Bist du im Spiel, hörst du dazu einen Ton. Nach „Später“ kommt das Fenster zu dieser Lage nicht noch einmal, der Hinweis oben bleibt stehen
- **Behoben: keine Ankündigung bei schon offenen Räumen:** Nutzte eine Lage einen Bereitstellungsraum, der bereits offen war, blieb es im Spiel und auf Discord still. Jetzt wird jede Lage einzeln angekündigt, auf Discord mit Erwähnung der Rolle für Großschadenslagen

### Für das Team

- **Updates bei vollem Server:** Sind beim Neustart viele Spieler online, wartet das Update jetzt länger auf das Spiel und wiederholt seine Prüfungen, statt nach dem ersten Aussetzer zur alten Version zurückzukehren
- **Grund bei gescheiterten Updates:** Die Meldung auf der Seite „Server“ nennt jetzt, woran es lag

## 0.123.0

Du möchtest Leitstelle-Live mitgestalten? Ab jetzt bewirbst du dich direkt im Spiel für das Team.

Stand 2026-12-30.

### Für Spieler

- **Bewerbung für das Team:** Links in der Leiste steht unter „Hilfe“ der neue Punkt „Ins Team“. Dort siehst du, für welche Posten gerade jemand gesucht wird und was die Aufgaben sind, zum Beispiel Support, Moderation oder Grafik
- **So geht es:** Posten auswählen, ein paar Fragen beantworten und abschicken. Unter dem Formular steht immer, was noch fehlt. Gibt es ein Mindestalter, bestätigst du es mit einem Haken, dein Geburtsdatum fragt das Spiel nicht ab
- **Stand verfolgen:** Im selben Fenster siehst du, ob deine Bewerbung eingegangen ist, gerade geprüft wird oder entschieden ist. Die Antwort des Teams kommt außerdem in dein Postfach
- **Zurückziehen:** Bis zur Entscheidung kannst du deine Bewerbung jederzeit zurückziehen, dann wird sie gelöscht. Lesen können sie nur die Teammitglieder, die darüber entscheiden

### Für das Team

- **Neue Seite „Bewerbungen“:** Hier liest du, wer sich beworben hat, siehst die wichtigsten Angaben zum Konto, schreibst Notizen für das Team und nimmst an oder lehnst ab, auf Wunsch mit eigener Nachricht an den Spieler. Schreiben zwei zugleich an der Notiz, warnt die Seite, bevor etwas verloren geht
- **Hinweis bei neuen Bewerbungen:** im Spiel, auf der Übersicht unter „Zu erledigen“ und auf Discord im Protokollkanal der Moderation, dort ohne Namen, solange der Bot auch sonst Neues aus der Moderation meldet
- **Fair entscheiden:** Über die eigene Bewerbung und die von Leuten mit gleichem oder höherem Rang entscheidet nur der Owner
- **Formular selbst gestalten:** Posten, Fragen, Mindestalter, Wartezeit und der Text über dem Formular lassen sich ändern. Mit einem Haken je Posten legst du fest, was gerade gesucht wird

## 0.122.0

Auf unserem Discord gibt es jetzt jede Woche einen exklusiven Code, der dir im Spiel Credits bringt.

Stand 2026-12-30.

### Für Spieler

- **Exklusive Wochencodes:** Jede Woche steht auf unserem Discord im Kanal „wochencode“ ein neuer Code, den es nirgendwo sonst gibt. Du gibst ihn im Spiel ein und bekommst sofort Credits, zum Start sind es 10.000 je Code
- **So löst du ihn ein:** unter „Belohnungen“ → „Boni“ in das Feld „Exklusiver Wochencode von Discord“ tippen. Groß- und Kleinschreibung und der Strich sind egal. Noch schneller geht es mit dem Knopf „Im Spiel einlösen“ unter der Nachricht auf Discord, dann ist der Code schon eingetragen
- **Er gilt bis zum nächsten:** Jeden Code löst du einmal ein. Sobald auf Discord ein neuer steht, ist der alte abgelaufen, also schau jede Woche vorbei. Wann der nächste kommt, steht im Spiel und auf Discord dabei
- **Hinweis im Spiel:** Liegt ein neuer Code bereit, siehst du das oben im Spiel und links in der Leiste bei „Discord“. Dort steht auch, wie viele Credits auf dich warten. Mit dem Kreuz schließt du den Hinweis, zum selben Code kommt er dann nicht wieder
- **Noch nicht auf Discord?** Das Spiel erinnert dich ab jetzt deutlicher daran, was du dort bekommst: einmalig 15.000 Credits für das Verknüpfen deines Kontos und dazu jede Woche den exklusiven Code. Schließt du den Hinweis, bleibt er drei Tage oder bis zum nächsten Code weg

### Für das Team

- **Wochencode einstellen:** unter „Server und KI“ → „Discord“ → „Wochencode“. Dort wählst du Wochentag, Uhrzeit, Credits und wen der Bot benachrichtigt. Du siehst die letzten Codes und wie oft sie eingelöst wurden, und mit „Jetzt neuen Code“ stellst du sofort einen neuen auf Discord
- **Nur für Verknüpfte:** Auf Wunsch lösen den Code nur Spieler ein, die ihr Konto mit Discord verknüpft haben. Zu Beginn ist das aus, dann reicht der Code

## 0.121.0

Im Forum haben Themen jetzt Markierungen wie auf Discord, und ist dein Thema erledigt, bestätigst du das Schließen mit einem Knopf.

Stand 2026-12-30.

### Für Spieler

- **Markierungen im Forum:** Themen tragen jetzt kleine Schilder wie „Einsteiger“, „Karte“ oder „Gelöst“. So siehst du schon in der Liste, worum es geht und wie weit eine Sache ist. Jeder Bereich hat eigene Markierungen, das Team legt sie fest
- **Selbst auswählen:** Eröffnest du ein Thema, tippst du passende Markierungen an, höchstens fünf. In manchen Bereichen ist eine davon Pflicht, dann steht das dabei. Später änderst du sie bei deinem Thema unter „Titel und Markierungen“. Einige wie „Geplant“ oder „Behoben“ vergibt nur das Team
- **Nach Markierungen filtern:** Über der Liste eines Bereichs stehen alle Markierungen. Ein Klick zeigt nur die Themen, die sie tragen
- **Auf Discord dasselbe:** Verbundene Bereiche nutzen dort die Tags des Forenkanals. Markierst du einen Beitrag auf Discord, erscheint das auf der Website, und umgekehrt
- **Ist dein Thema erledigt?** Hält das Team dein Thema für fertig, fragt es dich. Du bekommst eine Nachricht in dein Postfach im Spiel und siehst im Thema zwei Knöpfe: „Ja, Thema schließen“ und „Noch offen“. In verbundenen Bereichen stehen die Knöpfe auch im Beitrag auf Discord. Antworten kannst du dort, wenn du den Beitrag auf Discord eröffnet hast oder dein Spielkonto verknüpft ist
- **Geschlossen heißt nicht gelöscht:** Nach deiner Zustimmung schreiben Spieler dort nichts mehr. Lesen kann man alles weiterhin, auf der Website und auf Discord

### Für das Team

- **Markierungen verwalten:** im Admin-Bereich unter „Kommunikation“ → „Forum“, beim Bereich auf „Bearbeiten“. Dort legst du Name, Emoji und Reihenfolge fest, bestimmst, was nur das Team vergibt, und ob ein neues Thema eine Markierung braucht
- **Befehl „/beitrag-fertig“:** Gib ihn auf Discord in einem Forumsbeitrag ein. Der Verfasser bekommt dort die Frage mit den Knöpfen. Im Forum macht das der Knopf „Fertig? Verfasser fragen“. Meldet sich niemand, schließt du das Thema wie bisher selbst

## 0.120.0

Der Geländestapler des THW muss nicht mehr selbst zum Einsatz fahren: Ein Lkw bringt ihn auf dem Tieflader hin.

Stand 2026-12-30.

### Für Spieler

- **Neuer Anhänger „Geländestapler auf Tieflader“:** Selbst fährt der Geländestapler höchstens 30 km/h und ist zu weiter entfernten Einsätzen lange unterwegs. Auf dem Tieflader kommt er so schnell an wie der Lkw, der ihn zieht. Der Anhänger kostet 33.000 Credits und zählt am Einsatz genauso als Geländestapler
- **Diese Fahrzeuge ziehen ihn:** der Lkw 9 Lkr Log-MW, der MLW 4 Log-VG, der Lkw 7 Lbw Log-V und der Lkw K 9. Im Lkw muss jemand mit der Ausbildung „Geländestapler“ sitzen. Jeder Lkw zieht nur einen Anhänger
- **Deinen Stapler behältst du:** Hast du schon einen, öffne ihn und wähle „Auf einen Tieflader stellen“. Du zahlst nur den Unterschied von 12.000 Credits. Der Anhänger übernimmt den Platz aus der THW-Erweiterung oder steht auf einem Anhänger-Stellplatz. Er wird gleich an einen freien passenden Lkw gehängt, und beim Verkauf zählt auch, was du damals für den Stapler bezahlt hast. Funkrufname, eigenes Bild, Presslufthorn und Umrüstungen fallen dabei weg, und zurück geht es nicht
- **Wo du ihn bekommst:** auf Ortsverbänden mit der Erweiterung „Trupp Logistik-Verbrauchsgüterversorgung“ oder „Fachgruppe Logistik-Materialwirtschaft“. Dort teilt er sich den Platz mit dem Geländestapler. Für beide zusammen brauchst du einen weiteren Platz: einen freien Stellplatz für den Stapler oder einen Anhänger-Stellplatz für den Tieflader
- **Der bisherige Geländestapler bleibt im Spiel:** Du kannst ihn weiter kaufen, für Einsätze in der Nähe reicht er aus
- **„Echte Wache übernehmen“** erkennt „Tieflader mit Geländestapler“ in deiner Fahrzeugliste

## 0.119.1

Der Server hält jetzt auch dann durch, wenn sehr viele Fahrzeuge unterwegs sind und viele von euch gleichzeitig ins Spiel kommen.

Stand 2026-12-30.

### Für Spieler

- **Schutz vor Abstürzen:** Waren in einem Verbund oder bei einer globalen Großschadenslage sehr viele Fahrzeuge auf langen Strecken unterwegs, wurde dein Spielstand beim Laden riesig. Luden dann viele Spieler gleichzeitig, reichte der Speicher des Servers nicht, und er startete neu. Danach luden wieder alle auf einmal, und es konnte von vorn losgehen. Jetzt ist der Spielstand in solchen Lagen viel kleiner, und der Server bearbeitet nur so viele auf einmal, wie er schafft
- **Schnelleres Laden bei großen Lagen:** Auch auf dem Handy und bei langsamer Verbindung kommst du schneller ins Spiel
- **Bei großem Andrang** kann das Laden länger dauern. Schafft es der Server nicht gleich, siehst du „Gerade ist viel los“. Das Spiel fragt dann von selbst weiter, du musst nichts tun
- **Strecken auf der Karte:** Erst wenn viele deiner Fahrzeuge gleichzeitig auf langen Strecken unterwegs sind, werden ihre Strecken beim Laden vereinfacht. Ganz nah herangezoomt siehst du dann kleine Abweichungen von der Straße. Fahrzeit und Ankunft ändern sich nicht

## 0.119.0

Das TSF-L kommt ins Spiel: ein kleines Löschfahrzeug, das auch Material an die Einsatzstelle bringt.

Stand 2026-12-30.

### Für Spieler

- **Neues Fahrzeug TSF-L (Tragkraftspritzenfahrzeug Logistik):** In Bayern steht es in vielen kleinen Feuerwehren und löst dort ältere TSF und LF 8 ab. Es kostet 9.500 Credits, nimmt eine Staffel mit (1/5, also bis zu 6 Einsatzkräfte) und hat eine Tragkraftspritze mit 1.000 l/min. Einen Wassertank hat es wie das TSF nicht. Du kaufst es auf jeder Feuerwache, auch als erstes Fahrzeug einer neuen Wache
- **Löschfahrzeug und Logistik in einem:** Das TSF-L zählt bei Einsätzen als Löschfahrzeug und als Logistikfahrzeug, auch beides gleichzeitig. Du brauchst dafür keinen zusätzlichen Gerätewagen
- **Ladefläche für Rollcontainer:** 15 Plätze sind frei, das reicht für einen großen oder einen kleinen Rollcontainer. Du hast die Wahl aus elf, darunter Schlauch/Wasser (klein), Öl, Unwetter/Starkregen, Licht, Tragkraftspritze, Waldbrand und Tierrettung. Mit dem Schlauch-Container verlegt das TSF-L lange Schlauchleitungen und zählt zusätzlich als Schlauchwagen. Im FTZ lässt sich die Ladefläche vergrößern. Rollcontainer brauchen wie bisher die Erweiterung „Lagerraum“, manche dazu ihre eigene, etwa „Waldbrand“ oder „Tierrettung“
- **Anhänger:** Das TSF-L zieht dieselben Anhänger wie das TSF-W, zum Beispiel den Schlauchanhänger oder ein Boot
- **Sechs neue Einsätze für das TSF-L:** ein brennender Schuppen, bei dem es Wasser nur aus dem Weiher gibt, ein Werkstattbrand, der wieder aufflammt und bei dem die Schläuche knapp werden, ein vom Hochwasser abgeschnittener Weiler, eine lange Ölspur durch das Dorf, bei Hitze ein brennendes Stoppelfeld am Waldrand und ein Ort ohne Wasser, weil die Brunnenpumpe ausgefallen ist. Sie kommen, sobald du ein TSF-L und genug weitere Fahrzeuge hast
- **Funkrufname:** In Bayern bekommt das TSF-L die Kennung 44, in den anderen Bundesländern die des TSF
- **„Echte Wache übernehmen“** erkennt „TSF-L“ in deiner Fahrzeugliste jetzt als eigenes Fahrzeug. Bisher wurde daraus ein normales TSF

## 0.118.0

Leitstelle-Live gibt es jetzt auf den Tasten deines Stream Decks.

Stand 2026-12-30.

### Für Spieler

- **Plugin für das Elgato Stream Deck:** Klingelt die 112, blinkt eine Taste rot, und ein Druck nimmt den Notruf an. 15 verschiedene Tasten und 3 Drehregler stehen zur Auswahl. Sie zeigen immer den aktuellen Stand und lösen im Spiel dasselbe aus wie ein Klick
- **So richtest du es ein:** Unter „Einstellungen“ → „Stream Deck“ in der Leiste links lädst du das Plugin herunter und öffnest es mit einem Doppelklick. Danach ziehst du in der App „Stream Deck“ eine Taste auf dein Gerät, holst im Spiel einen Code und gibst ihn dort ein. Dein Passwort braucht das Plugin nie. Du brauchst die App ab Version 7.1 für Windows oder macOS
- **Rufe annehmen:** eigene Tasten für Notruf, Einzelruf und Sprechwunsch. Beim Sprechwunsch stellst du ein, ob du das Krankenhaus selbst aussuchst oder das Fahrzeug gleich zum nächsten passenden fährt
- **Einsätze abarbeiten:** Eine Taste zeigt, wie viele Einsätze offen und wie viele unversorgt sind, und öffnet den nächsten davon. Weitere Tasten blättern durch die Liste, wählen passende Fahrzeuge oder eine AAO-Vorlage aus, alarmieren und springen auf Wunsch gleich zum nächsten Einsatz, zeigen den Einsatz auf der Karte, geben ihn für den Verbund frei oder schicken übrige Fahrzeuge heim
- **Fahrzeuge im Blick:** Leg ein Lieblingsfahrzeug auf eine Taste, sie zeigt seinen Funkstatus in der passenden Farbe. Eine andere zählt, wie viele Fahrzeuge einer Organisation gerade frei, auf Anfahrt oder am Einsatz sind
- **Dazu:** Credits, 18 Fenster des Spiels zum direkten Öffnen, Ton aus und an, Karte zoomen
- **Drehregler:** Auf dem Stream Deck + änderst du mit den Reglern die Lautstärke, zoomst die Karte oder blätterst durch die Einsätze
- **Gut zu wissen:** Das Spiel muss im Browser geöffnet sein, darf aber im Hintergrund liegen. Hast du mehrere Fenster offen, gehen die Tasten an das, das du zuletzt benutzt hast. Verbundene Geräte siehst und trennst du an derselben Stelle in den Einstellungen. Nach einem neuen Passwort verbindest du sie neu

### Für das Team

- Das Stream Deck lässt sich im Admin-Bereich bei den Einstellungen unter „Funktionen“ abschalten. Verbundene Geräte zeigen dann „abgeschaltet“

## 0.117.0

Warst du länger nicht im Dienst, meldet sich deine Leitstelle jetzt auf Discord bei dir.

Stand 2026-12-30.

### Für Spieler

- **Deine Leitstelle ruft dich zurück:** Hast du dein Konto mit Discord verknüpft und 5 Tage nicht gespielt, schickt dir der Bot eine Direktnachricht. Darin melden sich zum Beispiel deine Disponenten, die ohne dich nicht weiterwissen, oder der Löschzug, der endlich wieder ausrücken will. Es gibt zwölf verschiedene Nachrichten, und beim nächsten Mal kommt eine andere
- **Nur einmal je Pause:** Du bekommst eine Nachricht, danach ist Ruhe. Erst wenn du wieder gespielt hast und dann erneut 5 Tage weg warst, meldet sich der Bot noch einmal. Er schreibt nur zwischen 10 und 20 Uhr
- **Mit einem Klick zurück:** Unter der Nachricht führt ein Knopf direkt ins Spiel
- **Abschalten geht immer:** entweder mit dem Knopf „Nicht mehr erinnern“ unter der Nachricht oder im Spiel in den Einstellungen unter „Konto“ beim Abschnitt „Discord“. Dort schaltest du die Erinnerung auch wieder ein
- **Voraussetzung:** Du musst Direktnachrichten vom Server erlauben, sonst kommt der Bot nicht durch

### Für das Team

- **Neue Seite „Erinnerung nach Pause“** im Admin-Bereich bei Discord: an- und ausschalten, Zahl der Tage ändern, eigene Texte schreiben und eine Probe an dich selbst schicken. Dazu siehst du, wie viele Spieler eine Nachricht bekommen haben und wie viele danach zurückgekommen sind

## 0.116.0

„Echte Wache übernehmen“ erkennt mehr Fahrzeuge des Katastrophenschutzes, und mit dem Motorrettungsboot kommt ein neues Boot aufs Wasser.

Stand 2026-12-29.

### Für Spieler

- **Motorrettungsboot (MRB):** ein neues Boot auf Anhänger für 10.000 Credits. Du kaufst es auf der Wasserrettungswache, auf der Feuerwache mit der Erweiterung „Wasserrettung“ und im Ortsverband Rettungsdienst mit der Erweiterung „Wasserwacht“. Im Zugfahrzeug muss jemand mit dem Lehrgang für Bootsführer sitzen. Bei allen Einsätzen, die ein Rettungsboot verlangen, zählt es ebenfalls
- **Vier neue Einsätze für das Motorrettungsboot:** ein Motorboot treibt ohne Antrieb, ein Surfer kommt nicht mehr ans Ufer, auf einem Ausflugsschiff ist jemand gestürzt, und Ausflügler sitzen auf einer Insel fest
- **Gerätewagen Betreuung (GW-Bt) auf Feuerwachen:** Bisher gab es ihn nur im Ortsverband Rettungsdienst. Jetzt kaufst du ihn auch auf Feuerwachen mit der Erweiterung „Verpflegungsdienst“. Deren zwei eigene Stellplätze gelten auch für ihn
- **Drei neue Betreuungseinsätze für die Feuerwehr:** eine Anlaufstelle bei Stromausfall, Anwohner während einer Bombenentschärfung und gestrandete Reisende am Bahnhof. Sie kommen nur, wenn du eine Feuerwache mit „Verpflegungsdienst“ hast
- **„Echte Wache übernehmen“ kennt mehr Kürzel:** GW-Bt, GW-V (Verpflegung), GW-WR (Wasserrettung) und MRB erkennt das Spiel jetzt auf Feuerwachen von selbst und schlägt die nötigen Ausbauten vor
- **Boot und Anhänger zählen zusammen:** Stehen in deiner Liste „MRB“ und „Anh-MRB“ in zwei Zeilen, macht das Spiel daraus ein Boot auf seinem Anhänger. Vorher hättest du zwei Boote bekommen. Das gilt genauso für Rettungsboote und Mehrzweckboote

### Für das Team

- Das Motorrettungsboot und die sieben Einsätze lassen sich im Admin-Bereich wie alle anderen ändern oder abschalten

## 0.115.0

Deine Rettungswache kann jetzt eine Bergwacht bekommen, und „Echte Wache übernehmen“ erkennt, welche Fahrzeuge zur Bergwacht gehören.

Stand 2026-12-29.

### Für Spieler

- **Erweiterung „Bergwacht“ für Rettungswachen:** Du findest sie bei deiner Rettungswache auf der Seite „Ausbau“. Sie kostet 200.000 Credits und baut 8 Stunden
  - Danach kaufst du auf der Rettungswache alle Fahrzeuge der Bergrettung: Bergrettungsfahrzeug, Geländefahrzeug mit Trageaufbau (Quad), Schneemobil, Gerätewagen Bergrettung, Einsatzfahrzeug Suchhunde, Gerätewagen Höhlenrettung und Drohnenfahrzeug
  - Vier eigene Stellplätze für diese Fahrzeuge sind dabei. Die Plätze für deine Rettungswagen bleiben also frei
  - Auch die Einsätze der Bergrettung entstehen jetzt bei dieser Wache. Eine eigene Bergrettungswache brauchst du dafür nicht
  - Wie bei der Bergrettungswache müssen in der Nähe Berge oder Felsen liegen, sonst lässt sich die Erweiterung nicht bauen
  - Für Seil und Winde, Suchhunde und Höhlenrettung brauchst du weiterhin ausgebildete Leute, für die Drohne auch. Diese Lehrgänge gibt es jetzt auch an der Rettungsdienstschule, eine Bergrettungsschule ist nicht nötig
- **Neues Fahrzeug „Schneemobil“:** Es kostet 16.000 Credits, hat Platz für zwei Leute und braucht keinen Lehrgang. Kaufen kannst du es auf der Bergrettungswache und auf der Rettungswache mit Bergwacht
- **Sechs neue Einsätze für das Schneemobil:** Verletzte auf der Skipiste, ein erschöpfter Langläufer, eine eingeschneite Berghütte, ein Snowboarder im Wald, ein umgekippter Hundeschlitten und zwei Jugendliche, die nach Liftschluss festsitzen. Sie kommen bei Schnee und Glätte, und nur, wenn du ein Schneemobil hast
- **„Echte Wache übernehmen“ liest „Bergwacht:“ als Überschrift:** Alles darunter ordnet das Spiel der Bergwacht zu, bis die nächste Überschrift kommt
  - Oft steht dort nur die Marke. „VW Transporter“ und „Land Rover“ werden dann zu Bergrettungsfahrzeugen, aus „Schneemobil“ wird das neue Schneemobil und aus „Quad“ das Geländefahrzeug mit Trageaufbau
  - Es geht auch in einer Zeile, zum Beispiel „Bergwacht: Land Rover, Quad“
  - Die Wache selbst bleibt eine Rettungswache mit ihren RTW und KTW. Die Erweiterung „Bergwacht“ nimmt das Spiel von selbst in den Bauplan auf
  - Kennt das Spiel im Abschnitt „Bergwacht:“ einen Eintrag nicht, steht er trotzdem in der Liste. Du wählst dann selbst aus, was es ist
- **MZF auf Rettungswachen:** Das Mehrzweckfahrzeug des Sanitätsdienstes gab es bisher nur im Ortsverband Rettungsdienst. Jetzt kaufst du es auch auf der Rettungswache. „Echte Wache übernehmen“ erkennt es dort ebenfalls, mit Funkrufname und Dienstzeiten wie „Mo.–Fr. 6–17 Uhr, Sa. 7–22 Uhr“

## 0.114.0

Nach einem Lehrgang entscheidest du jetzt selbst: Dein Personal fährt heim oder bleibt an der Schule und macht direkt mit dem nächsten Lehrgang weiter.

Stand 2026-12-29.

### Für Spieler

- **Folgelehrgang oder Heimfahrt:** Wenn du Leute zu einem Lehrgang schickst, wählst du unter „Nach dem Lehrgang“, wie es weitergeht
  - **Heimfahrt:** Das Personal kehrt wie bisher zur Wache zurück. Das ist voreingestellt, du musst also nichts ändern
  - **Folgelehrgang:** Das Personal bleibt vor Ort und beginnt direkt mit dem gewünschten Aufbaulehrgang. Die Fahrt nach Hause und wieder zur Schule fällt weg
  - Ganz oben in der Auswahl steht, was auf dem laufenden Lehrgang aufbaut, zum Beispiel erst Notfallsanitäter, dann Notarzt. Darunter folgen die anderen Lehrgänge dieser Schule, die für deine Leute passen
- **Überall, wo es Lehrgänge gibt:** in deinen eigenen Schulen, in Schulen des Verbunds und seiner Mitglieder, in den Schulen für alle und in der Wachenübersicht bei „Lehrgänge starten“. An den Schulen für alle geht es mit dem nächsten festen Termin weiter, so lange warten deine Leute dort
- **Auch nachträglich:** Sitzen deine Leute schon im Unterricht, stellst du beim Lehrgang unter „Danach“ um, so oft du willst und bis zum Ende. Läuft der Folgelehrgang, kannst du dort gleich den übernächsten wählen
- **Bezahlt wird erst beim Beginn:** Der Folgelehrgang kostet so viel wie sonst auch, abgebucht wird erst, wenn er wirklich anfängt. Teurer als bei deiner Wahl wird er nicht
- **Wenn es nicht klappt:** Reichen dann deine Credits nicht oder ist kein Lehrsaal oder Platz frei, fährt dein Personal heim. Du bekommst eine Meldung mit dem Grund
- **Fahrzeuge warten mit:** Ein Fahrzeug bleibt an der Schule, solange noch jemand von seinen Leuten lernt. Wer keinen Folgelehrgang besucht, wartet und fährt dann mit heim. Im Personal der Wache steht, was deine Leute gerade tun und was danach kommt
- **Wachenübersicht rechnet mit:** Wer schon für einen Folgelehrgang vorgesehen ist, zählt bei den fehlenden Ausbildungen als „in Ausbildung“
- **Technische Daten, das ändert sich:** Unser Team kann die technischen Daten deiner Geräte jetzt auch auf der Seite deines Kontos sehen, zusammen mit deinem Spielernamen. So können wir dir helfen, wenn das Spiel bei dir ruckelt
  - Das geht nur, wenn du es erlaubt hast. Hast du schon zugestimmt, fragen wir dich deshalb noch einmal. Bis du antwortest, sieht das Team deine Geräte nicht einzeln
  - Sagst du Nein, löschen wir alles, was gespeichert ist. In den Einstellungen unter „Konto“ kannst du deine Antwort jederzeit ändern

## 0.113.0

Du kannst uns helfen, das Spiel schneller zu machen: Wenn du möchtest, speichern wir technische Daten deiner Geräte.

Stand 2026-12-29.

### Für Spieler

- **Freiwillige Frage nach technischen Daten:** Bei manchen ruckelt das Spiel, und bisher wussten wir nicht, woran es liegt. Deshalb fragt dich das Spiel nach dem Start einmal, ob wir technische Daten deiner Geräte speichern dürfen
  - Gespeichert werden: Name der Grafikkarte, Zahl der Prozessorkerne, ungefährer Arbeitsspeicher, Art des Geräts, Betriebssystem, Browser mit Version, Größe und Anzeigefaktor des Bildschirms, deine eingestellte Grafik, die Bilder je Sekunde und wann du zuletzt auf dem Gerät gespielt hast
  - Dazu kommt eine zufällige Nummer, damit jedes Gerät nur einmal zählt. Sie liegt auch in deinem Browser und verschwindet, sobald du deine Erlaubnis zurücknimmst
  - Manches verrät der Browser nicht oder nur ungefähr. Den genauen Namen des Prozessors erfahren wir nie, und Firefox und Safari behalten den Arbeitsspeicher ganz für sich
  - Sagst du Nein, speichern wir nichts davon und fragen auch nicht noch einmal. Nachteile hast du keine, eine Belohnung für ein Ja gibt es aber auch nicht
  - Schließt du das Fenster ohne Antwort, fragen wir frühestens nach 14 Tagen wieder
- **Du behältst die Kontrolle:** In den Einstellungen steht unter „Konto“ der neue Abschnitt „Technische Daten“
  - Dort siehst du jedes gespeicherte Gerät mit allen Werten
  - Mit dem Schalter nimmst du deine Erlaubnis jederzeit zurück. Dann löschen wir sofort alles, was gespeichert ist
  - Ein Gerät, auf dem du 180 Tage nicht gespielt hast, löschen wir von selbst
- **Was das Team damit macht:** In den Statistiken sieht es nur Zahlen über alle Geräte zusammen, zum Beispiel, auf welchen Grafikkarten das Spiel ruckelt. Namen von Spielern stehen dort nicht. Bist du jünger als 16, frag bitte vorher deine Eltern
- **Alles zum Nachlesen:** Was wir speichern und warum, steht auch in der Datenschutzerklärung. Die Frage erscheint erst, wenn sie veröffentlicht ist

## 0.112.1

Wir haben das ganze Spiel auf Tempo, Sicherheit und Fehler geprüft. Es läuft jetzt vor allem bei globalen Großschadenslagen flüssiger.

Stand 2026-12-29.

### Für Spieler

- **Globale Großschadenslagen laufen flüssiger:** Sind viele Spieler mit vielen Fahrzeugen unterwegs, musste der Server bisher sehr viel rechnen. Das Alarmieren und das Laden des Spiels konnten dann mehrere Sekunden dauern
  - Der Server liest die langen Fahrstrecken nur noch, wenn er sie wirklich braucht. Auf der Karte fahren die Fahrzeuge wie bisher auf ihren Straßen
  - Der Stand einer globalen Lage kommt höchstens einmal je Sekunde bei dir an, statt bei jedem einzelnen Fahrzeug. Bei deinen eigenen Einsätzen und denen deines Verbunds ändert sich nichts
- **Ruhiger nach Unterbrechungen:** Nach einem Neustart des Servers oder einer Änderung durch das Team haben alle Spieler im selben Moment neu geladen. Jetzt verteilt sich das auf wenige Sekunden, und das Spiel ist schneller wieder da
- **Karte und Einsatzfenster:**
  - Wechselt ein Einsatz seinen Zustand, stimmt die Farbe jetzt auch, wenn mehrere Einsätze auf der Karte zu einem Punkt zusammengefasst sind
  - Ändert sich viel auf einmal, fragt das Einsatzfenster die Fahrzeiten nicht mehr ständig neu ab
- **Soundpacks:** Gibt es ein Fahrzeug nicht mehr, für das dein Soundpack einen Ton enthält, kannst du das Pack trotzdem speichern. Der überzählige Ton fällt einfach weg
- **Tickets:** Antwortest du auf ein erledigtes Ticket, öffnet es sich wieder und zählt zu deinen offenen Tickets. Hast du schon die Höchstzahl offen, sagt dir das Spiel das jetzt. Schließe dann zuerst ein anderes
- **Stummgeschaltete Spieler:** Eine Stummschaltung gilt jetzt auch für Bewerbungstexte, den Aushang, das Profil, die Rangnamen und das Gründen eines Verbunds. Ohne Text kannst du dich weiterhin bewerben
- **Grenzen gegen Dauerklicken:** Einige Aktionen, die den Server viel Arbeit kosten, haben jetzt eine Höchstzahl je Minute, zum Beispiel das Alarmieren und das Berechnen von Fahrzeiten. Beim normalen Spielen erreichst du sie nicht

## 0.112.0

THW-Ortsverbände bekommen eigene Stellplätze für Anhänger, bis zu zehn zusätzliche je Ortsverband.

Stand 2026-12-29.

### Für Spieler

- **Anhänger-Stellplätze für das THW:** Bisher brachte jede Fachgruppe nur Platz für ihre eigenen Anhänger mit. Wolltest du zum Beispiel ein weiteres Boot oder eine weitere Pumpe, blieb oft nur der teure Gebäudekomplex. Jetzt baust du einfach Anhänger-Stellplätze dazu
  - Du findest sie im Ortsverband unter „Ausbau“ im Block „Anhänger-Stellplätze“. Es gibt sechs Stufen, die du nacheinander baust
  - Stufe 1 und 2 bringen je einen Platz, kosten je 75.000 Credits und dauern 5 Stunden. Die Stufen 3 bis 6 bringen je zwei Plätze, kosten je 150.000 Credits und dauern 10 Stunden. Das ist genauso wie bei der Feuerwache
  - Auf die Plätze passt jeder THW-Anhänger, der einen festen Stellplatz braucht: Netzersatzanlagen, Boote, Pumpen, Drucklufterzeuger, Tieflader, Feldkochherd und viele mehr
  - Die passende Fachgruppe brauchst du weiterhin, damit du einen Anhänger kaufen kannst. Der Stellplatz allein schaltet nichts frei
  - Ein Fahrzeug zieht immer nur einen Anhänger. Sollen mehrere gleichzeitig ausrücken, brauchst du auch genug Zugfahrzeuge
  - Mehrzweckanhänger OV, Lichtmast-Anhänger und Gerüstsystem-Anhänger stehen wie bisher bei ihrem Zugfahrzeug und brauchen keinen eigenen Platz
- **Echte Ortsverbände übernehmen:** Hat ein Ortsverband mehr Anhänger, als seine Fachgruppen unterbringen, kann das Spiel die neuen Stellplätze gleich mit einplanen

## 0.111.0

Dein Einsatzlimit funktioniert jetzt, steht direkt über der Einsatzliste, und für ruhige Minuten gibt es ein kleines Laufspiel.

Stand 2026-12-29.

### Für Spieler

- **Einsatzlimit, das wirklich gilt:** Du legst fest, wie viele Einsätze du höchstens zugleich möchtest. Ist die Zahl erreicht, kommt nichts Neues, bis ein Einsatz fertig ist
  - Die Auswahl „Einsatzlimit“ steht jetzt immer sichtbar direkt über der Einsatzliste. Vorher lag sie versteckt im Fenster für das Einsatztempo, dort findest du sie weiterhin auch
  - Bisher zählten nur Einsätze, zu denen du noch niemanden alarmiert hattest. Sobald ein Fahrzeug unterwegs war, kam der nächste, und die Liste wuchs immer weiter. Jetzt zählen alle offenen Einsätze
  - Das Limit gilt auch, wenn Disponenten für dich arbeiten oder eine Streife etwas entdeckt
  - Hattest du schon eine Grenze gewählt, bleibt die Zahl gleich. Weil jetzt mehr mitzählt, ist sie schneller erreicht. Sieh am besten einmal nach, ob sie dir noch passt
- **Richtige Zahl über der Einsatzliste:** Dort steht, wie viele Einsätze offen sind und wie viele es höchstens werden. Diese Höchstzahl war zu niedrig, weil die zusätzlichen Einsätze aus Erweiterungen wie „Größeres Einsatzgebiet“ fehlten. Deshalb kamen scheinbar zu viele Einsätze
  - Einsätze vom Team, eigene Kontrollen, Übungen und laufende Absicherungen belegen keinen Platz. Hast du welche, steht ihre Zahl gleich darunter
- **Vom Notfallsanitäter zum Notarzt:** Fehlt auf einer Wache ein Notarzt, bietet dir die Wachenübersicht jetzt zuerst den Lehrgang zum Notfallsanitäter an. Bisher stand dort nur, dass er vorher nötig ist, starten konntest du ihn da nicht
  - An der Wache steht „Zuerst nötig“ mit der Ausbildung, die den Anfang macht. „Lehrgang starten“ sucht dafür gleich die passenden Leute, Fahrzeuge und die Schule aus
  - Ist der erste Lehrgang vorbei, startest du an derselben Stelle den Notarzt, und das Spiel nimmt genau diese Leute
  - Das gilt für alle Ausbildungen, die aufeinander aufbauen, zum Beispiel vom Atemschutzgeräteträger zum Zugführer oder vom Notarzt zum Leitenden Notarzt
- **Einsatzlauf:** Ein kleines Laufspiel für die Zeit zwischen zwei Einsätzen. Deine Feuerwehrkraft läuft los, springt über Pylonen, Hydranten und Absperrungen und duckt sich unter Drohnen. Es wird immer schneller, und irgendwann wird es Nacht
  - Du findest es unter „Einstellungen“ direkt unter „Video“. Ist bei dir gerade nichts los, steht ein Knopf dafür auch in der leeren Einsatzliste
  - Am Computer springst du mit der Leertaste oder dem Pfeil nach oben und duckst dich mit dem Pfeil nach unten. Am Handy und Tablet tippst du auf das Bild oder die beiden Knöpfe. Kurz drücken springt niedriger
  - Deine Bestweite merkt sich das Spiel auf deinem Gerät. Die Einsätze auf der Karte laufen währenddessen weiter, Notrufe kannst du trotzdem annehmen
- **Neue Instagram-Beiträge auf Discord:** Erscheint bei uns auf Instagram ein neuer Beitrag oder ein Reel, steht er bald darauf von selbst auf unserem Discord, sobald wir das eingerichtet haben. Möchtest du benachrichtigt werden, hol dir dann in „rollen“ die Rolle dafür

### Für das Team

- **Instagram verbinden:** Der Owner verbindet den Account unter „Server und KI“ → „Discord“ → „Instagram“ einmal mit einem Zugangsschlüssel von Meta. Die Seite erklärt jeden Schritt. Danach meldet der Bot neue Beiträge mit Bild, Text und Knopf und verlängert den Schlüssel selbst
  - Kanal, Benachrichtigung, Text und wie oft er nachsieht, stellt ihr dort ein
  - Auch ein älterer Beitrag lässt sich mit einem Klick melden

## 0.110.0

Übernimmst du eine echte Wache, bekommen ihre Fahrzeuge jetzt genau die Funkrufnamen aus deiner Liste.

Stand 2026-12-29.

### Für Spieler

- **Echte Funkrufnamen beim Übernehmen:** Steht in der eingefügten Liste „Florian Musterstadt 1/46-1 - HLF 20“, heißt das Fahrzeug im Spiel danach auch „Florian Musterstadt 1/46-1“. Bisher hat das Spiel den Namen überlesen und einen eigenen vergeben
  - Das klappt mit allen üblichen Kennwörtern, etwa Florian, Rettung, Akkon, Heros oder Christoph, und auch, wenn nur die Nummer wie „1/83-1“ dasteht
  - Der Name wird genau so übernommen, wie er in der Liste steht
- **Vor dem Kauf ändern:** Im Vergleich hat jedes Fahrzeug ein eigenes Feld „Funkrufname“. Dort trägst du ein, was du möchtest. Bei „2x RTW“ gibt es zwei Felder, für jedes Fahrzeug eins
  - Lässt du ein Feld leer, vergibt das Spiel wie bisher einen passenden Namen
  - Steht ein Name mehrmals in deinem Plan, weist dich das Spiel darauf hin
  - Im letzten Schritt vor dem Bauen siehst du noch einmal alle Fahrzeuge mit ihrem Namen
- **Auch bei vorgeplanten Wachen:** Planst du die Wache nur vor, bleiben die Funkrufnamen gespeichert und lassen sich später noch ändern
- **Besonderheit beim THW:** Funkrufnamen des THW gibt es im ganzen Spiel nur einmal. Hat schon jemand denselben, siehst du das vor dem Kauf. Änderst du ihn nicht, bekommt das Fahrzeug einen freien Namen, und der Bauplan läuft trotzdem weiter
- **Anhänger und Behälter:** Sie haben im Spiel keinen Funkrufnamen, deshalb gibt es dort kein Feld

### Für das Team

- **Audit-Log leeren:** Der Owner kann das Audit-Log im Admin-Bereich jetzt leeren, ganz oder nur Einträge, die älter als 30 Tage, 90 Tage oder ein Jahr sind. Vorher fragt das Spiel nach, denn die Einträge sind danach endgültig weg. Wer wann geleert hat, bleibt im Log stehen

## 0.109.0

Auf der Spendenseite kannst du jetzt direkt mit PayPal spenden, sobald wir sie öffnen.

Stand 2026-12-28.

### Für Spieler

- **Mit PayPal spenden:** Auf der Spendenseite wählst du einen vorgeschlagenen Betrag oder gibst selbst einen von 1 bis 1.000 Euro ein. Danach geht es zu PayPal, und dort bestätigst du die Zahlung
  - Es ist immer eine einmalige Spende, kein Abo
  - Abgebucht wird erst, wenn du bei PayPal zustimmst und danach auf die Spendenseite zurückkommst. Schließt du die Seite vorher oder brichst ab, wird nichts abgebucht
  - Wieder zurück, siehst du sofort, ob deine Spende angekommen ist
- **Weiterhin keine Vorteile:** Für eine Spende gibt es im Spiel nichts, keine Credits, keine Fahrzeuge und keinen Rang. Alle spielen unter denselben Bedingungen
- **Deine Daten:** Das Spiel speichert nicht, wer gespendet hat, und verbindet Spenden nicht mit deinem Spielerkonto. Kontodaten gibst du nur bei PayPal ein

### Für das Team

- **PayPal im Admin-Bereich:** Der Owner richtet PayPal unter „Betrieb“ → „Spendenseite“ ein, mit eigenen Vorschlägen für Beträge und einer Testumgebung ohne echtes Geld

## 0.108.0

Das Spiel und alle Websites bekommen ein Impressum und eine Datenschutzerklärung.

Stand 2026-12-28.

### Für Spieler

- **Impressum:** Hier steht, wer Leitstelle-Live betreibt und wie du uns erreichst
- **Datenschutzerklärung:** Du kannst nachlesen, welche Daten wir über dich speichern, wofür und wie lange. Dort stehen auch alle Dienste, die wir nutzen, und wie du Auskunft bekommst oder dein Konto löschen lässt
- **Wo du beides findest:** Die Links stehen auf der Anmeldeseite, im Spiel oben im Fenster „Hilfe“ und in den Einstellungen unter „Konto“. Im Forum, im Wiki, bei den News und auf der Spendenseite sind sie ganz unten
- **Ohne Anmeldung:** Beide Seiten kann jeder öffnen, auch während der Wartung. Zu sehen sind sie, sobald wir sie veröffentlicht haben
- **„Echte Wache übernehmen“ genauer:** „Außer Dienst“ zählt nur noch mit Doppelpunkt als Überschrift. Steht es ohne Doppelpunkt allein in einer Zeile, bleiben die Fahrzeuge darunter im Plan. Nennt schon das Menü einer kopierten Seite die Fahrzeuge, kommen sie nicht mehr doppelt

### Für das Team

- **Impressum und Datenschutz im Admin-Bereich:** Unter „Betrieb“ trägt der Owner seine Angaben ein, sieht beide Seiten in einer Vorschau und veröffentlicht sie. Andere Teammitglieder haben dort keinen Zugriff

## 0.107.2

Deine Wachen können jetzt viel größer werden, und „Echte Wache übernehmen“ versteht Überschriften wie „Reserve:“.

Stand 2026-12-28.

### Für Spieler

- **Noch größere Wachen:** Den Gebäudekomplex gibt es jetzt in sechs Stufen statt einer. Die erste bringt wie bisher 15 Plätze, jede weitere 20. Zusammen sind das 115 Plätze zusätzlich zu den normalen Ausbaustufen
  - Auf jedem Platz darf ein Fahrzeug, ein Anhänger oder ein Abrollbehälter stehen
  - Die Stufen 2 bis 6 bringen außerdem je Platz für 60 Leute mehr, damit du die vielen Fahrzeuge auch besetzen kannst
  - Das gilt für alle Wachen, die schon einen Gebäudekomplex bauen konnten, auch für Rettungswachen, Polizei, THW und Bundeswehr
  - Du findest die Stufen unter „Ausbau“ in einem gemeinsamen Block. Hast du den Gebäudekomplex schon, baust du einfach mit Stufe 2 weiter
- **Große Berufsfeuerwehren übernehmen:** Bei „Echte Wache übernehmen“ passen jetzt bis zu 150 Fahrzeuge und Geräte in einen Plan, vorher waren es 100. Aus der eingefügten Liste werden bis zu 200 Zeilen gelesen, vorher 80. Der Plan nimmt die neuen Stufen von selbst dazu, wenn der Platz nicht reicht
- **„Reserve:“ als Überschrift:** Steht in der Liste „Reserve:“, „Reservefahrzeuge“ oder „Ersatzfahrzeuge“, werden alle Fahrzeuge darunter als Reserve eingetragen, auch wenn bei ihnen selbst nichts dabeisteht. Das geht auch in einer Zeile, etwa „Reserve: HLF 10, RTW“
  - Eine andere Überschrift mit Doppelpunkt beendet die Reserve, ebenso ein Fahrzeug mit eigener Dienstzeit wie „RTW (24 h)“. Du kannst also zwei Listen derselben Wache hintereinander einfügen
  - Unter „Springerfahrzeuge:“ bekommt jedes Fahrzeug den Hinweis, dass freies Personal der Wache es besetzt
  - Was unter „Außer Dienst:“ oder „Ehemalige Fahrzeuge:“ steht, wird nicht übernommen
- **Fahrzeuge, die nur tageweise da sind:** Bei „tageweise“ oder „bei Bedarf“ erinnert dich das Spiel daran, die Dienstzeit selbst zu prüfen
- **Besser erkannt:** „AB-Dekon Zivil“ wird jetzt der Abrollbehälter für Zivilpersonen. Steht „FuRW“ in der Liste, schlägt das Spiel eine Berufsfeuerwehr vor

## 0.107.1

Großlagen und globale Lagen laufen nach einem Update einfach weiter.

Stand 2026-12-28.

### Für Spieler

- **Großlagen überstehen Updates:** Bisher hat ein Update alle offenen Einsätze beendet, auch die Großlagen eures Verbunds und die globalen Lagen. Ab jetzt bleiben diese beiden offen. Der Fortschritt bleibt erhalten, und eure Fahrzeuge bleiben vor Ort oder fahren weiter hin. Vergütet wird wie gewohnt, wenn die Lage geschafft ist
- **Alles andere bleibt, wie es war:** Eigene und freigegebene Einsätze enden nach einem Update, auch die aus Verbandsevents. Bezahlt wird, was deine Kräfte vor Ort schon geschafft haben
- **Hinweis vor dem Update:** Der Hinweis oben im Spiel sagt jetzt dazu, dass Großlagen und globale Lagen weiterlaufen
- **Gilt sofort:** Schon beim Update auf diese Version bleiben Großlagen und globale Lagen offen

## 0.107.0

An Feiertagen wird es in der Leitstelle verrückt: Dann klingeln Notrufe, die es nur an diesem Tag gibt.

Stand 2026-12-28.

### Für Spieler

- **Feiertagseinsätze:** An Feiertagen kommen zwischen den normalen Einsätzen welche, die es im echten Leben nie geben würde. Der Weihnachtsmann steckt im Kamin fest, ein Rentier traut sich nicht vom Dach, und aus dem Hydranten läuft Glühwein. 103 solche Einsätze sind neu
  - Etwa jeder vierte neue Einsatz gehört zum Feiertag. Du musst nichts einschalten
  - Du bekommst nur, was dein Fuhrpark schafft. Schon mit deinem ersten Löschfahrzeug, Rettungswagen oder Streifenwagen ist etwas dabei. Mit mehr Fahrzeugen kommen größere dazu, auch für THW, Wasserrettung, Kampfmittelräumdienst, Zoll und Abschleppdienst
  - Du bearbeitest sie wie jeden anderen Einsatz, mit Notruf und Alarmierung. Dafür gibt es etwas mehr Credits als für einen vergleichbaren Einsatz im Alltag
  - An Karneval, Ostern und Halloween kommen außerdem ein paar ernste Einsätze dazu, die es bisher nur bei Events gab
  - Ist der Feiertag vorbei, kommen keine neuen mehr. Offene Einsätze kannst du noch zu Ende bringen
- **An diesen Tagen:** Silvester und Neujahr, Heilige Drei Könige, Valentinstag, Tag des Notrufs am 11. Februar, Karneval, Ostern, Maifeiertag, Vatertag, Pfingsten, Tag der Deutschen Einheit, Halloween, St. Martin, Nikolaus und Weihnachten
- **Vier neue Feiertage im Spiel:** Heilige Drei Könige, Vatertag, Pfingsten und St. Martin haben jetzt auch eine eigene Girlande, eigene Missionen und Figuren zum Anklicken: Sterne, Bollerwagen, Pfingstrosen und Laternen
- **Vorher nachsehen:** In der Liste der möglichen Einsätze stehen die Feiertagseinsätze mit dem Hinweis „Nur jetzt“, solange der Feiertag läuft

### Für das Team

- **Anteil einstellen:** Auf der Seite „Feiertage“ legst du für jeden Feiertag fest, wie viel Prozent der neuen Einsätze dazugehören, von 0 bis 100. Darunter siehst du alle Einsätze, die an dem Tag kommen können
- **Eigene Feiertagseinsätze:** Trag bei einem Einsatz unter „Saison“ den Namen eines Feiertags ein, zum Beispiel „Ostern“. Das Feld schlägt dir die Namen vor
- **Events ohne Gebiet:** Die bevorzugten Einsätze eines bundesweiten Events kommen jetzt wirklich so viel häufiger, wie du es einstellst. Bisher wirkte die Einstellung nur bei Events mit Gebiet

## 0.106.0

Die Karte zoomt jetzt stufenlos.

Stand 2026-12-28.

### Für Spieler

- **Stufenlos zoomen:** Bisher sprang die Karte beim Zoomen von einer festen Stufe zur nächsten. Jetzt gleitet sie heran und heraus und bleibt genau dort stehen, wo du aufhörst
  - **Mausrad:** Die Stelle unter dem Mauszeiger bleibt dabei an ihrem Platz. Eine Drehung zoomt weniger weit als früher, dafür triffst du den Ausschnitt genauer. Drehst du schnell weiter, geht es in einem Zug bis ganz nach draußen
  - **Trackpad und Touchscreen:** Mit zwei Fingern zoomst du genauso fließend, und die Karte rutscht beim Loslassen nicht mehr auf die nächste Stufe
  - **Beim Mitfahren** zoomt die Karte weiter auf das Fahrzeug
  - Die Knöpfe „+“ und „−“ auf der Karte zoomen wie bisher um eine ganze Stufe
- **3D-Karte:** Schaltest du sie aus, zeigt die normale Karte denselben Ausschnitt in derselben Größe

### Für das Team

- **Karten im Admin-Bereich:** Auch dort zoomst du jetzt stufenlos, auf der Live-Karte, der Karte in den Statistiken und überall, wo du einen Ort oder ein Gebiet auswählst

## 0.105.0

Polizei, Bundespolizei, Zoll und Luftrettung funken jetzt mit echten Kennwörtern. Die Leiste links ist viel leerer geworden, das Einstellungsfenster ist nach Bereichen geordnet, und auf der Feuerwache ist Platz für mehr Anhänger und Abrollbehälter. Fehlende Lehrgänge startest du für alle Wachen auf einmal, Krankenhäuser haben Landeplätze, und Hubschrauber fliegen schneller.

Stand 2026-12-28.

### Für Spieler

- **Echte Kennwörter im Funk:** Bisher hieß jeder Streifenwagen „Polizei“ und der Ort. Jetzt meldet er sich mit dem Kennwort der Dienststelle, die deiner Wache am nächsten liegt. In Hannover ist das zum Beispiel „Hanno 1/30-1“. Das gilt in allen 16 Bundesländern für Landespolizei und Bundespolizei, dazu für die Autobahnpolizei und den Zoll. Kennt das Spiel für eine Gegend kein Kennwort, bleibt es beim Ort
- **Rettungshubschrauber mit ihrer Nummer:** Steht deine Luftrettungsstation in der Nähe eines echten Standorts, heißt die Maschine wie dort, in Hannover also „Christoph 4“. Die zweite heißt „Christoph 4-2“. Liegt kein Standort in der Nähe, bleibt es bei „Christoph“ und dem Ort
- **Weitere Rufnamen:** Polizeihubschrauber und Wasserschutzpolizei haben je Bundesland ihr eigenes Kennwort, zum Beispiel „Edelweiß“ für die Hubschrauber in Bayern. Dazu kommen „Pelikan“ für die Wasserrettung (in Bayern „Neptun“), „Bergwacht“, „Triton“ für die Seenotrettung, „Rafael“ für die Notfallseelsorge, „Aurora“ für die Feldjäger und „Pirol“ für die Hubschrauber der Bundespolizei
- **Mehr Kennzahlen für Fahrzeuge:** In Hessen, Rheinland-Pfalz und Bayern haben weitere Fahrzeuge die Nummer, die dort üblich ist, etwa Motorräder, Tanklöschfahrzeuge und die Fahrzeuge der Bergwacht
- **Deine Fahrzeuge bekommen die neuen Namen von selbst**, einmal beim Update. Hast du einem Fahrzeug selbst einen Namen gegeben, behält es ihn. Auch gerade verliehene Fahrzeuge behalten ihren. Beim THW ändert sich nichts
- **Bis zu zehn Anhänger je Feuerwache:** Nach „Anhänger-Stellplatz 2“ gibt es vier weitere Stufen mit je zwei Plätzen. Jede kostet 150.000 Credits und dauert 10 Stunden. Du findest sie in der Wache unter „Ausbau“ im Block „Anhänger-Stellplätze“
- **Bis zu 18 Abrollbehälter je Feuerwache:** Auch bei „Abrollbehälter-Stellplätze“ gibt es vier weitere Stufen. Jede bringt drei Plätze für Behälter und einen für ein Wechselladerfahrzeug, kostet 100.000 Credits und dauert 12 Stunden. Der Gebäudekomplex kommt mit seinen 15 Plätzen wie bisher dazu
- **Mehr Abrollbehälter im Feuerwehrtechnischen Zentrum:** Zwei weitere Stufen, zusammen Platz für neun Behälter und drei Wechselladerfahrzeuge
- **Lehrgänge direkt aus der Wachenübersicht starten:** Fehlt einer Wache eine Ausbildung, steht dort jetzt der Knopf „Lehrgang starten“. Mit „Alle fehlenden Lehrgänge starten“ oben machst du das für alle Wachen, die du gerade siehst. Klickst du vorher auf eine Ausbildung, geht es nur um diese
  - Das Spiel wählt die Leute, das Fahrzeug für die Fahrt und die günstigste Schule mit Platz. Wer zu dem Fahrzeug gehört, dem die Ausbildung fehlt, kommt zuerst dran
  - Du siehst vorher alles mit Preis und Dauer. Einzelne Wachen oder Lehrgänge wählst du ab, die Schule kannst du wechseln: deine eigene, eine des Verbunds, die eines Mitglieds oder eine Schule für alle
  - Die Leute mehrerer Wachen lernen zusammen in einem Lehrgang, solange Plätze frei sind. Wer schon im Lehrgang sitzt, wird mitgezählt. Bleibt etwas offen, steht der Grund dabei
- **Landeplatz am Krankenhaus:** Rettungshubschrauber bringen Patienten nur noch in Krankenhäuser mit Hubschrauberlandeplatz. Du baust ihn im Krankenhaus unter „Ausbau“ für 60.000 Credits in 4 Stunden, auch bei Krankenhäusern des Verbunds. **Alle Krankenhäuser, die es schon gibt, bekommen ihn geschenkt.** Das Bundeswehrkrankenhaus hat immer einen
- **Hubschrauber ohne Landeplatz in Reichweite:** Kann ein Hubschrauber nirgends landen, versorgt er den Patienten vor Ort. Schickst du einen RTW dazu, übernimmt der den Patienten, und der Hubschrauber ist wieder frei
- **Hubschrauber fliegen schneller:** Sie brauchten bisher rund eine Minute, bis sie ihr Reisetempo erreicht hatten. Jetzt sind sie nach etwa 20 Sekunden so weit. Dazu fliegt jedes Muster mit seinem eigenen Tempo: Rettungs- und Polizeihubschrauber mit 240 km/h, die Maschinen der Bundespolizei mit 255 und 270 km/h, die der Bundeswehr mit 275 und 280 km/h. Für 5 Kilometer braucht ein Rettungshubschrauber jetzt gut 1:35 Minuten statt fast 2 Minuten
- **Schulen auf der Karte:** Unter „Ebenen“ gibt es den Punkt „Schulen“. Er blendet deine Schulen, die des Verbunds und die Schulen für alle ein und aus, getrennt von den Wachen
- **Echte Schulen auf der Karte:** Weiter unten bei „Echte Wachen und Schulen“ kannst du auch „Schulen für Einsatzkräfte“ einblenden, also Feuerwehrschulen, Rettungsdienstschulen und Polizeischulen, und „Alle übrigen Schulen“. Wie bei den Feuerwachen sind es weit weg Punkte und aus der Nähe Zeichen mit Namen
- **Rettungstreppe beim Übernehmen erkannt:** Übernimmst du die echte Wache einer Flughafenfeuerwehr, erkennt das Spiel jetzt auch das „RTF“. Das ist das Rettungstreppenfahrzeug, im Spiel „Fahrbare Rettungstreppe“. Sie braucht die Erweiterung „Flughafenfeuerwehr“
- **Leiste links aufgeräumt:** Es stehen nur noch wenige Punkte da, mit mehr Abstand und ohne Pfeile. Der geöffnete Punkt trägt einen roten Strich:
  - Oben: „Ebenen“, „Planung“, „Wachen“, „Belohnungen“ und neu „Gemeinschaft“
  - „Gemeinschaft“ fasst Verbund, Postfach, Freunde und die Liste der Spieler zusammen, die gerade online sind. Die rote Zahl daran zählt neue Nachrichten, Anfragen und Offenes im Verbund
  - Ganz unten: „Hilfe“ und „Einstellungen“
- **Einstellungen nach Bereichen:** Statt einer langen Liste gibt es sechs Bereiche: „Spielweise“, „Karte und Grafik“, „Ton und Stimmen“, „Funkrufnamen“, „Gemeinschaft“ und „Konto“. Am PC wählst du sie links, am Handy oben. Du öffnest das Fenster über „Einstellungen“ → „Alle Einstellungen“
- **Kein Speichern mehr nötig:** Jede Änderung in den Einstellungen gilt sofort. Oben in jedem Bereich steht, ob sie nur für dieses Gerät gilt oder für dein Konto auf allen Geräten

### Für das Team

- **Kennwörter pflegen:** Unter „Texte und Symbole“ → „Funkrufnamen“ gibt es je Bundesland den neuen Teil „Kennwörter nach Ort“. Dort änderst, ergänzt und löschst du Einträge für Landespolizei, Autobahnpolizei, Bundespolizei, Zoll und Luftrettung. Du gibst Ort und Kennwort ein, die Lage sucht das Spiel selbst
- **Neue Platzhalter im Muster:** `{kennwort}` setzt das Kennwort der nächsten Dienststelle ein, `{folge}` zählt erst ab dem zweiten Fahrzeug. Die Autobahnpolizei hat ein eigenes Muster
- **Alle Fahrzeuge auf Status 2:** Neue Massenaktion unter „Massenaktionen“. Sie stellt alle Fahrzeuge der gewählten Spieler sofort auf ihre Wache, auch von der Fahrt, vom Einsatz und aus dem Bereitstellungsraum. Die Einsätze bleiben offen. Auf Status 6 bleibt nur, was gerade nicht ausrücken kann, zum Beispiel außer Dienst oder ohne genug Personal. Für einen einzelnen Spieler gibt es den Knopf auch auf seiner Seite unter „Gebäude und Fahrzeuge“
- **Massenaktionen für einzelne Spieler:** Bisher ging nur „Alle“ oder ein Verbund. Jetzt suchst du bis zu 500 Spieler zusammen, das gilt für jede Massenaktion
- **Landeplatz einstellen:** Unter „Inhalte“ → „Gebäudetypen“ hat jede Erweiterung mit Betten und jedes Gebäude mit Betten einen Haken dafür, ob Hubschrauber dort landen können. Preis und Bauzeit änderst du wie bei jeder Erweiterung
- **Admin-Bereich:** Den Weg dorthin findest du im Spiel jetzt unter „Einstellungen“ → „Admin-Bereich“

## 0.104.0

Ehrenamtliche Wachen haben jetzt einen Führungsdienst, damit Führungsfahrzeuge immer besetzt werden können. Die Leiste links ist neu geordnet, und das Team kann euch direkt im Spiel nach eurer Meinung fragen.

Stand 2026-12-28.

### Für Spieler

- **Führungsdienst auf ehrenamtlichen Wachen:** Braucht ein Fahrzeug der Wache eine Führungsausbildung, zum Beispiel MTW-TZ, ELW oder FüKW, ist jetzt immer eine passende Führungskraft auf der Wache. Dieses Fahrzeug rückt dann so schnell aus wie während eines Dienstes und wartet nicht, bis alle Plätze besetzt sind. Du brauchst dafür mindestens eine Person mit der nötigen Ausbildung auf der Wache
- **Führungskräfte wechseln sich ab:** Alle 24 Stunden, morgens um sechs, ist die nächste Person dran. Ist jemand gerade unterwegs oder im Lehrgang, springt die nächste ein. Wer Dienst hat, für welches Fahrzeug und wer danach kommt, steht in der Wache unter „Übersicht“ → „Führungsdienst“
- **Führungskräfte bleiben für ihr Fahrzeug frei:** Alarmierst du beim THW einen GKW, steigt der Zugführer aus dem Technischen Zug nicht mehr einfach mit ein. Er bleibt für den MTW-TZ zurück. Nur wenn der GKW ohne ihn die Mindestbesatzung nicht schafft, fährt er doch mit
- **THW nach Fachgruppen:** Bei einem Alarm kommen zuerst die Leute, die zur Fachgruppe des Fahrzeugs gehören. Wer eine Ausbildung für ein anderes Fahrzeug auf der Wache hat, bleibt möglichst dafür zurück
- **Neue Leiste links:** Alles liegt jetzt dort, wo du es suchst, und es sind weniger Punkte auf einmal zu sehen:
  - „Planung“: AAO, Aufträge, Streifen und Übungen, mögliche Einsätze, eigene Einsätze
  - „Wachen“: Wachenübersicht, Leitstellen, Kliniken, Schulen, Bank, Statistik
  - „Belohnungen“: Missionen, Boni, Events, Booster, Auszeichnungen
  - „Kontakte“: Postfach, Freunde und wer gerade spielt
  - „Hilfe“: Hilfe und Neuigkeiten, Wiki, Forum, News
  - „Einstellungen“ ganz unten: Spiel und Konto, Fenster, Grafikpacks, Soundpacks, Abmelden
- **Zahlen an der Gruppe:** Wartet etwas auf dich, steht die Zahl schon an der geschlossenen Gruppe, zum Beispiel neue Aufträge bei „Planung“ oder fertige Missionen bei „Belohnungen“
- **Deine Meinung zählt:** Das Team kann jetzt in einem Pop-up eine Frage stellen. Du antwortest direkt darin, mit Sternen, Gesichtern, einer Skala, einer Auswahl oder in eigenen Worten. Antworten ist freiwillig, mit „Nicht antworten“ schließt du das Fenster. Das Team sieht deine Antwort mit deinem Namen
- **Tickets auf Discord:** Bei jeder Antwort steht jetzt, wer aus dem Team dir schreibt

### Für das Team

- **Feedback-Fragen in Pop-ups:** Unter „Kommunikation“ → „Pop-ups“ hakst du „Feedback-Frage stellen“ an und wählst die Art der Antwort: Sterne, Gesichter, Skala von 0 bis 10, Ja oder Nein, eine oder mehrere eigene Antworten, Freitext. Dazu gibt es auf Wunsch ein Feld für einen Kommentar. Die Vorschau zeigt alles so, wie es die Spieler sehen
- **Ergebnisse:** In der Liste der Pop-ups öffnest du die Antworten mit Durchschnitt, Verteilung, Suche und Filter. Auf Discord landen neue Antworten im Kanal „feedback“ im Teambereich, am Ende folgt das Gesamtergebnis
- **Admin-Menü überarbeitet:** Jede Seite hat jetzt denselben Aufbau mit Überschrift, kurzer Erklärung und den Filtern in einer Reihe. Bei Einstellungen, Discord, Missionen, Auszeichnungen, Rängen, Meilensteinen und Funkrufnamen steht beim Bearbeiten unten eine Leiste, die sagt, ob noch etwas ungespeichert ist, mit „Speichern“ und „Verwerfen“
- **Audit-Log auf Deutsch:** Felder und Werte stehen in verständlichen Worten da statt mit ihren technischen Namen. Am Handy ist jeder Eintrag eine eigene Karte
- **Sicherheit:** Auffälligkeiten sind nach Art gruppiert und gezählt, Geräte haben lesbare Namen
- **Führungsdienst einstellen:** Unter „System“ → „Ehrenamtliche Wachen“ legst du fest, nach wie vielen Stunden gewechselt wird. 0 schaltet ihn ab

## 0.103.0

Das Spiel läuft auf schwachen Geräten und mit großen Fuhrparks deutlich flüssiger. Dazu kommt eine Wachenübersicht, die dir zeigt, wo noch Personal und Ausbildungen fehlen.

Stand 2026-12-28.

### Für Spieler

- **Neue Wachenübersicht:** Du öffnest sie links unter „Übersicht“ → „Wachenübersicht“ oder mit dem Knopf „Personal“ über der Wachenliste. Sie zeigt für jede Wache, wie viele Leute da sind und wie viele es braucht, damit alle Fahrzeuge dort gleichzeitig mit Mindestbesatzung ausrücken können
- **Was genau fehlt:** Unter jeder Wache steht, wie viele Leute und welche Ausbildungen fehlen, und wie viele davon schon im Lehrgang sitzen. Mit „Fahrzeuge“ klappst du auf, welches Fahrzeug betroffen ist. Reichen die Personalplätze gar nicht aus, steht das auch da
- **Schnell zum Ziel:** „Personal werben“ bringt dich direkt zum Personal der Wache. Oben filterst du nach „Leute fehlen“, „Ausbildung fehlt“ und „Voll besetzt“, nach Organisation oder Name. Ein Klick auf eine Ausbildung, zum Beispiel „12 Atemschutzgeräteträger“, zeigt nur die Wachen, denen sie fehlt. Reservefahrzeuge zählen nur mit, wenn du den Haken setzt
- **Flüssigere Karte:** Das Spiel zeichnet nur noch die Fahrzeuge, die im Kartenausschnitt zu sehen sind. Große Verbände mit hunderten Fahrzeugen bremsen die Karte dadurch viel weniger
- **Punkte statt Bilder, wenn viel los ist:** Sind sehr viele Fahrzeuge auf einmal im Bild, werden sie zu farbigen Punkten, je Organisation in ihrer Farbe und mit blauem Rand bei Blaulicht. Klickst du einen an, öffnet sich dasselbe Fenster wie sonst. Zoomst du näher heran, siehst du wieder die Fahrzeuge
- **Grafik „Automatisch“:** Das Spiel wählt die Grafikstufe jetzt selbst nach deinem Gerät und schaltet herunter, sobald es ruckelt. Ein Hinweis sagt dir Bescheid, mit einem Klick bekommst du die volle Grafik zurück. Wer schon selbst eine Stufe gewählt hat, behält sie. Du findest alles unter „Einstellungen“
- **Neue Stufe „Minimal“:** Für sehr alte Handys und Computer. Alle Fahrzeuge sind Punkte und rücken viermal je Sekunde weiter
- **Schnellere Listen:** Die Wachen- und die Einsatzliste zeichnen bei einer Statusmeldung nur noch die betroffene Wache oder den betroffenen Einsatz neu. Das merkst du beim Laden, beim Suchen und beim Tippen, besonders mit vielen Wachen
- **Meldung zum Bereitstellungsraum:** Öffnet der gemeinsame Bereitstellungsraum für eine globale Großschadenslage, hörst du einen Ton und siehst einen Hinweis mit dem Knopf „Bereitstellungsraum öffnen“. Er erscheint auch, wenn du die Ankündigung vorher weggeklickt hast. Sind Browser-Benachrichtigungen an, meldet sich das Spiel auch im Hintergrund
- **Auch auf Discord:** Der Bot meldet die Öffnung mit Ort, Adresse und Beginn der Lage im Kanal für Großschadenslagen und erwähnt alle, die diese Benachrichtigung gewählt haben
- **Globale Lagen in ganz Deutschland:** Lagen, die das Spiel von selbst startet, entstanden bisher immer in der Nähe der Wache eines Spielers und damit oft in derselben Gegend. Jetzt lost das Spiel den Ort in ganz Deutschland aus und hält Abstand zu den letzten drei Lagen. Die Anfahrt kann dadurch länger dauern

### Für das Team

- **Ort globaler Lagen einstellen:** Unter „System“ → „Globale Großschadenslagen“ gibt es den Schalter „Ort automatischer Lagen in ganz Deutschland auslosen, sonst nahe der Wache eines aktiven Spielers“. Er ist an
- **Öffnung auf Discord:** Die Meldung gehört zu den Großschadenslagen unter „Discord“ und geht mit ihnen an und aus. Räume, die beim Update schon offen sind, meldet der Bot nicht nachträglich

## 0.102.0

Auf dem Discord-Server stehen jetzt alle Links zum Spiel in einem Kanal, und die Feuerwache bekommt drei neue Anhänger mit eigenen Einsätzen.

Stand 2026-12-28.

### Für Spieler

- **Alle Links auf Discord:** Im Bereich „Leitstelle“ gibt es den neuen Kanal „alle-links“. Dort findest du das Spiel, die News, das Forum, das Wiki und die weiteren Seiten rund um Leitstelle-Live, jeweils mit einer kurzen Beschreibung und einem Knopf zum Öffnen. Der Bot hält die Liste selbst aktuell: Kommt eine Seite dazu, steht sie nach kurzer Zeit dort
- **Neuer Anhänger Ölsperre:** Für 14.000 Credits auf der Feuerwache, sobald sie einen Stellplatz für Anhänger hat. Er sperrt Öl auf Bächen, Flüssen und Teichen ab, genau wie der AB-Ölsperre, braucht aber kein WLF. Fast jedes Löschfahrzeug, ein Rüstwagen, ein Gerätewagen Logistik oder ein MTF zieht ihn
- **Mehr Einsätze mit Öl auf dem Wasser:** Neu sind „Diesel läuft in einen Bach“ und „Ölschlieren vor dem Wasserwerk“. Die drei bisherigen Einsätze mit Ölsperre bekommst du jetzt auch ohne Stellplatz für Abrollbehälter, wenn deine Wache einen für Anhänger hat
- **Neuer Transportanhänger:** Für 5.000 Credits. Er zählt bei Einsätzen als Logistikfahrzeug und ist damit der günstige Einstieg, wenn du noch keinen Gerätewagen Logistik hast
- **Neuer Anhänger Jugendfeuerwehr:** Für 5.500 Credits. Er bringt Zelt, Übungsgerät und Kübelspritzen zu vier neuen Einsätzen: Jugendfeuerwehr beim Schulfest, Umwelttag der Jugendfeuerwehr, Abnahme der Jugendflamme und ein Zeltlager, das nach einem Sturm geräumt werden muss
- **Zwei fehlende Einsätze kommen jetzt:** „Böschungsbrand am steilen Hang“ für das KTLF und der Einsatz für den Anhänger Motorkettensägen nach Schneebruch erschienen bisher nur während bestimmter Events. Jetzt kommen sie im normalen Spiel, der Schneebruch bei Schnee
- **Echte Wache übernehmen:** FwA Ölsperre, FwA Transport und FwA Jugendfeuerwehr werden jetzt in deiner Fahrzeugliste erkannt. Ein FwA Rüst wird zum „Anhänger Technische Hilfeleistung“, eine TLK 23/12 zur Drehleiter DLK 23/12
- **Rollcontainer beim Übernehmen:** Steht in deiner Liste die Überschrift „Rollcontainer:“ und darunter nur noch „Atemschutz“, „technische Hilfe“ oder „Hochwasser“, übernimmt das Spiel die Zeilen jetzt als passende Rollcontainer. Das klappt auch mit allem in einer Zeile und mit den Überschriften „Abrollbehälter“ und „Anhänger“. Ein „u.a.“ am Ende wird übergangen
- **Zwei neue Rollcontainer:** Der RC Licht für 8.000 Credits zählt am Einsatz als Gerätewagen Licht. Der RC Tragkraftspritze für 7.000 Credits bringt eine tragbare Pumpe mit 1.000 Litern je Minute. Beide kaufst du auf der Feuerwache, brauchst Platz im Lager und lädst sie zum Beispiel auf einen GW-L
- **Zwei Einsätze für die Tragkraftspritze:** Scheune brennt, nur ein Teich in der Nähe, und Wiese brennt am Bachufer. Sie kommen, sobald du den Rollcontainer hast

### Für das Team

- **Kanal für Links einstellen:** Unter „Discord“ → „Leben und Spiele“ gibt es den Abschnitt „Alle Links zum Spiel“. Dort schaltet ihr ihn ab (den Kanal selbst löscht ihr danach in Discord) oder ergänzt bis zu 10 eigene Links, zum Beispiel Instagram, je Zeile „Name | Adresse | Beschreibung“
- **Der Kanal entsteht von selbst:** Auf dem eingerichteten Server legt der Bot ihn kurz nach dem Update unter den Regeln an. Löscht ihr ihn, bleibt er weg, bis ihr „Nur ergänzen“ startet
- **Was von selbst darin steht:** Spiel, News, Forum und Wiki, solange sie auch im Spiel verlinkt sind, die Spendenseite nur, wenn sie geöffnet ist, und euer TikTok-Konto, wenn die Meldungen für neue Videos an sind

## 0.101.2

Feuerwachen mit einem GW-San bekommen jetzt auch die passenden Einsätze, ganz ohne Ortsverband. Und wenn ein Update alle Einsätze beendet, wird ab sofort die geleistete Arbeit bezahlt.

Stand 2026-12-28.

### Für Spieler

- **Sanitätseinsätze für die Feuerwache:** Steht auf deiner Feuerwache ein GW-San, brauchst du für diese vier Einsätze keinen Ortsverband Rettungsdienst mehr: „Sanitätsdienst beim Konzert“, „Hilfsstelle auf dem Volksfest“, „Kreislaufprobleme beim Volkslauf“ und „Viele Erkrankte nach Kantinenessen“. Mit einem Ortsverband bekommst du sie wie bisher
- **Was du dafür brauchst:** Wie bei jedem Einsatz müssen die nötigen Fahrzeuge in deinem Fuhrpark sein. Unter „Mögliche Einsätze“ steht, was dir noch fehlt
- **Konzert, Volksfest und Volkslauf:** Hier zählt jetzt jeder Krankentransportwagen, nicht mehr nur der KTW Typ B aus dem Ortsverband. Einen normalen KTW kaufst du auf der Feuerwache mit der Erweiterung „Rettungsdienst“ oder auf der Rettungswache
- **Weiterhin nur mit Ortsverband:** Große Behandlungsplätze und das Drachenbootrennen verlangen Fahrzeuge, die es nur dort gibt, zum Beispiel den GW-Betreuung, den GW-TuS oder den Gerätewagen Behandlungsplatz
- **Einsätze beim Update:** Nach einem Update beendet das Spiel einmal alle offenen Einsätze. Bisher reichte dafür ein Fahrzeug auf der Anfahrt, und es gab die volle Vergütung. Ab jetzt zählt, was deine Kräfte vor Ort schon geschafft haben
- **Volle Vergütung beim Update:** Die Arbeit ist fertig, zum Beispiel warten nur noch Patienten auf den Transport
- **Anteilige Vergütung beim Update:** Alle nötigen Kräfte sind da und arbeiten. Ist die Arbeit zu 40 Prozent geschafft, bekommst du 40 Prozent. Bei Absicherungen zählt genauso die gestandene Zeit
- **Keine Vergütung beim Update:** Die Arbeit ist noch nicht fertig und niemand ist vor Ort, die Arbeit hat nicht richtig begonnen, weil noch Fahrzeuge fehlen, oder weniger als ein Zehntel ist geschafft. Eine Gleissperrung, Suche oder Evakuierung allein reicht also nicht, wenn die übrigen Kräfte fehlen. Verschärft sich ein Einsatz, müssen die Kräfte für die neue Lage da sein
- **Gilt für alle Einsätze:** Freigegebene Einsätze, Großlagen, Verbandsevents und globale Lagen werden genauso abgerechnet, erst danach wird unter allen geteilt, die vor Ort waren. Im Kassenbuch steht der Anteil hinter dem Einsatz
- **Hinweis vor dem Update:** Der Hinweis oben im Spiel sagt jetzt dazu, dass offene Einsätze enden und nur geleistete Arbeit bezahlt wird. So kannst du laufende Einsätze noch abschließen
- **Fahrzeuge kaufen auf Tablet und Laptop:** Im Kaufmenü lag der Knopf zum Kaufen auf Tablets im Querformat und auf Laptops mit niedrigem Bildschirm unter dem Rand. Man kam erst am Ende der langen Liste an ihn heran. Jetzt steht das Datenblatt ganz oben rechts neben der Suche, und Anzahl, Preis und Kaufknopf sind vom Öffnen an immer sichtbar
- **Echte Wache übernehmen und Baufenster:** Die Zusammenfassung rechts und die Liste der Organisationen links passen jetzt auch auf niedrige Bildschirme und lassen sich einzeln schieben
- **Gehaltene Anrufe auf dem Handy:** Der Balken „Einzelruf gehalten“ konnte auf kleinen Handys die letzten Knöpfe eines Fensters verdecken. Jetzt lässt sich jedes Fenster so weit schieben, dass alles erreichbar ist
- **Zurück zum Spiel:** Im Forum, im Wiki, auf der News-Seite und der Spendenseite fehlte auf dem Handy oben der Weg zurück. Jetzt steht dort der Knopf „Spiel“
- **Neuer Abrollbehälter Kommunikation:** Den AB-Kommunikation kaufst du auf der Feuerwache für 32.000 Credits, sobald sie einen Abrollbehälter-Stellplatz oder den Gebäudekomplex hat. Ein WLF bringt ihn zum Einsatz. Er braucht zwei Leute mit dem Führungslehrgang für den ELW 2 und zählt dort auch als ELW 1
- **Fünf Einsätze dazu:** Waldbrand mitten im Funkloch, Notruf in der Stadt ausgefallen, Führungsstelle bei großem Stromausfall, Räumung mit vielen Einsatzabschnitten sowie Rauch im Straßentunnel mit gestörtem Funk
- **Echte Wache übernehmen:** Der AB-Kommunikation wird jetzt in deiner Fahrzeugliste erkannt, auch als AB-IuK, AB-Funk oder AB-Fernmelde. Bei allen Abrollbehältern und Anhängern genügt außerdem die halb ausgeschriebene Form, zum Beispiel „AB-Atem- und Strahlenschutz“ oder „AB-Massenanfall von Verletzten“

### Für das Team

- **Tickets zu fehlenden Fahrzeugen:** Meldet jemand beim Übernehmen einer Wache unbekannte Fahrzeuge, steht jetzt auch die Spielversion im Ticket. So seht ihr sofort, ob das Fahrzeug inzwischen schon im Spiel ist
- **Live-Leitstand auf dem Handy:** Im Querformat lag die Karte über der Liste, die Einsätze ließen sich nicht antippen. Jetzt stehen Karte und Liste nebeneinander
- **Eigene Einsätze und Vorlagen:** Im Formular für Einsätze gibt es die neue Auswahl „Von diesen Gebäuden genügt eines“. So entsteht ein Einsatz zum Beispiel bei einem Ortsverband oder einer Feuerwache. Die bisherigen Felder verlangen weiterhin alle eingetragenen Gebäude
- **Vergütung beim Update einstellen:** Unter „System“ → „Spieleinstellungen“ → „Updates“ legt ihr auf Wunsch eine Mindestvergütung für alle Einsätze fest, zu denen ein Fahrzeug alarmiert ist, ab Werk 0 Prozent. Dort lässt sich das Beenden auch ganz abschalten

## 0.101.1

Den GW-San gibt es jetzt auch auf Feuerwachen mit Rettungsdienst.

Stand 2026-12-28.

### Für Spieler

- **GW-San auf der Feuerwache:** Hat deine Feuerwache die Erweiterung „Rettungsdienst“, kaufst du dort jetzt auch den Gerätewagen Sanitätsdienst. Du findest ihn im Kaufmenü der Wache beim Rettungsdienst. Er braucht einen freien Stellplatz und mindestens vier Leute, zwei davon mit dem Lehrgang „Sanitätseinsatz“. Den Lehrgang gibt es an der Rettungsdienstschule, an der Katastrophenschutzschule und jetzt auch an jeder Feuerwehrschule
- **Was er dort kann:** Dasselbe wie im Ortsverband Rettungsdienst. Bei vielen Verletzten baut er an der Einsatzstelle einen Behandlungsplatz auf, an dem Rettungswagen ihre Patienten übergeben
- **Vorhandene Fahrzeuge:** Einen GW-San aus deinem Ortsverband kannst du auf eine solche Feuerwache versetzen. Im Ortsverband steht er im Kaufmenü jetzt ebenfalls beim Rettungsdienst
- **Eigene Einsätze:** Einsätze, die eigens einen GW-San verlangen, zum Beispiel den Sanitätsdienst beim Konzert, bekommst du weiterhin nur mit einem Ortsverband Rettungsdienst

### Für das Team

- **Forum, Wiki, News und Spendenseite einrichten:** Manchmal ließ die Einrichtung einzelne Adressen aus, obwohl ihr DNS-Eintrag stimmte. Der Browser meldete dort „Keine sichere Verbindung“. Jetzt wartet sie, bis der Webserver die neue Seite kennt, bevor sie die Adresse prüft. Fehlt noch eine Seite, richtet das Update sie von selbst mit ein

## 0.101.0

Die Karte gibt es jetzt auch in 3D. Du kannst sie kippen und drehen und siehst deine Fahrzeuge zwischen Häusern, Bergen und Tälern fahren.

Stand 2026-12-28.

### Für Spieler

- **Einschalten:** Öffne auf der Karte „Ebenen“ und setze den Haken bei „3D-Karte“. Den gleichen Schalter findest du in den Einstellungen. Er gilt nur für dieses Gerät, und ohne Haken bleibt alles bei der normalen Karte
- **Bewegen:** Mit der linken Maustaste verschiebst du die Karte, mit dem Mausrad zoomst du. Mit gedrückter rechter Maustaste drehst und kippst du sie. Auf dem Handy oder Tablet geht das mit zwei Fingern
- **Kompass:** Der Knopf links zeigt, wo Norden ist. Ein Klick richtet die Karte wieder nach Norden aus
- **Gebäude:** Zoomst du nah genug heran, stehen die Häuser in ihrer echten Höhe da, soweit sie in den freien Kartendaten bekannt ist
- **Berge und Täler:** Das Gelände ist echt. Unter „Ebenen“ schaltest du es bei Bedarf ab
- **Alles andere bleibt gleich:** Wachen, Einsätze, Fahrzeuge, Routen, Kreisgrenzen und die Abdeckung funktionieren wie gewohnt, auch die dunkle Karte
- **Leistung:** Die 3D-Karte braucht deutlich mehr Rechenleistung und lädt mehr Daten. Ruckelt sie, stell unter „Einstellungen“ → „Grafik“ eine sparsamere Stufe ein oder nimm die normale Karte. Kann ein Gerät sie gar nicht zeigen, wechselt das Spiel von selbst zurück

### Für das Team

- **Abschalten:** Unter „System“ → „Spieleinstellungen“ → „Funktionen“ nehmt ihr die 3D-Karte für alle aus dem Spiel

## 0.100.0

Leitstelle-Live hat jetzt eine Spendenseite. Wer das Spiel freiwillig unterstützen möchte, findet dort alle Wege dazu. Außerdem legt das Spiel die Credits eigener Einsätze jetzt genauer fest und zeigt sie schon beim Bauen.

Stand 2026-12-28.

### Für Spieler

Den Link „Spenden“ siehst du im Spiel links in der Leiste, sobald die Seite geöffnet ist. Lesen kannst du sie ohne Anmeldung, auch am Handy.

- **Ganz ohne Gegenleistung:** Für eine Spende bekommst du im Spiel nichts, weder Credits noch Fahrzeuge noch einen Rang. Alle spielen unter denselben Bedingungen, und das Spiel bleibt kostenlos
- **So läuft es ab:** Auf der Seite steht, wofür das Geld gebraucht wird, wer es bekommt und wie du spenden kannst. Ein Knopf führt zum jeweiligen Anbieter und zeigt vorher, wohin. Bankdaten kopierst du mit einem Klick
- **Deine Daten:** Bezahlt wird beim Anbieter. Das Spiel fragt keine Zahlungsdaten ab und erfährt nicht, ob dein Konto gespendet hat
- **Ziel:** Hat das Team eins eingetragen, zum Beispiel für die Serverkosten eines Monats, zeigt ein Balken, wie weit es erreicht ist und von welchem Tag der Stand ist

**Eigene Einsätze: Das Spiel legt die Credits fest**

Baust du unter „Übersicht“ → „Eigene Einsätze“ einen Einsatz, bestimmt das Spiel aus deinen Angaben, wie viele Credits er bringt. Eintragen kannst du sie nicht, ändern kann sie nur das Team.

- **Sofort zu sehen:** Bei „Bedarf“, „Personen“, „Verlauf“ und „Prüfen“ steht die Vergütung jetzt unten dabei und rechnet mit, während du baust. Bisher kam sie erst ganz am Ende, nach dem Speichern
- **Woraus sie entsteht:** Ein Klick darauf zeigt, wie viel Fahrzeuge, Arbeitszeit, Ausbildungen, Verletzte und Festgenommene ausmachen und was jede Nachforderung zusätzlich bringt
- **Gerechter berechnet:** Verlangte Mengen wie Löschwasser, Schaummittel oder warme Mahlzeiten zählen jetzt mit. Wer 60.000 Liter verlangt, braucht dafür mehrere Fahrzeuge, und das wird bezahlt. Auch jeder weitere Verletzte bringt mehr. Kommen Verletzte nur selten vor, zählen sie entsprechend weniger. Einsätze, die schon in der Galerie stehen, behalten ihre Credits. Eigene Entwürfe bekommen den neuen Wert beim nächsten Speichern oder Einreichen

### Für das Team

- **Einrichten:** Der Owner findet die Seite unter „Betrieb“ → „Spendenseite“. Dort schreibt er den Text und trägt ein, wer das Geld bekommt und wie gespendet werden kann, zum Beispiel mit einem PayPal-Link oder einer Bankverbindung. Auch Ziel und Adresse der Seite stehen dort
- **Zu Beginn geschlossen:** Öffnen lässt sich die Seite erst, wenn Empfänger und mindestens ein Weg eingetragen sind
- **Nur für den Owner:** Andere Teammitglieder können die Seite nicht ändern, damit niemand Spenden auf ein anderes Konto umleitet
- **Credits eigener Einsätze:** Unter „Moderation“ kannst du die berechnete Vergütung eines Spieler-Einsatzes weiterhin beim Freigeben oder später ändern. Reicht jemand eine neue Fassung ein, siehst du jetzt, wenn sie eine andere Vergütung hat als die freigegebene. So geht ein von dir gesetzter Wert nicht unbemerkt verloren. Wie hoch das Spiel allgemein rechnet, stellst du unter „Einnahmen“ mit „Eigene Einsätze der Spieler: berechnete Vergütung“ ein

## 0.99.1

Am Handy und am Tablet kommst du jetzt aus jedem Menü wieder heraus.

Stand 2026-12-28.

### Für Spieler

Auf kleinen Bildschirmen lag der Knopf zum Schließen manchmal unter der Kamera, unter der Statusleiste oder ganz außerhalb des Bildes. Dann half nur noch, das Spiel neu zu laden. Das ist behoben:

- **Schließen immer im Bild:** Das Kreuz oben rechts bleibt an seinem Platz, auch wenn du nach unten scrollst, etwas eintippst oder das Handy quer hältst. Mit dem Finger bedient ist es außerdem größer und deutlicher zu sehen
- **Zurück-Taste und Wischgeste:** „Zurück“ schließt jetzt das oberste Fenster. Bisher hast du damit gleich das ganze Spiel verlassen. Das gilt auch für das Menü, die „Ebenen“ der Karte und wenn du gerade einen Platz für eine Wache aussuchst
- **Quer gehaltenes Handy:** Fenster füllen jetzt den ganzen Bildschirm, statt oben und unten abgeschnitten zu sein
- **Hauptmenü:** Ganz oben steht „Menü schließen“. Das Menü nutzt die volle Höhe und liegt nicht mehr hinter wartenden Anrufen
- **Ebenen der Karte:** Auch dieses Menü nutzt die volle Höhe, sein Kreuz bleibt beim Scrollen stehen
- **Platz aussuchen:** „Abbrechen“ ist beim Bauen auch quer am Handy zu sehen
- **Spiel in TikTok, Instagram oder Discord geöffnet:** Manche eingebauten Browser zeigen keine Rückfragen wie „Trotzdem verlassen?“. Fenster mit ungespeicherten Änderungen gingen dort nie zu. Jetzt schließen sie sich. Speichere deshalb vorher, was du behalten willst

## 0.99.0

Leitstelle-Live hat jetzt eine eigene News-Seite. Dort stehen alle Updates, Events und Ankündigungen an einem Ort, auch für alle, die gerade nicht im Spiel sind.

Stand 2026-12-28.

### Für Spieler

Den Link findest du im Spiel links in der Leiste, sobald die Adresse eingerichtet ist. Lesen kannst du ohne Anmeldung, auch am Handy.

- **Updates:** Jede Version hat eine eigene Seite mit allem, was neu ist, ausführlich erklärt. Das reicht zurück bis zur allerersten Version. Unten kommst du mit einem Klick zum Update davor und danach
- **Events:** Läuft gerade ein Event, steht es ganz oben, mit der Zeit, die noch bleibt. Auf seiner Seite liest du, was es bringt: mehr Credits, Rabatte, besondere Einsätze oder eine Belohnung. Manche Events kündigt das Team schon vorher an. Vergangene bleiben zum Nachlesen stehen
- **Ankündigungen:** Artikel des Teams, jetzt auch mit Titelbild, Überschriften, Listen und Links. Wichtiges heftet das Team oben an. Dieselben Artikel liest du weiterhin im Spiel unter „Hilfe“
- **Darüber reden:** Unter jeder Meldung führt ein Knopf ins Forum
- **Nichts verpassen:** Nutzt du einen Feedreader, abonnierst du unten auf der Seite den RSS-Feed. Neue Meldungen kommen dann von selbst zu dir
- **Auf Discord:** Kündigt der Bot ein Update oder einen Artikel an, führt ein Knopf direkt zur passenden Seite

### Für das Team

- **Artikel schreiben:** Wie bisher unter „Kommunikation“ → „Neuigkeiten“, jetzt mit Knöpfen für die Formatierung, Vorschau und Titelbild. Bei jedem Artikel legst du fest, ob er auch auf der News-Seite steht oder nur im Spiel und ob er oben angeheftet ist. Einen Artikel nur für das Spiel schreibt auch der Discord-Bot nicht in die Ankündigungen
- **Events vorher ankündigen:** Beim Event gibt es dafür einen Haken. Ohne ihn erscheint es auf der News-Seite erst, wenn es beginnt
- **Einstellungen der Seite:** Im selben Reiter klappst du „News-Website“ auf. Dort steht, ob die Adresse erreichbar ist, und du kannst eine andere eintragen oder die Seite schließen

## 0.98.0

Leitstelle-Live hat jetzt ein Wiki. Dort schlägst du jedes Fahrzeug, jedes Gebäude, jeden Lehrgang und jeden Einsatz nach, und alles ist miteinander verknüpft.

Stand 2026-12-28.

### Für Spieler

Das Wiki ist eine eigene Webseite. Den Link findest du im Spiel links in der Leiste, sobald die Adresse eingerichtet ist. Lesen kannst du ohne Anmeldung, auch am Handy.

- **Fahrzeuge:** Jede Seite zeigt Preis, Besatzung, Löschwasser und Pumpe, nötige Ausbildungen und in welchem Gebäude mit welcher Erweiterung du das Fahrzeug kaufst. Darunter steht, bei welchen Einsätzen es gebraucht wird
- **Einsätze:** Zu jedem Einsatz siehst du Bedarf, Vergütung, Arbeitszeit, mögliche Orte und was du dafür gebaut haben musst. Bei jeder Anforderung stehen gleich die Fahrzeuge, die dazu passen. Auch mögliche Nachforderungen und Ausweitungen sind aufgeführt
- **Gebäude:** Baukosten, Bauzeit und alle Erweiterungen, jeweils mit den Fahrzeugen, die sie freischalten
- **Anhänger und Behälter:** Welche Fahrzeuge sie mitnehmen, was sie können und wo du sie kaufst
- **Lehrgänge:** Schule, Dauer, Kosten, was vorher nötig ist und auf welchen Fahrzeugen die Ausbildung gebraucht wird
- **Anleitungen:** Über 70 kurze Erklärungen von den ersten Schritten bis zur Verbundskasse, dazu eigene Texte des Teams
- **Suchen und filtern:** Die Suche oben findet „lf20“ genauso wie „LF 20“. Jede Liste filterst du nach Organisation, Gruppe und Funktion und sortierst sie mit einem Klick auf die Spalte. So findest du zum Beispiel alle Einsätze, die eine Drehleiter brauchen, und darunter die mit den meisten Credits
- **Immer aktuell:** Die Angaben kommen direkt aus dem Spiel. Ändert sich dort ein Preis oder kommt ein Fahrzeug dazu, steht es kurz darauf auch im Wiki
- **Auf Discord nachschlagen:** Tipp „/wiki“ und ein Wort. Schon beim Schreiben kommen Vorschläge, und die Antwort zeigt das Wichtigste mit Link zur ganzen Seite

### Für das Team

Alles dazu steht im Admin-Panel unter „Kommunikation“ im neuen Reiter „Wiki“.

- **Eigene Texte:** Schreib Anleitungen oder häng einen Hinweis an ein Fahrzeug, Gebäude oder einen Einsatz. Verborgene Texte sieht nur das Team
- **Einstellen, was zu sehen ist:** Das Wiki lässt sich schließen, und Nachforderungen und Ausweitungen lassen sich ausblenden, falls sie eine Überraschung bleiben sollen
- **Eigene Adresse:** Ab Werk „wiki.“ vor der Domain des Spiels. Du siehst, ob sie erreichbar ist, und kannst eine andere eintragen

## 0.97.0

Das Ticketsystem ist rundum überarbeitet: Bilder mitschicken, selbst schließen, sehen, wer dran ist, und am Ende Sterne vergeben. Im Spiel, im Admin-Panel und auf Discord.

Stand 2026-12-28.

### Für Spieler

Deine Tickets findest du im Spiel unter „Hilfe“ im Reiter „Tickets“, der bisher „Fragen an das Team“ hieß.

- **Bilder mitschicken:** Häng Bilder an ein neues Ticket oder an eine Antwort. Wähle sie aus oder füge einen Screenshot mit Strg+V direkt ein. Große Bilder verkleinert das Spiel von selbst. Ein Klick auf ein Bild zeigt es groß
- **Fehler leichter melden:** Wählst du „Fehler im Spiel“, fragt das Formular nacheinander: Was ist passiert? Was hast du vorher gemacht? Was hättest du erwartet? So muss das Team seltener nachfragen
- **Angaben zu deinem Gerät:** Bei Fehlern kannst du Angaben wie Spielversion, Browser und Bildschirmgröße mitschicken. Unter „Was wird mitgeschickt?“ siehst du vorher alles, und mit dem Haken schaltest du es aus
- **Sehen, wer dran ist:** An jedem Ticket steht, ob das Team am Zug ist oder auf deine Antwort wartet
- **Selbst schließen und wieder öffnen:** Hat sich etwas geklärt, drück auf „Ist erledigt“. Kommt das Problem zurück, drück auf „Wieder öffnen“ oder schreib einfach weiter
- **Erinnerung statt Vergessen:** Wartet das Team mehrere Tage auf deine Antwort, erinnert dich das Spiel. Im Ticket steht, wann es sich sonst von selbst schließt. Auch danach öffnet es deine Antwort wieder
- **Sterne vergeben:** Ist ein Ticket erledigt, bewertest du die Hilfe mit einem bis fünf Sternen und schreibst auf Wunsch etwas dazu. Das ist freiwillig
- **Auf Discord genauso:** Bilder wandern in beide Richtungen. Was du in den Kanal deines Tickets stellst, steht auch im Spiel, und umgekehrt

### Für das Team

- **Dringlichkeit:** Niedrig, normal, hoch oder dringend. Dringende Tickets stehen in der Liste oben
- **Neuer Status „Wartet auf Spieler“:** „Antworten und warten“ schickt die Antwort und wartet auf den Spieler. Meldet er sich, geht das Ticket wieder an das Team
- **Etiketten:** Eigene Stichwörter an Tickets hängen und danach filtern
- **Sammeltickets:** Melden viele denselben Fehler, hängt ihr die Tickets an eines. Eine Antwort geht dann auf Wunsch an alle, und mit einem Klick sind alle erledigt
- **Mehrere auf einmal:** Tickets in der Liste anhaken und zusammen zuweisen, erledigen oder mit einem Etikett versehen
- **Nicht doppelt antworten:** Im Ticket steht, wer es gerade noch offen hat und wer schon schreibt
- **Antwortvorlagen:** Mit Titel und Kategorie, der Name des Spielers wird von selbst eingesetzt. Die bisherigen Vorlagen sind übernommen
- **Verlauf:** Wer hat wann was geändert? Das steht jetzt im Ticket
- **Discord:** Im Kanal gibt es Knöpfe für Rückfragen und zum Erledigen mit Antwort und ein Menü für die Dringlichkeit. Der neue Kanal „ticket-übersicht“ zeigt alle offenen Tickets auf einen Blick. Bleibt ein Spieler zu lange ohne Antwort, erinnert der Bot das Team
- **Statistik:** Zeit bis zur Erledigung, Bewertungen, Dringlichkeit und häufigste Etiketten

## 0.96.0

Leitstelle-Live bekommt ein eigenes Forum im Web, das mit Discord Hand in Hand läuft. Dazu lassen sich echte Wachen jetzt vorplanen, und es gibt zwei neue Fahrzeuge für die Feuerwehr mit neun eigenen Einsätzen.

Stand 2026-12-28.

### Für Spieler

**Das Forum**

- **Eine eigene Seite:** Im Forum stellst du Fragen, sammelst Ideen, zeigst deine Leitstelle oder quatschst mit anderen. Den Link findest du im Spiel in der Seitenleiste, sobald das Team die Adresse eingerichtet hat. Es funktioniert am Computer und am Handy
- **Kein neues Konto:** Drücke im Forum auf „Anmelden“. Bist du im Spiel angemeldet, bist du es danach auch im Forum
- **Themen und Antworten:** Such dir einen Bereich aus, eröffne ein Thema oder antworte. Du kannst fett und kursiv schreiben, Listen anlegen und andere zitieren. Eigene Beiträge lassen sich ändern und löschen
- **Nichts verpassen:** Neues ist hervorgehoben, und ein Thema öffnet sich beim ersten ungelesenen Beitrag. Folgst du einem Thema, bekommst du im Spiel eine Nachricht, wenn jemand antwortet
- **Suche:** Durchsucht Überschriften und Beiträge in allen Bereichen
- **Mit Discord verbunden:** Was du im Web schreibst, steht auch im Forum auf Discord, und umgekehrt. So reden alle miteinander, egal wo sie schreiben
- **Etwas stört?** Jeden Beitrag kannst du dem Team melden. Der Wortfilter gilt auch hier

**Echte Wachen vorplanen**

- **Erst planen, später bauen:** Wenn du eine echte Wache übernimmst, gibt es im letzten Schritt den neuen Knopf „Nur vorplanen“. Das kostet nichts. Name, Bauplatz, alle Fahrzeuge, Dienstzeiten, Reserve und Ausbauten bleiben erhalten
- **Auch wenn schon alle Baupläne laufen:** Bisher war dann Schluss. Jetzt planst du weitere Wachen vor und baust sie, sobald ein Bauplan fertig ist
- **Bauen mit einem Klick:** Vorgeplante Wachen stehen auf der Karte und unter „Bauen“ bei „Vorgeplant“. Dort siehst du die Fahrzeuge, änderst die Liste, verschiebst die Wache oder baust sie

**Neue Fahrzeuge der Feuerwehr**

- **Kleintanklöschfahrzeug (KTLF):** Klein, wendig und mit 1.000 Litern Wasser an Bord. Es kommt dorthin, wo große Löschfahrzeuge stecken bleiben. Vier neue Einsätze brauchen es: ein brennender Traktor im Hohlweg, ein Böschungsbrand am Hang, ein Autobrand in einer niedrigen Tiefgarage und ein Laubenbrand zwischen engen Gartenwegen
- **Logistikanhänger Wassergefahren:** Bringt Tauchpumpen, Schläuche, Sandsäcke und Strom auf einmal. Er steht auf einem Stellplatz für Anhänger. Fünf neue Einsätze brauchen ihn: vollgelaufene Keller in einer ganzen Häuserzeile, ein Trafohaus unter Wasser, ein Rohrbruch in der Turnhalle, ein steigender Bach und ein Auto in der überfluteten Unterführung
- **Wird erkannt:** Beide kennt das Spiel jetzt auch, wenn du die Fahrzeugliste einer echten Wache einfügst

**Tickets auf Discord**

- Sobald jemand aus dem Team dein Ticket übernimmt, steht der Name vorn im Namen des Kanals. So siehst du sofort, dass sich jemand kümmert

### Für das Team

- **Kommunikation → „Forum“:** Bereiche anlegen, sortieren, ändern und löschen, festlegen, wer dort Themen eröffnet, den passenden Forenkanal auf Discord wählen, das Forum öffnen oder schließen und bestimmen, ob Gäste mitlesen
- **Direkt im Forum:** Themen anheften, schließen, verschieben, Beiträge ändern und löschen. Alles steht im Protokoll. Dafür muss dein Code im Admin-Panel bestätigt sein
- **Moderation:** Gemeldete Beiträge landen bei den anderen Meldungen, mit Verwarnen, Stummschalten und Sperren
- **Spieleinstellungen → „Forum“:** Wie alt ein Konto zum Schreiben sein muss, wie viele Beiträge und Themen erlaubt sind und wie lange sich eigene Beiträge ändern lassen
- **Admin-Panel merkt sich dein Gerät:** Bei der Eingabe des 2FA-Codes gibt es den Haken „Dieses Gerät 30 Tage merken“. Bis dahin öffnet sich die Verwaltung in diesem Browser ohne neuen Code. Unten links beim Schild-Symbol siehst du alle gemerkten Geräte und meldest sie einzeln oder alle auf einmal ab. Bei einem neuen Passwort oder einem anderen Rang passiert das von selbst
- **Für den Owner:** „Team und Rechte“ zeigt, wer wie viele Geräte gemerkt hat, und meldet sie ab. Wie viele Tage gelten oder ob das Merken ganz aus ist, steht unter „Spieleinstellungen“ → „Anmeldung im Admin-Bereich“
- **Discord-Tickets:** Der Name steht vorn, egal ob ihr das Ticket auf Discord oder im Admin-Bereich übernehmt. Discord erlaubt nur wenige Umbenennungen hintereinander, nach schnellen Wechseln kann es einige Minuten dauern

## 0.95.0

Die Verbundskasse kann mehr: Euer Verbund steckt Geld in dauerhafte Projekte, startet Booster für alle, hilft beim Kauf von Fahrzeugen, begrüßt neue Mitglieder mit einem Startpaket und belohnt die Fleißigsten mit einem Wochenziel.

Stand 2026-12-28.

### Für Spieler

Im Verbandsmenü gibt es zwei neue Seiten: „Projekte und Booster“ und „Zuschüsse und Ziele“. Ansehen dürfen sie alle Mitglieder. Geld ausgeben darf, wessen Rang die Kasse verwaltet.

**Verbandsprojekte**

- **Vier Projekte:** Gemeinsame Ausbildung macht Lehrgänge schneller, der Bauhof des Verbunds Bauarbeiten, die Nachwuchsarbeit die Personalwerbung, zu der dann auch mehr Leute kommen, und Gemeinsame Übungen die Arbeit an Einsätzen
- **Dauerhaft für alle:** Jede fertige Stufe bringt allen Mitgliedern 2 % mehr Tempo, bei fünf Stufen also 10 %. Das wirkt zusätzlich zu Boostern und auch auf Gebäude des Verbunds. Laufende Einsätze werden sofort schneller, Bauarbeiten, Werbung und Lehrgänge ab dem nächsten Start
- **Nach und nach bezahlen:** Die erste Stufe kostet 200.000 Credits, jede weitere mehr. Ihr zahlt aus der Kasse ein, so viel gerade da ist, und der Balken zeigt, was noch fehlt. Ist eine Stufe fertig, bekommen alle eine Nachricht
- **Beim Austritt:** Wer den Verbund verlässt, hat den Vorteil nicht mehr

**Verbandsbooster**

- **Direkt aus der Kasse:** Wähle eine Art und 1 bis 6 Stunden, der Booster gilt sofort für alle Mitglieder. Läuft schon ein gleicher, beginnt er danach
- **Preis:** 20.000 Credits je Stunde und 2.000 mehr für jedes Mitglied
- **Keine Credits-Booster:** Die gibt es aus der Kasse nicht

**Zuschuss für ein Fahrzeug**

- **Antrag stellen:** Dir fehlt Geld für ein bestimmtes Fahrzeug? Wähle es aus, gib einen Betrag an und schreib dazu, wofür du es brauchst
- **Zusage:** Sagt der Verbund zu, liegt der Betrag 7 Tage für dich bereit und wird beim Kauf dieses Fahrzeugs automatisch abgezogen. Im Kaufmenü steht der Preis schon mit Abzug, auch „Echte Wache übernehmen“ rechnet ihn ein. Nur das erste Fahrzeug, das zu einem Neubau gehört, ist davon ausgenommen
- **Grenzen:** Einen Antrag kannst du stellen, sobald du 3 Tage im Verbund bist. In 7 Tagen sind je Mitglied bis zu 1.000.000 Credits Zuschuss möglich
- **Nichts geht verloren:** Kaufst du das Fahrzeug nicht, verzichtest du oder verlässt du den Verbund, geht das Geld zurück in die Kasse

**Startpaket für neue Mitglieder**

- Euer Verbund kann neuen Mitgliedern bis zu 100.000 Credits zum Einstieg schenken. Jeder bekommt es je Verbund nur beim ersten Beitritt, höchstens fünf neue Mitglieder in 24 Stunden und nur, solange genug in der Kasse ist

**Wochenziel mit Prämie**

- **Drei Ziele zur Wahl:** eigene Einsätze abschließen (Großlagen, Übungen und Probeläufe zählen nicht), bei Einsätzen anderer helfen oder Aufgaben der Lagetafel lösen
- **Prämie:** Ihr legt bis zu 500.000 Credits aus der Kasse zurück und bestimmt, wie viele Plätze etwas bekommen und was man mindestens schaffen muss. Nach 7 Tagen wird automatisch ausgezahlt, weiter oben gibt es mehr. Bei Gleichstand wird geteilt
- **Rangliste:** Den Zwischenstand sehen alle jederzeit. Was niemand erreicht, geht zurück in die Kasse

### Für das Team

- **Verbünde → Verbund → „Projekte und Zuschüsse“:** Alles auf einen Blick. Stufen lassen sich setzen, Zuschüsse und Wochenziele beenden, das Geld geht dabei zurück in die Kasse
- **Spieleinstellungen → „Verbünde“:** Preise, Stufen, Wirkung, Laufzeiten und Höchstbeträge
- **Spieleinstellungen → „Funktionen“:** Ausgaben der Verbundskasse ganz ein- oder ausschalten

## 0.94.0

Bei langen Einsätzen gibt es jetzt wirklich etwas zu tun: Auf der neuen Lagetafel verteilst du deine Fahrzeuge auf die Abschnitte der Einsatzstelle, reagierst auf Lagemeldungen und löst kleine Aufgaben. Das gilt für Absicherungen ab 20 Minuten, für Großlagen im Verbund und für globale Lagen.

Stand 2026-12-28.

### Für Spieler

**Lagetafel**

Sobald das erste Fahrzeug vor Ort ist, steht im Einsatzfenster der neue Abschnitt „Lagetafel“. Auch in der Einsatzliste führt ein Knopf direkt dorthin.

- **Lageplan mit Abschnitten:** Du siehst einen gezeichneten Plan der Einsatzstelle mit vier oder fünf Abschnitten, zum Beispiel Spitze, Zugmitte und Abschluss bei einer Demo oder Wasserversorgung und Patientenablage bei einem Großbrand. Es gibt sieben verschiedene Pläne, je nach Einsatz
- **Fahrzeuge verteilen:** Zieh deine Fahrzeuge auf einen Abschnitt oder tippe erst das Fahrzeug und dann den Abschnitt an. An jedem Abschnitt steht, wie viele da sind und wie viele gebraucht werden: Gelb heißt, es fehlt etwas, Grün heißt besetzt. Welches Fahrzeug du nimmst, ist egal. Je mehr Fahrzeuge vor Ort sind, desto mehr wird auch gebraucht
- **Lagemeldungen:** Alle paar Minuten ändert sich etwas. Am Eingang wächst die Schlange, am Ostufer rufen Leute um Hilfe, der Druck in der Leitung fällt. Dann werden an einer anderen Stelle mehr Kräfte gebraucht und du verteilst neu
- **Zuschlag:** Je länger die Abschnitte richtig besetzt sind, desto mehr Credits gibt es am Ende, bis zu 25 % zusätzlich. Wie gut es bisher lief, siehst du jederzeit auf der Tafel. Am Ende steht es im Einsatzverlauf
- **Kein Zwang:** Wer die Lagetafel nicht nutzt oder offline ist, verliert nichts. Der Einsatz läuft wie bisher, nur der Zuschlag fehlt

**Vier Aufgaben zum Mitmachen**

Mit den Lagemeldungen kommen Aufgaben auf die Tafel. Übernimmst du eine, gehört sie drei Minuten lang dir. Sie sieht jedes Mal anders aus.

- **Straßen sperren:** Setze wenige Sperren so, dass niemand mehr zur Gefahrenstelle kommt. War noch ein Weg offen, wird er dir gezeigt
- **Wasserversorgung aufbauen:** Dreh Schlauchstücke, bis das Wasser vom Hydranten beim Löschfahrzeug ankommt
- **Verletzte sichten:** Teile sechs Verletzte in Rot, Gelb und Grün ein. Die Regeln stehen dabei
- **Suchgebiet eingrenzen:** Schick fünf Suchtrupps los. Jeder meldet, wie weit es von ihm noch ist
- **Belohnung:** Jede gelöste Aufgabe bringt 750 Credits, bis zu 30 Mal in 24 Stunden. Zählen tun nur bezahlte Aufgaben, wer danach weiterhilft, verliert am nächsten Tag nichts. Bei Großlagen und globalen Lagen wird dadurch auch die restliche Arbeit für alle kürzer
- **Nicht geschafft?** Kein Problem. Die Aufgabe ist danach wieder frei und lässt sich mit einer neuen Lage noch einmal übernehmen

**Zusammen im Verbund und bei globalen Lagen**

- **Eine Tafel für alle:** Alle Beteiligten sehen dieselbe Tafel und dieselben Lagemeldungen. Jeder verteilt seine eigenen Fahrzeuge, gezählt werden alle zusammen
- **Mehr Aufgaben:** Bei Großlagen gibt es bis zu zwölf, bei globalen Lagen bis zu 24. Mehrere Spieler können gleichzeitig verschiedene lösen, und du siehst, wer gerade woran arbeitet

### Für das Team

- **Spieleinstellungen → „Lagetafel“:** Abstand der Lagemeldungen, Anzahl der Aufgaben, bezahlte Aufgaben je Spieler in 24 Stunden und wie stark eine Aufgabe Großlagen verkürzt
- **Spieleinstellungen → „Einnahmen“:** Zuschlag für richtig besetzte Abschnitte und Credits je Aufgabe
- **Spieleinstellungen → „Funktionen“:** Lagetafel ganz ein- oder ausschalten
- **Statistiken:** Die Credits aus Aufgaben stehen als eigener Posten „Lagetafel“ bei den Einnahmen

## 0.93.0

Neu ist die Einsatzplanung: Theaterwachen, Demos, Sanitätsdienste und Krankentransporte siehst du jetzt schon Stunden vorher, teilst deine Fahrzeuge in Ruhe ein und planst gleich die Ablösung mit.

Stand 2026-12-27.

### Für Spieler

**Einsatzplanung: Aufträge mit festem Beginn**

In der Leiste links gibt es den neuen Punkt „Planung“, in der einfachen Ansicht unter „Mehr“. Dort liegen Aufträge, die erst später beginnen. Die Zahl am Knopf zeigt, wie viele neue auf dich warten.

- **Vorher wissen, was kommt:** Zu jedem Auftrag siehst du Beginn, Ort, Dauer, was gebraucht wird und wie viele Credits es gibt. Es kommen nur Aufträge, die dein Fuhrpark schafft
- **Zusagen oder ablehnen:** Beides kostet nichts, und auch absagen kannst du bis zum Beginn. Bis zu fünf Aufträge lassen sich zugleich zusagen. Was du nicht annimmst, verfällt zum Beginn
- **Fahrzeuge selbst einteilen:** Die passenden stehen oben, das nächste zuerst. „Passende auswählen“ stellt dir alles Nötige zusammen. Darüber steht, was noch fehlt. Ist ein Fahrzeug zur selben Zeit schon woanders eingeteilt, siehst du das sofort
- **Losfahren von selbst:** Zum Beginn rücken deine Fahrzeuge automatisch aus, auch wenn du nicht im Spiel bist. Bis dahin kannst du sie ganz normal einsetzen. Wer dann noch arbeitet, kommt direkt danach. Das gilt auch für Fahrzeuge, die gerade einen Patienten ins Krankenhaus bringen. Kann ein Fahrzeug gar nicht fahren, bekommst du eine Nachricht
- **Mehr Credits für gute Planung:** War alles Nötige eingeteilt und ist spätestens eine halbe Stunde nach dem Beginn losgefahren, gibt es 15 % zusätzlich

**Ablösung**

Lange Einsätze binden Fahrzeuge jetzt nicht mehr bis zum Schluss.

- **Schon beim Planen:** Dauert ein Auftrag mindestens eine Stunde, kannst du eine zweite Schicht einteilen. Sie fährt zur Hälfte der Zeit los
- **Im laufenden Einsatz:** Bei langen Absicherungen und Großlagen steht im Einsatzfenster der neue Abschnitt „Ablösung“. Du wählst, wer geht, wer dafür kommt und wann die Neuen losfahren, sofort oder bis zu zwei Stunden später
- **Ohne Lücke:** Die bisherigen Fahrzeuge rücken erst ein, wenn die neuen da sind. Kommt nur ein Teil, bleibt vor Ort, wer dort noch gebraucht wird. Kommt niemand, bleiben alle. In beiden Fällen bekommst du eine Nachricht
- **Belohnung:** Klappt der erste Wechsel bei einer langen Absicherung ohne Lücke, gibt es noch einmal 10 % zusätzlich

**Verbandskasse: Auszug verständlicher**

- **Abgabe steht oben:** Die Abgabe eines Mitglieds steht je Tag in einer Zeile, die mitwächst. Bisher blieb sie an der Stelle der ersten Einnahme des Tages stehen und rutschte nach unten, es sah also aus, als käme nichts mehr an. Jetzt rückt sie mit jeder Einnahme nach oben und zeigt deren Uhrzeit, im Spiel und auf Discord
- **Klarer erklärt:** Im Reiter „Kasse“ steht jetzt, wovon die Abgabe abgeht: von Einsätzen, Transporten und Kliniken. Belohnungen, Missionen und Verkäufe behält jeder ganz. Ist gar keine Abgabe eingestellt, steht das ebenfalls dort

### Für das Team

- **Spieleinstellungen → „Einsatzplanung“:** Anzahl und Abstand neuer Aufträge, wie viele man zusagen kann, wie weit im Voraus sie liegen und wie lange sie dauern
- **Spieleinstellungen → „Einnahmen“:** die beiden Zuschläge
- **Spieleinstellungen → „Funktionen“:** Einsatzplanung ganz ein- oder ausschalten. Schon zugesagte Aufträge laufen dann noch weiter

## 0.92.0

„Echte Wache übernehmen“ liest jetzt auch Dienstzeiten und Reservefahrzeuge aus der Liste. Dazu kommen viele Fahrzeuge und Abrollbehälter der Feuerwehr, die ihr als fehlend gemeldet habt.

Stand 2026-12-27.

### Für Spieler

**Dienstzeiten und Reserve aus der Fahrzeugliste**

Hinter vielen Fahrzeugen steht in echten Listen, wann sie besetzt sind. Fügst du so eine Liste unter „Bauen“ → „Echte Wache übernehmen“ ein, übernimmt das Spiel diese Angaben.

- **Rund um die Uhr:** „(24 h)“ heißt, dass das Fahrzeug immer im Dienst ist
- **Feste Zeiten:** Aus „(Mo–Fr 7–19 Uhr, Sa 8–14 Uhr)“ werden genau diese Dienstzeiten. Je Tag gibt es im Spiel eine Zeit. Stehen mehrere da oder nur „(12 h)“, füllt das Spiel sie sinnvoll aus und bittet dich, das zu prüfen
- **Reserve:** Fahrzeuge mit „(Reserve, Rotation mit …)“ werden als Reserve eingestellt. Sie rücken nur aus, wenn du sie selbst auswählst. Unter gleichen Fahrzeugen werden sie zuletzt gekauft
- **Springerbesatzung:** Solche Fahrzeuge werden erkannt, auch wenn die Klammer erst in der nächsten Zeile steht. Einstellen musst du nichts, freies Personal der Wache besetzt sie von selbst
- **Vor dem Bau änderbar:** Unter jedem Fahrzeug im Vergleich steht „Dienst“. Ein Klick darauf öffnet Dienstzeit und Reserve. Nach dem Kauf stellt der Bauplan alles von selbst ein, später änderst du es wie immer am Fahrzeug

**Neue Fahrzeuge der Feuerwehr**

Alle vier kaufst du in der Feuerwache.

- **UHF, Unfallhilfsfahrzeug Straßenbahn:** hebt und verschiebt entgleiste Bahnen. Es braucht den Ausbau „Bahnrettung“ und zwei Kräfte mit dem Lehrgang Bahnrettung
- **VLF, Vorauslöschfahrzeug:** klein, schnell und mit 1.600 Litern Wasser. Es zählt als Löschfahrzeug
- **GW-BSE, Gerätewagen Brandschutzerziehung:** für Besuche in Kindergärten, Schulen und Pflegeheimen
- **Meldekrad:** erkundet im Stau und bringt Meldungen, wo der Funk versagt

**15 neue Abrollbehälter und zwei Anhänger**

Die Behälter fährt das WLF. Freigeschaltet werden sie mit einem Abrollbehälter-Stellplatz oder dem Gebäudekomplex, der AB-STRAB mit dem Ausbau „Bahnrettung“.

- **Umwelt:** AB-Universal, AB-Ölwehr mit Löschwasserrückhaltung und AB-Ölsperre
- **Wasser und Hochwasser:** AB-Pumpen mit 5.000 Litern je Minute, AB-Deichschutz, AB-Wasserrettung (auch für Eis) und AB-KatS
- **Brand:** AB-Schaummittel mit 8.000 Litern, AB-Belüftung mit Löschraupe, AB-Hochvolt für brennende Elektroautos und AB-Atem-/Strahlenschutz
- **Technische Hilfe:** AB-STRAB für Straßenbahnen und AB-Bau zum Abstützen
- **Betreuung:** AB-Zelt für 50 und AB-Notunterkunft für 100 Personen
- **Anhänger mit Kippmulde:** für Sand, Bindemittel und Schutt. Er steht auf einem Anhänger-Stellplatz
- **Anhänger Motorkettensägen:** wenn nach einem Sturm viele Bäume zugleich zu räumen sind. Auch er steht auf einem Anhänger-Stellplatz

**38 neue Einsätze**

Damit die neuen Fahrzeuge auch etwas zu tun haben, gibt es passende Einsätze. Sie erscheinen, sobald du die passenden Fahrzeuge und Behälter hast:

- entgleiste und zusammengestoßene Straßenbahnen, Personen unter der Bahn
- Brandschutzerziehung in Kita, Schule und Pflegeheim, Räumungsübungen und Infostände
- Erkundung mit dem Meldekrad bei Stau, Sturm und Funkloch
- Löschwasser, das aufgefangen werden muss, und Ölsperren auf Fluss, Teich und im Hafen
- Sickerstellen am Deich, überflutete Unterführungen und Keller
- verschüttete Bauarbeiter, einsturzgefährdete Wände
- umgestürzte Bäume auf Straßen und Dächern
- brennende Elektroautos und Notunterkünfte nach Bränden

**Mehr Bezeichnungen werden erkannt**

Diese Schreibweisen ordnet „Echte Wache übernehmen“ jetzt richtig zu: GW-HRD (Höhenrettung), FwA-Boot, FwA-S-Boote und Schlauchboote, Anh-MGV und AB-Großventilator (Lüfter), RTW-Neonat, RTW-MANV, GW-EV (Einsatzversorgung), FuDW und ePKW (Funkdienstwagen), AB-Büro (Einsatzleitung) FwA-MKS (Motorkettensägen) sowie AB-Sondereinsatz und AB-Betreuung (Notunterkunft).

## 0.91.0

Im Video-Fenster laufen jetzt deine eigenen Videos und YouTube. Und das Team kann allen Spielern direkt im Spiel eine Nachricht zeigen.

Stand 2026-12-27.

### Für Spieler

**Eigene Videos im Video-Fenster**

„Einstellungen“ → „Video“ öffnet jetzt eine Übersicht. Dort suchst du aus, was im kleinen Fenster über der Karte läuft: das Video des Teams, ein eigenes oder eines von YouTube.

- **Hochladen:** Wähle eine Datei im Format MP4 oder WebM, gib ihr einen Namen und bestätige, dass du sie verwenden darfst. Möglich sind bis zu 3 Videos mit je höchstens 40 MB
- **Nur für dich:** Andere Spieler sehen deine Videos nicht. Das Team sieht nur, wie sie heißen und wie groß sie sind, dazu deine YouTube-Links
- **Endlosschleife:** Das Video beginnt am Ende von vorn. Das Fenster passt sich an, ob es im Hochformat oder im Querformat aufgenommen ist
- **Löschen:** Jedes Video entfernst du dort auch wieder. Dann ist es sofort vom Server verschwunden

**YouTube im Video-Fenster**

- **Link einfügen:** Kopiere den Link eines Videos oder Shorts und füge ihn in der Übersicht ein. Bis zu 30 Links kannst du dir merken
- **Bedienung:** Ton, Pause und Vollbild steuerst du im Player von YouTube. Werbung kann laufen, darauf hat das Spiel keinen Einfluss
- **Erst fragen, dann laden:** Bevor zum ersten Mal ein YouTube-Video startet, fragt das Spiel auf jedem Gerät nach. Denn dabei erfährt Google deine IP-Adresse. Ohne dein Ja wird nichts von YouTube geladen. In der Übersicht nimmst du die Erlaubnis jederzeit zurück
- **Wenn ein Video nicht läuft:** Manche Kanäle erlauben das Abspielen auf anderen Seiten nicht. Dann hilft nur ein anderes Video

**Nachrichten vom Team als Pop-up**

Wichtige Nachrichten des Teams gehen jetzt als Fenster mitten im Spiel auf, zum Beispiel vor einem großen Event.

- Jede Nachricht siehst du einmal. Mit dem Schließen gilt sie als gelesen, auf allen deinen Geräten
- Warst du nicht online, erscheint sie beim nächsten Anmelden, solange sie noch gilt
- Während des Tutorials und beim Platzieren eines Gebäudes wartet sie, damit sie dich nicht unterbricht

## 0.90.0

Ruckelt das Spiel bei dir? Jetzt stellst du ein, wie aufwendig es zeichnet, und das Spiel sagt dir, was zu deinem Gerät passt.

Stand 2026-12-27.

### Für Spieler

**Grafik einstellen**

Unter „Einstellungen“ gibt es drei Stufen. Sie gelten nur für das Gerät, an dem du gerade sitzt. Am Spiel selbst ändert sich nichts, Fahrzeuge sind in jeder Stufe gleich schnell und kommen zur gleichen Zeit an.

- **Hoch:** Alles an, wie bisher
- **Mittel:** Fahrzeuge bewegen sich mit bis zu 30 Bildern je Sekunde. Schatten unter den Fahrzeugen, Schnee und Feuerwerk fallen weg, das Blaulicht blinkt weiter
- **Sparsam:** Fahrzeuge bewegen sich mit bis zu 12 Bildern je Sekunde, das Blaulicht leuchtet ruhig. Animationen, Schatten und Feiertagsdeko sind aus. Gedacht für ältere Laptops, Tablets und Handys

**Empfehlung für dein Gerät**

- **Selbst messen:** Der Knopf „Was passt zu meinem Gerät?“ in den Einstellungen misst ein paar Sekunden lang, wie viele Bilder dein Gerät mit voller Grafik schafft. Danach siehst du die empfohlene Stufe und übernimmst sie mit einem Klick.
  Am besten misst du, wenn auf der Karte gerade viel los ist
- **Von selbst:** Läuft das Spiel länger nicht flüssig, erscheint oben ein Hinweis mit der passenden Stufe. „Umstellen“ ändert sie sofort, mit „So lassen“ kommt der Hinweis auf diesem Gerät nicht wieder

**In jeder Stufe schneller**

Das Blaulicht auf der Karte sieht aus wie bisher, wird aber viel sparsamer gezeichnet. In unserem Test mit 60 fahrenden Fahrzeugen und einem künstlich gebremsten Rechner stieg die volle Grafik dadurch von 13 auf 30 bis 40 Bilder je Sekunde. Auch die kleinen Fahrzeuge auf der Anfahrt und die Fortschrittsbalken in der Einsatzliste brauchen weniger Rechenzeit.

## 0.89.0

Das THW wird größer: zwölf neue Fahrzeuge und Anhänger, vier neue Ausbauten und 28 Einsätze, in denen du sie brauchst. Außerdem sehen Fahrten auf der Karte endlich so schnell aus, wie sie sind.

Stand 2026-12-27.

### Für Spieler

**Neue Ausbauten für den THW-Ortsverband**

- **Fachgruppe Bergungstauchen:** Eine eigene Fachgruppe mit Tauchkraftwagen, dem Boot „Rettung und Sicherung“ und einem Schlauchboot. Für den Tauchkraftwagen brauchst du wie bisher den Lehrgang für Bergungstaucher.
  Steht er bei dir schon in der Fachgruppe Wassergefahren, ändert sich nichts
- **Bergungsgruppe mit Abstützsystem Holz:** Ein Anhänger voller Balken und Verbinder. Damit stützt dein GKW Wände, Decken und Gewölbe ab, die einzustürzen drohen
- **Zugtrupp des Fachzugs Logistik:** Ein eigener MTW, der bei langen Einsätzen Verpflegung und Nachschub ordnet. Er führt auch sonst wie jeder Zugtrupp. Vorher baust du die Fachgruppe Logistik
- **Örtliche Gefahrenabwehr:** Ein Beleuchtungs-Unimog fürs Gelände, eine Netzersatzanlage mit 300 kVA und ein Verkehrsleitanhänger

**Mehr für vorhandene Fachgruppen**

- **Räumen:** Kettenbagger und Tieflader. Der Bagger kommt dort voran, wo ein Radlader im weichen Boden stecken bleibt. Zum Einsatz gehört immer der Tieflader hinter dem Kipper dazu
- **Gerüstsystem:** Das Einsatz-Gerüstsystem gibt es zusätzlich auf einem Anhänger mit Wechselbrücke
- **Infrastruktur, Verpflegung und Materialwirtschaft:** Jede bekommt einen Stellplatz für einen eigenen MLW V. Die Verpflegung bekommt außerdem einen Feldkochherd, die Materialwirtschaft einen Gabelstapler
- **Ohne Ausbau zu haben:** Der PKW und der Mehrzweckanhänger des Ortsverbands

**28 neue Einsätze**

- **Abstützen:** Giebelwand nach einem Brand, gerammte Hofdurchfahrt, durchhängende Kellerdecke, Risse im Kirchengewölbe, schiefe Scheune, gebrochener Träger an einer Tribüne
- **Tauchen:** verklemmtes Schleusentor, Bäume vor dem Wehr, Auto im Hafenbecken, Netz in der Schiffsschraube, beschädigter Bootssteg, undichte Leitung im See
- **Logistik:** Versorgungspunkt für Helfer, Nachschub im Hochwasser, Verpflegung bei einer Vollsperrung, Lager für eine Notunterkunft
- **Licht, Strom und Verkehr:** Unfallstellen im Gelände und auf der Autobahn, nächtliche Suche, versperrte Waldwege, Strom für Klinik, Kühlhaus und Wasserwerk, Material für ein Stadtfest
- **Räumen:** Hangrutsch, einsturzgefährdete Brandruine, verstopfter Bach
- Jeder Einsatz kommt erst, wenn du den passenden Ausbau hast

**Fahrten auf der Karte sehen so schnell aus, wie sie sind**

- 100 km/h auf der Anzeige sind auf der Karte wirklich 100 km/h, das haben wir an echten Fahrten nachgemessen. Langsam wirkten sie, weil die Fahrzeuge viel größer gezeichnet waren als die Straße unter ihnen.
  Aus der Nähe passen die Fahrzeuge jetzt viel besser zur Straße
- Klickst du bei einem Fahrzeug auf „Verfolgen“, geht die Karte näher heran. Außerdem kannst du zwei Stufen weiter hineinzoomen als bisher
- Ankunftszeiten und Tempo ändern sich nicht
- Sind dir die Fahrzeuge zu klein, schaltest du unter „Einstellungen“ „Fahrzeuge auf der Karte größer zeichnen“ ein

**Echte Wache übernehmen**

- Das Spiel erkennt jetzt auch diese Fahrzeuge in einer eingefügten Liste. Ein großer Ortsverband mit zwei Zügen, Fachzug Logistik und Fachzug Führung lässt sich damit vollständig nachbauen

## 0.88.0

Baue echte Wachen nach: Du fügst eine Fahrzeugliste ein, und das Spiel macht daraus einen vollständigen Bauplan.

Stand 2026-12-27.

### Für Spieler

**Echte Wache übernehmen**

- **Wo es steht:** Drücke auf „Bauen“. Oben findest du „Echte Wache übernehmen“ mit dem Knopf „Fahrzeugliste einfügen“
- **Liste einfügen:** Kopiere die Fahrzeuge einer Wache, zum Beispiel von ihrer Website oder aus einer Wachen-Datenbank, oder tippe sie selbst ein. Eine Zeile je Fahrzeug, Anhänger oder Abrollbehälter genügt.
  Du kannst auch den Text der ganzen Seite kopieren, das Spiel sucht sich den Abschnitt mit den Fahrzeugen heraus. Funkrufnamen in der Zeile stören nicht, „2x RTW“ zählt als zwei, und Fahrzeuge außer Dienst bleiben draußen
- **Nur Text, kein Link:** Das Spiel ruft keine fremden Websites ab, die meisten erlauben das nicht. Öffne die Seite also selbst und kopiere den Text
- **Vergleichen:** Links siehst du jede Zeile deiner Liste, daneben das Fahrzeug, das das Spiel erkannt hat. Unsichere und unbekannte Zeilen sind markiert. Du kannst jedes Fahrzeug und jede Anzahl ändern,
  Zeilen weglassen und weitere ergänzen
- **Gebäude und Art der Wache:** Das Spiel erkennt, ob es eine Feuerwache, Rettungswache, Polizeiwache, ein THW-Ortsverband oder etwas anderes ist, und ob dort Freiwillige oder Hauptamtliche arbeiten. Auch das kannst du ändern
- **Fehlt ein Fahrzeug im Spiel?** Dann zeigt dir der Vergleich, welche Zeilen das Spiel nicht kennt, und fragt, ob du sie melden möchtest. Sagst du ja, öffnet sich von selbst ein Ticket mit den fehlenden Fahrzeugen und dem Namen
  der Wache. Einzelne Zeilen kannst du vorher abwählen. Die Antwort des Teams liest du unter „Hilfe“ → „Tickets“
- **Ausbauten kommen von selbst dazu:** Rechts steht, welche Erweiterungen und wie viele Stellplätze die Fahrzeuge brauchen. Weitere Ausbauten kannst du ergänzen. Was nicht geht, steht mit Begründung darunter
- **Kosten und Bauzeit vorher sehen:** Du siehst die Summe für Gebäude, Ausbauten und Fahrzeuge und wie lange alles mindestens dauert. Preise und Bauzeiten sind dieselben wie sonst auch
- **Bauplatz wählen und bestätigen:** Zum Schluss klickst du auf der Karte auf die richtige Stelle. Erst wenn du dort noch einmal bestätigst, wird gebaut

**Der Bauplan**

- **Baut von selbst weiter:** Sofort bezahlst du nur das Gebäude. Danach kauft und baut der Plan eins nach dem anderen, auch wenn du nicht spielst. Das erste Fahrzeug kommt zuerst, damit die Wache schnell ausrücken kann
- **Wartet, wenn Credits fehlen:** Dann steht dabei, wofür wie viel fehlt, und es geht weiter, sobald genug da ist
- **Credits behalten:** Lege fest, wie viele Credits immer übrig bleiben sollen, damit der Plan dir nicht alles ausgibt
- **Alles im Blick:** Im Fenster der Wache siehst du, was fertig ist, was noch fehlt und was der Rest kostet. Du kannst den Plan anhalten, einzelne Teile weglassen oder ihn abbrechen. Hängt noch etwas anderes daran, siehst du das vorher. Was gebaut ist, bleibt dir
- **Mehrere zugleich:** Bis zu zehn Baupläne können nebeneinander laufen. Im Baufenster stehen sie unter „Echte Wache übernehmen“
- **Fertig:** Ist alles da, bekommst du eine Nachricht ins Postfach
- **Personal wie immer:** Die Wache beginnt mit demselben Grundpersonal wie jede neue. Alle weiteren Leute gewinnst du ganz normal
- **Lehrgänge startest du selbst:** Für manche Fahrzeuge braucht dein Personal eine Ausbildung. Welche das sind, steht beim Vergleich

**Außerdem**

- **Klingelnder Notruf:** Ist gerade ein kleines Fenster offen, zum Beispiel eine Bestätigung, erscheint der Hinweis am Computer jetzt oben. Bisher lag er manchmal über den Knöpfen des Fensters

## 0.87.0

Dieses Update ist für das Team gemacht. Am Spiel selbst ändert sich nichts, du darfst aber mit schnelleren Antworten rechnen.

Stand 2026-12-27.

### Für Spieler

- **Schnellere Hilfe:** Das Team sieht deine früheren Tickets jetzt direkt neben deinem Konto und findet Anfragen, die am längsten warten, mit einem Klick. Du musst eine Vorgeschichte also seltener noch einmal erklären
- **Klarere Auskunft zu Credits:** Fragst du nach, wohin deine Credits verschwunden sind, kann das Team deine Einnahmen und Ausgaben der letzten 30 Tage nach Herkunft geordnet nachsehen

## 0.86.0

Mit der neuen Bildersuche schaust du nach, ob jemand das Logo oder Wappen, das du brauchst, schon hochgeladen hat. Gefundene Bilder übernimmst du mit einem Klick.
Dazu kannst du ein Video in Endlosschleife neben deinen Einsätzen laufen lassen.

Stand 2026-12-27.

### Für Spieler

**Bildersuche für Logos, Wappen und Fahrzeuge**

- **Erst suchen, dann hochladen:** Überall, wo du ein Bild auswählst, gibt es neben „Meine Bilder“ jetzt die „Bildersuche“. Das gilt für Fahrzeuge, Symbole der Wachen und Banner in den Grafikpacks
- **Auch für Verbünde:** Wer das Logo oder das Banner des Verbunds ändern darf, findet daneben den Knopf „Bildersuche“. Nach der Auswahl schneidest du das Bild wie gewohnt zu
- **So suchst du:** Gib zum Beispiel den Ort oder die Organisation ein. Durchsucht werden die Namen der Bilder, der Grafikpacks und der Spieler. Mehrere Wörter grenzen die Suche ein
- **Übernehmen:** Ein Klick genügt, und du hast eine eigene Kopie. Sie bleibt dir, auch wenn der andere Spieler sein Bild später löscht oder die Freigabe beendet. Sie zählt zu deinem Speicherplatz für Bilder
- **Was du findest:** Bilder aus Grafikpacks in der Galerie und Bilder, die jemand einzeln für alle freigegeben hat. Alles andere bleibt privat und taucht nicht auf
- **Eigene Bilder teilen:** In „Grafikpacks“ → „Meine Bilder“ gibt es den Knopf „Für alle freigeben“. Beim Hochladen kannst du auch gleich ein Häkchen dafür setzen.
  Dabei gibst du dem Bild den Namen, unter dem andere es finden, zum Beispiel „Wappen Musterstadt“. Das Team sieht sich
  das Bild an, danach finden es alle. Du bekommst die Antwort ins Postfach und kannst die Freigabe jederzeit beenden
- **Nur mit Rechten:** Gib nur Bilder frei, die du selbst gemacht hast oder weitergeben darfst

**Video-Fenster**

- **Einblenden:** Unter „Einstellungen“ → „Video“ legst du ein Video über das Spiel. Es läuft im Hochformat 4:5 und fängt am Ende von selbst wieder an. Welches Video läuft, legt das Team fest.
  Den Punkt siehst du, sobald eines hochgeladen ist
- **Verschieben:** Zieh das Fenster mit der Maus oder dem Finger dorthin, wo es dich nicht stört
- **Größe ändern:** Zieh an der Ecke unten rechts. Das Format bleibt dabei gleich
- **Ton:** Am Anfang ist das Video stumm. Den Ton schaltest du oben im Fenster ein und aus
- **Merkt sich alles:** Platz, Größe und Ton gelten auf diesem Gerät auch beim nächsten Mal. Mit dem Kreuz blendest du das Video aus

## 0.85.0

Beim Bau einer Feuerwache wählst du jetzt zwischen Freiwilliger, Berufs- und Werkfeuerwehr. Das THW bekommt den Schreitbagger als eigenes Fahrzeug und die Fachgruppen Sprengen und Infrastruktur.
Hauptamtliche bekommen regelmäßig Gehalt, und Sprechwünsche melden sich mit einem deutlichen Ton.

Stand 2026-12-27.

### Für Spieler

**Werkfeuerwehr beim Bauen wählen**

- **Neu im Baufenster:** Unter „Was für eine Wache ist es?“ stehen drei Arten zur Wahl. Die Freiwillige Feuerwehr kostet kein Gehalt, rückt aber später aus. Die Berufsfeuerwehr hat feste
  Besatzungen. Die Werkfeuerwehr ist neu dabei
- **Was die Werkfeuerwehr kann:** Sie kauft von Anfang an Sonderfahrzeuge wie den Gerätewagen Werkfeuerwehr, das ULF mit Löscharm, den Teleskopmast TM 50 und den Turbolöscher. Dazu bekommt sie Brände
  und Unfälle in Fabriken, Tanklagern und Chemieparks, zusätzlich zu den gewöhnlichen Einsätzen
- **Preis und Bauzeit:** Sie kostet 100.000 Credits mehr als eine gewöhnliche Wache, so viel wie bisher der Ausbau. Dafür dauert der Bau der ganzen Wache nur noch 3 Stunden statt 12 für den Ausbau allein
- **Kein Ausbau mehr:** In der Ausbau-Seite gibt es die Werkfeuerwehr nicht mehr. Eine Wache, die du ohne sie baust, lässt sich später nicht umwandeln
- **Deine alten Wachen verlieren nichts:** Hast du den Ausbau schon oder läuft er gerade, bleibt alles, wie es ist. Die Wache heißt jetzt Werkfeuerwehr
- **Haupt- oder nebenberuflich:** Auch bei einer Werkfeuerwehr kannst du später zwischen festen Besatzungen und Kräften, die erst zur Wache fahren, wechseln
- **Nur Einsätze im Betrieb:** Mit der „Werkfeuerwehr-Spezialisierung“ im Ausbau bekommt die Wache auf Wunsch nur noch Einsätze in Betrieben

**THW: Schreitbagger und neue Fachgruppen**

- **Der Schreitbagger ist ein eigenes Fahrzeug:** Er braucht kein Zugfahrzeug mehr und fährt selbst zum Einsatz, mit eigener Besatzung und eigenem Funkrufnamen. Hast du schon einen als Anhänger,
  steht er nach dem Update als Fahrzeug an derselben Wache. Du zahlst nichts nach
- **Fachgruppe Ölschaden:** Bisher gab es dort nur die Separationsanlage. Dazu kommen ein Mannschaftslastwagen, ein Lkw mit Ladekran und ein Anhänger mit Ölsperren. Auch das
  Mehrzweckarbeitsboot kannst du jetzt mit dieser Fachgruppe kaufen. Hast du die Fachgruppe schon, sind die neuen Fahrzeuge und ihre Stellplätze sofort frei
- **Neu, Fachgruppe Sprengen:** Mit dem Gerätewagen Sprengen legst du einsturzgefährdete Schornsteine und Giebel nieder, löst Eisstaus und beseitigst Felsen. Der MTW der Fachgruppe sperrt den Gefahrenbereich ab.
  Der Ausbau kostet 150.000 Credits
- **Neu, Fachgruppe Infrastruktur:** Sie repariert Wasserleitungen, überbrückt Stromverteiler, sichert Gasleitungen und schließt Notunterkünfte an. Dazu gehören ein Mannschaftslastwagen und ein MTW.
  Der Ausbau kostet 100.000 Credits
- **Voraussetzung und Bauzeit:** Beide Fachgruppen brauchen den ersten Technischen Zug mit Zugtrupp und Fachgruppe Notversorgung und sind nach 12 Stunden fertig
- **Drei neue Lehrgänge** an der Katastrophenschutzschule: Ölwehr, Sprengen und Versorgungstechnik. Ohne sie rücken Mannschaftslastwagen und Gerätewagen der Fachgruppen nicht aus
- **17 neue Einsätze:** vier für Ölschäden, sieben zum Sprengen und sechs für die Infrastruktur. Sie erscheinen, sobald du die passende Fachgruppe hast

**Gehalt für Hauptamtliche**

- **Wie viel:** Jede hauptamtliche Kraft kostet alle 4 Stunden 20 Credits. Eine Wache mit 20 Leuten kostet also 400 Credits je Abrechnung und 2.400 am Tag
- **Auch wenn du nicht spielst:** Bisher zahltest du 10 Credits je Person und Stunde, aber nur, solange du gespielt hast. Jetzt ist der Satz halb so hoch, dafür läuft das Gehalt auch, wenn du offline bist
- **Für wen:** Neu dabei sind alle Wachen mit hauptamtlichem Personal, zum Beispiel Rettungswache (auch die am Krankenhaus), Polizei, Bundeswehr, Zoll und FTZ. Bisher zahlten nur Berufsfeuerwehr und hauptamtliche Ortsverbände.
  Für Disponenten gilt derselbe Satz
- **Kostenlos bleiben:** Freiwillige Feuerwehren und alle anderen ehrenamtlichen Wachen, dazu Wasser-, Berg- und Seenotrettung. Feuerwache, Rettungswache, Ortsverbände, Heimatschutzstützpunkt und Notfallseelsorge kannst du in der Wache unter
  „Übersicht“ auf Ehrenamtliche umstellen, wenn alle Fahrzeuge zu Hause sind
- **Keine Schulden:** Reicht dein Guthaben nicht, sinkt es auf 0, aber nie darunter. Niemand kündigt. Solange du kein Fahrzeug hast, zahlst du nichts
- **Wo du es siehst:** Jede Wache zeigt unter „Übersicht“, was ihr Personal kostet. Die Abbuchungen stehen bei deinen Buchungen als „Gehälter Hauptamtliche“

**Nach jedem Update sind alle Einsätze erledigt**

- **Was passiert:** Sobald das Spiel nach einem Update wieder läuft, werden einmal alle offenen Einsätze beendet, auch geteilte und Großlagen
- **Vergütung für begonnene Einsätze:** Sind Fahrzeuge unterwegs oder waren sie schon vor Ort, bekommst du die volle Vergütung, als hättest du den Einsatz abgeschlossen. Bei geteilten
  Einsätzen bekommen alle ihren Anteil, auch wer erst auf der Anfahrt ist. Einsätze, zu denen niemand alarmiert war, verschwinden ohne Vergütung
- **Kontrollstellen:** Sie zählen wie beim Beenden von Hand, also für die Zeit, die du schon gestanden hast
- **Deine Fahrzeuge:** Sie rücken vom Einsatz ab und fahren zurück. Danach kommen neue Einsätze wie gewohnt
- **Schon bei diesem Update:** Es gilt zum ersten Mal mit dieser Version

**Ton bei Sprechwünschen**

- **Deutlich hörbar:** Will ein Fahrzeug mit dir sprechen, hörst du jetzt einen doppelten Tonruf wie am Funkgerät. Der alte Ton war so leise und kurz, dass er leicht unterging
- **Eigener Schalter:** Unter „Einstellungen“ schaltest du „Ton bei neuen Sprechwünschen“ getrennt vom Ton für neue Einsätze ein oder aus. Die Lautstärke regelst du dort mit „Tonruf bei Sprechwünschen“,
  einen eigenen Ton wählst du im Soundpack
- **Kein Durcheinander:** Melden sich bei einer Großlage viele Fahrzeuge zugleich, klingt der Ton nur einmal

**Discord**

- **Eigener Bereich für jeden Verbund:** Kategorie, Kanäle und Rolle entstehen jetzt sofort, wenn ein Verbund gegründet wird, solange auf dem Server Platz ist. Bisher musste erst jemand sein Konto verknüpfen. Verbünde, denen der Bereich noch
  fehlt, bekommen ihn nachträglich. Sehen kannst du ihn, sobald dein Discord-Konto verknüpft ist
- **„frag-die-ki“ bleibt übersichtlich:** Fragen stellst du dort nur noch über den Knopf „Frage stellen“, einfach hineinschreiben geht nicht mehr. Fragen und Antworten verschwinden nach einem Tag, die Nachricht mit
  dem Knopf bleibt immer oben stehen

**Einzelruf**

- **Aufgenommene Stimmen statt Computerstimme:** Antwortet dir die Besatzung im Einzelruf, hörst du jetzt eine Aufnahme. Bisher las oft die Stimme deines Browsers vor. Das gilt auch, wenn du
  gesprochene Sprechwünsche ausgeschaltet hast. Fahrzeuge, Orte und Rufnamen werden weiter nicht gesprochen, sie stehen im Text

## 0.84.0

Atemschutzfahrzeuge werden endlich gebraucht. Dazu kommen Klimakleber und Demonstrationen als neue Einsätze.

Stand 2026-12-27.

### Für Spieler

**Atemschutzfahrzeuge haben jetzt eine Aufgabe**

- **Welche Fahrzeuge:** Gerätewagen Atemschutz (GW-A), GW-A/L und GW-A/S sowie der Abrollbehälter Atemschutz und der Rollcontainer Atemschutz. Alle bringen Nachschub, also volle Flaschen und
  frische Geräte für die Trupps
- **Wo sie helfen:** Bei über sechzig Bränden und Gefahrguteinsätzen steht im Einsatzfenster unter der willkommenen Hilfe jetzt „Atemschutz-Nachschub“
- **Was sie bringen:** Steht der Nachschub vor Ort, muss kein Trupp auf volle Flaschen warten und die Arbeit geht 20 Prozent schneller. Außerdem zahlt der Einsatz 10 Prozent mehr.
  Ein zweites Atemschutzfahrzeug am selben Einsatz bringt nichts zusätzlich
- **Nachforderung:** Bei vielen dieser Einsätze kann die Einsatzstelle Atemschutz-Nachschub nachfordern, bei großen Bränden öfter als bei kleinen. Steht er schon dort, entfällt das. Sonst musst du ihn schicken und
  bekommst dafür zusätzliche Credits. Das passiert nur, wenn du selbst ein passendes Fahrzeug hast. Ohne GW-A ändert sich für dich nichts
- **14 neue Einsätze**, die ein Atemschutzfahrzeug von Anfang an brauchen: zum Beispiel brennende Kellerverschläge, ein Glutnest im Futtersilo, Kohlendioxid im Gärkeller, ein
  Schwelbrand im Kunststofflager oder eine Nachbarwehr, die abgelöst werden muss. Sie erscheinen, sobald du neben dem Atemschutzfahrzeug auch die übrigen
  nötigen Fahrzeuge und genug Atemschutzgeräteträger hast

**Klimakleber**

- **Worum es geht:** Festgeklebte Personen blockieren eine Straße. Die Landespolizei sperrt ab, löst die Hände und räumt, der Rettungsdienst versorgt gereizte Haut
- **Acht Einsätze:** Sitzstreik auf dem Zebrastreifen, blockierte Kreuzung, Autobahn, Rathaussitzung und Gemälde im Museum. Am Flughafen übernimmt die Bundespolizei, vor dem Terminal
  oder auf der Startbahn
- **Es kann sich zuspitzen:** Aus einem harmlosen Sitzstreik wird manchmal eine Blockade mit Kleber, und manchmal gehen wütende Autofahrer auf die Blockierer los. Wer schnell da ist, verhindert das

**Demonstrationen in jeder Größe**

- **Zwölf Einsätze**, vom Schweigemarsch mit zwei Streifenwagen über Fahrraddemo und Traktorkorso bis zur Großdemo mit Tausenden Menschen, Hubschrauber und mehreren Gruppen der
  Bereitschaftspolizei
- **Begleiten statt abarbeiten:** Angemeldete Demos sind Absicherungen. Sie dauern oft eine bis drei Stunden und zahlen dafür nach Zeit
- **Die Lage kann kippen:** Treffen Demo und Gegendemo aufeinander oder bleiben Kräfte aus, wird daraus eine Rangelei, ein Zusammenstoß oder schwere Ausschreitungen
  mit Verletzten und Festnahmen. Dann brauchst du mehr Kräfte und bekommst auch mehr Credits. Bei großen Demos wird manchmal Verstärkung
  nachgefordert
- **Auch für den Rettungsdienst:** Sanitätsdienst entlang der Strecke und Kreislaufzusammenbrüche in der Menge. Die Bundespolizei kümmert sich am Bahnhof um die Anreise

## 0.83.0

Das Team hat einen neu aufgebauten Verwaltungsbereich bekommen.

Stand 2026-12-27.

### Für Spieler

**Schnellere Hilfe vom Team**

- **Was sich ändert:** Am Spiel selbst ändert dieses Update nichts. Das Team sieht jetzt aber auf einen Blick, was gerade wartet: offene Tickets, Meldungen aus dem Chat
  und eingereichte Grafikpacks, Soundpacks oder eigene Einsätze. So bleibt weniger liegen
- **Mehr Überblick:** Neue Auswertungen zeigen dem Team, welche Einsätze oft scheitern oder zu lange dauern und wo neue Spieler hängen bleiben. Daraus entstehen die nächsten
  Verbesserungen
- **Spielzeit:** Damit das geht, merkt sich der Server ab jetzt, wie viele Minuten du an einem Tag verbunden warst. Das sieht nur das Team. Löschst du dein Konto, ist auch das weg

## 0.82.0

Du kannst Fahrzeuge als Reserve zurückhalten.

Stand 2026-12-27.

### Für Spieler

**Fahrzeuge als Reserve**

- **Wofür:** Manche Fahrzeuge willst du für den Ernstfall behalten, zum Beispiel das letzte Löschfahrzeug einer Wache oder den Kran. Als Reserve bleiben sie auf
  der Wache stehen, bis du sie selbst losschickst
- **So geht es:** Öffne das Fahrzeug, zum Beispiel über seine Wache und „Details“, und setze bei „Reserve“ den Haken „Als Reserve zurückhalten“. Nimm ihn weg, und
  das Fahrzeug fährt wieder wie gewohnt
- **Das lässt sie stehen:** Disponenten schicken die Reserve nicht los und zählen sie auch nicht mit, wenn auf einer Wache Fahrzeuge frei bleiben sollen. Vorlagen der
  Alarm- und Ausrückeordnung wählen sie nicht aus, ein fest gekoppeltes Fahrzeug fährt ohne sie los, und
  „Passende auswählen“ übergeht sie. Steht sie in einem Bereitstellungsraum, fährt sie beim Beginn der globalen Lage nicht von selbst mit
- **Das geht weiter:** Im Alarmierungsfenster stehen Reservefahrzeuge wie bisher in der Liste, mit dem Hinweis „Reserve“. Ein Klick darauf genügt, und sie rücken aus.
  Den Hinweis siehst du auch in der Fahrzeugliste jeder Wache
- **Unterwegs:** Setzt du den Haken während eines Einsatzes, macht das Fahrzeug den Einsatz noch fertig

## 0.81.0

Fahrzeuge fahren jetzt wie echte: Sie fahren an, werden vor Kurven und Kreuzungen langsamer und rollen am Ziel aus. Rote Ampeln halten dich weniger auf, und schwere Fahrzeuge kommen mit Blaulicht besser voran.

Stand 2026-12-27.

### Für Spieler

**Fahrzeuge fahren wie in echt**

- **Anfahren und Ausrollen:** Kein Einsatzfahrzeug springt mehr von null auf volles Tempo. Ein Streifenwagen ist nach wenigen Sekunden schnell, ein Löschfahrzeug braucht länger, ein Kran am längsten. Am Ziel und vor jeder roten Ampel
  bremsen sie ab, statt schlagartig zu stehen
- **Kurven:** Vor scharfen Kurven und beim Abbiegen gehen alle vom Gas, je schwerer, desto mehr. Weite Bögen auf Landstraße und Autobahn nehmen sie mit vollem Tempo
- **Kreuzungen mit Blaulicht:** In der Stadt bremsen Einsatzfahrzeuge vor Kreuzungen weiter ab, aber sanfter als bisher. Auf Landstraßen kaum, auf der Autobahn gar nicht
- **Hubschrauber** beschleunigen nach dem Start und werden vor der Landung langsamer
- **Der Tacho** zeigt genau das, was das Fahrzeug auf der Karte macht, auch beim Beschleunigen und Bremsen

**Trotzdem flott unterwegs**

- **Mit Blaulicht** fahren Einsatzfahrzeuge zwischen den Kreuzungen etwas schneller als bisher, in der Stadt meist um 65 km/h. Damit gleichen sie das Bremsen zum großen Teil aus. Über gut 75 km/h geht es dort auch nachts mit dem
  schnellsten Notarztwagen nicht. Das Höchsttempo je Fahrzeug bleibt, wie es ist. Ein umgerüstetes
  Tempo zählt obendrauf
- **Schwere Fahrzeuge** wie Kräne und Drehleitern sind mit Blaulicht nie mehr langsamer als der normale Verkehr
- **Ohne Blaulicht** fahren alle genau so schnell wie erlaubt, statt immer etwas darunter
- **Rote Ampeln** kommen seltener und dauern höchstens 30 statt 45 Sekunden, nachts sind es nur halb so viele. Insgesamt wartet kein Fahrzeug länger als etwa ein Fünftel seiner Fahrzeit
- **Schlechtes Wetter** bremst etwas weniger
- **Tempo-Booster** wirken wie gewohnt auf die ganze Fahrt

**Ehrlichere Fahrzeiten**

- Die geschätzte Fahrzeit beim Alarmieren rechnet Anfahren, Kurven und ohne Blaulicht auch rote Ampeln mit ein. Sie passt damit besser zur wirklichen Fahrt
- Die Abdeckungskarte beachtet jetzt das Höchsttempo deiner Fahrzeuge. An Autobahnen reicht das Gebiet von Wachen mit schweren Fahrzeugen deshalb nicht mehr zu weit

**Grafikpacks**

- Leuchten mit dem Anlass „beim Bremsen“ gehen jetzt auf jeder Fahrt an, auch ohne Blaulicht

**Gut zu wissen**

- Fahrzeuge, die beim Update schon unterwegs sind, fahren ihre Strecke noch wie bisher zu Ende

## 0.80.2

Echte Wachen auf der Karte, ein zweiter Monitor, der sich von selbst öffnet, und Bauplätze an der Küste.

Stand 2026-12-27.

### Für Spieler

**Echte Wachen auf der Karte finden**

- **Wo:** Klick auf „Ebenen“ und dort auf „Echte Wachen“. Du kannst Feuerwachen, Rettungswachen, Polizeiwachen, THW, Wasserrettung, Bergrettung und Krankenhäuser einzeln einblenden. Am Anfang ist alles aus, deine Auswahl merkt sich das Gerät
- **So sieht es aus:** Von Weitem sind es farbige Punkte. Zoomst du näher heran, werden daraus runde weiße Zeichen, und du siehst den Namen der Wache, wenn du mit der Maus darauf zeigst oder sie antippst
- **Beim Bauen:** Klickst du beim Bauen auf so ein Zeichen, liegt der Bauplatz genau dort. So stellst du deine Wachen dahin, wo sie auch in Wirklichkeit stehen
- **Gut zu wissen:** Die Orte stammen aus OpenStreetMap. Fehlt eine Wache, ist sie dort nicht eingetragen. Direkt nach dem Update liest der Server die Orte einmal neu ein, bis dahin sind nur Feuerwachen und Krankenhäuser da

**Zweiter Monitor**

- **Öffnet sich von selbst:** Wählst du unter „Einstellungen“ beim Punkt „Zweiter Monitor“ die Karte oder die Listen aus, geht das zweite Fenster jetzt gleich auf. Vorher ist nach der Auswahl nichts passiert
- **Immer zu finden:** „Zweites Fenster“ steht jetzt immer in der Leiste unter „Einstellungen“, auch bei kleineren oder vergrößerten Bildschirmen. In den Einstellungen siehst du außerdem, ob es gerade offen ist
- **Gleich am richtigen Platz:** Chrome und Edge fragen einmal, ob das Spiel deine Bildschirme kennen darf. Erlaubst du es, öffnet sich das Fenster direkt auf dem anderen Monitor. In anderen Browsern ziehst du es selbst hinüber
- **Wenn nichts aufgeht:** Dann blockiert dein Browser Pop-ups. Das Spiel sagt dir das jetzt, erlaube sie und drücke noch einmal auf „Zweites Fenster“

**Bauen an Küste und Grenze**

- **Was los war:** An manchen Stellen hieß es „Hier liegt kein Baugebiet“, obwohl dort eine Stadt liegt, zum Beispiel in Warnemünde, Norddeich, auf der Lindauer Insel und in Teilen von Wilhelmshaven. Das Spiel hat mit einer zu groben Landesgrenze gerechnet
- **Was jetzt anders ist:** An Nord- und Ostsee und am Bodensee kannst du jetzt bis an die Hafenkante und auf den Inseln bauen, solange eine Straße in der Nähe ist. Auch Einsätze, Streifenfahrten und Bereitstellungsräume sind dort möglich

## 0.80.1

Ein wichtiges Zwischenupdate: Große Lagen enden jetzt ohne Verbindungsabbrüche, und Fahrzeuge fahren nacheinander los.

Stand 2026-12-27.

### Für Spieler

**Große Lagen enden ohne Absturz**

- **Was los war:** Am Ende einer globalen Großschadenslage machten sich alle Fahrzeuge im selben Augenblick auf den Heimweg. Gleichzeitig bekam jedes Verbundmitglied die komplette Strecke jedes Fahrzeugs geschickt, bei langen
  Wegen quer durch Deutschland riesige Datenmengen. Das hat den Server überlastet, das Spiel hing oder war ganz weg
- **Was jetzt anders ist:** Strecken der anderen kommen verkleinert bei dir an. Auf der Karte folgen sie weiter der Straße, nur bei sehr langen Fahrten siehst du ganz nah herangezoomt kleine Abweichungen. Das hilft auch auf dem Handy und bei langsamer Verbindung

**Fahrzeuge fahren nacheinander los**

- **Abstand:** Schickst du mehrere Fahrzeuge zugleich los, rollt jede Sekunde eines an, statt alle im selben Moment. Das sieht auf der Karte aus wie ein echter Verband
- **Gilt überall:** beim Alarmieren (das Fahrzeug mit der kürzesten Anfahrt zuerst), auf dem Weg in den Bereitstellungsraum und zurück, wenn zum Beginn einer Lage alle aus dem Bereitstellungsraum anrücken, auf dem Heimweg nach dem Einsatz und nach einem Lehrgang
- **Große Lagen:** Bei 100 Fahrzeugen dauert es gut anderthalb Minuten, bis das letzte unterwegs ist. Wer noch wartet, steht so lange am Einsatzort und lässt sich von dort schon wieder alarmieren
- **Ausnahme:** Fahrzeuge, die gerade schon fahren und nur ein neues Ziel bekommen, halten dafür nicht an

## 0.80.0

Der Editor für Grafikpacks kann jetzt deutlich mehr: Abrollbehälter und Anhänger ziehst du an ihren Platz, Bilder bekommen andere Farben und Formen, und dein Entwurf fährt vor dem Speichern über die echte Karte.

Stand 2026-12-27.

### Für Spieler

**Abrollbehälter und Anhänger richtig hinsetzen**

- **Wo:** „Einstellungen“ → „Grafikpacks“ → dein Pack → „Anhänger und Abrollbehälter“. Unter der Probefahrt steht jetzt der Abschnitt „Größe und Sitz“
- **Ziehen:** Dort steht das Fahrzeug groß im Bild. Zieh den Behälter oder Anhänger mit der Maus oder dem Finger einfach an seinen Platz. Mit den Pfeiltasten geht es in kleinen Schritten
- **Einstellen:** Drei Regler mit Minus und Plus machen ihn größer oder kleiner, schieben ihn nach vorne oder hinten und nach oben oder unten. Bei Bildern von oben schiebst du ihn stattdessen nach links oder rechts
- **Mehr Spielraum:** Verschieben geht doppelt so weit wie bisher, die Größe reicht jetzt von 20 bis 400 Prozent, auch bei Fahrzeugen
- **Zurück auf Anfang:** Ein Knopf setzt Größe und Sitz auf die Ausgangswerte

**Auf der Karte ansehen**

- **Probefahrt auf echten Straßen:** Der Knopf „Auf der Karte ansehen“ lässt deinen Entwurf bei deiner ersten eigenen Wache losfahren, eine Runde hin und zurück, so schnell wie eine Einsatzfahrt. Hubschrauber fliegen
- **Vor dem Speichern:** Du siehst sofort, was du gerade änderst. Bei Anhängern und Behältern stehen die Regler für Größe und Sitz unter der Karte und wirken während der Fahrt
- **Einstellbar:** Blaulicht an oder aus, Tag oder Nacht, einfaches bis vierfaches Tempo, mitfahren oder die Karte frei bewegen. „Hier fahren“ sucht eine neue Strecke ab der Mitte der Karte
- **Vergleichen:** Ein Haken zeigt dasselbe Fahrzeug ohne dein Pack. Fahrzeuge probierst du allein, mit Anhänger oder mit Abrollbehälter aus
- Nur du siehst diese Fahrt. Sie ist kein Einsatz und kostet nichts

**Form und Farben**

- **Farben:** Helligkeit, Kontrast, Farbkraft und Farbton stellst du je Bild ein, ohne es neu hochzuladen. „Kräftig“, „Verblasst“ und „Schwarz-weiß“ sind fertige Einstellungen
- **Form:** Bilder lassen sich strecken und auf der Karte drehen. Zeigt ein Foto von oben in die falsche Richtung, helfen die Knöpfe „90° nach links“ und „90° nach rechts“
- **Übernehmen:** Größe und Farben eines anderen Bildes aus dem Pack übernimmst du mit einem Klick

**Leuchten für jede Gelegenheit**

- Jede Leuchte hat jetzt eine Auswahl „Leuchtet“: mit Blaulicht wie bisher, beim Bremsen auf Blaulichtfahrten, nachts von 19 bis 7 Uhr oder immer, sobald das Fahrzeug fährt. So baust du Bremslichter, Scheinwerfer und gelbe Warnleuchten

**Rückgängig**

- „Rückgängig“ und „Wiederholen“ oben im Editor nehmen bis zu 50 Änderungen an Bildern und Einstellungen zurück, solange der Editor offen ist. Haben Mitarbeiter inzwischen etwas geändert, beginnt die Liste beim Speichern von vorn

**Schreitbagger**

- Der Schreitbagger des THW gehört jetzt zur **Fachgruppe Schwere Bergung** statt zur Fachgruppe Räumen. Die Erweiterung heißt „Fachgruppe Schwere Bergung: Schreitbagger“ und setzt diese Fachgruppe voraus
- **Du verlierst nichts:** Hast du die Erweiterung schon oder baust sie gerade, bleibt sie, samt Schreitbagger und seinen Einsätzen. Die Fachgruppe Schwere Bergung musst du dafür nicht nachkaufen
- **Zugfahrzeug:** Auch der Mehrzweckgerätewagen Schwere Bergung zieht ihn jetzt. GKW, MLW 5 und Lkw-Kipper gehen weiterhin
- Beim Einsatz „Abgerutschtes Ufer sichern“ hilft statt des Kippers jetzt ein Mehrzweckgerätewagen mit, denn einen Kipper hat nur die Fachgruppe Räumen

**Verbandsevents**

- Bei Events in Gegenden ohne passende Orte, etwa ohne See oder Wald, fällt seltener eine Minute ohne neuen Einsatz aus

## 0.79.0

Neue Spieler können jetzt mit jeder der zwölf Organisationen anfangen, von der Feuerwehr bis zum Abschleppdienst.

Stand 2026-12-27.

### Für Spieler

**Zwölf Organisationen zum Anfangen**

- **Bisher** standen am Anfang nur Feuerwehr, Rettungsdienst, Landespolizei und THW zur Wahl. Alle anderen gab es erst mit mehreren fertigen Gebäuden
- **Jetzt** kannst du auch mit Bundespolizei, Wasserrettung, Bergrettung, Seenotrettung, Bundeswehr, Zoll, Räumdienst oder Abschleppdienst beginnen. Im Fenster „Womit möchtest du anfangen?“ hat jede eine eigene Karte
  mit einer kurzen Beschreibung und dem Preis für Wache und erstes Fahrzeug
- **Dein erstes Fahrzeug:** Bei der Wasserrettung ist es ein Gerätewagen mit Rettungsboot, bei der Bergrettung ein Bergrettungsfahrzeug, bei Bundespolizei und Zoll ein Streifenwagen und beim Räumdienst ein Einsatzwagen. Bei der
  Bundeswehr wählst du zwischen „Wolf“ und Lkw, beim Abschleppdienst zwischen Pannenhilfe und Abschleppwagen
- **Seenotrettung:** Zum Küstenrettungsfahrzeug kommt gleich ein Rettungsboot auf Anhänger dazu, denn ohne Boot gäbe es kaum Einsätze. Es ist im angezeigten Preis enthalten und wird von selbst angehängt
- **Bundeswehr:** Als allererstes Gebäude kostet die Kaserne 130.000 statt 150.000 Credits, damit dein Startgeld auch für ein Fahrzeug reicht
- **Der richtige Ort:** Wasserrettung braucht einen See, Fluss oder Kanal in der Nähe, Bergrettung Berge oder Felsen und Seenotrettung die Nord- oder Ostsee. Das steht auf der Karte im Startfenster und noch einmal, wenn du den Platz suchst
- **Die Übungsstadt** gibt es mit allen außer Berg- und Seenotrettung, denn sie liegt in Berlin
- **Nur beim ersten Gebäude:** Hast du schon eine Wache, gelten für weitere Organisationen die bisherigen Regeln, etwa „Ab 3 fertigen Gebäuden“
- **Der Rundgang** gibt nach dem ersten Einsatz jetzt auch bei Wasser-, Berg- und Seenotrettung passende Tipps, wie es weitergeht

## 0.78.0

Der GW-San baut jetzt mobile Behandlungsplätze auf, die an der Einsatzstelle wie ein Krankenhaus zählen. Zum Beginn einer globalen Lage rücken die Fahrzeuge aus dem Bereitstellungsraum von selbst aus, und schwere
Fahrzeuge schleichen nicht mehr über die Autobahn. Der Booster für die Fahrgeschwindigkeit hilft jetzt auch Fahrzeugen, die schon unterwegs sind.

Stand 2026-12-27.

### Für Spieler

**Booster „Fahrgeschwindigkeit“ wirkt sofort**

- **Bisher** machte er nur Fahrten schneller, die nach dem Einschalten begannen. Wer schon unterwegs war, fuhr im alten Tempo weiter
- **Jetzt** werden alle deine Fahrzeuge schneller, die gerade fahren: zum Einsatz, in die Klinik, zurück zur Wache, auf Streife oder zum Lehrgang. Mit einem doppelt so schnellen Booster halbiert sich der Rest des Weges, und die neue
  Ankunftszeit steht sofort im Einsatz und auf der Karte
- **Auch für den Verband:** Setzt jemand einen Verbandsbooster ein, gilt das für die fahrenden Fahrzeuge aller Mitglieder
- **Endet der Booster unterwegs,** behält das Fahrzeug sein Tempo bis zum Ziel. Zwei gleiche Booster rechnen sich nicht zusammen, es zählt der stärkere
- **Ausnahme:** Streifenwagen, die gerade einen Flüchtenden verfolgen, richten sich weiter nach dessen Tempo

**Fahrzeuge anderer Spieler bleiben auf der Straße**

- **Das Problem:** Bei globalen Einsätzen schnitten Fahrzeuge anderer Spieler auf langen Strecken die Kurven ab und schienen neben der Autobahn zu fliegen. Aufgefallen ist das vor allem beim THW, weil es von weit her anrückt
- **Die Ursache:** Die Karte bekam für jede fremde Fahrt gleich wenige Punkte, egal ob sie 5 oder 300 Kilometer lang war. Wirklich gefahren sind sie immer auf der Straße
- **Jetzt** bekommt sie deutlich mehr Punkte, und zwar dort, wo die Straße Kurven macht. Auch das Blaulicht dieser Fahrzeuge ist auf langen Strecken wieder zu sehen

**Neue Inhalte sind nach einem Update sicher da**

- In seltenen Fällen kannte der Server nach dem Start noch die alten Listen. Neue Fahrzeuge, Gebäude und Einsätze fehlten dann bis zum nächsten Neustart. Das kann nicht mehr passieren

**Mobiler Behandlungsplatz**

- **Was ist das?** Eine Zeltstation direkt an der Einsatzstelle. Dort werden mehrere Patienten gleichzeitig versorgt, und Rettungswagen übergeben ihre Patienten, ohne in eine Klinik zu fahren. Das hilft
  vor allem bei Großlagen, wenn kein Krankenhaus in der Nähe ist
- **Welche Fahrzeuge?** Der GW-San baut 6 Plätze auf, der „Gerätewagen Behandlungsstelle“ der Bundeswehr 10 und der „Gerätewagen Behandlungsplatz“ der Medizinischen Task Force 12. Wie viele es sind, steht auch im Kaufmenü
- **So geht es:** Steht das Fahrzeug an der Einsatzstelle, öffne den Einsatz und drücke bei ihm unter „Vor Ort“ auf „Behandlungsplatz aufbauen“. Nach 3 Minuten steht er. Das geht bei jeder Großlage und bei
  Einsätzen mit mindestens 5 Patienten
- **Patienten übergeben:** Meldet sich ein Rettungswagen mit einem Sprechwunsch, steht der Behandlungsplatz ganz oben in der Liste der Ziele. Drücke auf „Hier übergeben“, und der Wagen ist sofort wieder frei für den
  Nächsten. Das geht auch auf den Plätzen anderer Spieler. Ein übergebener Patient belegt seinen Platz 10 Minuten
- **Vergütung:** Für jeden Patienten gibt es 80 Prozent von dem, was die Fahrt in eine Klinik bringt. Dafür sparst du dir den Weg.
  Jeder Patient zählt dabei nur einmal. Muss er später doch noch in eine Klinik, gibt es für die Fahrt den Rest
- **Globale Einsätze:** Dort müssen Patienten nie in eine Klinik, alle werden vor Ort versorgt. Der Behandlungsplatz hilft hier, weil er 6 bis 12 von ihnen gleichzeitig aufnimmt
- **Von selbst:** Fahren deine Wagen mit Leichtverletzten ohne Sprechwunsch los, nehmen sie den Behandlungsplatz, wenn das nächste Krankenhaus weiter als 15 Minuten entfernt ist
- **Auf der Karte:** Neben dem Einsatz steht ein weißes Zelt. Es sehen alle in deinem Verband, bei globalen Einsätzen alle Spieler
- **Nach dem Einsatz:** Mit der Abfahrt des Fahrzeugs ist der Behandlungsplatz aufgelöst. Liegt dort noch jemand, endet die Behandlung, und du bekommst den Einsatz „Krankentransport vom Behandlungsplatz“. Dann bringen
  KTW oder RTW diese Patienten in eine Klinik. Baust du den Platz schon vorher ab, warten sie am selben Einsatz auf einen Wagen

**Globale Lagen: Der Bereitstellungsraum rückt von selbst aus**

- **Beginnt die Lage,** werden alle Fahrzeuge, die in ihrem Bereitstellungsraum stehen, automatisch dem Einsatz zugeteilt und fahren mit Blaulicht los. Du musst dafür nicht online sein
- **Noch auf dem Weg zum Raum?** Dann fährt das Fahrzeug direkt zum Einsatz weiter
- **Nach dem Einsatz** kehren sie wie bisher in den Raum zurück. Willst du ein Fahrzeug nicht mitschicken, hol es vor dem Beginn aus dem Raum zurück

**Realistischeres Tempo ohne Blaulicht**

- **Das Problem:** Abschlepper, Kräne und andere schwere Fahrzeuge fuhren auf der Autobahn manchmal nur 50 km/h. Das Spiel zog ihnen auf jeder Straße etwas ab, und Regen oder Schnee bremste sie danach noch einmal
- **Jetzt** fahren sie im Verkehr mit, bis ihr eigenes Höchsttempo erreicht ist: ein Tieflader oder Kran auf freier Autobahn also 80 km/h, ein Transporter bis 120. In der Stadt gilt für alle das Tempolimit
- **Wetter:** Es bremst nur noch, wenn die Straße dadurch langsamer wird als das Fahrzeug. Das gilt auch mit Blaulicht. Staus und rote Ampeln halten wie bisher auf

## 0.77.0

In Tickets hilft jetzt sofort eine KI, bis jemand vom Team übernimmt. Dazu gibt es über 200 neue Auszeichnungen, 50 statt 20 Ränge, eine eigene Dienststelle für die Notfallseelsorge, den
Schwerlast-Rettungswagen und 42 neue Einsätze. Beim THW gibt es nur noch Abrollbehälter, die auch echte Ortsverbände haben.

Stand 2026-12-27.

### Für Spieler

**Sofort Hilfe in Tickets**

- **Was ist das?** Schreibst du ein Ticket, antwortet nach wenigen Sekunden die „KI-Hilfe“. Sie kennt die Spielregeln, die aktuellen Einstellungen und die Neuerungen der letzten Updates. Das geht im Spiel
  unter „Hilfe“ → „Fragen an das Team“ und genauso auf Discord
- **Bis jemand vom Team da ist:** Sobald jemand vom Team dein Ticket übernimmt oder dir schreibt, ist die KI still. Möchtest du gleich mit einem Menschen sprechen, schreib das einfach, dann wartet sie
  mit dir auf das Team
- **Problem gelöst?** Schreib zum Beispiel „Danke, hat geklappt“, und die KI schließt das Ticket. Das geht nur bei Tickets, die du selbst eröffnet hast. Mit einer neuen Nachricht öffnest du es wieder
- **Gut zu wissen:** Die KI kann sich irren, und an deinem Konto kann sie nichts ändern. Um so etwas kümmert sich das Team. Schreib keine Passwörter in Tickets

**Über 200 neue Auszeichnungen**

- **Nach echten Vorbildern:** Es gibt jetzt zum Beispiel Ehrenzeichen für Dienstzeit bei jeder Organisation, Einsatzmedaillen für Hochwasser, Waldbrand, Sturm oder Schneelagen, Leistungsabzeichen und
  Verdienstkreuze. Alle Orden haben wir selbst gezeichnet, mit eigenen Bildern in der Mitte und zweifarbigen Bändern
- **Dienstzeit:** Zählt die Tage, an denen du mindestens einen eigenen Einsatz abgeschlossen hast, insgesamt und je Organisation
- **Besondere Lagen:** 20 Reihen zählen Einsätze mit einem bestimmten Thema, etwa Bahn, Gefahrgut, Tiere, Höhenrettung oder Stromausfall
- **Außerdem:** Nachteinsätze, Wochenenden, Feiertage, Absicherungen, Verfolgungsfahrten, behandelte Patienten, Festnahmen, Verbandsevents, erledigte Missionen, Personal mit Lehrgang, Freunde und mehr
- **Neue Seite:** Unter „Übersicht“ → „Auszeichnungen“ stehen alle Stufen einer Auszeichnung zusammen. Oben kommt, was du als Nächstes schaffst. Du kannst suchen und nach Dienstzeit, Einsätzen, Lagen
  und anderem filtern
- **Was du schon geschafft hast, zählt:** Beim ersten Spielen nach dem Update bekommst du alles auf einmal, samt Credits
- **Im Profil** steht von jeder Auszeichnung nur noch deine höchste Stufe

**50 statt 20 Ränge**

- **Mehr Stufen dazwischen:** Zwischen den bisherigen Rängen liegen neue wie „Schnupperkraft“, „Wachgänger“ oder „Lagedienstführer“. Du steigst also öfter auf und bekommst jedes Mal eine Prämie
- **Es geht weiter nach oben:** Über dem „Landeskoordinator“ kommen unter anderem „Hüter der 112“, „Diamantener Disponent“ und ganz oben „Stimme der 112“
- **Niemand verliert etwas:** Deine Punkte und die Schwellen der alten Ränge bleiben. Für neue Ränge, die du schon hinter dir hast, gibt es nachträglich keine Prämie
- **Auf Discord** haben die 20 bisherigen Ränge eine eigene Rolle. Dazwischen trägst du die des Rangs darunter

**Dienststelle der Notfallseelsorge**

- **Eigenes Gebäude:** Du findest sie im Baufenster beim Rettungsdienst, sie kostet 45.000 Credits und geht ab zwei Gebäuden. Das Personal hat den Lehrgang „Krisenintervention“ von Anfang an, auf Wunsch
  baust du sie mit Ehrenamtlichen
- **Fahrzeuge:** Der Einsatzwagen und der Betreuungsbus sind dort ohne Erweiterung kaufbar. Neu sind der Kommandowagen der Leitung, der Einsatzwagen Einsatznachsorge und der Wagen mit den
  Krisenbegleithunden. Dafür gibt es drei Erweiterungen, dazu ein größeres Einsatzgebiet in drei Stufen
- **22 neue Einsätze:** Du begleitest zum Beispiel Angehörige, Zeugen, Schulklassen oder Fahrgäste nach einem Unfall. Die Einsatznachsorge kümmert sich um Feuerwehr, Rettungsdienst und Polizei nach
  schweren Einsätzen
- **Schon eine Wache mit der Erweiterung?** „Notfallseelsorge und Krisenintervention“ an Feuerwache, Rettungswache und Ortsverband Rettungsdienst bleibt und zählt für die neuen Einsätze mit. Wachen ohne
  die Erweiterung bekommen die reinen Betreuungseinsätze nicht mehr

**Schwerlast-Rettungswagen**

- **Wofür?** Der S-RTW hat eine Trage für besonders schwere Patienten. Er kostet 38.000 Credits, braucht keinen Lehrgang und steht in Rettungswache oder Ortsverband Rettungsdienst,
  mit der Erweiterung für den Rettungsdienst auch in Feuerwache und Krankenhaus
- **12 neue Einsätze:** Bei ihnen darf nur er den Patienten befördern. Manchmal hilft die Feuerwehr beim Tragen oder hebt den Patienten mit der Drehleiter aus dem Fenster
- **Sonst** fährt er wie jeder andere Rettungswagen mit

**Abrollbehälter beim THW**

- **Wie in echt:** Wir haben nachgesehen, welche Abrollbehälter es bei echten THW-Ortsverbänden gibt. Nur die sind noch im Spiel, jeder fährt auf dem WLF und hat seinen Platz bei der passenden Fachgruppe
- **Das gibt es:** Mulde (Räumen), Beleuchtung (Notversorgung), Strom 250 kVA (Elektroversorgung), EGS (Gerüstsystem), Rüst- und Abstützmaterial (Schwere Bergung), Betreuung und Führungsstelle (Fachzug
  Führung) und Werkstatt (Materialwirtschaft)
- **Neu dazu:** Hochwasserschutz bei der Fachgruppe Wasserschaden für 28.000 Credits und Logistik beim Trupp Verbrauchsgüterversorgung für 16.000 Credits
- **Neue Fachgruppe Ölschaden:** Sie kostet 200.000 Credits und bringt den Abrollbehälter Separationsanlage für 65.000 Credits. Der trennt Öl und Wasser
- **Was wegfällt:** Die Behälter Bagger, Boot, Ortung, Pumpe, Küche, Kraftstoff und Brücke. Hattest du einen davon, bekommst du zurück, was du bezahlt hast, die Gutschrift steht in deinem Kontoauszug. Die
  Fahrzeuge und Anhänger dieser Fachgruppen können dasselbe und bleiben. Kraftstoff bringt jetzt der MLW 4 der Verbrauchsgüterversorgung
- **8 neue Einsätze:** Zum Beispiel eine Schutzwand vor der Altstadt, Feldbetten für eine Notunterkunft oder ein Ölfilm im Hafenbecken

**Globale Großschadenslagen**

- **Hinweis oben im Spiel:** Sobald das Team eine globale Lage plant, steht bis zu ihrem Beginn oben, wann es losgeht und wie lange es noch dauert. Um teilzunehmen, alarmierst du Fahrzeuge zum
  Bereitstellungsraum
- **Direkt hin:** Der Knopf „Bereitstellungsraum öffnen“ daneben bringt dich sofort zur Auswahl deiner Fahrzeuge. Nimmt der Raum noch keine auf, steht da, ab wann, und der Knopf zeigt dir den Ort auf
  der Karte. Mit dem Kreuz blendest du den Hinweis für diese Lage aus

**Discord**

- **Neuer Befehl `/auszeichnungen`:** Zeigt nur dir, was du zuletzt bekommen hast und welche Auszeichnungen fast geschafft sind
- **`/profil`** nennt jetzt auch deinen nächsten Rang und wie viele Punkte noch fehlen
- **Ticket fertig?** Verschwindet der Kanal eines erledigten Tickets, schreibt dir der Bot, dass der Verlauf im Spiel unter „Hilfe“ steht

## 0.76.0

Fahrzeuge fahren so schnell, wie die Anzeige sagt, und ohne Blaulicht halten sie an roten Ampeln. Im Feuerwehrtechnischen Zentrum rüstest du frei um, Soundpacks wirken sofort, und auf Discord sieht dein
Verbund alle offenen Einsätze in einer einzigen Übersicht.

Stand 2026-12-27.

### Für Spieler

**Tempo auf der Straße**

- **Was war falsch?** Es gab keine Höchstgeschwindigkeit. Sogar Lkw kamen auf der Autobahn auf fast 180 km/h, und die Anzeige sprang auf kurzen Stücken auf Werte, die das Fahrzeug auf der Karte gar
  nicht fuhr
- **Anzeige und Karte passen zusammen:** Die angezeigte Geschwindigkeit ist jetzt genau die Strecke, die das Fahrzeug auf der Karte zurücklegt
- **Höchsttempo mit Blaulicht:** Pkw und Motorräder bis etwa 150 km/h, RTW und Transporter bis 130, Löschfahrzeuge und Lkw bis 100, Drehleitern und Kräne bis 90. Viele Fahrzeuge haben einen eigenen Wert.
  Du findest ihn im Kaufmenü unter „Tempo“
- **Ohne Blaulicht:** Fahrzeuge halten sich an das Tempolimit der Straße und an das, was ihre Klasse fahren darf. An roten Ampeln warten sie, bis es grün wird. Das gilt auch für die Heimfahrt, die
  Anfahrt zum Bereitstellungsraum ohne Blaulicht und Verlegungen
- **Mit Blaulicht** bremsen sie vor Kreuzungen nur ab und fahren weiter
- **Booster:** Ein Tempo-Booster macht weiterhin alle Fahrten schneller

**Umrüsten im Feuerwehrtechnischen Zentrum**

- **Frei wählen statt Stufen:** Für Löschwassertank, Pumpe, Ladefläche und Tempo stellst du mit einem Regler genau ein, wie viel Prozent mehr es sein sollen. Mehrere Bereiche gehen in einem Auftrag
- **Jeder Fahrzeugtyp hat eigene Grenzen:** Was höchstens geht, steht neben dem Regler. Ein Tempo wie 400 km/h ist nicht möglich
- **Preis:** Jeder Bereich hat seine eigene Preisklasse, und jedes weitere Prozent kostet mehr als das davor. Du siehst den Preis, während du am Regler ziehst
- **Das Fahrzeug fährt hin:** Es fährt mit seiner Besatzung zur nächsten eigenen Fahrzeugwerkstatt mit freiem Platz, steht dort je nach Umfang zwischen 15 Minuten und 12 Stunden und fährt danach
  heim. So lange ist es im Status 6. Fahrzeuge ohne Besatzung und die der Ehrenamtlichen holt die Werkstatt selbst ab, die Leute bleiben auf der Wache
- **Abbrechen** geht jederzeit. Du bekommst alles zurück, und das Fahrzeug fährt heim
- **Was ist mit meinen alten Stufen?** Sie bleiben erhalten und sind jetzt in Prozent angegeben. Auch Umrüstungen, die gerade laufen, werden fertig
- **Wo?** Fahrzeug öffnen, Abschnitt „Umrüsten“

**Soundpacks**

- **Was war falsch?** Nach dem Erstellen oder Übernehmen musstest du dein Pack noch einmal extra auswählen. Das war leicht zu übersehen, und dann blieb alles beim Alten
- **Jetzt wirkt es sofort:** Übernimmst du ein Pack aus der Galerie, ist es gleich eingestellt. Dein erstes eigenes auch. Hast du schon ein Pack mit Tönen, aber keines ausgewählt, ist das neueste jetzt
  eingestellt
- **Ein Pack für alles:** Es gilt für dich im ganzen Spiel, nicht je Wache. Wechseln kannst du unter „Einstellungen“ → „Soundpacks“ mit „Verwenden“
- **Neu: „Horn für alle Fahrzeuge“:** Dieses Horn hörst du bei jedem Fahrzeug, für das du kein eigenes eingestellt hast, auch bei denen deines Verbunds
- **Gut zu wissen:** Hörner hörst du, wenn du auf der Karte nah an ein Fahrzeug mit Blaulicht heranzoomst

**Verbandseinsätze auf Discord**

- **Eine Übersicht statt vieler Nachrichten:** Im Kanal „verbundseinsätze“ eures Bereichs steht jetzt eine einzige Nachricht. Unter „Offen“ findest du Einsätze, um die sich noch niemand kümmert, unter
  „In Bearbeitung“ alle mit Fahrzeugen vor Ort oder auf Anfahrt
- **Was steht dabei?** Ort, wer den Einsatz freigegeben hat, seit wann er wartet, wie viele Fahrzeuge und Spieler dabei sind und wann er ungefähr fertig ist. Großschadenslagen stehen ganz oben
- **Fertige Einsätze verschwinden** von selbst. Die alten einzelnen Nachrichten räumt der Bot weg

**Landespolizei**

- Die Polizei heißt jetzt „Landespolizei“, damit sie sich klar von der Bundespolizei unterscheidet. Namen von Wachen und Fahrzeugen bleiben, wie sie sind

**Startseite**

- Unter der Anmeldung steht jetzt, worum es im Spiel geht. Unter `/neuigkeiten` kann jeder die letzten Updates nachlesen, auch ohne Konto

## 0.75.0

Deine Fahrzeuge melden sich so, wie es in ihrem Bundesland üblich ist. Das Ausbaumenü zeigt auf einen Blick, wie weit eine Wache ist, auf den Autobahnen staut es sich wie in echt, und Hubschrauber
fliegen mit drehendem Rotor.

Stand 2026-12-27.

### Für Spieler

**Funkrufnamen nach Bundesland**

- **Was ist neu?** Bisher bekam ein Fahrzeug in ganz Deutschland fast dieselbe Kennzahl. Jetzt hat jedes Bundesland seine eigenen Kennzahlen für Feuerwehr und Rettungsdienst. Ein HLF 20 in Bayern
  heißt also anders als eines in Hessen oder Niedersachsen
- **Länder ohne Kennzahlen:** In Nordrhein-Westfalen, Berlin und Hamburg steht statt einer Zahl der Fahrzeugtyp im Namen
- **Hubschrauber:** Dein RTH meldet sich als „Christoph“
- **Was passiert mit meinen Fahrzeugen?** Namen, die das Spiel vergeben hat, werden beim Update einmal erneuert. Namen, die du selbst geschrieben hast, bleiben
- **Später noch einmal umbenennen:** Unter „Einstellungen“ → „Spiel und Konto“ wählst du ein Bundesland oder „nach der Wache“ und drückst „Vorhandene Fahrzeuge umbenennen“. Mit „Auch meine eigenen
  Namen ersetzen“ bekommen wirklich alle Fahrzeuge einen neuen Namen

**Ausbaumenü**

- **Ein Block statt vieler Zeilen:** Erweiterungen, die es mehrmals gibt, stehen jetzt zusammen, zum Beispiel Lagerraum, Stellplätze für Anhänger und Stellplätze für Abrollbehälter
- **Wie oft noch?** Jede Stufe hat ein kleines Bild. Du siehst, was gebaut ist, was gerade gebaut wird und was noch kommt. Darunter steht zum Beispiel „2 von 5 gebaut, noch 3-mal erweiterbar“
- **Was bringt es mir?** Der Block zeigt, was du bisher hast und was du voll ausgebaut bekommst. Die nächste Stufe baust du direkt dort, die letzte kannst du auch dort zurückbauen
- **Ausbaustufe der Wache:** Statt eines Balkens siehst du jetzt Garagentore, für jede Stufe eins

**Staus**

- **Mehr Staus:** Auf der Karte gibt es jetzt so viele Staus wie auf den echten Autobahnen. Grundlage ist die Staubilanz des ADAC für 2025: Im Schnitt sind es in ganz Deutschland rund 55 zugleich
- **Berufsverkehr:** Morgens und vor allem nachmittags an Werktagen staut es sich am meisten, nachts kaum. Die Staus sind unterschiedlich lang, die Karte nennt dir die Länge
- **Nur wo es passt:** Staus entstehen nur noch auf Autobahnen und in Innenstädten, nicht mehr auf der Landstraße im Dorf. Sperrungen gibt es nur in Innenstädten
- **Fahrzeuge daneben:** Fährt dein Fahrzeug auf einer Straße neben der Autobahn, bremst es der Stau nicht

**Grafikpacks: Hubschrauber mit Animation**

- **Was ist neu?** Hubschrauber bewegen sich jetzt, wenn sie fliegen. Schon der mitgelieferte dreht auf der Karte seinen Rotor. Steht er, ist auch der Rotor still
- **Eigene Rotoren:** Öffne unter „Einstellungen“ → „Grafikpacks“ einen Hubschrauber in deinem Pack. Unter dem Blaulicht steht neu „Animation im Flug“. Mit „Hauptrotor dazu“ und „Heckrotor dazu“
  setzt du Rotoren auf dein Bild, ziehst sie an die richtige Stelle und stellst Größe, Farbe, Zahl der Blätter und Tempo ein. Du kannst auch ein eigenes Bild als Rotor nehmen
- **Bildfolge:** Du kannst mehrere Bilder hochladen, die sich im Flug abwechseln, und einstellen, wie lange jedes zu sehen ist
- **Probeflug:** Über dem Bild fliegt dein Hubschrauber eine Runde, genau so wie später auf der Karte. Eine fertige Animation übernimmst du mit einem Klick für den nächsten Hubschrauber
- **Dein bisheriges Pack** funktioniert weiter wie vorher. Am besten lädst du für die Animation ein Bild ohne Rotorblätter hoch
- **Lieber ruhig?** Schaltest du in den Einstellungen die Animationen aus, stehen auch die Rotoren still

## 0.74.0

Am Telefon wird jetzt gesprochen: Anrufer schildern dir ihren Notfall, und deine Besatzungen rufen dich hörbar an. Dazu gibt es mehr Grenzen auf der Karte und einen Rückblick auf die letzten
zehn Updates.

Stand 2026-12-27.

### Für Spieler

**Notrufe und Einzelrufe mit Stimme**

- **Was ist neu?** Bisher hast du Notrufe nur gelesen. Nimmst du jetzt ab, meldet sich deine Leitstelle, und der Anrufer erzählt dir selbst, was los ist. Auf jede deiner Fragen antwortet er mit
  seiner Stimme. Zum Lesen steht weiterhin alles da
- **Wer spricht?** Frauen, Männer und Kinder klingen verschieden, passend zu dem, was sie sagen. Ein Anrufer behält seine Stimme das ganze Gespräch. Dazu hörst du das Rauschen der Leitung und
  manchmal, was hinter ihm passiert, zum Beispiel Verkehr oder ein Feuer
- **Einzelrufe:** Fehlt einer Besatzung Verstärkung und sie ruft dich an, hörst du auch sie, mit Funkrauschen und den Geräuschen der Einsatzstelle
- **Noch einmal hören:** Neben jedem Satz steht ein Lautsprecher. Damit spielst du ihn ab, so oft du willst. Legst du auf oder schließt das Fenster, ist sofort Ruhe
- **Woher kommen die Stimmen?** Meist von deinem Gerät. Wie echt sie klingen, hängt deshalb von deinem Browser und deinem System ab. Hat dein Browser auch Onlinestimmen, kannst du sie in den
  Einstellungen dazuschalten. Sie klingen oft echter, dafür schickt der Browser den Text an seinen Hersteller
- **Zu laut oder lieber still?** „Stimmen an“ schaltest du direkt im Gespräch um. Unter „Einstellungen“ → „Spiel und Konto“ hat „Stimmen am Telefon“ einen eigenen Lautstärkeregler
- **Mehr Stimmen im Funk:** Auch Bundeswehr, Bundespolizei, Zoll, Kampfmittelräumdienst und Abschleppdienst sprechen ihre Lagemeldungen jetzt, mit 67 neuen Aufnahmen

**Karte**

- **„Ebenen“ immer zur Hand:** Der Knopf steht jetzt ganz oben in der Leiste am Rand und verschwindet nicht mehr. Am Handy findest du ihn auf der Karte und im „Menü“. Dort blendest du Wachen,
  Fahrzeuge, Staus, Grenzen und mehr ein oder aus
- **Kreisstädte:** Unter „Grenzen“ gibt es neu „Kreisstädte und Große Kreisstädte“, zum Beispiel Döbeln, und „Weitere Städte“ für alle übrigen. Die Karte zeigt ihre Umrisse mit Namen
- **Wann sehe ich sie?** Der Server liest die neuen Grenzen nach dem Update ein. Das kann etwas dauern. Danach lädst du die Seite einmal neu, und sie sind da
- **Handy:** Klingelnde Notrufe verdecken nicht mehr die Fragen im laufenden Gespräch und das Menü „Ebenen“

**Rückblick: die letzten zehn Updates**

Von 0.64.0 bis 0.73.0 ist sehr viel dazugekommen. Falls du etwas verpasst hast, hier das Wichtigste und wo du es findest.

*Neue Organisationen und Gebäude*

- **Bundeswehr, Bundespolizei, Zoll, Kampfmittelräumdienst und Abschleppdienst** haben eigene Wachen, Fahrzeuge und Schulen. Die Bundeswehr hilft in zivilen Einsätzen, sobald die Amtshilfe genehmigt
  ist. Bomben entschärfst du Schritt für Schritt
- **Feuerwehrtechnisches Zentrum:** Hier rüstest du Feuerwehrfahrzeuge um, mit mehr Löschwasser, stärkerer Pumpe, größerer Ladefläche oder mehr Tempo. Schlauch- und Atemschutzwerkstatt helfen allen
  deinen Feuerwehreinsätzen im Umkreis von 50 Kilometern
- **Kontrollstelle des BALM und Notfallmanagement der Bahn** sind eigene Gebäude mit eigenen Fahrzeugen. Du findest sie beim Bauen unter „Polizei“ und „Bundespolizei“
- **THW:** Das WLF THW trägt 14 verschiedene Abrollbehälter. Jede Fachgruppe schaltet ihren eigenen frei
- **Baufenster:** „Bauen“ öffnet ein großes Fenster mit allen Organisationen. Du suchst dort auch nach Fahrzeugen und Erweiterungen und siehst, was dir noch fehlt

*Einsätze*

- **Über 2.300 neue Einsätze**, viele davon für die neuen Organisationen. Was du schon schaffst und was dir fehlt, steht unter „Übersicht“ → „Mögliche Einsätze“
- **Verfolgungsjagden:** Das Fluchtauto fährt auf echten Straßen davon, deine Streifen hinterher
- **Absicherungen und Krankentransporte** kommen öfter. Lange Dienste binden deine Fahrzeuge ein bis drei Stunden und bringen dafür mehr Credits
- **Wetter, Staus und Sperrungen** wirken auf Fahrten und Einsätze. Manche Meldung stellt sich vor Ort als Fehlalarm heraus oder als viel schlimmer
- **Eigene Einsätze:** Unter „Übersicht“ → „Eigene Einsätze“ baust du selbst welche, probierst sie aus und reichst sie für die Galerie ein. Kommt einer fest ins Spiel, bekommst du 25.000 Credits
- **Selbst ansetzen:** Unter „Ansetzen“ planst du Streifen, Kontrollstellen und Übungen

*Leitstelle und Krankenhaus*

- **Disponenten** sammeln Erfahrung, arbeiten in Schichten, spezialisieren sich und halten sich an deine Regeln. Alles dazu steht unter „Übersicht“ → „Leitstellen“, mit sieben Erweiterungen und einer
  Statistik über 14 Tage
- **Klinikbetrieb:** Patienten werden untersucht, operiert, verlegt und entlassen. Dein Krankenhaus hat einen Ruf, neun neue Erweiterungen und eigene Einnahmen. Du findest es unter „Übersicht“ → „Kliniken“

*Fahrzeuge und Personal*

- **Abrollbehälter absetzen:** Dein WLF stellt den Behälter am Einsatzort ab und ist wieder frei. Später klickst du ihn an und lässt ihn abholen
- **Koppeln, bis zu 20 Fahrzeuge auf einmal kaufen und Wachen vorplanen** erleichtert den Aufbau. Erweiterungen kannst du wieder zurückbauen
- **Laufbahn:** Dein Personal wird befördert und geht irgendwann in den Ruhestand, ein Nachfolger steht bereit
- **Bank:** Unter „Übersicht“ → „Bank“ leihst du dir Credits und zahlst sie in täglichen Raten zurück

*Verbund und Freunde*

- **Kalender, Umfragen und Forum** stehen im Verbandsmenü. Auf dem **Fahrzeugmarkt** verkaufst oder verleihst du Fahrzeuge an Mitglieder
- **Freundesliste, Profile und Auszeichnungen** zeigen, was ihr schon geschafft habt
- **Frag die KI:** Im Discord-Kanal „frag-die-ki“ bekommst du Antworten zum Spiel. Weiß sie nicht weiter, öffnest du mit einem Klick ein Ticket

*Aussehen, Ton und Bedienung*

- **Lautstärke und Soundpacks:** Jede Art von Ton hat ihren eigenen Regler. Eigene Klingeltöne und Hörner lädst du unter „Einstellungen“ → „Soundpacks“ hoch
- **Grafikpacks:** Auch Anhänger und Abrollbehälter bekommen eigene Bilder, mit Probefahrt zum Ansehen
- **Zweiter Monitor, dunkle Karte, Notizen und Hinweise vom Browser** schaltest du in den Einstellungen ein oder benutzt sie direkt im Spiel
- **Schneller alarmieren:** Ein Knopf alarmiert und öffnet den nächsten Einsatz. Überzählige Fahrzeuge schickst du mit einem Klick heim

## 0.73.0

Das THW bekommt ein Wechselladerfahrzeug mit 14 Abrollbehältern, BALM und Notfallmanager der Bahn ziehen in eigene Gebäude, und beim Bauen findest du endlich alles wieder.

Stand 2026-12-27.

### Für Spieler

**Neues Baufenster**

- **Was ist neu?** Die lange schmale Liste unter „Bauen“ ist weg. Stattdessen öffnet sich ein großes Fenster: links die Organisationen, rechts die Gebäude mit Preis, Stellplätzen, Erweiterungen und den
  Fahrzeugen, die dort stehen können
- **Bundespolizei, Zoll und Abschleppdienst** standen bisher ganz unten in der Liste und waren kaum zu finden. Jetzt haben sie links ihren eigenen Knopf. Die Bundespolizei hat Revier,
  Bereitschaftspolizei, Fliegerstaffel, See und Akademie, der Abschleppdienst Betriebshof und Schule
- **Suchen:** Oben suchst du nach dem Gebäude, aber auch nach einem Fahrzeug oder einer Erweiterung. „Drehleiter“ zeigt dir zum Beispiel, welche Wache eine haben kann
- **Geht das schon?** Bei jedem Gebäude steht, was dir noch fehlt, etwa ein anderes Gebäude. Mit „Nur was ich jetzt bauen kann“ blendest du alles andere aus. Du siehst auch, wie viele du schon hast
- „Nur vorplanen“, deine vorgeplanten Bauplätze und der Bereitstellungsraum sind im selben Fenster
- Am Handy verdeckt ein klingelnder Notruf nicht mehr den Hinweis zum Platzieren

**THW: Wechselladerfahrzeug und Abrollbehälter**

- **WLF THW:** Das Wechselladerfahrzeug mit Ladekran (34.000 Credits) kaufst du im THW-Ortsverband. Es braucht keine Erweiterung, nur einen freien Stellplatz. Der Ladekran zählt auch ohne Behälter
- **Wie funktioniert es?** Kaufe unter „Ausrüstung“ einen Abrollbehälter und setze ihn auf das WLF. Am Einsatzort kannst du ihn absetzen, dann ist das WLF wieder frei und holt den nächsten. So ersetzt ein
  einziges Fahrzeug viele Anhänger
- **Welche Behälter gibt es?** Jede Fachgruppe schaltet ihren eigenen frei und bringt gleich einen Platz dafür mit. Hast du die Fachgruppe schon, kannst du den Behälter sofort kaufen:
  - Notversorgung: **AB Licht** mit Licht und Strom
  - Räumen: **AB Mulde** für Schutt und **AB Bagger** mit Kompaktbagger
  - Wassergefahren: **AB Boot**
  - Ortung: **AB Ortung**
  - Wasserschaden: **AB Pumpe** mit 20.000 Litern in der Minute
  - Schwere Bergung: **AB Bergung**
  - Elektroversorgung: **AB NEA 400**, zählt als große und als normale Netzersatzanlage
  - Führung: **AB Führung**
  - Logistik: **AB Küche THW**
  - Einsatz-Gerüstsystem: **AB EGS**
  - Materialwirtschaft: **AB Werkstatt**
  - Verbrauchsgüter: **AB Kraftstoff** für Aggregate und Einsatzfahrzeuge
  - Brückenbau: **AB Brücke**
- **Ausbildung:** Manche Behälter brauchen dieselben Lehrgänge wie die Anhänger der Fachgruppe, zum Beispiel Pumpe und Bagger
- **Anhänger EGS:** Den Anhänger mit dem Einsatz-Gerüstsystem kaufst du jetzt ohne Erweiterung. Auf der Wache muss dafür ein freies Zugfahrzeug stehen: ein GKW, ein MzGW oder ein MLW 5. Die Erweiterung schaltet jetzt den AB EGS frei

**BALM: Kontrollstelle**

- **Was ist das?** Das Bundesamt für Logistik und Mobilität prüft Lkw und Busse: Maut, Gewicht, Technik und Ruhezeiten. Es hat jetzt ein eigenes Gebäude (55.000 Credits, ab 2 Gebäuden) unter „Polizei“.
  Beim Bau sind sechs Leute dabei, die den Lehrgang schon haben
- **Neue Fahrzeuge:** Mautkontrollfahrzeug (Erweiterung „Mautkontrolle“) und Prüffahrzeug mit mobilem Bremsenprüfstand („Technische Unterwegskontrolle“). Das Kontrollfahrzeug gibt es sofort, die Waage mit
  „Mobile Lkw-Waage“
- **Mehr Reichweite:** In drei Stufen wächst das Einsatzgebiet, jede bringt zwei Einsätze mehr zugleich

**Notfallmanagement der Bahn**

- **Was ist das?** Ein eigenes Gebäude (50.000 Credits, ab 2 Gebäuden) unter „Bundespolizei“. Von hier fahren die Notfallmanager zu allem, was auf und neben den Gleisen passiert
- **Neue Fahrzeuge:** Zweiwegefahrzeug mit Eingleisgerät („Notfalltechnik zum Eingleisen“), Montagefahrzeug für Oberleitungen („Oberleitungstrupp“) und Kleinbus für Reisendenbetreuung
  („Reisendenbetreuung“)
- **Und meine bisherigen Wachen?** Bleiben, wie sie sind. Polizeireviere mit „Güterverkehrskontrolle“, Bundespolizeireviere mit „Bahnpolizei“ und Feuerwachen mit „Notfallmanager der Bahn“ behalten ihre
  Fahrzeuge und bekommen dieselben Einsätze wie die neuen Gebäude, soweit sie die Fahrzeuge dafür haben

**68 neue Einsätze**

- 26 für das BALM, zum Beispiel qualmende Bremsen am Auflieger, Klassenfahrt im klapprigen Reisebus und eine Großkontrolle an der Autobahn
- 24 für die Bahn, zum Beispiel eine entgleiste Lok auf der Weiche, ein gerissener Fahrdraht und gestrandete Reisende in der Nacht
- 18 für das THW, passend zu den neuen Behältern: Strom für ein ganzes Krankenhaus, eine überflutete Tiefgarage oder ein Campingplatz auf einer Insel

## 0.72.0

Aus der Leitstelle wird ein richtiger Arbeitsplatz: Deine Disponenten sammeln Erfahrung, arbeiten in Schichten und halten sich an deine Regeln.

Stand 2026-12-27.

### Für Spieler

**Leitstellen**

- **Was ist neu?** Bisher hast du Disponenten eingestellt und sie haben jeden Tag dasselbe gemacht. Jetzt werden sie mit der Zeit besser, du legst fest, was sie übernehmen dürfen, und baust die
  Leitstelle selbst aus
- **Wo sehe ich das?** Unter „Übersicht“ → „Leitstellen“ stehen alle deine Leitstellen mit den Leuten im Dienst, den Einsätzen von heute und den freien Fahrzeugen auf ihren Wachen. Klick eine an, um sie
  zu ändern. Dasselbe findest du im Gebäude auf der Seite „Disponenten“
- **Erfahrung:** Mit jedem übernommenen Einsatz lernen deine Disponenten dazu. Nach 15, 50, 120 und 250 Einsätzen steigen sie eine Stufe auf. Jede Stufe bringt einen Einsatz mehr am Tag und 2 % mehr von
  den Credits. Was sie bisher geschafft haben, zählt mit
- **Fachlehrgang:** Ab Stufe 2 kann sich jemand auf eine Organisation spezialisieren, zum Beispiel auf den Rettungsdienst. Das kostet 10.000 Credits und dauert 4 Stunden. Danach übernimmt diese Person solche
  Einsätze zuerst und du bekommst dafür 10 % mehr von den Credits. Du brauchst dafür die Erweiterung „Schulungsraum für Disponenten“
- **Schichtleitung:** Ab Stufe 3 kann in jeder Leitstelle eine Person die Schicht leiten. Dann schaffen dort alle einen Einsatz mehr am Tag
- **Schichten:** Teile deine Leute in Frühschicht (6 bis 14 Uhr), Spätschicht (14 bis 22 Uhr) und Nachtschicht (22 bis 6 Uhr) ein. So bleibt auch nachts jemand übrig, der noch Einsätze frei hat. Ohne
  Einteilung arbeiten sie wie bisher rund um die Uhr

**Regeln für deine Disponenten**

- **Wann arbeiten sie?** Du hast die Wahl: nur wenn du weg bist (wie bisher), zusätzlich immer für Sprechwünsche, oder immer. Bei „Immer mithelfen“ übernehmen sie auch Einsätze, um die du dich einige
  Minuten nicht kümmerst, während du spielst. Wie viele Minuten, stellst du ein
- **Welche Einsätze?** Wähle die Organisationen aus und lege fest, ab wie vielen Credits sich ein Einsatz lohnt. Du kannst auch verhindern, dass neue Einsätze entstehen, wenn du nicht da bist
- **Welche Fahrzeuge?** Auf Wunsch bleiben auf jeder Wache einige Fahrzeuge zurück, und du begrenzt, wie weit der Weg zum Einsatz sein darf. Braucht ein laufender Einsatz Verstärkung, schicken sie auch die
  zurückgehaltenen Fahrzeuge
- **Jede Leitstelle für sich:** Die Regeln gelten je Leitstelle. Eine kann zum Beispiel nur den Rettungsdienst machen, eine andere alles

**Ausbau**

Sieben Erweiterungen für das Leitstellengebäude und für Feuerwachen mit „Integrierter Leitstelle (ILS)“:

- **Zweiter Einsatzleitraum** (150.000 Credits, 4 Stunden) und **Dritter Einsatzleitraum** (250.000 Credits, 8 Stunden): je 5 weitere Arbeitsplätze
- **Moderner Einsatzleitrechner** (120.000 Credits, 3 Stunden): Die Pause zwischen zwei Einsätzen wird 30 % kürzer
- **Zusätzliche Notrufabfrageplätze** (100.000 Credits, 3 Stunden): 3 Einsätze mehr am Tag für jeden Disponenten
- **Schulungsraum für Disponenten** (100.000 Credits, 3 Stunden): Ausbildungen gehen 30 % schneller, und Fachlehrgänge werden möglich
- **Lagezentrum** (300.000 Credits, 12 Stunden, nach dem Einsatzleitrechner): 10 % mehr von den Credits für alles, was deine Disponenten erledigen
- **Digitalfunk und Alarmserver** (150.000 Credits, 5 Stunden): Hauptamtliche Wachen dieser Leitstelle rücken 10 % schneller aus, auch wenn du selbst alarmierst

**Statistik**

- Die neue Seite „Statistik“ zeigt für jede Leitstelle die letzten 14 Tage: wie viele Einsätze sie übernommen hat, was du daran verdient hast und welche Organisationen es waren. Darunter stehen die zuletzt
  disponierten Einsätze

## 0.71.0

Deine Krankenhäuser leben jetzt: Patienten kommen an, werden untersucht, operiert, verlegt und wieder entlassen.

Stand 2026-12-27.

### Für Spieler

**Klinikbetrieb**

- **Was ist neu?** Bisher lag ein Patient einfach eine Zeit lang im Bett. Jetzt geht jeder seinen eigenen Weg durch die Klinik, passend zur Diagnose: Notaufnahme, Röntgen, Operation, Intensivstation
  oder Normalstation. Das läuft von selbst, du musst nichts anklicken und kannst nichts falsch machen
- **Wo sehe ich das?** Öffne ein Krankenhaus und dort die Seite „Klinik“. Alle deine Häuser und die deines Verbunds stehen zusammen unter „Übersicht“ → „Kliniken“
- **Was zeigt die Seite?** Wie voll jeder Bereich ist, wer gerade wo behandelt wird, wer wartet und wer mit dem Rettungswagen unterwegs ist. Klickst du einen Patienten an, siehst du alle
  Stationen seiner Behandlung mit Uhrzeit. Darunter stehen die letzten 14 Tage mit Patienten, Einnahmen und Wartezeiten
- **Patienten, die von selbst kommen:** Neben deinen Einsätzen kommen auch Menschen mit Schnittwunde, Fieber oder Verstauchung zu Fuß in die Notaufnahme. Sie bringen kleine Einnahmen, die einmal
  in der Stunde auf dein Konto gehen, bei Kliniken des Verbunds in die Verbundskasse. Betten für deine Einsätze nehmen sie nicht weg
- **Ruf:** Jede Klinik hat einen Ruf von 0 bis 100. Kurze Wartezeiten und passende Fachabteilungen verbessern ihn. Je besser der Ruf, desto mehr Patienten kommen von selbst
- **Neun neue Erweiterungen:** Zentrale Notaufnahme, OP-Trakt, Radiologie, Zentrallabor, Herzkatheterlabor, Stroke Unit für Schlaganfälle, Kreißsaal, Ambulanzzentrum und Verlegungsdienst. Du baust
  sie auf der Seite „Ausbau“. Auf jeder Karte steht, was sie bringt, zum Beispiel zwei OP-Säle mehr. Das Bundeswehrkrankenhaus bekommt drei davon
- **Verlegungen:** Fehlt einem Patienten die richtige Fachabteilung, bringt ihn der Verlegungsdienst in ein anderes Haus von dir oder deinem Verbund, das sie hat. Den Krankenwagen siehst du auf der
  Karte fahren. Für jede Verlegung gibt es Credits
- **Wo klemmt es?** Stauen sich Patienten vor einem Bereich oder fehlt oft dieselbe Fachabteilung, sagt dir die Seite „Klinik“, welcher Ausbau hilft

**Außerdem**

- **Karte ohne Linien:** Bei manchen Zoomstufen im Browser oder unter Windows lag ein Gitter aus feinen Linien über der Karte. Das ist behoben
- **Alles winzig klein?** Mit Strg und dem Mausrad verstellt man leicht den Zoom des Browsers, und der merkt sich das. Ist die Seite sehr stark verkleinert, zeigt das Spiel jetzt oben einen lesbaren Hinweis:
  Mit Strg und 0 (am Mac Cmd und 0) ist alles wieder normal groß. Willst du es so klein, klickst du auf „So lassen“
- **NEA 200 behoben:** Der Anhänger mit dem 200-kVA-Aggregat zählt jetzt immer als Netzersatzanlage. Bisher zählte er gar nicht, wenn niemand mit dem passenden Lehrgang an Bord war. Verlangt ein Einsatz
  ausdrücklich 200 kVA, brauchst du den Lehrgang „Netzersatzanlage 200 kVA“ bei der Feuerwehr oder „Elektroversorgung“ beim THW weiterhin
- **Updates mit Ansage:** Legt das Team eine Uhrzeit für ein Update fest, siehst du sie vorher oben im Spiel und kannst dich darauf einstellen. Den Hinweis kannst du wegklicken

## 0.70.0

Stell jeden Ton so laut, wie du ihn magst, oder nimm gleich deine eigenen.

Stand 2026-12-27.

### Für Spieler

- **Lautstärke:** In den Einstellungen hat jede Art von Ton einen eigenen Regler, von Notrufen über Funkstimmen bis zu Martinshörnern, dazu einen für alles zusammen. „Anhören“ spielt ein Beispiel.
  Die Werte gelten für das Gerät, an dem du sitzt
- **Soundpacks:** Gib deinem Spiel eigene Klingeltöne, Hinweistöne und Hörner, auch für jede Organisation und jeden Fahrzeugtyp. Du findest sie unter „Einstellungen“ → „Soundpacks“
- **Eigene Töne:** Lade eine Aufnahme hoch und schneide sie zu, oder bau einen Ton aus einzelnen Frequenzen
- **Galerie:** Reiche dein Pack ein. Hat das Team es geprüft, können es alle übernehmen
- **Gemeinsam arbeiten:** Lade bis zu zehn Mitarbeiter zu deinem Soundpack ein, wie bei den Grafikpacks
- **Neue Momente mit Ton:** Beim Alarmieren und wenn ein Einsatz geschafft ist, erklingt ein Ton, wenn dein Soundpack einen dafür hat

## 0.69.0

Rüste deine Fahrzeuge um und sieh auf der Karte, wo ein Landkreis endet.

Stand 2026-12-27.

### Für Spieler

- **Feuerwehrtechnisches Zentrum:** Das neue Gebäude der Feuerwehr gibt es ab drei Gebäuden für 300.000 Credits. Dort stehen ELW 2, GW-Logistik und weitere Sonderfahrzeuge, nach dem Ausbau auch
  Schlauchwagen und GW-Atemschutz
- **Umrüsten:** Mit der Fahrzeugwerkstatt bekommt jedes deiner Feuerwehrfahrzeuge mehr Löschwasser, eine stärkere Pumpe, eine größere Ladefläche oder mehr Tempo, jeweils in drei Stufen.
  Du startest es im Fenster des Fahrzeugs. Solange bleibt es auf seiner Wache außer Dienst
- **Schlauch- und Atemschutzwerkstatt:** Deine Feuerwehreinsätze im Umkreis von 50 Kilometern gehen schneller und bringen mehr Credits
- **Acht neue Einsätze** für alle, die ein Feuerwehrtechnisches Zentrum haben
- **Grenzen auf der Karte:** Unter „Ebenen“ blendest du Bundesländer, Landkreise und kreisfreie Städte mit ihren Namen ein. Landkreise und Städte erscheinen kurz nach dem Update, sobald der Server sie
  eingelesen hat

## 0.68.0

Bau eigene Einsätze und entwickle das Spiel mit.

Stand 2026-12-27.

### Für Spieler

- **Eigene Einsätze:** Unter „Übersicht“ → „Eigene Einsätze“ baust du Einsätze Schritt für Schritt: Lage, Fahrzeuge und Personal, Verletzte und Festgenommene, Nachforderungen, Eskalationen und
  Notruf. Du bestimmst auch, welche Wachen und Erweiterungen man braucht, an welchen Orten der Einsatz entsteht und bei welchem Wetter
- **Vergütung:** Das Spiel rechnet sie aus Bedarf und Dauer aus, damit es für alle fair bleibt
- **Probelauf:** Probier deinen Einsatz an einer eigenen Wache aus, auf Wunsch als Notruf. Dafür gibt es keine Credits
- **Galerie:** Reiche deinen Einsatz ein. Gibt das Team ihn frei, kann ihn jeder übernehmen, und er entsteht dann ganz normal. Du siehst bei jedem Einsatz, was dir dafür noch fehlt
- **Ins Spiel für alle:** Erlaubst du es, kann das Team deinen Einsatz fest ins Spiel aufnehmen. Dafür bekommst du 25.000 Credits

## 0.67.0

Auf Discord beantwortet eine KI deine Fragen zum Spiel.

Stand 2026-12-27.

### Für Spieler

- **Frag die KI:** Im neuen Kanal „frag-die-ki“ schreibst du deine Frage einfach hinein, zum Beispiel „Löschen sich Einsätze von allein wieder?“ oder „Was kostet ein ELW 2?“. Die KI kennt das
  Handbuch, alle Preise und die aktuellen Einstellungen
- **Nur für dich:** Mit `/frage` erscheint die Antwort nur bei dir und nicht im Kanal
- **Wenn sie nicht weiterweiß:** Dann steht unter der Antwort ein Knopf für ein Ticket. Stimmt etwas nicht, sag es mit „Stimmt nicht“, das Team bessert nach

## 0.66.0

Anhänger und Abrollbehälter bekommen im Grafikpack eigene Bilder, mit Probefahrt zum Ansehen.

Stand 2026-12-27.

### Für Spieler

- **Grafikpacks:** Im neuen Bereich „Anhänger und Abrollbehälter“ lädst du für jeden eigene Bilder hoch, von oben und von der Seite, auch mit Leuchten
- **Probefahrt:** Direkt daneben fährt dein Entwurf hinter oder auf einem Fahrzeug deiner Wahl eine Runde. Bei Abrollbehältern siehst du auch das Aufladen. Größe, Abstand und Höhe stellst du ein, bis
  es passt
- **Überall zu sehen:** Die Bilder erscheinen auf der Karte, beim Kauf, in der Wache und bei abgesetzten Abrollbehältern

## 0.65.0

Verfolgungsjagden auf echten Straßen, dazu mehr Theaterwachen, Sanitätsdienste und Krankentransporte.

Stand 2026-12-27.

### Für Spieler

- **Verfolgungsjagd:** Bei elf neuen Einsätzen von Polizei, Bundespolizei und Zoll gibt der Fahrer Gas, sobald die erste Streife da ist. Auf der Karte siehst du das Fluchtauto und deine Streifen
  dahinter. Sind genug an ihm dran, ist er bald gestoppt. Verstärkung fährt ihm hinterher
- **Absicherungen:** Theaterwachen, Sanitätsdienste, Umzüge, Regatten und mehr kommen häufiger vor, auch beim THW. Dafür gibt es über 60 neue Einsätze
- **Lange Dienste:** Hast du genug Fahrzeuge, dauern Absicherungen auch mal ein bis drei Stunden. So lange sind die Fahrzeuge gebunden, dafür gibt es deutlich mehr Credits. Im Einsatzfenster steht,
  bis wann. Läuft der Dienst, zählt er nicht zu deinen offenen Einsätzen
- **Krankentransporte:** Sie kommen doppelt so oft, und es gibt sechs neue

## 0.64.0

Das bisher größte Update: Bundeswehr, Bundespolizei, Zoll, Kampfmittelräumdienst und Abschleppdienst rücken aus. Dazu kommen über 2.200 neue Einsätze, Wetter, Staus, eine Bank, ein Fahrzeugmarkt
und vieles, was ihr euch gewünscht habt.

Stand 2026-12-27.

### Für Spieler

**Neue Organisationen**

- **Bundeswehr:** Kaserne mit Pionieren, Sanitätern, Feldjägern, ABC-Abwehr und mehr, dazu Rettungsflieger, Heimatschutz, Krankenhaus und Ausbildungszentrum. In zivilen Einsätzen hilft sie erst,
  wenn die Amtshilfe genehmigt ist, das dauert ein paar Minuten. Mit Feldjägern fahren mehrere Fahrzeuge schneller in der Kolonne
- **Bundespolizei:** Reviere, Bereitschaft, Fliegerstaffel und Schiffe. Sie sperrt Bahnstrecken und sichert Bahnhöfe, Flughäfen und Grenzen
- **Zoll, Kampfmittelräumdienst und Abschleppdienst:** mit eigenen Wachen, Fahrzeugen und Schulen. Bomben entschärfst du Schritt für Schritt, vom Sperrkreis bis zur Rückkehr der Anwohner
- **Mehr für bestehende Wachen:** Wasserschutzpolizei, Kindernotarzt und Baby-NAW, Krisenintervention, Betreuungszug, Medizinische Task Force, Notfallmanager der Bahn, Güterverkehrskontrolle,
  Höhlenrettung, Löschroboter und einiges mehr. Insgesamt sind es fast 100 neue Fahrzeuge
- **Über 2.200 neue Einsätze** für alle Organisationen

**Im Einsatz**

- **Abrollbehälter absetzen:** Dein WLF stellt den Behälter am Einsatzort ab und holt den nächsten. Später klickst du den Behälter an und lässt ihn abholen
- **Wetter:** Es wechselt je Region, bremst bei Glätte und bringt passende Einsätze
- **Staus und Sperrungen:** Deine Fahrzeuge fahren echte Umleitungen. Mit Blaulicht kommst du viel besser durch
- **Nicht alles ist wie gemeldet:** Es gibt Fehlalarme, harmlosere und schlimmere Lagen. Bei manchen Einsätzen musst du erst suchen
- **Selbst ansetzen:** Unter „Ansetzen“ in der linken Leiste schickst du Streifen auf eine Strecke, die du selbst auf der Karte festlegst, richtest Kontrollstellen ein oder startest eine Übung
- **Festgenommene Verletzte:** Eine Streife fährt mit ins Krankenhaus

**Wachen und Fuhrpark**

- **Mögliche Einsätze:** Unter „Übersicht“ steht eine Liste aller Einsätze. Du siehst, welche du schon schaffst und welche Fahrzeuge, Lehrgänge oder Wachen dir für den Rest noch fehlen
- **Wachen vorplanen:** Merke dir beim Bauen einen Platz auf der Karte vor, ohne schon zu bezahlen. Er bleibt als Zeichen auf der Karte, und du baust dort, sobald du genug Credits hast
- **Zurückbauen:** Auf der Seite „Ausbau“ reißt du Erweiterungen wieder ab, die du nicht mehr brauchst. Einen Teil des Preises bekommst du zurück. Auch laufende Bauten kannst du abbrechen
- **Fahrzeuge koppeln:** Verbinde zwei Fahrzeuge, die immer zusammen ausrücken sollen, zum Beispiel RTW und NEF. Wählst du beim Alarmieren eins aus, kommt das andere von selbst mit
- **Mehrere auf einmal kaufen:** Im Kaufmenü stellst du eine Anzahl ein und kaufst bis zu 20 gleiche Fahrzeuge mit einem Klick, solange Stellplätze und Credits reichen
- **Laufbahn:** Dein Personal sammelt Einsätze, wird befördert und geht irgendwann in den Ruhestand. Ein fertig ausgebildeter Nachfolger steht dann schon bereit
- **Bank:** Unter „Übersicht“ → „Bank“ leihst du dir Geld für 7, 14 oder 30 Tage. Zurück zahlst du jeden Tag eine Rate, die von selbst abgebucht wird. Fahrzeuge und Gebäude nimmt dir die Bank nie weg

**Verbund und Freunde**

- **Kalender, Umfragen und Forum:** Im Verbandsmenü legt ihr Termine an und sagt zu oder ab, stimmt über Fragen ab und schreibt in eigenen Themen. Termine und Umfragen stehen auch im Discord-Bereich
  eures Verbunds
- **Fahrzeugmarkt:** Biete Mitgliedern deines Verbunds ein Fahrzeug zum Kauf an oder verleihe es für einige Tage. Danach kommt es von selbst zu dir zurück
- **Sprechwünsche:** Die Verbandsleitung kann für dich antworten, wenn du gerade nicht da bist. In den Einstellungen kannst du das abschalten
- **Auszeichnungen, Profile und Freundesliste:** Was du schon geschafft hast, zählt sofort mit

**Bedienung**

- **Zweiter Monitor:** Karte und Listen in zwei Fenstern, einstellbar in den Einstellungen
- **Schneller alarmieren:** Ein Knopf alarmiert und öffnet gleich den nächsten Einsatz. Sind mehr Fahrzeuge da als nötig, schickst du die überzähligen mit einem Klick heim. Beim Alarmieren wählst du,
  ob mit oder ohne Blaulicht gefahren wird
- **Notizen:** Schreib dir an Wachen, Fahrzeugen und Einsätzen etwas auf, das nur du siehst
- **Dunkle Karte:** In den Einstellungen wählst du eine dunkle Karte, die abends die Augen schont
- **Hinweise vom Browser:** Liegt das Spiel im Hintergrund, meldet sich der Browser bei neuen Einsätzen und Sprechwünschen. Du schaltest das in den Einstellungen ein
- **Spieler ausblenden:** Von wem du im Chat nichts lesen willst, den blendest du mit „Ignorieren“ aus

## 0.63.0

Einsätze entstehen jetzt dort, wo sie hingehören: der Schulbrand in einer Schule, der Waldbrand im Wald.

Stand 2026-12-27.

### Für Spieler

- **Echte Orte:** Über 340 Einsätze entstehen an passenden Orten von der echten Karte, zum Beispiel an Schulen, Tankstellen, Bahnhöfen, Autobahnen, Kirchen, Flugplätzen oder in Kleingärten
- **Mit Namen:** Bei Schulen, Bahnhöfen, Wäldern und anderen öffentlichen Orten steht der Name beim Einsatz
- **Nur was es bei dir gibt:** Liegt kein Flugplatz oder Windrad in deiner Nähe, bekommst du solche Einsätze nicht, sondern andere

## 0.62.0

Mehr Platz auf der Wache: Mit dem Gebäudekomplex kommen 15 Stellplätze auf einmal dazu. Und die Seite „Ausbau“ ist neu aufgebaut.

Stand 2026-12-27.

### Für Spieler

- **Gebäudekomplex:** Diese neue Erweiterung gibt es für alle Wachen außer den Hubschrauberstützpunkten. Sie bringt 15 Stellplätze, die du frei aufteilst: für Fahrzeuge, Anhänger und
  Abrollbehälter. Auf der Feuerwache kaufst du damit auch die Abrollbehälter
- **Seite „Ausbau“:** Jedes Gebäude zeigt jetzt getrennt, was gerade gebaut wird, was du bauen kannst, was noch gesperrt ist und was schon steht. Auf jeder Karte stehen Preis, Bauzeit und
  was die Erweiterung bringt, und du siehst sofort, wie viele Credits dir fehlen
- **Wechsellader:** Das WLF kaufst du jetzt ohne Abrollbehälter-Stellplatz, ein freier Stellplatz genügt
- **Verbandsränge auf Discord:** Dein Rang im Verbund steht jetzt als eigene Rolle auf dem Discord-Server, in einem Bereich nur für Verbünde. Wirst du befördert oder benennt dein Verbund
  einen Rang um, ändert sich die Rolle von selbst

## 0.61.1

Bereitstellungsräume gibt es jetzt für jede Großschadenslage, auch wenn sie schon läuft. Und du siehst, wer alles kommt.

Stand 2026-12-27.

### Für Spieler

- **Raum bei Großschadenslagen:** Im Einsatzfenster einer Großschadenslage wählst du einen vorhandenen Bereitstellungsraum aus oder richtest gleich in der Nähe einen neuen ein
- **Fahrzeuge der anderen Spieler:** Im gemeinsamen Bereitstellungsraum einer globalen Lage siehst du, welcher Spieler welche Fahrzeuge geschickt hat und ob sie noch unterwegs sind,
  bereitstehen oder schon im Einsatz sind
- **Mit oder ohne Blaulicht:** Beim Losschicken entscheidest du, ob deine Fahrzeuge mit Blaulicht und Horn zum Bereitstellungsraum fahren

## 0.61.0

Das THW bekommt Schreitbagger, Gerüst und zwei neue Logistik-Einheiten, die Feuerwehr den RW 3 und eigene Rettungsboote. Und jede Leitstelle kümmert sich jetzt um ihre eigenen Wachen.

Stand 2026-12-27.

### Für Spieler

- **Schreitbagger und Gerüst:** Vier neue Erweiterungen gibt es für den Ortsverband. Die Fachgruppe Räumen bekommt einen Schreitbagger, der auch am Steilhang und im Bach arbeitet, dazu kommt das
  Einsatz-Gerüstsystem auf Anhänger
- **Fachgruppe Logistik-Materialwirtschaft:** Lkw mit Ladekran, 12-Tonnen-Anhänger mit Werkstattcontainer, geländegängiger MTW und ein Werkzeuganhänger halten im Einsatz die Geräte am Laufen
- **Trupp Logistik-Verbrauchsgüterversorgung:** MLW IV, Tandemanhänger und ein geländegängiger Gabelstapler bringen Paletten und Kraftstoff ins Einsatzgebiet
- **Feuerwehr:** Neu sind der Rüstwagen 3 und der Anhänger Technische Hilfeleistung. Mit der Erweiterung „Wasserrettung“ kaufst du jetzt auch RTB 1 und RTB 2 für deine Feuerwache
- **MTW TZ:** Den Mannschaftstransportwagen des Technischen Zugs kaufst du nur noch mit der Erweiterung „Zugtrupp“. Hast du schon einen, behältst du ihn.
  Auch die drei Einsätze, die ihn brauchen, gibt es nur noch mit dieser Erweiterung
- **24 neue Einsätze** für alle neuen Fahrzeuge, vom verstopften Bach bis zur Jugendgruppe, die auf einer Insel festsitzt
- **Wachen und Leitstellen:** Jede Wache gehört zu einer Leitstelle, und deren Disponenten alarmieren nur noch die Fahrzeuge ihrer Wachen. Ohne dein Zutun ist die nächste Leitstelle zuständig, in der
  schon ausgebildete Disponenten arbeiten. Ändern kannst du das in der Übersicht der Wache oder in der Leitstelle für viele Wachen auf einmal
- **Booster für Bau und Personal:** Setzt du einen ein, wirkt er jetzt auch auf Bauarbeiten und Werbeaktionen, die schon laufen. Ein doppelter Booster halbiert die Restzeit, und bei der
  Werbung kommen für den Rest der Aktion doppelt so viele Leute. Jeder Bau und jede Aktion bekommt das einmal
- **Behoben:** Fahrzeuge, die nach einem abgesagten Lehrgang an der Schule stehen geblieben sind, fahren jetzt mit ihren Leuten von selbst nach Hause

## 0.60.0

Sammle deine Fahrzeuge dort, wo du sie brauchst: Mit Bereitstellungsräumen stehen sie überall in Deutschland für dich bereit.

Stand 2026-12-27.

### Für Spieler

- **Bereitstellungsräume:** Unter „Bauen“ richtest du kostenlos einen Bereitstellungsraum ein, an jeder Straße in Deutschland. Schicke deine Fahrzeuge dorthin, egal wie
  weit es ist. Dort stehen sie auf Status 2, rücken von da zu Einsätzen aus und kommen danach wieder dorthin zurück
- Du holst Fahrzeuge einzeln oder alle zusammen zurück zu ihren Wachen. Löst du den Raum auf, fahren sie von selbst heim. Bis zu drei Räume sind gleichzeitig möglich
- Deine Räume stehen auf der Karte und über deinen Wachen, mit der Zahl der Fahrzeuge, die dort bereitstehen
- **Gemeinsamer Bereitstellungsraum:** Plant das Team eine globale Großschadenslage, öffnet 12 Stunden vorher ein Bereitstellungsraum für alle. So sind auch Fahrzeuge
  von weit her rechtzeitig da. Endet die Lage, fahren alle nach Hause

## 0.59.0

Das Spiel feiert mit: An Feiertagen wechselt das Aussehen von selbst, und es gibt eigene Missionen, bei denen du Raketen und Weihnachtsmänner anklickst.

Stand 2026-12-26.

### Für Spieler

- **Feiertage:** Zu Silvester steigen vom 31. Dezember bis zum 2. Januar Raketen auf, Weihnachten läuft vom 23. bis zum 26. Dezember, und vom 1. November bis
  zum 1. Februar schneit es. Dazu kommen Nikolaus, der Tag des Notrufs, Valentinstag, Karneval, Ostern, der Maifeiertag, der Tag der Deutschen Einheit und
  Halloween, jedes Jahr wieder. Deko und Schneefall schaltest du wie bisher in den Einstellungen ab
- **Extra-Missionen:** An jedem Feiertag steht im Fenster „Missionen“ ein eigener Reiter. Beim Spielen tauchen dann Figuren auf, zu Silvester Raketen, zu
  Weihnachten Weihnachtsmänner. Klick sie an, bevor sie verschwinden, jeder Treffer zählt. Belohnt wirst du mit Credits und Boostern
- **Verbandsregeln gestalten:** Überschriften mit #, ## und ###, fett, kursiv, Listen, Zitate und mehr, genau wie auf Discord. Über dem Textfeld gibt es
  dafür Knöpfe und eine Vorschau
- **Aufgeräumtes Menü:** Links stehen weniger Punkte. „Belohnungen“, „Übersicht“ und „Einstellungen“ klappen auf, darin findest du zum Beispiel Boni, Booster,
  Statistik, Fenster und Grafikpacks

## 0.58.0

Startet mit eurem Verbund ein eigenes Event: Ihr sucht euch eine Region aus, und dort kommt bis zu zwei Stunden lang jede Minute ein neuer Einsatz.

Stand 2026-12-26.

### Für Spieler

- **Verbandsevents:** Im Verbandsmenü gibt es die neue Seite „Events“. Gib deinem Event einen Namen, bestimme Dauer und Umkreis und wähle die Region auf der
  Karte. Bezahlt wird aus der Verbundskasse
- Während des Events entsteht dort jede Minute ein Einsatz, der zu euren Fahrzeugen passt. Alle Einsätze sind für den ganzen Verbund freigegeben und bringen
  mehr Credits als sonst
- Die Region ist auf der Karte eingezeichnet, und die Einsatzliste zeigt oben, wie lange das Event noch läuft. Auf der Seite „Events“ siehst du, wie viele
  Einsätze ihr geschafft und wie viele Credits ihr verdient habt
- Starten darf, wer das neue Recht „Events“ hat. Alle Ränge, die bisher Großlagen starten durften, haben es schon
- Hat euer Verbund einen Bereich auf Discord, steht das Event auch dort bei den Einsätzen
- **THW ohne Grenzen:** Hast du ein THW, siehst du freigegebene THW-Einsätze deines Verbunds jetzt in ganz Deutschland, egal wie weit sie weg sind

## 0.57.0

Die AAO denkt jetzt mit und schlägt dir das Passende vor. Dazu verkaufst du Fahrzeuge, die du nicht mehr brauchst, und baust so viele Leitstellen, wie du willst.

Stand 2026-12-26.

### Für Spieler

- **Neue AAO:** Vorlagen, die zum Einsatz passen, stehen ganz oben. Dafür gibst du ihnen Stichworte oder Organisationen mit. „Alle“ und deine eigenen
  Gruppen erreichst du über die Reiter daneben
- **Ersatzfahrzeuge:** Nenne Alternativen, zum Beispiel „HLF oder LF“. Ein Eintrag kann auch fest zu einer Wache gehören
- **Nur auffüllen:** Solche Vorlagen ergänzen, was dem Einsatz noch fehlt, statt alles neu auszuwählen
- **Sofort alarmieren:** Auf Wunsch genügt ein Klick, dann rücken die Fahrzeuge direkt aus
- **Schneller zur eigenen Vorlage:** Speichere deine aktuelle Auswahl als Vorlage, kopiere eine vorhandene oder übernimm Vorschläge, die zu deinem Fuhrpark passen
- Jede Vorlage zeigt, ob alle Fahrzeuge frei sind oder wie viele fehlen. Mit der Taste 0 wählst du die passenden Fahrzeuge aus, „Alle abwählen“ leert die Auswahl
- **Fahrzeuge verkaufen:** In den Fahrzeugdetails verkaufst du ein Fahrzeug, das auf der Wache steht, und bekommst einen Teil des Kaufpreises zurück. Die
  Besatzung und die Ausrüstung bleiben auf der Wache. Auch Anhänger, Abrollbehälter und Rollcontainer lassen sich verkaufen
- **Beliebig viele Leitstellen:** Baue so viele, wie du willst, als eigenes Gebäude oder in deinen Berufsfeuerwehren. Mit jeder besetzten Leitstelle
  übernehmen deine Disponenten mehr Einsätze am Tag und in kürzeren Abständen
- **MTW OV ohne Ausbau:** Den Mannschaftstransportwagen des Ortsverbands kaufst du beim THW jetzt direkt. Hattest du den Ausbau schon, behältst du seine
  zwei Stellplätze, dort steht nun jedes Fahrzeug
- **Creator auf Discord:** Ein neuer Kanal zeigt alle Creator mit ihrem Code und wie viele Spieler darüber gekommen sind

## 0.56.0

Jeden Tag etwas zu tun: Im neuen Fenster „Missionen“ warten Ziele für den Tag, die Woche und den Monat. Und Lehrgänge besucht ihr jetzt gemeinsam im Verbund.

Stand 2026-12-26.

### Für Spieler

- **Missionen:** Du bekommst drei für den Tag, sieben für die Woche und zehn für den Monat, zum Beispiel „Schließe 3 Einsätze der Feuerwehr ab“ oder
  „Hilf bei einem Einsatz aus deinem Verbund“. Jeder Spieler hat seine eigene Auswahl, passend zu dem, was er schon gebaut hat
- **Belohnungen:** Für jede Mission gibt es Credits, für schwere auch Booster. Schaffst du alle eines Zeitraums, kommt ein Bonus dazu
- **Nichts verfällt:** Was du geschafft, aber nicht abgeholt hast, bekommst du am Ende automatisch
- Neue Missionen gibt es um Mitternacht, montags und am Monatsersten
- **Lehrgänge im Verbund:** Im Verbandsmenü gibt es die Seite „Lehrgänge“ mit allen offenen Lehrgängen der Mitglieder. Dort meldest du deine Leute direkt
  an. Beim Starten setzt du dafür den Haken „Für den Verbund öffnen“, auch später geht das noch, solange der Unterricht nicht begonnen hat
- **Mehr Lehrgänge in den Schulen:** Die Feuerwehrschule bildet jetzt auch für den Rettungsdienst und die Wasserrettung auf deinen Feuerwachen aus:
  Notfallsanitäter, Notarzt, Leitender Notarzt, Organisatorischer Leiter, Intensivtransport, Bootsführer, Rettungstauchen und Strömungsrettung.
  Die Rettungsdienstschule bietet zusätzlich Sanitätseinsatz, Bootsführer, Rettungstauchen und Strömungsrettung an

## 0.55.0

Weihnachten im Leitstand: Lichterkette, Tannengrün und Schneeflocken. Und an Grafikpacks kannst du jetzt mit anderen zusammen arbeiten.

Stand 2026-12-26.

### Für Spieler

- **Weihnachtsdeko:** Oben hängt eine Lichterkette im Tannengrün, und ab und zu fährt ein geschmücktes Löschfahrzeug vorbei
- **Schneeflocken** fallen über die ganze Seite. Deko und Schnee schaltest du in den Einstellungen einzeln aus
- **Mitarbeiter für Grafikpacks:** Füge bis zu zehn Spieler zu deinem Pack hinzu. Sie bearbeiten es mit, laden eigene Bilder dafür hoch und können es
  selbst verwenden. Einreichen und löschen kannst weiterhin nur du
- **Gleichzeitig arbeiten:** Speichern mehrere, werden die Änderungen zusammengeführt
- **Einsätze ausblenden:** Mit dem Auge an der Karte nimmst du Einsätze aus der Liste, die du nicht schaffst. Oben in der Liste holst du sie zurück. Sie
  zählen weiter zu deiner Höchstzahl
- **Liegen gebliebene Einsätze räumen sich selbst weg:** Kümmert sich zwölf Stunden niemand darum, verschwinden sie, für den Verbund freigegebene nach
  48 Stunden. Jede Alarmierung lässt die Zeit neu laufen
- **Freigabe zurücknehmen:** Stell einen freigegebenen Einsatz im Einsatzfenster wieder privat. Fahrzeuge anderer rücken dann ein

## 0.54.0

Der Ortsverband Rettungsdienst bekommt neue Fahrzeuge, Rettungsboote und eine eigene Wasserwacht.

Stand 2026-12-26.

### Für Spieler

- **Neue Fahrzeuge im Ortsverband Rettungsdienst:** Kommandowagen, Mehrzweckfahrzeug, Einsatzkrad und Gerätewagen Technik und Sicherheit. GW-San, RTW und
  KTW gibt es dort wie bisher
- **Rettungsboote:** RTB 1 und RTB 2 stehen auf Anhängern und fahren hinter GW-San, GW-TuS, MZF und anderen Fahrzeugen des Ortsverbands mit. Für das
  größere RTB 2 braucht die Besatzung einen Bootsführer
- **Wasserwacht:** Bau deinen Ortsverband am Wasser zur Wasserwacht aus. Dann kaufst du dort auch die Fahrzeuge der Wasserrettung und das
  Mehrzweckboot und bekommst ihre Einsätze
- **Neun neue Einsätze:** vom Krad im Stau über die Notunterkunft ohne Heizung bis zu gekenterten Drachenbooten

## 0.53.0

Dein Verbund zieht auf Discord ein, das Tagesquiz bekommt immer neue Fragen und das Kaufmenü eine Suche.

Stand 2026-12-26.

### Für Spieler

- **Euer Verbund auf Discord:** Jeder Verbund bekommt auf unserem Discord-Server einen eigenen Bereich und eine eigene Rolle. Sehen können ihn nur seine
  Mitglieder, die ihr Spielkonto verknüpft haben. Regeln und Mitteilungen erscheinen dort mit eurem Logo, dazu Mitglieder und Ränge, Kasse, Gebäude,
  Lehrgänge, freigegebene Einsätze und Großlagen. Es gibt auch einen Sprachkanal. Ist auf dem Server gerade kein Platz mehr, kommen zuerst die Verbünde
  mit den meisten verknüpften Mitgliedern
- **Verbandschat auf beiden Seiten:** Was ihr im Verbandschat schreibt, steht auch in eurem Bereich auf Discord, und umgekehrt. Löscht ihr eine Nachricht,
  verschwindet sie überall. Geflüstertes bleibt im Spiel
- **Bewerbungen auf Discord:** Wer im Verbund Bewerbungen bearbeiten darf, nimmt sie dort mit einem Knopf an oder lehnt sie ab
- **Tickets von Discord auch im Spiel:** Ist dein Konto verknüpft und du öffnest auf Discord ein Ticket, steht es auch im Spiel unter „Hilfe“. Antworten
  kannst du auf beiden Seiten, und mit „Erledigt“ schließt du es selbst
- **Suche im Kaufmenü:** Finde Fahrzeuge, Anhänger und Ausrüstung nach Name, Kategorie oder danach, als was sie zählen. „lf20“ findet auch „LF 20“
- **Tagesquiz:** Eine KI schreibt jeden Tag eine neue Frage, die es noch nicht gab

## 0.52.0

50 neue Großlagen und mehr Arbeit für jede Fachgruppe des THW.

Stand 2026-12-26.

### Für Spieler

- **50 neue Großlagen:** Vom Erdbeben über den Hochhausbrand und die festsitzende Seilbahn bis zum Bombenfund. Bei vielen arbeiten Feuerwehr, THW,
  Rettungsdienst und Polizei zusammen, mehr als die Hälfte braucht das THW. Im Verbandsmenü sucht ihr nach Lage, Fahrzeug oder Organisation
- **56 neue Einsätze für das THW:** Jede Fachgruppe bekommt eigene, von der Ortung unter Trümmern über den Brückenbau bis zur Drohne. Sie kommen,
  sobald die passende Fachgruppe gebaut ist und du die nötigen Fahrzeuge und Ausbildungen hast. Drei neue für die Bergung brauchen keine Erweiterung

## 0.51.0

Dein Verbund bekommt ein großes Fenster, ein eigenes Gesicht und eigene Ränge.

Stand 2026-12-26.

### Für Spieler

- **Neues Verbandsmenü:** Ein Klick auf „Verbund“ öffnet jetzt ein großes Fenster. Die Übersicht zeigt Banner und Logo, euren Platz unter allen
  Verbünden, Kasse, laufende gemeinsame Einsätze und Großlagen, wer gerade online ist, wer am meisten geholfen hat, Neuigkeiten und die gemeinsamen
  Einsätze der letzten 14 Tage
- **Eigenes Aussehen:** Logo, Banner, Farbe und Motto gestaltet ihr unter „Gestalten“. Dort legt ihr auch eine Begrüßung für neue Mitglieder fest und ob
  sich Spieler bewerben können. Nehmt nur Bilder, an denen ihr die Rechte habt, das Team sieht sie sich an
- **Eigene Ränge:** Die Leitung legt unter „Mitglieder und Ränge“ bis zu 20 Ränge an, mit eigenem Namen, eigener Farbe, Reihenfolge und Rechten. Eure bisherigen
  Ränge bleiben mit denselben Rechten bestehen, bis ihr sie ändert
- **Alarmierungsfenster schließen:** Unter „Alarmieren“ und in den Einstellungen legst du fest, ob sich das Fenster nach dem Alarmieren schließt. Ohne den
  Haken bleibt es offen wie bisher
- **Werbeaktion planen lassen:** Ehrenamtliche Wachen müssen ihre Öffentlichkeitsarbeit nicht mehr selbst beschreiben. Gegen Credits plant jemand eine
  Aktion für dich, vom Infostand bis zum Tag der offenen Tür. Du wählst nur Stärke und Laufzeit. Selbst geplante Aktionen bleiben kostenlos
- Klingelnde Notrufe verdecken im Alarmierungsfenster den Knopf „Alarmieren“ nicht mehr

## 0.50.2

Disponenten, die wirklich weiterarbeiten, und Fachkräfte, die auf dem richtigen Fahrzeug sitzen.

Stand 2026-12-26.

### Für Spieler

- **Disponenten kümmern sich um alles, was du begonnen hast:** Fehlt an einem deiner Einsätze noch etwas, alarmieren sie es nach, sobald genug Fahrzeuge frei
  sind. Ein so übernommener Einsatz zählt zu ihrem Tagespensum und bringt wie die übrigen weniger Credits. Bisher standen deine Fahrzeuge dort, bis du zurückkamst
- **Sprechwünsche beantworten sie jetzt immer,** auch an deinen eigenen Einsätzen und wenn ihr Tagespensum erreicht ist. Das kostet keine Credits
- **Viele unlösbare Einsätze halten sie nicht mehr auf.** Bisher hörten sie auf, sobald sich einige angesammelt hatten
- **NEF ohne eigenen Notarzt:** Disponenten alarmieren sie jetzt auch, der Notarzt wird wie gewohnt am Krankenhaus abgeholt und bezahlt
- **Fachkräfte zuerst auf Spezialfahrzeuge:** Zugführer und andere Ausgebildete besetzen zuerst die Fahrzeuge, die ohne sie nicht ausrücken dürfen, etwa ELW
  oder MTW TZ. Sitzt der einzige Zugführer auf einem HLF, wechselt er auf den ELW, und jemand anderes rückt nach. Ehrenamtliche mit einer solchen
  Ausbildung kommen bei jedem Alarm, für den sie gebraucht werden, und bleiben sonst für ihr Fahrzeug zurück, solange die Mindestbesatzung reicht. Soll ein
  Spezialfahrzeug unbesetzt bleiben, stell es außer Dienst
- **Anh MZB hinter fast jedem Feuerwehrfahrzeug:** HLF, LF, TLF, RW, GW-L, MTF und viele mehr ziehen das Mehrzweckboot. Steht dein Anhänger noch ohne
  Zugfahrzeug auf der Wache, hängt er nach dem Update an einem passenden. An Bord muss ein Bootsführer sein
- **Grafikpacks kommen jetzt bei allen Wachen an.** Bei vielen Wachen und Bildern hat der Server einen Teil der Bilder abgelehnt, sie fehlten dann, bis du
  die Seite neu geladen hast. Kommt ein Bild bei schlechtem Netz nicht an, lädt das Spiel es von selbst nach
- „Überall das Pack des Kontos verwenden“ stellt auch mehr als 40 Wachen auf einmal um. In der Wachenliste steht dein eigenes Zeichen der Wache
- **Sechs neue Einsätze für das Mehrzweckboot,** vom gekenterten Ruderboot bis zum brennenden Hausboot. Ein GW-Taucher ist dafür nicht nötig

## 0.50.1

Zu zweit im Ticket, und vor Updates gibt es einen kurzen Hinweis.

Stand 2026-12-26.

### Für Spieler

- **Andere Spieler im Ticket:** Unter „Hilfe“ → „Fragen an das Team“ fügst du deinem Ticket weitere Spieler hinzu. Sie lesen den ganzen Verlauf und können
  antworten. Du kannst sie wieder entfernen, und jeder kann das Ticket selbst verlassen. Wer mit Discord verknüpft ist, kommt auch dort in den Kanal
- **Hinweis vor Updates:** Kurz vor einem Update erscheint ein kleiner Hinweis, den du wegklicken kannst. Bricht die Verbindung dabei ab, steht dort, dass
  gerade ein Update läuft, und danach geht es von selbst weiter. Das gilt ab dem nächsten Update

## 0.50.0

Neue Leute kommen schneller, und es gibt einen Booster dafür.

Stand 2026-12-26.

### Für Spieler

- **Personalgewinnung dauert nur noch halb so lang:** Werbung und Öffentlichkeitsarbeit laufen 12, 24 oder 36 Stunden statt 1, 2 oder 3 Tage. Preis und Zahl
  der Leute bleiben gleich. Schon laufende Aktionen enden wie angekündigt
- **Neuer Booster „Personalgewinnung“:** Startest du eine Aktion, während er läuft, ist sie schneller fertig und bringt mehr Leute. Ein doppelter Booster
  halbiert die Zeit und verdoppelt die Leute. Du bekommst ihn wie die anderen als zufälligen Booster am siebten Tag der täglichen Belohnung

## 0.49.0

Ein eigener Status für die Accounts, mit denen Videos und Bilder vom Spiel entstehen.

Stand 2026-12-26.

### Für Spieler

- **Social-Media-Accounts:** Das Team kann Accounts für Videos und Bilder kennzeichnen. Sie haben unbegrenzt Geld, gehören keinem Verbund an und zählen in
  keiner Rangliste und keiner Statistik. In der Kopfleiste steht dann „Social-Media-Account“
- **Deine Wachen im Video:** Ein Social-Media-Account kann eine Zeit lang mit einer Kopie deiner Wachen spielen. Du bekommst dann eine Nachricht ins Postfach.
  An deinem Account ändert sich nichts, und die Kopie wird danach gelöscht

## 0.48.1

Stand 2026-12-26.

### Für Spieler

- **Lange Fahrzeiten sind wieder lesbar:** Im Alarmierungsfenster lief die Zeit ab einer Stunde rechts aus der Zeile und war abgeschnitten. Jetzt steht dort
  zum Beispiel „1 Std. 35 Min.“

## 0.48.0

Schulen für alle Spieler, und in der Einsatzliste steht nur noch, was du erreichen kannst.

Stand 2026-12-26.

### Für Spieler

- **Schulen für alle:** Das Team kann Schulen bauen, an denen jeder lernen darf, auch ohne eigene Schule. Du findest sie im Menü unter „Schulen“ und auf der
  Karte. Ihre Lehrgänge beginnen von selbst zur angegebenen Uhrzeit
- Du wählst Leute und Fahrzeug aus und zahlst je Person den angezeigten Preis. Bis zum Beginn meldest du sie kostenlos wieder ab. Dauert der Weg zu lange für
  den nächsten Termin, kommen sie in den nächsten passenden
- **Verbundseinsätze in deiner Nähe:** Freigegebene Einsätze anderer siehst du nur noch, wenn sie höchstens 250 km von einer deiner Wachen entfernt sind.
  Großlagen und Einsätze, bei denen du schon mithilfst, siehst du weiterhin alle
- **Discord:** Ist dein Konto noch nicht verknüpft, erinnert dich das Spiel höchstens alle 7 Tage daran. Für das Verknüpfen gibt es einmalig Credits
- **Änderungen im Überblick:** Kommen mehrere Versionen auf einmal, zeigt die Meldung im Discord auch, was die übersprungenen gebracht haben
- Das kleine Fahrzeug in der Einsatzliste ist neu gezeichnet und wirkt nicht mehr abgeschnitten

## 0.47.0

Mehr Statistik für deine Leitstelle, du siehst, wer gerade online ist, und das THW fährt weiter hinaus.

Stand 2026-12-26.

### Für Spieler

- **Größeres Einsatzgebiet für das THW:** Deinen Ortsverband baust du unter „Ausbau“ in fünf Stufen aus, von 3 auf bis zu 60 km. Jede Stufe bringt außerdem
  2 Einsätze mehr zugleich
- **Gebäude umbenennen:** Den Namen deiner Wachen, Schulen und Krankenhäuser änderst du jederzeit im Gebäude unter „Übersicht“. Für Gebäude des Verbunds geht
  das mit dem passenden Recht genauso
- **Verbundseinsätze auf einen Blick:** In der Einsatzliste tragen freigegebene Einsätze anderer ein helles Schild mit dem Namen, dazu einen hellen Rand. Deine
  eigenen Einsätze zeigen „Von dir freigegeben“, sobald der Verbund mithelfen kann. Auch Großlagen erkennst du so sofort
- **Online:** Der neue Knopf im Menü zeigt, wer gerade spielt, mit Rang und Verbund. Leute aus deinem Verbund stehen oben. Dazu siehst du, wie viele in den
  letzten 24 Stunden zugleich im Spiel waren
- Möchtest du nicht namentlich in der Liste stehen, schalte es unter „Einstellungen“ ab
- **Statistik mit Reitern:** Die Übersicht vergleicht Einsätze und Verdienst mit dem Zeitraum davor und zeigt sie Tag für Tag
- Du siehst, womit du Credits verdienst und wofür du sie ausgibst
- Unter „Einsätze“ steht, zu welcher Uhrzeit deine Einsätze eingehen, welche am häufigsten waren und welche Fahrzeuge am meisten fahren
- **Deine Bilanz seit der Registrierung:** alle Einsätze, dein bester Tag und deine längste Serie

## 0.46.0

Zugführer auf jedem Einsatzleitwagen, Schulen warten bis zu einem Tag, Meilensteine belohnen alle, und beim MTF Drohne hast du die Wahl.

Stand 2026-12-26.

### Für Spieler

- **Zugführer:** Auf jedem Einsatzleitwagen der Feuerwehr sitzt jetzt mindestens ein Zugführer. Deine vorhandenen Einsatzleitwagen haben schon einen, für
  neue bildest du ihn an der Feuerwehrschule aus
- Führt er ab drei Fahrzeugen vor Ort den Einsatz, gibt es 10 % mehr Credits. Das klappt auch vom KdoW oder MZF aus. Im Einsatzfenster siehst du, ob das gerade so ist
- **Schulen warten bis zu 1 Tag:** Beim Anmelden eines Lehrgangs wählst du bis zu 24 Stunden Wartezeit. Sind alle da, beginnst du mit „Jetzt beginnen“ früher
- **Meilensteine:** Sind zum ersten Mal 10, 15, 20 oder mehr Spieler gleichzeitig online oder haben sich 25, 50, 75 und mehr registriert, bekommt jeder
  Spieler eine Belohnung. Sie wird mit jeder Stufe größer und liegt sieben Tage unter „Boni“. Der Bot bedankt sich in den Ankündigungen auf Discord
- **MTF Drohne mit oder ohne Drohne:** Beim Alarmieren oder in den Fahrzeugdetails wählst du, was mitkommt. Mit Drohne fahren bis zu 2 Leute, ohne sie bis
  zu 11 wie im normalen MTF. Umstellen geht auf der Wache
- Jedes HLF zählt als Löschfahrzeug und als Rüstfahrzeug

## 0.45.0

Creator-Codes: Neue Spieler bekommen etwas zum Start, Creator für jede Stufe eine größere Belohnung.

Stand 2026-12-26.

### Für Spieler

- **Creator-Code bei der Registrierung:** Gib den Code eines Creators ein oder öffne seinen Link, dann ist er schon ausgefüllt. Du siehst vorher, von wem er
  ist und was du bekommst. Nach der Registrierung geht es nicht mehr
- **Schon dabei?** Hast du dich vor diesem Update registriert, fragt dich das Spiel beim Öffnen der Seite höchstens dreimal, ob du einen Code nachtragen
  möchtest. Die Belohnung ist dieselbe
- **Für Creator:** Das Team verknüpft einen Code mit deinem Konto. Links in der Leiste öffnet „Creator“ dann dein eigenes Fenster mit der Zahl deiner
  Registrierungen, deinem Link und allen Stufen von 1 bis 1.000. Erreichst du eine, bekommst du Credits, Punkte für deinen Rang und Booster von selbst

## 0.44.1

Behebt stehende und verschwundene Fahrzeuge auf iPad, Tablet und Handy.
Stand 2026-12-26.

### Für Spieler

- **iPad, Tablet und Handy:** Nach dem Sperren des Geräts oder einem Wechsel in eine andere App kamen keine Änderungen mehr an. Fahrzeuge
  verschwanden von der Karte oder fuhren nach dem Alarmieren scheinbar nicht los. Jetzt holt sich das Spiel beim Zurückkehren sofort den aktuellen Stand
- Kommt nach einem Alarm nichts vom Server an, verbindet sich das Spiel von selbst neu
- Die Karte läuft auf Tablets und Handys flüssiger, vor allem mit vielen Fahrzeugen im Verbund

## 0.44.0

Neues Alarmierungsfenster und eine Leitstelle direkt in der Berufsfeuerwehr.
Stand 2026-12-26.

### Für Spieler

- **Neues Alarmierungsfenster:** Oben zeigt ein Band, wo der Einsatz gerade steht. Darunter liegen Lage und Bedarf, deine freien Fahrzeuge und die
  Einsatzstelle nebeneinander. Alles, was vorher da war, ist weiter dabei, auch die Tastenkürzel
- Deine freien Fahrzeuge stehen als Streifen untereinander, zuerst die, die der Einsatz braucht. Zum Auswählen drückst du irgendwo auf den Streifen
- Unten siehst du vor dem Alarmieren, wen du ausgewählt hast und wann das erste und das letzte Fahrzeug ankommen. Ein Druck nimmt ein Fahrzeug wieder heraus
- **ILS in der Berufsfeuerwehr:** Mit der neuen Erweiterung „Integrierte Leitstelle (ILS)“ arbeiten Disponenten direkt in deiner Feuerwache, mit
  denselben Funktionen wie im eigenen Leitstellengebäude. Je Spieler gibt es eine Leitstelle, entweder im eigenen Gebäude oder in der Wache

## 0.43.0

Der Newsletter ist da, mit 15.000 Credits für den Einstieg.

Stand 2026-12-26.

### Für Spieler

- **Newsletter:** In den Einstellungen aktivierst du ihn mit einem Klick. Du erfährst dann per E-Mail, was sich mit einem Update ändert,
  wann Events und besondere Belohnungen starten und was es Neues vom Team gibt. Dafür brauchst du eine bestätigte E-Mail-Adresse
- **Einmalig 15.000 Credits**, wenn du ihn zum ersten Mal aktivierst. Bestellst du ihn in den ersten 48 Stunden wieder ab, werden sie abgezogen,
  auch wenn dein Konto dadurch ins Minus rutscht. Vorher fragt das Spiel nach
- Abbestellen kannst du ihn jederzeit in den Einstellungen oder über den Link in jeder E-Mail
- Fahrzeugbilder aus Grafikpacks stehen in Safari beim Alarmieren und in der Fahrzeugliste der Wache wieder in der richtigen Zeile
- Hat ein Grafikpack für ein Fahrzeug nur ein Bild von oben, erscheint es jetzt auch in Listen und Fenstern
- Verwenden einzelne Wachen ein anderes Grafikpack als dein Konto, siehst du das unter „Grafikpacks“ und stellst sie mit einem Klick um. In der
  Wache steht unter „Gestaltung“, welche Fahrzeuge im Pack kein Bild haben

## 0.42.0

Schönere E-Mails, zu Weihnachten mit Lichterkette.
Stand 2026-12-26.

### Für Spieler

- E-Mails vom Spiel sind jetzt übersichtlich gestaltet: Der Code steht groß in der Mitte, und wenn möglich führt ein Knopf direkt zum Spiel
- Wer sich neu registriert, wird mit der ersten E-Mail richtig begrüßt
- Rund um Weihnachten kommt der Code zum Bestätigen deiner Adresse in einer Weihnachtspost

## 0.41.0

Eigenes Menü für deine Booster und ein Rückblick auf die letzten fünf Updates.
Stand 2026-12-26.

### Für Spieler

- Neuer Menüpunkt „Booster“: Hier sammeln sich alle Booster, die du bekommst, nach Art sortiert. Die Zahl am Menüpunkt zeigt, wie viele du
  hast. Sie verfallen nicht
- Du löst sie ein, wann du sie brauchst. Vorher siehst du, ob der Booster sofort läuft oder erst nach einem gleichen beginnt
- Laufende Booster stehen dort mit ihrer Restzeit. Ein Klick auf die Anzeige oben in der Leiste führt auch dorthin
- Unter „Boni“ holst du weiterhin deine täglichen und besonderen Belohnungen ab

### Die letzten fünf Updates auf einen Blick

- **0.40.0, THW:** 83 neue Einsätze für das THW, auch für jede Fachgruppe und den Technischen Zug. Fremde Ortsverbände rufen dich zur
  „Unterstützung“, und das THW wird bei mehr Einsätzen nachgefordert
- **0.39.0, Hilfe bei Störungen:** Hängt etwas fest, kann das Team alle offenen Einsätze auf einmal beenden und dabei vergüten
- **0.38.0, Anmeldung:** Registrieren und Anmelden mit Discord oder Google. Im neuen Bereich „Konto“ bestätigst du deine E-Mail-Adresse
- **0.37.0, Übersicht:** Einsätze sind erst grün, wenn alles da ist, sonst siehst du, was fehlt, und wählst passende Fahrzeuge mit einem Klick.
  Gebäude lassen sich verschieben, Passwörter zurücksetzen, und für das Verknüpfen mit Discord gibt es 15.000 Credits
- **0.36.0, Funk:** Neue Stimmen und Geräusche von der Einsatzstelle. Gesprochen wird erst, wenn du einen Sprechwunsch annimmst. Am Einsatzort
  arbeiten alle gleich schnell, schneller geht es nur mit einem Booster

## 0.40.0

Viel mehr Arbeit für das THW.
Stand 2026-12-26.

### Für Spieler

- 83 neue Einsätze für das THW: fünf bis sechs für jede Fachgruppe, vier für die Bergungsgruppe und viele für den Technischen Zug
- Der Mannschaftstransportwagen Technischer Zug (MTW TZ) wird jetzt regelmäßig gebraucht. Auch der 2. Technische Zug hat eigene Einsätze
- Fremde Ortsverbände rufen deinen Technischen Zug: Diese Einsätze heißen „Unterstützung“, zum Beispiel für eine Deichwache oder nach einem Sturm
- Feuerwehr, Polizei und Rettungsdienst arbeiten mit dem THW zusammen: Bei acht neuen Einsätzen rücken beide aus, und bei zwölf vorhandenen
  kann das THW nachgefordert werden
- Du bekommst nur Einsätze, die dein Fuhrpark schafft. Der MTW TZ braucht dafür jemanden mit dem Lehrgang „Führung im Technischen Zug“

## 0.39.0

Alle offenen Einsätze auf einmal beenden.
Stand 2026-12-26.

### Für Spieler

- Hängt nach einer Störung etwas fest, kann das Team alle offenen Einsätze auf einmal beenden und dabei voll vergüten. Deine Fahrzeuge
  rücken dann von selbst ein

## 0.38.0

Registrieren und Anmelden mit Discord oder Google.
Stand 2026-12-26.

### Für Spieler

- Auf der Anmeldeseite kannst du dich mit Discord oder Google registrieren und anmelden. Du suchst dir nur noch einen Spielernamen aus, ein
  Passwort brauchst du nicht
- Wer sich mit Discord registriert, bekommt einmalig 10.000 Credits, sobald er in den Einstellungen eine E-Mail-Adresse einträgt und bestätigt
- In den Einstellungen gibt es den neuen Bereich „Konto“: E-Mail-Adresse bestätigen oder ändern und Discord oder Google mit einem vorhandenen
  Konto verbinden. Zum Bestätigen kommt ein Code per E-Mail
- Du bist schon mit Discord verknüpft? Füge Discord dort einmal für die Anmeldung hinzu, danach brauchst du kein Passwort mehr
- Setzt du ein neues Passwort, werden Discord und Google zur Sicherheit von der Anmeldung getrennt. Du kannst sie danach wieder hinzufügen

## 0.37.0

Klare Einsatzübersicht, Gebäude verschieben, Passwort zurücksetzen und ein aufgeräumter Discord.
Stand 2026-12-26.

### Für Spieler

- Ein Einsatz ist erst grün, wenn wirklich alles da ist. Fehlt noch etwas, wird er orange und zeigt „Verstärkung nötig“, auch wenn schon Fahrzeuge dort
  arbeiten. Rot heißt: niemand alarmiert, Gelb: alles Nötige ist unterwegs. Die Farben gelten in der Liste, im Einsatzfenster und auf der Karte
- In der Einsatzliste steht bei jedem Einsatz, was noch fehlt. Mit der neuen Sortierung stehen die oben, um die du dich kümmern musst
- Das Einsatzfenster zeigt für jede Anforderung einen Balken: was da ist, was unterwegs ist, was du gerade ausgewählt hast und was fehlt.
  „Passende auswählen“ hakt dir die nächsten Fahrzeuge an, die noch gebraucht werden. Bei jedem Fahrzeug steht, was es mitbringt
- Fahrzeugbilder im Alarmierungsfenster sind nicht mehr verzerrt
- Falsch platziert? In der Wache gibt es jetzt „Gebäude verschieben“. Am ersten Tag ist das kostenlos, danach kostet es einen Teil des Baupreises
  und geht einmal am Tag. Fahrzeuge, Personal und Ausbau ziehen mit um
- Wer sein Discord-Konto verknüpft, bekommt einmalig 15.000 Credits. Bist du schon verknüpft, sind sie nach dem Update auf deinem Konto
- „Passwort vergessen?“ auf der Anmeldeseite: Du bekommst einen Code per E-Mail oder Discord und setzt damit ein neues Passwort
- Die NEA 50 des THW gibt es nur noch als Anhänger für den MzGW. Dein Lkw NEA 50 wird dabei zu einem MzGW mit angehängter NEA 50. Einsätze, die sie
  brauchen, kommen erst mit der Fachgruppe Notversorgung
- Ehrenamtliche fahren auf dem Weg zur Wache nicht mehr schneller, als die Straße erlaubt, und warten ab und zu an einer roten Ampel
- Discord: Ganz oben stehen jetzt die Adresse des Spiels und die aktuellen Zahlen, Ankündigungen und Updates haben einen eigenen Bereich.
  In der Begrüßung führt ein Knopf direkt ins Spiel

## 0.36.0

Neuer Funk mit echteren Stimmen und Geräuschen, gleiches Arbeitstempo für alle.
Stand 2026-12-26.

### Für Spieler

- Sprechwünsche werden erst gesprochen, wenn du sie annimmst. Bis dahin meldet sich das Fahrzeug nur mit einem kurzen Ton
- Alle Stimmen im Funk sind neu, vier Besatzungen und die Leitstelle. Je nach Lage klingen sie angespannt, erschöpft oder erleichtert
- Fahrzeuge klingen jetzt nach Funkgerät, mit Sprechtaste, Quittungston und Rauschen
- Im Hintergrund hörst du die Einsatzstelle: Feuer, Pumpen, Verkehr, Motorsägen oder den Überwachungsmonitor. Trifft gleich ein weiteres Fahrzeug
  ein, kommt sein Horn näher, beim Hubschrauber der Rotor. Abschalten lässt sich das in den Einstellungen
- Auch die Frage nach einem Transportziel hat jetzt eine Stimme
- Mit ▶ im Funk hörst du eine Meldung noch einmal an. Die Gespräche deiner Leitstelle laufen dort ebenfalls nur noch auf Wunsch
- Am Einsatzort arbeiten jetzt wieder alle gleich schnell. Die Auswahl dafür im Fenster „Einsatztempo“ entfällt, schneller geht es nur mit einem
  Booster. Wie oft neue Einsätze kommen, stellst du weiterhin selbst ein

## 0.35.0

Discord-Konto mit einem Klick verknüpfen.
Stand 2026-12-26.

### Für Spieler

- Neuer Knopf „Mit Discord verknüpfen“ in den Einstellungen und auf der Seite vor dem Spiel: Du bestätigst auf der Seite von Discord und
  bist sofort verknüpft. Der Weg mit dem Code bleibt als Alternative

## 0.34.0

Lehrgänge mit Anfahrt zur Schule, Anrufe von der Einsatzstelle und Stimmen im Funk.
Stand 2026-12-26.

### Für Spieler

- Lehrgänge laufen neu ab: Du wählst ein Fahrzeug, das die Teilnehmer zur Schule bringt, egal wie weit sie weg ist. Es wartet dort im Status 6 und fährt sie
  danach heim. Bis dahin sind Fahrzeug und Leute für Einsätze gesperrt. Der Unterricht beginnt, sobald alle da sind, und dauert höchstens 4 Stunden
- Manche Lehrgänge bauen aufeinander auf: erst Notfallsanitäter, dann Notarzt, dann Leitender Notarzt
- Lehrgänge lassen sich im Voraus anmelden und für den Verbund öffnen. Auch Lehrsäle deiner eigenen Schule kannst du freigeben, auf Wunsch gegen Gebühr
- Die Feuerwehrschule lässt sich um den Katastrophenschutz erweitern und bildet dann beides aus. Ein zweites Gebäude brauchst du dafür nicht mehr
- Einzelruf: Lassen Kräfte bei schwierigen Lagen auf sich warten, ruft manchmal eine Besatzung an. Antworte mit eigenen Worten, für die
  richtige Auskunft gibt es Credits
- Hast du eine Leitstelle, melden sich Fahrzeuge auch bei ihr, und du hörst das ganze Funkgespräch mit
- Lagemeldungen und die Leitstelle haben jetzt Stimmen. Ausschalten kannst du sie im Funk oder in den Einstellungen
- Im Einsatzfenster zeigt jedes Fahrzeug sein Bild, auch aus deinem Grafikpack. Die Lehrgänge stehen nicht mehr unter dem Namen
- Das THW hat Funkrufnamen nach seiner echten Regelung, jeder ist im ganzen Spiel einmalig. Alarmieren kannst du es jetzt über jede Entfernung
- Freiwillige Feuerwehren zeigen auf ihrer Wache, wann sie Dienst haben. Dann rücken sie am schnellsten aus
- Höhenrettung: eine eigene Gruppe als Erweiterung der Feuerwache mit zwei Stellplätzen und acht neue Einsätze
- Neue Spieler können zuerst in einer Übungsstadt in Berlin üben. Danach verschwindet dort alles, und du startest mit dem vollen Startgeld in deiner Stadt

## 0.33.0

Du bestimmst das Einsatztempo genauer, und auf Discord ist richtig was los.
Stand 2026-12-25.

### Für Spieler

- Neues Fenster „Einsatztempo“ in der Einsatzliste: neue Einsätze von Pause bis fünfmal so oft in neun Stufen. Getrennt davon stellst du ein,
  wie schnell deine Leute am Einsatzort arbeiten, von halb so schnell bis doppelt so schnell
- Damit es nicht zu viel wird: Auf Wunsch kommen keine neuen Einsätze, solange schon eine bestimmte Zahl wartet, oder sobald du das Spiel verlässt
- Verbandswerbung auf Discord hat jetzt einen Knopf, der direkt auf die Beitrittsseite des Verbunds im Spiel führt. Auch frühere Werbung bekommt ihn
- Discord, eigene Sprachkanäle: Betritt „Kanal öffnen“, und du bekommst deinen eigenen Funkkreis. Name, Plätze und Schloss stellst du selbst ein
- Discord, Stufen: Schreiben und Reden bringt Punkte. Mit jeder Stufe gibt es eine Rolle oder Credits im Spiel, montags werden die Besten der
  Woche geehrt. `/level` und `/bestenliste` zeigen, wo du stehst
- Discord, Tagesquiz, Blitzalarm und Gewinnspiele: Punkte, Credits und Booster gewinnen. Für Credits und
  Gewinnspiele musst du dein Spielkonto verknüpfen, Punkte gibt es auch so
- Vorschläge auf Discord lassen sich mit 👍 und 👎 bewerten und in einem eigenen Thema besprechen
- Die Ränge des Teams sind neu geordnet, jetzt nach Bereichen: Inhalte, Community, Support, Moderation, Technik und Leitung

## 0.32.0

Ein Leitstellengebäude, dessen Disponenten weiterarbeiten, wenn du nicht im Spiel bist.
Stand 2026-12-25.

### Für Spieler

- Neues Gebäude: die Leitstelle, wahlweise als ILS oder IRLS. Du kannst sie ab drei eigenen Gebäuden einmal bauen
- Stell bis zu 5 Disponenten ein. Jeder wird 6 Stunden in der Leitstelle ausgebildet, mehrere auch gleichzeitig
- Bist du nicht im Spiel, übernimmt jeder ausgebildete Disponent bis zu 5 Einsätze am Tag, zu fünft also 25. Sie alarmieren nur, wenn deine
  freien Fahrzeuge alles abdecken, fordern bei Bedarf nach und bringen Patienten und Gefangene weg
- Für automatisch disponierte Einsätze gibt es 50 % der Credits
- Disponenten bekommen Gehalt wie hauptamtliche Kräfte: in Stunden, in denen du spielst oder sie für dich arbeiten
- In der Leitstelle siehst du, was sie zuletzt erledigt haben und was es eingebracht hat

## 0.31.0

Tägliche Belohnungen, Booster, ein Silvestergeschenk und mehr Auswahl beim Horn.
Stand 2026-12-25.

### Für Spieler

- Tägliche Belohnungen: Unter „Boni“ holst du jeden Tag Credits ab, mit jedem Tag in Folge etwas mehr. Am siebten Tag kommt ein zufälliger
  Booster dazu
- Booster: doppelte Fahrgeschwindigkeit, doppelte Einsatzgeschwindigkeit, doppelte Credits, doppelte Baugeschwindigkeit oder doppelte
  Lehrgangsgeschwindigkeit. Du entscheidest, wann ein Booster startet. Einzelspielerbooster wirken nur für dich, Verbandsbooster für alle
  Mitglieder deines Verbunds. Was gerade läuft und wie lange noch, steht oben in der Leiste
- Silvester: Wer am 1. Januar 2027 zwischen 0 und 12 Uhr online ist, holt sich unter „Boni“ 100.000 Credits, doppelte Credits und doppelte
  Fahrgeschwindigkeit für je 2 Stunden und einen Verbandsbooster für doppelte Einsatzgeschwindigkeit
- THW: Beim Kauf wählst du zwischen E-Horn (kostenlos) und Presslufthorn (5.000 Credits Aufpreis). Nachrüsten geht im Fahrzeugfenster.
  Fahrzeuge, die schon ein Presslufthorn hatten, behalten es
- Rettungswagen und NEF fahren mit E-Horn und schalten an Kreuzungen, wo sie langsamer werden, auf das Presslufthorn um

## 0.30.0

Neue TikToks erscheinen von selbst auf Discord.
Stand 2026-12-25.

### Für Spieler

- Neue TikToks des offiziellen Accounts erscheinen auf Discord in einem eigenen Kanal, sobald sie online sind. Wer eine Benachrichtigung
  möchte, holt sich im Kanal „rollen“ die Rolle „Neue TikToks“

## 0.29.0

Leichter Einstieg, mehr Bewegung, frei platzierbare Fenster und ein neues Aussehen.
Stand 2026-12-25.

### Für Spieler

- Neues Aussehen: Dunkelgrau und Rot statt Blau, eine neue Schrift und weniger Kästen
- Einfache Ansicht für den Einstieg: Du siehst nur, was du gerade brauchst, auch im Einsatzfenster. Der Rest liegt hinter „Mehr“. Neue Konten
  beginnen damit, alle anderen schalten sie unter „Einstellungen“ ein
- Kürzerer Start: eine einzige Frage, vier Seiten Einführung und dann Schritt für Schritt bis zum ersten Einsatz
- Ziele statt langer Rundgänge: Oben steht immer, was sich als Nächstes lohnt und wie viele Credits noch fehlen. „Zeig es mir“ führt dich hin
- Fenster frei platzieren: Zieh sie an der Titelzeile an jede Stelle, auch über die Karte, und ändere die Größe an jeder Kante. Am Rand
  rasten sie wie bisher ein. Das Menü passt jetzt auch auf die rechte Seite
- Neue Animationen: Ein kleines Fahrzeug fährt in der Einsatzliste mit, Einsätze machen auf der Karte auf sich aufmerksam, der Verdienst
  steigt an der Einsatzstelle auf, und fertige Gebäude, Ziele und Beförderungen werden gefeiert. Abschalten kannst du sie unter „Einstellungen“

## 0.28.0

Patienten versorgen statt nur Sprechwünsche annehmen.
Stand 2026-12-25.

### Für Spieler

- Sichtung: Sobald Rettungsdienst vor Ort ist, stuft er alle Verletzten ein. Rot ist schwer, Gelb dringend, Grün leicht. Schwere Fälle
  kommen zuerst dran, du kannst aber jeden Patienten vorziehen
- Patientenakte: 48 Krankheitsbilder mit Befund und Messwerten, passend zum Einsatz. Ein Druck auf „Behandeln“ oder den Namen öffnet sie
- Du entscheidest mit: Wähle zwei von fünf Maßnahmen und ob es schnell in die Klinik geht oder erst vor Ort stabilisiert wird. Gute
  Entscheidungen verkürzen die Versorgung und bringen bis zu 20 % mehr Credits, falsche kosten etwas. Ohne Entscheidung bleibt alles wie bisher
- Klinik vorab anmelden: Lege das Krankenhaus schon während der Versorgung fest, dann fährt das Fahrzeug ohne Sprechwunsch los. Das
  geht auch bei Festgenommenen und ihren Zellen
- Leichtverletzte und Krankentransporte fahren auf Wunsch ganz von selbst ins nächste passende Krankenhaus. Du schaltest das in den
  Einstellungen oder direkt beim Sprechwunsch ein
- Wer zu lange auf Hilfe wartet, dem geht es schlechter. Mehr Rettungswagen lohnen sich also
- Telenotarzt: Fehlt ein Notarzt, schaltest du bei gelb und grün eingestuften Patienten gegen Credits einen per Video zu
- Rot eingestufte Patienten sollten in ein nahes Krankenhaus. Ist der Weg zu lang, steht es bei der Auswahl dabei und gibt weniger Credits
- Auch wer vor Ort versorgt wird und nicht mitfahren muss, bringt jetzt Credits
- Im Krankenhaus und bei den Zellen siehst du, wer dort liegt und wann der Platz frei wird. Leichte Fälle gehen früher, schwere bleiben länger

## 0.27.0

Neue Oberfläche, Fenster nach deinem Geschmack, neue Anhänger und Abrollbehälter.
Stand 2026-12-25.

### Für Spieler

- Neuer Aufbau: Das Menü steht jetzt links mit Symbolen, Einsätze, Karte und Wachen liegen nebeneinander. Die Farben sind freundlicher,
  die Schrift ist größer
- Du bestimmst, wo welches Fenster steht: Ziehe es an seiner Titelzeile an den linken, rechten oder unteren Rand der Karte. Zwischen den
  Fenstern änderst du die Größe, mit dem Pfeil klappst du sie ein
- Unter „Fenster“ im Menü findest du vier fertige Anordnungen und kannst Fenster ganz ausblenden. Deine Anordnung ist in deinem Konto
  gespeichert und beim nächsten Besuch wieder da
- Aufgeräumte Einsatzliste: Jeder Einsatz zeigt auf einen Blick, ob er wartet. Suche, Sortierung und weitere Filter öffnet der Filterknopf
- Am Handy sind die Bereiche unten mit Symbolen und Zählern erreichbar
- Neue Abrollbehälter für die Feuerwehr: AB-Dekon-Zivilpersonen und AB-WFS, ein Wasserfördersystem für lange Wege
- Neue Anhänger: Anh Dekon-V, Anh E-Sauger und Anh LiMa. Den Lichtmast gibt es auch beim THW
- Neuer AB-MANV für Einsätze mit vielen Verletzten. Er zählt auch als Gerätewagen Sanitätsdienst
- Neuer PKW der Feuerwehr mit fünf Plätzen, er zählt als Mannschaftstransporter
- Fünf neue Einsätze, für die du die neuen Geräte brauchst
- Behoben: AB-Mess und AB-Teleskopstapler ließen sich nicht kaufen, weil kein Stellplatz für sie passte
- Behoben: Nach einem Update stand bei den Einsätzen „3/NaN“. Die Seite lädt sich jetzt selbst neu, wenn es eine neue Version gibt

## 0.26.0

20 Ränge mit Prämien, vom Neuling bis zur Leitstellenlegende.
Stand 2026-12-25.

### Für Spieler

- Neu: 20 Ränge statt drei Stufen. Jeder Credit aus Einsätzen und Transporten ist ein Punkt. Ausgeben kostet dich nie einen Rang
- Bei jedem Aufstieg gibt es eine Prämie, zusammen über 1,8 Millionen Credits
- Dein Rang steht oben in der Leiste mit dem Weg zum nächsten. Ein Klick darauf zeigt alle Ränge
- Den Rang der anderen siehst du im Verbund, im Chat und in der Rangliste
- Deine bisherigen Einsätze zählen schon mit. Prämien gibt es ab dem nächsten Aufstieg
- Auf Discord bekommt dein verknüpftes Konto die Rolle deines Rangs
- Wer zum Team gehört, trägt neben dem Namen ein Schild mit seinem Teamrang

## 0.25.0

Neue Einführung mit Bildern und Pfeilen, Statistik für jede Wache.
Stand 2026-12-25.

### Für Spieler

- Neue Einführung: Der nächste Knopf leuchtet, ein Pfeil zeigt darauf, und eine Sprechblase erklärt, was passiert
- Nach dem ersten Einsatz geht es mit Lektionen weiter: Wache ausbauen, Personal gewinnen, Fahrzeug kaufen, Lehrgänge, Alarmvorlagen,
  zweite Wache und Verbund. Alle findest du mit Bildern unter „Hilfe“, „Anleitung“
- Statistik für jede Wache: verdiente Credits, gefahrene und entstandene Einsätze, Einsätze je Fahrzeug und was dort entstehen kann.
  „Statistik“ über der Wachenliste zeigt die wichtigsten Zahlen bei allen Wachen
- Jede Wache hat höchstens 3 Einsätze zugleich, je 3 Fahrzeuge kommt einer dazu. Mit 3 Fahrzeugen sind es 4, mit 6 sind es 5
- Zum Spielen brauchst du ein verknüpftes Discord-Konto. Das Spiel zeigt dir Schritt für Schritt, wie es geht

## 0.24.0

Gestalte deine Fahrzeuge und Wachen selbst und sprich frei mit den Anrufern.
Stand 2026-12-24.

### Für Spieler

- Neu: Grafikpacks. Gib deinen Fahrzeugen eigene Bilder, von der Seite und von oben. Den Hintergrund entfernst du direkt im Spiel
- Im Blaulicht-Editor setzt du Leuchten auf das Bild und bestimmst Takt für Takt, wann sie blitzen
- Eigene Symbole auf der Karte und ein Banner für jede Wache, im Fenster der Wache unter „Gestaltung“
- Ein Pack gilt für dein ganzes Konto oder nur für eine Wache. Dein Verbund sieht deine Gestaltung, abschaltbar in den Einstellungen
- In der Galerie teilst du dein Pack mit allen und übernimmst die Packs anderer. Das Team prüft jedes Pack vorher
- Beim Notruf tippst du jetzt auch eigene Fragen ein. Der Anrufer antwortet passend zur Lage, die festen Fragen bleiben

## 0.23.0

Globale Großschadenslagen für alle Spieler, Werbung für deinen Verbund.
Stand 2026-12-24.

### Für Spieler

- Neu: globale Großschadenslagen. Alle Spieler arbeiten gemeinsam an einem Einsatz, egal aus welchem Verbund. Die Credits werden nach
  helfenden Fahrzeugen geteilt, deine Fahrzeuge dürfen dafür von überall kommen
- Unter „Verbund“, „Werbung“ stellst du deinen Verbund auf dem Discord-Server vor, bezahlt aus der Verbundskasse
- Discord meldet Beginn und Ende von Events und Großschadenslagen. Wähle in „rollen“ aus, wozu du benachrichtigt wirst

## 0.22.0

Spielkonto und Discord gehören jetzt zusammen.
Stand 2026-12-24.

### Für Spieler

- In den Einstellungen verknüpfst du dein Spielkonto mit Discord und bekommst dort die Rolle deiner Stufe
- Tickets aus dem Spiel erscheinen auch auf Discord. Antworten kannst du auf beiden Seiten
- Neu gestalteter Discord-Server mit Titelbildern, Rollengruppen und eigenen Farben
- Neue Befehle auf Discord: `/profil` zeigt deine Leitstelle, `/rangliste` die Besten der letzten 7 Tage
- Auf Wunsch benachrichtigt dich Discord bei Neuigkeiten oder neuen Versionen

## 0.21.0

Adresssuche auf der Karte, sichtbare Anhänger und Abrollbehälter, Ortsverbände für den Rettungsdienst.
Stand 2026-12-24.

### Für Spieler

- Über der Karte suchst du jede Adresse mit Straße, Hausnummer und Ort, auch beim Bauen
- Zugfahrzeuge ziehen ihre Anhänger sichtbar hinter sich her. Wechsellader holen den Abrollbehälter erst auf und fahren dann los
- Neues Fahrzeug KEF (Kleineinsatzfahrzeug) mit vier eigenen Einsätzen
- Neu: Ortsverband Rettungsdienst, zum Beispiel für GW-San, ELW und MTW. Aus dem bisherigen SEG-Standort wird dieser Ortsverband,
  bestehende sind ab jetzt ehrenamtlich. Ortsverbände und Rettungswachen besetzt du ehrenamtlich oder hauptamtlich
- Fehlt dir Notarztpersonal, fährt das NEF gegen Credits erst zum nächsten Krankenhaus und holt dort eine Notärztin oder einen
  Notarzt ab
- Bei schweren Verletzungen begleitet das NEF den Transport bis ins Krankenhaus
- Dienstzeiten stellst du jetzt für jeden Wochentag einzeln ein, auch ganz ohne Dienst an einem Tag
- Hubschrauber sind auf der ganzen Karte alarmierbar, alle anderen Fahrzeuge bis 250 km Luftlinie
- Ist eine Werbeaktion zu knapp beschrieben, bekommst du Rückfragen, bevor sie bewertet wird
- Mehr Abwechslung im Funk

## 0.20.0

Über 180 neue Einsätze, neue Fahrzeuge und die Wachen deines Verbands auf der Karte.
Stand 2026-12-24.

### Für Spieler

- 181 neue Einsätze für alle Organisationen, vom steckengebliebenen Aufzug bis zum Großbrand im Möbelhaus
- Neue Fahrzeuge: KlaF, ABC-Erkunder, CBRN-Erkunder, GW-A/L, GW-A/S, ELW ATF und GW ATF. Neue Abrollbehälter: AB-Mess und
  AB-Teleskopstapler
- Für ELW ATF und GW ATF baust du an der Feuerwache die Erweiterung „Analytische Task Force“ und schickst Personal auf den Lehrgang
- Krankenhäuser bekommen auf Wunsch eine eigene Rettungswache mit Stellplätzen für RTW, NEF, KTW und weitere Fahrzeuge, auch
  bereits gebaute Häuser
- Berufsfeuerwehr, Rettungsdienst, Polizei und alle anderen brauchen jetzt einen Moment, bis sie ausrücken
- THW-Ortsverbände sind ehrenamtlich besetzt oder hauptamtlich. Das wählst du beim Bau und änderst es später in den Details.
  Bestehende Ortsverbände sind ab jetzt ehrenamtlich
- Alarmierst du bei Ehrenamtlichen ein weiteres Fahrzeug, fahren dafür auch weitere Leute zur Wache
- Die Karte zeigt Gebäude und Fahrzeuge deiner Verbandsmitglieder. Unter „Ebenen“ schaltest du sie ab oder siehst Fahrzeuge nur
  in freigegebenen Einsätzen. Deine Auswahl bleibt gespeichert

## 0.19.0

Der Discord-Bot baut den Server auf Wunsch von Grund auf neu auf und gestaltet ihn.
Stand 2026-12-24.

## 0.18.0

Fahrzeuge können feste Dienstzeiten haben, zum Beispiel ein KTW von 06:00 bis 16:45 Uhr.
Stand 2026-12-24.

### Für Spieler

- In den Fahrzeugdetails legst du Beginn, Ende und Wochentage fest, auch über Mitternacht. Auf Wunsch gilt das gleich für alle
  Fahrzeuge desselben Typs auf der Wache oder in deinem ganzen Fuhrpark
- Außerhalb der Dienstzeit steht das Fahrzeug im Status 6 und lässt sich nicht alarmieren. Ist es bei Dienstschluss noch
  unterwegs, erledigt es seine laufenden und vorgemerkten Einsätze
- Ohne Dienstzeit bleibt ein Fahrzeug wie bisher rund um die Uhr im Dienst

## 0.17.0

Ein Discord-Bot richtet einen Discord-Server für das Spiel ein und verwaltet dort Tickets.
Stand 2026-12-24.

## 0.16.0

Neuer Einstieg: Spieler fangen mit Feuerwehr, Polizei, THW oder Rettungsdienst an.
Stand 2026-12-24.

### Für Spieler

- Zu Beginn wählst du deine Organisation. Alle anderen kannst du jederzeit dazubauen
- Feuerwehr: erstes Löschfahrzeug frei wählbar. Rettungswache: Start mit einem RTW. Polizeirevier: Start mit einem FuStW
- THW: Du wählst einen von sieben Fachbereichen und dazu ein passendes Fahrzeug. Die Erweiterung ist im ersten
  Ortsverband enthalten, das Grundpersonal hat die nötigen Ausbildungen
- Der THW-Ortsverband ist ab dem ersten Gebäude baubar, bisher erst ab drei
- 23 neue THW-Einsätze, die sich schon mit einem einzigen Fahrzeug schaffen lassen
- Die Einführung ist neu gestaltet, zeigt den Fortschritt und erklärt auch Anfahrt, Arbeit vor Ort und Sprechwünsche
- Neuer Rundgang mit zwölf Kapiteln, nach dem ersten Einsatz und jederzeit unter „Hilfe“, „Anleitung“

## 0.15.1

Kürzere Bauzeiten, Anhänger gehören fest zu einem Zugfahrzeug, und die Premiumwährung ist entfernt.
Stand 2026-12-24.

### Für Spieler

- Kein Bau dauert mehr länger als 12 Stunden. Erweiterungen mit bisher 7, 5, 3 und 2 Tagen brauchen jetzt 12, 8, 5 und 3
  Stunden. Laufende Bauarbeiten enden spätestens 12 Stunden nach ihrem Beginn
- Anhänger lassen sich nicht mehr einzeln alarmieren. Auch Mehrzweckboot und Seenotrettungsboote sind jetzt Anhänger und
  rücken mit ihrem Zugfahrzeug aus
- Ein gekaufter Anhänger kommt sofort an ein passendes Fahrzeug auf der Wache. Umhängen geht unter „Ausrüstung“
- Das MZF hat jetzt eine Ladefläche mit 15 Plätzen und nimmt dieselben Rollcontainer mit wie das MTF-L
- Das Einsatzfenster zeigt bei jedem Fahrzeug, was es mitnimmt
- Neues Zugfahrzeug für die Seenotrettung (ZF-See). Der Lkw mit Netzersatzanlage des THW heißt jetzt „Lkw NEA 50“
- Vorhandene Boots-Gespanne werden zu Zugfahrzeug und Anhänger, Besatzung und laufende Einsätze bleiben. Das Mehrzweckboot
  hängt dann an einem GW-Wasser. Feuerwachen bekommen den nötigen Anhänger-Stellplatz geschenkt
- Erweiterungen lassen sich nur noch mit Credits bauen, die Preise in Credits bleiben gleich

## 0.15.0

Alle Fahrzeuge und Erweiterungen der Fahrzeugtabelle für Feuerwehr, Rettungsdienst, Polizei und THW, dazu Anhänger,
Abrollbehälter und Rollcontainer zum Verladen.
Stand 2026-12-24.

### Für Spieler

- Neue Fahrzeuge für Feuerwehr, Rettungsdienst, Polizei und THW, insgesamt gibt es jetzt 161. Namen und
  Einteilung folgen der Tabelle, Preise, Werte und Texte sind eigene
- Neu ist die Ausrüstung: 57 Anhänger, Abrollbehälter und Rollcontainer. In den Wachendetails unter „Ausrüstung“ auf ein
  passendes Fahrzeug verladen, bringen sie ihm zusätzliche Funktionen, Wasser oder Pumpenleistung
- Die Feuerwache lässt sich um Rettungsdienst, Wasserrettung, Flughafen- und Werkfeuerwehr, Netzersatzanlagen, Großlüfter,
  Drohnen, Verpflegung, Bahnrettung, Tierrettung, Waldbrand, Stellplätze für Abrollbehälter und Anhänger und einen Lagerraum
  erweitern
- Das Polizeirevier bekommt weitere Zellen, Diensthundestaffel, Kriminalpolizei, Dienstgruppenleitung, Motorradstaffel,
  Autobahnpolizei und Gefangenenkraftwagen, der THW-Ortsverband zwei Technische Züge und seine Fachgruppen
- Die Erweiterung Wasserrettung braucht wie die Wasserrettungswache ein Gewässer im Umkreis von 10 km
- Viele Erweiterungen bringen eigene Plätze für ihre Fahrzeuge, die keinen allgemeinen Stellplatz belegen
- Spezialisierungen: Eine Wache bekommt auf Wunsch nur noch Einsätze für Flughafen, Wasserrettung, Werk oder Autobahn. Das
  lässt sich unter „Ausbau“ jederzeit umschalten
- Neue Einsätze und Lehrgänge zu den neuen Erweiterungen. Die Einsätze entstehen nur an Wachen, die sie gebaut haben
- Das Kaufmenü zeigt Kategorien und Fahrzeuge in der Reihenfolge der Tabelle. Es nennt zu gesperrten Fahrzeugen die nötige
  Erweiterung und zeigt, als was ein Fahrzeug im Einsatz zählt
- Großraumrettungswagen und Gefangenenkraftwagen nehmen mehrere Personen auf einmal mit
- Schlauchwagen und ähnliche Fahrzeuge bringen mehr aus dem Löschwasser vor Ort heraus
- Feste Gespanne aus Wechsellader und Abrollbehälter gibt es nicht mehr zu kaufen, vorhandene bleiben im Dienst. Dafür gibt es
  das WLF mit frei wählbaren Abrollbehältern
- Der bisherige GW-L2 heißt GW-L2-Wasser und kann dasselbe wie vorher. Der neue GW-L2 lädt Rollcontainer

## 0.14.0

56 neue Feuerwehrfahrzeuge, eine Kaufübersicht nach Kategorien, ein kleinerer Einsatzradius und Freiwillige
Feuerwehren, die mit den Leuten ausrücken, die gerade kommen.
Stand 2026-12-24.

### Für Spieler

- Bei Freiwilligen Feuerwehren gibt es keine feste Besatzung mehr. Bei jedem Alarm kommt ein zufälliger Teil der Leute
  zur Wache und verteilt sich auf die alarmierten Fahrzeuge, daraus ergibt sich auch die Zahl der
  Atemschutzgeräteträger (AGT)
- Zum Ausrücken braucht ein Fahrzeug der Freiwilligen mindestens 2 AGT. Finden sich nicht genug, meldet es mit Status 5
  „nicht ausrückefähig“ und steht danach 5 Minuten auf Status 6
- Mehr Leute und mehr AGT-Lehrgänge helfen, während eines Dienstes sind alle da
- Berufsfeuerwehren teilen ihre Besatzungen weiter fest ein. Beim Umstellen einer Wache passt sich alles von selbst an
- Verlegt eine Freiwillige Feuerwehr ein Fahrzeug, bleiben ihre Leute bei der alten Wache
- Kräftigeres Blaulicht auf Einsatzfahrt (Status 3): Zwei Lichter blitzen abwechselnd, auch bei weiter entfernter Karte,
  bei Hubschraubern und bei eigenen Fahrzeugbildern
- 56 neue Fahrzeuge für die Feuerwehr, darunter weitere Lösch- und Tanklöschfahrzeuge, Drehleitern, Gerätewagen für Öl,
  Atemschutz, Messtechnik, Dekontamination, Licht und Tierrettung, Schlauchwagen, Logistikfahrzeuge, ein Feuerwehrkran
  und elf Wechsellader mit Abrollbehälter
- 14 neue Einsätze, in denen die neuen Fahrzeuge gebraucht werden
- Die Kaufübersicht ist nach Kategorien geordnet: Löschfahrzeuge, Tanklöschfahrzeuge, Hubrettung, Rüst- und
  Kranfahrzeuge, Gerätewagen, Logistik, Wechsellader, Führung. Eine einzelne Kategorie lässt sich auswählen
- Einsätze liegen näher an der Wache, im Umkreis von 3 statt 6 km. Wasser-, Berg- und Seenotrettung decken weiter
  ein größeres Gebiet ab, jetzt 10 statt 15 km
- Beim Bauen zeigt ein Kreis auf der Karte den Einsatzradius der neuen Wache, dazu die Kreise der vorhandenen Wachen
  derselben Organisation. Am Handy erscheint er beim Antippen, „Hier bauen“ bestätigt die Stelle

## 0.13.0

Fahrzeuge kaufen in einem eigenen Fenster, lebendige Fahrzeuge auf der Karte, Atemschutz, mehrere Folgeeinsätze je
Fahrzeug und eine überarbeitete Oberfläche.
Stand 2026-12-24.

### Für Spieler

- Eigenes großes Fenster für den Fahrzeugkauf: Zeichnung jedes Fahrzeugs, Balken für Wassertank, Pumpenleistung,
  Besatzung und Tempo, dazu Filter und Sortierung
- Pumpenleistung zählt: Einsätze zum Abpumpen verlangen Liter pro Minute. Alle Fahrzeuge vor Ort pumpen zusammen, mit
  mehr Leistung als nötig geht es bis zu dreimal so schnell
- Zwei neue Fahrzeuge: Gerätewagen Hochwasser und Mehrzweckgerätewagen mit Schmutzwasserpumpe
- Vier neue Einsätze: Unterführung, Baugrube und Lagerhalle unter Wasser, überlaufendes Rückhaltebecken
- Animierte Fahrzeuge auf der Karte: Blaulicht, Bremslichter und weiches Lenken. Mit Blaulicht bremsen sie vor
  Kreuzungen ab und beschleunigen danach. Die Ankunftszeit bleibt gleich
- Beim Heranzoomen ist das Horn zu hören, je nach Fahrzeug Presslufthorn oder E-Horn. Der Ton-Schalter schaltet es ab
- Ein Klick auf ein Fahrzeug bietet „Verfolgen“ und „Fahrzeug-Infos“ an. Beim Verfolgen stehen Tempo und Ankunft dabei
- Einsatzkräfte der Freiwilligen Feuerwehr fahren als kleine Privatwagen zur Wache
- Fahrzeuge rücken auch unterbesetzt aus. Nur wo eine Fachkraft Pflicht ist, etwa der Notarzt, geht es ohne sie nicht
- Atemschutzgeräteträger (AGT): neuer Lehrgang. Wer beim Wachenbau oder im ersten Fahrzeug mitkommt, hat ihn schon,
  angeworbene Leute müssen ihn erst machen. Brände und ähnliche Einsätze verlangen AGT vor Ort
- Freiwillige Feuerwehren melden auf der Anfahrt über Funk, wie viele AGT an Bord sind. Die Zahl ist zufällig,
  mindestens die Hälfte ist immer dabei
- Weiteralarmieren für bis zu fünf Folgeeinsätze je Fahrzeug. Es fährt sie der Reihe nach an, mit jedem begonnenen
  Einsatz wird ein Platz frei. Reihenfolge und Abbestellen stehen im Fahrzeugfenster
- Es entstehen nur noch Einsätze, die alle eigenen Fahrzeuge zusammen schaffen: Fahrzeuge, Personal, Wasser,
  Pumpenleistung und Ausbildungen. Mit 1.000 Litern Wasser kommt also kein Einsatz, der 1.500 braucht
- Überarbeitete Oberfläche: einheitliche Abstände und Symbole, ruhigere Leisten, einklappbare Wachen und kurze
  Animationen bei neuen Einsätzen, Fenstern und Statuswechseln. „Bewegung reduzieren“ im System schaltet sie ab

## 0.12.0

Mehr Fachabteilungen fürs Krankenhaus, und der Server lässt sich vollständig im Admin-Bereich verwalten.
Stand 2026-12-24.

### Für Spieler

- Neue Fachabteilungen: Gynäkologie, Urologie, Neurochirurgie und Kardiochirurgie
- Fachabteilungen erhöhen die Vergütung für ihre Patienten: Innere Medizin, Chirurgie und Unfallchirurgie um 15 %, die
  übrigen um 50 % (Pädiatrie ohne Aufschlag)
- Diese Abteilungen kosten jetzt 70.000 Credits oder 15 Premium und brauchen 7 Tage Bauzeit. Das gilt auch für
  Unfallchirurgie, Neurologie und Kardiologie. Dafür brauchen sie keine Intensivstation mehr. Schon gebaute bleiben
- Großkrankenhaus: 10 weitere Betten für 200.000 Credits oder 50 Premium, Bauzeit 7 Tage, eines je fünf Krankenhäuser
- Acht neue Einsätze für die neuen Abteilungen, von der Geburt bis zur Verlegung zur Herzoperation
- Die Zielauswahl zeigt je Krankenhaus die tatsächliche Vergütung

### Behoben

- „Zu viele Anfragen“ nennt jetzt die Wartezeit. Nach einer erfolgreichen Anmeldung beginnt die Zählung für diesen
  Namen neu
- Direkt nach dem Abruf wurde ein Fahrzeug bei der nächsten Alarmierung manchmal abgelehnt

## 0.11.0

Bauzeiten, Ausbaustufen, Abriss, kostenlose KI und Hard-Reset. Stand 2026-12-23.

### Für Spieler

- Neue Gebäude, Ausbaustufen und Erweiterungen haben Bauzeit. Überspringen kostet Credits je Minute Restzeit. Dein erstes
  Gebäude darfst du kostenlos sofort fertigstellen, die Einführung zeigt, wie
- Wachen starten auf Stufe 0 mit einem Stellplatz. Jede Stufe bringt einen weiteren und wird teurer und langsamer. Bei
  bestehenden Wachen werden zusätzliche Stellplätze in Stufen umgerechnet
- Höchstens zwei Bauarbeiten je Gebäude laufen gleichzeitig. Unfallchirurgie, Neurologie und Pädiatrie brauchen
  andere Abteilungen oder genug Betten. Neu ist die Intensivstation
- Gebäude lassen sich abreißen: 24 Stunden lang kostenlos mit voller Erstattung, danach gegen Gebühr je nach Ausbau
- Die Details eines Gebäudes öffnen sich in einem großen Fenster mit Übersicht, Fahrzeugen, Personal, Lehrgängen und Ausbau

## 0.10.0

Freiwillige Feuerwehr, Personalwerbung und richtige Notrufabfrage. Stand 2026-12-23.

### Für Spieler

- Vor der Einführung wählst du, wie du spielen willst: Notrufe selbst annehmen, gemischt oder Einsätze einfach
  aufploppen lassen, und ob sich Fahrzeuge an jedem Einsatz mit Status 5 melden. Beides steht auch in den Einstellungen
- Notrufe klingeln jetzt in einem eigenen Fenster. Du hebst ab, fragst nach Ort, Lage, Alter, Bewusstsein, Atmung,
  Vorerkrankungen, Medikamenten und Rückrufnummer, führst das Einsatzprotokoll und vergibst das Stichwort
- Lagemeldungen: Antworte mit „Kommen“, dann schildert die Besatzung, was vor Ort los ist
- Feuerwachen sind Freiwillige oder Berufsfeuerwehr, wechseln geht einmal am Tag. Freiwillige bekommen kein Gehalt,
  fahren nach dem Alarm aber erst zur Wache (45 bis 120 Sekunden). Du siehst sie als Punkte auf der Karte. An manchen
  Tagen haben sie Dienst, dann geht es viel schneller. Fahrzeuge, die schon unterwegs sind, fahren sofort
- **Bestehende Feuerwachen bleiben Berufsfeuerwehr und zahlen ab jetzt Gehalt**, aber nur für Stunden, in denen du spielst
- Neues Personal kommt nur noch über Werbung von bis zu drei Tagen. Freiwillige Feuerwehren beschreiben eigene Aktionen;
  je sinnvoller sie sind, desto mehr Leute kommen
- Neue Feuerwachen haben 1 Stellplatz und kosten weniger. Das erste Fahrzeug wählst du beim Bau: TSF, TSF-W, KLF, MLF, LF, HLF oder
  TLF. Bestehende Wachen behalten ihre Stellplätze
- Fahrzeuge verschwinden von der Karte, sobald sie am Einsatzort sind

## 0.9.3

Weiteralarmieren ohne Lücke im alten Einsatz. Stand 2026-12-23.

### Für Spieler

- Weiteralarmierte Fahrzeuge bleiben jetzt bis zum Ende in ihrem bisherigen Einsatz und fahren danach direkt zum
  nächsten. Bisher verließen sie ihn sofort, und dort fehlten sie wieder
- Das Einsatzfenster zeigt sie unter „Weiteralarmiert“, dort lassen sie sich auch abbestellen
- Wer ein Fahrzeug sofort braucht, setzt beim Weiteralarmieren den Haken „Sofort abziehen“

## 0.9.2

Fortschrittsanzeige im Installer. Stand 2026-12-23.

## 0.9.1

Betrieb neben anderen Diensten. Stand 2026-12-23.

## 0.9.0

Phase 7, Teil 2: Feinschliff. Stand 2026-12-23.

### Für Spieler

- Neue Organisationen mit eigenen Wachen, Fahrzeugen, Lehrgängen und 46 Einsätzen: Katastrophenschutz (THW und SEG),
  Wasserrettung, Bergrettung und Seenotrettung. Sie lassen sich ab drei eigenen Gebäuden bauen. Die drei
  Rettungsdienste für Wasser, Berg und See brauchen passendes Gelände im Umkreis von 10 km, ihre Einsätze liegen am
  Ufer, am Berg oder an der Küste
- Rettungs- und Polizeihubschrauber ab fünf eigenen Gebäuden. Sie fliegen in gerader Linie, alle anderen Fahrzeuge
  fahren weiter auf Straßen
- Einführung für neue Spieler in drei Schritten: Wache bauen, Fahrzeug kaufen, ersten Einsatz abarbeiten. Unter
  „Hilfe“, „Anleitung“ lässt sie sich jederzeit starten, dort stehen auch häufige Fragen und Regeln
- Am Handy: Kopfzeile mit Menü, Fenster in voller Größe, Tabellen als Karten, größere Knöpfe. Im Einsatzfenster
  stehen Lage und freie Fahrzeuge zuerst
- Das Baumenü ist nach Organisationen geordnet und zeigt, was noch fehlt

### Noch offen

- Boote fahren auf Anhängern über Straßen ans Ufer, Schiffe auf dem Wasser gibt es nicht
- Bergrettung gibt es nur nahe Gipfeln ab 400 m Höhe oder Felsen

## 0.8.0

Phase 7, Teil 1: Realismus. Stand 2026-12-23.

### Für Spieler

- Notrufabfrage: Etwa drei von zehn Einsätzen kommen als Anruf herein. Frage den Anrufer aus und vergib das
  Stichwort. Was wirklich los ist, zeigt sich, sobald das erste Fahrzeug eintrifft; eine richtige Einstufung bringt
  10 % mehr Credits. In den Einstellungen abschaltbar
- „Statistik“ in der Kopfzeile: Hilfsfrist mit Verlauf und 95-%-Wert, abgeschlossene Einsätze, Auslastung der
  Fahrzeuge, Rangliste
- Kartenebene „Abdeckung“: Was deine einsatzbereiten Fahrzeuge in 1 bis 20 Minuten über das Straßennetz erreichen.
  Leere Wachen hinterlassen Lücken
- Zwischen 22 und 6 Uhr fahren Fahrzeuge 10 % schneller, und es gibt weniger Einsätze

### Noch offen

- Die Auslastung zählt nur Einsätze seit dem Update, weil das Ende früherer Zuordnungen nicht gespeichert wurde
- Großlagen, Verkehrskontrollen, Demonstrationen, Krankentransporte und ähnliche Einsätze kommen nie als Notruf
- Weitere Organisationen, Tutorial und eine vollständige Ansicht für Mobilgeräte folgen mit 0.9.0

## 0.7.0

Phase 6, Teil 2: Verwaltung. Stand 2026-12-23.

### Für Spieler

- Events mit Zuschlag, Rabatt, mehr Einsätzen, eigenem Muster in der Kopfzeile und abholbarer Belohnung; dazu
  20 saisonale Einsatzvorlagen, die nur während eines passenden Events vorkommen
- „Hilfe“ mit Neuigkeiten und Tickets an das Team
- Ankündigungen des Teams und Wartungshinweis mit Countdown
- Funkrufnamen neuer Fahrzeuge nach dem Schema des Bundeslands, in den Einstellungen wählbar (Klick auf den
  eigenen Namen). Vorhandene Fahrzeuge behalten ihren Namen
- Spieler lassen sich aus der Mitgliederliste des Verbunds melden
- Wortfilter in Chat, Rückmeldungen und Namen (nach der Installation leer)

### Noch offen

- Meldebilder als pflegbare Textbausteine (folgen mit der Notrufabfrage)
- Keine Ortsbestimmung zu Admin-Anmeldungen. Auffälligkeiten sind Hinweise, es gibt keine automatischen Strafen
- Meldungen und Tickets erscheinen im Admin-Bereich erst beim nächsten Nachfragen (15 bzw. 20 s)
- Eine IP-Sperre trennt bestehende Live-Verbindungen nicht sofort
- Nach einer Wiederherstellung aus dem Admin-Bereich fehlt der zugehörige Audit-Eintrag

## 0.6.0

Phase 6, Teil 1: Admin-Bereich. Stand 2026-12-23.

### Für Spieler

- Einsätze vom Team sind als „Admin-Einsatz“ oder „Event“ gekennzeichnet, teils mit Sonderbelohnung. Sie
  zählen nicht zur Höchstzahl gleichzeitiger Einsätze
- Hinweise des Teams erscheinen als Banner mit Ton
- Neues Postfach für Nachrichten des Teams
- Bei einer Sperre nennt die Anmeldung Ende und Grund; Stummschaltung im Chat ist möglich
- Geänderte Fahrzeuge, Gebäude und Inhalte erscheinen ohne Neuladen
- Anmeldungen werden mit IP-Adresse und Browserkennung 90 Tage protokolliert

### Folgt in 0.7.0

- Wirtschaft, Events, Moderation (auch gemeldete Chatnachrichten), Kommunikation, Tickets, System
  (Spieleinstellungen)

### Noch offen

- Symbol-Upload, regionale Funkrufnamen-Schemata, Textbausteine, Verwarnungen, Anti-Cheat

## 0.5.0

Phase 5: Verbünde. Stand 2026-12-23.

### Für Spieler

- Verbund gründen (25.000 Credits), suchen, bewerben oder einladen; höchstens 50 Mitglieder, jeder Spieler
  gehört höchstens einem Verbund an
- Ränge Leitung, Co-Leitung, Ausbildung, Finanzen, Moderation und Mitglied mit eigenen Rechten; Profil, Regeln
  und Mitteilung der Leitung
- Verbundskasse mit Spenden, Abgabe von 0 bis 50 % auf Einnahmen aus Einsätzen und Transporten und Kontoauszug
  für alle Mitglieder
- Eigene Einsätze für den Verbund freigeben (nicht zurücknehmbar). Alle Mitglieder können Fahrzeuge schicken;
  der Besitzer behält die Hälfte der Vergütung sicher, der Rest geht nach helfenden Fahrzeugen an alle
  Beteiligten, überzählige zählen nicht. Er kann auch fremde Fahrzeuge entlassen
- Sieben Großlagen, die berechtigte Mitglieder an einer selbst gewählten Stelle starten; die Vergütung wird
  ganz nach Fahrzeugen geteilt
- Verbundsgebäude aus der Kasse: Krankenhaus, die drei Schulen und neu der Zentralgewahrsam
- Verbundschat mit Flüstern, Löschen und Melden; Rückmeldungen aus Einsätzen lassen sich dort mitposten
- Verbundsfunk: Funkmeldungen der anderen Mitglieder mithören (abschaltbar)
- Wer den Verbund verlässt, nimmt seine Einsätze und Fahrzeuge mit
- Noch nicht enthalten: Bearbeitung gemeldeter Chatnachrichten (kommt mit der Admin-Oberfläche in Phase 6)

## 0.4.0

Phase 4: Personal, Lehrgänge und Alarm- und Ausrückeordnung (AAO). Stand 2026-12-23.

### Für Spieler

- Jede Wache hat Personal. Beim Bau ist Grundpersonal im Preis enthalten; weitere Kräfte stellst du ein
  (300 Credits je Person, bis zur Höchstzahl der Wache), entlassen kannst du bis zur Zahl und
  den Ausbildungen des Grundpersonals
- Fahrzeuge haben eine Besatzung aus dem Personal ihrer Wache. Sie ändert sich nur, solange das Fahrzeug auf
  der Wache steht
- Status 6: Ein Fahrzeug mit zu kleiner Besatzung, fehlender Pflichtausbildung oder „außer Dienst“ kann nicht
  alarmiert werden
- Neue Gebäude: Feuerwehrschule, Rettungsdienstschule und Polizeischule (zusätzliche Lehrsäle als Erweiterung)
- Zwölf Lehrgänge, die in Echtzeit laufen. Teilnehmer fehlen bis zum Ende auf ihrem Fahrzeug
- Neun neue Fahrzeuge: ELW 2, GW Gefahrgut, GW Höhenrettung, GW Taucher, RW, ITW, KdoW OrgL,
  Diensthundewagen und Befehlskraftwagen
- Das NEF braucht jetzt eine Person mit der Ausbildung Notarzt. Ein Notarztstandort bringt eine im
  Grundpersonal mit, weitere bildet die Rettungsdienstschule aus
- 16 weitere Einsatzvorlagen (insgesamt 60); manche verlangen ausgebildete Kräfte
- Fahrzeuge lassen sich auf eine andere eigene Wache verlegen; sie fahren mit ihrer Besatzung über die Straße
  dorthin
- Einsatzhistorie je Fahrzeug
- AAO-Vorlagen mit Fahrzeugfunktionen oder -typen, Farbe, Reihenfolge und Taste 1 bis 9. Im Einsatzfenster
  wählen sie die nach Fahrzeit nächsten freien Fahrzeuge aus
- Oberfläche: Personal, Besatzung und Lehrgänge in den Wachendetails, Fahrzeugdetails, AAO-Editor in der
  Kopfzeile, Filter „Schulen“
- Noch nicht enthalten: laufende Kosten für Personal

## 0.3.0

Phase 3: Rettungsdienst und Polizei. Stand 2026-12-22.

### Für Spieler

- Neue Gebäude: Rettungswache, Notarztstandort, Polizeirevier, Bereitschaftspolizei und Krankenhaus, gebaut
  über „Neues Gebäude bauen“
- Fünf neue Fahrzeuge: RTW, NEF, KTW, Funkstreifenwagen und Gruppenkraftwagen. Je Organisation muss das erste
  Fahrzeug das Grundfahrzeug sein (Löschfahrzeug, Rettungswagen bzw. Funkstreifenwagen)
- Schutz am Spielstart: Ein Bau, nach dem kein erstes Fahrzeug mehr bezahlbar wäre, wird abgelehnt
- Einsätze entstehen nur, wenn du jede verlangte Fahrzeugart mindestens einmal hast
- 30 weitere Einsatzvorlagen (insgesamt 44) für Rettungsdienst, Polizei und gemeinsame Einsätze
- Patienten und Gefangene: Ein Fahrzeug versorgt eine Person, manche Patienten brauchen zusätzlich einen
  Notarzt. Ein NEF reicht für alle an der Einsatzstelle
- Sprechwunsch (Status 5): Du wählst Krankenhaus oder Zelle. Das Fahrzeug fährt hin (Status 7), übergibt
  (Status 8) und ist wieder frei. Patienten werden mit Sonderrechten gefahren, Gefangene nicht
- Credits je Transport: 300 je Patient (die Hälfte ohne passende Fachabteilung), 200 je Gefangenem
- Betten und Zellen sind begrenzt und werden nach 20 Minuten wieder frei
- Erweiterungen: Fachabteilungen und Bettenhaus für Krankenhäuser, Zellentrakt für Polizeireviere
- Ein Einsatz endet erst, wenn niemand mehr an der Einsatzstelle wartet
- Filter für Patienten und Gefangene in der Einsatzliste, Wachen nach Organisation filtern, eigene
  Kartenebene für Krankenhäuser
- Noch nicht enthalten: Luftrettung und Polizeihubschrauber, Bauzeiten, Verbundkrankenhäuser,
  Fahrzeugverkauf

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
