import type { Org } from './types'

/** Fenster, das ein Kapitel des Rundgangs öffnen kann. */
export type TourAction = 'aao' | 'station' | 'alliance' | 'statistics' | 'settings' | 'start'

export interface TourChapter {
  key: string
  title: string
  text: string
  points: string[]
  /** SVG-Pfad im selben Strich wie die übrigen Zeichen. */
  icon: string
  action?: { label: string; open: TourAction }
}

const NEXT: Partial<Record<Org, TourChapter['points']>> = {
  fire: ['Baue eine Ausbaustufe für den nächsten Stellplatz. Danach passen eine Drehleiter (DLK) und ein Einsatzleitwagen (ELW).', 'Schicke Leute auf den Lehrgang für Atemschutz (AGT), sobald du neues Personal hast.', 'Eine Rettungswache in der Nähe hilft bei Einsätzen mit Verletzten.'],
  ems: ['Baue eine Ausbaustufe und kaufe einen zweiten Rettungswagen, dann schaffst du mehrere Einsätze zugleich.', 'Ein Notarztstandort mit NEF bringt schwerere und besser bezahlte Fälle.', 'Ein eigenes Krankenhaus kannst du mit Fachabteilungen ausbauen.'],
  police: ['Baue eine Ausbaustufe und kaufe einen zweiten Streifenwagen, viele Einsätze brauchen zwei.', 'Baue den Zellentrakt, wenn deine Zellen oft voll sind.', 'Mit Lehrgängen kommen Diensthunde und Führungsfahrzeuge dazu.'],
  thw: ['Baue Ausbaustufen für neue Stellplätze. GKW und MzGW zusammen öffnen viele weitere Einsätze.', 'Mit Zugtrupp und Notversorgung schaltest du weitere Fachgruppen frei.', 'Eine Feuerwache in der Nähe bringt mehr Abwechslung.'],
}

/** Rundgang durch das Spiel. `org` ist die Organisation der ersten Wache. */
export function tourChapters(org?: Org): TourChapter[] {
  return [
    {
      key: 'next', title: 'So geht es weiter', text: 'Mehr Fahrzeuge bringen größere und abwechslungsreichere Einsätze. Es kommt nur, was dein Fuhrpark schaffen kann.',
      points: NEXT[org ?? 'fire'] ?? NEXT.fire!, icon: 'M5 19V5M5 5h11l-2.5 4L16 13H5',
      action: { label: 'Wache öffnen', open: 'station' },
    },
    {
      key: 'map', title: 'Karte und Einsatzliste', text: 'Auf der Karte siehst du Wachen, Einsätze und Fahrzeuge, die unterwegs sind.',
      points: ['Klicke ein fahrendes Fahrzeug an und wähle „Verfolgen“, um mitzufahren.', 'Unter „Ebenen“ blendest du Wachen, Krankenhäuser und Fahrzeuge ein und aus.', 'In der Einsatzliste filterst du nach Status und stellst das Tempo ein, auch auf Pause.'],
      icon: 'M9 4 3.5 6v14L9 18l6 2 5.5-2V4L15 6zM9 4v14M15 6v14',
    },
    {
      key: 'dispatch', title: 'Schneller alarmieren', text: 'In der Alarm- und Ausrückeordnung (AAO) speicherst du, welche Fahrzeuge zu einem Stichwort gehören.',
      points: ['Im Einsatzfenster wählen die Tasten 1 bis 9 deine Vorlagen aus, Enter alarmiert.', 'Unter „Weiteralarmieren“ merkst du beschäftigte Fahrzeuge für den nächsten Einsatz vor.', 'Fahrzeuge, die noch gebraucht werden, sind gelb markiert.'],
      icon: 'M13 3 5 13.5h6L10.5 21 19 10h-6.5z', action: { label: 'AAO öffnen', open: 'aao' },
    },
    {
      key: 'calls', title: 'Notrufe annehmen', text: 'Wenn es klingelt, hebst du ab, fragst den Anrufer aus und vergibst das Stichwort.',
      points: ['Frage nach Ort, Lage und Verletzten, das füllt das Einsatzprotokoll.', 'Wie es wirklich aussieht, zeigt sich erst vor Ort. Alarmiere bei Bedarf nach.', 'In den Einstellungen legst du fest, ob alle, einige oder keine Notrufe klingeln.'],
      icon: 'M6 3.5h3.5l1.5 4.5-2.2 1.6a12 12 0 0 0 5.6 5.6l1.6-2.2 4.5 1.5V18a2.5 2.5 0 0 1-2.7 2.5A16 16 0 0 1 3.5 6.2 2.5 2.5 0 0 1 6 3.5z',
      action: { label: 'Einstellungen öffnen', open: 'settings' },
    },
    {
      key: 'radio', title: 'Funk und Status', text: 'Jedes Fahrzeug zeigt mit einer Zahl, was es gerade macht.',
      points: ['2 steht auf der Wache, 3 ist auf Anfahrt, 4 am Einsatzort, 1 frei auf dem Rückweg.', '5 heißt Sprechwunsch: Klicke die Meldung im Funk an und antworte.', '6 heißt nicht einsatzbereit, meist fehlen Leute oder eine Ausbildung.'],
      icon: 'M8 9h8v11H8zM10 9V3M11 13h2M11 16h2',
    },
    {
      key: 'persons', title: 'Patienten und Gefangene', text: 'Nach der Versorgung fragt das Fahrzeug nach einem Ziel.',
      points: ['Wähle ein Krankenhaus mit der passenden Fachabteilung, sonst gibt es weniger Credits.', 'Festgenommene kommen in Zellen deiner Polizeireviere.', 'Bei schweren Fällen muss ein Notarzt mit.'],
      icon: 'M9.5 4h5v5.5H20v5h-5.5V20h-5v-5.5H4v-5h5.5z',
    },
    {
      key: 'station', title: 'Wache ausbauen', text: 'In den Details deiner Wache steckt fast alles, was sie besser macht.',
      points: ['Jede Ausbaustufe bringt einen Stellplatz.', 'Erweiterungen schalten neue Fahrzeuge und eigene Einsätze frei.', 'Bauzeiten kannst du mit Credits abkürzen, je Gebäude laufen zwei Arbeiten zugleich.'],
      icon: 'M3.5 11 12 4l8.5 7M6 9.5V20h12V9.5M10 20v-6h4v6', action: { label: 'Wache öffnen', open: 'station' },
    },
    {
      key: 'equipment', title: 'Anhänger und Container', text: 'Ausrüstung gehört fest zu einem Fahrzeug und rückt immer mit ihm aus.',
      points: ['Anhänger hängen am Zugfahrzeug, Abrollbehälter liegen auf dem Wechsellader.', 'Rollcontainer passen auf Fahrzeuge mit Ladefläche, zum Beispiel GW-L oder MZF.', 'Umladen kannst du in den Details der Wache unter „Ausrüstung“.'],
      icon: 'M3 7h10v8H3zM13 10h4l3 3v2h-7zM7 15.5v3M17 15.5v3', action: { label: 'Wache öffnen', open: 'station' },
    },
    {
      key: 'staff', title: 'Personal und Lehrgänge', text: 'Ohne Besatzung fährt nichts, und Spezialfahrzeuge brauchen Fachkräfte.',
      points: ['Neue Leute gewinnst du mit Werbung, bei Ehrenamtlichen mit Öffentlichkeitsarbeit.', 'In einer Schule schickst du sie auf Lehrgänge, auch in Schulen deines Verbunds.', 'Ehrenamtliche fahren nach dem Alarm erst zur Wache. Berufsfeuerwehr und hauptamtliches THW sind schneller draußen, bekommen aber Gehalt.'],
      icon: 'M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.5 20c0-4 3-6 6.5-6s6.5 2 6.5 6M16 4.5a3.5 3.5 0 0 1 0 6.5M18 14.5c2 .8 3.5 2.6 3.5 5.5',
    },
    {
      key: 'more', title: 'Weitere Organisationen', text: 'Du bist nicht festgelegt. Jede Organisation darf jederzeit dazukommen.',
      points: ['Feuerwehr, Polizei, THW und Rettungsdienst kannst du von Anfang an bauen.', 'Wasser-, Berg- und Seenotrettung kommen später dazu und brauchen das passende Gelände.', 'Auch Hubschrauber gibt es, sie fliegen auf direktem Weg.'],
      icon: 'M12 5v14M5 12h14', action: { label: 'Organisation wählen', open: 'start' },
    },
    {
      key: 'alliance', title: 'Gemeinsam im Verbund', text: 'Im Verbund hilfst du anderen und bekommst Hilfe bei großen Einsätzen.',
      points: ['Gib einen Einsatz frei, dann können Mitglieder Fahrzeuge schicken.', 'Großlagen schafft ihr nur zusammen.', 'Aus der Verbundskasse baut ihr gemeinsame Krankenhäuser und Schulen.'],
      icon: 'M8 12.5 11 15l5-5.5M12 3l7.5 3v6c0 4.5-3 7.5-7.5 9-4.5-1.5-7.5-4.5-7.5-9V6z', action: { label: 'Verbund öffnen', open: 'alliance' },
    },
    {
      key: 'statistics', title: 'Statistik und Abdeckung', text: 'Hier siehst du, wie gut deine Leitstelle arbeitet.',
      points: ['Die Hilfsfrist zeigt, wie schnell deine Fahrzeuge ankommen.', 'Die Abdeckung auf der Karte zeigt, wo dir noch eine Wache fehlt.', 'In der Rangliste vergleichst du dich mit anderen.'],
      icon: 'M4 20h16M7 16v-5M12 16V6M17 16v-8', action: { label: 'Statistik öffnen', open: 'statistics' },
    },
  ]
}
